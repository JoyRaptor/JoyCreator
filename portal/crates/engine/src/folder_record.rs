//! What the folder service itself took away or renamed, written down for another program on this device that keeps copies of the files in a
//! shared folder: Joy Creator on the phone. Without it that program cannot tell a drawing that was deleted on another device from one that
//! got lost, and writes it back.
//!
//! One file for each folder, `synced-<folder id>.json`. The format, and what its reader makes of it, are in `tasks/specs/FOLDER_DELETE.md`,
//! "The sync tool's record". `complete_to` is a promise: all that the service did in the folder until then is in the lists. So the time is
//! taken before the question, and while there is no answer the file stays as it is.

use std::{
    collections::{BTreeSet, HashMap},
    fs,
    io::Write,
    path::{Path, PathBuf},
    sync::mpsc::{Receiver, RecvTimeoutError, Sender, channel},
    thread::{self, JoinHandle},
    time::{Duration, Instant},
};

use joyportal_sync::{
    disk::REMEMBER,
    hub::{Fid, Hub, Traces},
};
use serde_json::{Value, json};

use crate::core::hex;

/// Soon after something was done, but not for every single file of many.
const SOON: Duration = Duration::from_secs(2);
/// And at least this often when nothing happens, so that whoever waits for `complete_to` can go on.
const EVERY: Duration = Duration::from_secs(60);
/// A long list is written more seldom: at most this many bytes a second, and at least this often.
const BYTES: u64 = 1000;
const EVERY_LONG: Duration = Duration::from_secs(900);

/// One thing done, in milliseconds and as it goes into the file: when, where it lay, where it went, its size and its time.
type Did = (i64, String, Option<String>, u64, i64);

#[derive(Default)]
struct Folder {
    /// All that was ever said of it. The service's own list can be lost or come back from a backup; then this one still has the rest.
    did: BTreeSet<Did>,
    root: String,
    /// The number of the service's list when it was last asked with success.
    seen: Option<u64>,
    asked: Option<Instant>,
    bytes: u64,
    /// So often in a row there was no answer.
    silent: u32,
}

impl Folder {
    /// When to ask again. `now`: the number of the service's list.
    fn due(&self, now: Option<u64>) -> Option<Instant> {
        let quiet = EVERY.max(Duration::from_secs(self.bytes / BYTES)).min(EVERY_LONG);
        let wait = if self.seen == now { quiet } else { (SOON * (1 << self.silent.min(5))).min(EVERY) };
        self.asked.map(|t| t + wait)
    }

    fn take(&mut self, dir: &Path, id: &Fid, t: Traces) -> std::io::Result<()> {
        let root = t.root.to_string_lossy().into_owned();
        if self.root != root {
            // What an earlier run wrote. Of a folder that lay somewhere else the service knows all that still counts.
            self.did = fs::read(dir.join(name(id))).ok().and_then(|b| before(&b, &root)).unwrap_or_default();
            self.root = root;
        }
        self.did.extend(t.done.into_iter().map(|(at, d)| (ms(at), d.path, d.to, d.size, ms(d.mtime))));
        let old = ms(t.until - REMEMBER);
        self.did.retain(|d| d.0 >= old);
        let to = ms(t.until);
        let removed: Vec<Value> = self.did.iter().filter(|d| d.2.is_none()).map(|d| json!({"path": d.1, "at": d.0, "size": d.3, "mtime": d.4})).collect();
        // What comes back to its own place is not removed: "it is now what it was", so its reader waits for it.
        let coming = t.coming.iter().map(|p| json!({"was": p, "path": p, "at": to}));
        let renamed: Vec<Value> = self.did.iter().filter_map(|d| Some(json!({"was": d.1, "path": d.2.as_ref()?, "at": d.0}))).chain(coming).collect();
        let text = json!({"v": 1, "root": self.root, "complete_to": to, "removed": removed, "renamed": renamed}).to_string();
        fs::create_dir_all(dir)?;
        let new = dir.join(format!("{}.new", name(id)));
        let mut f = fs::File::create(&new)?;
        f.write_all(text.as_bytes())?;
        f.sync_all()?;
        drop(f);
        fs::rename(&new, dir.join(name(id)))?;
        self.bytes = text.len() as u64;
        Ok(())
    }
}

