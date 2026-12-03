package org.tunelad.track.internal;

import java.util.Optional;

/** The kinds of image the app stores for an Artist: JPEG, PNG or WebP, told by the first bytes, never by a declared type. */
public final class ImageType {

    /** The largest image stored for an Artist. */
    public static final int MAX_BYTES = 2 * 1024 * 1024;

    private ImageType() {
    }

    /** The content type of these bytes; empty when they are none of the accepted kinds. */
    public static Optional<String> of(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return Optional.of("image/jpeg");
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return Optional.of("image/png");
        }
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return Optional.of("image/webp");
        }
        return Optional.empty();
    }
}
