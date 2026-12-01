---
status: accepted
---

# Wikipedia is an enrichment source for Artists, Bands and Albums, through the MediaWiki API

Wikipedia (English) is asked after thesession.org, as ADR 0003 orders. It gives an Artist's kind, a Band's members, origin, active-since year, instruments, website and photo, a short bio extract for an Artist, and an Album's release date, cover and track titles; it gives no composer or ABC. It is read through the public MediaWiki Action API (search, then the lead infobox wikitext), not scraped as HTML. A page that is ambiguous, whose infobox is not a musical artist or an album, or whose title does not match the Artist or Album, counts as not known.

## Licensing and politeness

- Text facts (names, kinds, dates) are stored as data, not prose; Wikipedia text is CC BY-SA and none of it is copied, with one exception: an Artist's bio may be a short extract of its article (the opening sentences, at most 400 characters, cut at the end of a sentence, as plain text from the `extracts` property), stored with the link to the article (`bioUrl`) and the Provenance `wikipedia`, and shown credited ("From Wikipedia (CC BY-SA)" with the link), which is the attribution the licence asks for. Nothing else of Wikipedia prose is copied: no Album description, no longer extract. The Provenance `wikipedia` records where a value came from.
- An Artist's photo from the infobox (or the Commons image it names) follows the same rule as a cover: copied into `media` after the checks of an upload, never hotlinked, and shown only beside its Artist. Many such images are non-free; copying them is a risk the maintainer accepts for a non-commercial pet project, and dropping `wikipedia` from `tunelad.enrichment.sources` removes it.
- Covers are copied into `media` per ADR 0003 and shown only beside their Album. Most album covers on Wikipedia are non-free images used under fair use for identifying the Album; copying them is a risk the maintainer accepts for a non-commercial pet project. If it is ever reported, removing the cover source is a configuration change (drop `wikipedia` from `tunelad.enrichment.sources`).
- Requests carry a generic User-Agent naming the client, never the project owner or personal contact details, one request chain per lookup and no parallel fan-out, within the configured timeout. English Wikipedia only.

## Considered options

- **No bio from Wikipedia at all**: rejected, a short attributed extract is what the licence allows and what most Artists lack; a bio generated from the other details, with no Wikipedia text in it, is the fallback when there is no article.
- **REST summary endpoint**: rejected, it has no infobox fields (members, release date).
- **Wikidata**: rejected for now, more precise but needs a second lookup model; can be added behind the same Source.
- **Free-licensed covers only**: rejected, most covers would stay empty and the README promises covers.
- **Scraping HTML**: rejected, fragile and impolite against an available API.

## Consequences

- Infobox parsing is strict: when unsure the Source answers empty, so some Artists stay unfound.
- Wikipedia down or slow is skipped like any Source; nothing is retried automatically.
