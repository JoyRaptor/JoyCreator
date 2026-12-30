//! Joybot asks a phone's AI (CONTRACT.md, "Joybot's AI"). On the phone: who may, how often, and what the shell is
//! asked and says back. On the computer: the asking, and the answer as it grows in his chat.
//!
//! **An answer is words to show.** It is never read as words to him, and nothing is done because of it.
//! Nothing of what is said is written or logged. Only the times of the questions are kept, so that a restart does not
//! start a new hour. The lock here is never held while the door's list, his chat or the shell is asked.

use std::{
    collections::{HashMap, VecDeque},
    fs,
    path::{Path, PathBuf},
    sync::Arc,
    time::SystemTime,
};

use joyportal_contract::{
    DeviceId, Id, Message, Right, Rights,
    messages::{
        AnswerEnd, AnswerPiece, Ask, AskStop, DeviceKind, Said, ThinkNow, ThinkWatch, WORDS_MAX, Fail, Failed,
    },
    wire::{Line, List, Private},
};
use joyportal_link::{Talk, lock};
use serde_json::{Value, json};

use crate::core::{Inner, hex, random, unhex};

/// Questions one device may ask in an hour, counted here on the phone.
const HOUR_MAX: usize = 60;
const HOUR_S: u64 = 3600;
/// The longest answer, in characters. What comes after it is not sent and not shown.
const ANSWER_MAX: usize = 32_000;
/// The last lines of his talk with the AI that go along with a question.
const PAST: usize = 6;
/// The most bytes of one of them.
const PAST_BYTES: usize = 8000;
const PIECE: usize = 4096;
const FILE: &str = "think_hour.json";

// Why an answer is over, as `AnswerEnd` says it.
const WHOLE: u8 = 0;
const NO_AI: u8 = 1;
const REFUSED: u8 = 2;
const USED_UP: u8 = 3;
const NO_INTERNET: u8 = 4;
const TOO_MANY: u8 = 5;
const BUSY: u8 = 6;
const FAILED: u8 = 7;

const CUT_OFF: &str = "My phone's AI was cut off.";
const STOPPED: &str = "I stopped before an answer came.";
const HINT: &str = "With your phone's AI I could do more. Turn it on in Joybot's settings on your phone.";

fn sentence(why: u8) -> &'static str {
    match why {
        NO_AI => "My phone has no AI set up yet. Set one up in Joy Creator on your phone.",
        REFUSED => "The AI service refused the question.",
        USED_UP => "That AI service has reached its limit. Try again later.",
        NO_INTERNET => "My phone has no internet just now.",
        TOO_MANY => "That is a lot of questions for one hour. Try again a bit later.",
        BUSY => "My phone is still answering another question.",
        _ => "My phone's AI could not answer.",
    }
}

// ---------- what is kept

/// Somebody who is told how our AI is.
struct Watcher {
    talk: Arc<Talk>,
    req: Id,
    told: Option<(bool, String)>,
}

/// A question the shell is answering.
struct Answering {
    talk: Arc<Talk>,
    req: Id,
    /// Characters sent.
    sent: usize,
}

/// A phone we watch.
struct Theirs {
    talk: Arc<Talk>,
    req: Id,
    now: Option<(bool, String)>,
}

/// Our question that is being answered.
struct Asking {
    peer: DeviceId,
    talk: Arc<Talk>,
    req: Id,
    /// The bubble in his chat.
    line: String,
    words: String,
    came: String,
}

#[derive(Default)]
pub(crate) struct Think {
    // The phone.
    /// What the shell said: an AI is set up, and its model.
    ai: (bool, String),
    watchers: Vec<Watcher>,
    answering: HashMap<DeviceId, Answering>,
    /// When each device asked, in seconds since 1970.
    hour: HashMap<String, Vec<u64>>,
    file: PathBuf,
    // The computer.
    theirs: HashMap<DeviceId, Theirs>,
    asking: Option<Asking>,
    /// What was said with the AI: his lines (true) and Joybot's.
    past: VecDeque<(bool, String)>,
    /// The quiet line was said.
    hinted: bool,
}

