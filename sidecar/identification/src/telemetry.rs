//! OpenTelemetry: traces, metrics and logs over OTLP (HTTP/protobuf), configured by the standard environment
//! variables (`OTEL_EXPORTER_OTLP_ENDPOINT`, `OTEL_SERVICE_NAME`, `OTEL_SDK_DISABLED`, ...). Logs are always
//! printed to stdout as well; the service runs the same with no collector listening (the exporters then drop
//! what they cannot send) and with `OTEL_SDK_DISABLED=true` (nothing is exported at all).

use opentelemetry::global;
use opentelemetry::metrics::{Counter, Histogram};
use opentelemetry::propagation::Extractor;
use opentelemetry::trace::TracerProvider as _;
use opentelemetry_appender_tracing::layer::OpenTelemetryTracingBridge;
use opentelemetry_otlp::{LogExporter, MetricExporter, Protocol, SpanExporter, WithExportConfig};
use opentelemetry_sdk::logs::SdkLoggerProvider;
use opentelemetry_sdk::metrics::SdkMeterProvider;
use opentelemetry_sdk::propagation::TraceContextPropagator;
use opentelemetry_sdk::trace::SdkTracerProvider;
use opentelemetry_sdk::Resource;
use tracing_subscriber::layer::SubscriberExt;
use tracing_subscriber::util::SubscriberInitExt;
use tracing_subscriber::{EnvFilter, Layer};

pub const DEFAULT_SERVICE_NAME: &str = "identification";
const SCOPE: &str = "identification";

/// Whether `OTEL_SDK_DISABLED` is set to true.
pub fn sdk_disabled(value: Option<&str>) -> bool {
    value.is_some_and(|v| v.trim().eq_ignore_ascii_case("true"))
}

/// The service's name: `OTEL_SERVICE_NAME`, else "identification".
pub fn service_name(value: Option<String>) -> String {
    value.filter(|v| !v.trim().is_empty()).unwrap_or_else(|| DEFAULT_SERVICE_NAME.to_string())
}

/// The providers to shut down, flushing what they hold, when the service stops.
pub struct Telemetry {
    tracer: Option<SdkTracerProvider>,
    meter: Option<SdkMeterProvider>,
    logger: Option<SdkLoggerProvider>,
}

impl Telemetry {
    /// Flushes and stops the exporters. Call it outside of an async runtime: the exporters block while they send.
    pub fn shutdown(self) {
        if let Some(p) = self.tracer {
            let _ = p.shutdown();
        }
        if let Some(p) = self.meter {
            let _ = p.shutdown();
        }
        if let Some(p) = self.logger {
            let _ = p.shutdown();
        }
    }
}

fn exporters() -> Result<Telemetry, Box<dyn std::error::Error>> {
    let resource = Resource::builder().with_service_name(service_name(std::env::var("OTEL_SERVICE_NAME").ok())).build();
    let spans = SpanExporter::builder().with_http().with_protocol(Protocol::HttpBinary).build()?;
    let tracer = SdkTracerProvider::builder().with_batch_exporter(spans).with_resource(resource.clone()).build();
    let metrics = MetricExporter::builder().with_http().with_protocol(Protocol::HttpBinary).build()?;
    let meter = SdkMeterProvider::builder().with_periodic_exporter(metrics).with_resource(resource.clone()).build();
    let logs = LogExporter::builder().with_http().with_protocol(Protocol::HttpBinary).build()?;
    let logger = SdkLoggerProvider::builder().with_batch_exporter(logs).with_resource(resource).build();
    Ok(Telemetry { tracer: Some(tracer), meter: Some(meter), logger: Some(logger) })
}

/// What the stdout log shows by default: ours at info, the exporters' own complaints off (a missing collector
/// would fill the log; `RUST_LOG` brings them back).
fn stdout_filter() -> EnvFilter {
    EnvFilter::try_from_default_env().unwrap_or_else(|_| {
        EnvFilter::new("info,opentelemetry=off,opentelemetry_sdk=off,opentelemetry_otlp=off,hyper_util=off,reqwest=off")
    })
}

/// What goes to the collector as logs: never the exporters' own traffic, which would log about itself.
fn export_filter() -> EnvFilter {
    EnvFilter::new(
        "info,opentelemetry=off,opentelemetry_sdk=off,opentelemetry_otlp=off,hyper=off,hyper_util=off,reqwest=off,h2=off,tower=off",
    )
}

