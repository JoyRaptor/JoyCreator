//! The receiving side: what is already held, writing to `.part`, placing files.

use std::{
    collections::{BTreeMap, HashMap},
    fs,
    io::{self, Read, Seek, Write},
    path::{Path, PathBuf},
    sync::{Arc, Weak, atomic::Ordering},
    time::{Duration, SystemTime},
};

use joyportal_contract::{
    DeviceId, Id,
    messages::{
        Fail, Failed, FileData, FileDone, FileEnd, FileFrom, FileKept, FileOffer, FileStart,
    },
};
use joyportal_link::Talk;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};

use super::{Direction, JobState, Offer, Options, Post, Progress, update};
use crate::{
    paths::{self, STAGING},
    store,
};

/// Unfinished transfers are dropped after this long without a sign of the sender.
const KEEP: Duration = Duration::from_secs(14 * 24 * 3600);
/// Room left free on the disk after a job.
const SPARE: u64 = 16 << 20;
const OPEN_MAX: usize = 16;
const AGAIN_MAX: u8 = 3;
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize)]
enum Stage {
    #[default]
    Open,
    Finished,
    Stopped,
}

/// An incoming transfer as kept on disk.
#[derive(Clone, Serialize, Deserialize)]
struct Record {
    peer: String,
    req: String,
    name: String,
    items: u32,
    bytes: u64,
    root: PathBuf,
    stage: Stage,
}

/// One line of the journal beside a record: the latest word about one item.
#[derive(Clone, Default, Serialize, Deserialize)]
struct Note {
    item: u32,
    /// The path as sent.
    path: Vec<String>,
    size: u64,
    changed_ms: u64,
    /// Where it was placed, relative to the root.
    saved: Option<String>,
    kept: bool,
    /// Times its fingerprint was wrong.
    again: u8,
    /// The free name the offered folder got here.
    top: Option<String>,
}

struct Part {
    file: fs::File,
    hasher: Sha256,
    at: u64,
}

struct Live {
    talk: Arc<Talk>,
    req: Id,
    record: Record,
    notes: BTreeMap<u32, Note>,
    parts: HashMap<u32, Part>,
    progress: Progress,
    /// Bytes counted in `progress.done`, per item.
    counted: HashMap<u32, u64>,
    kept: u32,
    sizes: u64,
}

pub(crate) struct Incoming {
    dir: PathBuf,
    options: Options,
    live: HashMap<(DeviceId, [u8; 16]), Live>,
}

fn key(peer: DeviceId, req: &str) -> String {
    format!("{}-{req}", store::hex(&peer.0[..8]))
}

fn staging(peer: DeviceId, r: &Record) -> PathBuf {
    r.root.join(STAGING).join(key(peer, &r.req))
}

fn peer_of(r: &Record) -> Option<DeviceId> {
    store::unhex(&r.peer).map(DeviceId)
}

fn discard_parts(r: &Record) {
    if let Some(peer) = peer_of(r) {
        let _ = fs::remove_dir_all(staging(peer, r));
    }
    // Only succeeds when no other job is using it.
    let _ = fs::remove_dir(r.root.join(STAGING));
}

fn journal(record_file: &Path, note: &Note) -> io::Result<()> {
    let mut f = fs::OpenOptions::new()
        .create(true)
        .append(true)
        .open(record_file.with_extension("log"))?;
    let mut line = serde_json::to_vec(note).map_err(io::Error::other)?;
    line.push(b'\n');
    f.write_all(&line)?;
    // "Kept" tells the sender the file is safe, so that word goes to the disk first.
    if note.kept {
        f.sync_data()?;
    }
    Ok(())
}

fn notes(record_file: &Path) -> BTreeMap<u32, Note> {
    fs::read_to_string(record_file.with_extension("log"))
        .unwrap_or_default()
        .lines()
        // A half-written last line after a crash is simply not there.
        .filter_map(|l| serde_json::from_str::<Note>(l).ok())
        .map(|n| (n.item, n))
        .collect()
}

