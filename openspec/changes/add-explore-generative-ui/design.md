# Design

## Context

See proposal.md for motivation. Constraints that shape the approach:

- `tune`, `set` and `track` publish only lookups by id (`TuneCatalog`, `SetCatalog`, `TrackService`...). No module publishes statistics, and `search` indexes Tracks only, so Tune lookup by name does not exist as a port either.
- Modules reach each other through published ports and events (`package-info.java`, checked by `ModularApplicationTests`). `live` already relays `tune::event`, `set::event` and `track::event` to browsers, and pages refetch with `refreshOnLive`.
- The stack is WebFlux and R2DBC, with no blocking call on a request path. The frontend is SvelteKit with `adapter-static` (an SPA) and Svelte 5; OpenUI's tooling is React-first, so hosting it in Svelte is unproven.
- Target deployment: 50–100 Accounts, a CPU-bound local model (about 8–20 tokens/s for a 20B mixture-of-experts model, estimated, not measured), so one answer may take a minute and concurrency is 1–2.
- ADR 0010 puts sessions and live updates in a shared Valkey store (Spring Data Redis reactive, Lettuce, JSON serialization only, no persistence, best effort on outage); ADR 0008 allows several application instances. The shared test Valkey container (`RedisContainerDefinition`) already exists.

## Goals / Non-Goals

**Goals:**
- Useful statistics with no model at all (Dashboards), and an assistant that adds free-form Questions on top of the same queries.
- The model decides which queries to run and how to lay them out; it never produces a figure.
- Swapping the model, or the endpoint between local and hosted, is configuration only.

**Non-Goals:**
- No persistence of Questions or answers beyond a short in-memory lifetime (no Liquibase changelog).
- No Valkey persistence or clustering (as ADR 0010): a Valkey restart loses queued Questions and cached answers.
- No resilience library (Resilience4j); Bucket4j is the one new dependency.
- No streaming of a half-built layout: the layout is checked as a whole before it is shown.

## Decisions

### D1. One new module `explore`, depending on published ports only
`explore` declares `allowedDependencies = { "infrastructure", "account", "tune", "tune::event", "set", "set::event", "track", "track::event", "favourite" }`. Its hexagon: inbound port `ExploreService` (Dashboards, Questions); `internal` holds the rules (tool registry, layout validation, prompt building, limits); outbound ports in `internal` (`ModelClient`, `AnswerCache`, `QuestionStore`); adapters: `web` (REST + SSE) and `internal/openai` (the model client).
*Alternative: put it in `search` or `live`.* Rejected: `search` is a Track read model, and `live` only relays events; a new module keeps the dependency list honest and the feature removable.

### D2. Statistics become small published ports in the modules that own the data
`tune`, `set` and `track` each gain one inbound port with a single reason to change: `TuneStatistics` (count by Dance type, keys distribution, Tune lookup by name), `SetStatistics` (most played Tunes, Tune pairs, Sets containing given Tunes), `TrackStatistics` (Artists by Track count, Tracks added per period). Each is implemented in the module's `internal` with aggregate SQL through the `DatabaseClient`, next to its existing table class (`Tunes`, `Sets`, `DbTracks`) as the module already does, returns DTO records, and is capped by a `limit` argument. `explore` never reads another module's tables. A "Sets from my Repertoire" query is left out until a Repertoire exists: the glossary defines it but no module stores it yet.
*Alternative: a read model inside `explore` fed by events (as `search` does).* Rejected for now: more code, a backfill and a second source of truth, for queries the owning tables answer with one aggregate each. Revisit if a query is slow in the load tests.

### D3. One tool registry serves both Dashboards and the assistant
A `ExploreQuery` is a plain class: a name, a JSON schema of its arguments (enums for Dance type, grain, kind; bounded integers), and `Mono<QueryResult> run(AccountRef, args)`. A `QueryResult` is a typed table (`columns`, `rows`) with an id per row where a row stands for a Tune, Set or Artist. A Dashboard is a fixed layout that names queries and arguments; the assistant lets the model choose. So the Dashboards exercise exactly what the model can reach, and are the model-free test of the data path.

