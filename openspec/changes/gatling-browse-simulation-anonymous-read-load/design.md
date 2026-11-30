## Context

`load` is a black-box Gatling (Java DSL) module run by hand. `SeedSimulation` fills the stack through the REST API; `SeedConfig` reads settings from `tunelad.seed.<name>`, then `TUNELAD_SEED_<NAME>`, then defaults. Read endpoints involved: `GET /api/tracks` (page `{items, nextCursor}`, `limit` 1-100, `after`), `GET /api/tracks/search`, `GET /api/tracks/{id}`, `/api/tracks/{id}/comments`, `/api/tunes/{id}`, `/api/tunes/{id}/performances`, `/api/tunes/{id}/tracks`, `GET /api/tunes`, `/api/sets`, `/api/sets/{id}`. No server change, so no OpenAPI change.

## Goals / Non-Goals

**Goals:** realistic anonymous read mix, ramping load, per-request report, informational assertions.
**Non-Goals:** auth, writes, audio, thresholds, CI (see proposal).

## Decisions

- **Discover ids in `before()`**: fetch the first Track, Tune and Set pages with the JDK `HttpClient` (as `KeycloakToken` does) and keep the ids in a static list; the scenario picks from them with a random feeder. Stop with a clear message if any is empty. Alternative, discovering inside each user's session, adds requests that distort the report.
- **Scenario shape**: one chain per user with `exitBlockOnFail` off and a short think-time `pause` between steps: list page 1, follow `nextCursor` to page 2 (saved with a JSON-path check), search a word taken from the seeded naming (`Seed`), Track detail + Comments + Performances, Tune + its Tracks, Set. Request names are stable and descriptive, since they label the report.
- **Injection**: `rampUsersPerSec` up, `constantUsersPerSec` hold, ramp down, via `injectOpen`. Open model, because browsing visitors arrive independently of server speed.
- **Config**: `BrowseConfig` record mirroring `SeedConfig` (`tunelad.browse.<name>`, `TUNELAD_BROWSE_<NAME>`): `peakRate` (users/s), `rampSeconds`, `holdSeconds`. Validated, with a unit test for the parsing and validation (JUnit is not run by the CI gate; run through the load profile).
- **Assertions**: none that fail. `global().allRequests().count().gte(1)` is not needed; omit `.assertions` and rely on the report. Status and field checks stay on each request and show as KO in the report.
- **Blocking**: not applicable (client-side load tool; the server path is untouched).

## Risks / Trade-offs

- Seeded data is small, so caches are warm and numbers flatter the server; documented in the README.
- Search term assumes seeded names; if the seed naming changes the search returns nothing but still 200, so the check accepts an empty `items`.
