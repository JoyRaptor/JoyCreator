//! Read-only browsing of allowed folders.
//!
//! A path is checked twice: as written (with `..` worked out), before the disk
//! is touched, and again after links and junctions have been followed. Hard
//! links cannot be told apart from ordinary files.

use crate::{image, Error, Result};
use std::cmp::Reverse;
use std::collections::BinaryHeap;
use std::fs::{self, Metadata};
use std::os::windows::fs::MetadataExt;
use std::path::{Component, Path, PathBuf, Prefix};
use std::time::UNIX_EPOCH;
use windows::core::HSTRING;
use windows::Win32::Foundation::SIZE;
use windows::Win32::Graphics::Gdi::DeleteObject;
use windows::Win32::UI::Shell::{
    IShellItemImageFactory, SHCreateItemFromParsingName, SIIGBF_BIGGERSIZEOK, SIIGBF_THUMBNAILONLY,
};

const HIDDEN: u32 = 0x2;
const SYSTEM: u32 = 0x4;
const REPARSE: u32 = 0x400;
/// Most entries `just_now` will look at.
const WALK_LIMIT: usize = 200_000;

/// One file or folder.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Entry {
    pub name: String,
    pub path: PathBuf,
    pub dir: bool,
    /// Bytes; 0 for folders.
    pub size: u64,
    /// Milliseconds since 1970, UTC.
    pub modified: i64,
}

/// Picture format for [`Browser::preview`].
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Format {
    Jpeg,
    Png,
}

/// Drops the `\\?\` that `canonicalize` puts in front of drive paths.
fn plain(path: &Path) -> PathBuf {
    let s = path.to_string_lossy();
    if let Some(rest) = s.strip_prefix(r"\\?\UNC\") {
        PathBuf::from(format!(r"\\{rest}"))
    } else if let Some(rest) = s.strip_prefix(r"\\?\") {
        PathBuf::from(rest)
    } else {
        path.to_path_buf()
    }
}

/// Works out `.` and `..` without touching the disk. `None` for anything that
/// is not a full path on a drive or share.
fn normalise(path: &Path) -> Option<PathBuf> {
    let path = plain(path);
    match path.components().next() {
        Some(Component::Prefix(p)) if matches!(p.kind(), Prefix::Disk(_) | Prefix::UNC(..)) => {}
        _ => return None,
    }
    if !path.has_root() {
        return None;
    }
    let mut out = PathBuf::new();
    for part in path.components() {
        match part {
            Component::CurDir => {}
            // `pop` stops at the drive root.
            Component::ParentDir => {
                out.pop();
            }
            // A colon here would name a hidden stream inside a file.
            Component::Normal(n) if n.to_string_lossy().contains(':') => return None,
            other => out.push(other.as_os_str()),
        }
    }
    Some(out)
}

/// Whole-component, case-blind "is `path` inside `root` (or is it `root`)".
fn within(path: &Path, root: &Path) -> bool {
    let key = |c: Component| c.as_os_str().to_string_lossy().to_lowercase();
    let mut parts = path.components().map(key);
    root.components().map(key).all(|r| parts.next() == Some(r))
}

fn millis(meta: &Metadata) -> i64 {
    meta.modified()
        .ok()
        .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
        .map_or(0, |d| d.as_millis() as i64)
}

fn entry(path: PathBuf, meta: &Metadata) -> Entry {
    Entry {
        name: path
            .file_name()
            .map(|n| n.to_string_lossy().into_owned())
            .unwrap_or_default(),
        dir: meta.is_dir(),
        size: if meta.is_dir() { 0 } else { meta.len() },
        modified: millis(meta),
        path,
    }
}

struct Root {
    given: PathBuf,
    real: PathBuf,
}

/// The allowed folders.
pub struct Browser {
    roots: Vec<Root>,
}

impl Browser {
    /// Each root must be an existing folder given as a full path.
    pub fn new<P: AsRef<Path>>(roots: &[P]) -> Result<Self> {
        let roots = roots
            .iter()
            .map(|r| {
                let given = normalise(r.as_ref()).ok_or(Error::Refused)?;
                let real = plain(&fs::canonicalize(&given)?);
                if !real.is_dir() {
                    return Err(Error::Invalid("a root must be a folder".into()));
                }
                Ok(Root { given, real })
            })
            .collect::<Result<_>>()?;
        Ok(Browser { roots })
    }

