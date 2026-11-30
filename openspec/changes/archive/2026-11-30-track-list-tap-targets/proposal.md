Issue: #891

# Proposal

## Why

The impeccable re-audit of the Track list (#880) measured many card controls below the WCAG 2.5.8 floor of 24x24 CSS
px, and most are far from the 44 px touch guideline: the More toggle (45x16), tag chips (~50x20), the Track's
actions menu, the favourite (36x36) and add-to-playlist (52x36) buttons, Identify again (104x26), the Comment
actions, and the footer links (19 px high). Adjacent controls make a fingertip hit the wrong one on a phone.

## What Changes

- Every interactive control of a Track card, its Comments and the footer gets a hit area of at least 44 px high on
  touch (coarse pointer) and at least 24x24 px on desktop, using padding or a pseudo-element so the visual size stays
  tight where needed.
- The More/Less toggle spans the full row height; the Comments and More toggles and the tags no longer overlap.
- Adjacent hit areas never overlap.
- A Playwright test at 390 px asserts the bounding boxes of the card controls and the absence of overlap.

Frontend only: no REST API change, no breaking change.

## Capabilities

### New Capabilities

### Modified Capabilities
- `appearance`: the Responsive layout requirement gains concrete minimum sizes and non-overlap for touch targets.

## Impact

- Modules: UI only (`app/`); no Modulith module is touched.
- Code: `TrackList.svelte`, `FavouriteButton.svelte`, `AddToPlaylist.svelte`, `Comments.svelte`, `Footer.svelte`,
  possibly a shared utility in `app/src/app.css` and `lib/ui/menuItem.ts`; `app/e2e/` gets a tap-target test.
- Proposed PR title: `fix(ui): enlarge the tap targets of the track list`.

## Out of scope

- Visual redesign or growing the visible size of controls beyond what a hit area needs.
- Controls outside the Track list, its Comments and the footer (header, player bar, other pages).
- Changing what the controls do (the Delete confirmation stays as is).
- Any REST API or backend change.
