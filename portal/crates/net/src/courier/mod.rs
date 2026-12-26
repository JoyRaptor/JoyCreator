//! Files over the contract's file messages: `CONTRACT.md` chapter 8.
//!
//! The caller runs `Talk` and hands over what concerns files. One thread here does the disk work.

mod recv;
mod send;

use std::{
    collections::{HashMap, VecDeque},
    path::PathBuf,
    sync::{
        Arc, Mutex, Weak,
        atomic::{AtomicBool, AtomicU64, AtomicUsize, Ordering},
        mpsc,
    },
    thread,
    time::{Duration, Instant},
};

use joyportal_contract::{Allowed, DeviceId, Id, Kind, Message, Right, Rights, messages::Refused};
use joyportal_link::{LinkError, SendError, Talk, lock};

use crate::store;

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
    /// Waiting for the device; it will go on by itself.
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
    /// The transfer's `req` in hex, the same on both devices.
    pub job: String,
    /// The other device.
    pub peer: DeviceId,
    /// Which way.
    pub direction: Direction,
    /// Where it stands.
    pub state: JobState,
    /// The file or folder offered.
    pub name: String,
    /// Bytes the receiver has, as far as known.
    pub done: u64,
    /// Bytes in the whole job.
    pub total: u64,
    /// Of `done`, what the receiver already held when this connection took the job up.
    pub resumed_from: u64,
    /// When done, on the receiver: where the file or folder is.
    pub saved: Vec<PathBuf>,
    /// On the sender: what was left out (links, unreadable or too deep).
    pub skipped: Vec<String>,
    /// On the sender: what travels under another name, because not every device can hold its own.
    pub renamed: Vec<String>,
}

/// What a device wants to send, shown to the `accept` callback.
#[derive(Debug, Clone)]
pub struct Offer {
    /// Who is sending.
    pub peer: DeviceId,
    /// The file or folder name.
    pub name: String,
    /// How many files and folders.
    pub items: u32,
    /// All bytes together.
    pub bytes: u64,
}

/// Where the courier keeps and puts things.
#[derive(Clone)]
pub struct Options {
    /// The outgoing queue and the resume records.
    pub state_dir: PathBuf,
    /// Where received files land.
    pub receive_dir: PathBuf,
    /// Says whether to take an offer. The door has already checked the right.
    pub accept: Arc<dyn Fn(&Offer) -> bool + Send + Sync>,
    /// Set while the disk thread is behind. Give it to [`crate::IrohNetwork::add_gate`]: then
    /// handing over never waits, and only the files lane is held back. Without it, `heard` waits.
    pub full: Option<Arc<AtomicBool>>,
}

/// Messages waiting for the disk thread at which the gate shuts.
const BEHIND: usize = 64;

/// How far the disk thread is behind.
#[derive(Default)]
struct Backlog {
    waiting: AtomicUsize,
    full: Arc<AtomicBool>,
}

impl Backlog {
    fn look(&self, waiting: usize) {
        self.full.store(waiting >= BEHIND, Ordering::SeqCst);
    }
}

impl Options {
    /// Takes every offer the door lets through.
    pub fn new(state_dir: impl Into<PathBuf>, receive_dir: impl Into<PathBuf>) -> Self {
        Self {
            state_dir: state_dir.into(),
            receive_dir: receive_dir.into(),
            accept: Arc::new(|_| true),
            full: None,
        }
    }
}

/// File bytes moved since the courier started.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub struct CourierStats {
    /// File content received.
    pub bytes_in: u64,
    /// File content sent.
    pub bytes_out: u64,
}

#[derive(Default)]
pub(crate) struct Counts {
    pub(crate) bytes_in: AtomicU64,
    pub(crate) bytes_out: AtomicU64,
}

enum Cmd {
    Ready(Arc<Talk>),
    Heard(Arc<Talk>, Box<Allowed>),
    Closed(Arc<Talk>),
    Lost(Arc<Talk>, Rights),
    Send(
        DeviceId,
        Vec<PathBuf>,
        mpsc::Sender<Result<Vec<String>, String>>,
    ),
    Cancel(String),
    Forget(DeviceId),
    ReceiveDir(PathBuf),
    Stop,
}

