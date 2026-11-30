## 1. Branch
- [x] 1.1 Create `build/gatling-load-module` from an up-to-date `main`

## 2. Load module and smoke simulation
- [x] 2.1 Add `load/pom.xml` (Gatling 3.16.1, plugin 4.22.3) and the opt-in `load` profile in the root `pom.xml`; confirm `./mvnw clean verify` does not build it
- [x] 2.2 Auth helper: password-grant token for `alice`, base URLs overridable by system properties
- [x] 2.3 Smoke simulation (`GET /api/tracks` anonymous, `GET /api/me` with token), assertions on 200
- [x] 2.4 Run it against the local stack on JDK 25: confirm the HTML report under `load/target/gatling/`; record the Java 25 verdict in `design.md`
- [ ] 2.5 Commit: `build(load): scaffold gatling load module with smoke simulation`

## 3. Docs
- [x] 3.1 `load/README.adoc`: prerequisites, run command, report location, how to read the report
- [x] 3.2 Link it from `README.adoc`/`CONTRIBUTING.adoc` where modules or commands are listed; update `AGENTS.md` commands if appropriate
- [x] 3.3 Update `GLOSSARY.md` if a term changed (none expected)
- [x] 3.4 Commit: `docs(load): explain how to run the gatling simulations`

## 4. Finish
- [ ] 4.1 Run `./mvnw clean verify` (load module must stay out of it)
- [ ] 4.2 Archive the change on the branch, then open the PR titled `build(load): scaffold gatling load module with smoke simulation` with `Closes #926` in the body
