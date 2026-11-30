Issue: #869

## Why

The import fills in what it can, but a Track can still end up with no Album or no Set. Nothing shows an Account which Tracks those are, so completing them by hand means scanning the whole list. A review queue lists exactly the Tracks left to complete (ADR 0003, import workflow "to review").

## What Changes

- `GET /api/tracks` accepts an optional `review=true` parameter that keeps only the Tracks to review: a Track with no Album, or with no Set, that is not a Session recording. Same paging and order as today.
- The Tracks page gets a "To review" filter next to its search, listing that queue; editing a Track so that it has an Album and a Set (or declaring it a Session recording) drops it from the queue.
- The queue is derived on every read, never stored: no column, no flag, no event.
- The track list entry shows why a Track is in the queue (no Album / no Set).
- No breaking change: without `review` the endpoint behaves as before.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `track`: a review filter on the Track list (REST and UI).

## Impact

- Modules: `track` only (`web`, `internal`; `TrackService` gains a filtered page). REST API and UI both change.
- OpenAPI: new `review` query parameter on `GET /api/tracks`.
- No Liquibase changelog expected; an index is added only if the query proves slow.
- GLOSSARY.md: add **Track to review** (derived, not stored; never a Session recording).
- Suggested PR title: `feat(track): add a review queue for tracks the import could not complete`

## Out of scope

- Enrichment retry ("retrying is manual" in ADR 0003) and any change to the `enrichment` module.
- A stored "reviewed" or "to review" state, and per-Account queues.
- Catalogue Tracks (placed on an Album by construction, no audio): never in the queue.
- Missing Artist or other gaps: only no Album or no Set count here.
- Bulk editing from the queue.
