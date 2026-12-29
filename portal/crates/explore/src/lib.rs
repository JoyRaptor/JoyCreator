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
//! index, where the program is told to keep it, and the previews, in a
//! folder of the program's own under a limit.

pub mod disk;
pub mod index;
pub mod kinds;
pub mod list;
pub mod places;
pub mod preview;
pub mod shape;

use disk::{Disk, RealDisk};
use index::Index;
use list::{Ask, Item, Page};
use places::{Fault, Place, Places};
use preview::{Cache, Maker, Want};
use serde_json::{Value, json};
use shape::Shape;
use std::collections::HashMap;
use std::path::{Path, PathBuf};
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
    previews: RwLock<Option<Arc<Previews>>>,
}

/// The store of previews, who makes them, and what waits to be made.
struct Previews {
    cache: Cache,
    maker: Arc<dyn Maker>,
    line: Mutex<Line>,
}

#[derive(Default)]
struct Line {
    /// Asked for and not begun; the one asked last is made first.
    waiting: Vec<Job>,
    /// Being made now, by key.
    making: Vec<String>,
    workers: usize,
    /// What could not be made, by key, and why: not tried again while the file stays as it is.
    failed: HashMap<String, String>,
}

struct Job {
    key: String,
    path: String,
    want: Want,
}

