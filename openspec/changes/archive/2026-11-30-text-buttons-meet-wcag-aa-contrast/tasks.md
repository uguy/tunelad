## 1. Branch

- [x] 1.1 Create branch `fix/accent-text-button-contrast` from an up-to-date `main`

## 2. Palette and buttons

- [x] 2.1 In `app/src/app.css`, add `--accent-deep` (#9a3412) to both themes and `--color-accent-deep`; make `.btn-accent` `bg-accent-strong hover:bg-accent-deep`; correct the header comment (text on accent uses `accent-strong`, `accent` is for icons and large text)
- [x] 2.2 Apply the same resting/hover pair to `file:bg-accent` on the upload page and the active tab in `AbcViewer.svelte`; leave icon buttons on `accent`
- [x] 2.3 In `palette.test.ts`, add `['on-accent', 'accent-deep', 4.5]`, keep `on-accent`/`accent-strong` at 4.5, and comment that `on-accent`/`accent` at 3 is for icons only; update any component/e2e test that asserts the old classes
- [x] 2.4 Run `svelte-autofixer` on `AbcViewer.svelte`; commit `fix(ui): meet WCAG AA contrast on accent text buttons`

## 3. Finish

- [x] 3.1 Run `cd app && bun run format`
- [x] 3.2 Take light and dark screenshots of a page with text buttons to confirm the hover is distinct; retake the README screenshot with `node docs/images/screenshots.mjs` and update `README.adoc` if a text button is visible
- [x] 3.3 Confirm no `GLOSSARY.md` term changes (none expected)
- [ ] 3.4 Run `./mvnw clean verify`
- [x] 3.5 Archive the change on the branch (`/openspec-archive-change`), then push and open the PR titled `fix(ui): meet WCAG AA contrast on accent text buttons`, body with `Closes #890`
