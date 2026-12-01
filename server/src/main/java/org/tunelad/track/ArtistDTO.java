package org.tunelad.track;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Map;

/** An Artist with its kind, its details and, by kind, its members or the bands it belongs to. */
@Schema(title = "Artist", description = "A musician, a band or a not yet classified artist")
public record ArtistDTO(
		String id,
		String name,
		@Schema(description = "Absent while the artist is not classified", nullable = true)
		ArtistKind kind,
		@Schema(description = "Provenance of the kind: `declared` when an Account set it, else the id of the source that found it (`declared-bands` for a Band recognised from a declared Band of the same name, `thesession`, `wikipedia`); absent while the artist is not classified", nullable = true, example = "declared")
		String kindSource,
		@Schema(description = "The musicians of a band, ordered by name, with the years of their membership; empty for anything else")
		List<Ref> members,
		@Schema(description = "The bands a musician belongs to, ordered by name, with the years of their membership; empty for anything else")
		List<Ref> bands,
		@Schema(description = "Where the artist is from; absent when unknown", nullable = true, example = "Manchester")
		String origin,
		@Schema(description = "The year the artist started; absent when unknown", nullable = true, example = "1990")
		Integer activeSince,
		@Schema(description = "The instruments played, ordered by name, unique ignoring case; empty when unknown", example = "[\"flute\", \"uilleann pipes\"]")
		List<String> instruments,
		@Schema(description = "A biography; absent when unknown", nullable = true)
		String bio,
		@Schema(description = "An http or https URL; absent when unknown", nullable = true, example = "https://example.org")
		String website,
		@Schema(description = "Where the photo is served, `/api/artists/{id}/photo`; absent when the artist has no photo", nullable = true)
		String photoUrl,
		@Schema(description = "The source of each detail that has a value, by detail (`origin`, `activeSince`, `instruments`, `bio`, `website`, `photo`): `declared` when an Account set it, else the id of the source that found it")
		Map<String, String> detailSources,
		@Schema(description = "The number of Tracks by the artist", example = "12")
		long trackCount,
		@Schema(description = "The number of Albums by the artist", example = "2")
		long albumCount,
		@Schema(description = "The number of distinct Tunes performed on the artist's Tracks", example = "30")
		long tuneCount
) {

	@Schema(title = "ArtistRef", description = "An artist named by id; as a member or a band it carries the years of the membership")
	public record Ref(
			String id,
			String name,
			@Schema(description = "The year the membership started; absent when unknown or when this is not a membership", nullable = true)
			Integer from,
			@Schema(description = "The year the membership ended; absent when unknown, still going or not a membership", nullable = true)
			Integer until) {
	}
}
