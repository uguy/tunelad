package org.tunelad.track.internal;

import org.tunelad.track.ArtistKind;

import java.util.Map;

/**
 * An Artist, shared by the tracks that name it. Its id is null until it is stored; its kind is null until classified.
 *
 * @param kindSource    the source that found the kind; null when an Account set it (declared) or it has none
 * @param origin        where the Artist is from; null when unknown
 * @param activeSince   the year the Artist started; null when unknown
 * @param bio           a short biography; null when unknown
 * @param bioUrl        the article the bio is an extract of; null for any other bio
 * @param website       an http or https URL; null when unknown
 * @param detailSources the source of each detail that has a value ({@code origin}, {@code activeSince}, {@code instruments},
 *                      {@code bio}, {@code website}, {@code photo}): {@code declared} for an Account, else a source id
 */
public record Artist(String id, String name, ArtistKind kind, String kindSource, String origin, Integer activeSince,
                     String bio, String bioUrl, String website, Map<String, String> detailSources) {

    public Artist {
        detailSources = detailSources == null ? Map.of() : Map.copyOf(detailSources);
    }

    public Artist(String id, String name, ArtistKind kind, String kindSource) {
        this(id, name, kind, kindSource, null, null, null, null, null, null);
    }

    public Artist(String id, String name, ArtistKind kind) {
        this(id, name, kind, null);
    }

    /** Whether the Artist has a photo in the cover store. */
    public boolean hasPhoto() {
        return detailSources.containsKey(PHOTO);
    }

    /** The key of the photo in {@link #detailSources}. */
    public static final String PHOTO = "photo";
}
