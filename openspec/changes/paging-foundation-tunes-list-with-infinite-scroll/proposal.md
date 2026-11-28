Issue: #875

# Proposal

## Why

`GET /api/tunes` returns every Tune. With the thesession.org dump imported by an Administrator the catalogue holds tens
of thousands of Tunes, so the Tunes page downloads and renders all of them. No list in the app is paginated yet; this
slice introduces the paging pattern on Tunes so the other lists (roadmap slices blocked by this one) can reuse it.

## What Changes

- `GET /api/tunes` takes `limit` (default 50) and `after` (opaque cursor) and answers a page `{ items, nextCursor }`
  instead of a bare array; `nextCursor` is null on the last page. Keyset paging on `(lower(name), id)`, still filtered
  by `danceType` and `q`. **BREAKING**: the response is no longer a JSON array.
- OpenAPI description updated: the two parameters, the page schema, the 400 for a bad `limit` or `after`.
- A shared SvelteKit infinite-scroll component: an `IntersectionObserver` sentinel loads the next page near the end of
  the list, and a visible *Load more* button is the keyboard, screen-reader and fallback path.
- The Tunes page uses it. `refreshOnLive` refetches the pages already loaded (not just the first) and keeps the scroll
  position. Changing the search or the Dance type starts again from the first page.
- The other callers of the list (the Set builder's tune search, the track upload page) read the first page of the
  new shape.

## Capabilities

### New Capabilities

### Modified Capabilities
- `tune`: *Browse Tunes* returns pages with a cursor; *Tunes pages* gains infinite scroll with a *Load more* fallback
  and live refresh that keeps what is loaded.

## Impact

- Modules: `tune` (REST + query). No other backend module: nothing outside `tune` calls the list.
- REST API: breaking change to `GET /api/tunes`; OpenAPI updated.
- UI: `app/src/routes/tunes`, `app/src/routes/sets/SetBuilder.svelte`, `app/src/routes/tracks/upload`, a new shared
  component and paging helper in `app/src/lib`, `refreshOnLive` callers' tests, Playwright mocks of `/api/tunes?*`.
- Database: an index on `lower(name), id` of `tune_tunes` (Liquibase) so keyset reads stay cheap.
- GLOSSARY.md: no term changes (paging is not a domain concept).
- Suggested PR title: `feat(tune): paginate the tunes list with infinite scroll`

## Out of scope

- Paging any other list (Tracks, Sets, ...): later slices reuse the pattern.
- Ranked text search and the offset paging behind it: `q` stays a case-insensitive name/alias match, ordered by name,
  so keyset paging still applies. When ranked search lands, `q` pages by offset behind the same opaque cursor.
- A total count, jump-to-page, or virtualised (windowed) rendering.
- Changing the Tune fields returned.
