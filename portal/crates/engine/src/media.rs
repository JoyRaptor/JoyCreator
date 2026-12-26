//! What plays: told to a device that asks, and remembered of those we asked.

use std::{
    collections::HashMap,
    sync::{Arc, atomic::Ordering},
    thread,
    time::{Duration, Instant},
};

use joyportal_contract::{
    DeviceId, Id, Message,
    messages::{Fail, Failed, MediaNow, MediaWatch},
    wire::Line,
};
use joyportal_link::{Talk, lock};
use serde_json::{Value, json};

use crate::{
    core::{Inner, hex, random},
    host::NowPlaying,
};

#[derive(Default)]
pub(crate) struct Media {
    /// Who listens here, and what each was last told.
    watchers: Vec<Watcher>,
    looking: bool,
    /// The shell says when players change (`playing_changed`): nothing is asked by the clock.
    pub told: bool,
    /// What the shell last said plays (`playing_is`), where the engine cannot read it: player, place, length, when.
    pub given: Option<(NowPlaying, u32, u32, Instant)>,
    /// A change is waiting to be looked at.
    due: bool,
    /// What we listen to: the conversation, our request, and what it last said.
    theirs: HashMap<DeviceId, (Arc<Talk>, Id, Option<Value>)>,
}

struct Watcher {
    talk: Arc<Talk>,
    req: Id,
    told: Option<(Heard, u32, Instant)>,
}

#[derive(Clone, PartialEq)]
struct Heard {
    title: String,
    artist: String,
    playing: bool,
    volume: u8,
    length_ms: u32,
}

pub(crate) fn asked(inner: &Arc<Inner>, talk: &Arc<Talk>, req: Id) {
    let start = {
        let mut media = lock(&inner.media);
        media.watchers.retain(|w| w.talk.peer() != talk.peer());
        media.watchers.push(Watcher {
            talk: talk.clone(),
            req,
            told: None,
        });
        if media.told {
            drop(media);
            return changed(inner);
        }
        !std::mem::replace(&mut media.looking, true)
    };
    if start {
        run(inner);
    }
}

fn run(inner: &Arc<Inner>) {
    let me = inner.clone();
    if !inner.spawn("portal-media", move || look(&me)) {
        lock(&inner.media).looking = false;
    }
}

/// The player changed, or somebody wants to know: look once, on a thread of its own.
pub(crate) fn changed(inner: &Arc<Inner>) {
    if std::mem::replace(&mut lock(&inner.media).due, true) {
        return;
    }
    let me = inner.clone();
    let once = move || {
        lock(&me.media).due = false;
        sample(&me);
    };
    if !inner.spawn("portal-played", once) {
        lock(&inner.media).due = false;
    }
}

/// A device that no longer rests looks on for those who listen.
pub(crate) fn woke(inner: &Arc<Inner>) {
    let start = {
        let mut media = lock(&inner.media);
        !media.told && !media.watchers.is_empty() && !std::mem::replace(&mut media.looking, true)
    };
    if start {
        run(inner);
    }
}

/// What plays now: into this device's own list, and to those who listen.
fn sample(inner: &Inner) {
    let given = lock(&inner.media).given.clone();
    let read = match given {
        Some((now, at, length, when)) => {
            // It was said at the last change: a player that runs has gone on since.
            let since = if now.playing { u32::try_from(when.elapsed().as_millis()).unwrap_or(u32::MAX) } else { 0 };
            let at = at.saturating_add(since);
            Ok((now, if length > 0 { at.min(length) } else { at }, length))
        }
        None => inner.host.now_playing().map(|n| {
            let (position, length) = inner.host.media_position().unwrap_or((0, 0));
            (n, position, length)
        }),
    };
    match read {
        Ok((now, position, length_ms)) => {
            crate::plays::local(inner, &now, position, length_ms);
            let heard = Heard {
                title: now.title,
                artist: now.artist,
                playing: now.playing,
                volume: now.volume.min(100),
                length_ms,
            };
            tell(inner, &heard, position);
        }
        Err(_) => {
            let watchers = std::mem::take(&mut lock(&inner.media).watchers);
            for w in watchers {
                let why = Fail::Unable;
                let _ = w.talk.send(&Failed { req: w.req, why }.into());
            }
        }
    }
}

