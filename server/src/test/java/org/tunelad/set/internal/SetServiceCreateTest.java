package org.tunelad.set.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.tune.TuneCatalog;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import reactor.test.publisher.PublisherProbe;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SetServiceCreateTest {

    private final Sets sets = mock(Sets.class);
    private final TuneCatalog tunes = mock(TuneCatalog.class);
    private final TransactionalEvents events = mock(TransactionalEvents.class);
    private final SetService service = new SetService(sets, tunes, events);
    private final AccountRef account = new AccountRef("account-alice", "Alice Liddell", false);

    @Test
    void rejects_invalid_lists_before_looking_up_tunes() {
        assertRejected(null);
        assertRejected(List.of());
        assertRejected(Collections.nCopies(SetService.MAX_TUNES + 1, "tune-1"));
        assertRejected(List.of(" "));
        assertRejected(Arrays.asList("tune-1", null));

        verifyNoInteractions(sets, tunes, events);
    }

    @Test
    void rejects_unknown_tunes_before_inserting_a_set() {
        var insertion = PublisherProbe.of(Mono.just(true));
        when(tunes.findAllById(List.of("missing"))).thenReturn(Flux.empty());
        when(sets.insert(List.of("missing"), account.id())).thenReturn(insertion.mono());

        StepVerifier.create(service.create(account, List.of("missing")))
                .expectError(BadRequestException.class)
                .verify();

        verify(tunes).findAllById(List.of("missing"));
        verify(sets).insert(List.of("missing"), account.id());
        insertion.assertWasNotSubscribed();
        verifyNoInteractions(events);
    }

    private void assertRejected(List<String> tuneIds) {
        StepVerifier.create(service.create(account, tuneIds))
                .expectError(BadRequestException.class)
                .verify();
    }
}