    /// The allowed folders, as they really are on disk.
    pub fn roots(&self) -> impl Iterator<Item = &Path> {
        self.roots.iter().map(|r| r.real.as_path())
    }

    /// The real location of `path`, if it lies inside an allowed folder.
    pub fn resolve(&self, path: impl AsRef<Path>) -> Result<PathBuf> {
        let asked = normalise(path.as_ref()).ok_or(Error::Refused)?;
        if !self
            .roots
            .iter()
            .any(|r| within(&asked, &r.given) || within(&asked, &r.real))
        {
            return Err(Error::Refused);
        }
        let real = plain(&fs::canonicalize(&asked)?);
        if !self.roots.iter().any(|r| within(&real, &r.real)) {
            return Err(Error::Refused);
        }
        Ok(real)
    }

    /// What is in a folder: folders first, then by name. Hidden and system
    /// items, and links that lead outside, are left out.
    pub fn list(&self, path: impl AsRef<Path>) -> Result<Vec<Entry>> {
        let folder = self.resolve(path)?;
        let mut out = Vec::new();
        for item in fs::read_dir(&folder)? {
            let Ok(item) = item else { continue };
            let Ok(mut meta) = item.metadata() else {
                continue;
            };
            let attributes = meta.file_attributes();
            if attributes & (HIDDEN | SYSTEM) != 0 {
                continue;
            }
            let path = folder.join(item.file_name());
            // Cloud files are reparse points too, but not links.
            if attributes & REPARSE != 0 && fs::read_link(&path).is_ok() {
                if self.resolve(&path).is_err() {
                    continue;
                }
                let Ok(target) = fs::metadata(&path) else {
                    continue;
                };
                meta = target;
            }
            out.push(entry(path, &meta));
        }
        out.sort_by_cached_key(|e| (!e.dir, e.name.to_lowercase()));
        Ok(out)
    }

    /// The `n` most recently changed files anywhere under the roots, newest
    /// first. Links are not followed.
    pub fn just_now(&self, n: usize) -> Vec<Entry> {
        let mut newest = BinaryHeap::new();
        let mut folders: Vec<PathBuf> = self.roots.iter().map(|r| r.real.clone()).collect();
        let mut seen = std::collections::HashSet::new();
        let mut looked = 0;
        // Breadth first, so the limit cuts off the deepest places.
        let mut next = 0;
        while next < folders.len() && looked < WALK_LIMIT && n > 0 {
            let folder = folders[next].clone();
            next += 1;
            // Roots may overlap; walk each folder once.
            if !seen.insert(folder.clone()) {
                continue;
            }
            let Ok(items) = fs::read_dir(&folder) else {
                continue;
            };
            for item in items.flatten() {
                looked += 1;
                let Ok(meta) = item.metadata() else { continue };
                if meta.file_attributes() & (HIDDEN | SYSTEM) != 0 || meta.file_type().is_symlink()
                {
                    continue;
                }
                let path = item.path();
                if meta.is_dir() {
                    // Junctions count as directories; do not walk them.
                    if meta.file_attributes() & REPARSE == 0 || fs::read_link(&path).is_err() {
                        folders.push(path);
                    }
                    continue;
                }
                newest.push(Reverse((millis(&meta), path, meta.len())));
                if newest.len() > n {
                    newest.pop();
                }
            }
        }
        newest
            .into_sorted_vec()
            .into_iter()
            .map(|Reverse((modified, path, size))| Entry {
                name: path
                    .file_name()
                    .map(|s| s.to_string_lossy().into_owned())
                    .unwrap_or_default(),
                path,
                dir: false,
                size,
                modified,
            })
            .collect()
    }

