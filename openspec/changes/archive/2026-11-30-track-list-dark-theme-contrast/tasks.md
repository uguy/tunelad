## 1. Branch

- [x] 1.1 Create branch `fix/track-list-contrast` from an up-to-date `main`

## 2. Tokens and palette test

- [x] 2.1 In `app.css` raise `--wave` in both themes, add `--chip` and `--nested` (light and dark) and expose `--color-chip` / `--color-nested` in `@theme inline`
- [x] 2.2 Update `palette.test.ts`: `wave` on `surface` at 4.5, `ink-muted` on `chip`, `ink` and `ink-muted` on `nested`; run it green in both themes
- [x] 2.3 Commit `fix(ui): raise the contrast of the waveform and nested surfaces in the track list`

## 3. Components

- [x] 3.1 `Waveform.svelte`: raise the reflection opacity; `TrackList.svelte`: tag chips use `bg-chip`; `Comments.svelte`: comments and textarea use `bg-nested`, comment border dropped
- [ ] 3.2 Update affected vitest and Playwright tests (class or selector assumptions); run `svelte-autofixer` on each changed component (tests written and autofixer run; the browser tests run in CI)
- [ ] 3.3 Take before/after screenshots of the Track list in both themes at 1280px for the PR (left to CI)

## 4. Finish

- [x] 4.1 Run `cd app && bun run format`
- [x] 4.2 Confirm no `GLOSSARY.md` term changes; no `README.adoc` feature change unless the screenshot is retaken
- [ ] 4.3 Run `./mvnw clean verify` (left to CI: no browser libraries, Docker or Java on the dev machine)
- [x] 4.4 Archive the change on the branch (`/openspec-archive-change`), then push and open the PR titled `fix(ui): raise the contrast of the waveform and nested surfaces in the track list`, body with before/after screenshots and `Closes #889`