impl Think {
    pub(crate) fn load(data_dir: &Path) -> Think {
        let file = data_dir.join(FILE);
        let hour = fs::read(&file).ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or_default();
        Think { hour, file, ..Think::default() }
    }

    /// Count one question of this device now, unless the hour is full.
    fn count(&mut self, who: &str, now: u64) -> bool {
        self.hour.retain(|_, times| {
            times.retain(|t| now.abs_diff(*t) < HOUR_S);
            !times.is_empty()
        });
        let times = self.hour.entry(who.to_owned()).or_default();
        if times.len() >= HOUR_MAX {
            return false;
        }
        times.push(now);
        let _ = fs::write(&self.file, json!(self.hour).to_string());
        true
    }
}

fn now_s() -> u64 {
    SystemTime::UNIX_EPOCH.elapsed().map_or(0, |d| d.as_secs())
}

fn phone(inner: &Inner) -> bool {
    inner.card.device == DeviceKind::Android
}

/// What may be shown: no zero, no control character but a new line or tab, nothing that turns the writing direction.
fn clean(text: &str) -> String {
    text.chars()
        .filter(|c| {
            !(c.is_control() && !matches!(c, '\n' | '\t'))
                && !matches!(c, '\u{061c}' | '\u{200e}' | '\u{200f}' | '\u{202a}'..='\u{202e}' | '\u{2066}'..='\u{2069}')
        })
        .collect()
}

/// The start of a text, no more bytes than this, and whole characters.
fn head(text: &str, max: usize) -> &str {
    let mut at = text.len().min(max);
    while !text.is_char_boundary(at) {
        at -= 1;
    }
    &text[..at]
}

// ---------- the commands

/// `None`: not one of these.
pub(crate) fn command(inner: &Arc<Inner>, cmd: &str, args: &Value) -> Option<Result<Value, String>> {
    let ask = || args["ask"].as_str().and_then(unhex::<16>).map(Id);
    Some(match cmd {
        "set_think" => set(inner, args),
        "think_ai" => {
            let model = Line::<128>::tidy(args["model"].as_str().unwrap_or_default());
            set_ai(inner, args["ready"] == true, model.as_str());
            Ok(json!({}))
        }
        "think_piece" => match ask() {
            Some(req) => piece(inner, req, args["text"].as_str().unwrap_or_default()),
            None => Err(OVER.into()),
        }
        .map(|()| json!({})),
        "think_end" => match ask() {
            Some(req) => {
                let why = args["why"].as_u64().and_then(|w| u8::try_from(w).ok()).filter(|w| *w <= FAILED);
                end(inner, req, why.unwrap_or(FAILED))
            }
            None => Err(OVER.into()),
        }
        .map(|()| json!({})),
        _ => return None,
    })
}

const OVER: &str = "That question is over.";

/// `set_think {id, on}`: the one way the right is given. Only on a phone, only for a computer that is his own.
fn set(inner: &Arc<Inner>, args: &Value) -> Result<Value, String> {
    let id = args["id"].as_str().and_then(unhex::<32>).map(DeviceId);
    let on = args["on"].as_bool().ok_or("\"on\" is missing.")?;
    let not_paired = "That device is not paired.";
    let id = id.ok_or(not_paired)?;
    {
        let mut door = lock(&inner.door);
        let peer = door.peer(&id).ok_or(not_paired)?;
        if on && !(phone(inner) && peer.rights.is_mine() && peer.device != DeviceKind::Android) {
            return Err("Only a phone can allow this, for a computer that is your own device.".into());
        }
        let rights = peer.rights.with(Right::Think, on);
        door.allow(&id, rights);
    }
    if !on {
        revoked(inner, id);
    }
    // The conversation tells the computer at its next look.
    inner.stir();
    inner.list_changed();
    Ok(json!({}))
}

// ---------- the phone

/// May this device ask us now.
fn may(inner: &Inner, peer: DeviceId) -> bool {
    phone(inner) && inner.peer(&peer).is_some_and(|p| p.rights.is_mine() && p.rights.has(Right::Think))
}

fn set_ai(inner: &Inner, ready: bool, model: &str) {
    lock(&inner.think).ai = (ready, model.to_owned());
    tell_watchers(inner);
}

