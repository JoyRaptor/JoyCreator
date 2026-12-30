//! One connection's memory: what has arrived, what was asked, and what to make of the next bytes.
//! It does no input or output of its own.

use crate::door::{Allowed, Door, Late, Refusal};
use crate::messages::{BODY_MAX, Bye, Class, Going, HEAD, Hello, Kind, Lane, Message, NotPaired};
use crate::wire::{DeviceId, Field, Id, Line, Reader};
use crate::{VERSION, Version};
use std::collections::{BTreeMap, VecDeque};

/// The most requests open at once, each way.
pub const OPEN_MAX: usize = 256;
/// The connection ends when refused messages outnumber good ones by this many.
pub const REFUSALS_MAX: u32 = 256;
/// How many ids each of the short memories below keeps.
pub const RECENT_MAX: usize = 256;
/// How many changes from one transfer to another are remembered, to say which one a refusal is about.
const RUNS_MAX: usize = 1024;

/// What came of some bytes.
#[allow(clippy::large_enum_variant)] // They are handled one at a time and never kept.
#[derive(PartialEq, Eq, Debug)]
pub enum Event {
    /// Act on this.
    Do(Allowed),
    /// One message was refused; the connection goes on.
    Refused {
        /// Why.
        why: Refusal,
        /// The kind's number.
        kind: u16,
        /// The message's number on its lane.
        number: u64,
    },
    /// A kind this version does not know; the connection goes on.
    Unknown {
        /// The kind's number.
        kind: u16,
        /// The message's number on its lane.
        number: u64,
    },
    /// Close the connection now, and let go of everything the device was holding down.
    Close(Refusal),
}

/// The last few ids of some sort.
#[derive(Default)]
struct Recent(VecDeque<Id>);

impl Recent {
    fn has(&self, id: &Id) -> bool {
        self.0.contains(id)
    }
    fn add(&mut self, id: Id) {
        self.0.push_back(id);
        if self.0.len() > RECENT_MAX {
            self.0.pop_front();
        }
    }
    fn forget(&mut self, id: &Id) {
        self.0.retain(|i| i != id);
    }
}

/// What the door needs to know about a connection.
#[derive(Default)]
pub struct State {
    theirs: Option<Version>,
    heard_back: bool,
    /// Our open requests, and each one's number on its lane.
    asked: BTreeMap<Id, (Kind, u64)>,
    /// Their open requests.
    serving: BTreeMap<Id, Kind>,
    /// Requests that ended a moment ago, ours and theirs: what was still on its way for them is dropped quietly.
    asked_before: Recent,
    served_before: Recent,
    /// Cancelled by them before the request itself was here.
    cancelled: Recent,
    /// The clips they offered as their own.
    offered: Recent,
    /// The last pairing on this connection.
    late: Late,
    /// From which number on the files lane we sent bytes for which transfer.
    runs: VecDeque<(u64, Id)>,
}

/// What a watcher says about its watch.
pub(crate) fn of_a_watch(k: Kind) -> bool {
    matches!(k, Kind::PictureGot | Kind::KeyAsk | Kind::WatchWishes)
}

/// The messages of a transfer that open nothing by themselves.
fn carries_file(k: Kind) -> bool {
    matches!(k, Kind::FileStart | Kind::FileData | Kind::FileEnd)
}

