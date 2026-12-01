Issue: #947

## Why

The application is stuck at one replica (ADR 0008): the OIDC login lives in an in-memory `WebSession`, and live updates
travel through a NATS container that nothing else uses. Moving both to one shared Redis-compatible store lets
`--scale app=2` work, and removes a service and a client library.

## What Changes

- Spring Session (reactive) on Redis or Valkey holds the `WebSession`, including the OIDC login. Sessions are
  serialized as JSON with Jackson and Spring Security's allowlist modules; **no JDK serialization**.
- A `LiveBus` over Spring Data Redis pub/sub (`ReactiveRedisTemplate` and a reactive listener container) replaces
  `NatsLiveBus`. The `live` requirements do not change: best effort, delivery resumes after an outage without a restart.
- **Removed**: the NATS compose service, the `jnats` dependency and `tunelad.live.nats.url` (replaced by the standard
  Redis connection properties).
- The compose stack gains a Redis/Valkey service; Traefik balances the application round-robin, without sticky sessions.
- Valkey joins the observability stack (ADR 0007): the application's Redis commands (sessions, pub/sub) are client spans
  that name Valkey as `peer.service`, so it is a node of the Tempo service map; the OpenTelemetry collector scrapes
  Valkey's own metrics; the _Services_ and _Live_ dashboards gain Valkey panels, and the NATS wording goes.
- Live tests (`AbstractLiveTest`, `TwoInstancesTest`, `LiveResilienceTest`) run against a Redis Testcontainer.
- README, CONTRIBUTING, FEATURES.adoc, the Grafana live dashboard and ADR 0008 are updated (it says the application
  stays at one replica until this lands).
- Verified first, as spikes with tests: the stored `OAuth2AuthenticationToken` and `OidcUser` round-trip as JSON on
  Security 7 and Jackson 3, including logout and the CSRF cookie; the reactive listener re-subscribes after a Redis outage.

No REST API change, no UI change. Not breaking for users: existing sessions are lost once at deployment.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `account`: a login survives across application instances.
- `infrastructure`: the application can run as several replicas behind Traefik; Valkey and the application's calls to it are observable (service map, metrics, dashboards).

(`live` keeps its requirements: "Events cross application instances" and "best effort" already describe the behaviour.)

## Impact

- Modulith modules: `live` (bus, properties, subjects, metrics), `account` and `infrastructure` (session configuration).
- Dependencies: remove `io.nats:jnats`; add Spring Session Data Redis and Spring Data Redis reactive (Lettuce).
- `docker/observability/otel-collector.yml` (Redis receiver; contrib collector image), `services.json`, `live.json` (and `jvm.json` if it shows connection pools).
- `docker-compose.yaml`, `application.yml`, `application-compose.yml`, `pom.xml`, `server/pom.xml`, test container definitions.
- Docs: `README.adoc`, `CONTRIBUTING.adoc`, `FEATURES.adoc`, ADR 0008 (and a new ADR for the shared store), `GLOSSARY.md` only if a term changes (none expected).

## Out of scope

- Sticky sessions, Redis clustering/Sentinel/persistence, TLS or authentication of the Redis connection.
- Delivery guarantees, replay or streams for live events (still fire-and-forget pub/sub).
- Scaling anything other than the application (the sidecar already scales).
- Any REST API or UI change.
- Logs of Valkey itself in Loki and profiling of Valkey (it is not a JVM; Pyroscope stays on the application and sidecar).

## Pull request

Title: `feat(live): share sessions and live updates through redis`
