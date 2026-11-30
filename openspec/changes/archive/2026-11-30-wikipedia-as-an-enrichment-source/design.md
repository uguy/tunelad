# Design

## Context

`EnrichmentSource` has `findAlbum`, `findArtist` and a default-empty `findTunes`. `EnrichmentPipeline` asks the sources in the order of `tunelad.enrichment.sources` (`EnrichmentProperties`), keeps the first non-empty answer, stores it with the Source id as Provenance and `outranked(source)` as the ids it may replace, and copies covers through `CoverFetcher`/`CoverStore`. `ThesessionRecordingSource` is the model of an external Source (`WebClient`, timeout, errors skipped by the pipeline). ADR 0003 (accepted): first answer wins, no merging, covers copied, each external Source's licensing/credentials/rate limits settled by its own ADR when its slice starts.

## Goals / Non-Goals

**Goals:** a `wikipedia` Source after `thesession` that fills Artist kind, Band members, Album release date and cover, never overriding earlier values, fully reactive.
**Non-Goals:** Tune composer/ABC, other languages, Spotify, any change to the pipeline's order logic or to `track` commands.

## Decisions

- **`WikipediaSource` in `enrichment.internal`**, id `wikipedia`, implementing `findArtist` and `findAlbum`; `findTunes` keeps the empty default. Added to the default order after `thesession`. No new module dependency: it only returns `ArtistFinding` / `AlbumFinding`, which the pipeline already stores.
- **MediaWiki Action API on English Wikipedia** (`https://en.wikipedia.org/w/api.php`, base URL configurable as `tunelad.enrichment.wikipedia-url` for tests, like `thesession-url`). Flow: `list=search` (query `<name> band|musician` for Artists, `<title> <artist> album` for Albums) to pick the best page, then `action=parse&prop=wikitext&section=0` to read the lead infobox. `format=json`, `formatversion=2`. Alternative considered: the REST summary endpoint, rejected because it carries no infobox fields (members, release date).
- **Infobox parsing** is a small pure function over the wikitext, tested on recorded fixtures: `Infobox musical artist` (`background` = `group_or_band` gives Band, `solo_singer`/`non_vocal_instrumentalist` gives Musician; members from `current_members` and `past_members`, stripping wiki links and notes) and `Infobox album` (`released`, parsed from `Start date` templates or plain dates, partial dates ignored; `cover`). A page whose infobox is of another kind, or has none, answers empty. Title match: the page title (ignoring case, punctuation, a leading "The", and a trailing parenthetical such as "(band)") must equal the Artist name or Album title, otherwise empty; for an Album the infobox artist must also match the Artist. No fuzzy matching.
- **Cover**: the album infobox `cover` file name is resolved to an image URL with `prop=imageinfo&iiprop=url`; the URL goes in `AlbumFinding.cover` and the existing `CoverFetcher` copies it (size, type, timeout, private-address limits). Never hotlinked.
- **Provenance and order**: stored with `wikipedia`; `outranked` of `wikipedia` is empty while it is last, and `thesession` outranks it, so nothing it finds replaces earlier values.
- **Politeness and licensing**: a descriptive User-Agent with a generic client name, no project owner or personal contact; one request chain per lookup, no parallel fan-out; the `timeout` property applies. Text facts (dates, names) are not copied prose. Album covers on Wikipedia are usually non-free: ADR 0004 records the decision to copy them (as the app stores them for display next to their Album only) or to leave covers out; the cover part of the Source is implemented per that ADR.
- **REST / OpenAPI**: no endpoint changes; the description of the Provenance source fields lists `wikipedia`.
- **Reactive**: only `WebClient` I/O, no blocking call; parsing is CPU-light and runs on the calling thread.

## Risks / Trade-offs

- Wikitext infoboxes vary a lot: the parser is strict and answers empty when unsure, so some Artists stay unfound (accepted; missing details stay empty).
- A same-named page about something else is guarded by the infobox type and the title match, not eliminated.
- Cover licensing: settled by ADR 0004 before implementing the cover.
- Wikipedia availability and rate limits: a down or slow Source is skipped, never retried.
