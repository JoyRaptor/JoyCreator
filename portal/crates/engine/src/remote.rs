//! What another device asks of this one (input, browsing, clips, focus), and what we ask of it.

use std::{
    collections::{BTreeSet, HashMap, HashSet, VecDeque},
    fs,
    io::{self, Read, Seek, Write},
    path::{Path, PathBuf},
    sync::{Arc, atomic::Ordering, mpsc},
    thread,
    time::{Duration, Instant, UNIX_EPOCH},
};

use joyportal_contract::{
    Allowed, DeviceId, Id, Kind, Lane, Message, Right, Rights,
    messages::{Apps, AppsAsk, PointerTrack, PointerTo, 
        Button as Which, Cancel, ClipFolder, ClipWant, Entry, Fail, Failed, FocusNow, FieldNow, FocusWatch, Folder, Gone,
        FolderAsk, Fresh, FreshAsk, FreshList, Key, LetGo, MediaKey, PIECE_MAX, Piece,
        PointerButton, ReadFile, Root, Roots, RootsAsk, Seen, Shelf, TextField,
    },
    names::{Name, RelPath},
    wire::{Private, Bytes, Line, List},
};
use joyportal_link::{Grip, LinkError, SendError, Talk, lock};
use serde_json::{Value, json};

use crate::{
    core::{Inner, hex, random},
    host::{Button, FieldKind, Input, Item, MediaAction},
};

/// Listings of one folder stop here.
const ENTRIES_MAX: usize = 2048;
/// The most files and pictures being read for others at once.
const SERVING_MAX: usize = 8;
/// Fetched pieces waiting to be written at which the files lane is held back.
const BEHIND: usize = 64;

/// What a request of ours is for, once the allowed folders are known.
enum Then {
    Browse(String),
    Fresh,
    Fetch(String, Vec<String>),
}

enum Want {
    Roots(Then),
    Folder {
        path: String,
        root: u32,
        rel: RelPath,
        items: Vec<Value>,
    },
    Fresh,
    Apps,
    Clip {
        clip: Id,
        bytes: Vec<u8>,
    },
}

#[derive(Default)]
pub(crate) struct Remote {
    /// Devices that asked to know the program in front.
    pub watchers: Vec<(DeviceId, Id)>,
    /// While a press is taken here: who asked, and what came to the front meanwhile.
    /// Conversations that want Escape pressed if they are lost.
    iflost: Vec<Arc<Talk>>,
    pub listening: Option<(Arc<Talk>, Id, Option<(String, String, bool)>)>,
    /// A press we asked for elsewhere.
    pub asked_keys: Option<(Arc<Talk>, Id)>,
    pub sounds: crate::sound::Sounds,
    front: Option<(String, String, bool)>,
    /// What had the keyboard at the last look, and our own count of its changes.
    field: Option<((FieldKind, u64), u64)>,
    /// Conversations over which we watch their program in front.
    watching: Vec<(Arc<Talk>, Id)>,
    wants: HashMap<[u8; 16], (Arc<Talk>, Want)>,
    roots: HashMap<DeviceId, Vec<(u32, String)>>,
    listed: HashMap<(DeviceId, String), Value>,
    fresh: HashMap<DeviceId, Value>,
    /// What is left of pointer movement smaller than a pixel.
    fine: HashMap<DeviceId, (i32, i32)>,
    /// When a button was last pressed here from elsewhere.
    clicked: Option<Instant>,
    /// Movement as datagrams: what we have sent, and what of theirs we have applied.
    sent: HashMap<DeviceId, Sent>,
    got: HashMap<DeviceId, Got>,
    /// The volume we last asked for there.
    pub volumes: HashMap<DeviceId, u8>,
    serving: usize,
}

// ---------------------------------------------------------------- input

fn host_button(b: Which) -> Button {
    match b {
        Which::Left => Button::Left,
        Which::Right => Button::Right,
        Which::Middle => Button::Middle,
        Which::Back => Button::Back,
        Which::Forward => Button::Forward,
    }
}

fn key_of(talk: &Arc<Talk>) -> usize {
    Arc::as_ptr(talk) as usize
}

/// Alt and Win, left and right.
const MENU_KEYS: [u16; 4] = [0xE2, 0xE3, 0xE6, 0xE7];

/// Let go of the keys and buttons in `keys` and `buttons` on this computer.
fn let_go(inner: &Inner, keys: BTreeSet<u16>, buttons: BTreeSet<Which>) {
    if keys.is_empty() && buttons.is_empty() {
        return;
    }
    // A lone Alt or Win that we let go of would open a menu or Start. One that its own device lets go of may.
    if keys.iter().any(|usage| MENU_KEYS.contains(usage)) {
        let _ = inner.host.mask_key();
    }
    for usage in keys {
        let _ = inner.host.input(&Input::Key { usage, down: false });
    }
    for b in buttons {
        let button = host_button(b);
        let _ = inner.host.input(&Input::Button {
            button,
            down: false,
        });
    }
    // Only when nobody holds anything any more.
    if lock(&inner.held)
        .values()
        .all(|(k, b)| k.is_empty() && b.is_empty())
    {
        let _ = inner.host.release_all();
    }
}

/// Let go of all that was pressed here over this conversation.
pub(crate) fn release(inner: &Inner, talk: &Arc<Talk>) {
    if arm(inner, talk, false) {
        for down in [true, false] {
            press(inner, &Input::Key { usage: ESCAPE, down });
        }
    }
    let held = lock(&inner.held).remove(&key_of(talk));
    if let Some((keys, buttons)) = held {
        let_go(inner, keys, buttons);
    }
}

/// A button pressed this short a while ago is the very click that brought another program to the front: the finger
/// is still on it.
const FRESH_CLICK: Duration = Duration::from_secs(1);

/// What another device holds here was meant for what was there: the program in front or a pad has changed. All keys
/// are let go, and all buttons but one just pressed. What the devices in `but` hold stays down.
pub(crate) fn drop_holds(inner: &Inner, but: &HashSet<DeviceId>) {
    crate::hub::release(inner);
    let stay: Vec<usize> = {
        let state = inner.state();
        state.talks.iter().filter(|t| but.contains(&t.peer())).map(key_of).collect()
    };
    let fresh = inner.state().remote.clicked.is_some_and(|at| at.elapsed() < FRESH_CLICK);
    let (mut keys, mut buttons) = (BTreeSet::new(), BTreeSet::new());
    for (_, (k, b)) in lock(&inner.held).iter_mut().filter(|(talk, _)| !stay.contains(talk)) {
        keys.append(k);
        if !fresh {
            buttons.append(b);
        }
    }
    let_go(inner, keys, buttons);
}

const ESCAPE: u16 = 0x29;

/// Set or clear "press Escape if this one is lost". True: it was set.
fn arm(inner: &Inner, talk: &Arc<Talk>, on: bool) -> bool {
    let mut state = inner.state();
    let list = &mut state.remote.iflost;
    let was = list.iter().position(|t| Arc::ptr_eq(t, talk)).map(|i| list.remove(i)).is_some();
    if on {
        list.push(talk.clone());
    }
    was
}

/// Whether this conversation holds a button or key down here.
pub(crate) fn holds(inner: &Inner, talk: &Arc<Talk>) -> bool {
    lock(&inner.held)
        .get(&key_of(talk))
        .is_some_and(|(k, b)| !k.is_empty() || !b.is_empty())
}

pub(crate) fn release_grip(inner: &Inner, talk: &Arc<Talk>, grip: &Grip) {
    let (mut keys, mut buttons) = lock(&inner.held).remove(&key_of(talk)).unwrap_or_default();
    keys.extend(&grip.keys);
    buttons.extend(&grip.buttons);
    let_go(inner, keys, buttons);
}

fn press(inner: &Inner, event: &Input) {
    // The other side has no use for the reason; a shell without input has none to give.
    let _ = inner.host.input(event);
}

fn key(inner: &Inner, talk: &Arc<Talk>, k: &Key) {
    {
        let mut held = lock(&inner.held);
        let entry = held.entry(key_of(talk)).or_default();
        if k.down {
            entry.0.insert(k.usage);
        } else {
            entry.0.remove(&k.usage);
        }
    }
    press(
        inner,
        &Input::Key {
            usage: k.usage,
            down: k.down,
        },
    );
}

fn click(inner: &Inner, talk: &Arc<Talk>, b: &PointerButton) {
    if b.down {
        inner.state().remote.clicked = Some(Instant::now());
    }
    {
        let mut held = lock(&inner.held);
        let entry = held.entry(key_of(talk)).or_default();
        if b.down {
            entry.1.insert(b.button);
        } else {
            entry.1.remove(&b.button);
        }
    }
    let button = host_button(b.button);
    press(
        inner,
        &Input::Button {
            button,
            down: b.down,
        },
    );
}

// ---------------------------------------------------------------- input we send

/// Input to a device waits here for this long at most, in messages. Only a link stuck for a long time gets there.
const PENDING_MAX: usize = 4096;
/// The input lane holds more than this unsent: the link is behind, and movement is added up instead of queued.
const BEHIND_BYTES: usize = 200;

