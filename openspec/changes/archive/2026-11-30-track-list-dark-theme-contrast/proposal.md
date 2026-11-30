Issue: #889

## Why

Found by the design audit of the Track list (#880). In the dark theme the unplayed waveform bars (`--wave` `#6b6b78`)
sit close to the card surface (`#1d1d22`) and their reflection (35% opacity) is almost invisible. The card, the
comment boxes and the comment textarea all use `bg-surface` with a hairline `border-line`, so nesting reads as a pile
of identical outlines. The tag chips (`bg-canvas`) nearly vanish on the card in the dark theme, and are weak on white
in the light theme.

## What Changes

- The waveform's resting colour is raised in both themes, and its reflection is drawn more visibly.
- Tag chips get a fill that stands out from the card surface in both themes, with their text still at 4.5:1.
- Nested blocks (each comment, the comment textarea) get a distinct tinted fill from a new theme token instead of
  another bordered box on the same surface.
- `palette.test.ts` gains the new pairs (new token against the card surface, text on it, waveform against the surface
  at the raised ratio); the other themed lists keep working unchanged.
- No REST change, no breaking change; colours come from theme tokens only.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `appearance`: the waveform, tag chips and nested blocks of a card stay distinguishable from the card surface in both themes.

## Impact

- Module: `track` (UI only), through the shared `appearance` capability. No backend, REST or OpenAPI change.
- Code: `app/src/app.css` tokens, `app/src/lib/Waveform.svelte`, `app/src/lib/Comments.svelte`,
  `app/src/routes/tracks/component/TrackList.svelte` (chips), `app/src/lib/palette.test.ts`.
- `GLOSSARY.md`: no term changes.

## Out of scope

- Layout, spacing or typography changes of the card.
- Other lists that show Tracks (playlists, favourites, Tune page, Album page), beyond what the shared Waveform and
  Comments components inherit.
- Redesigning the palette, the accent colour or the header.
- Any backend or REST change.

## Suggested PR title

`fix(ui): raise the contrast of the waveform and nested surfaces in the track list`
