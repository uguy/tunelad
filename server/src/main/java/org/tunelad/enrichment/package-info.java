/**
 * Enrichment: after a Track is saved or changed, asks sources, in a configured order (declared data, MusicBrainz,
 * thesession.org, irishtune.info, Wikipedia), for what it lacks (an Album's release date and cover, an Artist's kind and Band members,
 * a Tune's author, Reference transcription and usual key) and stores what they find through the commands of
 * {@code track} and {@code tune} (a found cover is copied into {@code media} first), in the background. The first
 * source that answers for a value wins; values are never merged, a failing or slow source is skipped, and nothing is
 * retried automatically. An Account can also ask for an Album, an Artist, a Tune or a Track to be enriched now
 * ({@code POST /api/{albums,artists,tunes,tracks}/{id}/enrich}): an Album's track list becomes Catalogue Tracks, an Artist
 * gets its details, photo and short bio (a Wikipedia extract, else a generated one), a Tune its author, transcription and key.
 * The same searches run by themselves, one entity at a time in the background, for an Album, an Artist or a Tune that an
 * Account or an upload adds or edits ({@code AlbumChanged}, {@code ArtistChanged}, {@code TuneChanged}); an attempt is
 * remembered so that it is not repeated, and what enrichment itself stores or a bulk import creates never starts one.
 */
@org.springframework.modulith.ApplicationModule(
		allowedDependencies = { "infrastructure", "track", "track::event", "track::command", "media", "tune", "tune::command", "tune::event", "account" }
)
@org.springframework.lang.NonNullApi
package org.tunelad.enrichment;
