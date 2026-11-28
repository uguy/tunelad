# Tasks

## 1. Baseline

- [x] 1.1 Create branch `docs/track-list-design-audit` from an up-to-date `main`; verify with `git branch --show-current`.
- [x] 1.2 Read `PRODUCT.md`, `DESIGN.md`, `app/README.md` and the Track list sources (`app/src/routes/tracks/+page.svelte`, `Performances.ts`, `Comments.svelte`); verify by listing the intended design principles in the audit notes.
- [x] 1.3 Build, run `node docs/images/screenshots.mjs` and capture the Track list (light and dark, narrow and wide, with details, comments and Performances open); verify the new images exist in `docs/images`.

## 2. Audit

- [x] 2.1 Apply the `frontend-design` skill to the screenshots and code; record defects by theme (density, hierarchy, spacing, dark theme, accessibility), each with evidence (screenshot or component); verify every defect is concrete and actionable.
- [x] 2.2 Check each defect against theme tokens (`palette.test.ts`) and ADRs in `docs/adr/`, flagging any contradiction; verify no proposed fix needs a raw colour.
- [x] 2.3 Create one sub-issue of #880 per defect (`gh issue create --parent 880`) with glossary terms, affected component, out of scope and suggested PR title; verify with `gh issue view 880` that all appear as sub-issues.

## 3. Wrap-up

- [x] 3.1 Update `GLOSSARY.md` only if a term changed (none expected); verify with `git diff GLOSSARY.md`.
- [x] 3.2 Run `cd app && bun run format` and `./mvnw clean verify` (palette test and Playwright mocks stay green); verify it passes.
- [x] 3.3 Archive the change on the feature branch, then open the PR titled `docs(ui): audit the track list design` with `Closes #880` in the body.
