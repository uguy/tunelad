---
status: accepted
---

# One trace follows a request from the browser to the sidecar and the database

A request to Tune Lad can cross four processes: the browser, the application, the identification sidecar and PostgreSQL. Each already exported its own telemetry (the application and the sidecar over OTLP, ADR 0006), but the traces stopped at the process boundary and Grafana could not say which service called which. Now one trace follows the request, and Grafana is set up to drill down from it.

## Decisions

- **W3C `traceparent` end to end.** The browser sends it to the application's own origin only, the application sends it to the sidecar, and the sidecar continues it. The application builds its `WebClient` for the sidecar from Spring Boot's observed `WebClient.Builder` (`spring-boot-starter-webclient`), not from `WebClient.builder()`. The background analysis started by `POST /api/tracks/{id}/identification` keeps the request's Reactor context so that its spans stay in the request's trace.
- **The browser is traced only when the UI is built for it.** `VITE_TRACING_ENDPOINT` (the collector's OTLP/HTTP address, `http://localhost:4318` locally) turns on the OpenTelemetry web SDK with the fetch instrumentation (`app/src/lib/tracing.ts`). The layout tests the variable at build time, so a normal build contains none of the SDK and the Playwright tests are unaffected. The collector allows the dev origins (`localhost:5173` and `:8080`) through CORS.
- **The database is a client span.** R2DBC statements use Spring Boot's R2DBC observation (`r2dbc-proxy`) and JDBC ones (Liquibase, the event publication registry) `datasource-micrometer-spring-boot`. Both name the callee `peer.service`; `R2dbcQueryConvention` adds `db.system=postgresql` and keeps the pool thread out of the metric labels. Bind values are never recorded (`management.observations.r2dbc.include-parameter-values` stays false): the span carries the SQL with its placeholders.
- **Valkey is a client span too.** Lettuce's Micrometer tracing (`ValkeyTracing`, in place of Spring Boot's `LettuceObservationAutoConfiguration`, which names the callee `Redis`) makes each command of the session store and of live pub/sub a client span with `db.system=redis` and `peer.service=valkey`; neither keys nor values are recorded, since a session id is a secret. `RedisLiveBus` puts each live event in a small internal envelope, `{traceparent, body}` (the browsers still get only `{type,id}`), and wraps publishing and delivery in a producer and a consumer span, so that a delivery on one replica is a child of the publication on another; a message that is not an envelope is delivered as it is. The collector is the contrib image (0.165.0) for its `redis` receiver, which reads Valkey's `INFO` every 10 s in a pipeline of its own that names the service `valkey`; the _Services_ and _Live_ dashboards have a Valkey row.
- **Tempo derives the service graph and the span metrics** (`metrics_generator`) and remote-writes them to Prometheus, which therefore runs with `--web.enable-remote-write-receiver`. Grafana's Tempo datasource points its service map at Prometheus. The database shows as a node of the map because its client spans carry `peer.service`.
- **`job` is the common label of the metrics.** Prometheus's OTLP receiver turns `service.name` into `job` for both services; only the application also tags `application` (a Micrometer tag), and the sidecar's OpenTelemetry metrics have none. The Tempo datasource therefore maps `service.name` to `job`, the Identification dashboard filters on `job="identification"`, and the application's dashboards keep their `application` variable.
- **Dashboards stay code.** Provisioned JSON with fixed uids: _Services_ (service map, rate, errors and duration per service and for the database), _Identification_, and _Request drill-down_ (slow and failed traces, those that reached the sidecar or the database, as TraceQL tables). Latency and error panels carry data links into Tempo's traces or Loki's logs for the same service and time range.

## Consequences

- Every query is now a span: with the sampling probability at 1.0 (development only) the traces of a busy page are large. A production setup would sample, and would want the browser's endpoint behind an authenticated collector.
- The SDK for the browser is deprecated in places (the fetch instrumentation is moving to `opentelemetry-browser`); only `app/src/lib/tracing.ts` depends on it.
- `datasource-micrometer-spring-boot` is not managed by Spring Boot and was built against Boot 4.1; it is pinned by `datasource-micrometer.version` in the root `pom.xml`.
- The contrib collector image is larger than the core one; it is only used for the `redis` receiver.
- The compose stack must be recreated after pulling this change (`docker compose up -d` for Prometheus, `docker compose restart tempo otel-collector grafana` for the configurations they read at start).
