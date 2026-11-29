# Design

## Context

- `TrackList.svelte` already renders `<Comments subject="tracks">` only inside the expanded details (`{#if expanded[track.id]}`); a collapsed card shows nothing about Comments, and an expanded one shows the full thread and composer. Spec and issue #884 are reconciled as: count always visible, thread closed until asked.
- `Comments.svelte` is shared with the Tune and Set pages, which keep it open.
- Module rules: `comment` may depend on `track`; `track` cannot depend on `comment` (cycle). So `TrackDTO` cannot carry a count without inverting a dependency. Cross-module side effects go through events.
- Track pages are paged (`TrackPage`), so a page has a bounded set of ids.

## Goals / Non-Goals

**Goals:**
- Closed card shows `Comments (N)`; thread and composer only after activation.
- One request for the counts of a page; no N+1.
- Keyboard operable disclosure; theme tokens only.

**Non-Goals:**
- Changing the Tune/Set pages, `TrackDTO`, or the Comment write paths.

## Decisions

1. **Counts endpoint in the `comment` module**: `GET /api/tracks/comment-counts?ids=a,b,c` returns `{ "<id>": n }`, with 0 for unknown or empty Tracks and a 400 above the page size. Implemented with one reactive `GROUP BY subject_id` query on `Comments` filtered by the `tracks` subject type, in `comment/web` + `CommentService`. Alternative: add `commentCount` to `TrackDTO` via an event-fed read model in `track`; rejected as heavier (new table, backfill, events) for a UI-only need. Alternative: N `GET /comments` calls; rejected as N+1.
   Path note: the route must not collide with `/api/tracks/{id}`; to verify during implementation, and fall back to `/api/comment-counts?subject=tracks&ids=` if it does.
2. **OpenAPI**: document the endpoint and its 400; no existing schema changes.
3. **Frontend data flow**: `comments.ts` gains `counts(ids)`. `TrackList` loads counts for the tracks of the displayed page (re-run when the page's ids change) and again via `refreshOnLive` on `comment.changed`. The Account's own post/delete raises the same live event, so the count updates without extra wiring; `Comments` also accepts an optional `onchange` callback so the count updates immediately if the live connection lags.
4. **Toggle placement**: a `Comments (N)` disclosure button next to More/Less on the card's action row (`aria-expanded`, `aria-controls` the thread region), state kept per Track like `expanded`. The thread, rendered by the existing `<Comments>`, is mounted only when open, so a closed card makes no `GET /comments` request. Opening the toggle does not require the details to be expanded; the thread then renders below the row.
5. **Accessibility**: native `<button>`, visible focus ring, the count is part of the accessible name (`Comments (2)`). Opening does not steal focus; *Add a comment* remains the next tab stop after the list.

## Risks / Trade-offs

- A count request per page adds a round trip after the list; mitigated by rendering the toggle as `Comments` until the counts arrive.
- Count and thread can briefly disagree after a post; both refresh on the same live event.
- Several existing Playwright tests stub `**/api/tracks/*/comments`; they need an additional stub for the counts route.
