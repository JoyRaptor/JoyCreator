//! The omniclip: one list, newest first, no content twice. Held in memory only.

use std::{
    collections::{HashMap, HashSet, VecDeque},
    fs,
    sync::Arc,
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};

use joyportal_contract::{
    DeviceId, Id, Message, Right,
    clip::{Marks, NotSecret},
    messages::{ClipHeld, ClipKind, ClipOffer, ClipPaste, ClipWant},
    names::RelPath,
    wire::{List, Private},
};
use joyportal_link::Talk;
use serde_json::{Value, json};
use sha2::{Digest, Sha256};

use crate::{
    colors,
    commands::id_of,
    core::{Inner, hex, random},
    host::NOT_HERE,
    pictures,
    watch::base64,
};

/// The most clips kept.
const KEPT: usize = 100;
/// Text up to this travels with the offer; the rest is fetched on use.
const INLINE: usize = 16 * 1024;
/// The largest text the omniclip carries.
const TEXT_MAX: usize = 16 << 20;
/// How much of a text the list shows, in characters.
const PREVIEW: usize = 600;
/// All pictures held at once, in bytes. Past it the oldest unpinned ones let go.
const PICTURES_HELD: usize = 128 << 20;
/// The largest small picture a screen may ask for.
const SIDE_MAX: u64 = 1024;
/// The largest clip that is taken in pieces.
pub(crate) const FETCH_MAX: u64 = pictures::BYTES_MAX as u64;
const GONE: &str = "That clip is not there any more.";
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
    /// Characters in `text`, counted once.
    chars: usize,
    /// The PNG of a picture, when it is here. In memory only, like the text.
    picture: Option<Arc<Vec<u8>>>,
    /// Width and height of a picture; 0 until it has been here.
    shape: (u32, u32),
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
    /// Clips wanted on this clipboard as soon as they are here.
    pub wanted: HashSet<[u8; 16]>,
    /// Clips whose whole text a screen waits to show.
    reading: HashSet<[u8; 16]>,
    /// Clips that came in as the newest copy without their content: pasted when here, if still the newest.
    newest: HashSet<[u8; 16]>,
    /// Small pictures a screen waits for, and how large.
    small: HashMap<[u8; 16], u32>,
    /// Deleted a moment ago, for undo.
    deleted: Vec<(Instant, Clip)>,
}

impl Clips {
    /// Already on its way here, for whatever reason.
    fn asked(&self, id: Id) -> bool {
        self.wanted.contains(&id.0)
            || self.reading.contains(&id.0)
            || self.newest.contains(&id.0)
            || self.small.contains_key(&id.0)
    }

