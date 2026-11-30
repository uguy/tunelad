# Design

## Context

`EnrichmentPipeline.artist` asks `EnrichmentSource.findArtist(name)` on each source in order and stores the first non-empty answer through `ClassifyArtist` (kind and members, Provenance = source id, `outranks` = sources after it). thesession.org answers empty. `enrichment` may depend on `track`, `track::command`, `track::event`; `TrackService` is `track`'s public API (`track::TrackService`). ADR 0003 (accepted): declared data first, first answer wins, no merging, Provenance kept.

## Goals / Non-Goals

**Goals:** a `declared` source that is first in the order, reuses Bands Accounts declared, never overrides declared values; no wasted lookups for an already complete Artist.
**Non-Goals:** external sources (#870, #872), review queue (#869), fuzzy matching, UI change.

## Decisions

- **`DeclaredBandsSource` in `enrichment.internal`**, id `declared-bands`, `findArtist` only (Album and Tunes answer empty/default). Default `tunelad.enrichment.sources` becomes `declared-bands,thesession`. Alternative: read the Artist table from `enrichment`; rejected, it would reach into `track` internals.
- **Query on `TrackService`**: `Flux<ArtistDTO> findDeclaredBands(String name)` (reactive, R2DBC). Normalisation (lower-case, strip, drop punctuation, drop a leading "the ") is done in one place in `track` and applied on both sides in SQL via a normalised comparison, or by loading Bands by a cheap prefilter and comparing in Java; decide while implementing against the existing `ArtistRepository`. "Declared" means `kind_source IS NULL` and kind = band.
- **Answer**: the first matching declared Band that has members (ordered by name then id, deterministic) gives `ArtistFinding(BAND, member names)`; none gives empty so the next source is asked. An Artist that itself is that Band (same record) is excluded to avoid a self-answer.
- **Pipeline guard**: before asking sources, read the Artist (via the same query result or `ArtistDTO` lookup) and skip when it is a Band with members, or has a declared kind other than the one found; `ClassifyArtist` already enforces never changing a declared kind, so the guard only saves calls.
- **Provenance**: stored with `declared-bands` as `kindSource`/member source; `outranks` includes `thesession` and later sources, so a later external value never replaces it, and a re-run is safe.
- **REST / OpenAPI**: no endpoint changes; `ArtistDTO.kindSource` description lists `declared-bands` as a possible source id. The literal `declared` is only the example for an Account-set kind, so the source id is `declared-bands` to avoid ambiguity.
- **Reactive**: only R2DBC reads, no blocking call.

## Risks / Trade-offs

- Normalisation can merge two different Bands with the same normalised name; accepted, first by name then id wins, and an Account's edit always wins.
- A copied member list can be stale; re-run is manual and Accounts can edit.
