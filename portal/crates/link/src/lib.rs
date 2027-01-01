//! What any connection must offer ([`Link`], [`Network`]), and the conversation that runs over it ([`Talk`]).
//!
//! The real one (iroh, Part 1) implements these two traits and nothing else has to change.

use joyportal_contract::conn::{Conn, Event};
use joyportal_contract::engine::Route;
use joyportal_contract::messages::{
    BODY_MAX, BarAct, Button, Cancel, Fail, Failed, HEAD, HaveLetGo, HelloBack, Key, LetGo, NotUnderstood,
    Ping, PointerButton, Pong, Refused, Rest, YouMay,
};
use joyportal_contract::pairing::{Card, Step};
use joyportal_contract::pen::{TOUCHING, Take, Track};
use joyportal_contract::{
    Allowed, Class, DeviceId, Door, Kind, Lane, Message, Refusal, Right, Rights,
};
use std::collections::BTreeSet;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex, MutexGuard};
use std::time::Duration;

/// The most bytes a link may hand over at once.
pub const CHUNK_MAX: usize = 64 * 1024;

/// Why a link did not do it.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum LinkError {
    /// Nobody answers: asleep, off, or away. Try again later.
    NoAnswer,
    /// Somebody answered who does not hold the key that was asked for. Never go on, never ask the owner to accept.
    WrongKey,
    /// The connection is over.
    Closed,
    /// This lane's buffer is full. Try again after some has gone out. Other lanes are not affected.
    Full,
}

/// One encrypted connection to one device.
///
/// An implementation MUST guarantee what `CONTRACT.md` chapter 3 lists. In short: everything is encrypted before the
/// first byte; [`Link::peer`] is the key the other side has proved to hold; bytes on a lane arrive whole, once and in
/// order, or the link closes; nothing from an earlier connection is accepted; lanes do not wait for each other.
pub trait Link: Send + Sync {
    /// The other device's proven key.
    fn peer(&self) -> DeviceId;
    /// Queue bytes on a lane, all or nothing. Never waits.
    fn send(&self, lane: Lane, bytes: &[u8]) -> Result<(), LinkError>;
    /// How many bytes this lane can take now.
    fn room(&self, lane: Lane) -> usize;
    /// The next bytes, at most [`CHUNK_MAX`], the most urgent lane first. `None` when nothing came in this time.
    fn recv(&self, wait: Duration) -> Result<Option<(Lane, Vec<u8>)>, LinkError>;
    /// Straight or through a relay.
    fn route(&self) -> Route;
    /// Make a waiting [`Link::recv`], or the next one, come back at once with nothing: something else changed.
    fn wake(&self) {}
    /// Whether datagrams can go to the other end: unordered, never sent again.
    fn loose(&self) -> bool {
        false
    }
    /// Send one, if that can be done at once; it may be lost.
    fn send_loose(&self, _bytes: &[u8]) {}
    /// The next one that has come.
    fn take_loose(&self) -> Option<Vec<u8>> {
        None
    }
    /// Give it up: nothing more is sent over it. What the other side sends until it has heard of that is still to be
    /// received, so go on calling `recv` until it says `Closed`.
    fn close(&self);
    /// One of the two sides has given it up: what can go over another connection goes there.
    fn retiring(&self) -> bool {
        false
    }
}

/// Making connections.
pub trait Network: Send + Sync {
    /// This device's key.
    fn me(&self) -> DeviceId;
    /// Connect to exactly this key.
    fn connect(&self, to: &DeviceId) -> Result<Arc<dyn Link>, LinkError>;
    /// The next device that connects to us. Its key is proven; whether it may do anything is the door's business.
    fn accept(&self, wait: Duration) -> Result<Option<Arc<dyn Link>>, LinkError>;
}

/// Why a message was not sent.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum SendError {
    /// The door does not let this out, or the message breaks the contract.
    Refused(Refusal),
    /// The link could not take it.
    Link(LinkError),
}

/// A device that holds a key, button or pen down here and says nothing for this long has it let go.
pub const HOLD_MS: u64 = 2_000;
/// A device that says nothing for this long is asleep or gone: the connection ends.
pub const SILENT_MS: u64 = 15_000;
/// We say something at least this often.
pub const PING_MS: u64 = 5_000;
/// The same, while we hold something down over there. Three of these fit into [`HOLD_MS`].
pub const PING_HOLDING_MS: u64 = 500;

