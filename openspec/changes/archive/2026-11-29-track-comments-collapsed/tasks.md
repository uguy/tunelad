# Tasks

## 1. Branch

- [x] 1.1 Create `feat/track-comments-collapsed` from an up-to-date `main` (already done by `/next-slice`; verify `git branch --show-current`)

## 2. Backend: comment counts

- [x] 2.1 Add a grouped count query to `Comments` and a `CommentService` method returning counts for up to a page of Track ids (0 for unknown ids), reactive
- [x] 2.2 Add `GET /api/tracks/comment-counts?ids=...` in `comment/web` (400 when missing or above the page size); check the route does not collide with `/api/tracks/{id}`
- [x] 2.3 Update the OpenAPI description
- [x] 2.4 Integration test (Testcontainers) covering the three scenarios of the *Count the Comments of several Tracks* requirement; `ModularApplicationTests` stays green
- [x] 2.5 Commit: `feat(comment): count the comments of several tracks`

## 3. Frontend: collapsed comments on the Track card

- [x] 3.1 Add `counts(ids)` to `app/src/lib/comments.ts` with a unit test in `comments.test.ts`
- [x] 3.2 In `TrackList.svelte`, load counts for the displayed Tracks, refresh them with `refreshOnLive` on `comment.changed`, and render the `Comments (N)` disclosure button on the card; mount `<Comments>` only when open (use `svelte-autofixer`)
- [x] 3.3 Update `Comments.svelte` (optional change callback) and `Comments.svelte.test.ts` as needed
- [x] 3.4 Update Playwright: `comments.test.js` (closed by default, count, keyboard open, post updates count, live update) and the track e2e mocks that stub `**/api/tracks/*/comments` (`track-ownership`, `track-performances`, `live-updates`, `recorded-by`, `tune-heard-in`) so they also stub the counts route
- [x] 3.5 `cd app && bun run format`; check `palette.test.ts` passes (theme tokens only)
- [x] 3.6 Commit: `feat(ui): collapse the comments of a track card`

## 4. Docs

- [x] 4.1 Check `GLOSSARY.md` (Comment, Live update); update only if a term changed
- [x] 4.2 Update `README.adoc` features if user-visible, and retake the screenshot only if it shows comments

## 5. Verify and ship

- [x] 5.1 Run `./mvnw clean verify` until green
- [x] 5.2 Archive the change on the branch (`/openspec-archive-change`)
- [x] 5.3 Push and open the PR titled `feat(ui): collapse the comments of a track card`, body ending with `Closes #884`
