---
status: accepted
---

# Wikipedia is an enrichment source for Artists, Bands and Albums, through the MediaWiki API

Wikipedia (English) is asked after thesession.org, as ADR 0003 orders. It gives an Artist's kind, a Band's members, and an Album's release date and cover; it gives no composer or ABC. It is read through the public MediaWiki Action API (search, then the lead infobox wikitext), not scraped as HTML. A page that is ambiguous, whose infobox is not a musical artist or an album, or whose title does not match the Artist or Album, counts as not known.

## Licensing and politeness

- Text facts (names, kinds, dates) are stored as data, not prose; Wikipedia text is CC BY-SA and none of it is copied. The Provenance `wikipedia` records where a value came from.
- Covers are copied into `media` per ADR 0003 and shown only beside their Album. Most album covers on Wikipedia are non-free images used under fair use for identifying the Album; copying them is a risk the maintainer accepts for a non-commercial pet project. If it is ever reported, removing the cover source is a configuration change (drop `wikipedia` from `tunelad.enrichment.sources`).
- Requests carry a generic User-Agent naming the client, never the project owner or personal contact details, one request chain per lookup and no parallel fan-out, within the configured timeout. English Wikipedia only.

## Considered options

- **REST summary endpoint**: rejected, it has no infobox fields (members, release date).
- **Wikidata**: rejected for now, more precise but needs a second lookup model; can be added behind the same Source.
- **Free-licensed covers only**: rejected, most covers would stay empty and the README promises covers.
- **Scraping HTML**: rejected, fragile and impolite against an available API.

## Consequences

- Infobox parsing is strict: when unsure the Source answers empty, so some Artists stay unfound.
- Wikipedia down or slow is skipped like any Source; nothing is retried automatically.
