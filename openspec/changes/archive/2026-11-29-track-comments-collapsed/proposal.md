Issue: #884

## Why

A Track card in the tracks list shows its whole Comment thread and the composer as soon as its details are open, which makes an expanded card 500px+ tall. Scanning or comparing Tracks means scrolling through other Accounts' conversations, and a collapsed card gives no hint that a Track has Comments at all. The Comment count is what most visitors need.

## What Changes

- Each Track card shows a `Comments (N)` toggle in its collapsed state, so the count is visible without opening anything.
- Inside the expanded details, the thread and the composer are closed by default and open with that toggle (disclosure button, `aria-expanded`, same visual language as More/Less).
- The Comment module gets a read endpoint returning the Comment count of several Tracks at once (`GET /api/tracks/comment-counts?ids=...`), so a page of Tracks needs one request, not one per card.
- The counts refresh on `comment.changed` live events (`refreshOnLive`) and after the Account's own post or deletion.
- The Tune and Set pages keep showing their thread open, unchanged.
- No breaking REST API change: a new read-only endpoint is added; `TrackDTO` is untouched.

## Capabilities

### New Capabilities

### Modified Capabilities
- `comment`: new requirement to count Comments for several Tracks in one request; the *Comments in the UI* requirement now has the Track card's thread and composer collapsed behind a `Comments (N)` toggle.

## Impact

- Backend, module `comment` (`comment::web`, `CommentService`, `Comments` repository): one read endpoint; OpenAPI description updated. No change to `track` (a Track cannot depend on `comment`, which already depends on `track`).
- UI: `app/src/routes/tracks/component/TrackList.svelte`, `app/src/lib/comments.ts` (counts call), `app/src/lib/Comments.svelte` (optional collapsed mode or toggle in the card).
- Tests: Java integration test for the endpoint, `comments.test.ts` / `Comments.svelte.test.ts`, Playwright `app/e2e/comments.test.js` and the track e2e mocks that stub `**/api/tracks/*/comments`.
- `GLOSSARY.md`: no term changes expected; verify.

## Out of scope

- Collapsing the Comments on the Tune and Set detail pages.
- Adding a comment count to `TrackDTO` or to the Tune/Set payloads.
- Persisting the open/closed state across visits.
- Changing who may post, edit or delete a Comment.

## Pull request

Title: `feat(ui): collapse the comments of a track card`
