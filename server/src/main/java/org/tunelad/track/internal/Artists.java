package org.tunelad.track.internal;

import org.tunelad.track.ArtistKind;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.List;

public interface Artists {

	/**
	 * The Artist with this name, ignoring case and surrounding whitespace; created on first use, with the name
	 * trimmed. Empty for a blank name.
	 */
	Mono<Artist> findOrCreate(String name);

	/** Like {@link #findOrCreate}, and says whether this call created the Artist (a concurrent loser did not). */
	Mono<Created> findOrCreateReported(String name);

	/** An Artist and whether the call that returned it created it. */
	record Created(Artist artist, boolean created) {
	}

	/** The Artist with this name, ignoring case and surrounding whitespace; empty when there is none (nothing is created). */
	Mono<Artist> findByName(String name);

	/**
	 * The Bands of this name whose kind an Account declared, ignoring case, surrounding and repeated whitespace,
	 * punctuation and a leading "The"; ordered by name then id. Empty for a name with nothing left once normalised.
	 */
	Flux<Artist> findDeclaredBands(String name);

	/** The Artist with this id; empty when there is none. */
	Mono<Artist> find(String id);

	/** The artists with these ids; ids that match none are ignored. */
	Flux<Artist> findAllById(Collection<String> ids);

	/**
	 * Renames the Artist to this name, already trimmed. Fails with a {@link org.springframework.dao.DataIntegrityViolationException}
	 * when another Artist has the name ignoring case (the unique index on lower(name)).
	 */
	Mono<Void> rename(String id, String name);

	/** Sets the kind of the Artist (null unclassifies it). */
	Mono<Void> setKind(String id, ArtistKind kind);

	/** The members of a Band, ordered by name. */
	Flux<Artist> members(String bandId);

	/** The Bands a Musician belongs to, ordered by name. */
	Flux<Artist> bands(String musicianId);

	/**
	 * Sets the kind found by the source when the Artist has none, or when a source in {@code outranks} (one the finder
	 * outranks) found it; never changes a declared kind. Emits whether it changed.
	 */
	Mono<Boolean> fillKind(String id, ArtistKind kind, String source, Collection<String> outranks);

	/** Whether the Band has no member, or only members found by a source in {@code outranks}. */
	Mono<Boolean> membersReplaceable(String bandId, Collection<String> outranks);

	/** Replaces the members of a Band by those found by the source, with the years it dates; unclassified members become Musicians found by it. */
	Mono<Void> fillMembers(String bandId, List<Member> members, String source);

	/** Replaces the members of a Band, declared by an Account with their years, and makes each of them a Musician. */
	Mono<Void> replaceMembers(String bandId, List<Member> members);

	/**
	 * Replaces the Bands a Musician belongs to, each declared by an Account with the years of the membership (a
	 * {@link Member} whose id is the Band's), and leaves the other members of those Bands as they are. When there is at
	 * least one Band, each of them becomes a Band and the Artist a Musician, declared unless already classified.
	 */
	Mono<Void> replaceBands(String musicianId, List<Member> bands);

	/** The members of a Band, ordered by name, with their years. */
	Flux<Membership> memberships(String bandId);

	/** The Bands a Musician belongs to, ordered by name, with the years of the membership. */
	Flux<Membership> bandMemberships(String musicianId);

	/** A Musician's place in a Band as an Account declares it: the Artist's id and the years, null when unknown. */
	record Member(String id, Integer from, Integer until) {
	}

	/**
	 * Replaces the origin, year, instruments, bio and website of the Artist by these, all declared by an Account: a
	 * null (or empty) value clears the detail and its source. The photo is left as it is.
	 */
	Mono<Void> setDetails(String id, ArtistDetails details);

	/**
	 * Sets the detail found by the source ({@code origin}, {@code activeSince}, {@code bio} or {@code website}) when the
	 * Artist has none, or when a source in {@code outranks} found it; never changes a declared one. Emits whether it changed.
	 */
	Mono<Boolean> fillDetail(String id, String detail, Object value, String source, Collection<String> outranks);

	/**
	 * Sets the bio found by the source, with the article it is an extract of (null for none), when the Artist has none or
	 * one found by a source in {@code outranks}. Emits whether it changed.
	 */
	Mono<Boolean> fillBio(String id, String bio, String bioUrl, String source, Collection<String> outranks);

	/** Whether the Artist has no photo, or one found by a source in {@code outranks}. */
	Mono<Boolean> photoReplaceable(String id, Collection<String> outranks);

	/** Like {@link #fillDetail} for the instruments, which are replaced as a whole. */
	Mono<Boolean> fillInstruments(String id, List<String> names, String source, Collection<String> outranks);

	/** The instruments of the Artist, ordered by name. */
	Flux<String> instruments(String id);

	/** The Tracks, Albums and distinct Tunes of the Artist. */
	Mono<ArtistCounts> counts(String id);

	/** Records that the Artist has a photo in the cover store, from the source (null: an Account). */
	Mono<Void> markPhoto(String id, String source);

	/** Records that the Artist has no photo. */
	Mono<Void> clearPhoto(String id);

	/**
	 * Up to {@code limit} Artists matching the query, in the order of its sort (by count, most first, then name, then id),
	 * those after the position when {@code afterId} is not null; {@code afterCount} and {@code afterNameKey} are the
	 * position's count (zero for the sort by name) and lower-cased name.
	 */
	Flux<ArtistRow> findPage(ArtistQuery query, long afterCount, String afterNameKey, String afterId, int limit);

	/** A Tune and the number of the Artist's Tracks that have a resolved Performance of it. */
	record TuneCount(String tuneId, long tracks) {
	}

	/** The Tunes performed on most of the Artist's Tracks, most first (ties by id), at most {@code limit}. */
	Flux<TuneCount> topTunes(String artistId, int limit);
}
