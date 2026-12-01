package org.tunelad.tune.event;

import org.tunelad.infrastructure.Origin;

/**
 * A Tune was created, imported or filled, and where the change came from; {@code tuneId} is null when a bulk import of
 * many Tunes ended.
 */
public record TuneChanged(String tuneId, Origin origin) {
}
