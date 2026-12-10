# Design

## Context

See proposal.md for motivation. Constraints that shape the approach:

- `tune`, `set` and `track` publish only lookups by id (`TuneCatalog`, `SetCatalog`, `TrackService`...). No module publishes statistics, and `search` indexes Tracks only, so Tune lookup by name does not exist as a port either.
- Modules reach each other through published ports and events (`package-info.java`, checked by `ModularApplicationTests`). `live` already relays `tune::event`, `set::event` and `track::event` to browsers, and pages refetch with `refreshOnLive`.
- The stack is WebFlux and R2DBC, with no blocking call on a request path. The frontend is SvelteKit with `adapter-static` (an SPA) and Svelte 5; `@openuidev/svelte-lang` is an official Svelte 5 renderer for OpenUI Lang (D9).
- Target deployment: 50–100 Accounts and a local model in a llama.cpp sidecar: Qwen4-35B-A3B (a mixture of experts, about 33 GB of weights) with the experts in RAM and attention on a 4 GB GPU. Measured in the spike (D9): about 22 tokens/s generation, about 245 tokens/s cold prompt processing, one slot; a warm answer takes 6–20 s, a cold start about 22 s for the prompt alone.
- ADR 0010 puts sessions and live updates in a shared Valkey store (Spring Data Redis reactive, Lettuce, JSON serialization only, no persistence, best effort on outage); ADR 0008 allows several application instances. The shared test Valkey container (`RedisContainerDefinition`) already exists.

## Goals / Non-Goals

**Goals:**
- Useful statistics with no model at all (Dashboards), and an assistant that adds free-form Questions on top of the same queries.
- The model decides which queries to call and how to lay them out; it never produces a figure and never sees catalogue data.
- Swapping the model, or the endpoint between local and hosted, is configuration only.

**Non-Goals:**
- No persistence of Questions or answers beyond a short in-memory lifetime (no Liquibase changelog).
- No Valkey persistence or clustering (as ADR 0010): a Valkey restart loses queued Questions and cached answers.
- No resilience library (Resilience4j); Bucket4j is the one new dependency.
- No server-side parsing of the model's program (the backend is Java): the browser's parser checks it (D4).
- No Form, Mutation or navigation components in the library, and no data in the model's context.

## Decisions

### D1. One new module `explore`, depending on published ports only
`explore` declares `allowedDependencies = { "infrastructure", "account", "tune", "set", "track" }`. Its hexagon: inbound port `ExploreService` (Dashboards, queries, Questions); `internal` holds the rules (query registry, prompt loading, limits); outbound ports in `internal` (`ModelClient`, `ProgramCache`, `QuestionStore`); adapters: `web` (REST + SSE) and `internal/openai` (the model client).
*Alternative: put it in `search` or `live`.* Rejected: `search` is a Track read model, and `live` only relays events; a new module keeps the dependency list honest and the feature removable.

### D2. Statistics become small published ports in the modules that own the data
`tune`, `set` and `track` each gain one inbound port with a single reason to change: `TuneStatistics` (count by Dance type, keys distribution, Tune lookup by name), `SetStatistics` (most played Tunes, Tune pairs, Sets containing given Tunes), `TrackStatistics` (Artists by Track count, Tracks added per period). Each is implemented in the module's `internal` with aggregate SQL through the `DatabaseClient`, next to its existing table class (`Tunes`, `Sets`, `DbTracks`) as the module already does, returns DTO records, and is capped by a `limit` argument. `explore` never reads another module's tables. A "Sets from my Repertoire" query is left out until a Repertoire exists: the glossary defines it but no module stores it yet.
*Alternative: a read model inside `explore` fed by events (as `search` does).* Rejected for now: more code, a backfill and a second source of truth, for queries the owning tables answer with one aggregate each. Revisit if a query is slow in the load tests.

### D3. One query registry serves Dashboards and the assistant, through one endpoint
An `ExploreQuery` is a plain class: a name, declared arguments (bounded integers, enums for Dance type and grain; anything else is a 400) and `Mono<QueryResult> run(AccountRef, args)`. `GET /api/explore/queries/{name}?limit=10` runs it as the session's Account and answers an array of row objects (`[{ "danceType": "reel", "count": 412 }]`, plus `href` when a row stands for a Tune, Set or Artist), so a program can write `@Each(rows, "r", r.count)`. All declared arguments are flat, so the call is a GET: no CSRF token is needed from the browser's tool provider. Each query's description and argument and result shape live in one committed file, `server/src/main/resources/explore/tools.json`, which the prompt generator (D5) and the backend test that compares the registry with it both read, so the prompt cannot name a query that does not exist. A per-Account Bucket4j limit (D6b, generous by default) protects the endpoint, since a program decides how often it queries.

