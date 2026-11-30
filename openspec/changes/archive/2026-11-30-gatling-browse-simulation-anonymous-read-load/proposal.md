Issue: #928

## Why

The `load` module can seed a stack (`SeedSimulation`) but has nothing that exercises it. Part of the load-testing roadmap (#925): the first real simulation is the anonymous read path, the traffic most users generate, so we can see throughput and latency per request on a seeded stack.

## What Changes

- Add `BrowseSimulation` to the `load` module: each virtual user runs a realistic anonymous read mix against the seeded data:
  - the Track list (first page, then following pages through `nextCursor`);
  - Track search;
  - Track detail with its Comments and Performances;
  - a Tune and the Tracks it can be heard in;
  - a Set.
- Ids to visit are discovered from the API (list and search responses), not hard-coded.
- Ramping open-model injection profile (ramp up, hold, ramp down), with duration and peak rate overridable like the seed targets.
- Each request checks the status and a few response fields. Gatling assertions are informational for now: the run never fails on latency.
- `load/README.adoc` documents the simulation and how to read its HTML report.

No server code, no REST API change, no UI change.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `load`: adds the browse simulation, its configuration and its documentation.

## Impact

- Module affected: `load` (Gatling, opt-in `load` profile, outside the CI gate). No Modulith module, REST API or UI is touched. Not a breaking change.
- Needs a seeded stack (`SeedSimulation`, #940).

## Out of scope

- Authenticated traffic and writes (Favourites, Playlists, Comments posting).
- Pass/fail thresholds on latency or error rate (assertions stay informational).
- Audio streaming (`/play`), waveform and cover downloads.
- Running the simulation in CI.

## Suggested PR title

`feat(load): add a gatling browse simulation for anonymous reads`