fn remove_record(record_file: &Path) {
    let _ = fs::remove_file(record_file.with_extension("log"));
    let _ = fs::remove_file(record_file);
}

/// Hashes what is already in a part file.
fn hash_part(path: &Path) -> io::Result<(u64, Sha256)> {
    let mut file = fs::File::open(path)?;
    let mut hasher = Sha256::new();
    let mut buf = vec![0; 256 * 1024];
    let mut len = 0;
    loop {
        let n = file.read(&mut buf)?;
        if n == 0 {
            return Ok((len, hasher));
        }
        hasher.update(&buf[..n]);
        len += n as u64;
    }
}

/// The top folder's name here; asked for and written down when first needed.
fn top_name(root: &Path, offered: &str, notes: &BTreeMap<u32, Note>) -> io::Result<String> {
    match notes.values().find_map(|n| n.top.clone()) {
        Some(top) => Ok(top),
        None => paths::claim(root, offered, true),
    }
}

impl Incoming {
    pub(crate) fn load(options: Options) -> io::Result<Self> {
        let dir = options.state_dir.join("receive");
        fs::create_dir_all(&dir)?;
        for file in store::list(&dir) {
            let touched = [file.clone(), file.with_extension("log")]
                .iter()
                .filter_map(|p| fs::metadata(p).and_then(|m| m.modified()).ok())
                .max();
            if touched.is_some_and(|t| SystemTime::now().duration_since(t).is_ok_and(|a| a > KEEP))
            {
                if let Some(r) = store::load::<Record>(&file) {
                    discard_parts(&r);
                }
                remove_record(&file);
            }
        }
        Ok(Self {
            dir,
            options,
            live: HashMap::new(),
        })
    }

    pub(crate) fn set_dir(&mut self, dir: PathBuf) {
        self.options.receive_dir = dir;
    }

    fn file(&self, peer: DeviceId, req: &str) -> PathBuf {
        self.dir.join(format!("{}.json", key(peer, req)))
    }

    pub(crate) fn offer(&mut self, talk: &Arc<Talk>, m: FileOffer, post: &mut Post) {
        let (peer, req) = (talk.peer(), m.req);
        let hex = store::hex(&req.0);
        let file = self.file(peer, &hex);
        let old = store::load::<Record>(&file);
        match old.as_ref().map(|r| r.stage) {
            Some(Stage::Stopped) => {
                return post.say(
                    talk,
                    Failed {
                        req,
                        why: Fail::Stopped,
                    },
                );
            }
            Some(Stage::Finished) => return post.say(talk, FileDone { req }),
            _ => {}
        }
        self.live.remove(&(peer, req.0));
        let mut news = update(&req, peer, Direction::Incoming, JobState::Waiting);
        news.name = m.name.as_str().to_string();
        news.total = m.bytes;
        let offer = Offer {
            peer,
            name: news.name.clone(),
            items: m.items,
            bytes: m.bytes,
        };
        let refuse = if m.name.as_str().eq_ignore_ascii_case(STAGING) {
            Some((Fail::NotAllowed, "a reserved name"))
        } else if old.is_none() && !(self.options.accept)(&offer) {
            Some((Fail::Stopped, "declined"))
        } else {
            None
        };
        if let Some((why, text)) = refuse {
            news.state = JobState::Failed(text.into());
            post.tell(news);
            return post.say(talk, Failed { req, why });
        }
        let known = old.is_some();
        let record = old.unwrap_or_else(|| Record {
            peer: store::hex(&peer.0),
            req: hex,
            name: news.name.clone(),
            items: m.items,
            bytes: m.bytes,
            root: self.options.receive_dir.clone(),
            stage: Stage::Open,
        });
        let notes = if known { notes(&file) } else { BTreeMap::new() };
        let held: u64 = notes
            .values()
            .map(|n| {
                if n.kept {
                    n.size
                } else {
                    let part = staging(peer, &record).join(format!("{}.part", n.item));
                    fs::metadata(part).map_or(0, |m| m.len())
                }
            })
            .sum();
        let ready = fs::create_dir_all(&record.root)
            .and_then(|()| fs4::available_space(&record.root))
            .and_then(|free| {
                if m.bytes.saturating_sub(held).saturating_add(SPARE) > free {
                    return Err(io::Error::from(io::ErrorKind::StorageFull));
                }
                if !known {
                    store::save(&file, &record)?;
                }
                Ok(())
            });
        if let Err(e) = ready {
            let why = if e.kind() == io::ErrorKind::StorageFull {
                Fail::NoSpace
            } else {
                Fail::Unable
            };
            news.state = JobState::Failed(format!("cannot take it: {e}"));
            post.tell(news);
            return post.say(talk, Failed { req, why });
        }
        let kept = notes.values().filter(|n| n.kept).count() as u32;
        let sizes = notes.values().map(|n| n.size).sum();
        let mut live = Live {
            talk: talk.clone(),
            req,
            record,
            notes,
            parts: HashMap::new(),
            progress: Progress::new(news),
            counted: HashMap::new(),
            kept,
            sizes,
        };
        let done: Vec<(u32, u64)> = live
            .notes
            .values()
            .filter(|n| n.kept)
            .map(|n| (n.item, n.size))
            .collect();
        for (item, size) in done {
            live.count(item, size);
            live.progress.update.resumed_from += size;
        }
        self.live.insert((peer, req.0), live);
    }

