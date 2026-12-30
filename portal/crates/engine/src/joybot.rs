//! Joybot's brain, the part that works by plain rules and no AI: `joybot`, `joybot_say`, `joybot_do`, `joybot_stop`.
//!
//! **Only what the person typed is an order.** File names, copies and device names are matched against and shown, never
//! read as words to him. A button carries what it does as [`Act`], made here; the page only sends back its id.
//!
//! The chat lives in memory for this run. Nothing of it is written or logged. Only what the rules know nothing about
//! may go to a phone's AI (`think`), with the last lines said with that AI.
//! The lock here is a leaf: nothing else is locked while it is held.

use std::{
    collections::{HashMap, HashSet},
    sync::Arc,
    time::{Duration, Instant},
};

use joyportal_contract::{DeviceId, Right};
use joyportal_link::lock;
use serde_json::{Value, json};

use crate::{
    clips::Seen,
    core::{Inner, hex, unhex},
};

/// Lines of the chat and buttons that are kept.
const LINES: usize = 100;
const BUTTONS: usize = 200;
/// Longer than this is not a request: it is more likely something pasted, and nothing in it is done.
const WORDS_MAX: usize = 300;
/// The most ideas, copies and transfers shown at once.
const FEW: usize = 3;
const PREVIEW: usize = 140;
const NAME: usize = 48;
/// A name on an idea: two ideas stand beside him.
const IDEA_NAME: usize = 14;
/// How long a device may take to answer a new call before he says that it did not.
const ANSWERS_WITHIN: Duration = Duration::from_secs(10);

/// What a button does. Never made from anything but these rules.
#[derive(Clone, PartialEq, Eq)]
enum Act {
    AddDevice,
    /// Call a device again.
    CallAgain(String),
    /// Open a page of the window: `clips`, or `dev` with a device.
    Show(&'static str, String),
    /// Open the folder where files land. It names no folder: the page knows the one.
    OpenFolder,
    Why(String),
    Connected,
    Copies,
    Status,
    /// How one file is doing.
    Check(String),
    Use(String),
    Put(String, String),
    Stop(String),
}

#[derive(Clone)]
struct Press {
    id: String,
    /// The line it stands on; empty for an idea.
    line: String,
    act: Act,
}

#[derive(Clone)]
struct Job {
    id: String,
    name: String,
    done: u64,
    total: u64,
    state: String,
    out: bool,
    device: String,
}

impl Job {
    fn live(&self) -> bool {
        matches!(self.state.as_str(), "waiting" | "moving")
    }
}

#[derive(Default)]
pub(crate) struct Joybot {
    lines: Vec<Value>,
    /// Which line shows which copy, so that a deleted one leaves the chat too.
    copies: HashMap<String, String>,
    presses: Vec<Press>,
    ideas: Vec<Value>,
    number: u64,
    jobs: Vec<Job>,
    /// Devices that were connected in this run, and when each was last heard of.
    seen: HashMap<DeviceId, Instant>,
    /// Devices that said they no longer know this one.
    forgot_us: HashSet<DeviceId>,
    /// Ideas that were answered: gone until what they spoke of changes.
    answered: Vec<Act>,
    /// Devices called again at his button, and until when he waits for them.
    waits: Vec<(DeviceId, Instant)>,
    /// The device he has just asked about opening: a "yes" means that one.
    offered: Option<String>,
    /// The chat was opened: ideas are kept up to date.
    opened: bool,
}

impl Joybot {
    fn next(&mut self, what: char) -> String {
        self.number += 1;
        format!("{what}{}", self.number)
    }

    fn keep(&mut self, line: Value) {
        self.lines.push(line);
        if self.lines.len() > LINES {
            let gone = self.lines.remove(0);
            let id = gone["id"].as_str().unwrap_or_default().to_owned();
            self.presses.retain(|p| p.line != id);
            self.copies.remove(&id);
        }
    }

    fn answered(&mut self, act: Act) {
        if !self.answered.contains(&act) {
            self.answered.push(act);
        }
    }

    fn press(&mut self, line: &str, act: Act) -> String {
        let id = self.next('b');
        self.presses.push(Press { id: id.clone(), line: line.to_owned(), act });
        if self.presses.len() > BUTTONS {
            self.presses.remove(0);
        }
        id
    }
}

// ---------- what the engine tells him

/// A `job` event went to the page.
pub(crate) fn job(inner: &Inner, data: &Value) {
    let Some(new) = read_job(data) else { return };
    let mut bot = lock(&inner.joybot);
    bot.jobs.retain(|j| j.id != new.id);
    bot.jobs.push(new);
    if bot.jobs.len() > 32 {
        // The oldest that is over goes first.
        let at = bot.jobs.iter().position(|j| !j.live()).unwrap_or(0);
        bot.jobs.remove(at);
    }
}

fn read_job(data: &Value) -> Option<Job> {
    let text = |key: &str| data[key].as_str().unwrap_or_default().to_owned();
    let out = data["dir"] == "out";
    Some(Job {
        id: data["job"].as_str()?.to_owned(),
        name: text("name"),
        done: data["done"].as_u64().unwrap_or(0),
        total: data["total"].as_u64().unwrap_or(0),
        state: text("state"),
        out,
        device: text(if out { "to" } else { "from" }),
    })
}

/// A device is connected.
pub(crate) fn met(inner: &Inner, peer: DeviceId) {
    lock(&inner.joybot).seen.insert(peer, Instant::now());
}

/// A connection ended. One that never got as far as a greeting does not count as having been here.
pub(crate) fn gone(inner: &Inner, peer: DeviceId) {
    if let Some(last) = lock(&inner.joybot).seen.get_mut(&peer) {
        *last = Instant::now();
    }
}

/// A device says it does not know this one any more.
pub(crate) fn forgot_us(inner: &Inner, peer: DeviceId) {
    lock(&inner.joybot).forgot_us.insert(peer);
}

/// It has told us what we may do there, so it knows us after all.
pub(crate) fn knows_us(inner: &Inner, peer: DeviceId) {
    if lock(&inner.joybot).forgot_us.remove(&peer) {
        inner.list_changed();
    }
}

pub(crate) fn who_forgot_us(inner: &Inner) -> HashSet<DeviceId> {
    lock(&inner.joybot).forgot_us.clone()
}

pub(crate) fn forget_device(inner: &Inner, peer: DeviceId) {
    let id = hex(&peer.0);
    let mut bot = lock(&inner.joybot);
    bot.seen.remove(&peer);
    bot.forgot_us.remove(&peer);
    bot.waits.retain(|w| w.0 != peer);
    bot.jobs.retain(|j| j.device != id);
}

/// The keeper's round: a device that was called again has come back, or has had its time.
pub(crate) fn pass(inner: &Inner) {
    if lock(&inner.joybot).waits.is_empty() {
        return;
    }
    let devices = devices(inner);
    let mut say = Vec::new();
    lock(&inner.joybot).waits.retain(|(peer, until)| {
        let Some(d) = devices.iter().find(|d| d.peer() == Some(*peer)) else { return false };
        if d.online() {
            say.push(back(d));
        } else if Instant::now() >= *until {
            say.push(format!("{} still doesn't answer. Wake it, and open Joy Portal on it.", d.name));
        } else {
            return true;
        }
        false
    });
    say.iter().for_each(|text| answer(inner, text));
}

/// When the keeper, resting, has to come by for him.
pub(crate) fn due(inner: &Inner) -> Option<Duration> {
    let bot = lock(&inner.joybot);
    bot.waits.iter().map(|w| w.1.saturating_duration_since(Instant::now())).min()
}

fn back(d: &Dev) -> String {
    format!("{} is back.", d.name)
}

/// The list of devices changed: the ideas may no longer be true.
pub(crate) fn refresh(inner: &Inner) {
    if !lock(&inner.joybot).opened {
        return;
    }
    let before = lock(&inner.joybot).ideas.clone();
    let now = ideas(inner);
    if now != before {
        inner.emit("joybot", json!({ "ideas": now }));
    }
}

// ---------- the commands

/// `None`: not one of his.
pub(crate) fn command(inner: &Arc<Inner>, cmd: &str, args: &Value) -> Option<Result<Value, String>> {
    Some(Ok(match cmd {
        "joybot" => open(inner),
        "joybot_say" => {
            say(inner, args["text"].as_str().unwrap_or_default());
            json!({})
        }
        "joybot_do" => {
            press(inner, args["id"].as_str().unwrap_or_default());
            json!({})
        }
        // The rules answer at once, so only an AI's answer can still be running.
        "joybot_stop" => {
            crate::think::stop(inner);
            inner.emit("joybot", json!({"busy": ""}));
            json!({})
        }
        _ => return None,
    }))
}

fn open(inner: &Arc<Inner>) -> Value {
    let ideas = ideas(inner);
    let (busy, model) = (crate::think::busy(inner), crate::think::model(inner));
    let here: HashSet<String> = crate::clips::seen(inner).iter().map(|c| hex(&c.id.0)).collect();
    let mut bot = lock(&inner.joybot);
    bot.opened = true;
    let Joybot { lines, copies, presses, .. } = &mut *bot;
    for line in lines.iter_mut() {
        let id = line["id"].as_str().unwrap_or_default().to_owned();
        if copies.get(&id).is_some_and(|c| !here.contains(c)) {
            line["card"] = json!({"title": "That copy is not there any more."});
            presses.retain(|p| p.line != id);
            copies.remove(&id);
        }
    }
    json!({"lines": bot.lines, "ideas": ideas, "busy": busy, "model": model})
}

/// Put a line in the chat and tell the page.
fn line(inner: &Inner, who: &str, text: &str) {
    let line = {
        let mut bot = lock(&inner.joybot);
        let line = json!({"id": bot.next('l'), "who": who, "text": text});
        bot.keep(line.clone());
        line
    };
    inner.emit("joybot", json!({ "line": line }));
}

/// A card: a sentence, what goes under it, and buttons. `best` is the bright one, never one that stops something.
struct Card {
    title: String,
    details: String,
    job: Option<String>,
    copy: Option<String>,
    buttons: Vec<(String, &'static str, Act)>,
    /// The first, unless said otherwise.
    best: Option<usize>,
}

impl Card {
    fn new(title: impl Into<String>) -> Card {
        Card { title: title.into(), details: String::new(), job: None, copy: None, buttons: Vec::new(), best: Some(0) }
    }

