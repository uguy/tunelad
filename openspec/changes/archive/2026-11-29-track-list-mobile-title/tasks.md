## 1. Branch

- [x] 1.1 Create `fix/track-list-mobile-title` from an up-to-date `main` (done by `/next-slice`; check with `git branch --show-current`)

## 2. Wrap the title on narrow screens

- [x] 2.1 In `TrackList.svelte`, let the title row wrap: text block beside the play button, actions container on its own line below `sm`, unchanged from `sm` up
- [x] 2.2 Replace `truncate` on the title with a two-line clamp that wraps long words; keep theme tokens only
- [x] 2.3 Add to `app/e2e/responsive.test.js` a 390 px test: the fixture Track's full title is visible, spans at most two lines, the controls sit below it, and the page does not scroll horizontally
- [x] 2.4 Check the component with the Svelte MCP `svelte-autofixer`, then `cd app && bun run format`
- [x] 2.5 Commit: `fix(ui): wrap the track title on mobile`

## 3. Wrap-up

- [x] 3.1 Update `GLOSSARY.md` only if a term changed (none expected)
- [x] 3.2 Run `./mvnw clean verify`; README.adoc features need no update (not user-visible as a feature)
- [x] 3.3 Archive the change on the branch (`/openspec-archive-change`)
- [ ] 3.4 Push and open the PR titled `fix(ui): wrap the track title on mobile`, body ending with `Closes #883`
