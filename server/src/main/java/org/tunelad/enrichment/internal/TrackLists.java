package org.tunelad.enrichment.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The track list of an Album and the Tunes of its tracks, from the configured sources. The list comes from the first
 * source, in the configured order, that has one; lists are never merged. When that list gives no Tunes, they come from
 * the first of thesession.org and irishtune.info (another source than the one that gave the list) whose own list for the
 * Album has the same number of tracks, matched by position; when the numbers differ the tracks have no Tunes rather than
 * a guess. A source that fails or does not answer in time is skipped and reported as unreachable.
 */
@Slf4j
@Component
class TrackLists {

    /** The sources that list Tunes, which give a list of titles its Tunes. */
    private static final List<String> TUNE_SOURCES = List.of(ThesessionRecordingSource.ID, IrishtuneSource.ID);

    private final List<EnrichmentSource> sources;

    private final Duration timeout;

    /**
     * The track list found.
     *
     * @param source      the id of the source of the list, and of its titles
     * @param tracks      the tracks in order, with their Tunes
     * @param tunesSource the id of the source of the Tunes, null when no track has one
     * @param unreachable the ids of the sources that failed before the list was found
     */
    record Found(String source, List<TrackFinding> tracks, String tunesSource, List<String> unreachable) {
    }

    @Autowired
    TrackLists(ObjectProvider<EnrichmentSource> available, EnrichmentProperties properties) {
        this(EnrichmentPipeline.ordered(available.orderedStream().toList(), properties.sources()), properties.timeout());
    }

    TrackLists(List<EnrichmentSource> sources, Duration timeout) {
        this.sources = List.copyOf(sources);
        this.timeout = timeout;
    }

    /** The track list of the Album, with its Tunes; empty when no source has one. Never fails. */
    Mono<Found> find(String artist, String album) {
        return find(artist, album, new Run());
    }

    /** Like {@link #find(String, String)}, telling the run which sources are asked and which failed. */
    Mono<Found> find(String artist, String album, Run run) {
        return Mono.defer(() -> Flux.fromIterable(sources)
                .concatMap(source -> list(source, artist, album, run).map(tracks -> new Listed(source, tracks)))
                .next()
                .flatMap(listed -> tunes(listed, artist, album, run)));
    }

    private record Listed(EnrichmentSource source, List<TrackFinding> tracks) {
    }

    private Mono<List<TrackFinding>> list(EnrichmentSource source, String artist, String album, Run run) {
        return Mono.defer(() -> source.findTrackList(artist, album).collectList())
                .doOnSubscribe(subscription -> run.started(source.id()))
                .timeout(timeout)
                .doOnSuccess(tracks -> run.finished(source.id()))
                .filter(tracks -> !tracks.isEmpty())
                .onErrorResume(error -> {
                    log.warn("Enrichment source '{}' skipped for the track list: {}", source.id(), error.toString());
                    run.failed(source.id());
                    return Mono.empty();
                });
    }

    private Mono<Found> tunes(Listed listed, String artist, String album, Run run) {
        var own = listed.tracks().stream().anyMatch(track -> !track.tunes().isEmpty());
        if (own) {
            return Mono.just(new Found(listed.source().id(), listed.tracks(), listed.source().id(), run.unreachable()));
        }
        return Flux.fromIterable(sources)
                .filter(source -> TUNE_SOURCES.contains(source.id()) && source != listed.source())
                .concatMap(source -> list(source, artist, album, run)
                        .filter(tracks -> tracks.size() == listed.tracks().size() && tracks.stream().anyMatch(track -> !track.tunes().isEmpty()))
                        .map(tracks -> new Listed(source, tracks)))
                .next()
                .map(donor -> {
                    Map<Integer, TrackFinding> byPosition = donor.tracks().stream()
                            .collect(Collectors.toMap(TrackFinding::position, Function.identity(), (first, second) -> first));
                    var merged = listed.tracks().stream().map(track -> Optional.ofNullable(byPosition.get(track.position()))
                            .map(match -> new TrackFinding(track.position(), track.title(), match.tunes())).orElse(track)).toList();
                    return new Found(listed.source().id(), merged, donor.source().id(), run.unreachable());
                })
                .defaultIfEmpty(new Found(listed.source().id(), listed.tracks(), null, run.unreachable()));
    }
}