/// Add a movement to the one before it, when that is what it is.
fn merged(last: &mut Message, m: &Message) -> bool {
    let sum = |a: i32, b: i32| a.checked_add(b).filter(|s| s.unsigned_abs() <= 1_000_000);
    if let (Message::PointerTo(a), Message::PointerTo(b)) = (&mut *last, m)
        && a.screen == b.screen
    {
        *a = b.clone();
        return true;
    }
    let (a, b) = match (last, m) {
        (Message::PointerMove(a), Message::PointerMove(b)) => ((&mut a.dx, &mut a.dy), (b.dx, b.dy)),
        (Message::Scroll(a), Message::Scroll(b)) => ((&mut a.dx, &mut a.dy), (b.dx, b.dy)),
        _ => return false,
    };
    let (Some(x), Some(y)) = (sum(*a.0, b.0), sum(*a.1, b.1)) else {
        return false;
    };
    (*a.0, *a.1) = (x, y);
    true
}

fn moves(m: &Message) -> bool {
    matches!(
        m,
        Message::PointerMove(_) | Message::Scroll(_) | Message::PointerTo(_)
    )
}

/// Movement we send as datagrams, on one connection.
#[derive(Default)]
pub(crate) struct Sent {
    talk: usize,
    seq: u32,
    mark: u32,
    /// The screen and place, or 255 and the movement so far.
    at: (u8, u32, u32),
    /// The movement so far, also while `at` is a place.
    total: (u32, u32),
    /// Since when the last movement has not been said on the stream.
    unsettled: Option<Instant>,
    /// A click or key went on the stream after the last movement that did.
    clicked: bool,
}

/// Theirs, as far as applied.
#[derive(Default)]
pub(crate) struct Got {
    talk: usize,
    seq: u32,
    mark: u32,
    x: u32,
    y: u32,
}

/// A datagram may be the last one and be lost: this long after a movement, where it got to is said on the stream.
const SETTLE: Duration = Duration::from_millis(40);

impl Sent {
    fn message(&mut self, stays: bool) -> Message {
        self.seq += 1;
        let (screen, x, y) = self.at;
        PointerTrack { seq: self.seq, mark: self.mark, stays, screen, x, y }.into()
    }

    /// Put a movement in. `Some`: what has to go on the stream first, because the kind of movement changed.
    fn moved(&mut self, m: &Message) -> Option<Message> {
        let new = match m {
            Message::PointerTo(p) => (p.screen, p.x, p.y),
            Message::PointerMove(p) => {
                let (x, y) = self.total;
                (255, x.wrapping_add_signed(p.dx), y.wrapping_add_signed(p.dy))
            }
            _ => return None,
        };
        let before = (self.unsettled.is_some() && (self.at.0 == 255) != (new.0 == 255)).then(|| self.message(true));
        if new.0 == 255 {
            self.total = (new.1, new.2);
        }
        self.at = new;
        self.unsettled = Some(Instant::now());
        before
    }
}

/// Put what is to go into the queue, sending movement as datagrams where that can be done.
fn track(sent: &mut Sent, talk: &Arc<Talk>, queue: &mut VecDeque<Message>, out: Vec<Message>) {
    let id = Arc::as_ptr(talk) as usize;
    if sent.talk != id {
        *sent = Sent { talk: id, at: (255, 0, 0), ..Sent::default() };
    }
    let mut loose = false;
    for m in out {
        if matches!(m, Message::PointerMove(_) | Message::PointerTo(_)) {
            queue.extend(sent.moved(&m));
            loose = true;
            continue;
        }
        // A click or key waits for the movement before it, and movement after it waits for it: the mark says so.
        // Only movement that is not yet on the stream: saying a place again puts the pointer back there. In front of
        // each pen message that would pull a window the pen is dragging to and fro.
        if sent.unsettled.is_some() {
            sent.mark += 1;
            queue.push_back(sent.message(true));
            (sent.unsettled, loose) = (None, false);
        }
        queue.push_back(m);
        sent.clicked = true;
    }
    if loose && std::mem::take(&mut sent.clicked) {
        // A datagram could overtake the click. The first movement after it goes behind it on the stream, and the mark
        // makes the datagrams that follow wait for that.
        sent.mark += 1;
        queue.push_back(sent.message(true));
        sent.unsettled = None;
    } else if loose {
        talk.send_loose(&sent.message(false));
    }
}

/// Apply a movement that came as a datagram or, in front of a click, on the stream.
fn tracked(inner: &Inner, talk: &Arc<Talk>, m: &PointerTrack) {
    let (peer, id) = (talk.peer(), Arc::as_ptr(talk) as usize);
    let (dx, dy) = {
        let mut state = inner.state();
        let got = state.remote.got.entry(peer).or_default();
        if got.talk != id {
            *got = Got { talk: id, ..Got::default() };
        }
        if m.stays {
            got.mark = got.mark.max(m.mark);
        }
        if m.seq <= got.seq || m.mark > got.mark {
            return;
        }
        got.seq = m.seq;
        if m.screen != 255 {
            (0, 0)
        } else {
            let moved = (m.x.wrapping_sub(got.x) as i32, m.y.wrapping_sub(got.y) as i32);
            (got.x, got.y) = (m.x, m.y);
            moved
        }
    };
    if m.screen == 255 {
        nudge(inner, talk, dx, dy);
    } else if !crate::pen::touches(inner, peer) {
        // An older version says its last place again in front of each pen message.
        crate::watch::point_to(inner, &PointerTo { screen: m.screen, x: m.x, y: m.y });
    }
}

/// Move by this much, in 1/256 of a pixel; what is less than a pixel waits for more.
fn nudge(inner: &Inner, talk: &Arc<Talk>, dx: i32, dy: i32) {
    let (dx, dy) = {
        let mut state = inner.state();
        let left = state.remote.fine.entry(talk.peer()).or_default();
        let (x, y) = (left.0.saturating_add(dx), left.1.saturating_add(dy));
        *left = (x % 256, y % 256);
        (x / 256, y / 256)
    };
    if dx != 0 || dy != 0 {
        press(inner, &Input::Move { dx, dy });
        crate::hop::moved(inner, talk, dx, dy);
    }
}

/// Send input in order. While the link is behind, movement waits and adds up, so that old movement never piles up in
/// front of what comes next. Clicks, keys and text go as they are, in their order, and none is dropped.
pub(crate) fn send_input(inner: &Inner, to: DeviceId, out: Vec<Message>) -> Result<(), String> {
    let mut pending = lock(&inner.pending);
    let queue = pending.entry(to).or_default();
    if queue.len() + out.len() > PENDING_MAX {
        return Err("That device is not keeping up.".into());
    }
    let probe: Message = PointerTrack { seq: 0, mark: 0, stays: false, screen: 255, x: 0, y: 0 }.into();
    match inner.talk_for(to, &probe).filter(|t| t.tracks()) {
        Some(talk) => {
            let mut state = inner.state();
            let sent = state.remote.sent.entry(to).or_default();
            // Not under the state's lock: sending takes the door's.
            let mut mine = std::mem::take(sent);
            drop(state);
            track(&mut mine, &talk, queue, out);
            inner.state().remote.sent.insert(to, mine);
        }
        None => {
            for m in out {
                if !queue.back_mut().is_some_and(|last| merged(last, &m)) {
                    queue.push_back(m);
                }
            }
        }
    }
    drain(inner, to, queue);
    Ok(())
}

/// Whether this many more messages have a place there now.
pub(crate) fn has_room(inner: &Inner, to: DeviceId, more: usize) -> bool {
    lock(&inner.pending).get(&to).map_or(0, VecDeque::len) + more <= PENDING_MAX
}

/// Send what waits, as far as the link takes it. Call it often.
pub(crate) fn flush(inner: &Inner, to: DeviceId) {
    let mut pending = lock(&inner.pending);
    if let Some(queue) = pending.get_mut(&to) {
        let settle = inner.state().remote.sent.get_mut(&to).and_then(|s| {
            s.unsettled.take_if(|at| at.elapsed() >= SETTLE)?;
            Some(s.message(true))
        });
        queue.extend(settle);
        drain(inner, to, queue);
    }
}

fn drain(inner: &Inner, to: DeviceId, queue: &mut VecDeque<Message>) {
    while let Some(front) = queue.front() {
        // Movement goes at once when a click or key waits behind it: it was made before that.
        if moves(front) && queue.iter().all(moves) && behind(inner, to, front) {
            return;
        }
        if !inner.tell(to, front.clone()) {
            return;
        }
        queue.pop_front();
    }
}

fn behind(inner: &Inner, to: DeviceId, m: &Message) -> bool {
    inner
        .talk_for(to, m)
        .is_some_and(|t| t.link().room(Lane::Input) + BEHIND_BYTES < portal_net::INPUT_ROOM)
}

// ---------------------------------------------------------------- what they ask