/// What every part of the worker thread needs.
pub(crate) struct Post {
    events: mpsc::Sender<JobUpdate>,
    /// Answers that found their lane full, or wait their turn behind one that did.
    outbox: VecDeque<(Arc<Talk>, Message)>,
    pub(crate) counts: Arc<Counts>,
}

impl Post {
    pub(crate) fn tell(&self, update: JobUpdate) {
        let _ = self.events.send(update);
    }

    pub(crate) fn say(&mut self, talk: &Arc<Talk>, message: impl Into<Message>) {
        self.outbox.push_back((talk.clone(), message.into()));
        self.flush();
    }

    fn flush(&mut self) {
        while let Some((talk, message)) = self.outbox.front() {
            if talk.send(message) == Err(SendError::Link(LinkError::Full)) {
                return;
            }
            // Sent, or never can be: the other side asks again on a new connection.
            self.outbox.pop_front();
        }
    }
}

/// A connection that carried a file this recently is still at work.
const LATELY: Duration = Duration::from_secs(3);

/// Lets progress through at most ten times a second.
pub(crate) struct Progress {
    pub(crate) update: JobUpdate,
    last: Instant,
    begun: bool,
}

impl Progress {
    pub(crate) fn new(update: JobUpdate) -> Self {
        Self {
            update,
            last: Instant::now(),
            begun: false,
        }
    }

    pub(crate) fn moving(&mut self, post: &Post) {
        if self.begun && self.last.elapsed() < Duration::from_millis(100) {
            return;
        }
        self.begun = true;
        self.last = Instant::now();
        self.update.state = JobState::Moving;
        post.tell(self.update.clone());
    }

    /// Whether bytes moved a moment ago.
    pub(crate) fn lately(&self) -> bool {
        self.begun && self.last.elapsed() < LATELY
    }

    pub(crate) fn state(&mut self, post: &Post, state: JobState) {
        self.update.state = state;
        post.tell(self.update.clone());
    }
}

pub(crate) fn update(job: &Id, peer: DeviceId, direction: Direction, state: JobState) -> JobUpdate {
    JobUpdate {
        job: store::hex(&job.0),
        peer,
        direction,
        state,
        name: String::new(),
        done: 0,
        total: 0,
        resumed_from: 0,
        saved: Vec::new(),
        skipped: Vec::new(),
        renamed: Vec::new(),
    }
}

/// The disk side of sending and receiving files.
pub struct Courier {
    commands: mpsc::SyncSender<Cmd>,
    thread: Mutex<Option<thread::JoinHandle<()>>>,
    /// Devices with queued work.
    waiting: Arc<Mutex<Vec<DeviceId>>>,
    counts: Arc<Counts>,
    backlog: Arc<Backlog>,
    /// The connections files are moving over.
    carrying: Arc<Mutex<Vec<Weak<Talk>>>>,
}

impl Courier {
    /// Loads the queue and starts the disk thread. The receiver gets every job's news.
    pub fn start(options: Options) -> std::io::Result<(Courier, mpsc::Receiver<JobUpdate>)> {
        std::fs::create_dir_all(&options.receive_dir)?;
        let (events, news) = mpsc::channel();
        // Bounded (8 MiB of pieces at most), so a slow disk holds the sender back instead
        // of filling memory, and long enough that a short pause of the disk does not.
        // With a gate the sender is held back before this fills: room for one link's worth of
        // small messages beyond the point where the gate shuts.
        let (commands, inbox) = mpsc::sync_channel(if options.full.is_some() { 4096 } else { 128 });
        let backlog = Arc::new(Backlog {
            waiting: AtomicUsize::new(0),
            full: options.full.clone().unwrap_or_default(),
        });
        let waiting = Arc::new(Mutex::new(Vec::new()));
        let counts = Arc::new(Counts::default());
        let carrying = Arc::new(Mutex::new(Vec::new()));
        let mut worker = Worker {
            talks: HashMap::new(),
            out: send::Outgoing::load(&options.state_dir)?,
            inc: recv::Incoming::load(options)?,
            post: Post {
                events,
                outbox: VecDeque::new(),
                counts: counts.clone(),
            },
            waiting: waiting.clone(),
            backlog: backlog.clone(),
            carrying: carrying.clone(),
        };
        worker.note_waiting();
        let thread = thread::Builder::new()
            .name("portal-files".into())
            .spawn(move || worker.run(&inbox))?;
        let courier = Courier {
            commands,
            thread: Mutex::new(Some(thread)),
            waiting,
            counts,
            backlog,
            carrying,
        };
        Ok((courier, news))
    }

