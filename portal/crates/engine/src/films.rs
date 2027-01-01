//! The home theater on a pad, on both ends (contract 1.25, "Films"; `PADS.md`). The computer asks its Kodi while a device
//! watches, and tells only what changed. The device with the pad keeps the pictures among its previews.

use std::{
    collections::{HashMap, HashSet, VecDeque},
    path::PathBuf,
    sync::Arc,
    thread,
    time::{Duration, Instant},
};

use joyportal_contract::{
    DeviceId, Id, Message, Right,
    messages::{Cancel, Fail, FilmAct, FilmAsk, FilmPicture, FilmSaid},
    wire::{Bytes, Line, Private},
};
use joyportal_explore::preview::Made;
use joyportal_link::{Talk, lock};
use serde_json::{Value, json};
use sha2::{Digest, Sha256};

use crate::{
    core::{Inner, hex, random},
    kodi::{self, Film, ITEMS_MAX},
};

const WORDS_MAX: usize = 400;
/// The largest picture on the wire, and a piece of it.
const PICTURE_MAX: usize = 1 << 20;
const PIECE: usize = 60_000;
/// How many pictures the computer remembers the names of.
const TOLD_MAX: usize = 600;
/// How often Kodi is asked while somebody watches, and how often it is looked for while it is not open.
const EVERY: Duration = Duration::from_millis(1000);
const SEEK_KODI: Duration = Duration::from_secs(3);
/// A place this far from where it must be by now is a jump.
const JUMP: u64 = 1500;
/// Posters are shown together as they come, not one by one.
const TOGETHER: Duration = Duration::from_millis(400);
const AWAY: &str = "That device cannot be reached right now.";
const LOCKED: &str = "That computer is locked.";

/// What a picture is for: how large it is made.
#[derive(Clone, Copy, PartialEq, Eq)]
enum Use {
    Wide,
    Logo,
    Poster,
}

#[derive(Default)]
pub(crate) struct Films {
    // On the computer.
    watchers: Vec<(Arc<Talk>, Id)>,
    running: bool,
    /// What the watchers were told, and when; `Some((None, _))`: that nothing runs.
    told: Option<(Option<Film>, Instant)>,
    /// The pictures told of: our name, Kodi's name, what for. The newest last.
    arts: VecDeque<(String, String, Use)>,
    /// Who is being sent pictures.
    sending: HashSet<[u8; 16]>,
    // On the device with the pad.
    /// Whom the page watches, also while they cannot be reached.
    wished: HashSet<DeviceId>,
    ours: HashMap<[u8; 16], Asked>,
    seen: HashMap<DeviceId, (Value, Instant)>,
    found: HashMap<DeviceId, Hunt>,
    /// Pictures that the computer does not have.
    none: HashSet<(DeviceId, String)>,
    /// Pictures on their way.
    coming: HashMap<([u8; 16], String), Vec<u8>>,
}

#[derive(Clone)]
struct Asked {
    of: DeviceId,
    act: FilmAct,
    talk: Arc<Talk>,
    words: String,
    /// Pictures of what was found, not of what runs.
    hunt: bool,
}

struct Hunt {
    words: String,
    items: Vec<Value>,
    shown: Instant,
}

// ---------------------------------------------------------------- on the computer

fn locked(inner: &Inner) -> bool {
    inner.host.screen_locked() == Some(true)
}

fn say(talk: &Talk, req: Id, act: FilmAct, said: &Value) -> Result<(), Fail> {
    let said = Private::new(said.to_string()).map_err(|_| Fail::Unable)?;
    talk.send(&FilmSaid { req, act, said }.into()).map_err(|_| Fail::Unable)
}

/// Our name for a picture of Kodi's, remembered so that it can be asked for.
fn name_of(films: &mut Films, art: &str, what: Use) -> String {
    if art.is_empty() {
        return String::new();
    }
    let name = hex(&Sha256::digest(format!("{} {art}", what as u8))[..16]);
    films.arts.retain(|(n, ..)| *n != name);
    films.arts.push_back((name.clone(), art.to_owned(), what));
    if films.arts.len() > TOLD_MAX {
        films.arts.pop_front();
    }
    name
}

/// Where it is by now.
fn by_now(film: &Film, since: Instant) -> u64 {
    let at = film.at + if film.playing { since.elapsed().as_millis() as u64 } else { 0 };
    if film.length == 0 { at } else { at.min(film.length) }
}

