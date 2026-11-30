---
status: accepted
---

# irishtune.info is an enrichment source for Albums, Bands and Tunes, read from its HTML pages

irishtune.info (an expert-verified index of Irish tune recordings) is asked after thesession.org and before Wikipedia, as ADR 0003 orders. It gives an Album's release year and cover, a Band's members (the album's musicians), the Tunes of each track in set order, and a Tune's mode and key; it gives no composer or ABC. It has no API, so its public pages are read as HTML, strictly: an Album is found through its own album search (`album-search.php?form=musician`, the sitemap lists URLs only), then its album page is read. A page whose layout is not recognised, an ambiguous or missing match, counts as not known.

A Tune on irishtune.info carries its own ids and no thesession.org link, so a Tune is matched to a catalogue Tune by title and Dance type through thesession.org, and skipped when there is not exactly one match.

## Licensing and politeness

- robots.txt allows generic agents on `/` with `Content-Signal: ai-train=no, search=yes, ai-input=yes`, and disallows `/my/`, `.mp3` and some named crawlers. Tune Lad is not an AI training use: it stores facts (a year, names, titles, a key) as data, copies no page text, and never fetches `.mp3` or anything under `/my/`. The Provenance `irishtune` records where a value came from.
- Covers are Amazon images shown on the album page. They are copied into `media` per ADR 0003 and shown only beside their Album, a risk the maintainer accepts for a non-commercial pet project. Dropping `irishtune` from `tunelad.enrichment.sources` removes the source.
- Requests carry the same generic User-Agent as the other sources, never personal contact details; one sequential request chain per lookup (a search, then at most an album page and a tune page), no parallel fan-out, no retries, within the configured timeout.

## Considered options

- **Index from the album sitemap**: rejected, it lists about 1,100 URLs without titles, so an index needs a crawl and a table for a lookup that costs one search request.
- **Store irishtune.info tune ids on Tunes**: rejected, a data model change for little gain over matching by title and Dance type.
- **Ask for the rhythm as a Dance type**: rejected, the Dance type is fixed by the Tune.

## Consequences

- HTML parsing is strict: when unsure the Source answers empty, and a layout change makes it silent, not failing.
- A Tune whose irishtune.info title differs from thesession.org's is skipped and left to Identification.
- A found year is stored as 1 January of that year; the Album shows no sign it is only a year.
