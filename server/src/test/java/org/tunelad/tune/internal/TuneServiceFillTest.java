package org.tunelad.tune.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.infrastructure.Origin;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.tune.DanceType;
import org.tunelad.tune.TuneDTO;
import org.tunelad.tune.command.FillTune;
import org.tunelad.tune.event.TuneChanged;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TuneServiceFillTest {

    private final Tunes tunes = mock(Tunes.class);
    private final TransactionalEvents events = mock(TransactionalEvents.class);
    private final TuneService service = new TuneService(tunes, mock(TuneSource.class), events);
    private final TuneDTO tune = new TuneDTO("tune-1", "The Kesh", List.of(), null, DanceType.JIG, null, null, null);

    @Test
    void blank_findings_only_read_the_tune() {
        when(tunes.findById(tune.id())).thenReturn(Mono.just(tune));

        StepVerifier.create(service.execute(new FillTune(tune.id(), " ", null, "\t")))
                .expectNext(tune)
                .verifyComplete();

        verify(tunes).findById(tune.id());
        verify(tunes, never()).fillGaps(tune.id(), null, null, null);
        verifyNoInteractions(events);
    }

    @Test
    void trims_findings_and_announces_an_updated_tune() {
        var filled = new TuneDTO(tune.id(), tune.name(), tune.aliases(), "Trad.", tune.danceType(),
                "Edorian", null, "X:1");
        when(tunes.fillGaps(tune.id(), "Trad.", "X:1", "Edorian")).thenReturn(Mono.just(filled));
        when(events.publish(new TuneChanged(tune.id(), Origin.ENRICHMENT))).thenReturn(Mono.empty());

        StepVerifier.create(service.execute(new FillTune(tune.id(), " Trad. ", " X:1 ", " Edorian ")))
                .expectNext(filled)
                .verifyComplete();

        verify(tunes).fillGaps(tune.id(), "Trad.", "X:1", "Edorian");
        verify(events).publish(new TuneChanged(tune.id(), Origin.ENRICHMENT));
    }

    @Test
    void missing_tune_after_a_no_op_stays_empty() {
        when(tunes.fillGaps(tune.id(), "Trad.", null, null)).thenReturn(Mono.empty());
        when(tunes.findById(tune.id())).thenReturn(Mono.empty());

        StepVerifier.create(service.execute(new FillTune(tune.id(), "Trad.", null)))
                .verifyComplete();

        verify(tunes).findById(tune.id());
        verifyNoInteractions(events);
    }
}
