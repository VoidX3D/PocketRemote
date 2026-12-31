//! Small privacy-conscious JSONL audit log for security-relevant events.
use serde_json::Value;
use std::{
    env, fs,
    io::Write,
    path::PathBuf,
    time::{SystemTime, UNIX_EPOCH},
};

pub fn audit_path() -> PathBuf {
    let state_home = env::var("XDG_STATE_HOME")
        .ok()
        .filter(|v| !v.is_empty())
        .map(PathBuf::from)
        .or_else(|| {
            env::var("HOME")
                .ok()
                .map(|h| PathBuf::from(h).join(".local").join("state"))
        })
        .unwrap_or_else(|| PathBuf::from(".local/state"));
    state_home.join("pocketremote").join("audit.jsonl")
}

fn truncate(value: &str, limit: usize) -> String {
    value.chars().take(limit).collect()
}

/// Append a bounded event. Never pass secrets, raw request bodies, or media data.
pub fn record(event: &str, device_id: Option<&str>, detail: Option<&str>) {
    let path = audit_path();
    let result = (|| -> std::io::Result<()> {
        if let Some(parent) = path.parent() {
            fs::create_dir_all(parent)?;
        }
        let now = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let mut row = format!(
            "{{\"ts\":{},\"event\":{}",
            now,
            serde_json::to_string(&truncate(event, 48))?
        );
        if let Some(id) = device_id.filter(|v| !v.is_empty()) {
            row.push_str(&format!(
                ",\"device_id\":{}",
                serde_json::to_string(&truncate(id, 32))?
            ));
        }
        if let Some(detail) = detail.filter(|v| !v.is_empty()) {
            row.push_str(&format!(
                ",\"detail\":{}",
                serde_json::to_string(&truncate(detail, 120))?
            ));
        }
        row.push_str("}\n");
        let mut options = fs::OpenOptions::new();
        options.append(true).create(true).write(true);
        #[cfg(unix)]
        {
            use std::os::unix::fs::OpenOptionsExt;
            options.mode(0o600);
        }
        let mut file = options.open(&path)?;
        file.write_all(row.as_bytes())?;
        Ok(())
    })();
    if let Err(error) = result {
        eprintln!("Could not write audit log: {error}");
    }
}

pub fn recent_events(limit: i64) -> Vec<Value> {
    let bounded = limit.clamp(1, 200) as usize;
    let Ok(text) = fs::read_to_string(audit_path()) else {
        return Vec::new();
    };
    let lines: Vec<&str> = text.lines().collect();
    let start = lines.len().saturating_sub(bounded);
    let mut events = Vec::new();
    for line in &lines[start..] {
        if let Ok(value) = serde_json::from_str::<Value>(line) {
            if value.is_object() {
                events.push(value);
            }
        }
    }
    events
}
