package org.tunelad.track.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.infrastructure.Origin;
import org.tunelad.infrastructure.ReactiveTransactional;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.media.CoverStore;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistService;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.ArtistPage;
import org.tunelad.track.TrackPage;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.TuneDTO;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillArtistPhoto;
import org.tunelad.track.event.ArtistChanged;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The rules of Artist kinds: only a Band has members, its members are Musicians, a Band is nobody's member, and
 * an Artist that has members, or is a member, keeps a kind that allows it.
 */
@Service
@RequiredArgsConstructor
public class DefaultArtistService implements ArtistService {

    private final Artists artists;

    private final TransactionalEvents events;

    private final CoverStore covers;

    private final Albums albums;

    private final Tracks tracks;

    private final TrackMapper trackMapper;

    private final AlbumMapper albumMapper;

    private final TuneCatalog tunes;

    private static final int TOP_TUNES = 10;

    /** The Artist with its counts and the Tunes it plays most. */
    @ReactiveTransactional(readOnly = true)
    public Mono<ArtistDTO> find(String id) {
        return existing(id).flatMap(this::toDto)
                .flatMap(artist -> topTunes(id).map(artist::withTopTunes));
    }

    /**
     * A page of at most {@code limit} Artists matching the filters, sorted, after the cursor {@code after} (the first
     * page when null or blank). Every filter is optional: {@code kind} is {@code musician}, {@code band} or {@code none};
     * {@code sort} is {@code tracks} (the default), {@code albums}, {@code tunes} or {@code name}. Fails with 400 for
     * another kind or sort, or a cursor not issued here for this sort.
     */
    @ReactiveTransactional(readOnly = true)
    public Mono<ArtistPage> findPage(String name, String kind, String instrument, boolean needsInfo, String sort, String after, int limit) {
        return Mono.fromSupplier(() -> {
                    var order = sort(sort);
                    var unclassified = kind != null && kind.strip().equalsIgnoreCase("none");
                    var query = new ArtistQuery(blankToNull(name), unclassified || blankToNull(kind) == null ? null : kind(kind), unclassified,
                            blankToNull(instrument), needsInfo, order);
                    return Map.entry(query, after == null || after.isBlank() ? Optional.<ArtistCursor>empty()
                            : Optional.of(ArtistCursor.decode(after, order)));
                })
                .flatMap(asked -> artists.findPage(asked.getKey(), asked.getValue().map(ArtistCursor::count).orElse(0L),
                        asked.getValue().map(ArtistCursor::nameKey).orElse(null), asked.getValue().map(ArtistCursor::id).orElse(null),
                        limit + 1).collectList()
                        .map(found -> {
                            var page = found.subList(0, Math.min(limit, found.size()));
                            var last = page.isEmpty() ? null : page.get(page.size() - 1);
                            var next = found.size() > limit ? new ArtistCursor(asked.getKey().sort(), count(last, asked.getKey().sort()),
                                    last.artist().name().toLowerCase(Locale.ROOT), last.artist().id()).encode() : null;
                            return new ArtistPage(page.stream().map(this::toListed).toList(), next);
                        }));
    }

    /** The Albums of the Artist, newest first; fails with 404 when there is no such Artist. */
    @ReactiveTransactional(readOnly = true)
    public Flux<AlbumDTO> albums(String id) {
        return existing(id).thenMany(albums.findAllByArtist(id)).map(album -> albumMapper.toDto(album, List.of()));
    }

    /** A page of the Artist's Tracks, most recent first, with their Performances; fails with 404 when there is no such Artist. */
    @ReactiveTransactional(readOnly = true)
    public Mono<TrackPage> tracks(String id, String after, int limit) {
        return existing(id)
                .then(Mono.fromSupplier(() -> after == null || after.isBlank() ? Optional.<TrackCursor>empty()
                        : Optional.of(TrackCursor.decode(after))))
                .flatMap(cursor -> tracks.findPageByArtist(id, cursor.map(TrackCursor::createdAt).orElse(null),
                        cursor.map(TrackCursor::id).orElse(null), limit + 1).collectList())
                .map(found -> {
                    var page = found.subList(0, Math.min(limit, found.size()));
                    var last = page.isEmpty() ? null : page.get(page.size() - 1);
                    var next = found.size() > limit ? new TrackCursor(last.createdAt(), last.track().getId()).encode() : null;
                    return new TrackPage(page.stream().map(positioned -> trackMapper.toDto(positioned.track())).toList(), next);
                });
    }

