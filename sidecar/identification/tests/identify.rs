//! The service end to end, on a recording of two reels: the equivalent of the Node sidecar's
//! `test/identify.test.ts`. Needs ffmpeg and, the first time, the network for the tune index (cached in
//! `INDEX_DIR`, `.cache` by default).

use identification::config::Config;
use identification::identifier::Identifier;
use identification::index::{default_url, load_index};
use identification::server::{router, AppState};
use serde_json::Value;
use std::path::PathBuf;
use std::sync::Arc;
use std::time::Instant;
use tokio::net::TcpListener;

const MOSSY_BANKS: &str = "1846";

fn fixture() -> Vec<u8> {
    let path = PathBuf::from(env!("CARGO_MANIFEST_DIR"))
        .join("../../server/src/test/resources/mp3/Stephen_Doherty_Patrick_Doocey-Mossy_banks_Ravens_rock.mp3");
    std::fs::read(&path).unwrap_or_else(|e| panic!("{}: {e}", path.display()))
}

struct Service {
    url: String,
    client: reqwest::Client,
    audio: Vec<u8>,
}

async fn start() -> Service {
    let dir = std::env::var("INDEX_DIR").map(PathBuf::from).unwrap_or_else(|_| PathBuf::from(env!("CARGO_MANIFEST_DIR")).join(".cache"));
    let config = Config { port: 0, index_dir: dir.clone(), ..Config::default() };
    let state: Arc<AppState> = AppState::new(config);
    let index = load_index(&dir, default_url()).await.expect("the tune index");
    let engine = tokio::task::spawn_blocking(move || Identifier::new(index)).await.unwrap();
    state.set_engine(engine);
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let url = format!("http://{}", listener.local_addr().unwrap());
    tokio::spawn(async move { axum::serve(listener, router(state)).await.unwrap() });
    Service { url, client: reqwest::Client::new(), audio: fixture() }
}

impl Service {
    async fn identify(&self, tunes: Option<&str>, body: Vec<u8>) -> reqwest::Response {
        let url = match tunes {
            None => format!("{}/identify", self.url),
            Some(t) => format!("{}/identify?tunes={t}", self.url),
        };
        self.client.post(url).body(body).send().await.unwrap()
    }
}

#[tokio::test(flavor = "multi_thread")]
async fn the_service_identifies_a_recording() {
    let s = start().await;

    // health is up once the engine is loaded
    let response = s.client.get(format!("{}/health", s.url)).send().await.unwrap();
    assert_eq!(response.status(), 200);
    assert_eq!(response.json::<Value>().await.unwrap(), serde_json::json!({ "status": "UP" }));

    // hears The Mossy Banks from the start of the recording
    let response = s.identify(Some(&format!("{MOSSY_BANKS},9999999")), s.audio.clone()).await;
    assert_eq!(response.status(), 200);
    let detections: Vec<Value> = response.json().await.unwrap();
    let mossy = detections.iter().find(|d| d["tuneId"] == MOSSY_BANKS).unwrap_or_else(|| panic!("The Mossy Banks not in {detections:?}"));
    let (start, end, confidence) =
        (mossy["start"].as_f64().unwrap(), mossy["end"].as_f64().unwrap(), mossy["confidence"].as_f64().unwrap());
    assert!((0.0..=15.0).contains(&start), "starts at {start}");
    assert!(end > 90.0, "ends at {end}");
    assert!(confidence > 0.4, "confidence {confidence}");
    assert_eq!(detections.len(), 1, "only the tunes asked for: {detections:?}");
    assert_eq!(mossy["name"], "the mossy banks");

    // only reports the tunes asked for
    let response = s.identify(Some("9999999"), s.audio.clone()).await;
    assert_eq!(response.status(), 200);
    assert_eq!(response.json::<Value>().await.unwrap(), serde_json::json!([]));

    // reports any tune it hears when none is asked for, in time order
    let started = Instant::now();
    let response = s.identify(None, s.audio.clone()).await;
    println!("open-ended pass: {} ms", started.elapsed().as_millis());
    assert_eq!(response.status(), 200);
    let detections: Vec<Value> = response.json().await.unwrap();
    let mossy = detections.iter().find(|d| d["tuneId"] == MOSSY_BANKS).unwrap_or_else(|| panic!("The Mossy Banks not in {detections:?}"));
    assert!(mossy["confidence"].as_f64().unwrap() > 0.4);
    let starts: Vec<f64> = detections.iter().map(|d| d["start"].as_f64().unwrap()).collect();
    assert!(starts.windows(2).all(|w| w[0] <= w[1]), "not in time order: {starts:?}");
    println!("{}", serde_json::to_string(&detections).unwrap());

    // refusals
    assert_eq!(s.identify(Some(""), s.audio.clone()).await.status(), 400);
    assert_eq!(s.identify(None, Vec::new()).await.status(), 400);
    assert_eq!(s.identify(Some(MOSSY_BANKS), Vec::new()).await.status(), 400);
    assert_eq!(s.identify(Some(MOSSY_BANKS), b"not audio".to_vec()).await.status(), 422);
    assert_eq!(s.client.get(format!("{}/nope", s.url)).send().await.unwrap().status(), 404);
}
