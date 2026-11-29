## Context

`TrackList.svelte` renders the title row as one `flex items-start gap-3` line: play button, a `min-w-0 flex-1` block (owner, title with `truncate`, status lines), Favourite, add to Playlist and, for the owner, Edit and Delete. The fixed-width controls take the room, so the block collapses.

## Goals / Non-Goals

- Goals: full, wrapped title at 390 px; desktop layout unchanged; theme tokens only.
- Non-Goals: an overflow `Menu`, other lists (see proposal).

## Decisions

- **Actions drop below the title on narrow screens, rather than into the `Menu`.** Edit and Delete stay one tap away and keep their accessible names; no new component or keyboard handling.
- **Layout.** The row becomes `flex flex-wrap sm:flex-nowrap`. The text block keeps `min-w-0 flex-1` but takes the remaining width after the play button (`basis-0` with the play button, so it stays beside it); the actions are wrapped in one container that is `basis-full` with a left indent matching the play button on narrow screens and `sm:basis-auto sm:pl-0` from `sm` up. Favourite and add to Playlist move into that container, next to Edit and Delete.
- **Title.** `truncate` becomes `line-clamp-2 break-words` on the title and owner keeps `truncate` (one line, now with the full width). The `title` attribute is not added; the detail panel and the play button label already carry the full text.
- Stay reactive / REST: not applicable, no backend or API change.

## Risks / Trade-offs

- A second line of controls makes each card slightly taller on phones; accepted for a readable title.
- The actions container must keep touch-size targets (`h-11`/`w-11` already on the play button; Favourite and playlist buttons unchanged).

## Open Questions

None.
