//! The omniclip: one list, newest first, no content twice. Held in memory only.

use std::{
    collections::{HashSet, VecDeque},
    sync::Arc,
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};

use joyportal_contract::{
    DeviceId, Id, Message, Right,
    clip::{Marks, NotSecret},
    messages::{ClipKind, ClipOffer, ClipPaste, ClipWant},
    names::RelPath,
    wire::{List, Private},
};
use joyportal_link::Talk;
use serde_json::{Value, json};
use sha2::{Digest, Sha256};

use crate::{
    commands::id_of,
    core::{Inner, hex, random},
};

/// The most clips kept.
const KEPT: usize = 100;
/// Text up to this travels with the offer; the rest is fetched on use.
const INLINE: usize = 16 * 1024;
/// The largest text the omniclip carries.
pub(crate) const TEXT_MAX: usize = 4 << 20;
/// A clip from elsewhere that is newer than all others goes to this clipboard, unless it is older than this.
const PASTE_AGE: Duration = Duration::from_secs(600);
/// How many of its own clips a device offers again on a new connection.
const AGAIN: usize = 20;

struct Clip {
    id: Id,
    origin: DeviceId,
    /// By this device's clock.
    at_ms: u64,
    what: ClipKind,
    size: u64,
    hash: [u8; 32],
    held_by: Vec<DeviceId>,
    text: Option<Arc<str>>,
    /// Kept on this device however many come after it.
    pinned: bool,
}

/// How long a deleted clip can be brought back.
const UNDO: Duration = Duration::from_secs(60);

#[derive(Default)]
pub(crate) struct Clips {
    list: Vec<Clip>,
    forgotten: VecDeque<Id>,
    /// What we last put on the clipboard ourselves, so that it does not come back as a new copy.
    set: Option<[u8; 32]>,
    /// Clips wanted on this clipboard as soon as their text is here.
    pub wanted: HashSet<[u8; 16]>,
    /// Clips whose whole text a screen waits to show.
    reading: HashSet<[u8; 16]>,
    /// Deleted a moment ago, for undo.
    deleted: Vec<(Instant, Clip)>,
}

impl Clips {
    fn sort(&mut self) {
        self.list
            .sort_by_key(|c| std::cmp::Reverse((c.at_ms, c.id.0)));
        let mut loose = 0;
        self.list.retain(|c| {
            loose += usize::from(!c.pinned);
            c.pinned || loose <= KEPT
        });
    }
}

fn now_ms() -> u64 {
    let since = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default();
    u64::try_from(since.as_millis()).unwrap_or(u64::MAX)
}

fn offer_of(c: &Clip, me: DeviceId) -> Option<ClipOffer> {
    let text = c.text.as_ref().filter(|t| t.len() <= INLINE);
    Some(ClipOffer {
        clip: c.id,
        origin: me,
        age_ms: now_ms().saturating_sub(c.at_ms),
        what: c.what,
        size: c.size,
        hash: c.hash,
        held_by: List::new(c.held_by.iter().copied().take(32).collect()).ok()?,
        text: match text {
            Some(t) => Some(Private::new(t.to_string()).ok()?),
            None => None,
        },
        files: List::new(Vec::new()).ok()?,
        more: false,
        checked: NotSecret::check(Marks::default())?,
    })
}

/// Offer what was copied here over this conversation. The door lets it out only to a device that may take clips.
pub(crate) fn offer_all(inner: &Inner, talk: &Arc<Talk>) {
    let offers: Vec<ClipOffer> = {
        let state = inner.state();
        let own = state.clips.list.iter().filter(|c| c.origin == inner.me);
        let mut newest: Vec<ClipOffer> = own
            .take(AGAIN)
            .filter_map(|c| offer_of(c, inner.me))
            .collect();
        newest.reverse();
        newest
    };
    for offer in offers {
        let _ = talk.send(&offer.into());
    }
}

