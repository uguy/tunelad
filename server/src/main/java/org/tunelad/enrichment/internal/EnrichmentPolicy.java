package org.tunelad.enrichment.internal;

import org.tunelad.track.AlbumDTO;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import org.tunelad.tune.TuneDTO;

/**
 * The one place that says what is still missing from an entity and when searching for it is worthwhile. The predicates
 * are pure so that the rules are tested without Spring, and so that the automatic run, the on-request run and the track
 * pass cannot drift apart.
 */
final class EnrichmentPolicy {

    private EnrichmentPolicy() {
    }

    /** Absent values come as null or as whitespace from sources and forms alike, and both mean the same: nothing. */
    static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    /** A Tune is worth searching again while its author, its transcription or its key is missing. */
    static boolean incomplete(TuneDTO tune) {
        return blank(tune.author()) || blank(tune.abc()) || blank(tune.key());
    }

    /** An Album is worth searching again while its release date or its cover is missing. */
    static boolean incomplete(AlbumDTO album) {
        return album.releaseDate() == null || blank(album.coverUrl());
    }

    /** Sources are asked about an Album by its Artist and title, and the Artist must be a known one to store what they find. */
    static boolean searchable(AlbumDTO album) {
        return !blank(album.artist()) && !blank(album.title()) && album.artistId() != null;
    }

    /**
     * Whether an Artist is worth a new attempt later (ADR 0012): the details that sources usually find and that are
     * still missing. Not the same rule as {@link #complete(ArtistDTO)}, which decides when to stop asking sources
     * within one run.
     */
    static boolean incomplete(ArtistDTO artist) {
        return artist.kind() == null || blank(artist.origin()) || artist.activeSince() == null || blank(artist.bio()) || blank(artist.photoUrl());
    }

    /**
     * Whether an Artist needs no more questions to sources within one run: every detail they can give is there, and a
     * Band has its members. Not the same rule as {@link #incomplete(ArtistDTO)}, which schedules a later attempt.
     */
    static boolean complete(ArtistDTO artist) {
        return artist.kind() != null && artist.origin() != null && artist.activeSince() != null && !artist.instruments().isEmpty()
                && artist.website() != null && artist.photoUrl() != null && (artist.kind() != ArtistKind.BAND || !artist.members().isEmpty());
    }
}
