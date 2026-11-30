# Proposal

## Why

The Tune and Album imports read the CSV files of adactio/TheSession-data through a hand-written CSV parser (`CsvParser`), which has to cope with quoted fields holding line breaks (the ABC bodies). The same repository publishes the same data as JSON arrays of flat objects, which Jackson already decodes and streams with the WebFlux codecs. Reading the JSON removes the parser and moves the dump reading onto the stack the project is meant to exercise.

## What Changes

- The Tune import downloads `json/tunes.json` and `json/aliases.json`; the Album import downloads `json/recordings.json`. Both replace their CSV counterparts. No CSV fallback.
- Each array is stream-decoded with Jackson into a `Flux` of typed records mirroring the JSON (all fields `String`, unknown fields ignored). Nothing is buffered whole or stored.
- `CsvDump` becomes a generic `JsonDump`; `CsvParser` and its test are deleted once nothing else uses them.
- The default of `tunelad.tune.dump-url` and `tunelad.track.dump-url` moves to `.../main/json`; the property names stay.
- Behaviour is otherwise unchanged: same endpoints, same rules (first setting only, skipped rows, rerun and resume), same progress counts. Nothing new is imported (`tune_popularity.json`, `sessions.json`, `events.json` stay unused).
- No breaking REST API change; the OpenAPI descriptions of the two import endpoints name the JSON files, and nothing else about them changes.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `tune`: "Bulk import of thesession.org Tunes" now names `json/tunes.json` and `json/aliases.json`.
- `track`: "Import Albums from thesession.org recordings" now names `json/recordings.json`.

## Impact

- Modules: `tune` (`GithubTuneDump`, `TuneDump`, `TuneDumpImport`), `track` (`GithubAlbumDump`, `AlbumDump`, `AlbumDumpImport`), `infrastructure` (`CsvDump` to `JsonDump`, `CsvParser` removed). Backend only; no UI.
- Tests: `TuneDumpImportTest`, `TuneDumpImportApiTest`, `AlbumDumpImportApiTest` serve JSON instead of CSV; `CsvParserTest` goes.
- Docs: GLOSSARY unchanged ("data dump" is format-neutral).
- Suggested PR title: `refactor(tune): import the thesession.org dump from its json files`.

## Out of scope

- Importing other dump files (popularity, sessions, events).
- Unattended enrichment and the "to review" filter (ADR 0003) and the import workflow diagram.
- Adopting Apache Camel (evaluated separately in `docs/research/apache-camel-import-workflow.md`).
- Changing import semantics, endpoints or the artist-id-as-name behaviour of the Album import.
