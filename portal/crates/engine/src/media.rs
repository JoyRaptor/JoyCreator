//! What plays: told to a device that asks, and remembered of those we asked.

use std::{
    collections::HashMap,
    sync::Arc,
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

use crate::core::{Inner, hex, random};

#[derive(Default)]
pub(crate) struct Media {
    /// Who listens here, and what each was last told.
    watchers: Vec<Watcher>,
    looking: bool,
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
        !std::mem::replace(&mut media.looking, true)
    };
    if !start {
        return;
    }
    let me = inner.clone();
    if !inner.spawn("portal-media", move || look(&me)) {
        lock(&inner.media).looking = false;
    }
}

/// Once a second while somebody listens, and only then: asking the system what plays is not free.
fn look(inner: &Inner) {
    loop {
        if inner.stopping() {
            return;
        }
        {
            let mut media = lock(&inner.media);
            if media.watchers.is_empty() {
                media.looking = false;
                return;
            }
        }
        match inner.host.now_playing() {
            Ok(now) => {
                let (position, length_ms) = inner.host.media_position().unwrap_or((0, 0));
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