pub(crate) fn act(inner: &Arc<Inner>, talk: &Arc<Talk>, a: Allowed) {
    let peer = talk.peer();
    let about = a.about();
    let sync = match a.message() {
        Message::Refused(m) => m.kind == Kind::SyncTalk as u16 || m.kind == Kind::SyncData as u16,
        _ => false,
    };
    let files = match a.message() {
        Message::Refused(m) => m.kind == Kind::FilesAsk as u16,
        _ => false,
    };
    match a.into_message() {
        Message::Pen(m) => crate::pen::came(inner, talk, &m),
        Message::PenGone(m) => crate::pen::gone(inner, peer, m.stream),
        Message::HaveLetGo(m) => {
            crate::pen::they_let_go(inner, peer, &m);
            crate::bar::let_go(inner, peer);
        }
        Message::PointerTo(m) => crate::watch::point_to(inner, &m),
        Message::ScreensAsk(m) => crate::watch::screens_asked(inner, talk, &m),
        Message::Screens(m) => crate::watch::screens_came(inner, talk, &m),
        Message::WatchAsk(m) => crate::watch::asked(inner, talk, &m),
        Message::Watching(m) => {
            crate::watch::watching(inner, &m);
            crate::lockfar::watching(inner, talk.peer());
        }
        Message::Picture(m) => crate::watch::picture(inner, talk, &m),
        Message::PictureGot(m) => crate::watch::got(inner, &m),
        Message::KeyAsk(m) => crate::watch::key_asked(inner, &m),
        Message::WatchWishes(m) => crate::watch::wished(inner, &m),
        Message::PointerAt(m) => crate::watch::pointer_at(inner, &m),
        Message::PointerShape(m) => crate::watch::pointer_shape(inner, &m),
        Message::PointerIs(m) => crate::watch::pointer_is(inner, &m),
        Message::Feel(m) => crate::feel::asked(inner, talk, m),
        Message::Felt(m) => crate::feel::answered(inner, &m),
        Message::PointerMove(m) => nudge(inner, talk, m.dx, m.dy),
        Message::PointerTrack(m) => tracked(inner, talk, &m),
        Message::PointerButton(b) => click(inner, talk, &b),
        Message::Scroll(s) => press(inner, &Input::Scroll { dx: s.dx, dy: s.dy }),
        Message::Key(k) => key(inner, talk, &k),
        Message::Type(t) => press(inner, &Input::Text(t.text.reveal().to_owned())),
        Message::LetGo(LetGo {}) => release(inner, talk),
        Message::Bar(m) => crate::bar::came(inner, talk, &m),
        Message::BarWatch(m) => crate::bar::asked(inner, talk, &m),
        Message::BarNow(m) => crate::bar::now_came(inner, peer, &m),
        Message::BarIcon(m) => crate::bar::icon_came(inner, peer, &m),
        Message::BarSaid(m) => crate::bar::said_came(inner, peer, &m),
        Message::WebFind(m) => crate::websearch::asked(inner, talk, m),
        Message::WebFound(m) => crate::websearch::came(inner, peer, &m),
        Message::FilmAsk(m) => crate::films::asked(inner, talk, m),
        Message::FilmSaid(m) => crate::films::said_came(inner, peer, &m),
        Message::FilmPicture(m) => crate::films::picture_came(inner, peer, &m),
        Message::BrushAsk(m) => crate::brushes::asked(inner, talk, m),
        Message::BrushSaid(m) => crate::brushes::said_came(inner, peer, &m),
        Message::BrushPicture(m) => crate::brushes::picture_came(inner, peer, &m),
        Message::Media(m) => {
            let action = match m.key {
                MediaKey::PlayPause => MediaAction::Play,
                MediaKey::Next => MediaAction::Next,
                MediaKey::Previous => MediaAction::Previous,
                MediaKey::Stop => MediaAction::Stop,
                MediaKey::Louder => MediaAction::Louder,
                MediaKey::Quieter => MediaAction::Quieter,
                MediaKey::Mute => MediaAction::Mute,
            };
            let _ = inner.host.media(action);
        }
        Message::Volume(v) => {
            let _ = inner.host.volume((v.level / 10) as u8);
            // No notice of the volume comes: those who listen are told now.
            crate::media::changed(inner);
        }
        Message::ClipOffer(m) => crate::clips::offered(inner, &m),
        Message::ClipHeld(m) => crate::clips::held(inner, m.clip, m.held_by.as_slice()),
        Message::ClipForget(m) => crate::clips::forget(inner, m.clip),
        Message::ClipWant(m) => serve_clip(inner, talk, m),
        Message::RootsAsk(m) => serve(inner, talk, m.req, move |inner| roots_of(inner, m.req)),
        Message::FolderAsk(m) => serve(inner, talk, m.req, move |inner| folder_of(inner, &m)),
        Message::FreshAsk(m) => serve(inner, talk, m.req, move |inner| fresh_of(inner, m.req)),
        Message::ReadFile(m) => serve_file(inner, talk, m),
        Message::SmallPicture(m) => {
            let talk2 = talk.clone();
            serve_long(inner, talk, m.req, move |inner| {
                let path = place(inner, m.root, &m.path)?;
                let jpeg = inner
                    .host
                    .preview(&path, m.side)
                    .map_err(|_| Fail::Unable)?;
                pieces(inner, &talk2, m.req, &jpeg);
                Ok(())
            });
        }
        Message::FocusWatch(m) => watched(inner, talk, m.req),
        Message::DropAsk(m) => crate::dropping::asked(inner, talk, &m),
        Message::DropAt(m) => crate::dropping::answered(inner, talk, &m),
        Message::DropInto(m) => crate::dropping::into(inner, peer, &m),
        Message::MediaWatch(m) => crate::media::asked(inner, talk, m.req),
        Message::MediaNow(m) => crate::media::came(inner, peer, &m),
        Message::WallWatch(m) => crate::walls::asked(inner, talk, m.req),
        Message::WallNow(m) => crate::walls::came(inner, peer, &m),
        Message::PowerWatch(m) => crate::power::asked(inner, talk, m.req),
        Message::PowerNow(m) => crate::power::came(inner, peer, &m),
        Message::Whereabouts(m) => crate::whereabouts::came(inner, peer, &m),
        Message::PadIs(m) => crate::pads::came(inner, peer, m.pad, m.record.reveal()),
        Message::PadWhole(m) => crate::pads::came(inner, peer, m.pad, m.record.reveal()),
        Message::AppsAsk(m) => serve(inner, talk, m.req, move |inner| apps_of(inner, peer, m.req)),
        Message::Apps(m) => apps_came(inner, talk, &m),
        Message::KeyListen(m) => crate::listen::asked(inner, talk, &m),
        Message::KeyListenStop(m) => crate::listen::stopped(inner, talk, &m),
        Message::IfLost(m) => {
            arm(inner, talk, m.on);
        }
        Message::Introduce(m) => {
            if crate::intro::introduced(inner, talk, &m) {
                crate::commands::brought(inner, m.who);
            }
        }
        Message::Vouch(m) => {
            if crate::intro::vouched(inner, talk, &m) {
                crate::commands::brought(inner, m.who);
            }
        }
        Message::ForgetKey(m) => {
            let m = Gone { who: m.who, age_ms: m.age_ms, seen_ms: 0, again: false };
            if let Some(t) = crate::intro::gone(inner, talk, &m) {
                crate::commands::taken(inner, &t);
            }
        }
        Message::Gone(m) => {
            if let Some(t) = crate::intro::gone(inner, talk, &m) {
                crate::commands::taken(inner, &t);
            }
        }
        Message::MachineMark(m) => crate::intro::marked(inner, peer, &m),
        Message::Standing(m) => {
            if let Some(s) = crate::intro::standing(inner, talk, &m) {
                crate::commands::stood(inner, m.who, s);
            }
        }
        Message::Parted(m) => {
            let p = crate::intro::parted(inner, talk, &m);
            p.raised.iter().for_each(|id| crate::commands::own_now(inner, *id));
            if let Some(t) = p.taken {
                crate::commands::taken(inner, &t);
            }
            if let Some(s) = p.stood {
                crate::commands::stood(inner, m.who, s);
            }
        }
        Message::KeyHeard(m) => crate::listen::answered(inner, talk, &m),
        Message::SoundAsk(m) => crate::sound::asked(inner, talk, &m),
        Message::SoundStop(m) => crate::sound::stopped(inner, talk, &m),
        Message::SoundState(m) => crate::sound::state(inner, talk, &m),
        Message::SoundPiece(m) => crate::sound::piece(inner, talk, &m),
        Message::TextsWatch(m) => crate::texts::asked(inner, talk, m.req),
        Message::TextNotice(m) => crate::texts::came(inner, peer, &m),
        Message::TextReply(m) => crate::texts::reply_came(inner, talk, &m),
        Message::TextReplied(m) => crate::texts::replied_came(inner, &m),
        Message::ClipPaste(m) => crate::clips::paste_asked(inner, m.clip, m.hash),
        Message::Ask(m) => crate::think::asked(inner, talk, &m),
        Message::AskStop(m) => crate::think::ask_stopped(inner, peer, m.req),
        Message::ThinkWatch(m) => crate::think::watched(inner, talk, m.req),
        Message::ThinkNow(m) => crate::think::now_came(inner, peer, &m),
        Message::AnswerPiece(m) => crate::think::piece_came(inner, peer, m.req, m.text.reveal()),
        Message::AnswerEnd(m) => crate::think::end_came(inner, peer, m.req, m.why),
        Message::Cancel(m) => {
            crate::think::cancelled(inner, peer, m.req);
            crate::watch::cancelled(inner, talk, m.req);
            crate::media::cancelled(inner, peer, m.req);
            crate::walls::cancelled(inner, peer, m.req);
            crate::power::cancelled(inner, peer, m.req);
            crate::texts::cancelled(inner, peer, m.req);
            crate::bar::cancelled(inner, peer, m.req);
            crate::films::cancelled(inner, peer, m.req);
            inner
                .state()
                .remote
                .watchers
                .retain(|w| *w != (peer, m.req));
        }
        Message::HopIn(m) => crate::hop::asked(inner, talk, &m),
        Message::HopOut(m) => crate::hop::came_back(inner, &m),
        Message::HopEnd(m) => crate::hop::left(inner, talk, m.req),
        Message::ClipFolder(m) => serve(inner, talk, m.req, move |inner| {
            let (entries, more, left_out) = crate::clips::copied_folder(inner, m.clip, &m.path, m.skip as usize)?;
            Ok(Folder { req: m.req, entries, more, left_out }.into())
        }),
        Message::Roots(m) => roots_came(inner, talk, &m),
        Message::Folder(m) => folder_came(inner, talk, &m),
        Message::FreshList(m) => fresh_came(inner, talk, &m),
        Message::Piece(m) => piece_came(inner, talk, m),
        Message::Failed(m) => {
            if !crate::watch::ended(inner, m.req, Some(m.why))
                && !crate::media::ended(inner, m.req)
                && !crate::walls::ended(inner, m.req)
                && !crate::power::ended(inner, m.req)
                && !crate::think::ended(inner, m.req)
                && !crate::texts::ended(inner, m.req)
                && !crate::bar::ended(inner, m.req, Some(m.why))
                && !crate::brushes::ended(inner, m.req, Some(m.why))
                && !crate::websearch::ended(inner, m.req, Some(m.why))
                && !crate::films::ended(inner, m.req, Some(m.why))
                && !crate::hop::ended(inner, m.req)
                && !crate::feel::ended(inner, m.req)
                && !crate::dropping::ended(inner, m.req) {
                failed(inner, talk, m.req, m.why);
            }
        }
        Message::LockTalk(m) => crate::lockfar::came(inner, talk, m.what, m.bytes.as_slice()),
        Message::LockPiece(m) => crate::lockfar::piece_came(inner, talk, m.bytes.as_slice()),
        Message::FilesAsk(m) => crate::filesfar::asked(inner, talk, m.req, m.bytes.as_slice()),
        Message::FilesSaid(m) => crate::filesfar::said(inner, talk, m.req, m.end, m.bytes.as_slice(), false),
        Message::FilesBytes(m) => crate::filesfar::said(inner, talk, m.req, m.end, m.bytes.as_slice(), true),
        Message::SyncTalk(m) => crate::folders::came(inner, talk, m.line, m.bytes.as_slice(), true),
        Message::SyncData(m) => crate::folders::came(inner, talk, m.line, m.bytes.as_slice(), false),
        Message::FoldersHere(m) => crate::folder_map::here_came(inner, talk, &m),
        Message::FolderWish(m) => crate::folder_map::wish_came(inner, talk, &m),
        Message::Refused(_) | Message::NotUnderstood(_) => {
            if sync {
                return crate::folders::refused(inner, talk);
            }
            if files {
                return crate::filesfar::refused(inner, talk);
            }
            if let Some(req) = about
                && !crate::watch::ended(inner, req, None)
                && !crate::media::ended(inner, req)
                && !crate::walls::ended(inner, req)
                && !crate::power::ended(inner, req)
                && !crate::think::ended(inner, req)
                && !crate::texts::ended(inner, req)
                && !crate::bar::ended(inner, req, None)
                && !crate::brushes::ended(inner, req, None)
                && !crate::websearch::ended(inner, req, None)
                && !crate::films::ended(inner, req, None)
                && !crate::hop::ended(inner, req)
                && !crate::feel::ended(inner, req)
                && !crate::dropping::ended(inner, req)
            {
                failed(inner, talk, req, Fail::Unable);
            }
        }
        Message::FieldNow(f) => {
            let field = match f.field {
                TextField::None => "none",
                TextField::Text => "text",
                TextField::Password => "password",
            };
            inner.emit(
                "field",
                json!({"id": hex(&peer.0), "field": field, "seq": f.seq}),
            );
        }
        Message::FocusNow(f) => inner.emit(
            "focus",
            json!({"id": hex(&peer.0), "app": f.program.as_str(), "title": f.title.as_str()}),
        ),
        _ => {}
    }
}

