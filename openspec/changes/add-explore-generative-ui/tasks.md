# Tasks

## 1. Branch and glossary

- [x] 1.1 Create branch `feat/explore-generative-ui` from an up-to-date `main`; verify with `git branch --show-current` and a clean `git status`
- [x] 1.2 Add **Dashboard** and **Question** to `GLOSSARY.md` (with terms to avoid), and write `docs/adr/0013-explore-inference-placement.md` as a draft covering local versus hosted inference, what data may leave the server, and that Questions, the queue and the cache live in the shared Valkey of ADR 0010 (no new service); verify both read consistently with the specs and commit as `docs(explore): define dashboards and questions`

## 2. Statistics ports in `tune`, `set`, `track` (design D2)

- [ ] 2.1 Add `TuneStatistics` (count by Dance type, keys distribution, Tune lookup by name) in `tune`, its `internal/db` implementation and a plain-object unit test for the ranking and capping rules; verify with `./mvnw -o verify -pl server -DskipFrontend -Dtest=NoSuch -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=TuneStatisticsIT -Dfailsafe.failIfNoSpecifiedTests=false`
- [ ] 2.2 Add `SetStatistics` (most played Tunes, Tune pairs, Sets containing given Tunes, Sets built from a Repertoire) in `set` with an IT covering the pair-counting scenario of the dashboards spec; verify the IT passes
- [ ] 2.3 Add `TrackStatistics` (Artists by Track count, Tracks added per month or year) in `track` with an IT; verify it passes, then run `ModularApplicationTests` and confirm the module boundaries still hold. Commit the three ports as `feat(tune): publish statistics ports` (one commit per module if preferred)

## 3. `explore` module: tools and Dashboards, no model (specs: dashboards)

- [ ] 3.1 Create the `explore` module (`package-info.java` with the allowed dependencies of design D1), the `ExploreQuery` registry with typed arguments and `QueryResult`, and unit tests for argument validation and the 50-row cap with the outbound ports mocked; verify `./mvnw -o verify -pl server -DskipFrontend -Dtest='Explore*Test'` passes
- [ ] 3.2 Implement the six Dashboards as fixed layouts over the registry, plus the layout tree types and the whole-tree validator (known components and props, refs resolved, text length); unit-test valid and malformed trees; verify the tests pass
- [ ] 3.3 Add `GET /api/explore/dashboards` and `/{id}` with the feature flag (404 when off), authentication, and the OpenAPI update; add an `*IT` covering the flag, 401, the Dance type and pair scenarios, 404 for an unknown id, and that no private list is exposed; verify the IT passes and the OpenAPI description lists the resources. Commit as `feat(explore): serve statistics dashboards`

## 4. Frontend Dashboards (specs: dashboards, Explore page)

- [ ] 4.1 Add `app/src/lib/explore.svelte.ts` and the components `Stack`, `Grid`, `Heading`, `Text`, `StatTile`, `BarChart`, `TimeChart`, `DataTable`, `TuneList`, `SetCard` under `app/src/lib/explore/`, using theme tokens only, each chart with its table alternative and linked rows; check with `svelte-autofixer` and vitest browser tests, and verify `bun run test:unit -- --run` including `palette.test.ts`
- [ ] 4.2 Add the `/explore` route (Dashboard list, selection, `refreshOnLive`) and the header link shown only when enabled; add a Playwright test with `page.route` mocks for opening a Dashboard, the link on a Tune row and the live refresh; verify `bun run test:e2e` passes and run `bun run format`. Commit as `feat(ui): add the explore page with dashboards`

## 5. Renderer spike (design D9)

- [ ] 5.1 Time-boxed spike (one session): try embedding OpenUI's renderer in the SvelteKit SPA (direct or React island) against a Dashboard layout and compare with the Svelte tree renderer on theme tokens, keyboard access, bundle size and reliability with `gpt-oss:20b` using the same queries; record the decision and the numbers in design.md under D9 and, if OpenUI is adopted, add the translator task; verify design.md D9 states the chosen path. No code from the spike is merged unless adopted

## 6. Shared rate limiter in `infrastructure` (design D6b)

