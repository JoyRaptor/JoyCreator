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

pub mod bin;
pub mod disk;
pub mod far;
pub mod hands;
pub mod index;
pub mod kinds;
pub mod list;
pub mod places;
pub mod preview;
pub mod put;
pub mod shape;
mod share;
mod watch;

use disk::{Disk, RealDisk};
use hands::{Hands, Shell};
use index::Index;
use list::{Ask, Item, Page};
use places::{Around, Fault, Place, Places};
use preview::{Cache, Maker, Want};
use put::{How, Report, Run, Work};
use serde_json::{Value, json};
use shape::Shape;
use std::collections::{HashMap, HashSet};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex, RwLock};

/// The path a page names: as text, or with the device it is on.
fn path_of(v: &Value) -> String {
    v.as_str()
        .or_else(|| v["path"].as_str())
        .unwrap_or_default()
        .to_string()
}

/// How the explorer tells the pages something they did not ask for: a name and what goes with it.
pub type Tell = Arc<dyn Fn(&str, Value) + Send + Sync>;

/// Notes what went out of the bin by itself, until he was told.
const EMPTIED: &str = "emptied.json";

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
    /// Something was changed from here since the last walk began: the index is old, whatever its age.
    touched: AtomicBool,
    /// Shapes and lengths already read, by path, size and time of change.
    shapes: Mutex<HashMap<(PathBuf, u64, i64), Option<Shape>>>,
    previews: RwLock<Option<Arc<Previews>>>,
    /// What changing a disk needs; none until the host turns it on.
    work: RwLock<Option<Arc<Work>>>,
    /// The jobs under way, each with the flag that stops it.
    running: Mutex<HashMap<String, Arc<AtomicBool>>>,
    /// Things from outside his folders that he dropped in: each list is good for one use, until a time.
    tickets: Mutex<HashMap<String, (Vec<PathBuf>, i64)>>,
    /// The folders a page shows now, looked at again and again.
    watch: Mutex<watch::Watch>,
    /// Folders of the program's own, each lent to one job that fetches things to share.
    lent: Mutex<HashSet<PathBuf>>,
}

/// Why a folder of the system, or one around it, stays where it is.
const NEEDED: &str = "That folder is needed where it is";
/// Why a folder with something of the system in it is not copied.
const SYSTEM: &str = "There is something of the system in that folder";

