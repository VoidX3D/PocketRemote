mod audit;
mod auth;
mod config;
mod desktop;
mod library;
mod network;
mod prefs;

use auth::{Auth, Session};
use axum::{
    body::Body,
    extract::{
        ws::{CloseFrame, Message, WebSocket, WebSocketUpgrade},
        ConnectInfo, DefaultBodyLimit, Path as Param, Query, Request, State,
    },
    http::{header, HeaderMap, HeaderName, HeaderValue, Method, StatusCode},
    middleware::{self, Next},
    response::{IntoResponse, Response},
    routing::{get, post, put},
    Json, Router,
};
use config::Settings;
use desktop::Desktop;
use futures_util::{SinkExt, StreamExt};
use prefs::RuntimeSettings;
use serde::Deserialize;
use serde_json::{json, Map, Value};
use std::{
    collections::HashMap,
    env, fs,
    net::SocketAddr,
    path::{Path as FsPath, PathBuf},
    sync::{Arc, Mutex},
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};
use tokio::io::AsyncWriteExt;
use tower::ServiceExt;

const MAX_WS_MESSAGE: usize = 16_384;
const VERSION: &str = env!("CARGO_PKG_VERSION");

struct App {
    settings: Settings,
    root: PathBuf,
    limit: u64,
    auth: Mutex<Auth>,
    tickets: Mutex<HashMap<String, (PathBuf, Instant)>>,
    runtime: Mutex<RuntimeSettings>,
    desktop: Desktop,
    active_controller: Mutex<Option<String>>,
}

type S = State<Arc<App>>;
type R<T> = Result<T, (StatusCode, &'static str)>;

#[derive(Deserialize)]
struct At {
    #[serde(default)]
    path: String,
}

#[derive(Deserialize)]
struct AuditQuery {
    limit: Option<String>,
}

// ---------- helpers ----------

fn session(app: &App, headers: &HeaderMap) -> R<Session> {
    let token = headers
        .get("x-session-token")
        .and_then(|value| value.to_str().ok())
        .unwrap_or("");
    app.auth
        .lock()
        .unwrap()
        .valid(token)
        .ok_or((StatusCode::UNAUTHORIZED, "Sign in first."))
}

fn admin_session(app: &App, headers: &HeaderMap) -> R<Session> {
    match session(app, headers) {
        Ok(session) if session.admin => Ok(session),
        _ => Err((
            StatusCode::UNAUTHORIZED,
            "Host administrator session required.",
        )),
    }
}

/// Compare every byte so timing does not reveal the PIN's contents.
fn same(a: &str, b: &str) -> bool {
    a.len() == b.len()
        && a.bytes()
            .zip(b.bytes())
            .fold(0u8, |diff, (x, y)| diff | (x ^ y))
            == 0
}

fn truncate_chars(value: &str, limit: usize) -> String {
    value.chars().take(limit).collect()
}

fn unix_now() -> f64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs_f64())
        .unwrap_or(0.0)
}

fn env_string(name: &str, default: &str) -> String {
    env::var(name).unwrap_or_else(|_| default.to_string())
}

fn expand_home(value: &str) -> PathBuf {
    let home = env::var("HOME").unwrap_or_else(|_| ".".to_string());
    if value == "~" {
        PathBuf::from(home)
    } else if let Some(rest) = value.strip_prefix("~/") {
        PathBuf::from(home).join(rest)
    } else {
        PathBuf::from(value)
    }
}

/// Interpret a JSON value the way Python's `int()` does for request fields.
fn coerce_int(value: &Value) -> Option<i64> {
    match value {
        Value::Number(number) => number
            .as_i64()
            .or_else(|| number.as_f64().map(|f| f as i64)),
        Value::String(text) => text
            .trim()
            .parse::<i64>()
            .ok()
            .or_else(|| text.trim().parse::<f64>().ok().map(|f| f as i64)),
        Value::Bool(flag) => Some(i64::from(*flag)),
        _ => None,
    }
}

fn settings_json(runtime: &RuntimeSettings) -> Value {
    json!({
        "fps": runtime.fps,
        "jpeg_quality": runtime.jpeg_quality,
        "control_mode": runtime.control_mode,
    })
}

// ---------- static web UI ----------

fn asset(body: &'static str, content_type: &'static str) -> Response {
    (
        [(header::CONTENT_TYPE, HeaderValue::from_static(content_type))],
        body,
    )
        .into_response()
}

async fn index() -> Response {
    asset(include_str!("../../web/index.html"), "text/html; charset=utf-8")
}

async fn library_page() -> Response {
    asset(include_str!("../../web/library.html"), "text/html; charset=utf-8")
}

async fn styles() -> Response {
    asset(include_str!("../../web/styles.css"), "text/css; charset=utf-8")
}

async fn app_js() -> Response {
    asset(
        include_str!("../../web/app.js"),
        "text/javascript; charset=utf-8",
    )
}

async fn manifest() -> Response {
    asset(
        include_str!("../../web/manifest.webmanifest"),
        "application/manifest+json; charset=utf-8",
    )
}

async fn icon() -> Response {
    asset(include_str!("../../web/icon.svg"), "image/svg+xml; charset=utf-8")
}

async fn library_css() -> Response {
    asset(include_str!("../../web/library.css"), "text/css; charset=utf-8")
}

async fn library_js() -> Response {
    asset(
        include_str!("../../web/library.js"),
        "text/javascript; charset=utf-8",
    )
}

