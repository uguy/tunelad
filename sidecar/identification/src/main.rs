use identification::config::Config;
use identification::identifier::Identifier;
use identification::server::{router, AppState};
use identification::{index, profiling, telemetry};
use std::io::{Read, Write};
use std::net::{TcpStream, ToSocketAddrs};
use std::sync::Arc;
use std::time::Duration;
use tokio::net::TcpListener;
use tokio::sync::Notify;

/// `--healthcheck`: asks the running service on this machine for its health, exit code 0 when it is up. For the
/// container's HEALTHCHECK, which has no curl.
fn healthcheck(port: u16) -> i32 {
    let Some(addr) = ("127.0.0.1", port).to_socket_addrs().ok().and_then(|mut a| a.next()) else { return 1 };
    let Ok(mut stream) = TcpStream::connect_timeout(&addr, Duration::from_secs(2)) else { return 1 };
    let _ = stream.set_read_timeout(Some(Duration::from_secs(2)));
    if stream.write_all(b"GET /health HTTP/1.0\r\nHost: localhost\r\n\r\n").is_err() {
        return 1;
    }
    let mut response = String::new();
    let _ = stream.read_to_string(&mut response);
    if response.starts_with("HTTP/1.0 200") || response.starts_with("HTTP/1.1 200") {
        0
    } else {
        1
    }
}

/// Resolves on SIGTERM or Ctrl-C.
async fn termination() {
    #[cfg(unix)]
    {
        use tokio::signal::unix::{signal, SignalKind};
        match signal(SignalKind::terminate()) {
            Ok(mut term) => {
                tokio::select! {
                    _ = term.recv() => {}
                    _ = tokio::signal::ctrl_c() => {}
                }
            }
            Err(_) => {
                let _ = tokio::signal::ctrl_c().await;
            }
        }
    }
    #[cfg(not(unix))]
    {
        let _ = tokio::signal::ctrl_c().await;
    }
}

async fn run(config: Config) -> i32 {
    let state = AppState::new(config.clone());
    let listener = match TcpListener::bind(("0.0.0.0", config.port)).await {
        Ok(l) => l,
        Err(e) => {
            tracing::error!("cannot listen on port {}: {e}", config.port);
            return 1;
        }
    };
    tracing::info!("listening on {}", config.port);

    // The index loads in the background: /health says 503 until the engine is ready.
    let failed = Arc::new(Notify::new());
    {
        let (state, failed, dir) = (state.clone(), failed.clone(), config.index_dir.clone());
        tokio::spawn(async move {
            let loaded = match index::load_index(&dir, index::default_url()).await {
                Ok(index) => tokio::task::spawn_blocking(move || Identifier::new(index)).await.map_err(|e| e.to_string()),
                Err(e) => Err(e),
            };
            match loaded {
                Ok(engine) => {
                    state.set_engine(engine);
                    tracing::info!("ready");
                }
                Err(e) => {
                    tracing::error!("{e}");
                    failed.notify_one();
                }
            }
        });
    }

    let exit = Arc::new(std::sync::atomic::AtomicI32::new(0));
    let shutdown = {
        let exit = exit.clone();
        async move {
            tokio::select! {
                _ = termination() => tracing::info!("stopping"),
                _ = failed.notified() => exit.store(1, std::sync::atomic::Ordering::SeqCst),
            }
        }
    };
    if let Err(e) = axum::serve(listener, router(state)).with_graceful_shutdown(shutdown).await {
        tracing::error!("server failed: {e}");
        return 1;
    }
    exit.load(std::sync::atomic::Ordering::SeqCst)
}

/// `--download-index`: makes sure the tune index is in the cache directory, then exits. A compose init service runs it
/// once so that the replicas, which share the directory, do not each download the index.
fn download_index(config: &Config) -> i32 {
    let runtime = tokio::runtime::Builder::new_current_thread().enable_all().build().expect("a tokio runtime");
    match runtime.block_on(index::load_index(&config.index_dir, index::default_url())) {
        Ok(_) => 0,
        Err(e) => {
            eprintln!("{e}");
            1
        }
    }
}

fn main() {
    let config = Config::from_env();
    if std::env::args().any(|a| a == "--healthcheck") {
        std::process::exit(healthcheck(config.port));
    }
    if std::env::args().any(|a| a == "--download-index") {
        std::process::exit(download_index(&config));
    }
    // before the runtime: the exporters build blocking HTTP clients
    let telemetry = telemetry::init();
    let profiler = profiling::start();
    let runtime = tokio::runtime::Builder::new_multi_thread().enable_all().build().expect("a tokio runtime");
    let code = runtime.block_on(run(config));
    runtime.shutdown_timeout(Duration::from_secs(5));
    profiler.shutdown();
    telemetry.shutdown();
    std::process::exit(code);
}
