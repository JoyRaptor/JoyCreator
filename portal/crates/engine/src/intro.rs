//! Own devices come to know each other (contract 1.16). On unless the owner switched `introduce` off, on every device
//! concerned. A removal the owner asked for "everywhere" (`forget {everywhere: true}`), "not mine, a guest from now on"
//! (`demote`), and the new key of an app that was installed again (contract 1.22) are told and taken without that setting.
//!
//! A device that holds another as its own, paired by hand, and is held as own by it, signs that (`Vouch`). These
//! statements are passed on by every own device, so it does not matter which two are paired: whoever can be reached from
//! here over them, own device by own device, is the owner's. When one on the way is removed, what hangs on it alone goes.
//! A removal beats every statement that whoever removed it knew of, and every older one; only pairing by hand again,
//! which makes a newer one, brings a key back. Asked before, the owner says who of those that hang on it stay: for them
//! whoever removes it stands itself from then on, and the removal, signed (`Parted`, contract 1.23), says so with it.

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
    messages::{self, DeviceKind, ForgetKey, Introduce, MachineMark, Parted, Ping, Standing, Stays, Vouch},
    wire::{Field, Line, List, Reader},
};
use joyportal_link::{Talk, lock};
use portal_net::Whereabouts;
use serde_json::{Value, json};
use sha2::{Digest, Sha256};

use crate::core::{Inner, hex, unhex};

const FILE: &str = "introduce.json";
/// New devices taken from one device in an hour, and on the word of one. One pairing brings all the others at once: room for a person with ten devices,
/// and for each of them installed again on the same day.
const PER_HOUR: usize = 20;
const HOUR: Duration = Duration::from_secs(3600);
/// A statement from further in the future than this is not taken: clocks are wrong, but not by that much.
const DAY_MS: u64 = 24 * 3600 * 1000;
/// How long a device that knows the mark of an old key waits to see the new one with it, before it lets the old one go.
const SEE_IT: Duration = Duration::from_secs(60);
/// Whom to believe about a device that has just connected is told after its mark, or after this.
const MARK_FIRST: Duration = Duration::from_secs(1);
/// Removed keys that are remembered, and as many whose standing was said.
const FORGOTTEN_MAX: usize = 500;
/// As many as `Parted` can name.
const STAY_MAX: usize = 32;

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
    /// `Introduce`, for a version before 1.22.
    Here,
    /// `Vouch`: by whom, and when.
    Vouch(DeviceId, u64),
    /// The latest statement known at its removal, and whether its app was installed again.
    Gone(u64, bool),
    Guest,
    Own,
    Machine,
    /// `Parted`: by whom, its time, and the latest statement known.
    Parted(DeviceId, u64, u64),
}

/// Who said that a key is gone, or a guest, and how it came here. None is kept of what was said here without more.
#[derive(Clone)]
struct Parting {
    by: DeviceId,
    /// On the clock of `by`, as signed.
    at: u64,
    guest: bool,
    stays: Vec<Stays>,
    signature: Option<[u8; 64]>,
    /// When it was first heard from `by` itself, by our clock.
    heard: u64,
    /// Who told us, and when.
    from: DeviceId,
    came: u64,
}

impl Parting {
    /// Told by a version before 1.23.
    fn plain(from: DeviceId, at: u64, guest: bool) -> Parting {
        let now = now_ms();
        Parting { by: from, at, guest, stays: Vec::new(), signature: None, heard: now, from, came: now }
    }

    /// It rests on the word of `who`, given at `at` or later.
    fn rests_on(&self, who: &DeviceId, at: u64) -> bool {
        self.by == *who && self.heard >= at || self.signature.is_none() && self.from == *who && self.came >= at
    }
}

/// One device's word that another is the owner's; see `Vouch`.
#[derive(Clone)]
struct Edge {
    at: u64,
    name: Line<64>,
    device: DeviceKind,
    /// It counts only while all of these are his own too.
    through: Vec<DeviceId>,
    /// None: told by itself, by a version before 1.22. Good here, but it cannot be passed on.
    signature: Option<[u8; 64]>,
}

/// A key that was removed.
#[derive(Clone, Copy)]
struct Gone {
    /// When, ms since 1970 by our clock.
    at: u64,
    /// Whether the other own devices are told, and a newer statement may bring it back.
    everywhere: bool,
    /// The latest statement about it that was known then.
    seen: u64,
    /// Its app was installed again: what it brought stays.
    again: bool,
}

/// Another device says that the app of this key was installed again.
struct Pending {
    at: u64,
    seen: u64,
    since: Instant,
    by: String,
    parting: Parting,
}

#[derive(Default)]
pub(crate) struct Intro {
    /// What the owner chose; nothing chosen means on.
    chosen: Option<bool>,
    /// Known only through an introduction, and whose. One that was removed may stay here until the next start.
    by: BTreeMap<DeviceId, DeviceId>,
    /// Who says of whom that it is the owner's.
    edges: BTreeMap<(DeviceId, DeviceId), Edge>,
    /// Paired by hand again: our next word about it must be later than this.
    floors: HashMap<DeviceId, u64>,
    /// When each device came here, by hand or not. Of two with one mark the later is the new one.
    met: BTreeMap<DeviceId, u64>,
    pending: HashMap<DeviceId, Pending>,
    /// Removed here.
    forgotten: BTreeMap<DeviceId, Gone>,
    /// Who said it of those that are gone or guests.
    partings: BTreeMap<DeviceId, Parting>,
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
    told: Vec<(Arc<Talk>, Instant, HashSet<(DeviceId, Word)>)>,
    /// New devices that came from a device, and those that came on its word.
    taken: [HashMap<DeviceId, Vec<Instant>>; 2],
}

impl Intro {
    fn on(&self) -> bool {
        self.chosen.unwrap_or(true)
    }

    /// The owner said it is a guest, and nothing newer.
    fn guest(&self, id: &DeviceId) -> bool {
        self.said.get(id).is_some_and(|s| s.guest)
    }

    /// What was said of this key is said anew. Of other keys nothing is said twice.
    fn tell_again(&mut self, id: DeviceId) {
        for (_, _, words) in &mut self.told {
            words.retain(|(k, w)| *k != id && *w != Word::Here);
        }
    }

    /// What this conversation has been told, and since when it stands.
    fn told(&mut self, talk: &Arc<Talk>) -> (Instant, &mut HashSet<(DeviceId, Word)>) {
        let at = self.told.iter().position(|(t, ..)| Arc::ptr_eq(t, talk)).unwrap_or_else(|| {
            self.told.push((talk.clone(), Instant::now(), HashSet::new()));
            self.told.len() - 1
        });
        let (_, since, words) = &mut self.told[at];
        (*since, words)
    }

    fn words(&mut self, talk: &Arc<Talk>) -> &mut HashSet<(DeviceId, Word)> {
        self.told(talk).1
    }