fn told(films: &mut Films) -> Value {
    let Some((Some(film), since)) = films.told.clone() else { return json!({}) };
    let (wide, logo) = (name_of(films, &film.wide, Use::Wide), name_of(films, &film.logo, Use::Logo));
    json!({"title": film.title, "sub": film.sub, "at": by_now(&film, since), "length": film.length,
        "playing": film.playing, "wide": wide, "logo": logo})
}

fn tell(inner: &Inner, now: Option<Film>) {
    let mut films = lock(&inner.films);
    let same = match (&films.told, &now) {
        (Some((None, _)), None) => true,
        (Some((Some(was), since)), Some(now)) => {
            let jumped = by_now(was, *since).abs_diff(now.at) >= JUMP;
            !jumped && Film { at: 0, ..was.clone() } == Film { at: 0, ..now.clone() }
        }
        _ => false,
    };
    if same {
        return;
    }
    films.told = Some((now, Instant::now()));
    let said = told(&mut films);
    for (talk, req) in &films.watchers {
        // A right taken back is refused by the door.
        let _ = say(talk, *req, FilmAct::Watch, &said);
    }
}

/// Runs while somebody watches, and holds the one lasting connection to Kodi.
fn mind(inner: &Arc<Inner>) {
    let mut line: Option<kodi::Line> = None;
    let mut known: Option<Film> = None;
    loop {
        {
            let mut films = lock(&inner.films);
            if films.watchers.is_empty() || inner.stopping() {
                films.running = false;
                films.told = None;
                return;
            }
        }
        if locked(inner) {
            line = None;
        } else if line.is_none() {
            line = inner.host.kodi().and_then(|k| kodi::Line::open(k.port).ok());
        }
        let said = line.as_mut().map(|l| l.film(known.as_ref()));
        if matches!(said, Some(Err(_))) {
            line = None;
        }
        // It may have been locked while Kodi answered.
        let now = said.and_then(Result::ok).flatten().filter(|_| !locked(inner));
        known.clone_from(&now);
        tell(inner, now);
        let until = Instant::now() + if line.is_some() { EVERY } else { SEEK_KODI };
        let slice = Duration::from_millis(200);
        while Instant::now() < until && !inner.stopping() && !lock(&inner.films).watchers.is_empty() {
            let Some(l) = &mut line else {
                thread::sleep(slice);
                continue;
            };
            match l.wait(slice) {
                Ok(false) => {}
                // Another film may run: its name is asked for again.
                Ok(true) => {
                    known = None;
                    break;
                }
                Err(_) => {
                    line = None;
                    break;
                }
            }
        }
    }
}

fn watched(inner: &Arc<Inner>, talk: &Arc<Talk>, req: Id) -> Result<(), Fail> {
    let begin = {
        let mut films = lock(&inner.films);
        films.watchers.retain(|(t, _)| t.peer() != talk.peer());
        films.watchers.push((talk.clone(), req));
        if films.told.is_some() {
            let said = told(&mut films);
            say(talk, req, FilmAct::Watch, &said)?;
        }
        !std::mem::replace(&mut films.running, true)
    };
    let me = inner.clone();
    if begin && !inner.spawn("portal-films", move || mind(&me)) {
        let mut films = lock(&inner.films);
        films.running = false;
        films.watchers.clear();
        return Err(Fail::Busy);
    }
    Ok(())
}

fn line(inner: &Inner) -> Result<kodi::Line, String> {
    if locked(inner) {
        return Err(LOCKED.into());
    }
    let here = inner.host.kodi().ok_or("That device has no Kodi to ask.")?;
    kodi::Line::open(here.port)
}

fn find(inner: &Inner, words: &str) -> Result<Value, String> {
    let all = line(inner)?.find(words)?;
    if locked(inner) {
        return Err(LOCKED.into());
    }
    let mut films = lock(&inner.films);
    let items = all.into_iter().map(|f| {
        let art = name_of(&mut films, &f.art, Use::Poster);
        json!({"id": f.id, "name": f.name, "sub": f.sub, "art": art})
    });
    Ok(Value::Array(items.collect()))
}