### D4. The wire format is a JSON component tree with references, not model-written data
A layout is `{ type, props, children }` over the fixed library (`Stack`, `Grid`, `Heading`, `Text`, `StatTile`, `BarChart`, `TimeChart`, `DataTable`, `TuneList`, `SetCard`, `FilterChips`). Data props are references: `{ "ref": "q1", "column": "count" }` to a result of the Question, never literal numbers. The server validates the whole tree (known types and props, existing refs, text length) and resolves refs into data before sending, so the browser receives layout plus data and cannot be handed unchecked markup. Free text (`Heading`, `Text`) is capped in length and rendered as plain text.
*Alternative: send OpenUI's own language to the browser.* Held open by the spike (D9); if adopted it is translated to and from this tree at the edge, so the validation and the REST contract do not change.

### D5. The model client is an OpenAI-compatible chat call with tools, over `WebClient`
`POST {endpoint}/v1/chat/completions` with the tool definitions from D3 and, for the final turn, a response schema for the layout (JSON schema or grammar, where the runtime supports it) so a small model stays valid. The loop is: model → tool calls → run as the Account → results back → model → layout. It is a Reactor pipeline with a hard cap on rounds and on total time, so cancelling (disposing the subscription) drops the HTTP call. Endpoint, model name, API key, timeout, max tokens and context size are configuration. Nothing blocks: the only CPU-bound work is validating a small tree.
*Alternative: Spring AI.* Rejected to keep the dependency surface small and the loop explicit and testable with a scripted fake; reconsider if more providers are needed.

