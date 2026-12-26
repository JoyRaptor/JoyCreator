//! The receiving side: what is already held, writing to `.part`, placing files.

use std::{
    collections::{BTreeMap, HashMap, HashSet},
    fs,
    io::{self, Read, Seek, Write},
    path::{Path, PathBuf},
    sync::{Arc, atomic::Ordering},
    time::{Duration, SystemTime},
};

use iroh::endpoint::{RecvStream, SendStream};
use serde::{Deserialize, Serialize};
use tokio::sync::mpsc;

use super::{
    Active, Direction, Entry, Event, Have, JobState, JobUpdate, MANIFEST_MAX, MAX_ENTRIES, Msg,
    NOTE_MAX, Offer, OfferedFile, PIECE, Progress,
};
use crate::{
    Access, Inner, PeerId,
    conn::KIND_FILES,
    frame::{self, Fault, code},
    lock,
    paths::{self, STAGING},
    store,
};

/// Records and part files untouched this long are dropped.
const KEEP: Duration = Duration::from_secs(30 * 24 * 3600);
/// Room left free on the disk after a job.
const SPARE: u64 = 16 << 20;

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
struct Held {
    size: u64,
    modified: i64,
    hash: Option<String>,
    /// Number of the part file in the staging folder.
    part: u32,
    /// Where it was placed, relative to the root.
    saved: Option<String>,
    done: bool,
}

/// An incoming job as kept on disk.
#[derive(Debug, Clone, Serialize, Deserialize)]
struct Record {
    peer: PeerId,
    job: String,
    root: PathBuf,
    /// Top-level folders: the name sent and the free name it got here.
    tops: BTreeMap<String, String>,
    files: BTreeMap<String, Held>,
    next_part: u32,
    cancelled: bool,
}

/// One line of the journal beside a record: cheaper than rewriting it per file.
#[derive(Serialize, Deserialize)]
struct Placed {
    path: String,
    saved: String,
    done: bool,
}

fn key(peer: PeerId, job: &str) -> String {
    let who: String = peer.as_bytes()[..8]
        .iter()
        .map(|b| format!("{b:02x}"))
        .collect();
    format!("{who}-{job}")
}

fn record_path(dir: &Path, peer: PeerId, job: &str) -> PathBuf {
    dir.join(format!("{}.json", key(peer, job)))
}

fn staging(r: &Record) -> PathBuf {
    r.root.join(STAGING).join(key(r.peer, &r.job))
}

fn part_path(r: &Record, part: u32) -> PathBuf {
    staging(r).join(format!("{part}.part"))
}

fn load(path: &Path) -> Option<Record> {
    let mut r: Record = store::load(path)?;
    if let Ok(text) = fs::read_to_string(path.with_extension("log")) {
        for line in text.lines() {
            // A half-written last line after a crash is simply not there.
            let Ok(p) = serde_json::from_str::<Placed>(line) else {
                continue;
            };
            if let Some(h) = r.files.get_mut(&p.path) {
                h.saved = Some(p.saved);
                h.done = p.done;
            }
        }
    }
    Some(r)
}

fn save(path: &Path, r: &Record) -> io::Result<()> {
    store::save(path, r)?;
    let _ = fs::remove_file(path.with_extension("log"));
    Ok(())
}

fn journal(path: &Path, p: &Placed) -> io::Result<()> {
    let mut f = fs::OpenOptions::new()
        .create(true)
        .append(true)
        .open(path.with_extension("log"))?;
    let mut line = serde_json::to_vec(p).map_err(io::Error::other)?;
    line.push(b'\n');
    f.write_all(&line)
}

fn discard_parts(r: &Record) {
    let _ = fs::remove_dir_all(staging(r));
    // Only succeeds when no other job is using it.
    let _ = fs::remove_dir(r.root.join(STAGING));
}

pub(crate) fn expire(dir: &Path) {
    for path in store::list(dir) {
        let touched = [path.clone(), path.with_extension("log")]
            .iter()
            .filter_map(|p| fs::metadata(p).and_then(|m| m.modified()).ok())
            .max();
        let old =
            touched.is_some_and(|t| SystemTime::now().duration_since(t).is_ok_and(|a| a > KEEP));
        if old {
            if let Some(r) = load(&path) {
                discard_parts(&r);
            }
            let _ = fs::remove_file(path.with_extension("log"));
            let _ = fs::remove_file(path);
        }
    }
}