    fn button(mut self, label: impl Into<String>, hint: &'static str, act: Act) -> Card {
        self.buttons.push((label.into(), hint, act));
        self
    }
}

fn card(inner: &Inner, card: Card) {
    let line = {
        let mut bot = lock(&inner.joybot);
        let id = bot.next('l');
        let best = card.best;
        let buttons: Vec<Value> = card
            .buttons
            .into_iter()
            .enumerate()
            .map(|(i, (label, hint, act))| {
                // Stopping throws away what is there already, so it is never the bright one.
                let best = best == Some(i) && !matches!(act, Act::Stop(_));
                json!({"id": bot.press(&id, act), "label": label, "hint": hint, "best": best})
            })
            .collect();
        let mut shown = json!({"title": card.title, "buttons": buttons});
        if !card.details.is_empty() {
            shown["details"] = card.details.into();
        }
        if let Some(job) = card.job {
            shown["job"] = job.into();
        }
        if let Some(copy) = card.copy {
            bot.copies.insert(id.clone(), copy);
        }
        let line = json!({"id": id, "who": "bot", "text": card.title, "card": shown});
        bot.keep(line.clone());
        line
    };
    inner.emit("joybot", json!({ "line": line }));
}

pub(crate) fn answer(inner: &Inner, text: impl AsRef<str>) {
    line(inner, "bot", text.as_ref());
}

/// An empty line of his, filled as an AI's answer comes. Words only: it has no card and no button.
pub(crate) fn bubble(inner: &Inner) -> String {
    let line = {
        let mut bot = lock(&inner.joybot);
        let line = json!({"id": bot.next('l'), "who": "bot", "text": ""});
        bot.keep(line.clone());
        line
    };
    let id = line["id"].as_str().unwrap_or_default().to_owned();
    inner.emit("joybot", json!({ "line": line }));
    id
}

/// The words of that line, as they are now.
pub(crate) fn fill(inner: &Inner, id: &str, text: &str) {
    let line = json!({"id": id, "who": "bot", "text": text});
    if let Some(old) = lock(&inner.joybot).lines.iter_mut().find(|l| l["id"] == id) {
        *old = line.clone();
    }
    inner.emit("joybot", json!({ "line": line }));
}

/// What runs, and which model would be asked.
pub(crate) fn status(inner: &Inner, busy: &str, model: &str) {
    inner.emit("joybot", json!({"busy": busy, "model": model}));
}

fn say(inner: &Arc<Inner>, typed: &str) {
    let typed = typed.trim();
    if typed.is_empty() {
        return;
    }
    // A new line ends an answer that is still coming.
    let answering = crate::think::stop(inner);
    line(inner, "me", &cut(typed, 4000));
    if typed.chars().count() > WORDS_MAX {
        // Too long for the rules. An AI only reads it, so it can do no harm there.
        if !crate::think::ask(inner, typed) {
            answer(inner, "That is a lot at once, so I did nothing with it. Tell me in a short line.");
        }
    } else {
        let offered = lock(&inner.joybot).offered.take();
        match offered {
            Some(id) if yes(&words(typed)) => open_page(inner, "dev", &id),
            // "Stop" meant the answer.
            _ if answering && matches!(words(typed).join(" ").as_str(), "stop" | "cancel" | "halt" | "abort") => {}
            _ => understood(inner, typed),
        }
    }
    refresh(inner);
}

const UNKNOWN: &str = "I can't do that yet. Here is what I can do:";
const HELP: &str = "I can help with these:";

/// A sentence with the three things anybody can ask for.
fn offer(inner: &Inner, title: &str) {
    let mut c = Card::new(title)
        .button("What is connected?", "Which devices are here", Act::Connected)
        .button("Find something I copied", "The newest copies", Act::Copies)
        .button("Check on my files", "How they are doing", Act::Status);
    c.best = None;
    card(inner, c);
}

// ---------- understanding

#[derive(Debug, PartialEq, Eq)]
enum Ask {
    Help,
    Thanks,
    Stop,
    Resume,
    HandsOff,
    Why,
    Connected,
    Landed,
    Progress,
    /// `send`: to another device.
    Copy { send: bool },
    SendFile,
    TakeFile,
    Unknown,
}

/// Lower case, no marks.
fn words(text: &str) -> Vec<String> {
    let plain: String = text
        .to_lowercase()
        .chars()
        .filter(|c| !matches!(c, '\'' | '\u{2019}'))
        .map(|c| if c.is_alphanumeric() { c } else { ' ' })
        .collect();
    plain.split_whitespace().map(str::to_owned).collect()
}

/// Said before what is really asked.
const FILLERS: &[&str] = &[
    "please", "pls", "can", "could", "would", "will", "you", "joybot", "hey", "hi", "hello", "ok", "okay", "now", "just",
    "and", "so", "i", "want", "need", "to",
];

fn any(words: &[String], of: &[&str]) -> bool {
    words.iter().any(|w| of.contains(&w.as_str()))
}

/// The words from the first that asks for something.
fn asked(words: &[String]) -> &[String] {
    let at = words.iter().position(|w| !FILLERS.contains(&w.as_str()));
    &words[at.unwrap_or(words.len())..]
}

const COPY: &[&str] = &["copy", "copied", "copies", "clip", "clips", "clipboard", "omniclip"];
const THINGS: &[&str] = &["link", "links", "url", "text", "note"];
const FILES: &[&str] = &["file", "files", "transfer", "transfers", "download", "downloads", "upload", "sending", "sent"];
const DEVICES: &[&str] = &["pc", "computer", "laptop", "desktop", "phone", "tablet", "device", "devices"];
/// What people call their files. They mean one only when there has been a transfer.
const SORTS: &[&str] = &["film", "films", "song", "songs", "drawing", "drawings", "video", "videos", "project", "projects"];

/// Nothing but a yes.
fn yes(words: &[String]) -> bool {
    const YES: &[&str] = &["yes", "yeah", "yep", "sure", "ok", "okay", "please"];
    !words.is_empty() && words.iter().all(|w| YES.contains(&w.as_str()) || w == "do")
}

fn thanks(words: &[String]) -> bool {
    const THANKS: &[&str] = &["thanks", "thank", "thx", "cheers"];
    const AROUND: &[&str] = &["you", "so", "much", "very", "a", "lot", "joybot", "ok", "okay", "great", "nice", "cool"];
    any(words, THANKS) && words.iter().all(|w| THANKS.contains(&w.as_str()) || AROUND.contains(&w.as_str()))
}

/// `device`: the words name a device, by its kind or its own name. `transfer`: there has been one.
fn understand(all: &[String], device: bool, transfer: bool) -> Ask {
    if thanks(all) {
        return Ask::Thanks;
    }
    let rest = asked(all);
    let Some(first) = rest.first().map(String::as_str) else { return Ask::Help };
    let first = if first == "wheres" { "where" } else { first };
    let device = device || any(all, DEVICES);
    let copy = any(all, COPY);
    let file = any(all, FILES) || (transfer && any(all, SORTS));
    match first {
        "stop" | "cancel" | "abort" | "halt" => return Ask::Stop,
        "resume" | "restart" | "retry" | "continue" => return Ask::Resume,
        "carry" | "keep" if rest.get(1).is_some_and(|w| w == "on" || w == "going") => return Ask::Resume,
        "delete" | "remove" | "erase" | "forget" | "open" | "launch" | "start" | "run" | "type" | "press" | "click" => {
            return Ask::HandsOff;
        }
        _ => {}
    }
    if rest == ["help"] || all.join(" ").ends_with("what can you do") {
        return Ask::Help;
    }
    // Why it cannot be seen.
    let offline = any(all, &["offline", "disconnected", "disconnecting", "unreachable"]);
    let joins = any(all, &["connect", "connected", "connecting", "connects", "connection", "reach", "pair"]);
    let seeing = joins || any(all, &["see", "find", "show", "showing", "appear", "appearing", "there", "found", "working"]);
    let cannot = any(all, &["cant", "cannot", "wont", "doesnt", "isnt", "why", "unable"]);
    let not = any(all, &["not", "no"]);
    if offline || (cannot && (seeing || device) && (!copy || joins)) || (not && seeing && device && !copy) {
        // "Why isn't my file sending" is about the file.
        return if file && !device { Ask::Progress } else { Ask::Why };
    }
    // "How is my film doing", "how's the laptop going".
    let how = first == "hows" || (first == "how" && rest.get(1).is_some_and(|w| w == "is"));
    if how && !copy && any(all, &["doing", "going"]) {
        return if device && !file { Ask::Why } else { Ask::Progress };
    }
    let thing = copy || any(all, THINGS);
    match first {
        "send" | "share" | "beam" | "put" | "copy" => {
            return if thing || first == "put" { Ask::Copy { send: true } } else { Ask::SendFile };
        }
        "get" | "grab" | "fetch" | "take" | "pull" if !thing => return Ask::TakeFile,
        _ => {}
    }
    if !copy && first == "where" {
        if file || any(all, &["download", "downloads", "it", "land", "landed", "go", "went", "saved", "save"]) {
            return Ask::Landed;
        }
        if device && !thing {
            return Ask::Why;
        }
    }
    if !copy && any(all, &["connected", "connections", "paired", "devices", "online"]) {
        return Ask::Connected;
    }
    let looks = matches!(first, "find" | "search");
    let seen = thing || any(all, &["picture", "pictures", "screenshot"]);
    let shows = matches!(first, "show" | "where" | "get" | "grab" | "give" | "use") && seen;
    if copy || shows || (looks && !file && !any(all, DEVICES)) {
        return Ask::Copy { send: false };
    }
    if looks && device {
        return Ask::Why;
    }
    if file
        || any(all, &["status", "progress", "arrive", "arrived", "done", "finished", "happening", "far", "long"])
        || all.join(" ").contains("going on")
    {
        return Ask::Progress;
    }
    Ask::Unknown
}

// ---------- devices

struct Dev {
    id: String,
    name: String,
    phone: bool,
    state: String,
    relay: bool,
    slow: bool,
    quiet: bool,
    mine: bool,
}

impl Dev {
    fn online(&self) -> bool {
        self.state == "online"
    }

