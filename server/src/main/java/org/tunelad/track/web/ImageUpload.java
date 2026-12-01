package org.tunelad.track.web;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.tunelad.infrastructure.BadRequestException;
import reactor.core.publisher.Mono;

/**
 * An image sent as a request body: JPEG, PNG or WebP, at most {@value #MAX_BYTES} bytes. The type is decided by the
 * first bytes, never by the declared content type. A larger body is cut off while it is read, not held.
 */
record ImageUpload(byte[] bytes, String contentType) {

    static final int MAX_BYTES = org.tunelad.track.internal.ImageType.MAX_BYTES;

    /** Fails with 400 for an empty body or another type, and with 413 ({@link DataBufferLimitException}) for a larger one. */
    static Mono<ImageUpload> read(ServerHttpRequest request) {
        if (request.getHeaders().getContentLength() > MAX_BYTES) {
            return Mono.error(new DataBufferLimitException("Image over " + MAX_BYTES + " bytes"));
        }
        return DataBufferUtils.join(request.getBody(), MAX_BYTES)
                .map(ImageUpload::bytesOf)
                .switchIfEmpty(Mono.error(() -> new BadRequestException("An image is needed.")))
                .map(bytes -> new ImageUpload(bytes, typeOf(bytes)));
    }

    private static byte[] bytesOf(DataBuffer buffer) {
        try {
            var bytes = new byte[buffer.readableByteCount()];
            buffer.read(bytes);
            return bytes;
        } finally {
            DataBufferUtils.release(buffer);
        }
    }

    private static String typeOf(byte[] bytes) {
        return org.tunelad.track.internal.ImageType.of(bytes)
                .orElseThrow(() -> new BadRequestException("The image must be a JPEG, PNG or WebP."));
    }
}