/// Sets up tracing, with the OpenTelemetry layers unless the SDK is disabled or cannot start. Call it before
/// the async runtime is built: the exporters make blocking HTTP clients.
pub fn init() -> Telemetry {
    let fmt = tracing_subscriber::fmt::layer().with_target(false).with_filter(stdout_filter());
    let none = Telemetry { tracer: None, meter: None, logger: None };
    if sdk_disabled(std::env::var("OTEL_SDK_DISABLED").ok().as_deref()) {
        tracing_subscriber::registry().with(fmt).init();
        return none;
    }
    match exporters() {
        Ok(t) => {
            global::set_text_map_propagator(TraceContextPropagator::new());
            global::set_tracer_provider(t.tracer.clone().expect("tracer provider"));
            global::set_meter_provider(t.meter.clone().expect("meter provider"));
            let spans = tracing_opentelemetry::layer()
                .with_tracer(t.tracer.as_ref().expect("tracer provider").tracer(SCOPE))
                .with_filter(export_filter());
            let logs = OpenTelemetryTracingBridge::new(t.logger.as_ref().expect("logger provider")).with_filter(export_filter());
            tracing_subscriber::registry().with(fmt).with(spans).with(logs).init();
            t
        }
        Err(e) => {
            tracing_subscriber::registry().with(fmt).init();
            tracing::warn!("OpenTelemetry could not start, nothing will be exported: {e}");
            none
        }
    }
}

/// The instruments the service records.
#[derive(Clone)]
pub struct Metrics {
    /// Seconds a request took, by method, route and status.
    pub request_duration: Histogram<f64>,
    /// Seconds of audio analysed.
    pub audio_seconds: Counter<f64>,
    /// Seconds an analysis took, from the audio decoded to the tunes found.
    pub analysis_duration: Histogram<f64>,
    /// Tunes found.
    pub detections: Counter<u64>,
}

impl Metrics {
    pub fn new() -> Metrics {
        let meter = global::meter(SCOPE);
        Metrics {
            request_duration: meter
                .f64_histogram("http.server.request.duration")
                .with_unit("s")
                .with_description("Duration of HTTP server requests")
                .build(),
            audio_seconds: meter
                .f64_counter("identification.audio.seconds")
                .with_unit("s")
                .with_description("Seconds of audio analysed")
                .build(),
            analysis_duration: meter
                .f64_histogram("identification.analysis.duration")
                .with_unit("s")
                .with_description("Duration of the analysis of one recording")
                .build(),
            detections: meter.u64_counter("identification.detections").with_description("Tunes detected").build(),
        }
    }
}

impl Default for Metrics {
    fn default() -> Self {
        Self::new()
    }
}

/// The headers of a request as a carrier for the W3C trace context.
pub struct HeaderCarrier<'a>(pub &'a axum::http::HeaderMap);

impl Extractor for HeaderCarrier<'_> {
    fn get(&self, key: &str) -> Option<&str> {
        self.0.get(key).and_then(|v| v.to_str().ok())
    }

    fn keys(&self) -> Vec<&str> {
        self.0.keys().map(|k| k.as_str()).collect()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use opentelemetry::propagation::TextMapPropagator;
    use opentelemetry::trace::TraceContextExt;

    #[test]
    fn the_sdk_is_disabled_by_otel_sdk_disabled() {
        assert!(sdk_disabled(Some("true")));
        assert!(sdk_disabled(Some(" TRUE ")));
        assert!(!sdk_disabled(Some("false")));
        assert!(!sdk_disabled(None));
    }

    #[test]
    fn the_service_is_named_identification_unless_told_otherwise() {
        assert_eq!(service_name(None), "identification");
        assert_eq!(service_name(Some("".into())), "identification");
        assert_eq!(service_name(Some("tunelad-identification".into())), "tunelad-identification");
    }

    #[test]
    fn a_traceparent_header_is_extracted() {
        let mut headers = axum::http::HeaderMap::new();
        headers.insert("traceparent", "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01".parse().unwrap());
        let cx = TraceContextPropagator::new().extract(&HeaderCarrier(&headers));
        let span = cx.span();
        let sc = span.span_context();
        assert!(sc.is_valid());
        assert_eq!(sc.trace_id().to_string(), "4bf92f3577b34da6a3ce929d0e0e4736");
        assert!(sc.is_remote());
    }
}