fn name(id: &Fid) -> String {
    format!("synced-{}.json", hex(id))
}

/// Rounded down: never a promise for longer than it is true.
fn ms(ns: i64) -> i64 {
    ns.div_euclid(1_000_000)
}

/// The lines of an earlier file about the folder at `root`.
fn before(bytes: &[u8], root: &str) -> Option<BTreeSet<Did>> {
    let v: Value = serde_json::from_slice(bytes).ok()?;
    if v["v"] != 1 || v["root"] != root {
        return None;
    }
    let removed = v["removed"].as_array()?.iter().filter_map(|l| {
        Some((l["at"].as_i64()?, l["path"].as_str()?.to_owned(), None, l["size"].as_u64()?, l["mtime"].as_i64()?))
    });
    let renamed = v["renamed"].as_array()?.iter().filter_map(|l| {
        let (was, path) = (l["was"].as_str()?, l["path"].as_str()?);
        (was != path).then_some(())?;
        Some((l["at"].as_i64()?, was.to_owned(), Some(path.to_owned()), 0, 0))
    });
    Some(removed.chain(renamed).collect())
}

/// The thread that keeps the files. It ends when this is dropped, and is waited for then.
pub(crate) struct Record {
    bell: Option<Sender<()>>,
    thread: Option<JoinHandle<()>>,
}

impl Record {
    pub fn start(hub: Hub, dir: PathBuf) -> Record {
        let (bell, rings) = channel();
        Record { bell: Some(bell), thread: Some(thread::spawn(move || keep(&hub, &dir, &rings))) }
    }

    /// Something happened in a folder, or one is not kept any more.
    pub fn ring(&self) {
        if let Some(b) = &self.bell {
            let _ = b.send(());
        }
    }
}

impl Drop for Record {
    fn drop(&mut self) {
        self.bell = None;
        if let Some(t) = self.thread.take() {
            let _ = t.join();
        }
    }
}

fn keep(hub: &Hub, dir: &Path, rings: &Receiver<()>) {
    let mut all: HashMap<Fid, Folder> = HashMap::new();
    loop {
        // Closed: nothing can be said any more, and the files stay for the time until the next start.
        let Some(kept) = hub.all_folders() else { return };
        let kept: Vec<Fid> = kept.into_iter().map(|f| f.id).collect();
        all.retain(|id, _| kept.contains(id));
        clear(dir, &kept);
        for id in &kept {
            let f = all.entry(*id).or_default();
            let number = hub.state(id).map(|s| s.happened);
            if f.due(number).is_some_and(|t| t > Instant::now()) {
                continue;
            }
            let said = hub.traces(id);
            f.asked = Some(Instant::now());
            // Given up in the meantime: then nobody is to wait for this file.
            let still = hub.all_folders().is_some_and(|k| k.iter().any(|k| k.id == *id));
            if still && said.is_some_and(|t| f.take(dir, id, t).is_ok()) {
                (f.seen, f.silent) = (number, 0);
            } else {
                f.silent += 1;
            }
        }
        let next = all.iter().filter_map(|(id, f)| f.due(hub.state(id).map(|s| s.happened))).min();
        let rung = match next {
            Some(t) => rings.recv_timeout(t.saturating_duration_since(Instant::now())),
            None => rings.recv().map_err(|_| RecvTimeoutError::Disconnected),
        };
        match rung {
            Err(RecvTimeoutError::Disconnected) => return,
            Err(RecvTimeoutError::Timeout) => {}
            Ok(()) => {
                while rings.try_recv().is_ok() {}
                all.values_mut().for_each(|f| f.silent = 0);
            }
        }
    }
}

