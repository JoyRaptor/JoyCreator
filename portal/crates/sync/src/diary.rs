//! What happened in a folder: which files were made, changed, renamed and deleted, on which device and when. Every device keeps a list of
//! its own, from what comes and goes in its folder. So the deciding part knows nothing of it, and nothing depends on it: if it is lost,
//! only the list is.
use crate::core::{Core, Dot, Entry, Hash, Id, Skip, key};
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, BTreeSet};

/// A file as it lay there.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Side {
    /// Where.
    pub path: String,
    /// Which contents.
    pub hash: Hash,
    /// Length of it.
    pub size: u64,
    /// Its time.
    pub mtime: i64,
}
impl Side {
    fn of(e: &Entry) -> Side { Side { path: e.path.clone(), hash: e.hash, size: e.size, mtime: e.mtime } }
    /// The same but for its time.
    pub fn is(&self, o: &Side) -> bool { self.path == o.path && self.hash == o.hash }
}
/// One thing that happened to one file.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Step {
    /// Whose file.
    pub id: Id,
    /// The run of a device that did it; see `new_life` in the hub. 0 if nobody did: the file only made room for another one.
    pub life: u64,
    /// The number of the device that wrote these contents, and 0 if this is not about contents. Somebody else may have said them once
    /// more since, so the run would name the wrong one.
    pub by: u64,
    /// How it lay there before; nothing if it is new.
    pub was: Option<Side>,
    /// How it lies there now; nothing if it was deleted.
    pub now: Option<Side>,
    /// It was one of several versions of this file, and another one stayed.
    pub left: bool,
    /// It undoes something: the number of that entry. 0 if not.
    pub undoes: u64,
}
/// What a step is, for a person.
#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord)]
pub enum What {
    /// New.
    Made,
    /// Other contents, perhaps under another name too.
    Changed,
    /// Only another name or place.
    Renamed,
    /// Deleted.
    Deleted,
}
fn same(a: &Option<Side>, b: &Option<Side>) -> bool { match (a, b) { (Some(a), Some(b)) => a.is(b), (None, None) => true, _ => false } }
impl Step {
    /// What it is.
    pub fn what(&self) -> What {
        match (&self.was, &self.now) { (None, _) => What::Made, (_, None) => What::Deleted, (Some(a), Some(b)) if a.hash != b.hash => What::Changed, _ => What::Renamed }
    }
}

/// A file that this program itself took away or renamed on this device's disk. What a person or another program did here is none.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct Trace {
    /// Where it lay.
    pub path: String,
    /// Where it lies since; nothing if it was taken away.
    pub to: Option<String>,
    /// Its length.
    pub size: u64,
    /// The time it had on this disk.
    pub mtime: i64,
}

