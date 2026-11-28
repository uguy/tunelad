# Design

## Context

Paging pattern from the archived changes `paging-foundation-tunes-list-with-infinite-scroll` and
`paginate-the-track-list-search-results-and-favourites`: `limit`/`after`/`nextCursor`, an opaque cursor record per
module (`TuneCursor`, `TrackCursor`), a page record per module, `PagedList` and `InfiniteScroll` in `app/src/lib`.
No ADR covers paging, Sets, Albums or Playlists lists (ADR 0002 is about Set identity only).

Today (read from the code):
- `SetController.list(tuneId)` → `SetService.list` → `Sets.findAll`: one SQL over `set_sets JOIN set_set_tunes`, ordered
  `created_at, id, position`, then Tunes resolved through `TuneCatalog`. The spec claims "ordered by Tune names": the code
  does not.
- `AlbumController.list` → `AlbumService.findAll` → `findAllByOrderByTitleAsc`. `AlbumSearchController` →
  `SearchAlbums.findAll` (`ORDER BY lower(title), id`) or `findByWords` (`ts_rank DESC, id`).
- `PlaylistController.list` → `PlaylistService.list` → `Playlists.findByOwner` (`updated_at DESC, id`).
- UI: `Sets.ts findAll`, `albums.svelte.ts` (`albums/search`), `playlists.svelte.ts` (`PlaylistState.load` keeps every
  summary; used by the playlists page and `AddToPlaylist`); the upload page uses the Set and Album services as choosers.

## Goals / Non-Goals

**Goals:** the same paging contract on the four endpoints; stable keyset paging where the order is stable.
**Non-Goals:** see proposal, Out of scope.

## Decisions

1. **Sets: keyset on `(created_at, id)`**, the existing order. The paged query selects `limit + 1` Set ids first
   (filtered by `tuneId` when given, after the cursor), then loads their Tune ids in a second query (`WHERE s.id IN
   (...)`), so the join no longer decides the page size. Alternative: `LIMIT` on the joined rows - rejected, it would cut
   a Set in two.
2. **Albums: keyset on `(title, id)`** via a repository query (`WHERE (title, id) > (:t, :id) ORDER BY title, id LIMIT
   :n`), replacing `findAllByOrderByTitleAsc`. Album search keeps its own read model: blank query keyset on
   `(lower(title), id)`; ranked query offset-paged, `ORDER BY rank DESC, id LIMIT limit+1 OFFSET n`. Cursors carry a kind
   tag, so an offset cursor sent to a keyset list (or the reverse) is a 400, as for Tracks. The title cursor of
   `GET /api/albums` uses plain `title` (as the repository does today); the search read model uses `lower(title)` as it does today.
3. **Playlists: keyset on `(updated_at DESC, id)`** among the owner's rows. `updated_at` changes when a playlist is
   edited, so a playlist can move between page requests; accepted (see Risks). The cursor encodes the timestamp
   (microsecond precision, as stored) and the id.
4. **Page records and cursors stay per module** (`SetPage`/`SetCursor`, `AlbumPage`/`AlbumCursor`, a search album page
   in `search`, `PlaylistPage`/`PlaylistCursor`), same encoding as `TuneCursor`; `limit` validation (1..100, default 50)
   repeated per controller as in `TuneController`. `search` may depend on `track`, so it reuses `track`'s album page
   only if `AlbumSearchResult` fits; otherwise its own record.
5. **Indexes** via Liquibase where missing: `set_sets (created_at, id)`, `track_albums (title, id)`,
   `search_albums (lower(title), id)`, `playlist_playlists (owner_id, updated_at DESC, id)`. Verify existing ones first.
6. **Frontend.** `Sets.ts findAll(tuneId, after)`, `AlbumService.search/list(query, after)` and `PlaylistService.list(after)`
   return `{items, nextCursor}`; the three pages build a `PagedList` and render `InfiniteScroll`; `refreshOnLive` calls
   `reload()`. `PlaylistState` holds a `PagedList` so the playlists page and `AddToPlaylist` share loaded pages and
   *Load more*. The upload page's Set and Album choosers show the loaded first page with *Load more*, so choosers never
   silently truncate. Callers needing only "the Sets of a Tune" read through the same `findAll`.
7. **Reactive.** All queries are R2DBC with a bounded `limit + 1`; no blocking call.
8. **OpenAPI.** `@Parameter` for `limit`/`after`, `@Schema` on each page record, `@ApiResponse` 400 on the four lists,
   `BREAKING` noted in the descriptions.

## Risks / Trade-offs

- [Playlists reorder by `updated_at` between pages] → a playlist may repeat or be skipped for that load; `reload()` on
  live events re-reads the loaded pages, so the view converges.
- [Offset pages shift when ranked album results change] → accepted, as for Tracks.
- [Upload page choosers show a page, not everything] → *Load more* keeps every Set and Album reachable.
- [Set spec corrected from "by Tune names" to creation order] → documents existing behaviour; no change of order.
