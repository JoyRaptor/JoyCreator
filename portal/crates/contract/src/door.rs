//! The one door. Every message from another device passes [`Door::check`], and only it can make an [`Allowed`].
//! Code that acts takes an `Allowed`, so an action that skipped the door does not compile.

use crate::choice;
use crate::conn::{State, of_a_watch};
use crate::messages::{Class, DeviceKind, Kind, Message};
use crate::pairing::Desk;
use crate::wire::{Bad, DeviceId, Field, Id, Line, Reader};
use std::collections::{BTreeMap, BTreeSet, VecDeque};

choice! {
    /// One kind of thing a paired device may do on this device.
    Right {
        /// Pointer, keys, typing, hopping in.
        Control = 0,
        /// The pen.
        Pen = 1,
        /// Volume and playing.
        Media = 2,
        /// Put files in the receive folder.
        SendFiles = 3,
        /// Add to this device's omniclip.
        ClipGive = 4,
        /// See and fetch this device's clips.
        ClipTake = 5,
        /// See the folders the owner allowed. Read only.
        Browse = 6,
        /// Know which program is in front.
        Focus = 7,
        /// See a screen, live. Since 1.2.
        Screen = 8,
        /// Ask this device's AI through Joybot. Never part of "mine". Since 1.19.
        Think = 9,
    }
}

/// What one paired device may do on this device.
#[derive(Clone, Copy, PartialEq, Eq, Default)]
pub struct Rights(u32);

impl Rights {
    /// Nothing.
    pub const NONE: Rights = Rights(0);
    /// What a newly paired device gets unless the owner says more: it may send files, and nothing else.
    pub const CAREFUL: Rights = Rights(1 << Right::SendFiles as u32);
    /// "This one is mine too": everything. Browsing still sees only folders the owner allowed.
    pub const MINE: Rights = Rights(0x1FF);
    /// Asking the AI. Off for every device until it is turned on by itself.
    pub const THINK: Rights = Rights(1 << Right::Think as u32);
    /// Every right this version knows.
    const KNOWN: u32 = Rights::MINE.0 | Rights::THINK.0;

    /// "This one is mine too", with or without the rights that stand apart from it.
    pub fn is_mine(self) -> bool {
        self.without(Rights::THINK) == Rights::MINE
    }

    /// With this right on or off.
    #[must_use]
    pub fn with(self, r: Right, on: bool) -> Rights {
        let bit = 1 << r as u32;
        Rights(if on { self.0 | bit } else { self.0 & !bit })
    }

    /// These rights, except those.
    #[must_use]
    pub fn without(self, those: Rights) -> Rights {
        Rights(self.0 & !those.0)
    }

    /// Whether it is on.
    pub fn has(self, r: Right) -> bool {
        self.0 & (1 << r as u32) != 0
    }
}

impl std::fmt::Debug for Rights {
    fn fmt(&self, f: &mut std::fmt::Formatter) -> std::fmt::Result {
        f.debug_set()
            .entries(Right::ALL.iter().filter(|r| self.has(**r)))
            .finish()
    }
}

impl Field for Rights {
    const MIN: usize = 4;
    fn put(&self, out: &mut Vec<u8>) {
        self.0.put(out);
    }
    fn take(r: &mut Reader) -> Result<Self, Bad> {
        // A right that a later version added means nothing here.
        Ok(Rights(u32::take(r)? & Rights::KNOWN))
    }
}

choice! {
    /// Why a message was not acted on.
    Refusal {
        /// Not paired, or removed. Told only as `Conn::last_word` says.
        NotPaired = 1,
        /// Pairing is not open here. The other side is not told.
        PairingShut = 2,
        /// Something came before the greeting.
        GreetFirst = 3,
        /// The two versions cannot talk.
        Version = 4,
        /// Larger than its kind may be.
        TooLarge = 5,
        /// On a lane where its kind does not belong.
        WrongLane = 6,
        /// Messages before it are missing.
        Hole = 7,
        /// Far too many refusals.
        TooMany = 8,
        /// The owner has not allowed this device to do that.
        NotAllowed = 9,
        /// An answer nobody asked for.
        NotAsked = 10,
        /// This message was here before.
        Repeated = 11,
        /// The inside of the message breaks the contract.
        Malformed = 12,
        /// Too many requests are open at once.
        Busy = 13,
        /// A request with this id is open already.
        InUse = 14,
        /// The request was cancelled before it arrived.
        Cancelled = 15,
    }
}

