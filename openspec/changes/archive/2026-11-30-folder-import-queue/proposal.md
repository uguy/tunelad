Issue: #866

# Proposal

## Why

The README promises "drop a file, or import a whole directory of audio files", but the upload page takes one file at a time. An Account with a folder of recordings has to repeat the form for each one, and has no way to say they come from a session, no protection against uploading the same audio twice, and no use of the folder structure that already says which files belong to the same Album.

## What Changes

- The upload page lets an Account select a directory. Each audio file becomes a queue item, uploaded one at a time through the existing `POST /api/tracks`, with per-item status (waiting, uploading with progress, done, cancelled, failed, rejected with the reason, skipped as a duplicate), cancel, and retry. Files over 100 MB or of an unsupported format are rejected before sending, with the reason.
- The server computes a content hash of each uploaded audio file. A Track whose audio has the same hash as an existing Track is not created: the upload answers 409 naming the existing Track, unless the client repeats it with an explicit confirmation. The queue shows this as a warning and offers "Upload anyway".
- A batch can be declared a **Session recording**, with a per-file override. It is declared by the Account, never inferred. A Session recording belongs to no Album and none is looked for.
- The directory is a hint only: files of one folder suggest the same Album and the folder name suggests its title. The hint is sent as `albumHint`, never as `album`: the file's tags win, and the hint fills only the Album the tags lack (Provenance: found, not declared). A Session recording ignores it.
- REST: `POST /api/tracks` gains the optional parts `sessionRecording`, `albumHint` and `allowDuplicate`, and a new 409 answer for duplicate audio. Additive, not breaking. `TrackDTO` gains `sessionRecording`.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `track`: duplicate audio detection, Session recording flag, Album hint on upload, and the directory import queue in the UI.

## Impact

- Modules: `track` (command, service, controller, migration), `identification` (tags applied with the hint as fallback, via the existing `ApplyTags` command), `media` (hash computed while the audio is stored). UI and REST API both.
- Database: new columns on `track_tracks` (`content_hash`, `session_recording`, `album_hint`) and an index on `content_hash`, in a Liquibase changeset.
- Frontend: `app/src/routes/tracks/upload` and a queue state in `app/src/lib`.
- `GLOSSARY.md`: Session recording gains its stored form; no new term expected, to confirm during apply.
- `README.adoc`: features list mentions directory import.
- Suggested PR title: `feat(track): import a directory of audio files with a queue`

## Out of scope

- Looking up Albums, Artists, Tunes or covers from external sources (the `enrichment` module, ADR 0003, is its own slice).
- Editing the Session recording flag of an existing Track from the Track edit form.
- Uploading several files in parallel, or resuming a partly sent file.
- Detecting near-duplicates (different encodings of the same recording); only identical bytes match.
- Importing from a zip archive or a server-side path.
- The "to review" queue.
