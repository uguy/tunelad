//! The HTTP API: `POST /identify[?tunes=a,b]` and `GET /health`.
//!
//! Analyses run one at a time, each on a blocking thread, so that the server keeps answering while one runs.

use crate::audio;
use crate::config::Config;
use crate::identifier::{Identifier, SAMPLE_RATE};
use crate::telemetry::{HeaderCarrier, Metrics};
use axum::body::Body;
use axum::extract::{Request, State};
use axum::http::{Method, StatusCode};
use axum::middleware::{self, Next};
use axum::response::{IntoResponse, Response};
use axum::{Json, Router};
use opentelemetry::global;
use opentelemetry::KeyValue;
use serde_json::json;
use std::collections::HashSet;
use std::sync::{Arc, OnceLock};
use std::time::Instant;
use tokio::sync::Semaphore;
use tracing::{field, info, info_span, Instrument, Span};
use tracing_opentelemetry::OpenTelemetrySpanExt;

/// The shared state of the service.
pub struct AppState {
    pub config: Config,
    engine: OnceLock<Arc<Identifier>>,
    /// One analysis at a time.
    analyses: Semaphore,
    metrics: Metrics,
}

impl AppState {
    pub fn new(config: Config) -> Arc<AppState> {
        Arc::new(AppState { config, engine: OnceLock::new(), analyses: Semaphore::new(1), metrics: Metrics::new() })
    }

    /// Hands the loaded engine over: the service is ready from now on.
    pub fn set_engine(&self, engine: Identifier) {
        let _ = self.engine.set(Arc::new(engine));
    }

    pub fn is_ready(&self) -> bool {
        self.engine.get().is_some()
    }
}

/// An error answered as `{"error": message}` with a status.
#[derive(Debug)]
pub struct HttpError(pub StatusCode, pub String);

impl HttpError {
    fn new(status: StatusCode, message: impl Into<String>) -> HttpError {
        HttpError(status, message.into())
    }
}

impl IntoResponse for HttpError {
    fn into_response(self) -> Response {
        (self.0, Json(json!({ "error": self.1 }))).into_response()
    }
}

/// The tunes asked for: `Ok(None)` when the parameter is absent, an error when it lists nothing.
pub fn parse_tunes(query: Option<&str>) -> Result<Option<Vec<String>>, HttpError> {
    let asked = query.and_then(|q| form_urlencoded::parse(q.as_bytes()).find(|(k, _)| k == "tunes").map(|(_, v)| v.into_owned()));
    let Some(asked) = asked else { return Ok(None) };
    let tunes: Vec<String> = asked.split(',').map(|t| t.trim().to_string()).filter(|t| !t.is_empty()).collect();
    if tunes.is_empty() {
        return Err(HttpError::new(StatusCode::BAD_REQUEST, "The tunes query parameter lists the thesession.org ids to look for."));
    }
    Ok(Some(tunes))
}

pub fn router(state: Arc<AppState>) -> Router {
    Router::new().fallback(dispatch).layer(middleware::from_fn_with_state(state.clone(), observe)).with_state(state)
}

fn route_of(method: &Method, path: &str) -> &'static str {
    match (method, path) {
        (&Method::GET, "/health") => "/health",
        (&Method::POST, "/identify") => "/identify",
        _ => "unmatched",
    }
}

/// A server span per request, continuing the caller's trace, and the request's duration.
async fn observe(State(state): State<Arc<AppState>>, request: Request, next: Next) -> Response {
    let route = route_of(request.method(), request.uri().path());
    let method = request.method().to_string();
    let span = info_span!(
        "http.request",
        otel.name = format!("{method} {route}"),
        otel.kind = "server",
        otel.status_code = field::Empty,
        http.request.method = %method,
        http.route = route,
        url.path = %request.uri().path(),
        http.response.status_code = field::Empty,
    );
    let parent = global::get_text_map_propagator(|p| p.extract(&HeaderCarrier(request.headers())));
    let _ = span.set_parent(parent);
    let started = Instant::now();
    let response = next.run(request).instrument(span.clone()).await;
    let status = response.status();
    span.record("http.response.status_code", status.as_u16());
    if status.is_server_error() {
        span.record("otel.status_code", "ERROR");
    }
    state.metrics.request_duration.record(
        started.elapsed().as_secs_f64(),
        &[
            KeyValue::new("http.request.method", method),
            KeyValue::new("http.route", route),
            KeyValue::new("http.response.status_code", i64::from(status.as_u16())),
        ],
    );
    response
}

