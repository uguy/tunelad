## Context

`load` is a black-box Gatling module (Java DSL, Gatling 3.16.1) with `KeycloakToken` for `alice`. API facts (read from the controllers):

- `POST /api/tunes` (JSON `TuneDTO`: name, danceType, ...) creates a Tune by hand.
- `POST /api/sets` (`{tuneIds}`): one Set per distinct ordered list of Tunes; answers 200 with the existing one, 201 when created. Already naturally idempotent per list.
- `POST /api/albums` (`{title, artist}`), `POST /api/tracks` multipart (`file` required; `title`, `artist`, `album`, `setId`, `performances` JSON array with one entry per Tune of the Set, `sessionRecording`...), `POST /api/tracks/{id}/comments` (`{text}`).
- Audio identical to a stored Track is refused with 409 unless `allowDuplicate=true`.
- Lists are cursor pages (`limit` 1..100, `after`), no total count.

## Goals / Non-Goals

**Goals:** target counts reachable in a few minutes locally; re-runnable; no server change.
**Non-Goals:** realistic data, load measurement of the seed itself (its report is informative only), anything in the out-of-scope list.

## Decisions

1. **Phases, one simulation.** Sets need Tune ids and Tracks need Set ids, so the scenarios are chained with `andThen` (Tunes → Sets and Albums → Tracks → Comments), each with its own injection profile (parallelism from `tunelad.seed.parallelism`). Seeding stays Gatling traffic, so it shows in the report.
2. **Idempotence by deterministic names and a pre-count.** Seeded items carry a recognisable name pattern (Tunes `Seed Tune 00042`, Albums/Tracks likewise, Comments `Seed comment N`). `before()` pages the API (`limit=100`) with plain Java `java.net.http` (setup only, outside the measured traffic) to find which indices exist, and the scenarios feed only the missing indices. Sets are keyed by their ordered Tune ids (deterministic index windows over the seeded Tunes), which the server dedupes anyway. Comments are counted per Track via `GET /api/tracks/{id}/comments`. A Tune lookup uses `q=Seed Tune`.
3. **Config.** `tunelad.seed.{tunes,sets,albums,tracks,comments,parallelism}` system properties, env fallback `TUNELAD_SEED_*`, defaults sized for about a minute (e.g. 200 Tunes, 100 Sets, 20 Albums, 100 Tracks, 200 Comments). A tiny `SeedConfig` holds this.
4. **Audio.** `WavGenerator` builds a valid PCM WAV in memory (44-byte header, about 0.1 s of mono 8 kHz samples) whose samples depend on the track index, so the SHA-256 differs and no 409 occurs; no `allowDuplicate` needed. Uploaded as `track-NNNNN.wav` via `bodyParts(RawFileBodyPart/ByteArrayBodyPart)`.
5. **Performances.** For a Set of n Tunes send `performances` as `[{"startOffsetSeconds":0,"key":"..."}, ...]` with n entries (offsets within the clip).
6. **Fake audio check.** Run the seed, then read the backend log and the Identification state of seeded Tracks. If the identification sidecar or waveform job logs errors for silent/tiny audio, either generate audio that passes (a short sine) or record the finding in the README; no server change in this slice (raise an issue instead).
7. **Blocking:** none; the load module is a test-scope Gatling project, the server stays reactive and untouched.

## Risks / Trade-offs

- Pre-count paging is O(items/100) requests: fine for thousands.
- Concurrent re-runs could duplicate Albums/Tracks; documented: run one seed at a time.
- Server side effects (live events, background identification) make a large seed slower than its upload time; the README records measured timings.

## Open Questions

- Exact defaults, settled when the first run is timed.
