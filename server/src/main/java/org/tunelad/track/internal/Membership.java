package org.tunelad.track.internal;

/** A Musician's place in a Band, with the years it lasted; a year is null when unknown. */
public record Membership(Artist artist, Integer from, Integer until) {
}
