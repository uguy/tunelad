Issue: #870

# Proposal

## Why

The README promises the Artist, its members if it is a Band, and the Album with its cover and release date. Enrichment already stores them when a Source finds them (`findArtist`, `findAlbum`, `ClassifyArtist`, `FillAlbum`), but the only external Source today, thesession.org, knows neither Artist kinds, members, covers nor release dates, so after declared data nothing is ever found. Wikipedia is the next Source in the order fixed by ADR 0003 (Spotify is #872).

## What Changes

- New enrichment Source `wikipedia`, placed after `thesession` in the default `tunelad.enrichment.sources` (`declared-bands,thesession,wikipedia`).
- `findArtist`: finds the Artist's English Wikipedia article and reads its musical-artist infobox: a group or band gives the kind Band and its members (current and past), a solo performer gives the kind Musician. Members that are themselves a Band, or the Band itself, are skipped (existing `ClassifyArtist` rule).
- `findAlbum`: finds the Album's article by Artist and title and reads its album infobox: release date and cover image. A missing part stays empty.
- Found values are stored with `wikipedia` as their Provenance source; they outrank nothing before them and never replace a declared value or one found by `declared-bands` or `thesession`.
- No composer or ABC from Wikipedia: `findTunes` keeps its empty default.
- A page that is ambiguous, is not about a musician or an album, or does not match the Artist/title is treated as not known: the Source answers empty.
- The covers copy rules of ADR 0003 apply unchanged (copied into `media`, size and type limits, never hotlinked).
- New ADR 0004 settles Wikipedia's licensing, attribution, User-Agent and rate-limit policy (ADR 0003 requires it when the slice starts).
- The Artist and Album responses and OpenAPI description already carry the Provenance source ids; they document `wikipedia` as a possible id.

Modules: `enrichment`. REST API: description only (documented source id), no breaking change. UI: none.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `enrichment`: Wikipedia joins the fixed Source order, and finds Artist kind, Band members, Album release date and cover.

## Out of scope

- Composer or ABC for Tunes from Wikipedia.
- Spotify (#872) and any other Source.
- Languages other than English Wikipedia; fuzzy matching of titles beyond what the search API returns.
- Merging values across Sources, retries, a review queue.
- Any UI change.

## Impact

- Code: new `WikipediaSource` (and a small infobox parser) in `enrichment.internal`; `EnrichmentProperties` (Wikipedia URL, default order); config in `application.yaml`.
- Docs: ADR 0004, `GLOSSARY.md` (Source order text already names Wikipedia, check only), `README.adoc` already lists Wikipedia.
- External dependency: the public MediaWiki API, reached from a reactive `WebClient`, with a timeout; a Source that is down is skipped.

Proposed PR title: `feat(enrichment): add wikipedia as an enrichment source`
