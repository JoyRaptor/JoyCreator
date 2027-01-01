//! The live screen, both ways: serving ours to a watcher, and watching another's.

use std::{
    collections::{HashMap, VecDeque},
    sync::{Arc, Mutex},
    thread,
    time::{Duration, Instant},
};

use joyportal_contract::{
    DeviceId, Id, Kind, Lane, Message, Right,
    engine::Route,
    messages::{
        Cancel, DeviceKind, Fail, Failed, KeyAsk, Picture, PictureGot, PointerAt, PointerIs, PointerLook, PointerShape,
        PointerTo, SLICE_MAX, ScreenShape, Screens, ScreensAsk, VideoCodec, WatchAsk, WatchWishes, Watching,
    },
    wire::{Bytes, List},
};
use joyportal_link::{LinkError, SendError, Talk, lock};
use joyportal_screen::{PointerNews, ScreenSource, pace::Pacer, source::pixel};
use serde_json::{Value, json};

use crate::{
    VideoFormat, VideoPicture,
    core::{Inner, hex, random, unhex},
};

/// A second watch from the same device replaces its first; this many devices at once.
const WATCHED_MAX: usize = 2;

/// What the thread that serves a watch is told.
#[derive(Default)]
struct Told {
    /// End it; `false`: without a word back, because they ended it or are gone.
    stop: Option<bool>,
    /// The owner of this computer ended it here: nothing is locked, they are sitting at it.
    ended_here: bool,
    wishes: Option<(bool, bool)>,
    key: bool,
    got: Vec<(u32, Instant)>,
}

struct Serving {
    peer: DeviceId,
    /// Both ends are phones, see [`both_phones`].
    phones: bool,
    talk: Arc<Talk>,
    told: Arc<Mutex<Told>>,
}

/// A watch of ours.
struct View {
    to: DeviceId,
    phones: bool,
    talk: Arc<Talk>,
    screen: u8,
    /// Width and height, once `Watching` came.
    size: Option<(u32, u32)>,
    /// Which pointer the next shape is.
    look: Option<PointerLook>,
    /// The picture being put together: number, time, key, whole length, bytes so far.
    part: Option<(u32, u64, bool, u32, Vec<u8>)>,
}

#[derive(Default)]
pub(crate) struct Watches {
    serving: HashMap<[u8; 16], Serving>,
    views: HashMap<[u8; 16], View>,
    /// Questions about screens: who was asked.
    asks: HashMap<[u8; 16], Arc<Talk>>,
    /// The arrangements last heard.
    screens: HashMap<DeviceId, Value>,
}

pub(crate) fn base64(bytes: &[u8]) -> String {
    const ABC: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    let mut out = String::with_capacity(bytes.len().div_ceil(3) * 4);
    for c in bytes.chunks(3) {
        let n = c
            .iter()
            .enumerate()
            .fold(0u32, |n, (i, b)| n | u32::from(*b) << (16 - 8 * i));
        for i in 0..4 {
            out.push(if i <= c.len() {
                ABC[(n >> (18 - 6 * i) & 63) as usize] as char
            } else {
                '='
            });
        }
    }
    out
}

/// 0 to 1 as the contract's "Position".
pub(crate) fn position(v: f64) -> u32 {
    (v.clamp(0.0, 1.0) * 4_294_967_296.0).min(f64::from(u32::MAX)) as u32
}

pub(crate) fn part_of_one(v: u32) -> f64 {
    f64::from(v) / 4_294_967_296.0
}

/// A phone never shows its screen to a phone while it looks at a phone itself. Otherwise two of them, or a ring of
/// them, would show each other without end, and one tap would go round and round.
fn both_phones(inner: &Inner, peer: &DeviceId) -> bool {
    inner.card.device == DeviceKind::Android
        && inner.peer(peer).is_some_and(|p| p.device == DeviceKind::Android)
}

// ---------------------------------------------------------------- serving ours

