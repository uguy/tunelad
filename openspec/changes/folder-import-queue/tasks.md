## 1. Branch

- [x] 1.1 Create `feat/folder-import-queue` from an up-to-date `main`

## 2. Backend: hash and duplicates (`feat(track): refuse audio already stored`)

- [x] 2.1 Liquibase changeset: `content_hash` (indexed), `session_recording`, `album_hint` on `track_tracks`, with rollback
- [x] 2.2 Compute SHA-256 incrementally while the audio is stored in `media` and return it to `track`
- [x] 2.3 Add `allowDuplicate` to `POST /api/tracks` and `POST /api/tracks/{id}/audio`; answer 409 naming the existing Track and remove the stored audio when the hash matches and it is not confirmed
- [x] 2.4 Testcontainers tests: duplicate refused, confirmed, different audio, nothing left behind; update OpenAPI description

## 3. Backend: Session recording and Album hint (`feat(track): declare session recordings and take an album hint`)

- [x] 3.1 Add `sessionRecording` and `albumHint` parts to `POST /api/tracks` and `AddTrackCommand`; expose `sessionRecording` on `TrackDTO`
- [x] 3.2 Apply the hint in `TrackService` when tags are applied: only if no Album, tags give none, not a Session recording; share the Album by Artist + title ignoring case and spaces
- [x] 3.3 Tests for tags winning, declared album winning, Session recording ignoring the hint, two files sharing an Album; update OpenAPI description

## 4. Frontend queue (`feat(ui): import a directory of audio files with a queue`)

- [x] 4.1 Extract the single-file upload (progress, abort, error messages, client-side checks) into a reusable function in `app/src/lib`
- [x] 4.2 Add `importQueue.svelte.ts`: items, one-at-a-time processing, cancel, retry, duplicate skip and "Upload anyway", with vitest tests
- [x] 4.3 Directory picker (`webkitdirectory`), queue list with status, progress and controls, batch Session recording checkbox with per-file override, folder name as `albumHint`; accessible (status announced, controls labelled); use `svelte-autofixer`, theme tokens only
- [x] 4.4 Playwright e2e with `page.route` mocks: queue, rejection, cancel and retry, duplicate warning, Session recording, hint
- [x] 4.5 `bun run format`

## 5. Docs and wrap-up

- [ ] 5.1 Update `GLOSSARY.md` if a term changed (Session recording, Album hint)
- [ ] 5.2 Update `README.adoc` features: import of a directory
- [ ] 5.3 Run `./mvnw clean verify` until green
- [ ] 5.4 Archive the change on the branch, push and open the PR titled `feat(track): import a directory of audio files with a queue`, body with `Closes #866`
