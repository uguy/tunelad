Issue: #878

# Proposal

## Why

A Track's details list its Tunes as plain text, and the Sets page does the same, so a visitor who wants to read about a Tune
heard on a recording has to search for it. The Set page already links its Tunes to their Tune page; the other two places should
behave the same way.

## What Changes

- In a Track's details (tracks list, search results, favourites), each resolved Performance links to `/tunes/{id}`.
- An unresolved Performance (listed name only, no Tune) stays plain text with a muted "not in the catalogue" hint.
- On the Sets page, each Tune of a Set links to `/tunes/{id}`.
- UI only: `Performance.tuneId` and `SetTune.id` are already in the API responses. No REST change, no breaking change.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `track`: the Tunes section of a Track's details links resolved Performances to their Tune page and flags unresolved ones.
- `set`: "Sets in the UI" also requires links to the Tune pages on the Sets page.

## Impact

- Modules: `track` and `set` (frontend only: `app/src/routes/tracks/component/TrackList.svelte`, `app/src/routes/sets/+page.svelte`).
- REST API: unchanged, so the OpenAPI description is unchanged.
- Tests: vitest component tests and a Playwright e2e test with mocked API.
- `GLOSSARY.md`: no term changes.

## Out of scope

- Linking from anywhere else (albums, playlists, comments).
- Resolving unresolved Performances, or any backend change.
- Restyling the Tunes section.

## PR title

`feat(ui): link a track's tunes to their tune page`
