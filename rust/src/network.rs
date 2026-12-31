//! Read-only, bounded local network diagnostics; never changes network configuration.
use serde_json::{json, Value};
use std::{env, fs, path::PathBuf, time::Duration};

fn which(name: &str) -> Option<PathBuf> {
    let paths = env::var_os("PATH")?;
    env::split_paths(&paths).find_map(|dir| {
        let candidate = dir.join(name);
        let meta = fs::metadata(&candidate).ok()?;
        if !meta.is_file() {
            return None;
        }
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            if meta.permissions().mode() & 0o111 == 0 {
                return None;
            }
        }
        Some(candidate)
    })
}

fn text_field(value: &Value, key: &str, limit: usize) -> Option<String> {
    value
        .get(key)
        .and_then(|v| match v {
            Value::String(s) => Some(s.clone()),
            Value::Number(n) => Some(n.to_string()),
            Value::Bool(b) => Some(b.to_string()),
            _ => None,
        })
        .map(|s| s.chars().take(limit).collect())
}

pub async fn get_network_info() -> Value {
    let mut nameservers: Vec<String> = Vec::new();
    if let Ok(text) = fs::read_to_string("/etc/resolv.conf") {
        for line in text.lines() {
            let parts: Vec<&str> = line.split_whitespace().collect();
            if parts.len() == 2 && parts[0] == "nameserver" {
                nameservers.push(parts[1].to_string());
            }
        }
    }
    nameservers.truncate(8);

    let tailscale_bin = which("tailscale");
    let mut tailscale = json!({
        "installed": tailscale_bin.is_some(),
        "state": "unknown",
    });
    if let Some(binary) = tailscale_bin {
        let run = tokio::time::timeout(
            Duration::from_secs(2),
            tokio::process::Command::new(binary)
                .args(["status", "--json"])
                .output(),
        )
        .await;
        match run {
            Ok(Ok(output)) if output.status.success() => {
                match serde_json::from_slice::<Value>(&output.stdout) {
                    Ok(data) => {
                        let state = text_field(&data, "BackendState", 40)
                            .unwrap_or_else(|| "unknown".to_string());
                        let mut self_name = data
                            .get("Self")
                            .and_then(|v| v.get("DNSName"))
                            .and_then(|v| v.as_str())
                            .unwrap_or("")
                            .chars()
                            .take(160)
                            .collect::<String>();
                        self_name = self_name.trim_end_matches('.').to_string();
                        let peers = data
                            .get("Peer")
                            .and_then(|v| v.as_object())
                            .map(|o| o.len())
                            .unwrap_or(0);
                        tailscale = json!({
                            "installed": true,
                            "state": state,
                            "self": self_name,
                            "peer_count": peers,
                        });
                    }
                    Err(_) => {
                        tailscale["state"] = json!("unavailable");
                    }
                }
            }
            Ok(Ok(_)) => {
                tailscale["state"] = json!("not-connected-or-unavailable");
            }
            Ok(Err(_)) | Err(_) => {
                tailscale["state"] = json!("unavailable");
            }
        }
    }

    json!({
        "dns_nameservers": nameservers,
        "tailscale": tailscale,
        "docker": { "installed": which("docker").is_some() },
        "network_tools": { "ip": which("ip").is_some() },
    })
}
