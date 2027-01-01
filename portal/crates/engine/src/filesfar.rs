//! The file explorer's pages on another of his own devices: looking into its folders, and putting files into one
//! (`CONTRACT.md`, 0x0A00 to 0x0A02; the copying itself is `joyportal_explore::far`).
//!
//! Every step is an ask and its answer. Who is asked works every path out itself, inside what its own explorer shows,
//! and answers only what is listed in [`serve`]: nothing here deletes, renames, moves or opens anything over there.
//! The door has seen that both are own devices, for the ask and for the answer, each time anew.

use std::{
    collections::{HashMap, HashSet},
    io,
    sync::{
        Arc, Weak,
        atomic::{AtomicBool, Ordering},
        mpsc::{self, RecvTimeoutError},
    },
    thread,
    time::{Duration, Instant},
};

use joyportal_contract::{
    DeviceId, Id, Kind, Lane, Message,
    messages::{FilesAsk, FilesBytes, FilesSaid},
    wire::Bytes,
};
use joyportal_explore::{
    Explore,
    far::{BLOCK, Offer, Source, TOGETHER, Wanted},
    preview::Made,
};
use joyportal_link::{LinkError, SendError, Talk, lock};
use serde_json::{Value, json};
use sha2::{Digest, Sha256};

use crate::core::{Inner, hex, random, unhex};

/// The most bytes in one message.
const PIECE: usize = 60_000;
/// The most an answer in words may be, put together.
const WORDS: usize = 32 << 20;
/// The most a small picture may be.
const PICTURE: usize = 8 << 20;
/// How many asks of one device are worked on at a time.
const AT_ONCE: usize = 16;
/// An answer that says nothing for this long will not come. The first look ever walks all folders.
const QUIET: Duration = Duration::from_secs(90);
/// How long a transfer waits for a device that went away.
const AWAY: Duration = Duration::from_secs(600);
/// How long a small picture may take to be made over there.
const MAKING: Duration = Duration::from_secs(20);
/// How many small pictures are fetched at a time.
const PAINTERS: usize = 3;
/// How much may wait in the lane, so that whatever shares it gets its turn.
const AHEAD: usize = 512 << 10;

const STOPPED: &str = "stopped";
const GONE: &str = "gone";
const BUSY: &str = "busy";
const MAY_NOT: &str = "may not";

/// What came back.
enum Answer {
    Words(Value),
    Bytes(Vec<u8>),
}

/// Why nothing came back.
enum No {
    /// The conversation ended, or there is none: it may be asked again.
    Cut,
    /// The other device said no, or what it said made no sense.
    Said(String),
}

impl No {
    fn words(self) -> String {
        match self {
            No::Cut => "That device cannot be reached right now.".into(),
            No::Said(why) if why == MAY_NOT => "That device does not count this one as yours.".into(),
            No::Said(why) if why == BUSY => "That device is busy. Try again in a moment.".into(),
            No::Said(why) => why,
        }
    }
}

enum Part {
    Piece { big: bool, end: u8, bytes: Vec<u8> },
    /// The other device's door did not let the ask in.
    Refused,
}

struct Ask {
    talk: Arc<Talk>,
    part: mpsc::Sender<Part>,
}

/// An offer, and whether the other device's job for it is noted down.
struct Offering {
    offer: Arc<Offer>,
    taken: AtomicBool,
    /// It is over, and the originals of a move are gone through.
    ended: AtomicBool,
}

struct Picture {
    of: DeviceId,
    path: String,
    side: u64,
}

#[derive(Default)]
pub(crate) struct Far {
    asks: HashMap<(DeviceId, Id), Ask>,
    offers: HashMap<String, Arc<Offering>>,
    /// What was fetched here, by who offered it and which offer, until that device has read it.
    reports: HashMap<(DeviceId, String), Value>,
    serving: HashMap<DeviceId, usize>,
    /// What another device asked for here, by that device and its own name for it: how far it is.
    given: HashMap<(DeviceId, String), (Value, Instant)>,
    /// Offers he stopped here: nothing more of them is fetched.
    quit: HashSet<String>,
    /// What is fetched to be shared.
    pub(crate) shares: crate::sharing::Shares,
    /// Small pictures asked for; the one asked last is fetched first.
    pictures: Vec<Picture>,
    painters: usize,
}

fn mine(inner: &Inner, id: DeviceId) -> bool {
    inner.peer(&id).is_some_and(|p| p.rights.is_mine())
}

fn here(inner: &Inner, id: DeviceId) -> bool {
    inner.talks(id).iter().any(|t| t.is_ready())
}

// ---------------------------------------------------------------- asking

/// Asks and waits. Never call it on a conversation's thread.
fn ask(inner: &Inner, to: DeviceId, what: &Value, most: usize) -> Result<Answer, No> {
    if !mine(inner, to) {
        return Err(No::Said(MAY_NOT.into()));
    }
    let talks = inner.talks(to);
    let Some(talk) = talks.iter().find(|t| t.is_ready() && !t.retiring() && t.knows(Kind::FilesAsk)) else {
        if talks.iter().any(|t| t.is_ready() && !t.knows(Kind::FilesAsk)) {
            return Err(No::Said("The Joy Portal on that device is too old for this.".into()));
        }
        inner.nudge(to);
        return Err(No::Cut);
    };
    let bytes = Bytes::new(what.to_string().into_bytes()).map_err(|_| No::Said("That is too much at once".into()))?;
    let req = Id(random());
    let (part, parts) = mpsc::channel();
    lock(&inner.far).asks.insert((to, req), Ask { talk: talk.clone(), part });
    let answer = if crate::remote::push(inner, talk, &FilesAsk { req, bytes }.into()) {
        gather(inner, to, &parts, most)
    } else {
        Err(No::Cut)
    };
    lock(&inner.far).asks.remove(&(to, req));
    answer
}