    private Mono<List<ArtistDTO.TopTune>> topTunes(String id) {
        return artists.topTunes(id, TOP_TUNES).collectList().flatMap(counts -> counts.isEmpty() ? Mono.just(List.<ArtistDTO.TopTune>of())
                : tunes.findAllById(counts.stream().map(Artists.TuneCount::tuneId).toList()).collectMap(TuneDTO::id, Function.identity())
                .map(byId -> counts.stream().filter(count -> byId.containsKey(count.tuneId()))
                        .map(count -> new ArtistDTO.TopTune(count.tuneId(), byId.get(count.tuneId()).name(),
                                byId.get(count.tuneId()).danceType(), count.tracks())).toList()));
    }

    private ArtistDTO toListed(ArtistRow row) {
        var artist = row.artist();
        return new ArtistDTO(artist.id(), artist.name(), artist.kind(), AlbumMapper.provenance(artist.kind(), artist.kindSource()),
                List.of(), List.of(), artist.origin(), artist.activeSince(), row.instruments(), artist.bio(), artist.bioUrl(), artist.website(),
                artist.hasPhoto() ? "/api/artists/" + artist.id() + "/photo" : null, artist.detailSources(),
                row.counts().tracks(), row.counts().albums(), row.counts().tunes(), row.completeness(), List.of());
    }

    private static long count(ArtistRow row, ArtistQuery.Sort sort) {
        return switch (sort) {
            case TRACKS -> row.counts().tracks();
            case ALBUMS -> row.counts().albums();
            case TUNES -> row.counts().tunes();
            case NAME -> 0;
        };
    }

    private static ArtistQuery.Sort sort(String sort) {
        if (blankToNull(sort) == null) {
            return ArtistQuery.Sort.TRACKS;
        }
        return java.util.Arrays.stream(ArtistQuery.Sort.values()).filter(order -> order.column().equalsIgnoreCase(sort.strip())).findFirst()
                .orElseThrow(() -> new BadRequestException("sort must be tracks, albums, tunes or name"));
    }

