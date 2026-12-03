package org.tunelad.set.web;

import org.junit.jupiter.api.Test;
import org.tunelad.account.CurrentAccount;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.set.internal.SetService;
import reactor.test.StepVerifier;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class SetControllerTest {

    private final SetService sets = mock(SetService.class);
    private final CurrentAccount currentAccount = mock(CurrentAccount.class);
    private final SetController controller = new SetController(sets, currentAccount);

    @Test
    void rejects_page_limits_outside_the_inclusive_range_before_querying() {
        StepVerifier.create(controller.list(null, 0, null))
                .expectError(BadRequestException.class)
                .verify();
        StepVerifier.create(controller.list(null, 101, null))
                .expectError(BadRequestException.class)
                .verify();

        verifyNoInteractions(sets, currentAccount);
    }
}