    fn peer(&self) -> Option<DeviceId> {
        unhex::<32>(&self.id).map(DeviceId)
    }
}

fn devices(inner: &Inner) -> Vec<Dev> {
    let list = inner.devices();
    let text = |d: &Value, k: &str| d[k].as_str().unwrap_or_default().to_owned();
    let mut all: Vec<Dev> = list
        .as_array()
        .into_iter()
        .flatten()
        .map(|d| Dev {
            id: text(d, "id"),
            name: cut(&text(d, "name"), NAME),
            phone: d["kind"] == "phone",
            state: text(d, "state"),
            relay: d["path"] == "relay",
            slow: d["slow"] == true,
            quiet: !d["quiet_ms"].is_null(),
            mine: d["mine"] == true,
        })
        .collect();
    all.sort_by(|a, b| a.name.cmp(&b.name));
    all
}

/// Which devices the words speak of, and whether they speak of any: by its own name first, else by its kind.
fn meant<'a>(all: &[String], devices: &'a [Dev]) -> (Vec<&'a Dev>, bool) {
    let said = format!(" {} ", all.join(" "));
    let named: Vec<&Dev> = devices
        .iter()
        .filter(|d| {
            let name = words(&d.name).join(" ");
            !name.is_empty() && said.contains(&format!(" {name} "))
        })
        .collect();
    if !named.is_empty() {
        return (named, true);
    }
    let phone = any(all, &["phone", "tablet"]);
    let computer = any(all, &["pc", "computer", "laptop", "desktop"]);
    // "This PC" is the one he is on.
    let here = said.contains(" this pc ") || said.contains(" this computer ");
    if (phone || computer) && !here {
        return (devices.iter().filter(|d| (d.phone && phone) || (!d.phone && computer)).collect(), true);
    }
    (Vec::new(), false)
}

fn names(list: &[&Dev]) -> String {
    let names: Vec<&str> = list.iter().map(|d| d.name.as_str()).collect();
    match names.split_last() {
        Some((last, [])) => (*last).to_owned(),
        Some((last, rest)) => format!("{} and {last}", rest.join(", ")),
        None => String::new(),
    }
}

fn ago(since: Instant) -> String {
    match since.elapsed().as_secs() / 60 {
        0 => "less than a minute ago".into(),
        1 => "about a minute ago".into(),
        m @ 2..=89 => format!("about {m} minutes ago"),
        m => format!("about {} hours ago", (m + 30) / 60),
    }
}

/// What is less than usual about a connected device.
fn less(d: &Dev) -> Option<String> {
    let name = &d.name;
    if d.relay {
        Some(format!("{name} is connected, but through the internet, so it may feel slow."))
    } else if d.slow {
        Some(format!("{name} is connected, but the link is slow right now."))
    } else if !d.mine {
        // What a device that is not "My own device" may do: send files (`Rights::CAREFUL`).
        Some(format!("{name} is connected. My own device is off for it, so it can only send files here."))
    } else {
        None
    }
}

fn open_button(c: Card, d: &Dev) -> Card {
    c.button(format!("Open {}", d.name), "Show its page", Act::Show("dev", d.id.clone()))
}

/// One button for each, none of them the bright one.
fn which(inner: &Inner, title: &str, list: &[&Dev]) {
    let mut c = list.iter().take(FEW).fold(Card::new(title), |c, d| open_button(c, d));
    if list.len() > 1 {
        c.best = None;
    }
    card(inner, c);
}

/// One answer and at most one button for one device.
fn why(inner: &Inner, d: &Dev) -> Card {
    let name = &d.name;
    let (forgot, seen) = {
        let mut bot = lock(&inner.joybot);
        // What the idea asks is answered now.
        if d.online() {
            if less(d).is_none() {
                bot.offered = Some(d.id.clone());
            }
        } else {
            bot.answered(Act::Why(d.id.clone()));
        }
        let peer = d.peer();
        (peer.is_some_and(|p| bot.forgot_us.contains(&p)), peer.and_then(|p| bot.seen.get(&p).copied()))
    };
    let again =
        |title: String| Card::new(title).button("Try again", "Call it again now", Act::CallAgain(d.id.clone()));
    if d.online() {
        return open_button(Card::new(less(d).unwrap_or_else(|| format!("{name} is connected. Shall I open it?"))), d);
    }
    if forgot {
        return Card::new(format!("{name} has forgotten this PC. Pair them again."))
            .button("Add a device", "Show the pairing code", Act::AddDevice);
    }
    if d.quiet {
        return again(format!("{name} stopped answering. It is probably asleep or out of reach."));
    }
    let ours = inner.net.whereabouts();
    if ours.addrs.is_empty() && ours.relay.is_none() {
        return again("This PC is probably not on a network. Check its Wi-Fi or cable.".into());
    }
    if d.state == "asleep" {
        return again(format!("{name} told me it was going to sleep. Wake it and it should come back."));
    }
    again(match seen {
        Some(since) => format!("{name} went quiet {}. It is probably asleep, off, or out of reach.", ago(since)),
        None => format!("I have not reached {name} since Joy Portal started here. Is Joy Portal open on it?"),
    })
}

fn connected(inner: &Inner, devices: &[Dev]) {
    if devices.is_empty() {
        return nothing_paired(inner);
    }
    let (on, off): (Vec<&Dev>, Vec<&Dev>) = devices.iter().partition(|d| d.online());
    answer(inner, match (on.is_empty(), off.is_empty()) {
        (false, true) => format!("Connected now: {}.", names(&on)),
        (false, false) => format!("Connected now: {}. Not here: {}.", names(&on), names(&off)),
        _ => format!("Nothing is connected right now. Paired here: {}.", names(&off)),
    });
}

fn nothing_paired(inner: &Inner) {
    let c = Card::new("Nothing is paired with this PC yet.").button("Add a device", "Show the pairing code", Act::AddDevice);
    card(inner, c);
}

// ---------- ideas

fn ideas(inner: &Inner) -> Vec<Value> {
    let devices = devices(inner);
    let jobs = jobs(inner);
    let mut wanted: Vec<(String, &'static str, Act)> = Vec::new();
    if devices.is_empty() {
        wanted.push(("Add a device".into(), "Show the pairing code", Act::AddDevice));
    }
    {
        let bot = lock(&inner.joybot);
        for d in &devices {
            if !d.online() && d.peer().is_some_and(|p| bot.seen.contains_key(&p)) {
                let label = format!("Where is {}?", cut(&d.name, IDEA_NAME));
                wanted.push((label, "Find out why", Act::Why(d.id.clone())));
            }
        }
    }
    // A file that is partly there, or waits for a device that is away.
    let cut_off = jobs.iter().find(|j| {
        j.state == "waiting" && (j.done > 0 || devices.iter().any(|d| d.id == j.device && !d.online()))
    });
    if let Some(j) = cut_off {
        wanted.push(("Check on my file".into(), "See how far it got", Act::Check(j.id.clone())));
    }
    let mut bot = lock(&inner.joybot);
    // An answered one stays away only while it would still be the same idea.
    bot.answered.retain(|a| wanted.iter().any(|w| w.2 == *a));
    wanted.retain(|w| !bot.answered.contains(&w.2));
    wanted.truncate(FEW);
    // One that stays keeps its id, so that a press never misses.
    let mut old: Vec<Press> = Vec::new();
    bot.presses.retain(|p| {
        let idea = p.line.is_empty();
        if idea {
            old.push(p.clone());
        }
        !idea
    });
    let list: Vec<Value> = wanted
        .into_iter()
        .map(|(label, hint, act)| {
            let id = match old.iter().find(|p| p.act == act) {
                Some(p) => {
                    bot.presses.push(p.clone());
                    p.id.clone()
                }
                None => bot.press("", act),
            };
            json!({"id": id, "label": label, "hint": hint})
        })
        .collect();
    bot.ideas.clone_from(&list);
    list
}

// ---------- transfers

/// What he heard of, and what was still waiting from before a restart.
fn jobs(inner: &Inner) -> Vec<Job> {
    let kept: Vec<Job> = lock(&inner.jobs).events().iter().filter_map(read_job).collect();
    let bot = lock(&inner.joybot);
    let mut all: Vec<Job> = kept.into_iter().filter(|k| !bot.jobs.iter().any(|j| j.id == k.id)).collect();
    all.extend(bot.jobs.iter().cloned());
    all
}

fn device_name(devices: &[Dev], id: &str) -> String {
    devices.iter().find(|d| d.id == id).map_or_else(|| "the other device".into(), |d| d.name.clone())
}

/// A folder as a person says it: its name and where that is, not the whole address.
fn said(folder: &std::path::Path) -> String {
    let name = |p: &std::path::Path| p.file_name().map(|n| n.to_string_lossy().into_owned());
    match (name(folder), folder.parent().and_then(name)) {
        (Some(own), Some(above)) => format!("{own}, in {above}"),
        (Some(own), None) => own,
        _ => folder.display().to_string(),
    }
}

/// Where files land, with the way there.
fn folder_card(inner: &Inner, title: String) {
    card(inner, Card::new(title).button("Open the folder", "Where files land", Act::OpenFolder));
}

/// Where a file that came in lies, if it is still where files land.
fn place(inner: &Inner, j: &Job) {
    let folder = lock(&inner.receive_dir).clone();
    let plain = !j.name.is_empty() && !j.name.contains(['/', '\\']) && j.name != "..";
    let name = cut(&j.name, NAME);
    if plain && folder.join(&j.name).exists() {
        folder_card(inner, format!("{name} is on this PC, in the folder {}.", said(&folder)));
    } else {
        answer(inner, format!("{name} arrived, but it is not in the folder where files land any more."));
    }
}

/// A file he was sending that ended before it was whole.
fn send_again(inner: &Inner, devices: &[Dev], j: &Job) {
    let c = Card::new(format!("{} did not get all the way. Send it once more?", cut(&j.name, NAME)));
    match devices.iter().find(|d| d.id == j.device) {
        Some(d) => card(inner, open_button(c, d)),
        None => card(inner, c),
    }
}

/// How one file is doing.
fn file(inner: &Inner, devices: &[Dev], j: &Job) {
    match j.state.as_str() {
        _ if j.live() => {
            if j.state == "waiting" {
                lock(&inner.joybot).answered(Act::Check(j.id.clone()));
            }
            card(inner, live_card(devices, j));
        }
        "failed" if j.out => send_again(inner, devices, j),
        "failed" => answer(inner, format!("{} stopped before it was done.", cut(&j.name, NAME))),
        _ if j.out => {
            answer(inner, format!("{} arrived on {}.", cut(&j.name, NAME), device_name(devices, &j.device)));
        }
        _ => place(inner, j),
    }
}

/// The files the words speak of: by their names, else by what people call that sort.
fn spoken_of<'a>(all: &[String], jobs: &'a [Job]) -> Vec<&'a Job> {
    const ASKING: &[&str] = &[
        "how", "hows", "is", "was", "are", "my", "the", "that", "this", "a", "an", "it", "doing", "going", "where",
        "wheres", "did", "does", "has", "have", "do", "what", "whats", "why", "isnt", "not", "about", "on", "of", "yet",
        "there", "far", "along", "done", "finished", "file", "files", "transfer", "sending", "sent", "send", "arrive",
        "arrived", "land", "landed", "go", "went", "got", "get", "save", "saved",
    ];
    let other: Vec<&String> = all
        .iter()
        .filter(|w| {
            let w = w.as_str();
            !ASKING.contains(&w) && !FILLERS.contains(&w) && !SORTS.contains(&w)
        })
        .collect();
    if !other.is_empty() {
        let named = |j: &&Job| {
            let name = words(&j.name);
            other.iter().all(|w| name.contains(w))
        };
        return jobs.iter().filter(named).collect();
    }
    let endings: &[&str] = if any(all, &["film", "films", "video", "videos"]) {
        &["mp4", "mov", "mkv", "webm", "avi"]
    } else if any(all, &["song", "songs"]) {
        &["mp3", "wav", "flac", "m4a", "ogg", "aac"]
    } else if any(all, &["drawing", "drawings"]) {
        &["png", "jpg", "jpeg", "kra", "psd", "svg", "webp"]
    } else {
        &[]
    };
    let fits = |j: &&Job| words(&j.name).iter().any(|w| endings.contains(&w.as_str()));
    jobs.iter().filter(fits).collect()
}