async fn library_ui_js() -> Response {
    asset(
        include_str!("../../web/library-ui.js"),
        "text/javascript; charset=utf-8",
    )
}

// ---------- HTTP security headers ----------

async fn security_headers(req: Request, next: Next) -> Response {
    let is_api = req.uri().path().starts_with("/api/");
    let mut response = next.run(req).await;
    let headers = response.headers_mut();
    let defaults: [(HeaderName, &'static str); 4] = [
        (header::X_CONTENT_TYPE_OPTIONS, "nosniff"),
        (HeaderName::from_static("referrer-policy"), "no-referrer"),
        (HeaderName::from_static("x-frame-options"), "DENY"),
        (
            HeaderName::from_static("permissions-policy"),
            "camera=(), microphone=(), geolocation=()",
        ),
    ];
    for (name, value) in defaults {
        headers
            .entry(name)
            .or_insert_with(|| HeaderValue::from_static(value));
    }
    if is_api {
        headers
            .entry(header::CACHE_CONTROL)
            .or_insert_with(|| HeaderValue::from_static("no-store"));
    }
    response
}

// ---------- authentication ----------

// The body is parsed by hand because the web page may send JSON without a
// Content-Type header.
async fn login(
    State(app): S,
    ConnectInfo(addr): ConnectInfo<SocketAddr>,
    body: String,
) -> R<Json<Value>> {
    {
        let mut auth = app.auth.lock().unwrap();
        if !auth.allow(addr.ip()) {
            return Err((
                StatusCode::TOO_MANY_REQUESTS,
                "Too many attempts. Wait a minute and try again.",
            ));
        }
    }
    let data: Value = serde_json::from_str(&body)
        .map_err(|_| (StatusCode::BAD_REQUEST, "Expected JSON."))?;
    let object = data.as_object();
    let supplied = object
        .and_then(|obj| obj.get("pin"))
        .and_then(Value::as_str)
        .unwrap_or("");
    if !same(supplied, &app.settings.pin) {
        audit::record("login_failed", None, None);
        return Err((StatusCode::UNAUTHORIZED, "Incorrect PIN."));
    }
    let device = auth::safe_label(
        object
            .and_then(|obj| obj.get("device"))
            .and_then(Value::as_str),
        "Browser",
    );
    let (token, id) = {
        let mut auth = app.auth.lock().unwrap();
        let token = auth.issue(&device, "controller", true);
        let id = auth
            .valid(&token)
            .map(|session| session.id)
            .unwrap_or_default();
        (token, id)
    };
    audit::record("login_succeeded", Some(&id), Some("host-admin"));
    Ok(Json(json!({
        "token": token,
        "expires_in": app.settings.session_ttl,
        "role": "controller",
    })))
}

async fn create_pair_code(State(app): S, headers: HeaderMap, body: String) -> R<Json<Value>> {
    admin_session(&app, &headers)?;
    let data = serde_json::from_str::<Value>(&body).unwrap_or_else(|_| json!({}));
    let object = data.as_object();
    let role = match object.and_then(|obj| obj.get("role")) {
        None => "viewer",
        Some(Value::String(role)) if role == "viewer" || role == "controller" => role.as_str(),
        _ => {
            return Err((
                StatusCode::BAD_REQUEST,
                "Role must be viewer or controller.",
            ))
        }
    };
    let code = app.auth.lock().unwrap().pair_code(role);
    audit::record("pair_code_created", None, Some(role));
    Ok(Json(json!({ "code": code, "expires_in": 120 })))
}

async fn pair_device(
    State(app): S,
    ConnectInfo(addr): ConnectInfo<SocketAddr>,
    body: String,
) -> R<Json<Value>> {
    {
        let mut auth = app.auth.lock().unwrap();
        if !auth.allow(addr.ip()) {
            return Err((
                StatusCode::TOO_MANY_REQUESTS,
                "Too many attempts. Wait a minute and try again.",
            ));
        }
    }
    let data: Value = serde_json::from_str(&body)
        .map_err(|_| (StatusCode::BAD_REQUEST, "Expected JSON."))?;
    let object = data.as_object();
    let code = match object.and_then(|obj| obj.get("code")) {
        Some(Value::String(code)) => code.clone(),
        Some(Value::Number(code)) => code.to_string(),
        _ => String::new(),
    };
    let device = auth::safe_label(
        object
            .and_then(|obj| obj.get("device"))
            .and_then(Value::as_str),
        "Phone",
    );
    let valid_code = code.len() == 6 && code.bytes().all(|byte| byte.is_ascii_digit());
    let redeemed = if valid_code {
        app.auth.lock().unwrap().redeem(&code, &device)
    } else {
        None
    };
    let Some((token, role)) = redeemed else {
        audit::record("pair_failed", None, None);
        return Err((
            StatusCode::UNAUTHORIZED,
            "Pairing code is invalid or expired.",
        ));
    };
    let id = app
        .auth
        .lock()
        .unwrap()
        .valid(&token)
        .map(|session| session.id)
        .unwrap_or_default();
    audit::record("device_paired", Some(&id), Some(&role));
    let ttl = app.auth.lock().unwrap().ttl_secs();
    Ok(Json(json!({
        "token": token,
        "expires_in": ttl,
        "role": role,
    })))
}

async fn list_devices(State(app): S, headers: HeaderMap) -> R<Json<Value>> {
    admin_session(&app, &headers)?;
    let devices = app.auth.lock().unwrap().devices();
    Ok(Json(json!({ "devices": devices })))
}

async fn revoke_device(
    State(app): S,
    headers: HeaderMap,
    Param(device_id): Param<String>,
) -> R<Json<Value>> {
    admin_session(&app, &headers)?;
    let revoked = app.auth.lock().unwrap().revoke(&device_id);
    if !revoked {
        return Err((
            StatusCode::NOT_FOUND,
            "Paired device not found or cannot be revoked.",
        ));
    }
    audit::record("device_revoked", Some(&device_id), None);
    Ok(Json(json!({ "ok": true })))
}

// ---------- settings, audit, network, health ----------

async fn settings_api(
    method: Method,
    State(app): S,
    headers: HeaderMap,
    body: String,
) -> R<Json<Value>> {
    admin_session(&app, &headers)?;
    if method == Method::GET {
        let runtime = app.runtime.lock().unwrap().clone();
        return Ok(Json(settings_json(&runtime)));
    }
    let data: Value = serde_json::from_str(&body)
        .map_err(|_| (StatusCode::BAD_REQUEST, "Expected JSON."))?;
    let object: &Map<String, Value> = data
        .as_object()
        .ok_or((StatusCode::BAD_REQUEST, "Expected settings object."))?;
    let mut updated = app.runtime.lock().unwrap().clone();
    if let Some(mode) = object.get("control_mode") {
        match mode.as_str() {
            Some("view-only") | Some("single-controller") => {
                updated.control_mode = mode.as_str().unwrap().to_string();
            }
            _ => return Err((StatusCode::BAD_REQUEST, "Unsupported control mode.")),
        }
    }
    if let Some(fps) = object.get("fps") {
        let value = coerce_int(fps).ok_or((StatusCode::BAD_REQUEST, "FPS must be a number."))?;
        updated.fps = value.clamp(1, 20) as u32;
    }
    if let Some(quality) = object.get("jpeg_quality") {
        let value =
            coerce_int(quality).ok_or((StatusCode::BAD_REQUEST, "Quality must be a number."))?;
        updated.jpeg_quality = value.clamp(20, 90) as u32;
    }
    *app.runtime.lock().unwrap() = updated.clone();
    app.desktop.set_jpeg_quality(updated.jpeg_quality);
    if prefs::save_preferences(&updated, &prefs::preferences_path()).is_err() {
        return Err((
            StatusCode::INTERNAL_SERVER_ERROR,
            "Settings changed for this run but could not be saved.",
        ));
    }
    Ok(Json(settings_json(&updated)))
}

async fn audit_api(
    State(app): S,
    headers: HeaderMap,
    Query(query): Query<AuditQuery>,
) -> R<Json<Value>> {
    admin_session(&app, &headers)?;
    let limit = query
        .limit
        .and_then(|value| value.trim().parse::<i64>().ok())
        .unwrap_or(100);
    Ok(Json(json!({ "events": audit::recent_events(limit) })))
}

async fn network_api(State(app): S, headers: HeaderMap) -> R<Json<Value>> {
    admin_session(&app, &headers)?;
    let info = network::get_network_info().await;
    Ok(Json(info))
}

async fn health() -> Json<Value> {
    Json(json!({ "ok": true, "service": "PocketRemote", "version": VERSION }))
}

// ---------- library and media ----------

const AUDIO_EXTENSIONS: [&str; 9] = [
    "mp3", "m4a", "ogg", "opus", "flac", "wav", "aac", "aiff", "wma",
];
const VIDEO_EXTENSIONS: [&str; 9] = [
    "mp4", "m4v", "mov", "webm", "mkv", "avi", "mpeg", "mpg", "3gp",
];
const IMAGE_EXTENSIONS: [&str; 9] = [
    "jpg", "jpeg", "png", "gif", "webp", "avif", "bmp", "heic", "svg",
];

fn media_kind(ext: &str) -> &'static str {
    if AUDIO_EXTENSIONS.contains(&ext) {
        "audio"
    } else if VIDEO_EXTENSIONS.contains(&ext) {
        "video"
    } else if IMAGE_EXTENSIONS.contains(&ext) {
        "image"
    } else {
        "file"
    }
}

