## Context

ADR 0008 left the application at one replica: the OIDC login sits in an in-memory `WebSession` and live updates cross
instances through NATS. The `LiveBus` interface (`publish(subject, body)`, `subscribe(pattern, handler)`) already hides
the transport, so only its implementation and the session store change. Spring Boot 4.2, Spring Security 7, Jackson 3.

## Goals / Non-Goals

**Goals:** one shared Redis/Valkey for sessions and live pub/sub; `--scale app=2` keeps a login and delivers live
events across replicas; NATS fully removed.
**Non-Goals:** sticky sessions, clustering/Sentinel/persistence, delivery guarantees (see proposal).

## Decisions

- **Valkey** image in compose (Redis-compatible, open licence); the client stays Spring Data Redis (Lettuce), so
  either server works. Testcontainers uses the same image.
- **Spring Session, reactive** (`@EnableRedisIndexedWebSession` is not needed: plain
  `@EnableRedisWebSession`, no principal index). Serializer: `GenericJackson2JsonRedisSerializer`-style JSON built from
  Jackson 3 with Spring Security's `SecurityJacksonModules` allowlist (`OAuth2ClientJacksonModule`, web/web-server
  modules for the CSRF token and saved request). **No JDK serialization** (project rule). The first task is a spike
  test that round-trips `OAuth2AuthenticationToken`/`OidcUser`, the CSRF token and the saved request; if a type is not
  allowlisted, add a narrow mixin, never a permissive default typing.
- **Session cookie** unchanged (`SESSION`); CSRF cookie stays a browser cookie (`CookieServerCsrfTokenRepository`),
  so it is independent of the instance. Logout invalidates the shared session, so the other replica sees it.
- **`RedisLiveBus`** replaces `NatsLiveBus`: `publish` = `ReactiveRedisTemplate.convertAndSend(channel, body)`
  subscribed fire-and-forget with errors logged once per outage and dropped (best effort, never blocks or fails the
  caller); `subscribe` registers a pattern on a `ReactiveRedisMessageListenerContainer`. The container's
  `receive(PatternTopic)` flux is wrapped with `retryWhen(Retry.backoff(...).maxBackoff(5s))` and `repeat` so it
  re-subscribes after an outage without a restart; verified by `LiveResilienceTest` stopping and restarting the
  container. Fully reactive; no blocking call.
- **Subjects become channels.** `LiveSubjects` keeps its scheme (`tunelad.library.<type>`, `tunelad.account.<key>.<type>`);
  the catch-all pattern becomes `tunelad.*` (Redis glob, `*` crosses dots). Account ids stay base64url-encoded in the
  channel, so the id never needs escaping for glob characters (`* ? [ ] \` are absent from base64url).
- **Properties:** `tunelad.live.nats.url` goes; the standard `spring.data.redis.host/port` apply
  (`localhost:6379` by default, host `valkey` in `application-compose.yml`). `tunelad.live.heartbeat` stays.
- **Traefik:** the `app` service is scalable (no `container_name`, no fixed host port); the router load-balances
  round-robin with no sticky cookie. Requirement is checked manually with `--scale app=2` and in a two-instance test.
- **ADR 0010** records the shared store; ADR 0008's "stays at one replica" consequence is superseded and edited to point to it.
- **Valkey in the OTel stack (extends ADR 0007).**
  - *Traces:* Lettuce's Micrometer tracing/observation (Spring Data Redis observation support) turns each command into
    a client span with `db.system=redis` and `peer.service=valkey`, so Tempo's service graph draws `tunelad → valkey`
    like it does for PostgreSQL. Spike 1.2/1.3 confirms it is on for the reactive client (otherwise a thin
    observation around `RedisLiveBus` calls); keys and values are never recorded (session ids are secrets).
  - *Across replicas:* the pub/sub message is a small internal envelope `{traceparent, body}`; `RedisLiveBus` unwraps
    it and opens the delivery span as a child of the publisher's, so one trace spans both replicas. The browser still
    gets only `{type,id}` (the `live` spec is unchanged).
  - *Metrics:* the collector gets the `redis` receiver (works with Valkey), which needs the contrib distribution
    (`otel/opentelemetry-collector-contrib`, same version) in place of the core image; it feeds the existing metrics
    pipeline to Prometheus. No separate exporter container.
  - *Dashboards:* `services.json` gains a Valkey row (clients, commands/s, memory, hit/miss, keyspace size as the
    session count, command latency from the client spans) and the map shows the node; `live.json` swaps NATS panels
    for Valkey publish rate/failures. Dashboards stay provisioned JSON with fixed uids.
- **Metrics:** `LiveMetrics` keeps its meters, names unchanged; only NATS-specific wording in the Grafana dashboard
  (`live.json`) changes.

## Risks / Trade-offs

- Sessions stored as JSON can break when a Spring Security class changes shape on upgrade → the round-trip test
  guards it; a failure to deserialize is treated as an anonymous session (user logs in again).
- Existing sessions are lost once at deployment (in-memory today).
- Pub/sub loses events while Redis is down or a listener is reconnecting → accepted, the UI refetches on reconnect.
- A bigger collector image (contrib) in the dev stack only.
- No REST change: the OpenAPI description is unchanged.