fn refuse(talk: &Arc<Talk>, req: Id, why: Fail) {
    let _ = talk.send(&Failed { req, why }.into());
}

/// Send, waiting while the lane is full. False when it can never go.
pub(crate) fn push(inner: &Inner, talk: &Talk, m: &Message) -> bool {
    loop {
        match talk.send(m) {
            Ok(()) => return true,
            Err(SendError::Link(LinkError::Full)) if !inner.stopping() => {
                thread::sleep(Duration::from_millis(2));
            }
            Err(_) => return false,
        }
    }
}

/// Run work that reads the disk away from the conversation's thread.
pub(crate) fn serve_long(
    inner: &Arc<Inner>,
    talk: &Arc<Talk>,
    req: Id,
    work: impl FnOnce(&Arc<Inner>) -> Result<(), Fail> + Send + 'static,
) {
    {
        let mut state = inner.state();
        if state.remote.serving >= SERVING_MAX {
            drop(state);
            return refuse(talk, req, Fail::Busy);
        }
        state.remote.serving += 1;
    }
    let (me, t) = (inner.clone(), talk.clone());
    let started = inner.spawn("portal-serve", move || {
        if let Err(why) = work(&me) {
            refuse(&t, req, why);
        }
        me.state().remote.serving -= 1;
    });
    if !started {
        inner.state().remote.serving -= 1;
        refuse(talk, req, Fail::Busy);
    }
}

/// The same, for work with one message as its answer.
fn serve(
    inner: &Arc<Inner>,
    talk: &Arc<Talk>,
    req: Id,
    work: impl FnOnce(&Arc<Inner>) -> Result<Message, Fail> + Send + 'static,
) {
    let t = talk.clone();
    serve_long(inner, talk, req, move |inner| {
        let answer = work(inner)?;
        push(inner, &t, &answer);
        Ok(())
    });
}

fn allowed_folders(inner: &Inner) -> Result<Vec<Item>, Fail> {
    let mut roots = inner.host.browse("").map_err(|_| Fail::Unable)?;
    roots.retain(|r| r.dir);
    roots.truncate(64);
    Ok(roots)
}

/// The shell's path for a folder or file below one of the allowed folders.
fn place(inner: &Inner, root: u32, rel: &RelPath) -> Result<String, Fail> {
    let roots = allowed_folders(inner)?;
    let root = roots.get(root as usize).ok_or(Fail::NotFound)?;
    let mut path = root.path.clone();
    for name in rel.names() {
        path.push('/');
        path.push_str(name.as_str());
    }
    Ok(path)
}

fn roots_of(inner: &Inner, req: Id) -> Result<Message, Fail> {
    let roots = allowed_folders(inner)?
        .iter()
        .enumerate()
        .map(|(i, r)| Root {
            root: i as u32,
            name: Line::tidy(&r.name),
        })
        .collect();
    let roots = List::new(roots).map_err(|_| Fail::Unable)?;
    Ok(Roots { req, roots }.into())
}

fn folder_of(inner: &Inner, m: &FolderAsk) -> Result<Message, Fail> {
    let path = place(inner, m.root, &m.path)?;
    let items = inner.host.browse(&path).map_err(|_| Fail::NotFound)?;
    let mut left_out = 0;
    let safe: Vec<Entry> = items
        .into_iter()
        .filter_map(|i| match Name::new(i.name) {
            Ok(name) => Some(Entry {
                name,
                folder: i.dir,
                size: if i.dir { 0 } else { i.size },
                changed_ms: i.at_ms,
            }),
            Err(_) => {
                left_out += 1;
                None
            }
        })
        .skip(m.skip as usize)
        .collect();
    let more = safe.len() > 128;
    let entries = safe.into_iter().take(128).collect();
    let entries = List::new(entries).map_err(|_| Fail::Unable)?;
    Ok(Folder {
        req: m.req,
        entries,
        more,
        left_out,
    }
    .into())
}

fn fresh_of(inner: &Inner, req: Id) -> Result<Message, Fail> {
    let roots = allowed_folders(inner)?;
    let items = inner.host.just_now().map_err(|_| Fail::Unable)?;
    let fresh = items
        .iter()
        .filter(|i| !i.dir)
        .filter_map(|i| {
            let (top, rest) = i.path.split_once('/')?;
            Some(Fresh {
                root: roots.iter().position(|r| r.path == top)? as u32,
                path: RelPath::parse(rest).ok()?,
                size: i.size,
                changed_ms: i.at_ms,
            })
        })
        .take(32)
        .collect();
    let items = List::new(fresh).map_err(|_| Fail::Unable)?;
    Ok(FreshList { req, items }.into())
}

/// Bytes from memory, as pieces.
fn pieces(inner: &Inner, talk: &Talk, req: Id, bytes: &[u8]) -> bool {
    let size = bytes.len() as u64;
    let mut at = 0;
    loop {
        let end = bytes.len().min(at + PIECE_MAX);
        let Ok(chunk) = Bytes::new(bytes[at..end].to_vec()) else {
            return false;
        };
        let piece = Piece {
            req,
            size,
            changed_ms: 0,
            at: at as u64,
            bytes: chunk,
            last: end == bytes.len(),
        };
        if !push(inner, talk, &piece.into()) {
            return false;
        }
        if end == bytes.len() {
            return true;
        }
        at = end;
    }
}

