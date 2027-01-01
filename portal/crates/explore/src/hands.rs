//! What changes a disk, behind small traits, apart from what reads it.
//!
//! [`Hands`] is the little the engine needs to copy, move, rename and make a
//! folder. None of it can overwrite: a new file or folder is only made where
//! nothing is, and the engine renames only onto a name it has just taken
//! itself. Tests wrap it to make a disk full, locked or cut at any step.
//!
//! [`Shell`] is what only the system's own shell can do: the bin, and a
//! shortcut. The host brings it (Windows' Recycle Bin and `.lnk` on the PC,
//! the Trash on a Mac); without one, those two things are said to be
//! impossible rather than done another way.

use std::io;
use std::path::{Path, PathBuf};

/// A new file being written.
pub trait Sink: Send {
    /// Adds bytes at the end.
    fn write(&mut self, bytes: &[u8]) -> io::Result<()>;
    /// Hands everything to the disk and gives the file the time `at`
    /// (milliseconds since 1970), as the original had it.
    fn finish(self: Box<Self>, at: i64) -> io::Result<()>;
}

/// The few ways the engine changes a disk.
pub trait Hands: Send + Sync {
    /// Makes an empty file. Fails where anything of that name is.
    fn new_file(&self, path: &Path) -> io::Result<Box<dyn Sink>>;
    /// Makes a folder. Fails where anything of that name is.
    fn new_dir(&self, path: &Path) -> io::Result<()>;
    /// Gives a thing another name or folder on the same volume.
    fn rename(&self, from: &Path, to: &Path) -> io::Result<()>;
    /// Removes a file. Only ever asked for a file the engine made itself, or
    /// the original of a move whose copy has been checked.
    fn remove_file(&self, path: &Path) -> io::Result<()>;
    /// Removes a folder, which must be empty.
    fn remove_dir(&self, path: &Path) -> io::Result<()>;
    /// Carries over to the copy `to`, which is still being written, what a
    /// copy would otherwise lose and should not: on Windows the mark that a
    /// file came from the internet. Missing marks and disks that cannot hold
    /// them are no failure.
    fn marks(&self, from: &Path, to: &Path) {
        let _ = (from, to);
    }
    /// Whether two existing places lie on one volume, so that a move between
    /// them is a renaming and not a copy.
    fn one_volume(&self, a: &Path, b: &Path) -> bool {
        one_volume(a, b)
    }
}

/// What only the system's shell can do.
pub trait Shell: Send + Sync {
    /// Puts a file or folder into the system's bin, from where the person
    /// can bring it back, and says what [`Shell::unbin`] knows it by; `None`
    /// where only the person can bring it back.
    fn bin(&self, path: &Path) -> io::Result<Option<String>>;
    /// Takes that very thing out of the bin, back to `was`, where it lay. An
    /// error when it is no longer there or something is at `was` now: nothing
    /// is ever replaced.
    fn unbin(&self, token: &str, was: &Path) -> io::Result<()> {
        let _ = (token, was);
        Err(io::ErrorKind::Unsupported.into())
    }
    /// Whether this shell opens files at all; `open` is only offered where it does.
    fn opens(&self) -> bool {
        false
    }
    /// Opens a file with the program the system has for it, as a double
    /// click would. The engine never asks this for something that runs.
    fn open(&self, path: &Path) -> io::Result<()> {
        let _ = path;
        Err(io::ErrorKind::Unsupported.into())
    }
    /// Whether the system has a share sheet that can be opened from here; `share` is only offered where it does.
    fn shares(&self) -> bool {
        false
    }
    /// Opens the system's share sheet with these files. Who gets them, if anybody, is chosen there. `false`: he is not
    /// looking at the app, and a sheet out of nowhere is not opened.
    fn share(&self, paths: &[PathBuf]) -> io::Result<bool> {
        let _ = paths;
        Err(io::ErrorKind::Unsupported.into())
    }
    /// The system's own answer to whether opening this would run it as a
    /// program or script. The engine's list of endings is asked as well;
    /// either saying yes is enough to refuse.
    fn runs(&self, path: &Path) -> bool {
        let _ = path;
        false
    }
    /// What lies in the bin and can come back from here, the last one first.
    /// `None`: the system has a bin of its own, which he opens himself.
    fn deleted(&self) -> Option<Vec<crate::bin::Deleted>> {
        None
    }
    /// That bin itself, where it is the engine's own: only then can it be emptied from here.
    fn own_bin(&self) -> Option<&crate::bin::OwnBin> {
        None
    }
    /// Whether there are shortcuts here, and other programs' windows to drag to.
    fn windows(&self) -> bool {
        true
    }
    /// These paths are not what they were: a phone's gallery wants to know.
    fn changed(&self, paths: &[PathBuf]) {
        let _ = paths;
    }
    /// Makes a shortcut to `target` in the folder `dir` and says where it is.
    /// Never over something that is there.
    fn shortcut(&self, target: &Path, dir: &Path) -> io::Result<PathBuf>;
}

#[cfg(windows)]
fn one_volume(a: &Path, b: &Path) -> bool {
    // The drive or the share a real path begins with.
    let top = |p: &Path| {
        p.components()
            .next()
            .map(|c| c.as_os_str().to_string_lossy().to_lowercase())
    };
    let (a, b) = (top(a), top(b));
    a.is_some() && a == b
}

#[cfg(unix)]
fn one_volume(a: &Path, b: &Path) -> bool {
    use std::os::unix::fs::MetadataExt;
    match (std::fs::metadata(a), std::fs::metadata(b)) {
        (Ok(a), Ok(b)) => a.dev() == b.dev(),
        _ => false,
    }
}

#[cfg(not(any(windows, unix)))]
fn one_volume(_: &Path, _: &Path) -> bool {
    false
}

/// The real disk.
#[derive(Clone, Copy, Debug, Default)]
pub struct RealHands;

struct RealSink(std::fs::File);

impl Sink for RealSink {
    fn write(&mut self, bytes: &[u8]) -> io::Result<()> {
        io::Write::write_all(&mut self.0, bytes)
    }

    fn finish(self: Box<Self>, at: i64) -> io::Result<()> {
        if let Ok(ms) = u64::try_from(at) {
            let when = std::time::UNIX_EPOCH + std::time::Duration::from_millis(ms);
            // Older phones do not allow it on their shared storage. A copy with today's date is still a whole copy.
            let _ = self.0.set_modified(when);
        }
        self.0.sync_all()
    }
}

impl Hands for RealHands {
    fn new_file(&self, path: &Path) -> io::Result<Box<dyn Sink>> {
        Ok(Box::new(RealSink(std::fs::File::create_new(path)?)))
    }

    fn new_dir(&self, path: &Path) -> io::Result<()> {
        std::fs::create_dir(path)
    }

    fn rename(&self, from: &Path, to: &Path) -> io::Result<()> {
        std::fs::rename(from, to)
    }

    fn remove_file(&self, path: &Path) -> io::Result<()> {
        std::fs::remove_file(path)
    }

    fn remove_dir(&self, path: &Path) -> io::Result<()> {
        std::fs::remove_dir(path)
    }

    #[cfg(windows)]
    fn marks(&self, from: &Path, to: &Path) {
        // Windows keeps it in a second stream of the file, which has this name.
        let stream = |path: &Path| {
            let mut name = path.as_os_str().to_os_string();
            name.push(":Zone.Identifier");
            PathBuf::from(name)
        };
        if let Ok(mark) = std::fs::read(stream(from))
            && mark.len() <= 4096
        {
            let _ = std::fs::write(stream(to), mark);
        }
    }
}
