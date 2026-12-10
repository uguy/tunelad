package org.tunelad.track;

/** How many Tracks with audio an Artist has. */
public record ArtistTrackCount(String artistId, String name, long tracks) {}