    /// A small picture of a file, no larger than about `size` pixels a side.
    /// `None` when Windows has no thumbnail for that kind of file.
    pub fn preview(
        &self,
        path: impl AsRef<Path>,
        size: u32,
        format: Format,
    ) -> Result<Option<Vec<u8>>> {
        let real = self.resolve(path)?;
        let side = size.clamp(16, 1024) as i32;
        crate::com_init();
        unsafe {
            let factory: IShellItemImageFactory =
                SHCreateItemFromParsingName(&HSTRING::from(real.as_path()), None)?;
            let flags = SIIGBF_THUMBNAILONLY | SIIGBF_BIGGERSIZEOK;
            let Ok(bitmap) = factory.GetImage(SIZE { cx: side, cy: side }, flags) else {
                return Ok(None);
            };
            let encoded = image::hbitmap_encode(bitmap, format == Format::Jpeg);
            let _ = DeleteObject(bitmap.into());
            encoded.map(Some)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A temporary tree: `shared/` (allowed) beside `secret/`.
    struct Tree(PathBuf);

    impl Tree {
        fn new(tag: &str) -> Self {
            let top = std::env::temp_dir().join(format!("win-host-{tag}-{}", std::process::id()));
            let _ = fs::remove_dir_all(&top);
            fs::create_dir_all(top.join("shared/sub")).unwrap();
            fs::create_dir_all(top.join("secret")).unwrap();
            fs::write(top.join("shared/a.txt"), "aa").unwrap();
            fs::write(top.join("shared/sub/b.txt"), "b").unwrap();
            fs::write(top.join("secret/no.txt"), "no").unwrap();
            Tree(top)
        }

        fn junction(&self) {
            let ok = std::process::Command::new("cmd")
                .args(["/C", "mklink", "/J"])
                .arg(self.0.join("shared").join("out"))
                .arg(self.0.join("secret"))
                .output()
                .unwrap()
                .status
                .success();
            assert!(ok, "could not make a junction");
        }
    }

    impl Drop for Tree {
        fn drop(&mut self) {
            // Remove the junction itself first, never through it.
            let _ = fs::remove_dir(self.0.join("shared").join("out"));
            let _ = fs::remove_dir_all(&self.0);
        }
    }

    #[test]
    fn path_rules() {
        assert_eq!(
            normalise(Path::new(r"C:\a\b\..\.\c")),
            Some(PathBuf::from(r"C:\a\c"))
        );
        assert_eq!(
            normalise(Path::new(r"C:\..\..")),
            Some(PathBuf::from(r"C:\"))
        );
        for bad in [
            "a",
            r"C:a",
            r"\a",
            r"\\.\PhysicalDrive0",
            r"C:\a\f.txt:hidden",
        ] {
            assert_eq!(normalise(Path::new(bad)), None, "{bad}");
        }
        assert!(within(Path::new(r"C:\Share\x"), Path::new(r"c:\share")));
        assert!(!within(Path::new(r"C:\shared"), Path::new(r"C:\share")));
    }

    #[test]
    fn stays_inside_the_roots() {
        let t = Tree::new("roots");
        t.junction();
        let shared = t.0.join("shared");
        let b = Browser::new(&[&shared]).unwrap();
        let names: Vec<_> = b
            .list(&shared)
            .unwrap()
            .into_iter()
            .map(|e| e.name)
            .collect();
        assert_eq!(names, ["sub", "a.txt"]);
        for bad in [
            t.0.join("secret"),
            shared.join(r"..\secret\no.txt"),
            shared.join(r"out\no.txt"),
        ] {
            assert!(matches!(b.resolve(&bad), Err(Error::Refused)), "{bad:?}");
        }
        assert!(matches!(
            b.list(r"\\nowhere.invalid\share"),
            Err(Error::Refused)
        ));
    }

    #[test]
    fn newest_files() {
        let t = Tree::new("new");
        t.junction();
        let old = fs::File::options()
            .write(true)
            .open(t.0.join("shared/a.txt"))
            .unwrap();
        old.set_modified(UNIX_EPOCH + std::time::Duration::from_secs(1000))
            .unwrap();
        let shared = t.0.join("shared");
        let b = Browser::new(&[shared.clone(), shared.join("sub")]).unwrap();
        let names: Vec<_> = b.just_now(5).into_iter().map(|e| e.name).collect();
        assert_eq!(names, ["b.txt", "a.txt"]);
        assert_eq!(b.just_now(1).len(), 1);
    }

    #[test]
    fn preview_of_a_picture() {
        let t = Tree::new("thumb");
        let dib = image::bgra_to_dib(64, 64, &[200; 64 * 64 * 4]);
        fs::write(t.0.join("shared/p.bmp"), image::dib_to_bmp(&dib).unwrap()).unwrap();
        let b = Browser::new(&[t.0.join("shared")]).unwrap();
        let jpeg = b
            .preview(t.0.join("shared/p.bmp"), 32, Format::Jpeg)
            .unwrap()
            .unwrap();
        assert_eq!(&jpeg[..2], [0xFF, 0xD8]);
        assert!(b
            .preview(t.0.join("secret/no.txt"), 32, Format::Png)
            .is_err());
    }
}