fn is_inline_media(ext: &str) -> bool {
    matches!(media_kind(ext), "audio" | "video" | "image")
}

async fn library_list(
    State(app): S,
    headers: HeaderMap,
    Query(at): Query<At>,
) -> R<Json<Value>> {
    session(&app, &headers)?;
    let folder = library::safe_path(&app.root, &at.path)
        .ok_or((StatusCode::FORBIDDEN, "Hidden paths, traversal and symbolic links are not allowed."))?;
    if !folder.is_dir() {
        return Err((
            StatusCode::NOT_FOUND,
            "Folder not found. Check POCKETREMOTE_SHARE.",
        ));
    }
    let mut dir = tokio::fs::read_dir(&folder)
        .await
        .map_err(|_| (StatusCode::FORBIDDEN, "Cannot read this folder."))?;
    let mut items = Vec::new();
    while let Some(entry) = dir
        .next_entry()
        .await
        .map_err(|_| (StatusCode::FORBIDDEN, "Cannot read this folder."))?
    {
        let name = entry.file_name().to_string_lossy().into_owned();
        let rel = if at.path.is_empty() {
            name.clone()
        } else {
            format!("{}/{}", at.path.trim_end_matches('/'), name)
        };
        let Some(path) = library::safe_path(&app.root, &rel) else {
            continue;
        };
        let Ok(meta) = tokio::fs::symlink_metadata(&path).await else {
            continue;
        };
        if !(meta.is_dir() || meta.is_file()) {
            continue;
        }
        let ext = FsPath::new(&name)
            .extension()
            .map(|ext| ext.to_string_lossy().to_lowercase())
            .unwrap_or_default();
        let kind = if meta.is_dir() { "dir" } else { media_kind(&ext) };
        let modified = meta
            .modified()
            .ok()
            .and_then(|time| time.duration_since(UNIX_EPOCH).ok())
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let size = if meta.is_dir() { 0 } else { meta.len() };
        items.push(json!({ "name": name, "kind": kind, "size": size, "modified": modified }));
    }
    items.sort_by(|a, b| {
        let a_name = a["name"].as_str().unwrap_or("").to_lowercase();
        let b_name = b["name"].as_str().unwrap_or("").to_lowercase();
        (a["kind"] != "dir", a_name).cmp(&(b["kind"] != "dir", b_name))
    });
    let count = items.len();
    Ok(Json(json!({ "path": at.path, "items": items, "count": count })))
}

