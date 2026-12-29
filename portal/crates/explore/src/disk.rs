//! The disk, behind a small trait, so that tests can make it huge, odd,
//! locked or full without touching a real one.
//!
//! This part only reads. Nothing here opens a file for writing, and nothing
//! changes a time stamp.

use std::collections::BTreeMap;
use std::io;
use std::path::{Path, PathBuf};
use std::sync::Mutex;

/// One thing in a folder, as the disk tells it.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Seen {
    /// Its name, without the folder.
    pub name: String,
    /// A folder.
    pub dir: bool,
    /// Bytes; 0 for a folder.
    pub size: u64,
    /// When it was last changed: milliseconds since 1970.
    pub at: i64,
    /// Marked hidden or as the system's own.
    pub hidden: bool,
    /// A link, junction or other thing that leads elsewhere.
    pub link: bool,
    /// Its contents are not on this disk (a file that lies only in the cloud):
    /// opening it would fetch it, so nothing here ever does.
    pub away: bool,
}

/// What the explorer may ask of a disk.
pub trait Disk: Send + Sync {
    /// Where `path` really is, with links, junctions and short names worked out.
    fn real(&self, path: &Path) -> io::Result<PathBuf>;
    /// Hands each thing in `dir` to `each`, in no order, until it answers
    /// `false`. Things that cannot be read, or whose names are not text, are
    /// counted in the answer and left out.
    fn each(&self, dir: &Path, each: &mut dyn FnMut(Seen) -> bool) -> io::Result<u32>;
    /// The first bytes of a file, at most `most`.
    fn head(&self, path: &Path, most: usize) -> io::Result<Vec<u8>> {
        self.read(path, 0, most)
    }
    /// One thing by its path, as its folder tells it, without following a link.
    fn seen(&self, path: &Path) -> io::Result<Seen> {
        let gone = || io::Error::new(io::ErrorKind::NotFound, "not there");
        let (dir, name) = path.parent().zip(path.file_name()).ok_or_else(gone)?;
        let name = name.to_string_lossy();
        let mut found = None;
        self.each(dir, &mut |seen| {
            if seen.name == name {
                found = Some(seen);
            }
            found.is_none()
        })?;
        found.ok_or_else(gone)
    }
    /// Bytes of a file from `from` on, at most `most`; fewer where the file ends.
    fn read(&self, path: &Path, from: u64, most: usize) -> io::Result<Vec<u8>>;
}

/// The real disk.
#[derive(Clone, Copy, Debug, Default)]
pub struct RealDisk;

fn millis(meta: &std::fs::Metadata) -> i64 {
    let Ok(t) = meta.modified() else { return 0 };
    match t.duration_since(std::time::UNIX_EPOCH) {
        Ok(d) => i64::try_from(d.as_millis()).unwrap_or(i64::MAX),
        Err(e) => -i64::try_from(e.duration().as_millis()).unwrap_or(i64::MAX),
    }
}

#[cfg(windows)]
fn marks(meta: &std::fs::Metadata) -> (bool, bool, bool) {
    use std::os::windows::fs::MetadataExt;
    let a = meta.file_attributes();
    // Hidden or system. A link or junction, which is not every reparse point:
    // a file that lies only in the cloud is one too, and is no link.
    // Offline, or fetched when opened or when read.
    (
        a & 0x2 != 0 || a & 0x4 != 0,
        meta.file_type().is_symlink(),
        a & (0x1000 | 0x4_0000 | 0x40_0000) != 0,
    )
}

#[cfg(not(windows))]
fn marks(meta: &std::fs::Metadata) -> (bool, bool, bool) {
    (false, meta.file_type().is_symlink(), false)
}

/// Drops the `\\?\` that Windows puts in front of real paths.
fn plain(path: PathBuf) -> PathBuf {
    let s = path.to_string_lossy();
    if let Some(rest) = s.strip_prefix(r"\\?\UNC\") {
        PathBuf::from(format!(r"\\{rest}"))
    } else if let Some(rest) = s.strip_prefix(r"\\?\") {
        PathBuf::from(rest)
    } else {
        path
    }
}

impl Disk for RealDisk {
    fn real(&self, path: &Path) -> io::Result<PathBuf> {
        std::fs::canonicalize(path).map(plain)
    }

    fn each(&self, dir: &Path, each: &mut dyn FnMut(Seen) -> bool) -> io::Result<u32> {
        let mut left_out = 0;
        for item in std::fs::read_dir(dir)? {
            // What the folder itself tells, without following a link.
            let seen = item.ok().and_then(|item| {
                let meta = item.metadata().ok()?;
                let name = item.file_name().into_string().ok()?;
                let (hidden, link, away) = marks(&meta);
                let dir = meta.is_dir();
                Some(Seen {
                    name,
                    dir,
                    size: if dir { 0 } else { meta.len() },
                    at: millis(&meta),
                    hidden,
                    link,
                    away,
                })
            });
            match seen {
                Some(seen) => {
                    if !each(seen) {
                        break;
                    }
                }
                None => left_out += 1,
            }
        }
        Ok(left_out)
    }

