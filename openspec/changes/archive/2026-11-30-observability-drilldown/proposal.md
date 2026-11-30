# Proposal

## Why

The application, the identification sidecar and PostgreSQL each export telemetry, but a request's trace stopped at the process boundary: the call to the sidecar started a trace of its own, queries were not spans, the browser was invisible, and Grafana's dashboards could not follow a slow or failed request to the service or the database behind it. Some panels also queried metrics the application does not export.

## What Changes

- One trace per request, from the browser (opt-in build) through the application to the sidecar and PostgreSQL (W3C `traceparent`); the background analysis a re-run starts stays in its request's trace.
- R2DBC and JDBC statements are client spans (`db.system=postgresql`, `peer.service=PostgreSQL`), without bind values.
- Tempo's metrics generator feeds Prometheus with service-graph and span metrics; Grafana's Tempo datasource gets the service map, and trace-to-metrics works for both OTLP services (`job`).
- Dashboards: new _Services_, _Identification_ and _Request drill-down_; data links from latency and error panels to traces and logs; the stale _Requests in flight_ panel replaced; R2DBC query timers added.
- ADR 0007, CONTRIBUTING and FEATURES updated.

Modules: `identification` (the call to the sidecar), `infrastructure` (database spans). REST API: none. UI: opt-in tracing only, off by default. No breaking change.

Proposed PR title: `feat(infrastructure): trace requests from the browser to the sidecar and the database`

## Out of scope

- Production sampling, an authenticated collector or a hosted backend.
- Tracing the third-party calls of Enrichment sources.
- Alerting rules.
- Browser metrics and logs, and the Web Vitals.
