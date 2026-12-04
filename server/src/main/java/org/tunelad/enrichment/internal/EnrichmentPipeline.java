package org.tunelad.enrichment.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.tunelad.account.AccountRef;
import org.tunelad.media.CoverStore;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.ArtistService;
import org.tunelad.track.TrackService;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillAlbum;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.TuneDTO;
import org.tunelad.tune.command.FillTune;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Asks the configured sources, in order, what a Track lacks and stores what they find through {@code track}'s commands.
 * For each value the first source that gives a non-empty answer wins and the others are not asked: nothing is merged.
 * A source that fails or does not answer in time is logged and skipped. Nothing is raised: a Track is fine without
 * what was not found, and retry is manual.
 */
@Slf4j
@Component
class EnrichmentPipeline {

    /** Where the app serves the cover it copied for an Album. */
    private static final String APP_COVER = "/api/albums/%s/cover";

    private final List<EnrichmentSource> sources;

    private final TrackService tracks;

    private final ArtistService artistService;

    private final CoverFetcher covers;

    private final CoverStore coverStore;

    private final TuneCatalog tuneCatalog;

    private final Duration timeout;

    @Autowired
    EnrichmentPipeline(ObjectProvider<EnrichmentSource> available, TrackService tracks, ArtistService artistService, CoverFetcher covers,
                       CoverStore coverStore, TuneCatalog tuneCatalog, EnrichmentProperties properties) {
        this(ordered(available.orderedStream().toList(), properties.sources()), tracks, artistService, covers, coverStore, tuneCatalog, properties.timeout());
    }

    EnrichmentPipeline(List<EnrichmentSource> sources, TrackService tracks, ArtistService artistService, CoverFetcher covers, CoverStore coverStore,
                       TuneCatalog tuneCatalog, Duration timeout) {
        this.sources = List.copyOf(sources);
        this.tracks = tracks;
        this.artistService = artistService;
        this.covers = covers;
        this.coverStore = coverStore;
        this.tuneCatalog = tuneCatalog;
        this.timeout = timeout;
    }

    /** The sources whose id is configured, in the configured order; an unknown id is logged and ignored. */
    static List<EnrichmentSource> ordered(List<EnrichmentSource> available, List<String> ids) {
        Map<String, EnrichmentSource> byId = available.stream()
                .collect(Collectors.toMap(EnrichmentSource::id, Function.identity(), (first, second) -> first));
        return new LinkedHashSet<>(ids).stream().map(String::strip).filter(id -> {
            if (!byId.containsKey(id)) {
                log.info("Enrichment source '{}' is configured but not available yet", id);
            }
            return byId.containsKey(id);
        }).map(byId::get).toList();
    }

    /** Enriches the Track; always completes, whatever fails. */
    Mono<Void> enrich(TrackDTO track) {
        if (sources.isEmpty() || track.catalogue()) {
            return Mono.empty();
        }
        return Mono.defer(() -> album(track))
                .onErrorResume(error -> logged("album of track " + track.id(), error))
                .then(Mono.defer(() -> artist(track)))
                .onErrorResume(error -> logged("artist of track " + track.id(), error))
                .then(Mono.defer(() -> tunes(track)))
                .onErrorResume(error -> logged("tunes of track " + track.id(), error));
    }

    /** A Session recording is never given an Album, so none is searched; neither is a Track on no stored Album. */
    private Mono<Void> album(TrackDTO track) {
        var title = track.album();
        if (track.sessionRecording() || track.albumId() == null || title == null || title.isBlank()) {
            return Mono.empty();
        }
        return fillAlbum(track.albumId(), track.artist(), title, true, new Run());
    }

    /**
     * Asks the sources for the Album's release date and cover and stores what the first to answer found, under the rules
     * of {@code FillAlbum}; with {@code announce} false the caller announces the Album once itself.
     */
    Mono<Void> fillAlbum(String albumId, String artist, String title, boolean announce, Run run) {
        return firstAnswer(source -> source.findAlbum(artist, title), finding -> !finding.isEmpty(), run)
                // The date is stored first: the Album it answers with says whether its cover may be replaced
                .flatMap(answer -> tracks.execute(new FillAlbum(albumId, null, null, null, answer.finding().releaseDate(),
                                answer.source().id(), outranked(answer.source())).announced(announce))
                        .flatMap(album -> cover(album, answer, announce)))
                .then();
    }

    /**
     * Copies the found cover into the app and gives the Album the app's URL for it, never the source's. Only when the
     * Album has no cover, or one found by a lower-priority source: a declared cover, or one a higher-priority source
     * found, is neither downloaded nor overwritten. A cover that cannot be copied is left out, the Album keeps what
     * it has.
     */
    private Mono<Void> cover(AlbumDTO album, Answer<AlbumFinding> answer, boolean announce) {
        var cover = answer.finding().cover();
        var outranked = outranked(answer.source());
        var replaceable = album.coverUrl() == null || (album.coverSource() != null && outranked.contains(album.coverSource()));
        if (cover == null || !replaceable) {
            return Mono.empty();
        }
        return covers.fetch(cover)
                .flatMap(image -> coverStore.store(album.id(), image.bytes(), image.contentType())
                        .then(Mono.defer(() -> tracks.execute(new FillAlbum(album.id(), null, null, APP_COVER.formatted(album.id()), null,
                                answer.source().id(), outranked).announced(announce)))))
                .then();
    }

