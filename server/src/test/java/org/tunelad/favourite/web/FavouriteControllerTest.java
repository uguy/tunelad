package org.tunelad.favourite.web;

import org.junit.jupiter.api.Test;
import org.tunelad.account.CurrentAccount;
import org.tunelad.favourite.internal.FavouriteService;
import org.tunelad.infrastructure.BadRequestException;
import reactor.test.StepVerifier;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class FavouriteControllerTest {

    private final FavouriteService favourites = mock(FavouriteService.class);
    private final CurrentAccount currentAccount = mock(CurrentAccount.class);
    private final FavouriteController controller = new FavouriteController(favourites, currentAccount);

    @Test
    void rejects_page_limits_before_loading_the_account_or_favourites() {
        StepVerifier.create(controller.list(0, null))
                .expectError(BadRequestException.class)
                .verify();
        StepVerifier.create(controller.list(101, null))
                .expectError(BadRequestException.class)
                .verify();

        verifyNoInteractions(favourites, currentAccount);
    }
}