/// While the other device is in use, it is asked this often, and its answer is due.
pub const ASK_MS: u64 = 500;
/// The device counts as in use this long after something was last done there.
pub const IN_USE_MS: u64 = 10_000;

/// What one device holds down on another over one connection. It cannot be printed: which keys are down is private.
#[derive(Clone, Default, PartialEq, Eq)]
pub struct Grip {
    /// Keys, by USB number.
    pub keys: BTreeSet<u16>,
    /// Pointer buttons.
    pub buttons: BTreeSet<Button>,
    /// The present pen stream, hovering or not.
    pub pen: Option<u32>,
    /// Whether that pen touches.
    pub touching: bool,
}

impl Grip {
    /// Whether nothing is down. A hovering pen holds nothing.
    pub fn is_empty(&self) -> bool {
        self.keys.is_empty() && self.buttons.is_empty() && !self.touching
    }

    /// Follow one message of the device that holds.
    fn note(&mut self, m: &Message) {
        match m {
            Message::Key(k) if k.down => {
                self.keys.insert(k.usage);
            }
            Message::Key(k) => {
                self.keys.remove(&k.usage);
            }
            Message::PointerButton(b) if b.down => {
                self.buttons.insert(b.button);
            }
            Message::PointerButton(b) => {
                self.buttons.remove(&b.button);
            }
            Message::Pen(p) => {
                self.pen = Some(p.stream);
                self.touching = p.points.as_slice().last().is_some_and(|p| p.is(TOUCHING));
            }
            Message::PenGone(p) if self.pen == Some(p.stream) => self.take_pen(),
            Message::LetGo(_) | Message::HopEnd(_) => *self = Grip::default(),
            _ => {}
        }
    }

    /// Whether there is anything to let go of, a hovering pen included.
    fn is_used(&self) -> bool {
        !self.is_empty() || self.pen.is_some()
    }

    fn take_pen(&mut self) {
        self.pen = None;
        self.touching = false;
    }

    /// Take out what needed these rights.
    fn without(&mut self, lost: Rights) -> Grip {
        let mut gone = Grip::default();
        if lost.has(Right::Control) {
            gone.keys = std::mem::take(&mut self.keys);
            gone.buttons = std::mem::take(&mut self.buttons);
        }
        if lost.has(Right::Pen) {
            (gone.pen, gone.touching) = (self.pen, self.touching);
            self.take_pen();
        }
        gone
    }
}

/// What came of listening.
pub enum Heard {
    /// Both greetings are done: messages may flow. Look up the rights in the `HelloBack` that comes as `Do`.
    Ready,
    /// Act on this. For `Refused` and `NotUnderstood`, [`Allowed::about`] says which request of ours has ended.
    Do(Allowed),
    /// Something of theirs was refused.
    Refused(Refusal),
    /// They sent a kind this version does not know.
    Unknown(u16),
    /// A step of pairing for the owner to see. A `Send` only comes here when it is for another device, or belongs on
    /// another connection with this one: pass it on over the one that [`pick`] gives, if there is any.
    Pairing(Step),
    /// Let go of this now, and end the pen stream it names: the device was silent too long, lost the right, its stream
    /// has a hole, or this connection ended. It is what was held over THIS connection. What the same device holds over
    /// another one stays down.
    LetGo(Grip),
    /// This connection ended, and with it the other device let go of this, which we held there. If another connection
    /// with it is there, press again what is still held, and begin a new pen stream.
    LetGoThere(Grip),
    /// The owner took these rights away from the device. End the hops, watches and answers that needed them. The
    /// device has been told.
    Lost(Rights),
    /// This connection is over. `LetGo` has come just before, if anything was held over it. End the hops, watches and
    /// answers that ran over it. The reason is there when the device broke a rule; not when the link ended, it was
    /// silent, it said goodbye, or we removed it.
    Closed(Option<Refusal>),
}

/// Take a lock even if another thread fell over while holding it: a frozen door would be worse than its last state.
pub fn lock<T>(m: &Mutex<T>) -> MutexGuard<'_, T> {
    m.lock().unwrap_or_else(std::sync::PoisonError::into_inner)
}

