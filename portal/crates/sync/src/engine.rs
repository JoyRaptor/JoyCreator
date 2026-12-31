//! Carries out what the core decides, so that a crash or power cut at any instant can be put right afterwards.
//!
//! The order is always: write down what is about to happen and flush; do it; make the disk settle; only then write "done".
//! Everything here runs the same on a real disk and in the pretend world of the tests.
use crate::core::*;
use crate::diary::{Noted, Notes, Step, Trace, Watcher};
use std::collections::{BTreeMap, BTreeSet};
use std::time::{Duration, Instant};

/// The disk or the notebook failed, or the program is going down. Start again with [`Engine::open`].
#[derive(Debug, PartialEq)]
pub struct Stop(pub String);
/// Everything here can end in a stop.
pub type Res<T> = Result<T, Stop>;

/// What lies in a folder.
#[derive(Debug, Default)]
pub struct Listing {
    /// Files.
    pub files: Vec<(String, Stat)>,
    /// Folders.
    pub dirs: Vec<String>,
    /// Files and folders that are there but cannot be looked at now. Nothing at or below them counts as missing.
    pub dark: Vec<String>,
    /// Files and folders that look like the working files of a program. They are not kept.
    pub left: Vec<String>,
    /// All files among these.
    pub hidden: Vec<(String, Stat)>,
}
/// What is in history under a number.
#[derive(Debug)]
pub enum Taken {
    /// Nothing: whatever was planned did not happen.
    No,
    /// Something, but it cannot be read at the moment.
    Busy,
    /// This.
    Yes(Body),
}
/// What the engine needs from a disk. Paths are below the folder, with `/` between the parts.
pub trait Disk {
    /// Whether the folder is really there: not a drive unplugged, not another drive under the same letter, not emptied.
    fn there(&mut self) -> Res<bool>;
    /// Whether the number of a deleted file goes to the next new one.
    fn reuses(&self) -> bool { false }
    /// Everything in it.
    fn list(&mut self) -> Res<Listing>;
    /// Only what is at or below these paths, and the folders they lie in.
    fn list_at(&mut self, paths: &[String]) -> Res<Listing>;
    /// Reads a whole file. Nothing if it is gone or somebody is just writing it.
    fn read(&mut self, path: &str) -> Res<Option<(Body, Stat)>>;
    /// Reads many, in any order it likes.
    fn read_many(&mut self, paths: &[String]) -> Res<Vec<Option<(Body, Stat)>>> { paths.iter().map(|p| self.read(p)).collect() }
    /// Whether what lies at `path` can be a file called `name`, see [`fits`](crate::odd::fits). True if that is not known.
    fn fits(&mut self, _path: &str, _name: &str) -> Res<bool> { Ok(true) }
    /// The same for contents that came lately, without looking at the disk again. Nothing if that is not known.
    fn came_fit(&self, _h: &Hash, _name: &str) -> Option<bool> { None }
    /// What the system says about a file, or nothing.
    fn stat(&mut self, path: &str) -> Res<Option<Stat>>;
    /// How the last part of this path is really spelled on the disk; capitals may differ from what was asked.
    fn spelled(&mut self, path: &str) -> Res<Option<String>>;
    /// Gets these contents ready to be put in place once: they arrived, or are in history, or lie in the folder at `at`.
    /// False if they have to come from another device.
    fn have(&mut self, item: &Item, at: Option<&str>) -> Res<bool>;
    /// Puts contents where there is nothing. Nothing done if something is there.
    fn create(&mut self, item: &Item) -> Res<Option<Stat>>;
    /// Puts contents in place of the file there, which goes to history under the number `n`. Returns what was taken away, and no `Stat`
    /// if somebody put something else there in between: that stays.
    fn swap(&mut self, n: u64, item: &Item, old: &Entry) -> Res<Option<(Option<Stat>, Body)>>;
    /// Takes a file away into history under the number `n`. Returns what was taken away.
    fn remove(&mut self, n: u64, old: &Entry) -> Res<Option<Body>>;
    /// What went to history under this number, and that it was this file.
    fn taken(&mut self, n: u64, whose: &Entry) -> Res<Taken>;
    /// The true path of a file that the system names. They differ where this disk cannot write the true name.
    fn truly(&self, path: &str) -> String { path.into() }
    /// Whether the system may still tell an old date and length for this file after somebody has written into it.
    fn doubtful(&self, _path: &str) -> bool { false }
    /// Some systems change only capitals in two steps. Finishes that after a crash; nothing if there is nothing to finish.
    fn unpark(&mut self, _to: &str) -> Res<()> { Ok(()) }
    /// Files taken away lately that somebody has gone on writing to since: whose file it was, where, which contents were taken,
    /// and what is in it now. Each change is told once.
    fn late(&mut self) -> Res<Vec<(Id, String, Hash, Body)>>;
    /// Renames. Nothing done if something else has the new name.
    fn rename(&mut self, from: &str, to: &str) -> Res<Option<Stat>>;
    /// Sets the time of a file, if it is still the known one. Like all that put something on the disk it returns the numbers of what the
    /// engine left there: if somebody saves the file in that very moment, theirs must not be returned, or nobody would ever notice.
    fn set_time(&mut self, path: &str, mtime: i64, known: &Stat) -> Res<Option<Stat>>;
    /// Makes a folder. True if it is there afterwards.
    fn mkdir(&mut self, path: &str) -> Res<bool>;
    /// Takes an empty folder away. True if it is away afterwards.
    fn rmdir(&mut self, path: &str) -> Res<bool>;
    /// Returns when everything done so far would survive a power cut.
    fn settle(&mut self) -> Res<()>;
    /// The highest `count` a notebook of this folder was ever flushed with here, kept apart from the notebook. 0 if unknown.
    fn tally(&mut self) -> Res<u64>;
    /// Writes down what changed in the core, and what is about to happen (which replaces the list from before). With `flush`
    /// it returns only when that would survive a power cut.
    fn save(&mut self, core: &mut Core, plans: &[(u64, Op)], flush: bool) -> Res<()>;
    /// Writes down what happened, for the person to read, and what is needed to go on with that after a restart, as page number `page`.
    /// The `traces` outlast a power cut from here on, also if the notebook does not know this page then: they were done all the same.
    fn note(&mut self, _page: u64, _steps: &[Step], _traces: &[Trace], _n: Notes) -> Res<()> { Ok(()) }
    /// All notes that were written down, up to page `pages`. What came after that belongs to something that the notebook does not know,
    /// because of a crash, and is forgotten.
    fn noted(&mut self, _pages: u64) -> Noted { Noted::default() }
}

/// The outcome of [`Engine::apply`].
#[derive(Debug, Default, PartialEq)]
pub struct Applied {
    /// Things done.
    pub done: usize,
    /// Contents that have to come from another device first.
    pub waiting: BTreeSet<Hash>,
    /// Somebody changed something meanwhile: look at the disk again.
    pub look: bool,
    /// The folder is not there at the moment: nothing was done, and nobody knows what lies there.
    pub away: bool,
    /// What the waiting contents are for.
    pub wanted: Vec<Item>,
    /// Files that could not be put in their place, although the contents are here: a program holds on to the old one, a link is in
    /// the way, or this disk cannot write the name.
    pub undone: Vec<String>,
    /// There is more to do: do it again.
    pub more: bool,
    /// So many things at least, if there is more to do.
    pub left: usize,
}