fn live_card(devices: &[Dev], j: &Job) -> Card {
    let who = device_name(devices, &j.device);
    let name = cut(&j.name, NAME);
    let title = if j.out { format!("Sending {name} to {who}.") } else { format!("Getting {name} from {who}.") };
    let mut c = Card::new(title);
    let away = devices.iter().any(|d| d.id == j.device && !d.online());
    let part = (j.total > 0).then(|| j.done.min(j.total) * 100 / j.total);
    c.details = match (j.state.as_str(), part) {
        ("moving", Some(p)) => format!("{p}% is there so far."),
        ("moving", None) => "It is on its way.".into(),
        (_, Some(p)) if p > 0 => format!("Waiting at {p}%. It carries on by itself when {who} is back."),
        _ if away => format!("Waiting for {who}. It starts by itself when {who} is back."),
        _ => "Waiting for its turn.".into(),
    };
    c.job = Some(j.id.clone());
    if away {
        c = c.button("Try now", "Call the device again", Act::CallAgain(j.device.clone()));
    }
    c.button("Stop", "Stop this file", Act::Stop(j.id.clone()))
}

/// The files on the way among these, else the last of them.
fn report(inner: &Inner, devices: &[Dev], all: &[&Job]) {
    let live: Vec<&Job> = all.iter().copied().filter(|j| j.live()).collect();
    if live.len() > FEW {
        answer(inner, format!("{} files are on the way. Here are the first {FEW}.", live.len()));
    }
    live.iter().take(FEW).for_each(|j| file(inner, devices, j));
    if live.is_empty() {
        match all.last() {
            Some(j) => file(inner, devices, j),
            None => answer(inner, "Nothing is on the way right now."),
        }
    }
}

