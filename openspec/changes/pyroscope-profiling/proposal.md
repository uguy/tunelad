# Proposal

## Why

Metrics, traces and logs say that a request or an Identification is slow, and which span is slow, but not why: a span with no I/O inside it, or a stalled WebFlux event loop (the project forbids blocking calls on a request path, and nothing today detects one), leaves no trace of its cause. The Rust identification sidecar spends tens of seconds of CPU per analysis with no view of where. Continuous profiling answers these, and Grafana Pyroscope fits the existing Grafana, Tempo and Prometheus stack.

## What Changes

- A Pyroscope container (single binary, ephemeral filesystem storage like the other backends) in `docker-compose.yaml`, and a Pyroscope datasource in Grafana.
- The application is profiled by the Pyroscope Java agent: CPU, allocation and wall-clock profiles (wall-clock to find blocking on Netty event-loop threads). Local `spring-boot:run` opts in through a Maven profile; the containerised stack (`full` profile, `application-compose`) loads the agent from a volume filled once by an init service, through `JAVA_TOOL_OPTIONS`, like the identification index.
- Span profiles: the Pyroscope OpenTelemetry extension tags profiles with the span id, and the Tempo datasource gets `tracesToProfiles`, so a span opens its profile.
- The identification sidecar is profiled by the `pyroscope` Rust SDK, enabled by an environment variable; each replica reports under the same application name with a per-instance label, so scaled replicas aggregate.
- Dashboards: a new _Profiles_ dashboard (flame graph per service and profile type, with a service and instance selector); links from the _Services_, _Request drill-down_ and _Identification_ panels to the profile of the same service and time range.
- ADR 0009, CONTRIBUTING and the observability section of the READMEs updated.

Modules: `infrastructure` (agent profile, span-profile wiring), `identification` (the sidecar's code). REST API: none. UI: none. No breaking change.

Proposed PR title: `feat(infrastructure): profile the application and the identification sidecar with pyroscope`

## Capabilities

### New Capabilities
- `infrastructure/profiling`: the local and containerised stacks collect continuous profiles of the application and the identification sidecar, and Grafana shows them, alone and from traces.

### Modified Capabilities

## Impact

- `docker-compose.yaml`, `docker/observability/` (Pyroscope config, Grafana datasource and dashboards), `server/pom.xml` (opt-in profile), `sidecar/identification` (dependency, start-up wiring, Dockerfile), CONTRIBUTING and READMEs, `docs/adr/`.
- New dependencies: the Pyroscope Java agent and its OpenTelemetry extension (dev only, outside the production artifact), the `pyroscope` and `pyroscope_pprofrs` crates.
- Dashboard JSON is covered by the existing dashboard tests.

## Out of scope

- Production profiling, authentication, retention or a hosted Pyroscope.
- eBPF profiling through Grafana Alloy (needs a privileged container and symbolises JVM frames poorly).
- Profiling PostgreSQL, Keycloak, NATS or Traefik.
- Alerting on profiles, and profile-guided fixes of what the first profiles reveal.
- Span profiles for the Rust sidecar (the SDK has no span-id tagging).