/// What is not in its place at the moment, but not deleted either.
/// With each, which naming of the file that was.
pub type Away = BTreeMap<Id, Vec<(Side, Vec<Dot>)>>;
/// Something that is being put back, and what it is to become.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct Back {
    /// The entry that this undoes.
    pub n: u64,
    /// How the file lies there when it is done; nothing if it goes.
    pub was: Option<Side>,
    /// How it lay there until then.
    pub now: Option<Side>,
}
impl Back {
    /// Whether this step belongs to it, and whether it is done with that.
    fn does(&self, s: &Step) -> Option<bool> {
        match (&self.was, &s.now) {
            (None, None) => Some(true),
            (Some(w), Some(n)) => {
                let contents = n.hash == w.hash && s.was.as_ref().is_none_or(|o| o.hash != w.hash);
                let name = n.path == w.path && s.was.as_ref().is_some_and(|o| o.path != w.path);
                (contents || name).then_some(n.hash == w.hash && n.path == w.path)
            }
            _ => None,
        }
    }
}
/// What is written down besides the steps: only what has changed since the last time.
#[derive(Clone, Default, Debug, PartialEq, Serialize, Deserialize)]
pub struct Notes {
    /// See [`Watcher::settled`].
    pub known: Option<BTreeMap<u64, u64>>,
    /// What of these files is away now; nothing if they are all there.
    pub away: Vec<(Id, Vec<(Side, Vec<Dot>)>)>,
    /// These are being put back, or not any more.
    pub back: Vec<(Id, Option<Back>)>,
}
impl Notes {
    /// Whether there is nothing to write down.
    pub fn is_empty(&self) -> bool { self.known.is_none() && self.away.is_empty() && self.back.is_empty() }
}
/// All of these together.
#[derive(Clone, Default, Debug, PartialEq)]
pub struct Noted {
    /// See [`Watcher::settled`].
    pub known: Option<BTreeMap<u64, u64>>,
    /// What is away.
    pub away: Away,
    /// What is being put back.
    pub back: BTreeMap<Id, Back>,
}
impl Noted {
    /// Takes in newer ones.
    pub fn take(&mut self, n: Notes) {
        if n.known.is_some() { self.known = n.known; }
        for (i, v) in n.away { if v.is_empty() { self.away.remove(&i); } else { self.away.insert(i, v); } }
        for (i, b) in n.back { match b { Some(b) => { self.back.insert(i, b); } None => { self.back.remove(&i); } } }
    }
    /// All of it, to be written down at once.
    pub fn all(self) -> Notes { Notes { known: self.known, away: self.away.into_iter().collect(), back: self.back.into_iter().map(|(i, b)| (i, Some(b))).collect() } }
}
/// Compares what lies here with what lay here before.
#[derive(Clone, Default)]
pub struct Watcher {
    /// What lay here, and what a person is still asked about: that is not deleted yet. With it, which naming of the file that was.
    /// Of one file two versions can have the same name: one that lies here, and one that is asked about.
    lay: BTreeMap<(String, Id, Hash), (Side, Vec<Dot>)>,
    asked: BTreeSet<(String, Id)>,
    /// These are not here at the moment, but not deleted either: fetched anew because they were damaged, changed elsewhere while a person
    /// was asked about them, or left out here.
    away: Away,
    /// Of these something else is away than was written down.
    new_away: BTreeSet<Id>,
    /// Of each run the last change that was known when this device came to know the folder. That is no news.
    known: BTreeMap<u64, u64>,
    skip: Skip,
    /// This device only just gets to know the folder: nothing in it is news.
    pub quiet: bool,
    /// These are being put back. Their old contents may still have to come from another device.
    back: BTreeMap<Id, Back>,
    new_back: BTreeSet<Id>,
    /// These were away when the program was cut off, and are here again under another name.
    found: Vec<Trace>,
}
fn gone_in(core: &Core, id: &Id, h: &Hash) -> u64 {
    if core.dropped.contains(&(*id, *h)) { return core.life; }
    core.recs.get(id).map_or(0, |r| r.gone_in(h))
}
impl Watcher {
    /// `known`: what [`settled`](Self::settled) gave when this device got to know the folder. Nothing if that is not so yet.
    pub fn new(core: &Core, n: Noted) -> Watcher {
        let mut w = Watcher { quiet: n.known.is_none() || core.joining, known: n.known.unwrap_or_default(), skip: core.skip.clone(), ..Watcher::default() };
        for (k, e) in &core.index { w.lay.insert((k.clone(), e.id, e.hash), (Side::of(e), e.place.clone())); }
        for (k, e) in &core.asked.files { w.lay.insert((k.0.clone(), k.1, e.hash), (Side::of(e), e.place.clone())); w.asked.insert(k.clone()); }
        (w.away, w.back) = (n.away, n.back);
        // an old notebook may know them as lying there
        let here: BTreeMap<(Id, Hash), &Side> = w.lay.iter().map(|k| ((k.0.1, k.0.2), &k.1.0)).collect();
        for (id, v) in &mut w.away {
            let n = v.len();
            v.retain(|(o, _)| {
                let Some(now) = here.get(&(*id, o.hash)) else { return true };
                if now.path != o.path && !core.flaw.is(109) { w.found.push(Trace { path: o.path.clone(), to: Some(now.path.clone()), size: o.size, mtime: o.mtime }); }
                false
            });
            if v.len() < n { w.new_away.insert(*id); }
        }
        w.away.retain(|_, v| !v.is_empty());
        w
    }
    /// The whole folder has been looked at. If that was the first time, what is known by now is returned, to be written down.
    pub fn settled(&mut self, core: &Core) -> Option<BTreeMap<u64, u64>> {
        if core.joining { self.quiet = true; }
        if core.joining || !self.quiet { return None; }
        self.quiet = false;
        self.known = core.known();
        Some(self.known.clone())
    }
    /// What has changed since the last time, besides the steps.
    pub fn notes(&mut self) -> Notes {
        let away = std::mem::take(&mut self.new_away).into_iter().map(|i| (i, self.away.get(&i).cloned().unwrap_or_default())).collect();
        let back = std::mem::take(&mut self.new_back).into_iter().map(|i| (i, self.back.get(&i).cloned())).collect();
        Notes { known: None, away, back }
    }
    /// From now on this step is being undone. What is seen of that is said to undo the entry `n`.
    pub fn put_back(&mut self, s: &Step, n: u64) { self.back.insert(s.id, Back { n, was: s.was.clone(), now: s.now.clone() }); self.new_back.insert(s.id); }
    /// What of this file is not here at the moment, but still to come.
    pub fn away(&self, id: &Id) -> Vec<Side> { self.away.get(id).into_iter().flatten().map(|o| o.0.clone()).collect() }
    /// Whether the old contents of this file are still to come.
    pub fn is_put_back(&self, id: &Id) -> bool { self.back.contains_key(id) }
    /// Its old contents will never come.
    pub fn in_vain(&mut self, id: &Id) { if self.back.remove(id).is_some() { self.new_back.insert(*id); } }
    /// Whether something was found at the start that is not written down yet.
    pub fn has_found(&self) -> bool { !self.found.is_empty() }
    /// What is not here at the moment and comes back to this very place.
    pub fn coming(&self) -> impl Iterator<Item = &str> { self.away.values().flatten().map(|o| o.0.path.as_str()).filter(|p| !self.skip.has(&key(p))) }
    /// What happened since the last time, and what of it this program did itself. Call it before the core forgets what has changed.
    pub fn news(&mut self, core: &Core) -> (Vec<Step>, Vec<Trace>) {
        if core.joining { self.quiet = true; }
        if core.skip != self.skip {
            // what was left out and is not any more comes now, but it is no news
            for i in core.view().0.into_values() {
                let k = key(&i.path);
                if self.skip.has(&k) && !core.index.contains_key(&k) { self.new_away.insert(i.id); self.away.entry(i.id).or_default().push((Side { path: i.path, hash: i.hash, size: i.size, mtime: i.mtime }, i.place)); }
            }
            self.skip = core.skip.clone();
        }
        let mut names: BTreeSet<&str> = core.new_index.iter().map(|k| k.as_str()).collect();
        let was_asked = std::mem::take(&mut self.asked);
        self.asked = if core.new_asked { core.asked.files.keys().cloned().collect() } else { was_asked.clone() };
        names.extend(was_asked.symmetric_difference(&self.asked).map(|k| k.0.as_str()));
        type Lies = Vec<(Id, Side, Vec<Dot>)>;
        let (mut before, mut after): (Lies, Lies) = (vec![], vec![]);
        for k in names {
            let all = (k.to_string(), [0; 16])..=(k.to_string(), [255; 16]);
            for o in self.lay.range((k.to_string(), [0; 16], [0; 32])..=(k.to_string(), [255; 16], [255; 32])).map(|x| x.0.clone()).collect::<Vec<_>>() { if let Some(s) = self.lay.remove(&o) { before.push((o.1, s.0, s.1)); } }
            for e in core.index.get(k).into_iter().chain(core.asked.files.range(all).map(|x| x.1)) { self.lay.insert((k.to_string(), e.id, e.hash), (Side::of(e), e.place.clone())); after.push((e.id, Side::of(e), e.place.clone())); }
        }
        // what lies there as before is no news
        after.retain(|n| match before.iter().position(|o| o.0 == n.0 && o.1.is(&n.1)) { Some(i) => { before.swap_remove(i); false } None => true });
        // with each step, whether the file had been away until then
        let (mut out, mut away) = (vec![], vec![]);
        // `who`: the run, and the device if it is about contents
        let mut say = |id: Id, was: Option<Side>, now: Option<Side>, (life, by): (u64, u64), left: bool, back: bool| { out.push(Step { id, life, by, was, now, left, undoes: 0 }); away.push(back); };
        // the same contents under another name first, then other contents under the same name, then the same contents as another file (one
        // of two versions got a name of its own, or a safe copy keeps something of its own out of the way), then what is left of the file
        let mut came = BTreeSet::new();
        for turn in 0..4 {
            let equal = turn == 0;
            // what was away and lies here again, perhaps under another name
            if turn == 1 && !core.flaw.is(87) {
                after.retain(|(id, n, place)| {
                    let Some((o, named)) = self.away.get_mut(id).and_then(|v| Some(v.swap_remove(v.iter().position(|o| o.0.hash == n.hash)?))) else { return true };
                    if self.away.get(id).is_some_and(|v| v.is_empty()) { self.away.remove(id); } else { came.insert(*id); }
                    self.new_away.insert(*id);
                    let aside = named == *place && (o.path.contains(" (") || n.path.contains(" ("));
                    if !o.is(n) { say(*id, Some(o), Some(n.clone()), (core.recs.get(id).filter(|_| !aside).map_or(0, |r| r.named_in(&n.path)), 0), false, true); }
                    false
                });
            }
            after.retain(|(id, n, place)| {
                if turn == 2 {
                    let Some(i) = before.iter().position(|o| o.1.hash == n.hash) else { return true };
                    let o = before.swap_remove(i).1;
                    if !o.is(n) { say(*id, Some(o), Some(n.clone()), (core.recs.get(id).filter(|_| !core.keep).map_or(0, |r| r.named_in(&n.path)), 0), false, false); }
                    return false;
                }
                let Some(i) = before.iter().position(|o| o.0 == *id && match turn { 0 => o.1.hash == n.hash, 1 => key(&o.1.path) == key(&n.path), _ => true }) else { return true };
                let (_, o, named) = before.swap_remove(i);
                // nobody gave it another name since: it only made room, or got its own name back
                let aside = !core.flaw.is(71) && equal && (named == *place && (o.path.contains(" (") || n.path.contains(" (")) || core.aside.get(id).is_some_and(|p| key(p) == key(&n.path)));
                let who = core.recs.get(id).filter(|_| !aside).map_or((0, 0), |r| match r.named_in(&n.path) {
                    _ if !equal => (r.written_in(&n.hash).0, if core.flaw.is(79) { 0 } else { r.written_by(&n.hash) }),
                    // somebody gave it another name, and under that name it has to make room at once
                    0 if named != *place && !core.flaw.is(64) => (r.path().filter(|p| key(p) != key(&o.path)).map_or(0, |p| r.named_in(p)), 0),
                    l => (l, 0),
                });
                say(*id, Some(o), Some(n.clone()), who, false, false);
                false
            });
        }
        for (id, n, place) in after {
            let r = core.recs.get(&id);
            let (life, seq) = r.map_or((0, 0), |r| r.written_in(&n.hash));
            let by = r.filter(|_| !core.flaw.is(79)).map_or(0, |r| r.written_by(&n.hash));
            if let Some(v) = self.away.get_mut(&id) {
                let (o, named) = v.swap_remove(v.iter().position(|o| o.0.hash == n.hash).unwrap_or(0));
                if v.is_empty() { self.away.remove(&id); } else { came.insert(id); }
                self.new_away.insert(id);
                let aside = named == place && (o.path.contains(" (") || n.path.contains(" ("));
                if !o.is(&n) { let who = if o.hash != n.hash { (life, by) } else if aside { (0, 0) } else { (r.map_or(0, |r| r.named_in(&n.path)), 0) }; say(id, Some(o), Some(n), who, false, true); }
                continue;
            }
            if self.known.get(&life).is_some_and(|k| *k >= seq) { continue; }
            say(id, None, Some(n), (life, by), false, false);
        }
        // of a file with two versions only one was to come back, and it has come: the other one is deleted
        for id in came {
            let lie: BTreeSet<Hash> = self.lay.iter().filter(|x| x.0.1 == id).map(|x| x.1.0.hash).collect();
            if core.recs.get(&id).is_some_and(|r| r.body.live.iter().any(|b| r.wants(&b.1.hash) && !lie.contains(&b.1.hash))) { continue; }
            self.new_away.insert(id);
            for (o, _) in self.away.remove(&id).into_iter().flatten() { let l = gone_in(core, &id, &o.hash); say(id, Some(o), None, (l, 0), true, true); }
        }
        let mut here: Option<BTreeSet<Id>> = None;
        for (id, o, named) in before {
            let r = core.recs.get(&id);
            // it goes on, as it was or with other contents, and is only not here at the moment
            // unless it was this version that was deleted here
            let goes_on = r.is_some_and(|r| r.wants(&o.hash) || core.is_somewhere(r) && !core.dropped.contains(&(id, o.hash)) && !here.get_or_insert_with(|| self.lay.keys().map(|k| k.1).collect()).contains(&id));
            if goes_on { self.new_away.insert(id); self.away.entry(id).or_default().push((o, named)); } else { let l = gone_in(core, &id, &o.hash); say(id, Some(o), None, (l, 0), r.is_some_and(|r| core.is_somewhere(r)) && !core.flaw.is(80), false); }
        }
        // and then somebody deleted it after all, before it came
        for id in &core.new_recs {
            if !self.away.contains_key(id) || core.recs.get(id).is_none_or(|r| core.is_somewhere(r)) { continue; }
            self.new_away.insert(*id);
            for o in self.away.remove(id).into_iter().flatten().map(|o| o.0).filter(|o| !self.skip.has(&key(&o.path))) { let l = gone_in(core, id, &o.hash); say(*id, Some(o), None, (l, 0), false, true); }
        }
        for s in &mut out {
            let Some(b) = self.back.get(&s.id) else { continue };
            let done = b.does(s);
            if done.is_some() || core.flaw.is(81) { s.undoes = b.n; }
            // done, or somebody has made something else of it before its old contents came
            if !core.flaw.is(81) && (done == Some(true) || done.is_none() && s.life != 0 && s.was.as_ref().map(|w| w.hash) == b.now.as_ref().map(|w| w.hash)) { self.back.remove(&s.id); self.new_back.insert(s.id); }
        }
        // what a program that keeps copies of these files has to know, also while nothing is news for a person
        let mut traces = std::mem::take(&mut self.found);
        traces.extend(out.iter().zip(away).filter_map(|(s, back)| {
            let was = s.was.as_ref()?;
            let k = key(&was.path);
            let time = core.ours.get(&(k.clone(), was.hash));
            if time.is_none() && !back { return None; }
            let to = match &s.now { Some(n) if n.path == was.path => return None, n => n.as_ref().map(|n| n.path.clone()) };
            // one of several versions went, and another one lies there
            if to.is_none() && s.left && core.index.contains_key(&k) { return None; }
            Some(Trace { path: was.path.clone(), to, size: was.size, mtime: time.copied().unwrap_or(was.mtime) })
        }));
        if self.quiet { out.clear(); }
        (out, traces)
    }
}

