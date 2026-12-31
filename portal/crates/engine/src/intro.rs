//! Own devices come to know each other (contract 1.16). On unless the owner switched `introduce` off, on every device
//! concerned. A removal the owner asked for "everywhere" (`forget {everywhere: true}`), "not mine, a guest from now on"
//! (`demote`), and the new key of an app that was installed again (contract 1.22) are told and taken without that setting.
//!
//! A device that holds two others as its own, paired by hand, and is held as own by them, tells each of the other.
//! Each statement travels only over the speaker's own authenticated connection, so nobody else can say or replay it.
//! A device known only through an introduction is never believed: it introduces nobody and removes nobody.

use std::{
    collections::{BTreeMap, BTreeSet, HashMap, HashSet},
    fs,
    path::Path,
    sync::Arc,
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};

use joyportal_contract::{
    DeviceId, Door, Kind, Rights,
    door::Peer,
    messages::{ForgetKey, Introduce, MachineMark, Ping, Standing},
    wire::{Line, List},
};
use joyportal_link::{Talk, lock};
use portal_net::Whereabouts;
use serde_json::{Value, json};
use sha2::{Digest, Sha256};

use crate::core::{Inner, hex, unhex};

const FILE: &str = "introduce.json";
/// Accepted from one device in an hour. One pairing brings all the others at once: room for a person with ten devices,
/// and for each of them installed again on the same day.
const PER_HOUR: usize = 20;
const HOUR: Duration = Duration::from_secs(3600);
/// Removed keys that are remembered, and as many whose standing was said.
const FORGOTTEN_MAX: usize = 500;

/// What a device told us of the app and machine it is; see `machine.rs`.
type Mark = [u8; 32];

/// What the owner last said of a key: a guest, or his own again.
#[derive(Clone, Copy)]
struct Said {
    guest: bool,
    /// When, ms since 1970.
    at: u64,
    /// It was his own here before he said "guest", so that "own again" gives it back here too.
    was_own: bool,
}

/// What one conversation has been told of a key.
#[derive(Clone, Copy, PartialEq, Eq, Hash)]
enum Word {
    Here,
    Gone,
    Guest,
    Own,
    Machine,
}

#[derive(Default)]
pub(crate) struct Intro {
    /// What the owner chose; nothing chosen means on.
    chosen: Option<bool>,
    /// Known only through an introduction, and whose.
    by: BTreeMap<DeviceId, DeviceId>,
    /// Removed here: when (ms since 1970), and whether the other own devices are told.
    forgotten: BTreeMap<DeviceId, (u64, bool)>,
    /// Paired by hand here, when: a removal older than that is not taken.
    paired: BTreeMap<DeviceId, u64>,
    /// Called his own by hand here, when: a "guest" older than that is not taken.
    owned: BTreeMap<DeviceId, u64>,
    said: BTreeMap<DeviceId, Said>,
    /// The mark each own device gave, and when it last did.
    marks: BTreeMap<DeviceId, (Mark, u64)>,
    /// The marks of removed keys.
    gone: BTreeMap<DeviceId, Mark>,
    /// Marks that two living devices share (a copied Windows): they replace nobody, ever.
    shared: BTreeSet<Mark>,
    /// A new device with the mark of one that is still connected: how much had come from that one when we first saw it.
    waits: HashMap<(DeviceId, DeviceId), u64>,
    /// How much had come from each device that has a mark, and when that last grew.
    alive: HashMap<DeviceId, (u64, u64)>,
    looked: Option<Instant>,
    /// What each conversation has been told.
    told: Vec<(Arc<Talk>, HashSet<(DeviceId, Word)>)>,
    taken: HashMap<DeviceId, Vec<Instant>>,
}

impl Intro {
    fn on(&self) -> bool {
        self.chosen.unwrap_or(true)
    }

    /// The owner said it is a guest, and nothing newer.
    fn guest(&self, id: &DeviceId) -> bool {
        self.said.get(id).is_some_and(|s| s.guest)
    }

    /// What was said of this key is said anew, and so is every introduction: what went with it may be brought again by
    /// another. Removals of other keys are not said twice.
    fn tell_again(&mut self, id: DeviceId) {
        for (_, words) in &mut self.told {
            words.retain(|(k, w)| *k != id && *w != Word::Here);
        }
    }

