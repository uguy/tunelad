//! Decoding any audio ffmpeg reads to mono 32-bit float PCM at 48 kHz.

use crate::identifier::SAMPLE_RATE;
use std::process::Stdio;
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::process::Command;

/// The arguments of the ffmpeg that decodes the audio on stdin to float PCM on stdout.
pub fn ffmpeg_args(max_seconds: u64) -> Vec<String> {
    ["-v", "error", "-i", "pipe:0", "-t"]
        .iter()
        .map(|s| s.to_string())
        .chain([max_seconds.to_string()])
        .chain(["-vn", "-ac", "1", "-ar"].iter().map(|s| s.to_string()))
        .chain([SAMPLE_RATE.to_string()])
        .chain(["-f", "f32le", "pipe:1"].iter().map(|s| s.to_string()))
        .collect()
}

/// Little-endian float samples, a trailing partial sample dropped.
pub fn samples_from_bytes(bytes: &[u8]) -> Vec<f32> {
    bytes.as_chunks::<4>().0.iter().map(|b| f32::from_le_bytes(*b)).collect()
}

/// Decodes `audio` (any format ffmpeg reads) to mono PCM at `SAMPLE_RATE`, at most `max_seconds` of it.
pub async fn decode(audio: Vec<u8>, max_seconds: u64) -> Result<Vec<f32>, String> {
    let mut child = Command::new("ffmpeg")
        .args(ffmpeg_args(max_seconds))
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        .kill_on_drop(true)
        .spawn()
        .map_err(|e| format!("ffmpeg could not be started: {e}"))?;
    let mut stdin = child.stdin.take().expect("piped stdin");
    let mut stdout = child.stdout.take().expect("piped stdout");
    let mut stderr = child.stderr.take().expect("piped stderr");
    // ffmpeg may stop reading early (it has what it needs, or the audio is not audio): its exit code tells
    let writer = async move {
        let _ = stdin.write_all(&audio).await;
        let _ = stdin.shutdown().await;
    };
    let reader = async {
        let mut bytes = Vec::new();
        let _ = stdout.read_to_end(&mut bytes).await;
        bytes
    };
    let errors = async {
        let mut text = Vec::new();
        let _ = stderr.read_to_end(&mut text).await;
        String::from_utf8_lossy(&text).into_owned()
    };
    let ((), bytes, text) = tokio::join!(writer, reader, errors);
    let status = child.wait().await.map_err(|e| format!("ffmpeg failed: {e}"))?;
    if !status.success() {
        let last = text.trim().lines().next_back().unwrap_or("").to_string();
        return Err(format!("ffmpeg could not decode the audio: {last}"));
    }
    Ok(samples_from_bytes(&bytes))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ffmpeg_decodes_to_mono_48k_float() {
        let args = ffmpeg_args(3600);
        assert_eq!(args.join(" "), "-v error -i pipe:0 -t 3600 -vn -ac 1 -ar 48000 -f f32le pipe:1");
    }

    #[test]
    fn a_trailing_partial_sample_is_dropped() {
        let mut bytes = 1.5f32.to_le_bytes().to_vec();
        bytes.extend((-2.0f32).to_le_bytes());
        bytes.extend([1, 2, 3]);
        assert_eq!(samples_from_bytes(&bytes), vec![1.5, -2.0]);
    }

    #[tokio::test]
    async fn text_is_not_audio() {
        let error = decode(b"not audio".to_vec(), 60).await.unwrap_err();
        assert!(error.starts_with("ffmpeg could not decode the audio"), "{error}");
    }
}