impl State {
    pub(crate) fn greeted(&self) -> bool {
        self.theirs.is_some()
    }
    pub(crate) fn heard_back(&self) -> bool {
        self.greeted() && self.heard_back
    }
    /// Whether they may open this request now.
    pub(crate) fn may_open(&self, req: &Id, kind: Kind) -> Result<(), Refusal> {
        if self.cancelled.has(req) {
            return Err(Refusal::Cancelled);
        }
        match self.serving.get(req) {
            // The same transfer once more. Anything else would borrow what the first request was allowed.
            Some(Kind::FileOffer) if kind == Kind::FileOffer => Ok(()),
            Some(_) => Err(Refusal::InUse),
            None if self.serving.len() >= OPEN_MAX => Err(Refusal::Busy),
            None => Ok(()),
        }
    }
    /// Whether they offered this clip as their own over this connection.
    pub(crate) fn has_offered(&self, clip: &Id) -> bool {
        self.offered.has(clip)
    }
    pub(crate) fn asked(&self, req: &Id, answer: Kind) -> bool {
        self.asked
            .get(req)
            .is_some_and(|(k, _)| k.answers().contains(&answer))
    }
    /// The request of theirs that this would answer.
    pub(crate) fn serving(&self, req: &Id, answer: Kind) -> Option<Kind> {
        self.serving
            .get(req)
            .copied()
            .filter(|k| k.answers().contains(&answer))
    }
    /// A request of ours is over.
    fn end_asked(&mut self, req: Id) {
        if self.asked.remove(&req).is_some() {
            self.asked_before.add(req);
        }
    }
    /// A request of theirs is over. False when there was none.
    fn end_served(&mut self, req: Id) -> bool {
        let had = self.serving.remove(&req).is_some();
        if had {
            self.served_before.add(req);
        }
        had
    }
    /// They refused, or did not know, our message with this number. The open request it belonged to is over.
    fn turned_down(&mut self, kind: u16, number: u64) -> Option<Id> {
        let kind = Kind::from_number(kind)?;
        let req = if carries_file(kind) {
            let run = self.runs.iter().rev().find(|(first, _)| *first <= number)?;
            Some(run.1).filter(|r| self.asked.contains_key(r))
        } else {
            let mut open = self.asked.iter();
            open.find(|(_, o)| **o == (kind, number)).map(|(r, _)| *r)
        }?;
        self.end_asked(req);
        Some(req)
    }
}

/// One lane's half-read message.
#[derive(Default)]
struct LaneIn {
    head: Vec<u8>,
    now: Option<(Kind, usize, u64)>,
    body: Vec<u8>,
    skip: usize,
    last: u64,
}

/// One connection.
pub struct Conn {
    peer: DeviceId,
    state: State,
    lanes: [LaneIn; 4],
    sent: [u64; 4],
    refusals: u32,
    closed: bool,
    /// The minor version spoken here; less than ours only in tests.
    speaks: u16,
    /// A device we do not know said Hello.
    greeted_unknown: bool,
}

impl Conn {
    /// `peer` is the key the encrypted connection proved, never something a message said.
    pub fn new(peer: DeviceId) -> Conn {
        Conn {
            peer,
            state: State::default(),
            lanes: Default::default(),
            sent: [0; 4],
            refusals: 0,
            closed: false,
            speaks: VERSION.minor,
            greeted_unknown: false,
        }
    }

    /// The other device.
    pub fn peer(&self) -> DeviceId {
        self.peer
    }

    /// The version both speak, once greeted.
    pub fn version(&self) -> Option<Version> {
        let ours = Version { minor: self.speaks, ..VERSION };
        self.state.theirs.and_then(|v| ours.agree(v))
    }

    /// For tests: behave as an older version on this connection. Before the greeting.
    #[doc(hidden)]
    pub fn speak_as(&mut self, minor: u16) {
        self.speaks = minor.min(VERSION.minor);
    }

    /// Whether ordinary messages may be sent.
    pub fn is_ready(&self) -> bool {
        self.state.heard_back() && !self.closed
    }

    /// Whether this message is about a request that is open on this connection, so that it must go over this one: an
    /// answer to one of theirs, or a part or the end of one of ours.
    pub fn carries(&self, m: &Message) -> bool {
        let (kind, Some(req)) = (m.kind(), m.req()) else {
            return false;
        };
        match kind.class() {
            Class::Answer => self.state.serving(&req, kind).is_some(),
            _ if carries_file(kind)
                || of_a_watch(kind)
                || matches!(kind, Kind::Cancel | Kind::HopEnd | Kind::AskStop) =>
            {
                self.state.asked.contains_key(&req)
            }
            _ => false,
        }
    }

    /// Whether this pairing message of ours belongs to the pairing that runs, or just ended, over this connection. A
    /// `PairAsk` begins a new one, so it belongs to none.
    pub fn carries_pairing(&self, door: &Door, kind: Kind) -> bool {
        let run = self.state.late.run;
        kind != Kind::PairAsk && run.is_some() && run == door.desk.run_of(kind)
    }

