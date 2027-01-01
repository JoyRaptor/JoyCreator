//! The key bar of a phone, on both ends (contract 1.18, `KEYBAR.md`). Here: which windows are open and in front, told
//! to own devices that watch; what the bar asks beyond keys, in its place among them; and what we hear of others.
//! Nothing is looked at while nobody watches.

use std::{
    collections::{HashMap, HashSet},
    fs,
    path::{Path, PathBuf},
    sync::{Arc, Weak},
    time::{Duration, Instant},
};

use joyportal_contract::{
    DeviceId, Id, Kind, Message, Right,
    messages::{Bar, BarAct, BarIcon, BarNow, BarSaid, BarWatch, Cancel, Fail, Failed},
    wire::{Bytes, Line, Private},
};
use joyportal_link::{Talk, lock};
use serde_json::{Value, json};

use crate::{
    core::{Inner, hex, random},
    host::{Installed, NOT_HERE, OpenWindow},
    profiles,
};

/// How often the windows are looked at while somebody watches.
const PACE: Duration = Duration::from_millis(250);
/// The most windows told of, and the most programs that can be started from afar.
const MOST: usize = 40;
/// How the shell is asked for the picture of a program from its store.
const STORE: &str = "shell:AppsFolder\\";
/// The longest list on the wire.
const LIST_MAX: usize = 64_000;
const FILE: &str = "bar-programs.json";
/// The programs of the pads that come ready, as `READY` in `padbook.js` names them.
const READY: [&str; 7] = ["krita", "photoshop", "media center", "vlc", "afterfx", "zbrush", "blender"];
/// The most programs that are looked up, and how long what was found is believed.
const SEEK_MAX: usize = 60;
const BELIEVED: Duration = Duration::from_secs(600);

pub(crate) const TOO_OLD: &str = "That computer needs the newest Joy Portal for its key bar.";
const NOT_OWN: &str = "That computer does not count this device as its own.";
const OBS: &str = "OBS is not connected to Joy Portal yet.";

/// A window in the order it was first seen. Its number is all that other devices hear of it.
struct Kept {
    number: u32,
    id: u64,
    app: String,
}

/// A window as it was last told to a watcher.
#[derive(Clone)]
struct Told {
    window: String,
    id: u64,
    app: String,
    path: String,
}

struct Watcher {
    talk: Arc<Talk>,
    req: Id,
    last: Option<String>,
    told: Vec<Told>,
    icons: HashSet<String>,
}

/// A program the owner put on a bar.
#[derive(Clone, PartialEq, Debug)]
struct Pin {
    app: String,
    path: String,
    /// The name Windows starts it by, for one from the Store; else empty.
    store: String,
}

#[derive(Default)]
pub(crate) struct Bars {
    file: PathBuf,
    watchers: Vec<Watcher>,
    running: bool,
    order: Vec<Kept>,
    next: u32,
    /// What was in front last, while something that is no program is: the window switcher.
    front: Option<(u64, Value)>,
    /// Oldest first.
    pins: Vec<Pin>,
    /// Whose windows this device wants to hear of, over any connection, and for which of its screens; and what it asked.
    wanted: HashMap<DeviceId, HashSet<String>>,
    theirs: HashMap<DeviceId, (Arc<Talk>, Id)>,
    /// The programs of pads: where they are installed here, and since when that is known.
    there: HashMap<String, Option<Installed>>,
    sought: Option<(Instant, Vec<String>)>,
    seeking: bool,
    /// Whose pictures each conversation has: they cross once, not at each watch.
    faces_told: Vec<(Weak<Talk>, HashSet<String>)>,
    /// On the phone: the pictures of another computer's programs, and which of them this watch has shown.
    faces: HashMap<(DeviceId, String), String>,
    shown: HashMap<DeviceId, HashSet<String>>,
}