async fn dispatch(State(state): State<Arc<AppState>>, request: Request) -> Response {
    match (request.method(), request.uri().path()) {
        (&Method::GET, "/health") => {
            let up = state.is_ready();
            (if up { StatusCode::OK } else { StatusCode::SERVICE_UNAVAILABLE }, Json(json!({ "status": if up { "UP" } else { "DOWN" } })))
                .into_response()
        }
        (&Method::POST, "/identify") => match identify(&state, request).await {
            Ok(detections) => Json(detections).into_response(),
            Err(e) => {
                if e.0 == StatusCode::INTERNAL_SERVER_ERROR {
                    tracing::error!("{}", e.1);
                }
                e.into_response()
            }
        },
        _ => HttpError::new(StatusCode::NOT_FOUND, "Not found.").into_response(),
    }
}

async fn identify(state: &Arc<AppState>, request: Request) -> Result<Vec<crate::identifier::Detection>, HttpError> {
    // The body is read before anything is refused, so that a client still sending it is answered, not cut off.
    let tunes_query = request.uri().query().map(str::to_owned);
    let body: Body = request.into_body();
    let bytes = axum::body::to_bytes(body, state.config.max_upload_bytes)
        .await
        .map_err(|_| HttpError::new(StatusCode::PAYLOAD_TOO_LARGE, "The audio is too large."))?;
    // The tunes of the Track's Set, as thesession.org ids: only these can be reported. Without them, any tune is.
    let tunes = parse_tunes(tunes_query.as_deref())?;
    if bytes.is_empty() {
        return Err(HttpError::new(StatusCode::BAD_REQUEST, "The request body is the audio."));
    }
    let Some(engine) = state.engine.get().cloned() else {
        return Err(HttpError::new(StatusCode::SERVICE_UNAVAILABLE, "The engine is still loading the tune index."));
    };

    let decode_span = info_span!("decode", audio.bytes = bytes.len(), audio.seconds = field::Empty);
    let pcm = audio::decode(bytes.to_vec(), state.config.max_audio_seconds)
        .instrument(decode_span.clone())
        .await
        .map_err(|e| HttpError::new(StatusCode::UNPROCESSABLE_ENTITY, e))?;
    let seconds = pcm.len() as f64 / SAMPLE_RATE as f64;
    decode_span.record("audio.seconds", seconds);

    let tunes_count = tunes.as_ref().map_or(0, Vec::len);
    let analyse_span = info_span!("analyse", audio.seconds = seconds, tunes.count = tunes_count, detections.count = field::Empty);
    let started = Instant::now();
    // one analysis at a time: the next waits here
    let _turn = state.analyses.acquire().await.map_err(|e| HttpError::new(StatusCode::INTERNAL_SERVER_ERROR, e.to_string()))?;
    let allowed: Option<HashSet<String>> = tunes.map(|t| t.into_iter().collect());
    let detections = tokio::task::spawn_blocking({
        let span = analyse_span.clone();
        move || span.in_scope(|| engine.identify(&pcm, allowed.as_ref()))
    })
    .await
    .map_err(|e| HttpError::new(StatusCode::INTERNAL_SERVER_ERROR, format!("The analysis failed: {e}")))?;
    let took = started.elapsed();
    analyse_span.record("detections.count", detections.len());
    state.metrics.audio_seconds.add(seconds, &[]);
    state.metrics.analysis_duration.record(took.as_secs_f64(), &[]);
    state.metrics.detections.add(detections.len() as u64, &[]);
    Span::current().in_scope(|| {
        info!("{} s of audio, {} detections, {} ms", seconds.round(), detections.len(), took.as_millis());
    });
    Ok(detections)
}

