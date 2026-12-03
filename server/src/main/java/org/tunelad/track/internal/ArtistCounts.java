package org.tunelad.track.internal;

/** What an Artist has: Tracks, Albums, and the distinct Tunes performed on its Tracks. */
public record ArtistCounts(long tracks, long albums, long tunes) {
}