fn mark_cancelled(dir: &Path, peer: PeerId, job: &str, root: &Path) -> Option<Record> {
    let path = record_path(dir, peer, job);
    let mut r = load(&path).unwrap_or_else(|| Record {
        peer,
        job: job.to_string(),
        root: root.to_path_buf(),
        tops: BTreeMap::new(),
        files: BTreeMap::new(),
        next_part: 0,
        cancelled: false,
    });
    if r.cancelled {
        return None;
    }
    let finished = !r.files.is_empty() && r.files.values().all(|h| h.done);
    if finished {
        return None;
    }
    r.cancelled = true;
    let had_work = !r.files.is_empty();
    discard_parts(&r);
    let _ = save(&path, &r);
    had_work.then_some(r)
}

fn cancelled_update(peer: PeerId, job: &str, r: &Record) -> Event {
    let mut u = JobUpdate::new(job, peer, Direction::Incoming, JobState::Cancelled);
    u.name = r.files.keys().next().cloned().unwrap_or_default();
    u.total = r.files.values().map(|h| h.size).sum();
    Event::Job(u)
}

/// Cancels an incoming job from this side.
pub(crate) async fn cancel(inner: &Arc<Inner>, job: &str) {
    let running: Vec<Arc<Active>> = lock(&inner.files.active)
        .iter()
        .filter(|((_, j), _)| j == job)
        .map(|(_, a)| a.clone())
        .collect();
    if !running.is_empty() {
        // The handler cleans up and tells the sender.
        for a in running {
            a.cancel.cancel();
        }
        return;
    }
    if !store::is_id(job) {
        return;
    }
    for path in store::list(&inner.files.in_dir) {
        let Some(r) = load(&path).filter(|r| r.job == job) else {
            continue;
        };
        let turn = inner.files.turn(&(r.peer, r.job.clone()));
        let _turn = turn.lock().await;
        if let Some(r) = mark_cancelled(&inner.files.in_dir, r.peer, job, &r.root) {
            let event = cancelled_update(r.peer, job, &r);
            inner.emit(event).await;
        }
    }
}

/// A peer opened a file stream.
pub(crate) fn incoming(
    inner: &Arc<Inner>,
    peer: PeerId,
    mut send: SendStream,
    mut recv: RecvStream,
) {
    let me = inner.clone();
    inner.tasks.spawn(async move {
        let _ = send.set_priority(-100);
        let refuse = |send: &mut SendStream, recv: &mut RecvStream| {
            let _ = send.reset(code(frame::REFUSED));
            let _ = recv.stop(code(frame::REFUSED));
        };
        if me.access(peer) != Access::Trusted {
            refuse(&mut send, &mut recv);
            return;
        }
        let first = async {
            let mut kind = [0u8; 1];
            recv.read_exact(&mut kind).await.ok()?;
            if kind[0] != KIND_FILES {
                return None;
            }
            let body = frame::read_frame(&mut recv, MANIFEST_MAX).await.ok()??;
            serde_json::from_slice::<Msg>(&body).ok()
        };
        let msg = tokio::select! {
            m = tokio::time::timeout(Duration::from_secs(30), first) => m.ok().flatten(),
            () = me.stop.cancelled() => return,
        };
        match msg {
            Some(Msg::Cancel { job }) if store::is_id(&job) => {
                told_cancel(&me, peer, &job).await;
                let _ = frame::write_frame(&mut send, &Msg::Finished.bytes()).await;
                let _ = send.finish();
            }
            Some(Msg::Offer { job, files, dirs }) if store::is_id(&job) => {
                offered(&me, peer, job, files, dirs, send, recv).await;
            }
            _ => {
                let _ = send.reset(code(frame::BAD));
                let _ = recv.stop(code(frame::BAD));
            }
        }
    });
}