fn serve_clip(inner: &Arc<Inner>, talk: &Arc<Talk>, m: ClipWant) {
    if crate::clips::is_files(inner, m.clip) {
        let t = talk.clone();
        return serve_long(inner, talk, m.req, move |inner| {
            let real = crate::clips::copied_place(inner, m.clip, &m.path)?;
            send_file(inner, &t, m.req, &real, m.from, m.seen.as_ref())
        });
    }
    let bytes = crate::clips::bytes_of(inner, m.clip).filter(|_| m.path.names().is_empty());
    let Some(bytes) = bytes else {
        return refuse(talk, m.req, Fail::NotFound);
    };
    let (t, req, from, clip) = (talk.clone(), m.req, m.from, m.clip);
    serve_long(inner, talk, m.req, move |inner| {
        if from != 0 {
            return Err(Fail::Unable);
        }
        if pieces(inner, &t, req, &bytes) {
            crate::clips::served(inner, clip, t.peer());
        }
        Ok(())
    });
}

fn serve_file(inner: &Arc<Inner>, talk: &Arc<Talk>, m: ReadFile) {
    let t = talk.clone();
    serve_long(inner, talk, m.req, move |inner| {
        let path = place(inner, m.root, &m.path)?;
        let real = inner.host.file(&path).map_err(|_| Fail::NotFound)?;
        send_file(inner, &t, m.req, &real, m.from, m.seen.as_ref())
    });
}

/// When a file was changed, as devices tell each other.
pub(crate) fn changed_ms(meta: &fs::Metadata) -> u64 {
    let since = meta.modified().ok().and_then(|t| t.duration_since(UNIX_EPOCH).ok());
    since.map_or(0, |d| u64::try_from(d.as_millis()).unwrap_or(0))
}

/// A file as pieces, from where the asker has it already.
fn send_file(
    inner: &Inner,
    talk: &Arc<Talk>,
    req: Id,
    real: &Path,
    from: u64,
    seen: Option<&Seen>,
) -> Result<(), Fail> {
    let mut file = fs::File::open(real).map_err(|_| Fail::NotFound)?;
    let meta = file.metadata().map_err(|_| Fail::NotFound)?;
    if !meta.is_file() {
        return Err(Fail::NotFound);
    }
    let (size, changed_ms) = (meta.len(), changed_ms(&meta));
    if seen.is_some_and(|s| s.size != size || s.changed_ms != changed_ms) {
        return Err(Fail::Changed);
    }
    file.seek(io::SeekFrom::Start(from)).map_err(|_| Fail::Unable)?;
    let mut at = from;
    let mut buf = vec![0; PIECE_MAX];
    loop {
        let want = (size - at).min(PIECE_MAX as u64) as usize;
        file.read_exact(&mut buf[..want]).map_err(|_| Fail::Changed)?;
        let piece = Piece {
            req,
            size,
            changed_ms,
            at,
            bytes: Bytes::new(buf[..want].to_vec()).map_err(|_| Fail::Unable)?,
            last: at + want as u64 == size,
        };
        let last = piece.last;
        // A cancel or a lost right closes the request, and then nothing more goes out.
        if !push(inner, talk, &piece.into()) || last {
            return Ok(());
        }
        at += want as u64;
    }
}

// ---------------------------------------------------------------- focus

fn watched(inner: &Inner, talk: &Arc<Talk>, req: Id) {
    let (front, field) = {
        let mut state = inner.state();
        state.remote.watchers.push((talk.peer(), req));
        (state.remote.front.clone(), state.remote.field)
    };
    if let Some(front) = front {
        let _ = talk.send(&focus_now(req, &front));
    }
    if let Some(((kind, _), seq)) = field {
        // A device on 1.0 is refused this by the contract, and hears nothing.
        let _ = talk.send(&field_now(req, kind, seq));
    }
}

fn field_now(req: Id, kind: FieldKind, seq: u64) -> Message {
    let field = match kind {
        FieldKind::None => TextField::None,
        FieldKind::Text => TextField::Text,
        FieldKind::Password => TextField::Password,
    };
    FieldNow { req, field, seq }.into()
}

/// Look at what has the keyboard, and tell the watchers when it changed. Nothing is looked at unwatched.
pub(crate) fn look_at_field(inner: &Inner) {
    if inner.state().remote.watchers.is_empty() {
        return;
    }
    let Ok(now) = inner.host.field() else {
        return;
    };
    let (seq, watchers) = {
        let mut state = inner.state();
        let last = state.remote.field;
        if last.is_some_and(|(seen, _)| seen == now) {
            return;
        }
        let seq = last.map_or(0, |(_, seq)| seq) + 1;
        state.remote.field = Some((now, seq));
        (seq, state.remote.watchers.clone())
    };
    for (peer, req) in watchers {
        inner.tell(peer, field_now(req, now.0, seq));
    }
}

fn focus_now(req: Id, (app, title, full): &(String, String, bool)) -> Message {
    FocusNow {
        req,
        program: Line::tidy(app),
        title: Line::tidy(title),
        full_screen: *full,
    }
    .into()
}

/// The shell says which program is in front here.
pub(crate) fn front(inner: &Inner, app: &str, title: &str, full: bool) {
    let front = (app.to_owned(), title.to_owned(), full);
    let (watchers, other) = {
        let mut state = inner.state();
        // While a press is taken, our own window is in front: the phone keeps the earlier program.
        if let Some((_, _, held)) = &mut state.remote.listening {
            *held = Some(front);
            return;
        }
        // Another title alone is the same program.
        let other = state.remote.front.as_ref().is_some_and(|f| f.0 != front.0);
        state.remote.front = Some(front.clone());
        (state.remote.watchers.clone(), other)
    };
    if other {
        inner.state().remote.iflost.clear();
        // Alt stays down while the switcher picks a window, and a locked key through any number of programs: a key bar
        // shows what it holds and what is in front.
        drop_holds(inner, &crate::bar::watchers(inner));
    }
    for (peer, req) in watchers {
        inner.tell(peer, focus_now(req, &front));
    }
}

/// Watch their program in front, when they let us.
pub(crate) fn watch_focus(inner: &Inner, talk: &Arc<Talk>, you_may: Rights) {
    let has = inner
        .state()
        .remote
        .watching
        .iter()
        .any(|(t, _)| Arc::ptr_eq(t, talk));
    if you_may.has(Right::Focus) && !has {
        let req = Id(random());
        if talk.send(&FocusWatch { req }.into()).is_ok() {
            inner.state().remote.watching.push((talk.clone(), req));
        }
    } else if !you_may.has(Right::Focus) && has {
        inner
            .state()
            .remote
            .watching
            .retain(|(t, _)| !Arc::ptr_eq(t, talk));
    }
}

// ---------------------------------------------------------------- what we ask

/// Open a request over this device's conversation and remember what it is for.
fn ask(inner: &Inner, to: DeviceId, req: Id, m: Message, want: Want) -> bool {
    let Some(talk) = inner.talk_for(to, &m) else {
        return false;
    };
    // Remembered first: the answer may be quicker than we are.
    inner
        .state()
        .remote
        .wants
        .insert(req.0, (talk.clone(), want));
    let sent = talk.send(&m).is_ok();
    if !sent {
        inner.state().remote.wants.remove(&req.0);
    }
    sent
}

fn may_browse(inner: &Inner, to: DeviceId) -> Result<(), String> {
    let may = inner
        .state()
        .you_may
        .get(&to)
        .is_some_and(|r| r.has(Right::Browse));
    may.then_some(())
        .ok_or_else(|| "That device does not let this one look at its files.".to_owned())
}

/// Ask for the allowed folders, and go on from there.
fn need_roots(inner: &Inner, to: DeviceId, then: Then) -> Result<(), String> {
    let req = Id(random());
    ask(inner, to, req, RootsAsk { req }.into(), Want::Roots(then))
        .then_some(())
        .ok_or_else(|| "That device cannot be reached right now.".to_owned())
}

/// What is known now comes back at once; what is there comes as the event `browse`.
pub(crate) fn browse(inner: &Inner, to: DeviceId, path: &str) -> Result<Value, String> {
    may_browse(inner, to)?;
    let path = path.trim_matches('/').to_owned();
    let known = inner
        .state()
        .remote
        .listed
        .get(&(to, path.clone()))
        .cloned();
    if path.is_empty() {
        need_roots(inner, to, Then::Browse(String::new()))?;
    } else {
        ask_folder(inner, to, path.clone())?;
    }
    let pending = known.is_none();
    Ok(json!({"path": path, "items": known.unwrap_or_else(|| json!([])), "pending": pending}))
}

fn split(roots: &[(u32, String)], path: &str) -> Option<(u32, RelPath)> {
    let (top, rest) = path.split_once('/').unwrap_or((path, ""));
    let (root, _) = roots.iter().find(|(_, name)| name == top)?;
    Some((*root, RelPath::parse(rest).ok()?))
}

fn ask_folder(inner: &Inner, to: DeviceId, path: String) -> Result<(), String> {
    let roots = inner.state().remote.roots.get(&to).cloned();
    let Some(roots) = roots else {
        return need_roots(inner, to, Then::Browse(path));
    };
    let (root, rel) = split(&roots, &path).ok_or("That folder is not shared.")?;
    let req = Id(random());
    let m = FolderAsk {
        req,
        root,
        path: rel.clone(),
        skip: 0,
    };
    let want = Want::Folder {
        path,
        root,
        rel,
        items: Vec::new(),
    };
    ask(inner, to, req, m.into(), want)
        .then_some(())
        .ok_or_else(|| "That device cannot be reached right now.".to_owned())
}

