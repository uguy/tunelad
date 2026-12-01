//! The identification sidecar: which tunes are played in a recording. Cadence's recognition engine (FolkFriend's
//! query engine, the note decoder, the Viterbi segmenter) behind a small HTTP API; see `NOTICE` for the licences.

pub mod analysis;
pub mod audio;
pub mod config;
pub mod followed;
pub mod identifier;
pub mod index;
pub mod profiling;
pub mod query;
pub mod recognition;
pub mod segmenter;
pub mod server;
pub mod telemetry;
