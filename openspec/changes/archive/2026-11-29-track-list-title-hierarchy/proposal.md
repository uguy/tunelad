Issue: #885

## Why

Found by the design audit of the Track list (#880). A Track card reads as `Owner / title / waveform`: the Owner's name
sits above the title in nearly the same size, the title is `font-medium` at body size, and the Artist, the Album and the
Performances only appear after "More". The title does not dominate, and what makes this app different (the Tunes in the
Track) is two clicks away. The long fixture title "Over The Moor To Maggie, Fred Finn's, The Hunter's House" is the
real case: that title is the Tune list.

## What Changes

- The Track title is larger and semibold, and is the first thing read on a card in the light and dark themes.
- The Owner moves out from above the title into a subtle meta line under it: Owner, Artist, Album and the number of
  Tunes, each shown only when known.
- A one-line preview of the Tune names of the Track sits under the title (truncated, not wrapped); each Performance
  is shown by its Tune's name, or by the listed name when it is not in the catalogue.
- The preview and the Tune count come from the Track as `GET /api/tracks/{id}` gives it; the list fetches it for a
  card once the card comes near the viewport, as it does for the waveform. Until it arrives (or when the Track has no
  Performances) the card shows the meta line without them.
- The Artist and Album lines of "More" stay, as the description and the Tunes list do.
- No REST change, no breaking change; colours come from theme tokens only.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `track`: the UI track list shows a title hierarchy, a meta line and a Tune preview on each card.

## Impact

- Module: `track`, UI only. No backend, REST or OpenAPI change.
- Code: `app/src/routes/tracks/component/TrackList.svelte` and its vitest tests; Playwright tests that read
  `track-owner` or the card text (`track-ownership`, `track-paging`, `responsive`) and the screenshot script if the card
  appears in it.
- `GLOSSARY.md`: no term changes.

## Out of scope

- Any backend or REST change (including adding Tune names to the search results).
- Other lists that show Tracks (playlists, favourites, Tune page, Album page).
- The play button, the waveform, tags, comments and the "More" panel.
- Redesigning the artwork tile.

## Suggested PR title

`feat(ui): strengthen the title hierarchy of the track card`
