//! The sending side.

use std::{
    collections::{HashMap, HashSet, VecDeque},
    fs,
    io::{self, Read, Seek},
    path::{Path, PathBuf},
    sync::{Arc, Weak, atomic::Ordering},
    time::{Duration, Instant, SystemTime},
};

use joyportal_contract::{
    DeviceId, Id, Message, Refusal,
    messages::{
        Cancel, Fail, FileData, FileEnd, FileFrom, FileKept, FileOffer, FileStart, PIECE_MAX,
    },
    names::{Name, RelPath},
    wire::Bytes,
};
use joyportal_link::{LinkError, SendError, Talk};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};

use super::{Direction, JobState, Post, Progress, update};
use crate::{paths, store};

const ITEMS_MAX: usize = 1_000_000;
/// Items started and not yet kept.
const AHEAD: usize = 16;

/// A queued job as kept on disk. One file or folder each, as `FileOffer` has one name.
#[derive(Serialize, Deserialize)]
struct Record {
    req: String,
    peer: String,
    seq: u64,
    source: PathBuf,
    /// The receiver has heard of it, so a cancel must reach it.
    offered: bool,
    cancelled: bool,
}

struct Item {
    path: RelPath,
    file: PathBuf,
    folder: bool,
    size: u64,
    changed_ms: u64,
}

struct Current {
    index: u32,
    file: fs::File,
    hasher: Sha256,
    at: u64,
}

/// A job going over one connection.
struct Live {
    talk: Arc<Talk>,
    req: Id,
    items: Vec<Item>,
    /// A message that found the lane full.
    next: Option<Message>,
    offered: bool,
    started: u32,
    /// Started and not kept.
    open: HashSet<u32>,
    /// Items the receiver has said something about.
    answered: HashSet<u32>,
    granted: VecDeque<(u32, u64)>,
    again: VecDeque<u32>,
    current: Option<Current>,
    /// Bytes the receiver has, per item.
    have: HashMap<u32, u64>,
    progress: Progress,
}

#[derive(Clone, Copy)]
pub(crate) enum Pace {
    Busy,
    Full,
    Idle,
}

pub(crate) struct Outgoing {
    dir: PathBuf,
    jobs: HashMap<[u8; 16], Record>,
    live: HashMap<DeviceId, Live>,
    later: HashMap<DeviceId, Instant>,
    seq: u64,
}

fn millis(t: io::Result<SystemTime>) -> u64 {
    t.ok()
        .and_then(|t| t.duration_since(SystemTime::UNIX_EPOCH).ok())
        .map_or(0, |d| u64::try_from(d.as_millis()).unwrap_or(u64::MAX))
}

fn new_id() -> Id {
    // Random bytes from the same source as the keys, without another dependency.
    let key = iroh::SecretKey::generate();
    let mut id = [0; 16];
    id.copy_from_slice(&key.to_bytes()[..16]);
    Id(id)
}

fn name_of(source: &Path) -> Result<Name, String> {
    source
        .file_name()
        .map(|n| Name::tidy(&n.to_string_lossy()))
        .ok_or_else(|| format!("{} has no name", source.display()))
}

struct Scan {
    items: Vec<Item>,
    skipped: Vec<String>,
    renamed: Vec<String>,
}

