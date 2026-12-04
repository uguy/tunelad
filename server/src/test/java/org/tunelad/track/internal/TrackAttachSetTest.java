package org.tunelad.track.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.set.SetDTO;
import org.tunelad.track.IdentificationState;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TrackAttachSetTest {

    @Test
    void attachSetGivesTheSetItsIdAndThePerformancesTogether() {
        var set = mock(SetDTO.class);
        when(set.id()).thenReturn("set-1");
        var performances = List.of(new Performance(1, "tune-1", 0, null, null, null, IdentificationState.PENDING));
        var track = new Track();

        track.attachSet(set, performances);

        assertThat(track.getSetId()).isEqualTo("set-1");
        assertThat(track.getTuneSet()).isSameAs(set);
        assertThat(track.getPerformances()).isEqualTo(performances);
    }
}
