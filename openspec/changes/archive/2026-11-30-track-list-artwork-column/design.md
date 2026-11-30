# Design

## Context

`TrackList.svelte` renders each card as a flex row: a `hidden h-36 w-36 sm:block` gradient div, then a `flex-1`
column holding the header row (play button, title and meta, actions), the details, the edit form and the comments.
Everything is therefore indented by the square, which is hidden under `sm`.

## Goals / Non-Goals

**Goals:** details and comments use the full card width; one layout for all screen widths; keep the gradient identity.

**Non-Goals:** real artwork; changes to `artworkGradient`, `PlayerBar` or `PlaylistTracks`.

## Decisions

- Remove the artwork column and make the card a plain column (`flex-col`). The artwork becomes a `h-14 w-14 shrink-0
  rounded-sm` element inside the header row, after the play button, from `sm` up (under it the title needs the room). Rejected: keeping the column but
  shrinking it, which still indents the details by its width.
- The artwork stays `aria-hidden` (decorative).
- On a phone the header row already wraps (title below, actions indented `pl-14`); the indent is adjusted to the play
  button plus artwork width so the actions still align under the title.
- Frontend only: no REST, OpenAPI or reactive concern. Colours stay on theme tokens.

## Risks / Trade-offs

- 56px of artwork plus the play button narrows the title on small phones; the title already wraps (#909), so acceptable.
- Existing Playwright tests may rely on card structure; they are run and adjusted in the task group.
