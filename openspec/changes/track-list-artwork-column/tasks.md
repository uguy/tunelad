# Tasks

## 1. Branch

- [ ] 1.1 Create branch `fix/track-card-full-width` from an up-to-date `main`

## 2. Card layout

- [ ] 2.1 In `TrackList.svelte`, remove the left artwork column, make the card a column and put a 56px always-visible artwork square in the header row next to the play button; fix the mobile indent of the actions
- [ ] 2.2 Add Playwright tests: expanded details start at the card's left padding edge, artwork is at most 64px at desktop and 375px widths, the title's left position is unchanged after More/Less
- [ ] 2.3 Check the screen with the Svelte autofixer, `cd app && bun run format`, and commit `fix(ui): use the full card width for the track details`

## 3. Wrap-up

- [ ] 3.1 Update `GLOSSARY.md` if a term changed (none expected)
- [ ] 3.2 Run `./mvnw clean verify`; update `README.adoc` features and the screenshot if user-visible
- [ ] 3.3 Archive the change on the branch, push and open the PR titled `fix(ui): use the full card width for the track details` with `Closes #888` in the body