/// Where `PointerTo` lands, in desktop pixels.
pub(crate) fn point_to(inner: &Inner, m: &PointerTo) {
    let Some(source) = inner.host.screens() else {
        return;
    };
    if let Some(s) = source.screens().into_iter().find(|s| s.screen == m.screen) {
        let x = s.x + pixel(m.x, s.width) as i32;
        let y = s.y + pixel(m.y, s.height) as i32;
        let _ = inner.host.pointer_to(x, y);
    }
}

pub(crate) fn screens_asked(inner: &Inner, talk: &Arc<Talk>, m: &ScreensAsk) {
    let shapes: Vec<ScreenShape> = inner
        .host
        .screens()
        .map(|s| s.screens())
        .unwrap_or_default()
        .into_iter()
        .take(16)
        .map(|s| ScreenShape {
            screen: s.screen,
            x: s.x,
            y: s.y,
            width: s.width,
            height: s.height,
        })
        .collect();
    let answer: Message = match List::new(shapes) {
        Ok(screens) if !screens.as_slice().is_empty() => Screens {
            req: m.req,
            screens,
        }
        .into(),
        _ => Failed {
            req: m.req,
            why: Fail::Unable,
        }
        .into(),
    };
    let _ = talk.send(&answer);
}

fn fail(talk: &Talk, req: Id, why: Fail) {
    let _ = talk.send(&Failed { req, why }.into());
}

pub(crate) fn asked(inner: &Arc<Inner>, talk: &Arc<Talk>, m: &WatchAsk) {
    let Some(source) = inner.host.screens() else {
        return fail(talk, m.req, Fail::Unable);
    };
    let peer = talk.peer();
    let phones = both_phones(inner, &peer);
    let told = Arc::new(Mutex::new(Told::default()));
    {
        let mut watch = lock(&inner.watch);
        if phones && watch.views.values().any(|v| v.phones) {
            drop(watch);
            return fail(talk, m.req, Fail::Busy);
        }
        for s in watch.serving.values().filter(|s| s.peer == peer) {
            lock(&s.told).stop = Some(true);
        }
        let others = watch.serving.values().filter(|s| s.peer != peer).count();
        if others >= WATCHED_MAX {
            drop(watch);
            return fail(talk, m.req, Fail::Busy);
        }
        let serving = Serving {
            peer,
            phones,
            talk: talk.clone(),
            told: told.clone(),
        };
        watch.serving.insert(m.req.0, serving);
    }
    let (me, talk2, ask) = (inner.clone(), talk.clone(), m.clone());
    let started = inner.spawn("portal-screen", move || {
        serve(&me, &talk2, &ask, source.as_ref(), &told);
        lock(&me.watch).serving.remove(&ask.req.0);
    });
    if !started {
        lock(&inner.watch).serving.remove(&m.req.0);
        fail(talk, m.req, Fail::Busy);
    }
}

fn watched_event(inner: &Inner, peer: DeviceId, on: bool, hidden: bool) {
    let peer_ = inner.peer(&peer);
    let own = peer_.as_ref().is_some_and(|p| p.rights.is_mine());
    let name = peer_.map(|p| p.name.as_str().to_owned());
    inner.emit(
        "watched",
        json!({"from": hex(&peer.0), "name": name, "own": own, "on": on, "hidden": hidden}),
    );
}

/// How long after a sign-in the screen may still refuse.
const AFTER_LOCK: Duration = Duration::from_secs(4);