async fn library_ticket(
    State(app): S,
    headers: HeaderMap,
    Query(at): Query<At>,
) -> R<Json<Value>> {
    session(&app, &headers)?;
    let path = library::safe_path(&app.root, &at.path)
        .filter(|path| path.is_file())
        .ok_or((StatusCode::NOT_FOUND, "File not found."))?;
    let key = auth::token();
    let mut tickets = app.tickets.lock().unwrap();
    tickets.retain(|_, ticket| ticket.1 > Instant::now());
    tickets.insert(key.clone(), (path, Instant::now() + Duration::from_secs(300)));
    Ok(Json(json!({ "url": format!("/media/{key}"), "expires_in": 300 })))
}

async fn media(
    State(app): S,
    Param(key): Param<String>,
    req: Request,
) -> R<Response> {
    let path = {
        let mut tickets = app.tickets.lock().unwrap();
        let ticket = tickets.get(&key).cloned();
        match ticket {
            Some((path, expires)) if expires > Instant::now() && path.is_file() => path,
            _ => {
                tickets.remove(&key);
                return Err((StatusCode::NOT_FOUND, "Media link expired or file is unavailable."));
            }
        }
    };
    // ServeFile handles Range requests, so seeking works.
    let mut res = tower_http::services::ServeFile::new(&path)
        .oneshot(req)
        .await
        .map_err(|_| (StatusCode::NOT_FOUND, "Media link expired or file is unavailable."))?
        .into_response();
    let ext = path
        .extension()
        .map(|ext| ext.to_string_lossy().to_lowercase())
        .unwrap_or_default();
    let disposition = if is_inline_media(&ext) {
        "inline"
    } else {
        "attachment"
    };
    {
        let headers = res.headers_mut();
        headers.insert(
            header::X_CONTENT_TYPE_OPTIONS,
            HeaderValue::from_static("nosniff"),
        );
        headers.insert(
            header::CACHE_CONTROL,
            HeaderValue::from_static("private, no-store"),
        );
        let name = path
            .file_name()
            .map(|name| name.to_string_lossy().into_owned())
            .unwrap_or_default();
        let encoded =
            percent_encoding::utf8_percent_encode(&name, percent_encoding::NON_ALPHANUMERIC);
        if let Ok(value) =
            HeaderValue::from_str(&format!("{disposition}; filename*=UTF-8''{encoded}"))
        {
            headers.insert(header::CONTENT_DISPOSITION, value);
        }
    }
    Ok(res)
}

/// Deletes a half-written upload if the request fails or the client disconnects.
struct PartialUpload(Option<PathBuf>);
impl Drop for PartialUpload {
    fn drop(&mut self) {
        if let Some(path) = &self.0 {
            let _ = fs::remove_file(path);
        }
    }
}

fn write_session(app: &App, headers: &HeaderMap) -> R<Session> {
    let session = session(app, headers)?;
    if !session.can_control() {
        return Err((StatusCode::FORBIDDEN, "This device is view-only."));
    }
    Ok(session)
}

fn parse_json_body(body: &str) -> R<Value> {
    serde_json::from_str(body).map_err(|_| (StatusCode::BAD_REQUEST, "Expected JSON."))
}

async fn library_upload(
    State(app): S,
    headers: HeaderMap,
    Query(at): Query<At>,
    body: Body,
) -> R<(StatusCode, Json<Value>)> {
    write_session(&app, &headers)?;
    let target = library::safe_path(&app.root, &at.path)
        .ok_or((StatusCode::FORBIDDEN, "Hidden paths, traversal and symbolic links are not allowed."))?;
    if target == app.root || target.file_name().is_none() {
        return Err((StatusCode::BAD_REQUEST, "A filename is required."));
    }
    let conflict = (
        StatusCode::CONFLICT,
        "File already exists or destination folder is missing.",
    );
    if tokio::fs::symlink_metadata(&target).await.is_ok() {
        return Err(conflict);
    }
    let parent = target.parent().ok_or(conflict)?;
    if !tokio::fs::metadata(parent).await.map(|m| m.is_dir()).unwrap_or(false) {
        return Err(conflict);
    }
    let part_path = parent.join(format!(".pocketremote-upload-{}.part", &auth::token()[..24]));
    let mut file = tokio::fs::OpenOptions::new()
        .write(true)
        .create_new(true)
        .open(&part_path)
        .await
        .map_err(|_| (StatusCode::INTERNAL_SERVER_ERROR, "Upload failed."))?;
    let mut partial = PartialUpload(Some(part_path.clone()));
    let failed = (StatusCode::INTERNAL_SERVER_ERROR, "Upload failed.");
    let (mut stream, mut size) = (body.into_data_stream(), 0u64);
    while let Some(chunk) = stream.next().await {
        let chunk = chunk.map_err(|_| failed)?;
        size += chunk.len() as u64;
        if size > app.limit {
            return Err((StatusCode::PAYLOAD_TOO_LARGE, "File is too large."));
        }
        file.write_all(&chunk).await.map_err(|_| failed)?;
    }
    file.flush().await.map_err(|_| failed)?;
    file.sync_all().await.map_err(|_| failed)?;
    drop(file);
    match tokio::fs::hard_link(&part_path, &target).await {
        Ok(()) => {
            let _ = tokio::fs::remove_file(&part_path).await;
            partial.0 = None;
        }
        Err(error) if error.kind() == std::io::ErrorKind::AlreadyExists => return Err(conflict),
        Err(_) => return Err(failed),
    }
    let name = target
        .file_name()
        .map(|name| name.to_string_lossy().into_owned())
        .unwrap_or_default();
    Ok((
        StatusCode::CREATED,
        Json(json!({ "ok": true, "name": name, "size": size })),
    ))
}

