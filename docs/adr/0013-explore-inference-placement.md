---
status: accepted
---

# Explore answers Questions with a model behind an OpenAI-compatible endpoint, off by default, with its state in the shared Valkey

The Explore page shows Dashboards, which need no model, and lets an Account ask a Question, which a language model answers by writing an OpenUI Lang program: a layout whose `Query(...)` calls name the read-only queries the browser then runs (change `add-explore-generative-ui`). This record fixes where that model runs, what may be sent to it, and where the queue and the cache live.

## Decisions

- **The model is an external endpoint, never part of the application.** The application calls an OpenAI-compatible chat endpoint over its reactive `WebClient`. Where it runs is configuration: a local `llama-server` or Ollama (a mixture-of-experts model that runs from system RAM, such as `gpt-oss:20b`), or a hosted model. No inference runs in the application process or in its container.
- **Off by default, in two steps.** `tunelad.explore.enabled` turns on the Dashboards; `tunelad.explore.assistant.enabled`, with an endpoint configured, turns on Questions. Without the second, nothing leaves the server.
- **What leaves the server.** Only the text of a Question and, when the program does not parse, the parser's errors for one repair round, besides the fixed system prompt. The model never receives query results: it writes `Query(...)` calls and the browser fetches the figures from the application's own endpoints, so no name, id or count of the catalogue, no Comment, no other Account's Playlists or Favourites, no audio, token or Account identity reaches the endpoint, local or hosted. The model has no tool that writes, and no figure in an answer is typed by the model.
- **The default endpoint is a llama.cpp sidecar.** `docker compose --profile llm up -d llm` serves `ggml-org/Qwen4-35B-A3B-GGUF:Q4_K_M` (a mixture of experts, Apache-2.0) at `http://localhost:8100/v1`, the default `tunelad.explore.assistant.endpoint`. It needs about 33 GB of weights (downloaded once into the `llm-models` volume) and about 34 GB of RAM once loaded, with the experts in RAM and the rest on a 4 GB GPU, one slot and a 16k context. A smaller quantisation or a hosted model is a configuration change.
- **Questions, the queue, the cache and the limits live in the shared Valkey of ADR 0010**, under `tunelad:explore:*` and `tunelad.explore.*`, so that they hold across replicas. Values are JSON, never JDK serialization. The rate limit uses Bucket4j on the same Valkey, behind a port in `infrastructure` that later limits reuse. No new service and no database table.
- **Valkey stays best effort (ADR 0010).** While it is down, new Questions are refused with 503 and a running one fails; Dashboards do not use it and keep working. A restart empties the queue and the cache.

## Considered options

- **Hosted model only:** rejected as the default, the Questions would leave the server unasked and the operator would depend on a provider; it stays a configuration choice.
- **Inference inside the application or its container:** rejected, a CPU-bound model would compete with request handling and tie the release to a model file.
- **A database table for the queue:** rejected, a short-lived queue does not need a Liquibase changelog and polling; the cost is losing the queue on a Valkey restart.
- **In-memory queue and limits per instance:** rejected, the limits would multiply with the replicas and a Question could be read only on the instance that created it.

## Consequences

- A deployment that enables the assistant with a hosted endpoint shares the text of its Accounts' Questions with that provider; the operator makes that choice knowingly. The catalogue stays on the server.
- The default model needs a machine with about 34 GB of free RAM next to the stack; without it, leave the assistant off and keep the Dashboards.
- The model endpoint is a single shared resource, so the concurrency limit is global (a Valkey semaphore), and a slow local model means queued Questions.
- A misleading but well-formed answer is possible, since the model chooses which figures to show; every figure comes from a query the system ran, and none is typed by the model.

## Measured

Evaluation of 2026-12-10 against the default sidecar (84 runs: 28 Questions, 3 times each, the committed prompt, the real parser; details in `docs/plans.md`, "Explore assistant evaluation", and design D9 of the change):

- All 84 programs parsed at the first attempt, and every query Question used the expected queries with the expected arguments, with no invented query name.
- Generation about 22 tokens/s. A warm answer: first token a median 0.4 s, total a median 7.8 s, p90 11.6 s, at most 14.5 s. At concurrency 1, 50 to 100 Accounts asking in the same minute queue for minutes.
- Caveats: 8% of the runs (7 of 84) wrote music-theory digits such as time signatures in text-only definitions, against the prompt rule "no figures in text"; they are not catalogue figures, and the rule is not tuned yet. The cold start (about 22 s for the prompt alone, from the spike) was not re-measured. The repair round was never triggered, so its cost is estimated, not measured. One deployment, one temperature (0.2), English Questions, no real catalogue data.