    fn words(&mut self, talk: &Arc<Talk>) -> &mut HashSet<(DeviceId, Word)> {
        let at = self.told.iter().position(|(t, _)| Arc::ptr_eq(t, talk)).unwrap_or_else(|| {
            self.told.push((talk.clone(), HashSet::new()));
            self.told.len() - 1
        });
        &mut self.told[at].1
    }

    fn say(&mut self, id: DeviceId, said: Said) {
        self.said.insert(id, said);
        self.tell_again(id);
        while self.said.len() > FORGOTTEN_MAX {
            let oldest = self.said.iter().min_by_key(|e| e.1.at).map(|e| *e.0);
            if let Some(oldest) = oldest {
                self.said.remove(&oldest);
            }
        }
    }
}

fn now_ms() -> u64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| d.as_millis() as u64)
}

/// What a person can compare by eye: made from the key, so a name cannot fake it.
pub(crate) fn mark(id: &DeviceId) -> String {
    let h = hex(&Sha256::digest(id.0)[..4]).to_uppercase();
    format!("{}-{}", &h[..4], &h[4..])
}

pub(crate) fn load(dir: &Path) -> Intro {
    let v: Value = fs::read(dir.join(FILE)).ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or_default();
    let id = |s: &str| unhex::<32>(s).map(DeviceId);
    let each = |name: &str| v[name].as_object().into_iter().flatten().filter_map(move |(k, v)| Some((id(k)?, v)));
    Intro {
        // Not `on`, which versions before 1.22 wrote as false though nobody had chosen anything.
        chosen: v["introduce"].as_bool(),
        by: each("by").filter_map(|(k, v)| Some((k, id(v.as_str()?)?))).collect(),
        forgotten: each("forgotten").map(|(k, v)| (k, (v[0].as_u64().unwrap_or(0), v[1] == true))).collect(),
        paired: each("paired").filter_map(|(k, v)| Some((k, v.as_u64()?))).collect(),
        owned: each("owned").filter_map(|(k, v)| Some((k, v.as_u64()?))).collect(),
        said: each("said")
            .filter_map(|(k, v)| {
                Some((k, Said { guest: v[0].as_bool()?, at: v[1].as_u64()?, was_own: v[2].as_bool()? }))
            })
            .collect(),
        marks: each("marks").filter_map(|(k, v)| Some((k, (unhex(v[0].as_str()?)?, v[1].as_u64()?)))).collect(),
        gone: each("gone").filter_map(|(k, v)| Some((k, unhex(v.as_str()?)?))).collect(),
        shared: v["shared"].as_array().into_iter().flatten().filter_map(|m| unhex(m.as_str()?)).collect(),
        ..Intro::default()
    }
}

fn keep(inner: &Inner, intro: &Intro) {
    fn each<T>(of: &BTreeMap<DeviceId, T>, say: impl Fn(&T) -> Value) -> Value {
        Value::Object(of.iter().map(|(k, v)| (hex(&k.0), say(v))).collect())
    }
    let mut all = json!({
        "by": each(&intro.by, |v| hex(&v.0).into()),
        "forgotten": each(&intro.forgotten, |v| json!([v.0, v.1])),
        "paired": each(&intro.paired, |v| (*v).into()),
        "owned": each(&intro.owned, |v| (*v).into()),
        "said": each(&intro.said, |s| json!([s.guest, s.at, s.was_own])),
        "marks": each(&intro.marks, |(m, at)| json!([hex(m), at])),
        "gone": each(&intro.gone, |m| hex(m).into()),
        "shared": intro.shared.iter().map(|m| hex(m)).collect::<Vec<_>>(),
    });
    if let Some(on) = intro.chosen {
        all["introduce"] = on.into();
    }
    let next = inner.data_dir.join("introduce.new");
    if fs::write(&next, all.to_string()).and_then(|()| fs::rename(&next, inner.data_dir.join(FILE))).is_err() {
        inner.error("What is known about introduced devices could not be saved.");
    }
}

/// The command `introduce {on?}`.
pub(crate) fn setting(inner: &Inner, on: Option<bool>) -> Value {
    let (now, began) = {
        let mut intro = lock(&inner.intro);
        let began = on == Some(true) && !intro.on();
        if on.is_some() {
            intro.chosen = on;
            intro.told.clear();
            keep(inner, &intro);
        }
        (intro.on(), began)
    };
    // What own devices told while it was off was dropped here: a new conversation makes them tell it again.
    if began {
        let talks = inner.state().talks.clone();
        for t in talks.iter().filter(|t| inner.peer(&t.peer()).is_some_and(|p| p.rights.is_mine())) {
            t.link().close();
        }
    }
    // Pages see by `demote` that this engine has that command; older ones answer `on` alone.
    json!({"on": now, "demote": true})
}

