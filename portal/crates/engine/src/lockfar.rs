//! The lock screen from afar (`portal/LOCKSCREEN.md`): Portal's end on a computer and the device's end, wired to
//! conversations, commands and events. What is decided is decided in `joyportal-lockscreen`: here it is only passed on.
//!
//! The person is asked nothing. A device makes its own key for this and gives the public half to each computer that
//! is its own, over the encrypted connection the two already have; the computer brings it to its lock screen service
//! and answers with the service's key, which the device holds to from then on.
//!
//! Where no service is, nothing can be done from afar. A computer that can say whether it is locked still says so, so
//! that the device's page can tell the person how to turn this on ("off"); a device that cannot say hears "none" once
//! and that is all.

use std::{
    collections::HashMap,
    path::{Path, PathBuf},
    sync::{Arc, mpsc},
    time::{Duration, Instant},
};

use joyportal_contract::{
    DeviceId, Kind, Message,
    messages::{Button, DeviceKind, KeyAsk, LockPiece, LockTalk},
    wire::Bytes,
};
use joyportal_link::{Talk, lock};
use joyportal_lockscreen::{
    carry,
    guard::Refused,
    noise::Secret,
    phone::{self, Piece, Pin, Sitting},
    portal::{self, ANSWER, BEGIN, Carrier, KEY, KNOCK, Link, STATE, TAKE},
    press::{Ask, Press},
    store::{Unreadable, Vault},
    ticked::Device,
};
use joyportal_trust::Trust;
use serde_json::{Value, json};
use zeroize::Zeroizing;

use crate::{
    VideoFormat, VideoPicture,
    core::{Inner, hex, unhex},
};

/// How often the computer looks at what shows while a device of the person's is connected.
const LOOK: Duration = Duration::from_millis(300);
/// How often a sitting device says it is still there. The service ends a sitting that is silent for five seconds.
const HERE: Duration = Duration::from_secs(1);
/// How soon the picture is asked for again when nothing on the screen had changed.
const AGAIN: Duration = Duration::from_millis(40);
/// How long a try to sit down may take.
const SIT: Duration = Duration::from_secs(5);
/// The most keys kept for a sitting that is being opened.
const HELD: usize = 64;

/// This device's own key for the lock screen, where the device key is kept.
struct InTrust<'a>(&'a Trust);

impl Vault for InTrust<'_> {
    fn read(&self, name: &str) -> Result<Option<Vec<u8>>, Unreadable> {
        let kept = self.0.side_secret(name).map_err(|_| Unreadable)?;
        Ok(kept.map(|k| k.to_vec()))
    }
    fn write(&self, name: &str, bytes: &[u8]) -> bool {
        self.0.keep_side_secret(name, bytes).is_ok()
    }
}

/// What is no secret: the service keys this device holds to, and the lock-screen keys of the devices this computer
/// knows. One small file each.
struct Files(PathBuf);

impl Vault for Files {
    fn read(&self, name: &str) -> Result<Option<Vec<u8>>, Unreadable> {
        match std::fs::read(self.0.join(name)) {
            Ok(bytes) => Ok(Some(bytes)),
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(None),
            Err(_) => Err(Unreadable),
        }
    }
    fn write(&self, name: &str, bytes: &[u8]) -> bool {
        let new = self.0.join(format!("{name}.new"));
        std::fs::create_dir_all(&self.0).is_ok()
            && std::fs::write(&new, bytes).is_ok()
            && std::fs::rename(&new, self.0.join(name)).is_ok()
    }
}

/// The device's own key for the lock screen: the one kept, or a new one. Not the device key, and for nothing else.
pub(crate) fn own_key(trust: &Trust) -> Option<(Zeroizing<[u8; 32]>, DeviceId)> {
    let (secret, public) = phone::mine(&InTrust(trust))?;
    Some((Zeroizing::new(*secret.bytes()), public))
}

/// What the worker on a computer is given to do.
enum Job {
    /// A step from a device.
    Step(Arc<Talk>, u8, Vec<u8>),
    /// A device asks for the next piece of the picture.
    Piece(Arc<Talk>),
    /// The list of devices may have changed.
    Tidy,
    /// This lock-screen key's device is gone.
    Left(DeviceId),
}

