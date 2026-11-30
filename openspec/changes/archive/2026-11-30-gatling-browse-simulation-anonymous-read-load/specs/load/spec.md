## ADDED Requirements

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
