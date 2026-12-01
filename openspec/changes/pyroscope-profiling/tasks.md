# Tasks

## 1. Branch

- [ ] 1.1 Create `feat/pyroscope-profiling` from an up-to-date `main` (after the Tempo streaming PR is merged)

## 2. Pyroscope and the application

- [ ] 2.1 Compose: `pyroscope` service, one-shot `pyroscope-agent` download into a volume, agent via `JAVA_TOOL_OPTIONS` for the `tunelad` service; Grafana datasource `pyroscope` (uid fixed)
- [ ] 2.2 Maven `profiling` profile for `spring-boot:run` (agent jar fetched into `target/`, off by default); check the default build is unchanged
- [ ] 2.3 Span profiles: the OpenTelemetry extension as a `SpanProcessor` bean behind the opt-in; a test finds the profile id on a span; `tracesToProfiles` on the Tempo datasource

## 3. The identification sidecar

- [ ] 3.1 `pyroscope` and `pyroscope_pprofrs` crates, started from `PYROSCOPE_SERVER_ADDRESS` with an `instance` tag; cargo tests for on and off; `cargo fmt` and `cargo clippy -D warnings`
- [ ] 3.2 Compose environment for the sidecar replicas; verify with `--scale identification=3`

## 4. Dashboards

- [ ] 4.1 `profiles.json` (service and profile-type variables, flame graph, profile-type series)
- [ ] 4.2 Profile links from the _Services_, _Request drill-down_ and _Identification_ latency panels; extend the dashboard tests

## 5. Docs

- [ ] 5.1 ADR 0009, CONTRIBUTING, READMEs (how to opt in and read a flame graph)

## 6. Finish

- [ ] 6.1 Run `./mvnw clean verify`
- [ ] 6.2 Update README.adoc features if user-visible
- [ ] 6.3 Open a PR titled `feat(infrastructure): profile the application and the identification sidecar with pyroscope`
