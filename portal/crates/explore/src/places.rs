//! The folders the explorer may show, and the check that a path stays inside them.
//!
//! A path is checked twice, as `win-host`'s browsing does: as written, before
//! the disk is touched, and again after links, junctions and short names have
//! been worked out. Whoever reads a folder asks again afterwards, so a folder
//! swapped for a link while it was read is noticed.

use crate::disk::Disk;
use std::path::{Component, Path, PathBuf};

/// Why something was not done, in plain words for the page.
pub type Fault = String;

/// Names that are never shown and never touched, whatever their capitals.
const OURS: [&str; 2] = [".joy-portal", ".joycreator"];
/// Windows' own files that only clutter a folder.
const CLUTTER: [&str; 3] = ["desktop.ini", "thumbs.db", ".ds_store"];

/// Whether this is the name of one of the program's own folders, which are
/// never shown, copied, moved or removed, wherever they lie.
pub fn ours(name: &str) -> bool {
    OURS.contains(&name.to_lowercase().as_str())
}

/// Whether a thing of this name is left out of every list.
pub fn unseen(name: &str) -> bool {
    let small = name.to_lowercase();
    name.starts_with('.') || OURS.contains(&small.as_str()) || CLUTTER.contains(&small.as_str())
}

/// One folder the person lets the explorer show.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Place {
    /// A short id that stays the same while the place is remembered.
    pub id: String,
    /// The name shown for it.
    pub name: String,
    /// Where it really is.
    pub path: PathBuf,
}

/// The allowed folders.
#[derive(Clone, Debug, Default)]
pub struct Places {
    all: Vec<Place>,
}

/// A full path as written, with nothing in it that climbs or stands still.
fn written(path: &Path) -> Option<PathBuf> {
    if !path.is_absolute() {
        return None;
    }
    let mut out = PathBuf::new();
    for part in path.components() {
        match part {
            Component::Prefix(_) | Component::RootDir | Component::Normal(_) => out.push(part),
            Component::CurDir => {}
            Component::ParentDir => return None,
        }
    }
    Some(out)
}

impl Places {
    /// Each place must be an existing folder given as a full path. A place
    /// that is not there (a card that was taken out) is left out, not an error.
    pub fn new(disk: &dyn Disk, places: Vec<Place>) -> Self {
        let all = places
            .into_iter()
            .filter_map(|p| {
                let real = disk.real(&written(&p.path)?).ok()?;
                Some(Place { path: real, ..p })
            })
            .collect();
        Places { all }
    }

    /// The places, in the order they were given.
    pub fn all(&self) -> &[Place] {
        &self.all
    }

    /// The real location of `path`, if it lies inside a place and names
    /// nothing of our own hidden folders. The place it lies in comes with it.
    pub fn resolve(&self, disk: &dyn Disk, path: &str) -> Result<(PathBuf, &Place), Fault> {
        let no = || "That is not in a folder the explorer may show".to_string();
        let asked = written(Path::new(path)).ok_or_else(no)?;
        // Only inside a place is it said that something is gone: of what is
        // outside, not even whether it is there may show.
        let real = disk.real(&asked).map_err(|e| match e.kind() {
            std::io::ErrorKind::NotFound if self.all.iter().any(|p| asked.starts_with(&p.path)) => {
                "That is no longer there".to_string()
            }
            _ => no(),
        })?;
        let place = self
            .all
            .iter()
            .filter(|p| real.starts_with(&p.path))
            .max_by_key(|p| p.path.as_os_str().len())
            .ok_or_else(no)?;
        let inside = real.strip_prefix(&place.path).map_err(|_| no())?;
        if inside
            .components()
            .any(|c| unseen(&c.as_os_str().to_string_lossy()))
        {
            return Err(no());
        }
        Ok((real, place))
    }
}
