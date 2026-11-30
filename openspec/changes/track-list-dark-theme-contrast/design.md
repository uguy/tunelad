## Context

Themes are CSS variables in `app.css` (`:root` and `:root[data-theme='dark']`), exposed to Tailwind through
`@theme inline`; `palette.test.ts` parses both blocks and checks pairs. Today: `--wave` is `#6b6b78` (dark) and
`#8d8d97` (light), the Waveform reflection is `opacity="0.35"`, tag chips are `bg-canvas` (`#121215` on `#1d1d22`,
`#f2f2f2` on `#ffffff`), and `Comments.svelte` draws each comment as `border border-line` on `bg-surface`, with the
textarea on `bg-surface` too.

## Goals / Non-Goals

**Goals:** a visible waveform, visible chips and a clear nesting level in both themes, measured by the palette test.
**Non-Goals:** layout changes, other pages' design, a new palette.

## Decisions

- **Waveform**: lighten `--wave` in the dark theme and darken it in the light theme so it reaches at least 4.5:1
  against `--surface` (the test now asks 4.5 instead of 3). Reflection opacity goes from 0.35 to about 0.5 so it stays
  readable. Exact hexes are chosen during implementation and verified by the test.
- **Chips**: new token `--chip` (Tailwind `bg-chip`), a step away from `--surface` in each theme (lighter in dark,
  darker grey in light), with `text-ink-muted` still at 4.5:1 on it; hover stays `bg-accent-soft`. Preferred over
  reusing `canvas`, which is the page background and cannot move without changing every page.
- **Nested blocks**: new token `--nested`, a tint distinct from both `surface` and `chip`, used as the fill of each
  comment and the comment textarea; the hairline border of a comment is dropped (the textarea keeps a border for its
  focus and field affordance). `ink` and `ink-muted` on `--nested` are added to the palette test.
- **Tokens only**: no raw colours or `dark:` pairs, per `app/README.md`.
- **Screenshots**: before/after screenshots of the Track list in both themes at 1280px go in the PR body.

## Risks / Trade-offs

- A louder waveform shifts the card's visual weight; bounded to one token step per theme.
- `Waveform` and `Comments` are shared with other pages, which inherit the change; accepted since the defect is in
  the shared tokens, and e2e tests that look at colours do not exist for them.
- No REST change, so no OpenAPI update; nothing blocking is added.