fn progress(inner: &Inner, devices: &[Dev]) {
    report(inner, devices, &jobs(inner).iter().collect::<Vec<_>>());
}

fn landed(inner: &Inner, all: &[String], devices: &[Dev]) {
    let jobs = jobs(inner);
    // "My downloads" are what came to this PC, whatever was sent last.
    let downloads = any(all, &["download", "downloads"]);
    match jobs.iter().rev().find(|j| j.state == "done").filter(|_| !downloads) {
        Some(j) if j.out => {
            let who = device_name(devices, &j.device);
            answer(inner, format!("{} landed on {who}, in the folder where it keeps what it gets.", cut(&j.name, NAME)));
        }
        Some(j) => place(inner, j),
        // Nothing has landed yet, and something is on its way: that is what he asks about.
        None if !downloads && jobs.iter().any(Job::live) => progress(inner, devices),
        None => {
            let folder = said(&lock(&inner.receive_dir));
            folder_card(inner, format!("Files that come to this PC land in the folder {folder}."));
        }
    }
}

fn stop_job(inner: &Arc<Inner>, id: &str, name: &str) -> bool {
    let request = json!({"cmd": "cancel", "args": {"job": id}}).to_string();
    let reply: Value = serde_json::from_str(&crate::commands::command(inner, &request)).unwrap_or_default();
    if reply["ok"] != true {
        answer(inner, reply["error"].as_str().unwrap_or("I could not stop it."));
        return false;
    }
    if let Some(j) = lock(&inner.joybot).jobs.iter_mut().find(|j| j.id == id) {
        j.state = "failed".into();
    }
    answer(inner, format!("Okay, I stopped {}.", cut(name, NAME)));
    true
}

