package org.tunelad.media.internal;

import org.springframework.stereotype.Component;

/** The startup backfill of waveforms. */
@Component
class WaveformBackfill extends DerivedAudioBackfill {

    WaveformBackfill(WaveformComputer computer) {
        super(computer, computer::compute);
    }
}