async fn library_folder(
    State(app): S,
    headers: HeaderMap,
    body: String,
) -> R<(StatusCode, Json<Value>)> {
    write_session(&app, &headers)?;
    let data = parse_json_body(&body)?;
    let rel = data.get("path").and_then(Value::as_str).map(str::trim).unwrap_or("");
    if rel.is_empty() {
        return Err((StatusCode::BAD_REQUEST, "Folder path is required."));
    }
    let folder = library::safe_path(&app.root, rel)
        .ok_or((StatusCode::FORBIDDEN, "Hidden paths, traversal and symbolic links are not allowed."))?;
    if folder == app.root {
        return Err((StatusCode::BAD_REQUEST, "Folder path is required."));
    }
    match tokio::fs::create_dir(&folder).await {
        Ok(()) => Ok((StatusCode::CREATED, Json(json!({ "ok": true, "path": rel })))),
        Err(error) if error.kind() == std::io::ErrorKind::AlreadyExists => {
            Err((StatusCode::CONFLICT, "A file or folder with that name already exists."))
        }
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => {
            Err((StatusCode::NOT_FOUND, "Parent folder does not exist."))
        }
        Err(_) => Err((StatusCode::FORBIDDEN, "Cannot create folder.")),
    }
}

async fn library_delete(
    State(app): S,
    headers: HeaderMap,
    Query(at): Query<At>,
) -> R<Json<Value>> {
    write_session(&app, &headers)?;
    let path = library::safe_path(&app.root, &at.path)
        .ok_or((StatusCode::FORBIDDEN, "Hidden paths, traversal and symbolic links are not allowed."))?;
    let meta = tokio::fs::symlink_metadata(&path)
        .await
        .map_err(|_| (StatusCode::NOT_FOUND, "File not found."))?;
    if meta.is_dir() {
        return Err((
            StatusCode::CONFLICT,
            "Deleting folders recursively is disabled. Remove files first.",
        ));
    }
    tokio::fs::remove_file(&path)
        .await
        .map_err(|_| (StatusCode::FORBIDDEN, "Cannot delete file."))?;
    app.tickets.lock().unwrap().retain(|_, (ticket_path, _)| ticket_path != &path);
    Ok(Json(json!({ "ok": true })))
}

async fn library_rename(
    State(app): S,
    headers: HeaderMap,
    body: String,
) -> R<Json<Value>> {
    write_session(&app, &headers)?;
    let data = parse_json_body(&body)?;
    let source_rel = data.get("source").and_then(Value::as_str).unwrap_or("");
    let destination_rel = data.get("destination").and_then(Value::as_str).unwrap_or("");
    if source_rel.is_empty() || destination_rel.is_empty() {
        return Err((StatusCode::BAD_REQUEST, "Source and destination paths are required."));
    }
    let source = library::safe_path(&app.root, source_rel)
        .ok_or((StatusCode::FORBIDDEN, "Hidden paths, traversal and symbolic links are not allowed."))?;
    let destination = library::safe_path(&app.root, destination_rel)
        .ok_or((StatusCode::FORBIDDEN, "Hidden paths, traversal and symbolic links are not allowed."))?;
    if source == app.root || destination == app.root {
        return Err((StatusCode::BAD_REQUEST, "Cannot rename the shared root."));
    }
    if tokio::fs::symlink_metadata(&source).await.is_err() {
        return Err((StatusCode::NOT_FOUND, "Source does not exist."));
    }
    if tokio::fs::symlink_metadata(&destination).await.is_ok() {
        return Err((StatusCode::CONFLICT, "Destination already exists."));
    }
    if tokio::fs::metadata(&source).await.map(|m| m.is_dir()).unwrap_or(false)
        && destination.starts_with(&source)
    {
        return Err((StatusCode::BAD_REQUEST, "A folder cannot be moved inside itself."));
    }
    let parent_ok = destination
        .parent()
        .and_then(|parent| std::fs::metadata(parent).ok())
        .map(|meta| meta.is_dir())
        .unwrap_or(false);
    if !parent_ok {
        return Err((StatusCode::NOT_FOUND, "Destination parent folder does not exist."));
    }
    tokio::fs::rename(&source, &destination)
        .await
        .map_err(|_| (StatusCode::FORBIDDEN, "Cannot rename item."))?;
    Ok(Json(json!({ "ok": true, "path": destination_rel })))
}

