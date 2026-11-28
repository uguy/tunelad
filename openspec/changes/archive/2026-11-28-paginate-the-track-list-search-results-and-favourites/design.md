# Design

## Context

Paging pattern from the archived change `paging-foundation-tunes-list-with-infinite-scroll`: `limit`/`after`/
`nextCursor`, an opaque cursor record (`TuneCursor`), a page record (`TunePage`), `PagedList` and `InfiniteScroll`
in `app/src/lib`. No ADR covers paging or the Track lists.

Today: `TrackController.list` → `TrackService.findAll` (no order); `SearchController` → `TrackSearch.search`
(`search_tracks`, ranked by `ts_rank` then id, or `findAll` when blank); `FavouriteController.list` →
`FavouriteService.list` (ids from `favourite_favourites` by `created_at DESC, track_id`, then `TrackService.findAllById`).
`track_tracks` has **no creation time**; `favourites.svelte.ts` fills both `tracks` and a set of `ids` from the full list.

## Goals / Non-Goals

**Goals:** the same paging contract on the three lists; stable keyset paging; hearts still right everywhere.
**Non-Goals:** see proposal, Out of scope.

## Decisions

1. **Track list: keyset on `(created_at DESC, id DESC)`.** New column `track_tracks.created_at timestamptz NOT NULL
   DEFAULT clock_timestamp()`, backfilled for existing rows (they all get the migration time, ordered by id: acceptable,
   there is no better information) and indexed on `(created_at DESC, id DESC)`. Set on insert by the entity. Page query
   fetches `limit + 1`. Alternative: order by id only (ids are not time-ordered) - rejected.
2. **Search.** Ranked (non-blank `q`): offset paging, `ORDER BY rank DESC, id LIMIT limit+1 OFFSET n`; the cursor
   encodes `n`. Blank `q`: keyset on `(created_at, id)` like decision 1, so `search_tracks` also gets `created_at`
   (same migration style), copied from the track event; if `track.event` payloads lack the creation time, add it to
   the event (published `track::event` package, additive). Cursors carry a kind tag so an offset cursor sent to a
   keyset list (or the reverse) is a 400.
3. **Favourites: keyset on the favourite row `(created_at DESC, track_id)`**, the order already used; `favourite`
   fetches `limit + 1` ids after the cursor, then `TrackService.findAllById` and keeps order, dropping deleted tracks
   (a page may then hold fewer than `limit`; `nextCursor` still comes from the ids, so paging stays correct).
4. **Favourite ids endpoint.** `GET /api/me/favourites/ids` returns every marked id (ids only, bounded by what one
   Account marked). `favourites.svelte.ts` loads ids from it and keeps `ids` for hearts; the Favourites page uses its
   own `PagedList`. Alternative: derive hearts from loaded pages only - rejected, hearts on the Tracks page would be wrong.
5. **Shared types.** One generic page envelope would cross modules; each module gets its own small page record
   (`TrackPage`, `SearchPage` reuse `TrackPage` is not possible: `search` may depend on `track`, so `search` and
   `favourite` use `track.TrackPage` from the `track` public package). One cursor record per module in `internal`,
   same encoding as `TuneCursor`; `limit` validation (1..100, default 50) repeated per controller as in `TuneController`.
6. **Frontend.** `Tracks.ts` `findAll(q, after)` returns `{items, nextCursor}`; the Tracks page and Favourites page
   build a `PagedList` and render `InfiniteScroll`; `refreshOnLive` calls `reload()`. Other readers (player bar,
   Header, album/playlist pages, SetBuilder if any) take `.items` or use ids. Pages stay keyed by id.
7. **Reactive.** All queries are R2DBC with a bounded `limit + 1`; no blocking call.
8. **OpenAPI.** `@Parameter` for `limit`/`after`, `@Schema` on `TrackPage`, `@ApiResponse` 400 on the three lists,
   new operation for the ids, `BREAKING` noted in the descriptions.

## Risks / Trade-offs

- [Existing Tracks share the migration time as `created_at`] → tie-broken by id; new Tracks sort correctly.
- [Offset pages shift when ranked results change between requests] → accepted for ranked search (out of scope).
- [`reload()` re-fetches every loaded page] → as in the Tunes slice, debounced by `refreshOnLive`.
- [Page of favourites may be short when tracks vanished] → `nextCursor` governs, the UI keeps loading on demand.
- [Event payload change] → additive on `track::event`; verify consumers in apply.
