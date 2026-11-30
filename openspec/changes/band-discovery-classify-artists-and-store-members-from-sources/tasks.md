# Tasks

## 1. Branch

- [x] 1.1 Work on `feat/band-discovery`, branched from an up-to-date `main` (already created)

## 2. track: declared Bands lookup

- [x] 2.1 Add `TrackService.findDeclaredBands(String name)` and its internal implementation (name normalisation: case, whitespace, punctuation, leading "The"; only Bands whose kind an Account declared), with a Testcontainers test for each `track` spec scenario
- [x] 2.2 Document `declared-bands` as a possible `kindSource` in `ArtistDTO` and the OpenAPI description
- [x] 2.3 Commit `feat(track): look up declared bands by normalised name`

## 3. enrichment: declared-bands source

- [x] 3.1 Add `DeclaredBandsSource` (id `declared-bands`) answering `findArtist` from `findDeclaredBands`; default `tunelad.enrichment.sources` becomes `declared-bands,thesession`
- [x] 3.2 Skip the Artist lookup in `EnrichmentPipeline` when the Artist is a Band with members
- [x] 3.3 Tests: order (declared before external), same Band other spelling, declared Band without members, declared kind/members kept, complete Artist not asked, Band-in-Band skipped, source down skipped
- [x] 3.4 Commit `feat(enrichment): discover bands from declared bands first`

## 4. Docs

- [x] 4.1 Update `GLOSSARY.md` (Source: declared Bands among the first sources; Provenance) if a term changed
- [x] 4.2 Update `README.adoc` features if user-visible

## 5. Ship

- [ ] 5.1 Run `./mvnw clean verify` and fix failures
- [ ] 5.2 Archive the change on the branch, push, open the PR `feat(enrichment): discover bands and their members from sources` with `Closes #868`
