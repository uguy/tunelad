## 1. Branch

- [x] 1.1 Create branch `feat/track-list-title-hierarchy` from an up-to-date `main`

## 2. Title block

- [x] 2.1 In `TrackList.svelte`, make the title `text-lg font-semibold` and move the Owner into a meta line under it (Owner, Artist, Album, tune count, empty parts omitted); keep `track-owner` and `track-title` test ids
- [x] 2.2 Fetch each card's Performances into `details` when it nears the viewport (one fetch per Track, none for a Catalogue Track), and show the one-line Tune preview (`track-tunes`, truncated, full list in `title`)
- [x] 2.3 Update `TrackList*.svelte.test.ts` for the new order, the meta line, the preview, an unresolved Performance and a Track without Performances; update the Playwright tests that mock `GET /api/tracks/{id}` or read the Owner (`track-ownership`, `track-paging`, `responsive`) and add a check at a phone width
- [x] 2.4 Run `svelte-autofixer` on `TrackList.svelte`; check both themes with `palette.test.ts`; commit `feat(ui): strengthen the title hierarchy of the track card`

## 3. Finish

- [ ] 3.1 Run `cd app && bun run format`
- [ ] 3.2 Confirm no `GLOSSARY.md` term changes (Track, Owner, Artist, Album, Performance, Tune are used as defined); update `README.adoc` features and retake the screenshot if user-visible
- [ ] 3.3 Run `./mvnw clean verify`
- [ ] 3.4 Archive the change on the branch (`/openspec-archive-change`), then push and open the PR titled `feat(ui): strengthen the title hierarchy of the track card`, body with `Closes #885`
