# Design

## Context

Telemetry reaches Grafana through the OpenTelemetry Collector (traces to Tempo, logs to Loki, metrics to Prometheus); Tempo derives service-graph and span metrics (ADR 0007). The application runs either from `spring-boot:run` on the host (the common development loop) or as a buildpack image in the `full` profile behind Traefik (ADR 0008), where `JAVA_TOOL_OPTIONS` is already used. The identification sidecar is a Rust image that scales with `--scale identification=N` and whose replicas are found by DNS. Dashboards are provisioned JSON under `docker/observability/grafana/provisioning/dashboards` and tested by the existing dashboard tests.

## Goals / Non-Goals

**Goals:**
- Flame graphs for the application and the sidecar in the same Grafana, one command away.
- Wall-clock profiles that reveal blocking on event-loop threads.
- Span to profile navigation for the application.
- Nothing changes for a developer who does not opt in, and nothing reaches the production artifact.

**Non-Goals:**
- Production use, eBPF profiling, span profiles for Rust (see proposal).

## Decisions

1. **Java agent, not eBPF.** The Pyroscope Java agent (async-profiler) gives JVM symbols, wall-clock mode and span tagging; eBPF through Alloy needs a privileged container and loses JVM frames. Rust is profiled by the SDK for the same reason (no privilege, works under Docker Desktop and rootless).
2. **The agent is not a Maven dependency.** It is downloaded into a `pyroscope-agent` volume by a one-shot compose service (same pattern as `identification-index`) and loaded with `-javaagent`. For `spring-boot:run` a Maven profile `profiling` adds `-javaagent` through `jvmArguments`, with the jar fetched by `maven-dependency-plugin` into `target/`; the default build never sees it. Alternative considered: baking it into the image with a buildpack extension: rejected, it would put a dev-only agent in the image.
3. **Configuration by environment variables** (`PYROSCOPE_APPLICATION_NAME=tunelad`, `PYROSCOPE_SERVER_ADDRESS`, `PYROSCOPE_FORMAT=jfr`, profiler events `itimer`, `alloc`, `wall`), so the same agent line serves both run modes. `service_name` matches the OTLP `service.name` (`server`, `identification`) so that Grafana's service selector and the trace-to-profile mapping use one name.
4. **Span profiles.** The Pyroscope OpenTelemetry extension is registered as a `SpanProcessor` bean, which Spring Boot adds to the OpenTelemetry SDK behind the Micrometer tracing bridge. The Tempo datasource gets `tracesToProfiles` with the `service.name` tag mapped to the `service_name` label and the CPU profile type. Wall-clock profiling is on non-blocking threads whose spans change quickly; the span link is documented as best for CPU.
5. **Sidecar.** The `pyroscope` crate with the `pyroscope_pprofrs` backend starts in `main` when `PYROSCOPE_SERVER_ADDRESS` is set; tags `instance=<hostname>`. Profiling runs on its own thread, so no async code is blocked. The Dockerfile needs no new system package.
6. **Pyroscope container.** `grafana/pyroscope` single binary, ephemeral storage, port 4040 published for its own UI; on the same compose network as Grafana (`http://pyroscope:4040`). Like Tempo and Loki it lives in the default profile, so `docker compose up -d` includes it.
7. **Dashboards.** A new `profiles.json` with a service variable and a profile-type variable, one flame graph panel and a profile-type time series; links from the latency panels use Grafana data links carrying `${__url_time_range}` and the service. Existing panels are edited, not rebuilt.
8. **Reactive rule.** No application code runs on a request path: the extension runs in the span processor on the thread that ends the span and only reads the span id, which is cheap, and it is registered only with the profiling opt-in.

## Risks / Trade-offs

- The Spring Boot to OpenTelemetry SDK span processor path is assumed from Boot's auto-configuration; the first task group verifies it with a test that finds the profile id on a span, and drops span profiles (keeping everything else) if it does not hold.
- Exact agent variable names and the wall-clock option vary between agent versions; they are pinned and checked against the docs at implementation time.
- Wall-clock sampling adds overhead; acceptable for development, and the default interval is kept.
- Allocation profiles cost more; kept on only for the application.
- One more container and a larger memory footprint of the local stack; ephemeral, so profiles are lost on restart, as are traces.
