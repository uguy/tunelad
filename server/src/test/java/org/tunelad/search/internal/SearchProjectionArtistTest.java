package org.tunelad.search.internal;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.tunelad.infrastructure.Origin;
import org.tunelad.search.event.TrackIndexed;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.event.ArtistChanged;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A renamed Artist's copies in the search read model follow its new name: no database, no Spring. */
class SearchProjectionArtistTest {

    private final SearchTracks tracks = mock(SearchTracks.class);
    private final SearchAlbums albums = mock(SearchAlbums.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final SearchProjection projection = new SearchProjection(tracks, albums, events);

    private static ArtistChanged changed(String name) {
        return new ArtistChanged(new ArtistDTO("lunasa", name, null, null, List.of(), List.of(), null, null, List.of(), null, null, null,
                Map.of(), 2, 1, 0), Origin.ACCOUNT);
    }

    @Test
    void the_copies_take_the_new_name_and_each_changed_track_is_announced() {
        when(tracks.renameArtist("lunasa", "Lúnasa")).thenReturn(Flux.just("t1", "t2"));
        when(albums.renameArtist("lunasa", "Lúnasa")).thenReturn(Mono.just(1L));

        projection.on(changed("Lúnasa"));

        verify(albums).renameArtist("lunasa", "Lúnasa");
        verify(events).publishEvent(new TrackIndexed("t1"));
        verify(events).publishEvent(new TrackIndexed("t2"));
    }

    @Test
    void a_change_that_keeps_the_name_announces_nothing() {
        when(tracks.renameArtist("lunasa", "Lunasa")).thenReturn(Flux.empty());
        when(albums.renameArtist("lunasa", "Lunasa")).thenReturn(Mono.just(0L));

        projection.on(changed("Lunasa"));

        verify(events, never()).publishEvent(any(Object.class));
    }
}
