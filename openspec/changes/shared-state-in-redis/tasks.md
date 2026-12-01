## 1. Branch and spikes

- [x] 1.1 Branch `feat/shared-state-in-redis` from an up-to-date `main` (already created; confirm it is rebased on main)
- [x] 1.2 Spike test: `OAuth2AuthenticationToken`/`OidcUser`, the CSRF token and the saved request round-trip as JSON with Jackson 3 and Spring Security's allowlist modules; a stored session, logout and the CSRF cookie work through a Redis Testcontainer
- [x] 1.3 Spike test: the reactive listener container re-subscribes after the Redis container is stopped and restarted
- [x] 1.4 Commit: `test(live): check that sessions and pub/sub survive json and a redis outage`

## 2. Shared sessions

- [x] 2.1 Add Spring Session Data Redis and reactive Spring Data Redis to `server/pom.xml`; add the Valkey Testcontainer (`RedisContainerDefinition`) to `TestContainerDefinitions`
- [x] 2.2 Configure the Redis web session with the JSON serializer (no JDK serialization), in `account`/`infrastructure` configuration
- [x] 2.3 Tests (Testcontainers): login visible from a second application context, logout on one ends it on the other, CSRF token accepted across contexts
- [x] 2.4 Commit: `feat(account): keep web sessions in redis as json`

## 3. Live bus over Redis, NATS removed

- [x] 3.1 Add `RedisLiveBus` (publish, pattern subscribe, retry after outage, one warning per outage); delete `NatsLiveBus`; adapt `LiveSubjects` (`tunelad.*`), `LiveProperties` (drop `nats`), `LiveBridge`/`LiveMetrics` wording
- [x] 3.2 Remove `jnats` from the poms, `NatsContainerDefinition`, and `tunelad.live.nats.url` from `application.yml`/`application-compose.yml`
- [x] 3.3 Update `AbstractLiveTest`, `TwoInstancesTest`, `LiveResilienceTest`, `LivePropertiesTest` and the other live tests to the Redis container
- [x] 3.4 `ModularApplicationTests` still passes
- [x] 3.5 Commit: `feat(live): carry live updates over redis pub/sub instead of nats`

## 4. Compose and docs

- [ ] 4.1 `docker-compose.yaml`: replace `nats` with `valkey`; make `app` scalable (no `container_name`/fixed host port), round-robin without sticky sessions; app depends on valkey
- [ ] 4.2 Check by hand: `docker compose --profile full up -d --scale app=2`, log in, reload several times, raise a live event on one replica and see it on a client of the other
- [ ] 4.3 Update `README.adoc`, `CONTRIBUTING.adoc`, `FEATURES.adoc`, the Grafana `live.json` wording
- [ ] 4.4 New ADR 0010 (shared store: Valkey, JSON sessions, pub/sub, no sticky sessions); edit ADR 0008's "stays at one replica" consequence to point to it
- [ ] 4.5 `GLOSSARY.md`: check that no term changed (none expected; update if one did)
- [ ] 4.6 Commit: `docs(live): document the shared valkey store and scaling the application`

## 5. Monitoring

- [ ] 5.1 Traces: Redis commands are client spans with `db.system=redis`, `peer.service=valkey`, no keys or values; test with an in-memory span exporter that a login and a publish produce them
- [ ] 5.2 Envelope with `traceparent` on the live channel; `RedisLiveBus` continues the trace on delivery; test that publisher and subscriber spans share a trace id across two contexts
- [ ] 5.3 Collector: switch to the contrib image, add the `redis` receiver for `valkey:6379` to the metrics pipeline; check the metrics reach Prometheus
- [ ] 5.4 Dashboards: Valkey row in `services.json`, `live.json` on Valkey instead of NATS; check by hand that the service map shows `tunelad → valkey` with two replicas
- [ ] 5.5 Amend ADR 0007 (or 0010) with the Valkey spans, envelope and receiver
- [ ] 5.6 Commit: `feat(infrastructure): trace and measure valkey in the observability stack`

## 6. Verify and ship

- [ ] 6.1 Run `./mvnw clean verify`
- [ ] 6.2 Open the PR titled `feat(live): share sessions and live updates through redis`, body ending with `Closes #947`