    private static ArtistKind kind(String kind) {
        try {
            return ArtistKind.fromColumn(kind.strip().toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("kind must be musician, band or none");
        }
    }

    /** The share, from 0 to 1, of kind, instruments, origin, active since and bio that are set. */
    private static double completeness(Artist artist, List<String> instruments) {
        var set = (artist.kind() != null ? 1 : 0) + (instruments.isEmpty() ? 0 : 1) + (blankToNull(artist.origin()) != null ? 1 : 0)
                + (artist.activeSince() != null ? 1 : 0) + (blankToNull(artist.bio()) != null ? 1 : 0);
        return set / 5.0;
    }

    /** The Artist of this name, with its members; empty when there is none. */
    @ReactiveTransactional(readOnly = true)
    public Mono<ArtistDTO> findByName(String name) {
        return artists.findByName(name).flatMap(this::toDto);
    }

    @Override
    @ReactiveTransactional(readOnly = true)
    public Mono<ArtistDTO> findArtist(String name) {
        return findByName(name);
    }

    @Override
    @ReactiveTransactional(readOnly = true)
    public Mono<ArtistDTO> findArtistById(String id) {
        return find(id).onErrorResume(NotFoundException.class, error -> Mono.empty());
    }

    @Override
    @ReactiveTransactional
    public Mono<ArtistDTO> execute(ClassifyArtist command) {
        return classify(command);
    }

    @Override
    @ReactiveTransactional
    public Mono<ArtistDTO> execute(FillArtistPhoto command) {
        return fillPhoto(command);
    }

    /** The Bands an Account declared whose name matches this one ignoring case, whitespace, punctuation and a leading "The". */
    @ReactiveTransactional(readOnly = true)
    @Override
    public Flux<ArtistDTO> findDeclaredBands(String name) {
        return artists.findDeclaredBands(name).concatMap(this::toDto);
    }

    /**
     * Renames the Artist, as an Account declares it: the name is trimmed. Fails with 400 for a blank name or one longer
     * than {@value #MAX_NAME} characters, and with 409 when another Artist has that name ignoring case and surrounding
     * whitespace (the rule of {@link Artists#findOrCreate}); the Artist may keep its own name or change only its case.
     */
    @ReactiveTransactional
    public Mono<ArtistDTO> rename(String id, String name) {
        return existing(id).flatMap(artist -> Mono.fromSupplier(() -> artistName(name))
                .flatMap(valid -> artists.findByName(valid)
                        .filter(other -> !other.id().equals(id))
                        .flatMap(other -> Mono.<Void>error(nameTaken()))
                        .then(Mono.defer(() -> artists.rename(id, valid)))
                        // Another Account took the name between the check and the write
                        .onErrorMap(DataIntegrityViolationException.class, e -> nameTaken()))
                .then(Mono.defer(() -> toDto(artist)))
                .flatMap(dto -> announce(dto, Origin.ACCOUNT)));
    }

    private static String artistName(String name) {
        var trimmed = blankToNull(name);
        if (trimmed == null) {
            throw new BadRequestException("An artist needs a name.");
        }
        if (trimmed.length() > MAX_NAME) {
            throw new BadRequestException("The name is longer than " + MAX_NAME + " characters.");
        }
        return trimmed;
    }

    private static ResponseStatusException nameTaken() {
        return conflict("Another artist already has this name.");
    }

    /** Sets the kind (null unclassifies). Conflicts when that would leave members without a Band or a Band as a member. */
    @ReactiveTransactional
    public Mono<ArtistDTO> setKind(String id, ArtistKind kind) {
        return existing(id)
                .flatMap(artist -> {
                    if (kind == artist.kind()) {
                        // Confirming the kind makes it declared, even when a source had found it
                        return artists.setKind(id, kind).thenReturn(new Artist(id, artist.name(), kind));
                    }
                    var members = kind == ArtistKind.BAND ? Flux.<Artist>empty() : artists.members(id);
                    var bands = kind == ArtistKind.BAND ? artists.bands(id) : Flux.<Artist>empty();
                    return members.concatWith(bands).hasElements().flatMap(blocked -> blocked
                            ? Mono.<Artist>error(conflict("The artist has members or belongs to a band, so its kind cannot change that way."))
                            : artists.setKind(id, kind).thenReturn(new Artist(id, artist.name(), kind)));
                })
                .flatMap(this::toDto)
                .flatMap(dto -> announce(dto, Origin.ACCOUNT));
    }

    /**
     * Replaces the members of a Band by the Artists of these names, created on first use and made Musicians, with the
     * years they were members. Fails with 400 for an invalid year or one whose end is before its start.
     */
    @ReactiveTransactional
    public Mono<ArtistDTO> replaceMembers(String id, List<MemberInput> inputs) {
        return existing(id).flatMap(band -> {
            if (band.kind() != ArtistKind.BAND) {
                return Mono.error(conflict("Only a band has members."));
            }
            var distinct = new LinkedHashMap<String, MemberInput>();
            for (var input : inputs == null ? List.<MemberInput>of() : inputs) {
                if (input != null && input.name() != null && !input.name().isBlank()) {
                    var years = years(input.from(), input.until());
                    if (years != null) {
                        return Mono.error(new BadRequestException(years));
                    }
                    distinct.putIfAbsent(memberNameKey(input.name()), input);
                }
            }
            if (distinct.containsKey(memberNameKey(band.name()))) {
                return Mono.error(new BadRequestException("A band cannot be its own member."));
            }
            return Flux.fromIterable(distinct.values())
                    .concatMap(input -> findOrCreate(input.name(), Origin.ACCOUNT)
                            .map(member -> new Artists.Member(member.id(), input.from(), input.until())))
                    .collectList()
                    // A Band is never a member: check the kinds as stored
                    .flatMap(members -> artists.findAllById(members.stream().map(Artists.Member::id).toList())
                            .any(member -> member.kind() == ArtistKind.BAND)
                            .flatMap(hasBand -> hasBand
                                    ? Mono.<Void>error(conflict("A band cannot be a member of a band."))
                                    : artists.replaceMembers(id, members)))
                    .then(Mono.defer(() -> toDto(band)))
                    .flatMap(dto -> announce(dto, Origin.ACCOUNT));
        });
    }

    /**
     * Replaces the Bands a Musician belongs to by the Artists of these names, with the years of each membership, as an
     * Account declares them: a name is matched like an Artist's and created on first use, and becomes a Band; an
     * unclassified Artist becomes a Musician once it has a Band. The other members of those Bands stay. Fails with 409
     * when the Artist is a Band or a name is a Musician's, and with 400 for the Artist's own name, an invalid year or one
     * whose end is before its start. Announces the Artist, then each Band it joined, left or whose years changed, once.
     */
    @ReactiveTransactional
    public Mono<ArtistDTO> replaceBands(String id, List<BandInput> inputs) {
        return existing(id).flatMap(musician -> {
            if (musician.kind() == ArtistKind.BAND) {
                return Mono.error(conflict("A band belongs to no band."));
            }
            var distinct = new LinkedHashMap<String, BandInput>();
            for (var input : inputs == null ? List.<BandInput>of() : inputs) {
                if (input != null && input.name() != null && !input.name().isBlank()) {
                    var years = years(input.from(), input.until());
                    if (years != null) {
                        return Mono.error(new BadRequestException(years));
                    }
                    distinct.putIfAbsent(memberNameKey(input.name()), input);
                }
            }
            if (distinct.containsKey(memberNameKey(musician.name()))) {
                return Mono.error(new BadRequestException("An artist cannot be its own band."));
            }
            // Each Band is announced below, once, with its members: no announcement on creation
            var bands = Flux.fromIterable(distinct.values())
                    .concatMap(input -> artists.findOrCreate(input.name())
                            .map(band -> new Artists.Member(band.id(), input.from(), input.until())))
                    .collectList();
            return artists.bandMemberships(id).collectList()
                    .flatMap(before -> bands
                            // Only a Band has members: check the kinds as stored
                            .flatMap(after -> artists.findAllById(after.stream().map(Artists.Member::id).toList())
                                    .any(band -> band.kind() == ArtistKind.MUSICIAN)
                                    .flatMap(hasMusician -> hasMusician
                                            ? Mono.<List<String>>error(conflict("A musician cannot be a band."))
                                            : artists.replaceBands(id, after).thenReturn(changedBands(before, after)))))
                    .flatMap(changed -> toDto(musician).flatMap(dto -> announce(dto, Origin.ACCOUNT))
                            .flatMap(dto -> Flux.fromIterable(changed)
                                    .concatMap(bandId -> artists.find(bandId).flatMap(this::toDto).flatMap(band -> announce(band, Origin.ACCOUNT)))
                                    .then(Mono.just(dto))));
        });
    }

    /** The ids of the Bands joined, left or whose years changed, from the memberships before to the Bands after, each once. */
    private static List<String> changedBands(List<Membership> before, List<Artists.Member> after) {
        var was = new LinkedHashMap<String, Artists.Member>();
        before.forEach(membership -> was.put(membership.artist().id(),
                new Artists.Member(membership.artist().id(), membership.from(), membership.until())));
        var changed = new LinkedHashSet<String>();
        after.stream().filter(band -> !band.equals(was.get(band.id()))).forEach(band -> changed.add(band.id()));
        var kept = after.stream().map(Artists.Member::id).collect(Collectors.toSet());
        was.keySet().stream().filter(bandId -> !kept.contains(bandId)).forEach(changed::add);
        return List.copyOf(changed);
    }

    /**
     * Replaces the details of the Artist by these, all declared by an Account; a blank or absent one clears it. Fails
     * with 400 for a year out of range or a website that is not an http or https URL.
     */
    @ReactiveTransactional
    public Mono<ArtistDTO> setDetails(String id, String origin, Integer activeSince, List<String> instruments, String bio, String website) {
        return existing(id).flatMap(artist -> {
            var details = Mono.fromSupplier(() -> new ArtistDetails(text("origin", origin, MAX_ORIGIN), year("activeSince", activeSince),
                    instruments(instruments), text("bio", bio, MAX_BIO), website(website)));
            return details.flatMap(valid -> artists.setDetails(id, valid))
                    .then(Mono.defer(() -> toDto(artist)))
                    .flatMap(dto -> announce(dto, Origin.ACCOUNT));
        });
    }

    /** Stores the image as the Artist's photo, declared. The caller has checked its type and size. */
    @ReactiveTransactional
    public Mono<Void> setPhoto(String id, byte[] image, String contentType) {
        return existing(id)
                .flatMap(artist -> covers.store(photoKey(id), image, contentType)
                        .then(artists.markPhoto(id, null))
                        .then(Mono.defer(() -> toDto(artist)))
                        .flatMap(dto -> announce(dto, Origin.ACCOUNT)))
                .then();
    }

    /** Deletes the Artist's photo, with its stored image; nothing to do when there is none. */
    @ReactiveTransactional
    public Mono<Void> removePhoto(String id) {
        return existing(id)
                .flatMap(artist -> covers.delete(photoKey(id))
                        .then(artists.clearPhoto(id))
                        .then(Mono.defer(() -> toDto(artist)))
                        .flatMap(dto -> announce(dto, Origin.ACCOUNT)))
                .then();
    }

    /** The key of the Artist's photo in the cover store; no Album id contains a slash. */
    public static String photoKey(String id) {
        return "artist/" + id;
    }

    /** A Band member by name, with the years of the membership when known. */
    public record MemberInput(String name, Integer from, Integer until) {
    }

    /** A Band a Musician belongs to, by name, with the years of the membership when known. */
    public record BandInput(String name, Integer from, Integer until) {
    }

    /**
     * Stores what a source found: the Artist is created when absent; its kind is set when it has none or one found by a
     * lower-priority source, unless Members or Bands would stop that kind; the Members of a Band are replaced when none
     * or all found by a lower-priority source. Declared values stay.
     */
    @ReactiveTransactional
    public Mono<ArtistDTO> classify(ClassifyArtist command) {
        if (command.source() == null || command.source().isBlank()) {
            return Mono.error(new BadRequestException("A found value needs its source."));
        }
        return artists.findOrCreate(command.name())
                .switchIfEmpty(Mono.error(() -> new BadRequestException("An artist needs a name.")))
                .flatMap(artist -> toDto(artist).flatMap(before -> fillKind(artist, command)
                        .then(Mono.defer(() -> fillMembers(artist, command)))
                        .then(Mono.defer(() -> fillDetails(artist, command)))
                        .then(Mono.defer(() -> existing(artist.id()).flatMap(this::toDto)))
                        // What the System found shows on open pages like what an Account sets
                        .flatMap(after -> after.equals(before) ? Mono.just(after) : announce(after, Origin.ENRICHMENT))));
    }

    /**
     * Stores a photo found by a source, after the checks of an upload; empty when the image is rejected, the Artist is
     * unknown, or its photo is declared or found by a source that is not outranked.
     */
    @ReactiveTransactional
    public Mono<ArtistDTO> fillPhoto(FillArtistPhoto command) {
        if (command.source() == null || command.source().isBlank()) {
            return Mono.error(new BadRequestException("A found value needs its source."));
        }
        var image = command.image();
        var type = image == null || image.length > ImageType.MAX_BYTES ? Optional.<String>empty() : ImageType.of(image);
        if (type.isEmpty()) {
            return Mono.empty();
        }
        return artists.findByName(command.name())
                .filterWhen(artist -> artists.photoReplaceable(artist.id(), command.outranks()))
                .flatMap(artist -> covers.store(photoKey(artist.id()), image, type.get())
                        .then(artists.markPhoto(artist.id(), command.source()))
                        .then(Mono.defer(() -> toDto(artist)))
                        .flatMap(dto -> announce(dto, Origin.ENRICHMENT)));
    }

    private Mono<Void> fillDetails(Artist artist, ClassifyArtist command) {
        var id = artist.id();
        var origin = blankToNull(command.origin());
        var bio = text("bio", command.bio(), MAX_BIO);
        var bioUrl = blankToNull(command.bioUrl()) == null || !isWebsite(command.bioUrl().strip()) ? null : command.bioUrl().strip();
        var website = blankToNull(command.website());
        // A found value that would not be accepted from an Account is left out, like a kind that members would contradict
        var validWebsite = website == null || !isWebsite(website) ? null : website;
        var validYear = command.activeSince() != null && isYear(command.activeSince()) ? command.activeSince() : null;
        var instruments = distinct(command.instruments());
        return Mono.when(
                origin == null ? Mono.empty() : artists.fillDetail(id, "origin", origin, command.source(), command.outranks()),
                validYear == null ? Mono.empty() : artists.fillDetail(id, "activeSince", validYear, command.source(), command.outranks()),
                bio == null ? Mono.empty() : artists.fillBio(id, bio, bioUrl, command.source(), command.outranks()),
                validWebsite == null ? Mono.empty() : artists.fillDetail(id, "website", validWebsite, command.source(), command.outranks()),
                instruments.isEmpty() ? Mono.empty() : artists.fillInstruments(id, instruments, command.source(), command.outranks()));
    }

    private Mono<Void> fillKind(Artist artist, ClassifyArtist command) {
        var kind = command.kind();
        if (kind == null || kind == artist.kind()) {
            return Mono.empty();
        }
        // A found kind that members or bands would contradict is left as it is
        var members = kind == ArtistKind.BAND ? Flux.<Artist>empty() : artists.members(artist.id());
        var bands = kind == ArtistKind.BAND ? artists.bands(artist.id()) : Flux.<Artist>empty();
        return members.concatWith(bands).hasElements()
                .flatMap(blocked -> blocked ? Mono.<Boolean>empty()
                        : artists.fillKind(artist.id(), kind, command.source(), command.outranks()))
                .then();
    }

    private Mono<Void> fillMembers(Artist stored, ClassifyArtist command) {
        return artists.find(stored.id())
                .filter(artist -> artist.kind() == ArtistKind.BAND && !command.members().isEmpty())
                .filterWhen(artist -> artists.membersReplaceable(artist.id(), command.outranks()))
                .flatMap(band -> {
                    var distinct = new LinkedHashMap<String, String>();
                    for (var name : command.members()) {
                        if (name != null && !name.isBlank()) {
                            distinct.putIfAbsent(memberNameKey(name), name.trim());
                        }
                    }
                    distinct.remove(memberNameKey(band.name()));
                    var years = new LinkedHashMap<String, ClassifyArtist.Years>();
                    command.memberYears().forEach((name, found) -> years.put(memberNameKey(name), found));
                    return Flux.fromIterable(distinct.values()).concatMap(artists::findOrCreate)
                            .filter(member -> member.kind() != ArtistKind.BAND)
                            .map(member -> {
                                var found = years.get(memberNameKey(member.name()));
                                // Years that cannot be a membership's are left out, as an Account's would be refused
                                var valid = found != null && years(found.from(), found.until()) == null ? found : null;
                                return new Artists.Member(member.id(), valid == null ? null : valid.from(), valid == null ? null : valid.until());
                            })
                            .collectList()
                            .filter(found -> !found.isEmpty())
                            .flatMap(found -> artists.fillMembers(band.id(), found, command.source()));
                });
    }

    static List<String> distinctMemberNames(List<String> names) {
        var distinct = new LinkedHashMap<String, String>();
        for (var name : names == null ? List.<String>of() : names) {
            if (name != null && !name.isBlank()) {
                var trimmed = name.trim();
                distinct.putIfAbsent(memberNameKey(trimmed), trimmed);
            }
        }
        return List.copyOf(distinct.values());
    }

    private static String memberNameKey(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }

    private Mono<Artist> existing(String id) {
        return artists.find(id).switchIfEmpty(Mono.error(() -> new NotFoundException("No artist " + id)));
    }

    private Mono<ArtistDTO> toDto(Artist artist) {
        // Re-read the Artist: its kind may have changed with the members, and its details with the call
        return artists.find(artist.id()).flatMap(current -> {
            var members = current.kind() == ArtistKind.BAND ? refs(artists.memberships(current.id())) : Mono.just(List.<ArtistDTO.Ref>of());
            var bands = current.kind() == ArtistKind.MUSICIAN ? refs(artists.bandMemberships(current.id())) : Mono.just(List.<ArtistDTO.Ref>of());
            return Mono.zip(members, bands, artists.instruments(current.id()).collectList(), artists.counts(current.id()))
                    .map(all -> new ArtistDTO(current.id(), current.name(), current.kind(), AlbumMapper.provenance(current.kind(), current.kindSource()),
                            all.getT1(), all.getT2(), current.origin(), current.activeSince(), all.getT3(), current.bio(), current.bioUrl(), current.website(),
                            current.hasPhoto() ? "/api/artists/" + current.id() + "/photo" : null, current.detailSources(),
                            all.getT4().tracks(), all.getT4().albums(), all.getT4().tunes(), completeness(current, all.getT3()), List.of()));
        });
    }

    private Mono<ArtistDTO> announce(ArtistDTO artist, Origin origin) {
        return events.publish(new ArtistChanged(artist, origin)).thenReturn(artist);
    }

    /**
     * The Artist of this name, created when there is none, as {@link Artists#findOrCreate} does; when this call created
     * it, {@link ArtistChanged} announces it with the origin, so that it can be enriched. Empty for a blank name. Needs
     * a transaction, whose commit lets the listeners see the Artist.
     */
    public Mono<Artist> findOrCreate(String name, Origin origin) {
        return artists.findOrCreateReported(name)
                .flatMap(found -> found.created()
                        ? toDto(found.artist()).flatMap(dto -> announce(dto, origin)).thenReturn(found.artist())
                        : Mono.just(found.artist()));
    }

    private static Mono<List<ArtistDTO.Ref>> refs(Flux<Membership> memberships) {
        return memberships.map(membership -> new ArtistDTO.Ref(membership.artist().id(), membership.artist().name(), membership.from(), membership.until()))
                .collectList();
    }

    static final int MAX_NAME = 200;
    private static final int MAX_ORIGIN = 200;
    private static final int MAX_BIO = 10_000;
    private static final int MAX_WEBSITE = 2_000;
    private static final int MAX_INSTRUMENT = 100;
    private static final int MAX_INSTRUMENTS = 50;

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String text(String field, String value, int max) {
        var text = blankToNull(value);
        if (text != null && text.length() > max) {
            throw new BadRequestException("The " + field + " is longer than " + max + " characters.");
        }
        return text;
    }

    private static boolean isYear(int year) {
        return year >= 1000 && year <= Year.now().getValue();
    }

    private static Integer year(String field, Integer value) {
        if (value != null && !isYear(value)) {
            throw new BadRequestException("The " + field + " is not a year.");
        }
        return value;
    }

    /** Why these years cannot be those of a membership; null when they can. */
    private static String years(Integer from, Integer until) {
        if (from != null && !isYear(from) || until != null && !isYear(until)) {
            return "A membership year is not a year.";
        }
        return from != null && until != null && until < from ? "A membership cannot end before it starts." : null;
    }

    private static boolean isWebsite(String value) {
        try {
            var uri = new URI(value);
            return uri.getHost() != null && uri.getScheme() != null
                    && (uri.getScheme().equalsIgnoreCase("http") || uri.getScheme().equalsIgnoreCase("https"));
        } catch (URISyntaxException e) {
            return false;
        }
    }

    private static String website(String value) {
        var website = text("website", value, MAX_WEBSITE);
        if (website != null && !isWebsite(website)) {
            throw new BadRequestException("The website is not an http or https URL.");
        }
        return website;
    }

    /** The names without blanks and repeats (ignoring case), in order, trimmed. */
    private static List<String> distinct(List<String> names) {
        var distinct = new LinkedHashMap<String, String>();
        for (var name : names == null ? List.<String>of() : names) {
            if (name != null && !name.isBlank()) {
                distinct.putIfAbsent(name.strip().toLowerCase(Locale.ROOT), name.strip());
            }
        }
        return List.copyOf(distinct.values());
    }

    private static List<String> instruments(List<String> names) {
        var instruments = distinct(names);
        if (instruments.size() > MAX_INSTRUMENTS || instruments.stream().anyMatch(name -> name.length() > MAX_INSTRUMENT)) {
            throw new BadRequestException("Too many instruments, or one is too long.");
        }
        return instruments;
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
