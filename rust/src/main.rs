mod auth;
mod library;

use auth::{Auth, Session};
use axum::{body::Body, extract::{ConnectInfo, Path as Param, Query, Request, State},
    http::{header, HeaderMap, HeaderValue, StatusCode}, response::{Html, IntoResponse, Redirect, Response},
    routing::{get, post, put}, Json, Router};
use futures_util::StreamExt;
use serde::Deserialize;
use serde_json::{json, Value};
use std::{collections::HashMap, net::SocketAddr, path::PathBuf, sync::{Arc, Mutex}, time::{Duration, Instant}};
use tokio::io::AsyncWriteExt;
use tower::ServiceExt;

struct App { pin: String, root: PathBuf, limit: u64, auth: Mutex<Auth>, tickets: Mutex<HashMap<String, (PathBuf, Instant)>> }
type S = State<Arc<App>>;
type R<T> = Result<T, (StatusCode, &'static str)>;

#[derive(Deserialize)] struct Login { pin: Option<String>, code: Option<String> }
#[derive(Deserialize)] struct Pair { role: Option<String> }
#[derive(Deserialize)] struct At { #[serde(default)] path: String }

const DENIED: (StatusCode, &str) = (StatusCode::FORBIDDEN, "Not allowed.");
const MISSING: (StatusCode, &str) = (StatusCode::NOT_FOUND, "Not found.");

fn session(app: &App, h: &HeaderMap) -> R<Session> {
    h.get("x-session-token").and_then(|v| v.to_str().ok())
        .and_then(|k| app.auth.lock().unwrap().get(k))
        .ok_or((StatusCode::UNAUTHORIZED, "Sign in first."))
}

/// Compares every byte so timing does not reveal the PIN's contents.
fn same(a: &str, b: &str) -> bool {
    a.len() == b.len() && a.bytes().zip(b.bytes()).fold(0, |d, (x, y)| d | (x ^ y)) == 0
}

// The body is parsed by hand because the web page sends JSON without a Content-Type header.
async fn login(State(app): S, ConnectInfo(addr): ConnectInfo<SocketAddr>, body: String) -> R<Json<Value>> {
    let mut auth = app.auth.lock().unwrap();
    if !auth.allow(addr.ip()) { return Err((StatusCode::TOO_MANY_REQUESTS, "Wait a minute and try again.")); }
    let req: Login = serde_json::from_str(&body).map_err(|_| (StatusCode::BAD_REQUEST, "Expected JSON."))?;
    let token = match (req.pin, req.code) {
        (Some(pin), _) if same(&pin, &app.pin) => Some(auth.issue(true, true)),
        (None, Some(code)) => auth.redeem(&code),
        _ => None,
    };
    let token = token.ok_or((StatusCode::UNAUTHORIZED, "Incorrect PIN or code."))?;
    Ok(Json(json!({ "token": token })))
}

async fn pair_code(State(app): S, h: HeaderMap, Json(req): Json<Pair>) -> R<Json<Value>> {
    if !session(&app, &h)?.admin { return Err(DENIED); }
    let code = app.auth.lock().unwrap().pair_code(req.role.as_deref() == Some("controller"));
    Ok(Json(json!({ "code": code, "expires_in": 120 })))
}

async fn list(State(app): S, h: HeaderMap, Query(at): Query<At>) -> R<Json<Value>> {
    session(&app, &h)?;
    let folder = library::safe_path(&app.root, &at.path).ok_or(DENIED)?;
    let mut dir = tokio::fs::read_dir(folder).await.map_err(|_| MISSING)?;
    let mut items = Vec::new();
    while let Some(entry) = dir.next_entry().await.map_err(|_| MISSING)? {
        let name = entry.file_name().to_string_lossy().into_owned();
        let rel = if at.path.is_empty() { name.clone() } else { format!("{}/{name}", at.path) };
        let Some(path) = library::safe_path(&app.root, &rel) else { continue };
        let Ok(meta) = tokio::fs::metadata(&path).await else { continue };
        let ext = path.extension().map(|e| e.to_string_lossy().to_lowercase()).unwrap_or_default();
        let kind = if meta.is_dir() { "dir" }
            else if ["mp3", "m4a", "ogg", "opus", "flac", "wav", "aac"].contains(&ext.as_str()) { "audio" }
            else { "file" };
        items.push(json!({ "name": name, "kind": kind, "size": meta.len() }));
    }
    items.sort_by_key(|i| (i["kind"] != "dir", i["name"].as_str().unwrap_or("").to_lowercase()));
    Ok(Json(json!({ "items": items })))
}

async fn ticket(State(app): S, h: HeaderMap, Query(at): Query<At>) -> R<Json<Value>> {
    session(&app, &h)?;
    let path = library::safe_path(&app.root, &at.path).filter(|p| p.is_file()).ok_or(MISSING)?;
    let key = auth::token();
    let mut tickets = app.tickets.lock().unwrap();
    tickets.retain(|_, t| t.1 > Instant::now());
    tickets.insert(key.clone(), (path, Instant::now() + Duration::from_secs(3600)));
    Ok(Json(json!({ "url": format!("/media/{key}") })))
}

async fn media(State(app): S, Param(key): Param<String>, req: Request) -> R<Response> {
    let path = app.tickets.lock().unwrap().get(&key).filter(|t| t.1 > Instant::now()).map(|t| t.0.clone()).ok_or(MISSING)?;
    // ServeFile handles Range requests, so seeking works.
    let mut res = tower_http::services::ServeFile::new(&path).oneshot(req).await.map_err(|_| MISSING)?.into_response();
    let audio = res.headers().get(header::CONTENT_TYPE).and_then(|v| v.to_str().ok()).is_some_and(|v| v.starts_with("audio/"));
    res.headers_mut().insert(header::X_CONTENT_TYPE_OPTIONS, HeaderValue::from_static("nosniff"));
    if !audio { res.headers_mut().insert(header::CONTENT_DISPOSITION, HeaderValue::from_static("attachment")); }
    Ok(res)
}

/// Deletes a half-written upload if the request fails or the client disconnects.
struct Partial(Option<PathBuf>);
impl Drop for Partial { fn drop(&mut self) { if let Some(p) = &self.0 { let _ = std::fs::remove_file(p); } } }

async fn upload(State(app): S, h: HeaderMap, Query(at): Query<At>, body: Body) -> R<Json<Value>> {
    if !session(&app, &h)?.write { return Err(DENIED); }
    let path = library::safe_path(&app.root, &at.path).ok_or(DENIED)?;
    let mut file = tokio::fs::OpenOptions::new().write(true).create_new(true).open(&path).await
        .map_err(|_| (StatusCode::CONFLICT, "File exists or folder is missing."))?;
    let mut partial = Partial(Some(path));
    let failed = (StatusCode::INTERNAL_SERVER_ERROR, "Upload failed.");
    let (mut stream, mut size) = (body.into_data_stream(), 0u64);
    while let Some(chunk) = stream.next().await {
        let chunk = chunk.map_err(|_| failed)?;
        size += chunk.len() as u64;
        if size > app.limit { return Err((StatusCode::PAYLOAD_TOO_LARGE, "File is too large.")); }
        file.write_all(&chunk).await.map_err(|_| failed)?;
    }
    file.flush().await.map_err(|_| failed)?;
    partial.0 = None;
    Ok(Json(json!({ "ok": true })))
}

fn env(name: &str, default: &str) -> String { std::env::var(name).unwrap_or_else(|_| default.into()) }

#[tokio::main]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    let pin = std::env::var("POCKETREMOTE_PIN").ok().filter(|p| p.len() >= 12).unwrap_or_else(|| {
        let p = auth::token()[..24].to_string();
        println!("No PIN of 12+ characters set. Temporary PIN: {p}");
        p
    });
    let share = env("POCKETREMOTE_SHARE", &format!("{}/PocketShare", env("HOME", ".")));
    std::fs::create_dir_all(&share)?;
    let app = Arc::new(App { pin, root: PathBuf::from(share).canonicalize()?,
        limit: env("POCKETREMOTE_MAX_UPLOAD_MB", "2048").parse::<u64>()? * 1024 * 1024,
        auth: Default::default(), tickets: Default::default() });
    let router = Router::new()
        .route("/", get(|| async { Redirect::temporary("/library") }))
        .route("/library", get(|| async { Html(include_str!("../../web/library.html").replace("<p><a href=\"/\">Back to remote</a></p>", "")) }))
        .route("/api/login", post(login))
        .route("/api/pair", post(login))
        .route("/api/pair-code", post(pair_code))
        .route("/api/library", get(list))
        .route("/api/library/ticket", post(ticket))
        .route("/api/library/file", put(upload))
        .route("/media/:key", get(media))
        .with_state(app);
    let addr = format!("{}:{}", env("POCKETREMOTE_HOST", "127.0.0.1"), env("POCKETREMOTE_PORT", "8765"));
    println!("PocketRemote listening on http://{addr}");
    let listener = tokio::net::TcpListener::bind(addr).await?;
    axum::serve(listener, router.into_make_service_with_connect_info::<SocketAddr>()).await?;
    Ok(())
}
