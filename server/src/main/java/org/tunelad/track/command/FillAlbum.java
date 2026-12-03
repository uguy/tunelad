package org.tunelad.track.command;

import java.time.LocalDate;
import java.util.Set;

/**
 * An Album, and what a source found for it. Like {@link ApplyTags} it carries no account: it is the system's, so it
 * can never take back what an Account chose. The Album is the one with {@code albumId}, or else the one of this Artist
 * (none when {@code artist} is blank) with this title, ignoring case and surrounding whitespace, created when absent.
 * The cover, the release date and the description are each set only when empty, or when found by one of the {@code outranks} sources
 * (the lower-priority ones, known to the caller from the configured order); a declared value is never changed, and a
 * null or blank value is ignored.
 *
 * @param albumId   the Album to fill; when null the Album is found, or created, by {@code artist} and {@code title}
 * @param artist    the Artist's name; may be null
 * @param title     the Album's title; required when there is no {@code albumId}
 * @param coverUrl  where the app serves the cover from
 * @param description a description of the Album; null or blank when the source does not know
 * @param source    the id of the source that found the values, recorded as their Provenance
 * @param outranks  the ids of the sources whose found values this source replaces
 * @param announce  whether a change is announced with {@code AlbumChanged}; false when the caller announces the run once
 */
public record FillAlbum(String albumId, String artist, String title, String coverUrl, LocalDate releaseDate,
                        String description, String source, Set<String> outranks, boolean announce) implements TrackCommand {

    public FillAlbum {
        outranks = outranks == null ? Set.of() : Set.copyOf(outranks);
    }

    /** A finding that is announced when it changes the Album. */
    public FillAlbum(String albumId, String artist, String title, String coverUrl, LocalDate releaseDate,
                     String description, String source, Set<String> outranks) {
        this(albumId, artist, title, coverUrl, releaseDate, description, source, outranks, true);
    }

    /** The same finding, announced or not. */
    public FillAlbum announced(boolean announce) {
        return new FillAlbum(albumId, artist, title, coverUrl, releaseDate, description, source, outranks, announce);
    }

    /** A finding without a description. */
    public FillAlbum(String albumId, String artist, String title, String coverUrl, LocalDate releaseDate,
                     String source, Set<String> outranks) {
        this(albumId, artist, title, coverUrl, releaseDate, null, source, outranks);
    }
}
