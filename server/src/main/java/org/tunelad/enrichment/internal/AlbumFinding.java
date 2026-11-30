package org.tunelad.enrichment.internal;

import java.net.URI;
import java.time.LocalDate;

/**
 * What a source found for an Album; a null part is unknown.
 *
 * @param cover where the source serves the cover from; the app copies it, it never references it
 */
record AlbumFinding(LocalDate releaseDate, URI cover) {

    boolean isEmpty() {
        return releaseDate == null && cover == null;
    }
}