fn gather(inner: &Inner, to: DeviceId, parts: &mpsc::Receiver<Part>, most: usize) -> Result<Answer, No> {
    let (mut all, mut last) = (Vec::new(), Instant::now());
    loop {
        match parts.recv_timeout(Duration::from_millis(250)) {
            Ok(Part::Refused) => return Err(No::Said(MAY_NOT.into())),
            Ok(Part::Piece { big, end, bytes }) => {
                last = Instant::now();
                if all.len() + bytes.len() > most {
                    return Err(No::Said("That is too much at once".into()));
                }
                all.extend_from_slice(&bytes);
                match end {
                    0 => {}
                    1 if big => return Ok(Answer::Bytes(all)),
                    1 => {
                        return serde_json::from_slice(&all)
                            .map(Answer::Words)
                            .map_err(|_| No::Said("That device gave no answer that makes sense".into()));
                    }
                    _ => return Err(No::Said(String::from_utf8_lossy(&all).into_owned())),
                }
            }
            // The door turns the rest of the answer away: it will not come.
            Err(RecvTimeoutError::Timeout) if !mine(inner, to) => return Err(No::Said(MAY_NOT.into())),
            Err(RecvTimeoutError::Timeout) if !inner.stopping() && last.elapsed() < QUIET => {}
            Err(_) => return Err(No::Cut),
        }
    }
}

fn words(inner: &Inner, to: DeviceId, what: &Value) -> Result<Value, No> {
    match ask(inner, to, what, WORDS)? {
        Answer::Words(v) => Ok(v),
        Answer::Bytes(_) => Err(No::Said("That device gave no answer that makes sense".into())),
    }
}

/// An answer, or a piece of one. Only from the device that was asked, over the conversation it was asked on.
pub(crate) fn said(inner: &Inner, talk: &Arc<Talk>, req: Id, end: u8, bytes: &[u8], big: bool) {
    if let Some(ask) = lock(&inner.far).asks.get(&(talk.peer(), req)).filter(|a| Arc::ptr_eq(&a.talk, talk)) {
        let _ = ask.part.send(Part::Piece { big, end, bytes: bytes.to_vec() });
    }
}

/// The other side's door let an ask, or an answer, not in.
pub(crate) fn refused(inner: &Inner, talk: &Arc<Talk>) {
    for ask in lock(&inner.far).asks.values().filter(|a| Arc::ptr_eq(&a.talk, talk)) {
        let _ = ask.part.send(Part::Refused);
    }
}

/// A conversation is over: what was asked on it is not answered any more.
pub(crate) fn closed(inner: &Inner, talk: &Arc<Talk>) {
    lock(&inner.far).asks.retain(|_, a| !Arc::ptr_eq(&a.talk, talk));
}

// ---------------------------------------------------------------- being asked

/// An own device asks. Worked on away from the conversation's thread.
pub(crate) fn asked(inner: &Arc<Inner>, talk: &Arc<Talk>, req: Id, bytes: &[u8]) {
    let peer = talk.peer();
    let Ok(what) = serde_json::from_slice::<Value>(bytes) else {
        return answer(inner, talk, req, Err("That cannot be done here".into()));
    };
    {
        let mut far = lock(&inner.far);
        let n = far.serving.entry(peer).or_default();
        if *n >= AT_ONCE {
            drop(far);
            return answer(inner, talk, req, Err(BUSY.into()));
        }
        *n += 1;
    }
    let (me, t) = (inner.clone(), talk.clone());
    let started = inner.spawn("portal-files", move || {
        let said = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| serve(&me, peer, &what)))
            .unwrap_or_else(|_| Err("That did not work".into()));
        answer(&me, &t, req, said);
        served(&me, peer);
    });
    if !started {
        served(inner, peer);
        answer(inner, talk, req, Err(BUSY.into()));
    }
}

fn served(inner: &Inner, peer: DeviceId) {
    let mut far = lock(&inner.far);
    if let Some(n) = far.serving.get_mut(&peer) {
        *n -= 1;
        if *n == 0 {
            far.serving.remove(&peer);
        }
    }
}

fn answer(inner: &Inner, talk: &Talk, req: Id, said: Result<Answer, String>) {
    let (big, last, all) = match said {
        Ok(Answer::Words(v)) => (false, 1, v.to_string().into_bytes()),
        Ok(Answer::Bytes(b)) => (true, 1, b),
        Err(why) => (false, 2, why.into_bytes()),
    };
    let count = all.len().div_ceil(PIECE).max(1);
    for n in 0..count {
        let piece = &all[n * PIECE..all.len().min((n + 1) * PIECE)];
        let Ok(bytes) = Bytes::new(piece) else { return };
        let end = if n + 1 == count { last } else { 0 };
        let m: Message =
            if big { FilesBytes { req, end, bytes }.into() } else { FilesSaid { req, end, bytes }.into() };
        loop {
            if inner.stopping() {
                return;
            }
            if big && talk.link().room(Lane::Files) + AHEAD < portal_net::FILES_ROOM {
                thread::sleep(Duration::from_millis(2));
                continue;
            }
            match talk.send(&m) {
                Ok(()) => break,
                Err(SendError::Link(LinkError::Full)) => thread::sleep(Duration::from_millis(2)),
                Err(_) => return,
            }
        }
    }
}

