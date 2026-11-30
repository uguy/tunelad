# Design

## Context

`GithubTuneDump` and `GithubAlbumDump` each wrap an `infrastructure.CsvDump`, which streams a CSV file through `CsvParser` into `Flux<Map<String,String>>`. `TuneDumpImport.toTune` and `AlbumDumpImport` read those maps by column name. The JSON files in `adactio/TheSession-data/json` are single top-level arrays of flat objects with the same field names as the CSV columns; every value is a string and an unresolved tune has `"tune_id":""`. `tunes.json` is about 24 MB and `recordings.json` about 30 MB. The project runs Spring Boot 4.2 on Java 25.

## Goals / Non-Goals

**Goals:**
- Same import behaviour, read from JSON, with flat memory use.
- Typed rows instead of string maps.

**Non-Goals:**
- Importing more dump files; changing endpoints, counts or skipping rules; keeping CSV as a fallback.

## Decisions

- **Stream-decode with the WebFlux Jackson codec.** `JsonDump.rows(file, Class<T>)` in `infrastructure` returns `Flux<T>` by decoding the response body with `bodyToFlux(type)` on a `Content-Type: application/json` body, which Spring decodes element by element out of the top-level array. Alternative: download the whole array to a `List` (rejected: 30 MB held in memory); keep CsvParser (rejected: it is the code this change removes). GitHub raw serves `text/plain`, so the client must decode with the JSON decoder whatever the content type (explicit `ExchangeStrategies` or `bodyToFlux` on a decoder-forced response); to be confirmed against the live URL in a test.
- **Records next to each `Dump` interface, all fields `String`.** `tune.internal`: `TuneSettingRow`, `AliasRow`; `track.internal`: `RecordingRow`. Fields mirror the JSON names (`tune_id`, `setting_id`, `name`, `type`, `mode`, `abc`, `composer`, ...); unknown fields are ignored. Strings, not `Integer`: the dump quotes every number and uses `""` for no id, which a typed integer would reject and abort the whole stream. Validation stays in the mappers, so a bad row is still skipped and counted. Alternative: typed fields with a lenient deserializer (rejected: more machinery for no gain; `toTune` already parses ids).
- **Mappers take records.** `toTune(TuneSettingRow, aliases)`, the alias map builder and `AlbumDumpImport`'s row reading change signature only; their logic is unchanged.
- **Config.** Property names unchanged; defaults point at `.../main/json`. The base URL constant moves from `CsvDump.DEFAULT_URL` to `JsonDump.DEFAULT_URL`.
- **Reactive.** No blocking call is added; decoding happens on the WebClient's event loop as today.
- **OpenAPI.** Only the two import endpoints' description texts change, to name the JSON files; no endpoint, schema or status changes.

## Risks / Trade-offs

- [GitHub serves `.json` raw files as `text/plain`, so a content-type-driven decoder would refuse them] -> force JSON decoding and cover it with a test that serves `text/plain`.
- [A single malformed element fails the whole array stream, where a bad CSV row used to be one skipped row] -> accepted: the dump is machine-generated; the run ends `failed` with the reason and a rerun resumes.
- [JSON `abc` bodies carry `\r\n` as in the CSV] -> `ThesessionTuneSource.abc` already handles the text; a test keeps a multi-line body.

## Migration Plan

None: nothing is stored from the dump. Rollback is reverting the PR.
