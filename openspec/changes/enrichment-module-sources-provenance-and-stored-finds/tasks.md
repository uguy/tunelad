# Tasks

## 1. Branch and module skeleton

- [x] 1.1 Create branch `feat/enrichment-module` from an up-to-date `main`; verify `git branch --show-current`
- [x] 1.2 Add the `enrichment` package with `package-info.java` (allowed dependencies per design), the `EnrichmentSource` abstraction, the configured source order and the background listener on `NewTrackSaved`/`TrackUpdated`; verify `ModularApplicationTests` passes and a unit test shows a failing source is skipped and the first answer wins

## 2. Provenance in `track`

- [x] 2.0 Fix: store the Artist and Album a Track names as best effort (upload, tags, edit, hint): Artist when named, Album when titled even with no Artist, matched ignoring case and whitespace, none for a Session recording; nullable `artist_id`, unique index, data migration for existing Tracks, OpenAPI note; a storage failure never fails the upload; verify Testcontainers tests for each scenario of the new `track` requirement, written failing first
- [x] 2.1 Liquibase columns for Provenance (existing rows declared); `AlbumDTO`/`ArtistDTO` expose it; edits mark values declared; update OpenAPI; verify Testcontainers API tests for found vs declared
- [x] 2.2 Add `FillAlbum` and `ClassifyArtist` commands (create-if-absent matched ignoring case/whitespace, fill-only-empty, Band members as Musicians); verify tests: new Album from tags alone, no duplicate, declared value kept, Session recording gets no Album

## 3. thesession.org source and covers

- [x] 3.1 Check what thesession.org's recording data exposes for Album cover and release date; write the finding in `design.md` and adjust specs if it lacks one; verify by a recorded sample response in a test fixture
- [x] 3.2 Implement `ThesessionRecordingSource`; verify with a WireMock/stub test including unreachable and slow cases
- [x] 3.3 `media` cover store and `GET /api/albums/{id}/cover`; enrichment copies found covers; verify tests: bytes served, 404 without cover, no source URL stored

## 4. Tunes

- [x] 4.1 `tune::command.FillTune` (author and Reference transcription only when empty) and enrichment's Tune finding via thesession.org; verify tests: empty filled, declared kept, missing Tune stored

## 5. End to end and docs

- [ ] 5.1 Integration test: upload with tags, stub source, Album/Artist/Tune appear and live events fire; verify it passes
- [x] 5.2 Update `GLOSSARY.md` (Source, Provenance extended) and the README features line if user-visible; verify the diff
- [ ] 5.3 Run `./mvnw clean verify`; verify it passes
- [ ] 5.4 Open the PR titled `feat(enrichment): fill albums, artists and tunes from sources` with `Closes #867` in the body
