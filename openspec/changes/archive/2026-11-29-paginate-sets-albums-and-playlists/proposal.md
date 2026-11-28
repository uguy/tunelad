Issue: #877

# Proposal

## Why

`GET /api/sets`, `GET /api/albums`, `GET /api/albums/search` and `GET /api/playlists` return every row in one array, so
the Sets, Albums and Playlists pages download and render the whole list. The paging pattern (Tunes #875, Tracks #876)
exists; this slice applies it to these three lists.

## What Changes

- `GET /api/sets` (with its optional `tuneId`) takes `limit` (default 50, at most 100) and `after` (opaque cursor) and
  answers a page `{ items, nextCursor }`, keyset on `(created_at, id)`, the order the list already has. **BREAKING**: no
  longer a JSON array.
- `GET /api/albums` answers the same page shape, keyset on `(title, id)`. **BREAKING**.
- `GET /api/albums/search?q=` answers the same page shape. A non-blank query is ranked, so it pages by offset behind the
  opaque cursor; a blank query lists every Album by `(lower(title), id)`. **BREAKING**.
- `GET /api/playlists` (the Account's own) answers the same page shape, most recently changed first, keyset on
  `(updated_at DESC, id)`. **BREAKING**.
- OpenAPI updated: parameters, page schemas, 400 on a bad `limit` or `after`.
- The Sets page, the Albums page (list and search) and the Playlists page use `PagedList` and `InfiniteScroll`; live
  events reload what is loaded and keep the scroll position. Pickers that need a list (the upload page's Set and Album
  choosers, "Add to playlist") read the first page and offer *Load more*.
- The *Browse Sets* spec said the list is ordered by Tune names; the code orders by creation. The spec is corrected to
  the code.

## Capabilities

### New Capabilities

### Modified Capabilities
- `set`: *Browse Sets* returns pages; *Sets in the UI* gains infinite scroll with *Load more*.
- `track`: *An Album groups Tracks by one Artist* lists Albums as pages; *Albums pages* gains infinite scroll.
- `search`: album search returns pages (offset when ranked); its results use infinite scroll.
- `playlist`: *Create and list my playlists* lists pages; *Playlists pages* gains infinite scroll.

## Impact

- Modules: `set` (REST, query), `track` (Album REST, query; `AlbumDTO` list), `search` (album search REST, query),
  `playlist` (REST, query). No new module dependencies; page records stay per module as in earlier slices.
- REST API: four breaking changes; OpenAPI updated. A Tune's albums (`GET /api/tunes/{id}/albums`) is unchanged.
- UI: `app/src/routes/sets` (page, `Sets.ts`), `app/src/routes/albums` (page), `app/src/lib/albums.svelte.ts`,
  `app/src/lib/playlists.svelte.ts` and the playlists page, `AddToPlaylist`, the upload page, Playwright mocks of
  `/api/sets`, `/api/albums*`, `/api/playlists`.
- Database: indexes for the keyset orders (`set_sets (created_at, id)`, `track_albums (title, id)`,
  `search_albums (lower(title), id)`, `playlist_playlists (owner_id, updated_at DESC, id)`) where missing.
- GLOSSARY.md: no term changes.
- Suggested PR title: `feat(set): paginate sets, albums and playlists`

## Out of scope

- A Track's own Tunes and a Playlist's Tracks stay unpaged (a Set's Tunes are bounded at 20).
- A Tune's albums (`/api/tunes/{id}/albums`), Comments lists, and any other list: later slices.
- A total count, jump-to-page, virtualised rendering.
- Changing the fields returned, the ranking of album search, or the order of any list.
- Stable paging when ranked results or playlist `updated_at` change between requests: pages may shift.
