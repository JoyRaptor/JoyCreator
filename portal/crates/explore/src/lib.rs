//! What is behind the file explorer: this device's own folders.
//!
//! One engine for phone and PC. The pages ask through [`Explore::command`]
//! with the same names and shapes on both (`tasks/jobs/FILES-1_file_explorer.md`).
//! Nothing here draws, and nothing here talks to another device: looking
//! into other devices is the Portal engine's, which may call the pure
//! functions in [`list`] on the far side.
//!
//! So far: the kinds of files, lists newest first in pages, the first page,
//! and an index that remembers what is in all places so those answer at
//! once. All of it only reads his folders; the one file it writes is the
//! index, where the program is told to keep it.

pub mod disk;
pub mod index;
pub mod kinds;
pub mod list;
pub mod places;
pub mod shape;

use disk::Disk;
use index::Index;
use list::{Ask, Item, Page};
use places::{Fault, Place, Places};
use serde_json::{Value, json};
use shape::Shape;
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex, RwLock};

/// How the explorer tells the pages something they did not ask for: a name and what goes with it.
pub type Tell = Arc<dyn Fn(&str, Value) + Send + Sync>;

/// The most shapes remembered; beyond that they are forgotten and read again when asked for.
const SHAPES: usize = 20_000;

/// The most changes told one by one; beyond that the page is told to read again.
const TOLD: usize = 500;

/// The explorer of one device.
pub struct Explore {
    inner: Arc<Inner>,
}

struct Inner {
    disk: Arc<dyn Disk>,
    here: String,
    places: RwLock<Places>,
    index: RwLock<Option<Arc<Index>>>,
    /// The file the index is kept in between starts.
    store: RwLock<Option<PathBuf>>,
    tell: RwLock<Option<Tell>>,
    /// `None`: every answer is made from the disk as it is now. `Some(ms)`:
    /// answers come from the index at once, and one older than this is made
    /// anew behind the answer.
    behind: RwLock<Option<i64>>,
    walking: AtomicBool,
    /// Shapes and lengths already read, by path, size and time of change.
    shapes: Mutex<HashMap<(PathBuf, u64, i64), Option<Shape>>>,
}

fn now_ms() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map_or(0, |d| i64::try_from(d.as_millis()).unwrap_or(i64::MAX))
}

fn read<T: Clone>(lock: &RwLock<T>) -> T {
    lock.read().unwrap_or_else(|e| e.into_inner()).clone()
}

fn write<T>(lock: &RwLock<T>, value: T) {
    *lock.write().unwrap_or_else(|e| e.into_inner()) = value;
}

impl Explore {
    /// `here` is this device's id, as the pages know it. `places` are the
    /// folders the person lets the explorer show. Made like this, every
    /// answer is read from the disk as it is at that moment.
    pub fn new(disk: Arc<dyn Disk>, here: impl Into<String>, places: Vec<Place>) -> Self {
        let places = RwLock::new(Places::new(&*disk, places));
        Explore {
            inner: Arc::new(Inner {
                disk,
                here: here.into(),
                places,
                index: RwLock::new(None),
                store: RwLock::new(None),
                tell: RwLock::new(None),
                behind: RwLock::new(None),
                walking: AtomicBool::new(false),
                shapes: Mutex::default(),
            }),
        }
    }

    /// Keeps the index in this file between starts, and reads it now if it
    /// is there and was made for the same places. The file is the program's
    /// own; it must not lie in a folder of his.
    pub fn remember(self, file: impl Into<PathBuf>) -> Self {
        let file = file.into();
        let loaded = std::fs::File::open(&file)
            .ok()
            .and_then(|f| Index::load(&mut std::io::BufReader::new(f)));
        if let Some(index) = loaded.filter(|i| i.fits(&read(&self.inner.places))) {
            write(&self.inner.index, Some(Arc::new(index)));
        }
        write(&self.inner.store, Some(file));
        self
    }

    /// Where events go: `files_recent` when the index corrected itself.
    pub fn listen(self, tell: Tell) -> Self {
        write(&self.inner.tell, Some(tell));
        self
    }

    /// Answers from the index at once, however old, and makes one that is
    /// older than `fresh_ms` anew behind the answer. What changed is told by
    /// `files_recent`.
    pub fn behind(self, fresh_ms: i64) -> Self {
        write(&self.inner.behind, Some(fresh_ms.max(0)));
        self
    }