impl Refusal {
    /// Whether the connection ends. The rest cost only the one message.
    pub fn ends_connection(self) -> bool {
        self as u8 <= Refusal::TooMany as u8
    }

    /// A stranger is told nothing, not even that it was refused.
    pub fn is_told(self) -> bool {
        !matches!(self, Refusal::NotPaired | Refusal::PairingShut)
    }
}

/// A message that has passed the door. Nothing else can make one.
#[derive(Clone, PartialEq, Eq, Debug)]
pub struct Allowed {
    from: DeviceId,
    message: Message,
    about: Option<Id>,
    late: Option<Box<Late>>,
}

/// What a connection remembers of pairing, to tell which attempt a No on it belongs to: `PairNo` does not say.
#[derive(Clone, Copy, PartialEq, Eq, Debug, Default)]
pub(crate) struct Late {
    /// The run that went on last over it, named by the asker's fingerprint.
    pub(crate) run: Option<[u8; 32]>,
    /// The attempt that the other device said yes to last over it, unless a new one has begun since.
    pub(crate) yes: Option<[u8; 32]>,
}

impl Allowed {
    /// The device it came from, as the encrypted connection proved it.
    pub fn from(&self) -> DeviceId {
        self.from
    }
    /// The message.
    pub fn message(&self) -> &Message {
        &self.message
    }
    /// For `Refused` and `NotUnderstood`: the request of ours that this ended. Tell whoever asked.
    pub fn about(&self) -> Option<Id> {
        self.about
    }
    pub(crate) fn set_about(&mut self, req: Option<Id>) {
        self.about = req;
    }
    /// For `PairNo`: the attempt that this device said yes to last, over this same connection.
    pub(crate) fn their_yes(&self) -> Option<[u8; 32]> {
        self.late.as_ref()?.yes
    }
    /// For `PairNo`: the run that went on last over this same connection.
    pub(crate) fn their_run(&self) -> Option<[u8; 32]> {
        self.late.as_ref()?.run
    }
    pub(crate) fn set_late(&mut self, late: Late) {
        self.late = Some(Box::new(late));
    }
    /// The message, to keep.
    pub fn into_message(self) -> Message {
        self.message
    }
}

/// A paired device.
#[derive(Clone, PartialEq, Eq)]
pub struct Peer {
    /// What it called itself when it paired.
    pub name: Line<64>,
    /// What it is.
    pub device: DeviceKind,
    /// What it may do here.
    pub rights: Rights,
}

/// Who is paired, what each may do, and whether pairing is open.
pub struct Door {
    me: DeviceId,
    peers: BTreeMap<DeviceId, Peer>,
    /// Those of `peers` that no pairing by hand stands behind.
    brought: BTreeSet<DeviceId>,
    /// The place where a new pairing happens.
    pub desk: Desk,
    /// A setting, on at first: whether a device that greets us, but is not in our list, hears `NotPaired`. When it is
    /// off, such a device is closed out without a word.
    pub answer_unknown: bool,
    /// Who heard `NotPaired` in the last minute, when, and whether it was unknown.
    told: Vec<(DeviceId, u64, bool)>,
    removed: VecDeque<DeviceId>,
}

/// How many removed devices are remembered.
pub const REMOVED_MAX: usize = 64;
/// How many devices that we never knew hear `NotPaired` in one minute, all together. The rest are closed out without a
/// word.
pub const UNKNOWN_PER_MINUTE: usize = 10;

impl Door {
    /// A door that lets nobody in.
    pub fn new(me: DeviceId) -> Door {
        Door {
            me,
            peers: BTreeMap::new(),
            brought: BTreeSet::new(),
            desk: Desk::new(me),
            answer_unknown: true,
            told: Vec::new(),
            removed: VecDeque::new(),
        }
    }

    /// This device.
    pub fn me(&self) -> DeviceId {
        self.me
    }

    /// Put back what was saved on this device. Never call this with something another device said.
    pub fn restore(&mut self, id: DeviceId, peer: Peer) {
        if id != self.me {
            self.brought.remove(&id);
            self.peers.insert(id, peer);
        }
    }

