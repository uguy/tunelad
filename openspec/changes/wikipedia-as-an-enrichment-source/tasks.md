# Tasks

## 1. Branch

- [x] 1.1 Create `feat/wikipedia-enrichment-source` from an up-to-date `main`

## 2. ADR

- [x] 2.1 Write `docs/adr/0004-wikipedia-as-an-enrichment-source.md` (licensing and attribution of text facts and covers, whether covers are copied, User-Agent, rate limits, English only); status accepted
- [x] 2.2 Commit `docs(enrichment): record the wikipedia source policy`

## 3. enrichment: Artist and Band from Wikipedia

- [x] 3.1 Add `WikipediaSource` (id `wikipedia`, `tunelad.enrichment.wikipedia-url`, generic User-Agent) with page search, wikitext fetch and the `Infobox musical artist` parser; `findArtist` answers kind and members, `findAlbum` and `findTunes` still empty
- [x] 3.2 Default `tunelad.enrichment.sources` becomes `declared-bands,thesession,wikipedia`
- [x] 3.3 Tests with a stubbed server (fixtures): band with members, solo performer, disambiguation/unrelated page, no article, source down or slow skipped, earlier source wins, declared kind and members kept
- [x] 3.4 Commit `feat(enrichment): find artists and band members on wikipedia`

## 4. enrichment: Album from Wikipedia

- [ ] 4.1 Implement `findAlbum`: `Infobox album` release date and cover image URL (title and Artist must match); cover copied through the existing `CoverFetcher`, per ADR 0004
- [ ] 4.2 Tests: date and cover found, date only, unrelated page, earlier source or declared cover kept, cover not copied (too large, wrong type), end to end on a Track through `EnrichmentEndToEndTest`
- [ ] 4.3 Document `wikipedia` as a possible source id in the OpenAPI description of the Provenance fields
- [ ] 4.4 Commit `feat(enrichment): find album date and cover on wikipedia`

## 5. Docs

- [ ] 5.1 Update `GLOSSARY.md` if a term changed (Source order already names Wikipedia; check the wording)
- [ ] 5.2 Update `README.adoc` features if user-visible

## 6. Ship

- [ ] 6.1 Run `./mvnw clean verify` and fix failures
- [ ] 6.2 Archive the change on the branch, push, open the PR `feat(enrichment): add wikipedia as an enrichment source` with `Closes #870`