/// If somebody gave the file another time since it was put there, numbers that do not fit, so that the next look notices.
/// Two seconds are what the coarsest disks round away.
fn touched(s: Stat, i: &Item) -> Stat { if s.mtime.abs_diff(i.mtime) < 2_000_000_000 { s } else { Stat { mtime: i.mtime, ..s } } }

/// What a look does with files that were changed into something that their names do not promise.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Damage {
    /// They are changes like any other.
    Pass,
    /// They wait, and are only counted.
    Hold,
    /// Those that were counted at the last look are changes like any other; all others wait.
    Let,
    /// A person is asked about them, from this moment on.
    Ask(i64),
}
/// One folder on one device, with its disk.
pub struct Engine<D> {
    /// What is known.
    pub core: Core,
    /// The disk under it.
    pub disk: D,
    /// What happens here, for a person to read.
    pub watch: Watcher,
    /// Nothing has been looked at since the start.
    unsure: bool,
    next: u64,
    /// Plans from before a crash whose outcome could not be read yet. Their files are left alone until it can.
    open: Vec<(u64, Op)>,
    /// Set this once everything another device knows about this folder was merged. A joining device waits for it.
    pub heard: bool,
    /// Set this if files that nobody can read have held up the joining for long enough: they are then taken in later, one by one.
    pub impatient: bool,
    /// So many things are planned and written down at a time, and after so long [`apply`](Self::apply) stops, so that others can come in
    /// between. Working out what there is to do takes longer the more there is; at least as long is then worked.
    pub portion: (usize, Duration),
    /// What the next look does with damaged files.
    pub damage: Damage,
    /// These damaged ones were counted at the last look.
    held: BTreeSet<String>,
    /// These were damaged at the last look, and were changed since: perhaps somebody has repaired them.
    mended: BTreeSet<(String, Id)>,
}
impl<D: Disk> Engine<D> {
    /// Starts, with what was written down before and a new random name for this run. Puts right what a crash left half done.
    pub fn open(mut core: Core, plans: Vec<(u64, Op)>, disk: D, life: u64) -> Res<Self> {
        core.reused = disk.reuses();
        core.ours.clear();
        if core.alone.len() > 500 { core.alone.clear(); }
        core.alone.insert(life, 0);
        (core.life, core.seq) = (life, 0); // never go on counting where the notebook stopped: it may be a copy or an old one
        let mut disk = disk;
        let mut plans = plans;
        let watch = Watcher::new(&core, disk.noted(core.pages));
        // an old notebook tells the truth about what was known, but not about what lies on this disk now
        if disk.tally()? > core.count && !core.flaw.is(19) {
            for k in core.index.keys() { core.new_index.insert(k.clone()); }
            core.index.clear();
            core.dirs.clear();
            (core.asked, core.new_asked) = (Default::default(), true); // what is missing comes back, and nobody has to be asked
            core.joining = true;
            core.count = disk.tally()?;
            plans.clear();
        }
        // every run numbers from somewhere else: a number in history is never used twice, even if an old plan is still open
        let next = life >> 8;
        let mut e = Engine { core, disk, watch, next, open: plans, heard: false, impatient: false, portion: (usize::MAX, Duration::MAX), damage: Damage::Pass, held: BTreeSet::new(), mended: BTreeSet::new(), unsure: true };
        if e.core.flaw.is(10) { e.open.clear(); }
        if e.core.flaw.is(70) { e.core.odd.clear(); }
        if !e.disk.there()? { return Ok(e); }
        e.put_all_right()?;
        // folders that were just being taken away
        for (k, p) in e.core.dirs.iter().filter(|d| !d.1.1).map(|d| (d.0.clone(), d.1.0.clone())).collect::<Vec<_>>() { if e.disk.rmdir(&p)? { e.core.did_rmdir(&k, true); } }
        if !e.core.flaw.is(15) { e.disk.settle()?; }
        e.save(true)?;
        Ok(e)
    }
    /// Writes down what is known by now.
    pub fn save(&mut self, flush: bool) -> Res<()> { let open = std::mem::take(&mut self.open); let r = self.write(&open, flush); self.open = open; r }
    /// What somebody gave up looking for, and is only out of the way here for a moment, is not lost.
    fn take_back(&mut self) {
        for id in self.core.new_recs.iter().filter(|i| self.core.recs.get(*i).is_some_and(|r| !r.missed.is_empty())).copied().collect::<Vec<_>>() {
            for s in self.watch.away(&id) {
                if !self.core.only_missed(&id, &s.hash) { continue; }
                let it = Core::as_item(id, s.path, s.hash, s.size, s.mtime);
                if self.disk.have(&it, None).unwrap_or(false) { self.core.still_have(&id, &it); }
            }
        }
    }
    fn write(&mut self, plans: &[(u64, Op)], flush: bool) -> Res<()> {
        self.take_back(); // before the list says that it was deleted
        self.core.tell.extend(&self.core.new_recs);
        self.core.count += flush as u64;
        let (news, traces) = self.watch.news(&self.core);
        // what is taken back here still lies there until the next plan is done
        if !self.core.dropped.is_empty() {
            let c = &self.core;
            let left = c.index.values().map(|e| (e.id, e.hash)).filter(|x| c.dropped.contains(x) && c.recs.get(&x.0).is_some_and(|r| !r.wants(&x.1))).collect();
            self.core.dropped = left;
        }
        let notes = self.watch.notes();
        self.note(&news, &traces, notes)?;
        self.core.ours.clear();
        self.disk.save(&mut self.core, plans, flush)
    }
    /// The list is written before the notebook, and the notebook says how much of it counts.
    fn note(&mut self, steps: &[Step], traces: &[Trace], n: Notes) -> Res<()> {
        if steps.is_empty() && traces.is_empty() && n.is_empty() { return Ok(()); }
        self.core.pages += 1;
        self.disk.note(self.core.pages, steps, traces, n)
    }
    /// Whether everything that this program ever did in the folder is written down: nothing is under way, or was cut off and not looked
    /// at again.
    pub fn all_noted(&self) -> bool { self.open.is_empty() && self.core.ours.is_empty() && !self.core.again && !self.watch.has_found() }
    /// Everything up to now is about to be told to somebody. Written down first: else after a restart it would seem that nobody knows it.
    pub fn told(&mut self) -> Res<()> { let old = self.core.alone.clone(); if self.core.told() { if let Err(e) = self.save(false) { self.core.alone = old; return Err(e); } } Ok(()) }
    /// The damaged files that were counted at the last look, and that nobody is asked about.
    pub fn held(&self) -> &BTreeSet<String> { &self.held }
    fn put_all_right(&mut self) -> Res<()> {
        let mut left = vec![];
        for (n, op) in std::mem::take(&mut self.open) { if !self.put_right(n, &op)? && !self.core.flaw.is(16) { left.push((n, op)); } }
        self.open = left;
        Ok(())
    }
    /// Files nobody may touch now, because it is not clear yet what a crash left there.
    fn hands_off(&self) -> BTreeSet<String> { self.open.iter().filter_map(|p| match &p.1 { Op::Create { item } | Op::Swap { item, .. } => Some(key(&item.path)), Op::Time { key, .. } | Op::Remove { key } => Some(key.clone()), _ => None }).collect() }
    /// Was this done or not? The disk knows. False if it cannot be read at the moment.
    fn put_right(&mut self, n: u64, op: &Op) -> Res<bool> {
        match op {
            Op::Rename { from, to, place } => {
                let Some(e) = self.core.index.get(from).cloned() else { return Ok(true) };
                if key(to) == *from { // only capitals differ
                    self.disk.unpark(to)?;
                    if self.disk.spelled(to)?.is_some_and(|n| to.ends_with(&n)) { self.core.did_rename(from, to, place, e.stat); }
                    return Ok(true);
                }
                // plans are put right in order: if the file that was in the way is still there, this rename cannot have happened
                if self.core.index.contains_key(&key(to)) { return Ok(true); }
                // the old name may already be taken by the next file of the same batch, so look at the new one
                let there = self.disk.stat(to)?;
                let it_is = there.is_some_and(|t| if e.stat.ino != 0 { t.ino == e.stat.ino } else { t == e.stat });
                // the numbers from before stay: if they do not fit, the next look reads the file
                if it_is || (there.is_some() && self.disk.stat(&e.path)?.is_none()) {
                    // Another file may have lain there, and a person took the old one away: then this program renamed nothing, and must
                    // not say so. Some disks give a file another number at each start; its length and its time tell them apart.
                    let sure = it_is || there.is_some_and(|t| (t.size, t.mtime) == (e.stat.size, e.stat.mtime)) || self.core.flaw.is(111);
                    self.core.did_rename(from, to, place, e.stat);
                    if !sure { self.core.ours.remove(&(from.clone(), e.hash)); }
                }
                // neither name is there: a rename cannot do that, so a person took it away, and the next look will say so
            }
            Op::Create { item } => { if self.core.index.contains_key(&key(&item.path)) { return Ok(true); } match self.disk.read(&item.path)? { Some((b, s)) => if b.hash == item.hash { self.core.did_put(item, touched(s, item)) }, None => return Ok(self.disk.stat(&item.path)?.is_none()) } }
            Op::Swap { key: k, item } => {
                let Some(e) = self.core.index.get(k).cloned() else { return Ok(true) };
                let taken = match self.disk.taken(n, &e)? { Taken::Yes(b) => b, Taken::Busy => return Ok(false), Taken::No => return Ok(true) }; // no: the old one is still there
                let now = self.disk.read(&item.path)?;
                if now.is_none() && self.disk.stat(&item.path)?.is_some() { return Ok(false); }
                if taken.hash != e.hash { self.core.rescued(k, taken); }
                match now { Some((b, s)) if b.hash == item.hash => self.core.did_put(item, touched(s, item)), None => self.core.did_remove(k), _ => {} }
            }
            Op::Remove { key: k } => {
                let Some(e) = self.core.index.get(k).cloned() else { return Ok(true) };
                let b = match self.disk.taken(n, &e)? { Taken::Yes(b) => b, Taken::Busy => return Ok(false), Taken::No => return Ok(true) };
                if b.hash != e.hash { self.core.rescued(k, b); }
                self.core.did_remove(k); // whatever lies there now came later: the next file of the same batch, or a person's
            }
            Op::Mkdir { path } => if self.disk.mkdir(path)? { self.core.did_mkdir(path) },
            Op::Time { key: k, mtime } => {
                let Some(e) = self.core.index.get(k).cloned() else { return Ok(true) };
                match self.disk.read(&e.path)? { Some((b, s)) => if b.hash == e.hash && s != e.stat && (s.mtime.abs_diff(*mtime) < 2_000_000_000 || self.core.flaw.is(23)) { self.core.did_time(k, *mtime, s) }, None => return Ok(self.disk.stat(&e.path)?.is_none()) }
            }
            Op::Rmdir { .. } | Op::Known { .. } => {}
        }
        Ok(true)
    }

