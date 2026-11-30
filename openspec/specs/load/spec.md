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