// ---------- WebSocket remote control ----------

async fn ws_handler(ws: WebSocketUpgrade, State(app): S) -> Response {
    ws.max_message_size(MAX_WS_MESSAGE)
        .max_frame_size(MAX_WS_MESSAGE)
        .on_upgrade(move |socket| handle_socket(socket, app))
}

async fn send_close(sender: &mut futures_util::stream::SplitSink<WebSocket, Message>, code: u16, reason: &'static str) {
    let _ = sender
        .send(Message::Close(Some(CloseFrame {
            code,
            reason: reason.into(),
        })))
        .await;
}

async fn handle_socket(socket: WebSocket, app: Arc<App>) {
    let (mut sender, mut receiver) = socket.split();
    let first = tokio::time::timeout(Duration::from_secs(5), receiver.next()).await;
    let text = match first {
        Err(_) => {
            send_close(&mut sender, 4001, "Authentication timeout").await;
            return;
        }
        Ok(Some(Ok(Message::Text(text)))) => text,
        Ok(Some(Ok(Message::Close(_)))) | Ok(None) => return,
        Ok(_) => {
            let _ = sender
                .send(Message::Text(
                    json!({"type":"auth_error","message":"Login required."}).to_string(),
                ))
                .await;
            send_close(&mut sender, 4003, "Unauthorized").await;
            return;
        }
    };
    let token = serde_json::from_str::<Value>(&text)
        .ok()
        .and_then(|data| {
            let object = data.as_object()?;
            if object.get("type").and_then(Value::as_str) != Some("auth") {
                return None;
            }
            object
                .get("token")
                .and_then(Value::as_str)
                .map(str::to_string)
        })
        .unwrap_or_default();
    let Some(session) = app.auth.lock().unwrap().valid(&token) else {
        let _ = sender
            .send(Message::Text(
                json!({"type":"auth_error","message":"Login required."}).to_string(),
            ))
            .await;
        send_close(&mut sender, 4003, "Unauthorized").await;
        return;
    };

    audit::record(
        "websocket_connected",
        Some(&session.id),
        Some(&session.role),
    );
    let runtime = app.runtime.lock().unwrap().clone();
    let mut role = session.role.clone();
    if runtime.control_mode == "view-only" {
        role = "viewer".to_string();
    }
    let mut owns_control = false;
    if role == "controller" {
        let mut active = app.active_controller.lock().unwrap();
        if active.is_none() {
            *active = Some(token.clone());
            owns_control = true;
        }
    }
    if !owns_control {
        role = "viewer".to_string();
    }
    let hello = json!({
        "type": "hello",
        "fps": runtime.fps,
        "max_width": app.settings.max_width,
        "role": role,
        "control_mode": runtime.control_mode,
    });
    if sender.send(Message::Text(hello.to_string())).await.is_ok() {
        let mut stream_fps = runtime.fps;
        let mut next_frame = tokio::time::Instant::now();

        loop {
            tokio::select! {
                message = receiver.next() => {
                    match message {
                        Some(Ok(Message::Text(text))) => {
                            if app.auth.lock().unwrap().valid(&token).is_none() {
                                send_close(&mut sender, 4003, "Session revoked or expired").await;
                                break;
                            }
                            let Ok(payload) = serde_json::from_str::<Value>(&text) else { continue; };
                            if !payload.is_object() { continue; }
                            let kind = payload.get("type").and_then(Value::as_str).unwrap_or("");
                            let control_mode = app.runtime.lock().unwrap().control_mode.clone();
                            let may_control = owns_control && control_mode != "view-only";
                            match kind {
                                "pointer" if may_control => {
                                    let result = (|| -> Result<(), String> {
                                        let screen_w = match payload.get("screen_w") {
                                            Some(value) => coerce_int(value).ok_or_else(|| "screen_w must be a number.".to_string())?,
                                            None => 1920,
                                        };
                                        let screen_h = match payload.get("screen_h") {
                                            Some(value) => coerce_int(value).ok_or_else(|| "screen_h must be a number.".to_string())?,
                                            None => 1080,
                                        };
                                        app.desktop.pointer(&payload, screen_w as f64, screen_h as f64)
                                    })();
                                    if let Err(error) = result {
                                        let _ = sender.send(Message::Text(json!({"type":"input_error","message":truncate_chars(&error,180)}).to_string())).await;
                                    }
                                }
                                "key" if may_control => {
                                    if let Err(error) = app.desktop.key(&payload) {
                                        let _ = sender.send(Message::Text(json!({"type":"input_error","message":truncate_chars(&error,180)}).to_string())).await;
                                    }
                                }
                                "shortcut" if may_control => {
                                    let name = payload.get("name").and_then(Value::as_str).unwrap_or("");
                                    if let Err(error) = app.desktop.shortcut(name) {
                                        let _ = sender.send(Message::Text(json!({"type":"input_error","message":truncate_chars(&error,180)}).to_string())).await;
                                    }
                                }
                                "quality" => {
                                    let result = (|| -> Result<u32, String> {
                                        let value = match payload.get("fps") {
                                            Some(value) => coerce_int(value).ok_or_else(|| "FPS must be a number.".to_string())?,
                                            None => app.runtime.lock().unwrap().fps as i64,
                                        };
                                        Ok(value.clamp(1, 20) as u32)
                                    })();
                                    match result {
                                        Ok(fps) => {
                                            stream_fps = fps;
                                            let _ = sender.send(Message::Text(json!({"type":"quality_set","fps":fps}).to_string())).await;
                                        }
                                        Err(error) => {
                                            let _ = sender.send(Message::Text(json!({"type":"input_error","message":truncate_chars(&error,180)}).to_string())).await;
                                        }
                                    }
                                }
                                "ping" => {
                                    let sent_at = payload.get("sent_at").cloned().unwrap_or(Value::Null);
                                    let _ = sender.send(Message::Text(json!({"type":"pong","sent_at":sent_at}).to_string())).await;
                                }
                                "status" => {
                                    let _ = sender.send(Message::Text(json!({"type":"status","role":role,"control_mode":control_mode}).to_string())).await;
                                }
                                _ => {}
                            }
                        }
                        Some(Ok(Message::Close(_))) | None => break,
                        Some(Err(_)) => break,
                        Some(Ok(_)) => {}
                    }
                }
                _ = tokio::time::sleep_until(next_frame) => {
                    if app.auth.lock().unwrap().valid(&token).is_none() {
                        send_close(&mut sender, 4003, "Session revoked or expired").await;
                        break;
                    }
                    let started = tokio::time::Instant::now();
                    let capture_app = app.clone();
                    let captured = tokio::task::spawn_blocking(move || capture_app.desktop.capture_jpeg()).await;
                    match captured {
                        Ok(Ok((jpeg, width, height))) => {
                            if sender.send(Message::Binary(jpeg)).await.is_err() { break; }
                            let meta = json!({
                                "type": "screen_meta",
                                "width": width,
                                "height": height,
                                "sent_at": unix_now(),
                            });
                            if sender.send(Message::Text(meta.to_string())).await.is_err() { break; }
                            let fps = stream_fps.clamp(1, 20) as u64;
                            let mut target = started + Duration::from_secs_f64(1.0 / fps as f64);
                            let now = tokio::time::Instant::now();
                            if target < now {
                                target = now + Duration::from_millis(10);
                            }
                            next_frame = target;
                        }
                        Ok(Err(error)) => {
                            if sender.send(Message::Text(json!({"type":"capture_error","message":truncate_chars(&error,180)}).to_string())).await.is_err() { break; }
                            next_frame = tokio::time::Instant::now() + Duration::from_secs(1);
                        }
                        Err(_) => {
                            if sender.send(Message::Text(json!({"type":"capture_error","message":"Screen capture task failed."}).to_string())).await.is_err() { break; }
                            next_frame = tokio::time::Instant::now() + Duration::from_secs(1);
                        }
                    }
                }
            }
        }
    }

    audit::record("websocket_disconnected", Some(&session.id), None);
    if owns_control {
        let mut active = app.active_controller.lock().unwrap();
        if active.as_deref() == Some(token.as_str()) {
            *active = None;
        }
    }
}