    /// Runs `work` on the transfer this message belongs to, and ends it if that fails.
    fn on(
        &mut self,
        talk: &Arc<Talk>,
        req: Id,
        post: &mut Post,
        work: impl FnOnce(&mut Live, &Path, &mut Post) -> Result<(), (Fail, String)>,
    ) {
        let k = (talk.peer(), req.0);
        let file = self.file(talk.peer(), &store::hex(&req.0));
        // What still comes over an older connection does not count.
        let Some(live) = self.live.get_mut(&k).filter(|l| Arc::ptr_eq(&l.talk, talk)) else {
            return;
        };
        if let Err((why, text)) = work(live, &file, post) {
            live.progress.state(post, JobState::Failed(text));
            post.say(talk, Failed { req, why });
            if why != Fail::Busy {
                live.parts.clear();
                live.record.stage = Stage::Stopped;
                discard_parts(&live.record);
                let _ = store::save(&file, &live.record);
            }
            self.live.remove(&k);
            return;
        }
        if live.kept == live.record.items {
            live.finish(&file, post);
            self.live.remove(&k);
        }
    }

    pub(crate) fn start(&mut self, talk: &Arc<Talk>, m: FileStart, post: &mut Post) {
        self.on(talk, m.req, post, |live, file, post| {
            live.start(&m, file, post)
        });
    }

    pub(crate) fn data(&mut self, talk: &Arc<Talk>, m: FileData, post: &mut Post) {
        self.on(talk, m.req, post, |live, _, post| live.data(&m, post));
    }

    pub(crate) fn end(&mut self, talk: &Arc<Talk>, m: FileEnd, post: &mut Post) {
        self.on(talk, m.req, post, |live, file, post| {
            live.end(&m, file, post)
        });
    }

    pub(crate) fn carrying(&self) -> impl Iterator<Item = Weak<Talk>> {
        let moving = self.live.values().filter(|l| l.progress.lately());
        moving.map(|l| Arc::downgrade(&l.talk))
    }

    pub(crate) fn closed(&mut self, talk: &Arc<Talk>, post: &Post) {
        self.live.retain(|_, live| {
            if !Arc::ptr_eq(&live.talk, talk) {
                return true;
            }
            live.progress.state(post, JobState::Waiting);
            false
        });
    }

    pub(crate) fn not_allowed(&mut self, peer: DeviceId, post: &Post) {
        self.live.retain(|(who, _), live| {
            if *who != peer {
                return true;
            }
            live.progress
                .state(post, JobState::Failed("no longer allowed".into()));
            false
        });
    }