fn serve(
    inner: &Arc<Inner>,
    talk: &Arc<Talk>,
    ask: &WatchAsk,
    source: &dyn ScreenSource,
    told: &Mutex<Told>,
) {
    let req = ask.req;
    let fps = u32::from(ask.max_fps);
    let start = if talk.link().route() == Route::Direct {
        6_000_000
    } else {
        2_500_000
    };
    let peer = talk.peer();
    let mut locked_at: Option<Instant> = None;
    let mut live = loop {
        let why = match source.open(ask.screen, ask.max_width, fps, start) {
            Ok(live) => break live,
            Err(why) => why,
        };
        if why == joyportal_screen::SAID_NO {
            return fail(talk, req, Fail::NotAllowed);
        }
        // Locked: Windows gives no picture now. The device hears that it is locked by itself (`lockfar`), and the
        // picture comes once somebody signs in; right after that it may still take a moment.
        if inner.host.screen_locked() == Some(true) {
            locked_at = Some(Instant::now());
        }
        if locked_at.is_none_or(|at| at.elapsed() > AFTER_LOCK) {
            inner.error(&why);
            return fail(talk, req, Fail::Unable);
        }
        thread::sleep(Duration::from_millis(300));
        let (stop, ended_here) = {
            let t = lock(told);
            (t.stop, t.ended_here)
        };
        if inner.stopping() || !inner.talks(peer).iter().any(|t| Arc::ptr_eq(t, talk)) {
            return;
        }
        if ended_here || stop == Some(true) {
            return fail(talk, req, Fail::Stopped);
        }
        if stop.is_some() {
            return;
        }
    };
    watched_event(inner, peer, true, false);
    live.request_key();
    let epoch = Instant::now();
    let micros = |at: Instant| at.duration_since(epoch).as_micros() as u64;
    let mut pacer = Pacer::new(start, fps);
    let gap = Duration::from_micros(1_000_000 / u64::from(fps));
    let mut next = epoch;
    let mut out: VecDeque<Message> = VecDeque::new();
    let mut said_size = None;
    let mut seq = 0u32;
    let mut pointer: Option<PointerNews> = None;
    let mut shape: Option<Message> = None;
    let (mut hidden, mut lock_after) = (false, false);
    // Why it ends; `None`: they ended it, or the connection did.
    let mut why = None;
    loop {
        if inner.stopping() || !inner.talks(peer).iter().any(|t| Arc::ptr_eq(t, talk)) {
            break;
        }
        let (stop, wishes, key, got) = {
            let mut t = lock(told);
            (
                t.stop,
                t.wishes.take(),
                std::mem::take(&mut t.key),
                std::mem::take(&mut t.got),
            )
        };
        if lock(told).ended_here {
            lock_after = false;
            why = Some(Fail::Stopped);
            break;
        }
        if let Some(say) = stop {
            why = say.then_some(Fail::Stopped);
            break;
        }
        for (n, at) in got {
            pacer.got(n, micros(at));
        }
        if key {
            live.request_key();
        }
        if let Some((hide, lock_wish)) = wishes {
            lock_after = lock_wish;
            if hide != hidden {
                match live.hide(hide) {
                    Ok(()) => {
                        hidden = hide;
                        watched_event(inner, peer, true, hidden);
                    }
                    Err(e) => inner.error(&e),
                }
            }
        }
        if live.taken_back() {
            // Whoever took it back is sitting there.
            lock_after = false;
            why = Some(Fail::Stopped);
            break;
        }
        while let Some(m) = out.front() {
            match talk.send(m) {
                Ok(()) => {
                    out.pop_front();
                }
                Err(SendError::Link(LinkError::Full)) => break,
                // The right went, or the connection did.
                Err(_) => {
                    out.clear();
                    lock(told).stop = Some(false);
                }
            }
        }
        if let Some(m) = &shape
            && talk.send(m).is_ok()
        {
            shape = None;
        }
        // Only the newest place, and only when the input lane is idle.
        if talk.link().room(Lane::Input) + 200 >= portal_net::INPUT_ROOM
            && let Some(p) = pointer.take()
        {
            let at = PointerAt {
                req,
                x: p.x,
                y: p.y,
                visible: p.visible,
            };
            let _ = talk.send(&at.into());
        }
        let picture = out.is_empty() && pacer.may_send() && Instant::now() >= next;
        let step = match live.step(if picture { 8 } else { 0 }, picture) {
            Ok(step) => step,
            Err(e) => {
                // A lock, a UAC screen or a change of mode: try again.
                if said_size.is_none() {
                    inner.error(&format!("The screen cannot be captured: {e}"));
                }
                thread::sleep(Duration::from_millis(200));
                continue;
            }
        };
        if let Some(mut news) = step.pointer {
            if let Some(i) = news.image.take()
                && let Ok(rgba) = Bytes::new(i.rgba)
            {
                // Only a hint: a full lane may lose it, and then the page knows the picture alone.
                if talk.knows(Kind::PointerIs) {
                    let _ = talk.send(&PointerIs { req, look: look_of(news.look) }.into());
                }
                shape = Some(
                    PointerShape {
                        req,
                        width: i.width,
                        height: i.height,
                        hot_x: i.hot_x,
                        hot_y: i.hot_y,
                        rgba,
                    }
                    .into(),
                );
            }
            pointer = Some(news);
        }
        for frame in step.frames {
            let size = live.size();
            if said_size != Some(size) {
                said_size = Some(size);
                let mut headers = live.headers();
                if headers.len() > 1024 {
                    headers.clear();
                }
                let Ok(config) = Bytes::new(headers) else {
                    continue;
                };
                out.push_back(
                    Watching {
                        req,
                        screen: ask.screen,
                        codec: VideoCodec::H264,
                        width: size.0,
                        height: size.1,
                        config,
                    }
                    .into(),
                );
            }
            seq = seq.wrapping_add(1);
            let whole = frame.data.len();
            for (i, slice) in frame.data.chunks(SLICE_MAX).enumerate() {
                let Ok(bytes) = Bytes::new(slice.to_vec()) else {
                    continue;
                };
                out.push_back(
                    Picture {
                        req,
                        seq,
                        time_us: frame.capture_us,
                        key: frame.key,
                        size: whole as u32,
                        at: (i * SLICE_MAX) as u32,
                        bytes,
                    }
                    .into(),
                );
            }
            pacer.sent(seq, whole, micros(Instant::now()));
            next = Instant::now() + gap.saturating_sub(Duration::from_millis(2));
        }
        live.set_bitrate(pacer.bitrate());
        if !picture {
            thread::sleep(Duration::from_millis(2));
        }
    }
    if hidden {
        let _ = live.hide(false);
    }
    drop(live);
    if let Some(why) = why {
        fail(talk, req, why);
    }
    if lock_after {
        source.lock();
    }
    watched_event(inner, peer, false, false);
}

