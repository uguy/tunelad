Issue: #886

## Why

Found by the design audit of the Track list (#880). An owned Track card shows two outlined pills, Edit and Delete, next
to the favourite and playlist icons: five controls compete in the title row, the destructive action weighs as much as
Edit, and the Comment's own Edit/Delete pills have a different size, so the same actions look different at two levels
of one card.

## What Changes

- On a Track card, Edit and Delete move into the existing `Menu` behind a kebab button (Delete last, in the danger
  colour). The kebab is shown only to the Owner or an Administrator, as the pills are today.
- On a Comment, Edit and Delete move into the same kebab menu, so both levels of the card share one pattern and one
  size.
- `Menu` gets an option to drop its chevron, and the icon set gets a kebab ("more") icon.
- The accessible names stay: the menu items keep the labels of today's buttons (`edit track {title}`,
  `delete track {title}`, `Edit comment by {author}`, `Delete comment by {author}`); the kebab is named after what it
  acts on.
- Delete still asks for confirmation (Track) and acts as today (Comment).
- No REST change, no breaking change.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `track`: the UI offers Edit and Delete of a Track through a menu instead of two always-visible buttons.
- `comment`: the UI offers Edit and Delete of a Comment through a menu.

## Impact

- Modules: `track` and `comment`, UI only. No backend, REST or OpenAPI change.
- Code: `app/src/routes/tracks/component/TrackList.svelte`, `app/src/lib/Comments.svelte`,
  `app/src/lib/ui/Menu.svelte`, `app/src/lib/icons.ts`; their vitest tests and the Playwright tests that click Edit
  or Delete (`track-ownership`, `track-performances`, `comments`, `responsive`, `wma-audio`).
- `GLOSSARY.md`: no term changes.

## Out of scope

- Any backend change.
- Actions of other lists (playlists, sets, albums).
- Changing the delete confirmation or the edit form.
- Moving the favourite and playlist controls.

## Suggested PR title

`feat(ui): group owner actions behind a menu`
