## 1. Branch and spike

- [x] 1.1 Create the branch `feat/irishtune-enrichment-source` from an up-to-date `main` (already created for this change: verify with `git branch --show-current`)
- [x] 1.2 Spike (done: the sitemap has no titles, the album search by musician does, see design.md decision 2): save two album pages, one tune page and one search result page as fixtures under `server/src/test/resources/irishtune/`. Verify: the fixtures exist
- [x] 1.3 Write ADR 0005 (`docs/adr/0005-irishtune-info-as-an-enrichment-source.md`): scraped HTML as there is no API, robots.txt and its content signals, facts only, generic User-Agent, sequential requests, no `.mp3`, covers copied, removal by configuration, the album search as discovery. Verify: it links ADR 0003 and states the contradiction-free order
- [x] 1.4 Commit: `docs(enrichment): record irishtune.info as an enrichment source`

## 2. Parsing

- [x] 2.1 Add jsoup to `server/pom.xml` and parse an album page into year, cover URL, musicians and per-track Tunes (title, rhythm, irishtune.info tune id) in `IrishtuneAlbumPage`; verify with unit tests on the fixtures, including an unrecognised page answering empty
- [x] 2.2 Parse a tune page into mode and key in `IrishtuneTunePage` and map rhythm abbreviations to Dance types; verify with unit tests (known, unknown abbreviation, missing key)
- [x] 2.3 Commit: `feat(enrichment): parse irishtune.info album and tune pages`

## 3. Album discovery

- [x] 3.1 Parse an album search result page into rows (page code, year, Artist, title, musicians) in `IrishtuneSearchPage` and pick the row for an Artist and title, matching on the normalised names shared with `declared-bands` (none or several means unknown); verify with unit tests on the fixture: exact match, leading "The", accents, ambiguous, absent, Artist longer than 15 characters
- [x] 3.2 Commit: `feat(enrichment): find irishtune.info albums by search`

## 4. The Source

- [x] 4.1 Implement `IrishtuneSource` (`id` `irishtune`, `tunelad.enrichment.irishtune-url`): `findAlbum` (year as 1 January, cover URL), `findArtist` (members from musicians, Band only when several), reusing the cover and Provenance rules; verify with a stub-server test as for Wikipedia: found, unknown, ambiguous, down, slow, unrecognised layout
- [x] 4.2 Implement `findTunes`: match each Tune to thesession.org by title and Dance type, one match only, others skipped; verify with tests: set in order, no match, several matches, one skipped among others
- [x] 4.3 Add the optional usual key to `FillTune`, its handler and `TuneFinding`, filled only when empty, fetched from the tune page only for a matched Tune lacking a key; verify with `tune` and `enrichment` tests (key set, existing key kept, unmapped key ignored)
- [x] 4.4 Add `irishtune` to the default `sources` in `EnrichmentProperties` and `application.yaml` (after `thesession`, before `wikipedia`); verify with pipeline tests for the order (irishtune.info before Wikipedia, after thesession.org, never over a declared value) and for a Session recording not being asked
- [x] 4.5 Update the `enrichment` module Javadoc if needed and run `ModularApplicationTests`; verify it passes
- [x] 4.6 Commit: `feat(enrichment): add irishtune.info as an enrichment source`

## 5. Docs, verify and PR

- [x] 5.1 Update GLOSSARY.md: **Source** lists irishtune.info after thesession.org and before Wikipedia; **Album** and **Provenance** unchanged unless wording needs it (keep "Dance type", never "Rhythm"). Verify with a grep for the Source list
- [x] 5.2 Update README.adoc features and any docs naming the Sources, if user-visible; verify with a grep for "Wikipedia" in README.adoc and docs
- [x] 5.3 Run `./mvnw clean verify` and fix failures; verify it is green
- [x] 5.4 Archive the change on the branch (`/openspec-archive-change`), push, and open the PR titled `feat(enrichment): add irishtune.info as an enrichment source` with `Closes #936` in the body; move the card to In review