/// The watched computer's own "Stop": every watch of this device, or all of them. Nothing else changes.
pub(crate) fn end_here(inner: &Inner, from: Option<DeviceId>) {
    for s in lock(&inner.watch).serving.values() {
        if from.is_none_or(|from| s.peer == from) {
            lock(&s.told).ended_here = true;
        }
    }
}

pub(crate) fn got(inner: &Inner, m: &PictureGot) {
    if let Some(s) = lock(&inner.watch).serving.get(&m.req.0) {
        lock(&s.told).got.push((m.seq, Instant::now()));
    }
}

pub(crate) fn key_asked(inner: &Inner, m: &KeyAsk) {
    if let Some(s) = lock(&inner.watch).serving.get(&m.req.0) {
        lock(&s.told).key = true;
    }
}

pub(crate) fn wished(inner: &Inner, m: &WatchWishes) {
    if let Some(s) = lock(&inner.watch).serving.get(&m.req.0) {
        lock(&s.told).wishes = Some((m.hide, m.lock_after));
    }
}

/// They no longer want it.
pub(crate) fn cancelled(inner: &Inner, talk: &Arc<Talk>, req: Id) {
    if let Some(s) = lock(&inner.watch).serving.get(&req.0)
        && Arc::ptr_eq(&s.talk, talk)
    {
        lock(&s.told).stop = Some(false);
    }
}

/// The right to see went: the contract's machinery has said `Failed` already.
pub(crate) fn lost(inner: &Inner, peer: DeviceId) {
    for s in lock(&inner.watch).serving.values() {
        if s.peer == peer {
            lock(&s.told).stop = Some(false);
        }
    }
}

// ---------------------------------------------------------------- watching theirs

fn view_event(watch: &str, to: DeviceId, state: &str, extra: Value) -> Value {
    let mut data = json!({"watch": watch, "to": hex(&to.0), "state": state});
    if let (Some(data), Some(extra)) = (data.as_object_mut(), extra.as_object()) {
        data.extend(extra.clone());
    }
    data
}

