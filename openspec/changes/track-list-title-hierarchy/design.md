## Context

`TrackList.svelte` renders the title block as `<p>` Owner (`text-sm text-ink-muted`) above an `<h2>` (`font-medium`,
body size). The list is fed by search (`GET /api/tracks` through `TrackService.findAll`), whose items carry no
`performances`; the Performances come from `GET /api/tracks/{id}`, which the list already fetches into `details` when
"More" opens. Catalogue Tracks and Tracks stored before Sets existed have none.

## Goals / Non-Goals

**Goals:** a clear hierarchy (title, then meta, then Tune preview) in both themes; the Tunes visible without "More".
**Non-Goals:** backend or OpenAPI change, other lists, the actions row, waveform and comments.

## Decisions

- **Title**: `text-lg font-semibold` (theme tokens only), still `line-clamp-2` and `break-words`; the loaded Track keeps
  `text-accent-ink`. `data-testid="track-title"` stays.
- **Meta line** under the title, `text-sm text-ink-muted`, the Owner keeping `data-testid="track-owner"`. Parts joined
  with a separator and omitted when empty. Artist and Album stay in "More" as well, so nothing there changes.
- **Tune preview**: one `truncate` line, names joined by ", " (Tune name, else the listed name), `data-testid="track-tunes"`.
  Tune count is `performances.length`, "1 tune" / "N tunes". The full title attribute carries the whole list for hover.
- **Where the Performances come from**: reuse `details` and `loadDetail`, triggered when the card nears the viewport
  (extend the existing `waveformWhenVisible` observer pattern, one fetch per Track, skipped when already loaded).
  Chosen over adding Tune names to the search index because the issue is a UI slice and the search module would need a
  new field, event payload and spec. Cost: up to one extra request per visible card; accepted, and revisit if the page
  size grows. The existing `track.indexed` live refresh already reloads opened details; it now covers every fetched one.
- **No layout jump surprise**: the meta and preview lines are absent until known, so a card grows by at most one line.
- **Accessibility**: the preview is plain text inside the card, not a link; the full list stays in "More" with links.
  Muted text keeps the contrast of `text-ink-muted`.

## Risks / Trade-offs

- More requests on first paint of a page: mitigated by fetching only near the viewport.
- Existing tests that mock `GET /api/tracks/{id}` only after clicking "More" must now tolerate an earlier fetch.
- No REST change, so no OpenAPI update; the fetches are already non-blocking client calls.