    /// Looks at the disk and takes in what people did. If more than `limit` files vanished at once, nothing is taken in.
    pub fn scan(&mut self, limit: usize) -> Res<Learned> {
        if !self.disk.there()? { return Ok(Learned::default()); }
        self.put_all_right()?;
        if self.core.joining && !self.heard { return Ok(Learned::default()); }
        let Listing { mut files, mut dirs, dark, left, hidden } = self.disk.list()?;
        let mut apart = vec![];
        files.retain(|f| { let out = self.core.leaves_out(&f.0); if out { apart.push(f.clone()); } !out });
        // a folder that is left out may still hold something that is not
        dirs.retain(|d| !self.core.leaves_out(d) || self.core.dirs.contains_key(&key(d)));
        let twice = self.twice(&mut files);
        let dark_ones: Vec<String> = dark.iter().filter(|d| !self.core.leaves_out(d)).cloned().collect();
        if !self.disk.there()? { return Ok(Learned::default()); } // it went away while it was being read
        self.late()?;
        let off = self.hands_off();
        self.core.respell(&files);
        self.core.back(&files);
        self.odd_ones(&mut files, dark.is_empty());
        let (mut read, mut missing) = self.core.compare(&files);
        // what was written while this program was not running, nobody has told it. Large files are left to be told of
        if self.unsure { let named: BTreeSet<String> = read.iter().cloned().collect(); read.extend(files.iter().filter(|f| f.1.size <= 1 << 20 && self.disk.doubtful(&f.0) && !named.contains(&f.0)).map(|f| f.0.clone())); }
        read.retain(|p| !off.contains(&key(p)));
        missing.retain(|k| !off.contains(k));
        if !dark.is_empty() && !self.core.flaw.is(17) {
            let dark: Vec<String> = dark.iter().map(|d| key(d)).collect();
            let hidden = |k: &str| dark.iter().any(|d| k == d || k.strip_prefix(d.as_str()).is_some_and(|r| r.starts_with('/')) || d.is_empty());
            missing.retain(|k| !hidden(k));
            dirs.extend(self.core.dirs.iter().filter(|d| hidden(d.0)).map(|d| d.1.0.clone()));
        }
        // moved into a part that is left out here: that is a new place, not a deletion
        let mut moved = 0;
        if !apart.is_empty() && !self.core.flaw.is(27) { missing.retain(|k| {
            let Some(e) = self.core.index.get(k) else { return false };
            // the number alone is enough where it lasts: it may have been changed there since
            let lasts = e.stat.ino != 0 && !self.core.reused;
            let Some(to) = apart.iter().find(|a| lasts && a.1.ino == e.stat.ino || a.1 == e.stat && (e.stat.ino != 0 || a.0.rsplit('/').next() == e.path.rsplit('/').next())).map(|a| a.0.clone()) else { return true };
            self.core.put_apart(k, &to);
            moved += 1;
            false
        }); }
        // it has got the name of a program's working file, and those are not kept: that is no deletion. It comes back under its old name
        if !hidden.is_empty() && !self.core.flaw.is(37) { missing.retain(|k| {
            let is = self.core.index.get(k).is_some_and(|e| hidden.iter().any(|h| h.1 == e.stat && (e.stat.ino != 0 || e.size > 0)));
            if is { self.core.lost(k); moved += 1; }
            !is
        }); }
        let (mut fresh, mut busy, mut unsure, mut half) = (vec![], vec![], !off.is_empty(), BTreeSet::new());
        let all = self.disk.read_many(&read)?;
        let mut waiting: Vec<String> = off.iter().cloned().collect();
        for (p, r) in read.into_iter().zip(all) {
            match r { Some((b, s)) => fresh.push((p, s, b)), None => { unsure = true; waiting.push(p.clone()); if let Some(e) = self.core.index.get(&key(&p)) { half.insert(e.id); } if let Some(f) = files.iter().find(|f| f.0 == p) { busy.push(f.1.ino); } } }
        }
        // it got its new name after the old one had been seen
        let listed: BTreeSet<String> = files.iter().map(|f| key(&f.0)).filter(|k| !off.contains(k)).collect();
        missing.extend(self.gone_since(&fresh, Some(&listed))?);
        let known = self.core.asked.files.len();
        let odd = self.look_for_damage(&mut fresh, &mut missing)?;
        for f in &fresh { self.see(&f.0, f.2.hash)?; }
        let doubted = self.core.asked.files.len().saturating_sub(known);
        for k in &odd { if let Some(e) = self.core.index.get(k) { busy.push(e.stat.ino); waiting.push(e.path.clone()); half.insert(e.id); } }
        // two versions of one file may have changed names with each other: they are taken in together or not at all
        fresh.retain(|f| { let wait = self.core.index.get(&key(&f.0)).is_some_and(|e| half.contains(&e.id)) && !self.core.flaw.is(22); if wait { busy.push(f.1.ino); waiting.push(f.0.clone()); } !wait });
        let all_read = !unsure;
        if all_read { self.unsure = false; }
        // a file being written may be one of the missing under a new name: without lasting numbers nobody can tell, so wait
        let unsure = unsure && missing.iter().any(|k| self.core.index.get(k).is_some_and(|e| e.stat.ino == 0));
        let not_read = busy.len() - odd.len();
        // where another version is known already, a file that nobody can read must not hold up all others
        if self.core.joining && !all_read && self.impatient { self.core.late_join = waiting.iter().map(|w| key(w)).collect(); }
        // where missing files only come back, nothing can go wrong
        let back = self.core.again;
        // but where a file lies now, nothing can lie under it any more, and where a folder lies, no file. Otherwise what lies there now
        // would have to give way to something of the past
        if not_read > 0 && !back {
            let now: BTreeSet<String> = files.iter().map(|f| key(&f.0)).collect();
            let folders: BTreeSet<String> = dirs.iter().map(|d| key(d)).collect();
            let sure = |k: &String| !self.core.flaw.is(42) && (folders.contains(k) || k.match_indices('/').any(|i| now.contains(&k[..i.0])));
            busy.retain(|n| !missing.iter().any(|k| self.core.index.get(k).is_some_and(|e| e.stat.ino == *n) && sure(k)));
            if unsure {
                // the new names of what waits wait too: taken in now, a new name would be a new file, and later a deletion. But only for
                // some seconds, because a program may be writing into something for hours
                if !self.impatient {
                    let held: BTreeSet<Hash> = missing.iter().filter(|k| !sure(k)).filter_map(|k| self.core.index.get(k)).filter(|e| e.stat.ino == 0 && e.size > 0).map(|e| e.hash).collect();
                    fresh.retain(|f| { let wait = held.contains(&f.2.hash) && !self.core.index.contains_key(&key(&f.0)); if wait { waiting.push(f.0.clone()); } !wait });
                }
                missing.retain(sure);
            }
        } else if unsure && !back { missing.clear(); }
        let mut l = self.core.learn(fresh, missing, &busy, &dirs, limit);
        self.core.not_it.clear();
        l.odd = odd.len();
        l.asked += doubted;
        if self.core.again && !self.core.flaw.is(38) { self.core.claim_all(); }
        self.core.again = false;
        (l.unread, l.waiting, l.dark, l.twice, l.left) = (not_read, waiting, dark_ones, twice, left);
        l.changes += moved;
        if !apart.is_empty() {
            // the same only with the same length and time. The coarsest disks round two seconds away, all others next to nothing
            let near = |m: i64| if m % 1_000_000_000 == 0 { 2_000_000_000 } else { 1_000_000 };
            let known = self.core.view().0;
            l.apart = apart.iter().filter(|a| !known.get(&key(&a.0)).is_some_and(|i| i.size == a.1.size && i.mtime.abs_diff(a.1.mtime) < near(a.1.mtime))).count();
        }
        // only when every file could be read is the joining over, or when it is known which could not
        if l.held == 0 && (all_read || self.impatient) { self.core.joining = false; }
        self.save(true)?;
        // what could not be read yet has been here all along, too
        if all_read || self.impatient { if let Some(k) = self.watch.settled(&self.core) { self.note(&[], &[], Notes { known: Some(k), ..Notes::default() })?; self.save(false)?; } }
        Ok(l)
    }

