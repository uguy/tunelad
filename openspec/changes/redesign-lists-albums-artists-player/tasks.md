# Tasks

Order: the backend groups 2, 3, 4 and 13 do not depend on the frontend and can be done first, in this order; groups 11.3 and 14 need the backend of group 13.

> **Handoff (2026-12-03):** work paused at 8.3b (player waveform `role=slider`); groups 1-8 (except 8.3b) and the backend
> groups 2, 3, 4 and 13 are done. `main` was merged into the branch: the backend suite passes (`./mvnw -o verify -pl server
> -DskipFrontend`), and so do the frontend lint, check, vitest and Playwright runs. The branch is pushed and PR #960 is open
> as a draft. Resume at 8.3b, then groups 9-12 and 14, then 15. Tests follow `AGENTS.md`: `*Test` Mockito units by default,
> `*IT` on the shared context, e2e tests import `test` and `expect` from `./fixtures.js` (unhandled `/api/` calls answer 404).

## 1. Branch

- [x] 1.1 Create `feat/redesign-lists-albums-artists` from an up-to-date `main`; verify with `git status` that the branch is clean and `main` is untouched.

## 2. Artist details (backend)

- [x] 2.1 Add the Liquibase changeset in `track.sql`: `origin`, `active_since`, `bio`, `website`, `detail_sources` on `track_artists`, `description` and its source on `track_albums`, `member_from`/`member_until` on `track_band_members`, and `track_artist_instruments` with the unique `(artist_id, lower(name))` index; verify the application starts on a fresh PostgreSQL container and the changeset rolls back.
- [x] 2.2 Add `PUT /api/artists/{id}/profile` (validation of year and http/https URL, absent field clears, instruments unique ignoring case), `ArtistChanged` event published after profile, kind and members changes, and the `artist.changed` live mapping; verify with Testcontainers tests for each scenario of "An Artist has details" (200, 404, 400, 401, clear a field) and that `artist.changed` reaches a live client.
- [x] 2.3 Record provenance: an Account's write marks the field `declared`, `detailSources` is exposed on Artist and Album, and found values fill only empty or lower-priority ones (extend the existing enrichment commands' rule to the new fields); verify with the three scenarios of "Details record where they come from".
- [x] 2.4 Accept years in `PUT /api/artists/{id}/members` (objects next to plain names, `until` not before `from`) and return them on members and `bands`; verify with the three scenarios of "A Band's members have years" and that the existing member tests still pass.
- [x] 2.5 Add `PUT`/`DELETE /api/artists/{id}/photo` and `GET /api/artists/{id}/photo` through `CoverStore` under the key `artist/<id>` (type from magic bytes, 2 MB cap cut off while reading, `nosniff`, `photoUrl` and source on the Artist, stored image deleted with the photo); verify with the scenarios of "An Artist has a photo" and "Serve an Artist's photo" (200, 404, 400 for a text file declared as an image, 413, 401).
- [x] 2.6 Extend `ArtistDTO` and `GET /api/artists/{id}` with the details and `trackCount`, `albumCount`, `tuneCount`; update the OpenAPI annotations and verify with the "Counts" scenario test and a check that the generated OpenAPI lists the new fields.
- [x] 2.7 Commit `feat(track): add details, years and a photo to artists`.

## 3. Browse artists (backend)

- [x] 3.1 Add `GET /api/artists` with `q`, `kind`, `instrument`, `needsInfo`, `sort` and keyset paging (`ArtistPage`, `ArtistCursor`, `completeness` computed in SQL); verify with tests for filter by kind (including `none`), instrument, needs info, each sort and a paging walk that neither repeats nor skips an Artist.
- [x] 3.2 Add `GET /api/artists/{id}/albums`, `GET /api/artists/{id}/tracks` (paged, with Performances) and `topTunes` on the Artist; verify with the "Albums of an Artist" and "Top Tunes" scenario tests and 404 for an unknown Artist.
- [x] 3.3 Document the endpoints in the OpenAPI description and verify the generated description validates; commit `feat(track): list artists with their albums and tunes`.

## 4. Edit and arrange albums (backend)

