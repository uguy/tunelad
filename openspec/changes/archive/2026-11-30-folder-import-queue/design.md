## Context

`POST /api/tracks` stores one file; `identification` reads the file's tags afterwards and applies them with the `ApplyTags` command, which never overrides what an Account provided. The upload page handles a single file with progress, cancel and error messages (spec `track`). Workflow draft: `docs/diagrams/import-workflow.puml`; ADR 0003 (accepted) reserves external lookups for the later `enrichment` module, so this slice stays on what the file and its folder tell.

## Goals / Non-Goals

**Goals:** a client-side queue over the existing endpoint; duplicate detection by content; declared Session recording; folder name as a weak Album hint.
**Non-Goals:** see proposal's Out of scope.

## Decisions

- **Queue lives in the frontend**, in a `app/src/lib/importQueue.svelte.ts` state module, one request at a time reusing the single-upload XHR code (progress, abort, error messages) extracted from the upload page. No batch endpoint: the issue asks for the existing endpoint, and per-file status falls out of per-request status.
- **Hash on the server, SHA-256, computed while the audio is stored** (a `DigestUtils`-style incremental digest over the `DataBuffer` flux, no blocking, no full buffering) in `media`, then handed back to `track`. Alternatives: client-side Web Crypto hash with a pre-check call: rejected as the client cannot be trusted and the whole file would be read twice in the browser. Cost: a duplicate is fully uploaded before being refused; accepted for simplicity.
- **Duplicate = 409 + existing id, `allowDuplicate=true` to confirm.** On a duplicate the stored audio is removed, reusing the "a failed upload leaves nothing behind" path. `content_hash` is indexed, not unique, because confirmed duplicates are legal. Existing Tracks have a null hash and are never matched (a backfill is out of scope).
- **`albumHint` is separate from `album`.** `album` is declared (Provenance: Account, wins over everything); the hint must lose to the tags, so it is stored on the Track (`album_hint`) and consumed when `identification` applies the tags: `ApplyTags` is applied by `TrackService`, which falls back to the hint when the tags carry no album, the Track has no Album and is not a Session recording. Album is found or created by (Artist, title) as for tags, so files of one folder share it. Without an Artist the hint still cannot create an Album (an Album has one Artist); then the hint stays unused.
- **`session_recording` boolean column**, default false, set only from the upload part. Declared, never inferred: no code path sets it from a missing Album.
- **Events/modules**: no new cross-module dependency. `track` already depends on `media`; `identification` keeps using `ApplyTags`.
- **Reactive**: digest is incremental on the flux; no blocking call added.

## OpenAPI

`POST /api/tracks` and `POST /api/tracks/{id}/audio` description: add `allowDuplicate` (and `sessionRecording`, `albumHint` on the first) parts and a 409 response ("same audio already stored", body names the existing Track id); `TrackDTO` gains `sessionRecording`. Additive.

## Risks / Trade-offs

- Duplicate refused only after the full upload; bandwidth wasted on big folders → acceptable, and the queue goes on.
- Browsers expose a directory through `<input webkitdirectory>`; Firefox and Chromium support it, mobile support is partial → the single-file input remains.
- Folder-name hints can be wrong (e.g. "Downloads"); they are hints, filled only where tags lack, and the Album can be edited.

## Migration Plan

One Liquibase changeset adding the three nullable/defaulted columns and the hash index; rollback drops them. No data migration.

## Open Questions

- Whether `TrackDTO` should expose `albumHint` (assumed no).
