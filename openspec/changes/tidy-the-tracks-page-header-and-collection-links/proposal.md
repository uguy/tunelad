Issue: #904

## Why

The Track list design audit (#880) found the header of the Tracks page weak: `Favourites` and `Playlists` are borderless
muted links that read as plain text until hovered, `Upload` floats at the right bottom-aligned with them instead of
sitting with the page title, and the full-width pill search field competes with the Track cards below it.

## What Changes

- The collection links (Favourites, Playlists) become a visible segmented control: outlined segments with a clear
  affordance at rest, and a current state (`aria-current="page"`) that other pages can reuse.
- `Upload` (or `Log in to upload`) aligns with the page title on the same row, centred on it.
- The search field gets quieter: a lighter shape and no heavy pill, with the Search button kept but less dominant.
- Theme tokens only; `palette.test.ts` keeps passing.

Assumption: the current state is built into the shared segmented control, but it is only mounted on `/tracks`, since the
Favourites and Playlists pages are out of scope.

Modules: UI only (`app/`); no REST API change, not breaking.

## Out of scope

- The Header navigation.
- The Favourites and Playlists pages themselves (no tabs added there).
- Any REST API, backend or `GLOSSARY.md` change (no term changes).

## PR title

`refactor(ui): tidy the tracks page header and collection links`

## Impact

- `app/src/routes/tracks/+page.svelte` (header, search form), a small collection-tabs component, `app/e2e/collections.test.js`,
  `TracksPage.svelte.test.ts`.
- `openspec/specs/appearance`: modified requirement "Collections navigation".