/// The shell saw something copied.
pub(crate) fn copied(inner: &Inner, text: &str, private: bool) {
    // What is marked private is not even kept.
    let marks = Marks { secret: private };
    if NotSecret::check(marks).is_none() || text.is_empty() || text.len() > TEXT_MAX {
        return;
    }
    let hash: [u8; 32] = Sha256::digest(text.as_bytes()).into();
    let offer = {
        let mut state = inner.state();
        if state.clips.set == Some(hash) {
            return;
        }
        state.clips.set = None;
        let pinned = state.clips.list.iter().any(|c| c.hash == hash && c.pinned);
        state.clips.list.retain(|c| c.hash != hash);
        let clip = Clip {
            pinned,
            id: Id(random()),
            origin: inner.me,
            at_ms: now_ms(),
            what: ClipKind::Text,
            size: text.len() as u64,
            hash,
            held_by: vec![inner.me],
            text: Some(text.into()),
        };
        let offer = offer_of(&clip, inner.me);
        state.clips.list.push(clip);
        state.clips.sort();
        offer
    };
    if let Some(offer) = offer {
        let message = offer.into();
        let talks = inner.state().talks.clone();
        let mut told = HashSet::new();
        for t in talks.iter().rev().filter(|t| t.is_ready()) {
            if told.insert(t.peer()) {
                let _ = t.send(&message);
            }
        }
    }
    inner.emit("clips", list(inner));
}

fn preview(c: &Clip) -> String {
    match &c.text {
        Some(t) => t
            .chars()
            .take(100)
            .map(|ch| if ch.is_control() { ' ' } else { ch })
            .collect(),
        None => format!("Long text, {} KB", c.size / 1024 + 1),
    }
}

pub(crate) fn list(inner: &Inner) -> Value {
    let state = inner.state();
    let list = state.clips.list.iter().map(|c| {
        let kind = match c.what {
            ClipKind::Text => "text",
            ClipKind::Picture => "picture",
            ClipKind::Files => "files",
        };
        let on: Vec<String> = c.held_by.iter().map(|d| hex(&d.0)).collect();
        json!({"id": hex(&c.id.0), "kind": kind, "preview": preview(c), "at": c.at_ms, "on": on,
               "pinned": c.pinned})
    });
    Value::Array(list.collect())
}

/// Put text on this computer's clipboard.
fn paste(inner: &Inner, hash: [u8; 32], text: &str) -> Result<(), String> {
    inner.state().clips.set = Some(hash);
    inner.host.set_clipboard(text)
}

pub(crate) fn use_clip(inner: &Inner, id: &str) -> Result<(), String> {
    let gone = "That clip is not there any more.";
    let id = id_of(id).ok_or(gone)?;
    let (text, hash, holders) = {
        let state = inner.state();
        let c = state.clips.list.iter().find(|c| c.id == id).ok_or(gone)?;
        if c.what != ClipKind::Text {
            return Err("Only text can be used so far.".into());
        }
        let mut holders = vec![c.origin];
        holders.extend(c.held_by.iter().copied().filter(|d| *d != c.origin));
        (c.text.clone(), c.hash, holders)
    };
    if let Some(text) = text {
        return paste(inner, hash, &text);
    }
    fetch(inner, id, holders, |clips| &mut clips.wanted)
}

/// Ask a device that has it for the whole text; `mark` says what it is wanted for.
fn fetch(
    inner: &Inner,
    id: Id,
    holders: Vec<DeviceId>,
    mark: fn(&mut Clips) -> &mut HashSet<[u8; 16]>,
) -> Result<(), String> {
    let gone = "That clip is not there any more.";
    for holder in holders {
        let want = ClipWant {
            req: Id(random()),
            clip: id,
            path: RelPath::new(Vec::new()).map_err(|_| gone)?,
            from: 0,
            seen: None,
        };
        mark(&mut inner.state().clips).insert(id.0);
        if crate::remote::want_clip(inner, holder, want) {
            return Ok(());
        }
    }
    mark(&mut inner.state().clips).remove(&id.0);
    Err("The device that has it cannot be reached.".into())
}

/// The whole text, now if it is here, else as the event `clip_text` when it has come.
pub(crate) fn full_text(inner: &Inner, id: &str) -> Result<Value, String> {
    let gone = "That clip is not there any more.";
    let id = id_of(id).ok_or(gone)?;
    let holders = {
        let state = inner.state();
        let c = state.clips.list.iter().find(|c| c.id == id).ok_or(gone)?;
        if let Some(text) = &c.text {
            return Ok(json!({"text": &**text}));
        }
        let mut holders = vec![c.origin];
        holders.extend(c.held_by.iter().copied().filter(|d| *d != c.origin));
        holders
    };
    fetch(inner, id, holders, |clips| &mut clips.reading)?;
    Ok(json!({"pending": true}))
}

