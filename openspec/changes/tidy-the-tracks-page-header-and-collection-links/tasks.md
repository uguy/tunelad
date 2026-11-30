## 1. Branch

- [x] 1.1 Create branch `refactor/tracks-page-header` from an up-to-date `main`

## 2. Collection tabs and header

- [x] 2.1 Add `CollectionTabs.svelte` (segmented, `aria-current` for `current`) and a component test (labels, hrefs, current state)
- [x] 2.2 Rework the Tracks page header: title and Upload / Log in on one centred row, tabs below; check with `svelte-autofixer`
- [x] 2.3 Update `app/e2e/collections.test.js` (and the page test) for the new structure; commit `refactor(ui): tidy the tracks page header and collection links`

## 3. Quieter search

- [x] 3.1 Restyle the search field (no pill, lighter Search button), keeping ids, labels and behaviour; update tests if selectors change
- [x] 3.2 Run `bun run format`; commit `refactor(ui): quiet the tracks search field`

## 4. Wrap up

- [ ] 4.1 Retake the audit screenshots for light narrow and dark wide and check the 360 px layout
- [ ] 4.2 Update `GLOSSARY.md` only if a term changed (none expected)
- [ ] 4.3 Run `./mvnw clean verify`; update `README.adoc` features only if user-visible text changed
- [ ] 4.4 Archive the change on the branch, then open the PR titled `refactor(ui): tidy the tracks page header and collection links` with `Closes #904`
