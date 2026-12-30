//! Wallpapers: ours, told to our own devices that ask, and theirs, as last heard.

use std::{collections::HashMap, sync::Arc};

use joyportal_contract::{
    DeviceId, Id, Message,
    messages::{WallNow, WallWatch},
    wire::Bytes,
};
use joyportal_link::{Talk, lock};
use serde_json::{Value, json};

use crate::core::{Inner, hex, random};

#[derive(Default)]
pub(crate) struct Walls {
    /// The small picture the shell gave us; empty until it has one.
    mine: Vec<u8>,
    watchers: Vec<(Arc<Talk>, Id)>,
    /// What we asked: the conversation, our request, and what it last showed (base64).
    theirs: HashMap<DeviceId, (Arc<Talk>, Id, Option<String>)>,
}

fn tell(talk: &Talk, req: Id, jpeg: &[u8]) {
    if let Ok(jpeg) = Bytes::new(jpeg.to_vec()) {
        // A right taken back is refused by the door.
        let _ = talk.send(&WallNow { req, jpeg }.into());
    }
}

pub(crate) fn own(inner: &Inner) -> Value {
    json!({"jpeg": crate::watch::base64(&lock(&inner.walls).mine)})
}

/// The shell has this computer's picture, or a changed one; empty takes it away.
pub(crate) fn set(inner: &Inner, jpeg: Vec<u8>) {
    {
        let mut walls = lock(&inner.walls);
        if jpeg.len() > 64 * 1024 || walls.mine == jpeg {
            return;
        }
        walls.mine = jpeg.clone();
        for (talk, req) in &walls.watchers {
            tell(talk, *req, &walls.mine);
        }
    }
    crate::colors::wallpaper(inner, inner.me, &jpeg);
}

pub(crate) fn asked(inner: &Inner, talk: &Arc<Talk>, req: Id) {
    let mut walls = lock(&inner.walls);
    walls.watchers.retain(|(t, _)| t.peer() != talk.peer());
    walls.watchers.push((talk.clone(), req));
    tell(talk, req, &walls.mine);
}

pub(crate) fn cancelled(inner: &Inner, peer: DeviceId, req: Id) {
    lock(&inner.walls)
        .watchers
        .retain(|(t, r)| !(*r == req && t.peer() == peer));
}

pub(crate) fn lost(inner: &Inner, peer: DeviceId) {
    lock(&inner.walls)
        .watchers
        .retain(|(t, _)| t.peer() != peer);
}

pub(crate) fn closed(inner: &Inner, talk: &Arc<Talk>) {
    let mut walls = lock(&inner.walls);
    walls.watchers.retain(|(t, _)| !Arc::ptr_eq(t, talk));
    walls.theirs.retain(|_, (t, ..)| !Arc::ptr_eq(t, talk));
}

/// It just said what we may. A question it has not answered may have come too early, and its no can still be on the
/// way, overtaken by this: ask again. The old question's answer then counts for nothing.
pub(crate) fn told(inner: &Inner, to: DeviceId) {
    lock(&inner.walls).theirs.retain(|d, (_, _, last)| *d != to || last.is_some());
    listen(inner, to);
}

/// Ask for their picture if not already asked, and give what is known: `{jpeg}`, base64, maybe empty.
pub(crate) fn listen(inner: &Inner, to: DeviceId) -> Value {
    if let Some((_, _, last)) = lock(&inner.walls).theirs.get(&to) {
        return json!({"jpeg": last});
    }
    let req = Id(random());
    let ask = Message::from(WallWatch { req });
    // Refused by the door unless each calls the other its own, and both know the message.
    if let Some(talk) = inner.talk_for(to, &ask) {
        lock(&inner.walls)
            .theirs
            .insert(to, (talk.clone(), req, None));
        if talk.send(&ask).is_err() {
            lock(&inner.walls).theirs.remove(&to);
        }
    }
    json!({"jpeg": null})
}

pub(crate) fn came(inner: &Inner, peer: DeviceId, m: &WallNow) {
    let jpeg = crate::watch::base64(m.jpeg.as_slice());
    match lock(&inner.walls).theirs.get_mut(&peer) {
        Some((_, req, last)) if *req == m.req => *last = Some(jpeg.clone()),
        _ => return,
    }
    inner.emit("wallpaper", json!({"to": hex(&peer.0), "jpeg": jpeg}));
    crate::colors::wallpaper(inner, peer, m.jpeg.as_slice());
}

/// `Failed` for our question. True when it was about a wallpaper.
pub(crate) fn ended(inner: &Inner, req: Id) -> bool {
    let mut walls = lock(&inner.walls);
    let before = walls.theirs.len();
    walls.theirs.retain(|_, (_, r, _)| *r != req);
    walls.theirs.len() != before
}