/// Who introduced this one, when nobody here paired it by hand.
pub(crate) fn by(inner: &Inner, id: &DeviceId) -> Option<DeviceId> {
    lock(&inner.intro).by.get(id).copied()
}

/// Paired by hand just now: what was said about it before no longer counts.
pub(crate) fn paired(inner: &Inner, id: DeviceId) {
    let mut intro = lock(&inner.intro);
    intro.by.remove(&id);
    intro.forgotten.remove(&id);
    intro.paired.insert(id, now_ms());
    intro.tell_again(id);
    // The key of an app that was removed never comes back. This one did, so it lives, and so does the other with its mark.
    if let Some(m) = intro.gone.remove(&id)
        && intro.marks.iter().any(|(k, (other, _))| *k != id && *other == m)
    {
        intro.shared.insert(m);
    }
    keep(inner, &intro);
}

/// The owner said here, by hand, whether it is his own. That wins over any older "guest", also on his other devices.
pub(crate) fn by_hand(inner: &Inner, id: DeviceId, mine: bool) {
    let mut intro = lock(&inner.intro);
    if mine {
        intro.owned.insert(id, now_ms());
        if let Some(s) = intro.said.get(&id).copied().filter(|s| s.guest) {
            intro.say(id, Said { guest: false, at: now_ms(), ..s });
        }
    } else {
        intro.owned.remove(&id);
        // A word from elsewhere must not give back what he took here.
        if let Some(s) = intro.said.get_mut(&id) {
            s.was_own = false;
        }
    }
    keep(inner, &intro);
}

/// Removed by the owner here. `everywhere`: tell the other own devices too. Gives who else went: those it brought.
pub(crate) fn removed(inner: &Inner, id: DeviceId, everywhere: bool) -> Vec<(DeviceId, String)> {
    let mut intro = lock(&inner.intro);
    forget(&mut intro, id, now_ms(), everywhere);
    // Written before the list of devices is: after a stop in between, `sweep` finishes it.
    keep(inner, &intro);
    drop_brought(inner, &intro, id)
}

/// Take `id` and all it introduced out of the door, under the lock that introductions are taken under. The `by` entries
/// stay, so that a restart can finish what was not saved.
fn drop_brought(inner: &Inner, intro: &Intro, id: DeviceId) -> Vec<(DeviceId, String)> {
    let mut door = lock(&inner.door);
    door.remove(&id);
    brought(&mut door, intro, id)
}

fn brought(door: &mut Door, intro: &Intro, id: DeviceId) -> Vec<(DeviceId, String)> {
    let (mut from, mut gone) = (vec![id], Vec::new());
    let mut seen = HashSet::from([id]);
    while let Some(adder) = from.pop() {
        for (who, _) in intro.by.iter().filter(|e| *e.1 == adder) {
            if seen.insert(*who) {
                from.push(*who);
                if let Some(peer) = door.remove_introduced(who) {
                    gone.push((*who, peer.name.as_str().to_owned()));
                }
            }
        }
    }
    gone
}

/// At the start: mark who was introduced, and finish any removal that a stop interrupted.
pub(crate) fn sweep(inner: &Inner) -> Vec<DeviceId> {
    let intro = lock(&inner.intro);
    {
        let mut door = lock(&inner.door);
        intro.by.keys().for_each(|k| door.mark_introduced(*k));
    }
    let mut gone = Vec::new();
    let removed: Vec<DeviceId> = intro.forgotten.keys().copied().collect();
    for id in removed {
        let had = lock(&inner.door).peer(&id).is_some();
        let brought = drop_brought(inner, &intro, id);
        gone.extend(had.then_some(id));
        gone.extend(brought.into_iter().map(|g| g.0));
    }
    let guests: Vec<DeviceId> = intro.said.iter().filter(|s| s.1.guest).map(|s| *s.0).collect();
    for id in guests {
        let (went, brought) = lower(inner, &intro, id);
        gone.extend(went.then_some(id));
        gone.extend(brought.into_iter().map(|g| g.0));
    }
    gone
}