async fn told_cancel(inner: &Arc<Inner>, peer: PeerId, job: &str) {
    let k = (peer, job.to_string());
    let running = lock(&inner.files.active).get(&k).cloned();
    if let Some(a) = running {
        a.cancel.cancel();
    }
    let turn = inner.files.turn(&k);
    let _turn = turn.lock().await;
    let root = lock(&inner.receive_dir).clone();
    if let Some(r) = mark_cancelled(&inner.files.in_dir, peer, job, &root) {
        inner.emit(cancelled_update(peer, job, &r)).await;
    }
}

/// Refuses anything that could write outside the receive folder or swamp us.
fn check_offer(files: &[Entry], dirs: &[String]) -> Result<u64, &'static str> {
    if files.len() + dirs.len() > MAX_ENTRIES {
        return Err("too many files");
    }
    for d in dirs {
        paths::check_relative(d)?;
    }
    // Names are compared as Windows would. The sets borrow, so a deep tree in a
    // hostile list costs no more memory than the list itself.
    let lower_dirs: Vec<String> = dirs.iter().map(|d| d.to_lowercase()).collect();
    let lower_files: Vec<String> = files.iter().map(|f| f.path.to_lowercase()).collect();
    let mut folders: HashSet<&str> = lower_dirs.iter().map(String::as_str).collect();
    let mut seen = HashSet::new();
    let mut total = 0u64;
    for f in files {
        paths::check_relative(&f.path)?;
        if !seen.insert(f.path.as_str()) {
            return Err("the same file twice");
        }
        total = total
            .checked_add(f.size)
            .filter(|t| *t <= i64::MAX as u64)
            .ok_or("impossible size")?;
    }
    for lower in &lower_files {
        folders.extend(lower.match_indices('/').map(|(i, _)| &lower[..i]));
    }
    if lower_files.iter().any(|f| folders.contains(f.as_str())) {
        return Err("a name is both a file and a folder");
    }
    Ok(total)
}

struct Plan {
    record: Record,
    have: Vec<Have>,
    /// The running hash of each partly held file.
    hashers: HashMap<usize, blake3::Hasher>,
}

fn hash_file(path: &Path, stop: &Active) -> io::Result<(u64, blake3::Hasher)> {
    let mut file = fs::File::open(path)?;
    let mut hasher = blake3::Hasher::new();
    let mut buf = vec![0u8; PIECE];
    let mut len = 0;
    loop {
        if stop.cancel.is_cancelled() || stop.superseded.is_cancelled() {
            return Err(io::Error::other("cancelled"));
        }
        let n = file.read(&mut buf)?;
        if n == 0 {
            return Ok((len, hasher));
        }
        hasher.update(&buf[..n]);
        len += n as u64;
    }
}

