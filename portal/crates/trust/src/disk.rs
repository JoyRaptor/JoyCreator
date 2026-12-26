//! The folder with the list, written so that a power cut leaves the old or the new one.

use crate::list::FILE_MAX;
use std::fs::{self, File, OpenOptions, TryLockError};
use std::io::{self, Read, Write};
use std::path::PathBuf;

/// The list.
pub(crate) const LIST: &str = "pairings.joy";
/// The next list, while it is being written. It is never read.
pub(crate) const NEXT: &str = "pairings.new";
/// All files that show that there was a list here begin like this.
const OURS: &str = "pairings";
const LOCK: &str = "in-use.lock";

/// Where one Portal keeps its things. One folder and one name belong together: never mix them.
#[derive(Clone)]
pub struct Place {
    /// The folder for the list.
    pub folder: PathBuf,
    /// The beginning of the names in the store for secrets.
    pub name: String,
}

impl Place {
    /// The usual place for the signed-in user: a folder that does not travel to other computers. `None` when Windows does
    /// not say where that is.
    pub fn usual() -> Option<Place> {
        let local = std::env::var_os("LOCALAPPDATA").filter(|p| !p.is_empty())?;
        Some(Place {
            folder: PathBuf::from(local).join("Joy Portal"),
            name: "Joy Portal".to_owned(),
        })
    }
    pub(crate) fn key(&self) -> String {
        format!("{} device key", self.name)
    }
    pub(crate) fn number(&self) -> String {
        format!("{} list number", self.name)
    }
}

/// What is needed of a disk. Tests have one that fails and loses power on request.
pub(crate) trait Disk: Send {
    /// `None` when there is no such file. At most one byte more than a list may have.
    fn read(&self, name: &str) -> io::Result<Option<Vec<u8>>>;
    /// Write a whole file, down to the disk itself.
    fn write(&self, name: &str, bytes: &[u8]) -> io::Result<()>;
    /// Give a file another name in one step; what had that name is replaced.
    fn swap(&self, from: &str, to: &str) -> io::Result<()>;
    /// The names of our files.
    fn ours(&self) -> io::Result<Vec<String>>;
}

/// A real folder. While this lives, no other copy of the program gets one for the same folder.
pub(crate) struct Folder {
    path: PathBuf,
    _lock: File,
}

impl Folder {
    /// `None` when another copy of the program has it.
    pub(crate) fn open(place: &Place) -> io::Result<Option<Folder>> {
        fs::create_dir_all(&place.folder)?;
        let lock = OpenOptions::new()
            .create(true)
            .truncate(false)
            .write(true)
            .open(place.folder.join(LOCK))?;
        // The system lets go of it when the program ends, however it ends.
        match lock.try_lock() {
            Ok(()) => Ok(Some(Folder {
                path: place.folder.clone(),
                _lock: lock,
            })),
            Err(TryLockError::WouldBlock) => Ok(None),
            Err(TryLockError::Error(e)) => Err(e),
        }
    }
}

impl Disk for Folder {
    fn read(&self, name: &str) -> io::Result<Option<Vec<u8>>> {
        let file = match File::open(self.path.join(name)) {
            Ok(f) => f,
            Err(e) if e.kind() == io::ErrorKind::NotFound => return Ok(None),
            Err(e) => return Err(e),
        };
        let mut bytes = Vec::new();
        file.take(FILE_MAX as u64 + 1).read_to_end(&mut bytes)?;
        Ok(Some(bytes))
    }
    fn write(&self, name: &str, bytes: &[u8]) -> io::Result<()> {
        let mut f = File::create(self.path.join(name))?;
        f.write_all(bytes)?;
        f.sync_all()
    }
    fn swap(&self, from: &str, to: &str) -> io::Result<()> {
        let to = self.path.join(to);
        fs::rename(self.path.join(from), &to)?;
        // So that the new name is on the disk too, before the number in the store goes up.
        OpenOptions::new().write(true).open(to)?.sync_all()
    }
    fn ours(&self) -> io::Result<Vec<String>> {
        let mut names = Vec::new();
        for e in fs::read_dir(&self.path)? {
            let name = e?.file_name().to_string_lossy().into_owned();
            if name.starts_with(OURS) {
                names.push(name);
            }
        }
        Ok(names)
    }
}