// ---------- command line ----------

fn usage() -> String {
    format!(
        "PocketRemote {VERSION}\nSelf-hosted remote desktop and shared media library.\n\n\
Usage: pocketremote [OPTIONS]\n\n\
Options:\n\
  --host <ADDR>        Bind address (default: POCKETREMOTE_HOST or 127.0.0.1)\n\
  --port <PORT>        TCP port (default: POCKETREMOTE_PORT or 8765)\n\
  --share-dir <PATH>   Shared media folder (default: POCKETREMOTE_SHARE or ~/PocketShare)\n\
  --doctor             Check display, share folder and listener availability, then exit\n\
  --check-config       Validate configuration and print non-secret settings\n\
  --generate-pin       Print a random PIN suitable for .env\n\
  --version            Print version\n\
  -h, --help           Print help\n\n\
LAN access: use a trusted private network; never port-forward the HTTP server publicly."
    )
}

fn next_arg(args: &mut impl Iterator<Item = String>, flag: &str) -> String {
    match args.next() {
        Some(value) => value,
        None => {
            eprintln!("error: {flag} requires a value");
            std::process::exit(2);
        }
    }
}

fn doctor_checks(settings: &Settings, root: &FsPath) -> bool {
    println!(
        "Shared folder: {} ({})",
        root.display(),
        if root.is_dir() { "available" } else { "not created yet" }
    );
    let display = env::var("WAYLAND_DISPLAY").ok().filter(|v| !v.is_empty())
        .or_else(|| env::var("DISPLAY").ok().filter(|v| !v.is_empty()));
    println!(
        "Desktop session: {}",
        if display.is_some() { "detected" } else { "not detected (screen capture/input may fail)" }
    );
    let addr = format!("{}:{}", settings.host, settings.port);
    match std::net::TcpListener::bind(&addr) {
        Ok(listener) => {
            drop(listener);
            println!("Listener {addr}: available");
            true
        }
        Err(error) => {
            println!("Listener {addr}: unavailable ({error})");
            false
        }
    }
}

// ---------- startup ----------