/// A picture of Kodi's, made small; empty when there is none.
fn made(line: &mut kodi::Line, folders: &[PathBuf], art: &str, what: Use) -> Vec<u8> {
    let small = line.picture(art, folders).and_then(|bytes| {
        match what {
            Use::Wide => crate::pictures::small_jpeg(&bytes, 1080),
            // A poster stands: this is about 360 wide.
            Use::Poster => crate::pictures::small_jpeg(&bytes, 540),
            Use::Logo => crate::pictures::small_png(&bytes, 640),
        }
        .ok()
    });
    small.filter(|b| b.len() <= PICTURE_MAX).unwrap_or_default()
}

fn send_pictures(inner: &Inner, talk: &Talk, req: Id, names: &[String]) -> Result<(), Fail> {
    let mut line = line(inner).ok();
    let folders = inner.host.kodi().map(|k| k.pictures).unwrap_or_default();
    for (i, name) in names.iter().enumerate() {
        let known = lock(&inner.films).arts.iter().find(|(n, ..)| n == name).cloned();
        let bytes = match (&mut line, known) {
            (Some(l), Some((_, art, what))) if !locked(inner) => made(l, &folders, &art, what),
            _ => Vec::new(),
        };
        let left = (names.len() - 1 - i) as u8;
        let mut pieces = bytes.chunks(PIECE).peekable();
        loop {
            if !lock(&inner.films).sending.contains(&req.0) {
                return Ok(());
            }
            let bytes = Bytes::new(pieces.next().unwrap_or(&[]).to_vec()).map_err(|_| Fail::Unable)?;
            let end = pieces.peek().is_none();
            let name = Line::new(name.clone()).map_err(|_| Fail::Unable)?;
            if !crate::remote::push(inner, talk, &FilmPicture { req, name, left, end, bytes }.into()) {
                return Ok(());
            }
            if end {
                break;
            }
        }
    }
    Ok(())
}

fn is_name(name: &str) -> bool {
    name.len() == 32 && name.bytes().all(|b| matches!(b, b'0'..=b'9' | b'a'..=b'f'))
}

fn names(what: &str) -> Option<Vec<String>> {
    let names: Vec<String> = serde_json::from_str(what).ok()?;
    (!names.is_empty() && names.len() <= ITEMS_MAX && names.iter().all(|n| is_name(n))).then_some(names)
}

pub(crate) fn asked(inner: &Arc<Inner>, talk: &Arc<Talk>, m: FilmAsk) {
    let (t, req) = (talk.clone(), m.req);
    if m.act == FilmAct::Watch {
        // At once, so that a cancel right behind it finds it. Only the thread that it begins takes time.
        if let Err(why) = watched(inner, talk, req) {
            let _ = talk.send(&joyportal_contract::messages::Failed { req, why }.into());
        }
        return;
    }
    if m.act == FilmAct::Pictures {
        lock(&inner.films).sending.insert(req.0);
    }
    crate::remote::serve_long(inner, talk, req, move |inner| {
        let what = m.what.reveal();
        let done = |did: Result<(), String>| match did {
            Ok(()) => json!({}),
            Err(why) => json!({"error": why}),
        };
        match m.act {
            FilmAct::Seek => say(&t, req, m.act, &done(line(inner).and_then(|mut l| l.seek(m.at_ms)))),
            FilmAct::Play => say(&t, req, m.act, &done(line(inner).and_then(|mut l| l.play(what)))),
            FilmAct::Find if what.len() <= WORDS_MAX => {
                let said = match find(inner, what.trim()) {
                    Ok(items) => json!({"items": items}),
                    Err(why) => json!({"items": [], "error": why}),
                };
                say(&t, req, m.act, &said)
            }
            FilmAct::Pictures => {
                let did = names(what).ok_or(Fail::Unable).and_then(|names| send_pictures(inner, &t, req, &names));
                lock(&inner.films).sending.remove(&req.0);
                did
            }
            FilmAct::Find | FilmAct::Watch => Err(Fail::Unable),
        }
    });
}

pub(crate) fn cancelled(inner: &Inner, peer: DeviceId, req: Id) {
    let mut films = lock(&inner.films);
    films.watchers.retain(|(t, r)| !(*r == req && t.peer() == peer));
    films.sending.remove(&req.0);
}

/// It may not control this computer any more.
pub(crate) fn lost(inner: &Inner, peer: DeviceId) {
    lock(&inner.films).watchers.retain(|(t, _)| t.peer() != peer);
}

