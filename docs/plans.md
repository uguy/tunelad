# CI and test-suite performance

This plan tracks performance work against the current workflow and test setup. The original measurements below are historical; use the latest workflow runs before estimating further savings.

## Current baseline

The CI workflow is no longer one sequential job. It uses path-scoped frontend, server, sidecar, image, and E2E jobs, with an aggregate required check.

The latest `main` run checked for this update was GitHub Actions run `47128650125` on 2026-12-03:

| Job | Duration | Result |
| --- | ---: | --- |
| Overall workflow | ~8m 15s | Success |
| Server | ~6m 46s | Success |
| Server image | ~2m 16s | Success |
| Frontend | ~1m 07s | Success |
| Sidecar and frontend E2E | — | Skipped by path filters |

This is a main-push measurement, not a full-path PR baseline: sidecar and E2E were skipped. The older measurements from runs `46860680108` and `46714572501` (about 24–30 minutes, 35 Spring contexts, and 63 containers) describe the pre-refactor workflow and should not be used as current test counts or timing estimates.

## Completed

### CI and build

- Split CI into path-filtered frontend, server, sidecar, image, and E2E jobs, with an aggregate `build` status check.
- Removed `mvn clean` from the CI test path. The sidecar job uses `Swatinem/rust-cache` and caches its tune index; the Maven sidecar configuration no longer runs a redundant `cargo build`.
- Limited image builds to relevant packaging changes and main pushes. The server image uses `build-image-no-fork`; sidecar images use Buildx with GitHub Actions layer caching.
- Corrected the Playwright cache key to use `app/bun.lock`. CI installs ffmpeg through the shared install action rather than `apt-get`.
- Added `-DskipFrontend` for the server CI job and removed the source-mutating frontend format execution from the Maven lifecycle.
- Removed the obsolete Maven `ci` profile override for Playwright. Maven now uses the root `playwright install chromium` default, matching the dedicated CI browser-install steps; the CI server job skips Maven frontend executions.

### Test suite

- PostgreSQL and Valkey containers are shared across test contexts in a JVM.
- Shared API tests now reuse the common event recorder, span collector, and external-service stubs. The previously separate `ModuleTablesIT` and `BrowserSessionSecurityIT` use the API test context; the redundant application smoke test was removed.
- `ModularApplicationTests` performs its Modulith verification without starting Spring. The stale test `spring.factories` file is gone.
- API tests use a 4.3 KB MP3 by default and stub ffmpeg/ffprobe unless media processing is under test.
- Surefire runs test classes concurrently, while Failsafe runs integration tests.

### Frontend E2E

- The shared Playwright fixture returns 404 for unhandled API requests, avoiding accidental proxy requests to the backend.
- CI shards E2E tests across two jobs.

## Possible next steps

These are candidates, not committed targets. Measure each change rather than assuming the historical savings still apply.

The original step 7, aligning the Maven CI profile with the workflow, is complete. Remaining items are renumbered below.

1. **Profile the server job first.** It is the longest job in the latest measured run. Record current test counts, Spring context starts, container starts, and Surefire/Failsafe durations before choosing the next optimization.
2. **Reduce slow test waits where correctness allows.** Review the five-second wait in `FailedUploadIT` and the multi-second slow-server cases in `CoverFetcherTest`, `ThesessionRecordingSourceTest`, and `IrishtuneSourceTest`. Prefer injectable short test timeouts or deterministic synchronization over weakening the behavior each test protects.
3. **Consider isolating Keycloak integration tests.** `KeycloakIntegrationIT` currently runs with the server integration suite. A separate job or narrower path condition could avoid running it for unrelated server changes, while preserving the aggregate required check.
4. **Continue moving pure validation out of full API tests.** Unit tests now cover some controller behavior, but `TrackApiIT` remains a large end-to-end class. Move only scenarios that can be tested reliably at a unit or WebFlux-slice level; retain representative HTTP coverage.
5. **Review remaining large fixture uploads.** The default fixture is small and media processors are stubbed for ordinary API tests, but some tests still use the 2.4 MB `Mossy Banks` fixture. Replace it only where tests do not depend on distinct audio bytes or real media processing.
6. **Benchmark optional Docker cache mounts.** Sidecar image builds already use Buildx layer caching and the Dockerfile separates dependency and source layers. Test explicit Cargo cache mounts only if image-build timings show a remaining bottleneck.
7. **Refresh this baseline after meaningful CI changes.** Include a PR run that exercises frontend E2E and sidecar jobs; report both total wall time and the critical-path job durations.
