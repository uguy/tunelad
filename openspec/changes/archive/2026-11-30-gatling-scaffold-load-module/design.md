## Context

Root `pom.xml` is an aggregator (modules: `server`); Spring Boot parent 4.2.0, Java 25. Keycloak runs at `localhost:8180` (realm `tunelad`, client `tunelad`, direct access grants enabled, `alice/alice`); the backend at `localhost:8080`. `GET /api/tracks` is public, `GET /api/me` requires authentication.

## Goals / Non-Goals

**Goals:** a runnable Gatling setup, opt-in, with a smoke simulation and a token helper.
**Non-Goals:** realistic scenarios, seeding, CI integration, Grafana.

## Decisions

- **Opt-in via profile**: the root `pom.xml` gets a profile `load` that adds `<module>load</module>`; run `./mvnw -Pload -pl load gatling:test` (or `-Dgatling.simulationClass=...`). Rejected: always listing the module with `skip` flags (it would still resolve dependencies on every build).
- **Versions**: `io.gatling.highcharts:gatling-charts-highcharts` 3.16.1 and `io.gatling:gatling-maven-plugin` 4.22.3 (latest on Maven Central when proposed), as properties in the load pom. The `load` pom keeps the aggregator as parent (shared Java version) but does not inherit Spring-specific plugins.
- **Java 25 check (verified)**: Gatling 3.16.1 with plugin 4.22.3 ran the smoke simulation on JDK 25.0.5 and produced the report; no workaround needed. Original plan: first task of implementation runs the smoke simulation on JDK 25 and records the result here; if the release does not support Java 25, fall back to compiling with `--release` lower or document the required JDK in the README and `mise.toml` is left untouched (decide then, flag to the maintainer).
- **Auth helper**: a plain Java class in `src/test/java` (Gatling convention) doing one blocking `java.net.http.HttpClient` POST to `{keycloak}/realms/tunelad/protocol/openid-connect/token` (`grant_type=password`, `client_id=tunelad`, `client_secret=tunelad-dev-secret` (the client is confidential, secret public in the local realm), `username=alice`, `password=alice`) in the simulation's `before` hook, storing the token in a static used by the request header. Blocking is acceptable: it is load-tool code, not on a WebFlux request path.
- **Settings**: `-Dtunelad.baseUrl` (default `http://localhost:8080`), `-Dtunelad.keycloakUrl` (default `http://localhost:8180`).
- **Smoke simulation**: 1 user, `GET /api/tracks` (200) and `GET /api/me` with the token (200).
- **No REST/OpenAPI change.**

## Risks / Trade-offs

- Token expiry: fine for a smoke run; longer simulations will need refresh (later slice).
- Gatling/Java 25 support unverified until implemented (see above).
