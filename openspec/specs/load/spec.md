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