pub(crate) fn load(dir: &Path) -> Bars {
    let file = dir.join(FILE);
    let list: Vec<Value> = fs::read(&file).ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or_default();
    let text = |v: &Value| v.as_str().unwrap_or_default().to_owned();
    let pins = list.iter().map(|p| Pin { app: text(&p["app"]), path: text(&p["path"]), store: text(&p["store"]) });
    // The numbers begin anywhere, so one from before a restart means nothing.
    let next = u32::from_le_bytes(random()) >> 1;
    Bars { file, next, pins: pins.filter(|p| !p.app.is_empty()).take(MOST).collect(), ..Bars::default() }
}

impl Bars {
    fn save(&self) -> Result<(), String> {
        let list: Vec<Value> =
            self.pins.iter().map(|p| json!({"app": p.app, "path": p.path, "store": p.store})).collect();
        fs::write(&self.file, Value::Array(list).to_string()).map_err(|_| "The choice could not be saved.".to_owned())
    }

    /// Put a program at the end of the list. When it is full the oldest one goes.
    fn pin(&mut self, pin: Pin) {
        self.pins.retain(|p| p.app != pin.app);
        while self.pins.len() >= MOST {
            self.pins.remove(0);
        }
        self.pins.push(pin);
    }
}

// ---------------------------------------------------------------- the list

fn file_of(path: &str) -> &str {
    path.rsplit(['\\', '/']).next().unwrap_or(path)
}

fn profile_of(w: &OpenWindow) -> &'static str {
    profiles::find(profiles::Facts { file: file_of(&w.path), class: &w.class, title: &w.title, claude: w.claude })
}

fn app_of(w: &OpenWindow) -> String {
    Line::<128>::tidy(&w.app).as_str().to_owned()
}

fn name_of(w: &OpenWindow) -> String {
    Line::<128>::tidy(&w.name).as_str().to_owned()
}

/// Bring the order up to date: closed ones out, new ones to the end, those by the start of their program. What stays
/// never changes places.
fn arrange(order: &mut Vec<Kept>, next: &mut u32, open: &[OpenWindow]) {
    // Windows gives a number again after a while: then it is another program's.
    order.retain(|k| open.iter().any(|w| w.id == k.id && w.app == k.app));
    let mut new: Vec<&OpenWindow> = open.iter().filter(|w| !order.iter().any(|k| k.id == w.id)).collect();
    new.sort_by_key(|w| (w.started, w.id));
    for w in new {
        *next = next.wrapping_add(1);
        order.push(Kept { number: *next, id: w.id, app: w.app.clone() });
    }
}

/// `media center` is the program of `media center 32`: a number at the end is only its version.
fn same(asked: &str, id: &str) -> bool {
    let (asked, id) = (asked.to_lowercase(), id.to_lowercase());
    let version = |rest: &str| rest.strip_prefix(' ').is_some_and(|n| !n.is_empty() && n.bytes().all(|b| b.is_ascii_digit()));
    asked == id || id.strip_prefix(asked.as_str()).is_some_and(version)
}

/// The programs pads are for. Only these are looked up, and only these are told of: nobody hears what else is installed.
fn of_pads(inner: &Inner) -> Vec<String> {
    let bare = |p: String| {
        let p = file_of(&p).trim().to_lowercase();
        p.strip_suffix(".exe").map(str::to_owned).unwrap_or(p)
    };
    let mut all: Vec<String> = READY.iter().map(|r| (*r).to_owned()).collect();
    for p in crate::pads::programs(inner).into_iter().map(bare) {
        if !p.is_empty() && p.len() <= 64 && !all.contains(&p) && all.len() < SEEK_MAX {
            all.push(p);
        }
    }
    all
}

/// Look up the programs of pads when that is due, on a thread of its own: it can take seconds.
fn seek(inner: &Arc<Inner>) {
    let all = of_pads(inner);
    {
        let mut bars = lock(&inner.bars);
        let known = bars.sought.as_ref().is_some_and(|(at, those)| at.elapsed() < BELIEVED && *those == all);
        if bars.seeking || known {
            return;
        }
        bars.seeking = true;
    }
    let me = inner.clone();
    let started = inner.spawn("portal-seek", move || {
        let found = me.host.installed(&all);
        let mut bars = lock(&me.bars);
        bars.seeking = false;
        bars.sought = Some((Instant::now(), all.clone()));
        match found {
            Ok(found) => bars.there = all.into_iter().zip(found).collect(),
            // Not something this device can tell.
            Err(_) => bars.there = HashMap::new(),
        }
        drop(bars);
        me.bar_bell.ring();
    });
    if !started {
        lock(&inner.bars).seeking = false;
    }
}