pub(crate) fn just_now(inner: &Inner, to: DeviceId) -> Result<Value, String> {
    may_browse(inner, to)?;
    let known = inner.state().remote.fresh.get(&to).cloned();
    if inner.state().remote.roots.contains_key(&to) {
        ask_fresh(inner, to);
    } else {
        need_roots(inner, to, Then::Fresh)?;
    }
    Ok(known.unwrap_or_else(|| json!([])))
}

/// How large the list of programs may be on the wire.
const APPS_MAX: usize = 64_000;

/// The list of this computer's programs. Icons go first when there is no room for all.
pub(crate) fn programs(inner: &Inner) -> Result<Value, String> {
    let list = inner.host.programs()?;
    let mut room = APPS_MAX - 2;
    let items = list.iter().take(40).filter_map(|p| {
        let mut item = json!({"id": p.id, "name": p.name, "version": p.version, "front": p.front,
                              "site": p.site, "icon": crate::watch::base64(&p.icon)});
        if item.to_string().len() + 1 > room {
            item["icon"] = "".into();
        }
        room = room.checked_sub(item.to_string().len() + 1)?;
        Some(item)
    });
    Ok(Value::Array(items.collect()))
}

/// Ask an own device for its programs; they come as the event `apps`.
pub(crate) fn apps(inner: &Inner, to: DeviceId) -> Result<Value, String> {
    let req = Id(random());
    ask(inner, to, req, AppsAsk { req }.into(), Want::Apps)
        .then(|| json!({"pending": true}))
        .ok_or_else(|| "That device cannot tell its programs.".to_owned())
}

fn apps_of(inner: &Inner, peer: DeviceId, req: Id) -> Result<Message, Fail> {
    if !inner.peer(&peer).is_some_and(|p| p.rights.is_mine()) {
        return Err(Fail::NotAllowed);
    }
    let list = programs(inner).map_err(|_| Fail::Unable)?;
    let list = Private::new(list.to_string()).map_err(|_| Fail::Unable)?;
    Ok(Apps { req, list }.into())
}

fn apps_came(inner: &Inner, talk: &Arc<Talk>, m: &Apps) {
    let Some(Want::Apps) = take(inner, talk, m.req) else {
        return;
    };
    if let Ok(list @ Value::Array(_)) = serde_json::from_str(m.list.reveal()) {
        inner.emit("apps", json!({"to": hex(&talk.peer().0), "apps": list}));
    }
}

fn ask_fresh(inner: &Inner, to: DeviceId) {
    let req = Id(random());
    let m = FreshAsk {
        req,
        shelf: Shelf::Downloads,
    };
    ask(inner, to, req, m.into(), Want::Fresh);
}

pub(crate) fn want_clip(inner: &Inner, from: DeviceId, want: ClipWant) -> bool {
    let (req, clip) = (want.req, want.clip);
    let bytes = Vec::new();
    ask(inner, from, req, want.into(), Want::Clip { clip, bytes })
}

fn take(inner: &Inner, talk: &Arc<Talk>, req: Id) -> Option<Want> {
    let mut state = inner.state();
    let ours = state
        .remote
        .wants
        .get(&req.0)
        .is_some_and(|(t, _)| Arc::ptr_eq(t, talk));
    ours.then(|| state.remote.wants.remove(&req.0).map(|(_, w)| w))?
}

fn listing(inner: &Inner, peer: DeviceId, path: String, items: Vec<Value>) {
    let items = Value::Array(items);
    {
        let mut state = inner.state();
        if state.remote.listed.len() > 64 {
            state.remote.listed.clear();
        }
        state
            .remote
            .listed
            .insert((peer, path.clone()), items.clone());
    }
    inner.emit(
        "browse",
        json!({"to": hex(&peer.0), "path": path, "items": items}),
    );
}

fn item(path: &str, name: &str, dir: bool, size: u64, at: u64) -> Value {
    let path = if path.is_empty() {
        name.to_owned()
    } else {
        format!("{path}/{name}")
    };
    json!({"name": name, "dir": dir, "size": size, "at": at, "path": path})
}

fn roots_came(inner: &Arc<Inner>, talk: &Arc<Talk>, m: &Roots) {
    let Some(Want::Roots(then)) = take(inner, talk, m.req) else {
        return;
    };
    let peer = talk.peer();
    let roots: Vec<(u32, String)> = m
        .roots
        .as_slice()
        .iter()
        .map(|r| (r.root, r.name.as_str().to_owned()))
        .collect();
    inner.state().remote.roots.insert(peer, roots.clone());
    match then {
        Then::Browse(path) if path.is_empty() => {
            let items = roots.iter().map(|(_, n)| item("", n, true, 0, 0)).collect();
            listing(inner, peer, path, items);
        }
        Then::Browse(path) => {
            if let Err(why) = ask_folder(inner, peer, path) {
                inner.error(&why);
            }
        }
        Then::Fresh => ask_fresh(inner, peer),
        Then::Fetch(job, paths) => start_fetch(inner, peer, job, &paths),
    }
}

fn folder_came(inner: &Inner, talk: &Arc<Talk>, m: &Folder) {
    let (path, root, rel, mut items) = match take(inner, talk, m.req) {
        Some(Want::Folder {
            path,
            root,
            rel,
            items,
        }) => (path, root, rel, items),
        Some(_) => return,
        // Not one of the screen's: a folder being fetched.
        None => {
            let part = Fetching::Folder(talk.clone(), Box::new(m.clone()));
            let _ = inner.fetcher.send(part);
            return;
        }
    };
    let entries = m.entries.as_slice();
    items.extend(
        entries
            .iter()
            .map(|e| item(&path, e.name.as_str(), e.folder, e.size, e.changed_ms)),
    );
    if m.more && !entries.is_empty() && items.len() < ENTRIES_MAX {
        let req = Id(random());
        let skip = items.len() as u32;
        let next = FolderAsk {
            req,
            root,
            path: rel.clone(),
            skip,
        };
        let want = Want::Folder {
            path,
            root,
            rel,
            items,
        };
        ask(inner, talk.peer(), req, next.into(), want);
    } else {
        listing(inner, talk.peer(), path, items);
    }
}

fn fresh_came(inner: &Inner, talk: &Arc<Talk>, m: &FreshList) {
    let Some(Want::Fresh) = take(inner, talk, m.req) else {
        return;
    };
    let peer = talk.peer();
    let roots = inner
        .state()
        .remote
        .roots
        .get(&peer)
        .cloned()
        .unwrap_or_default();
    let items = m.items.as_slice().iter().filter_map(|f| {
        let (_, top) = roots.iter().find(|(r, _)| *r == f.root)?;
        let names: Vec<&str> = f.path.names().iter().map(Name::as_str).collect();
        let (name, folders) = names.split_last()?;
        let mut path = top.clone();
        for folder in folders {
            path = format!("{path}/{folder}");
        }
        Some(item(&path, name, false, f.size, f.changed_ms))
    });
    let items = Value::Array(items.collect());
    inner.state().remote.fresh.insert(peer, items.clone());
    inner.emit("just_now", json!({"to": hex(&peer.0), "items": items}));
}

fn failed(inner: &Inner, talk: &Arc<Talk>, req: Id, why: Fail) {
    match take(inner, talk, req) {
        Some(Want::Clip { clip, .. }) => {
            crate::clips::gave_up(inner, clip);
            inner.error("The clip could not be fetched.");
        }
        Some(_) => inner.error(match why {
            Fail::NotAllowed => "That device does not allow this.",
            Fail::NotFound => "It is not there any more.",
            _ => "That device could not answer.",
        }),
        // Not one of these: perhaps a file being fetched, or a watch on the program in front.
        None => {
            let _ = inner.fetcher.send(Fetching::Failed(req, why));
        }
    }
}

/// A conversation ended: what was asked over it will get no answer.
pub(crate) fn closed(inner: &Inner, talk: &Arc<Talk>) {
    crate::listen::closed(inner, talk);
    crate::filesfar::closed(inner, talk);
    crate::sound::closed(inner, talk);
    // Clips that were on their way over this conversation will not come.
    let mut clips = Vec::new();
    {
        let mut state = inner.state();
        let remote = &mut state.remote;
        remote.watching.retain(|(t, _)| !Arc::ptr_eq(t, talk));
        remote.wants.retain(|_, (t, want)| {
            let kept = !Arc::ptr_eq(t, talk);
            if let (false, Want::Clip { clip, .. }) = (kept, want) {
                clips.push(*clip);
            }
            kept
        });
        if !state.talks.iter().any(|t| t.peer() == talk.peer()) {
            state.remote.watchers.retain(|(p, _)| *p != talk.peer());
            state.remote.fine.remove(&talk.peer());
            state.you_may.remove(&talk.peer());
        }
    }
    let _ = inner.fetcher.send(Fetching::Closed(key_of(talk)));
    for clip in clips {
        crate::clips::gave_up(inner, clip);
    }
}

