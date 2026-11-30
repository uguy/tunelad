# Design

## Context

`GET /api/tracks` pages Tracks newest first through `TrackService.findPage` and `Tracks.findPage` (cursor: creation time and id) in the `track` module. The Tracks page, however, lists through `GET /api/tracks/search` (the `search` module). `Track` already holds `sessionRecording`, `catalogue`, `albumId` and `setId`, so the queue is a predicate over existing columns (ADR 0003, glossary: Session recording is declared, never inferred).

## Goals / Non-Goals

**Goals:** a derived, paged review list in `track`; a UI filter that reuses the list component.

**Non-Goals:** stored state, enrichment changes, per-Account queues, new events (see proposal).

## Decisions

- **A parameter on the existing list, not a new resource.** `review=true` on `GET /api/tracks` keeps paging, cursor and order identical, and stays inside `track` without any dependency on `search`. Alternative: a `/api/tracks/review` path or a filter in `search`; rejected as more surface for the same query, and `search` would have to learn Album and Set state.
- **Predicate in SQL**: `NOT session_recording AND NOT catalogue AND (album_id IS NULL OR set_id IS NULL)`, added to the `findPage` query as a boolean argument (`:reviewOnly = false OR (...)`) so the cursor condition is untouched. Fully R2DBC, no blocking call.
- **Derived, never stored**: no column or event, so an edit anywhere (including by the enrichment module through track commands) updates the queue with no extra code.
- **Catalogue Tracks excluded**: they are not imports and may lack a Set legitimately.
- **UI**: the Tracks page gets a toggle that swaps the data source of its `PagedList` from search to `TrackService.findReview(after)`; the hint on each entry is computed on the client from `albumId` and `set` already in `TrackDTO`, so no DTO change. `refreshOnLive` already reloads the list; it reloads whichever source is active.
- **OpenAPI**: add the `review` `@Parameter` with its description on `TrackController.list`; no schema change, not breaking.
- **Access**: like the list itself, readable by anyone; editing remains owner/admin only.

## Risks / Trade-offs

- The predicate cannot use the creation-time index alone; on a large library the filtered scan may slow. Mitigation: measure in the Testcontainers test data; add a partial index in a Liquibase changelog only if needed.
- The queue is global, not per Account; an Account sees Tracks it cannot edit. Accepted for a first slice (out of scope).
