# load Specification

## Purpose
TBD - created by archiving change gatling-scaffold-load-module. Update Purpose after archive.

## Requirements

### Requirement: Load module stays out of the default build
The `load` Maven module SHALL be built only when explicitly requested (an opt-in profile or `-pl load`); `./mvnw clean verify` MUST NOT compile or run simulations.

#### Scenario: Default verify
- **WHEN** a developer runs `./mvnw clean verify`
- **THEN** no Gatling simulation runs and the build does not need the local stack

### Requirement: Smoke simulation produces a report
Running the smoke simulation against the local stack SHALL succeed and produce a Gatling HTML report.

#### Scenario: Run against local stack
- **WHEN** the stack is up (`docker compose up -d`, backend running) and the developer runs the smoke simulation
- **THEN** anonymous reads and one authenticated call succeed, and an HTML report is written under `load/target/gatling/`

### Requirement: Token for alice
The load module SHALL provide a helper that obtains a bearer token for `alice` from the local Keycloak with the password grant, with base URLs overridable by system properties.

#### Scenario: Authenticated call
- **WHEN** a simulation sends the helper's token on `GET /api/me`
- **THEN** the response is 200

### Requirement: Documented usage
`load/README.adoc` SHALL explain how to run a simulation, where the report lands and how to read it.

#### Scenario: New contributor
- **WHEN** a contributor follows the README
- **THEN** they can run the smoke simulation and open its report

### Requirement: Seed simulation fills the stack through the REST API
A seed simulation SHALL create Tunes, Sets, Albums, Tracks and Comments as `alice` using only the public REST API; it MUST NOT use SQL or `/api/tunes/import`. Each Track SHALL be uploaded with a generated valid WAV, a `setId` and one performance per Tune of that Set.

#### Scenario: Empty stack
- **WHEN** the seed simulation runs against an empty local stack with default targets
- **THEN** the API lists at least the target number of Tunes, Sets, Albums, Tracks and Comments, and every request succeeded

### Requirement: Targets are configurable
The target counts (Tunes, Sets, Albums, Tracks, Comments) and the injection parallelism SHALL be overridable by system properties, falling back to environment variables, then to defaults.

#### Scenario: Smaller run
- **WHEN** the simulation runs with `-Dtunelad.seed.tracks=5`
- **THEN** the stack ends with 5 seeded Tracks

### Requirement: Seeding is idempotent
The seed simulation SHALL count the seeded items already present and create only the missing ones, so running it twice leaves the counts at the target.

#### Scenario: Second run
- **WHEN** the simulation runs again against an already seeded stack with the same targets
- **THEN** no Tune, Set, Album, Track or Comment is added

#### Scenario: Higher target
- **WHEN** it runs with a larger target than the previous run
- **THEN** only the difference is created

### Requirement: Generated audio does not break Identification
Seeded audio SHALL be accepted by the server and MUST NOT make waveform or tag indexing fail noisily (no error-level log, no failed state left unexplained).

#### Scenario: After seeding
- **WHEN** the seed has finished and the backend has settled
- **THEN** the backend log shows no error caused by the seeded files and each seeded Track is readable through the API

### Requirement: Seeding is documented
`load/README.adoc` SHALL explain how to run the seed, set the targets, re-run it, and how long a default run takes.

#### Scenario: Contributor seeds
- **WHEN** a contributor follows the README section
- **THEN** they obtain a seeded stack and know the expected duration

### Requirement: Browse simulation exercises anonymous reads
A browse simulation SHALL send only anonymous GET requests, in a mix per virtual user covering the Track list (first page and the following page), Track search, a Track's detail with its Comments and Performances, a Tune with the Tracks it can be heard in, and a Set. The ids it visits MUST be discovered from API responses, not hard-coded.

#### Scenario: Run after seeding
- **WHEN** the stack is seeded and the developer runs the browse simulation
- **THEN** every request in the mix is sent without a token and the run ends with an HTML report under `load/target/gatling/`

#### Scenario: Empty stack
- **WHEN** the browse simulation runs against a stack with no Track, Tune or Set
- **THEN** it stops with a message telling the developer to run the seed simulation first

### Requirement: Ramping injection profile
The browse simulation SHALL inject users on an open, ramping profile (ramp up, hold, ramp down). Its peak rate and phase durations SHALL be overridable by system properties, then environment variables, then defaults.

#### Scenario: Shorter run
- **WHEN** the simulation runs with a smaller duration property
- **THEN** the phases are shortened accordingly

### Requirement: Responses are checked, assertions are informational
Each request SHALL check its status and a few response fields (for example a Track page has `items`, a Track detail has its `id`). Gatling assertions MUST NOT fail the run on latency or error rate.

#### Scenario: Slow server
- **WHEN** responses are slow but valid
- **THEN** the run still ends successfully and the report shows the latency

### Requirement: Report has throughput and latency per request
The report of a browse run SHALL list each request under its own name, with throughput and response time percentiles.

#### Scenario: Open the report
- **WHEN** the developer opens the report after a run
- **THEN** each request of the mix appears with its throughput and latency

### Requirement: Browse simulation is documented
`load/README.adoc` SHALL explain how to run the browse simulation, its settings, and how to read its HTML report.

#### Scenario: Contributor browses
- **WHEN** a contributor follows the README section
- **THEN** they can run the simulation after seeding and find throughput and latency per request in the report
