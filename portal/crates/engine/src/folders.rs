//! Folders kept the same between own devices (contract 1.17): it carries the frames of the folder service, says whom
//! to trust, and makes its answers readable for the pages. What happens to files is decided in `crates/sync` alone.
//!
//! **One line for each device, on one conversation.** The device with the smaller key begins it and gives it a number;
//! the other follows the first frame with a number it has not seen. Without that, two connections between the same two
//! devices would let each side wait on another one. A frame that cannot be sent ends the line, never less.

use std::{
    collections::{HashMap, HashSet, VecDeque},
    fs::File,
    io::{Read, Seek},
    path::{Path, PathBuf},
    sync::{
        Arc, Weak,
        atomic::{AtomicBool, Ordering},
        mpsc::{self, Receiver, RecvTimeoutError, Sender, sync_channel},
    },
    thread,
    time::{Duration, Instant},
};

use joyportal_contract::{
    DeviceId, Kind, Lane, Message,
    messages::{SyncData, SyncTalk},
    wire::Bytes,
};
use joyportal_link::{LinkError, SendError, Talk, lock};
use joyportal_sync::{
    diary::What,
    disk::{Refuse, SIDE, Why},
    hub::{self, Double, Event, Fid, Hub, Line, Mode, Now, Offer, Old, Pace, Reason, State, Undo, Vanished},
};
use serde_json::{Value, json};
use sha2::{Digest, Sha256};

use crate::{
    core::{Inner, hex, random, unhex},
    facts,
    folder_map::{self, Want},
    folder_move,
    folder_record::Record,
    pictures,
    watch::base64,
};

/// Frames of the service that wait in front of the lanes. When they are full it notices that the line is slow.
const WAITING: usize = 8;
/// At most this many bytes of ours wait in the files lane, so that ordinary sending beside us always finds room.
const AHEAD: usize = 480_000;
/// How long to wait before a line that ended by itself is begun again, at first and at most.
const AGAIN: Duration = Duration::from_secs(2);
const AGAIN_MAX: Duration = Duration::from_secs(300);
/// Numbers of ended lines that are remembered, so that a late frame does not begin one again.
const OVER_MAX: usize = 64;
/// Changes of one folder are told together.
const TOGETHER: Duration = Duration::from_millis(150);

struct Running {
    number: u64,
    talk: Arc<Talk>,
    from: Sender<Vec<u8>>,
    alive: Arc<AtomicBool>,
    began: Instant,
}

#[derive(Default)]
pub(crate) struct Folders {
    hub: Option<Hub>,
    record: Option<Record>,
    lines: HashMap<DeviceId, Running>,
    over: VecDeque<u64>,
    /// When a line that ended by itself may begin again, and the pause after that.
    again: HashMap<DeviceId, (Instant, Duration)>,
    /// Choices that can be taken back, by the number the page got.
    undo: VecDeque<(u64, Fid, Undo)>,
    /// The end of the last part of history that was shown.
    shown: HashMap<Fid, Old>,
    asked: u64,
    /// Devices whose Joy Portal is of another version, and whether it is the newer one: nothing is exchanged with them.
    versions: HashMap<u64, bool>,
}

impl Folders {
    fn end(&mut self, peer: &DeviceId) -> Option<Running> {
        let line = self.lines.remove(peer)?;
        line.alive.store(false, Ordering::SeqCst);
        self.over.push_back(line.number);
        if self.over.len() > OVER_MAX {
            self.over.pop_front();
        }
        Some(line)
    }
}

/// What the service calls a device.
pub(crate) fn number(id: &DeviceId) -> u64 {
    let hash = Sha256::digest(id.0);
    u64::from_le_bytes(std::array::from_fn(|i| hash[i]))
}

/// The own devices here and their numbers. Those whose number is not theirs alone are left out: nobody could tell them
/// apart, and one could be given what is meant for the other.
pub(crate) fn own(inner: &Inner) -> Vec<(DeviceId, u64)> {
    let peers: Vec<(DeviceId, bool)> =
        lock(&inner.door).peers().map(|(id, p)| (*id, p.rights.is_mine())).collect();
    let mut times: HashMap<u64, usize> = HashMap::from([(number(&inner.me), 1)]);
    for (id, _) in &peers {
        *times.entry(number(id)).or_default() += 1;
    }
    let own = peers.into_iter().filter(|p| p.1).map(|(id, _)| (id, number(&id)));
    own.filter(|(_, n)| times[n] == 1).collect()
}

pub(crate) fn hub_of(inner: &Inner) -> Result<Hub, String> {
    lock(&inner.folders).hub.clone().ok_or_else(|| "Shared folders are not running.".into())
}

/// `known`: the list of paired devices could be read. Only then does somebody missing from it count as removed.
/// `record`: where to write down what was taken away or renamed here, see [`crate::folder_record`].
pub(crate) fn start(inner: &Arc<Inner>, known: bool, record: Option<PathBuf>) {
    let dir = inner.data_dir.join("folders");
    let (hub, events) = match Hub::start(&dir, number(&inner.me), inner.card.name.as_str()) {
        Ok(started) => started,
        Err(e) => return inner.error(&format!("Shared folders could not start: {e}")),
    };
    if known {
        // A removal that a stop interrupted.
        let own: HashSet<u64> = own(inner).into_iter().map(|o| o.1).collect();
        let shared: HashSet<u64> = hub.folders().into_iter().flat_map(|f| f.with).collect();
        for gone in shared.difference(&own) {
            let _ = hub.drop_device(*gone);
        }
    }
    {
        let mut f = lock(&inner.folders);
        f.record = record.map(|dir| Record::start(hub.clone(), dir));
        f.hub = Some(hub);
    }
    let me = Arc::downgrade(inner);
    thread::spawn(move || tell(&me, &events));
    let me = inner.clone();
    inner.spawn("portal-folder-map", move || folder_map::keep(&me));
}

/// Before the threads are waited for.
pub(crate) fn shut_down(inner: &Inner) {
    folder_map::stir(inner);
    // Nothing is taken or let go of while the service ends.
    let _alone = inner.folder_map.alone();
    let (hub, record) = {
        let mut f = lock(&inner.folders);
        let all: Vec<DeviceId> = f.lines.keys().copied().collect();
        for peer in all {
            f.end(&peer);
        }
        (f.hub.take(), f.record.take())
    };
    if let Some(hub) = hub {
        hub.stop();
    }
    // Not before: while the service runs, the record may still be waiting for its answer.
    drop(record);
}

