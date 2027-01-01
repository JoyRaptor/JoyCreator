//! This phone's own files: what Java must do for them, and what the engine's file pages get to hear of it.

use std::{
    io,
    path::{Path, PathBuf},
    sync::Arc,
};

use joyportal_engine::{Around, Deleted, FileShell, OwnBin};

/// What only Android can do. Called on the engine's threads.
pub trait Files: Send + Sync {
    /// The phone's storage and its memory cards, by name and top folder. Empty while the owner has not allowed it.
    fn volumes(&self) -> Vec<(String, PathBuf)>;
    /// A small JPEG of a picture, a film or the cover of a sound.
    fn picture(&self, path: &Path, side: u16) -> Option<Vec<u8>>;
    /// Opens it in the app he has for it. `false`: there is none.
    fn open(&self, path: &Path) -> bool;
    /// Opens Android's share sheet with them. `None`: it could not; `false`: he is not looking at the app.
    fn share(&self, paths: &[PathBuf]) -> Option<bool>;
    /// These came, went or changed.
    fn changed(&self, paths: &[PathBuf]);
}

/// Folders at the top of the storage that Android makes again by itself, and that other apps look for by their place.
const FIXED: [&str; 14] = [
    "Alarms", "Android", "Audiobooks", "DCIM", "DCIM/Camera", "Documents", "Download", "Movies", "Music", "Notifications",
    "Pictures", "Podcasts", "Recordings", "Ringtones",
];

/// Other apps' own folders stay shut: Android shows them to nobody, and what is in them is not his to sort.
/// `Android/media` is open: messengers keep the pictures he got there.
pub fn around(volumes: &[(String, PathBuf)]) -> Around {
    let each = |names: &'static [&str]| volumes.iter().flat_map(|(_, top)| names.iter().map(|n| top.join(n))).collect();
    Around { drives: Vec::new(), shut: each(&["Android/data", "Android/obb"]), fixed: each(&FIXED) }
}

/// The phone's side of changing files. Android has no bin for files, so the engine's own is used.
pub struct Shell {
    files: Arc<dyn Files>,
    bin: OwnBin,
}

impl Shell {
    /// With a bin on each of the volumes.
    pub fn new(files: Arc<dyn Files>) -> Shell {
        let of = files.clone();
        let volumes = Box::new(move || of.volumes().into_iter().map(|(_, top)| top).collect());
        Shell { files, bin: OwnBin::new(volumes).with_room(Box::new(joyportal_engine::disk_room)) }
    }
}

impl FileShell for Shell {
    fn bin(&self, path: &Path) -> io::Result<Option<String>> {
        self.bin.bin(path).map(Some)
    }
    fn unbin(&self, token: &str, was: &Path) -> io::Result<()> {
        self.bin.unbin(token, was)
    }
    fn deleted(&self) -> Option<Vec<Deleted>> {
        Some(self.bin.list())
    }
    fn own_bin(&self) -> Option<&OwnBin> {
        Some(&self.bin)
    }
    fn opens(&self) -> bool {
        true
    }
    fn open(&self, path: &Path) -> io::Result<()> {
        // Not found: no app for it, which is what the page then says.
        self.files.open(path).then_some(()).ok_or_else(|| io::ErrorKind::NotFound.into())
    }
    fn shares(&self) -> bool {
        true
    }
    fn share(&self, paths: &[PathBuf]) -> io::Result<bool> {
        self.files.share(paths).ok_or_else(|| io::ErrorKind::Other.into())
    }
    fn windows(&self) -> bool {
        false
    }
    fn changed(&self, paths: &[PathBuf]) {
        self.files.changed(paths);
    }
    fn shortcut(&self, _: &Path, _: &Path) -> io::Result<PathBuf> {
        Err(io::ErrorKind::Unsupported.into())
    }
}