/// What another own device may have done here. What is not in this list is not done.
fn serve(inner: &Arc<Inner>, by: DeviceId, what: &Value) -> Result<Answer, String> {
    let explore = crate::explore::explorer(inner);
    let text = |key: &str| what[key].as_str().unwrap_or_default();
    let offered = || {
        let offering = lock(&inner.far).offers.get(text("offer")).cloned();
        // What is over, or was made for another, counts as stopped.
        offering.filter(|o| o.offer.device == hex(&by.0)).ok_or_else(|| STOPPED.to_owned())
    };
    let thing = || usize::try_from(what["i"].as_u64().unwrap_or(u64::MAX)).unwrap_or(usize::MAX);
    match text("do") {
        "look" => {
            let cmd = text("cmd");
            if !matches!(cmd, "files_home" | "files_list" | "files_folders" | "files_kinds" | "files_seen") {
                return Err("That cannot be done here".into());
            }
            let mut args = what["args"].clone();
            if !args.is_object() {
                return Err("That cannot be done here".into());
            }
            args["device"] = "here".into();
            let mut found = explore.command(cmd, &args).unwrap_or_else(|| Err("That cannot be done here".into()))?;
            if cmd == "files_home" {
                // What did not finish here is this device's own to tell. From afar things are only put here.
                if let Some(home) = found.as_object_mut() {
                    home.remove("unfinished");
                    home.remove("emptied");
                }
                let bins = found["can"].as_array().is_some_and(|c| c.contains(&json!("move")) && c.contains(&json!("bin")));
                found["can"] = match explore.takes() {
                    true if bins => json!(["copy", "copy_out", "move_out"]),
                    true => json!(["copy", "copy_out"]),
                    false => json!([]),
                };
            }
            Ok(Answer::Words(found))
        }
        "picture" => {
            let args = json!({"path": what["path"], "side": what["side"]});
            let begun = Instant::now();
            loop {
                let found = explore.command("files_preview", &args).unwrap_or_else(|| Err(GONE.into()))?;
                if found["wait"] != true || begun.elapsed() > MAKING || inner.stopping() {
                    return Ok(Answer::Words(found));
                }
                thread::sleep(Duration::from_millis(40));
            }
        }
        "picture_bytes" => {
            let found = crate::explore::preview(&inner.data_dir, text("file")).ok_or(GONE)?;
            Ok(Answer::Bytes(found.0))
        }
        "put" => {
            let source = Fetch { inner: Arc::downgrade(inner), from: by, offer: text("offer").to_owned() };
            let sizes: Vec<Option<u64>> = what["sizes"].as_array().into_iter().flatten().map(Value::as_u64).collect();
            let gone: Vec<usize> =
                what["gone"].as_array().into_iter().flatten().filter_map(|i| usize::try_from(i.as_u64()?).ok()).collect();
            let again = what["again"].as_str().map(|old| (old, &gone[..]));
            let job = explore.receive(text("to"), &sizes, &hex(&by.0), again, Arc::new(source))?;
            Ok(Answer::Words(json!({"job": job})))
        }
        "going" => Ok(Answer::Words(json!({"going": explore.receiving(text("job"))}))),
        // It wants things of this device: this one puts them there, as if he had asked for it here.
        "give" => {
            let key = (by, text("key").to_owned());
            if key.1.is_empty() || key.1.len() > 64 {
                return Err("That cannot be done here".into());
            }
            {
                let mut far = lock(&inner.far);
                far.given.retain(|_, (told, at)| told["state"] == "moving" || at.elapsed() < AWAY * 2);
                if far.given.contains_key(&key) || far.given.len() >= 1000 {
                    return Err(BUSY.into());
                }
                far.given.insert(key.clone(), (json!({"state": "moving"}), Instant::now()));
            }
            let (me, of) = (Arc::downgrade(inner), key.clone());
            let tell: joyportal_explore::Tell = Arc::new(move |name, told| {
                if name == "files_job"
                    && let Some(inner) = me.upgrade()
                {
                    lock(&inner.far).given.insert(of.clone(), (told, Instant::now()));
                }
            });
            if let Some(old) = what["again"].as_str() {
                return give_again(inner, by, old, tell).map(Answer::Words).inspect_err(|_| {
                    lock(&inner.far).given.remove(&key);
                });
            }
            // Only paths here, as its page got them from here.
            let from: Vec<&str> = what["from"].as_array().into_iter().flatten().filter_map(Value::as_str).collect();
            let args = json!({"from": from, "how": what["how"], "to": {"path": what["to"]}});
            put(inner, by, &args, Some(tell)).map(Answer::Words).inspect_err(|_| {
                lock(&inner.far).given.remove(&key);
            })
        }
        "given" => {
            let given = lock(&inner.far).given.get(&(by, text("key").to_owned())).map(|(told, _)| told.clone());
            Ok(Answer::Words(given.ok_or(GONE)?))
        }
        "stop" => {
            offered()?.offer.stop();
            Ok(Answer::Words(json!({})))
        }
        // What it asked for goes back as a whole: first the originals here, then what it got.
        "undo" if explore.offer_asked(text("job"), &hex(&by.0)) => {
            let (device, job) = explore.offer_of(text("job")).ok_or(GONE)?;
            back(inner, text("job"), &device, &job).map(Answer::Words)
        }
        "undo" => explore.receive_undo(text("job"), &hex(&by.0)).map(Answer::Words),
        "things" => {
            let offering = offered()?;
            explore
                .offer_things(&offering.offer, thing(), text("rel"), what["each"] == true)
                .map(Answer::Words)
                .map_err(|e| code(&e))
        }
        "bytes" => {
            let offering = offered()?;
            let from = what["from"].as_u64().unwrap_or(0);
            explore
                .offer_bytes(&offering.offer, thing(), text("rel"), from, BLOCK)
                .map(Answer::Bytes)
                .map_err(|e| code(&e))
        }
        "report" => {
            let report = lock(&inner.far).reports.get(&(by, text("offer").to_owned())).cloned();
            Ok(Answer::Words(report.ok_or(GONE)?))
        }
        "many" => {
            let offering = offered()?;
            let files: Vec<(usize, String)> = what["files"]
                .as_array()
                .into_iter()
                .flatten()
                .take(TOGETHER)
                .map(|f| {
                    let i = usize::try_from(f[0].as_u64().unwrap_or(u64::MAX)).unwrap_or(usize::MAX);
                    (i, f[1].as_str().unwrap_or("..").to_owned())
                })
                .collect();
            let all = explore.offer_many(&offering.offer, &files).map_err(|e| code(&e))?;
            Ok(Answer::Bytes(bundle(&all)))
        }
        "done" => {
            if let Ok(offering) = offered() {
                // The other device may be quicker than its own first answer.
                let begun = Instant::now();
                while !offering.taken.load(Ordering::SeqCst) {
                    if begun.elapsed() > QUIET || inner.stopping() {
                        return Err(BUSY.into());
                    }
                    thread::sleep(Duration::from_millis(5));
                }
                let Ok(report) = words(inner, by, &json!({"do": "report", "offer": text("offer")})) else {
                    return Err(BUSY.into());
                };
                // Once, however often it is said.
                if lock(&inner.far).offers.remove(&offering.offer.id).is_some() {
                    explore.offer_over(&offering.offer, Ok(&report));
                    offering.ended.store(true, Ordering::SeqCst);
                }
            }
            Ok(Answer::Words(json!({})))
        }
        _ => Err("That cannot be done here".into()),
    }
}

