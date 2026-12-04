package org.tunelad.enrichment.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.ArtistService;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillArtistPhoto;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

/**
 * Enriches an Artist on request (design D14, D18, D24): the sources are asked in order for what the Artist still lacks
 * (kind, members with their years, origin, active-since year, instruments, website, photo), each answer filling only
 * empty details or ones found by a lower-priority source, then for a short bio: the extract of its Wikipedia article, else
 * a generated one. A declared value is never changed. The photo is copied into the app after the checks of an upload.
 * The whole request runs under {@code tunelad.enrichment.on-request-timeout}; sources still running then count as unreachable.
 */
@Slf4j
@Component
public class ArtistEnrichment {

    /** The generated bio's source, which any other bio replaces and which is written again when the details change. */
    static final String GENERATED = "generated";

    /** What a request answers: the Artist as it now is, what this run filled and the sources that could not be reached. */
    public record Result(ArtistDTO artist, List<String> filled, List<String> unreachable) {
    }

    private static final List<String> DETAILS = List.of("origin", "activeSince", "instruments", "website", "photo", "bio");

    private final ArtistService artistService;

    private final EnrichmentPipeline pipeline;

    private final CoverFetcher covers;

    private final InFlight inFlight;

    private final Duration deadline;

    ArtistEnrichment(ArtistService artistService, EnrichmentPipeline pipeline, CoverFetcher covers, InFlight inFlight, EnrichmentProperties properties) {
        this.artistService = artistService;
        this.pipeline = pipeline;
        this.covers = covers;
        this.inFlight = inFlight;
        this.deadline = properties.onRequestTimeout();
    }

    /** Searches for the Artist and stores what is found. Fails with 404 for an unknown Artist and 409 for one already being searched. */
    public Mono<Result> enrich(String id) {
        return artistService.findArtistById(id)
                .switchIfEmpty(Mono.error(() -> new NotFoundException("No artist " + id)))
                .flatMap(before -> inFlight.guard("artist:" + id, () -> run(before)));
    }

    private static final class State {
        String article;
        boolean complete;
    }

    private Mono<Result> run(ArtistDTO before) {
        var run = new Run();
        var state = new State();
        return search(before, run, state)
                .timeout(deadline)
                .onErrorResume(TimeoutException.class, timeout -> {
                    log.warn("Searching artist {} stopped at the deadline of {}", before.id(), deadline);
                    return Mono.empty();
                })
                .onErrorResume(error -> {
                    log.warn("Searching artist {} failed: {}", before.id(), error.toString());
                    return Mono.empty();
                })
                .then(Mono.defer(() -> artistService.findArtistById(before.id())))
                .map(after -> new Result(after, filled(before, after), state.complete ? run.unreachable() : run.unreachableAtDeadline()));
    }

    private Mono<Void> search(ArtistDTO before, Run run, State state) {
        return Flux.fromIterable(pipeline.sources())
                // Nothing left to ask for once the details are all there
                .concatMap(source -> artistService.findArtistById(before.id()).filter(current -> !complete(current))
                        .flatMap(current -> pipeline.ask(source, s -> s.findArtist(current.name()), run)
                                .filter(finding -> !finding.isEmpty())
                                .flatMap(finding -> store(current, source, finding, state))))
                .then(Mono.defer(() -> bio(before.id(), run, state)))
                .doOnSuccess(done -> state.complete = true);
    }

    private static boolean complete(ArtistDTO artist) {
        return artist.kind() != null && artist.origin() != null && artist.activeSince() != null && !artist.instruments().isEmpty()
                && artist.website() != null && artist.photoUrl() != null && (artist.kind() != ArtistKind.BAND || !artist.members().isEmpty());
    }

    private Mono<Void> store(ArtistDTO artist, EnrichmentSource source, ArtistFinding finding, State state) {
        if (state.article == null) {
            state.article = finding.wikipediaTitle();
        }
        var outranks = pipeline.outranked(source);
        var years = finding.memberYears().entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                entry -> new ClassifyArtist.Years(entry.getValue().from(), entry.getValue().until()), (first, second) -> first));
        return artistService.execute(new ClassifyArtist(artist.name(), finding.kind(), finding.members(), finding.origin(), finding.activeSince(),
                        finding.instruments(), null, null, finding.website() == null ? null : finding.website().toString(), years,
                        source.id(), outranks))
                .flatMap(current -> photo(current, source, finding, outranks))
                .onErrorResume(error -> {
                    log.warn("Storing what '{}' found for artist {} failed: {}", source.id(), artist.id(), error.toString());
                    return Mono.empty();
                });
    }

    /** Copies the photo only when the Artist has none or one found by a lower-priority source: nothing is downloaded otherwise. */
    private Mono<Void> photo(ArtistDTO artist, EnrichmentSource source, ArtistFinding finding, Set<String> outranks) {
        var held = artist.detailSources().get("photo");
        if (finding.photo() == null || artist.photoUrl() != null && !outranks.contains(held)) {
            return Mono.empty();
        }
        return covers.fetch(finding.photo())
                .flatMap(image -> artistService.execute(new FillArtistPhoto(artist.name(), image.bytes(), source.id(), outranks)))
                .then();
    }

    /**
     * The short bio, unless one an Account or an article wrote is there: the extract of the Wikipedia article a source
     * linked (else one a source finds by name), else a sentence or two generated from the details as they now are. A
     * generated bio is replaced by an extract, and written again when the details it states changed.
     */
    private Mono<Void> bio(String id, Run run, State state) {
        return artistService.findArtistById(id)
                .filter(artist -> artist.bio() == null || GENERATED.equals(artist.detailSources().get("bio")))
                .flatMap(artist -> pipeline.firstAnswer(source -> source.findBio(artist.name(), state.article), found -> found != null, run)
                        .flatMap(answer -> artistService.execute(new ClassifyArtist(artist.name(), null, null, null, null, null,
                                answer.finding().text(), answer.finding().url().toString(), null, null, answer.source().id(), Set.of(GENERATED))))
                        .switchIfEmpty(Mono.defer(() -> generated(id))))
                .then();
    }

    private Mono<ArtistDTO> generated(String id) {
        return artistService.findArtistById(id)
                .flatMap(artist -> Mono.justOrEmpty(ArtistBios.generate(artist))
                        .flatMap(text -> artistService.execute(new ClassifyArtist(artist.name(), null, null, null, null, null, text, null, null, null,
                                GENERATED, Set.of(GENERATED)))));
    }

    /** What this run filled, by name: the kind, the members and the details that are new, or now found by another source. */
    private static List<String> filled(ArtistDTO before, ArtistDTO after) {
        var filled = new ArrayList<String>();
        if (after.kind() != null && !declared(after.kindSource()) && (before.kind() == null || !Objects.equals(before.kindSource(), after.kindSource()))) {
            filled.add("kind");
        }
        if (!after.members().isEmpty() && !after.members().equals(before.members())) {
            filled.add("members");
        }
        for (var detail : DETAILS) {
            var now = after.detailSources().get(detail);
            if (now != null && !declared(now) && (!now.equals(before.detailSources().get(detail))
                    || detail.equals("bio") && !Objects.equals(before.bio(), after.bio()))) {
                filled.add(detail);
            }
        }
        return List.copyOf(filled);
    }

    private static boolean declared(String source) {
        return source == null || source.equals("declared");
    }
}