/// Something changed in a folder, or one is not kept any more.
pub(crate) fn ring(inner: &Inner) {
    if let Some(r) = &lock(&inner.folders).record {
        r.ring();
    }
}

fn tell(me: &Weak<Inner>, events: &Receiver<Event>) {
    let mut changed: Vec<Fid> = Vec::new();
    let mut since = Instant::now();
    let mut told = HashSet::new();
    loop {
        let next = if changed.is_empty() {
            events.recv().map_err(|_| RecvTimeoutError::Disconnected)
        } else {
            events.recv_timeout(TOGETHER.saturating_sub(since.elapsed()))
        };
        let Some(inner) = me.upgrade() else { return };
        match next {
            Ok(Event::Changed(f)) => {
                if changed.is_empty() {
                    since = Instant::now();
                }
                if !changed.contains(&f) {
                    changed.push(f);
                }
            }
            // It lands by itself, or the event `folder_offer` asks about it.
            Ok(Event::Offered(_)) => folder_map::stir(&inner),
            Ok(Event::OtherVersion { device, newer }) => {
                lock(&inner.folders).versions.insert(device, newer);
                // It comes with every try to connect.
                if told.insert((device, newer)) {
                    inner.emit("folder_version", json!({"id": who(&inner).get(&device), "newer": newer}));
                }
            }
            Err(RecvTimeoutError::Timeout) => {}
            Err(RecvTimeoutError::Disconnected) => return,
        }
        if !changed.is_empty() && since.elapsed() >= TOGETHER {
            ring(&inner);
            for f in changed.drain(..) {
                inner.emit("folder", json!({"id": hex(&f)}));
            }
            folder_map::stir(&inner);
        }
    }
}

// ---------------------------------------------------------------- the line

/// Begin a line with this device if it is time: each calls the other its own, and none runs. Harmless at any time.
pub(crate) fn meet(inner: &Arc<Inner>, peer: DeviceId) {
    if inner.me > peer || inner.stopping() {
        return;
    }
    let mine = inner.peer(&peer).is_some_and(|p| p.rights.is_mine());
    let ours = inner.state().you_may.get(&peer).is_some_and(|r| r.is_mine());
    if !mine || !ours {
        return;
    }
    let talks = inner.talks(peer);
    let fit = |t: &&Arc<Talk>| t.is_ready() && !t.retiring() && t.knows(Kind::SyncTalk);
    let Some(talk) = talks.iter().rev().find(fit) else { return };
    let mut f = lock(&inner.folders);
    let stands = |r: &Running| talks.iter().any(|t| Arc::ptr_eq(t, &r.talk)) && !r.talk.retiring();
    if f.lines.get(&peer).is_some_and(stands) || f.again.get(&peer).is_some_and(|(at, _)| Instant::now() < *at) {
        return;
    }
    begin(inner, &mut f, talk, u64::from_le_bytes(random()));
}

/// A new conversation: whatever ended a line on an older one is no reason to wait.
pub(crate) fn ready(inner: &Arc<Inner>, peer: DeviceId) {
    lock(&inner.folders).again.remove(&peer);
    meet(inner, peer);
    folder_map::stir(inner);
}

/// Lines that ended by themselves, when their pause is over.
pub(crate) fn pass(inner: &Arc<Inner>) {
    let due: Vec<DeviceId> = {
        let f = lock(&inner.folders);
        let now = Instant::now();
        f.again.iter().filter(|(p, (at, _))| *at <= now && !f.lines.contains_key(*p)).map(|(p, _)| *p).collect()
    };
    for peer in due {
        meet(inner, peer);
    }
}

fn begin(inner: &Arc<Inner>, f: &mut Folders, talk: &Arc<Talk>, line: u64) -> bool {
    let peer = talk.peer();
    let Some(hub) = f.hub.clone() else { return false };
    let Some((_, device)) = own(inner).into_iter().find(|o| o.0 == peer) else { return false };
    f.end(&peer);
    f.versions.remove(&device);
    let ((quick, small), (bulk, large)) = (sync_channel(WAITING), sync_channel(WAITING));
    let (to, from) = mpsc::channel();
    let alive = Arc::new(AtomicBool::new(true));
    for (frames, big) in [(small, false), (large, true)] {
        let (me, talk, alive) = (Arc::downgrade(inner), talk.clone(), alive.clone());
        // Not among the threads that are waited for at the end: they go when the service lets go of the line.
        thread::spawn(move || carry(&me, &talk, line, &frames, big, &alive));
    }
    let name = inner.peer(&peer).map(|p| p.name.as_str().to_owned()).unwrap_or_default();
    hub.connect(device, &name, Line { quick, bulk, from });
    f.lines.insert(peer, Running { number: line, talk: talk.clone(), from: to, alive, began: Instant::now() });
    true
}

fn carry(me: &Weak<Inner>, talk: &Arc<Talk>, line: u64, frames: &Receiver<Vec<u8>>, big: bool, alive: &AtomicBool) {
    while let Ok(bytes) = frames.recv() {
        let Ok(bytes) = Bytes::new(bytes) else { break };
        let m: Message = if big { SyncData { line, bytes }.into() } else { SyncTalk { line, bytes }.into() };
        loop {
            if !alive.load(Ordering::SeqCst) || me.upgrade().is_none_or(|i| i.stopping()) {
                return;
            }
            if big && talk.link().room(Lane::Files) + AHEAD < portal_net::FILES_ROOM {
                thread::sleep(Duration::from_millis(3));
                continue;
            }
            match talk.send(&m) {
                Ok(()) => break,
                Err(SendError::Link(LinkError::Full)) => thread::sleep(Duration::from_millis(2)),
                Err(_) => {
                    if let Some(inner) = me.upgrade() {
                        ended(&inner, talk, line);
                    }
                    return;
                }
            }
        }
    }
    // The service let go of the line by itself: something that came over it made no sense.
    if alive.load(Ordering::SeqCst)
        && let Some(inner) = me.upgrade()
    {
        ended(&inner, talk, line);
    }
}

