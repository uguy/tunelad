package org.tunelad.track.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.Origin;
import org.tunelad.infrastructure.ReactiveTransactional;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.command.ClassifyArtist;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import static org.tunelad.track.internal.ArtistRules.conflict;
import static org.tunelad.track.internal.ArtistRules.years;

/**
 * The rules of Artist kinds: only a Band has members, its members are Musicians, a Band is nobody's member, and
 * an Artist that has members, or is a member, keeps a kind that allows it.
 */
@Service
@RequiredArgsConstructor
public class ArtistMembership {

    private final Artists artists;

    private final ArtistViews views;

    /** Sets the kind (null unclassifies). Conflicts when that would leave members without a Band or a Band as a member. */
    @ReactiveTransactional
    public Mono<ArtistDTO> setKind(String id, ArtistKind kind) {
        return views.existing(id)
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
                .flatMap(views::toDto)
                .flatMap(dto -> views.announce(dto, Origin.ACCOUNT));
    }

    /**
     * Replaces the members of a Band by the Artists of these names, created on first use and made Musicians, with the
     * years they were members. Fails with 400 for an invalid year or one whose end is before its start.
     */
    @ReactiveTransactional
    public Mono<ArtistDTO> replaceMembers(String id, List<MemberInput> inputs) {
        return views.existing(id).flatMap(band -> {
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
                    .concatMap(input -> views.findOrCreate(input.name(), Origin.ACCOUNT)
                            .map(member -> new Artists.Member(member.id(), input.from(), input.until())))
                    .collectList()
                    // A Band is never a member: check the kinds as stored
                    .flatMap(members -> artists.findAllById(members.stream().map(Artists.Member::id).toList())
                            .any(member -> member.kind() == ArtistKind.BAND)
                            .flatMap(hasBand -> hasBand
                                    ? Mono.<Void>error(conflict("A band cannot be a member of a band."))
                                    : artists.replaceMembers(id, members)))
                    .then(Mono.defer(() -> views.toDto(band)))
                    .flatMap(dto -> views.announce(dto, Origin.ACCOUNT));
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
        return views.existing(id).flatMap(musician -> {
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
                    .flatMap(changed -> views.toDto(musician).flatMap(dto -> views.announce(dto, Origin.ACCOUNT))
                            .flatMap(dto -> Flux.fromIterable(changed)
                                    .concatMap(bandId -> artists.find(bandId).flatMap(views::toDto).flatMap(band -> views.announce(band, Origin.ACCOUNT)))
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

    /** A Band member by name, with the years of the membership when known. */
    public record MemberInput(String name, Integer from, Integer until) {
    }

    /** A Band a Musician belongs to, by name, with the years of the membership when known. */
    public record BandInput(String name, Integer from, Integer until) {
    }


    Mono<Void> fillKind(Artist artist, ClassifyArtist command) {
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

    Mono<Void> fillMembers(Artist stored, ClassifyArtist command) {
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

    static String memberNameKey(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }
}