    /// Whether the pairing that is going on now runs over this connection.
    pub fn runs_pairing(&self, door: &Door) -> bool {
        self.state.late.run.is_some() && self.state.late.run == door.desk.run()
    }

    /// Whether our pointer is visiting them over this connection.
    pub fn visits_them(&self) -> bool {
        let mut open = self.state.asked.values();
        open.any(|(k, _)| *k == Kind::HopIn)
    }

    /// Whether their pointer is visiting us over this connection.
    pub fn visits_us(&self) -> bool {
        self.state.serving.values().any(|k| *k == Kind::HopIn)
    }

    /// The greeting to send first.
    pub fn hello(device: crate::messages::DeviceKind, name: Line<64>) -> Hello {
        Hello {
            mark: *b"JOYP",
            major: VERSION.major,
            minor: VERSION.minor,
            device,
            name,
        }
    }

    /// Bytes for one message, or why it may not go to that device.
    pub fn send(&mut self, door: &Door, message: &Message) -> Result<(Lane, Vec<u8>), Refusal> {
        if self.closed {
            return Err(Refusal::NotPaired);
        }
        door.check_out(&self.peer, &self.state, message)?;
        let kind = message.kind();
        if kind.since() > 0 && self.version().is_none_or(|v| v.minor < kind.since()) {
            return Err(Refusal::Version);
        }
        let opens = !kind.answers().is_empty();
        if let Some(req) = message.req().filter(|_| opens) {
            match self.state.asked.get(&req) {
                Some((Kind::FileOffer, _)) if kind == Kind::FileOffer => {}
                Some(_) => return Err(Refusal::InUse),
                None if self.state.asked.len() >= OPEN_MAX => return Err(Refusal::Busy),
                None => {}
            }
        }
        let lane = kind.lane();
        let number = self.sent[lane as usize] + 1;
        let frame = message.frame(number).map_err(|_| Refusal::Malformed)?;
        self.sent[lane as usize] = number;
        if let Message::PairAsk(m) = message {
            self.state.late = Late {
                run: Some(m.commit),
                yes: None,
            };
        }
        if let Some(req) = message.req() {
            if opens {
                self.state.asked_before.forget(&req);
                self.state.asked.insert(req, (kind, number));
            } else if matches!(kind, Kind::Cancel | Kind::HopEnd | Kind::AskStop) {
                self.state.end_asked(req);
            } else if message.is_last() {
                self.state.end_served(req);
            } else if carries_file(kind) && self.state.runs.back().is_none_or(|(_, r)| *r != req) {
                self.state.runs.push_back((number, req));
                if self.state.runs.len() > RUNS_MAX {
                    self.state.runs.pop_front();
                }
            }
        }
        Ok((lane, frame))
    }

    /// A frame for a datagram: it has no place in a lane's numbering, so it may be lost or come late. Only for what
    /// is made for that.
    pub fn loose(&mut self, door: &Door, message: &Message) -> Result<Vec<u8>, Refusal> {
        let kind = message.kind();
        if self.closed || !self.is_ready() {
            return Err(Refusal::NotPaired);
        }
        door.check_out(&self.peer, &self.state, message)?;
        if !matches!(kind, Kind::PointerTrack | Kind::SoundPiece) || self.version().is_none_or(|v| v.minor < kind.since()) {
            return Err(Refusal::Version);
        }
        message.frame(0).map_err(|_| Refusal::Malformed)
    }

    /// A datagram of theirs. Anything else than what may come that way, or before the hellos, is dropped unsaid.
    pub fn came_loose(&mut self, door: &Door, bytes: &[u8]) -> Option<Event> {
        if self.closed || !self.is_ready() || bytes.len() < HEAD {
            return None;
        }
        let mut r = Reader::new(&bytes[..HEAD]);
        let (kind, len) = (u16::take(&mut r).ok()?, u32::take(&mut r).ok()? as usize);
        let may = [Kind::PointerTrack, Kind::SoundPiece];
        let kind = may.into_iter().find(|k| *k as u16 == kind)?;
        if len != bytes.len() - HEAD || len > kind.max_body() {
            return None;
        }
        door.may_knock(&self.peer, Some(kind)).ok()?;
        self.body(door, kind, 0, &bytes[HEAD..])
            .filter(|e| matches!(e, Event::Do(_)))
    }