/// Lists what to send. Links are never followed, so nothing outside is reached.
fn scan(source: &Path) -> Result<Scan, String> {
    let mut out = Scan {
        items: Vec::new(),
        skipped: Vec::new(),
        renamed: Vec::new(),
    };
    let mut todo = vec![(vec![name_of(source)?], source.to_path_buf())];
    while let Some((names, file)) = todo.pop() {
        let shown = names.iter().map(Name::as_str).collect::<Vec<_>>().join("/");
        let meta = match fs::symlink_metadata(&file) {
            Ok(m) => m,
            Err(e) if names.len() == 1 => return Err(format!("cannot read {shown}: {e}")),
            Err(_) => {
                out.skipped.push(shown);
                continue;
            }
        };
        let Ok(path) = RelPath::new(names.clone()) else {
            out.skipped.push(shown);
            continue;
        };
        if paths::is_link_path(&file) || !(meta.is_dir() || meta.is_file()) {
            out.skipped.push(shown);
            continue;
        }
        if meta.is_dir() {
            let Ok(read) = fs::read_dir(&file) else {
                out.skipped.push(shown);
                continue;
            };
            let mut inside: Vec<_> = read.flatten().map(|e| e.path()).collect();
            inside.sort();
            let mut taken = HashSet::new();
            let mut children = Vec::new();
            for child in inside {
                let Some(real) = child.file_name() else {
                    continue;
                };
                let real = real.to_string_lossy().into_owned();
                let mut name = Name::tidy(&real);
                let mut n = 1;
                while !taken.insert(name.as_str().to_lowercase()) {
                    n += 1;
                    name = Name::tidy(&paths::numbered(name.as_str(), n, child.is_dir()));
                }
                if name.as_str() != real {
                    out.renamed.push(format!("{shown}/{real}"));
                }
                let mut deeper = names.clone();
                deeper.push(name);
                children.push((deeper, child));
            }
            // Taken from the end, so put in backwards: folders still come before their files.
            todo.extend(children.into_iter().rev());
        }
        out.items.push(Item {
            path,
            folder: meta.is_dir(),
            size: if meta.is_dir() { 0 } else { meta.len() },
            changed_ms: millis(meta.modified()),
            file,
        });
        if out.items.len() + todo.len() > ITEMS_MAX {
            return Err("too many files and folders".into());
        }
    }
    Ok(out)
}

impl Outgoing {
    pub(crate) fn load(state_dir: &Path) -> io::Result<Self> {
        let dir = state_dir.join("send");
        fs::create_dir_all(&dir)?;
        let jobs: HashMap<[u8; 16], Record> = store::list(&dir)
            .iter()
            .filter_map(|p| store::load::<Record>(p))
            .filter_map(|r| Some((store::unhex(&r.req)?, r)))
            .collect();
        let seq = jobs.values().map(|r| r.seq + 1).max().unwrap_or(0);
        Ok(Self {
            dir,
            jobs,
            live: HashMap::new(),
            later: HashMap::new(),
            seq,
        })
    }

    fn file(&self, req: &str) -> PathBuf {
        self.dir.join(format!("{req}.json"))
    }

    fn remove(&mut self, id: Id) {
        if let Some(r) = self.jobs.remove(&id.0) {
            let _ = fs::remove_file(self.file(&r.req));
        }
    }

    pub(crate) fn carrying(&self) -> impl Iterator<Item = Weak<Talk>> {
        let moving = self.live.values().filter(|l| l.progress.lately());
        moving.map(|l| Arc::downgrade(&l.talk))
    }

    pub(crate) fn peers(&self) -> Vec<DeviceId> {
        let mut peers: Vec<DeviceId> = self
            .jobs
            .values()
            .filter_map(|r| store::unhex(&r.peer).map(DeviceId))
            .collect();
        peers.sort_by_key(|p| p.0);
        peers.dedup();
        peers
    }

    pub(crate) fn queue(
        &mut self,
        to: DeviceId,
        sources: Vec<PathBuf>,
        post: &Post,
    ) -> Result<Vec<String>, String> {
        let mut records = Vec::new();
        for source in sources {
            let source = std::path::absolute(&source).map_err(|e| e.to_string())?;
            fs::symlink_metadata(&source)
                .map_err(|e| format!("cannot read {}: {e}", source.display()))?;
            let name = name_of(&source)?;
            records.push((source, name));
        }
        let mut ids = Vec::new();
        for (source, name) in records {
            let id = new_id();
            let record = Record {
                req: store::hex(&id.0),
                peer: store::hex(&to.0),
                seq: self.seq,
                source,
                offered: false,
                cancelled: false,
            };
            self.seq += 1;
            store::save(&self.file(&record.req), &record).map_err(|e| e.to_string())?;
            let mut news = update(&id, to, Direction::Outgoing, JobState::Waiting);
            news.name = name.as_str().to_string();
            post.tell(news);
            ids.push(record.req.clone());
            self.jobs.insert(id.0, record);
        }
        Ok(ids)
    }

    /// True when the job was one of ours.
    pub(crate) fn cancel(&mut self, id: Id, post: &Post) -> bool {
        let Some(r) = self.jobs.get_mut(&id.0) else {
            return false;
        };
        if r.cancelled {
            return true;
        }
        let Some(peer) = store::unhex(&r.peer).map(DeviceId) else {
            return false;
        };
        r.cancelled = true;
        let mut news = update(&id, peer, Direction::Outgoing, JobState::Cancelled);
        news.name = name_of(&r.source).map_or_else(|_| String::new(), |n| n.as_str().to_string());
        let offered = r.offered;
        let _ = store::save(&self.dir.join(format!("{}.json", r.req)), r);
        post.tell(news);
        if self.live.get(&peer).is_some_and(|l| l.req == id) {
            self.live.remove(&peer);
        }
        // Otherwise `pump` tells the receiver, now or when it is back.
        if !offered {
            // The receiver never heard of it, so there is nobody to tell.
            self.remove(id);
        }
        true
    }

