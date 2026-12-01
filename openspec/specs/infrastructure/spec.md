# infrastructure Specification

## Purpose
Continuous profiling of the application and the identification sidecar in the development stack, so that a developer can see where CPU time, allocations and blocked threads go, from Grafana, alone or from a trace.

## Requirements

### Requirement: Profiles of the application are collected and shown
The application SHALL send CPU and allocation profiles to Pyroscope, or wall-clock profiles when so configured, when it is given the address of a Pyroscope server, and Grafana SHALL expose them through a Pyroscope datasource, both when the application runs from Maven and when it runs in the containerised stack.

#### Scenario: Application started with the address
- **WHEN** the application starts with `TUNELAD_PROFILING_SERVER_ADDRESS` set and has served requests for a minute
- **THEN** the _Profiles_ dashboard shows a flame graph for the application for the CPU and the allocation profile types

#### Scenario: Wall-clock profile
- **WHEN** the application starts with `TUNELAD_PROFILING_EVENT=wall`
- **THEN** the _Profiles_ dashboard shows a wall-clock flame graph for the application

#### Scenario: Profiling is off by default
- **WHEN** the application is started without a Pyroscope address
- **THEN** it starts and serves requests without profiling and without error

### Requirement: Profiles of the identification sidecar are collected per replica
The identification sidecar SHALL report CPU profiles to Pyroscope when it is given the Pyroscope address, labelled by replica, and SHALL run unchanged without it.

#### Scenario: Scaled sidecar
- **WHEN** three replicas run and each analyses a recording
- **THEN** the _Profiles_ dashboard shows the sidecar's flame graph aggregated over the replicas and lets a replica be selected

#### Scenario: Pyroscope absent
- **WHEN** the sidecar starts with no Pyroscope address
- **THEN** it starts, analyses recordings and reports no profiling error

### Requirement: A span opens its profile
A span of the application SHALL link to the profile recorded during that span, from Tempo in Grafana.

#### Scenario: Slow request
- **WHEN** a developer opens a slow request's trace from the _Request drill-down_ dashboard and chooses the profile of a span
- **THEN** Grafana shows the flame graph restricted to that span

### Requirement: Dashboards lead to profiles
The _Services_, _Request drill-down_ and _Identification_ dashboards SHALL link from their latency panels to the profile of the same service and time range.

#### Scenario: Latency panel
- **WHEN** a developer follows the profile link of the _Services_ latency panel for the sidecar
- **THEN** the _Profiles_ dashboard opens on the sidecar with the same time range
