package org.tunelad.enrichment.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.TuneDTO;
import org.tunelad.tune.command.FillTune;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;

/**
 * Enriches a Tune on request: its empty author, Reference transcription and usual key. The sources that know Tunes
 * (thesession.org by the Tune's id, or by a single match on name and Dance type) are asked in order, then, for a key still
 * missing, those that give one (irishtune.info's tune search). A source with no single match counts as unknown, and a value
 * that is there is never replaced, whoever provided it. The whole request runs under
 * {@code tunelad.enrichment.on-request-timeout}.
 */
@Slf4j
@Component
public class TuneEnrichment {

    /**
     * What a request answers.
     *
     * @param tune        the Tune as it now is
     * @param filled      what this run filled: {@code author}, {@code abc} and {@code key}
     * @param sources     the source of each value filled
     * @param unreachable the sources that could not be reached
     */
    public record Result(TuneDTO tune, List<String> filled, Map<String, String> sources, List<String> unreachable) {
    }

    private final TuneCatalog tunes;

    private final EnrichmentPipeline pipeline;

    private final InFlight inFlight;

    private final Duration deadline;

    TuneEnrichment(TuneCatalog tunes, EnrichmentPipeline pipeline, InFlight inFlight, EnrichmentProperties properties) {
        this.tunes = tunes;
        this.pipeline = pipeline;
        this.inFlight = inFlight;
        this.deadline = properties.onRequestTimeout();
    }

    /** Searches for the Tune and fills its gaps. Fails with 404 for an unknown Tune and 409 for one already being searched. */
    public Mono<Result> enrich(String id) {
        return current(id)
                .switchIfEmpty(Mono.error(() -> new NotFoundException("No tune found for id: " + id)))
                .flatMap(before -> inFlight.guard("tune:" + id, () -> run(before)));
    }

    private Mono<TuneDTO> current(String id) {
        return tunes.findAllById(List.of(id)).next();
    }

    private Mono<Result> run(TuneDTO before) {
        var run = new Run();
        var sources = new LinkedHashMap<String, String>();
        var complete = new boolean[1];
        return search(before, run, sources)
                .timeout(deadline)
                .onErrorResume(TimeoutException.class, timeout -> {
                    log.warn("Searching tune {} stopped at the deadline of {}", before.id(), deadline);
                    return Mono.empty();
                })
                .doOnSuccess(done -> complete[0] = true)
                .onErrorResume(error -> {
                    log.warn("Searching tune {} failed: {}", before.id(), error.toString());
                    return Mono.empty();
                })
                .then(Mono.defer(() -> current(before.id())))
                .map(after -> new Result(after, List.copyOf(sources.keySet()), Map.copyOf(sources),
                        complete[0] ? run.unreachable() : run.unreachableAtDeadline()));
    }

    private Mono<Void> search(TuneDTO before, Run run, Map<String, String> filledBy) {
        return Flux.fromIterable(pipeline.sources())
                .concatMap(source -> current(before.id()).filter(TuneEnrichment::lacks)
                        .flatMap(tune -> pipeline.ask(source, s -> s.findTune(tune.sourceId(), tune.name(), tune.danceType()), run)
                                .flatMap(finding -> fill(tune, new FillTune(tune.id(), finding.author(), finding.abc(), finding.key()), source, filledBy))))
                .thenMany(Flux.fromIterable(pipeline.sources()))
                .concatMap(source -> current(before.id()).filter(tune -> blank(tune.key()))
                        .flatMap(tune -> pipeline.ask(source, s -> s.findKey(tune.name(), tune.danceType()), run)
                                .flatMap(key -> fill(tune, new FillTune(tune.id(), null, null, key), source, filledBy))))
                .then();
    }

    /** Stores the finding and records which values it filled, as those empty before and there after. */
    private Mono<TuneDTO> fill(TuneDTO tune, FillTune finding, EnrichmentSource source, Map<String, String> filledBy) {
        return tunes.execute(finding).doOnNext(after -> {
            var names = new ArrayList<String>();
            if (blank(tune.author()) && !blank(after.author())) names.add("author");
            if (blank(tune.abc()) && !blank(after.abc())) names.add("abc");
            if (blank(tune.key()) && !blank(after.key())) names.add("key");
            names.forEach(name -> filledBy.put(name, source.id()));
        });
    }

    private static boolean lacks(TuneDTO tune) {
        return blank(tune.author()) || blank(tune.abc()) || blank(tune.key());
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