    pub(crate) fn forget(&mut self, peer: DeviceId) {
        self.live.remove(&peer);
        let who = store::hex(&peer.0);
        let gone: Vec<[u8; 16]> = self
            .jobs
            .iter()
            .filter(|(_, r)| r.peer == who)
            .map(|(id, _)| *id)
            .collect();
        for id in gone {
            self.remove(Id(id));
        }
    }

    pub(crate) fn closed(&mut self, talk: &Arc<Talk>, post: &Post) {
        let peer = talk.peer();
        if self
            .live
            .get(&peer)
            .is_some_and(|l| Arc::ptr_eq(&l.talk, talk))
            && let Some(mut live) = self.live.remove(&peer)
        {
            live.progress.state(post, JobState::Waiting);
        }
    }

    /// Starts the oldest job of each device that has a connection, and sends what fits.
    pub(crate) fn pump(
        &mut self,
        talks: &HashMap<DeviceId, Vec<Arc<Talk>>>,
        post: &mut Post,
    ) -> Pace {
        for (peer, list) in talks {
            let Some(talk) = list.iter().rev().find(|t| t.is_ready()) else {
                continue;
            };
            let who = store::hex(&peer.0);
            // Cancels first: the receiver must drop what it holds.
            let told: Vec<[u8; 16]> = self
                .jobs
                .iter()
                .filter(|(_, r)| r.cancelled && r.peer == who)
                .map(|(id, _)| *id)
                .collect();
            for id in told {
                if talk.send(&Cancel { req: Id(id) }.into()).is_ok() {
                    self.remove(Id(id));
                }
            }
            if self.live.contains_key(peer)
                || self.later.get(peer).is_some_and(|t| *t > Instant::now())
            {
                continue;
            }
            let next = self
                .jobs
                .iter()
                .filter(|(_, r)| !r.cancelled && r.peer == who)
                .min_by_key(|(_, r)| r.seq)
                .map(|(id, r)| (Id(*id), r.source.clone()));
            if let Some((id, source)) = next {
                self.begin(talk, id, &source, post);
            }
        }

        let mut pace = Pace::Idle;
        let peers: Vec<DeviceId> = self.live.keys().copied().collect();
        for peer in peers {
            // A few messages at a time, so that commands are heard in between.
            for _ in 0..8 {
                let Some(live) = self.live.get_mut(&peer) else {
                    break;
                };
                let message = match live
                    .next
                    .take()
                    .map_or_else(|| live.produce(post), |m| Ok(Some(m)))
                {
                    Ok(Some(m)) => m,
                    Ok(None) => break,
                    Err(why) => {
                        let (id, talk) = (live.req, live.talk.clone());
                        live.progress.state(post, JobState::Failed(why));
                        post.say(&talk, Cancel { req: id });
                        self.live.remove(&peer);
                        self.remove(id);
                        break;
                    }
                };
                if matches!(message, Message::FileOffer(_))
                    && let Some(r) = self.jobs.get_mut(&live.req.0)
                {
                    // Written down first: from here on the receiver may know the job.
                    r.offered = true;
                    let _ = store::save(&self.dir.join(format!("{}.json", r.req)), r);
                }
                match live.talk.send(&message) {
                    Ok(()) => {
                        if let Message::FileData(d) = &message {
                            let n = d.bytes.as_slice().len() as u64;
                            post.counts.bytes_out.fetch_add(n, Ordering::Relaxed);
                        }
                        if !matches!(pace, Pace::Full) {
                            pace = Pace::Busy;
                        }
                    }
                    Err(SendError::Link(LinkError::Full)) => {
                        live.next = Some(message);
                        pace = Pace::Full;
                        break;
                    }
                    Err(SendError::Link(_)) => {
                        live.progress.state(post, JobState::Waiting);
                        self.live.remove(&peer);
                        break;
                    }
                    Err(SendError::Refused(why)) => {
                        let id = live.req;
                        live.progress.state(
                            post,
                            JobState::Failed(format!("not allowed to send: {why:?}")),
                        );
                        self.live.remove(&peer);
                        self.remove(id);
                        break;
                    }
                }
            }
        }
        pace
    }