fn tell_watchers(inner: &Inner) {
    let due: Vec<(Arc<Talk>, ThinkNow)> = {
        let mut think = lock(&inner.think);
        let now = think.ai.clone();
        think
            .watchers
            .iter_mut()
            .filter(|w| w.told.as_ref() != Some(&now))
            .map(|w| {
                w.told = Some(now.clone());
                let message = ThinkNow { req: w.req, ready: now.0, model: Line::tidy(&now.1) };
                (w.talk.clone(), message)
            })
            .collect()
    };
    for (talk, message) in due {
        // A right taken back is refused by the door.
        let _ = talk.send(&message.into());
    }
}

fn refuse(talk: &Arc<Talk>, req: Id, why: Fail) {
    let _ = talk.send(&Failed { req, why }.into());
}

pub(crate) fn watched(inner: &Inner, talk: &Arc<Talk>, req: Id) {
    let peer = talk.peer();
    if !may(inner, peer) {
        return refuse(talk, req, Fail::NotAllowed);
    }
    {
        let mut think = lock(&inner.think);
        think.watchers.retain(|w| w.talk.peer() != peer);
        think.watchers.push(Watcher { talk: talk.clone(), req, told: None });
    }
    tell_watchers(inner);
}

pub(crate) fn asked(inner: &Inner, talk: &Arc<Talk>, m: &Ask) {
    let peer = talk.peer();
    if !may(inner, peer) {
        return refuse(talk, m.req, Fail::NotAllowed);
    }
    let who = hex(&peer.0);
    let why = {
        let mut think = lock(&inner.think);
        if think.answering.contains_key(&peer) {
            Some(BUSY)
        } else if !think.count(&who, now_s()) {
            Some(TOO_MANY)
        } else {
            think.answering.insert(peer, Answering { talk: talk.clone(), req: m.req, sent: 0 });
            None
        }
    };
    if let Some(why) = why {
        let _ = talk.send(&AnswerEnd { req: m.req, why }.into());
        return;
    }
    let past: Vec<Value> =
        m.past.as_slice().iter().map(|s| json!({"me": s.me, "text": s.text.reveal()})).collect();
    // For the shell, never for the page: it holds his words.
    inner.emit("think_ask", json!({"ask": hex(&m.req.0), "words": m.words.reveal(), "past": past}));
}

/// The shell is told to give a question up.
fn give_up(inner: &Inner, reqs: &[Id]) {
    for req in reqs {
        inner.emit("think_stop", json!({"ask": hex(&req.0)}));
    }
}

/// Words from the shell for a question that runs. An error tells it to give the question up.
fn piece(inner: &Inner, req: Id, text: &str) -> Result<(), String> {
    let (peer, talk, room) = {
        let think = lock(&inner.think);
        let (peer, a) = think.answering.iter().find(|(_, a)| a.req == req).ok_or(OVER)?;
        (*peer, a.talk.clone(), ANSWER_MAX.saturating_sub(a.sent))
    };
    let text: String = text.chars().filter(|c| *c != '\0').take(room).collect();
    let mut rest = text.as_str();
    while !rest.is_empty() {
        let now = head(rest, PIECE);
        rest = &rest[now.len()..];
        let sent = Private::new(now)
            .ok()
            .filter(|_| may(inner, peer))
            .is_some_and(|text| talk.send(&AnswerPiece { req, text }.into()).is_ok());
        if !sent {
            lock(&inner.think).answering.retain(|_, a| a.req != req);
            let _ = talk.send(&AnswerEnd { req, why: FAILED }.into());
            return Err(OVER.into());
        }
    }
    if let Some(a) = lock(&inner.think).answering.get_mut(&peer) {
        a.sent += text.chars().count();
    }
    Ok(())
}

fn end(inner: &Inner, req: Id, why: u8) -> Result<(), String> {
    let talk = {
        let mut think = lock(&inner.think);
        let peer = think.answering.iter().find(|(_, a)| a.req == req).map(|(p, _)| *p).ok_or(OVER)?;
        think.answering.remove(&peer).map(|a| a.talk)
    };
    if let Some(talk) = talk {
        // The door refuses it when the right is gone.
        let _ = talk.send(&AnswerEnd { req, why }.into());
    }
    Ok(())
}

