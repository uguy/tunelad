# Design

## Context

ADR 0003 fixes the shape (see proposal). Today: `track` owns Albums (`track_albums`: cover_url, release_date), Artists (`track_artists.kind`) and `track_band_members`, and publishes `NewTrackSaved`, `TrackUpdated`, `AlbumChanged` (`track::event`). `track::command` already has `ApplyTags` and `ProposePerformances`, system commands carrying no account. `tune` exposes `TuneCatalog.findOrImport(owner, sourceId)` and a `ThesessionTuneSource` (internal). `media` exposes `MediaStore` (audio, keyed). `identification` publishes no events, so enrichment is driven by `track` events only.

**Bug being fixed:** `Track.album` is a plain text column (`DefaultTrackService` sets it from the upload command, `ApplyTags`, `UpdateTrackCommand` and the album hint); `albumId` is set only when attaching to a Catalogue Track. So an Album title never reaches `track_albums`.

## Goals / Non-Goals

**Goals:** a pluggable, ordered, background enrichment with Provenance; thesession.org as first source.
**Non-Goals:** other sources, review queue, retry UI/scheduler.

## Decisions

- **Album linking lives in `track`, not `enrichment`**: after the Artist is resolved on upload, `ApplyTags` and edit, `DefaultTrackService` resolves the Track's Album title to an Album by (Artist or none, lower(trim(title))), creating it if absent, and sets `albumId` (position null; the unique position index ignores nulls), publishing `AlbumChanged`. Best effort: each step runs on what is present, and a failure to store the Album is logged and does not fail the upload or tag application (the text stays on the Track). `track_albums.artist_id` becomes nullable (Liquibase; `AlbumDTO.artist`/`artistId` already nullable in the schema, update OpenAPI), with a unique index on (coalesce(artist_id, ''), lower(trim(title))) so concurrent creation is safe (insert-or-select on conflict). Changing the title or Artist re-links (an Artist-less Album is not reused once the Artist is known); clearing the title unlinks without deleting the Album. Catalogue Track attach keeps its path. The text `album` column stays (the Track DTO still shows it). Existing Tracks with an album title and no `albumId` are linked by a data migration. `enrichment` then only fills these Albums' gaps.
- **Module `enrichment`**: `allowedDependencies = {infrastructure, track::event, track::command, tune, tune::command, media}`. A `@ApplicationModuleListener` on `NewTrackSaved` and `TrackUpdated` (async, own transaction) runs the pipeline; failures are logged and swallowed per source.
- **Source abstraction** `EnrichmentSource` (internal): `Mono<AlbumFinding>`, `Mono<ArtistFinding>`, `Mono<TuneFinding>` lookups, each empty when it does not know. An ordered `List<EnrichmentSource>` bean built from `tunelad.enrichment.sources` config; the pipeline takes the first non-empty answer per value (no merging). "Declared data" and "declared Albums" are read-side lookups through `track` (a track command/event payload already carries the Track, Artist and matching Album via `AlbumChanged`/DTOs; add a `track` query only if the DTOs lack it, as a public `track` interface).
- **Provenance** as a nullable text column per value: `cover_source`, `release_date_source` on `track_albums`, `kind_source` on `track_artists`, `source` on `track_band_members`; `null`/`declared` means an Account set it, otherwise the source id (`thesession`). Existing rows are treated as declared. Fill commands apply `WHERE value IS NULL` (conditional update), so concurrent runs and re-runs cannot overwrite; a user edit sets the source to declared.
- **Commands**: `track::command.FillAlbum(albumId|artist+title, coverKey, releaseDate, source)`, `ClassifyArtist(name, kind, members, source)`; `tune::command.FillTune(tuneId, author, abc, source)`. New Albums and Artists are created by the same command (match by Artist + title / name, ignoring case and whitespace, using the existing lower() unique indexes).
- **Covers**: enrichment downloads with `WebClient` (size and content-type limits, timeout) and stores through a new `media` interface `CoverStore` (key = album id); `track` stores a cover URL `/api/albums/{id}/cover` and serves it via `media`'s controller. Never hotlinked.
- **thesession.org source**: reuses the existing HTTP client settings (`ThesessionTuneSource` in `tune` stays internal; enrichment gets its own `ThesessionRecordingSource`). Recording lookup by Artist + Album title returns what the page offers. What it exposes is recorded in "thesession.org findings": neither a cover nor a release date, so `ThesessionRecordingSource` finds no Album details and the cover path is built and tested against the source abstraction only.
- **Blocking**: none; all I/O through WebClient/R2DBC.
- **OpenAPI**: `AlbumDTO` gains `coverSource`, `releaseDateSource`; `ArtistDTO` gains `kindSource`; new `GET /api/albums/{id}/cover`. All additive.

## Risks / Trade-offs

- thesession.org may not expose covers/dates → values stay empty; slice still delivers Album/Artist/Tune storing and the abstraction.
- Duplicate runs (an event per upload and per update) → conditional updates and idempotent matching make them safe; skip a Track already enriched.
- Remote image fetch → size/type/timeout limits, no redirects to private addresses.

## Implementation notes

- `FillAlbum` and `ClassifyArtist` carry `outranks` (ids of sources ranked after the winner): `track` cannot know the configured order, so a found value is replaced only by a higher-priority source.
- `FillAlbum` takes `coverUrl` (the app URL) and is given it once `media` stores the cover (3.3); the pipeline fills an Album only when the Track is already on one.

## thesession.org findings

Checked with real requests (2026-11-30), fixtures in `server/src/test/resources/thesession/`:

- `GET /recordings/search?q=<text>&format=json` answers `{q, pages, page, total, recordings: [{id, name, url, member, date, artist: {id, name, url}}]}`, paged; `q` matches recording names and artist names. An unknown text gives an empty `recordings` list.
- `GET /recordings/{id}?format=json` adds `tracks: [{tunes: [{id, name, url}]}]` (the tunes of each track, in order) and `comments`. An unknown id is a 404 JSON/HTML error. `GET /recordings/artists/{id}?format=json` is not JSON (it answers HTML), and there is no artist search endpoint.
- **Not exposed:** a cover image or URL, a release date (`date` is when a member added the recording to the site, not when it was released), whether the artist is a band, and band members. The `adactio/TheSession-data` dump the app already imports (`recordings.json`: artist, recording, track, number, tune, tuneId) carries nothing more.
- So thesession.org gives, for an Album, only its existence, the Artist's name as spelt there and the tunes of its tracks (useful to task 4.1). `ThesessionRecordingSource.findAlbum` and `findArtist` therefore complete empty for every recording: missing details stay empty, nothing is invented, and a thesession.org `date` is never stored as a release date. Covers and Artist kinds/members have to come from the next sources (Wikipedia, Spotify); the cover download and storage path is built now against `AlbumFinding.cover` and exercised with a stub source.
- thesession.org's tune API gives no composer, so no author is found in this slice; `FillTune` and its fill-only-empty logic are in place for a later source. `FillTune` carries no source (the tune spec needs no Provenance). Tunes are looked up by the Track's album title, artist and `albumPosition`; a Track without a position triggers no Tune lookup.