    fn begin(&mut self, talk: &Arc<Talk>, req: Id, source: &Path, post: &Post) {
        let peer = talk.peer();
        let mut news = update(&req, peer, Direction::Outgoing, JobState::Waiting);
        let scanned = scan(source).and_then(|s| {
            if s.items.is_empty() {
                return Err("nothing there that can be sent".into());
            }
            Ok(s)
        });
        let scanned = match scanned {
            Ok(s) => s,
            Err(why) => {
                news.state = JobState::Failed(why);
                post.tell(news);
                self.remove(req);
                return;
            }
        };
        news.name = scanned.items[0].path.names()[0].as_str().to_string();
        news.total = scanned.items.iter().map(|i| i.size).sum();
        news.skipped = scanned.skipped;
        news.renamed = scanned.renamed;
        self.live.insert(
            peer,
            Live {
                talk: talk.clone(),
                req,
                items: scanned.items,
                next: None,
                offered: false,
                started: 0,
                open: HashSet::new(),
                answered: HashSet::new(),
                granted: VecDeque::new(),
                again: VecDeque::new(),
                current: None,
                have: HashMap::new(),
                progress: Progress::new(news),
            },
        );
    }

    fn live(&mut self, talk: &Arc<Talk>, req: Id) -> Option<&mut Live> {
        // What still comes over an older connection does not count.
        self.live
            .get_mut(&talk.peer())
            .filter(|l| l.req == req && Arc::ptr_eq(&l.talk, talk))
    }

    pub(crate) fn from(&mut self, talk: &Arc<Talk>, m: FileFrom, post: &mut Post) {
        if let Some(live) = self.live(talk, m.req)
            && live.open.contains(&m.item)
            && let Some(item) = live.items.get(m.item as usize)
        {
            let have = m.have.min(item.size);
            if live.answered.insert(m.item) {
                live.progress.update.resumed_from += have;
            }
            live.set_have(m.item, have);
            live.granted.push_back((m.item, have));
            live.progress.moving(post);
        }
    }

    pub(crate) fn kept(&mut self, talk: &Arc<Talk>, m: FileKept, post: &mut Post) {
        if let Some(live) = self.live(talk, m.req)
            && let Some(size) = live.items.get(m.item as usize).map(|i| i.size)
            && live.open.contains(&m.item)
        {
            if m.ok {
                // Kept without being asked for: it was there from before.
                if live.answered.insert(m.item) {
                    live.progress.update.resumed_from += size;
                }
                live.open.remove(&m.item);
                live.set_have(m.item, size);
            } else {
                live.set_have(m.item, 0);
                live.again.push_back(m.item);
            }
            live.progress.moving(post);
        }
    }

    pub(crate) fn done(&mut self, talk: &Arc<Talk>, req: Id, post: &Post) {
        if let Some(live) = self.live(talk, req) {
            live.progress.update.done = live.progress.update.total;
            live.progress.state(post, JobState::Done);
            self.live.remove(&talk.peer());
            self.remove(req);
        }
    }

    pub(crate) fn failed(&mut self, talk: &Arc<Talk>, req: Id, why: Fail, post: &Post) {
        let Some(live) = self.live(talk, req) else {
            return;
        };
        let state = match why {
            Fail::Busy => JobState::Waiting,
            Fail::Stopped => JobState::Cancelled,
            Fail::NotAllowed => JobState::Failed("the other device does not allow it".into()),
            Fail::NoSpace => JobState::Failed("no space on the other device".into()),
            Fail::Changed => JobState::Failed("the file never stayed still".into()),
            _ => JobState::Failed("the other device could not take it".into()),
        };
        live.progress.state(post, state);
        self.live.remove(&talk.peer());
        if why == Fail::Busy {
            self.later
                .insert(talk.peer(), Instant::now() + Duration::from_secs(5));
        } else {
            self.remove(req);
        }
    }

    /// The other door turned one of our file messages down.
    pub(crate) fn refused(&mut self, talk: &Arc<Talk>, req: Id, why: Refusal, post: &Post) {
        let why = match why {
            Refusal::Busy => Fail::Busy,
            Refusal::NotAllowed => Fail::NotAllowed,
            _ => Fail::Unable,
        };
        self.failed(talk, req, why, post);
    }
}