    fn command(&self, c: Cmd) {
        self.backlog
            .look(self.backlog.waiting.fetch_add(1, Ordering::SeqCst) + 1);
        let _ = self.commands.send(c);
    }

    /// A conversation is greeted: call on `Heard::Ready`.
    pub fn ready(&self, talk: &Arc<Talk>) {
        self.command(Cmd::Ready(talk.clone()));
    }

    /// Give every `Heard::Do` here. What is not about files comes back.
    pub fn heard(&self, talk: &Arc<Talk>, allowed: Allowed) -> Option<Allowed> {
        let ours = match allowed.message() {
            Message::FileOffer(_)
            | Message::FileStart(_)
            | Message::FileFrom(_)
            | Message::FileData(_)
            | Message::FileEnd(_)
            | Message::FileKept(_)
            | Message::FileDone(_) => true,
            // These also end other requests, so they go both ways.
            Message::Cancel(_) | Message::Failed(_) => {
                self.command(Cmd::Heard(talk.clone(), Box::new(allowed.clone())));
                false
            }
            Message::Refused(Refused { kind, .. }) => Kind::from_number(*kind)
                .is_some_and(|k| k.lane() == joyportal_contract::Lane::Files),
            _ => false,
        };
        if ours {
            self.command(Cmd::Heard(talk.clone(), Box::new(allowed)));
            None
        } else {
            Some(allowed)
        }
    }

    /// A conversation ended: call on `Heard::Closed`.
    pub fn closed(&self, talk: &Arc<Talk>) {
        self.command(Cmd::Closed(talk.clone()));
    }

    /// The owner took rights away: call on `Heard::Lost`.
    pub fn lost(&self, talk: &Arc<Talk>, rights: Rights) {
        self.command(Cmd::Lost(talk.clone(), rights));
    }

    /// Queues files and folders, one job each. They wait while the device is away and survive a restart.
    pub fn send_files(&self, to: DeviceId, paths: Vec<PathBuf>) -> Result<Vec<String>, String> {
        let (tx, rx) = mpsc::channel();
        self.command(Cmd::Send(to, paths, tx));
        rx.recv()
            .map_err(|_| "the courier has stopped".to_string())?
    }

    /// Cancels a job, incoming or outgoing, connected or not.
    pub fn cancel(&self, job: &str) {
        self.command(Cmd::Cancel(job.to_string()));
    }

    /// The device was removed: its queued files and half-received folders go.
    pub fn forget(&self, peer: DeviceId) {
        self.command(Cmd::Forget(peer));
    }

    /// Where files of later offers land.
    pub fn set_receive_dir(&self, dir: PathBuf) -> std::io::Result<()> {
        std::fs::create_dir_all(&dir)?;
        self.command(Cmd::ReceiveDir(dir));
        Ok(())
    }

    /// Whether files are moving over this connection, so that it should not be closed for a newer one: the transfer
    /// would stop and send again what was on the way.
    pub fn carries(&self, talk: &Arc<Talk>) -> bool {
        lock(&self.carrying)
            .iter()
            .any(|t| std::ptr::eq(t.as_ptr(), Arc::as_ptr(talk)))
    }

    /// Devices with files waiting for them: dial these.
    pub fn waiting_for(&self) -> Vec<DeviceId> {
        lock(&self.waiting).clone()
    }

    /// File bytes moved so far.
    pub fn stats(&self) -> CourierStats {
        CourierStats {
            bytes_in: self.counts.bytes_in.load(Ordering::Relaxed),
            bytes_out: self.counts.bytes_out.load(Ordering::Relaxed),
        }
    }

    /// Finishes what is being written and stops.
    pub fn stop(&self) {
        self.command(Cmd::Stop);
        if let Some(t) = lock(&self.thread).take() {
            let _ = t.join();
        }
    }
}

impl Drop for Courier {
    fn drop(&mut self) {
        self.stop();
    }
}

struct Worker {
    /// Greeted conversations per device, oldest first.
    talks: HashMap<DeviceId, Vec<Arc<Talk>>>,
    out: send::Outgoing,
    inc: recv::Incoming,
    post: Post,
    waiting: Arc<Mutex<Vec<DeviceId>>>,
    backlog: Arc<Backlog>,
    carrying: Arc<Mutex<Vec<Weak<Talk>>>>,
}