/// The pictures of those programs, to each conversation once.
fn faces(inner: &Inner) {
    let (who, there): (Vec<(Arc<Talk>, Id, HashSet<String>)>, Vec<(String, String)>) = {
        let mut bars = lock(&inner.bars);
        bars.faces_told.retain(|(t, _)| t.strong_count() > 0);
        let place = |f: &Installed| if f.store.is_empty() { f.path.clone() } else { format!("{STORE}{}", f.store) };
        let there: Vec<_> = bars.there.iter().filter_map(|(a, f)| Some((a.clone(), place(f.as_ref()?)))).collect();
        let who = bars.watchers.iter().map(|w| {
            let told = bars.faces_told.iter().find(|(t, _)| std::ptr::eq(t.as_ptr(), Arc::as_ptr(&w.talk)));
            let has = told.map(|t| t.1.clone()).unwrap_or_default();
            (w.talk.clone(), w.req, has.union(&w.icons).cloned().collect())
        });
        (who.collect(), there)
    };
    for (talk, req, has) in who {
        for (app, path) in there.iter().filter(|(a, _)| !has.contains(a)) {
            let png = inner.host.icon(path).ok().and_then(|p| Bytes::new(p).ok()).filter(|p| !p.as_slice().is_empty());
            // A lane that is full takes the rest at the next look.
            if let Some(png) = png
                && talk.send(&BarIcon { req, app: Line::tidy(app), png }.into()).is_err()
            {
                break;
            }
            let mut bars = lock(&inner.bars);
            let weak = Arc::downgrade(&talk);
            match bars.faces_told.iter_mut().find(|(t, _)| t.ptr_eq(&weak)) {
                Some((_, apps)) => drop(apps.insert(app.clone())),
                None => bars.faces_told.push((weak, HashSet::from([app.clone()]))),
            }
        }
    }
}

/// The windows as they are told, in order. A title only where one program has several.
fn windows_of(order: &[Kept], open: &[OpenWindow]) -> (Vec<Value>, Vec<Told>) {
    let known = order.iter().filter_map(|k| Some((k, open.iter().find(|w| w.id == k.id)?)));
    known
        .take(MOST)
        .map(|(k, w)| {
            let several = open.iter().filter(|o| o.app == w.app).count() > 1;
            let title = if several { Line::<256>::tidy(&w.title) } else { Line::tidy("") };
            let window = format!("{:x}", k.number);
            let said = json!({"window": window, "app": app_of(w), "name": name_of(w), "title": title.as_str(),
                              "profile": profile_of(w)});
            (said, Told { window, id: w.id, app: app_of(w), path: w.path.clone() })
        })
        .unzip()
}

fn front_of(order: &[Kept], w: &OpenWindow) -> Value {
    let window = order.iter().find(|k| k.id == w.id).map_or_else(String::new, |k| format!("{:x}", k.number));
    let profile = profile_of(w);
    let claude = profile == "claudecode" && profiles::is_terminal(file_of(&w.path), &w.class);
    json!({"window": window, "app": app_of(w), "name": name_of(w), "profile": profile, "terminal_claude": claude})
}

