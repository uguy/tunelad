package org.tunelad.playlist.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.track.TrackService;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PlaylistServiceReorderTest {

    private final Playlists playlists = mock(Playlists.class);
    private final TransactionalEvents events = mock(TransactionalEvents.class);
    private final PlaylistService service = new PlaylistService(playlists, mock(TrackService.class), events);
    private final AccountRef account = new AccountRef("account-alice", "Alice Liddell", false);

    @Test
    void refuses_orders_that_are_not_exactly_the_playlist_tracks_without_writing() {
        when(playlists.findOwned(account.id(), "playlist-1"))
                .thenReturn(Mono.just(new org.tunelad.playlist.PlaylistSummary("playlist-1", "Session tunes", null, 2, null)));
        when(playlists.trackIds("playlist-1")).thenReturn(Flux.just("track-1", "track-2"));

        for (var order : List.of(List.of("track-1"), List.of("track-1", "track-1"),
                List.of("track-1", "other"))) {
            StepVerifier.create(service.reorder(account, "playlist-1", order))
                    .expectError(BadRequestException.class)
                    .verify();
        }

        verify(playlists, never()).setPosition(anyString(), anyString(), anyInt());
        verify(playlists, never()).touch(anyString());
        verifyNoInteractions(events);
    }
}