/// From now on a guest: what a freshly paired device may, or gone when only an introduction stands behind it. What it
/// brought was believed because it was the owner's own, and goes. The `by` entries stay, as with a removal.
fn lower(inner: &Inner, intro: &Intro, id: DeviceId) -> (bool, Vec<(DeviceId, String)>) {
    let mut door = lock(&inner.door);
    let went = intro.by.contains_key(&id) && door.remove(&id).is_some();
    door.allow(&id, Rights::CAREFUL);
    (went, brought(&mut door, intro, id))
}

pub(crate) fn names(gone: &[(DeviceId, String)]) -> Value {
    gone.iter().map(|(id, name)| json!({"id": hex(&id.0), "name": name, "mark": mark(id)})).collect()
}

fn forget(intro: &mut Intro, id: DeviceId, at: u64, everywhere: bool) {
    intro.by.remove(&id);
    intro.paired.remove(&id);
    intro.owned.remove(&id);
    intro.said.remove(&id);
    if let Some((m, _)) = intro.marks.remove(&id) {
        intro.gone.insert(id, m);
    }
    intro.forgotten.insert(id, (at, everywhere));
    intro.tell_again(id);
    while intro.forgotten.len() > FORGOTTEN_MAX {
        let oldest = intro.forgotten.iter().min_by_key(|e| e.1.0).map(|e| *e.0);
        if let Some(oldest) = oldest {
            intro.forgotten.remove(&oldest);
            intro.gone.remove(&oldest);
        }
    }
}

/// All that decides whether another device is believed, apart from the connection itself.
#[derive(Clone, Copy)]
struct Speaker {
    /// The setting here.
    on: bool,
    /// We hold it as our own.
    ours: bool,
    /// It holds us as its own.
    theirs: bool,
    /// We know it only through an introduction.
    introduced: bool,
}

impl Speaker {
    fn believed(self) -> bool {
        self.on && self.believed_removing()
    }

    /// A removal gives nobody anything, and the owner said "everywhere" on a device of his: no setting is needed.
    fn believed_removing(self) -> bool {
        self.ours && self.theirs && !self.introduced
    }
}

fn speaker(inner: &Inner, id: DeviceId) -> Speaker {
    let ours = inner.peer(&id).is_some_and(|p| p.rights.is_mine());
    let theirs = inner.state().you_may.get(&id).is_some_and(|r| r.is_mine());
    let intro = lock(&inner.intro);
    Speaker { on: intro.on(), ours, theirs, introduced: intro.by.contains_key(&id) }
}

/// Say what each own device has not heard over its conversation: removals, who is a guest or own again, which app on
/// which machine we are, then introductions.
pub(crate) fn pass(inner: &Inner) {
    let introducing = {
        let intro = lock(&inner.intro);
        if !intro.on() && !intro.forgotten.values().any(|v| v.1) && intro.said.is_empty() && inner.machine.is_none() {
            return;
        }
        intro.on()
    };
    let talks = inner.state().talks.clone();
    let heard: Vec<(Arc<Talk>, Speaker)> = talks
        .iter()
        .filter(|t| t.is_ready())
        .map(|t| (t.clone(), speaker(inner, t.peer())))
        .collect();
    let peers: Vec<(DeviceId, Peer)> = lock(&inner.door).peers().map(|(i, p)| (*i, p.clone())).collect();
    let mut intro = lock(&inner.intro);
    intro.told.retain(|(t, _)| talks.iter().any(|x| Arc::ptr_eq(t, x)));
    for (talk, s) in &heard {
        // To tell someone, we must hold it as our own and it us; that we met it by introduction does not matter.
        if !(s.ours && s.theirs) {
            continue;
        }
        let told = intro.words(talk).clone();
        let now = now_ms();
        let removals: Vec<(DeviceId, u64)> = intro
            .forgotten
            .iter()
            .filter(|(k, v)| v.1 && **k != talk.peer() && !told.contains(&(**k, Word::Gone)))
            .map(|(k, v)| (*k, now.saturating_sub(v.0)))
            .collect();
        for (who, age_ms) in removals {
            if talk.send(&ForgetKey { who, age_ms }.into()).is_ok() {
                intro.words(talk).insert((who, Word::Gone));
            }
        }
        if talk.knows(Kind::Standing) {
            let word = |s: &Said| if s.guest { Word::Guest } else { Word::Own };
            let news: Vec<(DeviceId, Said)> = intro
                .said
                .iter()
                .filter(|(k, s)| **k != talk.peer() && !told.contains(&(**k, word(s))))
                .map(|(k, s)| (*k, *s))
                .collect();
            for (who, s) in news {
                let m = Standing { who, own: !s.guest, age_ms: now.saturating_sub(s.at) };
                if talk.send(&m.into()).is_ok() {
                    intro.words(talk).insert((who, word(&s)));
                }
            }
            if !told.contains(&(inner.me, Word::Machine))
                && let Some(mark) = inner.machine.as_ref().and_then(|m| m.mark(&talk.peer()))
                && talk.send(&MachineMark { mark }.into()).is_ok()
            {
                intro.words(talk).insert((inner.me, Word::Machine));
            }
        }
        // Only those paired by hand here, and only to one that is: a device we were told of is not passed on.
        if !introducing || intro.by.contains_key(&talk.peer()) || !talk.knows(Kind::Introduce) {
            continue;
        }
        for (other, _) in &heard {
            let who = other.peer();
            let good = heard.iter().any(|(t, s)| t.peer() == who && s.ours && s.theirs);
            if who == talk.peer() || !good || intro.by.contains_key(&who) || told.contains(&(who, Word::Here)) {
                continue;
            }
            let Some((_, peer)) = peers.iter().find(|p| p.0 == who) else {
                continue;
            };
            let there = inner.net.known(&who);
            let addrs = there.addrs.iter().map(|a| Line::tidy(&a.to_string()));
            let Ok(addrs) = List::new(addrs.take(12).collect()) else {
                continue;
            };
            let relay = Line::tidy(there.relay.as_deref().unwrap_or_default());
            let m = Introduce { who, name: peer.name.clone(), device: peer.device, relay, addrs };
            if talk.send(&m.into()).is_ok() {
                intro.words(talk).insert((who, Word::Here));
            }
        }
    }
}

