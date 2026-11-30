package org.tunelad.track.command;

import jakarta.validation.constraints.NotNull;
import org.reactivestreams.Publisher;
import org.springframework.core.io.buffer.DataBuffer;
import org.tunelad.track.TrackFormat;
import org.tunelad.track.TrackOwner;

/**
 * Gives a Catalogue Track its audio, which turns it into an ordinary Track owned by {@code owner}. The Track keeps its
 * title, Album, position, Performances and Set. With {@code allowDuplicate} false, audio that is the audio of another
 * Track is refused with 409 Conflict.
 */
public record AttachAudio(String trackId, Publisher<DataBuffer> data, TrackFormat format, @NotNull TrackOwner owner,
                          boolean allowDuplicate) implements TrackCommand {

    /** A command that refuses audio already stored. */
    public AttachAudio(String trackId, Publisher<DataBuffer> data, TrackFormat format, TrackOwner owner) {
        this(trackId, data, format, owner, false);
    }
}
