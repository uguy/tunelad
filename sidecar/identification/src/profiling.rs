//! Continuous profiling with Grafana Pyroscope, off unless `PYROSCOPE_SERVER_ADDRESS` is set. CPU samples are sent
//! under the service's name (`OTEL_SERVICE_NAME`, as the traces are) with an `instance` tag, so that the replicas of
//! a scaled service add up in one flame graph and can still be told apart.

use crate::telemetry::service_name;
use pyroscope::backend::{pprof_backend, BackendConfig, PprofConfig};
use pyroscope::pyroscope::{PyroscopeAgentBuilder, PyroscopeAgentRunning};
use pyroscope::PyroscopeAgent;

/// Stack samples per second: the agent's usual rate.
const SAMPLE_RATE: u32 = 100;

/// What `PYROSCOPE_SERVER_ADDRESS` and the environment make of the profiler's settings.
#[derive(Debug, PartialEq, Eq)]
pub struct Settings {
    pub server: String,
    pub application: String,
    pub instance: String,
}

/// The settings, or `None` when no server address is given (blank counts as none).
pub fn settings(server: Option<String>, otel_service_name: Option<String>, hostname: Option<String>) -> Option<Settings> {
    let server = server.map(|s| s.trim().to_string()).filter(|s| !s.is_empty())?;
    let instance = hostname.map(|h| h.trim().to_string()).filter(|h| !h.is_empty()).unwrap_or_else(|| "unknown".into());
    Some(Settings { server, application: service_name(otel_service_name), instance })
}

/// The running profiler, to stop when the service stops.
pub struct Profiler(Option<PyroscopeAgent<PyroscopeAgentRunning>>);

impl Profiler {
    /// Stops sampling and sends what is left. Call it outside of an async runtime, like the telemetry's shutdown.
    pub fn shutdown(self) {
        if let Some(Ok(ready)) = self.0.map(|running| running.stop()) {
            ready.shutdown();
        }
    }
}

/// Starts profiling when `PYROSCOPE_SERVER_ADDRESS` is set. A profiler that cannot start is logged, never fatal.
pub fn start() -> Profiler {
    let Some(settings) =
        settings(std::env::var("PYROSCOPE_SERVER_ADDRESS").ok(), std::env::var("OTEL_SERVICE_NAME").ok(), std::env::var("HOSTNAME").ok())
    else {
        return Profiler(None);
    };
    let agent = PyroscopeAgentBuilder::new(
        &settings.server,
        &settings.application,
        SAMPLE_RATE,
        "pyroscope-rs",
        env!("CARGO_PKG_VERSION"),
        pprof_backend(PprofConfig { sample_rate: SAMPLE_RATE }, BackendConfig::default()),
    )
    .tags(vec![("instance", settings.instance.as_str())])
    .build()
    .and_then(|ready| ready.start());
    match agent {
        Ok(running) => {
            tracing::info!(server = %settings.server, application = %settings.application, "profiling with Pyroscope");
            Profiler(Some(running))
        }
        Err(error) => {
            tracing::warn!(%error, "Pyroscope profiling not started");
            Profiler(None)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn profiling_is_off_without_a_server_address() {
        assert_eq!(settings(None, None, Some("host".into())), None);
        assert_eq!(settings(Some("  ".into()), None, None), None);
    }

    #[test]
    fn the_profile_is_named_as_the_service_and_tagged_with_the_host() {
        let s = settings(Some(" http://pyroscope:4040 ".into()), None, Some("a1b2".into())).unwrap();
        assert_eq!(s, Settings { server: "http://pyroscope:4040".into(), application: "identification".into(), instance: "a1b2".into() });
        let s = settings(Some("http://p:4040".into()), Some("sidecar".into()), None).unwrap();
        assert_eq!((s.application.as_str(), s.instance.as_str()), ("sidecar", "unknown"));
    }

    #[test]
    fn starting_without_a_server_address_does_nothing() {
        // PYROSCOPE_SERVER_ADDRESS is not set in the test environment
        std::env::remove_var("PYROSCOPE_SERVER_ADDRESS");
        start().shutdown();
    }
}