/// What a conversation remembers between two looks at the clock.
#[derive(Default)]
struct Watch {
    looked_ms: Option<u64>,
    heard_ms: u64,
    said_ms: u64,
    /// Something was sent since the last look.
    said: bool,
    /// What they hold down here, and how far their pen got.
    theirs: Grip,
    track: Track,
    /// The stream we last said was ended.
    ended: Option<u32>,
    /// What we hold down there.
    ours: Grip,
    /// What they could do here at the last look. `None` until we have greeted them back.
    rights: Option<Rights>,
    /// What we last told them they may do.
    told: Option<Rights>,
    /// What they last said over this connection that we may do there.
    may: Option<Rights>,
    /// Whether we said we rest, and whether they did.
    i_rest: bool,
    they_rest: bool,
    /// Resting just ended here: silence counts afresh.
    rose: bool,
    /// The shell says a page that works that device is in front.
    using: bool,
    /// Something was done there: in use until then.
    used_until: u64,
    /// The oldest question of ours that has no answer yet, and when the last one went.
    waiting: Option<u64>,
    asked_ms: u64,
    /// How long an answer takes, smoothed.
    round_ms: u64,
}

impl Watch {
    /// How long an answer that is due has been missing: since the question, or since anything last came.
    fn overdue(&self, now_ms: u64) -> u64 {
        self.waiting.map_or(0, |sent| now_ms.saturating_sub(sent.max(self.heard_ms)))
    }

    /// Past this, nothing new is sent there: it would arrive late, all at once.
    fn hold_back(&self) -> u64 {
        (500 + 2 * self.round_ms).clamp(700, 2_000)
    }

    /// Past this, the device is silent. A slow way (a relay, mobile data) gets longer.
    fn too_long(&self) -> u64 {
        (1_200 + 3 * self.round_ms).clamp(1_500, 4_000)
    }

    fn answered(&mut self, token: u64) {
        let Some(now) = self.looked_ms else { return };
        if self.waiting.is_some() && token <= now {
            let round = now - token;
            // A rise counts at once, a fall slowly.
            self.round_ms = if round > self.round_ms { round } else { (7 * self.round_ms + round) / 8 };
            // Later questions may still be out; the next look asks again.
            self.waiting = None;
        }
    }
    /// They let go of what we held, but a press of ours that crossed this may be down again. Gives what to send so that
    /// nothing is. A pen stream that is newer than the one they name goes on.
    fn they_let_go(&mut self, h: &HaveLetGo) -> Vec<Message> {
        // What we did there is over, so nothing there is being used.
        self.used_until = 0;
        if h.stream == self.ours.pen {
            self.ours.take_pen();
        }
        let keys = std::mem::take(&mut self.ours.keys);
        let buttons = std::mem::take(&mut self.ours.buttons);
        if keys.is_empty() && buttons.is_empty() {
            return Vec::new();
        }
        if self.ours.pen.is_none() {
            return vec![LetGo {}.into()];
        }
        // `LetGo` would end the newer stream too.
        let keys = keys
            .into_iter()
            .map(|usage| Key { usage, down: false }.into());
        let up = |button| {
            PointerButton {
                button,
                down: false,
            }
            .into()
        };
        keys.chain(buttons.into_iter().map(up)).collect()
    }

    /// Follow a message of theirs. Gives their pen stream when it is broken and they do not know that yet.
    fn hear(&mut self, m: &Message) -> Option<u32> {
        match m {
            Message::Rest(r) => {
                self.they_rest = r.on;
                return None;
            }
            Message::Pen(p) => {
                if matches!(self.track.take(p), Take::Hole) {
                    return Some(p.stream).filter(|s| self.ended != Some(*s));
                }
            }
            Message::PenGone(p) => {
                self.track.gone(p);
            }
            Message::LetGo(_) | Message::HopEnd(_) => self.track.end(),

            // They let go of what we may not hold any more.
            Message::YouMay(y) => {
                self.ours.without(Rights::MINE.without(y.rights));
                return None;
            }
            _ => {}
        }
        self.theirs.note(m);
        None
    }
}

/// Which connection with ONE device a message goes over. Give all connections with that device in the order in which
/// they were made; pairing counts too.
///
/// - What belongs to an open request goes over the connection the request is open on.
/// - While we hold a key, button or pen there, or our pointer visits, all input goes over that same connection.
/// - Everything else goes over the newest one that is greeted.
pub fn pick<'a>(
    talks: impl DoubleEndedIterator<Item = &'a Arc<Talk>> + Clone,
    message: &Message,
) -> Option<&'a Arc<Talk>> {
    // Those being given up come last of all: what goes over them may find them gone.
    let newest = || talks.clone().rev().filter(|t| !t.retiring());
    let last = talks.clone().next_back();
    let kind = message.kind();
    let input = kind.lane() == Lane::Input && matches!(kind.class(), Class::Does(_));
    newest()
        .find(|t| t.carries(message))
        .or_else(|| newest().find(|t| input && t.holds_there()))
        .or_else(|| newest().find(|t| t.is_ready()))
        .or_else(|| newest().next())
        .or(last)
}

