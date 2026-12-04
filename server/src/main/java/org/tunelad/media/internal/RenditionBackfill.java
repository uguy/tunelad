package org.tunelad.media.internal;

import org.springframework.stereotype.Component;

/** The startup backfill of renditions. */
@Component
class RenditionBackfill extends DerivedAudioBackfill {

    RenditionBackfill(RenditionComputer computer) {
        super(computer, computer::compute);
    }
}
