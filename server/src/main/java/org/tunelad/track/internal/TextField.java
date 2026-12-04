package org.tunelad.track.internal;

/** A Track's text fields that carry a {@link Provenance}. */
public enum TextField {
    TITLE, DESCRIPTION, ARTIST, ALBUM;

    /** The name stored in the {@code provided_text_fields} column: it must not change. */
    public String column() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