/// Works out what is already held and prepares folders. Blocking.
fn prepare(
    mut r: Record,
    path: &Path,
    files: &[Entry],
    dirs: &[String],
    stop: &Active,
) -> Result<Plan, String> {
    let io_err = |e: io::Error| format!("cannot write here: {e}");
    fs::create_dir_all(&r.root).map_err(io_err)?;

    // Each new top-level folder gets a name nothing else has.
    let folder_tops = dirs
        .iter()
        .map(String::as_str)
        .chain(
            files
                .iter()
                .filter_map(|f| f.path.contains('/').then_some(f.path.as_str())),
        )
        .map(|p| p.split('/').next().unwrap_or(p));
    for top in folder_tops {
        if !r.tops.contains_key(top) {
            let free = paths::claim(&r.root, top, true).map_err(io_err)?;
            r.tops.insert(top.to_string(), free);
        }
    }

    let mut have = Vec::with_capacity(files.len());
    let mut hashers = HashMap::new();
    let mut needed = 0u64;
    for (index, f) in files.iter().enumerate() {
        let same = r.files.get(&f.path).is_some_and(|h| {
            h.size == f.size
                && h.modified == f.modified
                && (h.hash.is_none() || f.hash.is_none() || h.hash == f.hash)
        });
        if !same {
            if let Some(old) = r.files.get(&f.path) {
                let _ = fs::remove_file(part_path(&r, old.part));
            }
            let held = Held {
                size: f.size,
                modified: f.modified,
                hash: f.hash.clone(),
                part: r.next_part,
                saved: None,
                done: false,
            };
            r.next_part += 1;
            r.files.insert(f.path.clone(), held);
        }
        let part_no = r.files[&f.path].part;
        let part = part_path(&r, part_no);
        let root = r.root.clone();
        let mut h = Have::default();
        if let Some(held) = r.files.get_mut(&f.path) {
            if f.hash.is_some() {
                held.hash.clone_from(&f.hash);
            }
            // Stopped between taking a name and moving the part into it.
            if let (false, Some(saved)) = (held.done, held.saved.clone()) {
                let dest = root.join(&saved);
                let len = fs::metadata(&dest).map(|m| m.len()).ok();
                if !part.exists() && len == Some(f.size) {
                    held.done = true;
                } else {
                    if part.exists() && len == Some(0) {
                        let _ = fs::remove_file(&dest);
                    }
                    held.saved = None;
                }
            }
            h.done = held.done;
        }
        if !h.done {
            match fs::metadata(&part) {
                Ok(m) if m.len() > 0 && m.len() <= f.size => {
                    let (len, hasher) = hash_file(&part, stop).map_err(io_err)?;
                    h.offset = len;
                    h.prefix = Some(hasher.finalize().to_hex().to_string());
                    hashers.insert(index, hasher);
                }
                _ => {}
            }
            needed = needed.saturating_add(f.size - h.offset);
        }
        have.push(h);
    }
    let free = fs4::available_space(&r.root).map_err(io_err)?;
    if needed.saturating_add(SPARE) > free {
        return Err(format!(
            "not enough space: {needed} bytes needed, {free} free"
        ));
    }
    for d in dirs {
        let parts = placed_parts(&r, d);
        let parts: Vec<&str> = parts.iter().map(String::as_str).collect();
        paths::make_dirs(&r.root, &parts).map_err(io_err)?;
    }
    // Another job finishing may remove the empty parent in between: try again.
    let id = key(r.peer, &r.job);
    paths::make_dirs(&r.root, &[STAGING, &id])
        .or_else(|_| paths::make_dirs(&r.root, &[STAGING, &id]))
        .map_err(io_err)?;
    save(path, &r).map_err(io_err)?;
    Ok(Plan {
        record: r,
        have,
        hashers,
    })
}

/// The path as it will be here, with the top folder's local name.
fn placed_parts(r: &Record, path: &str) -> Vec<String> {
    let mut parts: Vec<String> = path.split('/').map(str::to_string).collect();
    if let Some(first) = parts.first_mut()
        && let Some(local) = r.tops.get(first.as_str())
    {
        first.clone_from(local);
    }
    parts
}

/// Moves a checked part into place without ever replacing anything. Blocking.
fn place(r: &Record, record_file: &Path, path: &str) -> io::Result<String> {
    let held = &r.files[path];
    let parts = placed_parts(r, path);
    let (name, folders) = parts
        .split_last()
        .ok_or_else(|| io::Error::other("empty path"))?;
    let folders: Vec<&str> = folders.iter().map(String::as_str).collect();
    let dir = paths::make_dirs(&r.root, &folders)?;
    let free = paths::claim(&dir, name, false)?;
    let saved = folders
        .iter()
        .copied()
        .chain([free.as_str()])
        .collect::<Vec<_>>()
        .join("/");
    let mut note = Placed {
        path: path.to_string(),
        saved,
        done: false,
    };
    journal(record_file, &note)?;
    let part = part_path(r, held.part);
    if let Ok(modified) = u64::try_from(held.modified) {
        let when = SystemTime::UNIX_EPOCH + Duration::from_nanos(modified);
        let _ = fs::OpenOptions::new()
            .write(true)
            .open(&part)
            .and_then(|f| f.set_modified(when));
    }
    // This replaces only the empty file that `claim` just made.
    fs::rename(&part, dir.join(&free))?;
    note.done = true;
    journal(record_file, &note)?;
    Ok(note.saved)
}

enum End {
    Done,
    /// Some files did not match; the sender will offer again.
    Incomplete,
    Fault(Fault),
    Failed(String),
}

impl From<Fault> for End {
    fn from(f: Fault) -> Self {
        End::Fault(f)
    }
}

