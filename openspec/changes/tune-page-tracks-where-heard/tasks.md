## 1. Branch

- [x] 1.1 Create `feat/tune-tracks-heard-in` from an up-to-date `main`

## 2. Backend: Tracks of a Tune

- [x] 2.1 Add `TuneTrackDTO`, `TuneTrackPage` and a keyset cursor; query one row per Track with a resolved Performance of the Tune, ordered by lower(title), id
- [x] 2.2 Add `GET /api/tunes/{id}/tracks` (`limit`, `after`, 400 on invalid) to `TunePerformanceController`, anonymous, with OpenAPI annotations
- [x] 2.3 Integration tests (Testcontainers): tracks across the catalogue, Catalogue Track, unresolved excluded, Tune twice in a Track, paging and invalid parameters, never recorded, anonymous access
- [x] 2.4 Commit `feat(track): list the tracks where a tune can be heard`

## 3. Frontend: *Heard in*

- [ ] 3.1 Add `TuneService.tracks` and types in `app/src/routes/tunes/Tunes.ts` with vitest tests
- [ ] 3.2 Add `HeardIn.svelte` (title link, Artist, Album, offset, *Play from m:ss*, *No audio yet*, *Load more*), use it on the Tune page, reload on live events; check with `svelte-autofixer`
- [ ] 3.3 Playwright e2e with `page.route` mocks: two Tracks with play link, Catalogue Track, no section, Load more
- [ ] 3.4 `bun run format`, then commit `feat(ui): show where a tune can be heard`

## 4. Docs and finish

- [ ] 4.1 Check `GLOSSARY.md` (no term change expected) and update `README.adoc` features
- [ ] 4.2 Run `./mvnw clean verify` and fix failures
- [ ] 4.3 Archive the change on the branch (`/openspec-archive-change`)
- [ ] 4.4 Push and open the PR titled `feat(track): list the tracks where a tune can be heard`, body with `Closes #879`
