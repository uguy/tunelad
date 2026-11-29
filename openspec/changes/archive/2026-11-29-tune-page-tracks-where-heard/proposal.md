Issue: #879

## Why

A Tune page shows its Reference transcription, its Performances with a Transcription and the Albums it is on, but
not the simple answer to "where can I hear this Tune?". Someone learning a Tune wants the Tracks that contain it,
with a way to start each one at the Tune.

## What Changes

- New `GET /api/tunes/{id}/tracks`: the Tracks that contain the Tune in a resolved Performance, as a page
  (`{ items, nextCursor }`, ordered by Track title), each with title, Artist, Album, the start offset of the Tune
  and whether it is a Catalogue Track.
- Tune page: a *Heard in* section listing those Tracks: title (a link to the Track), Artist, Album, start offset and a
  *Play from m:ss* link to `/tracks?play=<id>&t=<seconds>`. A Catalogue Track shows *No audio yet* and no play link.
  The section loads a page at a time like the other lists, and refreshes on live events.
- Not breaking: `GET /api/tunes/{id}/performances` is unchanged.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `track`: lists the Tracks of a Tune (REST, served by the track module, which knows the Performances).
- `tune`: *Heard in* section on the Tune page (UI).

## Impact

- Modules: `track` (query, DTO, controller, OpenAPI); no dependency change, `tune` stays free of `track`.
- REST: one new read endpoint, open to anonymous clients like the other Tune reads. UI: Tune page and `Tunes.ts` service.
- No schema change expected; the query reads `track_performances`, `track_tracks`, `track_artists` and the Album.
- `GLOSSARY.md`: no term changes; *Heard in* is a UI label, not a domain term.

## Out of scope

- Unresolved Performances (listed name only, no Tune): they never count.
- Changing the existing Performances section or `GET /api/tunes/{id}/performances`.
- Filtering or sorting the list, playing inside the Tune page.
- Tracks of Sets that merely contain the Tune without a Performance.

## Suggested PR title

`feat(track): list the tracks where a tune can be heard`