async fn offered(
    inner: &Arc<Inner>,
    peer: PeerId,
    job: String,
    files: Vec<Entry>,
    dirs: Vec<String>,
    mut send: SendStream,
    mut recv: RecvStream,
) {
    async fn reject(send: &mut SendStream, reason: String) {
        let _ = frame::write_frame(send, &Msg::Reject { reason }.bytes()).await;
        let _ = send.finish();
    }
    let total = match check_offer(&files, &dirs) {
        Ok(t) => t,
        Err(why) => return reject(&mut send, format!("unacceptable list of files: {why}")).await,
    };

    // Only one handler per job: push out an older one and wait for it to leave.
    let k = (peer, job.clone());
    let active = Arc::new(Active::default());
    if let Some(old) = lock(&inner.files.active).insert(k.clone(), active.clone()) {
        old.superseded.cancel();
    }
    let turn = inner.files.turn(&k);
    let _turn = turn.lock().await;
    let leave = || {
        let mut map = lock(&inner.files.active);
        if map.get(&k).is_some_and(|a| Arc::ptr_eq(a, &active)) {
            map.remove(&k);
        }
    };

    let record_file = record_path(&inner.files.in_dir, peer, &job);
    let record = load(&record_file);
    if record.as_ref().is_some_and(|r| r.cancelled) {
        let _ = send.reset(code(frame::CANCEL));
        let _ = recv.stop(code(frame::CANCEL));
        return leave();
    }
    let known = record.is_some();
    let offer = Offer {
        peer,
        job: job.clone(),
        files: files
            .iter()
            .map(|f| OfferedFile {
                path: f.path.clone(),
                size: f.size,
            })
            .collect(),
        total,
    };
    if !known && !(inner.options.accept)(&offer) {
        reject(&mut send, "declined".into()).await;
        return leave();
    }
    let record = record.unwrap_or_else(|| Record {
        peer,
        job: job.clone(),
        root: lock(&inner.receive_dir).clone(),
        tops: BTreeMap::new(),
        files: BTreeMap::new(),
        next_part: 0,
        cancelled: false,
    });

    let mut update = JobUpdate::new(&job, peer, Direction::Incoming, JobState::Waiting);
    update.name = files.first().map_or_else(
        || dirs.first().cloned().unwrap_or_default(),
        |f| f.path.split('/').next().unwrap_or_default().to_string(),
    );
    update.total = total;
    let mut progress = Progress::new(update);

    let result = tokio::select! {
        r = receive(inner, peer, record, &record_file, files, dirs, &active, &mut send, &mut recv, &mut progress) => r,
        () = active.cancel.cancelled() => Err(End::Fault(Fault::Cancelled)),
        () = active.superseded.cancelled() => Err(End::Fault(Fault::Lost("replaced".into()))),
        () = inner.stop.cancelled() => Err(End::Fault(Fault::Lost("shutting down".into()))),
    };
    let result = match result {
        Ok(()) => End::Done,
        Err(e) => e,
    };
    let by_person = active.cancel.is_cancelled();
    // A stopped transfer may leave the disk thread writing its last pieces.
    drop(active.disk.lock().await);
    match result {
        End::Done => {
            let _ = send.finish();
            // Wait for the sender to have the last word before letting go.
            let _ = tokio::time::timeout(Duration::from_secs(10), send.stopped()).await;
            progress.end(inner, JobState::Done).await;
        }
        End::Fault(Fault::Cancelled) => {
            let _ = send.reset(code(frame::CANCEL));
            let _ = recv.stop(code(frame::CANCEL));
            let root = lock(&inner.receive_dir).clone();
            mark_cancelled(&inner.files.in_dir, peer, &job, &root);
            progress.end(inner, JobState::Cancelled).await;
        }
        _ if by_person => {
            let _ = send.reset(code(frame::CANCEL));
            let _ = recv.stop(code(frame::CANCEL));
            let root = lock(&inner.receive_dir).clone();
            mark_cancelled(&inner.files.in_dir, peer, &job, &root);
            progress.end(inner, JobState::Cancelled).await;
        }
        End::Fault(Fault::Refused) => {
            let _ = send.reset(code(frame::REFUSED));
            let _ = recv.stop(code(frame::REFUSED));
            progress
                .end(inner, JobState::Failed("no longer trusted".into()))
                .await;
        }
        End::Failed(why) => {
            reject(&mut send, why.clone()).await;
            progress.end(inner, JobState::Failed(why)).await;
        }
        End::Incomplete => {
            let _ = send.finish();
            let _ = tokio::time::timeout(Duration::from_secs(10), send.stopped()).await;
            progress.end(inner, JobState::Waiting).await;
        }
        End::Fault(Fault::Bad(why)) => {
            let _ = send.reset(code(frame::BAD));
            let _ = recv.stop(code(frame::BAD));
            progress.end(inner, JobState::Failed(why)).await;
        }
        End::Fault(Fault::Lost(_)) => {
            if !inner.stop.is_cancelled() && !active.superseded.is_cancelled() {
                progress.end(inner, JobState::Waiting).await;
            }
        }
    }
    leave();
}

