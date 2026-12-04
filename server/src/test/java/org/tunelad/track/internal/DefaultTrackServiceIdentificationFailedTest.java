package org.tunelad.track.internal;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.ReactiveTransactionManager;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.media.MediaStore;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.command.MarkIdentificationFailed;
import org.tunelad.track.event.TrackUpdated;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A failed Identification is announced like any change of its Track, and only when the marker changed. */
class DefaultTrackServiceIdentificationFailedTest {

    private final Tracks tracks = mock(Tracks.class);
    private final Artists artists = mock(Artists.class);
    private final TransactionalEvents events = mock(TransactionalEvents.class);
    private final DefaultTrackService service = new DefaultTrackService(new TrackMapper(), tracks, artists, mock(Albums.class),
            new DefaultArtistService(artists, events, mock(org.tunelad.media.CoverStore.class), mock(Albums.class), tracks,
                    new TrackMapper(), new AlbumMapper(), mock(org.tunelad.tune.TuneCatalog.class)),
            new AlbumMapper(), mock(MediaStore.class), mock(org.tunelad.set.SetCatalog.class), events,
            mock(ReactiveTransactionManager.class));

    private static Track failed() {
        var track = new Track();
        track.setId("t1");
        track.setTitle("Knees Up");
        track.setIdentificationFailed(true);
        track.setPerformances(new java.util.ArrayList<>(List.of()));
        return track;
    }

    @Test
    void a_change_returns_and_announces_the_track() {
        when(tracks.markIdentificationFailed("t1", true)).thenReturn(Mono.just(true));
        when(tracks.findById("t1")).thenReturn(Mono.just(failed()));
        when(events.publish(any())).thenReturn(Mono.empty());

        StepVerifier.create(service.execute(new MarkIdentificationFailed("t1", true)))
                .assertNext(track -> assertThat(track.identificationFailed()).isTrue())
                .verifyComplete();

        verify(events).publish(any(TrackUpdated.class));
    }

    @Test
    void no_change_announces_nothing() {
        when(tracks.markIdentificationFailed("t1", false)).thenReturn(Mono.just(false));

        StepVerifier.create(service.execute(new MarkIdentificationFailed("t1", false))).verifyComplete();

        verify(tracks, never()).findById(any());
        verify(events, never()).publish(any());
    }

    @Test
    void the_marker_reaches_the_resource() {
        assertThat(new TrackMapper().toDto(failed()).identificationFailed()).isTrue();
        assertThat(new TrackDTO("t2", "x", null, null, null, null, null, null, List.of()).identificationFailed()).isFalse();
    }
}
