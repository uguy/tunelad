# Proposal

## Why

Accounts can browse Tunes, Sets and Tracks one list at a time, but nothing answers questions that cut across them: which Dance types dominate the catalogue, which Tunes are most often played together in Sets, which Sets use only Tunes in my Repertoire. A generative UI lets an Account ask such a question in words and get a purpose-built view, without the project shipping one screen per question. Thesys's OpenUI is the candidate for describing that view. Local inference is slow and the hardware is modest (4 GB VRAM, 64 GB RAM, 50–100 Accounts), so the data path and the useful part of the feature must not depend on the model.

## What Changes

- New Modulith module `explore`, allowed to depend only on the published ports of `tune`, `set`, `track`, `favourite` and `account`.
- **Dashboards (no LLM)**: a fixed list of statistics views (Dance type distribution, most played Tunes, Tunes most often played together, Artists by Track count, Tracks added over time, keys distribution) served as a layout plus data, rendered by the UI.
- **Explore tools**: the same read-only, typed queries as small tools, each run as the calling Account through the other modules' published ports. They back both the Dashboards and the assistant.
- **Assistant (LLM, opt-in)**: an Account types a Question; the module asks an OpenAI-compatible model (local llama.cpp or Ollama, or a hosted one, by configuration) to pick tools and compose a layout from a small component library. The answer streams to the browser; numbers come from tool results by reference, never from model text.
- **Guard rails**: queue, global concurrency limit, per-Account rate limit and answer cache kept in the existing shared Valkey (so they hold across application instances), cap on tool calls per Question, cache keyed by normalised Question and a shared data version bumped by tune, set and track events, tool results treated as untrusted data, plain-text fallback when a layout is malformed.
- New small inbound ports for statistics in `tune`, `set` and `track` (today they only look records up by id). No new REST endpoints on those modules.
- UI: route `/explore` with the Dashboards, a Question box, streaming, cancel, text fallback and a text alternative for every chart. Components use theme tokens only.
- New REST resources under `/api/explore`; the OpenAPI description gains them. Nothing existing changes, so **no breaking API change**.
- Feature flags: the module is off by default (`tunelad.explore.enabled`), the assistant is a second opt-in (`tunelad.explore.assistant.enabled`).
- Decision record: where inference runs and what leaves the server (ADR). Open spike: whether OpenUI's renderer can host Svelte components; otherwise a small Svelte renderer for a JSON component tree.

## Capabilities

### New Capabilities
- `explore/dashboards`: the statistics Dashboards and the typed, Account-scoped queries behind them, served without any model.
- `explore/assistant`: answering a free-text Question with a model-composed layout over the same queries, with its limits, caching and failure behaviour.

### Modified Capabilities
<!-- None: tune, set and track gain internal ports only; their REST behaviour does not change. -->

## Impact

- Modules: new `explore`; `tune`, `set`, `track` gain statistics ports (published API, no behaviour change); `live` is read for events that invalidate cached answers (it does not change).
- REST: new `/api/explore/**`, OpenAPI description updated. UI: new route `app/src/routes/explore`, `app/src/lib/explore.svelte.ts`, chart and table components.
- Config: `tunelad.explore.*` (flags, model endpoint, model name, API key, concurrency, rate limit, tool-call cap, cache TTL).
- Valkey: new key prefix `tunelad:explore:*` and channels `tunelad.explore.*` in the existing instance (ADR 0010); no new service and no database change.
- New backend dependency: Bucket4j (Lettuce backend) behind a reusable `RateLimits` port in `infrastructure`, so later limits reuse it.
- Dependencies: possibly the OpenUI packages in `app/` (depends on the renderer spike); the LLM is called with the existing reactive `WebClient`.
- Privacy: with a hosted model, Question text and tool results leave the server. Defaults keep the assistant off; an ADR records the decision.
- Commit/PR title: `feat(explore): add dashboards and an opt-in generative assistant`.

## Out of scope

- A "Sets from my Repertoire" query: the Repertoire is defined in the glossary but not stored by any module yet.
- Writing data: tools are read-only; the assistant cannot create or edit Sets, Tracks or Tunes.
- Free-form SQL or any direct database access by the model.
- Comments and private lists of other Accounts as tool inputs (Playlists and Favourites only for the calling Account).
- Audio, Transcription rendering or ABC generation by the model.
- Conversation memory across Questions, saved or shareable answers, export.
- Fine-tuning or hosting Thesys's OUI-1 model; GPU or multi-node serving.
- Running the model inside the application process or the container stack (it is an external endpoint).