fn stop(inner: &Arc<Inner>, all: &[String], devices: &[Dev]) {
    // Only files are stopped from here. "Stop the music" is not about them.
    const PLAIN: &[&str] = &[
        "stop", "cancel", "abort", "halt", "it", "that", "this", "the", "all", "everything", "file", "files", "transfer",
        "transfers", "download", "upload", "sending", "send", "my", "please", "now", "of", "them",
    ];
    let jobs = jobs(inner);
    let live: Vec<&Job> = jobs.iter().filter(|j| j.live()).collect();
    let other: Vec<&String> = asked(all).iter().filter(|w| !PLAIN.contains(&w.as_str())).collect();
    let chosen: Vec<&Job> = if other.is_empty() {
        live.clone()
    } else {
        let named = |j: &&Job| {
            let name = words(&j.name);
            other.iter().all(|w| name.contains(w))
        };
        let chosen: Vec<&Job> = live.iter().copied().filter(named).collect();
        if chosen.is_empty() {
            return answer(inner, "I can only stop files from here, and I don't see one by that name.");
        }
        chosen
    };
    let every = any(all, &["all", "everything"]);
    match chosen.as_slice() {
        [] => answer(inner, "Nothing is on the way right now."),
        [one] => {
            stop_job(inner, &one.id, &one.name);
        }
        many if every => many.iter().for_each(|j| {
            stop_job(inner, &j.id, &j.name);
        }),
        many => {
            answer(inner, "Which one should I stop?");
            many.iter().take(FEW).for_each(|j| card(inner, live_card(devices, j)));
        }
    }
}

fn resume(inner: &Arc<Inner>, devices: &[Dev]) {
    let all = jobs(inner);
    if let Some(j) = all.iter().find(|j| j.state == "waiting") {
        card(inner, live_card(devices, j));
    } else if all.iter().any(|j| j.state == "moving") {
        answer(inner, "It is already on its way.");
    } else if let Some(j) = all.iter().rev().find(|j| j.state == "failed" && j.out) {
        send_again(inner, devices, j);
    } else {
        answer(inner, "There is nothing waiting to carry on.");
    }
}

// ---------- files to send or take: the page has the file picker, so he shows the way there

fn files(inner: &Inner, all: &[String], devices: &[Dev], take: bool) {
    if devices.is_empty() {
        return nothing_paired(inner);
    }
    let (mut meant, spoke) = meant(all, devices);
    if spoke && meant.is_empty() {
        return answer(inner, "I don't see a device like that paired with this PC.");
    }
    if !spoke {
        meant = devices.iter().collect();
    }
    let whom = match meant.as_slice() {
        [d] => d.name.as_str(),
        _ => "a device",
    };
    let button = if take { "Take files" } else { "Send files" };
    let mut c = Card::new(format!("I can't pick a file from words without an AI. Open {whom} and press {button}."));
    for d in meant.iter().take(FEW) {
        c = c.button(format!("Open {}", d.name), "Show its page", Act::Show("dev", d.id.clone()));
    }
    card(inner, c);
}

// ---------- copies

/// Words that ask, and are not what is looked for.
const NOT_SOUGHT: &[&str] = &[
    "find", "search", "show", "look", "for", "me", "my", "mine", "the", "that", "this", "those", "a", "an", "i", "ive",
    "is", "was", "are", "were", "it", "did", "do", "have", "had", "of", "from", "on", "in", "to", "at", "with", "about",
    "where", "wheres", "what", "whats", "which", "get", "grab", "put", "send", "share", "beam", "copy", "copied",
    "copies", "clip", "clips", "clipboard", "omniclip", "link", "links", "url", "website", "picture", "pictures",
    "photo", "image", "screenshot", "text", "note", "file", "files", "folder", "say", "says", "saying", "said",
    "containing", "contains", "word", "words", "one", "thing", "something", "last", "latest", "newest", "recent",
    "earlier", "today", "yesterday", "morning", "tonight", "ago", "please", "give", "use", "back", "again", "pc", "computer", "laptop", "desktop", "phone", "tablet", "here",
];

fn since(at_ms: u64) -> String {
    let now = std::time::SystemTime::UNIX_EPOCH.elapsed().map_or(0, |d| d.as_millis());
    let minutes = u64::try_from(now).unwrap_or(u64::MAX).saturating_sub(at_ms) / 60_000;
    match minutes {
        0 => "just now".into(),
        1 => "a minute ago".into(),
        2..=89 => format!("{minutes} minutes ago"),
        90..=2879 => format!("{} hours ago", (minutes + 30) / 60),
        _ => format!("{} days ago", minutes / 1440),
    }
}

fn link(text: &str) -> bool {
    text.contains("http://") || text.contains("https://") || text.contains("www.")
}

/// The start of a long text, lower case: enough to find it, quick enough for the window's thread.
fn searched(text: &str) -> String {
    text.chars().take(100_000).collect::<String>().to_lowercase()
}