/// A watch of ours is over.
fn over(inner: &Inner, req: [u8; 16], why: &str) {
    let Some(view) = lock(&inner.watch).views.remove(&req) else {
        return;
    };
    let name = hex(&req);
    let sink = lock(&inner.sink).clone();
    if let Some(sink) = sink {
        sink.ended(&name);
    }
    inner.emit(
        "watch",
        view_event(&name, view.to, "ended", json!({ "why": why })),
    );
    crate::lockfar::unwatched(inner, view.to);
}

/// The watches of one device's screen: each one's name for the decoder, its question, its conversation and its
/// picture size once known. For the lock screen from afar, whose picture is shown in their place.
pub(crate) fn views_to(inner: &Inner, to: DeviceId) -> Vec<(String, Id, Arc<Talk>, Option<(u32, u32)>)> {
    let watch = lock(&inner.watch);
    let views = watch.views.iter().filter(|(_, v)| v.to == to && !v.phones);
    views.map(|(req, v)| (hex(req), Id(*req), v.talk.clone(), v.size)).collect()
}

fn may_see(inner: &Inner, to: DeviceId) -> Result<(), String> {
    let may = inner
        .state()
        .you_may
        .get(&to)
        .is_some_and(|r| r.has(Right::Screen));
    may.then_some(()).ok_or_else(|| {
        "That device does not let this one see its screen, or Joy Portal there needs an update."
            .to_owned()
    })
}

pub(crate) struct Wanted {
    pub screen: u8,
    pub width: u32,
    pub fps: u8,
    pub hide: bool,
    pub lock: bool,
}

pub(crate) fn watch(inner: &Inner, to: DeviceId, w: &Wanted) -> Result<Value, String> {
    may_see(inner, to)?;
    let req = Id(random());
    let ask = Message::from(WatchAsk {
        req,
        screen: w.screen,
        max_width: w.width.max(64),
        max_fps: w.fps.clamp(1, 120),
    });
    let gone = || "That device cannot be reached right now.".to_owned();
    let talk = inner.talk_for(to, &ask).ok_or_else(gone)?;
    let phones = both_phones(inner, &to);
    let view = View {
        to,
        phones,
        talk: talk.clone(),
        screen: w.screen,
        size: None,
        look: None,
        part: None,
    };
    {
        let mut watch = lock(&inner.watch);
        if phones && let Some(s) = watch.serving.values().find(|s| s.phones) {
            let who = s.peer;
            drop(watch);
            let name = inner.peer(&who).map_or_else(|| "Another phone".to_owned(), |p| p.name.as_str().to_owned());
            return Err(format!(
                "{name} is looking at this screen right now. Close that there first: two phones cannot show each other."
            ));
        }
        // Remembered first: the answer may be quicker than we are.
        watch.views.insert(req.0, view);
    }
    if talk.send(&ask).is_err() {
        lock(&inner.watch).views.remove(&req.0);
        return Err(gone());
    }
    if w.hide || w.lock {
        let wishes = WatchWishes {
            req,
            hide: w.hide,
            lock_after: w.lock,
        };
        let _ = talk.send(&wishes.into());
    }
    let name = hex(&req.0);
    inner.emit(
        "watch",
        view_event(&name, to, "asking", json!({"screen": w.screen})),
    );
    Ok(json!({ "watch": name }))
}

/// Send something about a watch of ours.
fn about(inner: &Inner, watch: &str, m: impl FnOnce(Id) -> Message) -> Result<Value, String> {
    let ended = || "That screen is not being watched.".to_owned();
    let req = unhex::<16>(watch).ok_or_else(ended)?;
    let talk = lock(&inner.watch)
        .views
        .get(&req)
        .map(|v| v.talk.clone())
        .ok_or_else(ended)?;
    talk.send(&m(Id(req)))
        .map_err(|_| "That device cannot be reached right now.")?;
    Ok(json!({}))
}

pub(crate) fn stop(inner: &Inner, watch: &str) -> Result<Value, String> {
    let done = about(inner, watch, |req| Cancel { req }.into());
    if let Some(req) = unhex::<16>(watch) {
        over(inner, req, "stopped");
    }
    Ok(done.unwrap_or_else(|_| json!({})))
}

pub(crate) fn want_key(inner: &Inner, watch: &str) -> Result<Value, String> {
    about(inner, watch, |req| KeyAsk { req }.into())
}

