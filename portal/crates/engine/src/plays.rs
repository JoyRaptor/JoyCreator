//! What was played here and on own devices: a short list kept on each device for itself. Nothing is sent for it
//! beyond the `MediaWatch` an own device may ask anyway.

use std::{
    collections::HashMap,
    fs,
    path::Path,
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};

use joyportal_contract::{DeviceId, Rights};
use joyportal_link::lock;
use serde_json::{Value, json};

use crate::{
    core::{Inner, hex, random},
    host::MediaAction,
};

const FILE: &str = "plays.json";
const MOST: usize = 50;
const LOOK: Duration = Duration::from_secs(5);
/// Before an own device that did not answer is asked again.
const AGAIN: Duration = Duration::from_secs(20);

#[derive(Default)]
pub(crate) struct Plays {
    /// `{id, device, title, artist, at, position, length, on}`; `on` is whether it was playing when last heard.
    list: Vec<Value>,
    /// What this device has now: title, artist, and whether it plays.
    here: Option<(String, String, bool)>,
    looked: Option<Instant>,
    asked: HashMap<DeviceId, Instant>,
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

/// Every few seconds: what plays here, and ask own devices that are not yet listened to.
pub(crate) fn pass(inner: &Inner, resting: bool) {
    {
        let mut plays = lock(&inner.plays);
        if plays.looked.is_some_and(|t| t.elapsed() < LOOK) {
            return;
        }
        plays.looked = Some(Instant::now());
    }
    let now = inner.host.now_playing().ok().filter(|n| !hidden(&n.title));
    let (position, length) = match &now {
        Some(_) => inner.host.media_position().unwrap_or((0, 0)),
        None => (0, 0),
    };
    {
        let mut plays = lock(&inner.plays);
        let here = now.as_ref().map(|n| (n.title.clone(), n.artist.clone(), n.playing));
        let mut changed = here != plays.here;
        plays.here = here;
        if let Some(n) = &now {
            changed |= note(&mut plays, "", &n.title, &n.artist, n.playing, position, length);
        }
        if changed {
            tell(inner, &plays);
        }
    }
    // A resting device asks for nothing: each answer would wake it.
    if resting {
        return;
    }
    let online: Vec<DeviceId> = inner.state().talks.iter().filter(|t| t.is_ready()).map(|t| t.peer()).collect();
    for peer in online {
        if !inner.peer(&peer).is_some_and(|p| p.rights == Rights::MINE) {
            continue;
        }
        {
            let mut plays = lock(&inner.plays);
            if plays.asked.get(&peer).is_some_and(|t| t.elapsed() < AGAIN) {
                continue;
            }
            plays.asked.insert(peer, Instant::now());
        }
        crate::media::listen(inner, peer);
    }
}

/// An own device said what plays there.
pub(crate) fn heard(inner: &Inner, peer: DeviceId, m: &joyportal_contract::messages::MediaNow) {
    if !inner.peer(&peer).is_some_and(|p| p.rights == Rights::MINE) {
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