/// Which connections with ONE device to close now, because there is a newer one. Only the device with the smaller key
/// decides that; the other gets nothing here. A spare that is in use is not among them, and none is while a pairing by hand
/// with that device may be running or beginning. So ask again after each round of listening.
pub fn spares<'a>(
    me: &DeviceId,
    talks: impl DoubleEndedIterator<Item = &'a Arc<Talk>>,
) -> Vec<&'a Arc<Talk>> {
    talks
        .rev()
        // One that is being given up is no replacement for another.
        .filter(|t| t.is_ready() && !t.retiring())
        .skip(1)
        .filter(|t| *me < t.peer() && !t.in_use() && !t.may_pair())
        .collect()
}

/// What ONE device lets us do there, and the connection that says so. Give all connections with it, oldest first.
///
/// A change is told over each connection by itself, so an older word can come over one after a newer word over another.
/// The newest connection that said anything decides: as long as it stands, its last word becomes the true one. One that
/// is being given up may never say it, so it counts only when there is no other.
pub fn may_there<'a>(
    talks: impl DoubleEndedIterator<Item = &'a Arc<Talk>> + Clone,
) -> Option<(&'a Arc<Talk>, Rights)> {
    let said = || talks.clone().rev().filter_map(|t| Some((t, t.may()?)));
    said().find(|(t, _)| !t.retiring()).or_else(|| said().next())
}

/// A conversation with one device. All methods take `&self`: one thread may listen while others send.
///
/// Lock order, always: the conversation first, then the door. `watch` is held only for a moment, with no other lock
/// taken inside it.
pub struct Talk {
    link: Arc<dyn Link>,
    door: Arc<Mutex<Door>>,
    card: Card,
    minor: Option<u16>,
    conn: Mutex<Conn>,
    watch: Mutex<Watch>,
    said_ready: AtomicBool,
    /// How many of each kind went and came. Kinds only: to find what keeps a quiet line awake.
    counts: Mutex<std::collections::BTreeMap<Kind, (u64, u64)>>,
}

impl Talk {
    /// Begin. A paired device is greeted at once; a stranger is told nothing.
    pub fn new(link: Arc<dyn Link>, door: Arc<Mutex<Door>>, card: Card) -> Talk {
        Talk::speaking(link, door, card, None)
    }

    /// For tests: a conversation of an older minor version.
    #[doc(hidden)]
    pub fn speaking(link: Arc<dyn Link>, door: Arc<Mutex<Door>>, card: Card, minor: Option<u16>) -> Talk {
        let mut conn = Conn::new(link.peer());
        if let Some(minor) = minor {
            conn.speak_as(minor);
        }
        let conn = Mutex::new(conn);
        let talk = Talk {
            link,
            door,
            card,
            minor,
            conn,
            watch: Mutex::default(),
            said_ready: AtomicBool::new(false),
            counts: Mutex::default(),
        };
        talk.greet();
        talk
    }

    /// How many messages of each kind went and came on this conversation.
    pub fn counts(&self) -> Vec<(Kind, u64, u64)> {
        lock(&self.counts).iter().map(|(k, (went, came))| (*k, *went, *came)).collect()
    }

    fn greet(&self) {
        let mut hello = Conn::hello(self.card.device, self.card.name.clone());
        hello.minor = self.minor.unwrap_or(hello.minor);
        // To a stranger the door refuses this, which is right.
        let _ = self.send(&hello.into());
    }

    /// Given up by one side: nothing new belongs here while another connection stands.
    pub fn retiring(&self) -> bool {
        self.link.retiring()
    }

    /// The other device.
    pub fn peer(&self) -> DeviceId {
        self.link.peer()
    }

    /// The link below.
    pub fn link(&self) -> &Arc<dyn Link> {
        &self.link
    }

    /// What they last said over this connection that we may do there; see [`may_there`].
    pub fn may(&self) -> Option<Rights> {
        lock(&self.watch).may
    }

    /// Whether ordinary messages may be sent.
    pub fn is_ready(&self) -> bool {
        lock(&self.conn).is_ready()
    }

    /// Whether we hold something there over this connection, or our pointer or pen is there.
    pub fn holds_there(&self) -> bool {
        lock(&self.conn).visits_them() || lock(&self.watch).ours.is_used()
    }