/// How many previews are made at a time.
const AT_A_TIME: usize = 2;
/// The most failures remembered.
const FAILED: usize = 5_000;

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
                previews: RwLock::new(None),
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

    /// Turns previews on: made by `maker`, kept in `dir` and never more than
    /// `cap` bytes of them. The folder is the program's own; one that lies in
    /// a folder of his is not used, and there are no previews then.
    pub fn previews(self, dir: impl Into<PathBuf>, cap: u64, maker: Arc<dyn Maker>) -> Self {
        let dir = dir.into();
        if !self.inner.in_places(&dir)
            && let Ok(cache) = Cache::open(dir, cap)
        {
            write(
                &self.inner.previews,
                Some(Arc::new(Previews {
                    cache,
                    maker,
                    line: Mutex::default(),
                })),
            );
        }
        self
    }

    /// Replaces the folders the explorer may show. What was remembered of the old ones is dropped.
    pub fn set_places(&self, places: Vec<Place>) {
        write(&self.inner.places, Places::new(&*self.inner.disk, places));
        write(&self.inner.index, None);
        // A folder he took away leaves nothing behind: not in the saved index, not among the previews.
        if let Some(file) = read(&self.inner.store) {
            let _ = std::fs::remove_file(&file);
        }
        if let Some(previews) = read(&self.inner.previews) {
            let mut line = previews.line.lock().unwrap_or_else(|e| e.into_inner());
            line.waiting.clear();
            line.failed.clear();
            previews.cache.clear();
        }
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

    /// Whether a preview is being made or waits to be.
    pub fn making(&self) -> bool {
        read(&self.inner.previews).is_some_and(|p| {
            let line = p.line.lock().unwrap_or_else(|e| e.into_inner());
            line.workers > 0 || !line.waiting.is_empty()
        })
    }

    /// Answers a call of the pages. `None`: that call is not the explorer's.
    /// `Err` carries plain words for the page.
    pub fn command(&self, cmd: &str, args: &Value) -> Option<Result<Value, Fault>> {
        if !cmd.starts_with("files_") {
            return None;
        }
        Some(
            self.inner
                .answer(cmd, args, &self.inner)
                .and_then(|answer| dim(answer, args)),
        )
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

    /// Whether `path` lies in a folder of his, also when it is not there yet.
    fn in_places(&self, path: &Path) -> bool {
        let mut at = path.to_path_buf();
        let mut rest = Vec::new();
        let real = loop {
            if let Ok(real) = RealDisk.real(&at) {
                break real;
            }
            let (Some(up), Some(name)) = (
                at.parent().map(Path::to_path_buf),
                at.file_name().map(std::ffi::OsStr::to_os_string),
            ) else {
                break at;
            };
            rest.push(name);
            at = up;
        };
        let full = rest.iter().rev().fold(real, |p, name| p.join(name));
        read(&self.places)
            .all()
            .iter()
            .any(|place| full.starts_with(&place.path) || path.starts_with(&place.path))
    }

    /// Writes the index beside its old file and puts it in its place, so a
    /// cut never leaves half a file under the real name.
    fn keep(&self, index: &Index) {
        let Some(file) = read(&self.store) else {
            return;
        };
        // Never in a folder of his, whatever the host said.
        if self.in_places(&file) {
            return;
        }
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
            "files_preview" => {
                let side = args["side"]
                    .as_u64()
                    .and_then(preview::side_of)
                    .ok_or("A side is between 16 and 2048")?;
                let moving = args["moving"].as_bool().unwrap_or(false);
                let (real, _) = places.resolve(disk, args["path"].as_str().unwrap_or_default())?;
                let seen = disk.seen(&real).map_err(|_| "That is no longer there")?;
                let previews = read(&self.previews).filter(|p| !self.in_places(p.cache.dir()));
                let Some(previews) = previews else {
                    return Ok(json!({"form": "none"}));
                };
                if seen.dir {
                    return Ok(json!({"form": "none"}));
                }
                if seen.away {
                    // Only in the cloud: making a preview would fetch it.
                    return Ok(json!({"form": "none", "away": true}));
                }
                let kind = if kinds::needs_look(&seen.name) {
                    list::looked(disk, &real, &seen.name)
                } else {
                    kinds::of(&seen.name, None)
                };
                let key = preview::key(&real, seen.size, seen.at, side, moving);
                if let Some(kept) = previews.cache.get(&key) {
                    return Ok(kept);
                }
                let item = Item {
                    name: seen.name,
                    path: real.clone(),
                    dir: false,
                    size: seen.size,
                    at: seen.at,
                    kind,
                    away: false,
                };
                let length_ms = self.shape(&item).and_then(|s| s.length_ms);
                let mut line = previews.line.lock().unwrap_or_else(|e| e.into_inner());
                if let Some(why) = line.failed.get(&key) {
                    return Ok(json!({"form": "none", "why": why}));
                }
                if !line.making.contains(&key) && !line.waiting.iter().any(|j| j.key == key) {
                    let path = real.to_string_lossy().into_owned();
                    line.waiting.push(Job {
                        key,
                        path,
                        want: Want {
                            file: real,
                            kind,
                            side,
                            moving,
                            length_ms,
                        },
                    });
                }
                if line.workers < AT_A_TIME {
                    line.workers += 1;
                    let (me, previews) = (me.clone(), previews.clone());
                    std::thread::spawn(move || me.make_previews(&previews));
                }
                Ok(json!({"form": "none", "wait": true}))
            }
            "files_picked" => {
                // What he chose, checked once more before a room gets it, in the order he chose it.
                let Some(paths) = args["paths"].as_array() else {
                    return Err("What was chosen comes as a list".into());
                };
                if paths.len() > list::PAGE {
                    return Err("That is too many at once".into());
                }
                let (mut picked, mut gone, mut had) = (Vec::new(), Vec::new(), Vec::new());
                for path in paths {
                    let path = path.as_str().unwrap_or_default();
                    let found = places
                        .resolve(disk, path)
                        .ok()
                        .and_then(|(real, _)| Some((disk.seen(&real).ok()?, real)));
                    match found {
                        Some((_, real)) if had.contains(&real) => {}
                        Some((seen, real)) if !seen.dir && !seen.link => {
                            let kind = if kinds::needs_look(&seen.name) && !seen.away {
                                list::looked(disk, &real, &seen.name)
                            } else {
                                kinds::of(&seen.name, None)
                            };
                            had.push(real.clone());
                            picked.push(Item {
                                name: seen.name,
                                path: real,
                                dir: false,
                                size: seen.size,
                                at: seen.at,
                                kind,
                                away: seen.away,
                            });
                        }
                        _ => gone.push(path.to_string()),
                    }
                }
                Ok(json!({"picked": self.items(&picked), "gone": gone}))
            }
            "files_preview_drop" => {
                let Some(previews) = read(&self.previews) else {
                    return Ok(json!({"dropped": 0}));
                };
                let asked = args["path"].as_str().unwrap_or_default();
                let real = places
                    .resolve(disk, asked)
                    .map(|(real, _)| real.to_string_lossy().into_owned())
                    .unwrap_or_default();
                let mut line = previews.line.lock().unwrap_or_else(|e| e.into_inner());
                let before = line.waiting.len();
                line.waiting.retain(|j| j.path != asked && j.path != real);
                Ok(json!({"dropped": before - line.waiting.len()}))
            }
            _ => Err(format!("no {cmd}")),
        }
    }

    /// Makes what waits, the one asked last first, until nothing waits.
    fn make_previews(&self, previews: &Previews) {
        loop {
            let job = {
                let mut line = previews.line.lock().unwrap_or_else(|e| e.into_inner());
                let Some(job) = line.waiting.pop() else {
                    line.workers -= 1;
                    return;
                };
                line.making.push(job.key.clone());
                job
            };
            // A maker that breaks must not take the line with it.
            let made = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
                previews.maker.make(&job.want)
            }))
            .unwrap_or_else(|_| Err("That preview could not be made".into()))
            .and_then(|made| {
                // The folder may have been taken away while this was made: then it is not kept.
                // Held to the end of the keeping, so that taking a folder away cannot fall in between.
                let places = self.places.read().unwrap_or_else(|e| e.into_inner());
                places
                    .resolve(&*self.disk, &job.path)
                    .map_err(|_| Fault::from("That is no longer shown"))?;
                previews
                    .cache
                    .put(&job.key, &made)
                    .map_err(|_| Fault::from("That preview could not be kept"))
            });
            let mut told = match made {
                Ok(kept) => kept,
                Err(why) => json!({"form": "none", "why": why}),
            };
            {
                let mut line = previews.line.lock().unwrap_or_else(|e| e.into_inner());
                line.making.retain(|k| k != &job.key);
                // A folder taken away may come back: that is not a failure of the file.
                if let Some(why) = told["why"]
                    .as_str()
                    .filter(|why| *why != "That is no longer shown")
                {
                    if line.failed.len() >= FAILED {
                        line.failed.clear();
                    }
                    line.failed.insert(job.key.clone(), why.into());
                }
            }
            told["path"] = job.path.into();
            told["side"] = job.want.side.into();
            told["moving"] = job.want.moving.into();
            if let Some(tell) = read(&self.tell) {
                tell("files_preview_ready", told);
            }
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