/// Small files in one answer: the length of a list, the list of what each looked like, and then their bytes in a row.
fn bundle(all: &[Option<(Value, Vec<u8>)>]) -> Vec<u8> {
    let list: Vec<&Value> = all.iter().map(|one| one.as_ref().map_or(&Value::Null, |(seen, _)| seen)).collect();
    let list = json!(list).to_string().into_bytes();
    let mut out = (list.len() as u32).to_be_bytes().to_vec();
    out.extend_from_slice(&list);
    all.iter().flatten().for_each(|(_, bytes)| out.extend_from_slice(bytes));
    out
}

fn unbundle(all: &[u8]) -> Option<Vec<Option<(Value, Vec<u8>)>>> {
    let (len, rest) = all.split_at_checked(4)?;
    let (list, mut rest) = rest.split_at_checked(u32::from_be_bytes(len.try_into().ok()?) as usize)?;
    let list: Vec<Value> = serde_json::from_slice(list).ok()?;
    let mut out = Vec::with_capacity(list.len());
    for seen in list {
        if seen.is_null() {
            out.push(None);
            continue;
        }
        let (bytes, more) = rest.split_at_checked(usize::try_from(seen["size"].as_u64()?).ok()?)?;
        rest = more;
        out.push(Some((seen, bytes.to_vec())));
    }
    rest.is_empty().then_some(out)
}

fn code(e: &io::Error) -> String {
    match e.kind() {
        io::ErrorKind::Interrupted => STOPPED,
        io::ErrorKind::PermissionDenied => "locked",
        _ => GONE,
    }
    .into()
}

// ---------------------------------------------------------------- fetching what is offered

/// The things of one offer, asked for one by one. A cut is waited out.
struct Fetch {
    inner: Weak<Inner>,
    from: DeviceId,
    offer: String,
}

impl Fetch {
    fn ask(&self, mut what: Value, most: usize) -> io::Result<Answer> {
        what["offer"] = self.offer.as_str().into();
        let begun = Instant::now();
        loop {
            let Some(inner) = self.inner.upgrade().filter(|i| !i.stopping()) else {
                return Err(io::ErrorKind::Interrupted.into());
            };
            // The report still goes, so that the other device knows what arrived.
            if what["do"] != "done" && lock(&inner.far).quit.contains(&self.offer) {
                return Err(io::ErrorKind::Interrupted.into());
            }
            let pause = match ask(&inner, self.from, &what, most) {
                Ok(answer) => return Ok(answer),
                Err(No::Cut) if begun.elapsed() < AWAY => 300,
                Err(No::Cut) => return Err(io::ErrorKind::ConnectionAborted.into()),
                Err(No::Said(why)) if why == BUSY => 100,
                Err(No::Said(why)) => {
                    return Err(match why.as_str() {
                        STOPPED => io::ErrorKind::Interrupted,
                        GONE => io::ErrorKind::NotFound,
                        "locked" | MAY_NOT => io::ErrorKind::PermissionDenied,
                        _ => io::ErrorKind::InvalidData,
                    }
                    .into());
                }
            };
            drop(inner);
            thread::sleep(Duration::from_millis(pause));
        }
    }
}