- [x] 4.1 Add `PUT /api/albums/{id}` (title, Artist, release date; 400 for blank, 409 for a taken Artist+title, 404, 401); verify with the scenarios of "Edit an Album".
- [x] 4.2 Add `POST /api/albums/{id}/tracks` and `PUT /api/albums/{id}/tracks` in one transaction (rights check for Tracks joining or leaving, contiguous positions, vacated Album compacted, Catalogue Tracks deleted when removed, 400 for duplicate or unknown ids, `AlbumChanged` once per affected Album after commit); verify with the scenarios of "Add Tracks to an Album" and "Arrange the Tracks of an Album", including 403 leaving nothing moved.
- [x] 4.3 Add the Album `description` to `PUT /api/albums/{id}`, and `PUT`/`DELETE /api/albums/{id}/cover` (same validation and cap as the Artist photo, `coverSource` declared, `coverUrl` set or cleared, image removed from `CoverStore` on delete); verify with the scenarios of "An Album has a cover" and "Description".
- [x] 4.4 Add `PATCH /api/tracks` to set the Artist of several Tracks in one transaction with the rights rule of 4.2; verify with the scenarios of "Set the Artist of several Tracks".
- [x] 4.5 Add `DELETE /api/albums/{id}` (Tracks with audio stay without Album, Catalogue Tracks deleted); verify with its scenario test.
- [x] 4.6 Add list-level `trackCount` and `playableTrackCount` to `AlbumDTO` for the cover grid; update the OpenAPI annotations; run `ModularApplicationTests`; commit `feat(track): edit albums and arrange their tracks`.
- [x] 4.7 Expose `createdAt` and `durationSeconds` on `TrackDTO` and `durationSeconds` on `AlbumDTO` (duration taken from the audio when the waveform is built and filled for existing Tracks by the existing backfill; no new blocking call); update the OpenAPI description and verify with the scenarios of "Tracks carry their date added and duration".

## 5. Row list, views and selection (frontend)

- [x] 5.1 Add `Dialog.svelte` and `Drawer.svelte` (native `<dialog>`, theme tokens, focus return) in `app/src/lib/ui`; use the Svelte MCP `svelte-autofixer`; verify with vitest tests for open, Escape, backdrop and focus return.
- [x] 5.2 Add `viewMode.svelte.ts` (List/Compact, `localStorage`, phone forced to List) and `selection.svelte.ts` (ids, shift range, clear on query change and Escape); verify with vitest unit tests for each scenario of "List and Compact views" persistence and "Select Tracks in a list".
- [x] 5.3 Split `TrackList.svelte` into `TrackRow.svelte` and the list shell, with the List and Compact layouts, header, artwork, checkbox, Favourite/Playlist/menu, loaded-row highlight and no waveform; keep queue, audio-state and live behaviours; verify with the ported `TrackList*.test.ts` and a Playwright test for row, Compact *Tunes* column and the remembered choice.
- [x] 5.4 Add the row expander (Owner, tags as filters, description, *Tunes* grid with play-from-offset, sheet music and comments toggles, Identify again); verify with Playwright tests for the scenarios of "A row expands to its details" and "A Performance's start offset plays from there", including narrow screen and no layout jump.
- [x] 5.4b Show the Dance types and first Tune names on the second line of List rows (truncated, also on phones), name every icon-only row control by action and target, and use 44 px targets (36 px in Compact rows); verify with the scenarios of "Tunes on the second line", "Named icon button" and the phone scenario of "List and Compact views".
- [x] 5.5 Add the selection action bar (count, clear, Escape) to the Tracks page and the playlist and review views; verify with a Playwright test for select, range, clear and the anonymous visitor.
- [x] 5.6 Run `bun run format`, lint and `check`; commit `feat(ui): list tracks as rows with list and compact views`.

## 6. Edit a track in a drawer (frontend)

