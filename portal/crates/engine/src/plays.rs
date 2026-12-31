//! What was played here and on own devices: a short list kept on each device for itself. Nothing is sent for it
//! beyond the `MediaWatch` an own device may ask anyway.

use std::{
    collections::HashMap,
    fs,
    path::Path,
    sync::Arc,
    time::{SystemTime, UNIX_EPOCH},
};

use joyportal_contract::{DeviceId};
use joyportal_link::{Talk, lock};
use serde_json::{Value, json};

use crate::{
    core::{Inner, hex, random},
    host::{MediaAction, NowPlaying},
};

const FILE: &str = "plays.json";
const MOST: usize = 50;

#[derive(Default)]
pub(crate) struct Plays {
    /// `{id, device, title, artist, at, position, length, on}`; `on` is whether it was playing when last heard.
    list: Vec<Value>,
    /// What this device has now: title, artist, and whether it plays.
    here: Option<(String, String, bool)>,
    first: bool,
    /// What this device has is only what its shell says: the engine cannot start it.
    pub given: bool,
    /// The conversation over which each own device was asked: once each, so that one that cannot say is let be.
    asked: HashMap<DeviceId, Arc<Talk>>,
}

pub(crate) fn load(dir: &Path) -> Plays {
    let list = fs::read(dir.join(FILE)).ok().and_then(|b| serde_json::from_slice(&b).ok());
    Plays { list: list.unwrap_or_default(), ..Plays::default() }
}

fn keep(inner: &Inner, plays: &Plays) {
    let next = inner.data_dir.join("plays.new");
    let text = Value::Array(plays.list.clone()).to_string();
    if fs::write(&next, text).and_then(|()| fs::rename(&next, inner.data_dir.join(FILE))).is_err() {
        inner.error("What was played could not be saved.");
    }
}

fn can_go_on(plays: &Plays, p: &Value) -> bool {
    if plays.given {
        return false;
    }
    plays.here.as_ref().is_some_and(|(t, a, playing)| !playing && p["title"] == t.as_str() && p["artist"] == a.as_str())
}

fn shown(plays: &Plays) -> Value {
    let mut list: Vec<Value> = plays
        .list
        .iter()
        .map(|p| {
            let mut out = p.clone();
            out["here"] = can_go_on(plays, p).into();
            if let Some(o) = out.as_object_mut() {
                o.remove("on");
            }
            out
        })
        .collect();
    list.sort_by_key(|p| std::cmp::Reverse(p["at"].as_u64()));
    Value::Array(list)
}

/// A title that is a browser saying it will not say: a private window.
fn hidden(title: &str) -> bool {
    title.is_empty() || title.ends_with(" is playing media")
}

/// Put down what one device plays. True when the list changed in a way worth telling.
fn note(plays: &mut Plays, device: &str, title: &str, artist: &str, playing: bool, position: u32, length: u32) -> bool {
    if hidden(title) {
        return false;
    }
    let now = SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| d.as_millis() as u64);
    let at = plays.list.iter().position(|p| p["device"] == device && p["title"] == title && p["artist"] == artist);
    match at {
        Some(i) => {
            let p = &mut plays.list[i];
            let was = p["on"] == true;
            p["on"] = playing.into();
            // Something only sitting there paused is not played again.
            if playing || was {
                p["at"] = now.into();
                p["position"] = position.into();
                p["length"] = length.into();
            }
            was != playing
        }
        None if playing => {
            plays.list.push(json!({"id": hex(&random::<8>()), "device": device, "title": title, "artist": artist,
                                   "at": now, "position": position, "length": length, "on": true}));
            while plays.list.len() > MOST {
                let oldest = (0..plays.list.len()).min_by_key(|i| plays.list[*i]["at"].as_u64());
                plays.list.remove(oldest.unwrap_or(0));
            }
            true
        }
        None => false,
    }
}

fn tell(inner: &Inner, plays: &Plays) {
    keep(inner, plays);
    inner.emit("plays", shown(plays));
}

