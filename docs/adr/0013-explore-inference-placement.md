---
status: proposed
---

# Explore answers Questions with a model behind an OpenAI-compatible endpoint, off by default, with its state in the shared Valkey

The Explore page shows Dashboards, which need no model, and lets an Account ask a Question, which a language model answers by choosing read-only queries and composing a layout from them (change `add-explore-generative-ui`). This record fixes where that model runs, what may be sent to it, and where the queue and the cache live. It is a draft: the default endpoint is chosen after the evaluation of that change, and this record is then set to accepted.

## Decisions

- **The model is an external endpoint, never part of the application.** The application calls an OpenAI-compatible chat endpoint over its reactive `WebClient`. Where it runs is configuration: a local `llama-server` or Ollama (a mixture-of-experts model that runs from system RAM, such as `gpt-oss:20b`), or a hosted model. No inference runs in the application process or in its container.
- **Off by default, in two steps.** `tunelad.explore.enabled` turns on the Dashboards; `tunelad.explore.assistant.enabled`, with an endpoint configured, turns on Questions. Without the second, nothing leaves the server.
- **What may leave the server.** With a hosted endpoint, the text of a Question and the results of the queries it ran: names and ids of Tunes, Sets and Artists, and counts. Never Comments, never another Account's Playlists or Favourites, never audio, tokens or Account identities. The catalogue text is passed to the model only as data in tool results, never inside the system prompt, and the model has no tool that writes.
- **Questions, the queue, the cache and the limits live in the shared Valkey of ADR 0010**, under `tunelad:explore:*` and `tunelad.explore.*`, so that they hold across replicas. Values are JSON, never JDK serialization. The rate limit uses Bucket4j on the same Valkey, behind a port in `infrastructure` that later limits reuse. No new service and no database table.
- **Valkey stays best effort (ADR 0010).** While it is down, new Questions are refused with 503 and a running one fails; Dashboards do not use it and keep working. A restart empties the queue and the cache.

## Considered options

- **Hosted model only:** rejected as the default, catalogue data would leave the server unasked; it stays a configuration choice.
- **Inference inside the application or its container:** rejected, a CPU-bound model would compete with request handling and tie the release to a model file.
- **A database table for the queue:** rejected, a short-lived queue does not need a Liquibase changelog and polling; the cost is losing the queue on a Valkey restart.
- **In-memory queue and limits per instance:** rejected, the limits would multiply with the replicas and a Question could be read only on the instance that created it.

## Consequences

- A deployment that enables the assistant with a hosted endpoint shares catalogue names and counts with that provider; the operator makes that choice knowingly.
- The model endpoint is a single shared resource, so the concurrency limit is global (a Valkey semaphore), and a slow local model means queued Questions.
- A misleading but well-formed answer is possible, since the model chooses which figures to show; every figure links to its Tune, Set or Artist, and none is typed by the model.