    /// Their open requests that needed a right they no longer have. Answer each with `Failed` (not allowed).
    pub fn no_longer_allowed(&self, door: &Door) -> Vec<Id> {
        let rights = door.peer(&self.peer).map(|p| p.rights).unwrap_or_default();
        let open = self.state.serving.iter();
        open.filter(|(_, k)| !k.allowed_by(rights))
            .map(|(r, _)| *r)
            .collect()
    }

    /// Ends the connection with a device that is not in our list, and gives the one thing it is still told: that it was
    /// removed, if it was greeted before; that it is not paired, if it said Hello and [`Door::may_tell_unknown`] agrees;
    /// and otherwise nothing.
    pub fn last_word(&mut self, door: &mut Door, now_ms: u64) -> Option<(Lane, Vec<u8>)> {
        if door.peer(&self.peer).is_some() {
            return None;
        }
        self.closed = true;
        let message: Message = if std::mem::take(&mut self.state.heard_back) {
            Going { why: Bye::Removed }.into()
        } else if std::mem::take(&mut self.greeted_unknown)
            && door.may_tell_unknown(&self.peer, now_ms)
        {
            NotPaired {}.into()
        } else {
            return None;
        };
        let lane = message.kind().lane();
        let number = &mut self.sent[lane as usize];
        *number += 1;
        Some((lane, message.frame(*number).ok()?))
    }

    /// The first thing these bytes from one lane mean; what it used is taken off their front. Call it until it gives
    /// `None`, and act on each event BEFORE asking for the next: a pairing, a removal or a changed right counts from
    /// the very next message. Any cut between the bytes gives the same result.
    pub fn next(&mut self, door: &Door, lane: Lane, bytes: &mut &[u8]) -> Option<Event> {
        loop {
            if self.closed {
                return None;
            }
            if self.refusals >= REFUSALS_MAX {
                self.closed = true;
                return Some(Event::Close(Refusal::TooMany));
            }
            let l = &mut self.lanes[lane as usize];
            if l.skip > 0 {
                l.skip -= cut(bytes, l.skip).len();
                if l.skip > 0 {
                    return None;
                }
            }
            let event = match l.now {
                None => {
                    l.head.extend_from_slice(cut(bytes, HEAD - l.head.len()));
                    if l.head.len() < HEAD {
                        return None;
                    }
                    self.head(door, lane)
                }
                Some((kind, len, number)) => {
                    l.body.extend_from_slice(cut(bytes, len - l.body.len()));
                    if l.body.len() < len {
                        return None;
                    }
                    let body = std::mem::take(&mut l.body);
                    l.now = None;
                    self.body(door, kind, number, &body)
                }
            };
            let Some(event) = event else { continue };
            match event {
                Event::Refused { .. } | Event::Unknown { .. } => self.refusals += 1,
                Event::Do(_) => self.refusals = self.refusals.saturating_sub(1),
                Event::Close(_) => self.closed = true,
            }
            return Some(event);
        }
    }
    /// The head is whole: decide before keeping a single byte of the body.
    fn head(&mut self, door: &Door, lane: Lane) -> Option<Event> {
        let l = &mut self.lanes[lane as usize];
        let head = std::mem::take(&mut l.head);
        let mut r = Reader::new(&head);
        let (Ok(k), Ok(len), Ok(number)) =
            (u16::take(&mut r), u32::take(&mut r), u64::take(&mut r))
        else {
            return Some(Event::Close(Refusal::Malformed));
        };
        let (kind, len) = (Kind::from_number(k), len as usize);
        let mut unheard = false;
        if let Err(why) = door.may_knock(&self.peer, kind) {
            let hello = kind == Some(Kind::Hello);
            // It still has us in its list, and we are pairing with it again.
            unheard = hello && door.desk.hears(&self.peer);
            if !unheard {
                self.greeted_unknown = hello;
                return Some(Event::Close(why));
            }
        }
        if len > kind.map_or(BODY_MAX, Kind::max_body) {
            return Some(Event::Close(Refusal::TooLarge));
        }
        if kind.is_some_and(|k| k.lane() != lane) {
            return Some(Event::Close(Refusal::WrongLane));
        }
        if number <= l.last {
            l.skip = len;
            return Some(Event::Refused {
                why: Refusal::Repeated,
                kind: k,
                number,
            });
        }
        if number > l.last + 1 {
            return Some(Event::Close(Refusal::Hole));
        }
        l.last = number;
        if unheard {
            l.skip = len;
            return None;
        }
        match kind {
            Some(kind) => {
                l.body = Vec::with_capacity(len);
                l.now = Some((kind, len, number));
                None
            }
            None => {
                l.skip = len;
                Some(Event::Unknown { kind: k, number })
            }
        }
    }