/// One look at the windows, and a word to those for whom something changed.
fn look(inner: &Inner) {
    let Ok(now) = inner.host.windows() else {
        // Not something this device can tell.
        let mut bars = lock(&inner.bars);
        bars.watchers.retain(|w| {
            if w.last.is_none() {
                let _ = w.talk.send(&Failed { req: w.req, why: Fail::Unable }.into());
            }
            w.last.is_some()
        });
        return;
    };
    let (text, told, missing) = {
        let mut guard = lock(&inner.bars);
        let bars = &mut *guard;
        arrange(&mut bars.order, &mut bars.next, &now.open);
        let (mut windows, mut told) = windows_of(&bars.order, &now.open);
        if let Some(w) = &now.front {
            bars.front = Some((w.id, front_of(&bars.order, w)));
        } else if bars.front.as_ref().is_some_and(|(id, f)| f["window"] != "" && !now.open.iter().any(|w| w.id == *id)) {
            bars.front = None;
        }
        let front = bars.front.as_ref().map(|f| f.1.clone());
        let mut programs: Vec<Value> = bars
            .there
            .iter()
            .map(|(a, f)| {
                let name = |f: &Installed| if f.name.trim().is_empty() { a.clone() } else { f.name.clone() };
                let name = f.as_ref().map(name).unwrap_or_default();
                json!({"app": a, "name": Line::<128>::tidy(&name).as_str()})
            })
            .collect();
        programs.sort_by_key(|p| p["app"].to_string());
        let say = |windows: &[Value]| {
            let mut now = json!({"front": front, "windows": windows});
            if !programs.is_empty() {
                now["programs"] = programs.clone().into();
            }
            now.to_string()
        };
        let mut text = say(&windows);
        while text.len() > LIST_MAX && !windows.is_empty() {
            windows.pop();
            told.pop();
            text = say(&windows);
        }
        moved(bars, &told);
        // Kept ones that are not open are shown too.
        let kept = bars.pins.iter().filter(|p| !told.iter().any(|t| t.app == p.app)).map(|p| {
            (p.app.clone(), if p.store.is_empty() { p.path.clone() } else { format!("{STORE}{}", p.store) })
        });
        let missing: HashMap<String, String> = told
            .iter()
            .map(|t| (t.app.clone(), t.path.clone()))
            .chain(kept)
            .filter(|(app, _)| bars.watchers.iter().any(|w| !w.icons.contains(app)))
            .collect();
        (text, told, missing)
    };
    // Reading a picture can take a moment: not while the bar waits for this lock.
    let icons: Vec<(String, Vec<u8>)> =
        missing.into_iter().map(|(app, path)| (app, inner.host.icon(&path).unwrap_or_default())).collect();
    for w in &mut lock(&inner.bars).watchers {
        if w.last.as_ref() != Some(&text) {
            let Ok(now) = Private::new(text.clone()) else { return };
            // A lane that is full takes it at the next look.
            if w.talk.send(&BarNow { req: w.req, now }.into()).is_err() {
                continue;
            }
            (w.last, w.told) = (Some(text.clone()), told.clone());
        }
        for (app, png) in &icons {
            if w.icons.contains(app) {
                continue;
            }
            let picture = Bytes::new(png.clone()).ok().filter(|p| !p.as_slice().is_empty());
            let sent = picture.is_none_or(|png| {
                w.talk.send(&BarIcon { req: w.req, app: Line::tidy(app), png }.into()).is_ok()
            });
            if sent {
                w.icons.insert(app.clone());
            }
        }
    }
}

/// Some programs lie in another folder after each update: a kept one that is gone is where its window says.
fn moved(bars: &mut Bars, told: &[Told]) {
    let mut changed = false;
    for p in bars.pins.iter_mut().filter(|p| p.store.is_empty()) {
        if let Some(t) = told.iter().find(|t| t.app == p.app && !t.path.is_empty() && t.path != p.path)
            && !Path::new(&p.path).exists()
        {
            p.path.clone_from(&t.path);
            changed = true;
        }
    }
    if changed {
        let _ = bars.save();
    }
}

fn own(inner: &Inner, peer: DeviceId) -> bool {
    inner.peer(&peer).is_some_and(|p| p.rights.is_mine())
}

