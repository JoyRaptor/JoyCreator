//! Own devices come to know each other (contract 1.16). Off unless `introduce` is on, on every device concerned.
//! A removal the owner asked for "everywhere" (`forget {everywhere: true}`) is told and taken without that setting.
//!
//! A device that holds two others as its own, paired by hand, and is held as own by them, tells each of the other.
//! Each statement travels only over the speaker's own authenticated connection, so nobody else can say or replay it.
//! A device known only through an introduction is never believed: it introduces nobody and removes nobody.

use std::{
    collections::{BTreeMap, HashMap, HashSet},
    fs,
    path::Path,
    sync::Arc,
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};

use joyportal_contract::{
    DeviceId, Rights,
    door::Peer,
    messages::{ForgetKey, Introduce},
    wire::{Line, List},
};
use joyportal_link::{Talk, lock};
use portal_net::Whereabouts;
use serde_json::{Value, json};
use sha2::{Digest, Sha256};

use crate::core::{Inner, hex, unhex};

const FILE: &str = "introduce.json";
/// Accepted from one device in an hour.
const PER_HOUR: usize = 5;
const HOUR: Duration = Duration::from_secs(3600);
/// Removed keys that are remembered.
const FORGOTTEN_MAX: usize = 500;

#[derive(Default)]
pub(crate) struct Intro {
    on: bool,
    /// Known only through an introduction, and whose.
    by: BTreeMap<DeviceId, DeviceId>,
    /// Removed here: when (ms since 1970), and whether the other own devices are told.
    forgotten: BTreeMap<DeviceId, (u64, bool)>,
    /// Paired by hand here, when: a removal older than that is not taken.
    paired: BTreeMap<DeviceId, u64>,
    /// What each conversation has been told: a key, and whether it was a removal.
    told: Vec<(Arc<Talk>, HashSet<(DeviceId, bool)>)>,
    taken: HashMap<DeviceId, Vec<Instant>>,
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
        on: v["on"] == true,
        by: each("by").filter_map(|(k, v)| Some((k, id(v.as_str()?)?))).collect(),
        forgotten: each("forgotten").map(|(k, v)| (k, (v[0].as_u64().unwrap_or(0), v[1] == true))).collect(),
        paired: each("paired").filter_map(|(k, v)| Some((k, v.as_u64()?))).collect(),
        ..Intro::default()
    }
}

fn keep(inner: &Inner, intro: &Intro) {
    let by: serde_json::Map<_, _> = intro.by.iter().map(|(k, v)| (hex(&k.0), hex(&v.0).into())).collect();
    let forgotten: serde_json::Map<_, _> =
        intro.forgotten.iter().map(|(k, v)| (hex(&k.0), json!([v.0, v.1]))).collect();
    let paired: serde_json::Map<_, _> = intro.paired.iter().map(|(k, v)| (hex(&k.0), (*v).into())).collect();
    let all = json!({"on": intro.on, "by": by, "forgotten": forgotten, "paired": paired});
    let next = inner.data_dir.join("introduce.new");
    if fs::write(&next, all.to_string()).and_then(|()| fs::rename(&next, inner.data_dir.join(FILE))).is_err() {
        inner.error("What is known about introduced devices could not be saved.");
    }
}

/// The command `introduce {on?}`.
pub(crate) fn setting(inner: &Inner, on: Option<bool>) -> Value {
    let (now, began) = {
        let mut intro = lock(&inner.intro);
        let began = on == Some(true) && !intro.on;
        if let Some(on) = on {
            intro.on = on;
            intro.told.clear();
            keep(inner, &intro);
        }
        (intro.on, began)
    };
    // What own devices told while it was off was dropped here: a new conversation makes them tell it again.
    if began {
        let talks = inner.state().talks.clone();
        for t in talks.iter().filter(|t| inner.peer(&t.peer()).is_some_and(|p| p.rights == Rights::MINE)) {
            t.link().close();
        }
    }
    json!({"on": now})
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
    intro.told.clear();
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
    gone
}

pub(crate) fn names(gone: &[(DeviceId, String)]) -> Value {
    gone.iter().map(|(id, name)| json!({"id": hex(&id.0), "name": name, "mark": mark(id)})).collect()
}

fn forget(intro: &mut Intro, id: DeviceId, at: u64, everywhere: bool) {
    intro.by.remove(&id);
    intro.paired.remove(&id);
    intro.forgotten.insert(id, (at, everywhere));
    intro.told.clear();
    while intro.forgotten.len() > FORGOTTEN_MAX {
        let oldest = intro.forgotten.iter().min_by_key(|e| e.1.0).map(|e| *e.0);
        if let Some(oldest) = oldest {
            intro.forgotten.remove(&oldest);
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
    let ours = inner.peer(&id).is_some_and(|p| p.rights == Rights::MINE);
    let theirs = inner.state().you_may.get(&id).is_some_and(|r| *r == Rights::MINE);
    let intro = lock(&inner.intro);
    Speaker { on: intro.on, ours, theirs, introduced: intro.by.contains_key(&id) }
}

/// Say what each own device has not heard over its conversation: removals, then introductions.
pub(crate) fn pass(inner: &Inner) {
    let introducing = {
        let intro = lock(&inner.intro);
        if !intro.on && !intro.forgotten.values().any(|v| v.1) {
            return;
        }
        intro.on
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
        let at = match intro.told.iter().position(|(t, _)| Arc::ptr_eq(t, talk)) {
            Some(i) => i,
            None => {
                intro.told.push((talk.clone(), HashSet::new()));
                intro.told.len() - 1
            }
        };
        let now = now_ms();
        let removals: Vec<(DeviceId, u64)> = intro
            .forgotten
            .iter()
            .filter(|(k, v)| v.1 && **k != talk.peer() && !intro.told[at].1.contains(&(**k, true)))
            .map(|(k, v)| (*k, now.saturating_sub(v.0)))
            .collect();
        for (who, age_ms) in removals {
            if talk.send(&ForgetKey { who, age_ms }.into()).is_ok() {
                intro.told[at].1.insert((who, true));
            }
        }
        // Only those paired by hand here, and only to one that is: a device we were told of is not passed on.
        if !introducing || intro.by.contains_key(&talk.peer()) {
            continue;
        }
        for (other, _) in &heard {
            let who = other.peer();
            let good = heard.iter().any(|(t, s)| t.peer() == who && s.ours && s.theirs);
            if who == talk.peer() || !good || intro.by.contains_key(&who) || intro.told[at].1.contains(&(who, false)) {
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
                intro.told[at].1.insert((who, false));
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
        if intro.forgotten.contains_key(&m.who) {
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