/// One computer's lock screen, as this device has it.
struct Seat {
    /// The service key held to.
    service: DeviceId,
    /// What that computer says shows.
    showing: Option<u8>,
    sitting: Option<Sitting>,
    /// When the try to sit down began.
    since: Instant,
    /// How the last try went.
    sat: Option<Result<(), u8>>,
    /// The sitting was let go and the next key opens it again.
    rested: bool,
    /// Keys pressed while it was being opened. Never logged.
    held: Vec<Ask>,
    /// The picture size the decoder was told, while the lock screen's picture is shown.
    size: Option<(u16, u16)>,
    here: Instant,
    again: Option<Instant>,
    word: &'static str,
}

/// Both ends.
pub(crate) struct Far {
    mine: Option<(Zeroizing<[u8; 32]>, DeviceId)>,
    dir: PathBuf,
    /// On a computer: each paired device's key for the lock screen.
    keys: HashMap<DeviceId, DeviceId>,
    jobs: Option<mpsc::Sender<Job>>,
    /// On a device: the computers whose lock screen it can use.
    seats: HashMap<DeviceId, Seat>,
    /// On a device: the computers without a service that say whether they are locked, and the word last said.
    plain: HashMap<DeviceId, &'static str>,
    ticking: bool,
}

const DEVICES: &str = "devices";

impl Far {
    pub(crate) fn new(data_dir: &Path, mine: Option<(Zeroizing<[u8; 32]>, DeviceId)>) -> Far {
        let dir = data_dir.join("lock");
        let mut keys = HashMap::new();
        if let Ok(Some(kept)) = Files(dir.clone()).read(DEVICES) {
            for line in String::from_utf8_lossy(&kept).lines() {
                if let Some((peer, key)) = line.split_once(' ')
                    && let (Some(peer), Some(key)) = (unhex::<32>(peer), unhex::<32>(key))
                {
                    keys.insert(DeviceId(peer), DeviceId(key));
                }
            }
        }
        Far {
            mine,
            dir,
            keys,
            jobs: None,
            seats: HashMap::new(),
            plain: HashMap::new(),
            ticking: false,
        }
    }

    fn keep_keys(&self) {
        let mut lines: Vec<String> = self.keys.iter().map(|(p, k)| format!("{} {}\n", hex(&p.0), hex(&k.0))).collect();
        lines.sort();
        let _ = Files(self.dir.clone()).write(DEVICES, lines.concat().as_bytes());
    }
}

struct Through<'a>(&'a dyn crate::Host);

impl Link for Through<'_> {
    fn ask(&self, message: &[u8]) -> Option<Vec<u8>> {
        self.0.lock_service(message)
    }
}

fn talk_of(inner: &Inner, peer: DeviceId) -> Option<Arc<Talk>> {
    inner.talks(peer).into_iter().find(|t| t.is_ready() && t.knows(Kind::LockTalk))
}

fn tell(talk: &Talk, what: u8, bytes: Vec<u8>) -> bool {
    Bytes::new(bytes).is_ok_and(|bytes| talk.send(&LockTalk { what, bytes }.into()).is_ok())
}

fn tell_piece(talk: &Talk, bytes: Vec<u8>) -> bool {
    Bytes::new(bytes).is_ok_and(|bytes| talk.send(&LockPiece { bytes }.into()).is_ok())
}

// ---------------------------------------------------------------- the computer's end

/// At every start the service's list is set right from Portal's, if a service is here.
pub(crate) fn start(inner: &Arc<Inner>) {
    work(inner, Job::Tidy);
}

/// The list of paired devices or what one of them may do has changed.
pub(crate) fn relist(inner: &Arc<Inner>) {
    if lock(&inner.lockfar).jobs.is_some() {
        work(inner, Job::Tidy);
    }
}

