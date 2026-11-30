# Design

## Context

One `pom.xml` at the root is both parent (`spring-boot-starter-parent` 4.2.0) and application: dependencies, annotation processors, spring-boot-maven-plugin (`process-aot`, `build-info`), frontend-maven-plugin (bun install, format, lint, check, build, vitest, Playwright e2e on `app/`), git-commit-id plugin, and a `ci` profile. `app/package.json` copies the built frontend into `../target/classes/static`; `app/e2e/player.test.js` reads fixtures from `../../src/test/resources`.

## Goals / Non-Goals

**Goals:**
- Root aggregator plus one application module; `./mvnw clean verify` and `./mvnw spring-boot:run` from the root behave as before; history kept through `git mv`.
- Layout ready for a sibling `load` module.

**Non-Goals:**
- Behaviour, dependency or test changes; moving `app/`.

## Decisions

- **Module directory `server/`.** `app/` is taken by the frontend; `server/` is short and pairs with it. `backend/` was the alternative; no strong reason to prefer it. The artifact id stays `tunelad`, so the jar name is unchanged.
- **Root keeps the BOM-style shared parts only.** Root: `modelVersion`, parent, `groupId`, `artifactId` `tunelad-parent`, version, `<modules>`, shared properties (versions, `java.version`), `dependencyManagement` (Modulith, jMolecules, Testcontainers BOMs and non-managed versions), and `pluginManagement` for plugin versions where harmless. Server: dependencies, plugins' configuration, frontend build, `ci` profile (it sets playwright args used only there). The server's parent becomes the root, which itself inherits `spring-boot-starter-parent`, so Boot plugin management still applies.
- **`spring-boot:run` from the root.** Running the goal in an aggregator would fail since it is not an application, so the root sets `<defaultGoal>`-free configuration and the documented command becomes `./mvnw spring-boot:run -pl server` (or the root declares the plugin with `<skip>` only in the parent and the CLI uses `-pl server`). If keeping the exact old command is required, `.mvn/maven.config` can hold `-pl`-free defaults; decide at implementation after trying `./mvnw spring-boot:run` unchanged, and record the outcome in the docs.
- **Frontend path.** The frontend-maven-plugin `workingDirectory` becomes `${maven.multiModuleProjectDirectory}/app`; `package.json` copies to `../server/target/classes/static`. Alternative (pass the target dir through an env var from the pom) rejected as extra indirection.
- **Root `/target/` and `package-lock.json`.** The stray root `package-lock.json` (empty) is left alone. `.gitignore` already ignores any `target/`; the root-only `/target/` line stays harmless.
- **Reactive stance:** nothing in the request path changes.

## Risks / Trade-offs

- `spring-boot:run` from the root may need `-pl server`; mitigated by trying it first and documenting the final command in AGENTS.md, CONTRIBUTING.adoc and README.adoc.
- `${project.basedir}` based paths and `git-commit-id` (looks for `.git` in the module) may break: it is configured not to fail, but `git.properties` content must be checked in the built jar.
- CI cache/paths filters (`**` patterns) already cover the move; Dependabot's `maven` ecosystem directory must point to `/` and still see `server/pom.xml` (verify `.github/dependabot.yml`).
- Large rename diff: do the `git mv` in its own commit so history follows.
