**Where the Time Actually Goes**

Inspecting `.github/workflows/workflow-build.yml`, the Maven/Cargo/frontend configs, and recent GitHub Actions runs (`46860680108` on a PR at **~23m 45s**, and `46714572501` on `main` at **~29m 44s**) shows that the build is slow because **everything runs sequentially in a single `build` job**, **several caches/lifecycles work against each other**, and the **Java test suite starts 35 Spring contexts and 63 containers**.

Here is the real wall-clock breakdown from a typical PR run (`46860680108`, ~23m 45s total):

| Phase / Step | Typical PR Duration | Notes |
| --- | ---: | --- |
| Setup (Java, Rust, Cargo cache, `apt-get ffmpeg`) | ~1m 00s | Spiked to **4m 14s** on `46714572501` during an Ubuntu mirror slowdown |
| Frontend format / lint / check / build + `playwright install` | ~0m 42s | Spiked to **4m 15s** when `--with-deps` hit slow `apt` mirrors |
| Java compile + Surefire (`887` tests / `112` classes) | **8m 30s – 10m 00s** | Starts **35 Spring contexts**, **29 Postgres**, **32 Valkey**, **1 Keycloak** |
| Frontend Vitest (`40` files) | ~0m 15s | Runs browser tests in Chromium + Node tests |
| Server image build (`-Pimage`: `run-image` + `process-aot` + `build-image`) | **~2m 30s** | Includes **~65s wasted** by `spring-boot:build-image` forking the lifecycle |
| Playwright E2E (`252` tests, 2 workers) | ~1m 08s | Mocked API (`page.route`), runs after server packaging |
| Rust sidecar (`cargo-clippy`, `cargo-build`, `cargo-test`, `docker build`) | **~7m 45s** | Runs serially after `server`, even when `sidecar/` did not change |

---

**1. Immediate High-Impact Bugs & Quick Wins (~10–12 min saved)**

**A. `mvn clean` deletes the Cargo cache right after CI restores it (~3–4 min saved)**

- `workflow-build.yml` restores a **716 MB** cache into `sidecar/identification/target` (15–20s), and then runs `./mvnw -B -ntp -Pimage clean verify`.
- `maven-clean-plugin` runs on `tunelad-identification` and immediately deletes `sidecar/identification/target`, forcing `cargo clippy` (46s), `cargo build` (39s), and `cargo test` (197s, with `[profile.test] opt-level = 3`) to recompile every crate from scratch on every single PR.
- **Suggestions:**
  - Drop `clean` in CI (`./mvnw -B -ntp verify` on a fresh runner has nothing stale to clean), or run the Rust sidecar directly with `cargo` in its own CI job using `Swatinem/rust-cache`.
  - Remove the separate `cargo-build` execution from `sidecar/identification/pom.xml` — `cargo clippy --all-targets` and `cargo test` already compile the crate.
  - Cache `sidecar/identification/.cache` so `tests/identify.rs` does not re-download the ~33 MB tune index from the internet on every run.

**B. Stop building Docker images (`-Pimage`) on every PR, and fix the forked lifecycle (~5–6 min saved)**

- Every PR runs `-Pimage` even though the built images are never pushed or executed in CI:
  - `server`: `docker build tunelad-run:ffmpeg` (~15–19s) + `spring-boot:build-image` (~55–74s) + **duplicate forked lifecycle (~65s)**
  - `sidecar/identification`: `docker build` (~181–187s), compiling the entire Rust workspace a **4th time** with `lto = true` and `codegen-units = 1` and zero Docker layer cache.
- **Suggestions:**
  - Remove `-Pimage` from PR verification (or run image builds only on `main` / when `Dockerfile` or packaging config changes).
  - In `server/pom.xml`, replace `<goal>build-image</goal>` with **`<goal>build-image-no-fork</goal>`**. Right now `build-image` forks the Maven lifecycle back to `package`, re-running `webapp format`, `lint`, `check`, `build`, `playwright install`, `testCompile`, `webapp unit tests`, and `process-aot` a second time (~65s wasted).
  - When building the sidecar image in CI, use `docker/build-push-action` (with `cache-from: type=gha` / `cache-to: type=gha,mode=max`) and BuildKit cache mounts (`--mount=type=cache,target=/usr/local/cargo/registry --mount=type=cache,target=/build/target`) in `sidecar/identification/Dockerfile`.