    /// Something new that lies here under another name too is a copy. Or somebody gave it that name while this device was looking, and it was
    /// seen under both: so the old names, of those that were seen, are looked at once more. These are gone by now.
    fn gone_since(&mut self, fresh: &[(String, Stat, Body)], seen: Option<&BTreeSet<String>>) -> Res<Vec<String>> {
        let new: Vec<_> = fresh.iter().filter(|f| f.1.size > 0 && !self.core.index.contains_key(&key(&f.0))).collect();
        if new.is_empty() || self.core.joining || self.core.again { return Ok(vec![]); }
        let (same, one): (BTreeSet<Hash>, BTreeSet<u64>) = (new.iter().map(|f| f.2.hash).collect(), new.iter().map(|f| f.1.ino).filter(|n| *n != 0).collect());
        let old: Vec<(String, String)> = self.core.index.iter().filter(|(k, e)| if e.stat.ino != 0 { one.contains(&e.stat.ino) } else { same.contains(&e.hash) } && seen.is_none_or(|s| s.contains(*k)) && !fresh.iter().any(|f| key(&f.0) == **k)).map(|(k, e)| (k.clone(), e.path.clone())).collect();
        if old.is_empty() { return Ok(vec![]); }
        let l = self.disk.list_at(&old.iter().map(|o| o.1.clone()).collect::<Vec<_>>())?;
        if !l.dark.is_empty() || !self.disk.there()? { return Ok(vec![]); } // if the drive went away just now, nothing is gone
        let there: BTreeSet<String> = l.files.iter().map(|f| key(&f.0)).collect();
        Ok(old.into_iter().map(|o| o.0).filter(|k| !there.contains(k)).collect())
    }
    /// Two files here whose names differ only in capitals cannot both be kept, because not every system can tell them apart. The one that
    /// is known goes on; the other is left alone, and named.
    fn twice(&self, files: &mut Vec<(String, Stat)>) -> Vec<String> {
        let mut first: std::collections::HashMap<String, String> = std::collections::HashMap::with_capacity(files.len());
        let mut both = BTreeSet::new();
        for f in files.iter() {
            let k = key(&f.0);
            match first.get(&k) {
                None => { first.insert(k, f.0.clone()); }
                Some(o) => {
                    // the folder counts too: "Y/x" and "y/x" are two files on such a disk
                    let known = self.core.index.get(&k).map(|e| e.path.clone());
                    let last = |p: &str| p.rsplit('/').next().map(String::from);
                    let rank = |p: &str| (known.as_deref() != Some(p) || self.core.flaw.is(44), known.is_some() && known.as_deref().and_then(last) != last(p), p.to_string());
                    if rank(&f.0) < rank(o) { first.insert(k.clone(), f.0.clone()); }
                    both.insert(k);
                }
            }
        }
        if both.is_empty() { return vec![]; }
        let mut out = vec![];
        files.retain(|f| { let k = key(&f.0); let other = both.contains(&k) && first.get(&k) != Some(&f.0); if other { out.push(f.0.clone()); } !other });
        out
    }
    fn late(&mut self) -> Res<()> { for (id, path, old, b) in self.disk.late()? { if !self.core.flaw.is(8) { self.core.late(id, &path, &old, b); } } Ok(()) }
    /// Takes in only what the system reported as changed, which is quick in a large folder. `None` if something is missing there: then
    /// only a look at everything can tell whether it was deleted or moved.
    pub fn glance(&mut self, paths: &[String]) -> Res<Option<Learned>> {
        if self.core.joining || self.core.again || !self.open.is_empty() || !self.disk.there()? { return Ok(None); }
        let paths: &[String] = &paths.iter().map(|p| self.disk.truly(p)).collect::<Vec<_>>();
        let mut l = self.disk.list_at(paths)?;
        let before = l.files.len();
        l.files.retain(|f| !self.core.leaves_out(&f.0));
        let apart = before - l.files.len();
        l.dirs.retain(|d| !self.core.leaves_out(d) || self.core.dirs.contains_key(&key(d)));
        if !l.dark.is_empty() { return Ok(None); }
        // other capitals: a new name, or a second file. Only a look at everything can tell
        if l.files.iter().any(|f| self.core.index.get(&key(&f.0)).is_some_and(|e| e.path != f.0 && (!self.core.flaw.is(44) || e.path.rsplit('/').next() != f.0.rsplit('/').next()))) { return Ok(None); }
        self.late()?;
        let (here, dirs): (BTreeSet<String>, BTreeSet<String>) = (l.files.iter().map(|f| key(&f.0)).collect(), l.dirs.iter().map(|d| key(d)).collect());
        for p in paths {
            let k = key(p);
            let below = format!("{k}/");
            if self.core.index.contains_key(&k) && !here.contains(&k) || self.core.dirs.contains_key(&k) && !dirs.contains(&k) { return Ok(None); }
            if self.core.index.range(below.clone()..).take_while(|e| e.0.starts_with(&below)).any(|e| !here.contains(e.0)) { return Ok(None); }
            if self.core.dirs.range(below.clone()..).take_while(|e| e.0.starts_with(&below)).any(|e| !dirs.contains(e.0)) { return Ok(None); }
            // something damaged that a person is asked about is gone now: the question has to say so
            if self.odd_at(&k).is_some() && !here.contains(&k) || self.core.odd.range((below.clone(), [0; 16])..).take_while(|e| e.0.0.starts_with(&below)).any(|e| !here.contains(&e.0.0)) { return Ok(None); }
        }
        self.core.back(&l.files);
        if !self.core.odd.is_empty() && l.files.iter().any(|f| self.odd_at(&key(&f.0)).is_some()) { return Ok(None); }
        let (mut read, _) = self.core.compare(&l.files);
        for f in &l.files { if self.disk.doubtful(&f.0) && !read.contains(&f.0) { read.push(f.0.clone()); } }
        // two versions of one file are only taken in together, and only a look at everything reads both
        let twins: BTreeSet<Id> = self.core.index.values().filter(|e| !e.main).map(|e| e.id).collect();
        if read.iter().any(|p| self.core.index.get(&key(p)).is_some_and(|e| twins.contains(&e.id))) && !self.core.flaw.is(22) { return Ok(None); }
        let (mut fresh, mut busy) = (vec![], vec![]);
        let every = self.disk.read_many(&read)?;
        for (p, r) in read.into_iter().zip(every) { match r { Some((b, s)) => fresh.push((p, s, b)), None => busy.push(p) } }
        // a new name, and the old one is not reported yet, or was still there a moment ago
        if !self.gone_since(&fresh, None)?.is_empty() { return Ok(None); }
        if self.damage != Damage::Pass { for f in &fresh { if self.is_odd(f)? { return Ok(None); } } }
        for f in &fresh { self.see(&f.0, f.2.hash)?; }
        let mut all: Vec<String> = self.core.dirs.values().map(|d| d.0.clone()).collect();
        all.extend(l.dirs);
        let mut r = self.core.learn(fresh, vec![], &[], &all, usize::MAX);
        (r.unread, r.waiting, r.apart) = (busy.len(), busy, apart);
        self.save(true)?;
        Ok(Some(r))
    }
    /// What is known to lie damaged at this place.
    fn odd_at(&self, k: &str) -> Option<((String, Id), (Stat, Hash))> { self.core.odd.range((k.to_string(), [0; 16])..=(k.to_string(), [255; 16])).next().map(|x| (x.0.clone(), *x.1)) }
    /// Something damaged that a person is asked about lies in this folder.
    fn odd_in(&self, k: &str) -> bool { let pre = format!("{k}/"); self.core.odd.range((pre.clone(), [0; 16])..).next().is_some_and(|o| o.0.0.starts_with(&pre)) }
    /// The same for the folders above it: where something damaged lies, no folder can be made, and nothing can be put into it.
    fn odd_over(&self, k: &str) -> bool {
        if self.core.odd.is_empty() { return false; }
        if self.odd_at(k).is_some() { return true; }
        !self.core.flaw.is(75) && k.match_indices('/').any(|i| self.odd_at(&k[..i.0]).is_some())
    }
    /// Damaged files that a person is asked about are not looked at again, unless they were changed once more or are gone.
    fn odd_ones(&mut self, files: &mut Vec<(String, Stat)>, all: bool) {
        if self.core.odd.is_empty() { return; }
        let mut still = BTreeSet::new();
        self.mended.clear();
        files.retain(|f| match self.odd_at(&key(&f.0)) {
            Some((at, (s, _))) if self.core.asked.files.contains_key(&at) => if s == f.1 { still.insert(at); false } else { self.mended.insert(at); true },
            _ => true,
        });
        self.core.odd.retain(|at, _| still.contains(at) || !all && self.core.asked.files.contains_key(at));
    }
    /// Whether this was a file here before, and what is in it now is not what its name promises.
    fn is_odd(&mut self, (p, _, b): &(String, Stat, Body)) -> Res<bool> {
        let k = key(p);
        let was: Vec<Hash> = self.core.asked.files.range((k.clone(), [0; 16])..=(k.clone(), [255; 16])).map(|x| x.1.hash).chain(self.core.index.get(&k).map(|e| e.hash)).collect();
        if was.is_empty() || was.contains(&b.hash) && !self.core.flaw.is(67) { return Ok(false); }
        // there was nothing to ruin, if it did not fit before either: some notes are always locked
        if !self.core.flaw.is(76) && was.iter().all(|h| self.core.strange.contains(h)) { return Ok(false); }
        Ok(!self.disk.fits(p, p)?)
    }
    /// Remembers it if what lies there now does not fit its name.
    fn see(&mut self, path: &str, h: Hash) -> Res<()> {
        if self.core.strange.contains(&h) { return Ok(()); }
        if !match self.disk.came_fit(&h, path) { Some(f) => f, None => self.disk.fits(path, path)? } { self.core.is_strange(h); }
        Ok(())
    }
    /// Takes damaged files out of what was found, and asks about them if that is wanted. Returns those that only wait.
    fn look_for_damage(&mut self, fresh: &mut Vec<(String, Stat, Body)>, missing: &mut Vec<String>) -> Res<Vec<String>> {
        let mut held = vec![];
        if self.core.keep || self.core.joining || self.core.again { return Ok(held); }
        // under a name that is asked about, something odd is damage only if there was a flood of it. Otherwise it is a new file like any
        // other, and nobody has to wait for it
        let flood = self.core.flaw.is(69) || matches!(self.damage, Damage::Ask(_)) || !self.core.odd.is_empty() || !self.mended.is_empty();
        // what was damaged and is not any more goes on as the same file
        for f in fresh.iter() {
            let k = key(&f.0);
            let Some(at) = self.mended.range((k.clone(), [0; 16])..=(k, [255; 16])).next().cloned() else { continue };
            if self.disk.fits(&f.0, &f.0)? { self.core.right(&at); }
        }
        let again = std::mem::take(&mut self.mended);
        if self.damage == Damage::Pass { return Ok(held); }
        let gone: std::collections::HashMap<u64, (String, Hash)> = missing.iter().filter_map(|k| self.core.index.get(k)).chain(self.core.asked.files.values()).filter(|e| e.stat.ino != 0).map(|e| (e.stat.ino, (e.path.clone(), e.hash))).collect();
        // these are known, and are not where they were: whatever name they have now, they were moved and not damaged. Held back even for one
        // look, they would count as deleted there and as something new here
        let mut moved: std::collections::HashMap<Hash, usize> = Default::default();
        for e in missing.iter().filter_map(|k| self.core.index.get(k)).chain(self.core.asked.files.values()).filter(|e| e.size > 0) { *moved.entry(e.hash).or_default() += 1; }
        // but one file cannot have been moved over many others: then it was written into them
        let mut over: std::collections::HashMap<Hash, usize> = Default::default();
        for f in fresh.iter().filter(|f| moved.contains_key(&f.2.hash)) {
            let k = key(&f.0);
            if self.core.index.contains_key(&k) || self.core.asked.files.range((k.clone(), [0; 16])..=(k.clone(), [255; 16])).next().is_some() { *over.entry(f.2.hash).or_default() += 1; }
        }
        if !self.core.flaw.is(83) { moved.retain(|h, n| over.get(h).is_none_or(|o| o <= n)); }
        // these were good, and are gone
        let lost: BTreeSet<&String> = missing.iter().filter(|k| self.core.index.get(*k).is_some_and(|e| e.size > 0 && !self.core.strange.contains(&e.hash))).collect();
        let mut locked: BTreeSet<String> = BTreeSet::new();
        // `a.jpg` is gone and `a.jpg.locked` is there, with something in it that is no picture, perhaps since a moment ago
        if !self.core.flaw.is(84) && !self.core.strange.is_empty() {
            for k in &lost {
                let b = format!("{k}.");
                if self.core.index.range(b.clone()..).take_while(|x| x.0.starts_with(&b)).any(|x| !x.0[b.len()..].contains('/') && self.core.strange.contains(&x.1.hash)) { locked.insert((*k).clone()); }
            }
        }
        let mut keep = vec![];
        for f in std::mem::take(fresh) {
            let k = key(&f.0);
            let new = !self.core.index.contains_key(&k);
            // it lies there while a person is asked about it, still damaged. Of several that had this name, the one with its number, or the
            // last one; and if something else has come to its place since, it is that one. But if it was damaged before already, it still is
            // the same one, whatever was written into it since
            let at = if !new { None } else { self.core.asked.files.range((k.clone(), [0; 16])..=(k.clone(), [255; 16])).max_by_key(|x| (again.contains(x.0) && !self.core.flaw.is(96), x.1.stat.ino == f.1.ino, x.1.mtime)).map(|x| x.0.clone()) };
            if moved.contains_key(&f.2.hash) || !self.is_odd(&f)? {
                // it lies under another name now, and what is in it does not fit the old one
                let same = gone.get(&f.1.ino).filter(|_| new);
                if let Some((old, h)) = same { if *h != f.2.hash && !self.disk.fits(&f.0, old)? { self.core.not_it.insert(k.clone()); } }
                // the same as above, but both came at once; or it has quite another name, and only its number is the same
                if new && !lost.is_empty() && !moved.contains_key(&f.2.hash) && !self.core.flaw.is(84) && (!crate::odd::known(&f.0) || !self.disk.fits(&f.0, &f.0)?) {
                    let last = k.rfind('/').map_or(0, |i| i + 1);
                    let named = k[last..].match_indices('.').map(|i| k[..last + i.0].to_string());
                    let old: Vec<String> = named.chain(same.filter(|_| !self.core.reused).map(|x| key(&x.0))).filter(|o| lost.contains(o)).collect();
                    for o in old { if let Some(p) = self.core.index.get(&o).map(|e| e.path.clone()) { if !self.disk.fits(&f.0, &p)? { locked.insert(o); } } }
                }
                keep.push(f);
            } else if let Some(at) = at.filter(|_| flood) { self.core.odd.insert(at, (f.1, f.2.hash)); }
            else if let Damage::Ask(now) = self.damage { self.core.doubt(&k, now, f.1, f.2.hash); }
            else if self.damage == Damage::Let && (self.held.contains(&k) || self.core.flaw.is(68)) { keep.push(f); }
            else { held.push(k); }
        }
        *fresh = keep;
        if self.damage == Damage::Let { locked.retain(|k| !self.held.contains(k)); }
        missing.retain(|k| !locked.contains(k));
        for k in locked { if let Damage::Ask(now) = self.damage { self.core.vanished(&k, now); } else { held.push(k); } }
        self.held = held.iter().cloned().collect();
        Ok(held)
    }
    /// So much vanished that a person has to be asked: looks at the disk, and whatever is missing waits for the answer, see
    /// [`Asked`](crate::core::Asked). Everything else is taken in and goes on.
    pub fn ask(&mut self, now: i64) -> Res<Learned> {
        self.core.asking = Some(now);
        let l = self.scan(usize::MAX);
        self.core.asking = None;
        l
    }
    /// The answer to that, see [`Core::answer`](crate::core::Core::answer). It is written down at once: wholly or not at all.
    pub fn answer(&mut self, shown: &BTreeSet<(String, Id)>, keep: &dyn Fn(&str) -> bool) -> Res<usize> {
        let mut shown = shown.clone();
        let (mut right, mut moved) = (0, false);
        for (at, (s, h)) in self.core.odd.clone() {
            if !shown.contains(&at) { continue; }
            let Some(e) = self.core.asked.files.get(&at).cloned() else { continue };
            if !keep(&at.0) {
                self.core.accept(&at, s, h);
                shown.remove(&at);
                right += 1;
                continue;
            }
            // the damaged one goes to history first, and only then does the good one come back. If it was changed once more, or a program
            // has it open, the person is asked again
            if self.disk.stat(&e.path)?.is_some_and(|x| x != s) { shown.remove(&at); continue; }
            self.next += 1;
            let n = self.next;
            let (id, path) = (e.id, e.path.clone());
            match self.disk.remove(n, &Entry { hash: h, size: s.size, mtime: s.mtime, stat: s, ..e })? {
                // saved in this very moment
                Some(b) if b.hash != h => self.core.late(id, &path, &h, b),
                Some(_) => {}
                None => if self.disk.stat(&path)?.is_some() { shown.remove(&at); continue; },
            }
            self.core.odd.remove(&at);
            moved = true;
        }
        if moved { self.disk.settle()?; }
        let n = self.core.answer(&shown, keep);
        self.save(true)?;
        Ok(n + right)
    }
    /// Of a file with two versions, this one is not wanted any more. It goes to history.
    /// Returns its number there, or nothing if somebody has just changed it.
    pub fn discard(&mut self, path: &str) -> Res<Option<u64>> {
        let Some(e) = self.core.index.get(&key(path)).cloned() else { return Ok(None) };
        if !self.disk.stat(&e.path)?.is_some_and(|s| s.untouched(&e.stat)) { return Ok(None); }
        self.next += 1;
        let n = self.next;
        // with a plan, so that a crash in between is not taken for a deletion of the whole file by a person
        self.open.push((n, Op::Remove { key: key(path) }));
        self.save(true)?;
        self.open.pop();
        let Some(b) = self.disk.remove(n, &e)? else { self.save(true)?; return Ok(None) };
        // somebody saved it in the very last moment: that is a new version, and comes back
        let new = b.hash != e.hash;
        if new { self.core.rescued(&key(path), b); self.core.did_remove(&key(path)); } else { self.core.discard(&key(path)); }
        self.disk.settle()?;
        self.save(true)?;
        if new { self.apply()?; } // somebody saved it in that very moment: back it comes at once, before anybody can think that nobody has it
        Ok((!new).then_some(n))
    }
    /// An earlier version counts again, as if a person had just saved it. `apply` puts it in place.
    pub fn bring_back(&mut self, id: Id, path: &str, body: Body) -> Res<()> { self.core.bring_back(id, path, body, None, false); self.save(true) }
    /// Which of these files still lie as the step left them, or are still deleted: only those can be put back. A deleted file that has
    /// been written anew since, or of which another version is still there, stays as it is: nothing newer is ever written over.
    pub fn as_left(&self, steps: &[&Step]) -> Vec<bool> {
        let mut now: BTreeMap<Id, Vec<Item>> = BTreeMap::new();
        let which: BTreeSet<Id> = steps.iter().map(|s| s.id).collect();
        for i in self.core.view().0.into_values() { if which.contains(&i.id) { now.entry(i.id).or_default().push(i); } }
        steps.iter().map(|s| {
            let all = now.get(&s.id).map_or(&[][..], |v| v);
            match (&s.now, &s.was) { (Some(n), w) => { let same = |i: &Item| if w.as_ref().is_some_and(|w| key(&w.path) == key(&n.path) && w.path != n.path && (w.hash == n.hash || self.core.flaw.is(95))) { i.path == n.path } else { key(&i.path) == key(&n.path) }; all.iter().any(|i| i.hash == n.hash && same(i)) } (None, Some(w)) => if s.left || self.core.flaw.is(63) { !all.iter().any(|i| i.hash == w.hash) } else { all.is_empty() }, _ => false }
        }).collect()
    }
    /// Undoes these steps, on all devices: each file becomes again what it was before. What was changed since stays as it is, and what goes
    /// now goes to history. Returns for each whether it is put back. `n` is the entry that this undoes.
    pub fn put_back(&mut self, steps: &[&Step], n: u64) -> Res<Vec<bool>> {
        let ok = self.as_left(steps);
        let view = self.core.view().0;
        let (mut from, mut to) = (vec![], vec![]);
        for (s, _) in steps.iter().zip(&ok).filter(|x| *x.1) {
            let known = s.now.as_ref().and_then(|n| self.core.as_listed(s.id, &n.path, &n.hash, &view));
            match (&s.was, &s.now) {
                (None, Some(_)) => if let Some(e) = known { self.core.unmake(e); },
                (Some(w), n) => {
                    let new = n.as_ref().is_none_or(|n| n.hash != w.hash);
                    if new { self.core.bring_back(s.id, n.as_ref().map_or(&w.path, |n| &n.path), Body { hash: w.hash, size: w.size, mtime: w.mtime, by: self.core.me }, known, s.left && n.is_none() && view.values().any(|i| i.id == s.id)); }
                    if let Some(n) = n.as_ref().filter(|n| n.path != w.path) { self.core.name_back(s.id, &n.path, &w.path, w.hash); from.push(n.path.clone()); to.push(w.path.clone()); }
                }
                _ => continue,
            }
            self.watch.put_back(s, n);
        }
        // a folder that got its new name with them, or was made for them, does not stay behind empty
        if !self.core.flaw.is(85) { self.core.emptied(&from, &to); }
        self.save(true)?;
        Ok(ok)
    }
    /// This file is damaged, and the person wants the good one: what lies there goes to history, and the known version comes back, from
    /// here or from another device. False if there is no known version.
    pub fn repair(&mut self, path: &str) -> Res<bool> {
        let k = key(path);
        let Some(s) = self.disk.stat(path)? else { return Ok(false) };
        let known = self.core.index.get(&k).cloned();
        // if the good one is asked about, this is the answer for it
        let asked: BTreeSet<(String, Id)> = self.core.asked.files.iter().filter(|a| a.0.0 == k && a.1.main).map(|a| a.0.clone()).collect();
        if known.is_none() && !asked.is_empty() { self.core.answer(&asked, &|_| true); }
        let e = match known { Some(e) => e, None => { let Some(i) = self.core.view().0.remove(&k) else { return Ok(false) }; Entry { id: i.id, path: path.into(), hash: [0; 32], size: s.size, mtime: s.mtime, dots: vec![], place: vec![], main: true, stat: Stat { size: !s.size, ..s } } } };
        // first it is said that the good one is missing: from then on nothing here can be taken for a deletion
        self.core.lost(&k);
        self.save(true)?;
        self.next += 1;
        let n = self.next;
        if self.disk.remove(n, &e)?.is_none() { return Ok(false); }
        self.disk.settle()?;
        self.save(true)?;
        Ok(true)
    }
    /// Both versions stay, each as a file of its own.
    pub fn both(&mut self, path: &str) -> Res<()> { self.core.part(&key(path)); self.save(true) }