/// Files of folders that are not kept here any more go: whoever reads them would wait for ever.
fn clear(dir: &Path, kept: &[Fid]) {
    let Ok(files) = fs::read_dir(dir) else { return };
    for f in files.flatten() {
        let n = f.file_name();
        let Some(id) = n.to_str().and_then(|n| n.strip_prefix("synced-")).and_then(|n| n.strip_suffix(".json").or_else(|| n.strip_suffix(".json.new"))) else { continue };
        if !kept.iter().any(|k| hex(k) == id) {
            let _ = fs::remove_file(f.path());
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use joyportal_sync::diary::Trace;

    const DAY: i64 = 86_400_000_000_000;

    fn traces(root: &str, until: i64, done: &[(i64, &str, Option<&str>)], coming: &[&str]) -> Traces {
        let done = done.iter().map(|d| (d.0, Trace { path: d.1.into(), to: d.2.map(Into::into), size: 7, mtime: 5_999_999 })).collect();
        Traces { root: root.into(), until, done, coming: coming.iter().map(|c| (*c).into()).collect() }
    }

    fn read(dir: &Path, id: &Fid) -> Value {
        serde_json::from_slice(&fs::read(dir.join(name(id))).unwrap()).unwrap()
    }

    #[test]
    fn the_lines() {
        let (dir, id) = (tempfile::tempdir().unwrap(), [7; 16]);
        let t = 400 * DAY + 1_999_999;
        let mut f = Folder::default();
        f.take(dir.path(), &id, traces("/a", t, &[(t - 3_000_000, "x.json", None), (t - 2_000_000, "y.json", Some("z.json"))], &["back.json"])).unwrap();
        let (to, r) = (400 * 86_400_000_i64 + 1, read(dir.path(), &id));
        assert_eq!(r, json!({"v": 1, "root": "/a", "complete_to": to,
            "removed": [{"path": "x.json", "at": to - 3, "size": 7, "mtime": 5}],
            "renamed": [{"was": "y.json", "path": "z.json", "at": to - 2}, {"was": "back.json", "path": "back.json", "at": to}]}));

        // Started again, and the service has lost its list: what was said before still counts. What came back is over.
        let mut f = Folder::default();
        f.take(dir.path(), &id, traces("/a", t + DAY, &[(t + DAY, "new.json", None)], &[])).unwrap();
        let r = read(dir.path(), &id);
        assert_eq!((r["removed"].as_array().unwrap().len(), r["renamed"].as_array().unwrap().len()), (2, 1));

        // Half a year later only the last one is left.
        f.take(dir.path(), &id, traces("/a", t + REMEMBER + DAY / 2, &[], &[])).unwrap();
        let r = read(dir.path(), &id);
        assert_eq!((r["removed"][0]["path"].as_str(), r["removed"].as_array().unwrap().len(), r["renamed"].as_array().unwrap().len()), (Some("new.json"), 1, 0));

        // Another place: nothing of the old one, unless the service itself says so.
        f.take(dir.path(), &id, traces("/b", t + 2 * DAY, &[], &[])).unwrap();
        assert_eq!(read(dir.path(), &id)["removed"], json!([]));
        assert_eq!(fs::read_dir(dir.path()).unwrap().count(), 1);
    }

    #[test]
    fn how_often() {
        let began = Instant::now();
        let mut f = Folder { asked: Some(began), seen: Some(3), ..Folder::default() };
        assert_eq!(f.due(Some(3)), Some(began + EVERY));
        assert_eq!(f.due(Some(4)), Some(began + SOON));
        f.silent = 40;
        assert_eq!(f.due(Some(4)), Some(began + EVERY), "no answer again and again");
        f.bytes = 200_000;
        assert_eq!(f.due(Some(3)), Some(began + Duration::from_secs(200)));
        f.bytes = 1 << 40;
        assert_eq!(f.due(Some(3)), Some(began + EVERY_LONG));
        assert_eq!(Folder::default().due(None), None, "at once");
    }
}