/// An own device introduces another. Anything not as it should be is dropped without a word.
pub(crate) fn introduced(inner: &Inner, talk: &Arc<Talk>, m: &Introduce) {
    let from = talk.peer();
    if !speaker(inner, from).believed() || m.who == from || m.who == inner.me || inner.peer(&m.who).is_some() {
        return;
    }
    {
        let mut intro = lock(&inner.intro);
        if intro.forgotten.contains_key(&m.who) || intro.guest(&m.who) {
            return;
        }
        let taken = intro.taken.entry(from).or_default();
        taken.retain(|t| t.elapsed() < HOUR);
        if taken.len() >= PER_HOUR {
            return;
        }
        let peer = Peer { name: m.name.clone(), device: m.device, rights: Rights::MINE };
        // Whether it is still ours and `who` still unknown is decided by the door itself.
        if !lock(&inner.door).introduce(&from, m.who, peer) {
            return;
        }
        taken.push(Instant::now());
        intro.by.insert(m.who, from);
        keep(inner, &intro);
    }
    let at = Whereabouts {
        relay: Some(m.relay.as_str().to_owned()).filter(|r| !r.is_empty()),
        addrs: m.addrs.as_slice().iter().filter_map(|a| a.as_str().parse().ok()).collect(),
    };
    if inner.net.learn(&m.who, &at).is_err() {
        inner.error("Where another device is could not be saved.");
    }
    let adder = inner.peer(&from).map(|p| p.name.as_str().to_owned()).unwrap_or_default();
    inner.emit(
        "introduced",
        json!({"id": hex(&m.who.0), "name": m.name.as_str(), "mark": mark(&m.who), "by": adder}),
    );
    inner.list_changed();
}

/// What a removal told by another device took here.
pub(crate) struct Taken {
    pub who: DeviceId,
    pub name: Option<String>,
    pub also: Vec<(DeviceId, String)>,
    pub by: String,
}

/// An own device says one key was removed: remove it here, and all it brought.
pub(crate) fn forget_key(inner: &Inner, talk: &Arc<Talk>, m: &ForgetKey) -> Option<Taken> {
    let from = talk.peer();
    if !speaker(inner, from).believed_removing() || m.who == from || m.who == inner.me {
        return None;
    }
    let at = now_ms().saturating_sub(m.age_ms);
    let mut intro = lock(&inner.intro);
    // Paired by hand since then, or heard already.
    if intro.paired.get(&m.who).is_some_and(|p| *p >= at) || intro.forgotten.contains_key(&m.who) {
        return None;
    }
    forget(&mut intro, m.who, at, true);
    keep(inner, &intro);
    let name = inner.peer(&m.who).map(|p| p.name.as_str().to_owned());
    let by = inner.peer(&from).map(|p| p.name.as_str().to_owned()).unwrap_or_default();
    let also = drop_brought(inner, &intro, m.who);
    Some(Taken { who: m.who, name, also, by })
}