    /// Say that this device rests, or no longer does. Nothing happens with a device too old to know of it.
    pub fn rest(&self, on: bool) {
        if self.send(&Rest { on }.into()).is_ok() {
            let mut w = lock(&self.watch);
            w.rose |= w.i_rest && !on;
            w.i_rest = on;
        }
    }

    /// Whether nothing is owed on the clock: one of the two rests and nothing is held. Then neither pings, silence ends
    /// nothing, and `listen` may wait as long as it likes.
    pub fn is_quiet(&self) -> bool {
        let w = lock(&self.watch);
        (w.i_rest || w.they_rest) && w.ours.is_empty() && w.theirs.is_empty()
    }

    /// Whether a key, button or pen is held over this connection, either way, or a pointer is visiting.
    pub fn in_use(&self) -> bool {
        self.holds_there() || lock(&self.conn).visits_us() || lock(&self.watch).theirs.is_used()
    }

    /// Whether the desk here would still hear this device. Its question may be on its way over any connection, so one
    /// that carries no pairing yet may be about to.
    fn may_pair(&self) -> bool {
        lock(&self.door).desk.hears(&self.peer())
    }

    /// Whether this message must go over this connection and no other.
    fn carries(&self, m: &Message) -> bool {
        let conn = lock(&self.conn);
        if m.kind().class() == Class::Pairing {
            return conn.carries_pairing(&lock(&self.door), m.kind());
        }
        conn.carries(m)
    }

    /// Straight or through a relay, now.
    pub fn link_route(&self) -> Route {
        self.link.route()
    }

    /// Whether movement can go to them as datagrams.
    pub fn tracks(&self) -> bool {
        self.link.loose() && self.knows(Kind::PointerTrack)
    }

    /// Whether the version both speak has this kind.
    pub fn knows(&self, kind: Kind) -> bool {
        lock(&self.conn).version().is_some_and(|v| v.minor >= kind.since())
    }

    /// A page that works that device is in front, or no longer is.
    pub fn using(&self, on: bool) {
        lock(&self.watch).using = on;
    }

    /// How long that device has owed an answer, when that is long enough to say so. Only while it is in use.
    pub fn silent_ms(&self, now_ms: u64) -> Option<u64> {
        let w = lock(&self.watch);
        Some(w.overdue(now_ms)).filter(|late| *late >= w.too_long())
    }

    /// Send as a datagram; it may be lost, and nothing says so.
    pub fn send_loose(&self, message: &Message) {
        let frame = lock(&self.conn).loose(&lock(&self.door), message);
        if let Ok(frame) = frame {
            self.link.send_loose(&frame);
        }
    }

    /// Send one message. Never waits: when a lane is full it says so and nothing was sent.
    pub fn send(&self, message: &Message) -> Result<(), SendError> {
        let mut conn = lock(&self.conn);
        let kind = message.kind();
        // Something a person does there: a movement, a press, text. Releases are never held back.
        let act = match message {
            Message::PointerMove(_) | Message::PointerTo(_) | Message::Scroll(_) | Message::Type(_)
            | Message::Media(_) | Message::Volume(_) => true,
            Message::Key(k) => k.down,
            Message::PointerButton(b) => b.down,
            // The mask goes with a release.
            Message::Bar(b) => b.act != BarAct::Mask,
            _ => false,
        };
        {
            let mut w = lock(&self.watch);
            let now = w.looked_ms.unwrap_or(0);
            if act || matches!(message, Message::Pen(_) | Message::PictureGot(_) | Message::WatchAsk(_)) {
                // The first question goes a moment later, not on the heels of the first press.
                if now >= w.used_until {
                    w.asked_ms = now;
                }
                w.used_until = now + IN_USE_MS;
            }
            // No answer for a while: what is new is dropped, not queued to arrive in a burst.
            if act && w.overdue(now) >= w.hold_back() {
                return Ok(());
            }
        }
        if self.link.room(kind.lane()) < HEAD + kind.max_body().min(BODY_MAX) {
            return Err(SendError::Link(LinkError::Full));
        }
        let (lane, bytes) = conn
            .send(&lock(&self.door), message)
            .map_err(SendError::Refused)?;
        self.link.send(lane, &bytes).map_err(SendError::Link)?;
        lock(&self.counts).entry(kind).or_default().0 += 1;
        let mut watch = lock(&self.watch);
        watch.said = true;
        watch.ours.note(message);
        Ok(())
    }

