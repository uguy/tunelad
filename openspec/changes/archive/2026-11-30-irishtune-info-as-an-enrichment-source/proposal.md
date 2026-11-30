Issue: #936

## Why

Wikipedia and thesession.org leave many Albums without a release date, a cover, Band members or the Tunes of a Track. irishtune.info holds exactly that, human-verified: each album page lists the musicians, the year, the cover and, per track, the identified Tunes in set order. It has no API, but its album pages are stable server-rendered HTML that robots.txt allows generic agents to read.

## What Changes

- New Source `irishtune`, asked after `thesession` and before `wikipedia` (ADR 0003): `sources` becomes `declared-bands,thesession,irishtune,wikipedia`.
- It finds an Album's release year and cover, a Band's members (the album page's musicians) and the Tunes of a Track's place on the Album, in order.
- It finds an Album's page from the Artist and title through irishtune.info's own album search (the sitemap has no titles, so no index is built).
- A found Tune is matched to a catalogue Tune by title and Dance type, since irishtune.info links no thesession.org id; no safe match means that Tune is skipped.
- A Tune that lacks a usual key gets it from the Tune's irishtune.info page (mode and key); the Dance type is never touched.
- ADR 0005 records licensing and politeness; GLOSSARY.md names irishtune.info among the Sources.
- No REST or UI change; no breaking change.

## Capabilities

### New Capabilities

### Modified Capabilities
- `enrichment`: a new Source for Albums, Bands and Tunes, and the fixed order of Sources includes it.

## Impact

- Modules: `enrichment` (new Source, HTML parsing; may depend on `tune::command` as today), `tune` (`FillTune` gains an optional usual key), `media` (covers copied as today).
- New dependency: jsoup in `server`. New configuration: `tunelad.enrichment.irishtune-url`, the sources list.
- Outbound requests to www.irishtune.info only, polite and sequential (see ADR 0005).
- REST API and UI: untouched, so no OpenAPI change.
- PR title: `feat(enrichment): add irishtune.info as an enrichment source`.

## Out of scope

- Any REST or UI change, and any retry of a failed lookup (still manual).
- Composer and ABC (thesession.org stays their only Source), aliases, the Tune's Dance type, and `.mp3` previews.
- Spotify and other sources, and a bulk crawl or local index of irishtune.info.
- Signed-in irishtune.info pages (`/my/`), which robots.txt disallows.