**C. Fix the broken Playwright cache key & slow `apt-get` steps (~15s typical, up to 7m on mirror slowdowns)**

- `workflow-build.yml` line 85 caches Playwright with:
  ```yaml
  key: playwright-${{ runner.os }}-${{ hashFiles('app/package-lock.json') }}
  ```
  `app/package-lock.json` does not exist (`app/` uses `app/bun.lock`), so the key evaluates to `playwright-Linux-` and never invalidates on Playwright upgrades. Change it to `hashFiles('app/bun.lock')`.
- `server/pom.xml`'s `ci` profile runs `playwright install --with-deps chromium`, which invokes `apt-get` for large font packages on every run; similarly, `sudo apt-get install ffmpeg` pulls 60+ codec packages.
  - For `ffmpeg`, download a static binary (or cache it / extract from `mwader/static-ffmpeg:7.1` as `docker/run-image/Dockerfile` already does) — ~2s instead of 15s–4m.
  - For Playwright, run the frontend job inside `mcr.microsoft.com/playwright` (browsers + OS deps preinstalled) or avoid `--with-deps` if the runner image already satisfies headless Chromium.

---

**2. Split CI into Parallel, Path-Filtered Jobs (wall-clock: ~24m → ~3–5m)**

Right now `.github/workflows/workflow-build.yml` has a single `code` path filter and one monolithic `build` job. Because `app/`, `server/`, and `sidecar/identification/` have independent toolchains (Playwright E2E mocks the backend with `page.route`, and Java tests stub the sidecar), they can run **completely in parallel** and only when their paths change:

```text
changes (dorny/paths-filter: server, app, sidecar, docker)
 ├── frontend  (if app/** changed)               ~1m 30s – 2m
 │     setup-bun -> lint + check + build -> vitest -> playwright e2e
 ├── sidecar   (if sidecar/** changed)           ~0m 45s – 1m (with warm rust-cache)
 │     setup-rust + rust-cache + static ffmpeg -> cargo fmt, clippy, test
 ├── server    (if server/** or pom.xml changed) ~2m – 4m (after test optimizations below)
 │     setup-java + maven cache + static ffmpeg -> ./mvnw -pl server -DskipFrontend test
 └── images    (optional: main-only or docker/** changes)
       server build-image-no-fork + sidecar docker buildx (GHA cache)
         │
         ▼
     ci-gate   (needs: [frontend, sidecar, server, ...], if: always())
       single required status check for branch protection
```

Additional cleanup enabled by splitting:
- Add a `-DskipFrontend` property to `frontend-maven-plugin` in `server/pom.xml` so the `server` CI job does not install Bun, build Svelte, or install Playwright.
- Remove the `webapp format` (`prettier --write`) execution from `server/pom.xml` during builds — `webapp lint` already runs `prettier --check` and `eslint`, and mutating source files during a CI build wastes 4–5s and masks formatting errors.

---

**3. Fix the Java Test Suite Bottlenecks (Surefire: ~8.5–10m → ~1.5–3m)**

Once jobs run in parallel, `server` Surefire tests become the critical path. The slowness comes from **three structural issues** rather than just "too many tests":

**A. 35 Spring contexts & 63 Testcontainers in one Maven run**

In `46714572501`, Surefire started **35 Spring contexts** and **63 containers** (`29 × postgres:17`, `32 × valkey/valkey:8-alpine`, `1 × keycloak`, `1 × ryuk`):