    /// Add a device that `from` introduces: only while `from` is an own device here and `id` is not paired, decided
    /// in one step, so that a pairing by hand is never raised or lowered by it.
    pub fn introduce(&mut self, from: &DeviceId, id: DeviceId, peer: Peer) -> bool {
        let own = self.peers.get(from).is_some_and(|p| p.rights.is_mine());
        if !own || id == self.me || self.peers.contains_key(&id) {
            return false;
        }
        self.removed.retain(|r| *r != id);
        self.restore(id, peer);
        self.brought.insert(id);
        true
    }

    /// After a restart: this saved device was introduced, not paired by hand.
    pub fn mark_introduced(&mut self, id: DeviceId) {
        if self.peers.contains_key(&id) {
            self.brought.insert(id);
        }
    }

    /// An introduced device took the place of one that was paired by hand (its app, installed again): it stands by itself.
    pub fn stands(&mut self, id: &DeviceId) {
        self.brought.remove(id);
    }

    /// Remove a device only if no pairing by hand stands behind it.
    pub fn remove_introduced(&mut self, id: &DeviceId) -> Option<Peer> {
        if !self.brought.contains(id) {
            return None;
        }
        let peer = self.peers.get(id).cloned()?;
        self.remove(id);
        Some(peer)
    }

    /// The paired devices.
    pub fn peers(&self) -> impl Iterator<Item = (&DeviceId, &Peer)> {
        self.peers.iter()
    }

    /// One paired device.
    pub fn peer(&self, id: &DeviceId) -> Option<&Peer> {
        self.peers.get(id)
    }

    /// Change what a paired device may do, from its very next message on. Gives back what it lost, or `None` when it is
    /// not paired. What needed a lost right must stop AT ONCE: keys and pen let go, hops and watches ended. A `Talk`
    /// does that at its next `tick` or `listen`: call `tick` right away.
    pub fn allow(&mut self, id: &DeviceId, rights: Rights) -> Option<Rights> {
        let had = std::mem::replace(&mut self.peers.get_mut(id)?.rights, rights);
        Some(had.without(rights))
    }

    /// Remove a device. Its very next message is refused, on connections that are open too. Gives back all it could do,
    /// or `None` when it was not paired. As with [`Door::allow`], call the `Talk`'s `tick` right away: it lets go of
    /// everything and closes the connection.
    pub fn remove(&mut self, id: &DeviceId) -> Option<Rights> {
        let had = self.peers.remove(id)?;
        self.brought.remove(id);
        self.remember_removed(*id);
        Some(had.rights)
    }

    /// Put back what [`Door::removed`] gave, after a restart. It only means that this device may still hear `NotPaired`
    /// when many strangers call.
    pub fn remember_removed(&mut self, id: DeviceId) {
        self.removed.retain(|r| *r != id);
        self.removed.push_back(id);
        if self.removed.len() > REMOVED_MAX {
            self.removed.pop_front();
        }
    }

    /// The last [`REMOVED_MAX`] devices that were removed here, oldest first.
    pub fn removed(&self) -> impl Iterator<Item = &DeviceId> {
        self.removed.iter()
    }

    /// Whether we know this device from before: removed here, or one of the last at the pairing desk.
    pub fn known_before(&self, id: &DeviceId) -> bool {
        self.removed.contains(id) || self.desk.has_seen(id)
    }

    /// Whether this device, which is not in our list, may hear `NotPaired` now. Each hears it once a minute. Those we
    /// never knew share [`UNKNOWN_PER_MINUTE`]; those we know from before do not count there, and always hear it.
    pub(crate) fn may_tell_unknown(&mut self, id: &DeviceId, now_ms: u64) -> bool {
        self.told
            .retain(|(_, t, _)| now_ms.saturating_sub(*t) < 60_000);
        let unknown = !self.known_before(id);
        let others = self.told.iter().filter(|(_, _, unknown)| *unknown).count();
        let may = self.answer_unknown
            && !self.told.iter().any(|(who, ..)| who == id)
            && !(unknown && others >= UNKNOWN_PER_MINUTE);
        if may {
            self.told.push((*id, now_ms, unknown));
        }
        may
    }

