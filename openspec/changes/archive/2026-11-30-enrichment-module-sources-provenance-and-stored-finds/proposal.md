Issue: #867

# Proposal

## Why

Dropping an audio file today gives a Track with only what its tags say: an Album title with no cover or release date, an unclassified Artist, Tunes with no composer. The README promises that these are discovered from every available source. ADR 0003 (accepted) decides how: a new `enrichment` module that reacts to `track` events in the background, asks pluggable sources, and stores what it finds through commands. This slice builds the module, the source abstraction, thesession.org as the first source, and Provenance on the stored values.

## What Changes

- New Modulith module `enrichment`, depending only on the `command` and `event` named interfaces of `track` and `tune` (plus `media`, `infrastructure`).
- Source abstraction with a fixed, configured order: declared data, declared Albums, thesession.org, Wikipedia, Spotify. First answer wins, nothing is merged. Only declared data, declared Albums and thesession.org exist after this slice; Wikipedia and Spotify slots stay for their own slices (and ADRs).
- Triggered by `NewTrackSaved` / `TrackUpdated`, fully in the background: an unreachable or slow source is skipped, the Track is left to review, retry is manual (no scheduler).
- Whatever is found and absent from the app is stored: a new Album from tags alone (matched by Artist + title, ignoring case and surrounding whitespace), new Artists, new Tunes. A Session recording never gets an Album searched.
- Provenance (declared, or the source id) on Album cover and release date, Artist kind and Band members. A found value fills an empty one and never replaces a declared one; an Account's edit always wins over a later import.
- Covers are fetched by `enrichment` and copied into `media` (served by the app), never hotlinked.
- **Bug fix**: a Track's Artist and Album title, whether declared at upload or edit, read from the tags, or hinted by the import directory, are only kept as text on the Track: no Album is stored and the Track is on none. `track` now stores, as best effort, whatever the Track names: the Artist when named, the Album when titled, even with no Artist (the Album then has no Artist until the Track gets one). Albums match on Artist and title, ignoring case and surrounding whitespace; a Session recording gets no Album. This does not depend on any source.
- New commands: `track::command` (fill Album, classify Artist, add Band members, all carrying a source) and `tune::command` (fill a Tune's composer and Reference transcription when empty).
- `GLOSSARY.md`: **Provenance** and **Session recording** exist already; add **Source** (a place enrichment asks for found values, in a fixed order) and extend **Provenance** to Album cover and date, Artist kind and Band members.
- REST: additive. Album, Artist DTOs expose the Provenance of their fields; Album `coverUrl` points at an app-served cover for found covers. No breaking change. UI: show the found/declared mark where an Account can correct a value (kept minimal; the review queue itself is a later slice).

## Capabilities

### New Capabilities
- `enrichment`: background discovery of what a Track lacks (Album, cover, release date, Artist kind, Band members, Tunes' composer and Reference transcription) from ordered sources, with Provenance and manual retry semantics.

### Modified Capabilities
- `track`: a Track with an Album title and an Artist is put on a stored Album (bug fix); Albums and Artists record the Provenance of their cover, release date, kind and members; commands let `enrichment` fill them without overriding declared values.
- `media`: covers are stored and served by the app.
- `tune`: a Tune's empty composer and Reference transcription can be filled by a found value.

## Out of scope

- Wikipedia and Spotify sources (each needs its own ADR on licensing, credentials, rate limits), Bandcamp, web search.
- The "to review" queue and filter in the UI, and any retry button or scheduler.
- Directory-shape hints for Albums (already handled by the import queue) and Identification changes.
- Merging values from several sources.

## Impact

- Code: new `server/.../enrichment` package; `track` (Album/Artist Provenance, commands, DTOs), `tune` (command), `media` (cover storage and endpoint), Liquibase changelogs for Provenance columns, `application.yml` source order and thesession.org settings, OpenAPI description.
- PR title: `feat(enrichment): fill albums, artists and tunes from sources`