impl Live {
    fn set_have(&mut self, item: u32, have: u64) {
        let before = self.have.insert(item, have).unwrap_or(0);
        let done = &mut self.progress.update.done;
        *done = done.saturating_sub(before) + have;
    }

    fn start(&self, item: u32) -> Message {
        let i = &self.items[item as usize];
        FileStart {
            req: self.req,
            item,
            path: i.path.clone(),
            folder: i.folder,
            size: i.size,
            changed_ms: i.changed_ms,
        }
        .into()
    }

    /// The next message to send, if there is one without waiting for the receiver.
    fn produce(&mut self, post: &Post) -> Result<Option<Message>, String> {
        if !self.offered {
            self.offered = true;
            let top = &self.items[0].path.names()[0];
            return Ok(Some(
                FileOffer {
                    req: self.req,
                    name: top.clone(),
                    items: self.items.len() as u32,
                    bytes: self.progress.update.total,
                }
                .into(),
            ));
        }
        if let Some(item) = self.again.pop_front() {
            return Ok(Some(self.start(item)));
        }
        if self.open.len() < AHEAD && (self.started as usize) < self.items.len() {
            let item = self.started;
            self.started += 1;
            self.open.insert(item);
            return Ok(Some(self.start(item)));
        }
        if self.current.is_none()
            && let Some((index, have)) = self.granted.pop_front()
        {
            let path = &self.items[index as usize].file;
            let (file, hasher) =
                open_at(path, have).map_err(|e| format!("cannot read {}: {e}", path.display()))?;
            self.current = Some(Current {
                index,
                file,
                hasher,
                at: have,
            });
        }
        let Some(current) = &mut self.current else {
            return Ok(None);
        };
        let index = current.index;
        let item = &mut self.items[index as usize];
        let fail = |e: io::Error| format!("cannot read {}: {e}", item.file.display());
        if current.at < item.size {
            let want = (item.size - current.at).min(PIECE_MAX as u64) as usize;
            let mut buf = vec![0; want];
            match current.file.read_exact(&mut buf) {
                Ok(()) => {
                    current.hasher.update(&buf);
                    let at = current.at;
                    current.at += want as u64;
                    let at_now = current.at;
                    let req = self.req;
                    self.set_have(index, at_now);
                    self.progress.moving(post);
                    let bytes = Bytes::new(buf).map_err(|_| "a piece too long".to_string())?;
                    return Ok(Some(
                        FileData {
                            req,
                            item: index,
                            at,
                            bytes,
                        }
                        .into(),
                    ));
                }
                // It shrank under our hands: handled below as changed.
                Err(e) if e.kind() == io::ErrorKind::UnexpectedEof => {}
                Err(e) => return Err(fail(e)),
            }
        }
        let meta = fs::metadata(&item.file).map_err(fail)?;
        let same = current.at == item.size
            && meta.len() == item.size
            && millis(meta.modified()) == item.changed_ms;
        let hash = std::mem::take(&mut current.hasher).finalize().into();
        self.current = None;
        if same {
            return Ok(Some(
                FileEnd {
                    req: self.req,
                    item: index,
                    hash,
                }
                .into(),
            ));
        }
        // Changed while sending: start this item again as it is now. The receiver counts these.
        item.size = meta.len();
        item.changed_ms = millis(meta.modified());
        self.progress.update.total = self.items.iter().map(|i| i.size).sum();
        self.set_have(index, 0);
        Ok(Some(self.start(index)))
    }
}

/// Opens a file at `have`, with the hash of everything before it.
fn open_at(path: &Path, have: u64) -> io::Result<(fs::File, Sha256)> {
    let mut file = fs::File::open(path)?;
    let mut hasher = Sha256::new();
    let mut buf = vec![0; 256 * 1024];
    let mut left = have;
    while left > 0 {
        let want = left.min(buf.len() as u64) as usize;
        match file.read_exact(&mut buf[..want]) {
            Ok(()) => hasher.update(&buf[..want]),
            // Shorter than what the receiver holds: it has changed, which is seen later.
            Err(e) if e.kind() == io::ErrorKind::UnexpectedEof => break,
            Err(e) => return Err(e),
        }
        left -= want as u64;
    }
    file.seek(io::SeekFrom::Start(have))?;
    Ok((file, hasher))
}
