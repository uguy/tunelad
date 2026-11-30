# Tasks

## 1. Branch

- [x] 1.1 Work on `feat/review-queue` (already created from an up-to-date `main`; verify with `git branch --show-current`)

## 2. Backend: filtered Track page

- [x] 2.1 Add the `review` argument to `Tracks.findPage` with the SQL predicate, and a `reviewOnly` flag to `TrackService.findPage`
- [x] 2.2 Accept `review` on `TrackController.list`, document it in the OpenAPI `@Parameter`
- [x] 2.3 Integration tests (Testcontainers) for every "Review queue" scenario: no Album, no Set, Session recording, Catalogue Track, completed Track leaves, paging, parameter absent
- [x] 2.4 Commit: `feat(track): list the tracks to review`

## 3. Frontend: "To review" filter

- [ ] 3.1 Add `TrackService.findReview(after)` and its vitest test
- [ ] 3.2 Add the toggle (`aria-pressed`), the data-source swap, the empty state and the "No album" / "No set" hint on entries, with theme tokens only; use `svelte-autofixer`
- [ ] 3.3 Component tests, and a Playwright test mocking `GET /api/tracks?review=true` with `page.route`
- [ ] 3.4 Run `bun run format`; commit: `feat(ui): add a review queue to the tracks page`

## 4. Docs

- [ ] 4.1 Add **Track to review** to `GLOSSARY.md` (derived filter, never stored, never a Session recording)
- [ ] 4.2 Update the `README.adoc` features if user-visible
- [ ] 4.3 Commit: `docs(track): define track to review`

## 5. Verify and ship

- [ ] 5.1 Run `./mvnw clean verify` until it passes
- [ ] 5.2 Archive the change on the branch
- [ ] 5.3 Push and open the PR titled `feat(track): add a review queue for tracks the import could not complete`, body saying `Closes #869`
