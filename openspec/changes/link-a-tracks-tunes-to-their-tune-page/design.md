# Design

## Context

`Performance.tuneId` (absent when unresolved) and `SetTune.id` already reach the frontend. The Set page links with
`resolve('/tunes/[id]', { id })`; `TrackList.svelte` renders `tuneName ?? listedName` and `routes/sets/+page.svelte` renders `tune.name`, both as text.

## Goals / Non-Goals

**Goals:** consistent Tune links in all three places; unresolved Performances clearly distinct.
**Non-Goals:** API changes; links elsewhere.

## Decisions

- Use `resolve('/tunes/[id]', { id })` with the link styling already used on the Set page, for consistency and base-path safety.
- A Performance is resolved when `tuneId` is set; otherwise render the listed name as text plus `<span class="text-ink-muted">not in the catalogue</span>`. No new component: two small `{#if}` blocks.
- Theme tokens only (`text-ink-muted`), so `palette.test.ts` stays green.

## Risks / Trade-offs

- The Sets list is a flex row of tune names separated by " ·"; links must keep that layout and a visible focus ring.
- Pure frontend, no blocking or reactive concerns; no OpenAPI change.
