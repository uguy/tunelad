Issue: #876

# Proposal

## Why

`GET /api/tracks`, `GET /api/tracks/search` and `GET /api/me/favourites` return every Track they match, in one
array. The Tracks page, its search and the Favourites page download and render the whole library. The paging
pattern from the Tunes list (#875) exists, so this slice applies it to the three Track lists.

## What Changes

- `GET /api/tracks` takes `limit` (default 50, at most 100) and `after` (opaque cursor) and answers a page
  `{ items, nextCursor }`, newest Track first, keyset on `(created, id)`. **BREAKING**: no longer a JSON array.
- `GET /api/tracks/search?q=` answers the same page shape. A non-blank query is ranked, so it pages by offset behind the
  opaque cursor; a blank query lists every Track like `GET /api/tracks`, by `(created, id)`. **BREAKING**.
- `GET /api/me/favourites` answers the same page shape, most recently marked first, keyset on the favourite's own
  `(created, track id)`. **BREAKING**.
- New `GET /api/me/favourites/ids`: the ids of every Favourite of the Account, so hearts stay right on pages that
  hold only some Tracks (the web app used to learn them from the full list).
- A Track records when it was created (`track_tracks.created_at`, backfilled for existing rows), and the search read
  model keeps it too, for the blank-query order.
- OpenAPI updated: the parameters, the page schemas, 400 on a bad `limit` or `after`, the new ids endpoint.
- The Tracks page, its search and the Favourites page use `PagedList` and `InfiniteScroll`; live events reload what
  is loaded and keep the scroll position. Other callers of the three lists read `.items` of the first page.

## Capabilities

### New Capabilities

### Modified Capabilities
- `track`: *List tracks* returns pages by `(created, id)`; *Tracks page* gains infinite scroll with *Load more*.
- `search`: *Search tracks* returns pages (offset when ranked); the search results use infinite scroll.
- `favourite`: *List my favourite tracks* returns pages; new favourite ids; *Favourites page* gains infinite scroll.

## Impact

- Modules: `track` (REST, query, `created_at`, event payload if it lacks the creation time), `search` (REST, query,
  read model column), `favourite` (REST, query, ids). `favourite` and `search` stay within their allowed dependencies.
- REST API: three breaking changes and one addition; OpenAPI updated.
- UI: `app/src/routes/tracks` (page, `Tracks.ts`, Favourites page), `app/src/lib/favourites.svelte.ts`, `PlayerBar`
  and other readers of the lists, Playwright mocks of `/api/tracks*` and `/api/me/favourites`.
- Database: Liquibase changesets for `track_tracks.created_at` and `search_tracks.created_at` with indexes on
  `(created_at DESC, id)`.
- GLOSSARY.md: no term changes.
- Suggested PR title: `feat(track): paginate the track list, search results and favourites`

## Out of scope

- Paging other lists (Sets, Albums, Playlists, Comments, Album search): later slices.
- A total count, jump-to-page, virtualised rendering.
- Changing the Track fields returned, or the ranking of search.
- Offset paging stability under concurrent changes: ranked pages may shift when Tracks change between requests.
