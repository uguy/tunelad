## 1. Branch

- [x] 1.1 Create `feat/paginate-track-lists` from an up-to-date `main`

## 2. Track list (commit: `feat(track): page the track list with a cursor`)

- [x] 2.1 Liquibase: `track_tracks.created_at` (default, backfill) and index `(created_at DESC, id DESC)`; set it on insert
- [x] 2.2 `TrackPage`, `TrackCursor`, keyset query in `Tracks`/`TrackService`; `GET /api/tracks` takes `limit`/`after`, answers 400 on bad values
- [x] 2.3 OpenAPI description for `GET /api/tracks`
- [x] 2.4 Tests (Testcontainers): first page, following the cursor, same-instant ties, insert between pages, 400s

## 3. Search (commit: `feat(search): page the search results`)

- [x] 3.1 Liquibase `search_tracks.created_at` + index; carry the creation time from the track event (add to the event if missing)
- [x] 3.2 Ranked search by offset cursor, blank query by `(created_at, id)` cursor; cursor kind tag; 400s
- [x] 3.3 OpenAPI for `GET /api/tracks/search`
- [x] 3.4 Tests: ranked paging, blank paging, wrong-kind cursor, 400s; update existing search tests to the new shape

## 4. Favourites (commit: `feat(favourite): page the favourites`)

- [ ] 4.1 Keyset page of favourite ids, joined to Tracks in order; `GET /api/me/favourites` takes `limit`/`after`
- [ ] 4.2 `GET /api/me/favourites/ids`
- [ ] 4.3 OpenAPI for both; tests: paging order, ties, deleted track, 401, 400, ids; check `ModularApplicationTests`

## 5. Frontend (commit: `feat(ui): paginate the track lists with infinite scroll`)

- [ ] 5.1 `Tracks.ts` returns pages; Tracks page and search results use `PagedList` + `InfiniteScroll` with `refreshOnLive` reload
- [ ] 5.2 Favourites page uses a `PagedList`; `favourites.svelte.ts` loads hearts from the ids endpoint
- [ ] 5.3 Update other readers of the lists (player bar, header, album and playlist pages, upload, tune pages) to `.items`
- [ ] 5.4 Vitest and Playwright (mocks of `/api/tracks*`, `/api/me/favourites*`): load more, new query restarts, live reload keeps position, hearts on unloaded favourites; run `svelte-autofixer` on changed components; `bun run format`

## 6. Wrap up

- [ ] 6.1 `GLOSSARY.md`: no term changes expected; confirm
- [ ] 6.2 Update README.adoc features if user-visible
- [ ] 6.3 `./mvnw clean verify` passes
- [ ] 6.4 Tick tasks, archive the change on the branch, push and open the PR `feat(track): paginate the track list, search results and favourites` with `Closes #876`
