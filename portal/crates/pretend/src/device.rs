//! A well-behaved pretend device. It does everything Part 1 names, on pretend keys, a pretend screen and a pretend
//! disk, so any piece can be tried against it without a second computer.

use crate::memory::{Air, Node};
use joyportal_contract::door::{Peer, Refusal, Right, Rights};
use joyportal_contract::messages::*;
use joyportal_contract::names::{Name, RelPath};
use joyportal_contract::pairing::{Card, Step, Word};
use joyportal_contract::pen::{Point, Source, Take, Track};
use joyportal_contract::wire::{Bytes, Id, Line, List};
use joyportal_contract::{Allowed, DeviceId, Door, Kind, Message, digest};
use joyportal_link::{Heard, Link, LinkError, Network, SendError, Talk, lock, pick, spares};
use std::collections::{BTreeMap, BTreeSet, VecDeque};
use std::sync::{Arc, Mutex};
use std::time::Duration;

/// Something held down for a remote device.
#[derive(Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Debug)]
pub enum Held {
    /// A key.
    Key(u16),
    /// A pointer button.
    Button(Button),
    /// The pen on the glass.
    Pen,
}

/// A device, and the connection that something came over.
#[derive(Clone, Copy)]
struct Via {
    peer: DeviceId,
    over: u64,
}

/// What came over one connection and ends with it.
#[derive(Default)]
struct Hands {
    held: BTreeSet<Held>,
    track: Track,
    visit: Option<Id>,
    queue: VecDeque<Message>,
}

/// How many forgotten clips are remembered. Far fewer than the mistakes a connection survives.
pub const FORGOTTEN_MAX: usize = 128;

fn remember(list: &mut VecDeque<Id>, clip: Id) {
    list.retain(|c| *c != clip);
    list.push_back(clip);
    if list.len() > FORGOTTEN_MAX {
        list.pop_front();
    }
}

/// A file on its way in. It outlives the connection: that is what makes a transfer carry on.
struct Incoming {
    /// The connection it was offered on last. Bytes that still come over an earlier one do not count.
    over: u64,
    name: Name,
    items: u32,
    kept: BTreeSet<u32>,
    /// Started and not kept yet, at most [`AHEAD`].
    now: Vec<(FileStart, Vec<u8>)>,
    /// How often an item was asked for again.
    again: BTreeMap<u32, u8>,
}

/// How many items a sender may have started that are not kept yet.
pub const AHEAD: usize = 16;
/// How often an item is asked for again before the transfer fails.
pub const AGAIN_MAX: u8 = 3;

/// A file on its way out. It waits here while the other device sleeps.
struct Outgoing {
    to: DeviceId,
    /// The connection it runs over.
    over: Option<u64>,
    name: Name,
    bytes: Vec<u8>,
    changed_ms: u64,
    /// Where to go on, once the receiver has said so.
    at: Option<usize>,
    ended: bool,
}

/// Files on the pretend disk. It has no clock: the time of a file's last change is made from what is in it.
pub type Files = BTreeMap<RelPath, Vec<u8>>;

fn changed(bytes: &[u8]) -> u64 {
    let h = digest(&[bytes]);
    h[..5].iter().fold(0, |n, b| n << 8 | u64::from(*b))
}

