Issue: #926

## Why

Part of #925 (load tests with Gatling): we want to explore how the app behaves under load, black box, and learn to read Gatling's HTML reports. This first slice only lays the ground: a `load` Maven module, a way to get a token, and a smoke simulation proving the setup works. Later slices add the real scenarios.

## What Changes

- New `load` Maven module (Gatling Java DSL, Gatling Maven plugin), registered in the root aggregator only through an opt-in profile, so `./mvnw clean verify` neither builds nor runs it.
- Auth helper: obtains a password-grant bearer token for `alice` from the local Keycloak (`tunelad` realm, `tunelad` client).
- A smoke simulation: a few anonymous reads (`GET /api/tracks`) and one authenticated call (`GET /api/me` with alice's token), one user each, so it also proves the auth helper.
- `load/README.adoc`: how to run against the local stack (`docker compose up -d` plus the backend), where the HTML report lands, how to read it.
- Verify the current Gatling release runs on Java 25 (`mise.toml` pins it); record the outcome in the design.
- No Modulith module, REST API or UI change; no breaking change. The `load` module is not a Spring Modulith module.

## Capabilities

### New Capabilities
- `load`: running Gatling simulations by hand against the local stack, and the smoke simulation.

### Modified Capabilities
None.

## Impact

- `pom.xml` (profile listing the `load` module), new `load/` directory.
- `README.adoc` / `CONTRIBUTING.adoc`: one line pointing at `load/README.adoc` if they list the modules.
- `GLOSSARY.md`: no term changes expected (load testing is tooling, not domain language).
- Proposed PR title: `build(load): scaffold gatling load module with smoke simulation`.

## Out of scope

- Seeding data and realistic read scenarios (later slices of #925).
- Authenticated interaction simulations (favourite, comment, playlist), SSE `/api/live`, upload as a load scenario.
- Live Grafana metrics (Graphite writer plus exporter) and CI smoke thresholds.
- Any SQL seed or use of the thesession.org import endpoint (black box: REST only).