/// The thread that looks, for as long as somebody watches.
fn keep_looking(inner: &Arc<Inner>) {
    loop {
        // One that is no longer an own device hears nothing more, whichever right it lost.
        let guests: Vec<DeviceId> = watchers(inner).into_iter().filter(|p| !own(inner, *p)).collect();
        guests.iter().for_each(|p| ended_here(inner, *p));
        {
            let mut bars = lock(&inner.bars);
            if bars.watchers.is_empty() || inner.stopping() {
                bars.running = false;
                return;
            }
        }
        seek(inner);
        look(inner);
        faces(inner);
        inner.bar_bell.wait(PACE);
    }
}

pub(crate) fn asked(inner: &Arc<Inner>, talk: &Arc<Talk>, m: &BarWatch) {
    if !own(inner, talk.peer()) {
        let _ = talk.send(&Failed { req: m.req, why: Fail::NotAllowed }.into());
        return;
    }
    let start = {
        let mut bars = lock(&inner.bars);
        bars.watchers.retain(|w| w.talk.peer() != talk.peer());
        bars.watchers.push(Watcher {
            talk: talk.clone(),
            req: m.req,
            last: None,
            told: Vec::new(),
            icons: HashSet::new(),
        });
        !std::mem::replace(&mut bars.running, true)
    };
    // A look that is waiting for its time comes at once.
    inner.bar_bell.ring();
    let me = inner.clone();
    if start && !inner.spawn("portal-bar", move || keep_looking(&me)) {
        let mut bars = lock(&inner.bars);
        bars.running = false;
        bars.watchers.clear();
        let _ = talk.send(&Failed { req: m.req, why: Fail::Busy }.into());
    }
}

pub(crate) fn cancelled(inner: &Inner, peer: DeviceId, req: Id) {
    lock(&inner.bars).watchers.retain(|w| !(w.req == req && w.talk.peer() == peer));
}

fn ended_here(inner: &Inner, peer: DeviceId) {
    lock(&inner.bars).watchers.retain(|w| {
        if w.talk.peer() == peer {
            let _ = w.talk.send(&Failed { req: w.req, why: Fail::NotAllowed }.into());
        }
        w.talk.peer() != peer
    });
}

/// It lost the right to control.
pub(crate) fn lost(inner: &Inner, peer: DeviceId) {
    lock(&inner.bars).watchers.retain(|w| w.talk.peer() != peer);
}

/// Devices whose bar shows what is in front here: they know themselves what they hold.
pub(crate) fn watchers(inner: &Inner) -> HashSet<DeviceId> {
    lock(&inner.bars).watchers.iter().map(|w| w.talk.peer()).collect()
}

// ---------------------------------------------------------------- what the bar asks

fn word(act: BarAct) -> &'static str {
    match act {
        BarAct::Mask => "mask",
        BarAct::Chars => "chars",
        BarAct::Switch => "switch",
        BarAct::Pin => "pin",
        BarAct::Launch => "launch",
        BarAct::Lock => "lock",
        BarAct::Obs => "obs",
    }
}

fn say(inner: &Inner, peer: DeviceId, act: BarAct, why: &str) {
    let why = if why == NOT_HERE { "That device cannot do this." } else { why };
    if let Some(w) = lock(&inner.bars).watchers.iter().find(|w| w.talk.peer() == peer) {
        let _ = w.talk.send(&BarSaid { req: w.req, act, error: Line::tidy(why) }.into());
    }
}

/// Runs on the conversation's thread, so that what was pressed after it comes after it.
pub(crate) fn came(inner: &Arc<Inner>, talk: &Arc<Talk>, m: &Bar) {
    let (peer, what) = (talk.peer(), m.what.reveal());
    let done = match m.act {
        BarAct::Mask => inner.host.mask_key(),
        BarAct::Chars => inner.host.chars(what),
        BarAct::Lock => inner.host.lock_computer(),
        _ if !own(inner, peer) => Err(NOT_OWN.into()),
        BarAct::Switch => switch(inner, peer, what),
        BarAct::Pin => pin(inner, peer, what),
        BarAct::Launch => launch(inner, peer, what),
        BarAct::Obs => Err(OBS.into()),
    };
    if let Err(why) = done {
        say(inner, peer, m.act, &why);
    }
}

