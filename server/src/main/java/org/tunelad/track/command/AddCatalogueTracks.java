package org.tunelad.track.command;

import org.tunelad.account.AccountRef;
import org.tunelad.track.TrackDTO;

import java.util.List;

/**
 * Puts the Catalogue Tracks a source listed on an Album, and gives Tunes to Catalogue Tracks that have none, in one
 * run that can be repeated: it adds only what is still missing. A listed track is skipped when its title, ignoring
 * case, punctuation and surrounding whitespace, is that of a Track already on the Album (or added by this run), or when
 * its place is taken by a Track (the unique place of the Album is the last word when two runs meet). A Track with audio,
 * and a Catalogue Track that has Performances, are never changed. One {@code AlbumChanged} is announced after the run
 * when it changed a Track, or when {@code albumFilled} says the Album itself changed during the same run.
 *
 * @param albumId     the Album
 * @param tracks      the listed tracks, with their place from 1
 * @param tunes       Tunes found for Catalogue Tracks already on the Album
 * @param albumFilled whether the caller changed the Album's own details meanwhile, and wants them announced
 * @param by          the creator of the Sets the Tracks get
 */
public record AddCatalogueTracks(String albumId, List<Entry> tracks, List<TunesFor> tunes, boolean albumFilled,
                                 AccountRef by) implements TrackCommand {

    /** A listed track and its Tunes in order. */
    public record Entry(int position, String title, List<AddCatalogueTrack.Listed> tunes) {

        public Entry {
            tunes = tunes == null ? List.of() : List.copyOf(tunes);
        }
    }

    /** The Tunes in order for a Catalogue Track already on the Album. */
    public record TunesFor(String trackId, List<AddCatalogueTrack.Listed> tunes) {

        public TunesFor {
            tunes = tunes == null ? List.of() : List.copyOf(tunes);
        }
    }

    public AddCatalogueTracks {
        tracks = tracks == null ? List.of() : List.copyOf(tracks);
        tunes = tunes == null ? List.of() : List.copyOf(tunes);
    }

    /**
     * What the run did.
     *
     * @param added  the Catalogue Tracks it added
     * @param filled the Catalogue Tracks it gave Tunes
     */
    public record Result(List<TrackDTO> added, List<TrackDTO> filled) {
    }
}
