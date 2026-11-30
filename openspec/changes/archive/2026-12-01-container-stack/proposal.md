Issue: #946

# Proposal

## Why

The whole stack can only be run piece by piece: the application runs on the host, the identification sidecar is a single pinned container (`container_name`, published port 8090) and every service is reached on a different `localhost` port. To try Tune Lad the way it would be deployed, and to spread Identification over several sidecars (one analysis at a time each), the application needs an image, a front door and a way to find several sidecar replicas.

## What Changes

- Build the application image with Spring Boot buildpacks (JVM, layered, AOT already processed); replace the leftover `${docker-registry}/demo` image name.
- Add Traefik to `docker-compose.yaml` (Docker provider, labels) serving the application on `tunelad.localhost` and Keycloak on `keycloak.localhost`. The application and Traefik sit behind the compose profile `full`, so `spring-boot:run` on the host keeps working with a plain `docker compose up -d`. Realm redirect URIs and an `application-compose.yml` follow.
- Make the identification sidecar scalable with `--scale`: no `container_name`, no published port, and the tune index downloaded once (init service or baked in) instead of by every replica.
- The application finds the replicas by DNS (a `ServiceInstanceListSupplier` resolving all A records of `identification`) and balances per request with Spring Cloud LoadBalancer, keeping only replicas whose `GET /health` answers `200`.
- The application stays at one replica.
- ADR for the Traefik, `*.localhost` and discovery decisions; README section.
- Not breaking: with the default `tunelad.identification.url`, the application talks to one sidecar as today.

Modules: `identification` (client of the sidecar), `infrastructure` if the load-balancer wiring is shared. No REST API change (the OpenAPI description is unchanged), no UI change.

Proposed PR title: `feat(infrastructure): run the stack in containers behind traefik with a scalable identification sidecar`

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `identification`: the analysis service may run as several replicas; each analysis goes to one healthy replica, and an unhealthy replica is skipped.

## Impact

- `pom.xml`, `server/pom.xml`: image name, Spring Cloud LoadBalancer dependency (release train compatible with Spring Boot 4.2.0 still to verify, see design).
- `server/src/main/java/org/tunelad/identification/internal`: `CadenceSource`/`IdentificationConfig` build the `WebClient` with load balancing; new DNS-based instance supplier and health filter.
- `server/src/main/resources/application-compose.yml` (new), `docker-compose.yaml`, `docker/keycloak/tunelad-realm.json` (redirect URIs, post-logout URIs, web origins for `tunelad.localhost`), `sidecar/identification` (index download once).
- `docs/adr/0008-*.md`, `README.adoc`, `CONTRIBUTING.adoc`, `sidecar/identification/README.md`; `GLOSSARY.md` is untouched unless a term changes (none expected: the sidecar is an implementation detail of **Identification**).

## Out of scope

- Several application replicas (shared sessions, Redis/Valkey and replacing NATS for **Live update** are a later change).
- TLS, real domains, production deployment or orchestrators other than compose.
- Autoscaling and a custom analysis queue. Least-in-flight balancing is a stretch goal only if round-robin proves insufficient.
- Changes to the sidecar's analysis or HTTP API.
