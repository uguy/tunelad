# Proposal

## Why

Metrics, traces and logs say that a request or an Identification is slow, and which span is slow, but not why: a span with no I/O inside it, or a stalled WebFlux event loop (the project forbids blocking calls on a request path, and nothing today detects one), leaves no trace of its cause. The Rust identification sidecar spends tens of seconds of CPU per analysis with no view of where. Continuous profiling answers these, and Grafana Pyroscope fits the existing Grafana, Tempo and Prometheus stack.

## What Changes

- A Pyroscope container (single binary, ephemeral filesystem storage like the other backends) in `docker-compose.yaml`, and a Pyroscope datasource in Grafana.
- The application is profiled by the Pyroscope Java SDK, a dependency started by a Spring configuration when `tunelad.profiling.server-address` is set (no `-javaagent`, nothing attached to the JVM, the same in `spring-boot:run` and in the containerised stack): CPU time and allocations, or wall-clock time instead (`tunelad.profiling.event=wall`), to find blocking on Netty event-loop threads.
- Span profiles: a `SpanProcessor` bean (`io.pyroscope:otel`) tags profiles with the span id, and the Tempo datasource gets `tracesToProfiles`, so a span opens its profile.
- The identification sidecar is profiled by the `pyroscope` Rust crate (pprof-rs backend), enabled by an environment variable; each replica reports under the same application name with a per-instance label, so scaled replicas aggregate.
- Dashboards: a new _Profiles_ dashboard (flame graph per service and profile type, with a service and instance selector); links from the _Services_, _Request drill-down_ and _Identification_ panels to the profile of the same service and time range.
- ADR 0009 and CONTRIBUTING updated. The compose profile's `server.request.header.forwarded.strategy` property (a manual fix) rides along in its own commit.

Modules: `infrastructure` (agent profile, span-profile wiring), `identification` (the sidecar's code). REST API: none. UI: none. No breaking change.

Proposed PR title: `feat(infrastructure): profile the application and the identification sidecar with pyroscope`

## Capabilities

### New Capabilities
- `infrastructure/profiling`: the local and containerised stacks collect continuous profiles of the application and the identification sidecar, and Grafana shows them, alone and from traces.

### Modified Capabilities

## Impact

- `docker-compose.yaml`, `docker/observability/` (Grafana datasource, Tempo link and dashboards), `server/pom.xml`, `sidecar/identification` (dependency and start-up wiring), CONTRIBUTING, `docs/adr/`.
- New dependencies: `io.pyroscope:agent` (used as the SDK; inactive unless configured, and it carries async-profiler's native library, about 5 MB) and `io.pyroscope:otel`, and the `pyroscope` crate.
- Dashboard JSON is covered by the existing dashboard tests.

## Out of scope

- Production profiling, authentication, retention or a hosted Pyroscope.
- eBPF profiling through Grafana Alloy (needs a privileged container and symbolises JVM frames poorly).
- Profiling PostgreSQL, Keycloak, NATS or Traefik.
- Alerting on profiles, and profile-guided fixes of what the first profiles reveal.
- Span profiles for the Rust sidecar (the SDK has no span-id tagging).
