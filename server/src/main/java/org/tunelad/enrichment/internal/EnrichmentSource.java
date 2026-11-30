package org.tunelad.enrichment.internal;

import reactor.core.publisher.Mono;

/**
 * A place enrichment asks for found values. Every lookup completes empty when the source does not know; a source that
 * is unreachable may fail, and is then skipped. Never blocks: all I/O is reactive.
 */
interface EnrichmentSource {

    /** The id recorded as the Provenance of what this source finds, and used in {@code tunelad.enrichment.sources}. */
    String id();

    /** What the source knows of the Album of this Artist (null for none) with this title. */
    Mono<AlbumFinding> findAlbum(String artist, String title);

    /** What the source knows of the Artist of this name. */
    Mono<ArtistFinding> findArtist(String name);
}
