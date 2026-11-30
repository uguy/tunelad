## Context

`TrackList.svelte` renders each Performance's Tune link with `text-accent`. The `accent-ink` token already exists in `app.css` with 4.5:1 or better against the surface in both themes (`palette.test.ts` checks the token pair).

## Goals / Non-Goals

**Goals:** readable Tune links in both themes; a guard so component text cannot use `text-accent` again.
**Non-Goals:** new tokens; REST or backend changes (no OpenAPI change, no blocking-call concern).

## Decisions

- Swap `text-accent` for `text-accent-ink` on the link; keep `font-medium hover:underline`. The accent stays distinct from `text-ink` while reaching AA.
- Guard with a vitest test beside `palette.test.ts` that reads the `.svelte` files under `app/src` and fails on `text-accent` not followed by `-` (word boundary on the class name, so `text-accent-ink` passes). Alternative considered: a Playwright computed-colour check; rejected as slower and it covers one page only.

## Risks / Trade-offs

- The regex only sees literal class names, not dynamically built ones; acceptable, as the codebase uses literal Tailwind classes.