fn told(inner: &Inner, peer: DeviceId, fits: impl Fn(&Told) -> bool) -> Option<Told> {
    let bars = lock(&inner.bars);
    let w = bars.watchers.iter().find(|w| w.talk.peer() == peer)?;
    w.told.iter().find(|t| fits(t)).cloned()
}

fn switch(inner: &Inner, peer: DeviceId, window: &str) -> Result<(), String> {
    let to = told(inner, peer, |t| t.window == window).ok_or("That window is not open any more.")?;
    inner.host.bring_front(to.id)
}

fn pin(inner: &Inner, peer: DeviceId, app: &str) -> Result<(), String> {
    let t = told(inner, peer, |t| t.app == app).ok_or("Open that program on the computer first.")?;
    let store = inner.host.store_id(t.id)?;
    if t.path.is_empty() {
        return Err("Windows does not say where that program lies.".into());
    }
    let mut bars = lock(&inner.bars);
    bars.pin(Pin { app: t.app, path: t.path, store });
    bars.save()
}

fn found(app: &str, f: &Installed) -> Pin {
    Pin { app: app.to_owned(), path: f.path.clone(), store: f.store.clone() }
}

fn launch(inner: &Arc<Inner>, peer: DeviceId, app: &str) -> Result<(), String> {
    let known = {
        let bars = lock(&inner.bars);
        let pin = bars.pins.iter().find(|p| p.app == app).cloned();
        pin.map(Some).or_else(|| bars.there.get(app).map(|f| f.as_ref().map(|f| found(app, f))))
    };
    let pin = match known {
        Some(pin) => pin.ok_or("That program is not installed on the computer.")?,
        None if lock(&inner.bars).seeking => return Err("Still looking for that program. Try again.".into()),
        None => return Err("That program is not kept here. Open it on the computer and add it again.".into()),
    };
    // The topmost of its windows comes first.
    if let Some(w) = inner.host.windows()?.open.iter().find(|w| same(app, &app_of(w))) {
        return inner.host.bring_front(w.id);
    }
    // Starting one can take long, and nothing waits for it.
    let me = inner.clone();
    let started = inner.spawn("portal-start", move || {
        if let Err(why) = me.host.start_program(&pin.path, &pin.store) {
            say(&me, peer, BarAct::Launch, &why);
        }
    });
    started.then_some(()).ok_or_else(|| "The computer is too busy.".to_owned())
}

// ---------------------------------------------------------------- on the phone

fn ask(inner: &Inner, to: DeviceId) -> Result<(), String> {
    let req = Id(random());
    let m = Message::from(BarWatch { req });
    let talk = inner.talk_for(to, &m).ok_or("That device cannot be reached right now.")?;
    if !talk.knows(Kind::BarWatch) {
        return Err(TOO_OLD.into());
    }
    if !inner.state().you_may.get(&to).is_some_and(|r| r.has(Right::Control)) {
        return Err("That device does not let this one control it.".into());
    }
    // Remembered first: the answer may be quicker than we are.
    let before = {
        let mut bars = lock(&inner.bars);
        bars.shown.remove(&to);
        bars.theirs.insert(to, (talk.clone(), req))
    };
    if let Some((talk, req)) = before {
        let _ = talk.send(&Cancel { req }.into());
    }
    talk.send(&m).map_err(|_| "That device cannot be reached right now.".to_owned())
}

/// `bar_watch {on: true}`. Asked again, everything is told again: a page may just have opened. `by` names the screen that
/// asks, so that one that closes does not end it for another.
pub(crate) fn watch(inner: &Inner, to: DeviceId, by: &str) -> Result<Value, String> {
    if by.len() > 20 {
        return Err("\"by\" is too long.".into());
    }
    ask(inner, to)?;
    let mut bars = lock(&inner.bars);
    let screens = bars.wanted.entry(to).or_default();
    if screens.len() < 8 {
        screens.insert(by.to_owned());
    }
    Ok(json!({}))
}