/// What this device has now, as just read.
pub(crate) fn local(inner: &Inner, now: &NowPlaying, position: u32, length: u32) {
    let now = Some(now).filter(|n| !hidden(&n.title));
    let mut plays = lock(&inner.plays);
    let here = now.map(|n| (n.title.clone(), n.artist.clone(), n.playing));
    let mut changed = here != plays.here;
    plays.here = here;
    if let Some(n) = now {
        changed |= note(&mut plays, "", &n.title, &n.artist, n.playing, position, length);
    }
    if changed {
        tell(inner, &plays);
    }
}

/// With the keeper's rounds, never by a clock of its own, and nothing on a resting device: look once after the start,
/// and ask own devices that are not yet listened to.
pub(crate) fn pass(inner: &Arc<Inner>, resting: bool) {
    if resting {
        return;
    }
    if !std::mem::replace(&mut lock(&inner.plays).first, true) {
        crate::media::changed(inner);
    }
    let online: Vec<Arc<Talk>> = inner.state().talks.iter().filter(|t| t.is_ready()).cloned().collect();
    for talk in online {
        let peer = talk.peer();
        if !inner.peer(&peer).is_some_and(|p| p.rights.is_mine())
            || lock(&inner.plays).asked.get(&peer).is_some_and(|t| Arc::ptr_eq(t, &talk))
        {
            continue;
        }
        crate::media::listen(inner, peer);
        // Not asked yet while it has not said that we are its own: looked at again.
        if crate::media::listening(inner, &peer) {
            lock(&inner.plays).asked.insert(peer, talk);
        }
    }
}

/// An own device said what plays there.
pub(crate) fn heard(inner: &Inner, peer: DeviceId, m: &joyportal_contract::messages::MediaNow) {
    if !inner.peer(&peer).is_some_and(|p| p.rights.is_mine()) {
        return;
    }
    let mut plays = lock(&inner.plays);
    let device = hex(&peer.0);
    if note(&mut plays, &device, m.title.as_str(), m.artist.as_str(), m.playing, m.position_ms, m.length_ms) {
        tell(inner, &plays);
    }
}

pub(crate) fn list(inner: &Inner) -> Value {
    shown(&lock(&inner.plays))
}

pub(crate) fn clear(inner: &Inner) -> Value {
    let mut plays = lock(&inner.plays);
    plays.list.clear();
    tell(inner, &plays);
    json!({})
}

/// `new` is the app that `old` was, installed again: what was played there was played on it.
pub(crate) fn carry(inner: &Inner, old: DeviceId, new: DeviceId) {
    let mut plays = lock(&inner.plays);
    let (from, to) = (hex(&old.0), hex(&new.0));
    let mut any = false;
    for p in plays.list.iter_mut().filter(|p| p["device"] == from.as_str()) {
        p["device"] = to.as_str().into();
        any = true;
    }
    if any {
        tell(inner, &plays);
    }
}

pub(crate) fn forget_device(inner: &Inner, id: DeviceId) {
    let mut plays = lock(&inner.plays);
    let (device, before) = (hex(&id.0), plays.list.len());
    plays.list.retain(|p| p["device"] != device.as_str());
    if plays.list.len() != before {
        tell(inner, &plays);
    }
}

/// Carry it on here: only what this device has, paused, right now.
pub(crate) fn go_on(inner: &Inner, id: &str) -> Result<Value, String> {
    // Read again now: what was last heard may be old.
    if let Ok(n) = inner.host.now_playing() {
        lock(&inner.plays).here = Some((n.title, n.artist, n.playing));
    }
    let can = {
        let plays = lock(&inner.plays);
        plays.list.iter().any(|p| p["id"] == id && can_go_on(&plays, p))
    };
    if !can {
        return Err("That cannot be carried on here.".into());
    }
    inner.host.media(MediaAction::Play)?;
    Ok(json!({}))
}