### D4. The wire format is an OpenUI Lang program; the browser fetches the figures
A Dashboard or an answer is a program in OpenUI Lang, for example `rows = Query("dance_types", {}, [])` followed by components that use `rows`. `@openuidev/svelte-lang`'s `<Renderer>` parses it as it streams and calls our `toolProvider`, a map of functions that `fetch` the queries endpoint (same origin, with the session). The library offers few components, each a Svelte component with a zod schema and theme tokens only: `Stack`, `Row`, `Card`, `Heading`, `Text`, `Stat`, `Chart` (bar or line), `Table` (a row may link to its `href`) and a follow-up `Button` whose only action is `@ToAssistant`. Text props render as plain text (no `{@html}`, no markdown). The parser's structured errors (unknown component, bad prop, unresolved name) are the validation; there is no server-side validator. A program is capped in size on the server (a token cap on generation, a size cap on storage).
*Alternative: our own JSON component tree with server-side validation and resolution (what groups 3 and 4 built first).* Rejected after the spike: it needs us to design and maintain a format, a validator, a resolver and a model-facing prompt, where OpenUI Lang provides the language, the streaming parser, the repair-friendly errors and the renderer; one renderer also serves Dashboards and answers.

### D5. The model client streams a plain chat completion; the system prompt is built ahead of time
The backend is a thin proxy: `POST {endpoint}/chat/completions` (the endpoint, default `http://localhost:8100/v1`, includes `/v1`) with `stream: true`, `chat_template_kwargs {"enable_thinking": false}` (thinking made answers 3–10 times slower with no better result), a `max_tokens` cap and a low temperature, over the reactive `WebClient`. There is no tool loop: the messages are the system prompt and the Question (for a repair: the previous program as the assistant turn and the parser's errors as a user turn, size-capped). The text deltas are accumulated into the program and relayed to the browser (D6); disposing the subscription cancels the HTTP call.
The system prompt is generated by `app/scripts/gen-prompt.ts` from the component library, `tools.json` and our own examples, using Vite's SSR loader (the `.svelte` schemas cannot be loaded by plain Node or `openui generate`), and committed as `server/src/main/resources/explore/prompt.txt` so the backend-only build loop has it. A vitest drift test fails when the file differs from a fresh generation. Its hash is the prompt version of D7. The prompt is one stable prefix so that llama.cpp reuses its prompt cache (first token about 0.5 s warm against about 22 s cold); it fixes the spike's findings: the `Query` default for an array result is `[]` (the library's template suggests `{rows: []}`), and a rule says to answer with a short plain text, without a query, chart or table, when text is as good or faster (a definition, a Question that needs no figures) or when no query fits (the text lists what can be explored), writing no figure in any case.
*Alternatives:* Spring AI (a dependency for one streamed call); generating the prompt at request time (impossible in Java, and it would change the prefix); a server-side tool loop (the model would see catalogue data and write figures itself).

### D6. Questions, queue and limits live in Valkey
Everything the assistant must share between instances goes through the existing reactive Valkey client (`ReactiveStringRedisTemplate`), with values as JSON (Jackson), never JDK serialization (ADR 0010; project rule).
- **Question**: a key `tunelad:explore:question:<id>` holding `{ owner, text, state, createdAt, repairOf?, repaired?, program? }` with a TTL. A repair (`repairOf` set, at most one per Question, `errors` capped at 20 messages of 300 characters) is a new Question for the queue, the limits and the cache.
- **Queue**: a Valkey Stream with one consumer group. `POST /api/explore/questions` writes the Question and `XADD`s its id; each instance runs worker consumers (`XREADGROUP`) so any instance can take the next Question, and `XAUTOCLAIM` re-delivers one whose worker died. Queue position is the Question's rank among pending entries.
- **Global concurrency**: a counting semaphore in Valkey (a sorted set of leases with expiry, taken and released by a small Lua script). The configured limit (`tunelad.explore.assistant.concurrency`, default 1) is therefore for the whole deployment, not per instance, which is what protects the single model endpoint. A lease expires if its holder dies.
- **Per-Account rules**: one running Question per Account (a key with the lease's expiry), and a token-bucket rate limit from the shared limiter of D6b, answering 429 + `Retry-After`.
- **Progress and text**: the worker publishes the queue position and the model's text deltas on `tunelad.explore.question.<id>` (same best-effort pub/sub style as `RedisLiveBus`) and stores the program when it ends; the SSE handler, on whichever instance the browser reached, first sends the stored state (and the program so far when it is already stored) then relays the channel, so a missed delta costs a progress line, not the answer: the final `answered` state carries the whole `program`. `DELETE` sets the state to `cancelled` and publishes a cancel message; the instance running the Question disposes its model subscription, which drops the HTTP call.
- **Valkey unavailable**: the assistant answers 503 on `POST` and a `failed` state where a Question is already running; Dashboards do not use Valkey and are unaffected. Valkey is not persistent, so a restart empties the queue; those Questions are read as 404 and the UI offers to ask again.

*Alternatives:* in-memory per instance (earlier draft: limits multiply by the instance count and a Question id only works on its instance); a Valkey list with `BLMOVE` (simpler, but no redelivery of a Question whose worker died); a database table with `FOR UPDATE SKIP LOCKED` (durable, but adds a Liquibase changelog and polling for a short-lived queue).

### D6b. Rate limiting: a shared Bucket4j limiter in `infrastructure`
Other limits are expected later (login, uploads, imports), so the limiter is a reusable outbound port in `infrastructure`, which every module may already depend on: `RateLimits.tryConsume(String key, LimitPolicy policy)` returning `Mono<Decision>` (`allowed`, `retryAfter`). A `LimitPolicy` is a record (capacity, refill tokens, refill period) read from configuration per use, e.g. `tunelad.explore.assistant.rate-limit.*` for Questions and `tunelad.explore.query-rate-limit.*` for the queries endpoint. The adapter uses Bucket4j's Lettuce-based `ProxyManager` on the shared Valkey, through its async API wrapped in `Mono.fromFuture`, so nothing blocks; keys are prefixed `tunelad:limit:<name>:<subject>` and expire with the bucket. `retryAfter` comes from the consumption probe's time to refill. Explore's rule is a token bucket (a short burst, then a steady rate); the sliding window of the earlier draft is dropped as unnecessary precision.
- Bucket4j keeps its own compact binary bucket state under those keys: not JDK serialization, but not inspectable JSON either. Accepted as the price of not owning the algorithm.
- Bucket4j needs a Lettuce connection with a byte-array codec, which the Spring Data Redis template does not expose; the adapter opens one from a `RedisClient` built from the same `spring.data.redis.*` properties and closes it on shutdown. The artifact name and version are to be checked when applying.
- The semaphore (global concurrency) and the one-running-Question-per-Account lease are not rate limits, so they stay as the small Valkey script of D6.
- Valkey unavailable: the limiter fails closed for the assistant (503, D6); other future uses decide their own policy through the `LimitPolicy`.

*Alternatives:* a hand-written Lua script (fewer dependencies and no opaque state, but each future limit re-implements the algorithm); Resilience4j `RateLimiter` (in-memory per instance, cannot enforce a per-Account limit across replicas); Spring Cloud Gateway's `RedisRateLimiter` (pulls in the gateway). A Resilience4j `CircuitBreaker` around the `ModelClient` could still be added later, which stays an open question.

### D7. The cache holds programs, keyed by Question and prompt version
A Valkey key `tunelad:explore:program:<hash>` holds the generated program text as JSON, with a TTL (default 24 hours), where hash = hash(normalised text, prompt version). A program is not data, so a change to the catalogue does not make it stale (the figures are fetched when it is displayed), and there are no event listeners and no data-version counter. A new prompt, which changes the hash, never serves programs written for the old library. Only `answered` first-round Questions are cached; a repair evicts the entry of the Question it repairs and its repaired program is not cached, so a faulty program is not served twice. If Valkey is down the cache is skipped and the Question fails as in D6.

### D8. Prompt-injection posture
The model's context holds fixed instructions, the Account's own Question text and, in a repair, its own previous program and the parser's errors: no catalogue text, so user-written Tune names, descriptions and Comments cannot reach it. The Question and the errors are untrusted but are the Account's own input, and the errors come from the browser, so they are size-capped and passed as data in a user turn. What a hostile Question or a faulty program can do is bounded by the library and the endpoint: OpenUI Lang is interpreted by `svelte-lang`, not run as JavaScript; the library has no form, mutation or navigation component; the page's `onAction` runs only the follow-up (`@ToAssistant`, which posts a new Question) and ignores the rest; the queries are read-only, Account-scoped, argument-validated and rate-limited. Catalogue text reaches the browser only through the queries and is rendered as plain text. Task 7.2 checks which other actions the library supports and that the handler ignores them.

### D9. Renderer: OpenUI Lang with `@openuidev/svelte-lang`, style B (decided 2026-12-10)
**Decision.** After the spike below, the Dashboards and the assistant both use OpenUI Lang rendered by `@openuidev/svelte-lang`, in style B: the model writes `Query(...)` calls and the browser fetches the figures. Conditions that come from the spike: thinking stays off; one stable prompt prefix; at most one automatic repair round (the parser's errors sent back once); the library's `Query` template is corrected in our own examples; a Question that matches no query gets text, never invented figures; and a real-browser test renders a program using `@Each` and string concatenation (the spike only parsed and server-rendered). This replaces the JSON component tree built in groups 3 and 4 (task group 7).

The time-boxed spike asked whether the renderer can be embedded in the SvelteKit SPA, keeping theme tokens, keyboard access and the bundle size acceptable, and whether the local model writes valid OpenUI Lang.

**Spike result (2026-12-10).** Setup: the official sample (`thesysdev/openui`, `examples/app-frameworks/svelte`) pointed at a llama.cpp sidecar (`docker compose --profile llm`) serving `ggml-org/Qwen4-35B-A3B-GGUF:Q4_K_M` (about 33 GB, experts in RAM, attention on the 4 GB GPU, one slot, 16k context, thinking off). Six Questions, two styles. Nothing was run against Tune Lad's real data (fixtures shaped like the statistics queries).
- *Renderer:* `@openuidev/svelte-lang` 1.3.0 (MIT) is an official Svelte 5 renderer and builds unchanged in SvelteKit 2 / Tailwind 4 (typecheck and build pass). The runtime is small (`lang-core` about 62 KB raw); the 994 KB client chunk of the sample is its own chart and UI components, which we would replace. A custom Svelte component (a link to a Tune) registers with a zod schema and renders. Not yet checked in a browser: a style B program (`@Each`, string `+`) rendering live.
- *Style A* (server-side tool loop, the model copies figures into the program) versus *style B* (the model writes `Query("tool", args, default)`, a `toolProvider` in the browser fetches the data at render time). B keeps figures out of model text, gives shorter output, and was used with valid tool names and arguments in every run.
- *Prompt size:* A about 2.9k tokens, B about 5.5k (llama.cpp's count). Prompt processing is about 245 tokens/s cold (12 s for A, 22 s for B). llama.cpp reuses the cached prefix: with one stable system prompt, first token after about 0.5 s. The cache is lost when the prompt changes or the server restarts.
- *Generation:* 21–24.5 tokens/s. Warm requests took 6–20 s in total (style B: 8–12 s).
- *Thinking:* per request `chat_template_kwargs {"enable_thinking": false}` works; with thinking on, the same Questions took 3–10 times longer with no better result. Keep it off.
- *Validity (12 runs):* 9 parsed cleanly; 3 had a defect (an invented loop variable, an unused definition, and one run that ignored the tool and wrote JavaScript). Style B's Query template suggests a wrong default shape (`{rows: []}` for an array result), to be fixed in our own examples.
- *Weakness:* on a vague Question ("Compare jigs and reels") the model called no tool and, in style A, invented figures; in style B it wrote a static table from general knowledge. A Question that matches no query needs an explicit rule.
- *Our backend is Java*, which cannot call `generateSystemPrompt`. The prompt is generated at build time (a small Vite `ssrLoadModule` script writes it in about a second) and shipped as a classpath resource.
- *Risks:* library is young (1.3.0, one prompt API already deprecated); a repair round costs one more generation; the Java backend streams the model's text unmodified, so the validation is the browser's parser.

### D10. Frontend
Route `app/src/routes/explore` (`+page.svelte`), state in `app/src/lib/explore.svelte.ts`, the library and its Svelte components in `app/src/lib/explore/` using theme tokens only (`palette.test.ts` stays green). The page renders a program with `<Renderer>` and a `toolProvider` that fetches the queries endpoint; while an answer streams it passes `isStreaming`. `refreshOnLive` re-runs the open Dashboard's queries. Charts are SVG with a visually hidden table of the same figures; every Tune, Set or Artist row is a link. `onError` reports parser errors to trigger the one repair (D4). A vitest test parses every Dashboard program (`server/src/main/resources/explore/dashboards/<id>.openui`) with the real library and checks that every `Query` names a tool of `tools.json`. Playwright tests mock the API with `page.route`.

### D11. Where inference runs
Default is off. The model is a llama.cpp sidecar, `docker compose --profile llm up -d llm`: the `server-cuda` image serving `ggml-org/Qwen4-35B-A3B-GGUF:Q4_K_M` (Apache-2.0, about 33 GB in the `llm-models` volume, about 34 GB of RAM once loaded, experts on the CPU and the rest on the 4 GB GPU, vision projector disabled, one slot, 16k context), bound to `127.0.0.1:8100`, which is the default `tunelad.explore.assistant.endpoint` (`http://localhost:8100/v1`). Any OpenAI-compatible endpoint works by configuration. The model never receives catalogue data, so a hosted endpoint would see only the Question text and a repair's errors. ADR 0013 records this and the measured numbers (task 10.2).

- A program is judged only after its stream ends (root present; no errors, incomplete, unresolved or orphaned statements); `isStreaming` stays true until the stream closes.
- There is no conversation history: each Question stands alone. If follow-ups ever carry context, earlier answers go back to the model as the OpenUI Lang program that was generated, not as rendered text.
- No third-party telemetry: `@openuidev/devtools` (loaded from a CDN), reliability monitoring and Autofix are not used, because they send data to a third party. The evaluation set (10.1) measures reliability instead.

## Risks / Trade-offs

- [Local model slow or unreliable] → Dashboards carry the value without it; program cache; queue with a visible position; the evaluation set (task 10.1) measures parse validity and latency on the real sidecar before the assistant is enabled.
- [Cold start: the 5.5k-token prompt takes about 22 s to process after a prompt change or a restart] → one stable prefix so llama.cpp's cache serves everything else (first token about 0.5 s); warm the prefix with one request at startup if it matters.
- [Invalid programs: 3 of 12 spike runs had a defect (an invented loop variable, an unused definition, a tool call written as JavaScript)] → the browser's parser, one repair round, then plain text.
- [Invented figures on vague Questions (the spike's "Compare jigs and reels")] → an explicit prompt rule, checked by the evaluation set; the model has no catalogue data to copy, and what the page shows from queries is data.
- [`@Each`, string concatenation and `Query` rendering are only parsed and server-rendered in the spike] → a real-browser Playwright test in task 7.5 before the format is relied on.
- [The library is young (1.3.0), one prompt API is already deprecated] → pin the version, keep our components behind our own library file, and the drift test catches a changed prompt.
- [The model needs about 34 GB of RAM next to the stack] → the `llm` profile is opt-in and documented; a smaller quantisation or a hosted endpoint is a configuration change.
- [Aggregate queries slow as the catalogue grows, and a program decides how often it queries] → each is capped and indexed where needed; a per-Account rate limit on the queries endpoint; load tests (`load` module) get one Explore scenario; a read model is the escape hatch (D2).
- [Valkey is a single, non-persistent instance (ADR 0010)] → the assistant degrades to 503 or `failed` and Dashboards still work; a restart loses the queue, and Questions are cheap to ask again.
- [Lua scripts and stream redelivery are more moving parts than in-memory state] → each is small, covered by an `*IT` against the shared Valkey container, including a worker dying mid-Question.
- [Bucket4j's Lettuce connection is separate from the Spring one, and its state is opaque] → one adapter owns both; the limiter has its own `*IT` against the shared Valkey container.
- [Misleading but valid answers] → the model chooses which queries to show, not their values; every figure comes from a query and links to its Tune, Set or Artist.

## Migration Plan

Additive. No database schema change and no breaking API change; the only new infrastructure use is key prefixes `tunelad:explore:*` and channels `tunelad.explore.*` in the existing Valkey. `GET /api/explore/dashboards/{id}` changes shape inside this change (a `program` instead of a `layout`), which is safe because nothing was released with the first shape. Ship with both flags off; enable Explore, then the assistant (with the `llm` compose profile or another endpoint), per environment. Rollback is turning the flags off.

## Open Questions

- Whether to add a read model if an aggregate query proves slow (D2).
- Whether to add a Resilience4j circuit breaker around the model client once the endpoint's failure modes are known (D6b).
- Whether to warm the prompt prefix at startup (D5), decided after the evaluation numbers.