/// Gives the worker something to do. On a device that has no service and cannot say whether it is locked there is no
/// worker, and whoever asked hears "none".
fn work(inner: &Arc<Inner>, job: Job) {
    // The service is asked outside the lock: an ask can take its whole time limit, and taps to any computer wait
    // for that lock.
    let running = lock(&inner.lockfar).jobs.is_some();
    let there = running
        || portal::who(&Through(inner.host.as_ref())).is_some()
        || inner.host.screen_locked().is_some();
    let mut far = lock(&inner.lockfar);
    if far.jobs.is_none() {
        let (jobs, todo) = mpsc::channel();
        let me = inner.clone();
        if !there || !inner.spawn("portal-lock", move || serve(&me, &todo)) {
            drop(far);
            match job {
                Job::Step(talk, what, _) => {
                    tell(&talk, what | ANSWER, Vec::new());
                }
                Job::Piece(talk) => {
                    tell_piece(&talk, nobody());
                }
                Job::Tidy | Job::Left(_) => {}
            }
            return;
        }
        far.jobs = Some(jobs);
    }
    if let Some(jobs) = &far.jobs {
        let _ = jobs.send(job);
    }
}

fn nobody() -> Vec<u8> {
    vec![carry::NO, carry::why_byte(Refused::Nobody)]
}

/// The lock-screen key Portal holds for a device, if that device is the person's own.
fn key_of(inner: &Inner, peer: DeviceId) -> Option<DeviceId> {
    let key = lock(&inner.lockfar).keys.get(&peer).copied()?;
    inner.peer(&peer).is_some_and(|p| p.rights.is_mine()).then_some(key)
}

/// What shows here, for a device: as the service says it, or, with no service, only that this computer is locked.
fn shows(inner: &Inner, link: &dyn Link) -> Option<u8> {
    portal::showing(link).or_else(|| (inner.host.screen_locked() == Some(true)).then_some(portal::LOCKED_NO_SERVICE))
}

/// Sets the service's list right. `true` when a device still waits to be brought until the screen is unlocked.
fn tidy(inner: &Inner, link: &dyn Link) -> bool {
    let (own, known) = {
        let mut far = lock(&inner.lockfar);
        let door = lock(&inner.door);
        // A device that is no longer paired at all is forgotten here too, once it is off the service's list.
        let known: Vec<DeviceId> = far.keys.values().copied().collect();
        let before = far.keys.len();
        far.keys.retain(|peer, _| door.peer(peer).is_some());
        let mut own = Vec::new();
        for (peer, key) in &far.keys {
            if let Some(p) = door.peer(peer).filter(|p| p.rights.is_mine()) {
                own.push(Device {
                    key: *key,
                    name: portal::name_for(p.name.as_str()),
                });
            }
        }
        drop(door);
        if far.keys.len() != before {
            far.keep_keys();
        }
        (own, known)
    };
    let Some(found) = portal::tidy(link, &own, &known) else {
        return false;
    };
    if !found.strangers.is_empty() {
        // One quiet line on the computer, no question: they are off the list already.
        inner.emit("lockscreen", json!({"state": "on", "unknown": found.strangers}));
    }
    found.waiting
}

