package org.tunelad.enrichment.internal;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.Origin;
import org.tunelad.infrastructure.SlowModuleListener;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistService;
import org.tunelad.track.TrackService;
import org.tunelad.track.event.AlbumChanged;
import org.tunelad.track.event.ArtistChanged;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.TuneDTO;
import org.tunelad.tune.event.TuneChanged;
import reactor.core.Disposable;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Searches the sources by itself for an Album, an Artist or a Tune that an Account or an upload added or edited (ADR 0012),
 * with what "Search the net" fills. It reacts to {@code AlbumChanged}, {@code ArtistChanged} and {@code TuneChanged} whose
 * origin is {@code ACCOUNT} or {@code UPLOAD}, never to {@code ENRICHMENT} (its own changes) or {@code IMPORT} (a bulk import).
 * <p>
 * An event only puts the entity on a bounded queue, which a single lane empties one entity at a time, in the order of the
 * events, so a folder of uploads never fans out requests to a source and the change that caused a lookup never waits for
 * it. Beyond the bound a new entity is dropped, with a warning: a later edit or "Search the net" asks for it again. An
 * entity already waiting is not queued twice. When its turn comes the entity is read as it is then, and its search is
 * claimed in {@link EnrichmentAttempts}: one that was searched by the same input, recently enough, is skipped.
 * {@code tunelad.enrichment.automatic=false} switches all of it off.
 */
@Slf4j
@Component
class AutomaticEnrichment {

    /** The entities that may wait for their turn. */
    static final int QUEUE_CAPACITY = 100;

    /** The creator of what an automatic search stores for no Account in particular (the Sets of the Tunes it finds). */
    static final AccountRef SYSTEM = new AccountRef("system", "Tune Lad", false);

    private enum Kind {
        album, artist, tune
    }

    private record Job(Kind kind, String id) {
        String key() {
            return kind + ":" + id;
        }
    }

    private final AlbumEnrichment albums;

    private final ArtistEnrichment artists;

    private final TuneEnrichment tunes;

    private final TrackService tracks;

    private final ArtistService artistService;

    private final TuneCatalog tuneCatalog;

    private final EnrichmentAttempts attempts;

    private final boolean automatic;

    private final Sinks.Many<Job> queue;

    private final Set<String> waiting = ConcurrentHashMap.newKeySet();

    private final Disposable lane;

    @Autowired
    AutomaticEnrichment(AlbumEnrichment albums, ArtistEnrichment artists, TuneEnrichment tunes, TrackService tracks, ArtistService artistService,
                        TuneCatalog tuneCatalog, EnrichmentAttempts attempts, EnrichmentProperties properties) {
        this(albums, artists, tunes, tracks, artistService, tuneCatalog, attempts, properties, QUEUE_CAPACITY);
    }

    AutomaticEnrichment(AlbumEnrichment albums, ArtistEnrichment artists, TuneEnrichment tunes, TrackService tracks, ArtistService artistService,
                        TuneCatalog tuneCatalog, EnrichmentAttempts attempts, EnrichmentProperties properties, int capacity) {
        this.albums = albums;
        this.artists = artists;
        this.tunes = tunes;
        this.tracks = tracks;
        this.artistService = artistService;
        this.tuneCatalog = tuneCatalog;
        this.attempts = attempts;
        this.automatic = properties.automatic();
        this.queue = Sinks.many().unicast().onBackpressureBuffer(new ArrayBlockingQueue<>(capacity));
        // Prefetch of one, so that what waits is in the bounded queue; one inner at a time is the one lane
        this.lane = queue.asFlux().concatMap(this::run, 1).subscribe();
    }

    @PreDestroy
    void stop() {
        lane.dispose();
    }

    @SlowModuleListener
    void on(AlbumChanged event) {
        enqueue(event.origin(), new Job(Kind.album, event.albumId()));
    }

    @SlowModuleListener
    void on(ArtistChanged event) {
        enqueue(event.origin(), new Job(Kind.artist, event.artistId()));
    }

    @SlowModuleListener
    void on(TuneChanged event) {
        if (event.tuneId() != null) { // null: a bulk import ended
            enqueue(event.origin(), new Job(Kind.tune, event.tuneId()));
        }
    }

    /** Puts the entity on the queue unless it is not to be searched, already waits, or the queue is full; never fails. */
    private void enqueue(Origin origin, Job job) {
        if (!automatic || origin == null || !origin.startsEnrichment() || !waiting.add(job.key())) {
            return;
        }
        Sinks.EmitResult result;
        do {
            result = queue.tryEmitNext(job);
        } while (result == Sinks.EmitResult.FAIL_NON_SERIALIZED); // two events at once: the other is done in a moment
        if (result != Sinks.EmitResult.OK) {
            waiting.remove(job.key());
            log.warn("Enrichment of {} {} dropped: {}", job.kind(), job.id(), result == Sinks.EmitResult.FAIL_OVERFLOW ? "the queue is full" : result);
        }
    }

    /** One entity's turn: never fails, so that one entity cannot stop the lane. */
    private Mono<Void> run(Job job) {
        waiting.remove(job.key());
        return Mono.defer(() -> switch (job.kind()) {
                    case album -> album(job.id());
                    case artist -> artist(job.id());
                    case tune -> tune(job.id());
                })
                .onErrorResume(error -> {
                    log.warn("Enrichment of {} {} failed: {}", job.kind(), job.id(), error.toString());
                    return Mono.empty();
                });
    }

    private Mono<Void> album(String id) {
        return tracks.findAlbum(id)
                .filter(album -> !blank(album.artist()) && !blank(album.title()))
                .filterWhen(album -> attempts.claim("album", id, album.artist() + "\n" + album.title(),
                        album.releaseDate() == null || blank(album.coverUrl())))
                .flatMap(album -> albums.enrich(id, SYSTEM))
                .then();
    }

    private Mono<Void> artist(String id) {
        return artistService.findArtistById(id)
                .filter(artist -> !blank(artist.name()))
                .filterWhen(artist -> attempts.claim("artist", id, artist.name(), incomplete(artist)))
                .flatMap(artist -> artists.enrich(id))
                .then();
    }

    private Mono<Void> tune(String id) {
        return tuneCatalog.findAllById(List.of(id)).next()
                .filter(tune -> !blank(tune.name()) && tune.danceType() != null)
                .filterWhen(tune -> attempts.claim("tune", id, tune.name() + "\n" + tune.danceType(), incomplete(tune)))
                .flatMap(tune -> tunes.enrich(id))
                .then();
    }

    private static boolean incomplete(ArtistDTO artist) {
        return artist.kind() == null || blank(artist.origin()) || artist.activeSince() == null || blank(artist.bio()) || blank(artist.photoUrl());
    }

    private static boolean incomplete(TuneDTO tune) {
        return blank(tune.author()) || blank(tune.abc()) || blank(tune.key());
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
