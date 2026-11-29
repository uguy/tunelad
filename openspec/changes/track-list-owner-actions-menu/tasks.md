## 1. Branch

- [x] 1.1 Create branch `feat/owner-actions-menu` from an up-to-date `main`

## 2. Menu and icon

- [x] 2.1 Add the `more` kebab icon to `app/src/lib/icons.ts`
- [x] 2.2 Add a `chevron` prop (default `true`) to `app/src/lib/ui/Menu.svelte`; extend `Menu.svelte.test.ts` for the no-chevron trigger
- [x] 2.3 Run `svelte-autofixer` on `Menu.svelte`; commit `feat(ui): let a menu drop its chevron`

## 3. Track card actions

- [x] 3.1 In `TrackList.svelte`, replace the Edit/Delete pills by a `Menu` (kebab, `label` "actions for track {title}") with Edit then Delete (`text-danger`) items keeping the aria-labels "edit track {title}" / "delete track {title}"
- [x] 3.2 Update `TrackList*.svelte.test.ts` and the Playwright tests (`track-ownership`, `track-performances`, `responsive`, `wma-audio`) to open the menu; add a test for order, danger colour and keyboard (Escape returns focus)
- [x] 3.3 Run `svelte-autofixer` on `TrackList.svelte`; commit `feat(ui): group a track's owner actions behind a menu`

## 4. Comment actions

- [x] 4.1 In `Comments.svelte`, replace the Edit/Delete buttons by the same menu (label "actions for comment by {author}"), items keeping "Edit comment by X" / "Delete comment by X"
- [x] 4.2 Update `Comments.svelte.test.ts` and `e2e/comments.test.js`; run `svelte-autofixer`; commit `feat(ui): group a comment's actions behind a menu`

## 5. Finish

- [x] 5.1 Run `cd app && bun run format`; check both themes and a phone width for the card title row
- [x] 5.2 Confirm no `GLOSSARY.md` term changes; update `README.adoc` features if user-visible
- [x] 5.3 Run `./mvnw clean verify`
- [ ] 5.4 Archive the change on the branch (`/openspec-archive-change`), then push and open the PR titled `feat(ui): group owner actions behind a menu`, body with `Closes #886`
