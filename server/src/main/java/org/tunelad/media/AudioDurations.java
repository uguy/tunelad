package org.tunelad.media;

import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.Map;

/** The lengths of stored audio for other modules, known once the audio's waveform is built. The key is the one the audio is stored under. */
public interface AudioDurations {

    /**
     * The length, in whole seconds, of each audio of the keys that has one, by key; audio whose waveform is not built
     * (or failed to be) is left out. One query for all the keys.
     */
    Mono<Map<String, Integer>> durationsOf(Collection<String> keys);
}