async fn read_msg(recv: &mut RecvStream) -> Result<Msg, Fault> {
    let body = frame::read_frame(recv, NOTE_MAX)
        .await?
        .ok_or_else(|| Fault::Lost("stream closed".into()))?;
    serde_json::from_slice(&body).map_err(|_| Fault::Bad("unreadable message".into()))
}

#[allow(clippy::too_many_arguments)]
async fn receive(
    inner: &Arc<Inner>,
    peer: PeerId,
    record: Record,
    record_file: &Path,
    files: Vec<Entry>,
    dirs: Vec<String>,
    active: &Arc<Active>,
    send: &mut SendStream,
    recv: &mut RecvStream,
    progress: &mut Progress,
) -> Result<(), End> {
    let files = Arc::new(files);
    let (f, path, stop) = (files.clone(), record_file.to_path_buf(), active.clone());
    let busy = active.disk.clone().lock_owned().await;
    let Plan {
        mut record,
        have,
        mut hashers,
    } = inner
        .tasks
        .spawn_blocking(move || {
            let _busy = busy;
            prepare(record, &path, &f, &dirs, &stop)
        })
        .await
        .map_err(|e| End::Failed(e.to_string()))?
        .map_err(End::Failed)?;

    let held: u64 = files
        .iter()
        .zip(&have)
        .map(|(f, h)| if h.done { f.size } else { h.offset })
        .sum();
    progress.update.done = held;
    progress.update.resumed_from = held;
    frame::write_frame(send, &Msg::Accept { have: have.clone() }.bytes()).await?;
    progress.begin(inner).await;

    let mut all_good = true;
    for (index, entry) in files.iter().enumerate() {
        if have[index].done {
            continue;
        }
        if inner.access(peer) != Access::Trusted {
            return Err(End::Fault(Fault::Refused));
        }
        let offset = match read_msg(recv).await? {
            Msg::Begin { index: i, offset }
                if i == index && (offset == 0 || offset == have[index].offset) =>
            {
                offset
            }
            _ => return Err(End::Fault(Fault::Bad("unexpected message".into()))),
        };
        let hasher = if offset > 0 {
            hashers.remove(&index).unwrap_or_default()
        } else {
            progress.update.done -= have[index].offset;
            progress.update.resumed_from -= have[index].offset;
            blake3::Hasher::new()
        };
        let part = part_path(&record, record.files[&entry.path].part);
        let busy = active.disk.clone().lock_owned().await;
        let got = write_part(
            inner, peer, recv, &part, offset, entry.size, hasher, busy, progress,
        )
        .await?;
        let (hash, changed) = match read_msg(recv).await? {
            Msg::End { hash, changed } => (hash, changed),
            _ => return Err(End::Fault(Fault::Bad("unexpected message".into()))),
        };
        let ok = !changed && hash == got;
        if ok {
            let (r, rf, p) = (
                record.clone_for(&entry.path),
                record_file.to_path_buf(),
                entry.path.clone(),
            );
            let busy = active.disk.clone().lock_owned().await;
            let saved = inner
                .tasks
                .spawn_blocking(move || {
                    let _busy = busy;
                    place(&r, &rf, &p)
                })
                .await
                .map_err(|e| End::Failed(e.to_string()))?
                .map_err(|e| End::Failed(format!("cannot save {}: {e}", entry.path)))?;
            if let Some(h) = record.files.get_mut(&entry.path) {
                h.saved = Some(saved);
                h.done = true;
            }
        } else {
            all_good = false;
            let _ = fs::remove_file(&part);
        }
        frame::write_frame(send, &Msg::Result { index, ok }.bytes()).await?;
    }
    if all_good {
        discard_parts(&record);
        progress.update.saved = files
            .iter()
            .filter_map(|f| record.files.get(&f.path)?.saved.as_ref())
            .map(|s| s.split('/').fold(record.root.clone(), |p, c| p.join(c)))
            .collect();
    }
    frame::write_frame(send, &Msg::Finished.bytes()).await?;
    if all_good {
        Ok(())
    } else {
        Err(End::Incomplete)
    }
}