pub(crate) fn closed(inner: &Inner, talk: &Arc<Talk>) {
    let gone = {
        let mut films = lock(&inner.films);
        films.watchers.retain(|(t, _)| !Arc::ptr_eq(t, talk));
        let mine: Vec<[u8; 16]> = films.ours.iter().filter(|(_, a)| Arc::ptr_eq(&a.talk, talk)).map(|(k, _)| *k).collect();
        let watching = mine.iter().any(|k| films.ours[k].act == FilmAct::Watch);
        films.coming.retain(|(k, _), _| !mine.contains(k));
        films.ours.retain(|k, _| !mine.contains(k));
        watching && films.seen.remove(&talk.peer()).is_some()
    };
    if gone {
        inner.emit("film", json!({"to": hex(&talk.peer().0)}));
    }
}

// ---------------------------------------------------------------- on the device with the pad

fn ask(inner: &Inner, to: DeviceId, act: FilmAct, at_ms: u32, what: &str, hunt: bool) -> Result<(), String> {
    if !inner.state().you_may.get(&to).is_some_and(|r| r.has(Right::Control)) {
        return Err("That device does not let this one control it.".into());
    }
    let req = Id(random());
    let words = what.to_owned();
    let what = Private::new(what.trim().to_owned()).map_err(|_| "That is too long.")?;
    let ask = Message::from(FilmAsk { req, act, at_ms, what });
    let talk = inner.talk_for(to, &ask).ok_or(AWAY)?;
    if !talk.knows(ask.kind()) {
        return Err("That computer needs the newest Joy Portal for its films.".into());
    }
    // Remembered first: the answer may be quicker than we are. Of a watch and of a search only the newest counts, and
    // a new search needs none of the older one's pictures.
    let old: Vec<[u8; 16]> = {
        let mut films = lock(&inner.films);
        let over = |a: &Asked| {
            a.of == to
                && match act {
                    FilmAct::Watch => a.act == act,
                    FilmAct::Find => a.act == act || a.act == FilmAct::Pictures && a.hunt,
                    _ => false,
                }
        };
        let old: Vec<[u8; 16]> = films.ours.iter().filter(|(_, a)| over(a)).map(|(k, _)| *k).collect();
        films.ours.retain(|k, _| !old.contains(k));
        films.coming.retain(|(k, _), _| !old.contains(k));
        films.ours.insert(req.0, Asked { of: to, act, talk: talk.clone(), words, hunt });
        old
    };
    for k in old {
        let _ = talk.send(&Cancel { req: Id(k) }.into());
    }
    talk.send(&ask).map_err(|_| {
        lock(&inner.films).ours.remove(&req.0);
        AWAY.to_owned()
    })
}

fn unwatch(inner: &Inner, to: DeviceId) {
    let old: Vec<([u8; 16], Arc<Talk>)> = {
        let mut films = lock(&inner.films);
        films.wished.remove(&to);
        films.seen.remove(&to);
        let watch = films.ours.iter().filter(|(_, a)| a.of == to && a.act == FilmAct::Watch);
        let old: Vec<_> = watch.map(|(k, a)| (*k, a.talk.clone())).collect();
        films.ours.retain(|k, _| !old.iter().any(|(o, _)| o == k));
        old
    };
    for (k, talk) in old {
        let _ = talk.send(&Cancel { req: Id(k) }.into());
    }
}

/// It can be reached again, or said anew what we may: what the page watches is asked for, unless it was already.
pub(crate) fn again(inner: &Inner, to: DeviceId) {
    let wanted = {
        let films = lock(&inner.films);
        films.wished.contains(&to) && !films.ours.values().any(|a| a.of == to && a.act == FilmAct::Watch)
    };
    if wanted {
        let _ = ask(inner, to, FilmAct::Watch, 0, "", false);
    }
}

/// `film {to, watch}`, `film {to, do: seek, at}`, `film {to, do: play, id}` and `film_find {to, words}`.
pub(crate) fn command(inner: &Inner, to: DeviceId, cmd: &str, args: &Value) -> Result<Value, String> {
    if cmd == "film_find" {
        let words = args["words"].as_str().unwrap_or("");
        if words.len() > WORDS_MAX {
            return Err("Type what to look for, in a few words.".into());
        }
        ask(inner, to, FilmAct::Find, 0, words, false)?;
        return Ok(json!({}));
    }
    match (args["do"].as_str(), args["watch"].as_bool()) {
        (Some("seek"), _) => {
            let at = args["at"].as_f64().filter(|a| *a >= 0.0).ok_or("\"at\" is missing.")?;
            ask(inner, to, FilmAct::Seek, at as u32, "", false)?;
        }
        (Some("play"), _) => {
            let id = args["id"].as_str().filter(|id| kodi::named(id).is_some()).ok_or("That is not a film.")?;
            ask(inner, to, FilmAct::Play, 0, id, false)?;
        }
        (None, Some(true)) => {
            lock(&inner.films).none.retain(|(of, _)| *of != to);
            ask(inner, to, FilmAct::Watch, 0, "", false)?;
            lock(&inner.films).wished.insert(to);
        }
        (None, Some(false)) => unwatch(inner, to),
        _ => return Err("That is not something a film does.".into()),
    }
    Ok(json!({}))
}

