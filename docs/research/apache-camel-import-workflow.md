# Apache Camel for the import tasks

Researched 2026-11-30 for the import workflow (`docs/diagrams/import-workflow.puml`). Web search plus a read of the code; nothing was tried. Items marked **unverified** need a check before building on them.

## Question

Could Apache Camel implement the import tasks? The import is unattended: it goes as far as it can with no human in the loop, and anything only partly filled in ends in the derived "to review" filter (ADR 0003).

## Constraints from the project

- Spring Boot 4.2, Java 25, WebFlux and R2DBC: no blocking call on a request path (`AGENTS.md`).
- Modules talk only through events and `command`/`event` named interfaces. If Camel is adopted, it lives **inside one module** and never becomes a bus between modules.
- The project is also a way to learn Spring Modulith, WebFlux and R2DBC: idiomatic use of those wins over shortcuts.

## Facts found

- Camel 4.19.0's release notes say camel-spring-boot moved to Spring Boot 4 (JDK 21 minimum). A Red Hat article (2026-06-17) says its 4.18 build is the last on Spring Boot 3. Support for Spring Boot 4 is therefore recent: **unverified** against a 4.2 application.
- `camel-reactive-streams` bridges Camel with Reactor and supports backpressure, but runs its own engine pool (default 10 threads). Virtual threads are opt-in in Camel 4 and the manual does not list this component as benefiting from them: **unverified** whether it uses them.
- No R2DBC component was found; Camel's SQL/JDBC components are blocking: **unverified**.

Sources: <https://camel.apache.org/releases/release-4.19.0/>, <https://developers.redhat.com/index.php/articles/2026/06/17/whats-new-red-hat-build-apache-camel-4-18>, <https://camel.apache.org/components/reactive-streams-component.html>, <https://camel.apache.org/manual/virtual-threads.html>.

## The three import tasks

| Task | What Camel would give | What it costs | Verdict |
|---|---|---|---|
| **(a) Dump import** (read a large JSON array, transform, write) | Splitter over a JSON array, a connector for GitHub | The write path (R2DBC, one transaction per Album, event publication) stays in Reactor anyway; Camel would only wrap the read | **No.** `WebClient` plus Jackson streaming into a `Flux` already does it |
| **(b) Per-file pipeline** (waveform, WMA, tags, Artist, Album, Tunes) | Parallel branches, routing on conditions | Each step belongs to a different module and already reacts to an event (`track`, `identification`, `media`, `enrichment`). Routes spanning them would bypass module boundaries | **No.** Modulith events already are the orchestration |
| **(c) Enrichment source chain** (ADR 0003: ordered sources, first answer wins, skip a source that is down, rate limits) | Timeout, retry, circuit breaker, throttler, dead-letter handling, many ready connectors | A new dependency with a blocking engine bridged to Reactor, a second DSL and its own observability, in a module that is otherwise plain Reactor | **Possible, not now.** "First answer in a fixed order" is one `Flux.concat(...).next()` with a per-source timeout |

## Where Camel would win

- Many sources or protocols (SFTP, S3, IMAP, queues, scheduled polling): a connector beats a hand-written adapter once there are many.
- Declarative retry, throttling and dead-letter handling shared by all sources, instead of repeating Reactor operators.
- Routes readable as a diagram, close to `import-workflow.puml`.

None of these is a need today: ADR 0003 lists thesession.org, Wikipedia and Spotify, each behind one source abstraction.

## Recommendation

Do not adopt Camel for the dump import or the per-file pipeline. Build the enrichment module on Reactor with a source abstraction and per-source timeout, as ADR 0003 describes. Revisit Camel inside `enrichment` only if sources grow past a handful or one needs a protocol Spring has no client for. At that point, spike it there and write an ADR, since it would be a hard-to-reverse dependency.
