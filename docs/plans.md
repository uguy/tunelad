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

## Explore assistant evaluation (2026-12-10)

Measured for task 10.1 of `add-explore-generative-ui`, next to the spike's numbers in design D9 (about 22 tokens/s generation, about 245 tokens/s cold prompt processing, first token about 0.5 s warm, 6 to 20 s per warm answer; 9 of 12 spike runs parsed cleanly). The spike ran six Questions on fixtures; this run uses the committed prompt (`server/src/main/resources/explore/prompt.txt`, about 10.7k characters) and the real parser.

**Setup.** `cd app && bun run eval:explore` (`app/scripts/explore-eval/run.ts`, Questions in `questions.json`, 28 Questions: 19 that expect queries from `tools.json`, 1 open, 8 text-only) sends each Question 3 times (84 runs) to the llama.cpp sidecar (Qwen4-35B-A3B Q4_K_M, one slot, 16k context) exactly as `OpenAiModelClient` does (streamed, thinking off, `max_tokens` 2000, temperature 0.2, system prompt then the Question). Each program is judged with the app's own `judge` (`answer.ts`, the real `createParser` and library); on errors one repair round with the `ModelMessages` repair turn runs. The full report is `app/scripts/explore-eval/results/results.md` (raw runs in `results.json`).

| Measure | Result |
| --- | --- |
| Parse-valid at the first attempt | 100% (84/84) |
| Needed a repair round / repaired | 0 / 0 (the repair path was not exercised) |
| Full failures, partial renders, blank, transport errors | 0, 0, 0, 0 |
| Parse errors | none |
| Expected queries used / expected arguments matched (57 query runs) | 100% / 100% |
| Unknown query names, invalid arguments (69 queries) | 0, 0 |
| Text-only Questions that wrote a Query (24 runs) | 0 |
| Runs with a figure the model wrote itself | 8% (7/84), all in text-only definitions (below) |
| First token, warm (83 runs) | median 0.4 s, p90 0.5 s, max 0.6 s |
| Total, warm (83 runs) | median 7.8 s, p90 11.6 s, max 14.5 s (median 161 generated tokens, max 289) |
| First token and total, "cold" (1 run) | 0.3 s and 7.3 s |

The "cold" run is not a cold start: the sidecar had already served the same prompt prefix a few minutes earlier (a smoke run), so its cache was warm. The spike's cold figure (about 22 s for the prompt alone, 245 tokens/s) still stands and was not re-measured; a cold measurement needs a sidecar restart, which this task did not do.

**Findings.**
- Catalogue answers are solid: every query Question used the expected queries with the expected arguments (limits 3, 5, 10 and 20, `danceType` for jigs, reels, hornpipes and slides), none with an invented name or argument, and none wrote a literal figure into Text or Stat. The vague "Compare jigs and reels" now gets a valid Dashboard (3/3), where the spike saw a static table written from general knowledge.
- The "no figure in text" rule leaks on definitions: 7 of 15 runs of the definition Questions ("What is a slip jig?", "difference between a jig and a hornpipe", "Is a polka faster than a jig?") wrote time signatures (6/8, 9/8, 4/4) and similar digits, against the prompt rule "without digits". They are music facts, not catalogue figures, but they break the rule as written and the checker cannot tell the two apart. Either relax the rule to catalogue figures only, or reinforce it; not tuned here.
- Off-topic and no-query Questions ("Who plays the fastest?", "Which Artist has recorded the most reels?", the weather) answered with a text, no query and no digits in 3/3 runs each.
- The repair round and the judging of partial programs were never triggered by the model on these 84 runs, so their cost (one more generation, about 8 s) is estimated, not measured; the unit tests in `answer.test.ts` remain the coverage for those paths.
- Time: a warm answer takes about 8 s and up to 15 s (two-query overviews and "Compare" take 10 to 14 s), consistent with the spike. At concurrency 1 a Question waits behind the others: 50 to 100 Accounts asking in the same minute will queue for minutes.
- Limits of the measure: one deployment and one temperature (0.2), 3 runs per Question, English Questions only, the invented-figure check looks at literal numbers in Text, Stat and Heading only, and the Dashboards were not evaluated with real catalogue data.
