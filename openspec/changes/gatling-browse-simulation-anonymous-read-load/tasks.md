## 1. Branch

- [x] 1.1 Create branch `feat/gatling-browse-simulation` from an up-to-date `main`

## 2. Browse simulation

- [x] 2.1 Add `BrowseConfig` (peak rate, ramp and hold durations; system property, then env var, then default; validated) (validated at start-up; Gatling has no unit-test harness here, the simulation run is the test)
- [x] 2.2 Add `BrowseSimulation`: discover Track, Tune and Set ids in `before()` (clear failure on an empty stack), the anonymous read mix with named requests, status and field checks, ramping open injection, no failing assertions
- [x] 2.3 Run it against a seeded local stack and confirm the report lists throughput and latency per request
- [ ] 2.4 Commit: `feat(load): add a gatling browse simulation for anonymous reads`

## 3. Documentation

- [x] 3.1 Document the simulation, its settings and how to read the HTML report in `load/README.adoc`
- [x] 3.2 Check `GLOSSARY.md` terms used (Track, Tune, Set, Performance, Comment); no new term expected
- [ ] 3.3 Commit: `docs(load): explain how to read the browse report`

## 4. Finish

- [ ] 4.1 Run `./mvnw clean verify`
- [ ] 4.2 Archive the change on the branch (`/openspec-archive-change`)
- [ ] 4.3 Push and open the PR titled `feat(load): add a gatling browse simulation for anonymous reads`, body with `Closes #928`
