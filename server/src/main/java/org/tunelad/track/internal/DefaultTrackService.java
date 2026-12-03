package org.tunelad.track.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.ForbiddenException;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.infrastructure.Origin;
import org.tunelad.infrastructure.ReactiveTransactional;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.media.MediaStore;
import org.tunelad.set.SetCatalog;
import org.tunelad.set.SetDTO;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.TrackService;
import org.tunelad.track.command.AddCatalogueTrack;
import org.tunelad.track.command.AddCatalogueTracks;
import org.tunelad.track.command.FillArtistPhoto;
import org.tunelad.track.command.AddTrackCommand;
import org.tunelad.track.command.AttachAudio;
import org.tunelad.track.command.ApplyTags;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillAlbum;
import org.tunelad.track.command.AttachSet;
import org.tunelad.track.command.DeleteTrackCommand;
import org.tunelad.track.command.PerformanceInput;
import org.tunelad.track.command.MarkIdentificationFailed;
import org.tunelad.track.command.ProposePerformances;
import org.tunelad.track.command.UpdateTrackCommand;
import org.tunelad.track.event.AlbumChanged;
import org.tunelad.track.event.CatalogueTrackAdded;
import org.tunelad.track.event.NewTrackSaved;
import org.tunelad.track.event.TrackDeleted;
import org.tunelad.track.event.TrackUpdated;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import reactor.util.function.Tuple2;
import reactor.util.function.Tuples;

import java.util.List;
import java.util.Optional;

@Slf4j
@Service
class DefaultTrackService implements TrackService {

    private static final int TITLE_MAX = 80;

    private final TrackMapper trackMapper;

    private final Tracks tracks;

    private final Artists artists;

    private final Albums albums;

    private final ArtistService artistService;

    private final AlbumMapper albumMapper;

    private final MediaStore mediaStore;

    private final SetCatalog sets;

    private final TransactionalEvents events;

    /** For uploads, whose transaction covers only part of the work; the other methods use the annotation. */
    private final TransactionalOperator transactionalOperator;

    DefaultTrackService(TrackMapper trackMapper, Tracks tracks, Artists artists, Albums albums, ArtistService artistService, AlbumMapper albumMapper, MediaStore mediaStore,
                        SetCatalog sets, TransactionalEvents events, @Qualifier(ReactiveTransactional.MANAGER) ReactiveTransactionManager transactionManager) {
        this.trackMapper = trackMapper;
        this.tracks = tracks;
        this.artists = artists;
        this.albums = albums;
        this.artistService = artistService;
        this.albumMapper = albumMapper;
        this.mediaStore = mediaStore;
        this.sets = sets;
        this.events = events;
        this.transactionalOperator = TransactionalOperator.create(transactionManager);
    }

    /**
     * Stores the audio first, outside any transaction, so a long write does not hold one open; then saves the track
     * and publishes {@link NewTrackSaved} in one transaction. When anything fails, or the client goes away, the
     * transaction rolls back and the audio is deleted, so a failed upload leaves nothing behind (see design.md).
     */
    @Override
    public Mono<TrackDTO> execute(AddTrackCommand command) {
        return catalogueTrackToTake(command)
                .flatMap(match -> execute(new AttachAudio(match.getId(), command.data(), command.format(), command.owner(), command.allowDuplicate())))
                .switchIfEmpty(Mono.defer(() -> add(command)));
    }

    /**
     * With {@code matchCatalogue}, the one Catalogue Track without audio of the Album the command names (by Artist and
     * title) whose title is the upload's, ignoring case, punctuation, whitespace and a leading track number; empty when
     * the upload is not to take a place, nothing matches or several do. Looked up before any audio is read.
     */
    private Mono<Track> catalogueTrackToTake(AddTrackCommand command) {
        var artist = blankToNull(command.artist());
        var album = blankToNull(command.album());
        var wanted = normalisedTitle(titleOf(command));
        if (!command.matchCatalogue() || command.sessionRecording() || artist == null || album == null || wanted.isEmpty()) {
            return Mono.empty();
        }
        return artists.findByName(artist)
                .flatMap(found -> albums.findByArtistAndTitle(found.id(), album.strip()))
                .flatMapMany(found -> tracks.findByAlbumId(found.getId()))
                .filter(track -> track.isCatalogue() && track.getFormat() == null && wanted.equals(normalisedTitle(track.getTitle())))
                .collectList()
                .filter(candidates -> candidates.size() == 1)
                .map(candidates -> candidates.get(0));
    }

    private Mono<TrackDTO> add(AddTrackCommand command) {
        // The Set and the Performances are checked before any audio is written: a refused upload stores nothing
        if (!org.springframework.util.StringUtils.hasText(command.setId())) {
            if (command.performances() != null) {
                return Mono.error(new BadRequestException("Performances need a set."));
            }
            return store(command, null);
        }
        return sets.find(command.setId())
                .switchIfEmpty(Mono.error(() -> new BadRequestException("No set found for id: " + command.setId())))
                .flatMap(set -> store(command, set));
    }