    private Mono<Void> artist(TrackDTO track) {
        var name = track.artist();
        if (name == null || name.isBlank()) {
            return Mono.empty();
        }
        // Asked only while the Artist is unclassified or a Band without members
        return artistService.findArtist(name)
                .filter(artist -> artist.kind() == ArtistKind.BAND && !artist.members().isEmpty())
                .hasElement()
                .filter(complete -> !complete)
                .flatMap(complete -> firstAnswer(source -> source.findArtist(name), finding -> !finding.isEmpty()))
                .flatMap(answer -> artistService.execute(new ClassifyArtist(name, answer.finding().kind(), answer.finding().members(),
                        answer.source().id(), outranked(answer.source()))))
                .then();
    }

    /**
     * Stores the Tunes a source lists for the Track's place on its Album that the catalogue lacks, for the Track's owner
     * like an Account's import, and fills the gaps in their author, Reference transcription and usual key. Asked only when a
     * Performance of the Track is unresolved or a Tune it resolves to lacks an author or a transcription. Performances
     * are never linked to the Tunes found: that is Identification's job.
     */
    private Mono<Void> tunes(TrackDTO track) {
        var album = track.album();
        if (track.sessionRecording() || track.owner() == null || track.albumPosition() == null || album == null || album.isBlank()) {
            return Mono.empty();
        }
        var owner = new AccountRef(track.owner().id(), track.owner().displayName(), false);
        int position = track.albumPosition();
        return needsTunes(track)
                .filter(needed -> needed)
                .flatMap(needed -> firstAnswer(source -> source.findTunes(track.artist(), album, position).collectList(),
                        findings -> !findings.isEmpty()))
                .flatMapMany(answer -> Flux.fromIterable(answer.finding()))
                .concatMap(finding -> tuneCatalog.findOrImport(owner, finding.sourceId())
                        .flatMap(tune -> tuneCatalog.execute(new FillTune(tune.id(), finding.author(), finding.abc(), finding.key())))
                        .onErrorResume(error -> logged("tune " + finding.sourceId() + " of track " + track.id(), error).then(Mono.empty())))
                .then();
    }

    private Mono<Boolean> needsTunes(TrackDTO track) {
        if (track.performances() == null) {
            return Mono.just(false);
        }
        if (track.performances().stream().anyMatch(performance -> performance.tuneId() == null)) {
            return Mono.just(true);
        }
        var ids = track.performances().stream().map(performance -> performance.tuneId()).distinct().toList();
        return tuneCatalog.findAllById(ids).any(EnrichmentPipeline::lacksDetails);
    }

    private static boolean lacksDetails(TuneDTO tune) {
        return tune.author() == null || tune.author().isBlank() || tune.abc() == null || tune.abc().isBlank();
    }

    record Answer<T>(EnrichmentSource source, T finding) {
    }

    /** The first non-empty answer, asking the sources one after the other and only until one answers. */
    private <T> Mono<Answer<T>> firstAnswer(Function<EnrichmentSource, Mono<T>> lookup, Predicate<T> nonEmpty) {
        return firstAnswer(lookup, nonEmpty, new Run());
    }

    /** Like {@link #firstAnswer(Function, Predicate)}, telling the run which sources are asked and which failed. */
    <T> Mono<Answer<T>> firstAnswer(Function<EnrichmentSource, Mono<T>> lookup, Predicate<T> nonEmpty, Run run) {
        return Flux.fromIterable(sources)
                .concatMap(source -> ask(source, lookup, run).filter(nonEmpty).map(finding -> new Answer<>(source, finding)))
                .next();
    }

    /** One lookup of one source, within the timeout; a source that fails is skipped (logged, reported to the run). */
    <T> Mono<T> ask(EnrichmentSource source, Function<EnrichmentSource, Mono<T>> lookup, Run run) {
        return Mono.defer(() -> lookup.apply(source))
                .doOnSubscribe(subscription -> run.started(source.id()))
                .timeout(timeout)
                .doOnSuccess(finding -> run.finished(source.id()))
                .onErrorResume(error -> {
                    log.warn("Enrichment source '{}' skipped: {}", source.id(), error.toString());
                    run.failed(source.id());
                    return Mono.empty();
                });
    }

    /** The configured sources, in order. */
    List<EnrichmentSource> sources() {
        return sources;
    }

    /** The ids of the sources after this one: what this one finds may replace what they found. */
    java.util.Set<String> outranked(EnrichmentSource source) {
        return sources.subList(sources.indexOf(source) + 1, sources.size()).stream()
                .map(EnrichmentSource::id).collect(Collectors.toSet());
    }

    private static Mono<Void> logged(String what, Throwable error) {
        log.warn("Enrichment of the {} failed: {}", what, error.toString());
        return Mono.empty();
    }
}