fn copies(inner: &Inner, all: &[String], devices: &[Dev], send: bool) {
    let list = crate::clips::seen(inner);
    if list.is_empty() {
        return answer(inner, "There is nothing in the omniclip yet.");
    }
    let (meant, spoke) = meant(all, devices);
    if spoke && meant.is_empty() {
        return answer(inner, "I don't see a device like that paired with this PC.");
    }
    let here = all.join(" ").contains("this pc") || any(all, &["here"]);
    // With "send" the device is where it goes; else where it was copied.
    let from: Vec<DeviceId> = if send {
        Vec::new()
    } else if spoke {
        meant.iter().filter_map(|d| d.peer()).collect()
    } else if here {
        vec![inner.me]
    } else {
        Vec::new()
    };
    let own: Vec<String> = meant.iter().flat_map(|d| words(&d.name)).collect();
    let sought: Vec<&String> =
        all.iter().filter(|w| !NOT_SOUGHT.contains(&w.as_str()) && !FILLERS.contains(&w.as_str()) && !own.contains(w)).collect();
    let fits = |c: &&Seen| {
        let text = c.text.as_deref().map(searched);
        let kind = if any(all, &["link", "links", "url", "website"]) {
            text.as_deref().is_some_and(link)
        } else if any(all, &["picture", "pictures", "photo", "image", "screenshot"]) {
            c.kind == "picture"
        } else if any(all, &["file", "files", "folder"]) {
            c.kind == "files"
        } else if any(all, &["text", "note"]) {
            c.kind == "text"
        } else {
            true
        };
        let body = text.unwrap_or_else(|| if c.kind == "files" { c.preview.to_lowercase() } else { String::new() });
        kind && (from.is_empty() || from.contains(&c.origin)) && sought.iter().all(|w| body.contains(w.as_str()))
    };
    let found: Vec<&Seen> = list.iter().filter(fits).collect();
    let more = found.len() > FEW;
    if found.is_empty() {
        return answer(inner, "I don't see a copy like that. Try one word that is in it.");
    }
    answer(inner, match found.len() {
        1 => "Here it is.".into(),
        n if n <= FEW => format!("I found {n}. The newest is first."),
        n => format!("I found {n}. Here are the newest {FEW}. The rest are in Omniclip."),
    });
    let may = inner.state().you_may.clone();
    let takes = |d: &&Dev| {
        d.online() && d.peer().is_some_and(|p| may.get(&p).is_some_and(|r| r.has(Right::ClipGive)))
    };
    // With "send", the one device he named.
    let chosen = match meant.as_slice() {
        [one] if send && spoke => Some(one.id.as_str()),
        _ => None,
    };
    let shown_count = found.len().min(FEW);
    for (at, c) in found.into_iter().take(FEW).enumerate() {
        let id = hex(&c.id.0);
        let who = if c.origin == inner.me {
            "this PC".to_owned()
        } else {
            device_name(devices, &hex(&c.origin.0))
        };
        let mut shown = Card::new(format!("Copied on {who}, {}.", since(c.at_ms)));
        shown.details = cut(&c.preview.split_whitespace().collect::<Vec<_>>().join(" "), PREVIEW);
        shown.copy = Some(id.clone());
        // Files can only be sent on from where they were copied; a text or picture only once it is here.
        let can_go = if c.kind == "files" { c.origin == inner.me } else { c.here };
        let mut there: Vec<&Dev> =
            devices.iter().filter(takes).filter(|d| can_go && d.peer() != Some(c.origin)).collect();
        there.sort_by_key(|d| Some(d.id.as_str()) != chosen);
        there.truncate(FEW);
        let first_is_chosen = there.first().is_some_and(|d| Some(d.id.as_str()) == chosen);
        let several = there.len() > 1;
        let mut puts: Vec<(String, &'static str, Act)> = there
            .into_iter()
            .map(|d| {
                (format!("Put on {}", d.name), "Put it on that clipboard", Act::Put(id.clone(), d.id.clone()))
            })
            .collect();
        let use_here = ("Use here".to_owned(), "Put it on this PC's clipboard", Act::Use(id.clone()));
        // What was asked for comes first. Of several that he did not choose among, none is the bright one.
        if send && !puts.is_empty() {
            if several && !first_is_chosen {
                shown.best = None;
            }
            puts.push(use_here);
        } else {
            puts.insert(0, use_here);
        }
        shown.buttons = puts;
        if more && at + 1 == shown_count {
            shown = shown.button("Open Omniclip", "All your copies", Act::Show("clips", String::new()));
        }
        card(inner, shown);
    }
}

// ---------- doing

fn open_page(inner: &Inner, panel: &str, device: &str) {
    if panel == "dev" && !devices(inner).iter().any(|d| d.id == device) {
        return answer(inner, "That device is not paired any more.");
    }
    inner.emit("show", json!({"panel": panel, "id": device}));
    answer(inner, "There it is on the page.");
}

/// Deleting, forgetting and opening: he only shows where it is done.
fn hands_off(inner: &Inner, all: &[String], named: &[&Dev]) {
    let first = asked(all).first().map(String::as_str).unwrap_or_default();
    let away = matches!(first, "delete" | "remove" | "erase" | "forget");
    if away && (any(all, COPY) || any(all, THINGS)) {
        let c = Card::new("I can't delete copies from the chat. You can do it in Omniclip.");
        return card(inner, c.button("Open Omniclip", "Where copies are deleted", Act::Show("clips", String::new())));
    }
    match named {
        [one] if first == "open" => open_page(inner, "dev", &one.id),
        [_, ..] if first == "open" => which(inner, "Which one do you want to open?", named),
        [_, ..] if away => which(inner, "You can do that on its page. Call me from there.", named),
        _ => answer(inner, "I can't do that from here."),
    }
}

fn understood(inner: &Arc<Inner>, typed: &str) {
    let all = words(typed);
    let devices = devices(inner);
    let (named, spoke) = meant(&all, &devices);
    let jobs = jobs(inner);
    let ask = understand(&all, spoke, !jobs.is_empty());
    // A file he names is answered about, before anything general and before he says that he cannot.
    if matches!(ask, Ask::Progress | Ask::Landed | Ask::Unknown) {
        let files = spoken_of(&all, &jobs);
        if !files.is_empty() {
            return report(inner, &devices, &files);
        }
    }
    match ask {
        Ask::Help => offer(inner, HELP),
        Ask::Thanks => answer(inner, "Any time."),
        Ask::HandsOff => hands_off(inner, &all, &named),
        Ask::Stop => stop(inner, &all, &devices),
        Ask::Resume => resume(inner, &devices),
        Ask::Why => {
            if devices.is_empty() {
                return nothing_paired(inner);
            }
            if spoke && named.is_empty() {
                let c = Card::new("Nothing like that is paired with this PC yet.");
                return card(inner, c.button("Add a device", "Show the pairing code", Act::AddDevice));
            }
            let among: Vec<&Dev> = if spoke { named } else { devices.iter().collect() };
            if among.len() > 1 && among.iter().all(|d| d.online()) {
                return match among.iter().find(|d| less(d).is_some()) {
                    Some(d) => card(inner, why(inner, d)),
                    None => which(inner, "They are all connected. Which one do you want to open?", &among),
                };
            }
            // The one that is missing is the one asked about.
            if let Some(d) = among.iter().find(|d| !d.online()).or(among.first()) {
                card(inner, why(inner, d));
            }
        }
        Ask::Connected => match named.as_slice() {
            [one] => card(inner, why(inner, one)),
            _ => connected(inner, &devices),
        },
        Ask::Landed => landed(inner, &all, &devices),
        Ask::Progress => progress(inner, &devices),
        Ask::Copy { send } => copies(inner, &all, &devices, send),
        Ask::SendFile => files(inner, &all, &devices, false),
        Ask::TakeFile => files(inner, &all, &devices, true),
        // The one thing an AI is asked. What it gives back is words to show, and can start nothing.
        Ask::Unknown => {
            if !crate::think::ask(inner, typed) {
                offer(inner, UNKNOWN);
                crate::think::hint(inner);
            }
        }
    }
}

fn press(inner: &Arc<Inner>, id: &str) {
    let found = {
        let mut bot = lock(&inner.joybot);
        let found = bot.presses.iter().find(|p| p.id == id).cloned();
        if let Some(p) = &found {
            bot.offered = None;
            // An idea goes once it is answered.
            if p.line.is_empty() {
                bot.answered(p.act.clone());
            }
        }
        found
    };
    let Some(press) = found else {
        return answer(inner, "That button is too old now, so I did nothing. Ask me again.");
    };
    let devices = devices(inner);
    let run = |cmd: &str, args: Value| {
        let request = json!({"cmd": cmd, "args": args}).to_string();
        let reply: Value = serde_json::from_str(&crate::commands::command(inner, &request)).unwrap_or_default();
        match reply["ok"] == true {
            true => Ok(()),
            false => Err(reply["error"].as_str().unwrap_or("That did not work.").to_owned()),
        }
    };
    match press.act {
        Act::AddDevice => {
            inner.emit("show", json!({"panel": "add", "id": ""}));
            answer(inner, "I opened Add a device on the page.");
        }
        Act::CallAgain(device) => match devices.iter().find(|d| d.id == device) {
            None => answer(inner, "That device is not paired any more."),
            Some(d) if d.online() => answer(inner, back(d)),
            Some(d) => match (run("network_changed", json!({})), d.peer()) {
                (Ok(()), Some(peer)) => {
                    answer(inner, "Okay, I am calling again. Give it a few seconds.");
                    let mut bot = lock(&inner.joybot);
                    bot.waits.retain(|w| w.0 != peer);
                    bot.waits.push((peer, Instant::now() + ANSWERS_WITHIN));
                }
                (Err(why), _) => answer(inner, why),
                (Ok(()), None) => {}
            },
        },
        Act::Show(panel, device) => open_page(inner, panel, &device),
        Act::OpenFolder => {
            // The page opens it, the same way as its own link to that folder.
            inner.emit("open_landed", json!({}));
            answer(inner, "Opening the folder.");
        }
        Act::Why(device) => match devices.iter().find(|d| d.id == device) {
            Some(d) => card(inner, why(inner, d)),
            None => answer(inner, "That device is not paired any more."),
        },
        Act::Connected => connected(inner, &devices),
        Act::Copies => copies(inner, &[], &devices, false),
        Act::Status => progress(inner, &devices),
        Act::Check(job) => match jobs(inner).iter().find(|j| j.id == job) {
            Some(j) => file(inner, &devices, j),
            None => progress(inner, &devices),
        },
        Act::Use(clip) => {
            let whole = crate::clips::seen(inner).iter().any(|c| hex(&c.id.0) == clip && c.here);
            match run("clip_use", json!({ "id": clip })) {
                Ok(()) if whole => answer(inner, "It is on this PC's clipboard. Paste it where you like."),
                Ok(()) => answer(inner, "It is on its way to this PC's clipboard."),
                Err(why) => answer(inner, why),
            }
        }
        Act::Put(clip, device) => match run("clip_use", json!({"id": clip, "to": device})) {
            Ok(()) => answer(inner, format!("I sent it to the clipboard of {}.", device_name(&devices, &device))),
            Err(why) => answer(inner, why),
        },
        Act::Stop(job) => {
            let all = jobs(inner);
            let name = all.iter().find(|j| j.id == job && j.live()).map(|j| j.name.clone());
            match name {
                Some(name) => {
                    if stop_job(inner, &job, &name) {
                        spent(inner, &press.line);
                    }
                }
                None => {
                    answer(inner, "That file is not on the way any more.");
                    spent(inner, &press.line);
                }
            }
        }
    }
    refresh(inner);
}

/// The buttons of this line have had their turn: they go gray and do nothing more.
fn spent(inner: &Inner, id: &str) {
    let line = {
        let mut bot = lock(&inner.joybot);
        bot.presses.retain(|p| p.line != id);
        let Some(line) = bot.lines.iter_mut().find(|l| l["id"] == id) else { return };
        line["old"] = true.into();
        let mut line = line.clone();
        // Without words, so that he does not say it again.
        line.as_object_mut().map(|l| l.remove("text"));
        line
    };
    inner.emit("joybot", json!({ "line": line }));
}

fn cut(text: &str, max: usize) -> String {
    match text.char_indices().nth(max) {
        Some((at, _)) => format!("{}\u{2026}", text[..at].trim_end()),
        None => text.to_owned(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn heard(text: &str) -> Ask {
        let all = words(text);
        let device = any(&all, DEVICES);
        understand(&all, device, false)
    }

    #[test]
    fn files_by_their_sort_count_once_there_was_a_transfer() {
        let with = |text: &str| understand(&words(text), false, true);
        assert_eq!(with("where is my film"), Ask::Landed);
        assert_eq!(with("is the song there"), Ask::Progress);
        assert_eq!(with("why isn't my video sending"), Ask::Progress);
        assert_eq!(heard("where is my film"), Ask::Unknown);
        assert_eq!(with("send the drawing to my phone"), Ask::SendFile);
        assert_eq!(heard("how is harbor walk doing"), Ask::Progress);
        assert_eq!(heard("how's it going"), Ask::Progress);
        assert_eq!(heard("how is my laptop doing"), Ask::Why);
        assert_eq!(heard("how are you"), Ask::Unknown);
    }

    #[test]
    fn thanks_and_yes_are_only_themselves() {
        assert_eq!(heard("thank you very much"), Ask::Thanks);
        assert_eq!(heard("thanks, now stop"), Ask::Unknown);
        assert!(yes(&words("Yes please")) && yes(&words("ok")));
        assert!(!yes(&words("yes forget it")) && !yes(&words("")));
    }

    #[test]
    fn free_wording_is_understood() {
        let cases: &[(Ask, &[&str])] = &[
            (Ask::Why, &[
                "Why can't I see my PC?", "why cant i see my phone", "where's my phone", "My phone is not showing up", "the laptop is offline",
                "Why won\u{2019}t it connect?", "where is my phone", "find my phone",
            ]),
            (Ask::Connected, &["What is connected?", "is my phone connected", "show my devices", "who is online"]),
            (Ask::Stop, &["stop", "Cancel the transfer", "please stop sending that", "can you stop it"]),
            (Ask::Resume, &["resume", "carry on with the file", "keep going"]),
            (Ask::Landed, &["where did the file go?", "where did it land", "where are my downloads"]),
            (Ask::Progress, &[
                "how is the transfer going", "what's going on", "did the file arrive", "is it done",
                "why isn't my file sending",
            ]),
            (Ask::Copy { send: false }, &[
                "find the link I copied on the laptop", "where is that link I copied", "where's the link", "give me that link","search for recipe",
                "I can't find what I copied", "show me the last picture",
            ]),
            (Ask::Copy { send: true }, &["send the link to my phone", "put that on the laptop", "copy that note to my phone"]),
            (Ask::SendFile, &["send yesterday's film to the PC", "share the photos"]),
            (Ask::TakeFile, &["get the picture from my phone"]),
            (Ask::HandsOff, &["delete that copy", "forget my phone", "open Krita", "press enter"]),
            (Ask::Help, &["help", "what can you do?", "hi joybot"]),
            (Ask::Unknown, &["write me a poem", "what is the weather", "asdfgh"]),
        ];
        for (want, texts) in cases {
            for text in *texts {
                assert_eq!(&heard(text), want, "{text}");
            }
        }
    }

    #[test]
    fn a_question_about_stopping_is_no_order_to_stop() {
        for text in ["why did it stop", "did the file stop?", "don't stop", "when will it stop"] {
            assert_ne!(heard(text), Ask::Stop, "{text}");
        }
    }

    #[test]
    fn nothing_but_signs_and_very_long_words_do_not_break_anything() {
        assert_eq!(heard("?!  \u{2026}"), Ask::Help);
        assert_eq!(heard(&"x".repeat(100_000)), Ask::Unknown);
        assert_eq!(cut("\u{e9}\u{e9}\u{e9}", 2), "\u{e9}\u{e9}\u{2026}");
    }

    #[test]
    fn a_folder_is_said_by_its_name() {
        let folder: std::path::PathBuf = ["home", "me", "Downloads", "Joy Portal"].iter().collect();
        assert_eq!(said(&folder), "Joy Portal, in Downloads");
        assert_eq!(said(std::path::Path::new("Joy")), "Joy");
    }

    #[test]
    fn a_long_wait_is_said_in_hours() {
        let then = Instant::now().checked_sub(std::time::Duration::from_secs(150));
        if let Some(then) = then {
            assert_eq!(ago(then), "about 2 minutes ago");
        }
        assert_eq!(since(0).split(' ').next_back(), Some("ago"));
    }

    #[test]
    fn what_he_says_has_no_dash_for_a_pause() {
        for said in [UNKNOWN, HELP] {
            assert!(!said.contains(" - ") && !said.contains('\u{2014}') && !said.contains('\u{2013}'));
        }
    }
}
