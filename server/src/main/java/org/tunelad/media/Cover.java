package org.tunelad.media;

/** An Album's cover image as stored: its bytes and the content type it is served with (such as {@code image/jpeg}). */
public record Cover(byte[] image, String contentType) {
}
