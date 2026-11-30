## Context

`enrichment` already has the `EnrichmentSource` abstraction (`findAlbum`, `findArtist`, `findTunes`), a fixed order configured by `tunelad.enrichment.sources`, cover copying into `media`, and Provenance on stored values (ADR 0003, ADR 0004). `WikipediaSource` is the model: one request chain per lookup, strict parsing, empty when unsure, an error when the site is down. Three facts about irishtune.info shape this change (observed on https://www.irishtune.info/album/Drv+3/ and /tune/1701/):

- An album URL code (`Drv+3`) is opaque, so an Album must be found, not built.
- The album page has no thesession.org link for its Tunes, only irishtune.info tune ids; a catalogue Tune is a thesession.org Tune.
- `TuneFinding` carries a thesession.org id, and `FillTune` carries only author and ABC.

## Goals / Non-Goals

**Goals:**
- One `irishtune` Source behind the existing abstraction, with no change to other Sources or to the pipeline's rules.
- Safe by default: when a page, an Album or a Tune is not clearly the right one, answer empty.

**Non-Goals:**
- A general irishtune.info client or crawler, and any REST or UI change.

## Decisions

**1. HTML parsing with jsoup, in a pure parser class.** `IrishtuneAlbumPage` and `IrishtuneTunePage` take HTML and return findings, like `WikipediaInfobox`, so they are tested against recorded fixtures with no network. Alternatives: regex (fragile), the JSON-LD alone (gives only year and cover, not musicians or tunes). The JSON-LD is read first for year and cover, the tables for the rest. A missing expected table means "page not recognised": the Source answers empty and logs once.

**2. Album discovery through irishtune.info's album search, no index.** The spike showed the album sitemap lists URLs only (about 1,100, no titles), but `album-search.php?form=musician&value=<Artist>` answers one HTML table listing every album of that Artist with its page link, year, title and musicians. The Source searches by the Artist's name (the form caps the value at 15 characters, so a longer name is cut to 15 and the rows are filtered on the full normalised name) and picks the row whose normalised Artist and title equal the Album's; none or several rows means unknown. One extra request per lookup, nothing persisted, nothing crawled. Because the row already carries year and musicians, an Album page is fetched only for the cover and the track listing. Rejected: an index built from the sitemap (about 1,100 page fetches and a table for a lookup that costs one request), and guessing codes.

**3. Matching Tunes through thesession.org.** For each Tune listed for the place, the Source takes the irishtune.info "most established" title and rhythm, maps the rhythm abbreviation to a Dance type (a table in the parser, unknown abbreviation means skip), and asks thesession.org's tune search for the same normalised title and type. Exactly one match gives the thesession.org id for the existing `TuneFinding(sourceId, null, null)`, so the pipeline imports it like any found Tune. Several or none: skip that Tune only. This keeps `track`, `tune` and the pipeline unchanged for Tunes, at the cost of missing Tunes whose irishtune.info title differs from thesession.org's; those stay for Identification. Alternative rejected: storing irishtune.info ids on Tunes, a data model change for little gain.

**4. Usual key through `FillTune`.** `FillTune` gains an optional `key`, filled only when the Tune has none (same rule as author and ABC). `TuneFinding` gains an optional key. The tune page's mode and key ("E Dorian") is mapped to the key notation the `tune` module already uses; an unmapped value is unknown. Rhythm is never stored: the Dance type is fixed by the Tune (GLOSSARY: avoid "Rhythm"). The tune page is fetched only for a matched Tune that lacks a key.

**5. Year-only release date.** `AlbumFinding` holds a `LocalDate`; a found year becomes 1 January of it. Alternative: a new year-precision field, rejected as a data model and UI change for this slice; noted as a risk.

**6. Musicians become members.** The musicians of the Artist's most recent album in the search results (no album page fetched; the line-up of the latest album is the best current guess). Each row's musicians cell is `Name (instruments), ...`; names are taken without instruments, and a Band needs several. One musician answers no kind (an Album credit is not proof of a solo Artist), which keeps Wikipedia's solo-performer rule in charge.

**7. Politeness and configuration.** `WebClient` with the generic User-Agent already used for Wikipedia, base URL `tunelad.enrichment.irishtune-url` (so tests point at a stub server, as `wikipedia-url`), one request chain per lookup, the shared timeout, never `.mp3`, nothing under `/my/`. Covers come from the JSON-LD `image` URL and go through the existing `CoverFetcher` (copied, never hotlinked). All I/O is reactive; jsoup parsing is CPU-only on small pages and runs on the calling thread, the same as the Wikipedia infobox parsing.

**8. Module boundaries.** `enrichment` already allows `tune::command` and `media`; no `package-info.java` change except the Javadoc. `tune` changes only `FillTune` and its handler (same public package).

## Risks / Trade-offs

- [Page layout changes] → strict parsing, recorded fixtures, empty answer plus one log line instead of failures.
- [Wrong Album matched] → exact normalised Artist and title only; ambiguity counts as unknown.
- [Tune title mismatch with thesession.org] → skipped, never guessed.
- [Year shown as 1 January] → documented; if the UI shows a full date it reads as exact. Follow-up slice if it matters.
- [Search result format changes, or an Artist over 15 characters matches loosely] → strict row parsing and a full-name filter; empty when unsure.
- [Licensing: robots.txt content signals, Amazon cover] → ADR 0005; facts only, covers copied like Wikipedia's, removable by configuration (drop `irishtune` from `sources`).
- [Load on a small volunteer site] → sequential requests (search, then page), no retries.