/// A line ended although its conversation goes on. The other side is told, and it begins again after a pause.
fn ended(inner: &Inner, talk: &Arc<Talk>, line: u64) {
    let peer = talk.peer();
    {
        let mut f = lock(&inner.folders);
        if f.lines.get(&peer).is_none_or(|r| r.number != line) {
            return;
        }
        let lasted = f.end(&peer).is_some_and(|r| r.began.elapsed() > Duration::from_secs(60));
        let pause = f.again.get(&peer).filter(|_| !lasted).map_or(AGAIN, |a| a.1);
        f.again.insert(peer, (Instant::now() + pause, (pause * 2).min(AGAIN_MAX)));
    }
    say_over(talk, line);
}

fn say_over(talk: &Talk, line: u64) {
    if let Ok(bytes) = Bytes::new(Vec::new()) {
        let _ = talk.send(&SyncTalk { line, bytes }.into());
    }
}

/// A frame came. The door has seen that it is from an own device.
pub(crate) fn came(inner: &Arc<Inner>, talk: &Arc<Talk>, line: u64, bytes: &[u8], quick: bool) {
    let peer = talk.peer();
    {
        let mut f = lock(&inner.folders);
        let runs = f.lines.get(&peer).is_some_and(|r| r.number == line && Arc::ptr_eq(&r.talk, talk));
        if !runs {
            // Only the device with the smaller key begins one, and never with a number that was used up.
            let new = peer < inner.me && quick && !bytes.is_empty() && !f.over.contains(&line);
            if !new || !begin(inner, &mut f, talk, line) {
                drop(f);
                // It takes a line for running that does not: told so, it begins another.
                if quick && !bytes.is_empty() {
                    say_over(talk, line);
                }
                return;
            }
        }
        if !bytes.is_empty() {
            if f.lines.get(&peer).is_some_and(|r| r.from.send(bytes.to_vec()).is_ok()) {
                return;
            }
            // Its reader is gone: below.
        }
    }
    ended(inner, talk, line);
}

/// That device refused one of our frames: it no longer calls us its own, or never knew of folders.
pub(crate) fn refused(inner: &Inner, talk: &Arc<Talk>) {
    let line = lock(&inner.folders).lines.get(&talk.peer()).filter(|r| Arc::ptr_eq(&r.talk, talk)).map(|r| r.number);
    if let Some(line) = line {
        ended(inner, talk, line);
    }
}

/// This conversation is over, or one of the two no longer calls the other its own.
pub(crate) fn closed(inner: &Arc<Inner>, talk: &Arc<Talk>) {
    let peer = talk.peer();
    {
        let mut f = lock(&inner.folders);
        if f.lines.get(&peer).is_some_and(|r| Arc::ptr_eq(&r.talk, talk)) {
            f.end(&peer);
            f.again.remove(&peer);
        }
    }
    folder_map::closed(inner, talk);
    meet(inner, peer);
}

/// The owner removed it, or no longer calls it their own: nothing is shared with it any more, also after pairing again.
pub(crate) fn forget_device(inner: &Inner, id: DeviceId) {
    folder_map::forget_device(inner, id);
    let hub = {
        let mut f = lock(&inner.folders);
        f.end(&id);
        f.again.remove(&id);
        f.hub.clone()
    };
    let twin = lock(&inner.door).peers().any(|(p, _)| *p != id && number(p) == number(&id));
    if let Some(hub) = hub.filter(|_| !twin)
        && let Err(e) = hub.drop_device(number(&id))
    {
        inner.error(&format!("That it no longer shares your folders could not be saved: {e}"));
    }
}

// ---------------------------------------------------------------- commands

const NO_FOLDER: &str = "That folder is not shared here.";
const CHANGED: &str = "Something changed meanwhile. Look again.";

fn ms(ns: i64) -> i64 {
    ns / 1_000_000
}

/// Numbers of devices as the pages know devices.
fn who(inner: &Inner) -> HashMap<u64, String> {
    let mut all: HashMap<u64, String> = own(inner).into_iter().map(|(id, n)| (n, hex(&id.0))).collect();
    all.insert(number(&inner.me), hex(&inner.me.0));
    all
}

fn mode_word(m: Mode) -> &'static str {
    match m {
        Mode::Same => "same",
        Mode::Give => "give",
        Mode::Keep => "keep",
    }
}

pub(crate) fn why_not(r: Refuse) -> String {
    match r {
        Refuse::NotThere => "It is not there.".into(),
        Refuse::Other(by) => format!("{by} already keeps this folder the same. Two at once would fight."),
        Refuse::Nested(f) => format!("It lies inside a shared folder, or has one inside: {f}"),
        Refuse::System => "This is not a folder for sharing. Choose one of your own.".into(),
        Refuse::Newer => "A newer Joy Portal has kept this folder. Update this one first.".into(),
        Refuse::Broken(why) => format!("The disk did not work: {why}"),
    }
}

fn now_json(now: &Now) -> Value {
    let (word, more) = match now {
        Now::Paused => ("paused", json!({})),
        Now::DriveAway => ("drive_away", json!({})),
        Now::NotFound => ("not_found", json!({})),
        Now::Trouble(text) => ("trouble", json!({"text": text})),
        Now::Vanished(n) => ("vanished", json!({"files": n})),
        Now::NoRoom(n) => ("no_room", json!({"bytes": n})),
        Now::Looking => ("looking", json!({})),
        Now::Coming { files, bytes } => ("coming", json!({"files": files, "bytes": bytes})),
        Now::Held(n) => ("held", json!({"files": n})),
        Now::Giving => ("giving", json!({})),
        Now::Alone => ("alone", json!({})),
        Now::Same => ("same", json!({})),
    };
    let mut out = more;
    out["is"] = word.into();
    out
}

fn shown_as(d: &Double) -> String {
    hex(&d.hashes.0) + &hex(&d.hashes.1)
}

