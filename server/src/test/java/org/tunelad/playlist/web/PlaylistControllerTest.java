package org.tunelad.playlist.web;

import org.junit.jupiter.api.Test;
import org.tunelad.account.AccountRef;
import org.tunelad.account.CurrentAccount;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.playlist.internal.PlaylistService;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PlaylistControllerTest {

    private final PlaylistService playlists = mock(PlaylistService.class);
    private final CurrentAccount currentAccount = mock(CurrentAccount.class);
    private final PlaylistController controller = new PlaylistController(playlists, currentAccount);

    @Test
    void rejects_page_limits_outside_the_inclusive_range_before_querying() {
        when(currentAccount.get()).thenReturn(Mono.just(new AccountRef("account-alice", "Alice Liddell", false)));

        StepVerifier.create(controller.list(0, null))
                .expectError(BadRequestException.class)
                .verify();
        StepVerifier.create(controller.list(101, null))
                .expectError(BadRequestException.class)
                .verify();

        verify(currentAccount, org.mockito.Mockito.times(2)).get();
        verifyNoInteractions(playlists);
    }
}