/// The pretend device.
pub struct Pretend {
    /// Its place on the pretend network.
    pub node: Node,
    /// Its door.
    pub door: Arc<Mutex<Door>>,
    /// How it introduces itself.
    pub card: Card,
    /// Its connections, oldest first, each with its number.
    talks: Vec<(u64, Arc<Talk>)>,
    made: u64,
    hands: BTreeMap<u64, Hands>,
    incoming: BTreeMap<(DeviceId, Id), Incoming>,
    finished: BTreeSet<(DeviceId, Id)>,
    outgoing: BTreeMap<Id, Outgoing>,
    /// What the others let us do.
    we_may: BTreeMap<DeviceId, Rights>,
    /// Clips forgotten here, to be said again to whoever comes back.
    forgot: VecDeque<Id>,
    /// Clips that others told us to forget.
    told_to_forget: VecDeque<Id>,
    next_id: u8,
    /// Transfers we stopped while the other device was away.
    stopped: Vec<(DeviceId, Id)>,
    /// The pretend clock.
    pub now_ms: u64,
    /// The kinds it acted on, in order.
    pub did: Vec<Kind>,
    /// What it refused.
    pub refused: Vec<Refusal>,
    /// Kinds it did not know.
    pub unknown: Vec<u16>,
    /// Connections that ended, and why if it ended them.
    pub ended: Vec<(DeviceId, Option<Refusal>)>,
    /// What is held down, and for whom.
    pub held: BTreeSet<(DeviceId, Held)>,
    /// Pen points drawn, in order.
    pub drawn: Vec<Point>,
    /// The omniclip as it stands here.
    pub clips: BTreeMap<Id, ClipOffer>,
    /// The clips of this device, as each other one has been told of them.
    offered: Mutex<BTreeMap<(DeviceId, Id), ClipOffer>>,
    /// The receive folder. A real one must also be safe against links on the disk.
    pub received: BTreeMap<RelPath, Vec<u8>>,
    /// The folders the owner allowed for browsing.
    pub shared: BTreeMap<u32, Files>,
    /// The files and folders copied here last, by the id of their clip. Copying something else replaces them.
    pub copied: Option<(Id, Files)>,
    /// Folders received.
    pub folders: BTreeSet<RelPath>,
    /// Its own pen.
    pub pen: Source,
    /// Requests and transfers of ours that ended without a result.
    pub failed: Vec<Id>,
    /// Rights taken away from others, as it was told to act on them.
    pub lost: Vec<(DeviceId, Rights)>,
    /// Answers and news that came for it.
    pub heard: Vec<Allowed>,
    /// Pairing steps for the owner to see.
    pub pairing: Vec<Step>,
    /// Bytes of files it has sent, to see that a cut transfer does not start over.
    pub file_bytes_sent: usize,
}

impl Pretend {
    /// A device with nobody paired.
    pub fn new(air: &Arc<Air>, name: &str) -> Pretend {
        let node = air.join(name);
        Pretend {
            door: Arc::new(Mutex::new(Door::new(node.me()))),
            node,
            card: Card {
                device: DeviceKind::Other,
                name: Line::tidy(name),
            },
            talks: Vec::new(),
            made: 0,
            hands: BTreeMap::new(),
            incoming: BTreeMap::new(),
            finished: BTreeSet::new(),
            outgoing: BTreeMap::new(),
            we_may: BTreeMap::new(),
            forgot: VecDeque::new(),
            told_to_forget: VecDeque::new(),
            next_id: 0,
            stopped: Vec::new(),
            now_ms: 1_000,
            did: Vec::new(),
            refused: Vec::new(),
            unknown: Vec::new(),
            ended: Vec::new(),
            held: BTreeSet::new(),
            drawn: Vec::new(),
            clips: BTreeMap::new(),
            offered: Mutex::default(),
            received: BTreeMap::new(),
            shared: BTreeMap::new(),
            copied: None,
            folders: BTreeSet::new(),
            pen: Source::default(),
            failed: Vec::new(),
            lost: Vec::new(),
            heard: Vec::new(),
            pairing: Vec::new(),
            file_bytes_sent: 0,
        }
    }

    /// Its key.
    pub fn id(&self) -> DeviceId {
        self.node.me()
    }

    /// Pretend both owners said yes long ago. `rights` is what `other` may do here.
    pub fn trust(&mut self, other: &DeviceId, rights: Rights) {
        let peer = Peer {
            name: Line::tidy("friend"),
            device: DeviceKind::Other,
            rights,
        };
        lock(&self.door).restore(*other, peer);
    }

    /// A name for a request. Real devices use random bytes.
    pub fn fresh_id(&mut self) -> Id {
        self.next_id += 1;
        let h = digest(&[&self.id().0, &[self.next_id]]);
        let mut id = [0; 16];
        id.copy_from_slice(&h[..16]);
        Id(id)
    }

    /// Connect.
    pub fn connect(&mut self, to: &DeviceId) -> Result<(), LinkError> {
        let link = self.node.connect(to)?;
        self.add(link);
        Ok(())
    }

    fn add(&mut self, link: Arc<dyn Link>) {
        let talk = Talk::new(link, self.door.clone(), self.card.clone());
        self.made += 1;
        self.talks.push((self.made, Arc::new(talk)));
    }

    /// The owner opens pairing.
    pub fn open_pairing(&mut self, word: u8) {
        let steps = lock(&self.door).desk.open(Word([word; 32]), self.now_ms);
        self.steps(steps);
    }

    /// The owner picks a device to pair with. It must be connected.
    pub fn ask_to_pair(&mut self, to: &DeviceId, word: u8) {
        let steps = lock(&self.door)
            .desk
            .ask(*to, &self.card, Word([word; 32]), self.now_ms);
        self.steps(steps);
    }

