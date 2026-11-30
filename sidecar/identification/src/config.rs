//! The service's settings, from the environment.

use std::path::PathBuf;

#[derive(Debug, Clone)]
pub struct Config {
    /// The port to listen on (`PORT`, 8090; 0 picks a free one).
    pub port: u16,
    /// Where the tune index is cached (`INDEX_DIR`, `.cache`; `/data` in the image).
    pub index_dir: PathBuf,
    /// The longest audio analysed, in seconds; the rest is ignored (`MAX_AUDIO_SECONDS`, 3600).
    pub max_audio_seconds: u64,
    /// The largest upload accepted, in bytes (`MAX_UPLOAD_BYTES`, 200 MB).
    pub max_upload_bytes: usize,
}

impl Default for Config {
    fn default() -> Self {
        Config { port: 8090, index_dir: PathBuf::from(".cache"), max_audio_seconds: 3600, max_upload_bytes: 200 * 1024 * 1024 }
    }
}

fn number<T: std::str::FromStr>(vars: &impl Fn(&str) -> Option<String>, name: &str, default: T) -> T {
    vars(name).and_then(|v| v.trim().parse().ok()).unwrap_or(default)
}

impl Config {
    pub fn from_env() -> Config {
        Config::from_vars(|name| std::env::var(name).ok())
    }

    /// From any source of variables, so that the parsing can be tested.
    pub fn from_vars(vars: impl Fn(&str) -> Option<String>) -> Config {
        let d = Config::default();
        Config {
            port: number(&vars, "PORT", d.port),
            index_dir: vars("INDEX_DIR").filter(|v| !v.is_empty()).map(PathBuf::from).unwrap_or(d.index_dir),
            max_audio_seconds: number(&vars, "MAX_AUDIO_SECONDS", d.max_audio_seconds),
            max_upload_bytes: number(&vars, "MAX_UPLOAD_BYTES", d.max_upload_bytes),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashMap;

    fn from(pairs: &[(&str, &str)]) -> Config {
        let map: HashMap<String, String> = pairs.iter().map(|(k, v)| (k.to_string(), v.to_string())).collect();
        Config::from_vars(|name| map.get(name).cloned())
    }

    #[test]
    fn defaults_apply_without_settings() {
        let c = from(&[]);
        assert_eq!(c.port, 8090);
        assert_eq!(c.index_dir, PathBuf::from(".cache"));
        assert_eq!(c.max_audio_seconds, 3600);
        assert_eq!(c.max_upload_bytes, 200 * 1024 * 1024);
    }

    #[test]
    fn settings_override_the_defaults() {
        let c = from(&[("PORT", "9000"), ("INDEX_DIR", "/data"), ("MAX_AUDIO_SECONDS", "60"), ("MAX_UPLOAD_BYTES", "1024")]);
        assert_eq!((c.port, c.max_audio_seconds, c.max_upload_bytes), (9000, 60, 1024));
        assert_eq!(c.index_dir, PathBuf::from("/data"));
    }

    #[test]
    fn unreadable_settings_fall_back_to_the_defaults() {
        assert_eq!(from(&[("PORT", "many")]).port, 8090);
    }
}
