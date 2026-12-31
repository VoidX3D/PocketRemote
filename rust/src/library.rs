//! Path rules for the shared folder.
use std::path::{Component, Path, PathBuf};

/// Join `rel` to the canonical `root`, refusing `..`, hidden names and symlink escapes.
/// The last part may not exist yet (uploads); its parent must.
pub fn safe_path(root: &Path, rel: &str) -> Option<PathBuf> {
    let rel = Path::new(rel);
    let plain = rel.components().all(|c| matches!(c, Component::Normal(n) if !n.to_string_lossy().starts_with('.')));
    if !plain { return None; }
    let path = root.join(rel);
    let real = match path.canonicalize() {
        Ok(p) => p,
        // A dangling symlink must not be treated as a new file.
        Err(_) if path.symlink_metadata().is_err() => path.parent()?.canonicalize().ok()?.join(path.file_name()?),
        Err(_) => return None,
    };
    real.starts_with(root).then_some(real)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn blocks_escapes() {
        let root = std::env::temp_dir().canonicalize().unwrap();
        assert!(safe_path(&root, "new.mp3").is_some());
        for bad in ["../x", "/etc/passwd", ".env"] {
            assert!(safe_path(&root, bad).is_none(), "{bad}");
        }
    }
}
