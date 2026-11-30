# Tasks

## 1. Branch

- [x] 1.1 Create `feat/observability-drilldown` (stacked on `feat/identification-rust`)

## 2. Traces across services

- [x] 2.1 Build the sidecar `WebClient` from Spring Boot's observed builder; keep the request context in the background re-run; test the header
- [x] 2.2 R2DBC and JDBC client spans without bind values; test a repository call produces a PostgreSQL client span
- [x] 2.3 Opt-in browser tracing (`VITE_TRACING_ENDPOINT`), collector CORS; vitest tests for off by default and for the header

## 3. Grafana stack

- [x] 3.1 Tempo metrics generator to Prometheus; datasource service map, trace-to-metrics for both services, exemplars
- [x] 3.2 Dashboards _Services_, _Identification_, _Request drill-down_; data links; fix stale queries; dashboard tests

## 4. Docs

- [x] 4.1 ADR 0007, CONTRIBUTING, FEATURES, app README

## 5. Finish

- [x] 5.1 Full `./mvnw clean verify` ran in the PR's CI (`build` job, passed); PR #943 opened and merged, change archived in a follow-up PR
