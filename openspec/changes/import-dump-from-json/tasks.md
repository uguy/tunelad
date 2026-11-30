# Tasks

## 1. Branch

- [x] 1.1 Create `refactor/import-dump-from-json` from an up-to-date `main` (verify: `git branch --show-current`).

## 2. JsonDump in infrastructure

- [x] 2.1 Add `JsonDump` (`DEFAULT_URL` = `.../main/json`, `rows(file, Class<T>)` returning `Flux<T>`, decoded as JSON whatever the content type, unknown fields ignored). Verify with a `JsonDumpTest` that streams a multi-element array served as `text/plain`, ignores an unknown field and keeps a value with `\r\n`.
- [x] 2.2 Commit: `refactor(tune): stream the dump from its json files` (`./mvnw test -Dtest=JsonDumpTest`).

## 3. Tune import

- [x] 3.1 Add `TuneSettingRow` and `AliasRow` in `tune.internal`; change `TuneDump` and `GithubTuneDump` to return them from `tunes.json` and `aliases.json` through `JsonDump`; make `TuneDumpImport` (`toTune`, `addAlias`) take the records.
- [x] 3.2 Update `TuneDumpImportTest` and `TuneDumpImportApiTest` to serve JSON (skipped rows, first setting only, aliases, rerun, resume, download failure). Verify: `./mvnw test -Dtest='TuneDumpImport*'`.

## 4. Album import

- [x] 4.1 Add `RecordingRow` in `track.internal`; change `AlbumDump`, `GithubAlbumDump` (`recordings.json`) and `AlbumDumpImport` to use it.
- [x] 4.2 Update `AlbumDumpImportApiTest` to serve JSON, including a `"tune_id":""` row that stays unresolved. Verify: `./mvnw test -Dtest=AlbumDumpImportApiTest`.

## 5. Remove CSV

- [x] 5.1 Delete `CsvDump`, `CsvParser` and `CsvParserTest` after confirming with a search that nothing else uses them. Verify: `./mvnw test` compiles and passes; `ModularApplicationTests` stays green.

## 6. Specs and delivery

- [ ] 6.1 Run `openspec validate import-dump-from-json`; `README.adoc` and `GLOSSARY.md` need no change (confirm by search for "csv").
- [ ] 6.2 Run `./mvnw clean verify` and fix anything it reports.
- [ ] 6.3 Open a PR titled `refactor(tune): import the thesession.org dump from its json files` once verify passes.

## Workflow follow-up

- Archive the change on the feature branch before merge (`/openspec-archive-change`).
