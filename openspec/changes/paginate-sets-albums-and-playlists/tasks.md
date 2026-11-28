## 1. Branch

- [x] 1.1 Create `feat/paginate-sets-albums-and-playlists` from an up-to-date `main`

## 2. Sets (commit: `feat(set): page the sets with a cursor`)

- [x] 2.1 Liquibase index `set_sets (created_at, id)` if missing
- [x] 2.2 `SetPage`, `SetCursor`; page of Set ids by `(created_at, id)` (with optional `tuneId`), Tunes loaded for those ids; `GET /api/sets` takes `limit`/`after`, 400 on bad values
- [x] 2.3 OpenAPI for `GET /api/sets`
- [x] 2.4 Tests (Testcontainers): first page, following the cursor, `tuneId` filter, Set with several Tunes never split, 400s; update existing Set tests to the page shape

## 3. Albums and album search (commit: `feat(track): page the albums and album search`)

- [ ] 3.1 Liquibase indexes `track_albums (title, id)` and `search_albums (lower(title), id)` if missing
- [ ] 3.2 `AlbumPage`, `AlbumCursor`; keyset query; `GET /api/albums` takes `limit`/`after`, 400s
- [ ] 3.3 `GET /api/albums/search`: blank query by `(lower(title), id)` cursor, ranked query by offset cursor, cursor kind tag, 400s
- [ ] 3.4 OpenAPI for both; tests: paging order, same-title ties, ranked paging, blank paging, wrong-kind cursor, 400s; update existing album tests

## 4. Playlists (commit: `feat(playlist): page my playlists`)

- [ ] 4.1 Liquibase index `playlist_playlists (owner_id, updated_at DESC, id)` if missing
- [ ] 4.2 `PlaylistPage`, `PlaylistCursor`; keyset query in `Playlists`/`PlaylistService`; `GET /api/playlists` takes `limit`/`after`, 400s
- [ ] 4.3 OpenAPI; tests: paging order, only the owner's playlists, a playlist touched between pages, 401, 400; check `ModularApplicationTests`

## 5. Frontend (commit: `feat(ui): paginate sets, albums and playlists with infinite scroll`)

- [ ] 5.1 `Sets.ts` returns pages; Sets page uses `PagedList` + `InfiniteScroll` with `refreshOnLive` reload
- [ ] 5.2 Albums list and search return pages; Albums page uses `PagedList` (new query restarts); `albums.svelte.ts` updated
- [ ] 5.3 `PlaylistService.list(after)` and `PlaylistState` over a `PagedList`; playlists page and `AddToPlaylist` offer *Load more*
- [ ] 5.4 Upload page Set and Album choosers, and any other reader of the three lists, read pages with *Load more*
- [ ] 5.5 Vitest and Playwright (mocks of `/api/sets`, `/api/albums*`, `/api/playlists`): load more, new query restarts, live reload keeps position; run `svelte-autofixer` on changed components; `bun run format`

## 6. Wrap up

- [ ] 6.1 `GLOSSARY.md`: no term changes expected; confirm
- [ ] 6.2 Update README.adoc features if user-visible
- [ ] 6.3 `./mvnw clean verify` passes
- [ ] 6.4 Tick tasks, archive the change on the branch, push and open the PR `feat(set): paginate sets, albums and playlists` with `Closes #877`
