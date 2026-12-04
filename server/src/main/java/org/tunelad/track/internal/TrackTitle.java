package org.tunelad.track.internal;

import org.tunelad.track.command.AddTrackCommand;

/** The title a Track is stored under. */
public final class TrackTitle {

    /** The longest stored title. */
    public static final int MAX = 80;

    private TrackTitle() {
    }

    /** The title given, else the file name without its extension, cut to the title limit; "Untitled" when nothing is left. */
    public static String of(AddTrackCommand command) {
        if (command.title() != null && !command.title().isBlank()) {
            return command.title();
        }
        var name = command.fileName() == null ? "" : command.fileName().strip();
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        var dot = name.lastIndexOf('.');
        name = (dot > 0 ? name.substring(0, dot) : name).strip();
        return name.isEmpty() ? "Untitled" : cut(name);
    }

    /** Without surrounding whitespace and cut to the title limit. */
    public static String cut(String title) {
        var stripped = title.strip();
        return stripped.substring(0, Math.min(stripped.length(), MAX));
    }
}