    fn body(&mut self, door: &Door, kind: Kind, number: u64, body: &[u8]) -> Option<Event> {
        let refuse = |why: Refusal| {
            Some(if why.ends_connection() {
                Event::Close(why)
            } else {
                Event::Refused {
                    why,
                    kind: kind as u16,
                    number,
                }
            })
        };
        // Another major version first of all: we may not understand the rest of what it says.
        if kind == Kind::Hello
            && body.starts_with(b"JOYP")
            && body
                .get(4..6)
                .is_some_and(|v| v != VERSION.major.to_be_bytes())
        {
            return refuse(Refusal::Version);
        }
        let Ok(message) = Message::decode(kind, body) else {
            return refuse(Refusal::Malformed);
        };
        if let Some(req) = message.req() {
            let answer = kind.class() == Class::Answer;
            if answer && self.state.asked_before.has(&req)
                || (carries_file(kind) || of_a_watch(kind)) && self.state.served_before.has(&req)
            {
                return None;
            }
        }
        let mut ok = match door.check(self.peer, &self.state, message) {
            Ok(ok) => ok,
            Err(why) => return refuse(why),
        };
        match ok.message() {
            Message::Hello(h) => {
                if self.state.greeted() {
                    return refuse(Refusal::Repeated);
                }
                let theirs = Version {
                    major: h.major,
                    minor: h.minor,
                };
                self.state.theirs = Some(theirs);
            }
            Message::HelloBack(h) if h.major != VERSION.major => return refuse(Refusal::Version),
            Message::HelloBack(_) => self.state.heard_back = true,
            Message::Refused(m) => {
                let about = self.state.turned_down(m.kind, m.number);
                ok.set_about(about);
            }
            Message::NotUnderstood(m) => {
                let about = self.state.turned_down(m.kind, m.number);
                ok.set_about(about);
            }
            // A new attempt begins on this connection: an earlier yes has nothing to do with it.
            Message::PairAsk(m) => {
                self.state.late = Late {
                    run: Some(m.commit),
                    yes: None,
                };
            }
            Message::PairWord(_) | Message::PairShow(_) => self.state.late.yes = None,
            Message::PairYes(m) => self.state.late.yes = Some(m.attempt),
            Message::PairNo(_) => ok.set_late(self.state.late),
            Message::ClipOffer(m) => {
                self.state.offered.forget(&m.clip);
                self.state.offered.add(m.clip);
            }
            m => {
                if let Some(req) = m.req() {
                    if !kind.answers().is_empty() {
                        self.state.served_before.forget(&req);
                        self.state.serving.insert(req, kind);
                    } else if matches!(kind, Kind::Cancel | Kind::HopEnd | Kind::AskStop) {
                        let known =
                            self.state.end_served(req) || self.state.served_before.has(&req);
                        if !known && kind == Kind::Cancel {
                            self.state.cancelled.add(req);
                        }
                    } else if m.is_last() {
                        self.state.end_asked(req);
                    }
                }
            }
        }
        Some(Event::Do(ok))
    }
}

/// Take at most `n` bytes off the front.
fn cut<'a>(bytes: &mut &'a [u8], n: usize) -> &'a [u8] {
    let (now, rest) = bytes.split_at(n.min(bytes.len()));
    *bytes = rest;
    now
}
