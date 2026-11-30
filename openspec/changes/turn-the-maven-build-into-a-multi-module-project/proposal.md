Issue: #929

## Why

The root `pom.xml` is the application. The roadmap (#925) adds a Gatling `load` module, and Maven needs an aggregator with `pom` packaging at the root to host several modules. This slice only reshapes the build so the next slice can add `load`; it changes no behaviour.

## What Changes

- The root `pom.xml` becomes an aggregator (`pom` packaging, parent `spring-boot-starter-parent`) that keeps shared properties, the version and the dependency-management BOMs.
- The application moves with `git mv` into a new module directory `server/`: `src/` and its own `pom.xml` (same `groupId`/`artifactId` `org.tunelad:tunelad`, so the jar is still `tunelad-<version>.jar`), including the frontend-maven-plugin build of `app/`.
- `app/` (SvelteKit) stays where it is. Its `build` script copies to `../server/target/classes/static`, and the plugin's working directory becomes `${maven.multiModuleProjectDirectory}/app`.
- Every path that moves is updated: `.github/workflows/workflow-build.yml`, `AGENTS.md` (map and commands), `CONTRIBUTING.adoc`, `README.adoc`, `app/README.md`, `app/e2e/player.test.js` (reads `src/test/resources`), `.gitignore`, IDE files if tracked, `openspec/config.yaml` if it names a moved path.
- `./mvnw clean verify` from the root still runs the same tests and stays the CI gate; `./mvnw spring-boot:run` from the root keeps working.

Modulith modules affected: none (code only moves). REST API: untouched, no OpenAPI change. UI: untouched. Not breaking.

Proposed PR title: `build: turn the maven build into a multi-module project`.

## Capabilities

### New Capabilities
None.

### Modified Capabilities
None. Build tooling only, so the change declares `skip_specs: true`.

## Impact

- `pom.xml` (split into root aggregator and `server/pom.xml`), `src/**` (moved to `server/src/**`), `app/package.json`, `app/e2e/player.test.js`, `.github/workflows/workflow-build.yml`, `.gitignore`, docs listed above.
- `GLOSSARY.md`: no domain term changes.
- The ADRs are not concerned.

## Out of scope

- The Gatling `load` module itself (next slice).
- Moving `app/` or `sidecar/`, changing versions, dependencies, plugins or test selection.
- Any behaviour, REST or UI change.