#[tokio::main]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    let _ = dotenvy::dotenv();
    let mut args = env::args().skip(1);
    let (mut host, mut port, mut share_arg) = (None::<String>, None::<u16>, None::<String>);
    let (mut doctor, mut check_config) = (false, false);
    while let Some(arg) = args.next() {
        match arg.as_str() {
            "--generate-pin" => {
                println!("{}", auth::token());
                return Ok(());
            }
            "--version" => {
                println!("PocketRemote {VERSION}");
                return Ok(());
            }
            "--help" | "-h" => {
                println!("{}", usage());
                return Ok(());
            }
            "--doctor" => doctor = true,
            "--check-config" => check_config = true,
            "--host" => host = Some(next_arg(&mut args, "--host")),
            "--port" => {
                let raw = next_arg(&mut args, "--port");
                match raw.parse::<i64>() {
                    Ok(value) if (1..=65535).contains(&value) => port = Some(value as u16),
                    _ => {
                        eprintln!("error: --port must be between 1 and 65535");
                        std::process::exit(2);
                    }
                }
            }
            "--share-dir" => share_arg = Some(next_arg(&mut args, "--share-dir")),
            other => {
                eprintln!("error: unknown option: {other}");
                std::process::exit(2);
            }
        }
    }

    let mut settings = Settings::from_env_with(!(doctor || check_config));
    if let Some(value) = host {
        settings.host = value;
    }
    if let Some(value) = port {
        settings.port = value;
    }
    let share = share_arg.unwrap_or_else(|| {
        env::var("POCKETREMOTE_SHARE")
            .unwrap_or_else(|_| format!("{}/PocketShare", env_string("HOME", ".")))
    });
    let root = expand_home(&share);
    if check_config {
        println!("Configuration valid");
        println!("Bind: {}:{}", settings.host, settings.port);
        println!("Frame rate: {} FPS", settings.fps);
        println!("Capture width: {}px", settings.max_width);
        println!("JPEG quality: {}", settings.jpeg_quality);
        println!("Session idle timeout: {}s (24-hour hard cap)", settings.session_ttl);
        println!("Shared folder: {}", root.display());
        let configured = env::var("POCKETREMOTE_PIN")
            .map(|value| !value.is_empty() && value != "replace-this-with-a-long-random-secret")
            .unwrap_or(false);
        if configured {
            println!("PIN: configured");
        } else {
            println!("PIN: temporary (set POCKETREMOTE_PIN in .env to keep it across restarts)");
        }
        return Ok(());
    }
    if doctor {
        println!("PocketRemote environment diagnostics");
        let listener_ok = doctor_checks(&settings, &root);
        if settings.host != "127.0.0.1" && settings.host != "localhost" && settings.host != "::1" {
            println!("Network exposure: non-loopback bind; restrict this to a trusted LAN/VPN and use HTTPS for untrusted networks.");
        }
        if !listener_ok {
            std::process::exit(1);
        }
        return Ok(());
    }

    fs::create_dir_all(&root)?;
    let root = root.canonicalize()?;
    let limit_mb = env::var("POCKETREMOTE_MAX_UPLOAD_MB")
        .ok()
        .and_then(|value| value.trim().parse::<i64>().ok())
        .unwrap_or(2048)
        .clamp(1, 10240) as u64;
    let limit = limit_mb * 1024 * 1024;

    let preferences = prefs::load_preferences(
        RuntimeSettings::defaults(settings.fps, settings.jpeg_quality),
        &prefs::preferences_path(),
    );
    let app = Arc::new(App {
        auth: Mutex::new(Auth::new(settings.session_ttl)),
        tickets: Mutex::new(HashMap::new()),
        desktop: Desktop::new(settings.max_width, preferences.jpeg_quality),
        runtime: Mutex::new(preferences),
        active_controller: Mutex::new(None),
        settings: settings.clone(),
        root,
        limit,
    });

    let router = Router::new()
        .route("/", get(index))
        .route("/library", get(library_page))
        .route("/styles.css", get(styles))
        .route("/app.js", get(app_js))
        .route("/library.css", get(library_css))
        .route("/library.js", get(library_js))
        .route("/library-ui.js", get(library_ui_js))
        .route("/manifest.webmanifest", get(manifest))
        .route("/icon.svg", get(icon))
        .route("/api/login", post(login))
        .route("/api/pair", post(pair_device))
        .route("/api/pair-code", post(create_pair_code))
        .route("/api/devices", get(list_devices))
        .route("/api/devices/:device_id", axum::routing::delete(revoke_device))
        .route("/api/settings", get(settings_api).post(settings_api))
        .route("/api/health", get(health))
        .route("/api/audit", get(audit_api))
        .route("/api/network", get(network_api))
        .route("/ws", get(ws_handler))
        .route("/api/library", get(library_list))
        .route("/api/library/ticket", post(library_ticket))
        .route("/api/library/folder", post(library_folder))
        .route("/api/library/rename", post(library_rename))
        .route(
            "/api/library/file",
            put(library_upload)
                .delete(library_delete)
                .layer(DefaultBodyLimit::disable()),
        )
        .route("/media/:key", get(media))
        .layer(middleware::from_fn(security_headers))
        .with_state(app);

    let addr = format!("{}:{}", settings.host, settings.port);
    let listener = match tokio::net::TcpListener::bind(&addr).await {
        Ok(listener) => listener,
        Err(error) if error.kind() == std::io::ErrorKind::AddrInUse => {
            eprintln!(
                "error: port {} is already in use on {}; choose another with --port or POCKETREMOTE_PORT",
                settings.port, settings.host
            );
            std::process::exit(1);
        }
        Err(error) => {
            eprintln!("error: could not start PocketRemote: {error}");
            std::process::exit(1);
        }
    };
    println!("PocketRemote {VERSION} listening on http://{addr}");
    if settings.host == "127.0.0.1" {
        println!("Loopback-only mode. Set POCKETREMOTE_HOST=0.0.0.0 for trusted LAN access.");
    }
    axum::serve(
        listener,
        router.into_make_service_with_connect_info::<SocketAddr>(),
    )
    .await?;
    Ok(())
}