pub(crate) fn wish(inner: &Inner, watch: &str, hide: bool, lock: bool) -> Result<Value, String> {
    about(inner, watch, |req| {
        WatchWishes {
            req,
            hide,
            lock_after: lock,
        }
        .into()
    })
}

/// What is known of a device's screens comes back at once; the fresh list follows as the event `screens`.
pub(crate) fn known_screens(inner: &Inner, to: DeviceId) -> Option<Value> {
    lock(&inner.watch).screens.get(&to).cloned()
}

pub(crate) fn screens(inner: &Inner, to: DeviceId) -> Result<Value, String> {
    let req = Id(random());
    let ask = Message::from(ScreensAsk { req });
    let known = ask_screens(inner, to, req, &ask)?;
    Ok(json!({"screens": known.unwrap_or_else(|| json!([]))}))
}

/// Ask anew, and give what was heard last.
pub(crate) fn ask_screens(
    inner: &Inner,
    to: DeviceId,
    req: Id,
    ask: &Message,
) -> Result<Option<Value>, String> {
    let gone = || "That device cannot be reached right now.".to_owned();
    let talk = inner.talk_for(to, ask).ok_or_else(gone)?;
    let known = {
        let mut watch = lock(&inner.watch);
        if watch.asks.len() > 32 {
            watch.asks.clear();
        }
        watch.asks.insert(req.0, talk.clone());
        watch.screens.get(&to).cloned()
    };
    talk.send(ask).map_err(|_| gone())?;
    Ok(known)
}

pub(crate) fn screens_came(inner: &Inner, talk: &Arc<Talk>, m: &Screens) {
    let to = talk.peer();
    let list: Vec<Value> = m
        .screens
        .as_slice()
        .iter()
        .map(|s| {
            json!({"screen": s.screen, "x": s.x, "y": s.y, "width": s.width, "height": s.height})
        })
        .collect();
    let list = Value::Array(list);
    {
        let mut watch = lock(&inner.watch);
        if watch.asks.remove(&m.req.0).is_none() {
            return;
        }
        watch.screens.insert(to, list.clone());
    }
    inner.emit("screens", json!({"to": hex(&to.0), "screens": list}));
}

pub(crate) fn watching(inner: &Inner, m: &Watching) {
    let (to, screen) = {
        let mut watch = lock(&inner.watch);
        let Some(v) = watch.views.get_mut(&m.req.0) else {
            return;
        };
        v.size = Some((m.width, m.height));
        v.part = None;
        (v.to, v.screen)
    };
    let name = hex(&m.req.0);
    let sink = lock(&inner.sink).clone();
    if let Some(sink) = sink {
        sink.started(
            &name,
            &VideoFormat {
                width: m.width,
                height: m.height,
                config: m.config.as_slice(),
            },
        );
    }
    let extra = json!({"screen": screen, "width": m.width, "height": m.height});
    inner.emit("watch", view_event(&name, to, "started", extra));
}

pub(crate) fn picture(inner: &Inner, talk: &Arc<Talk>, m: &Picture) {
    let (whole, broken, to) = {
        let mut watch = lock(&inner.watch);
        let Some(v) = watch.views.get_mut(&m.req.0) else {
            return;
        };
        let to = v.to;
        if m.at == 0 {
            v.part = Some((
                m.seq,
                m.time_us,
                m.key,
                m.size,
                Vec::with_capacity(m.size as usize),
            ));
        }
        match &mut v.part {
            Some((seq, _, _, size, data))
                if *seq == m.seq && *size == m.size && data.len() == m.at as usize =>
            {
                data.extend_from_slice(m.bytes.as_slice());
                let done = data.len() == m.size as usize;
                (done.then(|| v.part.take()).flatten(), false, to)
            }
            _ => (None, v.part.take().is_some(), to),
        }
    };
    if broken {
        let _ = talk.send(&KeyAsk { req: m.req }.into());
    }
    let Some((seq, time_us, key, _, data)) = whole else {
        return;
    };
    // First say it is here: the link is what is being judged, not the decoder.
    let _ = talk.send(&PictureGot { req: m.req, seq }.into());
    // While this device sits at that computer's lock screen, its decoder is given that picture and no other.
    if crate::lockfar::sits(inner, to) {
        return;
    }
    let sink = lock(&inner.sink).clone();
    if let Some(sink) = sink {
        sink.picture(
            &hex(&m.req.0),
            &VideoPicture {
                seq,
                time_us,
                key,
                data: &data,
            },
        );
    }
}