impl Worker {
    fn run(&mut self, inbox: &mpsc::Receiver<Cmd>) {
        let mut pause = Duration::from_millis(200);
        loop {
            match inbox.recv_timeout(pause) {
                Ok(Cmd::Stop) | Err(mpsc::RecvTimeoutError::Disconnected) => return,
                Ok(c) => {
                    self.obey(c);
                    self.backlog
                        .look(self.backlog.waiting.fetch_sub(1, Ordering::SeqCst) - 1);
                }
                // Also puts right a flag that two threads set the wrong way round.
                Err(mpsc::RecvTimeoutError::Timeout) => self
                    .backlog
                    .look(self.backlog.waiting.load(Ordering::SeqCst)),
            }
            self.post.flush();
            pause = match self.out.pump(&self.talks, &mut self.post) {
                send::Pace::Busy => Duration::ZERO,
                send::Pace::Full => Duration::from_millis(1),
                // Nothing to push to anybody who is here: the next thing is a command.
                send::Pace::Idle if self.out.peers().iter().all(|p| !self.talks.contains_key(p)) => {
                    Duration::from_secs(60)
                }
                send::Pace::Idle => Duration::from_millis(200),
            };
            if !self.post.outbox.is_empty() {
                pause = pause.min(Duration::from_millis(5));
            }
            self.note_waiting();
        }
    }

    fn note_waiting(&mut self) {
        *lock(&self.waiting) = self.out.peers();
        *lock(&self.carrying) = self.out.carrying().chain(self.inc.carrying()).collect();
    }

    fn obey(&mut self, c: Cmd) {
        match c {
            Cmd::Ready(talk) => {
                let list = self.talks.entry(talk.peer()).or_default();
                if !list.iter().any(|t| Arc::ptr_eq(t, &talk)) {
                    list.push(talk);
                }
            }
            Cmd::Closed(talk) => {
                if let Some(list) = self.talks.get_mut(&talk.peer()) {
                    list.retain(|t| !Arc::ptr_eq(t, &talk));
                }
                self.post.outbox.retain(|(t, _)| !Arc::ptr_eq(t, &talk));
                self.out.closed(&talk, &self.post);
                self.inc.closed(&talk, &self.post);
            }
            Cmd::Lost(talk, rights) => {
                if rights.has(Right::SendFiles) {
                    self.inc.not_allowed(talk.peer(), &self.post);
                }
            }
            Cmd::Heard(talk, allowed) => {
                let about = allowed.about();
                match allowed.into_message() {
                    Message::FileOffer(m) => self.inc.offer(&talk, m, &mut self.post),
                    Message::FileStart(m) => self.inc.start(&talk, m, &mut self.post),
                    Message::FileData(m) => self.inc.data(&talk, m, &mut self.post),
                    Message::FileEnd(m) => self.inc.end(&talk, m, &mut self.post),
                    Message::FileFrom(m) => self.out.from(&talk, m, &mut self.post),
                    Message::FileKept(m) => self.out.kept(&talk, m, &mut self.post),
                    Message::FileDone(m) => self.out.done(&talk, m.req, &self.post),
                    Message::Failed(m) => self.out.failed(&talk, m.req, m.why, &self.post),
                    Message::Cancel(m) => self.inc.cancelled(talk.peer(), m.req, &self.post),
                    Message::Refused(m) => {
                        if let Some(req) = about {
                            self.out.refused(&talk, req, m.why, &self.post);
                        }
                    }
                    _ => {}
                }
            }
            Cmd::Send(to, paths, answer) => {
                let queued = self.out.queue(to, paths, &self.post);
                self.note_waiting();
                let _ = answer.send(queued);
            }
            Cmd::Cancel(job) => {
                let Some(id) = store::unhex::<16>(&job).map(Id) else {
                    return;
                };
                if !self.out.cancel(id, &self.post) {
                    self.inc.cancel(id, &mut self.post);
                }
            }
            Cmd::Forget(peer) => {
                self.out.forget(peer);
                self.inc.forget(peer);
            }
            Cmd::ReceiveDir(dir) => self.inc.set_dir(dir),
            Cmd::Stop => {}
        }
    }
}
