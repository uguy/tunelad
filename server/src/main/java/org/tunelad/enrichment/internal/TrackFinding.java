package org.tunelad.enrichment.internal;

import org.tunelad.tune.DanceType;

import java.util.List;

/**
 * One track of an Album's track list as a source gives it.
 *
 * @param position the place on the Album, from 1
 * @param title    the source's title for the track, or the names of its Tunes joined with {@code " / "} when it gives none;
 *                 null when it gives neither
 * @param tunes    the Tunes of the track in order; empty when the source gives none
 */
record TrackFinding(int position, String title, List<Tune> tunes) {

    /**
     * A Tune of a track as the source lists it.
     *
     * @param name     the name the source lists it by
     * @param type     the Dance type, null when the source gives none
     * @param sourceId the thesession.org tune id, null when the source does not know it
     */
    record Tune(String name, DanceType type, Integer sourceId) {
    }

    TrackFinding {
        tunes = tunes == null ? List.of() : List.copyOf(tunes);
    }

    /** A track of Tunes with no title of its own: titled by their names. */
    static TrackFinding ofTunes(int position, List<Tune> tunes) {
        var names = tunes.stream().map(Tune::name).toList();
        return new TrackFinding(position, names.isEmpty() ? null : String.join(" / ", names), tunes);
    }

    /** A track of a title alone. */
    static TrackFinding titled(int position, String title) {
        return new TrackFinding(position, title, List.of());
    }
}