impl Source for Fetch {
    fn things(&self, i: usize, rel: &str, each: bool) -> io::Result<Value> {
        match self.ask(json!({"do": "things", "i": i, "rel": rel, "each": each}), WORDS)? {
            Answer::Words(v) => Ok(v),
            Answer::Bytes(_) => Err(io::ErrorKind::InvalidData.into()),
        }
    }

    fn bytes(&self, i: usize, rel: &str, from: u64, _: usize) -> io::Result<Vec<u8>> {
        match self.ask(json!({"do": "bytes", "i": i, "rel": rel, "from": from}), BLOCK)? {
            Answer::Bytes(b) => Ok(b),
            Answer::Words(_) => Err(io::ErrorKind::InvalidData.into()),
        }
    }

    fn many(&self, files: &[(usize, String)]) -> io::Result<Vec<Option<(Value, Vec<u8>)>>> {
        let bad = || io::Error::from(io::ErrorKind::InvalidData);
        // Long paths: then they come one by one.
        if files.iter().map(|(_, rel)| rel.len() * 2 + 32).sum::<usize>() > PIECE {
            return Ok(files.iter().map(|_| None).collect());
        }
        let answer = match self.ask(json!({"do": "many", "files": files}), BLOCK + (256 << 10)) {
            // A device that cannot do this yet gives them one by one.
            Err(e) if e.kind() == io::ErrorKind::InvalidData => return Ok(files.iter().map(|_| None).collect()),
            answer => answer?,
        };
        match answer {
            Answer::Bytes(b) => unbundle(&b).filter(|all| all.len() == files.len()).ok_or_else(bad),
            Answer::Words(_) => Err(bad()),
        }
    }

    fn done(&self, report: Value) {
        // It may be long, so the other device is only told that it is there, and comes for it.
        let key = (self.from, self.offer.clone());
        if let Some(inner) = self.inner.upgrade() {
            lock(&inner.far).reports.insert(key.clone(), report);
        }
        let _ = self.ask(json!({"do": "done"}), WORDS);
        if let Some(inner) = self.inner.upgrade() {
            let mut far = lock(&inner.far);
            far.reports.remove(&key);
            far.quit.remove(&key.1);
        }
    }
}

// ---------------------------------------------------------------- the pages' commands

/// Whether what was cut can go on now: not while the other device is away, or is no longer his.
pub(crate) fn mark_again(inner: &Inner, unfinished: &mut Value) {
    for one in unfinished.as_array_mut().into_iter().flatten() {
        let other = [&one["to"], &one["from"]].into_iter().find(|v| v["device"].is_string());
        if let Some(Err(_) | Ok(None)) = other.map(|v| match named(inner, v) {
            Some(Ok(id)) if here(inner, id) => Ok(Some(())),
            Some(Err(why)) => Err(why),
            _ => Ok(None),
        }) {
            one["again"] = false.into();
        }
    }
}

/// The other device a path or a call names.
pub(crate) fn named(inner: &Inner, v: &Value) -> Option<Result<DeviceId, String>> {
    let id = v["device"].as_str().filter(|d| *d != "here" && *d != hex(&inner.me.0))?;
    let known = unhex::<32>(id).map(DeviceId).filter(|id| inner.peer(id).is_some());
    Some(known.ok_or_else(|| "That device is not paired.".into()).and_then(|id| {
        if mine(inner, id) { Ok(id) } else { Err("That is not one of your own devices.".into()) }
    }))
}

/// `None`: that call is about this device.
pub(crate) fn command(inner: &Arc<Inner>, cmd: &str, args: &Value) -> Option<Result<Value, String>> {
    if cmd == "files_put"
        && let Some(of) = args["from"].as_array().into_iter().flatten().find_map(|f| named(inner, f))
    {
        return Some(of.and_then(|of| fetch(inner, of, args)));
    }
    if cmd == "files_put"
        && let Some(to) = named(inner, &args["to"])
    {
        return Some(to.and_then(|to| put(inner, to, args, None)));
    }
    if cmd == "files_again" {
        let explore = crate::explore::explorer(inner);
        let id = args["id"].as_str().unwrap_or_default();
        // One that is over for good says why itself, and so goes on below like one of this device alone.
        let (device, there) = explore.cut_with(id)?;
        let of = named(inner, &json!({"device": device}))?;
        return Some(of.and_then(|of| {
            if there { fetch_again(inner, of, id) } else { put_again(inner, of, id, None) }
        }));
    }
    if cmd == "files_undo"
        && let Some(undo) = args["undo"].as_str()
        && let Some((device, job)) = crate::explore::explorer(inner).offer_of(undo)
    {
        return Some(back(inner, undo, &device, &job));
    }
    let of = match named(inner, args)? {
        Ok(of) => of,
        Err(why) => return Some(Err(why)),
    };
    Some(match cmd {
        "files_home" | "files_list" | "files_folders" | "files_kinds" | "files_seen" => {
            let mut plain = args.clone();
            plain["device"] = "here".into();
            let what = json!({"do": "look", "cmd": cmd, "args": plain});
            // A look may be taken twice: when the way changed under it, it is.
            words(inner, of, &what)
                .or_else(|no| match no {
                    No::Cut if here(inner, of) => words(inner, of, &what),
                    no => Err(no),
                })
                .map(|mut found| {
                    // What can come from there can be shared from here, where there is a sheet for it.
                    if cmd == "files_home"
                        && let Some(can) = found["can"].as_array_mut()
                        && can.contains(&json!("copy_out"))
                        && crate::explore::explorer(inner).shares()
                    {
                        can.push("share".into());
                    }
                    found
                })
                .map_err(No::words)
        }
        "files_preview" => Ok(picture(inner, of, args)),
        "files_preview_drop" => {
            let mut far = lock(&inner.far);
            let before = far.pictures.len();
            far.pictures.retain(|p| p.of != of || args["path"] != p.path.as_str());
            Ok(json!({"dropped": before - far.pictures.len()}))
        }
        _ => Err("On another device you can look, and put things there. More is not possible yet.".into()),
    })
}

