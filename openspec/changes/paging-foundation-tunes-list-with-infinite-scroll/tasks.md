# Tasks

## 1. Branch

- [x] 1.1 Create `feat/tunes-paging` from an up-to-date `main` (already done by `/next-slice`); verify with `git branch --show-current`.

## 2. Backend: paged Tunes (commit `feat(tune): page the tunes list with a cursor`)

- [x] 2.1 Add a Liquibase changeset indexing `tune_tunes (lower(name), id)`; verify the app starts against Testcontainers PostgreSQL (`ModularApplicationTests`/any API test).
- [x] 2.2 Add `TunePage` (public `tune` package), `TuneCursor` (internal encode/decode) and a keyset `Tunes.search(type, text, after, limit)` fetching `limit + 1`; `TuneService.list` returns `Mono<TunePage>`. Verify with unit tests for cursor round trip and rejection of garbage.
- [x] 2.3 `TuneController.list` takes `limit` (default 50, 1..100) and `after`, answers 400 on bad values; update the OpenAPI annotations (parameters, `TunePage` schema, 400). Verify with `TuneApiTest` scenarios: first page, following the cursor to the end, same-name Tunes across a boundary, last page null cursor, filtered paging, invalid parameters, plus the existing filter/alias scenarios on the new shape.

## 3. Frontend: shared paging (commit `feat(ui): add a shared infinite scroll list`)

- [ ] 3.1 Add `app/src/lib/paging.svelte.ts` (`PagedList`: `loadMore`, `reset`, `reload` refetching all loaded pages, no concurrent loads, stale responses ignored). Verify with vitest.
- [ ] 3.2 Add `app/src/lib/InfiniteScroll.svelte` (sentinel + `IntersectionObserver`, *Load more* button, `aria-live` status, error with retry, works without `IntersectionObserver`), written with the Svelte MCP `svelte-autofixer`, theme tokens only. Verify with a component test (button path, observer path with a stub, error retry) and `palette.test.ts`.

## 4. Tunes page (commit `feat(tune): paginate the tunes list with infinite scroll`)

- [ ] 4.1 `TuneService.findAll` returns `{items, nextCursor}` and takes `after`; update `SetBuilder.svelte` and the track upload page to read `items`. Verify with their vitest tests and `bun run check`.
- [ ] 4.2 Tunes page uses `PagedList` + `InfiniteScroll`; filters call `reset()`, `refreshOnLive` calls `reload()`, scroll position kept. Verify with Playwright (`app/e2e/tunes.test.js`): scroll loads next page, *Load more* by keyboard, filter restarts, live update keeps two pages and scroll position, load failure retry.
- [ ] 4.3 Update the `page.route('**/api/tunes?*')` mocks in the other e2e specs (`wma-audio`, `live-updates`, `track-upload`, `tune-dump-import`, `sets`) to the page shape. Verify with `./mvnw clean verify`.

## 5. Docs and finish

- [ ] 5.1 Check `GLOSSARY.md`: no term changes expected; update only if a term turned out to change. Update `README.adoc`/features if user-visible, and `app/README.md` if it documents shared components.
- [ ] 5.2 Run `bun run format` in `app/`, then `./mvnw clean verify` and confirm it is green.
- [ ] 5.3 Archive the change on the branch with `/openspec-archive-change` so the `tune` spec lands with the code.
- [ ] 5.4 Push and open the PR titled `feat(tune): paginate the tunes list with infinite scroll`, body ending with `Closes #875`.