/// The worker on a computer with a service: everything that goes to the service goes through here, one at a time,
/// and never on a conversation's thread.
fn serve(inner: &Arc<Inner>, jobs: &mpsc::Receiver<Job>) {
    let link = Through(inner.host.as_ref());
    let mut carrier = Carrier::new();
    let mut waiting = false;
    let mut told: HashMap<DeviceId, Option<u8>> = HashMap::new();
    // The devices that gave their key since this Portal started: the ones that want to hear what shows.
    let mut met: Vec<DeviceId> = Vec::new();
    let mut looked = Instant::now();
    while !inner.stopping() {
        // With nobody to tell there is nothing to look at.
        let pause = if told.is_empty() && !waiting { Duration::from_secs(2) } else { LOOK };
        match jobs.recv_timeout(pause) {
            Ok(Job::Step(talk, KEY, bytes)) => {
                let peer = talk.peer();
                if !met.contains(&peer) {
                    met.push(peer);
                }
                told.remove(&peer);
                let service = <[u8; 32]>::try_from(bytes.as_slice()).ok().and_then(|key| {
                    let service = portal::who(&link)?;
                    let mut far = lock(&inner.lockfar);
                    if let Some(old) = far.keys.insert(peer, DeviceId(key)).filter(|old| old.0 != key) {
                        carrier.left(&old);
                    }
                    far.keep_keys();
                    Some(service)
                });
                match service {
                    Some(service) => {
                        waiting = tidy(inner, &link);
                        tell(&talk, KEY | ANSWER, service.0.to_vec());
                    }
                    None => {
                        tell(&talk, KEY | ANSWER, Vec::new());
                    }
                }
            }
            Ok(Job::Step(talk, what, bytes)) => {
                let key = key_of(inner, talk.peer());
                let mut answer = carrier.step(&link, key.as_ref(), what, &bytes);
                if what == STATE && answer.is_empty() {
                    answer = shows(inner, &link).map(|b| vec![b]).unwrap_or_default();
                }
                tell(&talk, what | ANSWER, answer);
            }
            Ok(Job::Piece(talk)) => {
                let key = key_of(inner, talk.peer());
                let mut answer = carrier.piece(&link, key.as_ref());
                if answer.is_empty() {
                    answer = nobody();
                }
                tell_piece(&talk, answer);
            }
            Ok(Job::Tidy) => waiting = tidy(inner, &link),
            Ok(Job::Left(key)) => carrier.left(&key),
            Err(mpsc::RecvTimeoutError::Timeout) => {}
            Err(mpsc::RecvTimeoutError::Disconnected) => return,
        }
        if looked.elapsed() < LOOK {
            continue;
        }
        looked = Instant::now();
        // What shows, said to each of the person's devices that is here, when it changes.
        let here: Vec<(DeviceId, Arc<Talk>)> = {
            let own = met.iter().filter(|p| inner.peer(p).is_some_and(|p| p.rights.is_mine()));
            own.filter_map(|p| Some((*p, talk_of(inner, *p)?))).collect()
        };
        told.retain(|peer, _| here.iter().any(|(p, _)| p == peer));
        if here.is_empty() && !waiting {
            continue;
        }
        let now = shows(inner, &link);
        for (peer, talk) in here {
            if told.get(&peer) != Some(&now) && tell(&talk, STATE | ANSWER, now.map(|b| vec![b]).unwrap_or_default()) {
                told.insert(peer, now);
            }
        }
        if waiting && now == Some(3) {
            waiting = tidy(inner, &link);
        }
    }
}

/// `lockscreen`: whether this computer works at its lock screen. "none" where it cannot, "off" where the service is
/// not put in, "on" where it answers.
pub(crate) fn switch(inner: &Arc<Inner>, args: &Value) -> Result<Value, String> {
    if args.get("on").is_some_and(|on| !on.is_null()) {
        // Putting it in or taking it out asks Windows' administrator question, and that is the person's own step.
        return Err("That is done on this computer by hand for now: see LOCKSCREEN_FIRST_RUN.md.".into());
    }
    let state = if portal::who(&Through(inner.host.as_ref())).is_some() {
        "on"
    } else if cfg!(windows) {
        "off"
    } else {
        "none"
    };
    Ok(json!({ "state": state }))
}

// ---------------------------------------------------------------- the device's end

/// A computer that is this device's own is here: it is given this device's key for the lock screen.
pub(crate) fn meet(inner: &Arc<Inner>, peer: DeviceId) {
    let Some(key) = lock(&inner.lockfar).mine.as_ref().map(|m| m.1) else {
        return;
    };
    let computer = inner.peer(&peer).is_some_and(|p| p.device == DeviceKind::Windows);
    let ours = inner.state().you_may.get(&peer).is_some_and(|r| r.is_mine());
    if computer && ours && let Some(talk) = talk_of(inner, peer) {
        tell(&talk, KEY, key.0.to_vec());
    }
}

