---
status: accepted
---

# Continuous profiling with Pyroscope, from the application and the sidecar

Traces and metrics say which span or request is slow, not why: a span with no I/O inside it, a stalled event loop (the backend must never block one, and nothing showed when it did) and the tens of seconds of CPU of an identification left no cause to read. The stack now keeps continuous profiles and Grafana shows them as flame graphs, alone and from a trace.

## Decisions

- **Grafana Pyroscope, one more backend of the compose stack,** ephemeral like Tempo and Loki, with a Grafana datasource of its own. eBPF profiling through Grafana Alloy was left out: it needs a privileged container and symbolises JVM frames poorly.
- **The Java SDK, not the agent.** The application depends on `io.pyroscope:agent` and starts it from `ProfilingConfiguration` when `tunelad.profiling.server-address` is set, so that nothing is attached to the JVM, nothing is downloaded into the image, and `spring-boot:run` and the container profile behave alike. The profiler is off without the address. The cost is that the SDK (and async-profiler's native library, about 5 MB) is in the application's jar, inactive.
- **CPU and allocations by default, wall-clock on demand.** The profiler runs one event at a time: `itimer` (CPU time) with allocation sampling, or `wall` (elapsed time, which shows threads blocked on an event loop). `tunelad.profiling.event` chooses; both are the profile type selector of the dashboard.
- **Span profiles.** A `SpanProcessor` bean (`io.pyroscope:otel`) tags the samples taken during each span with its id; Spring Boot adds it to the OpenTelemetry tracer provider behind the Micrometer bridge. Tempo's `tracesToProfiles` opens the profile from a span, matching `service.name` to Pyroscope's `service_name`: the profiler is named as the service is in the traces (`tunelad`).
- **The sidecar** uses the `pyroscope` crate with the pprof-rs backend (CPU), started when `PYROSCOPE_SERVER_ADDRESS` is set, with the hostname as the `instance` tag so that scaled replicas aggregate (ADR 0008). It has no span profiles: the Rust SDK cannot tag samples with a span id.
- **Dashboards stay code.** _Profiles_ (service, profile type and replica, a series of the samples and the flame graph); the latency panels of _Services_ and _Identification_, and the slow tables of _Services_ and _Request drill-down_, link to it with the service and the time range.

## Consequences

- The profiler adds a few percent of CPU and some allocation: development only, as is the sampling probability of 1.0.
- A span shorter than the sampling interval may have no profile.
- The SDK's version is pinned by `pyroscope.version` in the root `pom.xml`; the Pyroscope image and the `pyroscope` crate are pinned in the compose file and `Cargo.toml`.
- The stack must be recreated after pulling this change (`docker compose up -d`; Grafana reads the new datasource at start).