    private Mono<TrackDTO> store(AddTrackCommand command, SetDTO set) {
        var track = new Track();
        if (set != null) {
            var inputs = command.performances() == null ? defaults(set.tunes().size()) : command.performances();
            if (inputs.size() != set.tunes().size()) {
                return Mono.error(new BadRequestException("The set has " + set.tunes().size() + " tunes: one performance each."));
            }
            inputs.forEach(PerformanceInput::validate);
            track.setSetId(set.id());
            track.setTuneSet(set);
            track.setPerformances(performancesOf(set, inputs));
        }

        // Known up front, so the audio can be stored under the track's id before the track exists
        track.setId(java.util.UUID.randomUUID().toString());
        track.setTitle(titleOf(command));
        track.setAlbum(blankToNull(command.album()));
        track.setDescription(blankToNull(command.description()));
        track.setProvidedTextFields(providedTextFields(command));
        track.setFormat(command.format());
        track.setOwner(command.owner());
        track.setSessionRecording(command.sessionRecording());
        track.setAlbumHint(hintOf(command.albumHint()));
        var id = track.getId();

        var saveAndAnnounce = artistService.findOrCreate(command.artist(), Origin.UPLOAD)
                .doOnNext(track::setArtist)
                .then(Mono.defer(() -> storeAlbum(track, false)))
                .flatMap(changed -> tracks.save(track).flatMap(saved -> announceAlbums(changed, Origin.UPLOAD).thenReturn(saved)))
                .map(trackMapper::toDto)
                // Published within the transaction: module listeners only see it once the track is committed
                .flatMap(dto -> tracks.createdAt(dto.id()).map(java.util.Optional::of).defaultIfEmpty(java.util.Optional.empty())
                        .flatMap(createdAt -> events.publish(new NewTrackSaved(dto, createdAt.orElse(null)))).thenReturn(dto))
                .as(transactionalOperator::transactional);

        return mediaStore.store(id, command.data(), command.format().mimeType())
                .flatMap(hash -> refuseDuplicate(hash, id, command.allowDuplicate()).thenReturn(hash))
                .doOnNext(track::setContentHash)
                .then(saveAndAnnounce)
                .onErrorResume(error -> deleteAudio(id).then(Mono.error(error)))
                // Nobody waits for the result of a cancelled upload: the deletion runs on its own
                .doOnCancel(() -> deleteAudio(id).subscribe());
    }

    /** Fails with {@link DuplicateAudioException} when another Track has this audio, unless duplicates are allowed. */
    private Mono<Void> refuseDuplicate(String hash, String id, boolean allowDuplicate) {
        if (allowDuplicate) {
            return Mono.empty();
        }
        return tracks.findIdByContentHash(hash, id)
                .flatMap(existing -> Mono.<Void>error(new DuplicateAudioException(existing)));
    }

    /**
     * The Track is stored with its Performances, and the Set when every listed tune resolved (one to twenty of them,
     * the most a Set holds). The Set is created first, so the Track is never stored half-way.
     */
    @ReactiveTransactional
    @Override
    public Mono<TrackDTO> execute(AddCatalogueTrack command) {
        return albums.findById(command.albumId())
                .switchIfEmpty(Mono.error(() -> new NotFoundException("No album found for id: " + command.albumId())))
                .flatMap(album -> addCatalogue(album, command.position(), command.title(), command.tunes(), command.by(), true, command.origin()));
    }