pub(crate) fn pointer_at(inner: &Inner, m: &PointerAt) {
    if lock(&inner.watch).views.contains_key(&m.req.0) {
        inner.emit(
            "cursor",
            json!({"watch": hex(&m.req.0), "x": part_of_one(m.x), "y": part_of_one(m.y),
                   "visible": m.visible}),
        );
    }
}

pub(crate) fn pointer_is(inner: &Inner, m: &PointerIs) {
    if let Some(v) = lock(&inner.watch).views.get_mut(&m.req.0) {
        v.look = Some(m.look);
    }
}

fn look_of(look: joyportal_screen::PointerLook) -> PointerLook {
    use joyportal_screen::PointerLook as Seen;
    match look {
        Seen::Own => PointerLook::Own,
        Seen::Arrow => PointerLook::Arrow,
        Seen::Text => PointerLook::Text,
        Seen::Link => PointerLook::Link,
        Seen::Busy => PointerLook::Busy,
        Seen::Move => PointerLook::Move,
        Seen::EastWest => PointerLook::EastWest,
        Seen::NorthSouth => PointerLook::NorthSouth,
        Seen::Falling => PointerLook::Falling,
        Seen::Rising => PointerLook::Rising,
        Seen::Cross => PointerLook::Cross,
        Seen::No => PointerLook::No,
    }
}

/// As the page reads it.
fn look_word(look: PointerLook) -> &'static str {
    match look {
        PointerLook::Own => "",
        PointerLook::Arrow => "arrow",
        PointerLook::Text => "text",
        PointerLook::Link => "link",
        PointerLook::Busy => "busy",
        PointerLook::Move => "move",
        PointerLook::EastWest => "ew",
        PointerLook::NorthSouth => "ns",
        PointerLook::Falling => "nwse",
        PointerLook::Rising => "nesw",
        PointerLook::Cross => "cross",
        PointerLook::No => "no",
    }
}

/// A pointer that is dark all over would be lost on a dark screen: it comes back white with a dark edge, one pixel
/// larger on each side. That is a black one, and one that turns what is under it around, which arrives as black.
/// `None` when it has something light of its own, or nothing solid.
fn lit(w: usize, h: usize, rgba: &[u8]) -> Option<Vec<u8>> {
    if w == 0 || h == 0 || rgba.len() != w * h * 4 {
        return None;
    }
    let solid = |p: &[u8]| p[3] >= 128;
    let mut any = false;
    for p in rgba.chunks_exact(4).filter(|p| solid(p)) {
        if p[..3].iter().any(|c| *c > 90) {
            return None;
        }
        any = true;
    }
    if !any {
        return None;
    }
    let at = |x: usize, y: usize| (x < w && y < h).then(|| &rgba[(y * w + x) * 4..][..4]);
    let mut out = Vec::with_capacity((w + 2) * (h + 2) * 4);
    for y in 0..h + 2 {
        for x in 0..w + 2 {
            // One less than nought is far outside, so `at` finds nothing there.
            let own = at(x.wrapping_sub(1), y.wrapping_sub(1));
            if let Some(p) = own.filter(|p| solid(p)) {
                out.extend_from_slice(&[255, 255, 255, p[3]]);
                continue;
            }
            let mut dark = own.map_or(0, |p| p[3]);
            for near in 0..9 {
                let (nx, ny) = ((x + near % 3).wrapping_sub(2), (y + near / 3).wrapping_sub(2));
                if let Some(p) = at(nx, ny).filter(|p| solid(p)) {
                    dark = dark.max(p[3]);
                }
            }
            out.extend_from_slice(&[0, 0, 0, dark]);
        }
    }
    Some(out)
}