### D6. Questions, queue and limits live in Valkey
Everything the assistant must share between instances goes through the existing reactive Valkey client (`ReactiveStringRedisTemplate`), with values as JSON (Jackson), never JDK serialization (ADR 0010; project rule).
- **Question**: a key `tunelad:explore:question:<id>` holding `{ owner, text, state, createdAt, answer? }` with a TTL.
- **Queue**: a Valkey Stream with one consumer group. `POST /api/explore/questions` writes the Question and `XADD`s its id; each instance runs worker consumers (`XREADGROUP`) so any instance can take the next Question, and `XAUTOCLAIM` re-delivers one whose worker died. Queue position is the Question's rank among pending entries.
- **Global concurrency**: a counting semaphore in Valkey (a sorted set of leases with expiry, taken and released by a small Lua script). The configured limit (`tunelad.explore.assistant.concurrency`, default 1) is therefore for the whole deployment, not per instance, which is what protects the single model endpoint. A lease expires if its holder dies.
- **Per-Account rules**: one running Question per Account (a key with the lease's expiry), and a token-bucket rate limit from the shared limiter of D6b, answering 429 + `Retry-After`.
- **Progress and cancel**: the worker publishes progress on `tunelad.explore.question.<id>` (same best-effort pub/sub style as `RedisLiveBus`); the SSE handler, on whichever instance the browser reached, first sends the stored state then relays the channel, so a missed message costs a progress line, not the answer. `DELETE` sets the state to `cancelled` and publishes a cancel message; the instance running the Question disposes its model subscription, which drops the HTTP call.
- **Valkey unavailable**: the assistant answers 503 on `POST` and a `failed` state where a Question is already running; Dashboards do not use Valkey and are unaffected. Valkey is not persistent, so a restart empties the queue; those Questions are read as 404 and the UI offers to ask again.

*Alternatives:* in-memory per instance (earlier draft: limits multiply by the instance count and a Question id only works on its instance); a Valkey list with `BLMOVE` (simpler, but no redelivery of a Question whose worker died); a database table with `FOR UPDATE SKIP LOCKED` (durable, but adds a Liquibase changelog and polling for a short-lived queue).

### D6b. Rate limiting: a shared Bucket4j limiter in `infrastructure`
Other limits are expected later (login, uploads, imports), so the limiter is a reusable outbound port in `infrastructure`, which every module may already depend on: `RateLimits.tryConsume(String key, LimitPolicy policy)` returning `Mono<Decision>` (`allowed`, `retryAfter`). A `LimitPolicy` is a record (capacity, refill tokens, refill period) read from configuration per use, e.g. `tunelad.explore.assistant.rate-limit.*`. The adapter uses Bucket4j's Lettuce-based `ProxyManager` on the shared Valkey, through its async API wrapped in `Mono.fromFuture`, so nothing blocks; keys are prefixed `tunelad:limit:<name>:<subject>` and expire with the bucket. `retryAfter` comes from the consumption probe's time to refill. Explore's rule is a token bucket (a short burst, then a steady rate); the sliding window of the earlier draft is dropped as unnecessary precision.
- Bucket4j keeps its own compact binary bucket state under those keys: not JDK serialization, but not inspectable JSON either. Accepted as the price of not owning the algorithm.
- Bucket4j needs a Lettuce connection with a byte-array codec, which the Spring Data Redis template does not expose; the adapter opens one from a `RedisClient` built from the same `spring.data.redis.*` properties and closes it on shutdown. The artifact name and version are to be checked when applying.
- The semaphore (global concurrency) and the one-running-Question-per-Account lease are not rate limits, so they stay as the small Valkey script of D6.
- Valkey unavailable: the limiter fails closed for the assistant (503, D6); other future uses decide their own policy through the `LimitPolicy`.

*Alternatives:* a hand-written Lua script (fewer dependencies and no opaque state, but each future limit re-implements the algorithm); Resilience4j `RateLimiter` (in-memory per instance, cannot enforce a per-Account limit across replicas); Spring Cloud Gateway's `RedisRateLimiter` (pulls in the gateway). A Resilience4j `CircuitBreaker` around the `ModelClient` could still be added later, which stays an open question.

### D7. Cache keyed by normalised Question and data version
The cache is a Valkey key `tunelad:explore:answer:<hash>` holding the answer as JSON, with a TTL (default 1 hour). Key = hash(normalised text, data version). No query is Account-specific yet (the catalogue statistics are the same for every Account); a future Account-specific query must add the Account to the key. The data version is one Valkey counter (`INCR`) bumped by `@ApplicationModuleListener`s on `tune::event`, `set::event` and `track::event` in whichever instance handled the change, so a change on one replica invalidates every replica's cache at once; the TTL is only a backstop. Only `answered` Questions are cached. If Valkey is down the cache is skipped and the Question fails as in D6.

### D8. Prompt-injection posture
Catalogue text is user-written, so it is only ever placed in tool-role messages as data, in a JSON structure, never concatenated into the system prompt. The system prompt fixes the tool list, the layout rules and the limits; the model has no write tool, so the worst a successful injection can do is produce a misleading but plain-text, schema-valid answer about public data. Comments are never fetched. Account-specific queries take the Account from the session, not from model arguments. Output is rendered as plain text by Svelte's default escaping; there is no `{@html}`.

### D9. Renderer: spike first, fall back to our own
Slice 2 is a time-boxed spike: can OpenUI's renderer be embedded in the SvelteKit SPA, keeping theme tokens, keyboard access and the bundle size acceptable, and does the local model write valid OpenUI Lang? The outcome is recorded below before slice 3 starts. Either way the Dashboards are built on the JSON tree.

**Spike result (2026-12-10).** Setup: the official sample (`thesysdev/openui`, `examples/app-frameworks/svelte`) pointed at a llama.cpp sidecar (`docker compose --profile llm`) serving `ggml-org/Qwen4-35B-A3B-GGUF:Q4_K_M` (about 33 GB, experts in RAM, attention on the 4 GB GPU, one slot, 16k context, thinking off). Six Questions, two styles. Nothing was run against Tune Lad's real data (fixtures shaped like the statistics queries).
- *Renderer:* `@openuidev/svelte-lang` 1.3.0 (MIT) is an official Svelte 5 renderer and builds unchanged in SvelteKit 2 / Tailwind 4 (typecheck and build pass). The runtime is small (`lang-core` about 62 KB raw); the 994 KB client chunk of the sample is its own chart and UI components, which we would replace. A custom Svelte component (a link to a Tune) registers with a zod schema and renders. Not yet checked in a browser: a style B program (`@Each`, string `+`) rendering live.
- *Style A* (server-side tool loop, the model copies figures into the program) versus *style B* (the model writes `Query("tool", args, default)`, a `toolProvider` in the browser fetches the data at render time). B keeps figures out of model text, gives shorter output, and was used with valid tool names and arguments in every run.
- *Prompt size:* A about 2.9k tokens, B about 5.5k (llama.cpp's count). Prompt processing is about 245 tokens/s cold (12 s for A, 22 s for B). llama.cpp reuses the cached prefix: with one stable system prompt, first token after about 0.5 s. The cache is lost when the prompt changes or the server restarts.
- *Generation:* 21–24.5 tokens/s. Warm requests took 6–20 s in total (style B: 8–12 s).
- *Thinking:* per request `chat_template_kwargs {"enable_thinking": false}` works; with thinking on, the same Questions took 3–10 times longer with no better result. Keep it off.
- *Validity (12 runs):* 9 parsed cleanly; 3 had a defect (an invented loop variable, an unused definition, and one run that ignored the tool and wrote JavaScript). Style B's Query template suggests a wrong default shape (`{rows: []}` for an array result), to be fixed in our own examples.
- *Weakness:* on a vague Question ("Compare jigs and reels") the model called no tool and, in style A, invented figures; in style B it wrote a static table from general knowledge. A Question that matches no query needs an explicit rule.
- *Our backend is Java*, which cannot call `generateSystemPrompt`. The prompt is generated at build time (a small Vite `ssrLoadModule` script writes it in about a second) and shipped as a classpath resource.
- *Risks:* library is young (1.3.0, one prompt API already deprecated); a repair loop (parser errors sent back to the model) costs one more generation; the Java backend would stream the model's text to the browser unmodified, so the validation moves to the browser's parser.

### D10. Frontend
Route `app/src/routes/explore` (`+page.svelte`), state in `app/src/lib/explore.svelte.ts`, components in `app/src/lib/explore/` using theme tokens only (`palette.test.ts` stays green). `refreshOnLive` refetches an open Dashboard. Charts are SVG with a visually hidden or adjacent table of the same figures; every Tune, Set or Artist row is a link. Playwright tests mock the API with `page.route`.

### D11. Where inference runs
Default is off. Local (llama.cpp `llama-server` or Ollama, a mixture-of-experts model such as `gpt-oss:20b`) keeps data on the server; a hosted endpoint is a configuration change but sends Question text and tool results (catalogue data, never Comments or private lists) to a third party. An ADR records this and the chosen default after the evaluation (slice 4).

## Risks / Trade-offs

- [Local model too slow or too unreliable at 20B on CPU] → Dashboards carry the value without it; cache; queue with visible position; evaluation set decides the model or a hosted endpoint before enabling.
- [Small model emits invalid layouts] → constrained output schema, whole-tree validation, plain-text fallback from the results.
- [Aggregate queries slow as the catalogue grows] → each is capped and indexed where needed; load tests (`load` module) get one Explore scenario; read model is the escape hatch (D2).
- [Valkey is a single, non-persistent instance (ADR 0010)] → the assistant degrades to 503 or `failed` and Dashboards still work; a restart loses the queue, and Questions are cheap to ask again.
- [Lua scripts and stream redelivery are more moving parts than in-memory state] → each is small, covered by an `*IT` against the shared Valkey container, including a worker dying mid-Question.
- [Bucket4j's Lettuce connection is separate from the Spring one, and its state is opaque] → one adapter owns both; the limiter has its own `*IT` against the shared Valkey container.
- [Hosted endpoint leaks catalogue data] → off by default, ADR, no Comments or private lists ever sent.
- [OpenUI turns out not to fit Svelte] → D9 fallback costs a small renderer, not a redesign.
- [Misleading but valid answers] → the model chooses which figures to show, not their values; every figure links to its Tune, Set or Artist.

## Migration Plan

Additive. No database schema change and no breaking API change; the only new infrastructure use is key prefixes `tunelad:explore:*` and channels `tunelad.explore.*` in the existing Valkey. Ship with both flags off; enable Explore, then the assistant, per environment. Rollback is turning the flags off.

## Open Questions

- Whether to add a read model if an aggregate query proves slow (D2).
- Whether to add a Resilience4j circuit breaker around the model client once the endpoint's failure modes are known (D6b).
