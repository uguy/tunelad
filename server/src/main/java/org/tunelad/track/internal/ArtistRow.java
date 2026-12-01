package org.tunelad.track.internal;

import java.util.List;

/** An Artist of a listing with what its row shows: instruments, counts and completeness (from 0 to 1). */
public record ArtistRow(Artist artist, List<String> instruments, ArtistCounts counts, double completeness) {
}
