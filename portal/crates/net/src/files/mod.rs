//! File jobs: what goes over the wire, the outgoing queue, and cancelling.

mod recv;
mod send;

use std::{
    collections::{BTreeMap, HashMap, HashSet},
    path::PathBuf,
    sync::{
        Arc, Mutex,
        atomic::{AtomicU64, Ordering},
    },
    time::{Duration, Instant},
};

use serde::{Deserialize, Serialize};
use tokio_util::sync::CancellationToken;

use crate::{Access, Error, Event, Inner, PeerId, conn, lock, store};

pub(crate) use recv::incoming;

/// Most files and folders in one job.
pub(crate) const MAX_ENTRIES: usize = 20_000;
/// Largest manifest or answer.
pub(crate) const MANIFEST_MAX: usize = 8 * 1024 * 1024;
/// Largest of the small frames that travel between file contents.
pub(crate) const NOTE_MAX: usize = 4096;
pub(crate) const PIECE: usize = 256 * 1024;

/// Which way a job goes.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Direction {
    /// Files coming to this device.
    Incoming,
    /// Files leaving this device.
    Outgoing,
}

/// Where a job stands.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum JobState {
    /// Waiting for the peer; it will start by itself.
    Waiting,
    /// Bytes are moving.
    Moving,
    /// Everything arrived and was checked.
    Done,
    /// It will not be tried again.
    Failed(String),
    /// One side cancelled.
    Cancelled,
}

/// News about one job. While moving, at most ten a second.
#[derive(Debug, Clone)]
pub struct JobUpdate {
    /// The job id, the same on both devices.
    pub job: String,
    /// The other device.
    pub peer: PeerId,
    /// Which way.
    pub direction: Direction,
    /// Where it stands.
    pub state: JobState,
    /// A short name for a person.
    pub name: String,
    /// Bytes the receiver has, including those from earlier attempts.
    pub done: u64,
    /// Bytes in the whole job.
    pub total: u64,
    /// Bytes the receiver already held when this attempt began.
    pub resumed_from: u64,
    /// When done, on the receiver: the files as they were saved.
    pub saved: Vec<PathBuf>,
    /// On the sender: what was left out (links, names another device cannot hold).
    pub skipped: Vec<String>,
}

impl JobUpdate {
    pub(crate) fn new(job: &str, peer: PeerId, direction: Direction, state: JobState) -> Self {
        Self {
            job: job.to_string(),
            peer,
            direction,
            state,
            name: String::new(),
            done: 0,
            total: 0,
            resumed_from: 0,
            saved: Vec::new(),
            skipped: Vec::new(),
        }
    }
}

/// One file in an offer.
#[derive(Debug, Clone)]
pub struct OfferedFile {
    /// Relative path, already checked.
    pub path: String,
    /// Size in bytes.
    pub size: u64,
}

/// What a peer wants to send, shown to the `accept` callback.
#[derive(Debug, Clone)]
pub struct Offer {
    /// Who is sending.
    pub peer: PeerId,
    /// The job id.
    pub job: String,
    /// The files.
    pub files: Vec<OfferedFile>,
    /// Their sizes added up.
    pub total: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub(crate) struct Entry {
    pub(crate) path: String,
    pub(crate) size: u64,
    /// Nanoseconds since 1970.
    pub(crate) modified: i64,
    /// BLAKE3, when an earlier attempt already worked it out.
    pub(crate) hash: Option<String>,
}

/// What the receiver already holds of one file.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub(crate) struct Have {
    pub(crate) offset: u64,
    /// BLAKE3 of those first `offset` bytes, so the sender can see they match.
    pub(crate) prefix: Option<String>,
    pub(crate) done: bool,
}

#[derive(Debug, Serialize, Deserialize)]
pub(crate) enum Msg {
    Offer {
        job: String,
        files: Vec<Entry>,
        dirs: Vec<String>,
    },
    Cancel {
        job: String,
    },
    Accept {
        have: Vec<Have>,
    },
    Reject {
        reason: String,
    },
    Begin {
        index: usize,
        offset: u64,
    },
    End {
        hash: String,
        changed: bool,
    },
    Result {
        index: usize,
        ok: bool,
    },
    Finished,
}

