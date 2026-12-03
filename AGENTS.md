# Tune Lad

Project description lives in the [README](README.adoc) file in the presentation section.

## Map

- `server/src/main/java/org/tunelad/<module>` - backend (Maven module `server`; the root `pom.xml` is the aggregator), one Spring Modulith module per package (list them with `ls server/src/main/java/org/tunelad`; each declares its dependencies in `package-info.java`)
- `server/src/main/resources/db/changelog` - Liquibase changelogs
- `app/` - SvelteKit + Tailwind frontend; shared state in `app/src/lib/*.svelte.ts`
- `load` - Gatling simulations (opt-in `load` profile, outside the CI gate)
- `sidecar/identification` - separate Rust service for audio identification (`cargo fmt`, `cargo clippy -D warnings`, `cargo test`; CI job `sidecar`)
- `openspec/specs/<module>` - current behaviour per module; `openspec/changes` - changes in flight
- `GLOSSARY.md`, `docs/adr/` - domain language and decisions

## Commands

- `docker compose up -d` - PostgreSQL, Keycloak and the observability stack for running locally; Docker must also run for tests (Testcontainers)
- `./mvnw clean verify` - the CI gate (frontend lint + check, Java unit and integration tests, vitest, Playwright e2e). `test` runs fast Java unit tests; `verify` also runs Failsafe integration tests. `-DskipITs` skips Java and frontend integration tests, `-DskipTests` skips all tests
- `./mvnw -o verify -pl server -DskipFrontend` - backend loop, what the CI server job runs (it does not `clean`); about 10 minutes, so run only the classes you touched with `-Dtest=NoSuch -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=<Name>IT -Dfailsafe.failIfNoSpecifiedTests=false`
- `./mvnw spring-boot:run -pl server` - run the backend (the root is an aggregator, so name the module)
- `./mvnw -Pload -pl load gatling:test` - Gatling load tests against the local stack, opt-in (`load/README.adoc`)
- `cd app && bun run dev` - frontend with live reload; `bun run format` before committing (CI only checks)
- `node docs/images/screenshots.mjs` (needs a build) retakes the README screenshot

## Domain language

Read `GLOSSARY.md` before naming a domain concept in code, tests, specs, issues or PRs, and use its terms verbatim (it lists terms to avoid).
Read the `docs/adr/` entries for the area you are changing; surface any contradiction with an ADR instead of overriding it.

## Backend rules

- Allowed module dependencies live in each module's `package-info.java` (`allowedDependencies`). Only `@NamedInterface` packages (`track::command`, `track::event`, ...) are visible to other modules. `ModularApplicationTests` fails the build on violations.
- Cross-module side effects go through events.
- Stay reactive: no blocking call on a WebFlux request path.
- Every behaviour change ships with a test; REST changes update the OpenAPI description.

## Architecture: hive and hexagonal modules

