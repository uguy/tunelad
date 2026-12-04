# Design

## Context

`Track` is a Lombok `@Data` class mapped to `track_tracks`. `DbTracks` loads and stores some of its parts by hand, including `provided_text_fields` (a `TEXT[]`, read at `DbTracks:355-358` and `:418`, written at `:175-205` and `:350`), so a typed value can sit on `Track` while the column stays a text array. `TrackBatchService:59-62` is a third reader and writer of the list, besides `DefaultTrackService`. See proposal.md - Why.

## Goals / Non-Goals

**Goals:**
- The three rules each live in one place, in plain Java with no Spring, Reactor, database or HTTP types.
- `DefaultTrackService` keeps what is reactive and transactional: audio first, the row lock, events, `storeAlbum`, the Artist lookup.
- Every existing integration test passes unchanged.

**Non-Goals:**
- No behaviour change: the same field is declared by the same entry point, the same Tracks match, the same title is stored.

## Decisions

**1. The depth goes into `Track` and value objects, not into a new "Track writer" module.** The entry points have different rules (upload declares what the command names; an edit declares all four; tags fill only what is found; attaching audio declares the title, and the Artist when there is one), so one `store(input)` interface would flatten them. Alternative rejected: a `TrackWriter` that takes a command and returns a Track.

**2. `Provenance` is an immutable set over `enum TextField { TITLE, DESCRIPTION, ARTIST, ALBUM }`.** Methods: `isDeclared(field)`, `declare(field...)` returning a new value, `all()`, `none()`, and `toColumn()` / `fromColumn(...)` for the stored lower-case names (`title`, `description`, `artist`, `album`). `Track` holds a `Provenance`; its Lombok accessor is renamed `getProvenance` / `setProvenance`. `DbTracks` and `TrackBatchService` use it. Alternative rejected: `EnumSet` on `Track` directly, because the column conversion and the "edit declares all four" rule need a home.

**3. `Track.attachSet(SetDTO set, List<Performance> performances)`** sets `setId`, `tuneSet` and the Performances together. `performancesOf` and `performancesListed` stay where they are, as static helpers, since they build different Performances (input-driven versus listed names).

**4. `Track.applyTags(Tags tags)`** returns a result holding whether any text field changed and the Artist name still to resolve (empty when the Artist is declared or absent). It applies description, album and title (cut to 80, stripped) to the fields not declared, and reports `changed` with the same equality checks as today. The Artist stays in the service because `findOrCreate` is reactive and the album step needs the stored Artist. `Tags` is a small record built from the `ApplyTags` command, so the rule does not depend on the command package.

**5. `TitleMatch`** has named operations, one per current call site, none new:
- `isNumberlessMatch(a, b)`: `normalisedTitle` on both sides (`catalogueTrackToTake`);
- `isExactMatch(a, b)`: `normalised` on both sides (`catalogueSuggestions`, which also matches the joined listed names);
- `isKnownIn(titles, entry)`: either form (`AddCatalogueTracks`), with the position check left in the service.
`normalised` and `normalisedTitle` become private to it.

**6. The title cut lives in one place** (`Track.TITLE_MAX` used by `titleOf` and `applyTags`). `titleOf` moves with its test to a static method on a plain class; `DefaultTrackServiceTitleTest` follows it.

**7. Everything stays in `track/internal`.** Nothing is added to a `@NamedInterface` package, and `ModularApplicationTests` must stay green.

## Risks / Trade-offs

- [The column holds lower-case names and an unknown value could appear in old rows] → `fromColumn` ignores a name it does not know instead of failing; a test covers it. `ProvenanceIT` and `ArtistDetailsMigrationIT` run unchanged.
- [`Track` is `@Data`, so a renamed accessor breaks mapper code] → the compiler finds every use; `TrackMapper` and `DbTracks` are in the task list.
- [`applyTags` returning "Artist still to resolve" could be misread as a partial result] → the result record names both parts, and the service test checks the artist step.
- [Moving rules out of the service could change behaviour in the lock or the event order] → the service keeps the same sequence; only pure expressions move.

## REST API and UI

Checked, not assumed: the declared fields never reach the REST API. `TrackMapper.toDto` builds `TrackDTO` field by field and `TrackDTO` has no provenance member, so renaming `providedTextFields` to `provenance` on `Track` changes no response, no event payload (they carry `TrackDTO`) and no OpenAPI schema. `app/src` and `app/e2e` do not mention it either, so no UI change is needed. The one way to break this is to expose `Provenance` through a DTO or to serialise `Track` itself; neither is done, and a guard in the tasks keeps it that way (the generated OpenAPI description must be identical before and after, and the `OpenApi*IT` tests and the frontend checks run unchanged).

## Migration Plan

None: no schema, REST or event change. Rollback is a revert of the PR.
