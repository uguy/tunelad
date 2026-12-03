package org.tunelad;

import org.springframework.context.event.EventListener;
import org.tunelad.comment.event.CommentChanged;
import org.tunelad.favourite.event.FavouriteChanged;
import org.tunelad.playlist.event.PlaylistChanged;
import org.tunelad.set.event.SetChanged;
import org.tunelad.track.event.AlbumChanged;
import org.tunelad.track.event.ArtistChanged;
import org.tunelad.track.event.NewTrackSaved;
import org.tunelad.track.event.TrackDeleted;
import org.tunelad.track.event.TrackUpdated;
import org.tunelad.tune.event.TuneChanged;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class EventRecorder {

    private final List<CommentChanged> commentChanges = new CopyOnWriteArrayList<>();
    private final List<FavouriteChanged> favouriteChanges = new CopyOnWriteArrayList<>();
    private final List<PlaylistChanged> playlistChanges = new CopyOnWriteArrayList<>();
    private final List<SetChanged> setChanges = new CopyOnWriteArrayList<>();
    private final List<NewTrackSaved> newTracksSaved = new CopyOnWriteArrayList<>();
    private final List<TrackUpdated> tracksUpdated = new CopyOnWriteArrayList<>();
    private final List<TrackDeleted> tracksDeleted = new CopyOnWriteArrayList<>();
    private final List<TuneChanged> tuneChanges = new CopyOnWriteArrayList<>();
    private final List<AlbumChanged> albumChanges = new CopyOnWriteArrayList<>();
    private final List<ArtistChanged> artistChanges = new CopyOnWriteArrayList<>();

    @EventListener
    void on(CommentChanged event) {
        commentChanges.add(event);
    }

    @EventListener
    void on(FavouriteChanged event) {
        favouriteChanges.add(event);
    }

    @EventListener
    void on(PlaylistChanged event) {
        playlistChanges.add(event);
    }

    @EventListener
    void on(SetChanged event) {
        setChanges.add(event);
    }

    @EventListener
    void on(NewTrackSaved event) {
        newTracksSaved.add(event);
    }

    @EventListener
    void on(TrackUpdated event) {
        tracksUpdated.add(event);
    }

    @EventListener
    void on(TrackDeleted event) {
        tracksDeleted.add(event);
    }

    @EventListener
    void on(TuneChanged event) {
        tuneChanges.add(event);
    }

    @EventListener
    void on(AlbumChanged event) {
        albumChanges.add(event);
    }

    @EventListener
    void on(ArtistChanged event) {
        artistChanges.add(event);
    }

    public List<AlbumChanged> albumChanges() {
        return List.copyOf(albumChanges);
    }

    public List<ArtistChanged> artistChanges() {
        return List.copyOf(artistChanges);
    }

    public List<CommentChanged> commentChanges() {
        return List.copyOf(commentChanges);
    }

    public List<FavouriteChanged> favouriteChanges() {
        return List.copyOf(favouriteChanges);
    }

    public List<PlaylistChanged> playlistChanges() {
        return List.copyOf(playlistChanges);
    }

    public List<SetChanged> setChanges() {
        return List.copyOf(setChanges);
    }

    public List<NewTrackSaved> newTracksSaved() {
        return List.copyOf(newTracksSaved);
    }

    public List<TrackUpdated> tracksUpdated() {
        return List.copyOf(tracksUpdated);
    }

    public List<TrackDeleted> tracksDeleted() {
        return List.copyOf(tracksDeleted);
    }

    public List<TuneChanged> tuneChanges() {
        return List.copyOf(tuneChanges);
    }

    public void clear() {
        commentChanges.clear();
        favouriteChanges.clear();
        playlistChanges.clear();
        setChanges.clear();
        newTracksSaved.clear();
        tracksUpdated.clear();
        tracksDeleted.clear();
        tuneChanges.clear();
        albumChanges.clear();
        artistChanges.clear();
    }
}