    /// Steps of the desk that belong to no conversation.
    fn steps(&mut self, steps: Vec<Step>) {
        for s in steps {
            match s {
                Step::Send(to, m) => {
                    let _ = self.tell(&to, &m);
                }
                s => self.pairing.push(s),
            }
        }
    }

    /// All connections with one device, oldest first.
    fn with(
        &self,
        peer: DeviceId,
    ) -> impl DoubleEndedIterator<Item = &Arc<Talk>> + Clone + use<'_> {
        let mine = move |(_, t): &&(u64, Arc<Talk>)| t.peer() == peer;
        self.talks.iter().filter(mine).map(|(_, t)| t)
    }

    /// The number of the newest connection with a device that is greeted.
    fn newest(&self, peer: &DeviceId) -> Option<u64> {
        let ready = |(_, t): &&(u64, Arc<Talk>)| t.peer() == *peer && t.is_ready();
        self.talks.iter().rev().find(ready).map(|(n, _)| *n)
    }

    /// The number on this device's screen.
    pub fn number(&self) -> Option<&str> {
        self.pairing.iter().rev().find_map(|s| match s {
            Step::Show { number, .. } => Some(number.as_str()),
            _ => None,
        })
    }

    /// The owner answers on this device, about the last number it showed for that one.
    pub fn answer_pairing(&mut self, about: &DeviceId, yes: Option<Rights>) {
        let shown = self.pairing.iter().rev().find_map(|s| match s {
            Step::Show { peer, attempt, .. } if peer == about => Some(*attempt),
            _ => None,
        });
        let Some(shown) = shown else { return };
        let steps = lock(&self.door).pair_answer(shown, yes, self.now_ms);
        let yes = PairYes { attempt: shown };
        let Some(t) = pick(self.with(*about), &yes.into()).cloned() else {
            return self.steps(steps);
        };
        let over = self.talks.iter().find(|(_, o)| Arc::ptr_eq(o, &t));
        let over = over.map_or(0, |(n, _)| *n);
        for h in t.pairing(steps) {
            self.hear(Via { peer: *about, over }, h);
        }
    }

    /// The owner takes a copied thing back, everywhere.
    pub fn forget_clip(&mut self, clip: Id) {
        self.clips.remove(&clip);
        self.no_offer(clip);
        self.copied.take_if(|(c, _)| *c == clip);
        remember(&mut self.forgot, clip);
        let all: BTreeSet<DeviceId> = self.talks.iter().map(|(_, t)| t.peer()).collect();
        for peer in all {
            let _ = self.tell(&peer, &ClipForget { clip }.into());
        }
    }

    /// The owner leaves the pairing screen.
    pub fn leave_pairing(&mut self) {
        let steps = lock(&self.door).desk.shut();
        self.steps(steps);
    }

    /// How many connections it has with a device.
    pub fn connections(&self, to: &DeviceId) -> usize {
        self.with(*to).count()
    }

    /// Draw on another device with this one's pen.
    pub fn draw(&mut self, to: &DeviceId, points: Vec<Point>) -> Result<(), SendError> {
        let Ok(points) = List::new(points) else {
            return Err(SendError::Refused(Refusal::Malformed));
        };
        let m = self.pen.points(0, points);
        self.tell(to, &m.into())
    }

    /// Stop sending a file. If the other device is away it is told when it is back.
    pub fn stop_file(&mut self, req: Id) {
        if let Some(o) = self.outgoing.remove(&req)
            && self.tell(&o.to, &Cancel { req }.into()).is_err()
        {
            self.stopped.push((o.to, req));
        }
    }

    /// Whether messages can flow.
    pub fn is_ready(&self, to: &DeviceId) -> bool {
        self.newest(to).is_some()
    }

    /// Send one message, over the connection it belongs to.
    pub fn tell(&self, to: &DeviceId, m: &Message) -> Result<(), SendError> {
        let t = pick(self.with(*to), m);
        t.ok_or(SendError::Link(LinkError::Closed))?.send(m)?;
        let mut offered = lock(&self.offered);
        match m {
            Message::ClipOffer(o) => {
                offered.insert((*to, o.clip), o.clone());
            }
            Message::ClipHeld(h) => {
                if let Some(o) = offered.get_mut(&(*to, h.clip)) {
                    o.held_by = h.held_by.clone();
                }
            }
            _ => {}
        }
        Ok(())
    }

    /// The clip is offered to nobody any more.
    fn no_offer(&mut self, clip: Id) {
        lock(&self.offered).retain(|(_, c), _| *c != clip);
    }

    /// Send a file; it waits when the other device is asleep.
    pub fn send_file(&mut self, to: &DeviceId, name: Name, bytes: Vec<u8>) -> Id {
        let id = self.fresh_id();
        self.outgoing.insert(
            id,
            Outgoing {
                to: *to,
                over: None,
                name,
                bytes,
                changed_ms: 5,
                at: None,
                ended: false,
            },
        );
        self.offer_all(*to);
        id
    }

    /// Files not yet safely over there.
    pub fn waiting(&self) -> usize {
        self.outgoing.len()
    }

    /// Change a file while it is waiting.
    pub fn change_file(&mut self, id: &Id, bytes: Vec<u8>) {
        if let Some(o) = self.outgoing.get_mut(id) {
            o.bytes = bytes;
            o.changed_ms += 1;
        }
    }

    /// The visiting pointer reached an edge here.
    pub fn pointer_leaves(&mut self, visitor: &DeviceId, edge: Edge) {
        let theirs: Vec<u64> = (self.talks.iter())
            .filter(|(_, t)| t.peer() == *visitor)
            .map(|(n, _)| *n)
            .collect();
        let visit = |n| self.hands.get_mut(n).and_then(|h| h.visit.take());
        if let Some(req) = theirs.iter().find_map(visit) {
            let _ = self.tell(
                visitor,
                &HopOut {
                    req,
                    edge,
                    along: 0,
                }
                .into(),
            );
        }
    }

    /// One round: take new connections, listen to all, send what waits. True when anything happened.
    pub fn step(&mut self) -> bool {
        let mut busy = false;
        while let Ok(Some(link)) = self.node.accept(Duration::ZERO) {
            self.add(link);
            busy = true;
        }
        for (over, t) in self.talks.clone() {
            let heard = t.listen(Duration::ZERO, self.now_ms);
            busy |= !heard.is_empty();
            let peer = t.peer();
            if heard.iter().any(|h| matches!(h, Heard::Closed(_))) {
                self.talks.retain(|(n, _)| *n != over);
            }
            for h in heard {
                self.hear(Via { peer, over }, h);
            }
        }
        // Nobody is connected who could look at the desk's clock.
        if self.talks.is_empty() {
            let steps = lock(&self.door).desk.tick(self.now_ms);
            self.steps(steps);
        }
        let peers: BTreeSet<DeviceId> = self.talks.iter().map(|(_, t)| t.peer()).collect();
        for peer in peers {
            for t in spares(&self.id(), self.with(peer)) {
                t.link().close();
                busy = true;
            }
        }
        busy | self.pump()
    }

    fn hear(&mut self, via: Via, h: Heard) {
        let Via { peer, over } = via;
        match h {
            Heard::Do(ok) => self.act(via, ok),
            Heard::Refused(why) => self.refused.push(why),
            Heard::Unknown(kind) => self.unknown.push(kind),
            Heard::Pairing(step) => self.steps(vec![step]),
            Heard::Ready => {
                let (now, later) = std::mem::take(&mut self.stopped)
                    .into_iter()
                    .partition(|(p, _)| *p == peer);
                self.stopped = later;
                for (_, req) in now {
                    self.reply(via, Cancel { req });
                }
                let may = self.we_may.get(&peer).copied().unwrap_or_default();
                if may.has(Right::ClipGive) {
                    for clip in self.forgot.clone() {
                        self.reply(via, ClipForget { clip });
                    }
                }
                // A new connection knows nothing of what was offered over another.
                let mine = lock(&self.offered).clone();
                for (_, offer) in mine.into_iter().filter(|((to, _), _)| *to == peer) {
                    self.reply(via, offer);
                }
                self.offer_all(peer);
            }
            Heard::LetGo(grip) => {
                for k in grip.keys {
                    self.hold(via, Held::Key(k), false);
                }
                for b in grip.buttons {
                    self.hold(via, Held::Button(b), false);
                }
                if grip.pen.is_some() {
                    self.hold(via, Held::Pen, false);
                    self.hands(via).track.end();
                }
            }
            Heard::LetGoThere(grip) => {
                self.pen.let_go(&HaveLetGo { stream: grip.pen });
            }
            Heard::Lost(rights) => {
                self.lost.push((peer, rights));
                if rights.has(Right::Control) {
                    self.hands(via).visit = None;
                }
            }
            Heard::Closed(why) => {
                self.ended.push((peer, why));
                // What was held, visited or waited to be answered over this connection ends with it, and nothing else.
                self.hands.remove(&over);
                self.show_held();
                for o in self.outgoing.values_mut() {
                    if o.over == Some(over) {
                        (o.over, o.at, o.ended) = (None, None, false);
                    }
                }
                // Another connection may still be there.
                self.offer_all(peer);
            }
        }
    }

    fn hands(&mut self, via: Via) -> &mut Hands {
        self.hands.entry(via.over).or_default()
    }

    /// Offer what waits for this device, unless it runs over some connection already.
    fn offer_all(&mut self, to: DeviceId) {
        let Some(over) = self.newest(&to) else { return };
        let waits = |o: &Outgoing| o.to == to && o.over.is_none();
        let mine = self.outgoing.iter().filter(|(_, o)| waits(o));
        for id in mine.map(|(id, _)| *id).collect::<Vec<_>>() {
            self.offer(id, Via { peer: to, over });
        }
    }

    /// An answer goes over the connection that the question came over.
    fn reply(&mut self, to: Via, m: impl Into<Message>) {
        self.hands(to).queue.push_back(m.into());
    }

    fn fail(&mut self, to: Via, req: Id, why: Fail) {
        self.reply(to, Failed { req, why });
    }

    /// A file, unless it is not the one the asker saw.
    fn file(&mut self, to: Via, req: Id, from: u64, seen: Option<Seen>, bytes: Option<Vec<u8>>) {
        let Some(bytes) = bytes else {
            return self.fail(to, req, Fail::NotFound);
        };
        let (size, changed_ms) = (bytes.len() as u64, changed(&bytes));
        if seen.is_some_and(|s| s != Seen { size, changed_ms }) {
            return self.fail(to, req, Fail::Changed);
        }
        self.pieces(to, req, from, changed_ms, &bytes);
    }

    fn pieces(&mut self, to: Via, req: Id, from: u64, changed_ms: u64, bytes: &[u8]) {
        let (size, mut at) = (bytes.len() as u64, from.min(bytes.len() as u64) as usize);
        loop {
            let end = (at + PIECE_MAX).min(bytes.len());
            let Ok(part) = Bytes::new(&bytes[at..end]) else {
                return;
            };
            let last = end == bytes.len();
            self.reply(
                to,
                Piece {
                    req,
                    size,
                    changed_ms,
                    at: at as u64,
                    bytes: part,
                    last,
                },
            );
            at = end;
            if last {
                return;
            }
        }
    }

    /// Everything here has passed the door: that is what `Allowed` means.
    fn act(&mut self, from: Via, ok: Allowed) {
        let kind = ok.message().kind();
        self.did.push(kind);
        if kind.class() == joyportal_contract::Class::Answer {
            self.heard.push(ok.clone());
        }
        if let Some(req) = ok.about() {
            self.outgoing.remove(&req);
            self.failed.push(req);
        }
        match ok.into_message() {
            Message::HelloBack(m) => {
                self.we_may.insert(from.peer, m.you_may);
            }
            Message::YouMay(m) => {
                self.we_may.insert(from.peer, m.rights);
            }
            Message::HaveLetGo(m) => {
                self.pen.let_go(&m);
            }
            Message::Key(m) => self.hold(from, Held::Key(m.usage), m.down),
            Message::PointerButton(m) => self.hold(from, Held::Button(m.button), m.down),
            Message::LetGo(_) => {
                self.let_go(from);
            }
            Message::Pen(m) => {
                let mut drawn: &[Point] = &[];
                let touching = match self.hands(from).track.take(&m) {
                    Take::Draw(p) => {
                        drawn = p;
                        p.last().map(|p| p.is(joyportal_contract::pen::TOUCHING))
                    }
                    // The pen is lifted by the `LetGo` that `Talk` gives for a hole.
                    Take::Hole => None,
                };
                self.drawn.extend_from_slice(drawn);
                if let Some(down) = touching {
                    self.hold(from, Held::Pen, down);
                }
            }
            Message::PenGone(m) => {
                if self.hands(from).track.gone(&m) {
                    self.hold(from, Held::Pen, false);
                }
            }
            Message::HopIn(m) => {
                self.hands(from).visit = Some(m.req);
            }
            Message::HopEnd(_) => {
                self.hands(from).visit = None;
                self.let_go(from);
            }
            Message::ScreensAsk(m) => {
                let one = ScreenShape {
                    screen: 0,
                    x: 0,
                    y: 0,
                    width: 1920,
                    height: 1080,
                };
                if let Ok(screens) = List::new(vec![one]) {
                    self.reply(
                        from,
                        Screens {
                            req: m.req,
                            screens,
                        },
                    );
                }
            }
            Message::FocusWatch(m) => {
                let (program, title) = (Line::tidy("krita.exe"), Line::tidy("Pretend picture"));
                self.reply(
                    from,
                    FocusNow {
                        req: m.req,
                        program,
                        title,
                        full_screen: false,
                    },
                );
            }
            Message::ClipOffer(m) => {
                // It was forgotten while its owner was away, or the id belongs to a clip of another device.
                let gone = self.forgot.contains(&m.clip) || self.told_to_forget.contains(&m.clip);
                let taken = self
                    .clips
                    .get(&m.clip)
                    .is_some_and(|c| c.origin != m.origin);
                if !gone && !taken {
                    self.clips.insert(m.clip, m);
                }
            }
            Message::ClipHeld(m) => {
                let mine = |c: &&mut ClipOffer| c.origin == from.peer;
                if let Some(c) = self.clips.get_mut(&m.clip).filter(mine) {
                    c.held_by = m.held_by;
                }
            }
            Message::ClipForget(m) => {
                remember(&mut self.told_to_forget, m.clip);
                self.clips.remove(&m.clip);
                self.no_offer(m.clip);
                self.copied.take_if(|(c, _)| *c == m.clip);
            }
            Message::ClipWant(m) if !m.path.names().is_empty() => {
                let bytes = self.copied_now(&m.clip).and_then(|f| f.get(&m.path));
                let bytes = bytes.cloned();
                self.file(from, m.req, m.from, m.seen, bytes);
            }
            Message::ClipWant(m) => match self.clips.get(&m.clip).and_then(|c| c.text.clone()) {
                Some(t) => self.pieces(from, m.req, m.from, 0, t.reveal().as_bytes()),
                None => self.fail(from, m.req, Fail::NotFound),
            },
            Message::ClipFolder(m) => {
                let files = self.copied_now(&m.clip);
                let list = files.and_then(|f| page(f, &m.path, m.skip));
                self.folder(from, m.req, list);
            }
            Message::RootsAsk(m) => {
                let root = |r: &u32| Root {
                    root: *r,
                    name: Line::tidy(&format!("Folder {r}")),
                };
                if let Ok(roots) = List::new(self.shared.keys().map(root).collect()) {
                    self.reply(from, Roots { req: m.req, roots });
                }
            }
            Message::FolderAsk(m) => {
                let files = self.shared.get(&m.root);
                let list = files.and_then(|f| page(f, &m.path, m.skip));
                self.folder(from, m.req, list);
            }
            Message::FreshAsk(m) => {
                if let Ok(items) = List::new(Vec::new()) {
                    self.reply(from, FreshList { req: m.req, items });
                }
            }
            Message::ReadFile(ReadFile {
                req,
                root,
                path,
                from: at,
                seen,
            }) => {
                let bytes = self.shared.get(&root).and_then(|r| r.get(&path)).cloned();
                self.file(from, req, at, seen, bytes);
            }
            Message::SmallPicture(m) => self.fail(from, m.req, Fail::Unable),
            Message::Cancel(m) => {
                self.incoming.remove(&(from.peer, m.req));
                let queue = &mut self.hands(from).queue;
                queue.retain(|a| a.req() != Some(m.req));
            }
            Message::FileOffer(m) => {
                let key = (from.peer, m.req);
                if self.finished.contains(&key) {
                    // Our FileDone was lost in the cut.
                    self.reply(from, FileDone { req: m.req });
                } else {
                    let i = self.incoming.entry(key).or_insert(Incoming {
                        over: from.over,
                        name: m.name,
                        items: m.items,
                        kept: BTreeSet::new(),
                        now: Vec::new(),
                        again: BTreeMap::new(),
                    });
                    i.over = from.over;
                }
            }
            Message::FileStart(m) => self.file_start(from, m),
            Message::FileData(m) if self.moved_on(from, &m.req) => {}
            Message::FileData(m) => {
                let now = self
                    .incoming
                    .get_mut(&(from.peer, m.req))
                    .and_then(|i| i.now.iter_mut().find(|(s, _)| s.item == m.item));
                match now {
                    Some((s, b))
                        if m.at == b.len() as u64
                            && m.at + m.bytes.as_slice().len() as u64 <= s.size =>
                    {
                        b.extend_from_slice(m.bytes.as_slice());
                    }
                    _ => self.fail(from, m.req, Fail::Changed),
                }
            }
            Message::FileEnd(m) => self.file_end(from, &m),
            Message::FileFrom(m) => {
                if let Some(o) = self.outgoing.get_mut(&m.req) {
                    // Never believe that more arrived than there is.
                    o.at = Some((m.have as usize).min(o.bytes.len()));
                    o.ended = false;
                }
            }
            Message::FileKept(m) if !m.ok => {
                if let Some(o) = self.outgoing.get_mut(&m.req) {
                    (o.at, o.ended) = (None, false);
                    if let Some(start) = start_of(m.req, o) {
                        self.reply(from, start);
                    }
                }
            }
            Message::FileDone(m) => {
                self.outgoing.remove(&m.req);
            }
            Message::Failed(m) => {
                self.failed.push(m.req);
                self.outgoing.remove(&m.req);
            }
            _ => {}
        }
    }

    /// Whether this transfer was offered again over a newer connection, so that this one does not count any more.
    fn moved_on(&self, from: Via, req: &Id) -> bool {
        let i = self.incoming.get(&(from.peer, *req));
        i.is_some_and(|i| i.over != from.over)
    }

    fn let_go(&mut self, who: Via) {
        let hands = self.hands(who);
        hands.held.clear();
        hands.track.end();
        self.show_held();
    }

    fn hold(&mut self, who: Via, what: Held, down: bool) {
        let held = &mut self.hands(who).held;
        if down {
            held.insert(what);
        } else {
            held.remove(&what);
        }
        self.show_held();
    }

    /// What is held over two connections is down until both have let go of it.
    fn show_held(&mut self) {
        let mut all = BTreeSet::new();
        for (n, h) in &self.hands {
            if let Some((_, t)) = self.talks.iter().find(|(m, _)| m == n) {
                all.extend(h.held.iter().map(|what| (t.peer(), *what)));
            }
        }
        self.held = all;
    }

    /// What a clip of files holds, as long as it is the one on offer.
    fn copied_now(&self, clip: &Id) -> Option<&Files> {
        let (id, files) = self.copied.as_ref()?;
        (id == clip).then_some(files)
    }

    fn folder(&mut self, to: Via, req: Id, list: Option<Vec<Entry>>) {
        let Some(list) = list else {
            return self.fail(to, req, Fail::NotFound);
        };
        let more = list.len() > 128;
        if let Ok(entries) = List::new(list.into_iter().take(128).collect()) {
            self.reply(
                to,
                Folder {
                    req,
                    entries,
                    more,
                    left_out: 0,
                },
            );
        }
    }
    fn file_start(&mut self, from: Via, m: FileStart) {
        if self.moved_on(from, &m.req) {
            return;
        }
        let (req, item) = (m.req, m.item);
        let Some(i) = self.incoming.get_mut(&(from.peer, req)) else {
            return;
        };
        if item >= i.items || m.path.names().first() != Some(&i.name) {
            self.incoming.remove(&(from.peer, req));
            return self.fail(from, req, Fail::Changed);
        }
        if m.folder {
            i.kept.insert(item);
            self.folders.insert(m.path);
            self.kept(from, req, item, true);
            return self.finish(from, req);
        }
        if i.kept.contains(&item) {
            return self.kept(from, req, item, true);
        }
        let old = i.now.iter().position(|(s, _)| s.item == item);
        let old = old.map(|at| i.now.remove(at));
        if i.now.len() >= AHEAD {
            self.incoming.remove(&(from.peer, req));
            return self.fail(from, req, Fail::Busy);
        }
        // The same file as before the cut goes on; a changed one begins again.
        let same =
            |o: &FileStart| o.path == m.path && o.size == m.size && o.changed_ms == m.changed_ms;
        let bytes = match old {
            Some((old, b)) if same(&old) => b,
            _ => Vec::new(),
        };
        let have = bytes.len() as u64;
        i.now.push((m, bytes));
        self.reply(from, FileFrom { req, item, have });
    }

    fn file_end(&mut self, from: Via, m: &FileEnd) {
        if self.moved_on(from, &m.req) {
            return;
        }
        let Some(i) = self.incoming.get_mut(&(from.peer, m.req)) else {
            return;
        };
        let Some(at) = i.now.iter().position(|(s, _)| s.item == m.item) else {
            return;
        };
        let (s, b) = i.now.remove(at);
        if b.len() as u64 == s.size && digest(&[&b]) == m.hash {
            i.kept.insert(m.item);
            self.received.insert(s.path, b);
            self.kept(from, m.req, m.item, true);
            return self.finish(from, m.req);
        }
        let again = i.again.entry(m.item).or_default();
        *again += 1;
        if *again > AGAIN_MAX {
            self.incoming.remove(&(from.peer, m.req));
            return self.fail(from, m.req, Fail::Changed);
        }
        self.kept(from, m.req, m.item, false);
    }

    fn kept(&mut self, to: Via, req: Id, item: u32, ok: bool) {
        self.reply(to, FileKept { req, item, ok });
    }

    /// Every item is here.
    fn finish(&mut self, from: Via, req: Id) {
        let key = (from.peer, req);
        let all = |i: &Incoming| i.kept.len() == i.items as usize;
        if self.incoming.get(&key).is_some_and(all) {
            self.incoming.remove(&key);
            self.finished.insert(key);
            self.reply(from, FileDone { req });
        }
    }

    fn offer(&mut self, req: Id, to: Via) {
        let Some(o) = self.outgoing.get_mut(&req) else {
            return;
        };
        (o.over, o.at, o.ended) = (Some(to.over), None, false);
        let Some(start) = start_of(req, o) else {
            return;
        };
        let offer = FileOffer {
            req,
            name: o.name.clone(),
            items: 1,
            bytes: start.size,
        };
        self.reply(to, offer);
        self.reply(to, start);
    }
    /// Send what waits, as far as the lanes have room.
    fn pump(&mut self) -> bool {
        let mut busy = false;
        for (over, talk) in &self.talks {
            let Some(hands) = self.hands.get_mut(over) else {
                continue;
            };
            while let Some(m) = hands.queue.front() {
                match talk.send(m) {
                    Err(SendError::Link(_)) => break,
                    _ => busy = true,
                }
                hands.queue.pop_front();
            }
        }
        let mut outgoing = std::mem::take(&mut self.outgoing);
        for (req, o) in &mut outgoing {
            let Some(mut at) = o.at else { continue };
            let req = *req;
            while at < o.bytes.len() {
                let end = (at + PIECE_MAX).min(o.bytes.len());
                let Ok(bytes) = Bytes::new(&o.bytes[at..end]) else {
                    break;
                };
                if self
                    .tell(
                        &o.to,
                        &FileData {
                            req,
                            item: 0,
                            at: at as u64,
                            bytes,
                        }
                        .into(),
                    )
                    .is_err()
                {
                    break;
                }
                self.file_bytes_sent += end - at;
                at = end;
                busy = true;
            }
            o.at = Some(at);
            if at == o.bytes.len() && !o.ended {
                let end = FileEnd {
                    req,
                    item: 0,
                    hash: digest(&[&o.bytes]),
                };
                o.ended = self.tell(&o.to, &end.into()).is_ok();
                busy |= o.ended;
            }
        }
        self.outgoing = outgoing;
        busy
    }
}

