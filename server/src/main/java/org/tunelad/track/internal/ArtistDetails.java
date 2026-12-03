package org.tunelad.track.internal;

import java.util.List;

/** The details an Account sets with one call; a null field has no value. Instruments are distinct ignoring case. */
public record ArtistDetails(String origin, Integer activeSince, List<String> instruments, String bio, String website) {

    public ArtistDetails {
        instruments = instruments == null ? List.of() : List.copyOf(instruments);
    }
}