    /// Marks a transfer stopped and drops its parts. False when it was not open.
    fn stop(&mut self, peer: DeviceId, req: Id, post: &Post) -> bool {
        let file = self.file(peer, &store::hex(&req.0));
        let Some(mut record) = store::load::<Record>(&file).filter(|r| r.stage == Stage::Open)
        else {
            return false;
        };
        let live = self.live.remove(&(peer, req.0));
        let mut news = match live {
            // Dropping it closes the part files.
            Some(live) => live.progress.update.clone(),
            None => {
                let mut news = update(&req, peer, Direction::Incoming, JobState::Cancelled);
                news.name.clone_from(&record.name);
                news.total = record.bytes;
                news
            }
        };
        news.state = JobState::Cancelled;
        record.stage = Stage::Stopped;
        discard_parts(&record);
        let _ = store::save(&file, &record);
        post.tell(news);
        true
    }

    /// Our owner stops it.
    pub(crate) fn cancel(&mut self, req: Id, post: &mut Post) {
        let peers: Vec<DeviceId> = store::list(&self.dir)
            .iter()
            .filter_map(|f| store::load::<Record>(f))
            .filter(|r| r.req == store::hex(&req.0))
            .filter_map(|r| peer_of(&r))
            .collect();
        for peer in peers {
            let talk = self.live.get(&(peer, req.0)).map(|l| l.talk.clone());
            if self.stop(peer, req, post)
                && let Some(talk) = talk
            {
                post.say(
                    &talk,
                    Failed {
                        req,
                        why: Fail::Stopped,
                    },
                );
            }
        }
    }

    /// The sender stops it.
    pub(crate) fn cancelled(&mut self, peer: DeviceId, req: Id, post: &Post) {
        self.stop(peer, req, post);
    }

    pub(crate) fn forget(&mut self, peer: DeviceId) {
        self.live.retain(|(who, _), _| *who != peer);
        let who = store::hex(&peer.0);
        for file in store::list(&self.dir) {
            if let Some(r) = store::load::<Record>(&file).filter(|r| r.peer == who) {
                discard_parts(&r);
                remove_record(&file);
            }
        }
    }
}

type Outcome = Result<(), (Fail, String)>;

fn disk(e: io::Error) -> (Fail, String) {
    let why = if e.kind() == io::ErrorKind::StorageFull {
        Fail::NoSpace
    } else {
        Fail::Unable
    };
    (why, format!("cannot write: {e}"))
}

fn broken(what: &str) -> (Fail, String) {
    (Fail::Unable, what.to_string())
}

impl Live {
    fn count(&mut self, item: u32, have: u64) {
        let before = self.counted.insert(item, have).unwrap_or(0);
        let done = &mut self.progress.update.done;
        *done = done.saturating_sub(before) + have;
    }

    fn part_path(&self, item: u32) -> PathBuf {
        staging(self.talk.peer(), &self.record).join(format!("{item}.part"))
    }

    fn note(&mut self, record_file: &Path, note: Note) -> Outcome {
        journal(record_file, &note).map_err(disk)?;
        self.notes.insert(note.item, note);
        Ok(())
    }

    fn kept(&mut self, item: u32, size: u64, post: &mut Post) {
        self.count(item, size);
        let talk = self.talk.clone();
        let req = self.req;
        post.say(
            &talk,
            FileKept {
                req,
                item,
                ok: true,
            },
        );
        self.progress.moving(post);
    }