- [ ] 6.1 Add the `RateLimits` port and `LimitPolicy` record to `infrastructure`, and a Bucket4j Lettuce adapter on the shared Valkey (async API wrapped in `Mono`, own connection closed on shutdown, keys prefixed `tunelad:limit:`), with the Bucket4j dependency added to `server/pom.xml` after checking its current artifact and version; cover with a unit test of the `Decision` mapping (`retryAfter`) and an `*IT` on the shared Valkey container (burst allowed, then refused with a `retryAfter`, buckets independent per key, shared between two adapter instances); verify the tests pass and `ModularApplicationTests` still holds. Commit as `feat(api): add a shared rate limiter`

## 7. Assistant (specs: assistant)

- [ ] 7.1 Add the `ModelClient` port and its OpenAI-compatible `WebClient` adapter (tool calls, streaming, response schema, timeout, dispose-to-cancel) with a scripted fake in the shared test support; unit-test the tool loop for the round cap, the call cap, malformed output falling back to text, and an unreachable endpoint; verify the tests pass
- [ ] 7.2 Add the prompt builder (fixed system prompt, catalogue text only as tool-role data, Comments never sent) and a test proving a Tune named like an instruction triggers no extra query and appears as plain data; verify the test passes
- [ ] 7.3 Add the Valkey-backed Question store, Stream queue with consumer group and `XAUTOCLAIM`, global concurrency semaphore and one-running-Question lease (Lua scripts), the per-Account token bucket through `RateLimits`, JSON values only, and cancel through pub/sub (design D6, D6b); cover with an `*IT` on the shared Valkey container (queue order across two consumers, global concurrency of one, 429 with `Retry-After`, lease expiry re-delivering a Question whose worker died, cancel dropping the model call) and a plain unit test of the position and `Retry-After` arithmetic; verify the tests pass
- [ ] 7.4 Add the Valkey answer cache keyed by normalised text, Account-specific flag and the shared data-version counter bumped by `tune::event`, `set::event` and `track::event` listeners, with a TTL; unit-test the key rules, and add an `*IT` showing a change invalidates the cache and that a Valkey outage skips it; verify the tests pass
- [ ] 7.5 Add `POST/GET/DELETE /api/explore/questions` and the SSE `events` resource behind `tunelad.explore.assistant.enabled`, with the OpenAPI update; add one `*IT` using the scripted fake (flag off gives 404, 201 with `Location`, 400 for blank or 501 characters, 404 for another Account's Question, progress then answer, cached repeat without a model call, rate limit, cancel, endpoint down gives `failed`, store down gives 503 while Dashboards still load); verify the IT passes. Commit as `feat(explore): answer questions with a model-composed layout`

## 8. Assistant UI

- [ ] 8.1 Add the Question box with example Questions, progress and queue position, Cancel, the plain-text fallback and the `FilterChips` component to `/explore`, shown only when the assistant is enabled; add Playwright tests with mocked SSE for answer, failure, cancel and the box hidden when disabled; verify `bun run test:e2e` passes and `bun run format` is clean. Commit as `feat(ui): ask questions on the explore page`

## 9. Evaluation, configuration and docs

- [ ] 9.1 Write an evaluation set of 20–30 Questions with the expected queries, a script that runs it against the configured endpoint, and run it on `gpt-oss:20b` (local, llama.cpp or Ollama); record success rate and latency in `docs/plans.md`; verify the script runs against the local stack and the results are written down
- [ ] 9.2 Finalise ADR 0013 with the chosen default and the measured numbers; document `tunelad.explore.*` in the README configuration section and add the feature to the README features list; verify the documented configuration starts the application with both flags on
- [ ] 9.3 Add one Explore scenario (a Dashboard read) to the Gatling `load` module; verify `./mvnw -Pload -pl load gatling:test` runs it against the local stack, outside the CI gate

## 10. Integration

- [ ] 10.1 Run `./mvnw clean verify` and fix anything it finds; verify it passes
- [ ] 10.2 Archive the change on the feature branch (`/openspec-archive-change`) so the specs land with the code, then push and open a PR titled `feat(explore): add dashboards and an opt-in generative assistant`; verify the PR body describes the flags and the privacy default
