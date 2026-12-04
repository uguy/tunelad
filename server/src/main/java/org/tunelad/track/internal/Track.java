package org.tunelad.track.internal;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import org.reactivestreams.Publisher;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Transient;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Embedded;
import org.springframework.data.relational.core.mapping.Table;
import org.tunelad.account.AccountRef;
import org.tunelad.set.SetDTO;
import org.tunelad.track.TrackFormat;
import org.tunelad.track.TrackOwner;

import java.util.ArrayList;
import java.util.List;

@Data
@Table("track_tracks")
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Track {

    @Id
    private String id;

    @Version
    private int version;

    private String title;
    private String description;

    /** The Artist's id, set from {@link #artist} when the track is stored. */
    private String artistId;

    /** Not a column: loaded from the artist table, and stored through {@link #artistId}. */
    @Transient
    private Artist artist;
    private String album;
    private String artUrl;

    /** The SHA-256 (hex) of the audio; null for a Catalogue Track and for audio stored before it was computed. Not mapped
     * with the other columns (Spring Data's generated accessor cannot read it): DbTracks stores it itself, when set. */
    @Transient
    private String contentHash;

    /** Declared by an Account at upload, never inferred: a Session recording is on no Album. Not mapped with the other
     * columns (like the Album's place): DbTracks stores and loads it. */
    @Transient
    private boolean sessionRecording;

    /** The title suggested by the folder the file came from; used only for an Album the tags lack. Not mapped, like
     * {@link #sessionRecording}. */
    @Transient
    private String albumHint;

    @Transient
    private Publisher<DataBuffer> data;

    /** Null for a Catalogue Track, which has no audio yet. */
    private TrackFormat format;

    /** Not mapped with the other columns (Spring Data's generated accessor cannot read it): DbTracks stores it itself.
     * True for a Catalogue Track: a place on an Album with no audio yet (the format alone cannot tell, as old audio has none). */
    @Transient
    private boolean catalogue;

    /** The Album this track is on, if any, and its place there from 1. Not mapped with the other columns: DbTracks stores them. */
    @Transient
    private String albumId;
    @Transient
    private Integer albumPosition;

    /** Not columns: when the Track was stored (a column, read by DbTracks), and the length of its audio, known once its
     * waveform is built (kept by the media module); null for a Catalogue Track and before then. */
    @Transient
    private java.time.Instant createdAt;
    @Transient
    private Integer durationSeconds;

    /** Whether the last Identification could not be done. Not mapped with the other columns, and never written by a
     * save: only Identification sets or clears it ({@link Tracks#markIdentificationFailed}), so an edit keeps it. */
    @Transient
    private boolean identificationFailed;

    /** The Set this track records, of the set module, by id; null for tracks stored before Sets existed. Not mapped
     * with the other columns (Spring Data takes a property named setId for the setter of id): DbTracks stores it itself. */
    @Transient
    private String setId;

    /** Not a column: the Set read from the set module. */
    @Transient
    private SetDTO tuneSet;

    /** Not a column: stored in track_performances, one per Tune of the Set, in order. */
    @Transient
    private List<Performance> performances = new ArrayList<>();

    @Embedded.Nullable(prefix = "owner_")
    private TrackOwner owner;

    private List<String> tags = new ArrayList<>();

    /** The text fields (title, description, artist, album) an Account declared: tags read from the audio never replace them.
     * Not mapped with the other columns (Spring Data cannot read it back through its generated accessor): DbTracks stores it itself. */
    @Transient
    private Provenance provenance = Provenance.none();

    /** The Set, its id and the Performances of its Tunes go together: a Performance names a position of the Set. */
    public void attachSet(SetDTO set, List<Performance> performances) {
        this.setId = set.id();
        this.tuneSet = set;
        this.performances = performances;
    }

    /** Only its owner, or an administrator, may edit or delete a track. */
    public boolean isChangeableBy(AccountRef account) {
        return account.admin() || (owner != null && owner.id().equals(account.id()));
    }

    /**
     * Whether the account may put the track on an Album, take it off one, or give it an Artist: those who may change
     * it, and anyone for a Catalogue Track, a place on an Album that has no owner and no audio.
     */
    public boolean isArrangeableBy(AccountRef account) {
        return catalogue && owner == null || isChangeableBy(account);
    }
}
