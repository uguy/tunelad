# Tasks

## 1. Branch

- [x] 1.1 Create `refactor/track-write-path` from an up-to-date `main` (already created, carrying the `GLOSSARY.md` edit) and verify `git branch --show-current` prints it

## 2. Provenance

- [x] 2.1 Write `ProvenanceTest` first: declare, `isDeclared`, `all()`, `none()`, `toColumn` / `fromColumn` round trip, an unknown stored name ignored; verify it fails to compile, then passes after 2.2
- [x] 2.2 Add `TextField` and `Provenance` in `track/internal`
- [x] 2.3 Replace `providedTextFields` on `Track` by `Provenance`; update `DbTracks` (load at `:418`, save at `:175-205` and `:350-358`), `TrackBatchService:59-62`, `TrackMapper` if it reads the list, and every use in `DefaultTrackService` (`providedTextFields(command)`, `execute(UpdateTrackCommand)`, `attach`, `hintApplies`, `execute(ApplyTags)`); verify `./mvnw -o verify -pl server -DskipFrontend -Dtest=NoSuch -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ProvenanceIT,ArtistDetailsMigrationIT,TrackArtistBatchIT,AttachAudioIT,TrackApiIT -Dfailsafe.failIfNoSpecifiedTests=false` passes
- [x] 2.4 Commit `refactor(track): type the provenance of a track's text fields` (with the `GLOSSARY.md` Provenance edit)

## 3. Set attachment

- [x] 3.1 Write `TrackAttachSetTest` first: `attachSet` sets the Set id, the Set and the Performances together; verify it fails, then passes after 3.2
- [x] 3.2 Add `Track.attachSet(set, performances)` and call it from `store`, `addCatalogue`, `giveTunes` and `execute(AttachSet)`; verify `-Dit.test=TrackPerformancesIT,CatalogueFillCommandsIT,PerformanceIdentificationIT,TrackApiIT` passes
- [x] 3.3 Commit `refactor(track): attach a set to a track in one place`

## 4. TitleMatch

- [x] 4.1 Write `TitleMatchTest` first, one case per current call site: number-less match ("01 Five and Drive" matches "Five and Drive"), exact match (punctuation and case ignored, number kept), `isKnownIn` accepts either form, blank never matches; verify it fails, then passes after 4.2
- [x] 4.2 Add `TitleMatch`, make `normalised` and `normalisedTitle` private to it, and use it in `catalogueTrackToTake`, `AddCatalogueTracks` and `catalogueSuggestions` without changing their rules; verify `-Dit.test=MatchCatalogueIT,CatalogueFillCommandsIT,AttachAudioIT` passes
- [x] 4.3 Move `titleOf` and the title limit to one place, retarget `DefaultTrackServiceTitleTest` at it, and verify `-Dtest=DefaultTrackServiceTitleTest` passes
- [x] 4.4 Commit `refactor(track): name the title matching rules once`

## 5. applyTags

- [x] 5.1 Write `TrackApplyTagsTest` first: a declared field is skipped, a found field is set, the title is stripped and cut to 80, `changed` is false when the values are equal, the Artist name is returned only when the Artist is not declared; verify it fails, then passes after 5.2
- [x] 5.2 Add `Tags` and `Track.applyTags(tags)`; reduce `execute(ApplyTags)` to the lock, the Artist lookup, the hint, `storeAlbum`, the save and the event; verify `-Dit.test=ProvenanceIT,AlbumHintIT,AttachAudioIT,TrackApiIT` passes
- [x] 5.3 Commit `refactor(track): hold the rule of applying tags on the track`

## 6. Integration

- [x] 6.1 Run `./mvnw clean verify` and verify it passes, including `ModularApplicationTests`
- [ ] 6.2 Verify the REST contract did not move: save the OpenAPI description (`GET /v3/api-docs`) from `main` and from the branch against the local stack and confirm `diff` is empty; confirm `grep -rn -i "provenance\|providedTextFields" app/src app/e2e` finds nothing; `OpenApiAlbumIT` and `OpenApiArtistIT` pass in 6.1
- [x] 6.3 Confirm no README feature changes (nothing is user-visible) and that `GLOSSARY.md` is committed with the Provenance entry
- [ ] 6.4 Push and open a PR titled `refactor(track): deepen the track write rules`, only after 6.1 passes

## Workflow follow-up

- Archive the change on the feature branch before merge (`/openspec-archive-change`); with `skip_specs` there is no spec to sync.