fn piece_came(inner: &Inner, talk: &Arc<Talk>, m: Piece) {
    let clip = {
        let mut state = inner.state();
        match state.remote.wants.get_mut(&m.req.0) {
            Some((t, Want::Clip { clip, bytes })) if Arc::ptr_eq(t, talk) => {
                let fits = m.at == bytes.len() as u64
                    && m.size <= crate::clips::FETCH_MAX
                    && m.at + m.bytes.as_slice().len() as u64 <= m.size;
                if fits {
                    bytes.extend_from_slice(m.bytes.as_slice());
                }
                let done = (m.last || !fits).then(|| (*clip, std::mem::take(bytes), fits));
                if done.is_some() {
                    state.remote.wants.remove(&m.req.0);
                }
                Some(done)
            }
            _ => None,
        }
    };
    match clip {
        Some(Some((clip, bytes, true))) => crate::clips::fetched(inner, clip, bytes),
        Some(_) => {}
        None => {
            let waiting = inner.fetch_waiting.fetch_add(1, Ordering::SeqCst) + 1;
            inner.fetch_full.store(waiting >= BEHIND, Ordering::SeqCst);
            let _ = inner
                .fetcher
                .send(Fetching::Piece(talk.clone(), Box::new(m)));
        }
    }
}

// ---------------------------------------------------------------- fetching files

/// Work for the thread that writes fetched files.
/// Where something is fetched from: a folder that device allows, or what was copied there.
#[derive(Clone, Copy, PartialEq, Eq)]
pub(crate) enum Source {
    Root(u32),
    Clip(Id),
}

pub(crate) enum Fetching {
    /// The engine ends.
    Stop,
    Start {
        job: String,
        from: DeviceId,
        /// Where, and whether it is known to be a file and no folder.
        files: Vec<(Source, RelPath, bool)>,
    },
    Piece(Arc<Talk>, Box<Piece>),
    Folder(Arc<Talk>, Box<Folder>),
    Failed(Id, Fail),
    Forget(DeviceId),
    Closed(usize),
    Cancel(String),
}

pub(crate) fn fetch(inner: &Inner, from: DeviceId, paths: Vec<String>) -> Result<String, String> {
    may_browse(inner, from)?;
    let job = hex(&random::<16>());
    if inner.state().remote.roots.contains_key(&from) {
        start_fetch(inner, from, job.clone(), &paths);
    } else {
        need_roots(inner, from, Then::Fetch(job.clone(), paths))?;
    }
    Ok(job)
}

/// Bring what was copied on another device.
pub(crate) fn fetch_copied(inner: &Inner, from: DeviceId, clip: Id, files: Vec<(RelPath, bool)>) {
    let files = files.into_iter().map(|(path, file)| (Source::Clip(clip), path, file)).collect();
    let _ = inner.fetcher.send(Fetching::Start { job: hex(&random::<16>()), from, files });
}

fn start_fetch(inner: &Inner, from: DeviceId, job: String, paths: &[String]) {
    let roots = inner
        .state()
        .remote
        .roots
        .get(&from)
        .cloned()
        .unwrap_or_default();
    let files: Vec<(Source, RelPath, bool)> = paths
        .iter()
        .filter_map(|p| split(&roots, p.trim_matches('/')))
        .filter(|(_, rel)| !rel.names().is_empty())
        .map(|(root, rel)| (Source::Root(root), rel, false))
        .collect();
    if files.len() < paths.len() {
        inner.error("Some of these cannot be fetched.");
    }
    let _ = inner.fetcher.send(Fetching::Start { job, from, files });
}

/// The deepest a fetched folder goes, and the most things one job takes on.
const DEPTH: usize = 32;
const QUEUE: usize = 100_000;

/// A file or a folder still to come.
struct Want1 {
    root: Source,
    path: RelPath,
    /// Where it goes under the receive folder. Empty: a thing chosen itself, which takes a free name there.
    under: Vec<String>,
    folder: bool,
    /// Known to be a file: if it is not there, it is gone.
    file: bool,
}

struct Incoming {
    job: String,
    from: DeviceId,
    /// They are what was copied there.
    clip: Option<Id>,
    left: VecDeque<Want1>,
    name: String,
    /// Bytes of the files already in place.
    before: u64,
    now: Option<Asking>,
    /// Something could not be had; the rest still comes.
    missed: bool,
    /// The things chosen themselves, where they lie now.
    placed: Vec<PathBuf>,
}

impl Incoming {
    /// Copied things are put on the clipboard here when all have come.
    fn over(&self, inner: &Inner, state: &str) {
        job_event(inner, self, state);
        if let Some(clip) = self.clip {
            let whole = state == "done";
            crate::clips::files_came(inner, clip, whole.then_some(&self.placed));
        }
    }
}

/// What is being asked for now.
struct Asking {
    what: Want1,
    req: Id,
    /// `None` after a cut: it is asked again, from where it stopped, when the device is back.
    talk: Option<Arc<Talk>>,
    reading: Option<Reading>,
    /// The entries of a folder, as far as they came.
    entries: Vec<(String, bool)>,
}

struct Reading {
    part: PathBuf,
    file: fs::File,
    at: u64,
    /// The file as the first piece showed it: size, and when it was changed.
    seen: Option<(u64, u64)>,
}

fn job_event(inner: &Inner, f: &Incoming, state: &str) {
    let reading = f.now.as_ref().and_then(|a| a.reading.as_ref());
    let (at, size) = reading.map_or((0, 0), |r| (r.at, r.seen.map_or(0, |s| s.0)));
    let mut said = json!({"job": f.job, "name": f.name, "done": f.before + at, "total": f.before + size,
                          "state": state, "dir": "in", "from": hex(&f.from.0)});
    if let Some(clip) = f.clip {
        said["clip"] = hex(&clip.0).into();
    }
    inner.emit("job", said);
}

/// Say what is being asked for, when there is a way. A new request each time.
fn send_ask(inner: &Inner, f: &mut Incoming) -> bool {
    let Some(a) = f.now.as_mut() else {
        return false;
    };
    let req = Id(random());
    let (root, path) = (a.what.root, a.what.path.clone());
    let skip = a.entries.len() as u32;
    let from = a.reading.as_ref().map_or(0, |r| r.at);
    let seen = a.reading.as_ref().and_then(|r| r.seen).filter(|_| from > 0);
    let seen = seen.map(|(size, changed_ms)| Seen { size, changed_ms });
    let m: Message = match (root, a.what.folder) {
        (Source::Root(root), true) => FolderAsk { req, root, path, skip }.into(),
        (Source::Root(root), false) => ReadFile { req, root, path, from, seen }.into(),
        (Source::Clip(clip), true) => ClipFolder { req, clip, path, skip }.into(),
        (Source::Clip(clip), false) => ClipWant { req, clip, path, from, seen }.into(),
    };
    let Some(talk) = inner.talk_for(f.from, &m) else {
        return false;
    };
    if talk.send(&m).is_err() {
        return false;
    }
    (a.req, a.talk) = (req, Some(talk));
    true
}

fn part_file(inner: &Inner) -> Option<(PathBuf, fs::File)> {
    let dir = lock(&inner.receive_dir).join(".portal-part");
    fs::create_dir_all(&dir).ok()?;
    let part = dir.join(format!("fetch-{}", hex(&random::<16>())));
    let file = fs::File::create_new(&part).ok()?;
    Some((part, file))
}

/// Ask for the next thing. False when the job is over.
fn next(inner: &Inner, f: &mut Incoming) -> bool {
    let Some(what) = f.left.pop_front() else {
        let state = if f.missed { "failed" } else { "done" };
        f.over(inner, state);
        return false;
    };
    if let Some(name) = what.path.names().last() {
        name.as_str().clone_into(&mut f.name);
    }
    let reading = if what.folder {
        None
    } else {
        let Some((part, file)) = part_file(inner) else {
            f.missed = true;
            f.over(inner, "failed");
            return false;
        };
        Some(Reading {
            part,
            file,
            at: 0,
            seen: None,
        })
    };
    f.now = Some(Asking {
        what,
        req: Id([0; 16]),
        talk: None,
        reading,
        entries: Vec::new(),
    });
    if !send_ask(inner, f) {
        job_event(inner, f, "waiting");
    }
    true
}

/// A name in `dir` that nothing has: the one wanted, or with a number. `make` must refuse an existing one.
fn free_name(
    dir: &Path,
    wanted: &str,
    make: impl Fn(&Path) -> io::Result<()>,
) -> io::Result<PathBuf> {
    let name = Name::tidy(wanted);
    let (stem, ext) = match name.as_str().rfind('.') {
        Some(i) if i > 0 => name.as_str().split_at(i),
        _ => (name.as_str(), ""),
    };
    for n in 1..1000 {
        let free = if n == 1 {
            name.as_str().to_owned()
        } else {
            format!("{stem} ({n}){ext}")
        };
        let to = dir.join(free);
        match make(&to) {
            Ok(()) => return Ok(to),
            Err(_) if to.exists() => {}
            Err(e) => return Err(e),
        }
    }
    Err(io::Error::other("no free name"))
}

/// Move a finished part to a free name, never over something else.
fn place_file(inner: &Inner, what: &Want1, r: &Reading) -> io::Result<PathBuf> {
    r.file.sync_data()?;
    let mut dir = lock(&inner.receive_dir).clone();
    let mut name = what
        .path
        .names()
        .last()
        .map(|n| n.as_str().to_owned())
        .unwrap_or_default();
    if let Some((last, folders)) = what.under.split_last() {
        dir.extend(folders);
        name.clone_from(last);
    }
    fs::create_dir_all(&dir)?;
    let to = free_name(&dir, &name, |p| fs::File::create_new(p).map(drop))?;
    // This replaces only the empty file just made.
    fs::rename(&r.part, &to)?;
    Ok(to)
}

