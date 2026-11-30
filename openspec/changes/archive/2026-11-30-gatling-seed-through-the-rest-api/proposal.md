Issue: #927

## Why

Load simulations are only meaningful against a database that is not empty. The Gatling scaffold (#926) proves the setup; this slice fills the stack with a realistic amount of data so later read simulations have something to read. Seeding goes through the REST API only, so it exercises the same paths as real clients and stays black box.

## What Changes

- A `SeedSimulation` in the `load` module creates Tunes, Sets, Albums, Tracks and Comments as `alice`, through the REST API (no SQL, no `/api/tunes/import`).
- Tracks are uploaded as multipart with a tiny generated, valid and unique WAV, linked to a Set (`setId`) with matching `performances`.
- Target counts are set by system properties (with env var fallback); injection is bounded-parallel and tunable.
- Seeding is idempotent: it counts what already exists and creates only the missing part.
- Fake audio must not make the Identification (waveform, tag indexing) fail noisily: checked, and documented.
- `load/README.adoc` gets a seeding section, with how long it takes.

Modules affected (read through their REST API only, no code change): `tune`, `set`, `track`, `comment`, `identification`. REST API: not changed, so no OpenAPI change, nothing breaking. UI: not touched.

## Capabilities

### New Capabilities
- None

### Modified Capabilities
- `load`: adds the seed simulation, its configuration, idempotence and documentation.

## Out of scope

- Authenticated interaction simulations (favourite, comment, playlist load), SSE `/api/live`, upload as a load scenario, live Grafana, CI thresholds.
- Seeding by SQL or by `/api/tunes/import` / import dumps.
- Realistic audio or real tags; Artists beyond those created through Albums and Tracks.
- Any change to the server.

## Conventional commit

PR title: `feat(load): seed the database through the rest api` (no scope list is enforced by commitlint; the scaffold used `build(load)`).