    /// Replaces the folders the explorer may show. What was remembered of the old ones is dropped.
    pub fn set_places(&self, places: Vec<Place>) {
        write(&self.inner.places, Places::new(&*self.inner.disk, places));
        write(&self.inner.index, None);
    }

    /// Walks all places now and tells what changed since the last walk.
    /// Returns how many files were added or changed, and how many are gone.
    pub fn refresh(&self) -> (usize, usize) {
        self.inner.refresh()
    }

    /// Whether a walk behind an answer is still going.
    pub fn walking(&self) -> bool {
        self.inner.walking.load(Ordering::SeqCst)
    }

    /// Answers a call of the pages. `None`: that call is not the explorer's.
    /// `Err` carries plain words for the page.
    pub fn command(&self, cmd: &str, args: &Value) -> Option<Result<Value, Fault>> {
        if !cmd.starts_with("files_") {
            return None;
        }
        Some(self.inner.answer(cmd, args, &self.inner))
    }
}

impl Inner {
    fn refresh(&self) -> (usize, usize) {
        let places = read(&self.places);
        let before = read(&self.index).filter(|i| i.fits(&places));
        let index = Arc::new(Index::build(
            &*self.disk,
            &places,
            before.as_deref(),
            now_ms(),
        ));
        // The places may have been changed meanwhile: then this walk is of no use.
        if !index.fits(&read(&self.places)) {
            return (0, 0);
        }
        write(&self.index, Some(index.clone()));
        self.keep(&index);
        let Some(before) = before else {
            return (index.len(), 0);
        };
        let (added, gone) = index.changes(&before);
        let counts = (added.len(), gone.len());
        if counts != (0, 0)
            && let Some(tell) = read(&self.tell)
        {
            let told = if added.len() + gone.len() > TOLD {
                json!({"again": true, "as_of": index.as_of})
            } else {
                let gone: Vec<String> = gone
                    .iter()
                    .map(|p| p.to_string_lossy().into_owned())
                    .collect();
                json!({"added": self.items(&added), "gone": gone, "as_of": index.as_of})
            };
            tell("files_recent", told);
        }
        counts
    }

    /// Writes the index beside its old file and puts it in its place, so a
    /// cut never leaves half a file under the real name.
    fn keep(&self, index: &Index) {
        let Some(file) = read(&self.store) else {
            return;
        };
        let mut half = file.clone().into_os_string();
        half.push(".new");
        let half = PathBuf::from(half);
        let written = std::fs::File::create(&half).and_then(|f| {
            let mut out = std::io::BufWriter::new(f);
            index.save(&mut out)?;
            std::io::Write::flush(&mut out)
        });
        // Not kept: the next start walks the disk, nothing else is lost.
        if written.is_err() || std::fs::rename(&half, &file).is_err() {
            let _ = std::fs::remove_file(&half);
        }
    }

    /// The index to answer from. Made now if there is none, or if every
    /// answer is to be fresh; otherwise as it is, and made anew behind the
    /// answer when it is old.
    fn index(&self, me: &Arc<Inner>) -> Arc<Index> {
        let places = read(&self.places);
        let have = read(&self.index).filter(|i| i.fits(&places));
        match (have, read(&self.behind)) {
            (Some(index), Some(fresh)) => {
                if now_ms() - index.as_of > fresh && !self.walking.swap(true, Ordering::SeqCst) {
                    let me = me.clone();
                    std::thread::spawn(move || {
                        me.refresh();
                        me.walking.store(false, Ordering::SeqCst);
                    });
                }
                index
            }
            _ => {
                self.refresh();
                read(&self.index).unwrap_or_default()
            }
        }
    }

