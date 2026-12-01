# Design

## Context

Telemetry reaches Grafana through the OpenTelemetry Collector (traces to Tempo, logs to Loki, metrics to Prometheus); Tempo derives service-graph and span metrics (ADR 0007). The application runs either from `spring-boot:run` on the host (the common development loop) or as a buildpack image in the `full` profile behind Traefik (ADR 0008). The identification sidecar is a Rust image that scales with `--scale identification=N` and whose replicas are found by DNS. Dashboards are provisioned JSON under `docker/observability/grafana/provisioning/dashboards` and tested by `DashboardsTest`.

## Goals / Non-Goals

**Goals:**
- Flame graphs for the application and the sidecar in the same Grafana, one command away.
- Wall-clock profiles that reveal blocking on event-loop threads.
- Span to profile navigation for the application.
- Nothing changes for a developer who does not opt in.

**Non-Goals:**
- Production use, eBPF profiling, span profiles for Rust (see proposal).

## Decisions

1. **In-process profilers, not eBPF.** The Pyroscope Java SDK (async-profiler) gives JVM symbols, wall-clock mode and span tagging; eBPF through Alloy needs a privileged container and loses JVM frames. Rust is profiled by its crate for the same reason (no privilege, works under Docker Desktop and rootless).
2. **The Java SDK is a dependency, not a `-javaagent`.** `io.pyroscope:agent` (the agent's own jar, used as a library) and `io.pyroscope:otel` are ordinary dependencies of the server; `ProfilingConfiguration` starts the profiler when `tunelad.profiling.server-address` is set and stops it with the context. There is nothing to download or attach, and `spring-boot:run` and the container behave alike (an environment variable in each). Cost: the jar carries async-profiler's native libraries (about 5 MB) inactive in every run. Alternatives considered: the `-javaagent` with a download volume and a Maven profile (more moving parts, two ways to run), and a Maven profile that packages the SDK only on demand (the image would need a special build).
3. **One event at a time.** The profiler runs `itimer` (CPU time) with allocation sampling, or `wall` (elapsed time, blocked threads included); `tunelad.profiling.event` chooses, `itimer` by default. Wall-clock profiles carry the profile type `wall:wall:nanoseconds:wall:nanoseconds` and the label `jfr_event=wall`. Running both at once was not found to be supported by the SDK.
4. **Named as the service.** The profiler's application name is the OpenTelemetry `service.name` (`tunelad`, from `management.opentelemetry.resource-attributes.service.name`), so Pyroscope's `service_name` label matches the traces and the metrics' `job`; the sidecar uses `OTEL_SERVICE_NAME` (`identification`).
5. **Span profiles.** `PyroscopeOtelSpanProcessor` is a `SpanProcessor` bean; Spring Boot's `OpenTelemetryTracingAutoConfiguration` takes every `SpanProcessor` bean (checked in `spring-boot-micrometer-tracing-opentelemetry` 4.1) into its tracer provider, behind the Micrometer bridge. It is registered after the profiler starts and only when profiling is on. The Tempo datasource gets `tracesToProfiles` (service name to `service_name`, the CPU profile type). Every span is tagged, not only the root, and short spans may hold no sample.
6. **Sidecar.** The `pyroscope` crate (`backend-pprof-rs`, rustls like the rest of the service) starts in `main` when `PYROSCOPE_SERVER_ADDRESS` is set, with `instance=<hostname>`; the agent runs on its own thread, so no async code is blocked. A profiler that cannot start is a warning, never fatal.
7. **Pyroscope container.** `grafana/pyroscope` single binary, ephemeral storage, port 4040 published; in the default compose profile, like Tempo and Loki.
8. **Dashboards.** `profiles.json` with service, profile-type and replica (regex) variables, a series of the samples and the flame graph; the profile types are fixed options (CPU, wall-clock, allocated bytes and objects) because the Pyroscope datasource's variable queries are not provisioned by id. Existing panels get `links` to it with `var-service` and `${__url_time_range}`.
9. **Reactive rule.** No application code runs on a request path: the processor only reads the span id and sets a label on the thread when a span starts and ends, and exists only when profiling is on.

## Risks / Trade-offs

- Whether the sampling reaches a span's profile end to end (Tempo's _profile_ link) was checked as far as the labels (`span_name` is a label of the application's profiles) and Grafana's configuration; opening a profile from a span is for the developer to confirm in the UI.
- The SDK cannot profile CPU and wall-clock at once; switching needs a restart.
- Wall-clock sampling adds overhead; acceptable for development.
- Pyroscope's version of the `agent` is not aligned with `otel`'s own dependency (2.6.0); the newer one is used (`otel`'s is excluded).
- One more container and some memory in the local stack; ephemeral, so profiles are lost on restart, as are traces.