    /// Who can be reached from `me` and `roots`, nearest first, and on whose word. `held` says who may be on the way.
    fn reach(
        &self,
        me: DeviceId,
        roots: impl IntoIterator<Item = DeviceId>,
        held: impl Fn(&DeviceId) -> bool,
        signed: bool,
    ) -> Vec<(DeviceId, DeviceId)> {
        let mut seen: HashSet<DeviceId> = roots.into_iter().collect();
        seen.insert(me);
        let mut out = Vec::new();
        loop {
            let mut next = BTreeMap::new();
            for ((by, who), e) in &self.edges {
                let good = seen.contains(by) && e.through.iter().all(|t| seen.contains(t));
                if good && !seen.contains(who) && held(who) && (e.signature.is_some() || !signed) {
                    next.entry(*who).or_insert(*by);
                }
            }
            if next.is_empty() {
                return out;
            }
            seen.extend(next.keys().copied());
            out.extend(next);
        }
    }

    /// The latest that was said of this key.
    fn latest(&self, id: &DeviceId) -> u64 {
        self.edges.iter().filter(|e| e.0.1 == *id).map(|e| e.1.at).max().unwrap_or(0)
    }

    /// A removed key is here again. The key of an app that was removed never comes back; this one did, so it lives, and
    /// so does the other with its mark.
    fn back(&mut self, id: &DeviceId) -> Option<Gone> {
        if let Some(m) = self.gone.remove(id)
            && self.marks.iter().any(|(k, (other, _))| k != id && *other == m)
        {
            self.shared.insert(m);
        }
        self.pending.remove(id);
        self.partings.remove(id);
        self.forgotten.remove(id)
    }

    /// `who` was removed, or made a guest, at `at`: what it said since then of others does not count, whoever passed it
    /// on. Gives those that are his own again here.
    fn unsay(&mut self, who: &DeviceId, at: u64) -> Vec<DeviceId> {
        self.pending.retain(|_, p| !p.parting.rests_on(who, at));
        let void: Vec<DeviceId> =
            self.partings.iter().filter(|(k, p)| *k != who && p.rests_on(who, at)).map(|p| *p.0).collect();
        let mut raised = Vec::new();
        for id in void {
            self.back(&id);
            if self.guest(&id) {
                raised.extend(self.said.remove(&id).filter(|s| s.was_own).map(|_| id));
            }
            self.tell_again(id);
        }
        raised
    }

