## 1. Branch

- [x] 1.1 Create branch `fix/tune-link-accent-ink` from an up-to-date `main`

## 2. Tune link colour

- [x] 2.1 Add a vitest test (next to `palette.test.ts`) that fails when a `.svelte` file under `app/src` uses `text-accent` as a text colour (not `text-accent-ink`); see it fail
- [x] 2.2 Change the Tune link in `app/src/routes/tracks/component/TrackList.svelte` to `text-accent-ink`; re-grep `text-accent\b` across `app/src` and fix any other text use
- [x] 2.3 Run `bun run format` in `app/`; commit `fix(ui): use the accent ink colour for tune links`

## 3. Verify and ship

- [ ] 3.1 Run `./mvnw clean verify`
- [x] 3.2 Update `README.adoc` features only if user-visible (not expected); no `GLOSSARY.md` term changes
- [ ] 3.3 Archive the change on the branch, then push and open the PR titled `fix(ui): use the accent ink colour for tune links`, body saying `Closes #901`
