Issue: #887

## Why

In the track list, the Performances of a Track are one run-on sentence per Tune
(`1. Jackie Coleman's Reel · starts at 0:00· key G [Identified from the audio]`). The design audit of the list (#880)
found: no space before the second `·` (`0:00· key G`); the identification badge wraps under the text on mobile and on
long names; Tune names, Dance types, start offsets and keys cannot be scanned because nothing is aligned; the start
offset is plain text although the player can start there; notes are indented with a fixed `ml-5` whatever the width of
the position number.

## What Changes

- Track card, *Tunes* list: each Performance becomes a compact grid row: position, Tune name with its Dance type, start
  offset, key, identification badge. Notes sit on a second line aligned with the Tune name.
- The start offset is a button that plays the Track from that offset (starts it, or seeks it when loaded).
- The badge stays on its own grid cell and no longer wraps under the text; on narrow screens the row reflows to two
  lines (name first, then offset, key and badge) instead of splitting mid-phrase.
- Fixes the missing space before the key.
- Not breaking; no REST change.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `track`: layout and behaviour of the Performances in the UI track list.

## Impact

- Module: `track` (UI only). Files: `app/src/routes/tracks/component/TrackList.svelte`,
  `app/src/routes/tracks/IdentificationBadge.svelte` (no wrapping), and their tests.
- `app/e2e/track-performances.test.js` must stay green (`starts at 1:35.5`, `key G`).
- No REST or OpenAPI change, no schema change, no dependency change.
- `GLOSSARY.md`: no term changes.

## Out of scope

- The Tune page, the Track page and the Performance editor.
- Backend, OpenAPI, the identification flow and the *Identify again* button.
- Showing a Transcription in the card.

## Suggested PR title

`fix(ui): lay out the performances of a track card as a grid`