/// `bar_watch {on: false}`: it ends when no screen wants it any more.
pub(crate) fn unwatch(inner: &Inner, to: DeviceId, by: &str) -> Value {
    let was = {
        let mut bars = lock(&inner.bars);
        if let Some(screens) = bars.wanted.get_mut(&to) {
            screens.remove(by);
            if !screens.is_empty() {
                return json!({});
            }
        }
        bars.wanted.remove(&to);
        bars.theirs.remove(&to)
    };
    if let Some((talk, req)) = was {
        let _ = talk.send(&Cancel { req }.into());
    }
    json!({})
}

/// A connection or a right is new: go on watching what the page wants to see.
pub(crate) fn again(inner: &Inner, to: DeviceId) {
    let due = {
        let bars = lock(&inner.bars);
        bars.wanted.contains_key(&to) && !bars.theirs.contains_key(&to)
    };
    if due {
        let _ = ask(inner, to);
    }
}

fn mine(inner: &Inner, peer: DeviceId, req: Id) -> bool {
    lock(&inner.bars).theirs.get(&peer).is_some_and(|t| t.1 == req)
}

pub(crate) fn now_came(inner: &Inner, peer: DeviceId, m: &BarNow) {
    if mine(inner, peer, m.req)
        && let Ok(mut now @ Value::Object(_)) = serde_json::from_str(m.now.reveal())
    {
        now["to"] = hex(&peer.0).into();
        // Pictures that came in an earlier watch do not come again.
        let again: Vec<(String, String)> = {
            let mut guard = lock(&inner.bars);
            let bars = &mut *guard;
            let shown = bars.shown.entry(peer).or_default();
            let of = |list: &str| {
                now[list].as_array().into_iter().flatten().filter_map(|p| Some(p["app"].as_str()?.to_owned())).collect()
            };
            let (programs, open): (Vec<String>, Vec<String>) = (of("programs"), of("windows"));
            let due = programs.into_iter().filter(|a| !open.contains(a) && !shown.contains(a));
            due.filter_map(|a| bars.faces.get(&(peer, a.clone())).map(|f| (a, f.clone()))).collect()
        };
        inner.emit("bar", now);
        for (app, png) in again {
            lock(&inner.bars).shown.entry(peer).or_default().insert(app.clone());
            inner.emit("bar_icon", json!({"to": hex(&peer.0), "app": app, "png": png}));
        }
    }
}

pub(crate) fn icon_came(inner: &Inner, peer: DeviceId, m: &BarIcon) {
    if mine(inner, peer, m.req) {
        let png = crate::watch::base64(m.png.as_slice());
        {
            let mut bars = lock(&inner.bars);
            let app = m.app.as_str().to_owned();
            bars.shown.entry(peer).or_default().insert(app.clone());
            if bars.faces.len() < 400 {
                bars.faces.insert((peer, app), png.clone());
            }
        }
        inner.emit("bar_icon", json!({"to": hex(&peer.0), "app": m.app.as_str(), "png": png}));
    }
}

pub(crate) fn said_came(inner: &Inner, peer: DeviceId, m: &BarSaid) {
    if mine(inner, peer, m.req) {
        inner.emit("bar_said", json!({"to": hex(&peer.0), "do": word(m.act), "error": m.error.as_str()}));
    }
}

/// `Failed` or a refusal for our question. True when it was about the bar.
pub(crate) fn ended(inner: &Inner, req: Id, why: Option<Fail>) -> bool {
    let peer = {
        let mut bars = lock(&inner.bars);
        let Some(peer) = bars.theirs.iter().find(|(_, t)| t.1 == req).map(|(p, _)| *p) else {
            return false;
        };
        bars.theirs.remove(&peer);
        peer
    };
    let error = match why {
        Some(Fail::Unable | Fail::Busy) => "That device cannot tell its windows.",
        _ => NOT_OWN,
    };
    inner.emit("bar_said", json!({"to": hex(&peer.0), "do": "watch", "error": error}));
    true
}

/// What we held there is up: the lights of the bar go out.
pub(crate) fn let_go(inner: &Inner, peer: DeviceId) {
    inner.emit("bar_let_go", json!({"to": hex(&peer.0)}));
}

