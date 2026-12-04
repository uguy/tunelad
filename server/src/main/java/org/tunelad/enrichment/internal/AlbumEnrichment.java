package org.tunelad.enrichment.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.PerformanceDTO;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.ArtistService;
import org.tunelad.track.TrackService;
import org.tunelad.track.command.AddCatalogueTrack;
import org.tunelad.track.command.AddCatalogueTracks;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.command.FillTune;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeoutException;

/**
 * Enriches an Album on request (design D14, D16, D17): its release date and cover, its track list as Catalogue Tracks, the
 * Tunes of each Catalogue Track that has none, and the instruments irishtune.info prints beside its musicians. It reuses
 * the ordered sources, the fill commands and the {@code outranks} rule of the pipeline that runs after an upload.
 * <p>
 * The search phase runs on one reactive chain under the total deadline {@code tunelad.enrichment.on-request-timeout}; the
 * sources still running at the deadline count as unreachable and what was found until then is applied. The apply phase
 * stores everything with one command, which announces the Album once. Nothing blocks.
 */
@Slf4j
@Component
public class AlbumEnrichment {

    /** What a request answers. */
    public record Summary(int tracksFound, int tracksAdded, int tunesAdded, List<String> filled, List<String> sources, List<String> unreachable) {
    }

    private final TrackService tracks;

    private final ArtistService artistService;

    private final EnrichmentPipeline pipeline;

    private final TrackLists lists;

    private final TuneCatalog tunes;

    private final InFlight inFlight;

    private final Duration deadline;

    AlbumEnrichment(TrackService tracks, ArtistService artistService, EnrichmentPipeline pipeline, TrackLists lists, TuneCatalog tunes, InFlight inFlight,
                    EnrichmentProperties properties) {
        this.tracks = tracks;
        this.artistService = artistService;
        this.pipeline = pipeline;
        this.lists = lists;
        this.tunes = tunes;
        this.inFlight = inFlight;
        this.deadline = properties.onRequestTimeout();
    }