    fn seen(&self, path: &Path) -> io::Result<Seen> {
        let meta = std::fs::symlink_metadata(path)?;
        let name = path
            .file_name()
            .and_then(|n| n.to_str())
            .ok_or_else(|| io::Error::new(io::ErrorKind::NotFound, "not there"))?;
        let (hidden, link, away) = marks(&meta);
        let dir = meta.is_dir();
        Ok(Seen {
            name: name.into(),
            dir,
            size: if dir { 0 } else { meta.len() },
            at: millis(&meta),
            hidden,
            link,
            away,
        })
    }

    fn read(&self, path: &Path, from: u64, most: usize) -> io::Result<Vec<u8>> {
        use std::io::{Read, Seek, SeekFrom};
        let mut file = std::fs::File::open(path)?;
        if from > 0 {
            file.seek(SeekFrom::Start(from))?;
        }
        let mut out = Vec::new();
        file.take(most as u64).read_to_end(&mut out)?;
        Ok(out)
    }
}

/// A made-up disk for tests: folders and what is in them, held in memory.
/// Paths are taken as written; there are no links unless a thing says it is one.
#[derive(Default)]
pub struct PretendDisk {
    folders: Mutex<BTreeMap<PathBuf, BTreeMap<String, Seen>>>,
    heads: Mutex<BTreeMap<PathBuf, Vec<u8>>>,
    opened: Mutex<Vec<PathBuf>>,
}

impl PretendDisk {
    /// An empty disk.
    pub fn new() -> Self {
        Self::default()
    }

    /// Makes `dir` and every folder above it.
    pub fn folder(&self, dir: impl AsRef<Path>) {
        let mut all = self.folders.lock().unwrap_or_else(|e| e.into_inner());
        let mut at = dir.as_ref().to_path_buf();
        loop {
            all.entry(at.clone()).or_default();
            let (Some(up), Some(name)) = (at.parent().map(Path::to_path_buf), at.file_name())
            else {
                break;
            };
            let name = name.to_string_lossy().into_owned();
            let above = all.entry(up.clone()).or_default();
            if above.contains_key(&name) {
                // Then everything above it is there as well.
                break;
            }
            above.insert(
                name.clone(),
                Seen {
                    name,
                    dir: true,
                    size: 0,
                    at: 0,
                    hidden: false,
                    link: false,
                    away: false,
                },
            );
            at = up;
        }
    }

    /// Puts a file of `size` bytes, changed at `at`, into `dir`.
    pub fn file(&self, dir: impl AsRef<Path>, name: &str, size: u64, at: i64) {
        self.put(
            dir,
            Seen {
                name: name.into(),
                dir: false,
                size,
                at,
                hidden: false,
                link: false,
                away: false,
            },
        );
    }

    /// Puts anything into `dir`: a hidden file, a link, a folder with a time.
    pub fn put(&self, dir: impl AsRef<Path>, seen: Seen) {
        self.folder(&dir);
        if seen.dir {
            self.folder(dir.as_ref().join(&seen.name));
        }
        let mut all = self.folders.lock().unwrap_or_else(|e| e.into_inner());
        all.entry(dir.as_ref().to_path_buf())
            .or_default()
            .insert(seen.name.clone(), seen);
    }

    /// Takes a thing out of `dir`.
    pub fn remove(&self, dir: impl AsRef<Path>, name: &str) {
        let mut all = self.folders.lock().unwrap_or_else(|e| e.into_inner());
        if let Some(list) = all.get_mut(dir.as_ref()) {
            list.remove(name);
        }
    }

    /// Every file that was opened to look into it, in order.
    pub fn opened(&self) -> Vec<PathBuf> {
        self.opened
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
    }

    /// Gives a file its contents, or as much of their beginning as a test needs.
    pub fn begins(&self, path: impl AsRef<Path>, bytes: &[u8]) {
        self.heads
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .insert(path.as_ref().to_path_buf(), bytes.to_vec());
    }
}

impl Disk for PretendDisk {
    fn real(&self, path: &Path) -> io::Result<PathBuf> {
        let all = self.folders.lock().unwrap_or_else(|e| e.into_inner());
        let there = all.contains_key(path)
            || path
                .parent()
                .zip(path.file_name())
                .is_some_and(|(up, name)| {
                    all.get(up)
                        .is_some_and(|l| l.contains_key(&*name.to_string_lossy()))
                });
        if there {
            Ok(path.to_path_buf())
        } else {
            Err(io::ErrorKind::NotFound.into())
        }
    }

    fn each(&self, dir: &Path, each: &mut dyn FnMut(Seen) -> bool) -> io::Result<u32> {
        let list = {
            let all = self.folders.lock().unwrap_or_else(|e| e.into_inner());
            all.get(dir).cloned().ok_or(io::ErrorKind::NotFound)?
        };
        for seen in list.into_values() {
            if !each(seen) {
                break;
            }
        }
        Ok(0)
    }

    fn read(&self, path: &Path, from: u64, most: usize) -> io::Result<Vec<u8>> {
        self.opened
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .push(path.to_path_buf());
        let heads = self.heads.lock().unwrap_or_else(|e| e.into_inner());
        let bytes = heads.get(path).map(Vec::as_slice).unwrap_or_default();
        let from = usize::try_from(from).unwrap_or(usize::MAX).min(bytes.len());
        Ok(bytes[from..from.saturating_add(most).min(bytes.len())].to_vec())
    }
}
