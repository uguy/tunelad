Issue: #901

## Why

Tune links in the expanded Track use `text-accent` (#ea580c) on the white surface: a contrast of 3.56:1, below the 4.5:1 AA threshold for small text. The `accent-ink` token (#c2410c in the light theme, #fb923c in the dark one) exists for text-sized accent use. `palette.test.ts` checks token pairs, not which token a component uses, so it never caught this. Orange also doubles as the primary button colour, so a link in the plain accent looks like a button.

## What Changes

- The Tune link of each Performance in the expanded Track list uses `text-accent-ink` instead of `text-accent` (`app/src/routes/tracks/component/TrackList.svelte`).
- No other `text-accent` text use remains in `app/src` (checked with a grep for `text-accent\b`).
- A test guards against `text-accent` being used for text again.

Modules and surface: UI only (frontend); no REST API change, no breaking change.

Suggested PR title: `fix(ui): use the accent ink colour for tune links`

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `appearance`: text-sized accent uses (links) must use the accent ink colour.

## Impact

- `app/src/routes/tracks/component/TrackList.svelte` (one class change).
- A vitest test next to `palette.test.ts` scanning `app/src` for `text-accent`.
- No backend, API, OpenAPI or GLOSSARY change.

## Out of scope

- New colour tokens.
- Redesigning how links differ from buttons beyond the colour.
