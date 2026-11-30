//! The tune index: downloaded the first time and kept in the cache directory.

use crate::identifier::TUNE_INDEX_URL;
use folkfriend::index::TuneIndex;
use std::path::Path;

pub const INDEX_FILE: &str = "folkfriend-non-user-data.json";

/// Downloads the thesession.org tune index when `dir` does not hold it yet, then reads it.
pub async fn load_index(dir: &Path, url: &str) -> Result<TuneIndex, String> {
    let file = dir.join(INDEX_FILE);
    if !file.exists() {
        tracing::info!(url, "downloading the tune index");
        let response = reqwest::get(url).await.map_err(|e| format!("The tune index download failed: {e}"))?;
        if !response.status().is_success() {
            return Err(format!("The tune index download failed: HTTP {}", response.status().as_u16()));
        }
        let bytes = response.bytes().await.map_err(|e| format!("The tune index download failed: {e}"))?;
        tokio::fs::create_dir_all(dir).await.map_err(|e| format!("Cannot create {}: {e}", dir.display()))?;
        // written aside and renamed: a start that dies mid-download leaves no half index behind
        let partial = dir.join(format!("{INDEX_FILE}.{}.part", std::process::id()));
        tokio::fs::write(&partial, &bytes).await.map_err(|e| format!("Cannot write {}: {e}", partial.display()))?;
        tokio::fs::rename(&partial, &file).await.map_err(|e| format!("Cannot move the index into place: {e}"))?;
    }
    let bytes = tokio::fs::read(&file).await.map_err(|e| format!("Cannot read {}: {e}", file.display()))?;
    tokio::task::spawn_blocking(move || {
        serde_json::from_slice::<TuneIndex>(&bytes).map_err(|e| format!("The tune index is not readable: {e}"))
    })
    .await
    .map_err(|e| e.to_string())?
}

/// The default source of the index.
pub fn default_url() -> &'static str {
    TUNE_INDEX_URL
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn a_cached_index_is_read_without_the_network() {
        let dir = std::env::temp_dir().join(format!("identification-index-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        let json = r#"{"settings":{"1":{"tune_id":"1","meter":"4/4","mode":"Gmajor","abc":"","dance":"reel","contour":"abc"}},"aliases":{"1":["A Tune"]}}"#;
        std::fs::write(dir.join(INDEX_FILE), json).unwrap();
        let index = load_index(&dir, "http://127.0.0.1:1/unreachable").await.unwrap();
        assert_eq!(index.settings.len(), 1);
        assert_eq!(index.aliases["1"], vec!["A Tune".to_string()]);
        std::fs::remove_dir_all(&dir).unwrap();
    }

    #[tokio::test]
    async fn an_unreadable_index_is_an_error() {
        let dir = std::env::temp_dir().join(format!("identification-bad-index-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        std::fs::write(dir.join(INDEX_FILE), "not json").unwrap();
        assert!(load_index(&dir, "http://127.0.0.1:1/unreachable").await.is_err());
        std::fs::remove_dir_all(&dir).unwrap();
    }
}
