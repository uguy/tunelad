package org.tunelad.enrichment.internal;

import java.util.List;

/**
 * A recording as thesession.org lists it: the name, the Artist's name as spelt there and, for each track in order, the
 * ids of its tunes there. It has no cover, release date or band members: thesession.org does not expose them.
 */
record ThesessionRecording(int id, String name, String artist, List<List<Integer>> tracks) {

    ThesessionRecording {
        tracks = List.copyOf(tracks);
    }
}
