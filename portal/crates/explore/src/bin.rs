//! A bin of our own, for systems that have none (Android).
//!
//! What is put in it stays on its own volume, in one hidden folder at the
//! top, each thing in a folder of its own with a note beside it: where it
//! lay, when it went, how big it is. Going in and coming out is a renaming,
//! so neither needs room and neither can end half done.
//!
//! What is in it goes for good after [`KEPT`] days, sooner and the oldest
//! first when its volume runs short of room, or when he says so himself.

use crate::disk::{Disk, RealDisk};
use crate::put::{fresh_id, is_id, weigh};
use serde_json::{Value, json};
use std::fs;
use std::io;
use std::path::{Path, PathBuf};

/// The folder of the bin at the top of a volume. It begins with a dot, so no list shows it and no call reaches into it.
pub const FOLDER: &str = ".joyportal-deleted";

/// How many days a thing stays in the bin.
pub const KEPT: i64 = 30;
const DAY: i64 = 24 * 60 * 60 * 1000;
/// Less free room than this is short, or less than a twentieth of a small volume. Twice as much is enough again.
const SHORT: u64 = 2 << 30;
/// What is being removed for good has this at its end: it is in no list, and cannot come back.
const GOING: &str = ".going";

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

/// How many bytes a volume has free, and how many in all.
pub type Room = Box<dyn Fn(&Path) -> Option<(u64, u64)> + Send + Sync>;

/// What went for good: how many things, and their bytes.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct Went {
    /// Things.
    pub count: u64,
    /// Bytes.
    pub bytes: u64,
}

impl Went {
    fn add(&mut self, one: &Deleted) {
        self.count += 1;
        self.bytes += one.size;
    }
}

/// The bin of each volume.
pub struct OwnBin(Volumes, Option<Room>);

impl OwnBin {
    /// `volumes` is asked each time: a card can come and go.
    pub fn new(volumes: Volumes) -> Self {
        OwnBin(volumes, None)
    }

    /// With this it makes room by itself when a volume runs short.
    pub fn with_room(mut self, room: Room) -> Self {
        self.1 = Some(room);
        self
    }

    /// Takes one thing out of the bin for good, in one step: from here on it is in no list and cannot come back.
    /// Its bytes are only free after [`OwnBin::clean`].
    pub fn erase(&self, id: &str) -> io::Result<()> {
        if !is_id(id) {
            return Err(io::ErrorKind::NotFound.into());
        }
        let bin = self
            .bins()
            .find(|bin| bin.join(id).is_dir())
            .ok_or(io::ErrorKind::NotFound)?;
        fs::rename(bin.join(id), bin.join(format!("{id}{GOING}")))?;
        let _ = fs::remove_file(bin.join(format!("{id}.json")));
        Ok(())
    }

    /// Removes from the disk what was erased, also what an ending of the program left of it.
    pub fn clean(&self) {
        for item in self
            .bins()
            .filter_map(|b| fs::read_dir(b).ok())
            .flatten()
            .flatten()
        {
            let name = item.file_name();
            let going = name
                .to_str()
                .and_then(|n| n.strip_suffix(GOING))
                .is_some_and(is_id);
            if going && item.file_type().is_ok_and(|t| t.is_dir()) {
                // It goes into no link: a link itself is removed, and not what it leads to.
                let _ = fs::remove_dir_all(item.path());
            }
        }
    }

    /// What goes by itself: what is older than [`KEPT`] days, and then, where room is short, the oldest first until
    /// there is enough, but nothing of the last day. Says what went for the one reason and for the other.
    pub fn sweep(&self, now: i64) -> (Went, Went) {
        self.clean();
        let (mut old, mut short) = (Went::default(), Went::default());
        for bin in self.bins().collect::<Vec<_>>() {
            let mut all = listed(&bin);
            all.retain(|one| {
                // A thing whose day is not known stays.
                let over = one.at > 0 && now - one.at > KEPT * DAY;
                let went = over && self.erase(&one.id).is_ok();
                if went {
                    old.add(one);
                }
                !went
            });
            self.clean();
            let room = || self.1.as_ref().and_then(|room| room(&bin));
            let few = |total: u64| SHORT.min(total / 20);
            if !room().is_some_and(|(free, total)| free < few(total)) {
                continue;
            }
            all.sort_by_key(|one| one.at);
            for one in all.iter().filter(|one| one.at > 0 && now - one.at > DAY) {
                if room().is_none_or(|(free, total)| free >= few(total) * 2) {
                    break;
                }
                if self.erase(&one.id).is_ok() {
                    short.add(one);
                    self.clean();
                }
            }
        }
        (old, short)
    }

    fn bins(&self) -> impl Iterator<Item = PathBuf> {
        (self.0)().into_iter().map(|top| top.join(FOLDER))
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
        let mut all: Vec<Deleted> = self.bins().flat_map(|bin| listed(&bin)).collect();
        all.sort_by(|a, b| b.at.cmp(&a.at).then_with(|| a.id.cmp(&b.id)));
        all
    }
}

/// What is in one bin.
fn listed(bin: &Path) -> Vec<Deleted> {
    let mut all = Vec::new();
    for item in fs::read_dir(bin).into_iter().flatten().flatten() {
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
    all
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