/// How long a drop from outside may wait to be put somewhere.
const TICKET_MS: i64 = 120_000;
/// How many folders of the tree are told at a time when nothing else is asked.
const TREE_PAGE: usize = 200;
/// The most things of a folder looked at to tell whether it has folders in it.
const PEEK: usize = 256;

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
    /// Lets go for good of what was in the bin long enough, or what is in the way when room is short, and notes it to
    /// tell him. To be called now and then; `now` in milliseconds since 1970.
    pub fn sweep_bin(&self, now: i64) {
        let Some(work) = read(&self.inner.work) else {
            return;
        };
        let Some(own) = work.shell.as_ref().and_then(|s| s.own_bin()) else {
            return;
        };
        let (old, room) = own.sweep(now);
        if old.count + room.count == 0 {
            return;
        }
        let mut told = Inner::emptied(&work);
        for (why, went) in [("old", old), ("room", room)] {
            if went.count > 0 {
                told[why] = json!({
                    "count": told[why]["count"].as_u64().unwrap_or(0) + went.count,
                    "bytes": told[why]["bytes"].as_u64().unwrap_or(0) + went.bytes,
                });
            }
        }
        let _ = std::fs::write(work.dir.join(EMPTIED), told.to_string());
        if let Some(tell) = read(&self.inner.tell) {
            tell("files_emptied", told);
        }
    }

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
                touched: AtomicBool::new(false),
                shapes: Mutex::default(),
                previews: RwLock::new(None),
                work: RwLock::new(None),
                running: Mutex::default(),
                tickets: Mutex::default(),
                watch: Mutex::default(),
                lent: Mutex::default(),
            }),
        }
    }

    /// Whole drives, and what in them is not for the explorer. Before the
    /// other parts: a folder of the program's own may lie on one of them.
    pub fn around(self, around: Around) -> Self {
        self.set_around(around);
        self
    }

    /// As [`Explore::around`], later: a stick came or went.
    pub fn set_around(&self, around: Around) {
        let now = read(&self.inner.places).with(&*self.inner.disk, around);
        write(&self.inner.places, now);
    }

    /// Whether nobody looks at the pages: then no folder is looked at either.
    pub fn rest(&self, on: bool) {
        self.inner.rest(&self.inner, on);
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

    /// Turns changing on: copying, moving, renaming, making a folder and
    /// taking them back. `dir` is the program's own folder for the diaries
    /// of its jobs; one that lies in a folder of his is not used, and nothing
    /// can be changed then. `shell` is the system's bin and shortcuts, where
    /// the host has them. Jobs that were cut by the last ending are tidied now.
    pub fn writes(
        self,
        dir: impl Into<PathBuf>,
        hands: Arc<dyn Hands>,
        shell: Option<Arc<dyn Shell>>,
    ) -> Self {
        let dir = dir.into();
        if !self.inner.in_places(&dir) {
            let work = Work {
                disk: self.inner.disk.clone(),
                hands,
                shell,
                dir,
            };
            put::recover(&work);
            write(&self.inner.work, Some(Arc::new(work)));
        }
        self
    }

    /// For things dropped in from outside his folders, which only the
    /// window itself can know of: the host hands their paths over and gets a
    /// ticket for the page, good for one `files_put` within two minutes.
    /// A page can never name a path outside his folders by itself.
    pub fn ticket(&self, paths: Vec<PathBuf>) -> String {
        let id = put::fresh_id();
        let mut tickets = self.inner.tickets.lock().unwrap_or_else(|e| e.into_inner());
        let now = now_ms();
        tickets.retain(|_, (_, until)| *until >= now);
        tickets.insert(id.clone(), (paths, now + TICKET_MS));
        id
    }

    /// Whether a job is under way.
    pub fn working(&self) -> bool {
        !self
            .inner
            .running
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .is_empty()
    }

    /// Replaces the folders the explorer may show. What was remembered of the old ones is dropped.
    pub fn set_places(&self, places: Vec<Place>) {
        let now = read(&self.inner.places).instead(&*self.inner.disk, places);
        write(&self.inner.places, now);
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
        let began = std::time::Instant::now();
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
        self.walked(began.elapsed());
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
        let places = read(&self.places);
        places.holding(&full).is_some() || places.holding(path).is_some()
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
    /// The index for somebody who asks every few seconds: walked anew while it answers, but walking stays a small
    /// part of the time.
    fn index_at_ease(&self, me: &Arc<Inner>) -> Arc<Index> {
        let old = read(&self.index).is_some_and(|i| now_ms() - i.as_of > self.walk_rest());
        if old && !self.walking.load(Ordering::SeqCst) {
            self.touched.store(true, Ordering::SeqCst);
        }
        self.index(me)
    }

    fn index(&self, me: &Arc<Inner>) -> Arc<Index> {
        let places = read(&self.places);
        let have = read(&self.index).filter(|i| i.fits(&places));
        match (have, read(&self.behind)) {
            (Some(index), Some(fresh)) => {
                let old = self.touched.load(Ordering::SeqCst) || now_ms() - index.as_of > fresh;
                if old && !self.walking.swap(true, Ordering::SeqCst) {
                    let me = me.clone();
                    std::thread::spawn(move || {
                        loop {
                            me.touched.store(false, Ordering::SeqCst);
                            me.refresh();
                            if !me.touched.load(Ordering::SeqCst) {
                                break;
                            }
                        }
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
                self.newest_listed(me);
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
                let mut home = json!({
                    "folders": folders, "recent": self.items(&page.items), "more": page.more, "after": page.mark,
                    "cut": page.cut, "as_of": index.as_of, "can": self.can(), "print": newest_print(&index)?,
                });
                // What was cut by the last ending of the program, until he was told.
                let cut = read(&self.work).map_or_else(Vec::new, |work| put::unfinished(&work));
                if !cut.is_empty() {
                    home["unfinished"] = cut.into();
                }
                let emptied = read(&self.work).map_or(Value::Null, |work| Self::emptied(&work));
                if emptied.is_object() {
                    home["emptied"] = emptied;
                }
                Ok(home)
            }
            "files_put" => self.put(args, &places, me),
            "files_again" => self.again(args, &places, me),
            "files_new_folder" | "files_rename" => self.name(cmd, args, &places),
            "files_bin_ask" | "files_bin" => self.bin(cmd, args, &places),
            "files_unfinished" => {
                // What he was told of is not told again.
                let work = self.work()?;
                for id in args["seen"].as_array().into_iter().flatten() {
                    let id = id.as_str().unwrap_or_default();
                    if put::noted(&work, id, "about") {
                        put::note(&work, id, "told")?;
                    }
                }
                Ok(json!({"unfinished": put::unfinished(&work)}))
            }
            "files_deleted" => self.deleted(args),
            "files_empty" => self.empty(args),
            "files_emptied_seen" => {
                let _ = std::fs::remove_file(self.work()?.dir.join(EMPTIED));
                Ok(json!({}))
            }
            "files_restore" => self.restore(args, &places),
            "files_watch" => self.watch(args, me),
            "files_seen" => match args["path"].as_str() {
                Some(path) if !path.is_empty() => {
                    let dir = places.resolve(disk, path)?.0;
                    let print = list::print_of(disk, &places, &dir)
                        .map_err(|_| "That is no longer there")?;
                    Ok(json!({"print": format!("{print:x}")}))
                }
                _ => Ok(json!({"print": newest_print(&self.index_at_ease(me))?})),
            },
            "files_open" => self.open(args, &places),
            "files_drag" => self.drag(args, &places),
            "files_undo" => {
                let work = self.work()?;
                let back = put::undo(&work, args["undo"].as_str().unwrap_or_default());
                self.touched.store(true, Ordering::SeqCst);
                back
            }
            "files_cancel" => {
                let running = self.running.lock().unwrap_or_else(|e| e.into_inner());
                if let Some(stop) = running.get(args["job"].as_str().unwrap_or_default()) {
                    stop.store(true, Ordering::Relaxed);
                }
                Ok(json!({}))
            }
            "files_jobs" => {
                let running = self.running.lock().unwrap_or_else(|e| e.into_inner());
                Ok(json!({"jobs": running.keys().collect::<Vec<_>>()}))
            }
            "files_folders" => self.folders(args, &places),
            "files_list" => {
                let ask = ask(args)?;
                match args["path"].as_str() {
                    Some(path) if !path.is_empty() => {
                        let page = list::folder(disk, &places, path, &ask)?;
                        self.listed(me, places.resolve(disk, path)?.0, page.print);
                        let print = format!("{:x}", page.print);
                        let mut page = self.page(&page);
                        page["print"] = print.into();
                        Ok(page)
                    }
                    _ => {
                        let index = self.index(me);
                        self.newest_listed(me);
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
    fn work(&self) -> Result<Arc<Work>, Fault> {
        read(&self.work).ok_or_else(|| "Nothing can be changed here yet".to_string())
    }

    /// What can be done on this device; what is missing is not shown.
    fn can(&self) -> Vec<&'static str> {
        let Some(work) = read(&self.work) else {
            return Vec::new();
        };
        let mut can = vec!["move", "copy", "rename", "new_folder", "undo", "fetch"];
        if let Some(shell) = &work.shell {
            can.push("bin");
            if shell.windows() {
                can.extend(["link", "drag"]);
            }
            if shell.deleted().is_some() {
                can.push("deleted");
            }
            if shell.opens() {
                can.push("open");
            }
            if shell.shares() {
                can.push("share");
            }
        }
        can
    }

    /// `files_open`: the system's own opening of one file of his. Never a
    /// folder, never a link, and never something that would run.
    fn open(&self, args: &Value, places: &Places) -> Result<Value, Fault> {
        let shell = self
            .work()?
            .shell
            .clone()
            .filter(|shell| shell.opens())
            .ok_or("Files cannot be opened from here yet")?;
        let (real, _) = self.changeable(places, args["path"].as_str().unwrap_or_default())?;
        let seen = self
            .disk
            .seen(&real)
            .map_err(|_| "That is no longer there")?;
        if seen.dir {
            return Err("That is a folder".into());
        }
        if seen.link {
            return Err("A link is left where it is".into());
        }
        // Both are asked: our list of endings, and the system about this very file.
        if put::runs(&seen.name) || shell.runs(&real) {
            return Err("That is a program or a script. The explorer does not run things".into());
        }
        shell.open(&real).map_err(|e| match e.kind() {
            std::io::ErrorKind::NotFound => "No program is set up to open that".to_string(),
            _ => "That could not be opened".to_string(),
        })?;
        Ok(json!({"ok": true}))
    }

    /// `files_drag`: what he drags out of the window to another program.
    /// Changes nothing. Every path is checked and answered as the real one;
    /// one that may not go and nothing is handed over. The other program
    /// only ever gets a copy: `effect` says so, and the window must hold to it
    /// whatever the other program answers.
    fn drag(&self, args: &Value, places: &Places) -> Result<Value, Fault> {
        self.work()?;
        let disk = &*self.disk;
        let Some(items) = args["items"].as_array().filter(|i| !i.is_empty()) else {
            return Err("Nothing was given to drag".into());
        };
        if items.len() > list::PAGE {
            return Err("That is too many at once".into());
        }
        let mut paths: Vec<PathBuf> = Vec::new();
        for item in items {
            let path = item
                .as_str()
                .or_else(|| item["path"].as_str())
                .unwrap_or_default();
            let (real, place) = self.changeable(places, path)?;
            if real == place.path {
                return Err("A whole place cannot be dragged out".into());
            }
            if places.has_shut(&real) {
                return Err(SYSTEM.into());
            }
            let seen = disk.seen(&real).map_err(|_| "That is no longer there")?;
            if seen.link {
                return Err("A link is left where it is".into());
            }
            if seen.dir {
                // A copy of a kept folder would carry its inner workings along,
                // and two folders would then claim to be the same one.
                match put::holds_ours(disk, &real) {
                    Some(false) => {}
                    Some(true) => {
                        return Err("A folder that is kept the same on his devices, or holds one, cannot be dragged out yet".into());
                    }
                    None => return Err("That folder is too big to drag out yet".into()),
                }
            }
            if !paths.contains(&real) {
                paths.push(real);
            }
        }
        let paths: Vec<String> = paths
            .iter()
            .map(|p| p.to_string_lossy().into_owned())
            .collect();
        Ok(json!({"paths": paths, "effect": "copy"}))
    }

    /// `files_bin_ask` says what would go and changes nothing; `files_bin`
    /// puts it into the system's bin. Nothing is ever removed for good here.
    fn bin(&self, cmd: &str, args: &Value, places: &Places) -> Result<Value, Fault> {
        let work = self.work()?;
        if work.shell.is_none() {
            return Err("Nothing can be put in the bin here yet".into());
        }
        let disk = &*self.disk;
        let Some(items) = args["items"].as_array().filter(|i| !i.is_empty()) else {
            return Err("Nothing was given to put in the bin".into());
        };
        if items.len() > list::PAGE {
            return Err("That is too many at once".into());
        }
        let mut paths = Vec::new();
        // Whether any of it lies in a folder that is kept the same on his other devices.
        let mut in_kept = false;
        for item in items {
            let path = item
                .as_str()
                .or_else(|| item["path"].as_str())
                .unwrap_or_default();
            let (real, place) = self.changeable(places, path)?;
            if real == place.path {
                return Err("A whole place cannot be put in the bin".into());
            }
            if places.stays(&real) {
                return Err(NEEDED.into());
            }
            let mut up = real.parent();
            while let Some(dir) = up.filter(|dir| dir.starts_with(&place.path)) {
                let mut ours = false;
                let _ = disk.each(dir, &mut |seen| {
                    ours = seen.dir && places::ours(&seen.name);
                    !ours
                });
                in_kept |= ours;
                up = dir.parent();
            }
            if !paths.contains(&real) {
                paths.push(real);
            }
        }
        if cmd == "files_bin_ask" {
            let (mut files, mut bytes) = (0u64, 0u64);
            for path in &paths {
                match disk.seen(path) {
                    Ok(seen) if seen.dir && !seen.link => {
                        let (things, size) = put::weigh(disk, path);
                        files += things;
                        bytes += size;
                    }
                    Ok(seen) => {
                        files += 1;
                        bytes += seen.size;
                    }
                    Err(_) => {}
                }
            }
            // Which of his other devices it would leave as well is the folder service's to say; until it can,
            // it is only known whether it lies in a kept folder at all.
            return Ok(json!({
                "files": files, "bytes": bytes, "reaches": [self.here], "in_kept": in_kept, "others": "cannot tell",
            }));
        }
        let id = put::fresh_id();
        let stop = AtomicBool::new(false);
        let mut quiet = |_: &str, _: u64| {};
        let mut run = Run::begin(&work, &id, "bin", &stop, &mut quiet)?;
        for path in &paths {
            run.bin(path);
        }
        let report = run.end();
        let mut told: Vec<&Path> = Vec::new();
        for up in paths.iter().filter_map(|p| p.parent()) {
            if !told.contains(&up) {
                told.push(up);
                self.changed(up);
            }
        }
        let failed: Vec<Value> = report
            .failed
            .iter()
            .map(|(path, why)| json!({"path": path, "why": why}))
            .collect();
        let mut answer = json!({
            "count": report.done, "failed": failed, "by_hand": report.by_hand, "reaches": [self.here],
            "in_kept": in_kept,
        });
        // Only what can be brought back from here is offered to be taken back.
        if report.binned > 0 {
            answer["undo"] = id.into();
        }
        Ok(answer)
    }

    /// `files_deleted`: what he can bring back from here, the last one first.
    /// With `sort: "size"` the largest first.
    fn deleted(&self, args: &Value) -> Result<Value, Fault> {
        let as_of = now_ms();
        let mut all = self
            .work()?
            .shell
            .as_ref()
            .and_then(|s| s.deleted())
            .ok_or("What was deleted is in the system's own bin")?;
        if args["sort"] == "size" {
            all.sort_by_key(|d| std::cmp::Reverse(d.size));
        }
        let bytes: u64 = all.iter().map(|d| d.size).sum();
        let items: Vec<Value> = all
            .iter()
            .take(list::PAGE)
            .map(|d| {
                let name = d.was.file_name().unwrap_or_default().to_string_lossy();
                let kind = if d.dir {
                    kinds::FOLDER
                } else {
                    kinds::of(&name, None)
                };
                json!({"id": d.id, "name": name, "was": d.was.to_string_lossy(), "dir": d.dir, "size": d.size,
                       "at": d.at, "until": d.at + bin::KEPT * 86_400_000, "kind": kind})
            })
            .collect();
        Ok(json!({"items": items, "count": all.len(), "bytes": bytes, "as_of": as_of}))
    }

    /// `files_empty {items: [id]}` or `{all: true, as_of}`: gone for good, now. All is all that he was shown: what went
    /// in after `as_of` stays.
    fn empty(&self, args: &Value) -> Result<Value, Fault> {
        let work = self.work()?;
        let shell = work.shell.clone();
        let own = shell
            .as_ref()
            .and_then(|s| s.own_bin())
            .ok_or("What was deleted is in the system's own bin")?;
        let all = own.list();
        let (mut some, mut failed) = (Vec::new(), Vec::new());
        match (args["items"].as_array(), args["all"] == true) {
            (Some(ids), false) if !ids.is_empty() => {
                for id in ids.iter().take(list::PAGE) {
                    match all.iter().find(|d| id == d.id.as_str()) {
                        Some(one) if !some.contains(&one) => some.push(one),
                        Some(_) => {}
                        None => {
                            failed.push(json!({"id": id, "why": "That is no longer in the bin"}))
                        }
                    }
                }
            }
            (None, true) => {
                let as_of = args["as_of"]
                    .as_i64()
                    .ok_or("It was not said what he was shown")?;
                some.extend(all.iter().filter(|d| d.at <= as_of));
            }
            _ => return Err("It was not said what should go".into()),
        }
        let (mut gone, mut bytes) = (0u64, 0u64);
        for one in some {
            match own.erase(&one.id) {
                Ok(()) => {
                    gone += 1;
                    bytes += one.size;
                }
                Err(e) => failed.push(json!({"id": one.id, "why": put::why(&e)})),
            }
        }
        // The large part, behind the answer.
        std::thread::spawn(move || {
            if let Some(own) = shell.as_ref().and_then(|s| s.own_bin()) {
                own.clean();
            }
        });
        Ok(json!({"gone": gone, "bytes": bytes, "failed": failed}))
    }

    /// What went out of the bin by itself and he was not told of yet.
    fn emptied(work: &Work) -> Value {
        std::fs::read(work.dir.join(EMPTIED))
            .ok()
            .and_then(|b| serde_json::from_slice(&b).ok())
            .unwrap_or_default()
    }

    /// `files_restore {items: [id]}`: back to where each lay. A folder that
    /// is gone since is made again; a name that is taken gets a number.
    fn restore(&self, args: &Value, places: &Places) -> Result<Value, Fault> {
        let work = self.work()?;
        let no = "What was deleted is in the system's own bin";
        let shell = work.shell.clone().ok_or(no)?;
        let all = shell.deleted().ok_or(no)?;
        let Some(ids) = args["items"].as_array().filter(|i| !i.is_empty()) else {
            return Err("Nothing was given to bring back".into());
        };
        let (mut back, mut failed, mut told) = (Vec::new(), Vec::new(), Vec::new());
        for id in ids.iter().take(list::PAGE) {
            let id = id.as_str().unwrap_or_default();
            let Some(one) = all.iter().find(|d| d.id == id) else {
                failed.push(json!({"id": id, "why": "That is no longer in the bin"}));
                continue;
            };
            match self.bring_back(&work, &*shell, one, places) {
                Ok(to) => {
                    if let Some(up) = to.parent().filter(|up| !told.contains(&up.to_path_buf())) {
                        told.push(up.to_path_buf());
                    }
                    shell.changed(std::slice::from_ref(&to));
                    back.push(to.to_string_lossy().into_owned());
                }
                Err(why) => failed.push(json!({"id": id, "why": why})),
            }
        }
        for dir in &told {
            self.changed(dir);
        }
        Ok(json!({"count": back.len(), "back": back, "failed": failed}))
    }

    fn bring_back(
        &self,
        work: &Work,
        shell: &dyn Shell,
        one: &bin::Deleted,
        places: &Places,
    ) -> Result<PathBuf, Fault> {
        let no = "It cannot go back to where it lay";
        let (up, name) = one
            .was
            .parent()
            .zip(one.was.file_name().and_then(|n| n.to_str()))
            .ok_or(no)?;
        // The deepest folder of the old path that is still there must be one the explorer may show.
        let mut gone = Vec::new();
        let mut at = up;
        let mut dir = loop {
            match at
                .to_str()
                .ok_or(no)
                .map(|p| places.resolve(&*self.disk, p))
            {
                Ok(Ok((real, _))) => break real,
                _ if self.disk.seen(at).is_ok() => return Err(no.into()),
                _ => {
                    let (above, name) = at.parent().zip(at.file_name()).ok_or(no)?;
                    if places::unseen(&name.to_string_lossy()) {
                        return Err(no.into());
                    }
                    gone.push(name);
                    at = above;
                }
            }
        };
        for name in gone.into_iter().rev() {
            dir = dir.join(name);
            work.hands.new_dir(&dir).map_err(|e| put::why(&e))?;
        }
        for n in 1..=put::NUMBERS {
            let to = dir.join(if n == 1 {
                name.to_string()
            } else {
                put::numbered(name, n, one.dir)
            });
            match shell.unbin(&one.id, &to) {
                Ok(()) => return Ok(to),
                Err(e) if e.kind() == std::io::ErrorKind::AlreadyExists => {}
                Err(e) => return Err(put::why(&e)),
            }
        }
        Err("Too many things of that name are there".into())
    }

    /// As [`Places::resolve`], for a thing that is to be moved, renamed or
    /// binned: the asked path itself may not be a link or junction. Resolving
    /// follows one to where it leads, and what would then be changed is the
    /// folder it points at, not the link he sees.
    fn changeable<'a>(
        &self,
        places: &'a Places,
        path: &str,
    ) -> Result<(PathBuf, &'a Place), Fault> {
        let found = places.resolve(&*self.disk, path)?;
        // As written, without what a trailing separator would make of it.
        let asked: PathBuf = Path::new(path).components().collect();
        if self.disk.seen(&asked).is_ok_and(|seen| seen.link) {
            return Err("A link is left where it is".into());
        }
        Ok(found)
    }

    fn changed(&self, dir: &Path) {
        self.touched.store(true, Ordering::SeqCst);
        if let Some(tell) = read(&self.tell) {
            tell(
                "files_changed",
                json!({"device": self.here, "path": dir.to_string_lossy()}),
            );
        }
    }

    /// Whether a path comes with another device's name: it must never be taken for one of this device.
    fn far(&self, v: &Value) -> bool {
        v["device"]
            .as_str()
            .is_some_and(|d| d != "here" && d != self.here)
    }

    /// What `files_put` names: paths in his folders, and what he dropped in from outside.
    fn given(&self, args: &Value, places: &Places) -> Result<Vec<PathBuf>, Fault> {
        let mut sources = Vec::new();
        if let Some(ticket) = args["ticket"].as_str() {
            let unknown = || "That drop is no longer known".to_string();
            let (paths, until) = self
                .tickets
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .remove(ticket)
                .ok_or_else(unknown)?;
            if now_ms() > until {
                return Err(unknown());
            }
            for path in paths {
                sources.push(self.dropped(&path)?);
            }
        }
        for from in args["from"].as_array().into_iter().flatten() {
            if self.far(from) {
                return Err("That device is not this one".into());
            }
            sources.push(self.source(places, &path_of(from))?);
        }
        if sources.is_empty() {
            return Err("Nothing was given to put there".into());
        }
        if sources.len() > list::PAGE {
            return Err("That is too many at once".into());
        }
        Ok(sources)
    }

    /// One thing that was dropped in from outside his folders.
    fn dropped(&self, path: &Path) -> Result<PathBuf, Fault> {
        if self.disk.seen(path).is_ok_and(|seen| seen.link) {
            return Err("A link is left where it is".into());
        }
        let real = self
            .disk
            .real(path)
            .map_err(|_| "That is no longer there")?;
        if real
            .file_name()
            .is_none_or(|n| places::ours(&n.to_string_lossy()))
        {
            return Err("That cannot be brought in".into());
        }
        Ok(real)
    }

    /// One thing in his folders.
    fn source(&self, places: &Places, path: &str) -> Result<PathBuf, Fault> {
        let (real, place) = self.changeable(places, path)?;
        if real == place.path {
            return Err("A whole place cannot be moved or copied".into());
        }
        Ok(real)
    }

    /// The things of a job that is carried on, looked at anew with every refusal of the first time, each in its old
    /// place in the list. `None`: it is not there any more.
    fn given_again(&self, about: &put::About, places: &Places, how: How) -> Result<Vec<Option<PathBuf>>, Fault> {
        let mut all = Vec::new();
        for (n, path) in about.from.iter().enumerate() {
            let there = match self.disk.seen(Path::new(path)) {
                Err(e) if e.kind() == std::io::ErrorKind::NotFound => None,
                _ if n < about.outside => Some(self.dropped(Path::new(path))?),
                _ => Some(self.source(places, path)?),
            };
            all.push(there);
        }
        let there: Vec<PathBuf> = all.iter().flatten().cloned().collect();
        if there.is_empty() {
            return Err("What was to go is no longer there".into());
        }
        self.may_go(&there, places, how)?;
        Ok(all)
    }

    /// `files_again {id}`: a copy or move that was cut goes on with what has not arrived.
    fn again(&self, args: &Value, places: &Places, me: &Arc<Inner>) -> Result<Value, Fault> {
        let work = self.work()?;
        let old = put::latest(&work, args["id"].as_str().unwrap_or_default());
        let (how, about) = put::over(&work, &old)?;
        let to = about.to.as_str().ok_or("That cannot be carried on any more")?;
        let (dest, _) = places.resolve(&*self.disk, to)?;
        if !self.disk.seen(&dest).is_ok_and(|s| s.dir && !s.link) {
            return Err("That is not a folder".into());
        }
        let done = put::done_with(&work, &old);
        let sources = self
            .given_again(&about, places, how)?
            .into_iter()
            .zip(&about.from)
            // What is done with and gone from there is where it should be; what is only gone is said to be.
            .filter_map(|(now, was)| match now {
                Some(now) => Some(now),
                None if done.contains(was) => None,
                None => Some(was.into()),
            })
            .collect();
        Ok(self.begin_put(work, sources, about.outside, dest, how, Some(old), me))
    }

    /// Nothing of the system goes along, and what the system needs stays where it is.
    fn may_go(&self, sources: &[PathBuf], places: &Places, how: How) -> Result<(), Fault> {
        if how == How::Move && sources.iter().any(|s| places.stays(s)) {
            return Err(NEEDED.into());
        }
        if sources.iter().any(|s| places.has_shut(s)) {
            return Err(SYSTEM.into());
        }
        Ok(())
    }

    /// `files_put`: checks what was asked, decides how, and begins the job behind the answer.
    fn put(&self, args: &Value, places: &Places, me: &Arc<Inner>) -> Result<Value, Fault> {
        let work = self.work()?;
        let disk = &*self.disk;
        if self.far(&args["to"]) {
            return Err("That device is not this one".into());
        }
        let (dest, _) = places.resolve(disk, &path_of(&args["to"]))?;
        if !disk.seen(&dest).is_ok_and(|s| s.dir && !s.link) {
            return Err("That is not a folder".into());
        }
        let sources = self.given(args, places)?;
        let how = match args["how"].as_str() {
            Some(word) => How::of(word).ok_or("That is not a way to put something")?,
            // As Windows does when nothing is held down: within a drive it moves, to another it copies.
            None if sources.iter().all(|s| work.hands.one_volume(s, &dest)) => How::Move,
            None => How::Copy,
        };
        self.may_go(&sources, places, how)?;
        if how == How::Link && !work.shell.as_ref().is_some_and(|s| s.windows()) {
            return Err("Shortcuts cannot be made here yet".into());
        }
        // The dropped ones come first.
        let outside = sources.len() - args["from"].as_array().map_or(0, Vec::len);
        Ok(self.begin_put(work, sources, outside, dest, how, None, me))
    }

    #[allow(clippy::too_many_arguments)]
    fn begin_put(
        &self,
        work: Arc<Work>,
        sources: Vec<PathBuf>,
        outside: usize,
        dest: PathBuf,
        how: How,
        old: Option<String>,
        me: &Arc<Inner>,
    ) -> Value {
        let id = put::fresh_id();
        let stop = Arc::new(AtomicBool::new(false));
        self.running
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .insert(id.clone(), stop.clone());
        let (me, job) = (me.clone(), id.clone());
        std::thread::spawn(move || {
            me.run_put(&work, &job, &sources, outside, &dest, how, old.as_deref(), &stop)
        });
        json!({"job": id, "how": how.word()})
    }

    /// The job itself, on its own thread: tells how far it is, and at its end what it did.
    #[allow(clippy::too_many_arguments)]
    fn run_put(
        &self,
        work: &Work,
        id: &str,
        sources: &[PathBuf],
        outside: usize,
        dest: &Path,
        how: How,
        old: Option<&str>,
        stop: &AtomicBool,
    ) {
        let tell = read(&self.tell);
        let total: u64 = sources
            .iter()
            .map(|s| match self.disk.seen(s) {
                Ok(seen) if seen.dir => put::weigh(&*self.disk, s).1,
                Ok(seen) => seen.size,
                Err(_) => 0,
            })
            .sum();
        let say = |state: &str, name: &str, done: u64, end: Option<&Report>| {
            let Some(tell) = &tell else { return };
            let mut told = json!({
                "job": id, "what": how.word(), "to": dest.to_string_lossy(), "name": name,
                "done": done, "total": total, "state": state,
            });
            if let Some(report) = end {
                let failed: Vec<Value> = report
                    .failed
                    .iter()
                    .map(|(path, why)| json!({"path": path, "why": why}))
                    .collect();
                told["count"] = report.done.into();
                told["kept_both"] = json!(report.kept_both);
                told["failed"] = failed.into();
                if report.done > 0 || (old.is_some() && !put::done_with(work, id).is_empty()) {
                    told["undo"] = id.into();
                }
            }
            tell("files_job", told);
        };
        let mut done = 0u64;
        let mut last: Option<std::time::Instant> = None;
        let mut tick = |name: &str, more: u64| {
            done += more;
            if last.is_none_or(|at| at.elapsed().as_millis() >= 150) {
                last = Some(std::time::Instant::now());
                say("moving", name, done, None);
            }
        };
        let report = match Run::begin(work, id, how.word(), stop, &mut tick) {
            Ok(mut run) => {
                let about = put::About {
                    from: sources.iter().map(|s| s.to_string_lossy().into_owned()).collect(),
                    outside,
                    to: dest.to_string_lossy().into(),
                    of: None,
                };
                let begun = put::about(work, id, &about).and_then(|()| match old {
                    Some(old) => put::carry(work, old, id, None).map(|()| put::went_on(work, old, id)),
                    None => Ok(()),
                });
                match begun {
                    Ok(()) => {
                        run.take_up();
                        for source in sources {
                            run.one(source, dest, how, None, false);
                        }
                    }
                    Err(why) => run.report.failed.push((dest.to_string_lossy().into_owned(), why)),
                }
                run.end()
            }
            Err(why) => Report {
                failed: vec![(dest.to_string_lossy().into_owned(), why)],
                ..Report::default()
            },
        };
        self.running
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .remove(id);
        let state = if report.stopped {
            "stopped"
        } else if report.done == 0 && !(old.is_some() && report.failed.is_empty()) {
            "failed"
        } else {
            "done"
        };
        self.changed(dest);
        if how == How::Move {
            let mut told = Vec::new();
            for up in sources.iter().filter_map(|s| s.parent()) {
                if up != dest && !told.contains(&up) {
                    told.push(up);
                    self.changed(up);
                }
            }
        }
        say(state, "", done, Some(&report));
    }

    /// `files_new_folder` and `files_rename`: one small change, answered at once.
    fn name(&self, cmd: &str, args: &Value, places: &Places) -> Result<Value, Fault> {
        let work = self.work()?;
        let disk = &*self.disk;
        let name = args["name"].as_str().unwrap_or_default();
        put::good_name(name)?;
        let (real, place) = self.changeable(places, args["path"].as_str().unwrap_or_default())?;
        let id = put::fresh_id();
        let stop = AtomicBool::new(false);
        let mut quiet = |_: &str, _: u64| {};
        let mut run = Run::begin(&work, &id, cmd, &stop, &mut quiet)?;
        let up = if cmd == "files_new_folder" {
            if !disk.seen(&real).is_ok_and(|s| s.dir && !s.link) {
                run.end();
                return Err("That is not a folder".into());
            }
            run.new_dir(&real, name);
            real.clone()
        } else {
            let Some(up) = real.parent().filter(|_| real != place.path) else {
                run.end();
                return Err("A whole place cannot be renamed here".into());
            };
            if places.stays(&real) {
                run.end();
                return Err(NEEDED.into());
            }
            run.one(&real, up, How::Move, Some(name), false);
            up.to_path_buf()
        };
        let report = run.end();
        if let Some((_, why)) = report.failed.first() {
            return Err(why.clone());
        }
        let to = report.last.ok_or("That could not be done")?;
        let seen = disk.seen(&to).map_err(|e| put::why(&e))?;
        let kind = if seen.dir {
            kinds::FOLDER
        } else if kinds::needs_look(&seen.name) {
            list::looked(disk, &to, &seen.name)
        } else {
            kinds::of(&seen.name, None)
        };
        let item = Item {
            name: seen.name.clone(),
            path: to,
            dir: seen.dir,
            size: seen.size,
            at: seen.at,
            kind,
            away: seen.away,
        };
        self.changed(&up);
        let item = self.items(&[item]).pop();
        Ok(json!({
            "item": item, "undo": id, "name": seen.name, "kept_both": !report.kept_both.is_empty(),
        }))
    }

    /// `files_folders`: only the folders right under one, for the tree.
    fn folders(&self, args: &Value, places: &Places) -> Result<Value, Fault> {
        let disk = &*self.disk;
        let shown = |seen: &disk::Seen| {
            seen.dir && !seen.link && !seen.hidden && !places::unseen(&seen.name)
        };
        let told =
            |dir: &Path, seen: &disk::Seen| shown(seen) && !places.shut(&dir.join(&seen.name));
        // Whether a folder has folders of its own. One too big to tell quickly is said to have.
        let inside = |dir: &Path| {
            let (mut looked, mut found) = (0, false);
            let _ = disk.each(dir, &mut |seen| {
                looked += 1;
                found = told(dir, &seen);
                !found && looked < PEEK
            });
            found || looked >= PEEK
        };
        let entry = |path: &Path, name: &str| json!({"path": path.to_string_lossy(), "name": name, "inside": inside(path), "on": [self.here]});
        let Some(path) = args["path"].as_str().filter(|p| !p.is_empty()) else {
            let mut folders: Vec<Value> = places
                .all()
                .iter()
                .map(|p| entry(&p.path, &p.name))
                .collect();
            folders.extend(places.drives().iter().map(|p| {
                let mut drive = entry(&p.path, &p.name);
                drive["drive"] = true.into();
                drive
            }));
            return Ok(json!({"folders": folders, "levels": [], "hidden": 0}));
        };
        let (real, place) = places.resolve(disk, path)?;
        let (mut names, mut hidden) = (Vec::new(), 0u64);
        disk.each(&real, &mut |seen| {
            if told(&real, &seen) {
                names.push(seen.name);
            } else if seen.dir {
                hidden += 1;
            }
            true
        })
        .map_err(|e| put::why(&e))?;
        names.sort_by_key(|name| name.to_lowercase());
        // A screenful at a time: whether each has folders of its own costs a look into it.
        let total = names.len();
        let count = match args["count"].as_u64() {
            Some(n) if n > 0 => usize::try_from(n).unwrap_or(list::PAGE).min(list::PAGE),
            _ => TREE_PAGE,
        };
        let first = match args["after"].as_str().map(str::to_lowercase) {
            Some(after) => names.partition_point(|name| name.to_lowercase() <= after),
            None => 0,
        };
        let page = &names[first..total.min(first + count)];
        let more = first + page.len() < total;
        let folders: Vec<Value> = page
            .iter()
            .map(|name| entry(&real.join(name), name))
            .collect();
        // The path cut into its parts, from the place down, so that a page never cuts one itself.
        let mut levels = vec![json!({"name": place.name, "path": place.path.to_string_lossy()})];
        let mut at = place.path.clone();
        for part in real
            .strip_prefix(&place.path)
            .into_iter()
            .flat_map(Path::components)
        {
            at.push(part);
            levels.push(
                json!({"name": part.as_os_str().to_string_lossy(), "path": at.to_string_lossy()}),
            );
        }
        Ok(json!({
            "folders": folders, "levels": levels, "hidden": hidden, "total": total, "more": more,
            "after": page.last(),
        }))
    }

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
/// A number for the newest files: another one when one came, went or changed.
fn newest_print(index: &Index) -> Result<String, Fault> {
    use std::hash::{Hash, Hasher};
    let page = index.newest(&Ask {
        count: 60,
        ..Ask::default()
    })?;
    let mut hash = std::collections::hash_map::DefaultHasher::new();
    page.total.hash(&mut hash);
    for f in &page.items {
        (&f.path, f.size, f.at).hash(&mut hash);
    }
    Ok(format!("{:x}", hash.finish()))
}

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
