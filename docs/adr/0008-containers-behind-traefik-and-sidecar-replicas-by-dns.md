---
status: accepted
---

# The stack runs in containers behind Traefik, and the application finds sidecar replicas by DNS

Until now the application ran on the host, the identification sidecar was one container with a fixed name and port, and every service sat on its own `localhost` port. To run Tune Lad the way it would be deployed, and to spread Identification over several sidecars (each analyses one recording at a time, ADR 0006), the application gets an image, a front door and a way to find several replicas.

## Decisions

- **The application image comes from Spring Boot's buildpacks** (`spring-boot:build-image`, layered JVM, AOT already processed), named `tunelad:<version>`. The buildpack's memory calculator leaves Netty 10 MB of direct memory, too little for uploads: the compose service sets `-XX:MaxDirectMemorySize=256M`. The buildpack's tiny stack has no ffmpeg, which waveforms and renditions need: the `image` profile builds a run image (`docker/run-image/Dockerfile`: the tiny run image plus static `ffmpeg` and `ffprobe` binaries) and `build-image` uses it as `runImage`.
- **Traefik with the Docker provider** serves `tunelad.localhost` and `keycloak.localhost`; services declare their routes with labels. Traefik and the application sit behind the compose profile `full`, so `docker compose up -d` and `spring-boot:run` on the host work as before.
- **Traefik keeps the trace (ADR 0007).** It forwards the browser's `traceparent` untouched and, with OTLP tracing on, continues the trace with its own `traefik` spans, so the application's spans become their children and the service map shows the hop. The collector allows `http://tunelad.localhost` as a CORS origin for the browser's own spans. Checked by sending a request with a known trace id through Traefik: one trace holds the `traefik` and `tunelad` spans.
- **`*.localhost` names, one issuer.** Browsers resolve `*.localhost` to the loopback address without any configuration, so the same URL, `http://keycloak.localhost/realms/tunelad`, is the issuer for the browser and for the application. Keycloak builds the issuer from the forwarded host (`KC_PROXY_HEADERS=xforwarded`), so its direct port 8180 keeps working for the host-run application. Reactor Netty resolves `*.localhost` to the container's own loopback whatever Docker's DNS says, so the application container maps both names to the host gateway (`extra_hosts: host-gateway`), where Traefik publishes port 80.
- **The sidecar scales with `--scale`.** No `container_name`; each replica publishes a host port from `8090-8099` so that the first one stays on `localhost:8090` for the host-run application. A one-shot service downloads the tune index once into the shared volume (`identification --download-index`), and the replicas mount it read-only.
- **Discovery by DNS, balancing in the client.** `tunelad.identification.url=lb://identification:8090` makes the application resolve all A records of `identification` (Docker's DNS answers one per replica), keep the replicas whose `GET /health` answers 200, and pick one per request with Spring Cloud LoadBalancer. The JVM's DNS cache is shortened to 5 s so that replicas that come and go are noticed. Traefik is not in this path: it would balance connections, not analyses, and could not tell a busy replica from a free one. The default `http://localhost:8090` is a direct call with no load balancer.
- **Spring Cloud 2026.0.0 (Paddington)** is the release train for Spring Boot 4.2; only `spring-cloud-starter-loadbalancer` is used.

## Consequences

- The round-robin is only roughly even (the health-checked list can come back in another order after each refresh), and a replica busy with a long analysis still receives requests, which wait on its single analysis thread. A least-in-flight choice would fix that; it is not done.
- The application itself scales too, once its sessions and live updates are shared: see ADR 0010.
- `*.localhost` is resolved by browsers and by most tools, not by every resolver; `curl` and the JDK do.
- The realm accepts `http://tunelad.localhost/*` redirects, still for local development only.