    /// Send what a pairing step asks for, and give back what the owner should see. What must go over another connection
    /// is given back too.
    pub fn pairing(&self, steps: Vec<Step>) -> Vec<Heard> {
        let mut out = Vec::new();
        for s in steps {
            match s {
                Step::Send(to, m)
                    if to == self.peer() && (m.kind() == Kind::PairAsk || self.carries(&m)) =>
                {
                    let _ = self.send(&m);
                }
                Step::Paired(id) => {
                    out.push(Heard::Pairing(Step::Paired(id)));
                    // When two devices that know each other pair again, they may have greeted before.
                    if !self.is_ready() {
                        self.greet();
                    }
                }
                s => out.push(Heard::Pairing(s)),
            }
        }
        out
    }

    /// Wait for the next bytes and say what they mean. Greets back, answers pings, runs pairing, reports refusals, lets
    /// go of what a silent device holds, and keeps the connection alive. Call it again and again, at least once every
    /// second (`wait` included). `now_ms` is any clock that only goes forward.
    pub fn listen(&self, wait: Duration, now_ms: u64) -> Vec<Heard> {
        let came = self.link.recv(wait);
        let mut out = self.tick(now_ms);
        if matches!(out.last(), Some(Heard::Closed(_))) {
            return out;
        }
        while let Some(bytes) = self.link.take_loose() {
            let event = lock(&self.conn).came_loose(&lock(&self.door), &bytes);
            if let Some(Event::Do(ok)) = event {
                lock(&self.watch).heard_ms = now_ms;
                if self.take(ok, now_ms, &mut out) {
                    self.over(None, &mut out);
                    return out;
                }
            }
        }
        match came {
            Ok(Some((lane, bytes))) => {
                lock(&self.watch).heard_ms = now_ms;
                self.read(lane, &bytes, now_ms, &mut out);
            }
            // Only now, with nothing left to read, is silence really silence.
            Ok(None) | Err(LinkError::Full) => self.silence(now_ms, &mut out),
            Err(_) => self.over(None, &mut out),
        }
        out
    }

    /// Look at the clock and at the door: pairing time, rights that changed, a device that was removed, and whether it is
    /// time to say something. Never waits. Call it right after [`Door::allow`] and [`Door::remove`]; `listen` does it too.
    /// After a `Closed`, drop this conversation.
    pub fn tick(&self, now_ms: u64) -> Vec<Heard> {
        let mut out = Vec::new();
        // Whoever looks first ends a pairing that is late, also one with a device that is not connected.
        let steps = lock(&self.door).desk.tick(now_ms);
        out.extend(self.pairing(steps));

        let now = lock(&self.door).peer(&self.peer()).map(|p| p.rights);
        let (removed, lost, let_go) = {
            let mut w = lock(&self.watch);
            if w.looked_ms.is_none() || std::mem::take(&mut w.rose) {
                (w.heard_ms, w.said_ms) = (now_ms, now_ms);
            }
            let removed = w.rights.is_some() && now.is_none();
            let lost = w.rights.unwrap_or_default();
            let lost = lost.without(now.unwrap_or_default());
            if w.rights.is_some() {
                w.rights = now;
            }
            // All they may not hold, not only what they lost just now: a press may have slipped in between.
            let may_not = Rights::MINE.without(now.unwrap_or_default());
            let mut let_go = w.theirs.without(may_not);
            if let_go.pen.is_some() {
                // `HaveLetGo` will tell them that the stream ended, and it always means everything.
                let pen = (let_go.pen, let_go.touching);
                let rest = std::mem::take(&mut w.theirs);
                let_go.keys.extend(rest.keys);
                let_go.buttons.extend(rest.buttons);
                (let_go.pen, let_go.touching) = pen;
                w.track.end();
            }
            (removed, lost, let_go)
        };
        if removed {
            self.last_word(now_ms);
            if let_go.is_used() {
                out.push(Heard::LetGo(let_go));
            }
            self.over(None, &mut out);
            return out;
        }
        if let_go.pen.is_some() {
            self.have_let_go(let_go.pen);
        }
        if let_go.is_used() {
            out.push(Heard::LetGo(let_go));
        }
        if lost != Rights::NONE {
            out.push(Heard::Lost(lost));
        }
        let ended = lock(&self.conn).no_longer_allowed(&lock(&self.door));
        for req in ended {
            let why = Fail::NotAllowed;
            let _ = self.send(&Failed { req, why }.into());
        }
        self.keep_alive(now, now_ms);
        out
    }

