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

/// What lies around the chosen folders: whole drives, and what in them is not for the explorer.
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct Around {
    /// Whole drives. They can be looked through and worked in, but are not
    /// gone through for the newest files: only the chosen folders are.
    pub drives: Vec<Place>,
    /// The system's folders and other programs' own: never shown and never
    /// touched, unless he chose one of them, or a folder in one, himself.
    pub shut: Vec<PathBuf>,
    /// Shown and worked in, but never themselves moved, renamed or binned:
    /// his home folder, Documents, the phone's folder for the camera.
    pub fixed: Vec<PathBuf>,
}

/// The allowed folders.
#[derive(Clone, Debug, Default)]
pub struct Places {
    all: Vec<Place>,
    around: Around,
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

fn real_places(disk: &dyn Disk, places: Vec<Place>) -> Vec<Place> {
    places
        .into_iter()
        .filter_map(|p| {
            let real = disk.real(&written(&p.path)?).ok()?;
            Some(Place { path: real, ..p })
        })
        .collect()
}

impl Places {
    /// Each place must be an existing folder given as a full path. A place
    /// that is not there (a card that was taken out) is left out, not an error.
    pub fn new(disk: &dyn Disk, places: Vec<Place>) -> Self {
        Places {
            all: real_places(disk, places),
            around: Around::default(),
        }
    }

    /// The same places with other things around them. What is not there is left out.
    pub fn with(self, disk: &dyn Disk, around: Around) -> Self {
        let real = |paths: Vec<PathBuf>| {
            paths
                .into_iter()
                .filter_map(|p| disk.real(&written(&p)?).ok())
                .collect()
        };
        Places {
            all: self.all,
            around: Around {
                drives: real_places(disk, around.drives),
                shut: real(around.shut),
                fixed: real(around.fixed),
            },
        }
    }

    /// Other places, with the same things around them.
    pub fn instead(&self, disk: &dyn Disk, places: Vec<Place>) -> Self {
        Places {
            all: real_places(disk, places),
            around: self.around.clone(),
        }
    }

    /// The whole drives, in the order they were given.
    pub fn drives(&self) -> &[Place] {
        &self.around.drives
    }

    /// The place a real path lies in: the closest one around it. `None`
    /// outside of all of them, and in a shut folder of that place.
    pub fn holding(&self, real: &Path) -> Option<&Place> {
        self.all
            .iter()
            .chain(&self.around.drives)
            .filter(|p| real.starts_with(&p.path))
            .max_by_key(|p| p.path.as_os_str().len())
            .filter(|p| {
                !self
                    .around
                    .shut
                    .iter()
                    .any(|s| real.starts_with(s) && *s != p.path && s.starts_with(&p.path))
            })
    }

    /// Whether this folder is shut where it is met in a list. A place he
    /// chose himself is not.
    pub fn shut(&self, dir: &Path) -> bool {
        self.around.shut.iter().any(|s| s == dir) && !self.all.iter().any(|p| p.path == dir)
    }

    /// Whether a folder has one in it that is not for the explorer.
    pub fn has_shut(&self, real: &Path) -> bool {
        self.around.shut.iter().any(|s| s.starts_with(real))
    }

    /// Whether a thing must stay where it is and keep its name: a place, a
    /// drive, a folder the system needs, or one that has any of them in it.
    pub fn stays(&self, real: &Path) -> bool {
        self.all
            .iter()
            .chain(&self.around.drives)
            .map(|p| &p.path)
            .chain(&self.around.shut)
            .chain(&self.around.fixed)
            .any(|kept| kept.starts_with(real))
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
            std::io::ErrorKind::NotFound if self.holding(&asked).is_some() => {
                "That is no longer there".to_string()
            }
            _ => no(),
        })?;
        let place = self.holding(&real).ok_or_else(no)?;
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