fn picture(inner: &Arc<Inner>, of: DeviceId, args: &Value) -> Value {
    let Some(path) = args["path"].as_str().filter(|_| args["moving"] != true) else {
        return json!({"form": "none"});
    };
    let side = args["side"].as_u64().unwrap_or(240);
    let begin = {
        let mut far = lock(&inner.far);
        far.pictures.retain(|p| p.of != of || p.path != path || p.side != side);
        far.pictures.push(Picture { of, path: path.into(), side });
        let more = far.painters < PAINTERS;
        far.painters += usize::from(more);
        more
    };
    if begin {
        let me = inner.clone();
        if !inner.spawn("portal-pictures", move || paint(&me)) {
            lock(&inner.far).painters -= 1;
        }
    }
    json!({"form": "none", "wait": true})
}

/// Fetches small pictures until none is asked for.
fn paint(inner: &Arc<Inner>) {
    loop {
        let next = {
            let mut far = lock(&inner.far);
            let next = if inner.stopping() { None } else { far.pictures.pop() };
            if next.is_none() {
                far.painters -= 1;
            }
            next
        };
        let Some(p) = next else { return };
        let mut told = fetch_picture(inner, &p).unwrap_or_else(|| json!({"form": "none"}));
        told["device"] = hex(&p.of.0).into();
        told["path"] = p.path.into();
        told["side"] = p.side.into();
        told["moving"] = false.into();
        if !inner.stopping() {
            inner.emit("files_preview_ready", told);
        }
    }
}

fn fetch_picture(inner: &Arc<Inner>, p: &Picture) -> Option<Value> {
    let said = words(inner, p.of, &json!({"do": "picture", "path": p.path, "side": p.side})).ok()?;
    let file = said["file"].as_str()?;
    // Kept here under a name of this device's own making. The other's name changes when the file does.
    let key = hex(&Sha256::digest(format!("{} {file}", hex(&p.of.0)))[..16]);
    let explore = crate::explore::explorer(inner);
    if let Some(kept) = explore.kept_picture(&key) {
        return Some(kept);
    }
    let Ok(Answer::Bytes(bytes)) = ask(inner, p.of, &json!({"do": "picture_bytes", "file": file}), PICTURE) else {
        return None;
    };
    let ext = match bytes.get(..4)? {
        [0xff, 0xd8, ..] => "jpg",
        [0x89, b'P', b'N', b'G'] => "png",
        b"RIFF" => "webp",
        _ => return None,
    };
    explore.keep_picture(&key, &Made { form: "picture".into(), ext: ext.into(), bytes, more: Value::Null })
}

/// An error in his words while that device is away; it is called then.
pub(crate) fn reachable(inner: &Inner, of: DeviceId) -> Result<(), String> {
    if here(inner, of) {
        return Ok(());
    }
    inner.nudge(of);
    Err(No::Cut.words())
}

/// Things of another device into a folder here. That device does it, by the same way and with the same care as if it was
/// asked for over there; this one keeps the job, tells how it goes, and can stop it and take it back.
fn fetch(inner: &Arc<Inner>, of: DeviceId, args: &Value) -> Result<Value, String> {
    if named(inner, &args["to"]).is_some() {
        return Err("From another device things can only be brought here".into());
    }
    let mut from = Vec::new();
    for f in args["from"].as_array().into_iter().flatten() {
        match named(inner, f) {
            Some(Ok(id)) if id == of => from.push(f["path"].as_str().unwrap_or_default().to_owned()),
            _ => return Err("Things of two devices cannot be brought at once".into()),
        }
    }
    if !args["ticket"].is_null() {
        return Err("Things of two devices cannot be brought at once".into());
    }
    if !here(inner, of) {
        inner.nudge(of);
        return Err(No::Cut.words());
    }
    let wanted = crate::explore::explorer(inner).wanted(args, &hex(&of.0), &from)?;
    bring(inner, of, wanted, &from, None)
}

fn fetch_again(inner: &Arc<Inner>, of: DeviceId, id: &str) -> Result<Value, String> {
    if !here(inner, of) {
        inner.nudge(of);
        return Err(No::Cut.words());
    }
    let (wanted, from, far) = crate::explore::explorer(inner).wanted_again(id)?;
    bring(inner, of, wanted, &from, far)
}