    /// Whether this device may be heard at all with this kind. Asked when only the head of a message is here, so a
    /// stranger cannot make us keep even one body.
    pub(crate) fn may_knock(&self, from: &DeviceId, kind: Option<Kind>) -> Result<(), Refusal> {
        if kind.is_some_and(|k| k.class() == Class::Pairing) {
            // A No to the pairing we just made is still heard.
            let no = kind == Some(Kind::PairNo) && self.desk.just_saved(from);
            return if no || self.desk.hears(from) {
                Ok(())
            } else {
                Err(Refusal::PairingShut)
            };
        }
        if self.peers.contains_key(from) {
            Ok(())
        } else {
            Err(Refusal::NotPaired)
        }
    }

    /// THE check. `conn` is what is known about this one connection.
    pub(crate) fn check(
        &self,
        from: DeviceId,
        conn: &State,
        message: Message,
    ) -> Result<Allowed, Refusal> {
        let kind = message.kind();
        self.may_knock(&from, Some(kind))?;
        match kind.class() {
            Class::Pairing => {}
            Class::Greeting => {}
            _ if !conn.greeted() => return Err(Refusal::GreetFirst),
            Class::Upkeep => {}
            Class::Does(_) | Class::Either(..) | Class::Own => {
                let rights = self.peers.get(&from).map(|p| p.rights);
                if !rights.is_some_and(|r| kind.allowed_by(r)) {
                    return Err(Refusal::NotAllowed);
                }
                // Bytes of a file only for a transfer that was offered on this connection.
                if matches!(kind, Kind::FileStart | Kind::FileData | Kind::FileEnd)
                    && !message
                        .req()
                        .is_some_and(|r| conn.serving(&r, Kind::FileDone).is_some())
                {
                    return Err(Refusal::NotAsked);
                }
                // And what a watcher says only for a watch that runs.
                if of_a_watch(kind)
                    && !message
                        .req()
                        .is_some_and(|r| conn.serving(&r, Kind::Picture).is_some())
                {
                    return Err(Refusal::NotAsked);
                }
                if let Some(req) = message.req().filter(|_| !kind.answers().is_empty()) {
                    conn.may_open(&req, kind)?;
                }
                // A clip is offered only by the device it was copied on, and only that one says who holds it.
                let own = match &message {
                    Message::ClipOffer(m) => m.origin == from,
                    Message::ClipHeld(m) => conn.has_offered(&m.clip),
                    _ => true,
                };
                if !own {
                    return Err(Refusal::NotAllowed);
                }
            }
            Class::Answer => {
                if !message.req().is_some_and(|r| conn.asked(&r, kind)) {
                    return Err(Refusal::NotAsked);
                }
            }
        }
        Ok(Allowed {
            from,
            message,
            about: None,
            late: None,
        })
    }

    /// The same door from the inside: what may be told to another device.
    pub(crate) fn check_out(
        &self,
        to: &DeviceId,
        conn: &State,
        message: &Message,
    ) -> Result<(), Refusal> {
        let kind = message.kind();
        if kind.class() == Class::Pairing {
            return Ok(());
        }
        let peer = self.peers.get(to).ok_or(Refusal::NotPaired)?;
        if kind == Kind::NotPaired {
            // It would be a lie. A device that is not paired hears it from `Conn::last_word`.
            return Err(Refusal::NotAllowed);
        }
        if kind.class() == Class::Greeting {
            return Ok(());
        }
        if !conn.heard_back() {
            return Err(Refusal::GreetFirst);
        }
        if matches!(message, Message::ClipOffer(m) if m.origin != self.me) {
            return Err(Refusal::NotAllowed);
        }
        match kind {
            // Offering a clip tells what was copied here, so the other side needs the right to see our clips.
            Kind::ClipOffer | Kind::ClipHeld | Kind::ClipForget
                if !peer.rights.has(Right::ClipTake) =>
            {
                Err(Refusal::NotAllowed)
            }
            // It tells what is in the owner's folders.
            _ if kind.class() == Class::Own && !kind.allowed_by(peer.rights) => {
                Err(Refusal::NotAllowed)
            }
            _ if kind.class() == Class::Answer => {
                // An answer goes out only while the request is open AND the right it needed is still there.
                let asked = message
                    .req()
                    .and_then(|r| conn.serving(&r, kind))
                    .ok_or(Refusal::NotAsked)?;
                // That it failed may always be said: it tells nothing.
                if kind == Kind::Failed || asked.allowed_by(peer.rights) {
                    Ok(())
                } else {
                    Err(Refusal::NotAllowed)
                }
            }
            _ => Ok(()),
        }
    }
}
