## Context

Performances live in the `track` module, so `GET /api/tunes/{id}/performances` and `…/albums` are served from there by
`TunePerformanceController`; `tune` cannot depend on `track` (ADR 0001: a Performance owns the interpretation, a Tune
stays fixed). The Tune page already loads performances and albums and refreshes on `performance.changed`,
`tune.changed`, `album.changed`. Other lists page with a keyset cursor (`TrackCursor`, `AlbumCursor`, `PlaylistPage`) and
the UI with `{ items, nextCursor }` plus *Load more*.

## Goals / Non-Goals

**Goals:** one paged, anonymous read endpoint; a *Heard in* section matching the other paged lists.
**Non-Goals:** see proposal Out of scope.

## Decisions

- **New `…/tracks` endpoint rather than paging `…/performances`.** `performances` returns every Performance with its
  Transcription and feeds the sheets and `RecordedBy`; making it a page would be a breaking change and a Track-level
  list needs one row per Track plus Album and Catalogue data it does not carry. A sibling endpoint is additive.
- **Served by `TunePerformanceController`** (track module), new `TuneTrackDTO` and `TuneTrackPage` records in the
  `track` package, mirroring `AlbumPage`/`TrackPage`. The cursor is a `TuneTrackCursor` on `(lower(title), id)`,
  following `TrackCursor`; invalid cursors map to 400 the same way.
- **One row per Track:** `SELECT DISTINCT ON (t.id)` ordered by position over `track_performances WHERE tune_id = :tune`
  (resolved Performances are exactly those with a `tune_id`), joined to Artist and Album, then keyset-paged on title and
  id. Reactive `DatabaseClient` query like `findPerformancesByTune`; no blocking call.
- **`catalogue`** comes from the Track's own flag (no audio), as in `TrackDTO`.
- **OpenAPI:** annotate the endpoint and DTO like `performances` (summary, description, `limit`/`after` parameters, 400).
- **UI:** `TuneService.tracks(id, after)` in `Tunes.ts`; a `HeardIn.svelte` component under `app/src/routes/tunes/[id]/`
  holding the loaded pages, reloaded through the page's existing `refreshOnLive` (add `track.changed` if the live event
  list needs it). Reuse `formatOffset` and the *Load more* pattern of the Albums page. The Track link goes to the
  Track's details as other pages do; the apply step confirms the exact route when wiring it.
- Use the Svelte MCP `svelte-autofixer` on the component.

## Risks / Trade-offs

- The *Heard in* list overlaps the Performances section (play links). Accepted: that one only shows Performances with a
  Transcription, this one is the complete list of Tracks.
- Reloading all loaded pages on a live event is O(pages); matches the Tracks page behaviour.