// ---------------------------------------------------------------- a guest from now on

/// What "guest" took here: whether the device itself is gone, and what it had brought.
pub(crate) struct Lowered {
    pub went: bool,
    pub also: Vec<(DeviceId, String)>,
}

/// The owner says here: not mine, a guest from now on. His other own devices are told.
pub(crate) fn demote(inner: &Inner, id: DeviceId) -> Lowered {
    let mut intro = lock(&inner.intro);
    let own = inner.peer(&id).is_some_and(|p| p.rights.is_mine());
    let was_own = own || intro.said.get(&id).is_some_and(|s| s.was_own);
    intro.owned.remove(&id);
    intro.say(id, Said { guest: true, at: now_ms(), was_own });
    // Written before the list of devices is: after a stop in between, `sweep` finishes it.
    keep(inner, &intro);
    let (went, also) = lower(inner, &intro, id);
    Lowered { went, also }
}

/// What a word about a key from another own device changed here.
pub(crate) enum Stood {
    Guest { name: String, by: String, lowered: Lowered },
    Own { name: String, by: String },
}

/// An own device says what the owner last said of a key. The newest word counts, whichever way it came.
pub(crate) fn standing(inner: &Inner, talk: &Arc<Talk>, m: &Standing) -> Option<Stood> {
    let from = talk.peer();
    if !speaker(inner, from).believed_removing() || m.who == from || m.who == inner.me {
        return None;
    }
    let at = now_ms().saturating_sub(m.age_ms);
    let mut intro = lock(&inner.intro);
    let before = intro.said.get(&m.who).copied();
    if intro.forgotten.contains_key(&m.who) || before.is_some_and(|s| s.guest != m.own || s.at >= at) {
        return None;
    }
    if !m.own {
        // Called his own by hand since then: that is the newer word, and now the others hear it.
        if let Some(when) = intro.owned.get(&m.who).copied().filter(|w| *w >= at) {
            intro.say(m.who, Said { guest: false, at: when, was_own: true });
            keep(inner, &intro);
            return None;
        }
        if intro.paired.get(&m.who).is_some_and(|w| *w >= at) {
            return None;
        }
    }
    let peer = inner.peer(&m.who);
    let own = peer.as_ref().is_some_and(|p| p.rights.is_mine());
    let was_own = own || before.is_some_and(|s| s.was_own);
    intro.say(m.who, Said { guest: !m.own, at, was_own });
    // Not back to the one that said it.
    let word = if m.own { Word::Own } else { Word::Guest };
    intro.words(talk).insert((m.who, word));
    keep(inner, &intro);
    let name = peer.map(|p| p.name.as_str().to_owned());
    let by = inner.peer(&from).map(|p| p.name.as_str().to_owned()).unwrap_or_default();
    if m.own {
        // Given back only what the word "guest" took here: a device that was never his own here stays what it is.
        let back = before.is_some_and(|s| s.guest && s.was_own) && !own && !intro.by.contains_key(&m.who);
        let name = name.filter(|_| back)?;
        lock(&inner.door).allow(&m.who, Rights::MINE);
        return Some(Stood::Own { name, by });
    }
    let (went, also) = lower(inner, &intro, m.who);
    let changed = own || went || !also.is_empty();
    changed.then(|| Stood::Guest { name: name.unwrap_or_default(), by, lowered: Lowered { went, also } })
}

// ---------------------------------------------------------------- installed again

/// An own device said which app on which machine it is. The door has seen that it is one.
pub(crate) fn marked(inner: &Inner, from: DeviceId, m: &MachineMark) {
    // Sixty-four times the same letter is no machine.
    if m.mark.iter().all(|b| *b == m.mark[0]) {
        return;
    }
    let mut intro = lock(&inner.intro);
    let here: HashSet<DeviceId> = lock(&inner.door).peers().map(|p| *p.0).collect();
    intro.marks.retain(|k, _| here.contains(k));
    intro.marks.insert(from, (m.mark, now_ms()));
    keep(inner, &intro);
}

/// Whether this device ever said which machine it is: then a new key of the same app is known without asking anybody.
pub(crate) fn has_mark(inner: &Inner, id: &DeviceId) -> bool {
    lock(&inner.intro).marks.contains_key(id)
}