fn start_of(req: Id, o: &Outgoing) -> Option<FileStart> {
    Some(FileStart {
        req,
        item: 0,
        path: RelPath::new(vec![o.name.clone()]).ok()?,
        folder: false,
        size: o.bytes.len() as u64,
        changed_ms: o.changed_ms,
    })
}

/// One page of a folder, and one entry more if there is one. Sorted by the bytes of the names. None when there is no
/// such folder.
fn page(files: &Files, path: &RelPath, skip: u32) -> Option<Vec<Entry>> {
    let deep = path.names().len();
    let mut found: BTreeMap<Name, Entry> = BTreeMap::new();
    for (p, b) in files
        .iter()
        .filter(|(p, _)| p.names().len() > deep && p.names().starts_with(path.names()))
    {
        let folder = p.names().len() > deep + 1;
        let name = p.names()[deep].clone();
        let (size, changed_ms) = if folder {
            (0, 0)
        } else {
            (b.len() as u64, changed(b))
        };
        let entry = Entry {
            name: name.clone(),
            folder,
            size,
            changed_ms,
        };
        found.insert(name, entry);
    }
    if found.is_empty() && deep > 0 {
        return None;
    }
    let from = found.into_values().skip(skip as usize);
    Some(from.take(129).collect())
}

/// Let these devices talk until nothing more happens.
pub fn settle(devices: &mut [&mut Pretend]) {
    let mut quiet = 0;
    for _ in 0..10_000 {
        let mut busy = false;
        for d in devices.iter_mut() {
            busy |= d.step();
        }
        // The first part of a big message arrives without anything to show for it yet, so wait a few rounds.
        quiet = if busy { 0 } else { quiet + 1 };
        if quiet > 3 {
            return;
        }
    }
    panic!("the devices never came to rest");
}