    fn answer(&self, cmd: &str, args: &Value, me: &Arc<Inner>) -> Result<Value, Fault> {
        if args["device"]
            .as_str()
            .is_some_and(|device| device != "here" && device != self.here)
        {
            return Err("That device is not this one".into());
        }
        let places = read(&self.places);
        let disk = &*self.disk;
        match cmd {
            "files_home" => {
                let ask = ask(args)?;
                let index = self.index(me);
                let (shelves, page) = index.home(&places, &ask)?;
                let folders: Vec<Value> = shelves
                    .iter()
                    .map(|s| {
                        json!({
                            "id": s.place.id, "name": s.place.name, "path": s.place.path.to_string_lossy(),
                            "count": s.count, "newest": self.items(&s.newest),
                        })
                    })
                    .collect();
                Ok(json!({
                    "folders": folders, "recent": self.items(&page.items), "more": page.more, "after": page.mark,
                    "cut": page.cut, "as_of": index.as_of,
                }))
            }
            "files_list" => {
                let ask = ask(args)?;
                match args["path"].as_str() {
                    Some(path) if !path.is_empty() => {
                        Ok(self.page(&list::folder(disk, &places, path, &ask)?))
                    }
                    _ => {
                        let index = self.index(me);
                        let mut page = self.page(&index.newest(&ask)?);
                        page["as_of"] = index.as_of.into();
                        Ok(page)
                    }
                }
            }
            "files_kinds" => {
                let index = self.index(me);
                let mut out = serde_json::Map::new();
                for (kind, n) in index.kinds_count() {
                    out.insert(kind.into(), n.into());
                }
                Ok(json!({"kinds": out, "cut": index.cut, "as_of": index.as_of}))
            }
            _ => Err(format!("no {cmd}")),
        }
    }

    fn items(&self, items: &[Item]) -> Vec<Value> {
        items
            .iter()
            .map(|i| {
                let path = i.path.to_string_lossy();
                let mut item = json!({
                    "id": path, "name": i.name, "path": path, "dir": i.dir, "size": i.size, "at": i.at,
                    "kind": i.kind, "on": [self.here],
                });
                if i.away {
                    // Only in the cloud: its contents are not on this device.
                    item["away"] = true.into();
                }
                if let Some(shape) = self.shape(i) {
                    if shape.w > 0 && shape.h > 0 {
                        // Width by height as it is shown, to four places.
                        item["ratio"] = ((f64::from(shape.w) / f64::from(shape.h) * 10_000.0).round() / 10_000.0).into();
                    }
                    if let Some(ms) = shape.length_ms {
                        item["length_ms"] = ms.into();
                    }
                }
                item
            })
            .collect()
    }

    /// The shape of a picture and the length of a film or song, from the
    /// file's head. A file that lies only in the cloud is not opened for it.
    fn shape(&self, i: &Item) -> Option<Shape> {
        if i.dir || i.away || !matches!(i.kind, "picture" | "video" | "music") {
            return None;
        }
        let key = (i.path.clone(), i.size, i.at);
        if let Some(known) = self
            .shapes
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .get(&key)
        {
            return *known;
        }
        let disk = &*self.disk;
        let found = if i.kind == "picture" {
            let head = disk.read(&i.path, 0, shape::FIRST).ok()?;
            shape::picture(&head).or_else(|| {
                // A camera's JPEG can carry a long note before its size.
                let more = head.starts_with(&[0xff, 0xd8]) && head.len() == shape::FIRST;
                more.then(|| disk.read(&i.path, 0, shape::SECOND).ok())
                    .flatten()
                    .and_then(|head| shape::picture(&head))
            })
        } else {
            shape::film(
                &mut |from, most| disk.read(&i.path, from, most).ok(),
                i.size,
            )
        };
        let mut shapes = self.shapes.lock().unwrap_or_else(|e| e.into_inner());
        if shapes.len() >= SHAPES {
            shapes.clear();
        }
        shapes.insert(key, found);
        found
    }

    fn page(&self, page: &Page) -> Value {
        json!({
            "items": self.items(&page.items), "folders": self.items(&page.folders),
            "folders_total": page.folders_total, "folders_more": page.folders_more, "total": page.total,
            "more": page.more, "after": page.mark, "left_out": page.left_out, "cut": page.cut,
        })
    }
}

/// Reads what a list is asked: `after`, `count`, `kinds`, `text`, `folders_after`.
fn ask(args: &Value) -> Result<Ask, Fault> {
    let kinds = match &args["kinds"] {
        Value::Null => Vec::new(),
        Value::Array(all) => all
            .iter()
            .map(|k| k.as_str().map(String::from).ok_or("A kind is a word"))
            .collect::<Result<_, _>>()?,
        _ => return Err("Kinds come as a list".into()),
    };
    Ok(Ask {
        after: args["after"].as_str().map(String::from),
        count: usize::try_from(args["count"].as_u64().unwrap_or(0)).unwrap_or(0),
        kinds,
        text: args["text"].as_str().unwrap_or_default().into(),
        folders_after: args["folders_after"].as_str().map(String::from),
    })
}
