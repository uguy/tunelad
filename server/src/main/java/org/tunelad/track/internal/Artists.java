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

	/** Replaces the members of a Band by those found by the source; unclassified members become Musicians found by it. */
	Mono<Void> fillMembers(String bandId, List<String> memberIds, String source);

	/** Replaces the members of a Band and makes each of them a Musician. */
	Mono<Void> replaceMembers(String bandId, List<String> memberIds);
}
