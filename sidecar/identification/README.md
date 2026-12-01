# identification sidecar

Hears which tunes are played in a recording. It runs [Cadence](https://github.com/Batpapa/Cadence)'s recognition engine
(FolkFriend's query engine, the note decoder, the Viterbi segmenter) as a native Rust service, behind a small HTTP API that
the application's `identification` module calls. See `NOTICE` for the licences, and `docs/research/identification-sources.md`
for why.

## API

- `POST /identify[?tunes=<id>,<id>]`: the body is the audio in any format ffmpeg reads. `tunes` are thesession.org tune
  ids (the Tunes of the Track's Set); only those can be reported. Without `tunes` every tune of the index can be
  reported (used to derive the Set of a Track that has none). Answers `200` with a list in time order:

  ```json
  [{ "tuneId": "1846", "name": "the mossy banks", "start": 7.5, "end": 112.5, "confidence": 0.60 }]
  ```

  Times are seconds. Analysis uses 10 s windows every 5 s, so boundaries are accurate to about 2.5 s. `400` with an empty
  `tunes` or no body, `413` over `MAX_UPLOAD_BYTES`, `422` when ffmpeg cannot decode the audio, `503` while the index is
  loading. Every error is `{"error": "..."}`.
- `GET /health`: `200` and `{"status":"UP"}` once the engine and the index are loaded (the first start downloads the
  index), else `503` and `{"status":"DOWN"}`.

## Run

The root Maven build also builds this service with `cargo build --locked`; it requires a Rust toolchain on `PATH`.
Run `./mvnw -pl sidecar/identification compile` from the repository root to build just the sidecar. The binary is
written to `sidecar/identification/target/debug/identification`. Maven also checks formatting and runs Clippy; `test`
and later phases run the Rust tests (unless `-DskipTests` is set). The toolchain needs rustfmt and clippy.
To build the `tunelad-identification` Docker image as well, run
`./mvnw -Pimage -pl sidecar/identification package` from the repository root; this requires Docker.

For CI coverage, install `cargo-llvm-cov` (`cargo install cargo-llvm-cov --locked`) and the LLVM tools for the active
Rust toolchain (`rustup component add llvm-tools-preview`). Run
`./mvnw -Pcoverage -pl sidecar/identification test` from the repository root. This runs the Rust tests with coverage
instead of the ordinary `cargo test` and writes LCOV to `sidecar/identification/target/lcov.info`.
The tests still need ffmpeg and network access for the index. `-DskipTests` skips the coverage run too; any report left
from an earlier run is not removed.

```sh
docker compose up -d identification   # from the repository root, on port 8090
cd sidecar/identification && cargo test   # needs a Rust toolchain, ffmpeg and network for the index (cached in .cache)
cd sidecar/identification && cargo run --release
```

`identification --download-index` downloads the tune index into `INDEX_DIR` and exits: the compose stack runs it once so that the replicas of `--scale identification=3` share the index instead of each downloading it.

Settings (environment): `PORT` (8090), `INDEX_DIR` (`.cache`, `/data` in the image), `MAX_AUDIO_SECONDS` (3600),
`MAX_UPLOAD_BYTES` (200 MB), `RUST_LOG` (log level, `info`). `identification --healthcheck` asks the running service for its
health and exits `0` when it is up: it is the image's `HEALTHCHECK`.

The analysis takes about 3 to 5 % of the audio's duration and runs on one blocking thread, one request at a time, so that
the server keeps answering `/health` meanwhile. The open-ended pass searches the whole index but costs about the same as
one restricted to a few tunes (about 5 s on the two-reel, 2.5 minute test recording, mostly decoding and note extraction);
expect it to cost somewhat more on long recordings.

## Telemetry

OpenTelemetry traces, metrics and logs, exported over OTLP (HTTP/protobuf) and configured by the standard variables:
`OTEL_EXPORTER_OTLP_ENDPOINT` (for example `http://otel-collector:4318`), `OTEL_SERVICE_NAME` (`identification`),
`OTEL_RESOURCE_ATTRIBUTES`, `OTEL_SDK_DISABLED=true` to export nothing. The service runs the same with no collector
listening. Logs are always printed to stdout as well.

- Traces: one server span per request, continuing the caller's W3C `traceparent` (the application sends it), with child
  spans `decode` (audio bytes and seconds) and `analyse` (audio seconds, tunes asked for, detections found).
- Metrics: `http.server.request.duration` (histogram, by method, route and status), `identification.audio.seconds`
  (counter), `identification.analysis.duration` (histogram) and `identification.detections` (counter).
- The exporters' own errors are not printed (a missing collector would fill the log); set `RUST_LOG` to see them, for
  example `RUST_LOG=info,opentelemetry_sdk=warn`.

## Layout

- `src/analysis.rs`, `src/recognition.rs`, `src/query.rs`, `src/followed.rs`, `src/segmenter/`: the recognition engine,
  ported from Cadence's TypeScript (`transcriptor/src` and `src/session/recognition`), file for file as the headers say. The
  results match the TypeScript's on the test recording down to the last digit.
- `src/identifier.rs`: the whole-recording loop (10 s windows every 5 s, 48 kHz mono).
- `src/server.rs`, `src/audio.rs`, `src/index.rs`, `src/config.rs`, `src/telemetry.rs`, `src/main.rs`: the service.
- `vendor/folkfriend`, `vendor/cadence-transcriptor`: the two native crates the engine builds on, with their licences.
