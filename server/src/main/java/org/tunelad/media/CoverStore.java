package org.tunelad.media;

import reactor.core.publisher.Mono;

/**
 * Stores Album cover images for other modules, served by {@code GET /api/albums/{id}/cover}. The media module gives
 * the key no meaning of its own (it is the Album's id); a cover is small, so it is held whole.
 */
public interface CoverStore {

    /** Stores the image under the key with its content type, replacing the one stored before. */
    Mono<Void> store(String key, byte[] image, String contentType);

    /** The cover stored under the key; empty when there is none. */
    Mono<Cover> find(String key);

    /** Deletes the cover stored under the key; completes normally when there is none. */
    Mono<Void> delete(String key);
}