#[cfg(test)]
mod tests {
    use super::*;
    use axum::body::to_bytes;
    use tower::ServiceExt;

    fn app(max_upload: usize) -> Router {
        let config = Config { max_upload_bytes: max_upload, ..Config::default() };
        router(AppState::new(config))
    }

    async fn send(app: Router, method: &str, uri: &str, body: &'static [u8]) -> (StatusCode, serde_json::Value) {
        let request = Request::builder().method(method).uri(uri).body(Body::from(body)).unwrap();
        let response = app.oneshot(request).await.unwrap();
        let status = response.status();
        let bytes = to_bytes(response.into_body(), usize::MAX).await.unwrap();
        (status, serde_json::from_slice(&bytes).unwrap_or(serde_json::Value::Null))
    }

    #[test]
    fn tunes_are_split_trimmed_and_decoded() {
        assert_eq!(parse_tunes(None).unwrap(), None);
        assert_eq!(parse_tunes(Some("tunes=1846,9999999")).unwrap(), Some(vec!["1846".into(), "9999999".into()]));
        assert_eq!(parse_tunes(Some("x=1&tunes=%201846%20,,7")).unwrap(), Some(vec!["1846".into(), "7".into()]));
        assert_eq!(parse_tunes(Some("tunes=1&tunes=2")).unwrap(), Some(vec!["1".into()]));
    }

    #[test]
    fn an_empty_list_of_tunes_is_refused() {
        assert_eq!(parse_tunes(Some("tunes=")).unwrap_err().0, StatusCode::BAD_REQUEST);
        assert_eq!(parse_tunes(Some("tunes=,%20,")).unwrap_err().0, StatusCode::BAD_REQUEST);
    }

    #[tokio::test]
    async fn health_is_down_until_the_engine_is_loaded() {
        let (status, body) = send(app(1024), "GET", "/health", b"").await;
        assert_eq!(status, StatusCode::SERVICE_UNAVAILABLE);
        assert_eq!(body, json!({ "status": "DOWN" }));
    }

    #[tokio::test]
    async fn unknown_paths_and_methods_are_404() {
        assert_eq!(send(app(1024), "GET", "/nope", b"").await.0, StatusCode::NOT_FOUND);
        assert_eq!(send(app(1024), "GET", "/identify", b"").await.0, StatusCode::NOT_FOUND);
        assert_eq!(send(app(1024), "POST", "/health", b"").await.0, StatusCode::NOT_FOUND);
    }

    #[tokio::test]
    async fn an_empty_list_of_tunes_answers_400() {
        let (status, body) = send(app(1024), "POST", "/identify?tunes=", b"audio").await;
        assert_eq!(status, StatusCode::BAD_REQUEST);
        assert_eq!(body["error"], "The tunes query parameter lists the thesession.org ids to look for.");
    }

    #[tokio::test]
    async fn a_request_without_a_body_answers_400() {
        let (status, body) = send(app(1024), "POST", "/identify", b"").await;
        assert_eq!(status, StatusCode::BAD_REQUEST);
        assert_eq!(body["error"], "The request body is the audio.");
        assert_eq!(send(app(1024), "POST", "/identify?tunes=1846", b"").await.0, StatusCode::BAD_REQUEST);
    }

    #[tokio::test]
    async fn too_large_a_body_answers_413() {
        let (status, body) = send(app(4), "POST", "/identify", b"too long for four bytes").await;
        assert_eq!(status, StatusCode::PAYLOAD_TOO_LARGE);
        assert_eq!(body["error"], "The audio is too large.");
    }

    #[tokio::test]
    async fn a_body_is_refused_with_503_while_the_index_loads() {
        let (status, _) = send(app(1024), "POST", "/identify", b"audio").await;
        assert_eq!(status, StatusCode::SERVICE_UNAVAILABLE);
    }
}
