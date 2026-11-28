# Tasks

## 1. Branch

- [x] 1.1 Ensure the feature branch `feat/link-tracks-tunes-to-tune-page` exists, created from an up-to-date `main`

## 2. Track details link their Tunes

- [x] 2.1 In `TrackList.svelte`, link a resolved Performance to `/tunes/{tuneId}`; show an unresolved one as plain text with a muted "not in the catalogue" hint (use `svelte-autofixer`)
- [x] 2.2 Add a vitest component test (resolved and unresolved cases) and a Playwright e2e test with mocked API
- [x] 2.3 Commit: `feat(ui): link a track's tunes to their tune page`

## 3. Sets page links their Tunes

- [x] 3.1 In `routes/sets/+page.svelte`, link each Tune to `/tunes/{id}` keeping the layout and focus visibility
- [x] 3.2 Add a vitest or e2e test following a Tune link from the Sets page
- [x] 3.3 Commit: `feat(ui): link a set's tunes to their tune page`

## 4. Wrap up

- [ ] 4.1 Check `GLOSSARY.md` (no term change expected) and README.adoc features
- [ ] 4.2 `cd app && bun run format`, then `./mvnw clean verify` passes
- [ ] 4.3 Archive the change on the branch, push and open the PR titled `feat(ui): link a track's tunes to their tune page`, body with `Closes #878`
