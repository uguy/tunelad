package org.tunelad.enrichment.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.tunelad.media.CoverStore;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.TrackService;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillAlbum;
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

    private final CoverFetcher covers;

    private final CoverStore coverStore;

    private final Duration timeout;

    @Autowired
    EnrichmentPipeline(ObjectProvider<EnrichmentSource> available, TrackService tracks, CoverFetcher covers,
                       CoverStore coverStore, EnrichmentProperties properties) {
        this(ordered(available.orderedStream().toList(), properties.sources()), tracks, covers, coverStore, properties.timeout());
    }

    EnrichmentPipeline(List<EnrichmentSource> sources, TrackService tracks, CoverFetcher covers, CoverStore coverStore,
                       Duration timeout) {
        this.sources = List.copyOf(sources);
        this.tracks = tracks;
        this.covers = covers;
        this.coverStore = coverStore;
        this.timeout = timeout;
    }

    /** The sources whose id is configured, in the configured order; an unknown id is logged and ignored. */
    private static List<EnrichmentSource> ordered(List<EnrichmentSource> available, List<String> ids) {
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
                .onErrorResume(error -> logged("artist of track " + track.id(), error));
    }

    /** A Session recording is never given an Album, so none is searched; neither is a Track on no stored Album. */
    private Mono<Void> album(TrackDTO track) {
        var title = track.album();
        if (track.sessionRecording() || track.albumId() == null || title == null || title.isBlank()) {
            return Mono.empty();
        }
        return firstAnswer(source -> source.findAlbum(track.artist(), title), finding -> !finding.isEmpty())
                // The date is stored first: the Album it answers with says whether its cover may be replaced
                .flatMap(answer -> tracks.execute(new FillAlbum(track.albumId(), null, null, null, answer.finding().releaseDate(),
                                answer.source().id(), outranked(answer.source())))
                        .flatMap(album -> cover(album, answer)))
                .then();
    }

    /**
     * Copies the found cover into the app and gives the Album the app's URL for it, never the source's. Only when the
     * Album has no cover, or one found by a lower-priority source: a declared cover, or one a higher-priority source
     * found, is neither downloaded nor overwritten. A cover that cannot be copied is left out, the Album keeps what
     * it has.
     */
    private Mono<Void> cover(AlbumDTO album, Answer<AlbumFinding> answer) {
        var cover = answer.finding().cover();
        var outranked = outranked(answer.source());
        var replaceable = album.coverUrl() == null || (album.coverSource() != null && outranked.contains(album.coverSource()));
        if (cover == null || !replaceable) {
            return Mono.empty();
        }
        return covers.fetch(cover)
                .flatMap(image -> coverStore.store(album.id(), image.bytes(), image.contentType())
                        .then(Mono.defer(() -> tracks.execute(new FillAlbum(album.id(), null, null, APP_COVER.formatted(album.id()), null,
                                answer.source().id(), outranked)))))
                .then();
    }

    private Mono<Void> artist(TrackDTO track) {
        var name = track.artist();
        if (name == null || name.isBlank()) {
            return Mono.empty();
        }
        return firstAnswer(source -> source.findArtist(name), finding -> !finding.isEmpty())
                .flatMap(answer -> tracks.execute(new ClassifyArtist(name, answer.finding().kind(), answer.finding().members(),
                        answer.source().id(), outranked(answer.source()))))
                .then();
    }

    private record Answer<T>(EnrichmentSource source, T finding) {
    }

    /** The first non-empty answer, asking the sources one after the other and only until one answers. */
    private <T> Mono<Answer<T>> firstAnswer(Function<EnrichmentSource, Mono<T>> lookup, Predicate<T> nonEmpty) {
        return Flux.fromIterable(sources)
                .concatMap(source -> Mono.defer(() -> lookup.apply(source))
                        .timeout(timeout)
                        .filter(nonEmpty)
                        .map(finding -> new Answer<>(source, finding))
                        .onErrorResume(error -> {
                            log.warn("Enrichment source '{}' skipped: {}", source.id(), error.toString());
                            return Mono.empty();
                        }))
                .next();
    }

    /** The ids of the sources after this one: what this one finds may replace what they found. */
    private java.util.Set<String> outranked(EnrichmentSource source) {
        return sources.subList(sources.indexOf(source) + 1, sources.size()).stream()
                .map(EnrichmentSource::id).collect(Collectors.toSet());
    }

    private static Mono<Void> logged(String what, Throwable error) {
        log.warn("Enrichment of the {} failed: {}", what, error.toString());
        return Mono.empty();
    }
}
