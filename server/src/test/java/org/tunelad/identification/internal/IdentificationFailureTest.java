package org.tunelad.identification.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.tunelad.identification.IdentificationSource;
import org.tunelad.media.MediaStore;
import org.tunelad.set.SetCatalog;
import org.tunelad.set.SetDTO;
import org.tunelad.track.IdentificationState;
import org.tunelad.track.PerformanceDTO;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.TrackOwner;
import org.tunelad.track.TrackService;
import org.tunelad.track.command.MarkIdentificationFailed;
import org.tunelad.track.command.ProposePerformances;
import org.tunelad.tune.DanceType;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.TuneDTO;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The failure of an Identification is remembered on its Track, and only a re-run clears it. */
class IdentificationFailureTest {

    private final TrackService tracks = mock(TrackService.class);
    private final TuneCatalog tunes = mock(TuneCatalog.class);
    private final MediaStore media = mock(MediaStore.class);
    private final IdentificationSource source = mock(IdentificationSource.class);
    private final IdentificationService service = new IdentificationService(tracks, tunes, media, source,
            mock(SetCatalog.class), new IdentificationProperties("http://sidecar", Duration.ofSeconds(1), 0.5));

    private final TrackDTO withSet = new TrackDTO("t1", "Knees Up", null, null, null, null, new TrackOwner("alice", "Alice"),
            new SetDTO("s1", List.of(new SetDTO.Entry("cooleys", "Cooley's", DanceType.REEL))),
            List.of(new PerformanceDTO(1, "cooleys", "Cooley's", DanceType.REEL, 0, null, null, null, IdentificationState.PENDING)));

    private final TrackDTO withoutSet = new TrackDTO("t1", "Knees Up", null, null, null, null, new TrackOwner("alice", "Alice"),
            null, List.of());

    @BeforeEach
    void setUp() {
        when(media.read("t1")).thenReturn(Flux.empty());
        when(tunes.findAllById(anyCollection())).thenReturn(Flux.just(
                new TuneDTO("cooleys", "Cooley's", List.of(), null, DanceType.REEL, null, 1001, null)));
        when(tracks.execute(any(MarkIdentificationFailed.class))).thenReturn(Mono.empty());
    }

    @Test
    void an_analysis_that_fails_marks_the_track_failed_and_still_fails() {
        when(tracks.findById("t1")).thenReturn(Mono.just(withSet));
        when(source.detect(any(), anyCollection())).thenReturn(Flux.error(new IllegalStateException("analysis service answered 503")));

        StepVerifier.create(service.identify("t1")).expectError(IllegalStateException.class).verify(Duration.ofSeconds(5));

        verify(tracks).execute(new MarkIdentificationFailed("t1", true));
        verify(tracks, never()).execute(any(ProposePerformances.class));
    }

    @Test
    void an_analysis_that_times_out_without_a_set_marks_the_track_failed() {
        when(tracks.findById("t1")).thenReturn(Mono.just(withoutSet));
        when(source.detectAny(any())).thenReturn(Flux.error(new TimeoutException()));

        StepVerifier.create(service.identify("t1")).expectError(TimeoutException.class).verify(Duration.ofSeconds(5));

        verify(tracks).execute(new MarkIdentificationFailed("t1", true));
    }

    @Test
    void an_analysis_that_hears_nothing_is_not_a_failure() {
        when(tracks.findById("t1")).thenReturn(Mono.just(withSet));
        when(source.detect(any(), anyCollection())).thenReturn(Flux.empty());
        when(tracks.execute(any(ProposePerformances.class))).thenReturn(Mono.just(withSet));

        StepVerifier.create(service.identify("t1")).verifyComplete();

        verify(tracks, never()).execute(any(MarkIdentificationFailed.class));
    }

    @Test
    void the_analysis_failure_is_reported_even_when_marking_it_fails() {
        when(tracks.findById("t1")).thenReturn(Mono.just(withSet));
        when(source.detect(any(), anyCollection())).thenReturn(Flux.error(new IllegalStateException("down")));
        when(tracks.execute(any(MarkIdentificationFailed.class))).thenReturn(Mono.error(new RuntimeException("database down")));

        StepVerifier.create(service.identify("t1"))
                .expectErrorMessage("down")
                .verify(Duration.ofSeconds(5));
    }

    @Test
    void a_rerun_clears_the_failure() {
        StepVerifier.create(service.clearFailure("t1")).verifyComplete();

        verify(tracks).execute(new MarkIdentificationFailed("t1", false));
    }
}
