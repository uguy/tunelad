package org.tunelad.track.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.infrastructure.ReactiveTransactional;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.media.CoverStore;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.event.ArtistChanged;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/**
 * The rules of Artist kinds: only a Band has members, its members are Musicians, a Band is nobody's member, and
 * an Artist that has members, or is a member, keeps a kind that allows it.
 */
@Service
@RequiredArgsConstructor
public class ArtistService {

    private final Artists artists;

    private final TransactionalEvents events;

    private final CoverStore covers;

    @ReactiveTransactional(readOnly = true)
    public Mono<ArtistDTO> find(String id) {
        return existing(id).flatMap(this::toDto);
    }

    /** The Artist of this name, with its members; empty when there is none. */
    @ReactiveTransactional(readOnly = true)
    public Mono<ArtistDTO> findByName(String name) {
        return artists.findByName(name).flatMap(this::toDto);
    }

    /** The Bands an Account declared whose name matches this one ignoring case, whitespace, punctuation and a leading "The". */
    @ReactiveTransactional(readOnly = true)
    public Flux<ArtistDTO> findDeclaredBands(String name) {
        return artists.findDeclaredBands(name).concatMap(this::toDto);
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
                .flatMap(this::announce);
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
                    distinct.putIfAbsent(input.name().trim().toLowerCase(Locale.ROOT), input);
                }
            }
            if (distinct.containsKey(band.name().trim().toLowerCase(Locale.ROOT))) {
                return Mono.error(new BadRequestException("A band cannot be its own member."));
            }
            return Flux.fromIterable(distinct.values())
                    .concatMap(input -> artists.findOrCreate(input.name())
                            .map(member -> new Artists.Member(member.id(), input.from(), input.until())))
                    .collectList()
                    // A Band is never a member: check the kinds as stored
                    .flatMap(members -> artists.findAllById(members.stream().map(Artists.Member::id).toList())
                            .any(member -> member.kind() == ArtistKind.BAND)
                            .flatMap(hasBand -> hasBand
                                    ? Mono.<Void>error(conflict("A band cannot be a member of a band."))
                                    : artists.replaceMembers(id, members)))
                    .then(Mono.defer(() -> toDto(band)))
                    .flatMap(this::announce);
        });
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
                    .flatMap(this::announce);
        });
    }

    /** Stores the image as the Artist's photo, declared. The caller has checked its type and size. */
    @ReactiveTransactional
    public Mono<Void> setPhoto(String id, byte[] image, String contentType) {
        return existing(id)
                .flatMap(artist -> covers.store(photoKey(id), image, contentType)
                        .then(artists.markPhoto(id, null))
                        .then(Mono.defer(() -> toDto(artist)))
                        .flatMap(this::announce))
                .then();
    }

    /** Deletes the Artist's photo, with its stored image; nothing to do when there is none. */
    @ReactiveTransactional
    public Mono<Void> removePhoto(String id) {
        return existing(id)
                .flatMap(artist -> covers.delete(photoKey(id))
                        .then(artists.clearPhoto(id))
                        .then(Mono.defer(() -> toDto(artist)))
                        .flatMap(this::announce))
                .then();
    }

    /** The key of the Artist's photo in the cover store; no Album id contains a slash. */
    public static String photoKey(String id) {
        return "artist/" + id;
    }

    /** A Band member by name, with the years of the membership when known. */
    public record MemberInput(String name, Integer from, Integer until) {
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
                .flatMap(artist -> fillKind(artist, command)
                        .then(Mono.defer(() -> fillMembers(artist, command)))
                        .then(Mono.defer(() -> fillDetails(artist, command)))
                        .then(Mono.defer(() -> existing(artist.id()).flatMap(this::toDto))));
    }

    private Mono<Void> fillDetails(Artist artist, ClassifyArtist command) {
        var id = artist.id();
        var origin = blankToNull(command.origin());
        var bio = blankToNull(command.bio());
        var website = blankToNull(command.website());
        // A found value that would not be accepted from an Account is left out, like a kind that members would contradict
        var validWebsite = website == null || !isWebsite(website) ? null : website;
        var validYear = command.activeSince() != null && isYear(command.activeSince()) ? command.activeSince() : null;
        var instruments = distinct(command.instruments());
        return Mono.when(
                origin == null ? Mono.empty() : artists.fillDetail(id, "origin", origin, command.source(), command.outranks()),
                validYear == null ? Mono.empty() : artists.fillDetail(id, "activeSince", validYear, command.source(), command.outranks()),
                bio == null ? Mono.empty() : artists.fillDetail(id, "bio", bio, command.source(), command.outranks()),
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
                            distinct.putIfAbsent(name.trim().toLowerCase(Locale.ROOT), name.trim());
                        }
                    }
                    distinct.remove(band.name().trim().toLowerCase(Locale.ROOT));
                    return Flux.fromIterable(distinct.values()).concatMap(artists::findOrCreate)
                            .filter(member -> member.kind() != ArtistKind.BAND)
                            .map(Artist::id).collectList()
                            .filter(ids -> !ids.isEmpty())
                            .flatMap(ids -> artists.fillMembers(band.id(), ids, command.source()));
                });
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
                            all.getT1(), all.getT2(), current.origin(), current.activeSince(), all.getT3(), current.bio(), current.website(),
                            current.hasPhoto() ? "/api/artists/" + current.id() + "/photo" : null, current.detailSources(),
                            all.getT4().tracks(), all.getT4().albums(), all.getT4().tunes()));
        });
    }

    private Mono<ArtistDTO> announce(ArtistDTO artist) {
        return events.publish(new ArtistChanged(artist)).thenReturn(artist);
    }

    private static Mono<List<ArtistDTO.Ref>> refs(Flux<Membership> memberships) {
        return memberships.map(membership -> new ArtistDTO.Ref(membership.artist().id(), membership.artist().name(), membership.from(), membership.until()))
                .collectList();
    }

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