impl Msg {
    pub(crate) fn bytes(&self) -> Vec<u8> {
        serde_json::to_vec(self).unwrap_or_default()
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub(crate) struct Known {
    pub(crate) size: u64,
    pub(crate) modified: i64,
    pub(crate) hash: String,
}

/// An outgoing job as kept on disk.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub(crate) struct OutRecord {
    pub(crate) id: String,
    pub(crate) peer: PeerId,
    seq: u64,
    pub(crate) paths: Vec<PathBuf>,
    pub(crate) hashes: BTreeMap<String, Known>,
    /// The receiver has heard of this job, so a cancel must reach it.
    pub(crate) offered: bool,
    pub(crate) cancelled: bool,
}

pub(crate) struct OutJob {
    pub(crate) record: OutRecord,
    pub(crate) stop: CancellationToken,
}

#[derive(Default)]
pub(crate) struct Active {
    /// A person cancelled.
    pub(crate) cancel: CancellationToken,
    /// A newer attempt at the same job arrived.
    pub(crate) superseded: CancellationToken,
    /// Held by a disk thread while it works.
    pub(crate) disk: Arc<tokio::sync::Mutex<()>>,
}

/// A job from the receiving side: who sent it and its id.
type Key = (PeerId, String);

pub(crate) struct Files {
    pub(crate) out_dir: PathBuf,
    pub(crate) in_dir: PathBuf,
    pub(crate) out: Mutex<HashMap<String, OutJob>>,
    runners: Mutex<HashSet<PeerId>>,
    pub(crate) active: Mutex<HashMap<Key, Arc<Active>>>,
    /// Held while a job's record and staging folder are being worked on.
    pub(crate) turns: Mutex<HashMap<Key, Arc<tokio::sync::Mutex<()>>>>,
    seq: AtomicU64,
}

impl Files {
    pub(crate) fn load(state_dir: &std::path::Path) -> std::io::Result<Self> {
        let out_dir = state_dir.join("send");
        let in_dir = state_dir.join("receive");
        std::fs::create_dir_all(&out_dir)?;
        std::fs::create_dir_all(&in_dir)?;
        recv::expire(&in_dir);
        let out: HashMap<String, OutJob> = store::list(&out_dir)
            .iter()
            .filter_map(|p| store::load::<OutRecord>(p))
            .filter(|r| store::is_id(&r.id))
            .map(|record| {
                (
                    record.id.clone(),
                    OutJob {
                        record,
                        stop: CancellationToken::new(),
                    },
                )
            })
            .collect();
        let seq = out.values().map(|j| j.record.seq + 1).max().unwrap_or(0);
        Ok(Self {
            out_dir,
            in_dir,
            out: Mutex::new(out),
            runners: Mutex::default(),
            active: Mutex::default(),
            turns: Mutex::default(),
            seq: AtomicU64::new(seq),
        })
    }

    pub(crate) fn turn(&self, key: &Key) -> Arc<tokio::sync::Mutex<()>> {
        lock(&self.turns).entry(key.clone()).or_default().clone()
    }

    fn record_path(&self, id: &str) -> PathBuf {
        self.out_dir.join(format!("{id}.json"))
    }

    pub(crate) fn save_out(&self, record: &OutRecord) -> std::io::Result<()> {
        store::save(&self.record_path(&record.id), record)
    }

    /// Changes a queued job and writes it down, unless it is gone.
    pub(crate) fn update_out(&self, id: &str, change: impl FnOnce(&mut OutRecord)) {
        if let Some(job) = lock(&self.out).get_mut(id) {
            change(&mut job.record);
            let _ = self.save_out(&job.record);
        }
    }

    fn remove_out(&self, id: &str) {
        lock(&self.out).remove(id);
        let _ = std::fs::remove_file(self.record_path(id));
    }
}

/// Lets progress through at most ten times a second.
pub(crate) struct Progress {
    pub(crate) update: JobUpdate,
    last: Instant,
}

impl Progress {
    pub(crate) fn new(update: JobUpdate) -> Self {
        Self {
            update,
            last: Instant::now(),
        }
    }

    /// Tells the caller the job started moving.
    pub(crate) async fn begin(&mut self, inner: &Inner) {
        self.last = Instant::now();
        self.update.state = JobState::Moving;
        inner.emit(Event::Job(self.update.clone())).await;
    }

    pub(crate) fn add(&mut self, inner: &Inner, bytes: u64) -> bool {
        self.update.done += bytes;
        if self.last.elapsed() < Duration::from_millis(100) {
            return false;
        }
        self.last = Instant::now();
        // Dropped rather than queued if the caller is behind: a newer one follows.
        let _ = inner.events.try_send(Event::Job(self.update.clone()));
        true
    }

