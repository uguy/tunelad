## Context

`TrackList.svelte` renders the *Tunes* list as an `<ol>` of `<li>` holding inline spans: position, Tune link (or listed
name with "(not in the catalogue)"), Dance type, `· starts at {formatOffset}` glued to `{#if key}· key …`, then
`IdentificationBadge`, then notes in a `<p class="ml-5">`. The player exposes `playFrom(queue, index, fraction?)`, which
the card already calls through `play(index, fraction)` for the waveform; there is no seconds-based entry point.

## Goals / Non-Goals

**Goals:** scannable columns, a start offset that plays from there, no wrapping badge, notes aligned with the name, fine on
mobile and in both themes.
**Non-Goals:** backend, other pages, changing what is shown (same data, same labels).

## Decisions

- **Layout is tested end to end**: component tests run without the app's CSS, so alignment and reflow are asserted in
  Playwright (`track-performances.test.js`), and text and behaviour in `TrackList.svelte.test.ts`.
- **Grid per row, subgrid for alignment**: the `<ol>` stays (order matters). Each `<li>` is a CSS grid with columns
  `position | name (+ dance type) | start | key | badge`; the list defines the columns once and rows use `subgrid` so
  columns align across rows. Below the `sm` breakpoint the row is two lines: position and name, then start, key and badge
  under the name (`col-start-2`). Notes take their own row, `col-start-2`, so they follow the name whatever the number's width.
- **Start offset button**: `<button type="button">` with visible text `m:ss` and a visually hidden "starts at " prefix, so the
  text still reads "starts at 1:35.5" for `track-performances.test.js` and screen readers; `aria-label` is
  "play {tune} from {offset}". It calls `player.playFromOffset`. Plain text whenever the Track cannot be played yet (a
  Catalogue Track, or a converted format whose audio is not ready), using the list's existing `playable` check.
- **Playing at seconds**: list items carry no duration, so `PlayerState.playFromOffset(queue, index, seconds)` is added: it
  loads the Track with `start` (the audio URL then ends in `#t=<seconds>`, as links already do) or seeks and plays when it is
  loaded.
- **Badge**: `IdentificationBadge` keeps `whitespace-nowrap` and sits in its own cell with `justify-self-start`, so it can't
  wrap under the text; its labels and `data-identification` are unchanged.
- **Key**: a muted `key G` cell, rendered only when set; the stray separators (`·`) go, columns replace them.
- **Theme and a11y**: theme tokens only (`text-ink-muted`, `text-accent`, `bg-canvas`…), visible focus ring on the button,
  touch target at least 24px high (WCAG 2.5.8) through `min-h-6`; a negative margin cancels the button's padding so its icon
  lines up with the Tune name.

## Risks / Trade-offs

- `subgrid` is supported by current browsers; if the Playwright browser lacks it, fall back to a fixed `grid-template-columns`
  on the list. The columns then are `auto` per row rather than aligned: acceptable degradation.
- Long Tune names wrap inside the name cell only; the other cells never shrink.
