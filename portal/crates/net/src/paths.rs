//! What a path from another device may look like, and placing files without overwriting.

use std::{
    fs, io,
    path::{Path, PathBuf},
};

/// Folder inside the receive folder where unfinished files wait.
pub(crate) const STAGING: &str = ".portal-part";
const MAX_DEPTH: usize = 64;
const MAX_PATH: usize = 4096;
const MAX_NAME: usize = 255;

/// One path component that is safe to create on Windows and Android.
pub(crate) fn check_name(name: &str) -> Result<(), &'static str> {
    if name.is_empty() || name == "." || name == ".." {
        return Err("empty or dot name");
    }
    if name.len() > MAX_NAME {
        return Err("name too long");
    }
    if name
        .chars()
        .any(|c| c.is_control() || "<>:\"/\\|?*".contains(c))
    {
        return Err("forbidden character");
    }
    if name.ends_with('.') || name.ends_with(' ') {
        return Err("trailing dot or space");
    }
    let stem = name
        .split('.')
        .next()
        .unwrap_or("")
        .trim_end()
        .to_ascii_uppercase();
    let numbered = |p: &str| {
        stem.strip_prefix(p).is_some_and(|n| {
            let mut c = n.chars();
            matches!(
                (c.next(), c.next()),
                (Some('0'..='9' | '¹' | '²' | '³'), None)
            )
        })
    };
    if matches!(
        stem.as_str(),
        "CON" | "PRN" | "AUX" | "NUL" | "CONIN$" | "CONOUT$" | "CLOCK$"
    ) || numbered("COM")
        || numbered("LPT")
    {
        return Err("reserved Windows name");
    }
    Ok(())
}

/// A relative `/`-separated path: no root, no drive, no `..`, no streams.
pub(crate) fn check_relative(path: &str) -> Result<(), &'static str> {
    if path.len() > MAX_PATH {
        return Err("path too long");
    }
    let mut depth = 0;
    for (i, part) in path.split('/').enumerate() {
        check_name(part)?;
        if i == 0 && part.eq_ignore_ascii_case(STAGING) {
            return Err("reserved folder name");
        }
        depth += 1;
    }
    if depth > MAX_DEPTH {
        return Err("path too deep");
    }
    Ok(())
}

/// `name`, `name (2)`, `name (3)` ... keeping the extension of a file.
pub(crate) fn numbered(name: &str, n: u32, is_dir: bool) -> String {
    if n <= 1 {
        return name.to_string();
    }
    let (stem, ext) = match name.rfind('.') {
        Some(i) if i > 0 && !is_dir => name.split_at(i),
        _ => (name, ""),
    };
    let tail = format!(" ({n}){ext}");
    let mut end = stem.len().min(MAX_NAME.saturating_sub(tail.len()));
    while !stem.is_char_boundary(end) {
        end -= 1;
    }
    format!("{}{tail}", &stem[..end])
}

/// Symbolic links and junctions, which can lead outside the folder. Cloud
/// placeholders are reparse points too, but not links, and are sent as usual.
fn is_link(meta: &fs::Metadata) -> bool {
    meta.file_type().is_symlink()
}

/// Is this a symbolic link or junction?
pub(crate) fn is_link_path(p: &Path) -> bool {
    fs::symlink_metadata(p).is_ok_and(|m| is_link(&m))
}

/// Creates the folders of `parts` under `root`, refusing to pass through links.
pub(crate) fn make_dirs(root: &Path, parts: &[&str]) -> io::Result<PathBuf> {
    let mut at = root.to_path_buf();
    for part in parts {
        at.push(part);
        match fs::create_dir(&at) {
            Ok(()) => {}
            Err(e) if e.kind() == io::ErrorKind::AlreadyExists => {
                let meta = fs::symlink_metadata(&at)?;
                if is_link(&meta) || !meta.is_dir() {
                    return Err(io::Error::other("a link or file is in the way of a folder"));
                }
            }
            Err(e) => return Err(e),
        }
    }
    Ok(at)
}

/// Takes a free name in `dir` by creating it, so nothing existing is ever replaced.
pub(crate) fn claim(dir: &Path, name: &str, is_dir: bool) -> io::Result<String> {
    for n in 1..10_000 {
        let candidate = numbered(name, n, is_dir);
        let path = dir.join(&candidate);
        let made = if is_dir {
            fs::create_dir(&path)
        } else {
            fs::File::create_new(&path).map(drop)
        };
        match made {
            Ok(()) => return Ok(candidate),
            // Windows answers "denied" when a folder holds the name of a file.
            Err(e) if e.kind() == io::ErrorKind::AlreadyExists || path.exists() => {}
            Err(e) => return Err(e),
        }
    }
    Err(io::Error::other("no free name"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn hostile_paths_are_rejected() {
        for bad in [
            "",
            "/etc/x",
            "\\\\host\\share",
            "C:/x",
            "c:x",
            "a/../b",
            "..",
            "a//b",
            "a/",
            "./a",
            "a\\..\\b",
            "CON",
            "con.txt",
            "a/NUL",
            "COM1",
            "LPT9.log",
            "COM¹",
            "aux .txt",
            "trail.",
            "trail ",
            "file.txt:stream",
            "a*b",
            "a?b",
            "a|b",
            "a\u{0}b",
            "a\nb",
            ".portal-part/x",
        ] {
            assert!(check_relative(bad).is_err(), "{bad:?} got through");
        }
        for good in [
            "a",
            "a/b c/d (2).txt",
            ".hidden",
            "COM10",
            "console",
            "é 日本 🎨.png",
        ] {
            assert!(check_relative(good).is_ok(), "{good:?} was refused");
        }
    }

    #[test]
    fn numbering() {
        assert_eq!(numbered("a.tar.gz", 2, false), "a.tar (2).gz");
        assert_eq!(numbered(".env", 3, false), ".env (3)");
        assert_eq!(numbered("v1.0", 2, true), "v1.0 (2)");
        assert!(numbered(&"é".repeat(127), 2, false).len() <= MAX_NAME);
    }
}
