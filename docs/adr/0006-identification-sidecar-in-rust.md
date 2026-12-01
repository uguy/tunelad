---
status: accepted
---

# The identification sidecar is a native Rust service that decodes audio with ffmpeg

The sidecar that runs Cadence's recognition engine for Identification was a Node service: Cadence's TypeScript, FolkFriend and the transcriptor as WebAssembly, and an ffmpeg child process to decode uploads. It is now one Rust binary (`sidecar/identification`) with no Node and no WASM. ffmpeg stays as the decoder, a child process of the binary. The engine is still Cadence's, still kept in its own folder behind an HTTP API so that its AGPL-3.0 and GPL-3.0 code stays out of the application, as `docs/research/identification-sources.md` concluded.

## Decisions

- **Rust service.** One axum service, one blocking thread for the analysis at a time so that `/health` keeps answering. Cadence's TypeScript (note decoder, query, followed tunes, Viterbi segmenter) is ported file for file; on the Mossy Banks test recording the detections match the TypeScript's to the last digit.
- **FolkFriend and the transcriptor as native crates.** Both are Rust already; they are vendored under `vendor/` with the WebAssembly bindings and the command line removed, and licences and modifications recorded in `NOTICE`.
- **ffmpeg stays the decoder.** It reads every format an upload can be in, including WMA and Opus, so identification keeps reading the original file as `openspec/specs/media/spec.md` says.
- **OpenTelemetry over OTLP.** Traces (a server span continuing the application's `traceparent`, with `decode` and `analyse` child spans), metrics and logs go to the collector through the standard `OTEL_*` variables; the service runs the same without one.

## Consequences

- **The open-ended pass is about 30 % slower than the WASM** (the query kernel is scalar, where the WASM was built with SIMD). A SIMD kernel could follow if long recordings make it matter; it must keep the results identical.
- The image installs ffmpeg and the CA certificates (for the tune index download). The CI Maven build runs `cargo fmt --check`, `cargo clippy --locked --all-targets -- -D warnings`, `cargo test --locked` and builds the image.

## Considered: decoding in process

Symphonia and rubato decode mp3, aac/m4a, flac, ogg vorbis and wav in the process, and the detections on the test recording stay the same (confidence 0.6015 against 0.6005 for the first tune). It was not adopted because Symphonia has no decoder for WMA or Opus, which would leave such tracks unidentified. It can be revisited if the application sends the AAC rendition it already makes for WMA, and if decoding shows up as a cost under load: the analysis, not the decoding, dominates the time.