    /**
     * Searches for the Album and stores what is found for the account. Fails with 404 for an unknown Album, 409 for an
     * Album with no Artist or title, or one already being searched.
     */
    public Mono<Summary> enrich(String albumId, AccountRef by) {
        return tracks.findAlbum(albumId)
                .switchIfEmpty(Mono.error(() -> new NotFoundException("No album found for id: " + albumId)))
                .flatMap(album -> {
                    if (album.artistId() == null || album.artist() == null || album.artist().isBlank() || album.title() == null || album.title().isBlank()) {
                        return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT, "The album needs an artist and a title to be searched."));
                    }
                    return inFlight.guard("album:" + albumId, () -> run(album, by));
                });
    }

    /** What the search found, filled as it goes so that a deadline keeps what came before it. */
    private static final class Found {
        List<String> filled = List.of();
        int tracksFound;
        final Set<String> sources = new LinkedHashSet<>();
        List<AddCatalogueTracks.Entry> entries = List.of();
        final List<AddCatalogueTracks.TunesFor> tunesFor = new ArrayList<>();
        Map<String, List<String>> instruments = Map.of();
        String instrumentsSource;
        boolean complete;
    }

    private Mono<Summary> run(AlbumDTO album, AccountRef by) {
        var run = new Run();
        var found = new Found();
        return search(album, by, run, found)
                .timeout(deadline)
                .onErrorResume(TimeoutException.class, timeout -> {
                    log.warn("Searching album {} stopped at the deadline of {}", album.id(), deadline);
                    return Mono.empty();
                })
                .onErrorResume(error -> {
                    log.warn("Searching album {} failed: {}", album.id(), error.toString());
                    return Mono.empty();
                })
                .then(Mono.defer(() -> apply(album, by, found)))
                .map(result -> {
                    int tunesAdded = result.added().stream().mapToInt(AlbumEnrichment::performances).sum()
                            + result.filled().stream().mapToInt(AlbumEnrichment::performances).sum();
                    return new Summary(found.tracksFound, result.added().size(), tunesAdded, found.filled, List.copyOf(found.sources),
                            found.complete ? run.unreachable() : run.unreachableAtDeadline());
                });
    }

    private static int performances(TrackDTO track) {
        return track.performances() == null ? 0 : track.performances().size();
    }

    private Mono<Void> search(AlbumDTO album, AccountRef by, Run run, Found found) {
        return pipeline.fillAlbum(album.id(), album.artist(), album.title(), false, run)
                .then(Mono.defer(() -> tracks.findAlbum(album.id())))
                .doOnNext(after -> found.filled = filled(album, after, found.sources))
                .then(Mono.defer(() -> trackList(album, by, run, found)))
                .then(Mono.defer(() -> tunesOfCatalogueTracks(album, by, run, found)))
                .then(Mono.defer(() -> pipeline.firstAnswer(source -> source.findInstruments(album.artist(), album.title()),
                        instruments -> !instruments.isEmpty(), run)
                        .doOnNext(answer -> {
                            found.instruments = answer.finding();
                            found.instrumentsSource = answer.source().id();
                        }).then()))
                .doOnSuccess(done -> found.complete = true);
    }

    /** The release date and cover this run filled, by name: new, or found by another source than before. */
    private static List<String> filled(AlbumDTO before, AlbumDTO after, Set<String> sources) {
        var filled = new ArrayList<String>();
        if (after.releaseDate() != null && !isDeclared(after.releaseDateSource())
                && (before.releaseDate() == null || !Objects.equals(before.releaseDateSource(), after.releaseDateSource()))) {
            filled.add("releaseDate");
            sources.add(after.releaseDateSource());
        }
        if (after.coverUrl() != null && !isDeclared(after.coverSource())
                && (before.coverUrl() == null || !Objects.equals(before.coverSource(), after.coverSource()))) {
            filled.add("cover");
            sources.add(after.coverSource());
        }
        return List.copyOf(filled);
    }

    private static boolean isDeclared(String source) {
        return source == null || source.equals("declared");
    }

    /** The found track list, as entries that are not on the Album yet, with their Tunes matched to the catalogue. */
    private Mono<Void> trackList(AlbumDTO album, AccountRef by, Run run, Found found) {
        return lists.find(album.artist(), album.title(), run)
                .flatMap(list -> {
                    found.tracksFound = list.tracks().size();
                    found.sources.add(list.source());
                    if (list.tunesSource() != null) {
                        found.sources.add(list.tunesSource());
                    }
                    var titles = new HashSet<String>();
                    var places = new HashSet<Integer>();
                    album.tracks().forEach(track -> {
                        titles.add(normalised(track.title()));
                        if (track.albumPosition() != null) {
                            places.add(track.albumPosition());
                        }
                    });
                    titles.remove("");
                    return Flux.fromIterable(list.tracks())
                            .filter(track -> track.title() != null && !track.title().isBlank() && track.position() >= 1)
                            .filter(track -> !places.contains(track.position()) && !titles.contains(normalised(track.title())))
                            .concatMap(track -> Flux.fromIterable(track.tunes()).concatMap(tune -> listed(tune, by)).collectList()
                                    .map(listed -> new AddCatalogueTracks.Entry(track.position(), track.title(), listed)))
                            .collectList()
                            .doOnNext(entries -> found.entries = entries);
                })
                .then();
    }

    /** A Tune of a found track matched to the catalogue by its thesession.org id or its name and Dance type, else only listed by name. */
    private Mono<AddCatalogueTrack.Listed> listed(TrackFinding.Tune tune, AccountRef by) {
        Mono<String> id = tune.sourceId() != null
                ? tunes.findOrImport(by, tune.sourceId()).map(found -> found.id())
                : tunes.findByNameAndType(tune.name(), tune.type()).map(found -> found.id());
        return id.map(found -> new AddCatalogueTrack.Listed(tune.name(), found))
                .defaultIfEmpty(new AddCatalogueTrack.Listed(tune.name(), null));
    }

    /**
     * The Tunes the sources know for the place of each Catalogue Track that was on the Album with no Performances, the
     * first source to know them winning. A Track with audio is never asked for.
     */
    private Mono<Void> tunesOfCatalogueTracks(AlbumDTO album, AccountRef by, Run run, Found found) {
        return Flux.fromIterable(album.tracks())
                .filter(track -> Boolean.TRUE.equals(track.catalogue()) && track.albumPosition() != null
                        && (track.performances() == null || track.performances().isEmpty()))
                .concatMap(track -> pipeline.firstAnswer(source -> source.findTunes(album.artist(), album.title(), track.albumPosition())
                                .collectList(), findings -> !findings.isEmpty(), run)
                        .flatMap(answer -> Flux.fromIterable(answer.finding())
                                .concatMap(finding -> tunes.findOrImport(by, finding.sourceId())
                                        .flatMap(tune -> tunes.execute(new FillTune(tune.id(), finding.author(), finding.abc(), finding.key()))
                                                .defaultIfEmpty(tune))
                                        .map(tune -> new AddCatalogueTrack.Listed(tune.name(), tune.id())))
                                .collectList()
                                .filter(listed -> listed.size() == answer.finding().size())
                                .doOnNext(listed -> {
                                    found.tunesFor.add(new AddCatalogueTracks.TunesFor(track.id(), listed));
                                    found.sources.add(answer.source().id());
                                })))
                .then();
    }

    private Mono<AddCatalogueTracks.Result> apply(AlbumDTO album, AccountRef by, Found found) {
        return tracks.execute(new AddCatalogueTracks(album.id(), found.entries, found.tunesFor, !found.filled.isEmpty(), by))
                .flatMap(result -> instruments(album, found).thenReturn(result));
    }

    /**
     * The instruments printed beside the musicians that are the Album's Artist or one of its members (matched by name,
     * ignoring case and whitespace), for those with none; other musicians are neither created nor changed.
     */
    private Mono<Void> instruments(AlbumDTO album, Found found) {
        if (found.instruments.isEmpty()) {
            return Mono.empty();
        }
        return artistService.findArtistById(album.artistId())
                .flatMapMany(artist -> {
                    var names = new ArrayList<String>();
                    names.add(artist.name());
                    artist.members().forEach(member -> names.add(member.name()));
                    return Flux.fromIterable(names).distinct();
                })
                .concatMap(name -> Mono.justOrEmpty(found.instruments.entrySet().stream()
                                .filter(entry -> matches(entry.getKey(), name) && !entry.getValue().isEmpty()).findFirst())
                        .flatMap(entry -> artistService.execute(new ClassifyArtist(name, null, null, null, null, entry.getValue(), null, null,
                                found.instrumentsSource, Set.of()))))
                .then();
    }

    private static boolean matches(String a, String b) {
        return squashed(a).equals(squashed(b));
    }

    private static String squashed(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    /** Lower case with everything but letters and digits removed: ignores case, punctuation and whitespace. */
    private static String normalised(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }
}