/// What is to be done once the lock is let go.
enum Out {
    Say(u8, Vec<u8>),
    AskPiece,
    Show((u16, u16), Vec<joyportal_screen::Frame>),
    /// The lock screen's picture is over: the watch's own comes back.
    Back,
    Word(&'static str, bool),
    Tick,
}

impl Seat {
    fn new(service: DeviceId) -> Seat {
        Seat {
            service,
            showing: None,
            sitting: None,
            since: Instant::now(),
            sat: None,
            rested: false,
            held: Vec::new(),
            size: None,
            here: Instant::now(),
            again: None,
            word: "none",
        }
    }

    fn open(&self) -> bool {
        self.sitting.as_ref().is_some_and(Sitting::open)
    }

    /// Begins to sit down.
    fn begin(&mut self, mine: &[u8; 32], out: &mut Vec<Out>) {
        self.sitting = Some(Sitting::new(Secret::from_bytes(*mine), self.service));
        self.since = Instant::now();
        self.sat = None;
        self.rested = false;
        out.push(Out::Say(KNOCK, Vec::new()));
        out.push(Out::Tick);
    }

    /// The sitting is over, or never came to be.
    fn over(&mut self, sat: Option<Result<(), u8>>, out: &mut Vec<Out>) {
        let was = self.open();
        self.sitting = None;
        self.sat = sat;
        self.rested = was && sat.is_none() && self.showing == Some(1);
        self.held.clear();
        self.again = None;
        if self.size.take().is_some() {
            out.push(Out::Back);
        }
    }

    fn say(&mut self, ask: &Ask, out: &mut Vec<Out>) {
        if let Some(sealed) = self.sitting.as_mut().and_then(|s| s.say(ask)) {
            out.push(Out::Say(TAKE, sealed));
        }
    }