    /// Tell them of changed rights, and say something before they think we are gone.
    fn keep_alive(&self, now: Option<Rights>, now_ms: u64) {
        let told = lock(&self.watch).told;
        if let (Some(told), Some(rights)) = (told, now)
            && told != rights
            && self.send(&YouMay { rights }.into()).is_ok()
        {
            lock(&self.watch).told = now;
        }
        self.ask_if_in_use(now_ms);
        let quiet = {
            let mut w = lock(&self.watch);
            // It was sent some time after the last look; counting from there is on the safe side.
            if std::mem::take(&mut w.said) {
                w.said_ms = w.looked_ms.unwrap_or(now_ms);
            }
            w.looked_ms = Some(now_ms);
            let often = if w.ours.is_empty() {
                PING_MS
            } else {
                PING_HOLDING_MS
            };
            now_ms.saturating_sub(w.said_ms) >= often
        };
        if quiet && !self.is_quiet() && self.is_ready() && self.send(&Ping { token: now_ms }.into()).is_ok() {
            let mut w = lock(&self.watch);
            (w.said, w.said_ms) = (false, now_ms);
        }
    }

    /// While the device is in use, a question it has to answer goes every [`ASK_MS`]. Nothing when it rests.
    fn ask_if_in_use(&self, now_ms: u64) {
        let ask = {
            let mut w = lock(&self.watch);
            // We did not look for a while (we slept, or were held up): what seemed missing may not be.
            if w.looked_ms.is_some_and(|at| now_ms.saturating_sub(at) > 1_000) {
                w.waiting = None;
            }
            w.looked_ms = Some(now_ms);
            let in_use = w.using || now_ms < w.used_until || !w.ours.is_empty() || w.waiting.is_some();
            if !in_use || (w.they_rest && w.ours.is_empty()) {
                w.waiting = None;
                false
            } else {
                now_ms.saturating_sub(w.asked_ms) >= ASK_MS
            }
        };
        if ask && self.is_ready() && self.send(&Ping { token: now_ms }.into()).is_ok() {
            let mut w = lock(&self.watch);
            w.asked_ms = now_ms;
            w.waiting.get_or_insert(now_ms);
        }
    }

    /// Nothing came. How long is that now?
    fn silence(&self, now_ms: u64, out: &mut Vec<Heard>) {
        let silent = now_ms.saturating_sub(lock(&self.watch).heard_ms);
        // Two people comparing numbers take their time. The desk has its own clock for that.
        let pairing = lock(&self.door).desk.with() == Some(self.peer());
        if self.is_quiet() && !pairing {
            return;
        }
        if silent >= SILENT_MS && !pairing {
            return self.over(None, out);
        }
        if silent < HOLD_MS {
            return;
        }
        if !lock(&self.watch).theirs.is_empty() {
            self.let_go(None, out);
        }
    }

    /// Let go of everything they hold over this connection, end their pen stream, and tell them.
    fn let_go(&self, broken: Option<u32>, out: &mut Vec<Heard>) {
        let mut grip = {
            let mut w = lock(&self.watch);
            w.track.end();
            std::mem::take(&mut w.theirs)
        };
        grip.pen = broken.or(grip.pen);
        self.have_let_go(grip.pen);
        out.push(Heard::LetGo(grip));
    }

    fn have_let_go(&self, stream: Option<u32>) {
        // When it cannot be sent, the next point of that stream makes us try again.
        if self.send(&HaveLetGo { stream }.into()).is_ok() && stream.is_some() {
            lock(&self.watch).ended = stream;
        }
    }

    fn last_word(&self, now_ms: u64) {
        let word = lock(&self.conn).last_word(&mut lock(&self.door), now_ms);
        if let Some((lane, bytes)) = word {
            let _ = self.link.send(lane, &bytes);
        }
    }

    fn over(&self, why: Option<Refusal>, out: &mut Vec<Heard>) {
        self.link.close();
        let steps = {
            let conn = lock(&self.conn);
            let mut door = lock(&self.door);
            if conn.runs_pairing(&door) {
                door.desk.lost(&self.peer())
            } else {
                Vec::new()
            }
        };
        out.extend(self.pairing(steps));
        let (theirs, ours) = {
            let mut w = lock(&self.watch);
            (std::mem::take(&mut w.theirs), std::mem::take(&mut w.ours))
        };
        if theirs.is_used() {
            out.push(Heard::LetGo(theirs));
        }
        if ours.is_used() {
            out.push(Heard::LetGoThere(ours));
        }
        out.push(Heard::Closed(why));
    }