/// What was asked for turned out to be a folder: make it here and ask what is in it.
fn open_folder(inner: &Inner, a: &mut Asking) -> bool {
    if let Some(r) = a.reading.take() {
        let _ = fs::remove_file(&r.part);
    }
    a.what.folder = true;
    let Some(name) = a.what.path.names().last() else {
        return false;
    };
    let mut dir = lock(&inner.receive_dir).clone();
    if a.what.under.is_empty() {
        if fs::create_dir_all(&dir).is_err() {
            return false;
        }
        let Ok(made) = free_name(&dir, name.as_str(), |p| fs::create_dir(p)) else {
            return false;
        };
        let Some(made) = made.file_name() else {
            return false;
        };
        a.what.under = vec![made.to_string_lossy().into_owned()];
        true
    } else {
        dir.extend(&a.what.under);
        fs::create_dir_all(&dir).is_ok()
    }
}

/// A part of a folder's list came. True when the job is over.
fn folder_part(inner: &Inner, f: &mut Incoming, m: &Folder) -> bool {
    let Some(a) = f.now.as_mut() else {
        return false;
    };
    let entries = m.entries.as_slice();
    a.entries.extend(
        entries
            .iter()
            .map(|e| (e.name.as_str().to_owned(), e.folder)),
    );
    if m.more && !entries.is_empty() && a.entries.len() < QUEUE {
        send_ask(inner, f);
        return false;
    }
    let what = &a.what;
    // An empty folder is a folder too.
    let mut here = lock(&inner.receive_dir).clone();
    here.extend(&what.under);
    f.missed |= fs::create_dir_all(here).is_err();
    let mut inside = Vec::new();
    // What was copied, when it is too much for the offer: each thing is as good as chosen itself.
    let chosen = what.path.names().is_empty();
    for (name, folder) in &a.entries {
        let mut names: Vec<&str> = what.path.names().iter().map(Name::as_str).collect();
        names.push(name);
        let path = RelPath::parse(&names.join("/"));
        match path {
            Ok(path) if names.len() <= DEPTH && f.left.len() + inside.len() < QUEUE => {
                let mut under = what.under.clone();
                if !chosen {
                    under.push(Name::tidy(name).as_str().to_owned());
                }
                inside.push(Want1 {
                    root: what.root,
                    path,
                    under,
                    folder: *folder && !chosen,
                    file: !*folder,
                });
            }
            _ => f.missed = true,
        }
    }
    // What a folder holds comes before what was chosen after it.
    for w in inside.into_iter().rev() {
        f.left.push_front(w);
    }
    f.now = None;
    !next(inner, f)
}

/// Give up on what is asked for now.
fn drop_asking(f: &mut Incoming) {
    if let Some(a) = f.now.take() {
        if let Some(talk) = a.talk {
            let _ = talk.send(&Cancel { req: a.req }.into());
        }
        if let Some(r) = a.reading {
            let _ = fs::remove_file(&r.part);
        }
    }
}

fn asked_by<'a>(jobs: &'a [Incoming], req: Id, talk: Option<&Arc<Talk>>) -> Option<(usize, &'a Asking)> {
    jobs.iter().enumerate().find_map(|(i, f)| {
        let a = f.now.as_ref()?;
        let over = a.talk.as_ref()?;
        (a.req == req && talk.is_none_or(|t| Arc::ptr_eq(over, t))).then_some((i, a))
    })
}

/// The thread that writes what is fetched, so that a slow disk never holds up a conversation.
pub(crate) fn write_fetched(inner: &Arc<Inner>, work: &mpsc::Receiver<Fetching>) {
    let mut jobs: Vec<Incoming> = Vec::new();
    // What a crash or an exit left half fetched cannot be taken up again.
    let left = lock(&inner.receive_dir).join(".portal-part");
    for file in fs::read_dir(left).into_iter().flatten().flatten() {
        if file.file_name().to_string_lossy().starts_with("fetch-") {
            let _ = fs::remove_file(file.path());
        }
    }
    let mut looked = Instant::now();
    loop {
        if looked.elapsed() >= Duration::from_millis(500) {
            looked = Instant::now();
            for f in &mut jobs {
                if f.now.as_ref().is_some_and(|a| a.talk.is_none()) && send_ask(inner, f) {
                    job_event(inner, f, "moving");
                }
            }
        }
        // With nothing being fetched there is nothing to look after until something is asked.
        let pause = if jobs.is_empty() { 3600_000 } else { 200 };
        let next_work = match work.recv_timeout(Duration::from_millis(pause)) {
            Ok(w) => w,
            Err(mpsc::RecvTimeoutError::Timeout) if !inner.stopping() => continue,
            Err(_) => break,
        };
        match next_work {
            Fetching::Stop => break,
            Fetching::Start { job, from, files } => {
                let clip = files.first().and_then(|f| match f.0 {
                    Source::Clip(id) => Some(id),
                    Source::Root(_) => None,
                });
                let left = files.into_iter().map(|(root, path, file)| Want1 {
                    root,
                    // All that was copied, asked as a folder.
                    folder: path.names().is_empty(),
                    path,
                    under: Vec::new(),
                    file,
                });
                let mut f = Incoming {
                    job,
                    from,
                    clip,
                    placed: Vec::new(),
                    left: left.collect(),
                    name: String::new(),
                    before: 0,
                    now: None,
                    missed: false,
                };
                if f.left.is_empty() {
                    job_event(inner, &f, "failed");
                } else if next(inner, &mut f) {
                    job_event(inner, &f, "waiting");
                    jobs.push(f);
                }
            }
            Fetching::Piece(talk, piece) => {
                let waiting = inner.fetch_waiting.fetch_sub(1, Ordering::SeqCst) - 1;
                inner.fetch_full.store(waiting >= BEHIND, Ordering::SeqCst);
                let Some((i, _)) = asked_by(&jobs, piece.req, Some(&talk)) else {
                    continue;
                };
                let f = &mut jobs[i];
                let Some(a) = f.now.as_mut() else { continue };
                let Some(r) = a.reading.as_mut() else {
                    continue;
                };
                r.seen = Some((piece.size, piece.changed_ms));
                let ok = piece.at == r.at && r.file.write_all(piece.bytes.as_slice()).is_ok();
                if !ok {
                    drop_asking(f);
                    f.missed = true;
                    if !next(inner, f) {
                        jobs.remove(i);
                    }
                    continue;
                }
                let before = r.at / (1 << 20);
                r.at += piece.bytes.as_slice().len() as u64;
                if !piece.last {
                    if r.at / (1 << 20) != before {
                        job_event(inner, f, "moving");
                    }
                    continue;
                }
                let at = r.at;
                match place_file(inner, &a.what, r) {
                    Ok(to) if a.what.under.is_empty() => f.placed.push(to),
                    Ok(_) => {}
                    Err(_) => {
                        let _ = fs::remove_file(&r.part);
                        f.missed = true;
                    }
                }
                f.before += at;
                f.now = None;
                if !next(inner, f) {
                    jobs.remove(i);
                }
            }
            Fetching::Folder(talk, m) => {
                let found = asked_by(&jobs, m.req, Some(&talk)).filter(|(_, a)| a.what.folder);
                if let Some((i, _)) = found
                    && folder_part(inner, &mut jobs[i], &m)
                {
                    jobs.remove(i);
                }
            }
            Fetching::Failed(req, why) => {
                let Some((i, _)) = asked_by(&jobs, req, None) else {
                    continue;
                };
                let f = &mut jobs[i];
                let Some(a) = f.now.as_mut() else { continue };
                let empty = a.reading.as_ref().is_some_and(|r| r.at == 0);
                let changed = why == Fail::Changed && a.reading.as_ref().is_some_and(|r| r.at > 0);
                // Not a file: perhaps a folder. A file that changed is begun again.
                if why == Fail::NotFound && !a.what.folder && !a.what.file && empty && open_folder(inner, a) {
                    f.placed.push(lock(&inner.receive_dir).join(&a.what.under[0]));
                    send_ask(inner, f);
                } else if changed && let Some(r) = a.reading.as_mut() {
                    if r.file.set_len(0).and_then(|()| r.file.rewind()).is_ok() {
                        (r.at, r.seen) = (0, None);
                        send_ask(inner, f);
                    }
                } else {
                    a.talk = None;
                    drop_asking(f);
                    f.missed = true;
                    if !next(inner, f) {
                        jobs.remove(i);
                    }
                }
            }
            Fetching::Closed(talk) => {
                for f in &mut jobs {
                    let cut = f.now.as_ref().and_then(|a| a.talk.as_ref());
                    if cut.is_some_and(|t| key_of(t) == talk) {
                        if let Some(a) = f.now.as_mut() {
                            a.talk = None;
                        }
                        job_event(inner, f, "waiting");
                    }
                }
            }
            Fetching::Forget(device) => jobs.retain_mut(|f| {
                if f.from != device {
                    return true;
                }
                f.over(inner, "failed");
                drop_asking(f);
                false
            }),
            Fetching::Cancel(job) => jobs.retain_mut(|f| {
                if f.job != job {
                    return true;
                }
                f.over(inner, "failed");
                drop_asking(f);
                false
            }),
        }
    }
    for f in &mut jobs {
        drop_asking(f);
    }
}
