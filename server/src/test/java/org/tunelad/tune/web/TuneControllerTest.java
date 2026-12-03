package org.tunelad.tune.web;

import org.junit.jupiter.api.Test;
import org.tunelad.account.CurrentAccount;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.tune.internal.TuneDumpImport;
import org.tunelad.tune.internal.TuneService;
import reactor.test.StepVerifier;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class TuneControllerTest {

    private final TuneService tunes = mock(TuneService.class);
    private final TuneDumpImport dumpImport = mock(TuneDumpImport.class);
    private final CurrentAccount currentAccount = mock(CurrentAccount.class);
    private final TuneController controller = new TuneController(tunes, dumpImport, currentAccount);

    @Test
    void rejects_page_limits_outside_the_inclusive_range_before_querying() {
        StepVerifier.create(controller.list(null, null, 0, null))
                .expectError(BadRequestException.class)
                .verify();
        StepVerifier.create(controller.list(null, null, 101, null))
                .expectError(BadRequestException.class)
                .verify();

        verifyNoInteractions(tunes, dumpImport, currentAccount);
    }
}