pub(crate) fn ask_stopped(inner: &Inner, peer: DeviceId, req: Id) {
    let gone = {
        let mut think = lock(&inner.think);
        let running = think.answering.get(&peer).is_some_and(|a| a.req == req);
        running.then(|| think.answering.remove(&peer)).flatten().is_some()
    };
    if gone {
        give_up(inner, &[req]);
    }
}

/// `Cancel` for a watch of ours.
pub(crate) fn cancelled(inner: &Inner, peer: DeviceId, req: Id) {
    lock(&inner.think).watchers.retain(|w| !(w.req == req && w.talk.peer() == peer));
    ask_stopped(inner, peer, req);
}

// ---------- the computer

/// What he said we may do there.
pub(crate) fn told(inner: &Inner, peer: DeviceId, rights: Rights) {
    if rights.has(Right::Think) {
        listen(inner, peer);
    } else if lock(&inner.think).theirs.remove(&peer).is_some() {
        show_model(inner);
    }
}

/// Watch the AI of a phone of our own that lets us use it, if not already watched.
pub(crate) fn listen(inner: &Inner, to: DeviceId) {
    if phone(inner) || !usable(inner, to) || lock(&inner.think).theirs.contains_key(&to) {
        return;
    }
    let req = Id(random());
    let watch = Message::from(ThinkWatch { req });
    let Some(talk) = inner.talk_for(to, &watch) else { return };
    lock(&inner.think).theirs.insert(to, Theirs { talk: talk.clone(), req, now: None });
    // Refused by the door unless both know the message.
    if talk.send(&watch).is_err() {
        lock(&inner.think).theirs.remove(&to);
    }
}

/// A phone that is his own, and that says we may.
fn usable(inner: &Inner, to: DeviceId) -> bool {
    let own = inner.peer(&to).is_some_and(|p| p.device == DeviceKind::Android && p.rights.is_mine());
    own && inner.state().you_may.get(&to).is_some_and(|r| r.has(Right::Think))
}

pub(crate) fn now_came(inner: &Inner, peer: DeviceId, m: &ThinkNow) {
    let changed = {
        let mut think = lock(&inner.think);
        match think.theirs.get_mut(&peer).filter(|t| t.req == m.req) {
            Some(t) => {
                let now = Some((m.ready, m.model.as_str().to_owned()));
                let changed = t.now != now;
                t.now = now;
                changed
            }
            None => false,
        }
    };
    if changed {
        show_model(inner);
    }
}

/// The phone to ask, and the model's name, if one can be asked now.
fn ready(inner: &Inner) -> Option<(DeviceId, String)> {
    let mut all: Vec<(DeviceId, String)> = lock(&inner.think)
        .theirs
        .iter()
        .filter_map(|(id, t)| t.now.as_ref().filter(|n| n.0).map(|n| (*id, n.1.clone())))
        .collect();
    all.sort();
    all.into_iter().find(|(id, _)| usable(inner, *id) && inner.talks(*id).iter().any(|t| t.is_ready()))
}

/// The name for the small place under his own; empty when no phone can be asked.
pub(crate) fn model(inner: &Inner) -> String {
    ready(inner).map_or_else(String::new, |r| r.1)
}

/// What the ideas row says while an answer is on its way, or empty.
pub(crate) fn busy(inner: &Inner) -> &'static str {
    if lock(&inner.think).asking.is_some() { "Asking my phone's AI" } else { "" }
}

fn show_model(inner: &Inner) {
    let model = model(inner);
    inner.emit("joybot", json!({ "model": model }));
}

