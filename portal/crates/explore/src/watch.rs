//! Live lists: the folder a page shows is looked at again and again, and
//! the page is told when anything in it changed, whoever changed it.
//!
//! Looking, and not the system's own notice: it is the same on a PC, a
//! phone, a Mac, a stick and a share on another computer, where such notices
//! are often missing. Only the few folders last listed are looked at, only
//! while somebody asks for lists, and the slower a disk answers the longer
//! the pause.

use crate::places::Fault;
use crate::{Inner, list, now_ms, read};
use serde_json::{Value, json};
use std::path::{Path, PathBuf};
use std::sync::atomic::Ordering;
use std::sync::{Arc, Weak};
use std::time::{Duration, Instant};

/// The shortest pause between two looks.
const LOOK: Duration = Duration::from_millis(1_500);
/// The pause is at least this many times as long as the look took.
const EASY: u32 = 20;
/// How long after the last list was asked for a folder is still looked at.
const LONG: Duration = Duration::from_secs(600);
/// The newest files are walked for at most this often.
const AGAIN: Duration = Duration::from_secs(5);
/// The most folders looked at.
const FOLDERS: usize = 4;

/// What is looked at.
#[derive(Default)]
pub(crate) struct Watch {
    /// Each folder, how it was last seen, and until when.
    dirs: Vec<(PathBuf, u64, Instant)>,
    /// Until when the newest files of all places are kept fresh.
    newest: Option<Instant>,
    /// How long the last walk for them took.
    walk: Duration,
    going: bool,
    resting: bool,
}

impl Inner {
    fn watched(&self) -> std::sync::MutexGuard<'_, Watch> {
        self.watch.lock().unwrap_or_else(|e| e.into_inner())
    }

    /// How long the walk through all places took.
    pub(crate) fn walked(&self, took: Duration) {
        self.watched().walk = took;
    }

    /// For how many milliseconds a walk is good enough for somebody who keeps asking.
    pub(crate) fn walk_rest(&self) -> i64 {
        i64::try_from((self.watched().walk * EASY).max(AGAIN).as_millis()).unwrap_or(i64::MAX)
    }

    /// A page was given the list of this folder, as `print` says it was.
    pub(crate) fn listed(&self, me: &Arc<Inner>, dir: PathBuf, print: u64) {
        let mut watch = self.watched();
        watch.dirs.retain(|(d, _, _)| *d != dir);
        watch.dirs.push((dir, print, Instant::now() + LONG));
        if watch.dirs.len() > FOLDERS {
            watch.dirs.remove(0);
        }
        watch.go(me);
    }

    /// A page was given the newest files.
    pub(crate) fn newest_listed(&self, me: &Arc<Inner>) {
        if read(&self.behind).is_some() {
            let mut watch = self.watched();
            watch.newest = Some(Instant::now() + LONG);
            watch.go(me);
        }
    }

    /// `files_watch {paths}`: a page says itself what it shows, and with an empty list that it shows nothing.
    pub(crate) fn watch(&self, args: &Value, me: &Arc<Inner>) -> Result<Value, Fault> {
        let paths = args["paths"]
            .as_array()
            .ok_or("The folders come as a list")?;
        let places = read(&self.places);
        let mut shown = Vec::new();
        for path in paths.iter().take(FOLDERS) {
            let (real, _) = places.resolve(&*self.disk, path.as_str().unwrap_or_default())?;
            let print = list::print_of(&*self.disk, &places, &real)
                .map_err(|_| "That is no longer there")?;
            shown.push((real, print));
        }
        {
            let mut watch = self.watched();
            watch.dirs.clear();
            watch.newest = None;
        }
        for (dir, print) in shown {
            self.listed(me, dir, print);
        }
        Ok(json!({}))
    }

    /// While nobody looks at the screen nothing is looked at here either.
    pub(crate) fn rest(&self, me: &Arc<Inner>, on: bool) {
        let mut watch = self.watched();
        watch.resting = on;
        watch.go(me);
    }

    fn changed_there(&self, dir: &Path) {
        if let Some(tell) = read(&self.tell) {
            tell(
                "files_changed",
                json!({"device": self.here, "path": dir.to_string_lossy()}),
            );
        }
    }

    /// One look at everything. `false`: there is nothing to look at any more.
    fn look(&self) -> bool {
        let now = Instant::now();
        let (dirs, walk_after) = {
            let mut watch = self.watched();
            watch.dirs.retain(|(_, _, until)| *until > now);
            watch.newest = watch.newest.filter(|until| *until > now);
            if watch.resting || (watch.dirs.is_empty() && watch.newest.is_none()) {
                watch.going = false;
                return false;
            }
            (watch.dirs.clone(), watch.newest.map(|_| watch.walk * EASY))
        };
        let places = read(&self.places);
        for (dir, was, until) in dirs {
            let is = list::print_of(&*self.disk, &places, &dir).ok();
            if is == Some(was) {
                continue;
            }
            let mut watch = self.watched();
            // Listed again meanwhile: then the page already has what is there now.
            let Some(at) = watch
                .dirs
                .iter()
                .position(|w| *w == (dir.clone(), was, until))
            else {
                continue;
            };
            match is {
                Some(is) => watch.dirs[at].1 = is,
                // Gone, or its drive was taken out: said once.
                None => drop(watch.dirs.remove(at)),
            }
            drop(watch);
            // A folder he took away from the explorer meanwhile is nobody's business.
            if places.holding(&dir).is_some() {
                self.changed_there(&dir);
            }
        }
        if let Some(after) = walk_after {
            let old = read(&self.index).map_or(0, |i| now_ms() - i.as_of);
            let after = i64::try_from(after.as_millis()).unwrap_or(i64::MAX);
            let fresh = read(&self.behind).unwrap_or(i64::MAX);
            if old > fresh.max(after) && !self.walking.swap(true, Ordering::SeqCst) {
                self.refresh();
                self.walking.store(false, Ordering::SeqCst);
            }
        }
        true
    }
}

impl Watch {
    fn go(&mut self, me: &Arc<Inner>) {
        if self.going || self.resting || (self.dirs.is_empty() && self.newest.is_none()) {
            return;
        }
        let me: Weak<Inner> = Arc::downgrade(me);
        self.going = std::thread::Builder::new()
            .name("files-watch".into())
            .spawn(move || {
                let mut pause = LOOK;
                loop {
                    std::thread::sleep(pause);
                    // Weak: the explorer ends when its owner lets go of it.
                    let Some(inner) = me.upgrade() else { return };
                    let began = Instant::now();
                    if !inner.look() {
                        return;
                    }
                    pause = LOOK.max(began.elapsed() * EASY);
                }
            })
            .is_ok();
    }
}