/// Put a clip on another device's clipboard: it gets the clip, then is asked to use it.
pub(crate) fn use_there(inner: &Inner, id: &str, to: DeviceId) -> Result<(), String> {
    let gone = "That clip is not there any more.";
    let id = id_of(id).ok_or(gone)?;
    let may = inner
        .state()
        .you_may
        .get(&to)
        .is_some_and(|r| r.has(Right::ClipGive));
    if !may {
        return Err("That device does not take clips from this one.".into());
    }
    let (offer, hash) = {
        let state = inner.state();
        let c = state.clips.list.iter().find(|c| c.id == id).ok_or(gone)?;
        if c.text.is_none() {
            return Err("Open it on this device first, then send it on.".into());
        }
        (offer_of(c, inner.me).ok_or(gone)?, c.hash)
    };
    let paste: Message = ClipPaste { clip: id, hash }.into();
    let offer: Message = offer.into();
    let gone = || "That device cannot be reached right now.".to_owned();
    let talk = inner.talk_for(to, &offer).ok_or_else(gone)?;
    talk.send(&offer).map_err(|_| gone())?;
    talk.send(&paste)
        .map_err(|_| "Joy Portal on that device needs an update for this.".to_owned())
}

/// The other device's owner asked for this clip to be on the clipboard here.
pub(crate) fn paste_asked(inner: &Inner, id: Id, hash: [u8; 32]) {
    let found = {
        let state = inner.state();
        let same = |c: &&Clip| c.id == id || c.hash == hash;
        state.clips.list.iter().find(same).map(|c| c.id)
    };
    if let Some(id) = found
        && let Err(why) = use_clip(inner, &hex(&id.0))
    {
        inner.error(&format!("The clipboard was not set: {why}"));
    }
}

pub(crate) fn pin(inner: &Inner, id: &str, pinned: bool) -> Result<(), String> {
    let gone = "That clip is not there any more.";
    let id = id_of(id).ok_or(gone)?;
    {
        let mut state = inner.state();
        let clips = &mut state.clips;
        if pinned && clips.list.iter().filter(|c| c.pinned).count() >= KEPT {
            return Err("That many are pinned already. Unpin one first.".into());
        }
        clips.list.iter_mut().find(|c| c.id == id).ok_or(gone)?.pinned = pinned;
        clips.sort();
    }
    inner.emit("clips", list(inner));
    Ok(())
}

/// Off this device's list; the others keep theirs.
pub(crate) fn delete(inner: &Inner, id: &str) -> Result<(), String> {
    let gone = "That clip is not there any more.";
    let id = id_of(id).ok_or(gone)?;
    {
        let mut state = inner.state();
        let clips = &mut state.clips;
        let at = clips.list.iter().position(|c| c.id == id).ok_or(gone)?;
        let clip = clips.list.remove(at);
        clips.deleted.retain(|(when, _)| when.elapsed() < UNDO);
        clips.deleted.push((Instant::now(), clip));
        // So that it does not come back with the next offer.
        clips.forgotten.push_back(id);
        if clips.forgotten.len() > 128 {
            clips.forgotten.pop_front();
        }
    }
    inner.emit("clips", list(inner));
    Ok(())
}

pub(crate) fn restore(inner: &Inner, id: &str) -> Result<(), String> {
    let gone = "It is too late to bring that back.";
    let id = id_of(id).ok_or(gone)?;
    {
        let mut state = inner.state();
        let clips = &mut state.clips;
        let at = clips
            .deleted
            .iter()
            .position(|(when, c)| c.id == id && when.elapsed() < UNDO)
            .ok_or(gone)?;
        let (_, clip) = clips.deleted.remove(at);
        clips.forgotten.retain(|f| *f != id);
        clips.list.retain(|c| c.hash != clip.hash);
        clips.list.push(clip);
        clips.sort();
    }
    inner.emit("clips", list(inner));
    Ok(())
}

/// A fetch that will not finish.
pub(crate) fn gave_up(inner: &Inner, id: Id) {
    let mut state = inner.state();
    state.clips.wanted.remove(&id.0);
    state.clips.reading.remove(&id.0);
}