/// Ask the AI, with his words and nothing else of this computer. False: there is none to ask.
pub(crate) fn ask(inner: &Inner, words: &str) -> bool {
    let words = words.replace('\0', "");
    if words.is_empty() || words.chars().count() > WORDS_MAX {
        return false;
    }
    let Some((peer, _)) = ready(inner) else { return false };
    let past: Vec<Said> = lock(&inner.think)
        .past
        .iter()
        .filter_map(|(me, text)| Some(Said { me: *me, text: Private::new(head(text, PAST_BYTES)).ok()? }))
        .collect();
    let req = Id(random());
    let (Ok(past), Ok(private)) = (List::new(past), Private::new(words.as_str())) else { return false };
    let message = Message::from(Ask { req, past, words: private });
    let Some(talk) = inner.talk_for(peer, &message) else { return false };
    let line = crate::joybot::bubble(inner);
    lock(&inner.think).asking =
        Some(Asking { peer, talk: talk.clone(), req, line, words, came: String::new() });
    crate::joybot::status(inner, busy(inner), &model(inner));
    // The answer may be here before `send` returns, so he is ready for it first.
    if talk.send(&message).is_err() {
        finish(inner, req, Some(CUT_OFF));
    }
    true
}

/// Once in a run, when he knew nothing and there was no AI to ask: why not.
pub(crate) fn hint(inner: &Inner) {
    let phones: Vec<DeviceId> =
        lock(&inner.door).peers().filter(|(_, p)| p.device == DeviceKind::Android).map(|(id, _)| *id).collect();
    // Turned on, and the phone only away just now: nothing to say.
    let on = phones.iter().any(|id| inner.state().you_may.get(id).is_some_and(|r| r.has(Right::Think)));
    if phones.is_empty() || (on && lock(&inner.think).theirs.is_empty()) {
        return;
    }
    let text = {
        let mut think = lock(&inner.think);
        if std::mem::replace(&mut think.hinted, true) {
            return;
        }
        // Allowed already, and only the AI itself is missing.
        let none = think.theirs.values().any(|t| t.now.as_ref().is_some_and(|n| !n.0));
        if none { sentence(NO_AI) } else { HINT }
    };
    crate::joybot::answer(inner, text);
}

pub(crate) fn piece_came(inner: &Inner, peer: DeviceId, req: Id, text: &str) {
    let shown = {
        let mut think = lock(&inner.think);
        let Some(a) = think.asking.as_mut().filter(|a| a.req == req && a.peer == peer) else { return };
        let room = ANSWER_MAX.saturating_sub(a.came.chars().count());
        a.came.extend(clean(text).chars().take(room));
        (a.line.clone(), a.came.clone())
    };
    crate::joybot::fill(inner, &shown.0, &shown.1);
}

pub(crate) fn end_came(inner: &Inner, peer: DeviceId, req: Id, why: u8) {
    let empty = {
        let think = lock(&inner.think);
        let Some(a) = think.asking.as_ref().filter(|a| a.req == req && a.peer == peer) else { return };
        a.came.is_empty()
    };
    let note = match why {
        WHOLE if !empty => None,
        WHOLE => Some(sentence(FAILED)),
        why => Some(sentence(why)),
    };
    finish(inner, req, note);
}

/// The question is over. What came stays; `note` says why there is no more.
fn finish(inner: &Inner, req: Id, note: Option<&str>) {
    let over = {
        let mut think = lock(&inner.think);
        if think.asking.as_ref().is_none_or(|a| a.req != req) {
            return;
        }
        let Some(a) = think.asking.take() else { return };
        if !a.came.is_empty() {
            think.past.push_back((true, a.words.clone()));
            think.past.push_back((false, a.came.clone()));
            while think.past.len() > PAST {
                think.past.pop_front();
            }
        }
        a
    };
    if over.came.is_empty() {
        // Nothing came: the bubble itself says it.
        crate::joybot::fill(inner, &over.line, note.unwrap_or(STOPPED));
    } else if let Some(note) = note {
        crate::joybot::answer(inner, note);
    }
    crate::joybot::status(inner, "", &model(inner));
}

/// He wants no more of the answer. True when one was on its way.
pub(crate) fn stop(inner: &Inner) -> bool {
    let running = lock(&inner.think).asking.as_ref().map(|a| (a.talk.clone(), a.req));
    let Some((talk, req)) = running else { return false };
    let _ = talk.send(&AskStop { req }.into());
    finish(inner, req, None);
    true
}