/// One entry of the list: what one device did in one sitting.
#[derive(Clone, Debug, PartialEq)]
pub struct Sitting {
    /// Its number: the moment of the first step, or just after another one's.
    pub n: u64,
    /// The mark of the device, or 0.
    pub mark: u64,
    /// The moment of the first and the last step, in billionths of a second since 1970.
    pub time: (i64, i64),
    /// What it undoes, or 0.
    pub undoes: u64,
    /// The moment of the last step of each file.
    pub last: BTreeMap<Id, i64>,
    /// What happened to each file; one step for each version of it, however often it was saved.
    pub steps: BTreeMap<Id, Vec<Step>>,
}
/// So long nothing may happen for a sitting to end.
const QUIET: i64 = 120_000_000_000;
/// And it ends after an hour in any case, so that an evening of work is not one single thing to undo.
const LONGEST: i64 = 3_600_000_000_000;
/// All entries, the oldest first.
#[derive(Clone, Default, Debug)]
pub struct Diary(pub BTreeMap<u64, Sitting>);
impl Diary {
    /// Takes in what happened at this moment. `mark` finds the device to the step.
    pub fn add(&mut self, when: i64, steps: &[Step], mark: &dyn Fn(&Step) -> u64) {
        for s in steps {
            let m = mark(s);
            let open = self.0.values().rev().take(16).find(|x| x.mark == m && x.undoes == s.undoes).filter(|x| x.goes_on(when))
                // the very same step once more, after something else has happened to the file: that is no repetition. A new file that is
                // renamed can go on as another one, so whatever led away from what it says now counts, too
                .filter(|x| !(x.steps.get(&s.id).is_some_and(|v| v.contains(s)) && x.last.get(&s.id).is_some_and(|t| self.0.values().any(|y| y.last.iter().any(|(i, l)| l > t && (*i == s.id || s.now.is_some() && y.steps.get(i).is_some_and(|v| v.iter().any(|o| same(&o.was, &s.now)))))))))
                .map(|x| x.n)
                // what was put back is over: the same once more is something new
                .filter(|n| !self.0.range(n + 1..).any(|x| x.1.undoes == *n));
            let n = open.unwrap_or_else(|| {
                let n = (when.max(1) as u64).max(self.0.keys().next_back().map_or(0, |l| l + 1));
                self.0.insert(n, Sitting { n, mark: m, time: (when, when), undoes: s.undoes, last: BTreeMap::new(), steps: BTreeMap::new() });
                n
            });
            let Some(x) = self.0.get_mut(&n) else { continue };
            x.time.1 = x.time.1.max(when);
            x.last.insert(s.id, when);
            let v = x.steps.entry(s.id).or_default();
            // written down once already, and then the notebook was not saved any more
            if v.contains(s) { continue; }
            // it goes on from where an earlier step of this sitting left the file
            match v.iter().position(|o| same(&o.now, &s.was)) {
                Some(i) => { (v[i].now, v[i].left) = (s.now.clone(), s.left); if same(&v[i].was, &v[i].now) { v.remove(i); } }
                None => v.push(s.clone()),
            }
            if v.is_empty() { x.steps.remove(&s.id); }
            if x.steps.is_empty() { self.0.remove(&n); }
        }
    }
    /// The files of this entry that were put back since, and not changed again by undoing that.
    pub fn undone(&self, n: u64) -> BTreeSet<Id> {
        let Some(s) = self.0.get(&n) else { return BTreeSet::new() };
        let mut out = BTreeSet::new();
        for m in self.0.range(n + 1..).map(|x| x.1).filter(|m| m.undoes == n) {
            let again = self.undone(m.n);
            for id in m.steps.keys().filter(|i| s.steps.contains_key(*i)) { if again.contains(id) { out.remove(id); } else { out.insert(*id); } }
        }
        out
    }
}
impl Sitting {
    /// Whether something that happens at this moment still belongs to it.
    pub fn goes_on(&self, when: i64) -> bool { (self.time.0..self.time.1 + QUIET).contains(&when) && when - self.time.0 < LONGEST }
}