impl Record {
    /// A copy holding only the one file, to hand to a blocking thread cheaply.
    fn clone_for(&self, path: &str) -> Record {
        Record {
            peer: self.peer,
            job: self.job.clone(),
            root: self.root.clone(),
            tops: self.tops.clone(),
            files: self
                .files
                .get_key_value(path)
                .map(|(k, v)| (k.clone(), v.clone()))
                .into_iter()
                .collect(),
            next_part: self.next_part,
            cancelled: self.cancelled,
        }
    }
}

/// Streams one file into its part on a disk thread and returns the whole hash.
#[allow(clippy::too_many_arguments)]
async fn write_part(
    inner: &Arc<Inner>,
    peer: PeerId,
    recv: &mut RecvStream,
    part: &Path,
    offset: u64,
    size: u64,
    mut hasher: blake3::Hasher,
    busy: tokio::sync::OwnedMutexGuard<()>,
    progress: &mut Progress,
) -> Result<String, End> {
    let (tx, mut rx) = mpsc::channel::<Vec<u8>>(8);
    let path = part.to_path_buf();
    // Tracked, so shutting down waits for the last write.
    let disk = inner.tasks.spawn_blocking(move || -> io::Result<String> {
        let _busy = busy;
        let mut file = fs::OpenOptions::new()
            .write(true)
            .create(true)
            .truncate(false)
            .open(path)?;
        file.set_len(offset)?;
        file.seek(io::SeekFrom::Start(offset))?;
        while let Some(piece) = rx.blocking_recv() {
            file.write_all(&piece)?;
            hasher.update(&piece);
        }
        file.sync_data()?;
        Ok(hasher.finalize().to_hex().to_string())
    });
    let mut left = size - offset;
    let mut piece = Vec::with_capacity(PIECE);
    let mut buf = vec![0u8; 64 * 1024];
    let mut fault = None;
    while left > 0 {
        let want = buf.len().min(usize::try_from(left).unwrap_or(usize::MAX));
        match recv.read(&mut buf[..want]).await {
            Ok(Some(n)) => {
                left -= n as u64;
                piece.extend_from_slice(&buf[..n]);
                inner.file_bytes_in.fetch_add(n as u64, Ordering::Relaxed);
                if progress.add(inner, n as u64) && inner.access(peer) != Access::Trusted {
                    fault = Some(Fault::Refused);
                    break;
                }
                if (piece.len() >= PIECE || left == 0)
                    && tx
                        .send(std::mem::replace(&mut piece, Vec::with_capacity(PIECE)))
                        .await
                        .is_err()
                {
                    break;
                }
            }
            Ok(None) => fault = Some(Fault::Lost("stream ended early".into())),
            Err(e) => fault = Some(e.into()),
        }
        if fault.is_some() {
            break;
        }
    }
    // Keep what did arrive: it is where the next attempt starts.
    if !piece.is_empty() {
        let _ = tx.send(piece).await;
    }
    drop(tx);
    let hash = disk
        .await
        .map_err(|e| End::Failed(e.to_string()))?
        .map_err(|e| End::Failed(format!("cannot write: {e}")))?;
    match fault {
        Some(f) => Err(End::Fault(f)),
        None => Ok(hash),
    }
}
