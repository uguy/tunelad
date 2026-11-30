# Tasks

## 1. Branch

- [x] 1.1 Create `build/maven-multi-module` from an up-to-date `main`

## 2. Move the application into `server/`

- [x] 2.1 `git mv src server/src` and `git mv pom.xml server/pom.xml` in one commit (`build: move the application into the server module`) so history follows
- [x] 2.2 Write the root aggregator `pom.xml` (`pom` packaging, artifact id `tunelad-parent`, `<modules>server</modules>`, shared properties and `dependencyManagement`); make `server/pom.xml` inherit it with artifact id `tunelad` unchanged
- [x] 2.3 Point the frontend-maven-plugin at `${maven.multiModuleProjectDirectory}/app`; update `app/package.json` build copy to `../server/target/classes/static` and `app/e2e/player.test.js` fixtures path to `server/src/test/resources`
- [x] 2.4 Check `./mvnw spring-boot:run` from the root; if it needs `-pl server`, adopt that command everywhere
- [x] 2.5 Check the built jar is still `server/target/tunelad-<version>.jar` and `git.properties`/build-info are present

## 3. Update paths and docs

- [x] 3.1 `.github/workflows/workflow-build.yml` (artifact/report paths if affected), `.github/dependabot.yml`, `.gitignore`, tracked IDE files, `openspec/config.yaml` if they name moved paths
- [x] 3.2 `AGENTS.md` map (`server/src/main/java/...`, `server/src/main/resources/db/changelog`, `server/`) and commands, `CONTRIBUTING.adoc` (jar location, changelog path, `ImporterTest` link), `README.adoc`, `app/README.md`
- [x] 3.3 `docs/images/screenshots.mjs`: confirm nothing moved is referenced, update if so
- [x] 3.4 `GLOSSARY.md`: no term changes, nothing to update

## 4. Verify and ship

- [x] 4.1 Run `cd app && bun run format`, then `./mvnw clean verify` from the root and confirm it runs the same tests as before
- [x] 4.2 Archive the change on the feature branch (`/openspec-archive-change`)
- [x] 4.3 Push and open the PR titled `build: turn the maven build into a multi-module project` with `Closes #929` in the body
