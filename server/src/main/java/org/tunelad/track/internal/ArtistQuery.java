package org.tunelad.track.internal;

import org.tunelad.track.ArtistKind;

/**
 * What an Artist listing asks for; a null filter does not filter.
 *
 * @param name       words the name contains, ignoring case
 * @param kind       the kind wanted; ignored when {@code unclassified}
 * @param unclassified only the Artists with no kind
 * @param instrument an instrument played, ignoring case
 * @param needsInfo  only the Artists whose completeness is under one half
 */
public record ArtistQuery(String name, ArtistKind kind, boolean unclassified, String instrument, boolean needsInfo, Sort sort) {

    /** The orders of a listing. Counts come first, then the name, then the id, so that every Artist has one place. */
    public enum Sort {
        TRACKS("tracks"), ALBUMS("albums"), TUNES("tunes"), NAME("name");

        private final String column;

        Sort(String column) {
            this.column = column;
        }

        /** The column of the listing's query this order is on; for the name, the lower-cased name. */
        public String column() {
            return column;
        }

        public boolean byCount() {
            return this != NAME;
        }
    }
}