/// For a shell that cannot say when players change: once a second while somebody listens and this device is in use.
/// Asking the system is not free, so a resting device answers once and stops.
fn look(inner: &Inner) {
    loop {
        if inner.stopping() {
            return;
        }
        {
            let mut media = lock(&inner.media);
            if media.watchers.is_empty() || media.told {
                media.looking = false;
                return;
            }
        }
        sample(inner);
        if inner.resting.load(Ordering::SeqCst) {
            lock(&inner.media).looking = false;
            return;
        }
        for _ in 0..10 {
            if inner.stopping() {
                return;
            }
            thread::sleep(Duration::from_millis(100));
        }
    }
}

fn tell(inner: &Inner, heard: &Heard, position: u32) {
    let mut media = lock(&inner.media);
    media.watchers.retain_mut(|w| {
        // Said at each change; time passing is no change, a jump is.
        let same = w.told.as_ref().is_some_and(|(told, at, when)| {
            let passed = if told.playing {
                u32::try_from(when.elapsed().as_millis()).unwrap_or(u32::MAX)
            } else {
                0
            };
            told == heard && position.abs_diff(at.saturating_add(passed)) < 3000
        });
        if same {
            return true;
        }
        let now = MediaNow {
            req: w.req,
            title: Line::tidy(&heard.title),
            artist: Line::tidy(&heard.artist),
            playing: heard.playing,
            volume: heard.volume,
            position_ms: position,
            length_ms: heard.length_ms,
        };
        if w.talk.send(&now.into()).is_ok() {
            w.told = Some((heard.clone(), position, Instant::now()));
        }
        true
    });
}

pub(crate) fn cancelled(inner: &Inner, peer: DeviceId, req: Id) {
    lock(&inner.media)
        .watchers
        .retain(|w| !(w.req == req && w.talk.peer() == peer));
}

pub(crate) fn lost(inner: &Inner, peer: DeviceId) {
    lock(&inner.media)
        .watchers
        .retain(|w| w.talk.peer() != peer);
}

pub(crate) fn closed(inner: &Inner, talk: &Arc<Talk>) {
    let mut media = lock(&inner.media);
    media.watchers.retain(|w| !Arc::ptr_eq(&w.talk, talk));
    media.theirs.retain(|_, (t, ..)| !Arc::ptr_eq(t, talk));
}

pub(crate) fn listening(inner: &Inner, to: &DeviceId) -> bool {
    lock(&inner.media).theirs.contains_key(to)
}

/// Listen to what plays on their side, if not already, and give what is known.
pub(crate) fn listen(inner: &Inner, to: DeviceId) -> Option<Value> {
    if let Some((_, _, last)) = lock(&inner.media).theirs.get(&to) {
        return last.clone();
    }
    let req = Id(random());
    let ask = Message::from(MediaWatch { req });
    // An older Joy Portal has no such message: the door refuses to send it.
    let talk = inner.talk_for(to, &ask)?;
    lock(&inner.media)
        .theirs
        .insert(to, (talk.clone(), req, None));
    if talk.send(&ask).is_err() {
        lock(&inner.media).theirs.remove(&to);
    }
    None
}

pub(crate) fn came(inner: &Inner, peer: DeviceId, m: &MediaNow) {
    let volume = (m.volume <= 100).then_some(m.volume);
    let now = json!({"title": m.title.as_str(), "artist": m.artist.as_str(), "playing": m.playing,
                     "volume": volume, "position": m.position_ms, "length": m.length_ms});
    match lock(&inner.media).theirs.get_mut(&peer) {
        Some((_, req, last)) if *req == m.req => *last = Some(now.clone()),
        _ => return,
    }
    crate::plays::heard(inner, peer, m);
    let mut event = now;
    event["to"] = json!(hex(&peer.0));
    inner.emit("media", event);
}

/// `Failed` for our question. True when it was about what plays.
pub(crate) fn ended(inner: &Inner, req: Id) -> bool {
    let mut media = lock(&inner.media);
    let before = media.theirs.len();
    media.theirs.retain(|_, (_, r, _)| *r != req);
    media.theirs.len() != before
}