/// Marks what the asking room cannot open: `opens` are the kinds it can,
/// `opener` its name. Such files stay in the list with `can: false` and
/// `why`, for the page to show dimmed; folders are never marked.
fn dim(mut answer: Value, args: &Value) -> Result<Value, Fault> {
    let opens = match &args["opens"] {
        Value::Null => return Ok(answer),
        Value::Array(all) => all
            .iter()
            .map(|k| {
                k.as_str()
                    .filter(|k| kinds::known(k))
                    .ok_or("Not a kind of file")
            })
            .collect::<Result<Vec<_>, _>>()?,
        _ => return Err("Kinds come as a list".into()),
    };
    let why = match args["opener"]
        .as_str()
        .filter(|name| !name.is_empty() && name.len() <= 40)
    {
        Some(name) => format!("{name} cannot open this"),
        None => "This cannot be opened here".to_string(),
    };
    let mark = |items: &mut Value| {
        for item in items.as_array_mut().into_iter().flatten() {
            if item["dir"] != true
                && !item["kind"]
                    .as_str()
                    .is_some_and(|kind| opens.contains(&kind))
            {
                item["can"] = false.into();
                item["why"] = why.clone().into();
            }
        }
    };
    for list in ["items", "recent", "picked"] {
        if answer.get(list).is_some() {
            mark(&mut answer[list]);
        }
    }
    if answer.get("folders").is_some() {
        for folder in answer["folders"].as_array_mut().into_iter().flatten() {
            if folder.get("newest").is_some() {
                mark(&mut folder["newest"]);
            }
        }
    }
    Ok(answer)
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
