## 1. Branch

- [x] 1.1 Create `fix/track-performances-grid` from an up-to-date `main`

## 2. Player entry point

- [x] 2.1 Read `app/src/lib/player.svelte.ts` and `TrackList.svelte`'s `play`; add a start-at-seconds path (or convert with the Track's duration) with a vitest test
- [x] 2.2 `bun run format`, then commit `feat(ui): start a track at a given offset`

## 3. Performances grid

- [x] 3.1 Rework the *Tunes* list in `app/src/routes/tracks/component/TrackList.svelte` as a grid: position, name + Dance type, start-offset button, key, badge; notes on a second aligned line; two-line reflow on narrow screens; check with `svelte-autofixer`
- [x] 3.2 Keep `IdentificationBadge.svelte` from wrapping (own cell); update its test if markup changes
- [x] 3.3 Component tests in `TrackList.svelte.test.ts`: separate offset and key, button plays from the offset, Catalogue Track plain text, missing key/badge, notes aligned
- [x] 3.4 Playwright: keep `track-performances.test.js` green; add a mobile-width case (no wrapped badge, offset button starts playback at the offset) with `page.route` mocks
- [x] 3.5 `bun run format`, then commit `fix(ui): lay out the performances of a track card as a grid`

## 4. Docs and finish

- [x] 4.1 Check `GLOSSARY.md` (no term change expected) and `README.adoc` features (update only if user-visible wording applies)
- [ ] 4.2 Run `./mvnw clean verify` and fix failures
- [ ] 4.3 Archive the change on the branch (`/openspec-archive-change`)
- [ ] 4.4 Push and open the PR titled `fix(ui): lay out the performances of a track card as a grid`, body with `Closes #887`
