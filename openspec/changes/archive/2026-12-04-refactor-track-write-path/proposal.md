## Why

`DefaultTrackService` (831 lines) writes a Track from five entry points: upload, Catalogue Track creation, tags, an Account's edit and attaching audio. Three rules are re-written in each, so a new Track field has to be added in four or five places, and none of the rules can be tested without Reactor and a database:

- **Provenance of the text fields**: a `List<String>` of declared field names (`providedTextFields`) is built in `providedTextFields(command)`, `execute(UpdateTrackCommand)`, `attach` and `TrackBatchService`, and read in `execute(ApplyTags)`, `hintApplies` and `TrackBatchService`, always with string literals.
- **Attaching a Set**: `setSetId` plus `setTuneSet` (and the Performances) are written inline in `store`, `addCatalogue`, `giveTunes` and `execute(AttachSet)`.
- **Title matching**: `normalised` and `normalisedTitle` serve `catalogueTrackToTake`, `AddCatalogueTracks` and `catalogueSuggestions`, each combining them differently.

The rules are tested only through integration tests (`ProvenanceIT`, `MatchCatalogueIT`, `AttachAudioIT`), except the title cut, which has a test on a package-private static. This change moves them behind small, plain interfaces so that a change to a rule happens in one place and its test needs no Spring context.

## What Changes

- `Provenance` (a typed set of declared `TextField`s: title, description, artist, album) replaces `List<String> providedTextFields` on `Track`. The code says declared and found, as `GLOSSARY.md` does. `DbTracks` converts to and from the existing `provided_text_fields` text array, so the column and its stored values stay as they are.
- `Track.attachSet(set, performances)` replaces the four inline `setSetId` plus `setTuneSet` pairs.
- `Track.applyTags(tags)` holds the rule of `execute(ApplyTags)`: a declared field is skipped, the others are set, the title is cut to 80 characters, and it reports whether anything changed. The service keeps the row lock, the Artist lookup, `storeAlbum` and the save.
- `TitleMatch` names the exact and the number-less title rules once. Each call site keeps the rule it has today; nothing is unified.
- The rule matrix moves from integration tests to plain `*Test` classes. `DefaultTrackServiceTitleTest` is retargeted at the new interface; one representative IT per behaviour stays.
- `GLOSSARY.md`: the **Provenance** entry now covers a Track's title, description, Artist and Album (already edited on this branch).

Modulith modules affected: `track` only, inside `track/internal` and `track/internal/db`. No new `@NamedInterface`, no change to `allowedDependencies`. REST API: untouched, no OpenAPI change (`TrackDTO` carries no provenance and `TrackMapper` maps field by field; see design.md - REST API and UI). UI: untouched, nothing in `app/` refers to it. Not breaking, no behaviour change, no migration.

Proposed PR title: `refactor(track): deepen the track write rules`.

## Capabilities

### New Capabilities
None.

### Modified Capabilities
None. Behaviour is unchanged and observable only as before, so the change declares `skip_specs: true`.

## Impact

- `track/internal/Track.java`, `DefaultTrackService.java`, `TrackBatchService.java`, `db/DbTracks.java`, plus the new `TextField`, `Provenance` and `TitleMatch`.
- Tests: new `ProvenanceTest`, `TrackAttachSetTest`, `TrackApplyTagsTest`, `TitleMatchTest`; `DefaultTrackServiceTitleTest` retargeted; the existing ITs run unchanged as the safety net.
- `GLOSSARY.md`: Provenance entry extended. The ADRs are not concerned.

## Out of scope

- The repeated `tracks.createdAt(...)` lookup and the event payloads (`NewTrackSaved`, `CatalogueTrackAdded`, `TrackUpdated`).
- The forwards from `TrackService` to `ArtistService`, and splitting `ArtistService`.
- Unifying the three title-matching rules, or any change to what an upload or a suggestion matches.
- Splitting `Track` into a domain object and an R2DBC entity.
- Changing the stored column, its values, the REST API, the UI or any event.
