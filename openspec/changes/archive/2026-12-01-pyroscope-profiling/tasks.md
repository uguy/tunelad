# Tasks

## 1. Branch

- [x] 1.1 Create `feat/pyroscope-profiling` from an up-to-date `main` (after the Tempo streaming PR is merged)

## 2. Pyroscope and the application

- [x] 2.1 Compose: `pyroscope` service, the application's Pyroscope address and event, Grafana datasource `pyroscope` (uid fixed)
- [x] 2.2 The Java SDK (`io.pyroscope:agent`) as a dependency, started by `ProfilingConfiguration` from `tunelad.profiling.server-address` and stopped with the context; off by default; test that it is absent without the address
- [x] 2.3 Span profiles: `io.pyroscope:otel` as a `SpanProcessor` bean once the profiler runs; a test finds the profile id on a span (and on its child); `tracesToProfiles` on the Tempo datasource

## 3. The identification sidecar

- [x] 3.1 The `pyroscope` crate, started from `PYROSCOPE_SERVER_ADDRESS` with an `instance` tag; cargo tests for on and off; `cargo fmt` and `cargo clippy -D warnings`
- [x] 3.2 Compose environment for the sidecar replicas (replicas share the application name, `instance` is the hostname)

## 4. Dashboards

- [x] 4.1 `profiles.json` (service, profile-type and replica variables, series, flame graph)
- [x] 4.2 Profile links from the _Services_, _Request drill-down_ and _Identification_ panels; extend `DashboardsTest`

## 5. Docs

- [x] 5.1 ADR 0009 and CONTRIBUTING (how to turn it on and read a flame graph)

## 6. Finish

- [x] 6.1 Run `./mvnw clean verify`
- [x] 6.2 Update README.adoc features if user-visible
- [x] 6.3 Open a PR titled `feat(infrastructure): profile the application and the identification sidecar with pyroscope`
