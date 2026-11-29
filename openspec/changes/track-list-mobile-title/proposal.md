Issue: #883

# Proposal

## Why

At 390 px the title row of a Track holds the play button, owner, title, Favourite button, add-to-Playlist button and, for the owner, Edit and Delete. The title and owner shrink to `Al…` / `J…`, so the one thing that identifies a Track is unreadable; `truncate` is the only defence. Found by the design audit of the Track list (#880).

## What Changes

- On narrow screens the Track title gets the width of the row and wraps over at most two lines (then an ellipsis); the owner name is no longer squeezed either.
- The row's actions (Favourite, add to Playlist, and for the owner Edit and Delete) move to their own line below the title on narrow screens, keeping touch-size targets. From the `sm` breakpoint up the row is unchanged.
- `responsive.test.js` asserts that the full title of the fixture Track is readable at 390 px.
- Theme tokens only; no new colours.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `appearance`: the *Responsive layout* requirement gains the rule that a Track's title stays readable on a phone.

## Impact

- UI only; no backend module and no REST API change (no breaking change, no OpenAPI update).
- Code: `app/src/routes/tracks/component/TrackList.svelte` (title row), `app/e2e/responsive.test.js`.
- `GLOSSARY.md`: no term changes.

Suggested PR title: `fix(ui): wrap the track title on mobile`

## Out of scope

- Moving the actions into the `Menu`.
- Changing the Track card on desktop, the Waveform, tags or the detail panel.
- Other lists (Sets, Playlists, Tunes) that may share the problem.