    private Mono<TrackDTO> addCatalogue(Album album, int position, String title, List<AddCatalogueTrack.Listed> tunes, AccountRef by, boolean announce, Origin origin) {
        if (blankToNull(title) == null) {
            return Mono.error(new BadRequestException("A track needs a title."));
        }
        if (position < 1) {
            return Mono.error(new BadRequestException("A position starts at 1."));
        }
        var listed = tunes == null ? List.<AddCatalogueTrack.Listed>of() : tunes;
        if (listed.stream().anyMatch(tune -> blankToNull(tune.name()) == null)) {
            return Mono.error(new BadRequestException("A listed tune needs a name."));
        }
        return resolvedSet(by, listed).map(java.util.Optional::of).defaultIfEmpty(java.util.Optional.empty())
                .flatMap(set -> {
                    var track = new Track();
                    track.setId(java.util.UUID.randomUUID().toString());
                    track.setTitle(title.strip());
                    track.setCatalogue(true);
                    track.setAlbumId(album.getId());
                    track.setAlbumPosition(position);
                    track.setArtist(album.getArtist());
                    track.setProvidedTextFields(new java.util.ArrayList<>());
                    track.setPerformances(performancesListed(listed));
                    set.ifPresent(found -> {
                        track.setSetId(found.id());
                        track.setTuneSet(found);
                    });
                    return tracks.save(track)
                            .onErrorMap(org.springframework.dao.DuplicateKeyException.class, error ->
                                    new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                                            "Position " + position + " of the album is taken."));
                })
                .map(trackMapper::toDto)
                .flatMap(dto -> tracks.createdAt(dto.id()).map(java.util.Optional::of).defaultIfEmpty(java.util.Optional.empty())
                        .flatMap(createdAt -> events.publish(new CatalogueTrackAdded(dto, createdAt.orElse(null))))
                        .then(announce ? events.publish(new AlbumChanged(albumMapper.toDto(album, List.of()), origin)) : Mono.<Void>empty())
                        .thenReturn(dto));
    }

    private static java.util.ArrayList<Performance> performancesListed(List<AddCatalogueTrack.Listed> listed) {
        return new java.util.ArrayList<>(java.util.stream.IntStream.range(0, listed.size())
                .mapToObj(i -> new Performance(i + 1, listed.get(i).tuneId(), 0, null, null, null,
                        org.tunelad.track.IdentificationState.PENDING, listed.get(i).name().strip()))
                .toList());
    }

    @Override
    public Mono<AddCatalogueTracks.Result> execute(AddCatalogueTracks command) {
        return albums.findById(command.albumId())
                .switchIfEmpty(Mono.error(() -> new NotFoundException("No album found for id: " + command.albumId())))
                .flatMap(album -> tracks.findByAlbumId(album.getId()).collectList().flatMap(existing -> {
                    var titles = new java.util.HashSet<String>();
                    var places = new java.util.HashSet<Integer>();
                    existing.forEach(track -> {
                        titles.add(normalised(track.getTitle()));
                        // A file uploaded as its own Track is titled "01 Five and Drive": a listed "Five and Drive" is that Track
                        titles.add(normalisedTitle(track.getTitle()));
                        if (track.getAlbumPosition() != null) {
                            places.add(track.getAlbumPosition());
                        }
                    });
                    titles.remove("");
                    return Flux.fromIterable(command.tracks())
                            .concatMap(entry -> Mono.defer(() -> {
                                var title = normalised(entry.title());
                                var numberless = normalisedTitle(entry.title());
                                if (!title.isEmpty() && titles.contains(title) || !numberless.isEmpty() && titles.contains(numberless)
                                        || places.contains(entry.position())) {
                                    return Mono.<TrackDTO>empty();
                                }
                                return transactionalOperator.transactional(addCatalogue(album, entry.position(), entry.title(), entry.tunes(), command.by(), false, Origin.ENRICHMENT))
                                        // The place was taken by a run meanwhile: that listed track is already there
                                        .onErrorResume(DefaultTrackService::isConflict, error -> Mono.empty())
                                        .doOnNext(added -> {
                                            titles.add(title);
                                            places.add(entry.position());
                                        });
                            }))
                            .collectList()
                            .flatMap(added -> Flux.fromIterable(command.tunes())
                                    .concatMap(fill -> transactionalOperator.transactional(giveTunes(album.getId(), fill, command.by())))
                                    .collectList()
                                    .map(filled -> new AddCatalogueTracks.Result(added, filled)))
                            .flatMap(result -> result.added().isEmpty() && result.filled().isEmpty() && !command.albumFilled() ? Mono.just(result)
                                    : transactionalOperator.transactional(events.publish(new AlbumChanged(albumMapper.toDto(album, List.of()), Origin.ENRICHMENT)))
                                    .thenReturn(result));
                }));
    }

    /** The Tunes of the Catalogue Track, when it is one on this Album that has none; empty otherwise. */
    private Mono<TrackDTO> giveTunes(String albumId, AddCatalogueTracks.TunesFor fill, AccountRef by) {
        var listed = fill.tunes();
        if (listed.isEmpty() || listed.stream().anyMatch(tune -> blankToNull(tune.name()) == null)) {
            return Mono.empty();
        }
        return tracks.findByIdForUpdate(fill.trackId())
                .filter(track -> track.isCatalogue() && albumId.equals(track.getAlbumId()) && track.getPerformances().isEmpty())
                .flatMap(track -> resolvedSet(by, listed).map(java.util.Optional::of).defaultIfEmpty(java.util.Optional.empty())
                        .flatMap(set -> {
                            track.setPerformances(performancesListed(listed));
                            set.ifPresent(found -> {
                                track.setSetId(found.id());
                                track.setTuneSet(found);
                            });
                            return tracks.save(track);
                        }))
                .map(trackMapper::toDto)
                .flatMap(dto -> events.publish(new TrackUpdated(dto)).thenReturn(dto));
    }

    @Override
    public Mono<AlbumDTO> findAlbum(String id) {
        return transactionalOperator.transactional(albums.findById(id)
                .flatMap(album -> tracks.findByAlbumId(id).map(trackMapper::toDto).collectList()
                        .map(list -> albumMapper.toDto(album, list))));
    }

    @Override
    public Mono<ArtistDTO> findArtistById(String id) {
        return artistService.find(id).onErrorResume(NotFoundException.class, error -> Mono.empty());
    }

    @Override
    public Mono<ArtistDTO> execute(FillArtistPhoto command) {
        return artistService.fillPhoto(command);
    }

    /** The Set of the listed tunes; empty (so no Set) unless one to twenty are listed and every one resolves. */
    private Mono<SetDTO> resolvedSet(AccountRef by, List<AddCatalogueTrack.Listed> listed) {
        if (listed.isEmpty() || listed.size() > 20 || listed.stream().anyMatch(tune -> tune.tuneId() == null)) {
            return Mono.empty();
        }
        return sets.findOrCreate(by, listed.stream().map(AddCatalogueTrack.Listed::tuneId).toList());
    }

    private static List<Performance> performancesOf(SetDTO set, List<PerformanceInput> inputs) {
        return new java.util.ArrayList<>(java.util.stream.IntStream.range(0, inputs.size())
                .mapToObj(i -> new Performance(i + 1, set.tunes().get(i).id(), inputs.get(i).offset(),
                        inputs.get(i).cleanKey(), inputs.get(i).cleanNotes(), inputs.get(i).cleanAbc(),
                        org.tunelad.track.IdentificationState.PENDING))
                .toList());
    }

    /** The title given, else the file name without its extension, cut to the title limit; "Untitled" when nothing is left. */
    static String titleOf(AddTrackCommand command) {
        var given = blankToNull(command.title());
        if (given != null) {
            return given;
        }
        var name = command.fileName() == null ? "" : command.fileName().strip();
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        var dot = name.lastIndexOf('.');
        name = (dot > 0 ? name.substring(0, dot) : name).strip();
        return name.isEmpty() ? "Untitled" : name.substring(0, Math.min(name.length(), TITLE_MAX));
    }

    private static List<String> providedTextFields(AddTrackCommand command) {
        var provided = new java.util.ArrayList<String>();
        if (blankToNull(command.title()) != null) provided.add("title");
        if (blankToNull(command.description()) != null) provided.add("description");
        if (blankToNull(command.artist()) != null) provided.add("artist");
        if (blankToNull(command.album()) != null) provided.add("album");
        return provided;
    }

    /** The hint without surrounding whitespace, and with inner runs of whitespace as one space; null when blank. */
    private static String hintOf(String hint) {
        var cleaned = blankToNull(hint);
        return cleaned == null ? null : cleaned.strip().replaceAll("\\s+", " ");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static List<PerformanceInput> defaults(int count) {
        return java.util.Collections.nCopies(count, PerformanceInput.DEFAULT);
    }

    /** Deletes the audio of an upload that failed; a failure to do so is logged, not raised over the first error. */
    private Mono<Void> deleteAudio(String id) {
        return mediaStore.delete(id)
                .doOnError(error -> log.warn("Could not delete the audio of failed upload {}", id, error))
                .onErrorComplete();
    }

    @ReactiveTransactional
    @Override
    public Mono<TrackDTO> execute(UpdateTrackCommand command) {
        return changeableTrack(command.id(), command.by())
                .doOnNext(track -> changePerformances(track, command.performances()))
                .flatMap(track -> artistService.findOrCreate(command.artist(), Origin.ACCOUNT)
                        // A blank name has no Artist: the track loses the one it had
                        .map(java.util.Optional::of).defaultIfEmpty(java.util.Optional.empty())
                        .flatMap(artist -> {
                            track.setTitle(command.title());
                            track.setDescription(blankToNull(command.description()));
                            track.setArtist(artist.orElse(null));
                            track.setAlbum(blankToNull(command.album()));
                            // Whatever an edit leaves, tags read from the audio must not take it back
                            track.setProvidedTextFields(new java.util.ArrayList<>(List.of("title", "description", "artist", "album")));
                            return storeAlbum(track, false)
                                    .flatMap(changed -> tracks.save(track).flatMap(saved -> announceAlbums(changed, Origin.ACCOUNT).thenReturn(saved)));
                        }))
                .map(trackMapper::toDto)
                .flatMap(updated -> events.publish(new TrackUpdated(updated)).thenReturn(updated));
    }

    /**
     * Locks the track's row for the length of the transaction, so that an Account's edit waits for the proposals (or
     * the other way round) instead of one overwriting the other, and writes only the Performances: the track's own
     * row, and its version, stay as they are, so an edit that read the track meanwhile does not fail.
     */
    @ReactiveTransactional
    @Override
    public Mono<TrackDTO> execute(ProposePerformances command) {
        var proposals = command.proposals().stream()
                .collect(java.util.stream.Collectors.toMap(ProposePerformances.Proposal::position, ProposePerformances.Proposal::startOffsetSeconds, (first, second) -> second));
        return tracks.findByIdForUpdate(command.trackId())
                .flatMap(track -> {
                    var proposed = track.getPerformances().stream()
                            .map(p -> proposals.containsKey(p.position()) ? p.proposed(proposals.get(p.position()))
                                    : command.searched().contains(p.position()) ? p.notFound() : p)
                            .toList();
                    if (proposed.equals(track.getPerformances())) {
                        return Mono.empty();
                    }
                    track.setPerformances(new java.util.ArrayList<>(proposed));
                    return tracks.savePerformances(track).thenReturn(track);
                })
                .map(trackMapper::toDto)
                .flatMap(updated -> events.publish(new TrackUpdated(updated)).thenReturn(updated));
    }

    /**
     * Locks the track's row like {@link #execute(ProposePerformances)}, so that of two analyses, or an analysis and a
     * Set given meanwhile, the first wins and the others find a Set and do nothing.
     */
    @ReactiveTransactional
    @Override
    public Mono<TrackDTO> execute(AttachSet command) {
        return tracks.findByIdForUpdate(command.trackId())
                .filter(track -> track.getSetId() == null && track.getPerformances().isEmpty())
                .flatMap(track -> sets.find(command.setId())
                        .switchIfEmpty(Mono.error(() -> new IllegalStateException("No set found for id: " + command.setId())))
                        .flatMap(set -> {
                            if (set.tunes().size() != command.startOffsets().size()) {
                                return Mono.error(new IllegalArgumentException("The set has " + set.tunes().size()
                                        + " tunes: one start offset each."));
                            }
                            var performances = performancesOf(set, defaults(set.tunes().size())).stream()
                                    .map(p -> p.proposed(command.startOffsets().get(p.position() - 1)))
                                    .toList();
                            track.setSetId(set.id());
                            track.setTuneSet(set);
                            track.setPerformances(new java.util.ArrayList<>(performances));
                            return tracks.save(track);
                        }))
                .map(trackMapper::toDto)
                .flatMap(updated -> events.publish(new TrackUpdated(updated)).thenReturn(updated));
    }

    /** Writes only the marker: the track's row version stays, so an edit that read the track meanwhile does not fail. */
    @ReactiveTransactional
    @Override
    public Mono<TrackDTO> execute(MarkIdentificationFailed command) {
        return tracks.markIdentificationFailed(command.trackId(), command.failed())
                .filter(Boolean::booleanValue)
                .flatMap(changed -> tracks.findById(command.trackId()))
                .map(trackMapper::toDto)
                .flatMap(updated -> events.publish(new TrackUpdated(updated)).thenReturn(updated));
    }

    /**
     * Locks the track's row like {@link #execute(ProposePerformances)}: an edit either ran first, and made every field
     * provided, or runs after and replaces what the tags set.
     */
    @ReactiveTransactional
    @Override
    public Mono<TrackDTO> execute(ApplyTags command) {
        return tracks.findByIdForUpdate(command.trackId())
                .flatMap(track -> {
                    var provided = track.getProvidedTextFields();
                    var changed = false;
                    var title = blankToNull(command.title());
                    if (title != null && !provided.contains("title")) {
                        title = title.strip().substring(0, Math.min(title.strip().length(), TITLE_MAX));
                        changed |= !title.equals(track.getTitle());
                        track.setTitle(title);
                    }
                    var description = blankToNull(command.description());
                    if (description != null && !provided.contains("description")) {
                        changed |= !description.equals(track.getDescription());
                        track.setDescription(description);
                    }
                    var album = blankToNull(command.album());
                    if (album != null && !provided.contains("album")) {
                        changed |= !album.equals(track.getAlbum());
                        track.setAlbum(album);
                    }
                    var artistName = blankToNull(command.artist());
                    var tagsChanged = changed;
                    Mono<Boolean> artistStep = artistName == null || provided.contains("artist") ? Mono.just(tagsChanged)
                            : artistService.findOrCreate(artistName, Origin.UPLOAD).map(artist -> {
                                var artistChanged = track.getArtist() == null || !track.getArtist().id().equals(artist.id());
                                track.setArtist(artist);
                                return tagsChanged || artistChanged;
                            }).defaultIfEmpty(tagsChanged);
                    return artistStep.flatMap(anyChange -> {
                        var hinted = hintApplies(track);
                        if (hinted) {
                            track.setAlbum(track.getAlbumHint());
                        }
                        // Nothing changed and the Track is on its Album already: nothing to store or announce
                        if (!anyChange && !hinted && (track.getAlbum() == null || track.getAlbumId() != null)) {
                            return Mono.<Track>empty();
                        }
                        return storeAlbum(track, hinted)
                                .flatMap(albumIds -> tracks.save(track).flatMap(saved -> announceAlbums(albumIds, Origin.UPLOAD).thenReturn(saved)));
                    });
                })
                .map(trackMapper::toDto)
                .flatMap(updated -> events.publish(new TrackUpdated(updated)).thenReturn(updated));
    }

    @ReactiveTransactional
    @Override
    public Mono<AlbumDTO> execute(FillAlbum command) {
        if (command.source() == null || command.source().isBlank()) {
            return Mono.error(new BadRequestException("A found value needs its source."));
        }
        var coverUrl = blankToNull(command.coverUrl());
        // Whether the Album existed, to announce a created one even when the source knew nothing about it
        Mono<Tuple2<Album, Boolean>> target;
        if (command.albumId() != null) {
            target = albums.findById(command.albumId()).map(album -> Tuples.of(album, false));
        } else if (blankToNull(command.title()) == null) {
            return Mono.error(new BadRequestException("An album needs a title."));
        } else {
            var title = command.title().strip();
            target = artists.findOrCreate(command.artist()).map(Optional::of).defaultIfEmpty(Optional.empty())
                    .flatMap(artist -> albums.findByArtistAndTitle(artist.map(Artist::id).orElse(null), title)
                            .map(album -> Tuples.of(album, false))
                            .switchIfEmpty(Mono.defer(() -> albums.findOrCreate(artist.orElse(null), title)
                                    .map(album -> Tuples.of(album, true)))));
        }
        return target.flatMap(found -> albums.fill(found.getT1().getId(), coverUrl, command.releaseDate(), blankToNull(command.description()), command.source(), command.outranks())
                .flatMap(changed -> albums.findById(found.getT1().getId())
                        .map(album -> albumMapper.toDto(album, List.of()))
                        .flatMap(dto -> command.announce() && (changed || found.getT2()) ? events.publish(new AlbumChanged(dto, Origin.ENRICHMENT)).thenReturn(dto) : Mono.just(dto))));
    }

    @Override
    public Mono<ArtistDTO> findArtist(String name) {
        return artistService.findByName(name);
    }

    @Override
    public Flux<ArtistDTO> findDeclaredBands(String name) {
        return artistService.findDeclaredBands(name);
    }

    @Override
    public Mono<ArtistDTO> execute(ClassifyArtist command) {
        return artistService.classify(command);
    }

    /**
     * Whether the Track's hint gives its Album: it has no Album (from an Account or the tags) and is not a Session
     * recording. An Album needs no Artist.
     */
    private static boolean hintApplies(Track track) {
        return track.getAlbumHint() != null && !track.isSessionRecording() && !track.getProvidedTextFields().contains("album")
                && track.getAlbum() == null && track.getAlbumId() == null;
    }

    /**
     * Puts the Track on the Album its title and Artist name, found or created (the Album has no Artist when the Track
     * has none), and takes it off the Album a changed title or Artist leaves; with no title it is on none, and the
     * Album it leaves is kept. A Session recording and a Track on a place of a Catalogue are left as they are.
     * Best effort: a failure is logged and leaves the Track's Album as it was, the upload or the tags still apply.
     * Emits the ids of the Albums whose Tracks changed, for {@link #announceAlbums}. With {@code adoptTitle}, the
     * Track takes the title of the Album it is put on (the first spelling is the one all of them show).
     */
    private Mono<List<String>> storeAlbum(Track track, boolean adoptTitle) {
        if (track.isSessionRecording() || track.isCatalogue() || track.getAlbumPosition() != null) {
            return Mono.just(List.of());
        }
        var former = track.getAlbumId();
        var title = blankToNull(track.getAlbum());
        Mono<List<String>> stored;
        if (title == null) {
            track.setAlbumId(null);
            stored = Mono.just(former == null ? List.of() : List.of(former));
        } else {
            stored = albums.findOrCreate(track.getArtist(), title).map(album -> {
                track.setAlbumId(album.getId());
                if (adoptTitle) {
                    track.setAlbum(album.getTitle());
                }
                var changed = new java.util.ArrayList<String>();
                changed.add(album.getId());
                if (former != null && !former.equals(album.getId())) {
                    changed.add(former);
                }
                return (List<String>) changed;
            });
        }
        return stored.onErrorResume(error -> {
            log.warn("Could not store the album of track {}", track.getId(), error);
            track.setAlbumId(former);
            return Mono.just(List.of());
        });
    }

    /** Publishes {@link AlbumChanged} for each Album, as it now is, so listings of its Tracks refresh. */
    private Mono<Void> announceAlbums(List<String> albumIds, Origin origin) {
        return Flux.fromIterable(albumIds)
                .concatMap(albumId -> albums.findById(albumId)
                        .flatMap(album -> events.publish(new AlbumChanged(albumMapper.toDto(album, List.of()), origin))))
                .then();
    }

    @ReactiveTransactional
    @Override
    public Mono<Void> execute(DeleteTrackCommand command) {
        return changeableTrack(command.id(), command.by())
                // The audio goes now, not on an event: playback only looks at the stored audio
                .flatMap(track -> tracks.delete(track).then(mediaStore.delete(track.getId())))
                .then(events.publish(new TrackDeleted(command.id())));
    }

    /**
     * Like {@link #store}: the audio is written first, outside any transaction, under the Track's id; the Track is
     * then changed and announced in one transaction. The checks that refuse the attachment run before the audio is
     * written, so a refused attachment never touches the audio of a Track that has some.
     */
    @Override
    public Mono<TrackDTO> execute(AttachAudio command) {
        var id = command.trackId();
        return tracks.findById(id)
                .switchIfEmpty(Mono.error(() -> new NotFoundException("No track found for id: " + id)))
                .doOnNext(DefaultTrackService::requireCatalogue)
                .then(Mono.defer(() -> mediaStore.store(id, command.data(), command.format().mimeType())))
                .flatMap(hash -> refuseDuplicate(hash, id, command.allowDuplicate()).thenReturn(hash))
                .flatMap(hash -> attach(command, hash))
                // A conflict of the checks leaves the audio the Track has; a duplicate is refused after the audio was written
                .onErrorResume(error -> (isConflict(error) && !(error instanceof DuplicateAudioException) ? Mono.<Void>empty() : deleteAudio(id)).then(Mono.error(error)))
                .doOnCancel(() -> deleteAudio(id).subscribe());
    }

    private Mono<TrackDTO> attach(AttachAudio command, String contentHash) {
        return tracks.findByIdForUpdate(command.trackId())
                .switchIfEmpty(Mono.error(() -> new NotFoundException("No track found for id: " + command.trackId())))
                .doOnNext(DefaultTrackService::requireCatalogue)
                .flatMap(track -> {
                    track.setCatalogue(false);
                    track.setContentHash(contentHash);
                    track.setFormat(command.format());
                    track.setOwner(command.owner());
                    // Tags read from the audio must not replace what the Catalogue Track already says
                    var provided = new java.util.ArrayList<>(track.getProvidedTextFields());
                    provided.add("title");
                    if (track.getArtist() != null) provided.add("artist");
                    track.setProvidedTextFields(provided.stream().distinct().collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new)));
                    // The Track now says the title of the Album it is on, as a tagged upload's does: Enrichment asks sources by it
                    return (track.getAlbumId() == null ? Mono.just(track) : albums.findById(track.getAlbumId())
                            .doOnNext(album -> track.setAlbum(album.getTitle())).thenReturn(track))
                            .flatMap(tracks::save);
                })
                .map(trackMapper::toDto)
                // NewTrackSaved so the audio is tagged, identified and indexed like an upload's (Identification
                // leaves Performances and an existing Set alone), then the Album's listing refreshes
                .flatMap(dto -> tracks.createdAt(dto.id()).map(java.util.Optional::of).defaultIfEmpty(java.util.Optional.empty())
                        .flatMap(createdAt -> events.publish(new NewTrackSaved(dto, createdAt.orElse(null))))
                        .then(dto.albumId() == null ? Mono.<Void>empty() : albums.findById(dto.albumId())
                                .flatMap(album -> events.publish(new AlbumChanged(albumMapper.toDto(album, List.of()), Origin.UPLOAD))))
                        .thenReturn(dto))
                .as(transactionalOperator::transactional);
    }

    private static void requireCatalogue(Track track) {
        if (!track.isCatalogue() || track.getFormat() != null) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                    "Track " + track.getId() + " has audio already.");
        }
    }

    private static boolean isConflict(Throwable error) {
        return error instanceof org.springframework.web.server.ResponseStatusException status
                && status.getStatusCode().value() == 409;
    }

    @Override
    public Flux<TrackDTO> catalogueSuggestions(String trackId) {
        return tracks.findById(trackId)
                .switchIfEmpty(Mono.error(() -> new NotFoundException("No track found for id: " + trackId)))
                .flatMapMany(track -> {
                    var wanted = normalised(track.getTitle());
                    if (track.isCatalogue() || track.getArtist() == null || wanted.isEmpty()) {
                        return Flux.<Track>empty();
                    }
                    return tracks.findCatalogueByArtistId(track.getArtist().id())
                            .filter(candidate -> wanted.equals(normalised(candidate.getTitle()))
                                    || wanted.equals(normalised(candidate.getPerformances().stream()
                                    .map(p -> p.listedName() == null ? "" : p.listedName()).collect(java.util.stream.Collectors.joining()))));
                })
                .map(trackMapper::toDto);
    }

    /** Lower case, with everything but letters and digits removed: ignores case, punctuation and whitespace. */
    private static String normalised(String text) {
        return text == null ? "" : text.toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    /** Like {@link #normalised}, after dropping a leading track number ("01 ", "2. ", "03 - "), as file names have. */
    private static String normalisedTitle(String text) {
        return normalised(text == null ? null : text.replaceFirst("^\\s*\\d{1,3}(?:\\s*[-.):]\\s*|\\s+)(?=\\S)", ""));
    }

    /** Replaces the values of the track's Performances; null leaves them. Fails with 400 before anything changes. */
    private static void changePerformances(Track track, List<PerformanceInput> inputs) {
        if (inputs == null) {
            return;
        }
        if (inputs.size() != track.getPerformances().size()) {
            throw new BadRequestException("The track has " + track.getPerformances().size() + " performances: one entry each.");
        }
        inputs.forEach(PerformanceInput::validate);
        var changed = new java.util.ArrayList<Performance>();
        for (int i = 0; i < inputs.size(); i++) {
            changed.add(track.getPerformances().get(i).with(inputs.get(i).offset(), inputs.get(i).cleanKey(), inputs.get(i).cleanNotes(), inputs.get(i).cleanAbc()));
        }
        track.setPerformances(changed);
    }

    /** The track, if it exists (else 404) and the account may change it (else 403), locked until the transaction ends. */
    private Mono<Track> changeableTrack(String id, AccountRef account) {
        return tracks.findById(id)
                .switchIfEmpty(Mono.error(() -> new NotFoundException("No track found for id: " + id)))
                .filter(track -> track.isChangeableBy(account))
                .switchIfEmpty(Mono.error(() -> new ForbiddenException(
                        "Account " + account.id() + " may not change track " + id)))
                .flatMap(ignored -> tracks.findByIdForUpdate(id)
                        .switchIfEmpty(Mono.error(() -> new NotFoundException("No track found for id: " + id)))
                        .filter(track -> track.isChangeableBy(account))
                        .switchIfEmpty(Mono.error(() -> new ForbiddenException(
                                "Account " + account.id() + " may not change track " + id))));
    }

    @ReactiveTransactional(readOnly = true)
    @Override
    public Mono<org.tunelad.track.TrackPage> findPage(String after, int limit, boolean reviewOnly) {
        return Mono.fromSupplier(() -> after == null || after.isBlank() ? java.util.Optional.<TrackCursor>empty()
                        : java.util.Optional.of(TrackCursor.decode(after)))
                .flatMap(cursor -> tracks.findPage(cursor.map(TrackCursor::createdAt).orElse(null),
                        cursor.map(TrackCursor::id).orElse(null), limit + 1, reviewOnly).collectList())
                .map(found -> {
                    var page = found.subList(0, Math.min(limit, found.size()));
                    var last = page.isEmpty() ? null : page.get(page.size() - 1);
                    var next = found.size() > limit ? new TrackCursor(last.createdAt(), last.track().getId()).encode() : null;
                    return new org.tunelad.track.TrackPage(
                            page.stream().map(positioned -> trackMapper.toDto(positioned.track())).toList(), next);
                });
    }

    @ReactiveTransactional(readOnly = true)
    @Override
    public Flux<org.tunelad.track.TunePerformanceDTO> findPerformancesByTune(String tuneId) {
        return tracks.findPerformancesByTune(tuneId);
    }

    @ReactiveTransactional(readOnly = true)
    @Override
    public Mono<org.tunelad.track.TuneTrackPage> findTracksByTune(String tuneId, String after, int limit) {
        return Mono.fromSupplier(() -> after == null || after.isBlank() ? java.util.Optional.<TuneTrackCursor>empty()
                        : java.util.Optional.of(TuneTrackCursor.decode(after)))
                .flatMap(cursor -> tracks.findTracksByTune(tuneId, cursor.map(TuneTrackCursor::sortKey).orElse(null),
                        cursor.map(TuneTrackCursor::id).orElse(null), limit + 1).collectList())
                .map(found -> {
                    var page = found.subList(0, Math.min(limit, found.size()));
                    var last = page.isEmpty() ? null : page.get(page.size() - 1);
                    var next = found.size() > limit ? new TuneTrackCursor(last.sortKey(), last.track().id()).encode() : null;
                    return new org.tunelad.track.TuneTrackPage(page.stream().map(Tracks.TuneTrackRow::track).toList(), next);
                });
    }

    @ReactiveTransactional(readOnly = true)
    @Override
    public Mono<java.util.Map<String, Long>> countTracksByTunes(java.util.Collection<String> tuneIds) {
        return countFor(tuneIds, tracks::countTracksByTune);
    }

    @ReactiveTransactional(readOnly = true)
    @Override
    public Mono<java.util.Map<String, Long>> countTracksBySets(java.util.Collection<String> setIds) {
        return countFor(setIds, tracks::countTracksBySet);
    }

    private static Mono<java.util.Map<String, Long>> countFor(java.util.Collection<String> ids,
            java.util.function.Function<java.util.Collection<String>, Mono<java.util.Map<String, Long>>> count) {
        var distinct = new java.util.LinkedHashSet<>(ids);
        if (distinct.size() > MAX_COUNTED_IDS) {
            return Mono.error(new org.tunelad.infrastructure.BadRequestException(
                    "at most " + MAX_COUNTED_IDS + " ids per call"));
        }
        if (distinct.isEmpty()) {
            return Mono.just(java.util.Map.of());
        }
        return count.apply(distinct).map(found -> {
            var all = new java.util.LinkedHashMap<String, Long>();
            distinct.forEach(id -> all.put(id, found.getOrDefault(id, 0L)));
            return all;
        });
    }

    @ReactiveTransactional(readOnly = true)
    @Override
    public Mono<TrackDTO> findById(String id) {
        return tracks.findById(id)
//				.switchIfEmpty(Mono.error(new NotFoundException("Not tracks found for id: " + id)))
                .map(trackMapper::toDto);
    }

    @ReactiveTransactional(readOnly = true)
    @Override
    public Flux<TrackDTO> findAllById(java.util.Collection<String> ids) {
        return tracks.findAllById(ids).map(trackMapper::toDto);
    }

}