1. **Per-context Testcontainers beans:** `PostgresContainerDefinition` and `RedisContainerDefinition` declare `@Bean` container instances. Every time Spring cannot reuse a cached `ApplicationContext`, it spins up a brand-new Postgres + Valkey container and re-runs all Liquibase migrations.
   - **Fix:** Switch PostgreSQL and Valkey to **static singleton containers** started once per JVM (shared across all Spring contexts). Since `AbstractApiTest.@BeforeEach` already truncates all tables, sharing one Postgres and one Valkey container eliminates ~58 container starts and ~28 Liquibase runs (~90–120s saved immediately).
2. **Unnecessary Spring context fragmentation:**
   - **6 `*EventsTest` classes** (`CommentEventsTest`, `FavouriteEventsTest`, `PlaylistEventsTest`, `SetEventsTest`, `TrackEventsTest`, `TuneEventsTest`) each `@Import` a class-specific `Recorder` bean → **6 separate Spring contexts**. Replace with one shared test `EventRecorder` bean inside `TestContainerDefinitions` (or Spring Modulith's `PublishedEvents`) so all 6 reuse the single `AbstractApiTest` context.
   - **`DatabaseSpansTest` and `SessionSpansTest`** `@Import(CollectedSpans.class)` → include `CollectedSpans` in `TestContainerDefinitions` so they share the same context.
   - **`ModularApplicationTests`** is annotated with `@SpringBootTest` + `@Import(TestContainerDefinitions.class)`, even though `ApplicationModules.of(TuneladApplication.class).verify()` is a pure classpath ArchUnit check that needs neither Spring nor Docker. Removing `@SpringBootTest` drops its cost to <1s.
   - **`TuneladApplicationTests`**, **`ModuleTablesTest`**, and **`BrowserSessionSecurityTest`** use `@SpringBootTest` (default `MOCK` webEnvironment), creating a separate context from `AbstractApiTest` (`RANDOM_PORT`). Aligning `webEnvironment` (and dropping the redundant `TuneladApplicationTests`) removes another context.
   - **8 stubbed external-service tests** (`EnrichmentEndToEndTest`, `EnrichmentTuneStoreTest`, `EnrichmentWikipediaEndToEndTest`, `EnrichmentDeclaredBandsTest`, `EnrichmentIrishtuneEndToEndTest`, `IdentificationApiTest`, `TuneDumpImportApiTest`, `AlbumDumpImportApiTest`) each declare unique `@TestPropertySource`, `@DynamicPropertySource`, or `@Import(Stub)` → **8 separate contexts**. Routing them through a single shared static stub HTTP server (configured once in `src/test/resources/application.properties` and reset in `@BeforeEach`) + a shared mutable test `TuneSource` bean lets them all share the primary `AbstractApiTest` context.
   - Also clean up `server/src/test/resources/META-INF/spring.factories`, which references a non-existent class `org.tunelad.config.TestContainersSpringContextCustomizerFactory`.

**B. Uploading 3.2 MB MP3s + running `ffmpeg` waveform decoding in ~176 test calls**

- `AbstractApiTest` tests upload `Knees_Up.mp3` (**3.2 MB**) or `Stephen_Doherty_Patrick_Doocey-Mossy_banks_Ravens_rock.mp3` (**2.4 MB**) ~176 times across tests that only verify playlists, favourites, comments, search, permissions, or metadata.
- Every upload chunks 3.2 MB into Postgres, spawns `ffprobe` for tags and async `ffmpeg` for waveform decoding, and then `AbstractApiTest.@BeforeEach` blocks on:
  ```java
  await().atMost(Duration.ofSeconds(30))
      .until(() -> count("event_publication", "completion_date IS NULL") == 0);
  ```
  forcing the next test to wait for `ffmpeg` to finish decoding a 3-minute MP3.
- **Suggestions:**
  - Add a tiny valid MP3 fixture (~3–5 KB, like the existing 3.4 KB `audio/tune.ogg`) and use it as the default fixture in `AbstractApiTest` for all tests that don't specifically test chunking, file-size limits, or real waveform extraction.
  - Even faster: consider disabling or stubbing `FfmpegPeakExtractor` / `FfprobeMediaTags` by default in API tests that don't test media processing, keeping real `ffmpeg` in `MediaApiTest`, `WaveformTest`, `RenditionTest`, and `TagsApiTest`.

**C. Rebalance test types & isolate the heaviest tests**

Current Java test breakdown (local Surefire timings):
- `AbstractApiTest` (full `@SpringBootTest(RANDOM_PORT)`): **53 classes, 527 tests (285s)**
- Other `@SpringBootTest`: **7 classes, 29 tests (32s)**
- `@ApplicationModuleTest`: **6 classes, 47 tests (23s)**
- Plain unit tests (no Spring): **46 classes, 284 tests (28s)**

That is an inverted pyramid: **63% of Java tests** boot the full HTTP/DB/Redis stack.
- **Separate fast unit tests from integration tests** (Maven Surefire `*Test` vs Failsafe `*IT`, or JUnit `@Tag`):
  - Plain unit tests (46 classes) can run in parallel (`junit.jupiter.execution.parallel.enabled=true`) in a few seconds.
  - `KeycloakIntegrationTest` (**35s** in CI, pulls and starts `quay.io/keycloak/keycloak:26.4.7`) can run in a separate parallel job or only when `account/**`, security config, or `docker/keycloak/**` changes.
- **Shrink hardcoded test timeouts:** Several unit and API tests spend 3–5s each just sleeping on timeouts:
  - `FailedUploadTest.client_aborts_during_the_upload` (`await().during(Duration.ofSeconds(5))` — 5.35s)
  - `CoverFetcherTest.a_slow_server_is_given_up` (4.0s), `ThesessionRecordingSourceTest.a_slow_server_times_out` (4.0s), `IrishtuneSourceTest.a_slow_server_fails_the_lookup` (3.0s), `WikipediaSourceTest` (2 × 3.0s) — injecting short timeouts (e.g., 100–200ms) in these unit tests saves ~20s immediately.
- **Move pure validation/domain scenarios out of `AbstractApiTest`:** For example, `TrackApiTest` (58 tests, 38s) tests many input-validation and filename-truncation rules through full multipart HTTP uploads + DB truncation that could be covered by fast unit or `@WebFluxTest` slice tests, keeping a smaller set of true end-to-end API scenarios.

---

**4. Minor Frontend / E2E Polish (~20–30s saved)**

- In `app/e2e`, `vite preview` logs thousands of `[vite] http proxy error: /api/live AggregateError [ECONNREFUSED]` errors because unmocked background endpoints still proxy to `localhost:8080`. Adding a default catch-all `page.route('/api/**', ...)` in a shared Playwright fixture avoids connection-refused overhead and cleans up CI logs.
- If E2E grows beyond ~1m, Playwright supports trivial matrix sharding (`playwright test --shard=1/2` and `--shard=2/2`), cutting E2E wall-clock in half.

---

**Expected Impact (Recommended Rollout Order)**

| Step | Effort | Expected PR CI Wall-Clock |
| --- | --- | --- |
| Current baseline (`46860680108`) | — | **~23–25 min** (up to 30 min) |
| 1. Split CI into parallel path-filtered jobs (`frontend`, `server`, `sidecar`), drop `-Pimage` on PRs, stop `mvn clean` wiping Cargo cache, fix Playwright cache key + static `ffmpeg` | Low (CI YAML + minor POM tweaks) | **~8–10 min** (backend PRs), **~2 min** (frontend PRs), **~1 min** (sidecar PRs) |
| 2. Singleton Postgres/Valkey containers + collapse 35 Spring contexts to ~4–6 + tiny MP3 fixture in `AbstractApiTest` | Medium (test infra refactor) | **~3–4 min** (backend PRs) |
| 3. Separate `KeycloakIntegrationTest`, shorten unit-test sleep timeouts, split Surefire/Failsafe or parallelize unit tests | Medium | **~2–3 min** across all PR types |