    fn start(&mut self, m: &FileStart, record_file: &Path, post: &mut Post) -> Outcome {
        let path: Vec<String> = m
            .path
            .names()
            .iter()
            .map(|n| n.as_str().to_string())
            .collect();
        if m.item >= self.record.items || path.first() != Some(&self.record.name) {
            return Err(broken("a file outside what was offered"));
        }
        let old = self.notes.get(&m.item).cloned();
        let was_open = self.parts.remove(&m.item).is_some();
        let same = old
            .as_ref()
            .is_some_and(|n| n.path == path && n.size == m.size && n.changed_ms == m.changed_ms);
        let mut note = match old {
            Some(n) if same => n,
            old => {
                if let Some(o) = &old {
                    if o.kept {
                        self.kept -= 1;
                        self.progress.update.resumed_from =
                            self.progress.update.resumed_from.saturating_sub(o.size);
                    }
                    let _ = fs::remove_file(self.part_path(m.item));
                    self.sizes -= o.size;
                }
                self.sizes = self.sizes.saturating_add(m.size);
                Note {
                    item: m.item,
                    path: path.clone(),
                    size: m.size,
                    changed_ms: m.changed_ms,
                    // A start again because the file changed under the sender counts too.
                    again: old.as_ref().map_or(0, |o| o.again + u8::from(was_open)),
                    top: old.and_then(|o| o.top),
                    ..Note::default()
                }
            }
        };
        if note.again > AGAIN_MAX {
            return Err((Fail::Changed, "the file never stayed still".into()));
        }
        // The free space was checked against what the offer said.
        if self.sizes > self.record.bytes.saturating_add(SPARE) {
            return Err(broken("more bytes than were offered"));
        }
        if note.kept {
            self.kept(m.item, m.size, post);
            return Ok(());
        }
        let root = self.record.root.clone();
        if (m.folder || path.len() > 1) && note.top.is_none() {
            note.top = Some(top_name(&root, &self.record.name, &self.notes).map_err(disk)?);
        }
        if m.folder {
            let local = local_path(&path, note.top.as_deref());
            paths::make_dirs(&root, &local).map_err(disk)?;
            note.kept = true;
            note.saved = Some(local.join("/"));
            self.note(record_file, note)?;
            self.kept += 1;
            self.kept(m.item, 0, post);
            return Ok(());
        }
        let part = self.part_path(m.item);
        // Stopped between taking a name and moving the part into it.
        if let Some(saved) = note.saved.clone() {
            let dest = root.join(&saved);
            let len = fs::metadata(&dest).map(|x| x.len()).ok();
            if !part.exists() && len == Some(m.size) {
                note.kept = true;
                self.note(record_file, note)?;
                self.kept += 1;
                self.progress.update.resumed_from += m.size;
                self.kept(m.item, m.size, post);
                return Ok(());
            }
            if part.exists() && len == Some(0) {
                let _ = fs::remove_file(dest);
            }
            note.saved = None;
        }
        if self.parts.len() >= OPEN_MAX {
            return Err((Fail::Busy, "too many files at once".into()));
        }
        let id = key(self.talk.peer(), &self.record.req);
        // Another job finishing may remove the empty parent in between: try again.
        paths::make_dirs(&root, &[STAGING, &id])
            .or_else(|_| paths::make_dirs(&root, &[STAGING, &id]))
            .map_err(disk)?;
        self.note(record_file, note)?;
        let (have, hasher) = match fs::metadata(&part) {
            Ok(x) if x.len() <= m.size => hash_part(&part).map_err(disk)?,
            _ => (0, Sha256::new()),
        };
        let mut file = fs::OpenOptions::new()
            .write(true)
            .create(true)
            .truncate(false)
            .open(&part)
            .map_err(disk)?;
        file.set_len(have).map_err(disk)?;
        file.seek(io::SeekFrom::Start(have)).map_err(disk)?;
        self.parts.insert(
            m.item,
            Part {
                file,
                hasher,
                at: have,
            },
        );
        self.count(m.item, have);
        self.progress.update.resumed_from += have;
        let talk = self.talk.clone();
        post.say(
            &talk,
            FileFrom {
                req: self.req,
                item: m.item,
                have,
            },
        );
        self.progress.moving(post);
        Ok(())
    }

