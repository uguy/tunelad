---
status: accepted
---

# Sessions and live updates go through one shared Valkey

ADR 0008 left the application at one replica: the OIDC login lived in an in-memory `WebSession`, and live updates crossed instances through a NATS container that nothing else used. One Redis-compatible store now carries both, so that `docker compose --profile full up -d --scale tunelad=2` keeps a login and delivers live events across replicas, and NATS is gone.

## Decisions

- **Valkey, through Spring Data Redis (Lettuce).** The compose service runs `valkey/valkey:8-alpine` (open licence, Redis protocol); the client only speaks Redis, so any Redis-compatible server works. Nothing is persisted. Connection settings are the standard `spring.data.redis.*` properties (host `valkey` in the `compose` profile).
- **Spring Session, reactive, in Valkey.** `@EnableRedisWebSession` keeps the `WebSession` (OIDC login included) under the same `SESSION` cookie as before; there is no principal index. The CSRF token stays in a browser cookie, so it does not depend on the instance, and logout invalidates the shared session for every replica.
- **Sessions are JSON, never JDK serialization.** The serializer is built from Jackson 3 with Spring Security's allowlist modules (`SecurityJacksonModules`), with no permissive default typing. The one addition is a narrow `allowIfSubType("java.util.ImmutableCollections$")` in `SessionConfig`, because ID token claims can be immutable JDK collections (`List.of`) that Spring Security's own list leaves out. A session that cannot be deserialized is treated as anonymous: the user logs in again. Tests round-trip the authentication, the CSRF token and the saved request.
- **Live pub/sub is best effort.** `RedisLiveBus` publishes on channels named like the former NATS subjects (`tunelad.library.<type>`, `tunelad.account.<key>.<type>`) and subscribes by pattern (`tunelad.*`) on a reactive listener container that re-subscribes after an outage without a restart. Publishing never blocks or fails the caller; a failure is logged once per outage and the event dropped. The `live` requirements are unchanged.
- **Round-robin, no sticky sessions.** The application service has no `container_name` and no host port; Traefik reaches the replicas on the compose network and balances them round-robin without a sticky cookie, since any replica can read the session.

## Consequences

- Existing sessions are lost once at deployment (they were in memory), and again whenever Valkey restarts: users log in again.
- While Valkey is down nobody new can log in or keep a session, and pub/sub drops events until the listener is back; the UI refetches when its live connection resumes.
- A change in the shape of a Spring Security class on upgrade can make stored sessions unreadable; the round-trip test guards it.
- Valkey is a single instance with no persistence, clustering or authentication: enough for development, to be revisited for production.
- Only the application and the sidecar scale; Valkey is one more service of the stack.