- [x] 6.1 Add `TrackEditDrawer.svelte` (title, Artist, Album with suggestions of the Artist's Albums, description behind a link, per Performance start offset and a "Details" section opened when filled, ABC with live preview when open) replacing the inline form; verify with Playwright tests for "Calm form", "Details open when filled", "Album suggestion", save, cancel and a 403.
- [x] 6.2 Keep `PerformanceFields` behaviour (validation of offsets) in the drawer and port `Performances.test.ts` usage; run format, lint and check; commit `feat(ui): edit a track in a drawer`.

## 7. Add a selection to an album or a playlist (frontend)

- [x] 7.1 Add the Album picker on the action bar (search, "Create" with the selection's common Artist, asks when they differ) calling `POST /api/albums/{id}/tracks` and confirming the count, with the 403 message naming the Track; verify with Playwright tests for the three scenarios of "Add a selection to an Album".
- [x] 7.2 Add the playlist action for a selection (skips Tracks already in it, reports added and already there, create from the bar); verify with the two scenarios of "Add a selection of Tracks to a playlist".
- [x] 7.3 Add "Set artist" to the action bar (Artist name with suggestions, `PATCH /api/tracks`, count confirmation, 403 message as in 7.1); verify with the scenario of "Set the Artist of a selection"; run format, lint and check; commit `feat(ui): add a selection of tracks to an album or a playlist and set its artist`.

## 8. Player waveform and Track page (frontend)

- [x] 8.1 Add the `compact` variant and `markers` to `Waveform.svelte` and use it in `PlayerBar.svelte` in place of the progress line (thin line while not `READY`, phone layout, keyboard seek, accessible name and value), loading the waveform of the loaded Track only; verify with vitest tests for the scenarios of "The player bar shows the waveform" and an update of `PlayerBar.svelte.test.ts`.
- [x] 8.2 Make the player bar's title, artwork and Artist links; verify with the two scenarios of "Open the Track from the player bar" in Playwright, playback continuing across the navigation.
- [x] 8.3 Add the Track page `/tracks/[id]` (header, play/Favourite/Playlist, large waveform with markers and seek, *Tunes* list, Transcriptions toggle, comments, "Up next" queue, "Track not found"); verify with Playwright tests for the scenarios of "A Track has its own page" and update the seek scenarios of `media`.
- [x] 8.3b Make the player waveform a `role=slider` (value text, arrows, PageUp and PageDown between Tunes, focus ring, loading placeholder), name the offset controls, add "Open set" (disabled with its reason) and "Sets with this tune" to the Track page, and use h2 under the page h1; verify with the scenarios of "Jump between Tunes", "Spoken value", "The Track page leads to its Set" and "Play from an offset".
- [x] 8.4 Run format, lint and check; commit `feat(ui): show the waveform in the player and add a track page`.

## 9. Albums grid, page and editing (frontend)

- [x] 9.1 Rebuild the Albums page as a cover grid with the title/Artist filter, All/Complete/Missing audio chips, badges, hover play, paging and `album.changed`; verify with Playwright tests for the filter and play scenarios of "Albums are shown as a cover grid".
- [x] 9.2 Rebuild the Album page (cover, description, header, Tracks as rows with Tunes, dashed Catalogue rows with "Attach audio", "Edit album" and "Add tracks" for authenticated Accounts); verify with the two scenarios of "The Album page".
- [x] 9.3 Add the Album edit dialog (Name & details with description and "Change cover"/"Remove cover" sending the image as the body, Tracks tab with drag handle plus move up/down buttons announced to assistive technology, remove, the selection and a search to add, apply on Save, delete with confirmation); verify with Playwright tests for reorder, keyboard move, add from selection, change cover, cancel and delete.
- [x] 9.3b Add the confirmation to "Delete album" and verify its scenario.
- [x] 9.4 Add `AlbumService` calls (`update`, `setCover`, `removeCover`, `addTracks`, `setTracks`, `delete`) with vitest tests and update `AlbumError` messages; run format, lint and check; commit `feat(ui): browse albums as covers and edit them`.

## 10. Artists pages (frontend)

- [x] 10.0b Add `PUT /api/artists/{id}/name` (trimmed, not blank, at most 200 characters, 409 for another Artist's name ignoring case and surrounding whitespace, `ArtistChanged` with origin `ACCOUNT`) and keep the search copies of the name in step (`SearchProjection` follows `ArtistChanged` on `search_tracks` and `search_albums`, which gains `artist_id`); update the OpenAPI annotations; verify with Mockito tests of `ArtistService.rename` and `SearchProjection`, and with Testcontainers tests for the scenarios of "Rename an Artist".
- [x] 10.0c Add `PUT /api/artists/{id}/bands` with `{bands: [{name, from, until}]}`, the Musician's side of `/members` (replaces every membership, an empty list leaves none; names matched ignoring case, created on first use and made declared Bands; an unclassified Artist becomes a Musician; 409 for a Band target or a Musician named, 400 for its own name or bad years; declared memberships; `ArtistChanged` with origin `ACCOUNT` for the Artist and each Band joined, left or whose years changed, once); update the OpenAPI annotations and the security rule; verify with Mockito tests of `ArtistService.replaceBands` and a Testcontainers test for the scenarios of "Set a Musician's Bands".
- [x] 10.1 Add `ArtistService` and the Artists page (chips, name and instrument filters, sort, rows with profile bar and "Complete details →", paging, `artist.changed`) and the navigation entry; verify with Playwright tests for the "Browse Artists in the UI" scenarios.
- [x] 10.2 Add the Artist page (photo or initials, hero, play/shuffle, Albums, Tracks (most recent first), most played Tunes, *About* with "+ Add…", "Member of" or "Members") and link every Artist name in the UI to it (rows, Track page, Album page, player bar); verify with the scenarios of "The Artist page".
- [x] 10.3 Add the Artist edit dialog (photo change and remove, name, kind, origin, active since, instruments, bio, website, bands or members with optional from and until years) with field-level errors for 409 and 400; verify with the three scenarios of "Edit an Artist's details in a dialog" (save, photo and years, kind refused); run format, lint and check; commit `feat(ui): browse artists and complete their details`.
- [x] 10.3b Show the Artist's empty Albums state, the generated-bio mark below the bio and h2 headings; call the action "Edit details" everywhere.

## 11. Import with artist and album (frontend)

- [x] 11.1 Add `artist` and `album` to the batch, folder group and item in `importQueue.svelte.ts` with a pure `resolve` (item, group, batch, folder hint) and the folder-name suggestion; verify with vitest tests for inheritance, override, hint, "Locked once uploading" and "Nothing filled in" (no field required, files sent without `artist` and `album`).
- [x] 11.2 Update `DirectoryImport.svelte` to the queue-with-columns layout (batch fields, group rows, per-file overrides shown as dashed inherited values, locked while uploading, no required field so Import is enabled with all of them empty); verify with Playwright tests for the scenarios of "Import a directory from the UI" that changed or were added.
- [x] 11.3 Send `matchCatalogue` true with every file of a directory import and show "Added to the Album's track N" on the item; (needs the backend of task 13.9) verify with the scenarios of "A directory import takes the place of Catalogue Tracks"; run format, lint and check; commit `feat(ui): set the artist and album when importing a directory`.

## 12. Tunes and Sets as rows (frontend)

- [x] 12.1 Extract the abcjs synth from `AbcViewer.svelte` into `abcPlayer.svelte.ts` (one instance, pauses the audio player and is stopped by it); verify with the existing `AbcViewer` tests and new unit tests for "One sound at a time".
- [ ] 12.2 Rebuild the Tunes and Sets lists on the shared row and view mode with the play button (Reference transcription, a Set's Tunes in order, skipping those without); verify with Playwright tests for the scenarios of "Tunes are listed as rows" and "Sets are listed as rows"; run format, lint and check; commit `feat(ui): list tunes and sets as rows`.
- [ ] 12.3 Add the empty and no-results states to the Tracks, Albums, Artists and Sets pages, and the failed upload and failed identification rows with "Retry"; verify with the scenarios of "Empty and failed states are shown".

## 13. Enrichment on request (backend)

- [x] 13.1 Add `findTrackList` to `EnrichmentSource` (default empty) and implement it for thesession.org (recordings data, title derived from the Tunes' names), irishtune.info (the album page's track table, found through its album search) and Wikipedia (`{{Track listing}}` of the Album article, titles only, strict); verify with fixture-based unit tests for each layout, an unrecognised layout, an ambiguous or missing match, and the scenarios of "Track lists come from the first source that has one".
- [x] 13.1a Add the MusicBrainz source (`musicbrainz`, first of the external sources in `tunelad.enrichment.sources`, never asked for Tune details): artist search by exact name and a lookup with relationships (kind, area, life-span, instruments, official website, members with dates, the linked Wikipedia article), release-group search and earliest release with recordings (release date, track list), cover from the Cover Art Archive through `CoverFetcher`; an application-wide gate of one request at a time and one second apart, no retries, 503 as unreachable, User-Agent from `tunelad.enrichment.musicbrainz.contact` (default the repository URL); verify with fixture-based unit tests for each response, a several-matches case and a non-matching page, a gate test that two concurrent lookups are at least a second apart (virtual time), a User-Agent test, and the scenarios of "MusicBrainz is a Source…", "MusicBrainz is asked politely", "MusicBrainz gives an Artist's details", "MusicBrainz gives an Album's details" and the modified "Sources answer in a fixed order".
- [x] 13.1c Add the Tunes-from-another-source rule (same track count, matched by position) to the track list application; verify with the scenarios of "The Tunes of a list from another source".
- [x] 13.1b Keep the instruments printed beside each musician in `IrishtuneAlbumPage`, give them to the Artist or members that match (empty ones only, declared kept) and use irishtune.info's tune search for a Tune's usual key; extend `ArtistFinding` with origin, active-since, instruments, website and photo read from the Wikipedia infobox; verify with fixture tests and the scenarios of "irishtune.info gives the instruments of an Album's musicians" and "Key from irishtune.info".
- [x] 13.2 Add commands in `track::command` to fill the new Artist details with the `outranks` rule and to add many Catalogue Tracks idempotently (unique position per Album verified or added by a changeset); verify with the "Declared details kept" and "Run again" scenarios.
- [x] 13.3 Add `AlbumEnrichment` and `POST /api/albums/{id}/enrich` (track list, Tunes per track for Catalogue Tracks without Performances, release date and cover, summary, in-flight guard, total deadline `tunelad.enrichment.on-request-timeout`, no blocking call, one `album.changed` after the run); verify with Testcontainers and stub-source tests for every scenario of "Enrich an Album on request", "A found track list becomes Catalogue Tracks", "The Tunes of a found track" and "Release date and cover on request".
- [x] 13.4 Add `ArtistEnrichment` and `POST /api/artists/{id}/enrich` (fills only empty details and member years, copies the photo into `CoverStore` after the upload checks, and the short bio); verify with the scenarios of "Enrich an Artist on request".
- [x] 13.5 Add `POST /api/tunes/{id}/enrich` (author, Reference transcription, usual key from thesession.org by id or by a single name and Dance type match, key from irishtune.info) and `POST /api/tracks/{id}/enrich` (202, re-runs the existing Track pipeline); verify with the scenarios of "Enrich a Tune on request" and "Enrich a Track on request".
- [x] 13.4b Add the short bio: the Wikipedia extract (from the article MusicBrainz links, else a strict search; `extracts` plain text, at most 400 characters cut at a sentence end, `bioUrl`, source `wikipedia`) and the generator (fixed English templates over the known details, source `generated`, rewritten when its inputs change, none when nothing is known) with the priority declared > wikipedia > generated, and expose `bioUrl`; verify with the scenarios of "An Artist has a short bio" and "A bio is generated when none is found" including the exact generated sentence.
- [x] 13.6 Commit the on-request part: write ADR `0011-musicbrainz-as-an-enrichment-source.md` (D23: terms, CC0 data and unused NC-SA annotations, politeness, the contact the maintainer approved, alternatives) and amend ADR 0004 (infobox or Commons image of an Artist follows the cover rule; a short attributed extract is allowed as an Artist's bio), update the OpenAPI description for the four endpoints, run `ModularApplicationTests`; commit `feat(enrichment): enrich albums, artists, tunes and tracks on request`.
- [x] 13.7 Add the `origin` to `AlbumChanged`, the new `ArtistChanged` and `TuneChanged` (set `ENRICHMENT` by enrichment's commands and `IMPORT` by the dump imports and bulk imports), allow `enrichment` to depend on `tune::event`, and add the `enrichment_attempts` changeset with the atomic claim; verify with tests that each command and import sets the right origin and with a concurrency test that two claims for one entity and input win once.
- [x] 13.8 Add the listeners for added and edited Albums, Artists and Tunes (origins `ACCOUNT` and `UPLOAD` only), the bounded one-lane queue, `retry-after` and `tunelad.enrichment.automatic`; verify with the scenarios of "enriched when added", "enriched again when edited", "does not trigger itself" and "Lookups run one at a time" (a stub source counting concurrent calls never sees two, a folder of eleven uploads causes one search per Album and Artist, a dump import causes none, a full queue drops without failing the change).
- [x] 13.9 Add `matchCatalogue` to the upload (normalised title, one match attached with `AttachAudio` in the upload's transaction, 201 with that Track); verify with the scenarios of "Imported audio takes the place of a Catalogue Track" and that a placeholder found after the file does not duplicate it.
- [x] 13.10 Write ADR `0012-enrichment-runs-when-entities-are-added-and-remembers-attempts.md` (D19 to D21 and the alternatives), update `openspec/specs` references in the ADR index if one exists, update the OpenAPI description, run `ModularApplicationTests`; commit `feat(enrichment): enrich albums, artists and tunes when they are added or edited`.
- [x] 13.11 Add the failed Identification: `identificationFailed` on the Track resource (column `track_tracks.identification_failed`, changeset `track-identification-failed`), set through the `track::command` `MarkIdentificationFailed` when the analysis cannot be done (unreachable, timed out or an error answer; not when it hears nothing), cleared by `POST /api/tracks/{id}/identification` before its 202, announced by `TrackUpdated` (live `performance.changed`), never retried automatically; update the OpenAPI description; verify with Mockito tests of the marking and clearing and the "Service down" IT, against the scenarios of the modified "The analysis service can fail" and "... without a Set".
- [x] 13.12 Add `GET /api/tunes/track-counts` and `GET /api/sets/track-counts` to the track module (repeated `id`, JSON object id to count, 0 for none or unknown, one grouped query each, at most 100 ids else 400, public; `Tracks.countTracksByTune`/`countTracksBySet`, `TunePerformanceController` and `SetTrackController`), so the Tunes and Sets rows get their number of Tracks without a per-row call or a dependency of `tune`/`set` on `track`; update the OpenAPI description; verify with a Mockito test (empty, cap, zero fill) and the `TuneTracksIT` counts, cap and routing tests, against the scenarios of "Count the Tracks of several Tunes or Sets".

## 14. Search the net (frontend)

- [x] 14.1 Add `enrich` to `AlbumService` and `ArtistService` and the "Search the net" button with its busy state, result message (found, nothing found, unreachable sources) and source marks, on the Album page and Album edit dialog, and the choice on "Add an album" (on by default); verify with Playwright tests for the scenarios of "Search the net for an Album".
- [x] 14.2 Add "Search the net" to the Artist page and Artist edit dialog with the found-by marks and unchanged declared fields, and the bio credit ("From Wikipedia (CC BY-SA)" with the link, "Generated from the details", no mark once edited); verify with the scenarios of "Search the net for an Artist", "Search from the dialog" and "A found bio is credited".
- [x] 14.3 Add "Search the net" to the Tune page (found-by marks) and to a Track's expander (202, refreshed by the live update); verify with the scenarios of "Search the net for a Tune" and "Search the net for a Track"; run format, lint and check; commit `feat(ui): search the net for albums, artists, tunes and tracks`.
- [x] 14.4 Check every filled control and avatar uses `accent-strong` and run `palette.test.ts`; verify the scenario "Accent fills" and `bun run check`.

## 15. Finish

- [ ] 15.0 Add the screens to the docs: keep `mockups/` with the change and, at archive, copy `mockups/png` to `docs/images/redesign/` and link `mockups/README.md` from the Artists and Albums pages' sections of `README.adoc`; verify the links resolve.
- [ ] 15.1 Update `README.adoc` features and the README screenshot (`node docs/images/screenshots.mjs`); verify the README renders the new features.
- [ ] 15.2 Run `./mvnw verify` (CI skips `clean`) and fix what fails; verify it passes.
- [ ] 15.3 Push the branch, retitle PR #960 `feat(ui): redesign the lists and add albums editing and artists pages` and mark it ready; verify the CI checks pass.

## Workflow follow-up

- Archive the change on the feature branch before merge (`/openspec-archive-change`).
- Reconcile any remaining spec text that still speaks of cards (for example "Show who uploaded each track") at verify time with `/openspec-verify-change`.