    fn word(&mut self, out: &mut Vec<Out>) {
        let word = phone::word(self.showing, self.sat, self.rested);
        if word != self.word {
            self.word = word;
            out.push(Out::Word(word, false));
        }
    }
}

/// Does it, and starts the clock of a sitting where one began.
fn finish(inner: &Arc<Inner>, pc: DeviceId, out: Vec<Out>) {
    if done(inner, pc, out) {
        tick(inner);
    }
}

/// Does what was put off until the lock was let go. `true` when a sitting began and its clock is to run.
fn done(inner: &Inner, pc: DeviceId, out: Vec<Out>) -> bool {
    let mut begun = false;
    let talk = talk_of(inner, pc);
    let sink = lock(&inner.sink).clone();
    for step in out {
        match step {
            Out::Say(what, bytes) => {
                if let Some(talk) = &talk {
                    tell(talk, what, bytes);
                }
            }
            Out::AskPiece => {
                if let Some(talk) = &talk {
                    tell_piece(talk, Vec::new());
                }
            }
            Out::Show(size, frames) => {
                let Some(sink) = &sink else { continue };
                let told = lock(&inner.lockfar).seats.get_mut(&pc).map(|s| s.size.replace(size));
                for (name, ..) in crate::watch::views_to(inner, pc) {
                    if told != Some(Some(size)) {
                        let format = VideoFormat {
                            width: u32::from(size.0),
                            height: u32::from(size.1),
                            config: &[],
                        };
                        sink.started(&name, &format);
                    }
                    for frame in &frames {
                        let picture = VideoPicture {
                            seq: frame.id,
                            time_us: frame.capture_us,
                            key: frame.key,
                            data: &frame.data,
                        };
                        sink.picture(&name, &picture);
                    }
                }
            }
            Out::Back => {
                for (name, req, talk, size) in crate::watch::views_to(inner, pc) {
                    if let (Some(sink), Some((width, height))) = (&sink, size) {
                        sink.started(&name, &VideoFormat { width, height, config: &[] });
                    }
                    let _ = talk.send(&KeyAsk { req }.into());
                }
            }
            Out::Word(state, changed) => {
                let mut data = json!({"to": hex(&pc.0), "state": state});
                if changed {
                    data["changed"] = json!(true);
                }
                inner.emit("lock", data);
            }
            Out::Tick => begun = true,
        }
    }
    begun
}

/// A step came: from a device to this computer, or this computer's answer to a step of ours.
pub(crate) fn came(inner: &Arc<Inner>, talk: &Arc<Talk>, what: u8, bytes: &[u8]) {
    if what & ANSWER == 0 {
        return work(inner, Job::Step(talk.clone(), what, bytes.to_vec()));
    }
    let pc = talk.peer();
    let mut out = Vec::new();
    {
        let mut far_all = lock(&inner.lockfar);
        let far = &mut *far_all;
        let Some((mine, _)) = &far.mine else { return };
        match (what & !ANSWER, bytes) {
            (KEY, key) => match <[u8; 32]>::try_from(key).ok().map(DeviceId) {
                Some(service) => match phone::pin(&Files(far.dir.clone()), &pc, &service) {
                    Some(Pin::First | Pin::Same) => {
                        far.seats.entry(pc).or_insert_with(|| Seat::new(service));
                        out.push(Out::Say(STATE, Vec::new()));
                    }
                    // Another key than the one held to: someone may stand between. It is not used.
                    Some(Pin::Changed) => {
                        far.seats.remove(&pc);
                        out.push(Out::Word("none", true));
                    }
                    None => {
                        far.seats.remove(&pc);
                    }
                },
                // No service there: nothing can be done at its lock screen. It may still say that it is locked.
                None => {
                    if far.seats.remove(&pc).is_some_and(|s| s.word != "none") {
                        out.push(Out::Word("none", false));
                    }
                }
            },
            (step, bytes) => {
                if step == STATE && !far.seats.contains_key(&pc) {
                    // A computer without a service: only whether it is locked.
                    let locked = bytes == [portal::LOCKED_NO_SERVICE];
                    let word = if locked { "off" } else { "none" };
                    if far.plain.insert(pc, word).unwrap_or("none") != word {
                        out.push(Out::Word(word, false));
                    }
                }
                let Some(seat) = far.seats.get_mut(&pc) else {
                    drop(far_all);
                    done(inner, pc, out);
                    return;
                };
                far.plain.remove(&pc);
                match (step, bytes) {
                    (STATE, [showing]) => {
                        seat.showing = Some(*showing);
                        if *showing != 1 {
                            seat.over(None, &mut out);
                            seat.rested = false;
                        } else if seat.sitting.is_none() && !crate::watch::views_to(inner, pc).is_empty() {
                            seat.begin(mine, &mut out);
                        }
                    }
                    (STATE, _) => {
                        seat.showing = None;
                        seat.over(None, &mut out);
                    }
                    // Refused before a number was given: why is kept, so the page can say it (not on the list yet).
                    (KNOCK, [carry::NO, why]) => seat.over(Some(Err(*why)), &mut out),
                    (KNOCK, number) => match seat.sitting.as_mut().and_then(|s| s.number(number)) {
                        Some(first) => out.push(Out::Say(BEGIN, first)),
                        None => seat.over(Some(Err(0)), &mut out),
                    },
                    (BEGIN, answer) => match seat.sitting.as_mut().map(|s| s.begun(answer)) {
                        Some(Ok(())) => {
                            seat.sat = Some(Ok(()));
                            seat.here = Instant::now();
                            out.push(Out::AskPiece);
                            for ask in std::mem::take(&mut seat.held) {
                                seat.say(&ask, &mut out);
                            }
                        }
                        Some(Err(why)) => seat.over(Some(Err(why)), &mut out),
                        None => {}
                    },
                    (TAKE, [carry::OK]) => {}
                    // One press too many at once, or one Windows did not take: the sitting goes on.
                    (TAKE, [carry::NO, why])
                        if *why == carry::why_byte(Refused::TooFast) || *why == carry::why_byte(Refused::NotTaken) => {}
                    (TAKE, _) if seat.open() => seat.over(None, &mut out),
                    _ => {}
                }
                seat.word(&mut out);
            }
        }
    }
    finish(inner, pc, out);
}

/// A piece of the picture came, or a device asks this computer for the next one.
pub(crate) fn piece_came(inner: &Arc<Inner>, talk: &Arc<Talk>, bytes: &[u8]) {
    if bytes.is_empty() {
        return work(inner, Job::Piece(talk.clone()));
    }
    let pc = talk.peer();
    let mut out = Vec::new();
    {
        let mut far = lock(&inner.lockfar);
        let Some(seat) = far.seats.get_mut(&pc) else { return };
        let Some(sitting) = seat.sitting.as_mut().filter(|s| s.open()) else {
            return;
        };
        match sitting.piece(bytes) {
            Piece::Frames(size, frames) => {
                out.push(Out::Show(size, frames));
                out.push(Out::AskPiece);
            }
            Piece::More => out.push(Out::AskPiece),
            Piece::Nothing => seat.again = Some(Instant::now() + AGAIN),
            Piece::Over => {
                seat.over(None, &mut out);
                // The service let it go (he is in, or it was quiet for long): the next key opens it again, if that
                // computer still says it is locked.
                seat.rested = seat.showing == Some(1);
            }
        }
        seat.word(&mut out);
    }
    finish(inner, pc, out);
}

/// While a device sits somewhere: says it is still there, asks again for a picture that had not changed, and gives up
/// a try to sit down that takes too long.
fn tick(inner: &Arc<Inner>) {
    {
        let mut far = lock(&inner.lockfar);
        if far.ticking {
            return;
        }
        far.ticking = true;
    }
    let me = inner.clone();
    let run = move || {
        loop {
            std::thread::sleep(AGAIN);
            let mut outs = Vec::new();
            {
                let mut far = lock(&me.lockfar);
                for (pc, seat) in &mut far.seats {
                    let mut out = Vec::new();
                    if seat.open() {
                        if seat.here.elapsed() >= HERE {
                            seat.here = Instant::now();
                            seat.say(&Ask::Here, &mut out);
                        }
                        if seat.again.is_some_and(|at| at <= Instant::now()) {
                            seat.again = None;
                            out.push(Out::AskPiece);
                        }
                    } else if seat.sitting.is_some() && seat.since.elapsed() >= SIT {
                        seat.over(Some(Err(0)), &mut out);
                        seat.word(&mut out);
                    }
                    outs.push((*pc, out));
                }
                if me.stopping() || far.seats.values().all(|s| s.sitting.is_none()) {
                    far.ticking = false;
                    break;
                }
            }
            for (pc, out) in outs {
                finish(&me, pc, out);
            }
        }
    };
    if !inner.spawn("portal-lock-sitting", run) {
        lock(&inner.lockfar).ticking = false;
    }
}

/// Whether this device sits at that computer's lock screen.
pub(crate) fn sits(inner: &Inner, pc: DeviceId) -> bool {
    lock(&inner.lockfar).seats.get(&pc).is_some_and(Seat::open)
}

/// That computer's screen is being watched: if it is at its lock screen, this device sits down there.
pub(crate) fn watching(inner: &Arc<Inner>, pc: DeviceId) {
    let mut out = Vec::new();
    {
        let mut far_all = lock(&inner.lockfar);
        let far = &mut *far_all;
        let (Some((mine, _)), Some(seat)) = (&far.mine, far.seats.get_mut(&pc)) else {
            // Said again for the new page, where that computer says anything at all.
            let word = far.plain.get(&pc).copied();
            drop(far_all);
            if let Some(word) = word {
                done(inner, pc, vec![Out::Word(word, false)]);
            }
            return;
        };
        if seat.showing == Some(1) && seat.sitting.is_none() {
            seat.begin(mine, &mut out);
        }
        // Said again: the page that shows it is new.
        out.push(Out::Word(seat.word, false));
    }
    finish(inner, pc, out);
}

/// A watch of that computer's screen ended: with the last one the sitting ends too.
pub(crate) fn unwatched(inner: &Inner, pc: DeviceId) {
    if !crate::watch::views_to(inner, pc).is_empty() {
        return;
    }
    let mut out = Vec::new();
    {
        let mut far = lock(&inner.lockfar);
        let Some(seat) = far.seats.get_mut(&pc) else { return };
        if seat.sitting.is_none() {
            return;
        }
        seat.say(&Ask::End, &mut out);
        seat.size = None;
        seat.over(None, &mut out);
        seat.rested = false;
        seat.word(&mut out);
    }
    done(inner, pc, out);
}

/// A conversation ended. On a computer the device that sat is gone; on a device the computer is.
pub(crate) fn closed(inner: &Arc<Inner>, talk: &Arc<Talk>) {
    let peer = talk.peer();
    // Another conversation with that device goes on: nothing is lost.
    let others = inner.talks(peer);
    if others.iter().any(|t| !Arc::ptr_eq(t, talk) && t.is_ready() && t.knows(Kind::LockTalk)) {
        return;
    }
    let mut out = Vec::new();
    {
        let mut far = lock(&inner.lockfar);
        if let (Some(jobs), Some(key)) = (&far.jobs, far.keys.get(&peer)) {
            let _ = jobs.send(Job::Left(*key));
        }
        if let Some(mut seat) = far.seats.remove(&peer) {
            seat.over(None, &mut out);
            if seat.word != "none" {
                out.push(Out::Word("lost", false));
            }
        }
        if far.plain.remove(&peer).is_some_and(|word| word != "none") {
            out.push(Out::Word("lost", false));
        }
    }
    finish(inner, peer, out);
}

/// The device was removed here. On a computer it is taken off the service's list at once; on a device the service key
/// of that computer is let go, so that pairing it again starts afresh.
pub(crate) fn forget_device(inner: &Arc<Inner>, id: DeviceId) {
    {
        let mut far = lock(&inner.lockfar);
        far.seats.remove(&id);
        far.plain.remove(&id);
        phone::forget(&Files(far.dir.clone()), &id);
    }
    relist(inner);
}

fn press(inner: &Arc<Inner>, to: DeviceId, asks: Vec<Ask>) -> Result<Value, String> {
    let mut out = Vec::new();
    {
        let mut far = lock(&inner.lockfar);
        let far = &mut *far;
        let (Some((mine, _)), Some(seat)) = (&far.mine, far.seats.get_mut(&to)) else {
            return Err("That computer's lock screen cannot be used from here.".into());
        };
        if seat.showing != Some(1) {
            return Err("That computer is not at its lock screen.".into());
        }
        if seat.open() {
            for ask in &asks {
                seat.say(ask, &mut out);
            }
        } else {
            if seat.held.len() + asks.len() > HELD {
                return Err("Too many keys at once.".into());
            }
            seat.held.extend(asks);
            if seat.sitting.is_none() {
                seat.begin(mine, &mut out);
            }
        }
    }
    finish(inner, to, out);
    Ok(json!({}))
}

/// `lock_key`: one key of the keys under the picture. Never logged, also not when it fails.
pub(crate) fn key(inner: &Arc<Inner>, to: DeviceId, name: &str) -> Result<Value, String> {
    let asks = phone::key(name).ok_or_else(|| {
        if name == "other" {
            "Windows' other ways to sign in cannot be chosen from here yet.".to_owned()
        } else {
            "That key is not one of the keys there.".to_owned()
        }
    })?;
    press(inner, to, asks)
}

/// The pointer and the text of the ordinary way, while this device sits at that computer's lock screen. What has no
/// meaning there is left out.
pub(crate) fn input(inner: &Arc<Inner>, to: DeviceId, messages: &[Message]) -> Result<(), String> {
    let mut asks = Vec::new();
    for m in messages {
        match m {
            Message::PointerTo(p) => asks.push(Press::Point {
                x: (p.x >> 16) as u16,
                y: (p.y >> 16) as u16,
            }),
            Message::PointerButton(b) if b.button == Button::Left => asks.push(Press::Button { down: b.down }),
            Message::Type(t) => asks.extend(t.text.reveal().chars().filter(|c| !c.is_control()).map(Press::Text)),
            _ => {}
        }
    }
    press(inner, to, asks.into_iter().map(Ask::Press).collect()).map(|_| ())
}