pub(crate) fn bring(inner: &Arc<Inner>, of: DeviceId, wanted: Wanted, from: &[String], again: Option<String>) -> Result<Value, String> {
    let explore = crate::explore::explorer(inner);
    let what = json!({"do": "give", "key": wanted.id, "from": from, "how": wanted.how(), "to": wanted.to, "again": again});
    let said = match words(inner, of, &what) {
        Ok(said) => said,
        // It may be at it all the same: that is asked below.
        Err(No::Cut) => Value::Null,
        Err(no) => {
            explore.wanted_over(&wanted, "failed", 1);
            return Err(no.words());
        }
    };
    let (answer, me) = (json!({"job": wanted.id, "how": wanted.how()}), inner.clone());
    let wanted = Arc::new(wanted);
    let mine = wanted.clone();
    let job = said["job"].as_str().map(String::from);
    if !inner.spawn("portal-far", move || follow(&me, of, &mine, &said)) {
        if let Some(job) = job {
            let _ = words(inner, of, &json!({"do": "stop", "offer": job}));
        }
        explore.wanted_over(&wanted, "failed", 1);
        return Err("That could not be begun".into());
    }
    Ok(answer)
}

/// Tells here how it goes over there, until it ends.
fn follow(inner: &Arc<Inner>, of: DeviceId, wanted: &Wanted, said: &Value) {
    let explore = crate::explore::explorer(inner);
    let from = hex(&of.0);
    let mut job: Option<String> = None;
    let mut known = |now: &Value| {
        if job.is_none()
            && let Some(id) = now["job"].as_str()
            && explore.wanted_taken(wanted, &from, id).is_ok()
        {
            job = Some(id.to_owned());
        }
        job.clone()
    };
    let mut offer = known(said);
    let (mut away, mut before, mut quit) = (None::<Instant>, Value::Null, false);
    let why = loop {
        if inner.stopping() {
            return;
        }
        if wanted.stopped()
            && !quit
            && let Some(offer) = &offer
        {
            lock(&inner.far).quit.insert(offer.clone());
            quit = words(inner, of, &json!({"do": "stop", "offer": offer})).is_ok_and(|_| true);
        }
        match words(inner, of, &json!({"do": "given", "key": wanted.id})) {
            Ok(mut now) => {
                away = None;
                offer = known(&now);
                if now["what"].is_null() || now == before {
                    thread::sleep(Duration::from_millis(200));
                    continue;
                }
                before = now.clone();
                now["job"] = wanted.id.as_str().into();
                now["from"] = json!({"device": from});
                now["to"] = json!({"device": "here", "path": wanted.to});
                if !now["undo"].is_null() {
                    now["undo"] = wanted.id.as_str().into();
                }
                if !now["again"].is_null() {
                    now["again"] = wanted.id.as_str().into();
                }
                let over = now["state"] != "moving";
                if over {
                    let left = now["failed"].as_array().map_or(0, Vec::len);
                    explore.wanted_over(wanted, now["state"].as_str().unwrap_or("failed"), left);
                    inner.emit("files_changed", json!({"device": from, "path": ""}));
                }
                if wanted.lent() {
                    crate::sharing::told(inner, wanted, &mut now);
                }
                inner.emit("files_job", now);
                if over {
                    return;
                }
            }
            Err(No::Said(why)) if why == BUSY => {}
            Err(No::Said(why)) if why == GONE => {
                break "The other device was started anew. What had arrived whole is here";
            }
            Err(No::Said(_)) => break "That device does not count this one as yours any more",
            Err(No::Cut) => {
                let since = *away.get_or_insert_with(Instant::now);
                if wanted.stopped() || since.elapsed() > AWAY {
                    break "The other device went away. What had arrived whole is here";
                }
            }
        }
        thread::sleep(Duration::from_millis(200));
    };
    if let Some(offer) = &offer {
        // Nothing of it goes on here without him seeing it.
        lock(&inner.far).quit.insert(offer.clone());
    }
    let state = if wanted.stopped() { "stopped" } else { "failed" };
    explore.wanted_over(wanted, state, 1);
    let mut told = json!({
        "job": wanted.id, "what": wanted.how(), "from": {"device": from}, "to": {"device": "here", "path": wanted.to},
        "name": "", "done": before["done"].as_u64().unwrap_or(0), "total": before["total"].as_u64().unwrap_or(0),
        "state": state, "count": 0, "kept_both": [], "failed": [{"path": wanted.to, "why": why}],
    });
    if offer.is_some() {
        told["undo"] = wanted.id.as_str().into();
    }
    if !wanted.stopped() {
        told["again"] = wanted.id.as_str().into();
    }
    if wanted.lent() {
        crate::sharing::told(inner, wanted, &mut told);
    }
    inner.emit("files_job", told);
}

fn put(inner: &Arc<Inner>, to: DeviceId, args: &Value, asked: Option<joyportal_explore::Tell>) -> Result<Value, String> {
    let dest = args["to"]["path"].as_str().unwrap_or_default();
    if !here(inner, to) {
        inner.nudge(to);
        return Err(No::Cut.words());
    }
    let explore = crate::explore::explorer(inner);
    let offer = explore.offer(args, &hex(&to.0), dest, asked)?;
    send(inner, to, explore, offer, None)
}