    fn say(&mut self, id: DeviceId, said: Said) {
        self.said.insert(id, said);
        self.partings.remove(&id);
        self.tell_again(id);
        // The others dropped what was said by it and of it.
        if !said.guest {
            for (_, _, words) in &mut self.told {
                words.retain(|(_, w)| !matches!(w, Word::Vouch(..)));
            }
        } else {
            self.edges.retain(|(by, who), e| *by != id && *who != id && !e.through.contains(&id));
        }
        while self.said.len() > FORGOTTEN_MAX {
            let oldest = self.said.iter().min_by_key(|e| e.1.at).map(|e| *e.0);
            if let Some(oldest) = oldest {
                self.said.remove(&oldest);
                self.partings.remove(&oldest);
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
    let by: BTreeMap<DeviceId, DeviceId> = each("by").filter_map(|(k, v)| Some((k, id(v.as_str()?)?))).collect();
    let edge = |e: &Value| -> Option<((DeviceId, DeviceId), Edge)> {
        let device: Vec<u8> = unhex::<1>(e[4].as_str()?)?.to_vec();
        Some((
            (id(e[0].as_str()?)?, id(e[1].as_str()?)?),
            Edge {
                at: e[2].as_u64()?,
                name: Line::tidy(e[3].as_str()?),
                device: DeviceKind::take(&mut Reader::new(&device)).ok()?,
                through: e[5].as_array()?.iter().map(|t| id(t.as_str()?)).collect::<Option<_>>()?,
                signature: e[6].as_str().and_then(unhex),
            },
        ))
    };
    let mut edges: BTreeMap<_, _> = v["edges"].as_array().into_iter().flatten().filter_map(edge).collect();
    // Written before 1.22.
    for (who, by) in by.iter().filter(|_| v["edges"].is_null()) {
        let e = Edge { at: 0, name: Line::tidy(""), device: DeviceKind::Other, through: Vec::new(), signature: None };
        edges.insert((*by, *who), e);
    }
    let gone = |v: &Value| Gone {
        at: v[0].as_u64().unwrap_or(0),
        everywhere: v[1] == true,
        seen: v[2].as_u64().unwrap_or(0),
        again: v[3] == true,
    };
    let parting = |v: &Value| -> Option<Parting> {
        let stays = v[7].as_array()?.iter().map(|s| {
            let through = s[1].as_array()?.iter().map(|t| id(t.as_str()?)).collect::<Option<_>>()?;
            Some(Stays { who: id(s[0].as_str()?)?, through: List::new(through).ok()? })
        });
        Some(Parting {
            by: id(v[0].as_str()?)?,
            at: v[1].as_u64()?,
            guest: v[2].as_bool()?,
            heard: v[3].as_u64()?,
            from: id(v[4].as_str()?)?,
            came: v[5].as_u64()?,
            signature: v[6].as_str().and_then(unhex),
            stays: stays.collect::<Option<_>>()?,
        })
    };
    Intro {
        // Not `on`, which versions before 1.22 wrote as false though nobody had chosen anything.
        chosen: v["introduce"].as_bool(),
        by,
        edges,
        met: each("met").filter_map(|(k, v)| Some((k, v.as_u64()?))).collect(),
        forgotten: each("forgotten").map(|(k, v)| (k, gone(v))).collect(),
        partings: each("partings").filter_map(|(k, v)| Some((k, parting(v)?))).collect(),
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

fn bytes(of: &impl Field) -> Vec<u8> {
    let mut out = Vec::new();
    of.put(&mut out);
    out
}

/// What is signed: everything but what kind of device it is and where it was last seen, which are only hints.
fn words_of(by: &DeviceId, who: &DeviceId, at: u64, name: &Line<64>, through: &[DeviceId]) -> Vec<u8> {
    let mut out = b"introduction 1 ".to_vec();
    out.extend([by.0, who.0].concat());
    out.extend(at.to_le_bytes());
    out.extend((name.as_str().len() as u64).to_le_bytes());
    out.extend(name.as_str().as_bytes());
    through.iter().for_each(|t| out.extend(t.0));
    out
}

/// What is signed when one goes. Not how long ago it was, and what else each can only say for itself.
fn parting_words(by: &DeviceId, who: &DeviceId, at: u64, guest: bool, stays: &[Stays]) -> Vec<u8> {
    let mut out = b"parting 1 ".to_vec();
    out.extend([by.0, who.0].concat());
    out.extend(at.to_le_bytes());
    out.push(guest.into());
    for s in stays {
        out.extend(s.who.0);
        out.push(s.through.as_slice().len() as u8);
        s.through.as_slice().iter().for_each(|t| out.extend(t.0));
    }
    out
}

/// For tests only: a statement as this device would sign it, whatever it says.
pub(crate) fn as_is(inner: &Inner, who: DeviceId, name: &str, at_ms: u64, through: &[DeviceId]) -> Option<Vouch> {
    let (name, device) = (Line::tidy(name), DeviceKind::Windows);
    let signature = Box::new(inner.signer.sign(&words_of(&inner.me, &who, at_ms, &name, through)));
    let (through, addrs) = (List::new(through.to_vec()).ok()?, List::new(Vec::new()).ok()?);
    Some(Vouch { by: inner.me, who, at_ms, name, device, through, signature, relay: Line::tidy(""), addrs })
}

/// Say it ourselves: this one is the owner's.
fn vouch(inner: &Inner, intro: &mut Intro, who: DeviceId, peer: &Peer, through: Vec<DeviceId>) {
    let before = intro.edges.get(&(inner.me, who)).map_or(0, |e| e.at);
    let at = now_ms().max(before + 1).max(intro.floors.remove(&who).unwrap_or(0) + 1);
    let signature = inner.signer.sign(&words_of(&inner.me, &who, at, &peer.name, &through));
    let e = Edge { at, name: peer.name.clone(), device: peer.device, through, signature: Some(signature) };
    intro.edges.insert((inner.me, who), e);
}

fn keep(inner: &Inner, intro: &Intro) {
    fn each<T>(of: &BTreeMap<DeviceId, T>, say: impl Fn(&T) -> Value) -> Value {
        Value::Object(of.iter().map(|(k, v)| (hex(&k.0), say(v))).collect())
    }
    let mut all = json!({
        "by": each(&intro.by, |v| hex(&v.0).into()),
        "edges": intro.edges.iter().map(|((by, who), e)| {
            let through: Vec<String> = e.through.iter().map(|t| hex(&t.0)).collect();
            json!([hex(&by.0), hex(&who.0), e.at, e.name.as_str(), hex(&bytes(&e.device)), through,
                   e.signature.map(|s| hex(&s))])
        }).collect::<Vec<_>>(),
        "met": each(&intro.met, |v| (*v).into()),
        "forgotten": each(&intro.forgotten, |g| json!([g.at, g.everywhere, g.seen, g.again])),
        "partings": each(&intro.partings, |p| {
            let stays: Vec<Value> = p.stays.iter().map(|s| {
                json!([hex(&s.who.0), s.through.as_slice().iter().map(|t| hex(&t.0)).collect::<Vec<_>>()])
            }).collect();
            json!([hex(&p.by.0), p.at, p.guest, p.heard, hex(&p.from.0), p.came, p.signature.map(|s| hex(&s)), stays])
        }),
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

/// Since when this one is removed, or a guest: what it chose after that is not his. Nothing for the old key of an app
/// that was installed again.
pub(crate) fn out_since(inner: &Inner, id: &DeviceId) -> Option<u64> {
    let intro = lock(&inner.intro);
    let gone = intro.forgotten.get(id).filter(|g| !g.again).map(|g| g.at);
    gone.or_else(|| intro.said.get(id).filter(|s| s.guest).map(|s| s.at))
}

/// Paired by hand just now: what was said about it before no longer counts, and what we say of it now is newer.
pub(crate) fn paired(inner: &Inner, id: DeviceId) {
    let mut intro = lock(&inner.intro);
    intro.by.remove(&id);
    let gone = intro.back(&id).map_or(0, |g| g.at.max(g.seen));
    let latest = intro.latest(&id);
    intro.floors.insert(id, gone.max(latest));
    intro.edges.remove(&(inner.me, id));
    intro.paired.insert(id, now_ms());
    intro.met.insert(id, now_ms());
    intro.tell_again(id);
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
        intro.edges.remove(&(inner.me, id));
        // A word from elsewhere must not give back what he took here.
        if let Some(s) = intro.said.get_mut(&id) {
            s.was_own = false;
        }
    }
    keep(inner, &intro);
}

/// Removed by the owner here. `everywhere`: tell the other own devices too. `kept`: who of those it brought stay, when he
/// was asked. Gives who else went: those it brought.
pub(crate) fn removed(
    inner: &Inner,
    id: DeviceId,
    everywhere: bool,
    kept: Option<&[DeviceId]>,
) -> Result<Vec<(DeviceId, String)>, String> {
    let mut intro = lock(&inner.intro);
    let at = now_ms();
    let split = kept.map(|k| Split::of(inner, &intro, id, k)).transpose()?;
    forget(&mut intro, id, Gone { at, everywhere, seen: 0, again: false });
    let mut also = Vec::new();
    if let Some(s) = split {
        if everywhere {
            intro.partings.insert(id, s.say(inner, id, at, false));
        }
        also = s.apply(inner, &mut intro, at, everywhere);
    }
    // Written before the list of devices is: after a stop in between, `sweep` finishes it.
    keep(inner, &intro);
    {
        let mut door = lock(&inner.door);
        door.remove(&id);
        for (k, _) in &also {
            door.remove(k);
        }
    }
    also.extend(prune(inner, &mut intro));
    Ok(also)
}

/// Who would go with this one, and, of those that would not, the way to each.
fn hanging(inner: &Inner, intro: &Intro, id: DeviceId) -> (Vec<DeviceId>, Vec<Stays>) {
    let door = lock(&inner.door);
    let own = |k: &DeviceId| door.peer(k).is_some_and(|p| p.rights.is_mine());
    let base: Vec<DeviceId> = roots(intro, &door).into_iter().filter(|k| *k != id).collect();
    let held = |k: &DeviceId| *k != id && door.peer(k).is_some() && !intro.guest(k);
    let reached = intro.reach(inner.me, base.iter().copied(), held, false);
    let mut ways: BTreeMap<DeviceId, Vec<DeviceId>> = base.into_iter().map(|k| (k, Vec::new())).collect();
    for (who, by) in reached {
        let more = intro.edges.get(&(by, who)).map(|e| e.through.clone()).unwrap_or_default();
        let mut way: Vec<DeviceId> = ways.get(&by).into_iter().flatten().copied().chain(more).collect();
        way.retain(|k| *k != inner.me && *k != by);
        way.extend((by != inner.me).then_some(by));
        let mut seen = HashSet::new();
        way.retain(|k| seen.insert(*k));
        ways.insert(who, way);
    }
    let lost = intro.by.keys().filter(|k| **k != id && !ways.contains_key(k) && own(k)).copied().collect();
    // One further away than eight hangs on the word that it always hung on.
    let stay = ways.into_iter().filter(|(k, _)| own(k));
    (lost, stay.filter_map(|(who, way)| Some(Stays { who, through: List::new(way).ok()? })).collect())
}

/// The command `brought`: his own that would go with this one.
pub(crate) fn hanging_on(inner: &Inner, id: DeviceId) -> Vec<DeviceId> {
    hanging(inner, &lock(&inner.intro), id).0
}

/// Those that hang on one that goes, as he divided them.
struct Split {
    kept: Vec<DeviceId>,
    go: Vec<DeviceId>,
    /// All that stay with us, the kept ones too.
    stays: Vec<Stays>,
}

impl Split {
    fn of(inner: &Inner, intro: &Intro, id: DeviceId, keep: &[DeviceId]) -> Result<Split, String> {
        let (lost, mut stays) = hanging(inner, intro, id);
        let (kept, go): (Vec<_>, Vec<_>) = lost.into_iter().partition(|k| keep.contains(k));
        for who in &kept {
            stays.push(Stays { who: *who, through: List::new(Vec::new()).map_err(|_| "This did not work.")? });
        }
        if stays.len() > STAY_MAX {
            return Err("These are too many devices to keep at once.".into());
        }
        Ok(Split { kept, go, stays })
    }

    /// The word for the others, in our name.
    fn say(&self, inner: &Inner, who: DeviceId, at: u64, guest: bool) -> Parting {
        let (by, stays) = (inner.me, self.stays.clone());
        let signature = Some(inner.signer.sign(&parting_words(&by, &who, at, guest, &stays)));
        Parting { by, at, guest, stays, signature, heard: at, from: by, came: at }
    }

    /// The kept ones stand here from now on as if paired by hand, and we say so. The others go by name: what a kept one
    /// says of them does not hold them. Gives these; they are still to be taken off the door.
    fn apply(&self, inner: &Inner, intro: &mut Intro, at: u64, everywhere: bool) -> Vec<(DeviceId, String)> {
        for id in &self.kept {
            let Some(p) = inner.peer(id) else { continue };
            intro.by.remove(id);
            intro.paired.insert(*id, at);
            lock(&inner.door).stands(id);
            vouch(inner, intro, *id, &p, Vec::new());
        }
        let held: HashSet<DeviceId> = {
            let door = lock(&inner.door);
            let reached = intro.reach(inner.me, roots(intro, &door), |k| door.peer(k).is_some(), false);
            reached.into_iter().map(|r| r.0).collect()
        };
        let mut went = Vec::new();
        // Only here, whatever nothing holds any more goes as ever, and may come again with the one that brought it.
        for id in self.go.iter().filter(|k| everywhere || held.contains(k)) {
            went.extend(inner.peer(id).map(|p| (*id, p.name.as_str().to_owned())));
            forget(intro, *id, Gone { at, everywhere, seen: 0, again: false });
            if everywhere {
                intro.partings.insert(*id, self.say(inner, *id, at, false));
            }
        }
        went
    }
}

/// One that is gone, or a guest, was parted from us by one of his own that says who stays with it. We do too, if it says
/// so: then we stand for it ourselves, where only the one that goes did.
fn join(inner: &Inner, intro: &mut Intro, p: &Parting) {
    let Some(us) = p.stays.iter().find(|s| s.who == inner.me) else { return };
    let own = |k: &DeviceId| inner.peer(k).filter(|q| q.rights.is_mine());
    let Some(them) = own(&p.by).filter(|_| p.by != inner.me && !intro.guest(&p.by)) else { return };
    let mut edge = |by: DeviceId, who: DeviceId, q: &Peer, through: Vec<DeviceId>| {
        // Until the signed word comes.
        let e = Edge { at: 0, name: q.name.clone(), device: q.device, through, signature: None };
        intro.edges.entry((by, who)).or_insert(e);
    };
    for s in p.stays.iter().filter(|s| s.who != inner.me) {
        if let Some(q) = own(&s.who) {
            edge(p.by, s.who, &q, s.through.as_slice().to_vec());
        }
    }
    if let Some(last) = us.through.as_slice().last().filter(|l| **l != p.by) {
        edge(*last, p.by, &them, Vec::new());
        return;
    }
    let hangs = {
        let door = lock(&inner.door);
        let held = |k: &DeviceId| door.peer(k).is_some() && !intro.guest(k);
        intro.by.contains_key(&p.by)
            && !intro.reach(inner.me, roots(intro, &door), held, false).iter().any(|r| r.0 == p.by)
    };
    if hangs {
        intro.by.remove(&p.by);
        lock(&inner.door).stands(&p.by);
        vouch(inner, intro, p.by, &them, Vec::new());
    }
}

/// Those paired by hand that nobody called a guest: from them everything is reached.
fn roots(intro: &Intro, door: &Door) -> Vec<DeviceId> {
    door.peers().map(|p| *p.0).filter(|k| !intro.by.contains_key(k) && !intro.guest(k)).collect()
}

/// Remove every introduced device that nobody of his own stands for any more, under the lock that introductions are taken
/// under. The `by` entries stay, so that a restart can finish what was not saved.
fn prune(inner: &Inner, intro: &mut Intro) -> Vec<(DeviceId, String)> {
    let mut door = lock(&inner.door);
    let reached = intro.reach(inner.me, roots(intro, &door), |k| door.peer(k).is_some() && !intro.guest(k), false);
    let mut good: HashSet<DeviceId> = roots(intro, &door).into_iter().chain([inner.me]).collect();
    for (who, by) in reached {
        good.insert(who);
        intro.by.entry(who).and_modify(|b| *b = by);
    }
    let lost: Vec<DeviceId> = intro.by.keys().filter(|k| !good.contains(k)).copied().collect();
    let gone = lost.into_iter().filter_map(|k| Some((k, door.remove_introduced(&k)?.name.as_str().to_owned()))).collect();
    intro.edges.retain(|(by, who), e| good.contains(by) && good.contains(who) && e.through.iter().all(|t| good.contains(t)));
    keep(inner, intro);
    gone
}

/// At the start: mark who was introduced, and finish any removal that a stop interrupted.
pub(crate) fn sweep(inner: &Inner) -> Vec<DeviceId> {
    let mut intro = lock(&inner.intro);
    let mut gone = Vec::new();
    {
        let mut door = lock(&inner.door);
        intro.by.retain(|k, _| door.peer(k).is_some());
        intro.by.keys().for_each(|k| door.mark_introduced(*k));
        gone.extend(intro.forgotten.keys().filter(|k| door.remove(k).is_some()));
    }
    let guests: Vec<DeviceId> = intro.said.iter().filter(|s| s.1.guest).map(|s| *s.0).collect();
    for id in guests {
        let (went, brought) = lower(inner, &mut intro, id);
        gone.extend(went.then_some(id));
        gone.extend(brought.into_iter().map(|g| g.0));
    }
    gone.extend(prune(inner, &mut intro).into_iter().map(|g| g.0));
    gone
}

/// From now on a guest: what a freshly paired device may, or gone when only an introduction stands behind it. What it
/// brought was believed because it was the owner's own, and goes.
fn lower(inner: &Inner, intro: &mut Intro, id: DeviceId) -> (bool, Vec<(DeviceId, String)>) {
    let went = {
        let mut door = lock(&inner.door);
        let went = intro.by.contains_key(&id) && door.remove(&id).is_some();
        door.allow(&id, Rights::CAREFUL);
        went
    };
    (went, prune(inner, intro))
}

pub(crate) fn names(gone: &[(DeviceId, String)]) -> Value {
    gone.iter().map(|(id, name)| json!({"id": hex(&id.0), "name": name, "mark": mark(id)})).collect()
}

fn forget(intro: &mut Intro, id: DeviceId, gone: Gone) {
    let seen = gone.seen.max(intro.latest(&id));
    intro.by.remove(&id);
    intro.paired.remove(&id);
    intro.met.remove(&id);
    intro.owned.remove(&id);
    intro.said.remove(&id);
    intro.pending.remove(&id);
    intro.partings.remove(&id);
    if let Some((m, _)) = intro.marks.remove(&id) {
        intro.gone.insert(id, m);
    }
    intro.edges.retain(|(by, who), e| *by != id && *who != id && !e.through.contains(&id));
    intro.forgotten.insert(id, Gone { seen, ..gone });
    intro.tell_again(id);
    while intro.forgotten.len() > FORGOTTEN_MAX {
        let oldest = intro.forgotten.iter().min_by_key(|e| e.1.at).map(|e| *e.0);
        if let Some(oldest) = oldest {
            intro.forgotten.remove(&oldest);
            intro.gone.remove(&oldest);
            intro.partings.remove(&oldest);
        }
    }
}

/// All that decides whether another device is believed, apart from the connection itself. How we came to know it does not
/// matter: his own is his own.
#[derive(Clone, Copy)]
struct Speaker {
    /// The setting here.
    on: bool,
    /// We hold it as our own.
    ours: bool,
    /// It holds us as its own.
    theirs: bool,
}

impl Speaker {
    fn believed(self) -> bool {
        self.on && self.believed_removing()
    }

    /// A removal gives nobody anything, and the owner said "everywhere" on a device of his: no setting is needed.
    fn believed_removing(self) -> bool {
        self.ours && self.theirs
    }
}

fn speaker(inner: &Inner, id: DeviceId) -> Speaker {
    let ours = inner.peer(&id).is_some_and(|p| p.rights.is_mine());
    let theirs = inner.state().you_may.get(&id).is_some_and(|r| r.is_mine());
    Speaker { on: lock(&inner.intro).on(), ours, theirs }
}

/// Say what each own device has not heard over its conversation: removals, who is a guest or own again, which app on
/// which machine we are, then introductions.
pub(crate) fn pass(inner: &Inner) {
    let introducing = {
        let intro = lock(&inner.intro);
        if !intro.on() && !intro.forgotten.values().any(|g| g.everywhere) && intro.said.is_empty() && inner.machine.is_none() {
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
    intro.told.retain(|(t, ..)| talks.iter().any(|x| Arc::ptr_eq(t, x)));
    if introducing {
        for (talk, s) in heard.iter().filter(|(_, s)| s.believed()) {
            let who = talk.peer();
            let said = intro.edges.get(&(inner.me, who)).is_some_and(|e| e.through.is_empty());
            if let Some((_, peer)) = peers.iter().find(|p| p.0 == who && !said && !intro.by.contains_key(&who) && s.ours) {
                vouch(inner, &mut intro, who, peer, Vec::new());
                keep(inner, &intro);
            }
        }
    }
    // One word for each device, the nearest: as many as there are devices, however they were paired.
    let own = |k: &DeviceId| peers.iter().any(|p| p.0 == *k && p.1.rights.is_mine());
    let tree = if introducing { intro.reach(inner.me, [], own, true) } else { Vec::new() };
    for (talk, s) in &heard {
        // To tell someone, we must hold it as our own and it us; that we met it by introduction does not matter.
        if !(s.ours && s.theirs) {
            continue;
        }
        let (since, told) = intro.told(talk);
        let told = told.clone();
        let now = now_ms();
        let new = talk.knows(Kind::Gone);
        let newest = talk.knows(Kind::Parted);
        let removals: Vec<(DeviceId, Gone)> = intro
            .forgotten
            .iter()
            // An older version would take away what it brought too.
            .filter(|(k, g)| !newest && g.everywhere && **k != talk.peer() && (new || !g.again))
            .filter(|(k, g)| !told.contains(&(**k, Word::Gone(g.seen, g.again))))
            .map(|(k, g)| (*k, *g))
            .collect();
        for (who, g) in removals {
            let age_ms = now.saturating_sub(g.at);
            let m = if new {
                messages::Gone { who, age_ms, seen_ms: g.seen, again: g.again }.into()
            } else {
                ForgetKey { who, age_ms }.into()
            };
            if talk.send(&m).is_ok() {
                intro.words(talk).insert((who, Word::Gone(g.seen, g.again)));
            }
        }
        if talk.knows(Kind::Standing) {
            let word = |s: &Said| if s.guest { Word::Guest } else { Word::Own };
            let news: Vec<(DeviceId, Said)> = intro
                .said
                .iter()
                .filter(|(k, s)| **k != talk.peer() && !(newest && s.guest) && !told.contains(&(**k, word(s))))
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
        // Its mark first: it may be one of those below, installed again.
        if talk.knows(Kind::Vouch) && since.elapsed() < MARK_FIRST && !intro.marks.contains_key(&talk.peer()) {
            continue;
        }
        if talk.knows(Kind::Vouch) && introducing {
            for (who, by) in tree.iter().filter(|(who, by)| *who != talk.peer() && *by != talk.peer()) {
                let Some(e) = intro.edges.get(&(*by, *who)).cloned() else { continue };
                let word = (*who, Word::Vouch(*by, e.at));
                let (Some(signature), Ok(through)) = (e.signature.map(Box::new), List::new(e.through)) else { continue };
                let Some((relay, addrs)) = (!told.contains(&word)).then(|| place(inner, who)).flatten() else { continue };
                let (by, who, name, device) = (*by, *who, e.name, e.device);
                let m = Vouch { by, who, at_ms: e.at, name, device, through, signature, relay, addrs };
                if talk.send(&m.into()).is_ok() {
                    intro.words(talk).insert(word);
                }
            }
        }
        // Who goes comes last: the words above may be what holds the one that said it, and those that stay with it.
        if newest {
            part(inner, &mut intro, talk);
        }
        if !introducing || talk.knows(Kind::Vouch) {
            continue;
        }
        // An older version: only those paired by hand here, and only to one that is. It cannot tell whose word it was.
        if intro.by.contains_key(&talk.peer()) || !talk.knows(Kind::Introduce) {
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
            let Some((relay, addrs)) = place(inner, &who) else { continue };
            let m = Introduce { who, name: peer.name.clone(), device: peer.device, relay, addrs };
            if talk.send(&m.into()).is_ok() {
                intro.words(talk).insert((who, Word::Here));
            }
        }
    }
}

/// Tell one conversation who is gone or a guest, and who said so.
fn part(inner: &Inner, intro: &mut Intro, talk: &Arc<Talk>) {
    let told = intro.words(talk).clone();
    let now = now_ms();
    let gone = intro.forgotten.iter().filter(|g| g.1.everywhere).map(|(k, g)| (*k, g.at, g.seen, false, g.again));
    let guests = intro.said.iter().filter(|s| s.1.guest).map(|(k, s)| (*k, s.at, 0, true, false));
    let mut all = Vec::new();
    for (who, at, seen_ms, guest, again) in gone.chain(guests).filter(|g| g.0 != talk.peer()) {
        let ours = Parting { heard: at, ..Parting::plain(inner.me, at, guest) };
        let p = intro.partings.get(&who).unwrap_or(&ours);
        let word = Word::Parted(p.by, p.at, seen_ms);
        if p.by == who || p.by == talk.peer() || told.contains(&(who, word)) {
            continue;
        }
        let Ok(stays) = List::new(p.stays.clone()) else { continue };
        let signature = Box::new(p.signature.unwrap_or([0; 64]));
        let (age_ms, told_ms) = (now.saturating_sub(at), now.saturating_sub(p.heard));
        all.push((word, Parted { by: p.by, who, at_ms: p.at, guest, again, stays, signature, seen_ms, age_ms, told_ms }));
    }
    for (word, m) in all {
        let who = m.who;
        if talk.send(&m.into()).is_ok() {
            let words = intro.words(talk);
            words.insert((who, word));
            // What it refused until now, on the word of the one that goes, is said once more.
            words.retain(|(_, w)| !matches!(w, Word::Vouch(..)));
        }
    }
}

/// Where a device was last seen here, for another to try.
fn place(inner: &Inner, who: &DeviceId) -> Option<(Line<256>, List<Line<64>, 12>)> {
    let there = inner.net.known(who);
    let addrs = there.addrs.iter().map(|a| Line::tidy(&a.to_string()));
    Some((Line::tidy(there.relay.as_deref().unwrap_or_default()), List::new(addrs.take(12).collect()).ok()?))
}

/// A version before 1.22 introduces another device. Anything not as it should be is dropped without a word. Gives
/// whether it is new here.
pub(crate) fn introduced(inner: &Inner, talk: &Arc<Talk>, m: &Introduce) -> bool {
    let e = Edge { at: 0, name: m.name.clone(), device: m.device, through: Vec::new(), signature: None };
    take(inner, talk, talk.peer(), m.who, e, &m.relay, &m.addrs)
}

/// An own device passes on what it, or another own device, says of a third.
pub(crate) fn vouched(inner: &Inner, talk: &Arc<Talk>, m: &Vouch) -> bool {
    let through = m.through.as_slice();
    if !speaker(inner, talk.peer()).believed()
        || m.at_ms > now_ms() + DAY_MS
        || !joyportal_trust::signed(&m.by, &words_of(&m.by, &m.who, m.at_ms, &m.name, through), &m.signature)
    {
        return false;
    }
    // Whatever becomes of it, they need not hear it from us.
    lock(&inner.intro).words(talk).insert((m.who, Word::Vouch(m.by, m.at_ms)));
    let (name, device, signature) = (m.name.clone(), m.device, Some(*m.signature));
    let e = Edge { at: m.at_ms, name, device, through: through.to_vec(), signature };
    take(inner, talk, m.by, m.who, e, &m.relay, &m.addrs)
}

fn take(
    inner: &Inner,
    talk: &Arc<Talk>,
    by: DeviceId,
    who: DeviceId,
    e: Edge,
    relay: &Line<256>,
    addrs: &List<Line<64>, 12>,
) -> bool {
    let from = talk.peer();
    let own = |k: &DeviceId| *k == inner.me || inner.peer(k).is_some_and(|p| p.rights.is_mine());
    // What we say ourselves nobody tells us. Who says it must be his own, and all it hangs on.
    if !speaker(inner, from).believed() || by == who || who == inner.me || by == inner.me {
        return false;
    }
    if !own(&by) || !e.through.iter().all(own) {
        return false;
    }
    let name = e.name.clone();
    {
        let mut intro = lock(&inner.intro);
        // Removed: only a later word than any known then brings it back, and never one that he removed only here.
        let back = |g: &Gone| g.everywhere && e.signature.is_some() && e.at > g.at.max(g.seen);
        if intro.forgotten.get(&who).is_some_and(|g| !back(g)) || intro.guest(&who) {
            return false;
        }
        if intro.edges.get(&(by, who)).is_some_and(|old| old.at >= e.at && old.signature.is_some()) {
            return false;
        }
        if let Some(there) = inner.peer(&who) {
            // One that is a guest here is not raised.
            if there.rights.is_mine() {
                intro.edges.insert((by, who), e);
                keep(inner, &intro);
            }
            return false;
        }
        for (i, k) in [from, by].into_iter().enumerate() {
            let taken = intro.taken[i].entry(k).or_default();
            taken.retain(|t| t.elapsed() < HOUR);
            if taken.len() >= PER_HOUR {
                return false;
            }
        }
        let peer = Peer { name: e.name.clone(), device: e.device, rights: Rights::MINE };
        // Whether that one is still ours and `who` still unknown is decided by the door itself.
        if !lock(&inner.door).introduce(&by, who, peer) {
            return false;
        }
        for (i, k) in [from, by].into_iter().enumerate() {
            intro.taken[i].entry(k).or_default().push(Instant::now());
        }
        intro.back(&who);
        intro.by.insert(who, by);
        intro.met.insert(who, now_ms());
        intro.edges.insert((by, who), e);
        keep(inner, &intro);
    }
    let at = Whereabouts {
        relay: Some(relay.as_str().to_owned()).filter(|r| !r.is_empty()),
        addrs: addrs.as_slice().iter().filter_map(|a| a.as_str().parse().ok()).collect(),
    };
    if inner.net.learn(&who, &at).is_err() {
        inner.error("Where another device is could not be saved.");
    }
    let adder = inner.peer(&by).map(|p| p.name.as_str().to_owned()).unwrap_or_default();
    inner.emit(
        "introduced",
        json!({"id": hex(&who.0), "name": name.as_str(), "mark": mark(&who), "by": adder}),
    );
    inner.list_changed();
    true
}

/// What a removal told by another device took here.
pub(crate) struct Taken {
    pub who: DeviceId,
    pub name: Option<String>,
    pub also: Vec<(DeviceId, String)>,
    pub by: String,
}

/// What a `Parted` did here.
#[derive(Default)]
pub(crate) struct Done {
    pub taken: Option<Taken>,
    pub stood: Option<Stood>,
    /// Guests only on the word of the one that goes: his own again.
    pub raised: Vec<DeviceId>,
}

/// An own device passes on that a key is gone or a guest, and who said so first.
pub(crate) fn parted(inner: &Inner, talk: &Arc<Talk>, m: &Parted) -> Done {
    let from = talk.peer();
    let stays = m.stays.as_slice().to_vec();
    let signature = Some(*m.signature).filter(|s| *s != [0; 64]);
    let good = |s: &[u8; 64]| {
        joyportal_trust::signed(&m.by, &parting_words(&m.by, &m.who, m.at_ms, m.guest, &stays), s)
    };
    let mut done = Done::default();
    if !speaker(inner, from).believed_removing()
        || [from, inner.me].contains(&m.who)
        || m.by == inner.me
        || !signature.as_ref().is_none_or(good)
    {
        return done;
    }
    let now = now_ms();
    let heard = if m.by == from { now } else { now.saturating_sub(m.told_ms) };
    {
        let mut intro = lock(&inner.intro);
        intro.words(talk).insert((m.who, Word::Parted(m.by, m.at_ms, m.seen_ms)));
        // Said by one that was itself gone, or a guest, by then.
        let late = intro.forgotten.get(&m.by).is_some_and(|g| heard >= g.at)
            || intro.said.get(&m.by).is_some_and(|s| s.guest && heard >= s.at);
        if late {
            return done;
        }
    }
    let p = Parting { by: m.by, at: m.at_ms, guest: m.guest, stays, signature, heard, from, came: now };
    if m.guest {
        let m = Standing { who: m.who, own: false, age_ms: m.age_ms };
        done.stood = stand(inner, talk, &m, p, &mut done.raised);
    } else {
        let m = messages::Gone { who: m.who, age_ms: m.age_ms, seen_ms: m.seen_ms, again: m.again };
        done.taken = go(inner, talk, &m, p, &mut done.raised);
    }
    done
}

/// It is known here that this key is gone, or a guest: but not yet who stays.
fn known(inner: &Inner, intro: &mut Intro, who: DeviceId, p: Parting) {
    let better = !p.stays.is_empty() && intro.partings.get(&who).is_none_or(|q| q.stays.is_empty() || q.at < p.at);
    if better {
        join(inner, intro, &p);
        intro.partings.insert(who, p);
        keep(inner, intro);
    }
}

/// An own device says one key is gone: remove it here, and all it brought.
pub(crate) fn gone(inner: &Inner, talk: &Arc<Talk>, m: &messages::Gone) -> Option<Taken> {
    let from = talk.peer();
    if !speaker(inner, from).believed_removing() || m.who == from || m.who == inner.me {
        return None;
    }
    lock(&inner.intro).words(talk).insert((m.who, Word::Gone(m.seen_ms, m.again)));
    let p = Parting::plain(from, now_ms().saturating_sub(m.age_ms), false);
    go(inner, talk, m, p, &mut Vec::new())
}

fn go(
    inner: &Inner,
    talk: &Arc<Talk>,
    m: &messages::Gone,
    parting: Parting,
    raised: &mut Vec<DeviceId>,
) -> Option<Taken> {
    let who = m.who;
    let now = now_ms();
    let (at, seen) = (now.saturating_sub(m.age_ms), m.seen_ms.min(now + DAY_MS));
    let by = inner.peer(&talk.peer()).map(|p| p.name.as_str().to_owned()).unwrap_or_default();
    let mut intro = lock(&inner.intro);
    // Paired by hand since then, here or, by a word that does not hang on this key itself, elsewhere.
    let newer = {
        let door = lock(&inner.door);
        let others = roots(&intro, &door).into_iter().filter(|k| *k != who);
        let held = |k: &DeviceId| *k != who && door.peer(k).is_some_and(|p| p.rights.is_mine());
        let good: HashSet<DeviceId> = intro.reach(inner.me, others, held, false).into_iter().map(|r| r.0).collect();
        let good = |k: &DeviceId| {
            good.contains(k) || (*k != who && !intro.by.contains_key(k) && door.peer(k).is_some_and(|p| p.rights.is_mine()))
        };
        intro.edges.iter().any(|((by, of), e)| {
            *of == who && e.at > at.max(seen) && good(by) && e.through.iter().all(|t| *t == inner.me || good(t))
        })
    };
    if newer || intro.paired.get(&who).is_some_and(|p| *p >= at) {
        return None;
    }
    if let Some(g) = intro.forgotten.get_mut(&who) {
        // Known. What they knew of it more than we goes on to the others.
        if g.everywhere && (seen > g.seen || g.again && !m.again) {
            *g = Gone { at: g.at.max(at), seen: seen.max(g.seen), again: g.again && m.again, everywhere: true };
            keep(inner, &intro);
        }
        if intro.forgotten[&who].everywhere {
            known(inner, &mut intro, who, parting);
        }
        return None;
    }
    let name = inner.peer(&who).map(|p| p.name.as_str().to_owned());
    if m.again && name.is_some() {
        intro.pending.entry(who).or_insert(Pending { at, seen, since: Instant::now(), by, parting });
        return None;
    }
    forget(&mut intro, who, Gone { at, everywhere: true, seen, again: m.again });
    *raised = again_own(inner, &mut intro, &who, at);
    join(inner, &mut intro, &parting);
    intro.partings.insert(who, parting);
    keep(inner, &intro);
    lock(&inner.door).remove(&who);
    let also = prune(inner, &mut intro);
    Some(Taken { who, name, also, by })
}

/// `who` goes: guests on its late word alone are his own again.
fn again_own(inner: &Inner, intro: &mut Intro, who: &DeviceId, at: u64) -> Vec<DeviceId> {
    let mut raised = intro.unsay(who, at);
    let mut door = lock(&inner.door);
    raised.retain(|k| door.allow(k, Rights::MINE).is_some());
    raised
}

/// The keeper's round: a key whose app was installed again goes here too, once nothing hangs on it. A device that knows
/// its mark sees the new one for itself first, and carries over what belongs to it.
pub(crate) fn let_go(inner: &Inner) -> Option<Taken> {
    if lock(&inner.intro).pending.is_empty() {
        return None;
    }
    let talks = inner.state().talks.clone();
    let mut intro = lock(&inner.intro);
    let intro = &mut *intro;
    // It speaks: it lives.
    let alive = &intro.alive;
    intro.pending.retain(|k, p| {
        !talks.iter().any(|t| t.peer() == *k && t.is_ready()) && alive.get(k).is_none_or(|a| a.1 <= p.at)
    });
    let ready = |k: &DeviceId, p: &Pending| {
        if intro.marks.contains_key(k) && p.since.elapsed() < SEE_IT {
            return false;
        }
        let door = lock(&inner.door);
        let others = roots(intro, &door).into_iter().filter(|r| r != k);
        let still = intro.reach(inner.me, others, |w| w != k && door.peer(w).is_some(), false);
        intro.by.keys().all(|w| w == k || door.peer(w).is_none() || still.iter().any(|s| s.0 == *w))
    };
    let who = *intro.pending.iter().find(|(k, p)| ready(k, p))?.0;
    let p = intro.pending.remove(&who)?;
    let name = inner.peer(&who).map(|p| p.name.as_str().to_owned());
    forget(intro, who, Gone { at: p.at, everywhere: true, seen: p.seen, again: true });
    intro.partings.insert(who, p.parting);
    keep(inner, intro);
    lock(&inner.door).remove(&who);
    let also = prune(inner, intro);
    Some(Taken { who, name, also, by: p.by })
}

// ---------------------------------------------------------------- a guest from now on

/// What "guest" took here: whether the device itself is gone, and what it had brought.
pub(crate) struct Lowered {
    pub went: bool,
    pub also: Vec<(DeviceId, String)>,
}

/// The owner says here: not mine, a guest from now on. His other own devices are told. `kept`: as in `removed`.
pub(crate) fn demote(inner: &Inner, id: DeviceId, kept: Option<&[DeviceId]>) -> Result<Lowered, String> {
    let mut intro = lock(&inner.intro);
    let own = inner.peer(&id).is_some_and(|p| p.rights.is_mine());
    let was_own = own || intro.said.get(&id).is_some_and(|s| s.was_own);
    let at = now_ms();
    let split = kept.map(|k| Split::of(inner, &intro, id, k)).transpose()?;
    intro.owned.remove(&id);
    intro.say(id, Said { guest: true, at, was_own });
    let mut also = Vec::new();
    if let Some(s) = split {
        intro.partings.insert(id, s.say(inner, id, at, true));
        also = s.apply(inner, &mut intro, at, true);
    }
    // Written before the list of devices is: after a stop in between, `sweep` finishes it.
    keep(inner, &intro);
    for (k, _) in &also {
        lock(&inner.door).remove(k);
    }
    let (went, more) = lower(inner, &mut intro, id);
    also.extend(more);
    Ok(Lowered { went, also })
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
    stand(inner, talk, m, Parting::plain(from, now_ms().saturating_sub(m.age_ms), true), &mut Vec::new())
}

fn stand(
    inner: &Inner,
    talk: &Arc<Talk>,
    m: &Standing,
    parting: Parting,
    raised: &mut Vec<DeviceId>,
) -> Option<Stood> {
    let at = now_ms().saturating_sub(m.age_ms);
    let mut intro = lock(&inner.intro);
    let before = intro.said.get(&m.who).copied();
    if !m.own && before.is_some_and(|s| s.guest) {
        known(inner, &mut intro, m.who, parting);
        return None;
    }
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
    if !m.own {
        intro.words(talk).insert((m.who, Word::Parted(parting.by, parting.at, 0)));
        *raised = again_own(inner, &mut intro, &m.who, at);
        join(inner, &mut intro, &parting);
        intro.partings.insert(m.who, parting);
    }
    keep(inner, &intro);
    let name = peer.map(|p| p.name.as_str().to_owned());
    let by = inner.peer(&talk.peer()).map(|p| p.name.as_str().to_owned()).unwrap_or_default();
    if m.own {
        // Given back only what the word "guest" took here: a device that was never his own here stays what it is.
        let back = before.is_some_and(|s| s.guest && s.was_own) && !own && !intro.by.contains_key(&m.who);
        let name = name.filter(|_| back)?;
        lock(&inner.door).allow(&m.who, Rights::MINE);
        return Some(Stood::Own { name, by });
    }
    let (went, also) = lower(inner, &mut intro, m.who);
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
    /// Those that nobody stands for any more. None, as far as we know.
    pub also: Vec<(DeviceId, String)>,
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

/// The keeper's round: a connected own device that has the mark of another own entry, which was there before it and has
/// not been heard of since, is that same app, installed again. How it came here does not matter: the mark was made for
/// this device alone, so nobody can say it who only heard of it.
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
        let came = intro.met.get(&new).copied().unwrap_or(0);
        let own = inner.peer(&old).is_some_and(|p| p.rights.is_mine());
        if !own || !good.contains(&new) || intro.met.get(&old).copied().unwrap_or(0) >= came {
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
        intro.waits.clear();
        let also = take_over(inner, &mut intro, old, new);
        let name = inner.peer(&new).map(|p| p.name.as_str().to_owned()).unwrap_or_default();
        return Some(Replaced { old, new, name, also });
    }
    None
}

/// `new` stands where `old` stood: on whatever `old` hung, and what hung on `old` hangs on it. Said in our own name, but
/// only `through` those, so that it all goes with them.
fn take_over(inner: &Inner, intro: &mut Intro, old: DeviceId, new: DeviceId) -> Vec<(DeviceId, String)> {
    let by_hand = !intro.by.contains_key(&old);
    let before: Vec<((DeviceId, DeviceId), Edge)> = intro.edges.iter().map(|(k, e)| (*k, e.clone())).collect();
    forget(intro, old, Gone { at: now_ms(), everywhere: true, seen: 0, again: true });
    if by_hand {
        intro.by.remove(&new);
    }
    {
        let mut door = lock(&inner.door);
        door.remove(&old);
        if by_hand {
            door.stands(&new);
        }
    }
    // Each round reaches at least one more.
    for _ in 0..before.len() {
        let next = {
            let door = lock(&inner.door);
            let base = roots(intro, &door);
            let still = intro.reach(inner.me, base.iter().copied(), |k| door.peer(k).is_some() && !intro.guest(k), false);
            let good: HashSet<DeviceId> = still.into_iter().map(|r| r.0).chain(base).chain([inner.me]).collect();
            before.iter().find_map(|((by, who), e)| {
                if !(*by == old || *who == old || e.through.contains(&old)) {
                    return None;
                }
                let swap = |k: DeviceId| if k == old { new } else { k };
                let who = swap(*who);
                let mut through: Vec<DeviceId> = e.through.iter().copied().chain([*by]).map(swap).collect();
                through.retain(|t| *t != inner.me);
                through.sort();
                through.dedup();
                let fits = through.len() <= 8 && !through.contains(&who) && through.iter().all(|t| good.contains(t));
                let peer = door.peer(&who).filter(|_| who != inner.me && !good.contains(&who) && fits)?;
                Some((who, peer.clone(), through))
            })
        };
        let Some((who, peer, through)) = next else { break };
        vouch(inner, intro, who, &peer, through);
    }
    keep(inner, intro);
    prune(inner, intro)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn all_that_is_said_of_who_stays_is_signed() {
        let [by, who, a, b] = [1, 2, 3, 4].map(|n| DeviceId([n; 32]));
        let stays = |who, through: &[DeviceId]| Stays { who, through: List::new(through.to_vec()).unwrap() };
        let all = [
            parting_words(&by, &who, 7, false, &[]),
            parting_words(&by, &who, 8, false, &[]),
            parting_words(&by, &who, 7, true, &[]),
            parting_words(&who, &by, 7, false, &[]),
            parting_words(&by, &who, 7, false, &[stays(a, &[])]),
            parting_words(&by, &who, 7, false, &[stays(a, &[b])]),
            parting_words(&by, &who, 7, false, &[stays(b, &[a])]),
            parting_words(&by, &who, 7, false, &[stays(a, &[]), stays(b, &[])]),
        ];
        assert_eq!(all.iter().collect::<HashSet<_>>().len(), all.len());
    }

    #[test]
    fn only_a_device_that_is_own_both_ways_and_with_the_setting_on_is_believed() {
        let good = Speaker { on: true, ours: true, theirs: true };
        assert!(good.believed());
        for bad in [
            Speaker { on: false, ..good },
            // A friend's device.
            Speaker { ours: false, ..good },
            // One direction only.
            Speaker { theirs: false, ..good },
        ] {
            assert!(!bad.believed());
            // Only the setting does not matter for a removal.
            assert_eq!(bad.believed_removing(), !bad.on);
        }
    }
}
