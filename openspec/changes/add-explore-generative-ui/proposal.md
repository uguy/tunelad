# Proposal

## Why

Accounts can browse Tunes, Sets and Tracks one list at a time, but nothing answers questions that cut across them: which Dance types dominate the catalogue, which Tunes are most often played together in Sets, who has the most Tracks. A generative UI lets an Account ask such a question in words and get a purpose-built view, without the project shipping one screen per question. Thesys's OpenUI Lang is the format for describing that view, and its official Svelte renderer runs in the existing SPA. Local inference is slow and the hardware is modest (4 GB VRAM, 64 GB RAM, 50–100 Accounts), so the data path and the useful part of the feature must not depend on the model.

## What Changes

- New Modulith module `explore`, allowed to depend only on the published ports of `tune`, `set`, `track` and `account`.
- **Queries**: a small registry of read-only, typed statistics queries, each run as the calling Account through the other modules' published ports and served on `GET /api/explore/queries/{name}` as an array of rows. The browser calls them at render time, so every figure on screen comes from data, never from text a model wrote.
- **Dashboards (no model)**: a fixed list of statistics views (Dance type distribution, most played Tunes, Tunes most often played together, Artists by Track count, Tracks added over time, keys distribution), each an OpenUI Lang program that calls the queries, rendered by `@openuidev/svelte-lang`.
- **Assistant (model, opt-in)**: an Account types a Question; the backend streams an OpenAI-compatible model's answer, an OpenUI Lang program built from the same component library and queries, to the browser, which renders it as it arrives. The model sees the Question and fixed instructions only, never catalogue data. The model runs in a llama.cpp sidecar container (`docker compose --profile llm`), configured by endpoint, so a hosted model is a configuration change.
- **Guard rails**: queue, global concurrency limit, per-Account rate limit and program cache kept in the existing shared Valkey (so they hold across application instances); a rate limit on the queries endpoint; one automatic repair round when the browser's parser reports errors; plain-text fallback otherwise; thinking mode off for speed.
- New small inbound ports for statistics in `tune`, `set` and `track` (today they only look records up by id). No new REST endpoints on those modules.
- UI: route `/explore` with the Dashboards, a Question box, streaming, cancel, follow-up buttons and a text alternative for every chart. Components use theme tokens only.
- Build: the model's system prompt is generated from the component library by a script in the frontend (the backend is Java and cannot call the library) and committed as a classpath resource, with a test that fails when it is out of date.
- New REST resources under `/api/explore`; the OpenAPI description gains them. Nothing existing changes, so **no breaking API change**.
- Feature flags: the module is off by default (`tunelad.explore.enabled`), the assistant is a second opt-in (`tunelad.explore.assistant.enabled`).
- Decision record: where inference runs and what leaves the server (ADR 0013).

## Capabilities

### New Capabilities
- `explore/dashboards`: the statistics queries and the Dashboards built on them, served and rendered without any model.
- `explore/assistant`: answering a free-text Question with a model-written program over the same queries, with its limits, caching, repair and failure behaviour.

### Modified Capabilities
<!-- None: tune, set and track gain internal ports only; their REST behaviour does not change. -->

## Impact

- Modules: new `explore`; `tune`, `set`, `track` gain statistics ports (published API, no behaviour change).
- REST: new `/api/explore/**`, OpenAPI description updated. UI: new route `app/src/routes/explore`, `app/src/lib/explore.svelte.ts`, an OpenUI component library under `app/src/lib/explore/`.
- Frontend dependencies: `@openuidev/svelte-lang` (MIT, pulls `@openuidev/lang-core`) and `zod`; a prompt-generation script run with Vite's SSR loader.
- Config: `tunelad.explore.*` (flags, model endpoint (default `http://localhost:8100/v1`), model name, concurrency, rate limits, cache TTL, token and time caps).
- Compose: an opt-in `llm` service (llama.cpp `server-cuda`, `ggml-org/Qwen4-35B-A3B-GGUF:Q4_K_M`, about 33 GB of weights in the `llm-models` volume, about 34 GB of RAM when loaded, bound to `127.0.0.1:8100`).
- Valkey: new key prefix `tunelad:explore:*` and channels `tunelad.explore.*` in the existing instance (ADR 0010); no new service and no database change.
- New backend dependency: Bucket4j (Lettuce backend) behind a reusable `RateLimits` port in `infrastructure`, so later limits reuse it.
- Privacy: the model never receives catalogue data. With a hosted endpoint only the Question text (and, for a repair, the previous program and the parser's errors) leaves the server. Defaults keep the assistant off.
- Commit/PR title: `feat(explore): add dashboards and an opt-in generative assistant`.

## Out of scope

- A "Sets from my Repertoire" query: the Repertoire is defined in the glossary but not stored by any module yet.
- Writing data: queries are read-only; the assistant cannot create or edit Sets, Tracks or Tunes, and the component library has no Form or Mutation components.
- Free-form SQL or any direct database access by the model, and any catalogue data in the model's context.
- Comments and other Accounts' private lists in any query.
- Audio, Transcription rendering or ABC generation by the model.
- Conversation memory across Questions beyond a follow-up button that asks a new Question; saved or shareable answers, export.
- Fine-tuning or hosting Thesys's OUI-1 model; multi-node or multi-GPU serving.
- Running the model inside the application process (it is an external endpoint; the sidecar is a separate container).
