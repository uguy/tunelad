package org.tunelad.tune.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.infrastructure.Origin;
import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.tune.DanceType;
import org.tunelad.tune.TuneDTO;
import org.tunelad.tune.event.TuneChanged;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TuneServiceCreateTest {

    private final Tunes tunes = mock(Tunes.class);
    private final TransactionalEvents events = mock(TransactionalEvents.class);
    private final TuneService service = new TuneService(tunes, mock(TuneSource.class), events);
    private final AccountRef account = new AccountRef("account-alice", "Alice Liddell", false);

    @Test
    void rejects_missing_name_or_dance_type_without_inserting() {
        var noName = new TuneDTO(null, null, null, null, DanceType.JIG, null, null, null);
        var blankName = new TuneDTO(null, "  ", null, null, DanceType.JIG, null, null, null);
        var noDanceType = new TuneDTO(null, "The Kesh", null, null, null, null, null, null);

        assertRejected(noName);
        assertRejected(blankName);
        assertRejected(noDanceType);

        verifyNoInteractions(tunes, events);
    }

    @Test
    void trims_values_and_discards_blank_or_duplicate_aliases() {
        var input = new TuneDTO("ignored", " The Kesh ", Arrays.asList("Kesh Jig", " ", "Kesh Jig", " Cooley "),
                "  ", DanceType.JIG, " G ", 27, " X:1 ");
        var expectedToInsert = new TuneDTO(null, "The Kesh", List.of("Kesh Jig", "Cooley"), null, DanceType.JIG,
                "G", null, "X:1");
        var created = new TuneDTO("tune-1", "The Kesh", List.of("Kesh Jig", "Cooley"), null, DanceType.JIG,
                "G", null, "X:1");
        when(tunes.insert(any(TuneDTO.class), eq(account.id()))).thenReturn(Mono.just(created));
        when(events.publish(any())).thenReturn(Mono.empty());

        StepVerifier.create(service.create(account, input))
                .expectNext(created)
                .verifyComplete();

        var inserted = org.mockito.ArgumentCaptor.forClass(TuneDTO.class);
        verify(tunes).insert(inserted.capture(), eq(account.id()));
        assertThat(inserted.getValue()).isEqualTo(expectedToInsert);
        verify(events).publish(new TuneChanged("tune-1", Origin.ACCOUNT));
    }

    private void assertRejected(TuneDTO input) {
        StepVerifier.create(service.create(account, input))
                .expectError(BadRequestException.class)
                .verify();
        verify(tunes, never()).insert(any(TuneDTO.class), any());
    }
}
