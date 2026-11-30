## 1. Branch
- [x] 1.1 Create `feat/gatling-seed-through-the-rest-api` from an up-to-date `main`

## 2. Building blocks
- [x] 2.1 `SeedConfig` (system properties, env fallback, defaults) and `WavGenerator` (valid unique tiny WAV) with plain JUnit-free sanity check by running (or a small main) that the header is valid and two indices give different bytes
- [x] 2.2 `SeedState` pre-count helper: pages `GET /api/tunes|albums|tracks|sets` and track comments to find which seed indices exist
- [ ] 2.3 Commit: `feat(load): add seed config, wav generator and existing-data lookup`

## 3. Seed simulation
- [x] 3.1 `SeedSimulation`: chained scenarios Tunes → Sets and Albums → Tracks (multipart WAV, `setId`, `performances`) → Comments, as `alice`, with parallel injection from config
- [x] 3.2 Run it against an empty local stack: counts match targets through the API; run again: nothing added; raise a target: only the difference is added
- [x] 3.3 Check the backend log and Identification state after seeding: no noisy waveform or tag indexing failure from the fake audio; adjust the generated audio or record the finding (and file an issue if the server needs a change)
- [ ] 3.4 Commit: `feat(load): seed the database through the rest api`

## 4. Docs
- [x] 4.1 `load/README.adoc`: seeding section (command, targets, idempotence, one seed at a time, measured duration, fake-audio finding)
- [x] 4.2 Update `GLOSSARY.md` only if a term changed (none expected)
- [ ] 4.3 Commit: `docs(load): explain how to seed the database`

## 5. Finish
- [ ] 5.1 Run `./mvnw clean verify` (the load module must stay out of it)
- [ ] 5.2 Archive the change on the branch, then open the PR titled `feat(load): seed the database through the rest api` with `Closes #927` in the body