fn state_json(s: &State, who: &HashMap<u64, String>) -> Value {
    let reason = |r: Reason| match r {
        Reason::Busy => "busy",
        Reason::Zeros => "zeros",
        Reason::Link => "link",
        Reason::Capitals => "capitals",
        Reason::Working => "working",
        Reason::NoPlace => "no_place",
    };
    json!({
        "now": now_json(&s.now), "files": s.files, "bytes": s.bytes, "apart": s.apart, "lost": s.lost,
        "receives": s.receives, "extra": s.extra, "happened": s.happened,
        "with": s.with.iter().map(|w| json!({
            "id": who.get(&w.device), "name": w.name, "here": w.here, "joined": w.joined, "has_all": w.has_all,
            "lacks": w.lacks.map(|(files, bytes)| json!({"files": files, "bytes": bytes})), "short": w.short,
            "left_out": w.left_out, "resting": w.resting, "last_ms": ms(w.last), "receives": w.receives,
        })).collect::<Vec<_>>(),
        "doubles": s.doubles.iter().map(|d| json!({
            "main": d.main, "other": d.other, "from": d.from, "times_ms": [ms(d.times.0), ms(d.times.1)],
            "sizes": [d.sizes.0, d.sizes.1], "shown": shown_as(d),
            "same": d.hashes.0 == d.hashes.1,
        })).collect::<Vec<_>>(),
        "moving": s.moving.iter().map(|m| json!({"path": m.path, "done": m.done, "size": m.size})).collect::<Vec<_>>(),
        "stuck": s.stuck.iter().map(|x| json!({"path": x.path, "why": reason(x.why)})).collect::<Vec<_>>(),
        "vanished": s.vanished.iter().map(|v| json!({
            "id": who.get(&v.device), "files": v.files, "bytes": v.bytes, "names": v.names, "when_ms": ms(v.when),
            "what": hex(&v.what), "damaged": v.damaged, "earlier": v.earlier,
        })).collect::<Vec<_>>(),
    })
}

fn folder_json(inner: &Inner, hub: &Hub, f: &hub::Setup, who: &HashMap<u64, String>) -> Value {
    let mut out = state_json(&hub.state(&f.id).unwrap_or_default(), who);
    out["id"] = hex(&f.id).into();
    out["name"] = f.name.as_str().into();
    out["path"] = f.path.to_string_lossy().into();
    out["mode"] = mode_word(f.mode).into();
    out["paused"] = f.paused.into();
    out["leave_out"] = json!(f.skip);
    folder_map::about(inner, f, &mut out);
    out
}

pub(crate) fn offer_json(inner: &Inner, o: &Offer) -> Value {
    json!({"id": hex(&o.id), "name": o.name, "mode": mode_word(o.mode), "from": who(inner).get(&o.from),
           "files": o.files, "bytes": o.bytes, "receives": o.receives})
}

/// What happened in one sitting. `here` is this device; nothing: not known, or nobody did it.
fn happened_json(e: &hub::Happened, me: u64, who: &HashMap<u64, String>) -> Value {
    let device = if e.device == me { Some("here") } else { who.get(&e.device).map(String::as_str) };
    json!({
        "n": e.n, "device": device, "from_ms": ms(e.time.0), "to_ms": ms(e.time.1), "made": e.made, "changed": e.changed,
        "renamed": e.renamed, "deleted": e.deleted, "bytes": e.bytes, "growing": e.growing, "back": e.back,
        "undoes": e.undoes, "undone": e.undone, "since": e.since,
        "names": e.names.iter().map(|(path, what)| json!({"path": path, "what": what_word(*what)})).collect::<Vec<_>>(),
    })
}

fn what_word(w: What) -> &'static str {
    match w {
        What::Made => "made",
        What::Changed => "changed",
        What::Renamed => "renamed",
        What::Deleted => "deleted",
    }
}

fn text<'a>(args: &'a Value, key: &str) -> Result<&'a str, String> {
    args[key].as_str().ok_or_else(|| format!("\"{key}\" is missing."))
}

fn flag(args: &Value, key: &str) -> Result<bool, String> {
    args[key].as_bool().ok_or_else(|| format!("\"{key}\" is missing."))
}

fn words(args: &Value, key: &str) -> Vec<String> {
    args[key].as_array().into_iter().flatten().filter_map(|v| v.as_str().map(str::to_owned)).collect()
}

/// The same, where one that is no text must not be passed over: he would think that it was heard.
fn all_words(args: &Value, key: &str) -> Result<Vec<String>, String> {
    match &args[key] {
        Value::Null => Ok(vec![]),
        Value::Array(all) if all.iter().all(Value::is_string) => Ok(words(args, key)),
        _ => Err(format!("\"{key}\" is not a list of texts.")),
    }
}

fn whole_path(args: &Value) -> Result<PathBuf, String> {
    let path = PathBuf::from(text(args, "path")?);
    path.is_absolute().then_some(path).ok_or_else(|| "Choose a whole folder path.".into())
}

fn folder(hub: &Hub, args: &Value) -> Result<hub::Setup, String> {
    let id = unhex::<16>(text(args, "id")?);
    hub.folders().into_iter().find(|f| Some(f.id) == id).ok_or_else(|| NO_FOLDER.into())
}

/// An own device.
fn device(inner: &Inner, id: &str) -> Result<DeviceId, String> {
    let id = unhex::<32>(id).map(DeviceId);
    let found = own(inner).into_iter().find(|o| Some(o.0) == id);
    found.map(|o| o.0).ok_or_else(|| "Folders are shared only with devices that are yours.".into())
}

/// The same for what helps when a move cannot be made good, because a drive is away for good: it can be let go of, or
/// shown where it lies.
fn at_rest(inner: &Inner, f: hub::Setup) -> Result<hub::Setup, String> {
    if folder_map::at_it(inner, &f.id) { stays(inner, f) } else { Ok(f) }
}

/// Nothing else is done with a folder while it is on its way to another place.
fn stays(inner: &Inner, f: hub::Setup) -> Result<hub::Setup, String> {
    if folder_map::at_it(inner, &f.id) {
        return Err("It is being moved to another place. Wait until that is done.".into());
    }
    if folder_map::is_moving(inner, &f.id) {
        return Err("Its drive went away while it was being moved. It goes on when the drive is back. If it does not come back, show where the folder lies now.".into());
    }
    Ok(f)
}

