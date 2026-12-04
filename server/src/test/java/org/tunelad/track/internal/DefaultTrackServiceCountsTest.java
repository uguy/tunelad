package org.tunelad.track.internal;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.ReactiveTransactionManager;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.media.MediaStore;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The batch counts of Tracks per Tune and per Set: zero fill, deduplication and the cap on ids. */
class DefaultTrackServiceCountsTest {

    private final Tracks tracks = mock(Tracks.class);
    private final Artists artists = mock(Artists.class);
    private final TransactionalEvents events = mock(TransactionalEvents.class);
    private final DefaultTrackService service = new DefaultTrackService(new TrackMapper(), tracks, artists, mock(Albums.class),
            new DefaultArtistService(artists, events, mock(org.tunelad.media.CoverStore.class), mock(Albums.class), tracks,
                    new TrackMapper(), new AlbumMapper(), mock(org.tunelad.tune.TuneCatalog.class)),
            new AlbumMapper(), mock(MediaStore.class), mock(org.tunelad.set.SetCatalog.class), events,
            mock(ReactiveTransactionManager.class));

    @Test
    void no_id_gives_an_empty_object_without_a_query() {
        StepVerifier.create(service.countTracksByTunes(List.of())).assertNext(m -> assertThat(m).isEmpty()).verifyComplete();
        StepVerifier.create(service.countTracksBySets(List.of())).assertNext(m -> assertThat(m).isEmpty()).verifyComplete();
        verifyNoInteractions(tracks);
    }

    @Test
    void an_id_with_no_track_counts_zero() {
        when(tracks.countTracksByTune(any())).thenReturn(Mono.just(Map.of("a", 3L)));

        StepVerifier.create(service.countTracksByTunes(List.of("a", "b", "a")))
                .assertNext(m -> assertThat(m).containsOnlyKeys("a", "b").containsEntry("a", 3L).containsEntry("b", 0L))
                .verifyComplete();
        verify(tracks).countTracksByTune(List.of("a", "b").stream().collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new)));
    }

    @Test
    void sets_are_counted_the_same_way() {
        when(tracks.countTracksBySet(any())).thenReturn(Mono.just(Map.of("s1", 2L)));

        StepVerifier.create(service.countTracksBySets(List.of("s1", "s2")))
                .assertNext(m -> assertThat(m).containsEntry("s1", 2L).containsEntry("s2", 0L))
                .verifyComplete();
    }

    @Test
    void more_than_the_cap_is_a_bad_request() {
        var ids = new ArrayList<String>();
        for (int i = 0; i <= TrackServiceCap.MAX; i++) ids.add("id" + i);

        StepVerifier.create(service.countTracksByTunes(ids)).expectError(BadRequestException.class).verify();
        StepVerifier.create(service.countTracksBySets(ids)).expectError(BadRequestException.class).verify();
        verifyNoInteractions(tracks);
    }

    @Test
    void exactly_the_cap_is_accepted() {
        var ids = new ArrayList<String>();
        for (int i = 0; i < TrackServiceCap.MAX; i++) ids.add("id" + i);
        when(tracks.countTracksByTune(any())).thenReturn(Mono.just(Map.of()));

        StepVerifier.create(service.countTracksByTunes(ids)).assertNext(m -> assertThat(m).hasSize(100)).verifyComplete();
    }

    private interface TrackServiceCap {
        int MAX = org.tunelad.track.TrackService.MAX_COUNTED_IDS;
    }
}
