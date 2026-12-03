package org.tunelad.track;

import org.tunelad.track.command.AddCatalogueTrack;
import org.tunelad.track.command.AddCatalogueTracks;
import org.tunelad.track.command.FillArtistPhoto;
import org.tunelad.track.command.AttachAudio;
import org.tunelad.track.command.AddTrackCommand;
import org.tunelad.track.command.ApplyTags;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillAlbum;
import org.tunelad.track.command.AttachSet;
import org.tunelad.track.command.DeleteTrackCommand;
import org.tunelad.track.command.MarkIdentificationFailed;
import org.tunelad.track.command.ProposePerformances;
import org.tunelad.track.command.UpdateTrackCommand;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface TrackService {
    /**
     * Stores the track with its audio and returns the stored track. Fails with 409 Conflict naming the existing Track
     * when the audio has the SHA-256 of a stored Track's and the command does not allow duplicates; nothing is left
     * behind then.
     */
    Mono<TrackDTO> execute(AddTrackCommand command);

    /**
     * Replaces the track's metadata and returns the updated track. Fails with {@code NotFoundException} when no track
     * has that id, and {@code ForbiddenException} when the account is neither its owner nor an administrator.
     */
    Mono<TrackDTO> execute(UpdateTrackCommand command);

    /** Deletes the track and its audio. Fails like {@link #execute(UpdateTrackCommand)}. */
    Mono<Void> execute(DeleteTrackCommand command);

    /**
     * Applies Identification's proposals to the Track's Performances that no Account corrected, marking them
     * identified, and returns the track. When the analysis finished, the Performances still pending become "nothing
     * found". Proposals for unknown positions are ignored. Completes empty when the
     * track no longer exists (it may have been deleted while the analysis ran).
     */
    Mono<TrackDTO> execute(ProposePerformances command);

    /**
     * Fills the Track's title, artist, album and description that no Account provided from the tags read from its
     * audio, and returns the track. Completes empty when nothing changed, or when the track no longer exists.
     */
    Mono<TrackDTO> execute(ApplyTags command);

    /**
     * Stores what a source found for an Album: creates it when absent (by Artist and title, ignoring case and
     * surrounding whitespace), then sets its cover and release date only where they are empty or were found by a
     * lower-priority source, recording the source as their Provenance. A declared value is never changed. Announces the
     * Album with an {@code AlbumChanged} event when it was created or changed. Completes empty when the command names
     * an Album that does not exist; fails with {@code BadRequestException} for a blank source, or a blank title when
     * no Album is named by id.
     */
    Mono<AlbumDTO> execute(FillAlbum command);

    /**
     * Stores what a source found about an Artist: creates it when absent (by name, ignoring case and surrounding
     * whitespace), sets its kind and its Band members (as Musicians) only where they are empty or were found by a
     * lower-priority source, recording the source as their Provenance. A declared kind or member is never changed.
     * Fails with {@code BadRequestException} for a blank name or source.
     */
    Mono<ArtistDTO> execute(ClassifyArtist command);

    /**
     * Gives a Track without a Set the Set of the command, with its Performances identified at the offsets, and returns
     * the track. Completes empty, changing nothing, when the track no longer exists or already has a Set.
     */
    Mono<TrackDTO> execute(AttachSet command);

    /**
     * Marks the Track's last Identification as failed or not, and returns the track when that changed, announced like
     * any change of the track. Completes empty, announcing nothing, when the track was already so or no longer exists.
     */
    Mono<TrackDTO> execute(MarkIdentificationFailed command);

    /**
     * Puts a Catalogue Track, a Track with no audio yet, at a position of an Album, with one Performance per listed
     * tune. It gets a Set only when one to twenty tunes are listed and all of them resolve. Fails with
     * {@code NotFoundException} when the Album does not exist, {@code BadRequestException} for a blank title, a
     * position under 1 or a listed tune with a blank name, and 409 Conflict when the position is taken. Announces
     * the change with an {@code AlbumChanged} event.
     */
    Mono<TrackDTO> execute(AddCatalogueTrack command);

    /**
     * Puts the listed Catalogue Tracks on the Album and gives Tunes to its Catalogue Tracks that have none, adding only
     * what is still missing (see {@link AddCatalogueTracks}); each Track is stored on its own, so a place taken
     * meanwhile skips that Track alone. Announces one {@code AlbumChanged} after the run when something changed. Fails
     * with {@code NotFoundException} when the Album does not exist and {@code BadRequestException} for a blank title, a
     * position under 1 or a listed tune with a blank name.
     */
    Mono<AddCatalogueTracks.Result> execute(AddCatalogueTracks command);

    /**
     * Stores a photo a source found for the Artist of the command's name, when the image passes the checks of an upload
     * and the Artist has no photo or one found by a lower-priority source. Emits the Artist, and completes empty when
     * nothing was stored (no such Artist, a rejected image, or a photo that stays). Announces {@code ArtistChanged}.
     */
    Mono<ArtistDTO> execute(FillArtistPhoto command);

    /** The Album with its Tracks in order, Catalogue Tracks included; empty when there is none. */
    Mono<AlbumDTO> findAlbum(String id);

    /** The Artist with this id, with its members; empty when there is none. */
    Mono<ArtistDTO> findArtistById(String id);

    /**
     * Stores the audio of a Catalogue Track like an upload does (nothing is left behind when it fails), makes the
     * owner its Owner and turns it into an ordinary Track keeping its Album, position, title, Performances and Set.
     * Fails with {@code NotFoundException} for an unknown track and 409 Conflict when the track is not a Catalogue
     * Track or already has audio, or when the audio is that of another Track (unless the command allows duplicates). Announces the track like a new upload, so its audio is prepared, tagged and indexed.
     */
    Mono<TrackDTO> execute(AttachAudio command);

    /**
     * The Catalogue Tracks of the Track's Artist whose title matches its own ignoring case, punctuation and
     * surrounding whitespace (or the tune names listed for them, joined). Empty when the Track has no Artist or is a
     * Catalogue Track itself; fails with {@code NotFoundException} for an unknown track.
     */
    Flux<TrackDTO> catalogueSuggestions(String trackId);

    /**
     * A page of at most {@code limit} Tracks, newest first (by creation time, then id), after the cursor {@code after}
     * (the first page when null). Fails with {@code BadRequestException} when {@code after} is not a cursor issued here.
     * With {@code reviewOnly}, only the Tracks to review: not a Session recording, not a Catalogue Track, and with no
     * Album or no Set.
     */
    Mono<TrackPage> findPage(String after, int limit, boolean reviewOnly);

    /** Every Performance of the Tune across Tracks, ordered by Track title; empty when it was never recorded. */
    Flux<TunePerformanceDTO> findPerformancesByTune(String tuneId);

    /**
     * A page of at most {@code limit} Tracks that contain the Tune in a resolved Performance, once each, by title then id,
     * after the cursor {@code after} (the first page when null or blank). Fails with {@code BadRequestException} when
     * {@code after} is not a cursor issued here; empty when the Tune was never recorded.
     */
    Mono<TuneTrackPage> findTracksByTune(String tuneId, String after, int limit);

    /**
     * For each of these Tune ids, the number of Tracks, catalogue Tracks included, that contain the Tune in a resolved
     * Performance (as {@link #findTracksByTune} lists them); 0 for a Tune never recorded or unknown. Fails with
     * {@code BadRequestException} for more than {@link #MAX_COUNTED_IDS} distinct ids.
     */
    Mono<java.util.Map<String, Long>> countTracksByTunes(java.util.Collection<String> tuneIds);

    /** Like {@link #countTracksByTunes} for the Tracks that record each Set. */
    Mono<java.util.Map<String, Long>> countTracksBySets(java.util.Collection<String> setIds);

    /** The most ids {@link #countTracksByTunes} and {@link #countTracksBySets} accept in one call. */
    int MAX_COUNTED_IDS = 100;

    Mono<TrackDTO> findById(String id);

    /** The Artist of this name, ignoring case and surrounding whitespace, with its members; empty when there is none. */
    Mono<ArtistDTO> findArtist(String name);

    /**
     * The Bands an Account declared (a Band whose kind a source found is not one) whose name equals {@code name}
     * ignoring case, surrounding and repeated whitespace, punctuation and a leading "The", each with its members, ordered
     * by name then id. Empty when the name has nothing left once normalised, and for a Musician, an unclassified Artist
     * or a Band found by a source.
     */
    Flux<ArtistDTO> findDeclaredBands(String name);

    /** The tracks with these ids, in no particular order; ids that match no track are ignored. */
    Flux<TrackDTO> findAllById(java.util.Collection<String> ids);
}
