Issue: #874

## Why

On a Tune, Set or expanded Track, the Comment post form is always open under the list. It takes space even when the visitor only wants to read, and it pushes the page content down.

## What Changes

- The post form is hidden by default. An *Add a comment* button under the Comments list reveals it.
- Revealing the form moves focus to the text field. The form closes after a successful post or on *Cancel*, and focus returns to the *Add a comment* button.
- A failed post keeps the form open with the typed text and the error.
- The list stays visible throughout. An anonymous visitor still sees the *Log in to comment* hint instead of the button.
- No REST API change, no breaking change.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `comment`: the "Comments in the UI" requirement now hides the post form until asked.

## Impact

- UI only (module `comment`; no backend module touched, no OpenAPI change).
- `app/src/lib/Comments.svelte`, `app/src/lib/Comments.svelte.test.ts`, `app/e2e/comments.test.js`.
- Other e2e tests that post a Comment through the form (`track-ownership`, `track-performances`, `live-updates`, `recorded-by`) are checked and updated if they use it.
- `GLOSSARY.md`: no term changes.

## Out of scope

- Hiding the edit form of an existing Comment (it already opens on demand).
- Any change to the Comment rules (length, plain text, authorship) or to the REST API.
- Collapsing the Comments list itself.

## Pull request title

`feat(ui): hide the comment form until asked`
