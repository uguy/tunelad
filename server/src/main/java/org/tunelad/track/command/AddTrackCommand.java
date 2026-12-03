package org.tunelad.track.command;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.reactivestreams.Publisher;
import org.springframework.core.io.buffer.DataBuffer;
import org.tunelad.track.TrackFormat;
import org.tunelad.track.TrackOwner;

import java.util.List;

public record AddTrackCommand(
        /** Null or blank: the track takes {@code fileName} without its extension as its title. */
        @Size(max = 80)
        String title,
        /** The uploaded file's name, which titles a track that was given no title. */
        String fileName,
        String artist,
        String album,
        String description,
        /** Null: the track has no Set yet, and so no Performances. */
        String setId,
        /** One per Tune of the Set, in order; null gives every Performance the defaults. */
        List<PerformanceInput> performances,
        Publisher<DataBuffer> data,
        TrackFormat format,
        @NotNull TrackOwner owner,
        /** True: store the track even when its audio is the audio of a Track already stored. */
        boolean allowDuplicate,
        /** Declared by the Account, never inferred. A Session recording is on no Album: the hint is ignored. */
        boolean sessionRecording,
        /** The title suggested by the folder of the file: it fills only an Album that the tags lack. Null or blank: none. */
        String albumHint,
        /**
         * True: when {@code artist} and {@code album} name an Album of the system and exactly one of its Catalogue Tracks
         * has this title (ignoring case, punctuation, whitespace and a leading track number), the audio is attached to that
         * Catalogue Track and no Track is created.
         */
        boolean matchCatalogue) implements TrackCommand {

    public AddTrackCommand(String title, String fileName, String artist, String album, String description, String setId,
                           List<PerformanceInput> performances, Publisher<DataBuffer> data, TrackFormat format,
                           TrackOwner owner, boolean allowDuplicate, boolean sessionRecording, String albumHint) {
        this(title, fileName, artist, album, description, setId, performances, data, format, owner, allowDuplicate, sessionRecording, albumHint, false);
    }

    public AddTrackCommand(String title, String fileName, String artist, String album, String description, String setId,
                           List<PerformanceInput> performances, Publisher<DataBuffer> data, TrackFormat format,
                           TrackOwner owner, boolean allowDuplicate) {
        this(title, fileName, artist, album, description, setId, performances, data, format, owner, allowDuplicate, false, null, false);
    }

    /** A command that refuses audio already stored. */
    public AddTrackCommand(String title, String fileName, String artist, String album, String description, String setId,
                           List<PerformanceInput> performances, Publisher<DataBuffer> data, TrackFormat format,
                           TrackOwner owner) {
        this(title, fileName, artist, album, description, setId, performances, data, format, owner, false, false, null, false);
    }
}