fn offered(hub: &Hub, args: &Value) -> Result<Offer, String> {
    let id = unhex::<16>(text(args, "id")?);
    hub.offers().into_iter().find(|o| Some(o.id) == id).ok_or_else(|| "That folder is no longer offered.".into())
}

fn double(hub: &Hub, f: &hub::Setup, args: &Value) -> Result<Double, String> {
    let (other, shown) = (text(args, "other")?, text(args, "shown")?);
    let all = hub.state(&f.id).unwrap_or_default().doubles;
    all.into_iter().find(|d| d.other == other && shown_as(d) == shown).ok_or_else(|| CHANGED.into())
}

fn vanished(inner: &Inner, hub: &Hub, f: &hub::Setup, args: &Value) -> Result<Vanished, String> {
    let (from, what) = (text(args, "from")?, text(args, "what")?);
    let who = who(inner);
    let all = hub.state(&f.id).unwrap_or_default().vanished;
    all.into_iter()
        .find(|v| who.get(&v.device).is_some_and(|w| w == from) && hex(&v.what) == what)
        .ok_or_else(|| CHANGED.into())
}

/// Something in the folder that a page named, or an older version kept of it. Never outside the folder, also not
/// through a link.
fn inside(hub: &Hub, f: &hub::Setup, args: &Value) -> Result<PathBuf, String> {
    if let Some(n) = args["n"].as_u64() {
        return hub.old_file(&f.id, n).ok_or_else(|| "It is no longer kept.".into());
    }
    let path = PathBuf::from(args["path"].as_str().unwrap_or_default());
    if !path.components().all(|c| matches!(c, std::path::Component::Normal(_))) {
        return Err("That is not in the folder.".into());
    }
    let there = |p: PathBuf| p.canonicalize().map_err(|_| "It is not there.".to_owned());
    let (top, full) = (there(f.path.clone())?, there(f.path.join(&path))?);
    full.starts_with(&top).then(|| f.path.join(&path)).ok_or_else(|| "That is not in the folder.".into())
}

/// One at a time: a page asks for many at once, and a large painting fills a phone's memory.
static PICTURE: std::sync::Mutex<()> = std::sync::Mutex::new(());
/// The largest picture a page may ask for: two versions side by side fill a screen.
const SIDE_MAX: u64 = 2048;
/// More of a note is not shown.
const TEXT_MAX: u64 = 256 << 10;
/// Things in a folder told at once.
const PART: usize = 500;
/// How many things are looked at to find the newest pictures.
const LOOKED: usize = 20_000;

fn picture(inner: &Inner, path: &Path, side: u32) -> Result<Value, String> {
    let _one = lock(&PICTURE);
    let jpeg = pictures::small_of(path, side)
        .or_else(|_| inner.host.thumbnail(path, side as u16))
        .map_err(|_| "There is no picture of that.")?;
    Ok(json!({"jpeg": base64(&jpeg)}))
}

fn note(path: &Path) -> Result<Value, String> {
    let gone = |_| "It is not there.".to_owned();
    let file = File::open(path).map_err(gone)?;
    let size = file.metadata().map_err(gone)?.len();
    let mut bytes = Vec::new();
    file.take(TEXT_MAX).read_to_end(&mut bytes).map_err(gone)?;
    let whole = match std::str::from_utf8(&bytes) {
        Ok(_) => bytes.len(),
        // The end may cut a letter in two.
        Err(e) if e.error_len().is_none() && size > TEXT_MAX => e.valid_up_to(),
        Err(_) => return Err("That is not text.".into()),
    };
    bytes.truncate(whole);
    let text = String::from_utf8(bytes).map_err(|_| "That is not text.")?;
    if text.contains('\0') {
        return Err("That is not text.".into());
    }
    Ok(json!({"text": text, "cut": size > TEXT_MAX}))
}

/// A piece of a song, for the page to play it. In pieces, because one long answer stops a phone's page.
fn piece(path: &Path, from: u64) -> Result<Value, String> {
    let gone = |_| "It is not there.".to_owned();
    let mut file = File::open(path).map_err(gone)?;
    file.seek(std::io::SeekFrom::Start(from)).map_err(gone)?;
    let mut bytes = Vec::new();
    // Whole groups of three, so that the pieces fit together in base64 too.
    file.take(786_432).read_to_end(&mut bytes).map_err(gone)?;
    Ok(json!({"data": base64(&bytes)}))
}

fn time_ms(m: &std::fs::Metadata) -> u64 {
    let since = m.modified().ok().and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok());
    since.map_or(0, |d| d.as_millis() as u64)
}

/// What the person has in there: folders first, then by name.
fn files(dir: &Path, after: Option<&str>) -> Result<Value, String> {
    let read = std::fs::read_dir(dir).map_err(|_| "It is not there.")?;
    let mut all: Vec<(bool, String, String, u64, u64)> = read
        .flatten()
        .filter_map(|e| {
            let name = e.file_name().into_string().ok().filter(|n| n != SIDE)?;
            let m = e.metadata().ok().filter(|m| m.is_dir() || m.is_file())?;
            Some((m.is_file(), name.to_lowercase(), name, if m.is_file() { m.len() } else { 0 }, time_ms(&m)))
        })
        .collect();
    all.sort();
    let from = match after {
        Some(last) => all.iter().position(|e| e.2 == last).ok_or(CHANGED)? + 1,
        None => 0,
    };
    let part = all.iter().skip(from).take(PART);
    let part = part.map(|e| json!({"name": e.2, "folder": !e.0, "size": e.3, "time_ms": e.4}));
    Ok(json!({"files": part.collect::<Vec<_>>(), "more": all.len() > from + PART}))
}

/// The newest pictures, for the pile on a folder.
fn pile(top: &Path) -> Vec<String> {
    let (mut found, mut look, mut seen) = (Vec::new(), VecDeque::from([top.to_owned()]), 0);
    while let Some(dir) = look.pop_front().filter(|_| seen < LOOKED) {
        for e in std::fs::read_dir(dir).into_iter().flatten().flatten() {
            seen += 1;
            let (path, Ok(m)) = (e.path(), e.metadata()) else { continue };
            if m.is_dir() && !e.file_name().to_string_lossy().starts_with('.') {
                look.push_back(path);
            } else if m.is_file()
                && let Some(kind) = path.extension().and_then(|x| x.to_str())
                && ["png", "jpg", "jpeg", "webp", "gif", "psd", "kra", "clip"].iter().any(|k| kind.eq_ignore_ascii_case(k))
                && let Ok(short) = path.strip_prefix(top)
            {
                found.push((time_ms(&m), short.to_string_lossy().replace('\\', "/")));
            }
        }
    }
    found.sort_by(|a, b| b.cmp(a));
    found.into_iter().take(8).map(|f| f.1).collect()
}

