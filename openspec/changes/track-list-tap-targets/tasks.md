## 1. Branch

- [x] 1.1 Create `fix/track-list-tap-targets` from an up-to-date `main` (done by `/next-slice`)

## 2. Shared hit-area utility and card controls (commit: `fix(ui): enlarge the tap targets of the track list`)

- [x] 2.1 Add a hit-area utility to `app/src/app.css` (24 px floor on fine pointers, 44 px on `pointer: coarse`)
- [x] 2.2 Apply it in `TrackList.svelte`: tags, Comments, More (full row height), Identify again, kebab trigger, menu items; no overlap between neighbours
- [x] 2.3 Apply it in `FavouriteButton.svelte` and `AddToPlaylist.svelte` (trigger and menu items)
- [x] 2.4 Apply it in `Comments.svelte` (kebab, Post/Cancel/Edit/Delete) and `Footer.svelte` links
- [x] 2.5 Run `svelte-autofixer` on every edited component and `cd app && bun run format`

## 3. Tests

- [x] 3.1 Playwright `app/e2e/tap-targets.test.js` at 390 px (touch): bounding boxes of the card controls are at least 44 px high and adjacent boxes do not overlap
- [x] 3.2 Same file at 1280 px: every card control and footer link is at least 24x24 px
- [x] 3.3 Existing e2e (`responsive`, `track-performances`, `comments`) still pass

## 4. Wrap-up

- [x] 4.1 Update `GLOSSARY.md` only if a term changed (none expected)
- [ ] 4.2 Run `./mvnw clean verify`; update `README.adoc` features only if user-visible text changes
- [ ] 4.3 Archive the change on the branch (`/openspec-archive-change`)
- [ ] 4.4 Push and open the PR titled `fix(ui): enlarge the tap targets of the track list`, body with `Closes #891`
