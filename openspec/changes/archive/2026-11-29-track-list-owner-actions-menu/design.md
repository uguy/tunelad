## Context

`TrackList.svelte` renders two pill buttons (`text-xs`, `px-3 py-1`) for Edit/Delete; `Comments.svelte` renders `btn-quiet`
(`text-sm`, `px-4 py-2`) for the same actions. `Menu.svelte` (used by `AccountMenu` and `AddToPlaylist`) provides the
accessible popup: `aria-haspopup`, `aria-expanded`, arrow keys, Escape, focus return. Its trigger always appends a chevron.

## Goals / Non-Goals

**Goals:** one pattern and one size for owner actions on Tracks and Comments; Delete last, `text-danger`; keyboard and
screen-reader access preserved. **Non-Goals:** backend, other lists, delete confirmation, edit form.

## Decisions

- **Reuse `Menu`**, as the issue asks, rather than a new component. Add a boolean prop `chevron` (default `true`) so the
  kebab trigger shows only its icon; existing users are unchanged.
- **New `more` icon** (three vertical dots) in `icons.ts`; the trigger is an icon button with `label` "actions for track
  {title}" / "actions for comment by {author}" and a 44px-friendly hit area via `triggerClass`.
- **Items are `<button role="menuitem">`** that keep today's aria-labels (so the e2e selectors `getByRole('menuitem',
  { name })` replace `getByRole('button', { name })`). Edit calls `startEdit`; Delete keeps `window.confirm` for Tracks.
  Delete is separated and uses `text-danger hover:bg-danger-soft` (theme tokens only).
- **One item class** shared by both call sites, so the two levels look identical; the menu is the only size decision.
- **Focus after Edit**: the Menu closes after the click; the edit form is rendered in place, so no extra focus handling
  beyond the existing behaviour. While a Comment's edit form is open its menu is hidden, as the buttons are today.
- Disabled state (`busy`) on the Comment Delete item is kept: `Menu` skips `:disabled` items.

## Risks / Trade-offs

- One extra click for Edit/Delete: accepted by the issue; actions are infrequent.
- Playwright tests that click the pills must open the menu first: updated in the same task group.
- No REST change, so no OpenAPI update; no blocking call involved.