/// A cut job goes on: the other device knows by its own diary what it has.
fn put_again(inner: &Arc<Inner>, to: DeviceId, id: &str, asked: Option<joyportal_explore::Tell>) -> Result<Value, String> {
    if !here(inner, to) {
        inner.nudge(to);
        return Err(No::Cut.words());
    }
    let explore = crate::explore::explorer(inner);
    let (offer, far) = explore.offer_again(id, asked)?;
    send(inner, to, explore, offer, far)
}

/// What another device asked for here, and wants to go on: only for that one, and only its own.
fn give_again(inner: &Arc<Inner>, by: DeviceId, old: &str, tell: joyportal_explore::Tell) -> Result<Value, String> {
    if !crate::explore::explorer(inner).offer_asked(old, &hex(&by.0)) {
        return Err("That cannot be carried on any more".into());
    }
    // This one may not have noticed yet that the other device began anew.
    let begun = Instant::now();
    loop {
        let Some(still) = lock(&inner.far).offers.get(old).cloned() else { break };
        still.offer.stop();
        if begun.elapsed() > Duration::from_secs(20) || inner.stopping() {
            return Err("That is still under way".into());
        }
        thread::sleep(Duration::from_millis(50));
    }
    put_again(inner, by, old, Some(tell))
}

fn send(inner: &Arc<Inner>, to: DeviceId, explore: Arc<Explore>, offer: Arc<Offer>, again: Option<String>) -> Result<Value, String> {
    let offering = Arc::new(Offering { offer: offer.clone(), taken: AtomicBool::new(false), ended: AtomicBool::new(false) });
    lock(&inner.far).offers.insert(offer.id.clone(), offering.clone());
    let what = json!({"do": "put", "offer": offer.id, "sizes": offer.sizes(), "to": offer.to, "again": again, "gone": offer.gone()});
    let job = words(inner, to, &what).map_err(No::words).and_then(|said| {
        let job = said["job"].as_str().ok_or("That device gave no answer that makes sense")?.to_owned();
        explore.offer_taken(&offer, &job)?;
        Ok(job)
    });
    let job = match job {
        Ok(job) => job,
        Err(why) => {
            lock(&inner.far).offers.remove(&offer.id);
            explore.offer_dropped(&offer);
            return Err(why);
        }
    };
    offering.taken.store(true, Ordering::SeqCst);
    let (me, offering_of) = (inner.clone(), offering.clone());
    if !inner.spawn("portal-offer", move || guard(&me, to, &explore, &offering, &job)) {
        over(inner, &crate::explore::explorer(inner), &offering_of, "That could not be begun");
        return Err("That could not be begun".into());
    }
    Ok(json!({"job": offer.id, "how": offer.how()}))
}

fn over(inner: &Inner, explore: &Explore, offering: &Offering, why: &str) {
    if lock(&inner.far).offers.remove(&offering.offer.id).is_some() {
        explore.offer_over(&offering.offer, Err(why.into()));
        offering.ended.store(true, Ordering::SeqCst);
    }
}

/// Sees to it that an offer ends, also when the other device never says so.
fn guard(inner: &Arc<Inner>, to: DeviceId, explore: &Explore, offering: &Offering, job: &str) {
    let offer = &offering.offer;
    let (mut away, mut looked, mut silent) = (None::<Instant>, Instant::now(), false);
    while !offering.ended.load(Ordering::SeqCst) {
        thread::sleep(Duration::from_millis(200));
        if inner.stopping() {
            // Also what is being gone through right now ends, with the originals where they are.
            return offer.stop();
        }
        if !lock(&inner.far).offers.contains_key(&offer.id) {
            continue;
        }
        if !mine(inner, to) {
            return over(inner, explore, offering, "That is no longer one of your own devices");
        }
        if !here(inner, to) {
            let since = *away.get_or_insert_with(Instant::now);
            if offer.stopped() || since.elapsed() > AWAY {
                return over(inner, explore, offering, "The other device went away. What had arrived whole is there");
            }
            inner.nudge(to);
            continue;
        }
        away = None;
        if looked.elapsed() > Duration::from_secs(if offer.stopped() { 1 } else { 5 }) {
            looked = Instant::now();
            // Not going and not done: it was started anew. Asked twice, for the word that it is done may be on its way.
            let over_there = match words(inner, to, &json!({"do": "going", "job": job})) {
                Ok(v) => v["going"] == false,
                Err(No::Said(why)) if why == MAY_NOT => {
                    return over(inner, explore, offering, "That device does not count this one as yours any more");
                }
                Err(_) => false,
            };
            if over_there && silent {
                return over(inner, explore, offering, "The other device was started anew. What had arrived whole is there");
            }
            silent = over_there;
        }
    }
}

/// One step back for both devices.
fn back(inner: &Arc<Inner>, undo: &str, device: &str, job: &str) -> Result<Value, String> {
    let to = named(inner, &json!({"device": device})).ok_or("That cannot be taken back any more")??;
    if !here(inner, to) {
        inner.nudge(to);
        return Err("That device cannot be reached right now, so it cannot be taken back yet.".into());
    }
    // First the originals: what is over there goes only when he has them again.
    let stayed = crate::explore::explorer(inner).offer_undo(undo)?;
    if !stayed.is_empty() {
        return Ok(json!({"back": 0, "stayed": stayed}));
    }
    let said = words(inner, to, &json!({"do": "undo", "job": job})).map_err(No::words)?;
    inner.emit("files_changed", json!({"device": device, "path": ""}));
    Ok(said)
}
