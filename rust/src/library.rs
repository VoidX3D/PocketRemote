//! Path rules for the shared folder.
use std::path::{Path, PathBuf};

/// Resolve a relative path below the canonical shared root.
/// Rejects NUL bytes, hidden names, traversal, absolute paths and symlinks.
pub fn safe_path(root: &Path, rel: &str) -> Option<PathBuf> {
    if rel.contains('\0') {
        return None;
    }
    let root = root.canonicalize().ok()?;
    let rel = if rel == "/" { "" } else { rel };
    if rel.is_empty() {
        return Some(root);
    }
    let raw = Path::new(rel);
    if raw.is_absolute() {
        return None;
    }
    let mut current = root.clone();
    for part in rel.split('/') {
        if part.is_empty() {
            continue;
        }
        if part == "." || part == ".." || part.starts_with('.') {
            return None;
        }
        current.push(part);
        if std::fs::symlink_metadata(&current)
            .map(|meta| meta.file_type().is_symlink())
            .unwrap_or(false)
        {
            return None;
        }
    }
    let resolved = match current.canonicalize() {
        Ok(path) => path,
        Err(_) => {
            // New upload destination: resolve its existing parent and keep the filename.
            let name = current.file_name()?.to_os_string();
            let parent = current.parent()?.canonicalize().ok()?;
            parent.join(name)
        }
    };
    resolved.starts_with(&root).then_some(resolved)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::fs;

    #[test]
    fn blocks_escapes_and_hidden_paths() {
        let root = std::env::temp_dir().join(format!("pr-safe-{}", std::process::id()));
        let _ = fs::remove_dir_all(&root);
        fs::create_dir_all(root.join("folder")).unwrap();
        fs::write(root.join("inside.txt"), "ok").unwrap();
        assert_eq!(
            safe_path(&root, "inside.txt").unwrap(),
            root.canonicalize().unwrap().join("inside.txt")
        );
        assert_eq!(safe_path(&root, "").unwrap(), root.canonicalize().unwrap());
        assert_eq!(safe_path(&root, "/").unwrap(), root.canonicalize().unwrap());
        for bad in [
            "../x",
            "/etc/passwd",
            ".env",
            "folder/.secret",
            "folder/../inside.txt",
            "a\0b",
        ] {
            assert!(safe_path(&root, bad).is_none(), "{bad}");
        }
        let _ = fs::remove_dir_all(&root);
    }

    #[test]
    fn blocks_symlinks() {
        let root = std::env::temp_dir().join(format!("pr-link-{}", std::process::id()));
        let outside = std::env::temp_dir().join(format!("pr-outside-{}", std::process::id()));
        let _ = fs::remove_dir_all(&root);
        let _ = fs::remove_file(&outside);
        fs::create_dir_all(&root).unwrap();
        fs::write(&outside, "secret").unwrap();
        #[cfg(unix)]
        std::os::unix::fs::symlink(&outside, root.join("link.txt")).unwrap();
        assert!(safe_path(&root, "link.txt").is_none());
        let _ = fs::remove_dir_all(&root);
        let _ = fs::remove_file(&outside);
    }
}