/// Work that reads a disk or waits for another device: `{ask}` now, the event `folder_answer {ask, ok, data|error}`
/// later.
fn later(inner: &Arc<Inner>, work: impl FnOnce(&Arc<Inner>) -> Result<Value, String> + Send + 'static) -> Value {
    let ask = {
        let mut f = lock(&inner.folders);
        f.asked += 1;
        f.asked
    };
    let me = inner.clone();
    thread::spawn(move || {
        let answer = match work(&me) {
            Ok(data) => json!({"ask": ask, "ok": true, "data": data}),
            Err(error) => json!({"ask": ask, "ok": false, "error": error}),
        };
        me.emit("folder_answer", answer);
    });
    json!({"ask": ask})
}

fn saved(r: std::io::Result<()>) -> Result<Value, String> {
    r.map(|()| json!({})).map_err(|e| format!("This could not be saved: {e}"))
}

/// The `folder_…` commands, `None` for others. SPEC.md, "Shared folders".
pub(crate) fn command(inner: &Arc<Inner>, cmd: &str, args: &Value) -> Option<Result<Value, String>> {
    (cmd == "folders" || cmd.starts_with("folder_")).then(|| run(inner, cmd, args))
}

fn run(inner: &Arc<Inner>, cmd: &str, args: &Value) -> Result<Value, String> {
    let hub = hub_of(inner)?;
    Ok(match cmd {
        "folders" => {
            let who = who(inner);
            let all: Vec<Value> = hub.folders().iter().map(|f| folder_json(inner, &hub, f, &who)).collect();
            let offers = folder_map::asks(inner, &hub);
            let versions = lock(&inner.folders).versions.clone();
            let versions: Vec<Value> =
                versions.iter().map(|(d, newer)| json!({"id": who.get(d), "newer": newer})).collect();
            json!({"folders": all, "offers": offers, "versions": versions})
        }
        "folder_state" => folder_json(inner, &hub, &folder(&hub, args)?, &who(inner)),
        "folder_ready" => json!(hub::READY.iter().map(|(name, what)| json!({"name": name, "what": what})).collect::<Vec<_>>()),
        "folder_look_at" => {
            let (path, leave) = (whole_path(args)?, words(args, "leave_out"));
            later(inner, move |_| {
                hub.check(&path).map_err(why_not)?;
                let f = hub.count(&path, &leave);
                Ok(json!({"files": f.files, "bytes": f.bytes, "room": f.room}))
            })
        }
        "folder_add" => {
            let path = whole_path(args)?;
            let mode = match text(args, "mode")? {
                "same" => Mode::Same,
                "give" => Mode::Give,
                "keep" => Mode::Keep,
                _ => return Err("That purpose is not known.".into()),
            };
            let with = all_words(args, "with")?.iter().map(|d| device(inner, d)).collect::<Result<Vec<_>, _>>()?;
            let name = args["name"].as_str().filter(|n| !n.trim().is_empty()).map(str::to_owned);
            let name = name.or_else(|| path.file_name().map(|n| n.to_string_lossy().into_owned())).unwrap_or_default();
            let leave = all_words(args, "leave_out")?;
            later(inner, move |inner| {
                let _alone = inner.folder_map.alone();
                // What is left out, and who shall have it, must be known before anybody hears of a file.
                let id = hub.add(&path, &name, mode, &[]).map_err(why_not)?;
                if !leave.is_empty() {
                    saved(hub.leave_out(&id, leave))?;
                }
                // It may be one that was let go of here before.
                folder_map::again_here(inner, id)?;
                for d in &with {
                    folder_map::choose(inner, id, *d, Want::On)?;
                    saved(hub.share(&id, number(d)))?;
                }
                folder_map::stir(inner);
                inner.emit("folder", json!({"id": hex(&id)}));
                Ok(json!({"id": hex(&id)}))
            })
        }
        "folder_compare" => {
            let (offer, path) = (offered(&hub, args)?, whole_path(args)?);
            later(inner, move |_| {
                let a = hub.compare(&offer, &path).ok_or("That device does not answer.")?;
                // The place may be one that taking the folder will make: then what counts is the drive it will be on.
                let there = path.ancestors().find(|p| p.is_dir()).unwrap_or(&path);
                let room = hub.count(there, &["*".into()]).room;
                Ok(json!({"here": a.here, "files": a.files, "bytes": a.bytes, "room": room}))
            })
        }
        "folder_accept" => {
            let (offer, path, leave) = (offered(&hub, args)?, whole_path(args)?, words(args, "leave_out"));
            // Only of a folder that is the same on all is there a choice; the engine takes every other one as it is.
            let mode = if args["receive"].as_bool() == Some(true) { Mode::Keep } else { offer.mode };
            later(inner, move |inner| {
                let _alone = inner.folder_map.alone();
                hub.accept_as(&offer, &path, mode, leave).map_err(why_not)?;
                folder_map::taken_from(inner, offer.id, offer.from);
                let receives = offer.mode == Mode::Same && mode == Mode::Keep;
                folder_map::choose(inner, offer.id, inner.me, if receives { Want::Receive } else { Want::On })?;
                folder_map::stir(inner);
                inner.emit("folder", json!({"id": hex(&offer.id)}));
                Ok(json!({"id": hex(&offer.id)}))
            })
        }
        // Only receive here, or take part like the others again. Never deletes. `extra` in the state says how many files
        // the second one sends to all devices: the page asks first.
        "folder_receive" => {
            let (f, on) = (stays(inner, folder(&hub, args)?)?, flag(args, "on")?);
            if f.mode != Mode::Same {
                return Err("There is nothing to choose: one of the devices only gives.".into());
            }
            let id = f.id;
            later(inner, move |inner| {
                let _alone = inner.folder_map.alone();
                // The careful one is known before it is done, the other one after: a stop in between changes nothing.
                if on {
                    folder_map::choose(inner, id, inner.me, Want::Receive)?;
                    folder_map::settle(inner, &hub);
                } else {
                    hub.set_mode(&id, Mode::Same).map_err(why_not)?;
                    folder_map::choose(inner, id, inner.me, Want::On)?;
                }
                folder_map::stir(inner);
                inner.emit("folder", json!({"id": hex(&id)}));
                Ok(json!({}))
            })
        }
        // The person moved it and shows where it lies now.
        "folder_moved" => {
            let (id, path) = (at_rest(inner, folder(&hub, args)?)?.id, whole_path(args)?);
            later(inner, move |inner| {
                let _alone = inner.folder_map.alone();
                hub.moved(&id, &path).map_err(|r| match r {
                    Refuse::NotThere => "That is another folder. Choose the one that was moved.".into(),
                    Refuse::Other(_) => "It still lies where it was.".into(),
                    r => why_not(r),
                })?;
                folder_move::shown(inner, &hub, id, &path);
                inner.emit("folder", json!({"id": hex(&id)}));
                Ok(json!({}))
            })
        }
        // Joy Portal moves it. The answer comes when it is done, which takes as long as copying to another drive takes.
        "folder_move" => {
            let (id, path) = (folder(&hub, args)?.id, whole_path(args)?);
            // For tests: copy it, as to another drive.
            let apart = args["apart"].as_bool() == Some(true);
            later(inner, move |inner| folder_move::go(inner, &hub, id, &path, apart))
        }
        // He was told that it landed here.
        "folder_seen" => {
            folder_map::seen(inner, folder(&hub, args)?.id);
            json!({})
        }
        // Everything that is shared, and where it is.
        "folder_map" => folder_map::map(inner, &hub),
        // Whether a folder is on a device, from any device for any.
        "folder_set" => {
            let id = unhex::<16>(text(args, "id")?).ok_or(NO_FOLDER)?;
            let (device, want) = (text(args, "device")?.to_owned(), text(args, "want")?.to_owned());
            later(inner, move |inner| {
                let _alone = inner.folder_map.alone();
                folder_map::set(inner, &hub, id, &device, &want)
            })
        }
        "folder_diary" => {
            let (id, before) = (folder(&hub, args)?.id, args["before"].as_u64());
            later(inner, move |inner| {
                let (me, who) = (number(&inner.me), who(inner));
                let all = hub.diary(&id, before, 50);
                Ok(json!({"entries": all.iter().map(|e| happened_json(e, me, &who)).collect::<Vec<_>>()}))
            })
        }
        "folder_happened" => {
            let id = folder(&hub, args)?.id;
            let n = args["n"].as_u64().ok_or("\"n\" is missing.")?;
            let after = args["after"].as_str().map(str::to_owned);
            later(inner, move |_| {
                let part = hub.happened(&id, n, after.as_deref(), PART).ok_or(CHANGED)?;
                let files = part.iter().map(|d| {
                    json!({"path": d.path, "was": d.was, "what": what_word(d.what), "size": d.size, "back": d.back,
                           "old": d.old, "new": d.new})
                });
                Ok(json!({"files": files.collect::<Vec<_>>()}))
            })
        }
        "folder_put_back" => {
            let id = folder(&hub, args)?.id;
            let n = args["n"].as_u64().ok_or("\"n\" is missing.")?;
            let only = match &args["only"] {
                Value::Null => None,
                // A name that is no text must not turn "these" into "all".
                Value::Array(a) => {
                    let only = words(args, "only");
                    (only.len() == a.len() && !only.is_empty()).then_some(Some(only)).ok_or(CHANGED)?
                }
                _ => return Err(CHANGED.into()),
            };
            later(inner, move |_| {
                let r = hub.put_back(&id, n, only.as_deref()).ok_or(
                    "This cannot be put back now: the folder is paused or away, or this device only receives.",
                )?;
                Ok(json!({"back": r.back, "since": r.since, "names_since": r.names_since, "coming": r.coming,
                          "names_coming": r.names_coming}))
            })
        }
        "folder_rename" => {
            let name = text(args, "name")?.trim();
            if name.is_empty() {
                return Err("It needs a name.".into());
            }
            saved(hub.rename(&folder(&hub, args)?.id, name))?
        }
        "folder_pause" => saved(hub.pause(&stays(inner, folder(&hub, args)?)?.id, flag(args, "on")?))?,
        "folder_leave_out" => saved(hub.leave_out(&folder(&hub, args)?.id, words(args, "what")))?,
        // The same as `folder_set` for that device: on, or off, wherever it has it from.
        "folder_share" | "folder_unshare" => {
            let (id, with) = (folder(&hub, args)?.id, device(inner, text(args, "with")?)?);
            let want = if cmd == "folder_share" { Want::On } else { Want::Off };
            folder_map::choose(inner, id, with, want)?;
            let with = number(&with);
            // At once here; that device and the others hear of the wish.
            let done = saved(if want == Want::On { hub.share(&id, with) } else { hub.unshare(&id, with) })?;
            folder_map::stir(inner);
            done
        }
        "folder_look" => {
            match args["id"].as_str() {
                Some(_) => hub.look(&folder(&hub, args)?.id),
                None => hub.folders().iter().for_each(|f| hub.look(&f.id)),
            }
            json!({})
        }
        "folder_changed" => {
            hub.changed(&folder(&hub, args)?.id, words(args, "paths"));
            json!({})
        }
        "folder_forget" => {
            let id = at_rest(inner, folder(&hub, args)?)?.id;
            later(inner, move |inner| {
                let _alone = inner.folder_map.alone();
                folder_move::again(inner);
                // Off on this device, for all of them: else the others would only offer it again.
                folder_map::choose(inner, id, inner.me, Want::Off)?;
                folder_map::settle(inner, &hub);
                folder_map::stir(inner);
                Ok(json!({}))
            })
        }
        "folder_keep" => {
            let f = folder(&hub, args)?;
            let d = double(&hub, &f, args)?;
            match text(args, "which")? {
                "both" => {
                    hub.keep_both(&f.id, &d);
                    json!({})
                }
                which @ ("main" | "other") => {
                    let main = which == "main";
                    later(inner, move |inner| {
                        let undo = if main { hub.keep_main(&f.id, &d) } else { hub.keep_other(&f.id, &d) };
                        let undo = undo.ok_or(CHANGED)?;
                        let mut all = lock(&inner.folders);
                        all.asked += 1;
                        let n = all.asked;
                        all.undo.push_back((n, f.id, undo));
                        if all.undo.len() > 100 {
                            all.undo.pop_front();
                        }
                        Ok(json!({"undo": n}))
                    })
                }
                _ => return Err("\"which\" is main, other or both.".into()),
            }
        }
        "folder_undo" => {
            let n = args["undo"].as_u64().ok_or("\"undo\" is missing.")?;
            let mut all = lock(&inner.folders);
            let at = all.undo.iter().position(|u| u.0 == n).ok_or("That can no longer be taken back.")?;
            let (_, f, undo) = all.undo.remove(at).ok_or(CHANGED)?;
            drop(all);
            hub.undo(&f, &undo);
            json!({})
        }
        "folder_gone" => {
            let f = folder(&hub, args)?;
            let v = vanished(inner, &hub, &f, args)?;
            let after = args["after"].as_str().map(str::to_owned);
            later(inner, move |_| {
                let part = hub.gone(&f.id, &v, after.as_deref(), 500).ok_or(CHANGED)?;
                let files = part.iter().map(|g| json!({"path": g.path, "size": g.size, "time_ms": ms(g.time), "here": g.here, "damaged": g.damaged}));
                Ok(json!({"files": files.collect::<Vec<_>>()}))
            })
        }
        "folder_answer" => {
            let f = folder(&hub, args)?;
            let v = vanished(inner, &hub, &f, args)?;
            let done = if args["keep"].is_array() {
                let keep = words(args, "keep");
                if args["keep"].as_array().is_some_and(|a| a.len() != keep.len()) {
                    return Err(CHANGED.into());
                }
                hub.allow_but(&f.id, &v, &keep)
            } else {
                hub.allow(&f.id, &v, flag(args, "delete")?)
            };
            if !done {
                return Err("This cannot be answered now: the folder is paused, its drive is away, or the device where they vanished is not connected.".into());
            }
            json!({})
        }
        "folder_history" => {
            let f = folder(&hub, args)?;
            let path = args["path"].as_str().unwrap_or_default().to_owned();
            let after = args["after"].as_u64();
            later(inner, move |inner| {
                let from = lock(&inner.folders).shown.get(&f.id).filter(|o| Some(o.n) == after).cloned();
                if after.is_some() && from.is_none() {
                    return Err(CHANGED.into());
                }
                let part = hub.history(&f.id, &path, from.as_ref(), 200);
                if let Some(last) = part.last() {
                    lock(&inner.folders).shown.insert(f.id, last.clone());
                }
                let who = who(inner);
                let all = part.iter().map(|o| json!({
                    "n": o.n, "path": o.past.path, "when_ms": ms(o.past.when), "size": o.past.stat.size,
                    "time_ms": ms(o.past.stat.mtime), "by": who.get(&o.past.by),
                    "why": match o.past.why { Why::Replaced => "replaced", Why::Deleted => "deleted" },
                }));
                Ok(json!({"files": all.collect::<Vec<_>>()}))
            })
        }
        "folder_old_file" => {
            let n = args["n"].as_u64().ok_or("\"n\" is missing.")?;
            let path = hub.old_file(&folder(&hub, args)?.id, n).ok_or("It is no longer kept.")?;
            json!({"path": path.to_string_lossy()})
        }
        "folder_bring_back" => {
            hub.bring_back(&folder(&hub, args)?.id, args["n"].as_u64().ok_or("\"n\" is missing.")?);
            json!({})
        }
        "folder_picture" => {
            let path = inside(&hub, &folder(&hub, args)?, args)?;
            let side = args["side"].as_u64().ok_or("\"side\" is missing.")?.clamp(16, SIDE_MAX) as u32;
            later(inner, move |inner| picture(inner, &path, side))
        }
        "folder_text" => {
            let path = inside(&hub, &folder(&hub, args)?, args)?;
            later(inner, move |_| note(&path))
        }
        "folder_sound" => {
            let path = inside(&hub, &folder(&hub, args)?, args)?;
            let from = args["from"].as_u64().unwrap_or_default();
            later(inner, move |_| piece(&path, from))
        }
        "folder_apart" => {
            let f = folder(&hub, args)?;
            let (a, b) = (inside(&hub, &f, args)?, inside(&hub, &f, &json!({"path": args["other"]}))?);
            later(inner, move |inner| {
                facts::apart(&a, &b, |p| {
                    let _one = lock(&PICTURE);
                    pictures::small_of(p, 512).or_else(|_| inner.host.thumbnail(p, 512)).ok()
                })
            })
        }
        "folder_files" => {
            let path = inside(&hub, &folder(&hub, args)?, &json!({"path": args["path"]}))?;
            let after = args["after"].as_str().map(str::to_owned);
            later(inner, move |_| files(&path, after.as_deref()))
        }
        "folder_pile" => {
            let top = folder(&hub, args)?.path;
            later(inner, move |_| Ok(json!({"paths": pile(&top)})))
        }
        "folder_show" => {
            let f = folder(&hub, args)?;
            let file = args["path"].as_str().map(|_| inside(&hub, &f, &json!({"path": args["path"]}))).transpose()?;
            json!({"open": {"folder": f.path.to_string_lossy(), "file": file.map(|p| p.to_string_lossy().into_owned())}})
        }
        "folder_repair" => {
            hub.repair(&folder(&hub, args)?.id, text(args, "path")?);
            json!({})
        }
        "folder_pace" => {
            let pace = text(args, "pace")?;
            hub.pace(match pace {
                "full" => Pace::Full,
                "gentle" => Pace::Gentle,
                "small" => Pace::Small,
                _ => return Err("\"pace\" is full, gentle or small.".into()),
            });
            // Nothing begins to land on a line that costs.
            folder_map::line_is(inner, pace != "small");
            json!({})
        }
        _ => return Err("This version of Joy Portal cannot do that.".into()),
    })
}