pub(crate) fn pointer_shape(inner: &Inner, m: &PointerShape) {
    let look = lock(&inner.watch).views.get_mut(&m.req.0).map(|v| v.look.take());
    if let Some(look) = look {
        let bright = lit(m.width as usize, m.height as usize, m.rgba.as_slice());
        let more = u32::from(bright.is_some());
        inner.emit(
            "cursor_shape",
            json!({"watch": hex(&m.req.0), "width": m.width as u32 + 2 * more, "height": m.height as u32 + 2 * more,
                   "hot_x": m.hot_x as u32 + more, "hot_y": m.hot_y as u32 + more,
                   "rgba": base64(bright.as_deref().unwrap_or(m.rgba.as_slice())),
                   "kind": look.map_or("", look_word)}),
        );
    }
}

/// `Failed`, `Refused` or `NotUnderstood` for something of ours. True when it was about the screen.
pub(crate) fn ended(inner: &Inner, req: Id, why: Option<Fail>) -> bool {
    let (view, ask) = {
        let mut watch = lock(&inner.watch);
        (
            watch.views.get(&req.0).map(|v| v.phones),
            watch.asks.remove(&req.0).is_some(),
        )
    };
    if let Some(phones) = view {
        over(
            inner,
            req.0,
            match why {
                Some(Fail::Stopped) => "stopped there",
                Some(Fail::Unable) if phones => "it cannot show its screen",
                Some(Fail::Busy) if phones => "it is busy with another screen",
                Some(Fail::Unable) => "that computer cannot show its screen",
                Some(Fail::Busy) => "that computer is being watched already",
                Some(Fail::NotAllowed) => "not allowed",
                _ => "refused",
            },
        );
    }
    view.is_some() || ask
}

/// A conversation ended: our watches over it are over, and those we served over it stop by themselves.
pub(crate) fn closed(inner: &Inner, talk: &Arc<Talk>) {
    let gone: Vec<[u8; 16]> = {
        let mut watch = lock(&inner.watch);
        watch.asks.retain(|_, t| !Arc::ptr_eq(t, talk));
        for s in watch.serving.values() {
            if Arc::ptr_eq(&s.talk, talk) {
                lock(&s.told).stop = Some(false);
            }
        }
        let views = watch.views.iter();
        views
            .filter(|(_, v)| Arc::ptr_eq(&v.talk, talk))
            .map(|(r, _)| *r)
            .collect()
    };
    for req in gone {
        over(inner, req, "connection lost");
    }
}

#[cfg(test)]
mod tests {
    #[test]
    fn a_dark_pointer_is_seen_on_a_dark_screen() {
        // One black pixel: white now, with a dark edge all round.
        let got = super::lit(1, 1, &[0, 0, 0, 255]).unwrap();
        assert_eq!(got.len(), 9 * 4);
        for (i, p) in got.chunks_exact(4).enumerate() {
            assert_eq!(p, if i == 4 { [255; 4] } else { [0, 0, 0, 255] }, "pixel {i}");
        }
        // Black with something white of its own, and nothing at all, stay as they are.
        assert_eq!(super::lit(2, 1, &[0, 0, 0, 255, 255, 255, 255, 255]), None);
        assert_eq!(super::lit(1, 1, &[0, 0, 0, 40]), None);
        assert_eq!(super::lit(1, 1, &[0; 3]), None);
        // A faint shadow beside it stays dark; a far corner stays clear.
        let got = super::lit(3, 1, &[0, 0, 0, 255, 0, 0, 0, 0, 0, 0, 0, 60]).unwrap();
        assert_eq!((got.len(), got[(5 + 3) * 4 + 3], got[(5 + 4) * 4 + 3]), (5 * 3 * 4, 60, 0));
    }

    #[test]
    fn base64_as_everyone_writes_it() {
        for (bytes, text) in [
            (&b""[..], ""),
            (b"M", "TQ=="),
            (b"Ma", "TWE="),
            (b"Man", "TWFu"),
            (b"\xff\x00\x00\xff", "/wAA/w=="),
        ] {
            assert_eq!(super::base64(bytes), text);
        }
    }
}