    /// Too many bytes of pictures: the oldest unpinned ones go. Our own cannot be served without their bytes and
    /// leave the list; one from elsewhere stays and can be fetched again.
    fn trim_pictures(&mut self, me: DeviceId) {
        let mut held = 0;
        self.list.retain_mut(|c| {
            let Some(bytes) = c.picture.as_ref().map(|p| p.len()) else {
                return true;
            };
            held += bytes;
            if held <= PICTURES_HELD || c.pinned {
                return true;
            }
            c.picture = None;
            c.origin != me
        });
    }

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

/// The shell saw text copied.
pub(crate) fn copied(inner: &Inner, text: &str, private: bool) {
    // What is marked private is not even kept.
    let marks = Marks { secret: private };
    if NotSecret::check(marks).is_none() || text.is_empty() {
        return;
    }
    if text.len() > TEXT_MAX {
        return inner.error("That copy is too large to share (over 16 MB of text). It stays on this device.");
    }
    let hash: [u8; 32] = Sha256::digest(text.as_bytes()).into();
    let offer = {
        let mut state = inner.state();
        if state.clips.set == Some(hash) {
            return;
        }
        state.clips.set = None;
        let mut clip = own(inner, ClipKind::Text, text.len(), hash);
        clip.chars = text.chars().count();
        clip.text = Some(text.into());
        add(inner, &mut state.clips, clip)
    };
    tell(inner, offer.map(Message::from));
    changed(inner);
}

/// The shell saw a picture copied, and put it in a PNG or JPEG file. Read now: the shell may then delete it.
pub(crate) fn copied_picture(inner: &Inner, path: &str, private: bool) -> Result<(), String> {
    // What is marked private is not even read.
    if NotSecret::check(Marks { secret: private }).is_none() {
        return Ok(());
    }
    let picture = pictures::read(path.as_ref())?;
    let hash: [u8; 32] = Sha256::digest(&picture.png).into();
    let offer = {
        let mut state = inner.state();
        if state.clips.set == Some(hash) {
            return Ok(());
        }
        state.clips.set = None;
        let mut clip = own(inner, ClipKind::Picture, picture.png.len(), hash);
        clip.shape = (picture.width, picture.height);
        clip.picture = Some(Arc::new(picture.png));
        add(inner, &mut state.clips, clip)
    };
    tell(inner, offer.map(Message::from));
    changed(inner);
    Ok(())
}

fn own(inner: &Inner, what: ClipKind, size: usize, hash: [u8; 32]) -> Clip {
    Clip {
        pinned: false,
        id: Id(random()),
        origin: inner.me,
        at_ms: now_ms(),
        what,
        size: size as u64,
        hash,
        held_by: vec![inner.me],
        text: None,
        chars: 0,
        picture: None,
        shape: (0, 0),
    }
}

/// On top of the list, once: the same content copied again moves up.
fn add(inner: &Inner, clips: &mut Clips, mut clip: Clip) -> Option<ClipOffer> {
    clip.pinned = clips.list.iter().any(|c| c.hash == clip.hash && c.pinned);
    clips.list.retain(|c| c.hash != clip.hash);
    let offer = offer_of(&clip, inner.me);
    clips.list.push(clip);
    clips.sort();
    clips.trim_pictures(inner.me);
    offer
}

/// To every device that is here, once each.
fn tell(inner: &Inner, message: Option<Message>) {
    if let Some(message) = message {
        let talks = inner.state().talks.clone();
        let mut told = HashSet::new();
        for t in talks.iter().rev().filter(|t| t.is_ready()) {
            if told.insert(t.peer()) {
                let _ = t.send(&message);
            }
        }
    }
}

/// The list changed: say so, and keep no picture file that the list no longer names.
pub(crate) fn changed(inner: &Inner) {
    sweep(inner);
    inner.emit("clips", list(inner));
}

/// The start of a text with its line breaks, and whether there is more.
fn preview(c: &Clip) -> (String, bool) {
    if c.what == ClipKind::Picture {
        let words = match c.shape {
            (0, _) => format!("Picture, {} KB", c.size / 1024 + 1),
            (w, h) => format!("Picture {w} \u{d7} {h}"),
        };
        return (words, false);
    }
    let Some(text) = &c.text else {
        return (format!("Long text, {} KB", c.size / 1024 + 1), true);
    };
    let shown = text
        .chars()
        .filter(|ch| *ch != '\r')
        .take(PREVIEW)
        .map(|ch| if ch.is_control() && ch != '\n' && ch != '\t' { ' ' } else { ch })
        .collect();
    (shown, text.chars().filter(|ch| *ch != '\r').nth(PREVIEW).is_some())
}

pub(crate) fn list(inner: &Inner) -> Value {
    let colors = inner.colors_now();
    let state = inner.state();
    let list = state.clips.list.iter().map(|c| {
        let kind = match c.what {
            ClipKind::Text => "text",
            ClipKind::Picture => "picture",
            ClipKind::Files => "files",
        };
        let on: Vec<String> = c.held_by.iter().map(|d| hex(&d.0)).collect();
        let (preview, more) = preview(c);
        let mut item = json!({"id": hex(&c.id.0), "kind": kind, "preview": preview, "at": c.at_ms,
                              "on": on, "pinned": c.pinned, "color": colors::value(colors.get(&c.origin))});
        if more {
            item["cut"] = true.into();
        }
        if c.text.is_some() {
            item["chars"] = c.chars.into();
        }
        if c.what == ClipKind::Picture {
            (item["width"], item["height"], item["size"]) =
                (c.shape.0.into(), c.shape.1.into(), c.size.into());
        }
        item
    });
    Value::Array(list.collect())
}

/// Put text on this computer's clipboard.
fn paste(inner: &Inner, hash: [u8; 32], text: &str) -> Result<(), String> {
    inner.state().clips.set = Some(hash);
    inner.host.set_clipboard(text)
}

/// Put a picture on this device's clipboard. A device whose shell cannot do that itself (Android) gets a PNG in the
/// engine's own folder and the event `paste_picture`.
fn paste_picture(inner: &Inner, hash: [u8; 32], png: &[u8]) -> Result<(), String> {
    inner.state().clips.set = Some(hash);
    match inner.host.set_clipboard_picture(png) {
        Err(why) if why == NOT_HERE => {}
        done => return done,
    }
    let folder = inner.data_dir.join("paste");
    let file = folder.join(format!("{}.png", hex(&hash)));
    let _ = fs::remove_dir_all(&folder);
    fs::create_dir_all(&folder)
        .and_then(|()| fs::write(&file, png))
        .map_err(|e| format!("the picture could not be written: {e}"))?;
    inner.emit("paste_picture", json!({"path": file.to_string_lossy()}));
    Ok(())
}

/// Delete picture files of clips that are gone.
pub(crate) fn sweep(inner: &Inner) {
    let Ok(files) = fs::read_dir(inner.data_dir.join("paste")) else {
        return;
    };
    let kept: HashSet<String> = {
        let state = inner.state();
        let kept = state.clips.list.iter();
        kept.map(|c| format!("{}.png", hex(&c.hash))).collect()
    };
    for file in files.flatten() {
        if !kept.contains(&*file.file_name().to_string_lossy()) {
            let _ = fs::remove_file(file.path());
        }
    }
}

fn holders(c: &Clip) -> Vec<DeviceId> {
    let mut holders = vec![c.origin];
    holders.extend(c.held_by.iter().copied().filter(|d| *d != c.origin));
    holders
}

pub(crate) fn use_clip(inner: &Inner, id: &str) -> Result<(), String> {
    let id = id_of(id).ok_or(GONE)?;
    let (what, text, picture, hash, holders) = {
        let state = inner.state();
        let c = state.clips.list.iter().find(|c| c.id == id).ok_or(GONE)?;
        (c.what, c.text.clone(), c.picture.clone(), c.hash, holders(c))
    };
    match (what, text, picture) {
        (ClipKind::Files, ..) => Err("Copied files cannot be used from here yet.".into()),
        (_, Some(text), _) => paste(inner, hash, &text),
        (_, _, Some(png)) => paste_picture(inner, hash, &png),
        _ => fetch(inner, id, holders, |clips, id| {
            clips.wanted.insert(id);
        }),
    }
}

/// Ask a device that has it for the whole clip, once; `mark` says what it is wanted for.
fn fetch(
    inner: &Inner,
    id: Id,
    holders: Vec<DeviceId>,
    mark: impl FnOnce(&mut Clips, [u8; 16]),
) -> Result<(), String> {
    {
        let mut state = inner.state();
        let asked = state.clips.asked(id);
        mark(&mut state.clips, id.0);
        if asked {
            return Ok(());
        }
    }
    for holder in holders.into_iter().filter(|d| *d != inner.me) {
        let want = ClipWant {
            req: Id(random()),
            clip: id,
            path: RelPath::new(Vec::new()).map_err(|_| GONE)?,
            from: 0,
            seen: None,
        };
        if crate::remote::want_clip(inner, holder, want) {
            return Ok(());
        }
    }
    gave_up(inner, id);
    Err("The device that has it cannot be reached.".into())
}

/// The whole text, now if it is here, else as the event `clip_text` when it has come.
pub(crate) fn full_text(inner: &Inner, id: &str) -> Result<Value, String> {
    let id = id_of(id).ok_or(GONE)?;
    let holders = {
        let state = inner.state();
        let c = state.clips.list.iter().find(|c| c.id == id).ok_or(GONE)?;
        if c.what != ClipKind::Text {
            return Err("That clip is not text.".into());
        }
        if let Some(text) = &c.text {
            return Ok(json!({"text": &**text}));
        }
        holders(c)
    };
    fetch(inner, id, holders, |clips, id| {
        clips.reading.insert(id);
    })?;
    Ok(json!({"pending": true}))
}

/// A small JPEG of a picture, now if it is here, else as the event `clip_picture` when it has come.
pub(crate) fn small_picture(inner: &Inner, id: &str, side: u64) -> Result<Value, String> {
    let id = id_of(id).ok_or(GONE)?;
    let side = side.clamp(16, SIDE_MAX) as u32;
    let (picture, holders) = {
        let state = inner.state();
        let c = state.clips.list.iter().find(|c| c.id == id).ok_or(GONE)?;
        if c.what != ClipKind::Picture {
            return Err("That clip is not a picture.".into());
        }
        (c.picture.clone(), holders(c))
    };
    if let Some(png) = picture {
        return Ok(json!({"jpeg": base64(&pictures::small_jpeg(&png, side)?)}));
    }
    fetch(inner, id, holders, |clips, id| {
        let wanted = clips.small.entry(id).or_insert(side);
        *wanted = (*wanted).max(side);
    })?;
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
        if c.text.is_none() && c.picture.is_none() {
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
        clips.trim_pictures(inner.me);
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
    changed(inner);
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
        clips.trim_pictures(inner.me);
    }
    changed(inner);
    Ok(())
}

/// A fetch that will not finish.
pub(crate) fn gave_up(inner: &Inner, id: Id) {
    let mut state = inner.state();
    state.clips.wanted.remove(&id.0);
    state.clips.reading.remove(&id.0);
    state.clips.newest.remove(&id.0);
    state.clips.small.remove(&id.0);
}

/// The whole of a clip, for a device that asks: a text's bytes or a picture's PNG.
pub(crate) fn bytes_of(inner: &Inner, id: Id) -> Option<Arc<Vec<u8>>> {
    let state = inner.state();
    let c = state.clips.list.iter().find(|c| c.id == id)?;
    let text = || c.text.as_ref().map(|t| Arc::new(t.as_bytes().to_vec()));
    c.picture.clone().or_else(text)
}

/// A device now has the whole of a clip of ours: tell the others who holds it.
pub(crate) fn served(inner: &Inner, id: Id, by: DeviceId) {
    let held = {
        let mut state = inner.state();
        let me = inner.me;
        let found = state.clips.list.iter_mut().find(|c| c.id == id);
        let Some(c) = found.filter(|c| c.origin == me) else {
            return;
        };
        if c.held_by.contains(&by) || c.held_by.len() >= 32 {
            return;
        }
        c.held_by.push(by);
        c.held_by.clone()
    };
    if let Ok(held_by) = List::new(held) {
        tell(inner, Some(ClipHeld { clip: id, held_by }.into()));
    }
    inner.emit("clips", list(inner));
}

/// The whole of a clip has come. Nothing is used of it unless its fingerprint is the offered one.
pub(crate) fn fetched(inner: &Inner, id: Id, bytes: Vec<u8>) {
    enum Came {
        Picture(Arc<Vec<u8>>),
        Text(Arc<str>),
    }
    let hash: [u8; 32] = Sha256::digest(&bytes).into();
    let (came, wanted, read, newest, small) = {
        let mut state = inner.state();
        let clips = &mut state.clips;
        let wanted = clips.wanted.remove(&id.0);
        let read = clips.reading.remove(&id.0);
        let newest = clips.newest.remove(&id.0) && clips.list.first().is_some_and(|c| c.id == id);
        let small = clips.small.remove(&id.0);
        let Some(clip) = clips.list.iter_mut().find(|c| c.id == id && c.hash == hash) else {
            return;
        };
        let came = if clip.what == ClipKind::Picture {
            let Ok(shape) = pictures::size_of_png(&bytes) else {
                return;
            };
            clip.shape = shape;
            let png = Arc::new(bytes);
            clip.picture = Some(png.clone());
            Came::Picture(png)
        } else {
            let Ok(text) = String::from_utf8(bytes) else {
                return;
            };
            let text: Arc<str> = text.into();
            clip.chars = text.chars().count();
            clip.text = Some(text.clone());
            Came::Text(text)
        };
        if !clip.held_by.contains(&inner.me) {
            clip.held_by.push(inner.me);
        }
        clips.trim_pictures(inner.me);
        (came, wanted, read, newest, small)
    };
    let done = match &came {
        Came::Picture(png) => {
            if let Some(side) = small
                && let Ok(jpeg) = pictures::small_jpeg(png, side)
            {
                inner.emit(
                    "clip_picture",
                    json!({"id": hex(&id.0), "jpeg": base64(&jpeg)}),
                );
            }
            (wanted || newest).then(|| paste_picture(inner, hash, png))
        }
        Came::Text(text) => {
            if read {
                inner.emit("clip_text", json!({"id": hex(&id.0), "text": &**text}));
            }
            (wanted || newest).then(|| paste(inner, hash, text))
        }
    };
    // Without a clipboard of its own, only a wish of the person's is worth a word.
    if let Some(Err(why)) = done.filter(|_| wanted) {
        inner.error(&format!("The clipboard was not set: {why}"));
    }
    changed(inner);
}

pub(crate) fn offered(inner: &Inner, m: &ClipOffer) {
    // Files wait until the shells can use them.
    let too_large = m.size > FETCH_MAX;
    if m.what == ClipKind::Files || too_large {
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
            chars: m.text.as_ref().map_or(0, |t| t.reveal().chars().count()),
            picture: None,
            shape: (0, 0),
            pinned: false,
        };
        let mut news = true;
        if let Some(mut old) = old {
            for d in old.held_by.drain(..) {
                if !clip.held_by.contains(&d) {
                    clip.held_by.push(d);
                }
            }
            if clip.text.is_none() {
                (clip.text, clip.chars) = (old.text.take(), old.chars);
            }
            if old.picture.is_some() {
                (clip.picture, clip.shape) = (old.picture.take(), old.shape);
            }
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
        let found = clips.list.iter().find(|c| c.id == id);
        let paste_it = found
            .filter(|_| news && newest && fresh)
            .map(|c| (c.text.clone(), c.picture.clone(), holders(c)));
        clips.trim_pictures(inner.me);
        paste_it.map(|p| (id, p))
    };
    // A device without a clipboard of its own has nothing to report here.
    match paste_it {
        Some((_, (Some(text), _, _))) => drop(paste(inner, m.hash, &text)),
        Some((_, (_, Some(png), _))) => drop(paste_picture(inner, m.hash, &png)),
        // The newest copy anywhere is what pastes: a long text or a picture is fetched for that at once.
        Some((id, (None, None, holders))) => {
            let _ = fetch(inner, id, holders, |clips, id| {
                clips.newest.insert(id);
            });
        }
        None => {}
    }
    changed(inner);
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
    changed(inner);
}

pub(crate) fn forget_device(inner: &Inner, device: DeviceId) {
    inner.state().clips.list.retain(|c| c.origin != device);
    sweep(inner);
}
