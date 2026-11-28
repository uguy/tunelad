# Design

## Context

`TuneController.list` returns `Flux<TuneDTO>` from `TuneService.list` → `Tunes.search` (R2DBC `DatabaseClient`, SQL
ordered by `lower(name), id`, filters `dance_type` and `ILIKE` on name/aliases). The Tunes page
(`app/src/routes/tunes/+page.svelte`) fetches the whole array on mount, on each filter change and through
`refreshOnLive(live, ['tune.changed'], …)`. `TuneService.findAll` (frontend) is also used by `SetBuilder.svelte` and
the track upload page. Playwright specs mock `**/api/tunes?*` with arrays. No ADR covers paging or the tune list.

## Goals / Non-Goals

**Goals:**
- A reusable paging contract (`limit`, `after`, `nextCursor`) and a reusable UI component the next slices can adopt.
- Stable paging while Tunes are added (keyset, no skipped or duplicated rows).

**Non-Goals:**
- Offset paging, ranked search, totals, virtualised lists (see proposal, Out of scope).

## Decisions

1. **Keyset on `(lower(name), id)`.** The existing order is `lower(name), id`; the predicate is
   `(lower(name), id) > (:name, :id)` with the page query fetching `limit + 1` rows to know whether `nextCursor` is
   null. Alternative: offset/limit - rejected: drifts when Tunes are inserted and gets slower deep in the list.
   An index `tune_tunes (lower(name), id)` (new Liquibase changeset) backs it. `q` keeps `ILIKE` and the same order, so
   keyset still applies; when ranked search arrives `q` can page by offset behind the same cursor.
2. **Opaque cursor.** Base64url of the JSON `[lowerName, id]`, encoded and decoded in one small `TuneCursor` record in
   `tune.internal`; clients never parse it. Undecodable → `ResponseStatusException` 400. Alternative: expose
   `afterName`/`afterId` - rejected: leaks the sort key and blocks the offset switch later.
3. **Page envelope.** `TunePage(List<TuneDTO> items, String nextCursor)` in the `tune` public package, produced as
   `Mono<TunePage>` (collect the `limit + 1` rows). Collecting at most 101 rows is bounded, so it stays reactive and
   non-blocking. `limit` default 50, max 100, validated in the controller. OpenAPI: `@Parameter` on `limit` and
   `after`, `@Schema` on `TunePage`, `@ApiResponse` 400. **BREAKING** for any client reading an array; the only
   clients are in this repo.
4. **Shared frontend pieces in `app/src/lib`.**
   - `paging.svelte.ts`: a `PagedList<T>` state class given `fetchPage(after) → {items, nextCursor}`; exposes
     `items`, `status`, `hasMore`, `loadMore()`, `reset()` and `reload()`. `reload()` refetches sequentially as many
     pages as are loaded, following the fresh cursors, then swaps `items` in one assignment. The `{#each}` is keyed by
     id, so the DOM and scroll position survive. Guards against concurrent loads and ignores stale responses after a
     `reset()`.
   - `InfiniteScroll.svelte`: renders a sentinel `<div>` observed by `IntersectionObserver` (with a `rootMargin`
     so the next page loads before the end) and a *Load more* `<button>` shown while `hasMore`; announces loading
     and errors in an `aria-live` region. Without `IntersectionObserver` only the button works. Uses theme tokens only.
   Alternative: put the logic inside the Tunes page - rejected: the point of the slice is the reusable pattern.
5. **`TuneService.findAll` returns the page** `{items, nextCursor}`; `SetBuilder` and the upload page read `.items`
   (first page of matches; the user refines the search). The Tunes page passes `after` through `PagedList`.
6. **Live refresh.** The page calls `list.reload()` from `refreshOnLive`; `liveRefresh.ts` itself is unchanged.

## Risks / Trade-offs

- [`reload()` after many pages makes many sequential requests] → bounded by what the visitor scrolled, debounced by
  `refreshOnLive` (300 ms); acceptable for now, revisit if a list grows deep.
- [Set builder / upload pickers only see the first 50 matches] → a search narrows it; call out in the PR; they can adopt
  the component in a later slice.
- [Index build time on a large `tune_tunes`] → table holds at most tens of thousands of rows; a plain `CREATE INDEX` is
  fine.