/// This device's own name for that picture. The other's word never names a file here.
fn key(of: DeviceId, name: &str) -> String {
    hex(&Sha256::digest(format!("film {} {name}", hex(&of.0)))[..16])
}

/// The picture as the page finds it, or empty. What is not here yet goes on the list.
fn shown(inner: &Arc<Inner>, of: DeviceId, name: &Value, missing: &mut Vec<String>) -> Value {
    let Some(name) = name.as_str().filter(|n| is_name(n)) else { return "".into() };
    if let Some(kept) = crate::explore::explorer(inner).kept_picture(&key(of, name)) {
        return kept["file"].clone();
    }
    if !missing.iter().any(|m| m == name) {
        missing.push(name.to_owned());
    }
    "".into()
}

fn show_film(inner: &Arc<Inner>, of: DeviceId, missing: &mut Vec<String>) {
    let Some((mut said, since)) = lock(&inner.films).seen.get(&of).cloned() else { return };
    if said["title"].is_string() {
        for k in ["wide", "logo"] {
            said[k] = shown(inner, of, &said[k], missing);
        }
        if said["playing"] == true {
            let (at, length) = (said["at"].as_u64().unwrap_or(0), said["length"].as_u64().unwrap_or(0));
            let at = at + since.elapsed().as_millis() as u64;
            said["at"] = if length == 0 { at } else { at.min(length) }.into();
        }
    }
    inner.emit("film", said);
}

fn show_found(inner: &Arc<Inner>, of: DeviceId, missing: &mut Vec<String>) {
    let (words, mut items) = {
        let mut films = lock(&inner.films);
        let Some(hunt) = films.found.get_mut(&of) else { return };
        hunt.shown = Instant::now();
        (hunt.words.clone(), hunt.items.clone())
    };
    for item in &mut items {
        item["art"] = shown(inner, of, &item["art"], missing);
    }
    inner.emit("film_find", json!({"to": hex(&of.0), "words": words, "items": items}));
}

fn fetch(inner: &Inner, of: DeviceId, mut missing: Vec<String>, hunt: bool) {
    {
        let films = lock(&inner.films);
        missing.retain(|n| !films.none.contains(&(of, n.clone())));
    }
    missing.truncate(ITEMS_MAX);
    if !missing.is_empty() {
        let _ = ask(inner, of, FilmAct::Pictures, 0, &json!(missing).to_string(), hunt);
    }
}

fn line_of(v: &Value) -> String {
    v.as_str().unwrap_or("").chars().filter(|c| !c.is_control()).take(300).collect()
}

/// Only what we know, in the form we know: nothing else of the other device reaches the page.
fn film_of(of: DeviceId, said: &Value) -> Value {
    let (title, to) = (line_of(&said["title"]), hex(&of.0));
    if title.is_empty() {
        return json!({"to": to});
    }
    let ms = |k: &str| said[k].as_u64().unwrap_or(0).min(u64::from(u32::MAX));
    json!({"to": to, "title": title, "sub": line_of(&said["sub"]), "at": ms("at"), "length": ms("length"),
        "playing": said["playing"] == true, "wide": said["wide"], "logo": said["logo"]})
}