Follow the principles of the [hive pattern](https://gitlab.com/beyondxscratch/hive-pattern/-/blob/main/CLAUDE.md), applied to each Modulith module (`track`, `tune`, `media`, ...), which is one hexagon (a hive cell):

- **Inbound ports** are the module's published API: the service interface and DTOs at the package root, and `command` and `event` (the `@NamedInterface` packages). Another module uses only these. Keep a new port small, one use case, with a single reason to change.
- **Domain and services** live in `internal`. Rules (validation, kinds, ordering, provenance) go in plain classes and methods that need no Spring, no database and no HTTP types, so a Mockito or plain unit test covers them. Never let `web` or `db` types (`ServerHttpRequest`, rows, R2DBC entities) reach `internal` services.
- **Outbound ports** are the interfaces in `internal` (`Artists`, `Albums`, `Tracks`, `CoverStore`, `TuneSource`, ...). Adapters implement them: `internal/db` for R2DBC, `web` for REST. A module reaches another one only through its inbound ports or its events, never through its adapters or tables.
- **Left adapters** (`web`) translate HTTP to a command or query and a result to a resource: resource-oriented URLs, 201 with `Location` on creation, the complete representation in the answer, not an operation message.
- Express absence as `Mono.empty()` or `Optional`, never `null`. Use records and value objects for concepts (`ArtistKind`, `AccountRef`, cursors) rather than bare strings and ints. Records use `name()`, not `getName()`.
- Write the test first for a new rule. Comments (Javadoc included) say why or state a rule, never what the code does.

Deliberate differences from the hive pattern: Spring annotations stay on service classes (`@Service`, `@ReactiveTransactional`), not only in adapters; tests mock outbound ports with Mockito (never the domain objects under test) to keep the build fast; test classes are named `*Test` and `*IT`, not `*Should`.

## Tests

- `*Test` is a unit test with Mockito or plain objects, run by Surefire, with no Spring context. This is the default: a rule, a validation, a mapping or a parser is tested here, mocking only outbound ports.
- `*IT` extends `AbstractApiTest`, runs under Failsafe and shares one application context. Keep it for what needs the database, HTTP, transactions, paging or live events, with one representative case per behaviour.
- Every distinct context (`@TestPropertySource`, `@Import`, `@TestConfiguration`, `@DynamicPropertySource`, `@MockitoBean`) is a slow extra start: avoid them, and when unavoidable reuse the same configuration across classes so Spring caches it (see `OnRequestIT`).
- Reuse the shared test support instead of adding a listener, stub server or fake: `EventRecorder`, `TestStubHttpServer`, `TestTuneSource`, `TestAlbumDumpConfiguration`, `TestApiTestConfiguration`. ffmpeg and ffprobe are stubbed unless the test sets `tunelad.test.stub.ffmpeg=false`.
- A test that changes session state or schemas uses `PostgresContainerDefinition.newJdbcConnection()`, never the shared pool.
- Tests that count live events call `follow()` only after setup is delivered (it waits for it).
- Background plan and measurements: `docs/plans.md`.

## Frontend rules

- Colours come from theme tokens (`bg-surface`, `text-ink`, `bg-accent`, ...) in `app/src/app.css`; raw colours and `dark:` pairs break `palette.test.ts`. See `app/README.md`.
- Pages refetch on live events with `refreshOnLive`.
- Playwright e2e tests mock the API with `page.route`.
- Keep the UI package thin, the UX optimal and accessibility best practices followed.
- Use the Svelte MCP server (`svelte-autofixer`) when writing Svelte components.

## Planned changes (OpenSpec)

Features go through OpenSpec: `/next-slice` picks a roadmap issue, then `/openspec-propose`, `/openspec-apply-change`, `/openspec-archive-change` (archive on the feature branch before merge). `/openspec-explore` is for thinking first. Rules live in `openspec/config.yaml`.

## Git workflow

- Work on `<type>/<short-kebab-name>` branched from an up-to-date `main`; `main` stays untouched.
- Commits and the PR title are Conventional Commits: `<type>(<scope>): <lowercase subject>`. Types: feat, fix, docs, refactor, perf, test, build, ci, chore, revert; `!` marks breaking changes. Scopes: module names, `api`, `ui`, `deps`, `deps-dev`, `ci`, `openspec`. Config in `commitlint.config.mjs`.
- PRs target `main` and are squash-merged, so the PR title becomes the commit on `main`.
- Push and open the PR once `./mvnw clean verify` passes, unless the change touches no code.

## Issues

GitHub Issues on `uguy/tunelad` via `gh`: see `docs/agents/issue-tracker.md` and `docs/agents/triage-labels.md`.

## Model choice

Match the model to the task; escalate when a cheaper one stalls or gets it wrong.

- **Haiku** - lookups and mechanical edits: finding files or usages, reading logs, archiving or syncing OpenSpec changes, renames, formatting, dependency bumps.
- **Sonnet** - the default for well-specified work: implementing an OpenSpec task group, writing tests, small bug fixes, PR bodies, verifying a change.
- **Opus** - judgement-heavy work: `/openspec-propose`, `/openspec-explore`, `/openspec-update-change`, module boundaries and event design, ADRs, hard bug diagnosis, code review.

Delegate to subagents with an explicit `model` (`Explore` on haiku for searches; `general-purpose` on sonnet for implementation).