/// The text of a clip, for a device that asks.
pub(crate) fn text_of(inner: &Inner, id: Id) -> Option<Arc<str>> {
    let state = inner.state();
    state.clips.list.iter().find(|c| c.id == id)?.text.clone()
}

/// The whole text of a clip has come.
pub(crate) fn fetched(inner: &Inner, id: Id, bytes: Vec<u8>) {
    let hash: [u8; 32] = Sha256::digest(&bytes).into();
    let text: Option<Arc<str>> = String::from_utf8(bytes).ok().map(Into::into);
    let (text, wanted, read) = {
        let mut state = inner.state();
        let wanted = state.clips.wanted.remove(&id.0);
        let read = state.clips.reading.remove(&id.0);
        let clip = state
            .clips
            .list
            .iter_mut()
            .find(|c| c.id == id && c.hash == hash);
        let Some((clip, text)) = clip.zip(text) else {
            return;
        };
        clip.text = Some(text.clone());
        clip.held_by.push(inner.me);
        (text, wanted, read)
    };
    if read {
        inner.emit("clip_text", json!({"id": hex(&id.0), "text": &*text}));
    }
    if wanted && let Err(why) = paste(inner, hash, &text) {
        inner.error(&format!("The clipboard was not set: {why}"));
    }
    inner.emit("clips", list(inner));
}

pub(crate) fn offered(inner: &Inner, m: &ClipOffer) {
    // Pictures and files wait until the shells can use them.
    if m.what != ClipKind::Text {
        return;
    }
    let at_ms = now_ms().saturating_sub(m.age_ms);
    let paste_it = {
        let mut state = inner.state();
        let clips = &mut state.clips;
        if clips.forgotten.contains(&m.clip) {
            return;
        }
        let old = clips
            .list
            .iter()
            .position(|c| c.hash == m.hash || c.id == m.clip);
        let old = old.map(|i| clips.list.remove(i));
        let mut clip = Clip {
            id: m.clip,
            origin: m.origin,
            at_ms,
            what: m.what,
            size: m.size,
            hash: m.hash,
            held_by: m.held_by.as_slice().to_vec(),
            text: m.text.as_ref().map(|t| t.reveal().into()),
            pinned: false,
        };
        let mut news = true;
        if let Some(mut old) = old {
            for d in old.held_by.drain(..) {
                if !clip.held_by.contains(&d) {
                    clip.held_by.push(d);
                }
            }
            clip.text = clip.text.or(old.text);
            clip.pinned = old.pinned;
            // The same content is shown once, at the newest time. Offered again, its age wanders a little.
            if old.id == clip.id || old.at_ms >= clip.at_ms {
                news = false;
                (clip.id, clip.origin, clip.at_ms) = (old.id, old.origin, old.at_ms);
            }
        }
        let id = clip.id;
        clips.list.push(clip);
        clips.sort();
        let newest = clips.list.first().is_some_and(|c| c.id == id);
        let fresh = Duration::from_millis(m.age_ms) < PASTE_AGE;
        let text = clips
            .list
            .iter()
            .find(|c| c.id == id)
            .and_then(|c| c.text.clone());
        text.filter(|_| news && newest && fresh)
    };
    if let Some(text) = paste_it {
        // A device without a clipboard of its own has nothing to report here.
        let _ = paste(inner, m.hash, &text);
    }
    inner.emit("clips", list(inner));
}

pub(crate) fn held(inner: &Inner, id: Id, held_by: &[DeviceId]) {
    let mut state = inner.state();
    if let Some(c) = state.clips.list.iter_mut().find(|c| c.id == id) {
        c.held_by = held_by.to_vec();
    }
}

pub(crate) fn forget(inner: &Inner, id: Id) {
    {
        let mut state = inner.state();
        state.clips.list.retain(|c| c.id != id);
        state.clips.forgotten.push_back(id);
        if state.clips.forgotten.len() > 128 {
            state.clips.forgotten.pop_front();
        }
    }
    inner.emit("clips", list(inner));
}

pub(crate) fn forget_device(inner: &Inner, device: DeviceId) {
    inner.state().clips.list.retain(|c| c.origin != device);
}