    /// Does everything that can be done now.
    pub fn apply(&mut self) -> Res<Applied> {
        let mut a = Applied::default();
        let mut known = false;
        if !self.disk.there()? { a.away = true; return Ok(a); }
        for _ in 0..1000 {
            let begun = Instant::now();
            let mut ops = vec![];
            a.waiting.clear();
            a.wanted.clear();
            if self.core.joining || self.core.again { a.look = true; break; } // nothing is put into a folder whose own files are not known yet
            self.take_back();
            self.core.found_here();
            self.core.step_aside();
            let off = self.hands_off();
            let mut at_hand: Option<std::collections::HashMap<Hash, String>> = None;
            let mut stays: BTreeSet<String> = BTreeSet::new();
            for op in self.core.plan() {
                let at = match &op { Op::Create { item } | Op::Swap { item, .. } => key(&item.path), Op::Remove { key } | Op::Time { key, .. } | Op::Rename { from: key, .. } | Op::Known { key, .. } => key.clone(), _ => String::new() };
                if off.contains(&at) { a.look = true; continue; }
                // something damaged lies there, and a person is asked about it
                if self.odd_over(&at) || matches!(&op, Op::Rename { to, .. } | Op::Mkdir { path: to } if self.odd_over(&key(to))) { stays.insert(at); continue; }
                // or in a folder whose name a file is to get
                if matches!(&op, Op::Create { item: Item { path: to, .. } } | Op::Rename { to, .. } if self.odd_in(&key(to))) { stays.insert(at); continue; }
                if let Op::Known { key, item } = &op {
                    let really = self.core.index.get(key).is_some_and(|e| matches!(self.disk.stat(&e.path), Ok(Some(s)) if s.untouched(&e.stat)));
                    if really || self.core.flaw.is(30) { self.core.did_know(key, item); known = true; } else { a.look = true; }
                    continue;
                }
                if let Op::Create { item } | Op::Swap { item, .. } = &op { let at = at_hand.get_or_insert_with(|| self.core.index.values().map(|e| (e.hash, e.path.clone())).collect()).get(&item.hash).cloned();
                    if !self.disk.have(item, at.as_deref())? { if a.waiting.insert(item.hash) { a.wanted.push(item.clone()); } continue; } }
                ops.push(op);
            }
            // and what stays for that reason keeps its folder, so no file can get the name of that one either
            if !stays.is_empty() && !self.core.flaw.is(98) { ops.retain(|o| !matches!(o, Op::Create { item: Item { path: to, .. } } | Op::Rename { to, .. } if { let b = format!("{}/", key(to)); stays.range(b.clone()..).next().is_some_and(|s| s.starts_with(&b)) })); }
            // what people wait for comes first if there is much to do: changed files, and new ones whose place is free, the newest first
            if ops.len() > self.portion.0 && !self.core.flaw.is(50) {
                let free = |p: &str| { let k = key(p); !self.core.index.contains_key(&k) && !self.core.dirs.contains_key(&k) && k.rfind('/').is_none_or(|i| self.core.dirs.contains_key(&k[..i])) };
                let rank = |o: &Op| match o { Op::Swap { item, .. } => (0, -(item.mtime as i128)), Op::Create { item } if free(&item.path) => (0, -(item.mtime as i128)), _ => (1, 0) };
                ops.sort_by_cached_key(rank);
            }
            let (thought, mut done, mut left) = (Instant::now(), 0, ops.len());
            for part in ops.chunks(self.portion.0) {
                done += self.batch(part, &mut a.look)?;
                left -= part.len();
                let long = self.portion.1;
                if left > 0 && done > 0 && (long.is_zero() || thought.elapsed() > long.max(thought - begun)) { (a.more, a.left) = (true, left); break; }
            }
            a.done += done;
            if a.more { break; }
            if done > 0 { continue; }
            a.undone = ops.iter().filter_map(|o| match o { Op::Create { item } | Op::Swap { item, .. } => Some(item.path.clone()), Op::Mkdir { path } => Some(path.clone()), Op::Rename { to, .. } if !self.core.flaw.is(101) => Some(to.clone()), _ => None }).collect();
            // nothing moves: a file stands where another belongs, or has to take the name of the folder it lies in. Its
            // contents go to history and come back at their own place.
            let stuck = ops.iter().find_map(|o| {
                let (to, from) = match o { Op::Create { item } => (key(&item.path), None), Op::Rename { from, to, .. } if key(to) != *from => (key(to), Some(from)), Op::Mkdir { path } => (key(path), None), _ => return None };
                if self.core.index.contains_key(&to) { Some(to) } else if self.core.dirs.contains_key(&to) { from.cloned() } else { None }
            });
            let Some(k) = stuck else { break };
            if self.batch(&[Op::Remove { key: k }], &mut a.look)? == 0 { break; }
        }
        // that news about a file holds for the one here must outlast a power cut: else a deletion here would seem not to know of it
        self.save(known && !self.core.flaw.is(33))?;
        Ok(a)
    }
    fn batch(&mut self, ops: &[Op], look: &mut bool) -> Res<usize> {
        let plans: Vec<(u64, Op)> = ops.iter().filter(|o| !matches!(o, Op::Rmdir { .. })).map(|o| { self.next += 1; (self.next, o.clone()) }).collect();
        for o in ops { if let Op::Rmdir { key } = o { self.core.did_rmdir(key, false); } }
        let flaw = self.core.flaw;
        if !plans.is_empty() { self.core.count += flaw.is(12) as u64; let all: Vec<_> = self.open.iter().chain(&plans).cloned().collect(); self.write(if flaw.is(11) { &[] } else { &all }, !flaw.is(12))?; }
        let mut done = 0;
        let mut n = plans.iter().map(|p| p.0);
        for o in ops { let n = if matches!(o, Op::Rmdir { .. }) { 0 } else { n.next().unwrap_or(0) }; done += self.act(n, o, look)? as usize; }
        if done > 0 && !self.core.flaw.is(13) { self.disk.settle()?; }
        if !plans.is_empty() || done > 0 { self.save(false)?; }
        Ok(done)
    }
    fn act(&mut self, n: u64, op: &Op, look: &mut bool) -> Res<bool> {
        let careless = self.core.flaw.is(14);
        match op {
            Op::Rename { from, to, place } => {
                let Some(e) = self.core.index.get(from).cloned() else { return Ok(false) };
                if key(to) != *from && self.core.index.contains_key(&key(to)) { return Ok(false); }
                let Some(before) = self.disk.stat(&e.path)? else { *look = true; return Ok(false) };
                let Some(s) = self.disk.rename(&e.path, to)? else { *look = true; return Ok(false) };
                // if it was changed meanwhile, also between the look and the rename, the old numbers stay, so that the next look notices
                self.core.did_rename(from, to, place, if before.untouched(&e.stat) && ((s.size, s.mtime) == (e.stat.size, e.stat.mtime) || self.core.flaw.is(31)) { s } else { e.stat });
            }
            Op::Create { item } => {
                if self.core.index.contains_key(&key(&item.path)) { return Ok(false); }
                let Some(s) = self.disk.create(item)? else { *look = true; return Ok(false) };
                self.core.did_put(item, s);
                self.see(&item.path, item.hash)?;
            }
            Op::Swap { key: k, item } => {
                let Some(e) = self.core.index.get(k).cloned() else { return Ok(false) };
                if !self.disk.stat(&e.path)?.is_some_and(|s| s.untouched(&e.stat)) && !careless { *look = true; return Ok(false); }
                let Some((s, old)) = self.disk.swap(n, item, &e)? else { *look = true; return Ok(false) };
                if old.hash != e.hash && !self.core.flaw.is(28) { self.core.rescued(k, old); }
                match s { Some(s) => { self.core.did_put(item, s); self.see(&item.path, item.hash)?; } None => { self.core.did_remove(k); *look = true; } }
            }
            Op::Remove { key: k } => {
                let Some(e) = self.core.index.get(k).cloned() else { return Ok(false) };
                if !self.disk.stat(&e.path)?.is_some_and(|s| s.untouched(&e.stat)) && !careless { *look = true; return Ok(false); }
                let Some(old) = self.disk.remove(n, &e)? else { *look = true; return Ok(false) };
                if old.hash != e.hash && !self.core.flaw.is(28) { self.core.rescued(k, old); }
                self.core.did_remove(k);
            }
            Op::Time { key: k, mtime } => {
                let Some(e) = self.core.index.get(k).cloned() else { return Ok(false) };
                if !self.disk.stat(&e.path)?.is_some_and(|s| s.untouched(&e.stat)) { *look = true; return Ok(false); }
                let Some(s) = self.disk.set_time(&e.path, *mtime, &e.stat)? else { *look = true; return Ok(false) };
                self.core.did_time(k, *mtime, s);
            }
            Op::Mkdir { path } => {
                if self.core.index.contains_key(&key(path)) || !self.disk.mkdir(path)? { return Ok(false); }
                self.core.did_mkdir(path);
            }
            Op::Rmdir { key: k } => {
                let Some(p) = self.core.dirs.get(k).map(|d| d.0.clone()) else { return Ok(false) };
                if !self.disk.rmdir(&p)? { return Ok(false); }
                self.core.did_rmdir(k, true);
            }
            Op::Known { .. } => return Ok(false), // see `apply`
        }
        Ok(true)
    }
}
