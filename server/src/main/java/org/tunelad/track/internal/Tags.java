package org.tunelad.track.internal;

/** What the audio's tags say about a Track: a value found by a Source, any of them blank or missing. */
public record Tags(String title, String artist, String album, String description) {
}
