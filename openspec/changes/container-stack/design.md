# Design

## Context

See proposal.md. Today `CadenceSource` builds a `WebClient` from the observed `WebClient.Builder` with a fixed `tunelad.identification.url` (`http://localhost:8090`, ADR 0006/0007). The sidecar analyses one recording at a time on one blocking thread, answers `GET /health` meanwhile, and downloads its 33 MB tune index into `/data` on first start. Keycloak's issuer is `http://localhost:8180/realms/tunelad`, which a container cannot reach as `localhost`. The root `pom.xml` imports no Spring Cloud BOM. Spring Boot is 4.2.0.

## Goals / Non-Goals

**Goals:**
- `docker compose --profile full up -d --scale identification=3` serves the UI on http://tunelad.localhost, login works, uploads are identified by all three replicas.
- A plain `docker compose up -d` and `spring-boot:run` on the host keep working unchanged.

**Non-Goals:**
- Scaling the application (in-memory WebSession and NATS-based live bus come later).
- Putting Traefik in the application-to-sidecar path.

## Decisions

- **Buildpacks for the image.** `spring-boot:build-image` with a `tunelad:${project.version}` style name, layered JVM image. AOT is already processed by `process-aot`. Alternative: a hand-written Dockerfile; rejected, buildpacks are the idiomatic Boot path and what the project wants to learn.
- **Traefik with the Docker provider and labels**, not a static file: services declare their own routes. `*.localhost` resolves to loopback in browsers (RFC 6761) with no `/etc/hosts` entry. Keycloak is on `keycloak.localhost` so that one issuer URL works from the browser and from the application container (both through Traefik; containers get a network alias `keycloak.localhost` on Traefik). The realm gains the `tunelad.localhost` redirect, post-logout and web-origin entries; `application-compose.yml` sets the issuer and `tunelad.identification.url`.
- **Compose profile `full`** on the application and Traefik only; the backing services have no profile.
- **Scalable sidecar.** Drop `container_name` and the published `8090` port (the host-run application then needs the sidecar reachable some other way: keep a documented override, e.g. `docker-compose.override` publishing a port for single-replica use, or run the sidecar via `cargo run`; to be fixed in implementation and verified against `spring-boot:run` + `docker compose up -d`). The tune index is downloaded once by a one-shot init service (same image, `--download-index`-style entrypoint or a flag) into the shared volume; replicas start with the index present and mount it read-only. Alternative: bake the index into the image; rejected for now because it makes the image 33 MB heavier per rebuild and ties it to a snapshot of the index.
- **Discovery by DNS, balancing in the client.** A `ServiceInstanceListSupplier` resolves all A records of `identification` (reactive resolution, no blocking `InetAddress` call on a request path; `Mono.fromCallable(...).subscribeOn(boundedElastic)` if the JDK resolver is used) and a health-check filter keeps instances answering `200` on `GET /health` (Spring Cloud's `HealthCheckServiceInstanceListSupplier`, pointed at `/health`). Spring Cloud LoadBalancer picks round-robin per request. Only active when the configured URL's host is a logical service name (`lb://`-style or a property), so the default `http://localhost:8090` stays direct.
- **DNS caching.** Docker's embedded DNS returns all replica addresses in rotating order. JVM `networkaddress.cache.ttl` (default 30 s, infinite with a security manager) and Spring Cloud's own cache would pin the list: set a short JVM TTL and a short supplier cache, and verify that calls spread over three replicas.
- **Spring Cloud version (verify first).** Oakwood (2025.1.x) supports Boot 4.0 and 4.1; Paddington (2026.0) targets 4.2 but may only be a milestone/RC. Verified in task 1.2: Paddington 2026.0.0 (Spring Cloud LoadBalancer 5.1.0) is released and `ModularApplicationTests` passes with Boot 4.2.0, so `spring-cloud-dependencies:2026.0.0` is imported. Had none worked, the fallback would have been: implement the small round-robin + health filter ourselves on `WebClient` (a `ExchangeFilterFunction`), keeping the same behaviour; the spec does not depend on the library.
- **ADR 0008** records Traefik, `*.localhost` and DNS discovery with client-side balancing, and the Spring Cloud decision.
- **Stretch: least-in-flight.** The sidecar runs one analysis at a time, so round-robin can queue behind a busy replica. Only if time allows, with a counter of in-flight requests per instance.

## Risks / Trade-offs

- Spring Cloud not yet released for Boot 4.2 → verify first; fall back to an own filter.
- DNS/JVM cache pins one replica → short TTLs, verified with three replicas.
- Round-robin may send a request to a busy replica (one analysis at a time) → accepted; least-in-flight is the stretch.
- `*.localhost` is not resolved by every tool (curl does, some resolvers do not) → document it.
- Removing the published sidecar port breaks the host-run workflow → keep a documented path (see Decisions).
- Realm file now trusts `tunelad.localhost` redirects; it is already local-development only.

## Migration Plan

Pull, `docker compose up -d` (recreates the sidecar without its `container_name`; the old `identification-data` volume still holds the index). Rollback: revert the commit; no data migration.
