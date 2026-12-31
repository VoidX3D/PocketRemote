//! Persistent, validated preferences for the PocketRemote host UI.
use serde::{Deserialize, Serialize};
use std::{
    env, fs,
    io::{self, Write},
    path::{Path, PathBuf},
};

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq, Eq)]
pub struct RuntimeSettings {
    pub fps: u32,
    pub jpeg_quality: u32,
    pub control_mode: String,
}

impl RuntimeSettings {
    pub fn defaults(fps: u32, jpeg_quality: u32) -> Self {
        Self {
            fps,
            jpeg_quality,
            control_mode: "single-controller".to_string(),
        }
    }

    pub fn normalized(mut self) -> Self {
        self.fps = self.fps.clamp(1, 20);
        self.jpeg_quality = self.jpeg_quality.clamp(20, 90);
        if self.control_mode != "view-only" && self.control_mode != "single-controller" {
            self.control_mode = "single-controller".to_string();
        }
        self
    }
}

pub fn preferences_path() -> PathBuf {
    let base = env::var("XDG_CONFIG_HOME")
        .ok()
        .filter(|v| !v.is_empty())
        .map(PathBuf::from)
        .or_else(|| {
            env::var("HOME")
                .ok()
                .map(|h| PathBuf::from(h).join(".config"))
        })
        .unwrap_or_else(|| PathBuf::from(".config"));
    base.join("pocketremote").join("runtime.json")
}

/// Load only known, bounded values; corrupted files safely fall back to defaults.
pub fn load_preferences(fallback: RuntimeSettings, path: &Path) -> RuntimeSettings {
    let mut result = fallback.normalized();
    let Ok(text) = fs::read_to_string(path) else {
        return result;
    };
    let Ok(value) = serde_json::from_str::<serde_json::Value>(&text) else {
        return result;
    };
    let Some(obj) = value.as_object() else {
        return result;
    };
    if let Some(mode) = obj.get("control_mode").and_then(|v| v.as_str()) {
        if mode == "view-only" || mode == "single-controller" {
            result.control_mode = mode.to_string();
        }
    }
    for (key, low, high) in [("fps", 1, 20), ("jpeg_quality", 20, 90)] {
        if let Some(raw) = obj.get(key).and_then(|v| v.as_i64()) {
            let bounded = raw.clamp(low, high) as u32;
            if key == "fps" {
                result.fps = bounded;
            } else {
                result.jpeg_quality = bounded;
            }
        }
    }
    result
}

/// Atomically save validated preferences with owner-only permissions.
pub fn save_preferences(value: &RuntimeSettings, path: &Path) -> io::Result<()> {
    let clean = value.clone().normalized();
    let parent = path
        .parent()
        .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidInput, "invalid preferences path"))?;
    fs::create_dir_all(parent)?;
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let _ = fs::set_permissions(parent, fs::Permissions::from_mode(0o700));
    }
    let temporary = parent.join(format!(
        ".runtime-{}-{}",
        std::process::id(),
        crate::auth::token()
    ));
    let result = (|| -> io::Result<()> {
        let mut options = fs::OpenOptions::new();
        options.write(true).create_new(true);
        #[cfg(unix)]
        {
            use std::os::unix::fs::OpenOptionsExt;
            options.mode(0o600);
        }
        let mut file = options.open(&temporary)?;
        let body = serde_json::to_vec_pretty(&clean)?;
        file.write_all(&body)?;
        file.write_all(b"\n")?;
        file.flush()?;
        file.sync_all()?;
        drop(file);
        fs::rename(&temporary, path)?;
        Ok(())
    })();
    if result.is_err() {
        let _ = fs::remove_file(&temporary);
    }
    result
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp_path(label: &str) -> PathBuf {
        let dir = env::temp_dir().join(format!(
            "pocketremote-prefs-{label}-{}-{}",
            std::process::id(),
            crate::auth::token()
        ));
        dir.join("runtime.json")
    }

    #[test]
    fn round_trip_and_owner_only_permissions() {
        let path = temp_path("roundtrip");
        let value = RuntimeSettings {
            fps: 12,
            jpeg_quality: 75,
            control_mode: "view-only".into(),
        };
        save_preferences(&value, &path).unwrap();
        let loaded = load_preferences(RuntimeSettings::defaults(8, 65), &path);
        assert_eq!(loaded, value);
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            let mode = fs::metadata(&path).unwrap().permissions().mode() & 0o777;
            assert_eq!(mode, 0o600);
        }
        fs::remove_dir_all(path.parent().unwrap()).unwrap();
    }

    #[test]
    fn corrupted_files_fall_back_and_values_clamp() {
        let path = temp_path("corrupt");
        fs::create_dir_all(path.parent().unwrap()).unwrap();
        fs::write(&path, "not json").unwrap();
        let loaded = load_preferences(RuntimeSettings::defaults(8, 65), &path);
        assert_eq!(loaded, RuntimeSettings::defaults(8, 65));

        fs::write(
            &path,
            r#"{"fps": 99, "jpeg_quality": 5, "control_mode": "unknown"}"#,
        )
        .unwrap();
        let loaded = load_preferences(RuntimeSettings::defaults(8, 65), &path);
        assert_eq!(loaded.fps, 20);
        assert_eq!(loaded.jpeg_quality, 20);
        assert_eq!(loaded.control_mode, "single-controller");

        fs::write(
            &path,
            r#"{"fps": true, "jpeg_quality": "80", "control_mode": "view-only"}"#,
        )
        .unwrap();
        let loaded = load_preferences(RuntimeSettings::defaults(8, 65), &path);
        assert_eq!(loaded.fps, 8);
        assert_eq!(loaded.jpeg_quality, 65);
        assert_eq!(loaded.control_mode, "view-only");
        fs::remove_dir_all(path.parent().unwrap()).unwrap();
    }
}
