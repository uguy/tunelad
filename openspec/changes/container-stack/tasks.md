# Tasks

## 1. Branch and feasibility

- [x] 1.1 Create branch `feat/container-stack` from an up-to-date `main`.
- [x] 1.2 Verify which Spring Cloud release train (LoadBalancer) works with Spring Boot 4.2.0: add the BOM and `spring-cloud-starter-loadbalancer`, and check that `./mvnw -pl server test -Dtest=ModularApplicationTests` passes. Record the outcome (version, or the fallback to an own filter) in design.md.

## 2. Application image

- [x] 2.1 Replace the `demo` image name in `server/pom.xml`/`pom.xml` (`docker-registry`) with a Tune Lad name and configure layered JVM buildpack. Verify `./mvnw -pl server -DskipTests spring-boot:build-image` produces the image and it starts.

## 3. Scalable sidecar

- [x] 3.1 In `docker-compose.yaml`, remove `container_name` and the published port from `identification`; download the tune index once (init service writing the shared volume, replicas mounting it read-only), with a change in `sidecar/identification` if it needs a flag. Verify `docker compose up -d --scale identification=3` starts three healthy replicas with one download; CI job `sidecar` still passes (`cargo fmt`, `clippy -D warnings`, `cargo test`).
- [x] 3.2 Keep the host-run workflow working (documented way to reach one sidecar from `spring-boot:run`). Verify manually.

## 4. Discovery and balancing in the application

- [x] 4.1 Write a failing test, then add the DNS `ServiceInstanceListSupplier` (all A records, non-blocking) and the `/health` filter with short caches; wire `CadenceSource`'s `WebClient` for it when the configured host is a service name, leaving `http://localhost:8090` direct. Verify with a test where three stub servers share one name, each analysis hits one healthy stub, requests spread across all three, an unhealthy stub is skipped, and none healthy gives the existing "service down" failure.
- [x] 4.2 Set the JVM DNS cache TTL and verify calls spread over three real replicas in compose.

## 5. Traefik and the compose profile

- [x] 5.1 Add Traefik and the `full` profile with the application service (labels for `tunelad.localhost`), Keycloak labels for `keycloak.localhost`, `application-compose.yml` (issuer, sidecar URL, NATS, PostgreSQL, OTLP endpoints), and the realm's redirect, post-logout and web-origin URIs. Verify `docker compose --profile full up -d --scale identification=3`: UI on http://tunelad.localhost, login works, uploads identified by all three replicas (check via sidecar logs or Grafana).
- [x] 5.2 Verify a plain `docker compose up -d` plus `spring-boot:run` still works and Playwright e2e is unaffected.

## 6. Documentation

- [x] 6.1 Write `docs/adr/0008-*.md` (Traefik, `*.localhost`, DNS discovery, Spring Cloud decision); add the README and CONTRIBUTING running-locally section and the sidecar README note. Update `GLOSSARY.md` only if a term changed (none expected).

## 7. Verify and open the PR

- [x] 7.1 Run `./mvnw clean verify` and `cd app && bun run format`; fix failures.
- [ ] 7.2 Archive this change on the branch (`/openspec-archive-change`), then push and open the PR titled `feat(infrastructure): run the stack in containers behind traefik with a scalable identification sidecar`, body ending with `Closes #946`.