    fn data(&mut self, m: &FileData, post: &mut Post) -> Outcome {
        let size = self.notes.get(&m.item).map_or(0, |n| n.size);
        let bytes = m.bytes.as_slice();
        let Some(part) = self.parts.get_mut(&m.item) else {
            return Err(broken("bytes for a file that was not started"));
        };
        if m.at != part.at || m.at + bytes.len() as u64 > size {
            return Err(broken("bytes that do not fit"));
        }
        part.file.write_all(bytes).map_err(disk)?;
        part.hasher.update(bytes);
        part.at += bytes.len() as u64;
        let at = part.at;
        post.counts
            .bytes_in
            .fetch_add(bytes.len() as u64, Ordering::Relaxed);
        self.count(m.item, at);
        self.progress.moving(post);
        Ok(())
    }

    fn end(&mut self, m: &FileEnd, record_file: &Path, post: &mut Post) -> Outcome {
        let Some(mut note) = self.notes.get(&m.item).cloned() else {
            return Err(broken("the end of a file that was not started"));
        };
        let Some(part) = self.parts.remove(&m.item) else {
            return Err(broken("the end of a file that was not started"));
        };
        let hash: [u8; 32] = part.hasher.finalize().into();
        if part.at != note.size || hash != m.hash {
            drop(part.file);
            let _ = fs::remove_file(self.part_path(m.item));
            note.again += 1;
            let again = note.again;
            self.note(record_file, note)?;
            self.count(m.item, 0);
            if again > AGAIN_MAX {
                return Err((Fail::Changed, "the file never stayed still".into()));
            }
            let talk = self.talk.clone();
            let req = self.req;
            post.say(
                &talk,
                FileKept {
                    req,
                    item: m.item,
                    ok: false,
                },
            );
            return Ok(());
        }
        part.file.sync_data().map_err(disk)?;
        if let Some(when) =
            SystemTime::UNIX_EPOCH.checked_add(Duration::from_millis(note.changed_ms))
        {
            let _ = part.file.set_modified(when);
        }
        drop(part.file);
        self.place(&mut note, record_file)?;
        let size = note.size;
        self.kept += 1;
        self.notes.insert(note.item, note);
        self.kept(m.item, size, post);
        Ok(())
    }

    /// Moves a checked part into place without ever replacing anything.
    fn place(&mut self, note: &mut Note, record_file: &Path) -> Outcome {
        let local = local_path(&note.path, note.top.as_deref());
        let (name, folders) = local.split_last().ok_or_else(|| broken("an empty path"))?;
        let dir = paths::make_dirs(&self.record.root, folders).map_err(disk)?;
        let free = paths::claim(&dir, name, false).map_err(disk)?;
        let saved: Vec<&str> = folders.iter().copied().chain([free.as_str()]).collect();
        note.saved = Some(saved.join("/"));
        journal(record_file, note).map_err(disk)?;
        // This replaces only the empty file that `claim` just made.
        fs::rename(self.part_path(note.item), dir.join(&free)).map_err(disk)?;
        note.kept = true;
        journal(record_file, note).map_err(disk)
    }

    fn finish(&mut self, record_file: &Path, post: &mut Post) {
        self.record.stage = Stage::Finished;
        discard_parts(&self.record);
        let _ = store::save(record_file, &self.record);
        let top = self
            .notes
            .values()
            .find_map(|n| n.top.clone())
            .or_else(|| self.notes.values().find_map(|n| n.saved.clone()));
        self.progress.update.saved = top.map(|t| self.record.root.join(t)).into_iter().collect();
        self.progress.update.done = self.progress.update.total;
        self.progress.state(post, JobState::Done);
        let talk = self.talk.clone();
        post.say(&talk, FileDone { req: self.req });
    }
}

fn local_path<'a>(path: &'a [String], top: Option<&'a str>) -> Vec<&'a str> {
    let mut local: Vec<&str> = path.iter().map(String::as_str).collect();
    if let (Some(first), Some(top)) = (local.first_mut(), top) {
        *first = top;
    }
    local
}