pub(crate) fn closed(inner: &Inner, talk: &Arc<Talk>) {
    {
        let mut bars = lock(&inner.bars);
        bars.watchers.retain(|w| !Arc::ptr_eq(&w.talk, talk));
        bars.theirs.retain(|_, (t, _)| !Arc::ptr_eq(t, talk));
    }
    // Another connection may still stand.
    again(inner, talk.peer());
}

#[cfg(test)]
mod tests {
    use super::*;

    fn window(id: u64, app: &str, started: u64) -> OpenWindow {
        OpenWindow {
            id,
            app: app.into(),
            name: app.to_uppercase(),
            path: format!("C:\\x\\{app}.exe"),
            title: format!("title {id}"),
            started,
            ..OpenWindow::default()
        }
    }

    fn apps(order: &[Kept]) -> Vec<u64> {
        order.iter().map(|k| k.id).collect()
    }

    #[test]
    fn windows_keep_their_places() {
        let (mut order, mut next) = (Vec::new(), 7);
        let (a, b, c) = (window(30, "a", 300), window(10, "b", 100), window(20, "c", 200));
        // Given topmost first, as Windows does; told by the start of their program.
        arrange(&mut order, &mut next, &[a.clone(), b.clone(), c.clone()]);
        assert_eq!(apps(&order), [10, 20, 30]);
        let numbers: Vec<u32> = order.iter().map(|k| k.number).collect();
        // Another one in front changes nothing; a new one goes last, however old its program.
        let old = window(5, "b", 100);
        arrange(&mut order, &mut next, &[c.clone(), a.clone(), old.clone(), b.clone()]);
        assert_eq!(apps(&order), [10, 20, 30, 5]);
        assert_eq!(order[..3].iter().map(|k| k.number).collect::<Vec<_>>(), numbers);
        // One goes, the others close up.
        arrange(&mut order, &mut next, &[a.clone(), old.clone(), b.clone()]);
        assert_eq!(apps(&order), [10, 30, 5]);
        // Its number comes back for another program: that is a new window.
        let was = order[1].number;
        arrange(&mut order, &mut next, &[window(30, "z", 1), old, b]);
        assert_eq!(apps(&order), [10, 5, 30]);
        assert!(order.iter().all(|k| k.number != was));
    }

    #[test]
    fn a_title_is_told_only_where_a_program_has_several_windows() {
        let open = [window(1, "a", 1), window(2, "b", 2), window(3, "b", 2)];
        let (mut order, mut next) = (Vec::new(), 0);
        arrange(&mut order, &mut next, &open);
        let (said, told) = windows_of(&order, &open);
        let titles: Vec<&str> = said.iter().map(|w| w["title"].as_str().unwrap()).collect();
        assert_eq!(titles, ["", "title 2", "title 3"]);
        assert!(!said.iter().any(|w| w.to_string().contains("C:")), "a path is never told");
        assert_eq!(told.len(), 3);
        let many: Vec<_> = (0..60).map(|i| window(i, "a", i)).collect();
        arrange(&mut order, &mut next, &many);
        assert_eq!(windows_of(&order, &many).0.len(), MOST);
    }

    #[test]
    fn kept_programs_survive_a_restart_and_are_forty_at_most() {
        let dir = std::env::temp_dir().join(format!("portal-bar-{}", hex(&random::<8>())));
        fs::create_dir_all(&dir).unwrap();
        let pin = |n: usize| Pin { app: format!("p{n}"), path: format!("C:\\{n}.exe"), store: String::new() };
        let mut bars = load(&dir);
        (0..MOST).for_each(|n| bars.pin(pin(n)));
        // Kept again: it is the newest now.
        bars.pin(pin(0));
        bars.pin(pin(99));
        bars.save().unwrap();
        let bars = load(&dir);
        assert_eq!(bars.pins.len(), MOST);
        assert!(!bars.pins.contains(&pin(1)) && bars.pins.contains(&pin(0)) && bars.pins.contains(&pin(99)));
        let _ = fs::remove_dir_all(dir);
    }
}