    pub(crate) async fn end(mut self, inner: &Inner, state: JobState) {
        self.update.state = state;
        inner.emit(Event::Job(self.update)).await;
    }
}

pub(crate) async fn queue(
    inner: &Arc<Inner>,
    peer: PeerId,
    paths: Vec<PathBuf>,
) -> Result<String, Error> {
    let paths = paths
        .into_iter()
        .map(std::path::absolute)
        .collect::<std::io::Result<Vec<_>>>()?;
    for p in &paths {
        std::fs::symlink_metadata(p)?;
    }
    let id = store::random_id()?;
    let record = OutRecord {
        id: id.clone(),
        peer,
        seq: inner.files.seq.fetch_add(1, Ordering::Relaxed),
        paths,
        hashes: BTreeMap::new(),
        offered: false,
        cancelled: false,
    };
    inner.files.save_out(&record)?;
    let mut update = JobUpdate::new(&id, peer, Direction::Outgoing, JobState::Waiting);
    update.name = send::job_name(&record.paths);
    inner.emit(Event::Job(update)).await;
    lock(&inner.files.out).insert(
        id.clone(),
        OutJob {
            record,
            stop: CancellationToken::new(),
        },
    );
    run(inner, peer);
    Ok(id)
}

pub(crate) fn restore(inner: &Arc<Inner>) {
    let peers: HashSet<PeerId> = lock(&inner.files.out)
        .values()
        .map(|j| j.record.peer)
        .collect();
    for peer in peers {
        run(inner, peer);
    }
}

fn next(inner: &Inner, peer: PeerId) -> Option<(OutRecord, CancellationToken)> {
    lock(&inner.files.out)
        .values()
        .filter(|j| j.record.peer == peer)
        .min_by_key(|j| j.record.seq)
        .map(|j| (j.record.clone(), j.stop.clone()))
}

/// Works through the jobs for one peer, one at a time.
fn run(inner: &Arc<Inner>, peer: PeerId) {
    if !lock(&inner.files.runners).insert(peer) {
        return;
    }
    let me = inner.clone();
    inner.tasks.spawn(async move {
        let mut pause = Duration::from_millis(500);
        while !me.stop.is_cancelled() {
            let job = {
                // Held together so a job queued right now is not missed.
                let mut runners = lock(&me.files.runners);
                let job = next(&me, peer);
                if job.is_none() {
                    runners.remove(&peer);
                    return;
                }
                job
            };
            let Some((record, stop)) = job else { return };
            let id = record.id.clone();
            let telling = record.cancelled;
            let mut live = conn::watch_live(&me, peer);
            let usable =
                live.wait_for(|l| l.as_ref().is_some_and(|l| l.conn.close_reason().is_none()));
            let conn = tokio::select! {
                r = usable => r.ok().and_then(|l| l.as_ref().map(|l| l.conn.clone())),
                // Already cancelled jobs still wait, to tell the receiver.
                () = stop.cancelled(), if !record.cancelled => continue,
                () = me.stop.cancelled() => return,
            };
            let Some(conn) = conn else { continue };

            let outcome = if record.cancelled {
                tokio::select! {
                    told = send::tell_cancel(&conn, &id) => match told {
                        Ok(()) => send::Outcome::Told,
                        Err(_) => send::Outcome::Again,
                    },
                    () = me.stop.cancelled() => return,
                }
            } else if me.access(peer) != Access::Trusted {
                let why = JobState::Failed("this device is not trusted".into());
                let update = JobUpdate::new(&id, peer, Direction::Outgoing, why);
                me.emit(Event::Job(update)).await;
                send::Outcome::Failed
            } else {
                send::attempt(&me, &conn, record, stop.clone()).await
            };
            if me.stop.is_cancelled() {
                return;
            }
            // A person's cancel wins over whatever the stream said while closing.
            if stop.is_cancelled()
                && !matches!(outcome, send::Outcome::Told)
                && lock(&me.files.out)
                    .get(&id)
                    .is_some_and(|j| j.record.cancelled)
            {
                continue;
            }
            match outcome {
                send::Outcome::Finished | send::Outcome::Told => {
                    me.files.remove_out(&id);
                    pause = Duration::from_millis(500);
                }
                send::Outcome::Failed | send::Outcome::PeerCancelled => me.files.remove_out(&id),
                send::Outcome::Cancelled => {}
                send::Outcome::Again => {
                    tokio::select! {
                        () = tokio::time::sleep(pause) => {}
                        () = stop.cancelled(), if !telling => {}
                        () = me.stop.cancelled() => return,
                    }
                    pause = (pause * 2).min(Duration::from_secs(10));
                }
            }
        }
    });
}

pub(crate) async fn cancel(inner: &Arc<Inner>, job: &str) {
    let outgoing = {
        let mut out = lock(&inner.files.out);
        match out.get_mut(job) {
            Some(j) if !j.record.cancelled => {
                j.record.cancelled = true;
                let _ = inner.files.save_out(&j.record);
                j.stop.cancel();
                Some((
                    j.record.peer,
                    j.record.offered,
                    send::job_name(&j.record.paths),
                ))
            }
            _ => None,
        }
    };
    if let Some((peer, offered, name)) = outgoing {
        if !offered {
            // The receiver never heard of it, so there is nobody to tell.
            inner.files.remove_out(job);
        }
        let mut update = JobUpdate::new(job, peer, Direction::Outgoing, JobState::Cancelled);
        update.name = name;
        inner.emit(Event::Job(update)).await;
        return;
    }
    recv::cancel(inner, job).await;
}

pub(crate) async fn cancel_peer(inner: &Arc<Inner>, peer: PeerId) {
    let ids: Vec<String> = lock(&inner.files.out)
        .values()
        .filter(|j| j.record.peer == peer)
        .map(|j| j.record.id.clone())
        .collect();
    for id in ids {
        cancel(inner, &id).await;
        inner.files.remove_out(&id);
    }
}
