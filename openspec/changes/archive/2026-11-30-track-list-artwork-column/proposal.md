Issue: #888

# Proposal

## Why

The generated artwork of a Track card is a 144px gradient square that carries no information. It pushes the whole card
content 160px to the right, and when the card grows (More, comments) the column under the square stays empty: about a
quarter of the card width is blank. It is hidden under 640px, so mobile and desktop layouts diverge. Found by the design
audit of the Track list (#880).

## What Changes

- The Track card no longer has a left artwork column; its content spans the full card width in every state.
- The artwork shrinks to a 56px square in the header row, next to the play button, and is shown from 640px up (it narrowed the title on a phone).
- The expanded details (Set, Performances, edit form) and the comments use the full card width, with no layout jump
  when toggling More/Less.

## Capabilities

### New Capabilities

### Modified Capabilities
- `track`: new requirement "Track card layout" (the card's content spans the full width, artwork is a small header element).

## Impact

- Module: `track` (UI only). No REST API change, not breaking.
- Code: `app/src/routes/tracks/component/TrackList.svelte`; Playwright test for the layout. `app/src/lib/artwork.ts`
  is unchanged (also used by `PlayerBar.svelte` and `PlaylistTracks.svelte`).
- Proposed PR title: `fix(ui): use the full card width for the track details`.

## Out of scope

- Real cover images, or the Album `cover` of the backend.
- Artwork in `PlayerBar` and `PlaylistTracks`.
- Redesign of the card's actions menu, title hierarchy or comments (see #909 to #912).