    fn read(&self, lane: Lane, bytes: &[u8], now_ms: u64, out: &mut Vec<Heard>) {
        let mut left = bytes;
        loop {
            // One at a time, and the door is asked afresh each time: a pairing or removal counts from the next message.
            let e = {
                let mut conn = lock(&self.conn);
                let door = lock(&self.door);
                conn.next(&door, lane, &mut left)
            };
            let Some(e) = e else { break };
            match e {
                Event::Do(ok) => {
                    lock(&self.counts).entry(ok.message().kind()).or_default().1 += 1;
                    if self.take(ok, now_ms, out) {
                        return self.over(None, out);
                    }
                }
                Event::Refused { why, kind, number } => {
                    // Never answer a refusal with a refusal, or two devices could keep each other busy for ever.
                    let quiet = [Kind::Refused as u16, Kind::NotUnderstood as u16];
                    if why.is_told() && !quiet.contains(&kind) {
                        let _ = self.send(&Refused { kind, number, why }.into());
                    }
                    out.push(Heard::Refused(why));
                }
                Event::Unknown { kind, number } => {
                    let _ = self.send(&NotUnderstood { kind, number }.into());
                    out.push(Heard::Unknown(kind));
                }
                Event::Close(why) => {
                    if why == Refusal::NotPaired {
                        self.last_word(now_ms);
                    }
                    return self.over(Some(why), out);
                }
            }
        }
    }

    /// True when the other side has said goodbye.
    fn take(&self, ok: Allowed, now_ms: u64, out: &mut Vec<Heard>) -> bool {
        if ok.message().kind().class() == Class::Pairing {
            let steps = lock(&self.door).pair_step(ok, &self.card, now_ms);
            match steps {
                Ok(steps) => out.extend(self.pairing(steps)),
                Err(why) => out.push(Heard::Refused(why)),
            }
            return false;
        }
        let (mut goodbye, mut broken) = (false, None);
        match ok.message() {
            Message::HelloBack(h) => lock(&self.watch).may = Some(h.you_may),
            Message::YouMay(y) => lock(&self.watch).may = Some(y.rights),
            _ => {}
        }
        match ok.message() {
            Message::Hello(_) => self.greet_back(&ok),
            Message::Ping(p) => {
                let _ = self.send(&Pong { token: p.token }.into());
            }
            Message::Going(_) | Message::NotPaired(_) => goodbye = true,
            Message::Refused(Refused { kind, .. })
            | Message::NotUnderstood(NotUnderstood { kind, .. }) => {
                // They did not take part of a transfer. It has ended here, so let it end there too.
                if let Some(req) = ok.about().filter(|_| *kind != Kind::FileOffer as u16)
                    && Kind::from_number(*kind).is_some_and(|k| k.lane() == Lane::Files)
                {
                    let _ = self.send(&Cancel { req }.into());
                }
            }
            // Before the owner of this conversation hears of it, so before anything is pressed again.
            Message::HaveLetGo(h) => {
                let back = lock(&self.watch).they_let_go(h);
                if !back.iter().all(|m| self.send(m).is_ok()) {
                    // It cannot be said, so a key could stay down there. The end of the connection lets go of it.
                    self.link.close();
                }
            }
            Message::Pong(p) => lock(&self.watch).answered(p.token),
            // We may no longer work it: nothing there is in use.
            Message::YouMay(y) if !y.rights.has(Right::Control) => {
                let mut w = lock(&self.watch);
                w.used_until = 0;
                broken = w.hear(ok.message());
            }
            m => broken = lock(&self.watch).hear(m),
        }
        out.push(Heard::Do(ok));
        if broken.is_some() {
            self.let_go(broken, out);
        }
        if self.is_ready() && !self.said_ready.swap(true, Ordering::Relaxed) {
            out.push(Heard::Ready);
        }
        goodbye
    }

    fn greet_back(&self, hello: &Allowed) {
        let version = lock(&self.conn).version();
        let rights = lock(&self.door).peer(&hello.from()).map(|p| p.rights);
        let (Some(v), Some(you_may)) = (version, rights) else {
            return;
        };
        let back = HelloBack {
            major: v.major,
            minor: v.minor,
            you_may,
        };
        if self.send(&back.into()).is_ok() {
            let mut w = lock(&self.watch);
            (w.rights, w.told) = (rights, rights);
        }
    }
}