pub(crate) fn said_came(inner: &Arc<Inner>, peer: DeviceId, m: &FilmSaid) {
    let asked = {
        let mut films = lock(&inner.films);
        let Some(asked) = films.ours.get(&m.req.0).filter(|a| a.of == peer && a.act == m.act).cloned() else { return };
        if m.act != FilmAct::Watch {
            films.ours.remove(&m.req.0);
        }
        asked
    };
    let Ok(said) = serde_json::from_str::<Value>(m.said.reveal()) else { return };
    let error = line_of(&said["error"]);
    let mut missing = Vec::new();
    match m.act {
        FilmAct::Watch => {
            lock(&inner.films).seen.insert(peer, (film_of(peer, &said), Instant::now()));
            show_film(inner, peer, &mut missing);
            fetch(inner, peer, missing, false);
        }
        FilmAct::Find if !error.is_empty() => found_none(inner, peer, &asked.words, &error),
        FilmAct::Find => {
            let item = |i: &Value| {
                let id = i["id"].as_str().filter(|id| kodi::named(id).is_some())?;
                Some(json!({"id": id, "name": line_of(&i["name"]), "sub": line_of(&i["sub"]), "art": i["art"]}))
            };
            let items = said["items"].as_array().into_iter().flatten().filter_map(item).take(ITEMS_MAX).collect();
            lock(&inner.films).found.insert(peer, Hunt { words: asked.words, items, shown: Instant::now() });
            show_found(inner, peer, &mut missing);
            fetch(inner, peer, missing, true);
        }
        act if !error.is_empty() => failed(inner, peer, act, &error),
        _ => {}
    }
}

fn found_none(inner: &Inner, peer: DeviceId, words: &str, error: &str) {
    lock(&inner.films).found.remove(&peer);
    inner.emit("film_find", json!({"to": hex(&peer.0), "words": words, "items": [], "error": error}));
}

fn failed(inner: &Inner, peer: DeviceId, act: FilmAct, error: &str) {
    let act = if act == FilmAct::Seek { "seek" } else { "play" };
    inner.emit("film_failed", json!({"to": hex(&peer.0), "do": act, "error": error}));
}

pub(crate) fn picture_came(inner: &Arc<Inner>, peer: DeviceId, m: &FilmPicture) {
    let name = m.name.as_str().to_owned();
    let (hunt, bytes, last) = {
        let mut films = lock(&inner.films);
        let ours = films.ours.get(&m.req.0).filter(|a| a.of == peer && a.act == FilmAct::Pictures);
        let Some(hunt) = ours.map(|a| a.hunt) else { return };
        let slot = films.coming.entry((m.req.0, name.clone())).or_default();
        slot.extend_from_slice(m.bytes.as_slice());
        // Too large: never taken, however it goes on.
        slot.truncate(PICTURE_MAX + 1);
        if !m.end {
            return;
        }
        let bytes = films.coming.remove(&(m.req.0, name.clone())).unwrap_or_default();
        if m.left == 0 {
            films.ours.remove(&m.req.0);
            films.coming.retain(|(k, _), _| *k != m.req.0);
        }
        (hunt, bytes, m.left == 0)
    };
    let ext = match bytes.get(..4) {
        _ if bytes.len() > PICTURE_MAX => "",
        Some([0xff, 0xd8, ..]) => "jpg",
        Some([0x89, b'P', b'N', b'G']) => "png",
        _ => "",
    };
    let made = Made { form: "picture".into(), ext: ext.into(), bytes, more: Value::Null };
    let kept = is_name(&name)
        && !ext.is_empty()
        && crate::explore::explorer(inner).keep_picture(&key(peer, &name), &made).is_some();
    if !kept {
        lock(&inner.films).none.insert((peer, name));
    }
    let mut ignored = Vec::new();
    if !hunt {
        if kept {
            show_film(inner, peer, &mut ignored);
        }
    } else if last || lock(&inner.films).found.get(&peer).is_some_and(|h| h.shown.elapsed() > TOGETHER) {
        show_found(inner, peer, &mut ignored);
    }
}

/// `Failed` or a refusal for our question. True when it was about films.
pub(crate) fn ended(inner: &Inner, req: Id, why: Option<Fail>) -> bool {
    let asked = {
        let mut films = lock(&inner.films);
        films.coming.retain(|(k, _), _| *k != req.0);
        let Some(asked) = films.ours.remove(&req.0) else { return false };
        if asked.act == FilmAct::Watch {
            films.seen.remove(&asked.of);
        }
        asked
    };
    let error = if why == Some(Fail::Busy) { "That computer is busy." } else { "That computer could not do it." };
    match asked.act {
        FilmAct::Watch => inner.emit("film", json!({"to": hex(&asked.of.0)})),
        FilmAct::Find => found_none(inner, asked.of, &asked.words, error),
        FilmAct::Seek | FilmAct::Play => failed(inner, asked.of, asked.act, error),
        FilmAct::Pictures => {}
    }
    true
}
