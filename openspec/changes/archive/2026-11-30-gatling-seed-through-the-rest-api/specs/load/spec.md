## ADDED Requirements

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