/// `Failed`, or a refusal, for something we asked. True when it was one of ours.
pub(crate) fn ended(inner: &Inner, req: Id) -> bool {
    let (watch, asked) = {
        let mut think = lock(&inner.think);
        let before = think.theirs.len();
        think.theirs.retain(|_, t| t.req != req);
        (think.theirs.len() != before, think.asking.as_ref().is_some_and(|a| a.req == req))
    };
    if watch {
        show_model(inner);
    }
    if asked {
        finish(inner, req, Some(CUT_OFF));
    }
    watch || asked
}

// ---------- when something goes

/// The right went, the device is not his own any more, or it is forgotten: all that hung on it ends at once.
pub(crate) fn revoked(inner: &Inner, peer: DeviceId) {
    let (theirs, mine) = {
        let mut think = lock(&inner.think);
        // The computer's watch is answered by the conversation itself.
        think.watchers.retain(|w| w.talk.peer() != peer);
        let theirs = think.answering.remove(&peer).map(|a| a.req);
        // Ours to a device that is no longer his own.
        let gone = think.theirs.contains_key(&peer) && !inner_own(inner, peer);
        if gone {
            think.theirs.remove(&peer);
        }
        let mine = think.asking.as_ref().filter(|a| a.peer == peer && gone).map(|a| (a.talk.clone(), a.req));
        (theirs, mine)
    };
    if let Some(req) = theirs {
        give_up(inner, &[req]);
    }
    if let Some((talk, req)) = mine {
        let _ = talk.send(&AskStop { req }.into());
        finish(inner, req, Some(CUT_OFF));
    }
}

/// Only the door's lock is taken, which may be held with ours.
fn inner_own(inner: &Inner, peer: DeviceId) -> bool {
    lock(&inner.door).peer(&peer).is_some_and(|p| p.rights.is_mine())
}

pub(crate) fn forget_device(inner: &Inner, peer: DeviceId) {
    revoked(inner, peer);
    let mut think = lock(&inner.think);
    if think.hour.remove(&hex(&peer.0)).is_some() {
        let _ = fs::write(&think.file, json!(think.hour).to_string());
    }
    // What was said may have been said with it.
    think.past.clear();
}

/// A conversation ended.
pub(crate) fn closed(inner: &Inner, talk: &Arc<Talk>) {
    let (gone, cut, watched) = {
        let mut think = lock(&inner.think);
        think.watchers.retain(|w| !Arc::ptr_eq(&w.talk, talk));
        let gone: Vec<Id> =
            think.answering.values().filter(|a| Arc::ptr_eq(&a.talk, talk)).map(|a| a.req).collect();
        think.answering.retain(|_, a| !Arc::ptr_eq(&a.talk, talk));
        let before = think.theirs.len();
        think.theirs.retain(|_, t| !Arc::ptr_eq(&t.talk, talk));
        let cut = think.asking.as_ref().filter(|a| Arc::ptr_eq(&a.talk, talk)).map(|a| a.req);
        (gone, cut, think.theirs.len() != before)
    };
    give_up(inner, &gone);
    if let Some(req) = cut {
        finish(inner, req, Some(CUT_OFF));
    }
    if watched {
        show_model(inner);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn an_hour_holds_sixty_questions_and_then_lets_them_in_again() {
        let dir = tempfile::tempdir().unwrap();
        let mut think = Think::load(dir.path());
        for n in 0..HOUR_MAX {
            assert!(think.count("a", 1000 + n as u64));
        }
        assert!(!think.count("a", 2000));
        assert!(think.count("b", 2000), "each device has its own");
        // After a restart it is still the same hour.
        let mut again = Think::load(dir.path());
        assert!(!again.count("a", 2000));
        assert!(again.count("a", 1000 + HOUR_S), "the first is an hour old");
    }

    #[test]
    fn what_is_shown_cannot_turn_the_writing_or_ring_a_bell() {
        assert_eq!(clean("a\u{202e}b\u{7}\r\n\tc\0"), "ab\n\tc");
        assert_eq!(head("\u{e4}\u{e4}", 3), "\u{e4}");
    }
}
