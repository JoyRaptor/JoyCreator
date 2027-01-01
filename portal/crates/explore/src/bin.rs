//! A bin of our own, for systems that have none (Android).
//!
//! What is put in it stays on its own volume, in one hidden folder at the
//! top, each thing in a folder of its own with a note beside it: where it
//! lay, when it went, how big it is. Going in and coming out is a renaming,
//! so neither needs room and neither can end half done. Nothing in here
//! removes anything for good.

use crate::disk::{Disk, RealDisk};
use crate::put::{fresh_id, is_id, weigh};
use serde_json::{Value, json};
use std::fs;
use std::io;
use std::path::{Path, PathBuf};

/// The folder of the bin at the top of a volume. It begins with a dot, so no list shows it and no call reaches into it.
pub const FOLDER: &str = ".joyportal-deleted";

/// One thing in the bin.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Deleted {
    /// What [`crate::hands::Shell::unbin`] knows it by.
    pub id: String,
    /// Where it lay.
    pub was: PathBuf,
    /// A folder.
    pub dir: bool,
    /// Bytes, with everything in it.
    pub size: u64,
    /// When it went in: milliseconds since 1970.
    pub at: i64,
}

/// The volumes that are there now, by their top folders.
pub type Volumes = Box<dyn Fn() -> Vec<PathBuf> + Send + Sync>;

/// The bin of each volume.
pub struct OwnBin(Volumes);

impl OwnBin {
    /// `volumes` is asked each time: a card can come and go.
    pub fn new(volumes: Volumes) -> Self {
        OwnBin(volumes)
    }

    /// Puts it in, and says what it is known by there.
    pub fn bin(&self, path: &Path) -> io::Result<String> {
        let top = (self.0)()
            .into_iter()
            // The same storage can be written in more than one way.
            .filter_map(|top| RealDisk.real(&top).ok())
            .filter(|top| path.starts_with(top) && path != top)
            .max_by_key(|top| top.as_os_str().len())
            .ok_or(io::ErrorKind::Unsupported)?;
        let name = path.file_name().ok_or(io::ErrorKind::InvalidInput)?;
        let seen = RealDisk.seen(path)?;
        let bin = top.join(FOLDER);
        match fs::create_dir(&bin) {
            Err(e) if e.kind() != io::ErrorKind::AlreadyExists => return Err(e),
            _ => {}
        }
        // Without it the phone's gallery would show what was deleted.
        let _ = fs::File::create_new(bin.join(".nomedia"));
        let id = fresh_id();
        let size = if seen.dir {
            weigh(&RealDisk, path).1
        } else {
            seen.size
        };
        let note = bin.join(format!("{id}.json"));
        let of = bin.join(&id);
        // The note first: a thing without one could not find its way back.
        let went = write_new(
            &note,
            &json!({"was": path.to_string_lossy(), "dir": seen.dir, "size": size, "at": now()}),
        )
        .and_then(|()| fs::create_dir(&of))
        .and_then(|()| fs::rename(path, of.join(name)));
        if let Err(e) = went {
            // Only the empty folder and the note of a thing that stayed where it was.
            let _ = fs::remove_dir(&of);
            let _ = fs::remove_file(&note);
            return Err(e);
        }
        Ok(id)
    }

    /// Takes it out again, to `to`, where nothing may be.
    pub fn unbin(&self, id: &str, to: &Path) -> io::Result<()> {
        if !is_id(id) {
            return Err(io::ErrorKind::NotFound.into());
        }
        let bin = (self.0)()
            .into_iter()
            .map(|top| top.join(FOLDER))
            .find(|bin| bin.join(id).is_dir())
            .ok_or(io::ErrorKind::NotFound)?;
        let of = bin.join(id);
        let thing = fs::read_dir(&of)?
            .next()
            .ok_or(io::ErrorKind::NotFound)??
            .path();
        if fs::symlink_metadata(&thing)?.is_dir() {
            if fs::symlink_metadata(to).is_ok() {
                return Err(io::ErrorKind::AlreadyExists.into());
            }
            fs::rename(&thing, to)?;
        } else {
            // The name is taken with an empty file first, which only works where nothing is: here a renaming
            // would put itself over what came there meanwhile.
            fs::File::create_new(to)?;
            if let Err(e) = fs::rename(&thing, to) {
                let _ = fs::remove_file(to);
                return Err(e);
            }
        }
        let _ = fs::remove_dir(&of);
        let _ = fs::remove_file(bin.join(format!("{id}.json")));
        Ok(())
    }

    /// What is in the bins, the last one first.
    pub fn list(&self) -> Vec<Deleted> {
        let mut all = Vec::new();
        for bin in (self.0)().into_iter().map(|top| top.join(FOLDER)) {
            for item in fs::read_dir(&bin).into_iter().flatten().flatten() {
                let path = item.path();
                let Some(id) = path
                    .file_name()
                    .and_then(|n| n.to_str())
                    .filter(|n| is_id(n))
                else {
                    continue;
                };
                // A folder that is empty is of a thing that never went in.
                if fs::read_dir(&path).map_or(true, |mut d| d.next().is_none()) {
                    continue;
                }
                let note: Value = fs::read(bin.join(format!("{id}.json")))
                    .ok()
                    .and_then(|bytes| serde_json::from_slice(&bytes).ok())
                    .unwrap_or_default();
                let Some(was) = note["was"].as_str() else {
                    continue;
                };
                all.push(Deleted {
                    id: id.into(),
                    was: was.into(),
                    dir: note["dir"].as_bool().unwrap_or(false),
                    size: note["size"].as_u64().unwrap_or(0),
                    at: note["at"].as_i64().unwrap_or(0),
                });
            }
        }
        all.sort_by(|a, b| b.at.cmp(&a.at).then_with(|| a.id.cmp(&b.id)));
        all
    }
}

fn now() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map_or(0, |d| i64::try_from(d.as_millis()).unwrap_or(i64::MAX))
}

fn write_new(path: &Path, note: &Value) -> io::Result<()> {
    let mut file = fs::File::create_new(path)?;
    io::Write::write_all(&mut file, note.to_string().as_bytes())?;
    file.sync_data()
}