/// A device whose place a new one took.
pub(crate) struct Replaced {
    pub old: DeviceId,
    pub new: DeviceId,
    pub name: String,
}

fn heard(talks: &[Arc<Talk>], id: &DeviceId) -> Option<u64> {
    let theirs = talks.iter().filter(|t| t.peer() == *id);
    theirs.map(|t| t.counts().iter().map(|c| c.2).sum::<u64>()).reduce(|a, b| a + b)
}

/// Note which devices still speak. After a pause of our own nobody can say when they did: counted anew.
fn note_alive(intro: &mut Intro, talks: &[Arc<Talk>]) {
    let steady = intro.looked.replace(Instant::now()).is_some_and(|t| t.elapsed() < Duration::from_secs(1));
    let now = now_ms();
    for id in intro.marks.keys() {
        let Some(count) = heard(talks, id) else { continue };
        let a = intro.alive.entry(*id).or_insert((count, 0));
        if count > a.0 && steady {
            a.1 = now;
        }
        a.0 = count;
    }
}

/// The keeper's round: an own device, paired by hand and connected, that has the mark of another own entry which was
/// there before it and has not been heard of since, is that same app, installed again.
pub(crate) fn replaced(inner: &Inner) -> Option<Replaced> {
    let twins = |intro: &Intro| -> Vec<(DeviceId, DeviceId)> {
        let all = || intro.marks.iter().filter(|(_, (m, _))| !intro.shared.contains(m));
        all().flat_map(|(new, (m, _))| {
            all().filter(move |(old, (o, _))| *old != new && o == m).map(move |(old, _)| (*new, *old))
        })
        .collect()
    };
    let talks = inner.state().talks.clone();
    {
        let mut intro = lock(&inner.intro);
        note_alive(&mut intro, &talks);
        if twins(&intro).is_empty() {
            return None;
        }
    }
    let ready: HashSet<DeviceId> = talks.iter().filter(|t| t.is_ready()).map(|t| t.peer()).collect();
    let good: HashSet<DeviceId> =
        ready.into_iter().filter(|id| speaker(inner, *id).believed_removing()).collect();
    let mut intro = lock(&inner.intro);
    for (new, old) in twins(&intro) {
        let came = intro.paired.get(&new).copied().unwrap_or(0);
        let own = inner.peer(&old).is_some_and(|p| p.rights.is_mine());
        if !own || !good.contains(&new) || intro.paired.get(&old).copied().unwrap_or(0) >= came {
            continue;
        }
        let (mark, last) = intro.marks[&old];
        // A key that is gone says nothing any more. This one spoke after the new one had been paired: both live.
        let last = last.max(intro.alive.get(&old).map_or(0, |a| a.1));
        let connected = heard(&talks, &old);
        let first = connected.map(|n| {
            *intro.waits.entry((new, old)).or_insert_with(|| {
                // Asked at once, before it can go: one that lives answers this. The token is no time of ours.
                for t in talks.iter().filter(|t| t.peer() == old) {
                    let _ = t.send(&Ping { token: u64::MAX }.into());
                }
                n
            })
        });
        if last >= came || connected > first {
            intro.shared.insert(mark);
            keep(inner, &intro);
            continue;
        }
        // Its connection may outlast it by a while: looked at again.
        if connected.is_some() {
            continue;
        }
        // What the old one had brought hangs on the new one now.
        intro.by.values_mut().filter(|b| **b == old).for_each(|b| *b = new);
        intro.waits.clear();
        forget(&mut intro, old, now_ms(), true);
        keep(inner, &intro);
        drop_brought(inner, &intro, old);
        let name = inner.peer(&new).map(|p| p.name.as_str().to_owned()).unwrap_or_default();
        return Some(Replaced { old, new, name });
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_a_device_that_is_own_both_ways_paired_by_hand_and_with_the_setting_on_is_believed() {
        let good = Speaker { on: true, ours: true, theirs: true, introduced: false };
        assert!(good.believed());
        for bad in [
            Speaker { on: false, ..good },
            // A friend's device.
            Speaker { ours: false, ..good },
            // One direction only.
            Speaker { theirs: false, ..good },
            Speaker { introduced: true, ..good },
        ] {
            assert!(!bad.believed());
            // Only the setting does not matter for a removal.
            assert_eq!(bad.believed_removing(), !bad.on);
        }
    }
}
