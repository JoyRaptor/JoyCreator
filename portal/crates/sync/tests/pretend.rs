//! A pretend world: several devices with pretend disks, careless people, crashes, power cuts, old backups, copied computers and
//! wrong clocks, all driven by one number so that any failure can be played again. The engine code is the real one.
//!
//! Judged by a book-keeper who knows only what people did: which contents they wrote, replaced and deleted.
//!   CASES=100000 SEED=1 FLAW=0 cargo test --test pretend -- --nocapture
//! TIGHT=1: few names and short stories, so that rare tangles come often. WILD=1: people also give up wrongly, choose between
//! versions and bring things back from history. In the test `questions` what is missing is often asked about first, and answered later,
//! or only at the very end: some of it is to be kept and the rest goes.
use joyportal_sync::core::*;
use joyportal_sync::diary::{Diary, Noted, Notes, Step, Trace, What};
use joyportal_sync::engine::*;
use std::cell::RefCell;
use std::collections::{BTreeMap, BTreeSet};
use std::rc::Rc;
use std::time::Duration;

struct Rng(u64);
impl Rng {
    fn next(&mut self) -> u64 {
        self.0 = self.0.wrapping_add(0x9E3779B97F4A7C15);
        let mut z = self.0;
        z = (z ^ (z >> 30)).wrapping_mul(0xBF58476D1CE4E5B9);
        z = (z ^ (z >> 27)).wrapping_mul(0x94D049BB133111EB);
        z ^ (z >> 31)
    }
    fn below(&mut self, n: usize) -> usize { (self.next() % n.max(1) as u64) as usize }
    fn chance(&mut self, per_mille: u32) -> bool { self.next() % 1000 < per_mille as u64 }
}

/// The number a made-up world starts from. Worlds with neighbouring numbers must not start at neighbouring places of the same row of random
/// numbers: then one would be the other, one throw later. So the number is thrown through the dice twice, with something else in between.
fn apart(n: u64) -> u64 { let a = Rng(n ^ 0x5851F42D4C957F2D).next(); Rng(a.rotate_left(23) ^ 0x2545F4914F6CDD1D).next() }

/// What people did. Contents are just numbers here.
#[derive(Default)]
struct Book { next: u64, written: BTreeSet<u64>, replaced: BTreeSet<u64>, deleted: Bag, twice: BTreeSet<u64>, said: Vec<String>, clock: i64 }
/// Deleted how often: whoever takes one deletion back does not take back another one.
#[derive(Default)]
struct Bag(BTreeMap<u64, u32>);
impl Bag {
    fn insert(&mut self, w: u64) { *self.0.entry(w).or_default() += 1; }
    fn extend(&mut self, all: impl Iterator<Item = u64>) { for w in all { self.insert(w); } }
    fn contains(&self, w: &u64) -> bool { self.0.get(w).is_some_and(|n| *n > 0) }
    fn less(&mut self, w: u64) { if let Some(n) = self.0.get_mut(&w) { *n = n.saturating_sub(1); } }
}
#[derive(Clone, Debug, PartialEq)]
struct Node { ino: u64, what: u64, mtime: i64 }
#[derive(Clone, Default, Debug)]
struct Fs { files: BTreeMap<String, (String, Node)>, dirs: BTreeMap<String, String>, taken: BTreeMap<u64, Node>, staged: BTreeSet<u64>, /** What the engine took away or renamed: where it lay, what it was, where to, and whether it had lain there longer than a moment. */ did: Vec<(String, u64, Option<String>, bool)>, /** Where it did anything to a file that lay there. */ touched: BTreeSet<String>, /** The names that a person gave to a file, by key. */ folk: BTreeSet<String> }
#[derive(Clone)]
struct World {
    /** Old names of cut-off renames that nobody can tell anything about. */ unsure: BTreeSet<String>,
    name: usize, fs: Fs, undo: Vec<Fs>, saved: (Core, Vec<(u64, Op)>), durable: (Core, Vec<(u64, Op)>), mirror: Core,
    /// What this device wrote down about what happened.
    /** The list of what happened, page by page, how much of it was looked through, and how short it was since because of crashes. */ pages: Vec<(u64, Vec<Step>, Notes)>, /** What it says that the engine did itself, by page. */ traces: Vec<(u64, Vec<Trace>)>, looked: usize, low: usize, known: Noted,
    rng: Rc<RefCell<Rng>>, book: Rc<RefCell<Book>>, crash: u32, race: u32, busy: u32, gap: bool, numbers: bool, reuse: bool, coarse: bool, drift: i64, inos: u64, vacated: BTreeMap<String, u64>, tight: bool, quiet: bool, tally: u64, away: bool, dark: Option<String>, late: Vec<(u64, Id, String, Hash)>, late_saved: Vec<(u64, Id, String, Hash)>, late_durable: Vec<(u64, Id, String, Hash)>,
}
/// Contents that are damaged.
const ODD: u64 = 1 << 60;
fn hash(what: u64) -> Hash { let mut h = [0; 32]; h[..8].copy_from_slice(&what.to_be_bytes()); h }
fn what(h: &Hash) -> u64 { u64::from_be_bytes(h[..8].try_into().unwrap()) }
fn up(p: &str) -> Option<String> { p.rfind('/').map(|i| p[..i].to_string()) }

impl World {
    fn tick(&mut self) -> Res<()> { if self.away { Err(Stop("unplugged".into())) } else if !self.quiet && self.rng.borrow_mut().chance(self.crash) { Err(Stop("pretend crash".into())) } else { Ok(()) } }
    fn before(&mut self) { self.undo.push(self.fs.clone()); }
    fn say(&self, s: String) { self.book.borrow_mut().said.push(format!("D{} {s}", self.name)); }
    fn node_stat(&self, n: &Node) -> Stat { Stat { ino: if self.numbers { n.ino } else { 0 }, size: n.what % 7, mtime: n.mtime, changed: 0 } }
    fn time(&self, t: i64) -> i64 { if self.coarse { t / 2_000_000_000 * 2_000_000_000 } else { t } }
    fn now(&mut self) -> i64 { let mut b = self.book.borrow_mut(); b.clock += 2; (b.clock + self.drift) * 1_000_000_000 + 7_000_000 }
    fn free(&self, p: &str) -> bool { let k = key(p); !self.fs.files.contains_key(&k) && !self.fs.dirs.contains_key(&k) && up(p).is_none_or(|u| self.fs.dirs.contains_key(&key(&u))) }
    fn did(&mut self, p: &str, what: u64, to: Option<String>) { let long = self.saved.0.index.contains_key(&key(p)); self.fs.did.push((p.into(), what, to, long)); self.fs.touched.insert(key(p)); }
    /// Something lies there again: what went from there before is not missing any more.
    fn filled(&mut self, p: &str) { self.fs.did.retain(|d| key(&d.0) != key(p)); }
    /// Android: the lowest number that nothing has just now.
    fn ino(&mut self) -> u64 { if self.reuse { let used: BTreeSet<u64> = self.fs.files.values().map(|f| f.1.ino).chain(self.fs.taken.values().map(|n| n.ino)).collect(); return (1..).find(|i| !used.contains(i)).unwrap(); } self.inos += 1; self.inos }
    fn fresh(&mut self) -> u64 { let mut b = self.book.borrow_mut(); b.next += 1; let t = b.next; b.written.insert(t); t }

    // ---------- people ----------
    fn person_edits(&mut self, k: &str, replace: bool) {
        let (t, now) = (self.fresh(), self.now());
        let (now, i) = (self.time(now), self.ino());
        let Some((p, n)) = self.fs.files.get_mut(k) else { return };
        let old = n.what;
        *n = Node { ino: if replace { i } else { n.ino }, what: t, mtime: now };
        let p = p.clone();
        self.book.borrow_mut().replaced.insert(old);
        self.say(format!("edits {p}: {old} -> {t}{}", if replace { " (new file number)" } else { "" }));
        self.undo.clear();
    }
    /// The engine never saw what was last in this file: for it, the version before was deleted, and a rename elsewhere beats that.
    fn unknown(&self, k: &str) { let i = &self.saved.0.index; if let Some(e) = i.get(k) { for o in i.values().filter(|o| o.id == e.id) { self.book.borrow_mut().twice.insert(what(&o.hash)); } } }
    fn person_puts(&mut self, p: &str, n: Node) {
        // soon after the question it counts as a new version of the old file, later as a file of its own
        if self.saved.0.young.is_none() && !self.saved.0.gives { let k = key(p); for (a, e) in &self.saved.0.asked.files { if a.0 == k { for _ in 0..9 { self.book.borrow_mut().deleted.insert(what(&e.hash)); } } } }
        if let Some(t) = self.vacated.get(&key(p)) { self.book.borrow_mut().twice.insert(*t); }
        self.fs.files.insert(key(p), (p.into(), n));
    }
    fn person(&mut self) {
        let mut r = self.rng.borrow_mut();
        let names: &[&str] = if self.tight { &["a.md", "A.md", "b.md", "x/a.md", "a (from D1).md", "a (from D2).md"] } else { &["a.md", "b.md", "A.md", "c", "d.md", "x/a.md", "x/b.md", "y/a.md", "X/c.md", "x/y/a.md", "y/B.md", "a.md/z.md", "c/q", "x", "a (2).md", "a (from D1).md"] };
        let p = names[r.below(names.len())].to_string();
        let here: Vec<String> = self.fs.files.keys().cloned().collect();
        let k = if here.is_empty() { String::new() } else { here[r.below(here.len())].clone() };
        let (act, q) = (r.below(100), r.below(4));
        drop(r);
        self.undo.clear();
        let mkdirs = |w: &mut World, p: &str| -> bool {
            let mut parts = vec![]; let mut u = up(p);
            while let Some(x) = u { if w.fs.files.contains_key(&key(&x)) { return false; } u = up(&x); parts.push(x); }
            for x in parts.into_iter().rev() { w.fs.dirs.entry(key(&x)).or_insert(x); }
            true
        };
        match act {
            0..30 => if self.fs.files.contains_key(&k) { self.person_edits(&k, q == 0) },
            30..52 => if !self.fs.files.contains_key(&key(&p)) && !self.fs.dirs.contains_key(&key(&p)) && mkdirs(self, &p) {
                let (t, now, i) = (self.fresh(), self.now(), self.ino());
                self.say(format!("makes {p}: {t}"));
                let m = self.time(now);
                self.person_puts(&p, Node { ino: i, what: t, mtime: m });
            },
            52..64 => if let Some((p, n)) = self.fs.files.remove(&k) { self.unknown(&k); self.say(format!("deletes {p}: {}", n.what)); self.book.borrow_mut().deleted.insert(n.what); },
            64..80 => if self.fs.files.contains_key(&k) && !self.fs.dirs.contains_key(&key(&p)) && (k == key(&p) || !p.starts_with(&format!("{k}/"))) && mkdirs(self, &p) {
                let (from, mut n) = self.fs.files.remove(&k).unwrap();
                if k != key(&p) { self.unknown(&k); if !self.saved.0.index.contains_key(&k) { self.book.borrow_mut().twice.insert(n.what); } }
                if let Some((_, o)) = self.fs.files.remove(&key(&p)) { self.unknown(&key(&p)); let mut b = self.book.borrow_mut(); b.deleted.insert(o.what); b.twice.insert(n.what); }
                self.say(format!("renames {from} to {p}: {}{}", n.what, if q == 0 { " (by copying)" } else { "" }));
                self.fs.folk.insert(key(&p));
                if q == 0 { n.ino = self.ino(); }
                if k != key(&p) { self.vacated.insert(k, n.what); }
                self.person_puts(&p, n);
            },
            80..84 => if !self.fs.files.contains_key(&key(&p)) && !self.fs.dirs.contains_key(&key(&p)) && mkdirs(self, &p) { self.say(format!("makes folder {p}")); self.fs.dirs.insert(key(&p), p); },
            84..88 => { // deletes a folder with all in it
                let ds: Vec<String> = self.fs.dirs.keys().cloned().collect();
                if ds.is_empty() { return; }
                let d = ds[self.rng.borrow_mut().below(ds.len())].clone();
                self.say(format!("deletes folder {d}"));
                let pre = format!("{d}/");
                let gone: Vec<String> = self.fs.files.keys().filter(|f| f.starts_with(&pre)).cloned().collect();
                for f in gone { let n = self.fs.files.remove(&f).unwrap().1; self.unknown(&f); self.book.borrow_mut().deleted.insert(n.what); }
                self.fs.dirs.retain(|x, _| *x != d && !x.starts_with(&pre));
            }
            88..92 => { // renames a folder
                let ds: Vec<String> = self.fs.dirs.keys().cloned().collect();
                let to = ["x", "y", "z", "x/w", "Y"][self.rng.borrow_mut().below(5)];
                if ds.is_empty() || self.fs.dirs.contains_key(&key(to)) || self.fs.files.contains_key(&key(to)) { return; }
                let d = ds[self.rng.borrow_mut().below(ds.len())].clone();
                let pre = format!("{d}/");
                if key(to).starts_with(&pre) || !mkdirs(self, to) { return; }
                self.say(format!("renames folder {d} to {to}"));
                for f in self.fs.files.keys().filter(|f| f.starts_with(&pre)).cloned().collect::<Vec<_>>() { let (p, n) = self.fs.files.remove(&f).unwrap(); self.unknown(&f); if !self.saved.0.index.contains_key(&f) { self.book.borrow_mut().twice.insert(n.what); } self.vacated.insert(f, n.what); let p = format!("{to}{}", &p[d.len()..]); self.fs.folk.insert(key(&p)); self.person_puts(&p, n); }
                for x in self.fs.dirs.keys().filter(|x| **x == d || x.starts_with(&pre)).cloned().collect::<Vec<_>>() { let p = self.fs.dirs.remove(&x).unwrap(); let p = format!("{to}{}", &p[d.len()..]); self.fs.dirs.insert(key(&p), p); }
            }
            92..95 => { let now = self.now(); let now = self.time(now); if let Some((p, n)) = self.fs.files.get_mut(&k) { n.mtime = now; let p = p.clone(); self.say(format!("touches {p}")); } }
            95..98 => if self.fs.files.contains_key(&k) && self.free(&p) { // copies
                let mut n = self.fs.files[&k].1.clone();
                n.ino = self.ino();
                self.say(format!("copies {k} to {p}: {}", n.what));
                self.book.borrow_mut().twice.insert(n.what);
                self.person_puts(&p, n);
            },
            _ => if self.fs.files.contains_key(&k) && self.fs.files.contains_key(&key(&p)) && k != key(&p) { // swaps two files
                let (a, b) = (self.fs.files[&k].1.clone(), self.fs.files[&key(&p)].1.clone());
                self.say(format!("swaps {k} and {p}"));
                let mut bk = self.book.borrow_mut(); bk.twice.insert(a.what); bk.twice.insert(b.what); drop(bk);
                self.fs.files.get_mut(&k).unwrap().1 = b;
                self.fs.files.get_mut(&key(&p)).unwrap().1 = a;
            },
        }
    }
    fn race(&mut self, p: &str) { let k = key(p); if !self.quiet && self.fs.files.contains_key(&k) && self.rng.borrow_mut().chance(self.race) { self.say("AT THAT VERY MOMENT".into()); self.person_edits(&k, false); } }
    /// Somebody saves it between two steps of the engine that nothing separates but a few millionths of a second.
    /// Rare, or with five devices new versions would breed faster than they can be handed on.
    fn at_once(&mut self, p: &str) { if self.race > 0 { let r = std::mem::replace(&mut self.race, 15); self.race(p); self.race = r; self.undo.clear(); } }
    fn body(&self, n: &Node) -> Body { Body { hash: hash(n.what), size: n.what % 7, mtime: n.mtime, by: self.saved.0.me } }
    fn place(&mut self, i: &Item) -> Stat {
        let n = Node { ino: self.ino(), what: what(&i.hash), mtime: self.time(i.mtime) };
        let s = self.node_stat(&n);
        self.fs.files.insert(key(&i.path), (i.path.clone(), n));
        self.filled(&i.path);
        self.fs.staged.remove(&what(&i.hash));
        s
    }
    /// A file that was just on its way through history when the notebook got lost stays in history, where it can be found.
    fn only_in_history(&self) { let here: BTreeSet<u64> = self.fs.files.values().map(|f| f.1.what).collect(); for n in self.fs.taken.values() { if !here.contains(&n.what) { self.book.borrow_mut().deleted.insert(n.what); } } }
    /// A program that has the file open writes on after the engine took it away.
    fn writes_on(&mut self, n: u64, e: &Entry) {
        if self.quiet || !self.rng.borrow_mut().chance(self.race) { return; }
        let (t, now) = (self.fresh(), self.now());
        let now = self.time(now);
        let Some(x) = self.fs.taken.get_mut(&n) else { return };
        let old = std::mem::replace(&mut x.what, t);
        x.mtime = now;
        self.book.borrow_mut().replaced.insert(old);
        self.book.borrow_mut().twice.insert(old); // if a crash follows, the newer one may lie beside it
        self.undo.clear();
        self.say(format!("A PROGRAM WRITES ON into {}: {old} -> {t}", e.path));
    }
}
impl World { fn holds(&self, h: &Hash) -> bool { let w = what(h); self.fs.staged.contains(&w) || self.fs.taken.values().any(|n| n.what == w) || self.fs.files.values().any(|f| f.1.what == w) } }
impl Disk for World {
    fn note(&mut self, page: u64, steps: &[Step], traces: &[Trace], n: Notes) -> Res<()> { self.tick()?; if std::env::var_os("ONLY").is_some() { self.say(format!("   page {page}: {} steps, away {:?}", steps.len(), n.away.iter().map(|a| a.1.iter().map(|x| what(&x.0.hash)).collect::<Vec<_>>()).collect::<Vec<_>>())); } if std::env::var_os("ONLY").is_some() { for t in traces { self.say(format!("     wrote: {} -> {:?}", t.path, t.to)); } for t in steps { self.say(format!("     step: {:?} -> {:?}", t.was.as_ref().map(|s| (&s.path, what(&s.hash))), t.now.as_ref().map(|s| (&s.path, what(&s.hash))))); } } self.pages.push((page, steps.to_vec(), n.clone())); self.traces.push((page, traces.to_vec())); self.known.take(n); Ok(()) }
    fn noted(&mut self, pages: u64) -> Noted {
        if std::env::var_os("ONLY").is_some() { self.say(format!("   opened with {pages} pages of {:?}", self.pages.last().map(|p| p.0))); }
        if !self.saved.0.flaw.is(86) { self.pages.retain(|p| p.0 <= pages); }
        if self.saved.0.flaw.is(108) { self.traces.retain(|p| p.0 <= pages); }
        self.low = self.low.min(self.pages.len());
        self.known = Noted::default();
        for p in &self.pages { self.known.take(p.2.clone()); }
        self.known.clone()
    }
    fn reuses(&self) -> bool { self.reuse }
    fn there(&mut self) -> Res<bool> { Ok(!self.away) }
    fn list(&mut self) -> Res<Listing> {
        self.vacated.clear();
        let dark: Vec<String> = self.dark.iter().filter(|_| !self.quiet).cloned().collect();
        let sees = |k: &String| !dark.iter().any(|d| k == d || k.starts_with(&format!("{d}/")));
        Ok(Listing { files: self.fs.files.iter().filter(|f| sees(f.0)).map(|(_, (p, n))| (p.clone(), self.node_stat(n))).collect(), dirs: self.fs.dirs.iter().filter(|f| sees(f.0)).map(|f| f.1.clone()).collect(), dark, ..Listing::default() })
    }
    fn list_at(&mut self, paths: &[String]) -> Res<Listing> {
        let l = self.list()?;
        let at: Vec<String> = paths.iter().map(|p| key(p)).collect();
        let sees = |p: &String| at.iter().any(|a| key(p) == *a || key(p).starts_with(&format!("{a}/")));
        Ok(Listing { files: l.files.into_iter().filter(|f| sees(&f.0)).collect(), dirs: l.dirs, dark: l.dark, ..Listing::default() })
    }
    fn late(&mut self) -> Res<Vec<(Id, String, Hash, Body)>> {
        let mut out = vec![];
        for (n, id, p, h) in &mut self.late { if let Some(x) = self.fs.taken.get(n) { if hash(x.what) != *h { let new = hash(x.what); out.push((*id, p.clone(), *h, Body { hash: new, size: x.what % 7, mtime: x.mtime, by: 0 })); *h = new; } } }
        Ok(out)
    }
    fn read(&mut self, p: &str) -> Res<Option<(Body, Stat)>> {
        self.tick()?;
        if !self.quiet && self.rng.borrow_mut().chance(self.busy) { return Ok(None); }
        Ok(self.fs.files.get(&key(p)).map(|(_, n)| (self.body(n), self.node_stat(n))))
    }
    fn stat(&mut self, p: &str) -> Res<Option<Stat>> { Ok(self.fs.files.get(&key(p)).map(|(_, n)| self.node_stat(n))) }
    fn fits(&mut self, p: &str, _: &str) -> Res<bool> { Ok(self.fs.files.get(&key(p)).is_none_or(|f| f.1.what & ODD == 0)) }
    fn spelled(&mut self, p: &str) -> Res<Option<String>> { Ok(self.fs.files.get(&key(p)).map(|f| f.0.rsplit('/').next().unwrap().to_string())) }
    fn have(&mut self, i: &Item, at: Option<&str>) -> Res<bool> {
        let w = what(&i.hash);
        let ok = self.fs.staged.contains(&w) || self.fs.taken.values().any(|n| n.what == w) || at.is_some_and(|p| self.fs.files.get(&key(p)).is_some_and(|f| f.1.what == w));
        if ok { self.fs.staged.insert(w); for u in &mut self.undo { u.staged.insert(w); } }
        Ok(ok)
    }
    fn create(&mut self, i: &Item) -> Res<Option<Stat>> {
        self.tick()?;
        if !self.free(&i.path) || !self.fs.staged.contains(&what(&i.hash)) { return Ok(None); }
        self.before();
        let s = self.place(i);
        self.say(format!("ENGINE puts {}: {}", i.path, what(&i.hash)));
        self.at_once(&i.path);
        self.tick()?;
        Ok(Some(s))
    }
    fn swap(&mut self, n: u64, i: &Item, e: &Entry) -> Res<Option<(Option<Stat>, Body)>> {
        let old = &e.path;
        self.tick()?;
        if !self.fs.staged.contains(&what(&i.hash)) { return Ok(None); }
        self.race(old);
        let Some((_, o)) = self.fs.files.get(&key(old)).cloned() else { return Ok(None) };
        self.before();
        self.fs.taken.insert(n, o.clone());
        self.did(old, o.what, None);
        if self.gap { self.fs.files.remove(&key(old)); self.tick()?; self.before(); }
        if self.gap && !self.quiet && self.rng.borrow_mut().chance(self.race) { // somebody saves a new file in the gap
            let (t, now, ino) = (self.fresh(), self.now(), self.ino());
            let m = self.time(now);
            self.fs.files.insert(key(old), (old.clone(), Node { ino, what: t, mtime: m }));
            self.filled(old); // from here on it is that person's file: who takes that one away is what counts
            { let mut b = self.book.borrow_mut(); b.replaced.insert(o.what); b.twice.insert(o.what); }
            self.undo.clear();
            self.say(format!("SOMEBODY SAVES {old} IN THE GAP: {} -> {t}", o.what));
            self.late.push((n, e.id, e.path.clone(), hash(o.what)));
            self.tick()?;
            return Ok(Some((None, self.body(&o))));
        }
        let s = self.place(i);
        self.say(format!("ENGINE swaps {}: {} -> {}", i.path, o.what, what(&i.hash)));
        self.late.push((n, e.id, e.path.clone(), hash(o.what)));
        self.writes_on(n, e);
        self.at_once(&i.path);
        self.tick()?;
        Ok(Some((Some(s), self.body(&o))))
    }
    fn remove(&mut self, n: u64, e: &Entry) -> Res<Option<Body>> {
        let p = &e.path;
        self.tick()?;
        self.race(p);
        self.before();
        let Some((_, o)) = self.fs.files.remove(&key(p)) else { return Ok(None) };
        self.say(format!("ENGINE takes away {p}: {}", o.what));
        self.fs.taken.insert(n, o.clone());
        self.did(p, o.what, None);
        self.late.push((n, e.id, e.path.clone(), hash(o.what)));
        self.writes_on(n, e);
        self.tick()?;
        Ok(Some(self.body(&o)))
    }
    fn taken(&mut self, n: u64, _whose: &Entry) -> Res<Taken> { let Some(n) = self.fs.taken.get(&n) else { return Ok(Taken::No) }; Ok(if !self.quiet && self.rng.borrow_mut().chance(self.busy) { Taken::Busy } else { Taken::Yes(self.body(n)) }) }
    fn rename(&mut self, a: &str, b: &str) -> Res<Option<Stat>> {
        self.tick()?;
        if key(a) != key(b) && !self.free(b) { return Ok(None); }
        self.before();
        self.at_once(a);
        let Some((_, n)) = self.fs.files.remove(&key(a)) else { return Ok(None) };
        let s = self.node_stat(&n);
        self.did(a, n.what, Some(b.into()));
        self.filled(b);
        self.fs.files.insert(key(b), (b.into(), n));
        self.say(format!("ENGINE renames {a} to {b}"));
        self.tick()?;
        Ok(Some(s))
    }
    fn set_time(&mut self, p: &str, m: i64, known: &Stat) -> Res<Option<Stat>> {
        self.at_once(p);
        self.before();
        let m = self.time(m);
        if !self.fs.files.get(&key(p)).is_some_and(|f| self.node_stat(&f.1) == *known) { return Ok(None); }
        let Some((_, n)) = self.fs.files.get_mut(&key(p)) else { return Ok(None) };
        n.mtime = m;
        let n = n.clone();
        self.tick()?;
        Ok(Some(self.node_stat(&n)))
    }
    fn mkdir(&mut self, p: &str) -> Res<bool> {
        if self.fs.dirs.contains_key(&key(p)) { return Ok(true); }
        if !self.free(p) { return Ok(false); }
        self.before();
        self.fs.dirs.insert(key(p), p.into());
        self.tick()?;
        Ok(true)
    }
    fn rmdir(&mut self, p: &str) -> Res<bool> {
        let pre = format!("{}/", key(p));
        if self.fs.files.keys().chain(self.fs.dirs.keys()).any(|f| f.starts_with(&pre)) { return Ok(false); }
        self.before();
        self.fs.dirs.remove(&key(p));
        self.tick()?;
        Ok(true)
    }
    fn settle(&mut self) -> Res<()> { self.tick()?; self.undo.clear(); Ok(()) }
    fn tally(&mut self) -> Res<u64> { Ok(self.tally) }
    fn save(&mut self, core: &mut Core, plans: &[(u64, Op)], flush: bool) -> Res<()> {
        self.tick()?;
        // only what is marked as new is written; that must be all of it
        for id in std::mem::take(&mut core.new_recs) { self.mirror.recs.insert(id, core.recs[&id].clone()); }
        for k in std::mem::take(&mut core.new_index) { match core.index.get(&k) { Some(e) => self.mirror.index.insert(k, e.clone()), None => self.mirror.index.remove(&k) }; }
        if std::mem::take(&mut core.new_asked) { self.mirror.asked = core.asked.clone(); }
        self.mirror.odd = core.odd.clone();
        self.mirror.strange.extend(std::mem::take(&mut core.new_strange));
        assert!(self.mirror.strange == core.strange, "contents that do not fit were not marked");
        assert!(self.mirror.recs == core.recs && self.mirror.index == core.index && self.mirror.asked == core.asked, "a change was not marked");
        self.saved = (core.clone(), plans.to_vec());
        self.late_saved = self.late.clone();
        if flush { self.late_durable = self.late.clone(); self.durable = self.saved.clone(); self.tick()?; self.tally = core.count; }
        self.tick()
    }
}

struct Dev { eng: Option<Engine<World>>, w: Option<World> }
struct Case { devs: Vec<Dev>, rng: Rc<RefCell<Rng>>, book: Rc<RefCell<Book>>, flaw: Flaw, lives: u64, backup: Vec<(Core, Vec<(u64, Op)>)>, last: String, whose: BTreeMap<u64, usize>, portion: (usize, Duration), open: Vec<BTreeMap<(String, Id), u64>> }
impl Case {
    /// What is asked about counts as not deleted, if another device has it in its folder.
    fn watch(&mut self) {
        if self.open.is_empty() { return; }
        while self.open.len() < self.devs.len() { let o = self.open.len(); self.open.push(self.questions(o)); }
        for d in 0..self.devs.len() {
            let now = self.questions(d);
            // a file that only stepped aside is asked about under its new name, and that is no new question
            // nor was a file deleted that only lies in a folder which cannot be read just now
            let unread = |w: &u64| self.devs[d].eng.as_ref().is_some_and(|e| e.disk.dark.as_ref().is_some_and(|p| e.disk.fs.files.iter().any(|(k, f)| f.1.what == *w && k.starts_with(&format!("{p}/")))));
            for (k, w) in &now { if !unread(w) && !self.open[d].iter().any(|o| o.0.1 == k.1 && o.1 == w) && (0..self.devs.len()).any(|o| o != d && self.devs[o].eng.as_ref().is_some_and(|e| e.disk.fs.files.values().any(|x| x.1.what == *w))) { self.book.borrow_mut().deleted.less(*w); } }
            self.open[d] = now;
        }
    }
    fn questions(&self, d: usize) -> BTreeMap<(String, Id), u64> { self.devs[d].eng.as_ref().map(|e| e.core.asked.files.iter().map(|(k, x)| (k.clone(), what(&x.hash))).collect()).unwrap_or_default() }

    /// With TOK=n: follows one file's contents through everything every device knows.
    fn track(&mut self) {
        if self.devs.iter().all(|d| d.eng.is_some()) { self.watch(); }
        let Some(t) = std::env::var("TOK").ok().and_then(|t| t.parse::<u64>().ok()) else { return };
        let mut now = String::new();
        for d in &self.devs { let Some(e) = d.eng.as_ref() else { continue }; now += &format!("\n        D{}:", e.disk.name);
            for (i, r) in &e.core.recs { if r.body.live.iter().any(|b| b.1.hash == hash(t)) || r.past.contains(&hash(t)[..8].try_into().unwrap()) { now += &format!(" [{:02x}{:02x} live {:?} place {:?}]", i[0], i[1], r.body.live.iter().map(|b| (b.0, what(&b.1.hash))).collect::<Vec<_>>(), r.place.live.iter().map(|p| match &p.1 { Place::At { path, with } => format!("{}.{} at {path} with {:?}", p.0.life % 1000, p.0.seq, with.iter().map(what).collect::<Vec<_>>()), Place::Gone { path, over } => format!("{}.{} gone {path} over {:?}", p.0.life % 1000, p.0.seq, over.iter().map(what).collect::<Vec<_>>()) }).collect::<Vec<_>>()); } }
            for x in e.core.index.values().filter(|x| x.hash == hash(t)) { now += &format!(" index {} {:02x}{:02x} {:?}", x.path, x.id[0], x.id[1], x.dots); } }
        if now != self.last { self.book.borrow_mut().said.push(format!("  ~ {now}")); self.last = now; }
    }
    fn life(&mut self) -> u64 { self.lives += 1; if self.flaw.is(20) { 1000 } else { 1000 + (self.rng.borrow_mut().next() >> 20 << 10) + self.lives } }
    /// Starts a device again, whatever it was doing.
    fn start(&mut self, d: usize, power: bool) {
        let mut w = match self.devs[d].eng.take() { Some(e) => e.disk, None => self.devs[d].w.take().unwrap() };
        if power {
            for (k, e) in &w.saved.0.asked.files { if !w.durable.0.asked.files.contains_key(k) { w.book.borrow_mut().deleted.insert(what(&e.hash)); } }
            // a question that was over, because somebody else had deleted the file or written a newer one, is there again: it is the same one, and was counted
            if let Some(open) = self.open.get_mut(d) { for (k, e) in &w.durable.0.asked.files {
                let elsewhere = |r: &joyportal_sync::core::Rec| r.place.live.iter().any(|p| p.0.life != w.saved.0.life && matches!(&p.1, Place::Gone { over, .. } if over.contains(&e.hash))) || r.past.contains(&e.hash[..8].try_into().unwrap()) && !r.body.live.iter().any(|b| b.1.hash == e.hash);
                if !w.saved.0.asked.files.contains_key(k) && w.saved.0.recs.get(&k.1).is_some_and(elsewhere) { open.insert(k.clone(), what(&e.hash)); }
            } }
            let n = w.undo.len();
            if n > 0 { let i = self.rng.borrow_mut().below(n + 1); if i < n { let (touched, folk) = (std::mem::take(&mut w.fs.touched), std::mem::take(&mut w.fs.folk)); w.fs = w.undo[i].clone(); (w.fs.touched, w.fs.folk) = (touched, folk); w.say("(the last moves on the disk are undone)".into()); } }
            w.saved = w.durable.clone();
            w.late_saved = w.late_durable.clone();
            // whatever was put in place in the last moments and changed by the person at once: nobody noted which came from which
            for (_, op) in &w.saved.1 { if let Op::Create { item } | Op::Swap { item, .. } = op { w.book.borrow_mut().twice.insert(what(&item.hash)); } }
        } else { w.durable = w.saved.clone(); w.late_durable = w.late_saved.clone(); }
        w.late = w.late_saved.clone();
        w.undo.clear();
        // A rename was cut off, the old name is gone, and another file lies under the new one. Either it was done and a person put
        // something in its place since, or a person did both: nobody can tell, so nothing has to be said of it.
        for (_, op) in &w.saved.1 { if let Op::Rename { from, to, .. } = op {
            let other = |e: &Entry| w.fs.files.get(&key(to)).is_some_and(|f| f.1.ino != e.stat.ino) && !w.fs.files.contains_key(from);
            if w.saved.0.index.get(from).is_some_and(other) { w.unsure.insert(from.clone()); }
            // the very same contents, put there by a person: whoever follows the name finds the right file
            let same = w.saved.0.index.get(from).is_some_and(|e| w.fs.files.get(&key(to)).is_some_and(|f| f.1.what == what(&e.hash)));
            if same && w.unsure.contains(from) { w.fs.folk.insert(key(to)); }
        } }
        w.say(if power { "POWER CUT, starts again".into() } else { "starts again".into() });
        for _ in 0..200 {
            let life = self.life();
            self.whose.insert(life, d);
            let (mut core, plans) = w.saved.clone();
            (core.new_recs, core.new_index, core.new_asked) = Default::default();
            core.asking = None; // the real notebook does not remember that
            w.mirror = core.clone();
            let spare = w.clone();
            match Engine::open(core, plans, w, life) { Ok(mut e) => { e.portion = self.portion; e.damage = Damage::Hold; self.devs[d].eng = Some(e); return; } Err(_) => { w = spare; } } // crashed while starting: as if nothing had been written yet
        }
        w.quiet = true;
        let (core, plans) = w.saved.clone();
        let life = self.life();
        self.devs[d].eng = Engine::open(core, plans, w, life).ok();
    }
    fn act(&mut self, d: usize, f: impl FnOnce(&mut Engine<World>) -> Res<()>) {
        self.track();
        if f(self.devs[d].eng.as_mut().unwrap()).is_err() { let p = self.rng.borrow_mut().chance(500); self.start(d, p); }
    }
    /// Whether it was told.
    fn tell(&mut self, a: usize, b: usize, part: u32) -> bool {
        let (mut recs, mut rest): (Vec<(Id, Rec)>, usize) = (vec![], 0);
        for (i, r) in &self.devs[a].eng.as_ref().unwrap().core.recs { if part == 1000 || self.rng.borrow_mut().chance(part) { recs.push((*i, r.clone())); } else if r.is_somewhere() { rest += 1; } }
        if rest > 0 { recs.retain(|r| r.1.is_somewhere()); } // what is gone is told last
        if !recs.is_empty() { let mut ok = false; self.act(a, |e| { e.told()?; ok = true; Ok(()) }); if !ok { return false; } }
        let e = self.devs[b].eng.as_mut().unwrap();
        for (i, r) in recs { e.core.merge(i, &r); }
        if part == 1000 { e.heard = true; }
        true
    }
    fn give(&mut self, a: usize, b: usize, wanted: &BTreeSet<Hash>) {
        for h in wanted { if self.devs[a].eng.as_ref().unwrap().disk.holds(h) { self.devs[b].eng.as_mut().unwrap().disk.fs.staged.insert(what(h)); } }
    }
    /// The person says which of the missing files are to be kept, and that the others go.
    fn answer(&mut self, d: usize) {
        let e = self.devs[d].eng.as_ref().unwrap();
        if e.disk.away || e.core.joining || e.core.asked.files.is_empty() { return; }
        let how = self.rng.borrow_mut().below(4);
        let files: Vec<((String, Id), u64)> = e.core.asked.files.iter().map(|(k, x)| (k.clone(), what(&x.hash))).collect();
        let keep: BTreeSet<String> = files.iter().filter(|_| how == 0 || how > 1 && self.rng.borrow_mut().below(2) == 0).map(|f| f.0.0.clone()).collect();
        e.disk.say(format!("ANSWERS: of {:?} these stay: {keep:?}", files.iter().map(|f| (&f.0.0, f.1)).collect::<Vec<_>>()));
        let mut done = false;
        let shown = files.iter().map(|f| f.0.clone()).collect();
        self.act(d, |e| { e.answer(&shown, &|k| keep.contains(k))?; done = true; Ok(()) });
        // carried out, or written down before the crash
        let now = self.questions(d);
        for (k, w) in &files { if !keep.contains(&k.0) && (done || !now.contains_key(k)) { self.book.borrow_mut().deleted.insert(*w); } }
    }
    fn quiet(&mut self, q: bool) { for d in &mut self.devs { if let Some(e) = &mut d.eng { e.disk.quiet = q; if q { e.disk.away = false; e.disk.dark = None; } } } }
    /// Everybody is connected and has time. True if all come to rest.
    fn settle(&mut self) -> bool {
        let n = self.devs.len();
        for round in 0..60 {
            let mut still = true;
            for d in 0..n {
                let mut waiting = BTreeSet::new();
                self.act(d, |e| { let l = e.scan(usize::MAX)?; let mut a = e.apply()?; let mut round = 0; while a.more { still = false; a = e.apply()?; round += 1; assert!(round < 3000, "goes round in a circle"); } still &= l.changes == 0 && a.done == 0 && a.waiting.is_empty() && !a.look && !a.more; waiting = a.waiting; Ok(()) });
                self.track();
                for o in 0..n { if o != d { self.give(o, d, &waiting); } }
                // before the news goes out: whoever gives up may say that it still has the version before
                if round > 5 { for h in &waiting { if (0..n).all(|o| !self.devs[o].eng.as_ref().unwrap().disk.holds(h)) { self.devs[d].eng.as_mut().unwrap().core.give_up(h); } } }
                for o in 0..n { if o != d { self.tell(d, o, 1000); } }
                self.track();
            }
            let g: BTreeSet<_> = self.devs.iter().map(|d| d.eng.as_ref().unwrap().core.digest()).collect();
            if still && g.len() == 1 { return true; }
        }
        false
    }
    fn tree(&self, d: usize) -> (BTreeMap<String, (String, u64)>, Vec<String>) { let f = &self.devs[d].eng.as_ref().unwrap().disk.fs; (f.files.iter().map(|(k, (p, n))| (k.clone(), (p.rsplit('/').next().unwrap().to_string(), n.what))).collect(), f.dirs.keys().cloned().collect()) }
}

fn world(seed: u64, flaw: Flaw, tight: bool, wild: bool, asks: bool) -> Result<[u64; 4], String> {
    let rng = Rc::new(RefCell::new(Rng(seed)));
    let book = Rc::new(RefCell::new(Book::default()));
    let mut c = Case { devs: vec![], rng: rng.clone(), book: book.clone(), flaw, lives: 0, backup: vec![], last: String::new(), whose: BTreeMap::new(), portion: (usize::MAX, Duration::MAX), open: if asks { vec![BTreeMap::new()] } else { vec![] } };
    let r = |n: usize| rng.borrow_mut().below(n);
    let long_ago = asks && seed >> 40 & 1 == 0; // whatever is done comes long after the question
    let (n, turns) = (2 + r(if tight { 2 } else { 3 }), r(4) == 0 && !tight && !asks);
    let (crash, race, busy) = (if r(2) == 0 { 0 } else { 30 }, if turns || r(2) == 0 { 0 } else { 200 }, if r(2) == 0 { 0 } else { 100 });
    let names: BTreeMap<u64, String> = (1..9).map(|i| (i, format!("D{i}"))).collect();
    for d in 0..n {
        let core = Core { me: d as u64 + 1, names: names.clone(), flaw, young: long_ago.then(BTreeSet::new), ..Default::default() };
        let w = World { unsure: BTreeSet::new(), name: d + 1, fs: Fs::default(), undo: vec![], saved: (core.clone(), vec![]), durable: (core.clone(), vec![]), mirror: core, rng: rng.clone(), book: book.clone(), crash, race, busy, gap: r(2) == 0, numbers: r(4) != 0, reuse: seed.rotate_left(23).is_multiple_of(3), coarse: r(5) == 0,
            drift: [0, 0, -1_000_000, 1_000_000][r(4)], inos: d as u64 * 1_000_000, vacated: BTreeMap::new(), tight, quiet: false, tally: 0, away: false, dark: None, late: vec![], late_saved: vec![], late_durable: vec![], pages: vec![], traces: vec![], looked: 0, low: 0, known: Noted::default() };
        c.devs.push(Dev { eng: None, w: Some(w) });
        if asks { c.portion = [(usize::MAX, Duration::MAX), (1, Duration::ZERO), (3, Duration::ZERO)][r(3)]; }
        c.start(d, false);
    }
    let fail = |c: &Case, why: String| -> String {
        let mut s = format!("seed {seed}: {why}\n  devices {n}, taking turns {turns}, crash {crash}, race {race}, busy {busy}\n");
        for l in &c.book.borrow().said { s += &format!("    {l}\n"); }
        for d in 0..c.devs.len() { s += &format!("  D{} has {:?}\n", d + 1, c.tree(d)); }
        if std::env::var("ONLY").is_ok() { for d in 0..c.devs.len() { let e = c.devs[d].eng.as_ref().unwrap(); s += &format!("  D{} knows\n", d + 1); for (i, r) in &e.core.recs { s += &format!("     {:02x}{:02x} {:?}\n        place {:?}\n        body {:?} seen {:?} dead {:?} past {:?} missed {:?}\n", i[0], i[1], r.dir, r.place, r.body.live.iter().map(|b| (b.0, what(&b.1.hash))).collect::<Vec<_>>(), r.body.seen, r.dead.iter().map(|b| what(&b.hash)).collect::<Vec<_>>(), r.past.iter().map(|p| u64::from_be_bytes(*p)).collect::<Vec<_>>(), r.missed); } let mut k = e.core.clone(); s += &format!("     folders {:?} next {:?}\n", e.core.dirs, k.plan()); } }
        s
    };
    let steps = 5 + r(if turns { 12 } else if tight { 60 } else { 120 });
    for _ in 0..steps {
        c.track();
        let d = r(c.devs.len());
        if turns { // one person, everything arrives before they sit down at the next device: must be exactly as they left it
            for _ in 0..1 + r(4) { c.devs[d].eng.as_mut().unwrap().disk.person(); if r(3) == 0 { c.act(d, |e| e.scan(usize::MAX).map(|_| ())); } if r(6) == 0 { c.start(d, true); } }
            let left = c.tree(d);
            c.settle();
            c.quiet(true);
            if !c.settle() { return Err(fail(&c, "does not come to rest".into())); }
            c.quiet(false);
            // an empty folder may be lost in a power cut; a file never
            for o in 0..c.devs.len() { let t = c.tree(o); if t.0 != left.0 || crash == 0 && t.1 != left.1 { return Err(fail(&c, format!("D{} is not as the person left it on D{}: {left:?}", o + 1, d + 1))); } }
            continue;
        }
        // apart from the rest, so that the old numbers go on meaning the same worlds
        if asks && r(5) == 0 {
            if r(3) == 0 { c.answer(d); } else { let t = c.devs[d].eng.as_mut().unwrap().disk.now(); c.act(d, |e| e.ask(t).map(|_| ())); }
            continue;
        }
        // wilder than what a person can do in one minute; apart, so that the old numbers go on meaning the same worlds
        if wild && r(12) == 0 {
            let Some(e) = c.devs[d].eng.as_ref() else { continue };
            let pick = |n: usize| if n == 0 { 0 } else { r(n) };
            match r(if seed.rotate_left(11).is_multiple_of(4) { 5 } else { 4 }) {
                4 => { // the folder is given up here for a while, people go on, and then it is kept again
                    let (n, w) = (r(6), &mut c.devs[d].eng.as_mut().unwrap().disk);
                    if w.away { continue; }
                    for e in w.saved.0.asked.files.values() { for _ in 0..3 { book.borrow_mut().deleted.insert(what(&e.hash)); } } w.say("IS NOT KEPT FOR A WHILE".into());
                    for _ in 0..n { w.person(); }
                    w.say("IS KEPT AGAIN".into());
                    // what is missing now was not deleted for the others, it comes back; so both may lie there
                    { let mut b = book.borrow_mut(); let all: Vec<u64> = b.written.iter().copied().collect(); b.twice.extend(all); }
                    w.saved.0.again = true;
                    w.durable = w.saved.clone();
                    c.start(d, false);
                }
                0 => { // gives up looking for something, although others may have it
                    let mut w = BTreeSet::new();
                    c.act(d, |e| { w = e.apply()?.waiting; Ok(()) });
                    let h = w.iter().nth(pick(w.len())).copied();
                    // the real service hands out what lies only in its history too, so nobody gives up on that
                    let h = h.filter(|h| !c.devs.iter().any(|o| { let fs = &o.eng.as_ref().unwrap().disk.fs; fs.taken.values().any(|n| n.what == what(h)) && !fs.files.values().any(|f| f.1.what == what(h)) }));
                    if let (Some(h), Some(e)) = (h, c.devs[d].eng.as_mut()) { e.disk.say(format!("GIVES UP {}", what(&h))); e.core.give_up(&h);
                        // if another file with these contents was deleted before, somebody without a notebook cannot tell the two apart
                        if e.core.recs.values().any(|r| r.place.live.iter().any(|p| !r.missed.contains(&p.0) && matches!(&p.1, Place::Gone { over, .. } if over.contains(&h)))) { book.borrow_mut().deleted.insert(what(&h)); }
                        // whoever still has the version from before may bring it back, and the lost one may turn up beside it
                        let ids: BTreeSet<Id> = e.core.recs.iter().filter(|r| r.1.body.live.iter().any(|b| b.1.hash == h)).map(|r| *r.0).collect();
                        for x in &c.devs { for i in x.eng.as_ref().unwrap().core.index.values().filter(|i| ids.contains(&i.id)) { book.borrow_mut().twice.insert(what(&i.hash)); } }
                    }
                }
                1 => { // of two versions one is chosen
                    let two: Vec<(String, u64)> = e.core.index.values().filter(|x| !x.main).flat_map(|x| e.core.index.values().filter(|m| m.id == x.id).map(|m| (m.path.clone(), what(&m.hash)))).collect();
                    if two.is_empty() || e.disk.away { continue; }
                    let (p, w) = two[pick(two.len())].clone();
                    c.devs[d].eng.as_mut().unwrap().disk.say(format!("CHOICE: {p} goes: {w}"));
                    let mut done = true; // a crash in the midst of it: carried out or not, both are right
                    c.act(d, |e| { done = e.discard(&p)?.is_some(); Ok(()) });
                    if done { book.borrow_mut().deleted.insert(w); }
                }
                2 => { // both stay
                    let two: Vec<String> = e.core.index.values().filter(|x| !x.main).map(|x| x.path.clone()).collect();
                    if !two.is_empty() && !e.disk.away { let p = two[pick(two.len())].clone(); c.act(d, |e| e.both(&p)); }
                }
                _ => { // something from history comes back
                    let old: Vec<(Id, String, Hash)> = e.core.recs.iter().filter_map(|(i, r)| r.place.live.iter().find_map(|p| match &p.1 { Place::Gone { path, over } => over.first().map(|h| (*i, path.clone(), *h)), _ => None })).filter(|x| e.disk.fs.taken.values().any(|n| hash(n.what) == x.2)).collect();
                    if old.is_empty() || e.disk.away || e.core.joining { continue; }
                    let (i, p, h) = old[pick(old.len())].clone();
                    let w = what(&h);
                    c.devs[d].eng.as_mut().unwrap().disk.say(format!("BRINGS BACK {p}: {w}"));
                    let t = c.devs[d].eng.as_mut().unwrap().disk.now();
                    let gives_way = c.devs[d].eng.as_ref().unwrap().core.index.values().find(|x| x.id == i && x.main).map(|x| what(&x.hash)).filter(|x| *x != w);
                    c.act(d, |e| e.bring_back(i, &p, Body { hash: h, size: w % 7, mtime: t, by: 0 }));
                    let mut b = book.borrow_mut();
                    b.twice.insert(w); // it was replaced or deleted once, and may lie there again
                    if let Some(x) = gives_way { b.deleted.insert(x); }
                }
            }
            continue;
        }
        match r(100) {
            0..30 => if !c.devs[d].eng.as_ref().unwrap().disk.away { c.devs[d].eng.as_mut().unwrap().disk.person() },
            30..36 => { // only what the system reported
                let all: Vec<String> = c.devs[d].eng.as_ref().unwrap().disk.fs.files.values().map(|f| f.0.clone()).filter(|_| r(3) == 0).collect();
                c.act(d, |e| e.glance(&all).map(|_| ()));
            }
            36..50 => c.act(d, |e| e.scan(usize::MAX).map(|_| ())),
            50..70 => { let mut w = BTreeSet::new(); c.act(d, |e| { w = e.apply()?.waiting; Ok(()) }); let o = r(c.devs.len()); if o != d { c.give(o, d, &w); if r(2) == 0 { c.act(d, |e| e.apply().map(|_| ())); } } }
            70..90 => { let o = r(c.devs.len()); if o != d { let part = [1000, 500, 100][r(3)]; c.tell(d, o, part); } }
            90..94 => { let p = r(2) == 0; c.start(d, p); }
            94 => if r(2) == 0 { let w = &mut c.devs[d].eng.as_mut().unwrap().disk; w.away = !w.away; w.say(if w.away { "DRIVE UNPLUGGED".into() } else { "drive back".into() }); } else {
                let w = &mut c.devs[d].eng.as_mut().unwrap().disk;
                let all: Vec<String> = w.fs.files.keys().chain(w.fs.dirs.keys()).cloned().collect();
                w.dark = if w.dark.is_some() || all.is_empty() { None } else { Some(all[r(all.len())].clone()) };
                w.say(format!("cannot look into {:?}", w.dark));
            },
            95 => { let s = c.devs[d].eng.as_ref().unwrap().disk.saved.clone(); c.backup.push(s); if c.backup.len() > 1 { c.backup.remove(0); } c.backup[0].0.me = d as u64 + 1; }
            96 => { // the notebook is lost: it joins like a new device that already has the files
                // the same limit, seen from the others: they were told that this is gone, and not yet that it lies here again
                let dead: BTreeSet<Hash> = {
                    let all: Vec<&Core> = c.devs.iter().enumerate().filter(|o| o.0 != d).map(|o| &o.1.eng.as_ref().unwrap().core).collect();
                    c.devs[d].eng.as_ref().unwrap().disk.fs.files.values().map(|f| hash(f.1.what)).filter(|h| {
                        let short: [u8; 8] = h[..8].try_into().unwrap();
                        all.iter().any(|o| o.recs.values().any(|r| r.past.contains(&short) || r.place.live.iter().any(|p| matches!(&p.1, Place::Gone { over, .. } if over.contains(h)))))
                            && !all.iter().any(|o| o.recs.values().any(|r| r.is_somewhere() && r.body.live.iter().any(|b| b.1.hash == *h)))
                    }).collect()
                };
                book.borrow_mut().deleted.extend(dead.iter().map(what));
                let w = &mut c.devs[d].eng.as_mut().unwrap().disk;
                for e in w.saved.0.asked.files.values() { for _ in 0..3 { book.borrow_mut().deleted.insert(what(&e.hash)); } }
                w.say("NOTEBOOK LOST, joins anew".into());
                (w.traces, w.fs.did) = (vec![], vec![]); // and the list with it
                w.only_in_history();
                // what the notebook calls replaced or deleted lies there again (put back, or moved while it could not be read), and nobody had
                // looked yet: without the notebook it cannot be told from a
                // copy that is behind, so it is brought up to date and goes to history. A known limit, for exactly these files
                for (k, (_, n)) in &w.fs.files { if w.saved.0.index.get(k).is_none_or(|e| e.hash != hash(n.what)) && w.saved.0.recs.values().any(|r| r.past.contains(&hash(n.what)[..8].try_into().unwrap()) || r.place.live.iter().any(|p| matches!(&p.1, Place::Gone { over, .. } if over.contains(&hash(n.what))))) { book.borrow_mut().deleted.insert(n.what); } }
                { let mut b = book.borrow_mut(); let all: Vec<u64> = b.written.iter().copied().collect(); b.twice.extend(all); }
                let s = &w.saved.0;
                w.saved = (Core { me: s.me, names: s.names.clone(), flaw, young: long_ago.then(BTreeSet::new), joining: true, ..Default::default() }, vec![]);
                w.durable = w.saved.clone();
                c.start(d, false);
            },
            97 => if let Some(b) = c.backup.pop() { // the notebook of an earlier day comes back, the files are of today
                let o = b.0.me as usize - 1;
                if o < c.devs.len() { let w = &mut c.devs[o].eng.as_mut().unwrap().disk; for e in w.saved.0.asked.files.values().chain(b.0.asked.files.values()) { for _ in 0..3 { book.borrow_mut().deleted.insert(what(&e.hash)); } } (w.traces, w.fs.did) = (vec![], vec![]); w.say("OLD NOTEBOOK RESTORED".into()); w.only_in_history(); { let mut b = book.borrow_mut(); let all: Vec<u64> = b.written.iter().copied().collect(); b.twice.extend(all); } /* it cannot know what replaced what: both may stay */ w.saved = b.clone(); w.durable = b; c.start(o, false); }
            },
            _ => if c.devs.len() < 5 { // the whole computer is copied, and both are used
                let mut w = c.devs[d].eng.as_ref().unwrap().disk.clone();
                w.away = false;
                w.say(format!("IS COPIED to a new D{}", c.devs.len() + 1));
                w.name = c.devs.len() + 1; w.inos += 500_000 + c.devs.len() as u64 * 7_000_000; w.undo.clear();
                for (k, (_, n)) in &w.fs.files { if w.saved.0.index.get(k).is_none_or(|e| e.hash != hash(n.what)) { book.borrow_mut().twice.insert(n.what); } } // not known yet: two separate files from now on
                // what was deleted here, or had another file moved over it, both are asked now, or will be, and may answer differently
                if asks { for x in w.saved.0.index.iter().filter(|x| w.fs.files.get(x.0).is_none_or(|f| hash(f.1.what) != x.1.hash)).map(|x| x.1) { book.borrow_mut().deleted.insert(what(&x.hash)); } }
                c.devs.push(Dev { eng: None, w: Some(w) });
                let o = c.devs.len() - 1;
                c.start(o, false);
            },
        }
    }
    for d in &mut c.devs { let w = &mut d.eng.as_mut().unwrap().disk; w.away = false; w.dark = None; }
    c.settle();
    c.quiet(true);
    if asks {
        c.settle();
        for d in 0..c.devs.len() { c.answer(d); if r(2) == 0 { c.settle(); } }
        for d in &c.devs { assert!(d.eng.as_ref().unwrap().core.asked == Default::default(), "still a question"); }
        c.settle(); // it only sees that all know the same; the first ones have not done yet what the last one answered
    }
    if !c.settle() { return Err(fail(&c, "does not come to rest".into())); }
    for d in &c.devs { if let Some(e) = wrong_record(d.eng.as_ref().unwrap()) { return Err(fail(&c, format!("RECORD on D{}: {e}", d.eng.as_ref().unwrap().disk.name))); } }
    let t = c.tree(0);
    for d in 1..c.devs.len() { if c.tree(d) != t { return Err(fail(&c, format!("D1 and D{} differ", d + 1))); } }
    let coarse = c.devs.iter().any(|d| d.eng.as_ref().unwrap().disk.coarse);
    if !coarse { let m = |d: usize| c.devs[d].eng.as_ref().unwrap().disk.fs.files.values().map(|f| f.1.mtime).collect::<Vec<_>>(); for d in 1..c.devs.len() { if m(d) != m(0) { let t = |d: usize| c.devs[d].eng.as_ref().unwrap().disk.fs.files.values().map(|f| format!("{}={} known {:?}", f.0, f.1.mtime, c.devs[d].eng.as_ref().unwrap().core.index.get(&key(&f.0)).map(|e| (e.mtime, e.stat.mtime)))).collect::<Vec<_>>().join("  "); return Err(fail(&c, format!("times on D1 and D{} differ:\n {}\n {}\n", d + 1, t(0), t(d)))); } } }
    let seen: BTreeSet<u64> = t.0.values().map(|f| f.1).collect();
    let b = book.borrow();
    for w in &b.written {
        if !b.replaced.contains(w) && !b.deleted.contains(w) && !seen.contains(w) { return Err(fail(&c, format!("LOST: {w}"))); }
        if b.replaced.contains(w) && !b.twice.contains(w) && seen.contains(w) { return Err(fail(&c, format!("DOUBLE {w}: replaced, but it lies there beside the newer one"))); }
    }
    let second = t.0.values().filter(|f| f.0.contains("(from")).count() as u64;
    Ok([turns as u64, b.written.len() as u64, second, c.devs.len() as u64])
}

/// What a device wrote down of what this program itself took away and renamed there is all of that, and nothing that somebody else did.
fn wrong_record(e: &Engine<World>) -> Option<String> {
    let w = &e.disk;
    if !e.all_noted() { return Some("not everything is written down".into()); }
    let coming: BTreeSet<String> = e.watch.coming().map(key).collect();
    let mut said: BTreeMap<String, Vec<&Trace>> = BTreeMap::new();
    for t in w.traces.iter().flat_map(|p| &p.1) { said.entry(key(&t.path)).or_default().push(t); }
    let did: BTreeMap<String, &(String, u64, Option<String>, bool)> = w.fs.did.iter().filter(|d| d.3).map(|d| (key(&d.0), d)).collect();
    for (k, d) in &did {
        if w.fs.files.contains_key(k) || coming.contains(k) || w.unsure.contains(k) { continue; }
        let Some(t) = said.get(k) else { return Some(format!("{} ({}) went to {:?}, and nothing says so", d.0, d.1, d.2)) };
        if d.2.is_some() && t.iter().all(|t| t.to.is_none()) { return Some(format!("{} ({}) got the name {:?}, and is said to be taken away", d.0, d.1, d.2)); }
    }
    // what a person deleted here and then wanted back, or somebody else had changed, may come back under another name, or go after all
    let away: BTreeSet<String> = w.pages.iter().flat_map(|p| &p.2.away).flat_map(|a| &a.1).map(|a| key(&a.0.path)).collect();
    // or it was to be renamed when all was cut off, and a person gave it that very name meanwhile: nobody can tell
    for (k, t) in said.iter().flat_map(|s| s.1.iter().map(move |t| (s.0, t))) { if !w.fs.touched.contains(k) && !away.contains(k) && !t.to.as_ref().is_some_and(|to| w.fs.folk.contains(&key(to))) { return Some(format!("{} is said to have gone to {:?}, and nobody did that", t.path, t.to)); } }
    None
}

/// The program was just replacing a file when somebody saved one of their own under that name, and later deleted that one. This is
/// their deletion, so the record says nothing of it. Until the checker knew that, it called these a missing line.
#[test]
fn what_a_person_saved_in_the_gap_and_deleted_is_theirs() { for s in [4722858099587577353, 1414354366554830211] { world(s, Flaw(0), false, false, true).unwrap(); } }

#[test]
fn pretend_world() { many(false) }
/// The same, with questions about what is missing. See the top.
#[test]
fn questions() { many(true) }
fn many(asks: bool) {
    let get = |k: &str, d: u64| std::env::var(k).ok().and_then(|x| x.parse().ok()).unwrap_or(d);
    let (cases, seed, flaw) = (get("CASES", 3000), get("SEED", 1), Flaw(get("FLAW", 0) as u32));
    let (tight, wild) = (std::env::var("TIGHT").is_ok(), std::env::var("WILD").is_ok());
    let run = |seed, flaw, tight, wild| world(seed, flaw, tight, wild, asks);
    if let Ok(s) = std::env::var("ONLY") { match run(s.parse().unwrap(), flaw, tight, wild) { Ok(_) => println!("fine"), Err(e) => panic!("{e}") } return; }
    let threads = std::thread::available_parallelism().map_or(4, |n| n.get()).min(12) as u64;
    let t = std::time::Instant::now();
    let found = std::sync::Mutex::new(None::<(usize, String)>);
    let sums = std::sync::Mutex::new([0u64; 5]);
    std::thread::scope(|s| for i in 0..threads { let (found, sums) = (&found, &sums); s.spawn(move || {
        let mut sum = [0; 5];
        for c in (i..cases).step_by(threads as usize) {
            if c % 64 < threads && flaw.0 != 0 && found.lock().unwrap().is_some() { break; }
            let sd = apart(seed.wrapping_mul(1_000_000_007).wrapping_add(c));
            let r = std::panic::catch_unwind(|| run(sd, flaw, tight, wild)).unwrap_or_else(|e| Err(format!("seed {sd}: panic {:?}", e.downcast_ref::<String>().map(|s| s.as_str()).or(e.downcast_ref::<&str>().copied()))));
            match r { Ok(x) => for k in 0..4 { sum[k] += x[k]; }, Err(e) if e.contains(": DOUBLE ") && flaw.0 == 0 && get("STRICT", 0) == 0 => sum[4] += 1,
                // a planted mistake counts as noticed only where all is well without it
                Err(_) if flaw.0 != 0 && !matches!(std::panic::catch_unwind(|| run(sd, Default::default(), tight, wild)), Ok(Ok(_))) => {}
                Err(e) => { println!("wrong: {}", e.lines().next().unwrap_or("")); let mut f = found.lock().unwrap(); let l = e.lines().count(); if f.as_ref().is_none_or(|x| l < x.0) { *f = Some((l, e)); } } }
        }
        let mut s = sums.lock().unwrap(); for k in 0..5 { s[k] += sum[k]; }
    }); });
    let s = sums.into_inner().unwrap();
    println!("{cases} worlds, seed {seed}, {:.1} s: {} taking turns, {} contents written, {} second versions at the end, {} devices, {} worlds with a version too many", t.elapsed().as_secs_f64(), s[0], s[1], s[2], s[3], s[4]);
    if let Some((_, e)) = found.into_inner().unwrap() { panic!("shortest failure:\n{e}"); }
}

/// Worlds in which something once went wrong, and the repair that each of them led to. Each must be fine now, and must fail again when
/// its repair is switched off: otherwise the pretend world has changed so much that this test proves nothing any more, and a new
/// world has to be found for it (run many with that flaw).
/// One device made a newer version and deleted it, and at the same time somebody changed the older one here: only that new one is there
/// in the end, and nobody waits for the deleted one.
#[test]
fn deleted_meanwhile() {
    use joyportal_sync::disk::RealDisk;
    let base = std::env::temp_dir().join(format!("joyportal-test-meanwhile-{}", std::process::id()));
    let _ = std::fs::remove_dir_all(&base);
    for flaw in [0, 88] {
        let mut devs = vec![];
        for me in [1u64, 2] {
            let root = base.join(format!("{flaw}-{me}"));
            std::fs::create_dir_all(&root).unwrap();
            RealDisk::make(&root, [5; 16], me, false).unwrap();
            let (mut core, plans, mut disk) = RealDisk::open(&root, [5; 16], &root.with_extension("count")).unwrap();
            (core.flaw, disk.rest) = (Flaw(flaw), (0, 0));
            devs.push((Engine::open(core, plans, disk, me << 20).unwrap(), root));
        }
        let rest = || std::thread::sleep(std::time::Duration::from_millis(30));
        let tell = |from: usize, to: usize, devs: &mut Vec<(Engine<RealDisk>, std::path::PathBuf)>| { for (id, r) in devs[from].0.core.recs.clone() { devs[to].0.core.merge(id, &r); } };
        std::fs::write(devs[0].1.join("a.md"), b"one").unwrap();
        rest();
        devs[0].0.scan(9).unwrap();
        tell(0, 1, &mut devs);
        devs[1].0.disk.arrived_small(b"one").unwrap();
        devs[1].0.scan(9).unwrap();
        devs[1].0.apply().unwrap();
        // changed over there and then deleted, while the old one is changed here
        std::fs::write(devs[1].1.join("a.md"), b"two, and longer").unwrap();
        rest();
        devs[1].0.scan(9).unwrap();
        std::fs::remove_file(devs[1].1.join("a.md")).unwrap();
        devs[1].0.scan(9).unwrap();
        tell(1, 0, &mut devs);
        std::fs::write(devs[0].1.join("a.md"), b"three, and longer still").unwrap();
        rest();
        devs[0].0.scan(9).unwrap();
        devs[0].0.apply().unwrap();
        tell(0, 1, &mut devs);
        devs[1].0.disk.arrived_small(b"three, and longer still").unwrap();
        devs[1].0.apply().unwrap();
        for (e, root) in &devs {
            assert_eq!(std::fs::read(root.join("a.md")).unwrap(), b"three, and longer still");
            let versions = e.core.view().0.len();
            assert_eq!(versions, if flaw == 0 { 1 } else { 2 }, "mistake {flaw}");
        }
    }
    let _ = std::fs::remove_dir_all(&base);
}
/// A person puts an older version back that somebody else deleted at the same time: it stays. (The worlds are lenient about this, so
/// it has a test of its own, on the real disk.)
#[test]
fn put_back() {
    use joyportal_sync::disk::RealDisk;
    let base = std::env::temp_dir().join(format!("joyportal-test-back-{}", std::process::id()));
    let _ = std::fs::remove_dir_all(&base);
    for flaw in [0, 2] {
        let mut devs = vec![];
        for me in [1u64, 2] {
            let root = base.join(format!("{flaw}-{me}"));
            std::fs::create_dir_all(&root).unwrap();
            RealDisk::make(&root, [5; 16], me, false).unwrap();
            let (mut core, plans, mut disk) = RealDisk::open(&root, [5; 16], &root.with_extension("count")).unwrap();
            (core.flaw, disk.rest) = (Flaw(flaw), (0, 0));
            devs.push((Engine::open(core, plans, disk, me << 20).unwrap(), root));
        }
        let rest = || std::thread::sleep(std::time::Duration::from_millis(30));
        let tell = |from: usize, to: usize, devs: &mut Vec<(Engine<RealDisk>, std::path::PathBuf)>| { for (id, r) in devs[from].0.core.recs.clone() { devs[to].0.core.merge(id, &r); } };
        std::fs::write(devs[0].1.join("a.md"), b"one").unwrap();
        rest();
        devs[0].0.scan(9).unwrap();
        tell(0, 1, &mut devs);
        devs[1].0.disk.arrived_small(b"one").unwrap();
        devs[1].0.scan(9).unwrap();
        devs[1].0.apply().unwrap();
        // at the same time: changed here, deleted there
        std::fs::remove_file(devs[1].1.join("a.md")).unwrap();
        devs[1].0.scan(9).unwrap();
        std::fs::write(devs[0].1.join("a.md"), b"two, and longer").unwrap();
        rest();
        devs[0].0.scan(9).unwrap();
        tell(1, 0, &mut devs);
        devs[0].0.apply().unwrap();
        assert_eq!(std::fs::read(devs[0].1.join("a.md")).unwrap(), b"two, and longer");
        std::fs::write(devs[0].1.join("a.md"), b"one").unwrap();
        rest();
        devs[0].0.scan(9).unwrap();
        devs[0].0.apply().unwrap();
        let stays = std::fs::read(devs[0].1.join("a.md")).is_ok_and(|b| b == b"one");
        assert_eq!(stays, flaw == 0, "mistake {flaw}");
    }
    let _ = std::fs::remove_dir_all(&base);
}
/// What sort of world.
#[derive(Clone, Copy, Debug)]
enum Kind {
    /// Dense, wild, and with questions; see [`world`].
    Any(bool, bool, bool),
    /// With safe copies, and with questions.
    Copy(bool),
    /// See [`calm_world`]: with a safe copy, with things that are ruined, with things that are put back.
    Calm(bool, bool, bool),
    /// One device only receives.
    One(bool, bool),
    Many(bool),
}
use Kind::*;
impl Kind {
    fn go(self, seed: u64, flaw: u32) -> Result<(), String> {
        let f = Flaw(flaw);
        std::panic::catch_unwind(|| match self { Any(tight, wild, asks) => world(seed, f, tight, wild, asks).map(|_| ()), Copy(asks) => copy_world(seed, f, asks, false).map(|_| ()), Calm(give, ruin, undo) => calm_world(seed, f, if give { Group::Give } else { Group::Same }, true, ruin, undo).map(|_| ()),
            Many(asks) => copy_world(seed, f, asks, true).map(|_| ()),
            One(ruin, undo) => calm_world(seed, f, Group::One, true, ruin, undo).map(|_| ()) })
            .unwrap_or_else(|e| Err(format!("{:?}", e.downcast_ref::<String>().map(|s| s.as_str()).or(e.downcast_ref::<&str>().copied()))))
    }
}
/// A world, the mistake that it notices, and the rule that was missing. Most of these rules were found because such a world went wrong.
/// If anything here changes how many random numbers are drawn, these worlds are other ones: `find_worlds` finds new ones.
const NOTICED: &[(u64, u32, Kind, &str)] = &[
    (4376299852712284836, 30, Any(true, false, false), "news about contents that are here already is believed only after a look at the disk"),
    (1524137218752341779, 18, Any(true, false, false), "whoever deletes or changes one of two equal files keeps the other"),
    (3263032314412943488, 25, Any(true, true, false), "whoever keeps one of two equal files keeps its contents, also if they are just being replaced elsewhere"),
    (2036366351415412765, 26, Any(true, true, false), "whoever really has what somebody gave up on says so and keeps it"),
    (3916341786398024895, 28, Any(true, false, false), "what was saved in the very moment of a swap is noticed"),
    (82312875754117151, 6, Any(true, false, false), "a renamed file is known again"),
    (11041181151433264654, 19, Any(true, false, false), "an old notebook that came back is recognized"),
    (18043694731057386651, 32, Any(true, false, false), "where the system uses file numbers again, an equal number alone does not mean the same file"),
    (1560975469106123149, 33, Any(false, false, false), "that news holds for a file that is here outlasts a power cut"),
    (18264236923134980715, 31, Any(true, false, false), "what is saved between the look at a file and its new name is noticed"),
    (469939969043554263, 51, Any(true, true, true), "five versions of one file, and two names went round in a circle"),
    (8714847199781632440, 78, Any(false, true, true), "that somebody else gives up looking is no answer to an open question"),
    (16596333537157222777, 35, Copy(false), "what was deleted where it came from steps aside in the copy when its name is needed"),
    (9750221260606982069, 39, Copy(false), "also when it was deleted under a name that the copy never heard of, or only another file's record still remembers that"),
    (4898234076611661562, 40, Copy(false), "a kept folder steps aside for a file of that name"),
    (6277067894926024256, 41, Copy(false), "a given version stays also when a version made in the copy goes on under that name"),
    (5899173179126549628, 42, Copy(false), "where a file lies now, nothing lies under it any more, and where a folder lies now, no file of that name"),
    (15138527858502921053, 43, Copy(false), "a given second version stays wanted, whatever name it gets in the copy"),
    (4082698438697865022, 62, Calm(true, false, false), "one of two versions is deleted, and the safe copy keeps it"),
    (8060468955752722877, 47, Calm(false, false, false), "what is asked about does not come back before the answer"),
    (14463803105491670801, 53, Calm(false, false, false), "a name that is used again long after the question is a file of its own"),
    (5111736870970574886, 53, Calm(true, false, false), "the same where the other one keeps a safe copy"),
    (11122409268272519987, 57, Calm(false, false, false), "a deleted folder does not come back when its files turn up elsewhere"),
    (155931445044017414, 58, Calm(false, false, false), "that the old file steps aside saves it from nobody who deletes it at the same time"),
    (2479926772101349141, 59, Calm(false, false, false), "of one file two versions are asked about, each deleted when it had the plain name"),
    (13547459508742330505, 60, Calm(false, false, false), "what is put back may have become the second version meanwhile"),
    (4974911746497821621, 63, Calm(false, false, true), "put back is only what lies there as the list says"),
    (16049304927425489724, 64, Calm(false, false, false), "whoever gives a file another name is named, also if it has to make room at once"),
    (7644190306580615908, 66, Calm(false, false, false), "one of two versions is deleted here: the list says so"),
    (10235484087168559570, 70, Calm(false, true, false), "what is damaged is still known after a start"),
    (4769153378962178188, 71, Calm(false, false, false), "that a file only makes room is nobody's doing"),
    (9585433939398916533, 72, Calm(false, false, false), "a new file that nobody knows yet and that has to share its name is a file of its own"),
    (3168082949017872341, 74, Calm(false, false, true), "put back is this version, although the other one has its name by now"),
    (10847572931732654415, 75, Calm(false, true, false), "nothing is put into a folder where something damaged has the name of the folder"),
    (1951853436804710586, 81, Calm(false, false, true), "only what belongs to an undoing is said to undo something"),
    (7927895339665426130, 82, Calm(false, true, false), "what is damaged does not get past the question because somebody else has changed the file"),
    (14331229489404374054, 86, Calm(false, false, false), "what the notebook does not know after a crash the list does not know either"),
    (15331424404963965127, 88, Calm(false, true, false), "a deleted newer version does not come back because somebody changed the older one"),
    (14778769890298929277, 87, Calm(false, true, false), "what was away and comes back under another name is that file"),
    (8666838190379288491, 92, Any(false, true, true), "what somebody gave up on had only been put out of the way here for a moment"),
    (3385026051495873055, 93, Any(true, true, true), "what somebody gave up on lies here, while somebody else has made a new file of that name"),
    (6091499234322717670, 97, Calm(false, false, true), "a deletion that ends with the step does not count for making room"),
    (8703971901578223370, 96, Calm(false, true, false), "a damaged file that is changed once more is still the same one"),
    (17403399620255697480, 98, Calm(false, true, false), "a file does not try to take the name of a folder that has to stay"),
    (14141030274455143722, 95, Calm(false, false, true), "a change is undone although the folder is written with other capitals here"),
    (12392609313559536841, 35, One(false, false), "a device that only receives, among others that share: what is deleted there stays"),
    (9891868611496995667, 62, One(false, true), "the same while things are put back"),
    (11704807355616404431, 39, Many(false), "the same with several that only receive"),
    (7674496984167101293, 35, Many(true), "the same with questions"),
    (8023203377356333903, 94, Calm(false, false, true), "what was moved out of a file with two versions does not stay there as well"),
    (7584099306568532561, 103, Any(false, true, true), "somebody gave up looking for what had only just arrived here before a power cut: it stays"),
    (8845458657947433998, 104, Any(false, true, false), "somebody gave up looking for what is put aside here for a moment, and a third one wrote a new file of that name: both stay"),
    (11356008985635980654, 105, Any(false, true, true), "somebody gave up looking for one of two versions while it is put aside here for a moment: both stay"),
    (6889952676556841062, 106, Any(false, true, true), "another version was put where a file is asked about, and changed before a power cut: that is no new version of the one asked about"),
    (6333281369652925656, 108, Any(false, false, false), "what was renamed here just before a power cut is in the record, also if the notebook knows nothing of that page"),
    (14827808392524739349, 109, Any(false, false, true), "a second version that was away at a power cut and lies here under another name: the record says so"),
    (2375207503894005333, 110, Calm(false, false, true), "whoever keeps contents that somebody else took out of the file did not make them"),
    (15146574640517743733, 111, Any(false, false, true), "a rename that was cut off is not claimed when another file lies there"),
];
#[test]
fn every_rule_is_needed() {
    let hook = std::panic::take_hook();
    std::panic::set_hook(Box::new(|_| {}));
    let (mut wrong, mut blind) = (vec![], vec![]);
    for (seed, flaw, kind, what) in NOTICED {
        if let Err(e) = kind.go(*seed, 0) { wrong.push(format!("again: {what}\n{e}")); }
        if *seed == 0 || kind.go(*seed, *flaw).is_ok() { blind.push((seed, flaw, what)); }
    }
    std::panic::set_hook(hook);
    assert!(wrong.is_empty(), "{}", wrong.join("\n"));
    assert!(blind.is_empty(), "these worlds do not notice any more when a rule is missing: {blind:?}");
}
/// Finds a world for each line of [`NOTICED`] that has none yet. TIME is how many seconds it may look for each, SEED where it begins,
/// FLAW does only that one.
#[test]
#[ignore]
fn find_worlds() {
    let get = |k: &str, d: u64| std::env::var(k).ok().and_then(|x| x.parse().ok()).unwrap_or(d);
    let (time, from, only) = (Duration::from_secs(get("TIME", 60)), get("SEED", 1).wrapping_mul(1_000_000_007), get("FLAW", 0) as u32);
    std::panic::set_hook(Box::new(|_| {}));
    for (i, (_, flaw, kind, what)) in NOTICED.iter().enumerate().filter(|x| if only == 0 { x.1.0 == 0 } else { x.1.1 == only }) {
        let (t, next, found) = (std::time::Instant::now(), std::sync::atomic::AtomicU64::new(0), std::sync::Mutex::new(None::<u64>));
        std::thread::scope(|s| for _ in 0..6 { s.spawn(|| while t.elapsed() < time && found.lock().unwrap().is_none() {
            let c = next.fetch_add(1, std::sync::atomic::Ordering::Relaxed);
            let seed = apart(from.wrapping_add(i as u64 * 100_000_000).wrapping_add(c));
            if kind.go(seed, *flaw).is_err() && kind.go(seed, 0).is_ok() { *found.lock().unwrap() = Some(seed); }
        }); });
        println!("    ({}, {flaw}, {kind:?}, {what:?}), // {} worlds", found.into_inner().unwrap().unwrap_or(0), next.into_inner());
    }
}

// ---------- safe copies ----------
/// One device gives, one or two others keep a safe copy. Judged by what a person expects of that: nothing ever changes where it comes
/// from; in the end everything that lies there lies in every copy too; and what a copy once had stays in its folder, also when it is
/// deleted where it came from and its name is used again, unless a person wrote over it there or threw it away here.
/// `many`: two or three share the folder, and the others only receive. At the end one of these takes part like the first ones.
fn copy_world(seed: u64, flaw: Flaw, asks: bool, many: bool) -> Result<u64, String> {
    let rng = Rc::new(RefCell::new(Rng(seed)));
    let book = Rc::new(RefCell::new(Book::default()));
    let mut c = Case { devs: vec![], rng: rng.clone(), book: book.clone(), flaw, lives: 0, backup: vec![], last: String::new(), whose: BTreeMap::new(), portion: (usize::MAX, Duration::MAX), open: if asks { vec![BTreeMap::new()] } else { vec![] } };
    let r = |n: usize| rng.borrow_mut().below(n);
    let g = if many { 2 + r(2) } else { 1 };
    let n = g + 1 + (r(4) == 0) as usize;
    let (crash, race, busy) = (if r(2) == 0 { 0 } else { 30 }, if r(2) == 0 { 0 } else { 200 }, if r(2) == 0 { 0 } else { 100 });
    let names: BTreeMap<u64, String> = (1..9).map(|i| (i, format!("D{i}"))).collect();
    let helps = r(2) == 0; // whether people do anything in the copies
    for d in 0..n {
        let core = Core { me: d as u64 + 1, names: names.clone(), flaw, gives: d == 0 && !many, kept: d < g && many, keep: d >= g, joining: d >= g, ..Default::default() };
        let w = World { unsure: BTreeSet::new(), name: d + 1, fs: Fs::default(), undo: vec![], saved: (core.clone(), vec![]), durable: (core.clone(), vec![]), mirror: core, rng: rng.clone(), book: book.clone(), crash, race: if d >= g && !helps { 0 } else { race }, busy, gap: r(2) == 0, numbers: r(4) != 0, reuse: r(3) == 0, coarse: r(5) == 0,
            drift: [0, 0, -1_000_000, 1_000_000][r(4)], inos: d as u64 * 1_000_000, vacated: BTreeMap::new(), tight: r(2) == 0, quiet: false, tally: 0, away: false, dark: None, late: vec![], late_saved: vec![], late_durable: vec![], pages: vec![], traces: vec![], looked: 0, low: 0, known: Noted::default() };
        c.devs.push(Dev { eng: None, w: Some(w) });
        c.start(d, false);
    }
    let fail = |c: &Case, why: String| -> String {
        let mut s = format!("seed {seed}: {why}\n  devices {n}, crash {crash}, race {race}, busy {busy}\n");
        for l in &c.book.borrow().said { s += &format!("    {l}\n"); }
        for d in 0..c.devs.len() { s += &format!("  D{} has {:?}\n", d + 1, c.tree(d)); }
        if std::env::var("ONLY").is_ok() { for d in 0..c.devs.len() { let e = c.devs[d].eng.as_ref().unwrap(); s += &format!("  D{} knows\n", d + 1); for (i, r) in &e.core.recs { s += &format!("     {:02x}{:02x} {:?} place {:?} body {:?}\n", i[0], i[1], r.dir, r.place.live, r.body.live.iter().map(|b| (b.0, what(&b.1.hash), b.1.by)).collect::<Vec<_>>()); } for (k, e) in &e.core.index { s += &format!("     index {k} {:02x}{:02x} {} {:?}\n", e.id[0], e.id[1], what(&e.hash), e.main); } } }
        s
    };
    let all = |c: &Case, d: usize| -> BTreeMap<String, u64> { c.devs[d].eng.as_ref().unwrap().disk.fs.files.iter().map(|(k, f)| (k.clone(), f.1.what)).collect() };
    // what each copy has had, what was written over where it came from, what a person threw away in the copy, and what is known to be deleted
    let (mut had, mut over, mut thrown, mut gone) = (vec![BTreeSet::new(); n], BTreeSet::new(), vec![BTreeSet::new(); n], BTreeSet::new());
    // what is known to be deleted. A power cut where it comes from can take such knowledge back: then only what is still known counts
    let mut cuts = 0;
    let note = |c: &Case, gone: &mut BTreeSet<u64>, cuts: &mut usize| {
        let n = c.book.borrow().said.iter().filter(|s| s.contains("POWER CUT") && (1..=g).any(|d| s.starts_with(&format!("D{d} ")))).count();
        if n > *cuts { *cuts = n; gone.clear(); }
        for e in &c.devs { for r in e.eng.as_ref().unwrap().core.recs.values() { for p in &r.place.live { if let Place::Gone { over, .. } = &p.1 { gone.extend(over.iter().map(what)); } } } }
    };
    let steps = 5 + r(80);
    for step in 0..=steps {
        let last = step == steps;
        let d = r(n);
        let before = all(&c, d);
        let mut person = false;
        if last { // everybody is connected and has time
            for e in &mut c.devs { let w = &mut e.eng.as_mut().unwrap().disk; w.away = false; w.quiet = true; }
            // what is to be kept comes back from a copy
            if asks { for d in 0..n { c.answer(d); } for x in 0..g { for i in 0..4 { let mut w = BTreeSet::new(); c.act(x, |e| { e.scan(usize::MAX)?; w = e.apply()?.waiting; Ok(()) }); for o in 0..n { if o != x { c.give(o, x, &w); } }
                if i == 2 { for h in &w { if (0..n).all(|o| o == x || !c.devs[o].eng.as_ref().unwrap().disk.holds(h)) { c.devs[x].eng.as_mut().unwrap().core.give_up(h); } } } } } }
        } else if asks && r(4) == 0 {
            if r(3) == 0 { c.answer(d); } else { let t = c.devs[d].eng.as_mut().unwrap().disk.now(); c.act(d, |e| e.ask(t).map(|_| ())); }
        } else { match r(100) {
            0..40 => if (d < g || helps && r(4) == 0) && !c.devs[d].eng.as_ref().unwrap().disk.away { c.devs[d].eng.as_mut().unwrap().disk.person(); person = true; },
            40..60 => c.act(d, |e| e.scan(usize::MAX).map(|_| ())),
            60..80 => { let mut w = BTreeSet::new(); c.act(d, |e| { w = e.apply()?.waiting; Ok(()) }); let from = if many { r(g) } else { 0 }; if d != from { c.give(from, d, &w); if r(2) == 0 { c.act(d, |e| e.apply().map(|_| ())); } } }
            80..92 => { let from = if many { r(g) } else { 0 }; if d != from { let part = [1000, 1000, 300][r(3)]; c.tell(from, d, part); } }
            92..96 => { let p = r(2) == 0; c.start(d, p); }
            _ => { let w = &mut c.devs[d].eng.as_mut().unwrap().disk; w.away = !w.away; let s = if w.away { "DRIVE UNPLUGGED" } else { "drive back" }; w.say(s.into()); }
        } }
        let after = all(&c, d);
        let here: BTreeSet<u64> = after.values().copied().collect();
        // also in the midst of the engine's work somebody may have saved: whatever goes while its name stays was written over
        if d < g { for (k, w) in &before { if !here.contains(w) && after.contains_key(k) { over.insert(*w); } } }
        if d >= g { let b = book.borrow(); if person { for w in before.values() { if !here.contains(w) { thrown[d].insert(*w); } } } thrown[d].extend(b.replaced.iter().filter(|w| before.values().any(|x| x == *w) && !here.contains(w))); }
        // it followed a change before it could know that the old contents were deleted at another place: they are in its history
        if d >= g && !person { let e = c.devs[d].eng.as_ref().unwrap(); for w in before.values().filter(|w| !here.contains(w)) {
            let h = hash(*w);
            if !e.core.recs.values().any(|r| r.dead.iter().any(|b| b.hash == h) || r.place.live.iter().any(|p| matches!(&p.1, Place::Gone { over, .. } if over.contains(&h)))) { thrown[d].insert(*w); }
        } }
        if d == 0 && !many && !person && !last && before != after && !before.iter().all(|(k, w)| after.get(k) == Some(w) || asks && here.contains(w) /* what comes back may meet something new of that name */ || book.borrow().replaced.contains(w)) { return Err(fail(&c, "the engine changed something where it only gives".into())); }
        for d in g..n { had[d].extend(all(&c, d).into_values()); }
        note(&c, &mut gone, &mut cuts);
    }
    let given = all(&c, 0);
    let (mut calm, mut quiet) = (false, 0);
    for round in 0..60 {
        let mut still = true;
        for d in 0..n {
            let mut waiting = BTreeSet::new();
            let before: BTreeMap<u64, Id> = if d >= g { c.devs[d].eng.as_ref().unwrap().core.index.values().map(|e| (what(&e.hash), e.id)).collect() } else { BTreeMap::new() };
            c.act(d, |e| { let l = e.scan(usize::MAX)?; let mut a = e.apply()?; let mut round = 0; while a.more { still = false; a = e.apply()?; round += 1; assert!(round < 3000, "goes round in a circle"); } still &= l.changes == 0 && a.done == 0 && a.waiting.is_empty() && !a.look && !a.more; waiting = a.waiting; Ok(()) });
            // somebody wrote a newer version of that very file although it had been deleted elsewhere: the copy follows, and has the older one in its history
            { let e = c.devs[d].eng.as_ref().unwrap(); let here: BTreeSet<u64> = all(&c, d).into_values().collect(); for (w, id) in before { let h = hash(w);
                let followed = e.core.recs.get(&id).is_some_and(|r| r.is_somewhere() && !r.body.live.iter().any(|b| b.1.hash == h) && r.past.contains(&h[..8].try_into().unwrap()));
                if !here.contains(&w) && followed && !e.core.recs.values().any(|r| r.dead.iter().any(|b| b.hash == h) || r.place.live.iter().any(|p| matches!(&p.1, Place::Gone { over, .. } if over.contains(&h)))) && e.disk.fs.taken.values().any(|n| n.what == w) { thrown[d].insert(w); }
            } }
            if d > 0 || many {
                for o in 0..if many { n } else { 1 } { if o != d { c.give(o, d, &waiting); } }
                if round > 5 { for h in &waiting { if (0..if many { n } else { 1 }).all(|o| o == d || !c.devs[o].eng.as_ref().unwrap().disk.holds(h)) { c.devs[d].eng.as_mut().unwrap().core.give_up(h); } } }
                had[d].extend(all(&c, d).into_values());
            }
            if d < g { for o in 0..n { if o != d { c.tell(d, o, 1000); } } }
            note(&c, &mut gone, &mut cuts);
        }
        // where several tell each other, the last word may have come after the last look
        quiet = if still { quiet + 1 } else { 0 };
        if quiet > many as usize { calm = true; break; }
    }
    let given = if many { all(&c, 0) } else { given };
    if !calm { return Err(fail(&c, "does not come to rest".into())); }
    for d in 1..g { if c.tree(d) != c.tree(0) { return Err(fail(&c, format!("D1 and D{} differ", d + 1))); } }
    if !asks && all(&c, 0) != given || !given.values().all(|w| all(&c, 0).values().any(|x| x == w)) { return Err(fail(&c, format!("changed where it only gives: it was {given:?}"))); }
    for d in g..n {
        let t = all(&c, d);
        let here: BTreeSet<u64> = t.values().copied().collect();
        for (k, w) in &given { if !here.contains(w) { return Err(fail(&c, format!("D{} does not have {k}: {w}", d + 1))); } }
        for w in &had[d] { if w % 7 != 0 /* an empty file is nothing to keep */ && gone.contains(w) && !over.contains(w) && !thrown[d].contains(w) && !here.contains(w) { return Err(fail(&c, format!("LOST from the copy D{}: {w}, which was deleted where it came from", d + 1))); } }
    }
    // the last one takes part like the others from now on: all that lies there goes to everybody
    if many {
        let lay: BTreeSet<u64> = all(&c, n - 1).into_values().chain(given.values().copied()).collect();
        c.devs[n - 1].eng.as_ref().unwrap().disk.say("TAKES PART from now on".into());
        { let k = &mut c.devs[n - 1].eng.as_mut().unwrap().core; (k.keep, k.again) = (false, true); }
        let mut calm = 0;
        for round in 0..60 {
            let mut still = true;
            for d in 0..n {
                let mut waiting = BTreeSet::new();
                c.act(d, |e| { let l = e.scan(usize::MAX)?; let mut a = e.apply()?; while a.more { still = false; a = e.apply()?; } still &= l.changes == 0 && a.done == 0 && a.waiting.is_empty() && !a.look; waiting = a.waiting; Ok(()) });
                for o in 0..n { if o != d { c.give(o, d, &waiting); if d < g || d == n - 1 { c.tell(d, o, 1000); } } }
                if round > 5 { for h in &waiting { if (0..n).all(|o| o == d || !c.devs[o].eng.as_ref().unwrap().disk.holds(h)) { c.devs[d].eng.as_mut().unwrap().core.give_up(h); } } }
            }
            if still { calm += 1; } else { calm = 0; }
            if calm == 2 { break; }
        }
        if calm < 2 { return Err(fail(&c, "does not come to rest after one takes part again".into())); }
        for d in (0..g).chain([n - 1]) {
            if c.tree(d) != c.tree(0) { return Err(fail(&c, format!("D1 and D{} differ after one takes part again", d + 1))); }
            let here: BTreeSet<u64> = all(&c, d).into_values().collect();
            if let Some(w) = lay.iter().find(|w| *w % 7 != 0 && !here.contains(w)) { return Err(fail(&c, format!("GONE from D{} when one takes part again: {w}", d + 1))); }
        }
    }
    let kept = (g..n).map(|d| { let t = all(&c, d); t.len().saturating_sub(given.len()) as u64 }).sum();
    Ok(kept)
}
/// Many worlds with safe copies. ONLY plays one again.
#[test]
fn safe_copies() { copies(false, false) }
#[test]
fn questions_and_copies() { copies(true, false) }
/// Several share a folder, and others only receive.
#[test]
fn receivers() { copies(false, true) }
#[test]
fn questions_and_receivers() { copies(true, true) }
fn copies(asks: bool, many: bool) {
    let run_copy = |seed, flaw| copy_world(seed, flaw, asks, many);
    let get = |k: &str, d: u64| std::env::var(k).ok().and_then(|x| x.parse().ok()).unwrap_or(d);
    let (cases, seed, flaw) = (get("CASES", 3000), get("SEED", 1), Flaw(get("FLAW", 0) as u32));
    if let Ok(s) = std::env::var("ONLY") { match run_copy(s.parse().unwrap(), flaw) { Ok(_) => println!("fine"), Err(e) => panic!("{e}") } return; }
    let threads = std::thread::available_parallelism().map_or(4, |n| n.get()).min(12) as u64;
    let (bad, kept) = (std::sync::Mutex::new(None::<(usize, String)>), std::sync::atomic::AtomicU64::new(0));
    let (t, wrong) = (std::time::Instant::now(), std::sync::atomic::AtomicU64::new(0));
    std::thread::scope(|s| for i in 0..threads { let (bad, kept, wrong) = (&bad, &kept, &wrong); s.spawn(move || for c in (i..cases).step_by(threads as usize) {
        let sd = apart(seed.wrapping_mul(1_000_000_007).wrapping_add(c));
        let r = std::panic::catch_unwind(|| run_copy(sd, flaw)).unwrap_or_else(|e| Err(format!("seed {sd}: panic {:?}", e.downcast_ref::<String>().map(|s| s.as_str()).or(e.downcast_ref::<&str>().copied()))));
        match r { Ok(k) => { kept.fetch_add(k, std::sync::atomic::Ordering::Relaxed); }, Err(e) => { wrong.fetch_add(1, std::sync::atomic::Ordering::Relaxed); println!("wrong: {}", e.lines().next().unwrap_or("")); let mut b = bad.lock().unwrap(); let l = e.lines().count(); if b.as_ref().is_none_or(|x| l < x.0) { *b = Some((l, e)); } } }
    }); });
    println!("{cases} worlds with safe copies, seed {seed}, {:.1} s: {} files kept that were deleted where they came from, {} went wrong", t.elapsed().as_secs_f64(), kept.into_inner(), wrong.into_inner());
    if let Some((_, e)) = bad.into_inner().unwrap() { panic!("shortest failure:\n{e}"); }
}
/// Rules that the worlds cannot judge, on the real disk: with each rule it goes well, without it it does not.
#[test]
fn rules_on_the_disk() {
    use joyportal_sync::disk::RealDisk;
    let base = std::env::temp_dir().join(format!("joyportal-test-rules-{}", std::process::id()));
    let _ = std::fs::remove_dir_all(&base);
    let rest = || std::thread::sleep(std::time::Duration::from_millis(30));
    type Two = Vec<(Engine<RealDisk>, std::path::PathBuf)>;
    let pair = |rule: u32, flaw: u32, first: &[(&str, &[u8])]| -> Two {
        let mut devs = vec![];
        for me in [1u64, 2] {
            let root = base.join(format!("{rule}-{flaw}-{me}"));
            std::fs::create_dir_all(&root).unwrap();
            RealDisk::make(&root, [5; 16], me, false).unwrap();
            let (mut core, plans, mut disk) = RealDisk::open(&root, [5; 16], &root.with_extension("count")).unwrap();
            (core.flaw, disk.rest) = (Flaw(flaw), (0, 0));
            devs.push((Engine::open(core, plans, disk, me << 20).unwrap(), root));
        }
        for (p, b) in first { let p = devs[0].1.join(p); std::fs::create_dir_all(p.parent().unwrap()).unwrap(); std::fs::write(p, b).unwrap(); }
        rest();
        devs[0].0.scan(9).unwrap();
        for (id, r) in devs[0].0.core.recs.clone() { devs[1].0.core.merge(id, &r); }
        for (_, b) in first { devs[1].0.disk.arrived_small(b).unwrap(); }
        devs[1].0.scan(9).unwrap();
        devs[1].0.apply().unwrap();
        for (p, b) in first { assert_eq!(std::fs::read(devs[1].1.join(p)).unwrap(), *b); }
        devs
    };
    let tell = |from: usize, to: usize, d: &mut Two| { for (id, r) in d[from].0.core.recs.clone() { d[to].0.core.merge(id, &r); } };
    // changed and then deleted here, only renamed there: what was renamed stays
    for flaw in [0, 102] {
        let mut d = pair(102, flaw, &[("a.md", b"the old one")]);
        std::fs::write(d[0].1.join("a.md"), b"something else").unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        std::fs::remove_file(d[0].1.join("a.md")).unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        std::fs::rename(d[1].1.join("a.md"), d[1].1.join("mine.md")).unwrap();
        rest();
        d[1].0.scan(9).unwrap();
        tell(0, 1, &mut d);
        d[1].0.apply().unwrap();
        tell(1, 0, &mut d);
        d[0].0.disk.arrived_small(b"the old one").unwrap();
        d[0].0.apply().unwrap();
        for x in &d { assert_eq!(std::fs::read(x.1.join("mine.md")).is_ok_and(|b| b == b"the old one"), flaw == 0, "mistake {flaw}"); }
    }
    { // whether a file still is what its name says is asked of what lies there now, and not of what lay there before
        let good = |n: u8| { let mut b = b"\xff\xd8\xff\xe0".to_vec(); b.extend([n; 90]); b };
        let mut d = pair(88, 0, &[("a.jpg", &good(1))]);
        std::fs::write(d[1].1.join("a.jpg"), [7u8; 80]).unwrap();
        rest();
        d[1].0.scan(9).unwrap();
        tell(1, 0, &mut d);
        d[0].0.disk.arrived_small(&[7u8; 80]).unwrap();
        let opened = d[0].0.disk.opened;
        d[0].0.apply().unwrap();
        // what has just come is known, so no file is opened again for it: that takes longer than all the rest where a scanner watches
        assert_eq!((d[0].0.disk.opened, d[0].0.core.strange.contains(blake3::hash(&[7u8; 80]).as_bytes())), (opened, true));
        std::fs::write(d[0].1.join("a.jpg"), good(2)).unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        tell(0, 1, &mut d);
        d[1].0.disk.arrived_small(&good(2)).unwrap();
        d[1].0.apply().unwrap();
        assert_eq!(std::fs::read(d[1].1.join("a.jpg")).unwrap(), good(2));
        let odd = |b: &[u8]| d[1].0.core.strange.contains(blake3::hash(b).as_bytes());
        assert_eq!((odd(&[7u8; 80]), odd(&good(2))), (true, false), "what is good again is taken for damaged");
    }
    let sum = |b: &[u8]| *blake3::hash(b).as_bytes();
    let body = |b: &[u8], by: u64| Body { hash: sum(b), size: b.len() as u64, mtime: 5, by };
    // a file with two versions, on both devices; and under which name each of them lies
    let two = |rule: u32, flaw: u32| -> (Two, Id, String, String) {
        let mut d = pair(rule, flaw, &[("a.md", b"one")]);
        let id = d[0].0.core.index["a.md"].id;
        d[0].0.core.again(id, "a.md", body(b"three", 2));
        tell(0, 1, &mut d);
        for i in 0..2 { d[i].0.disk.arrived_small(b"three").unwrap(); d[i].0.apply().unwrap(); }
        let at = |b: &[u8]| d[1].0.core.index.iter().find(|x| x.1.hash == sum(b)).unwrap().0.clone();
        let (one, three) = (at(b"one"), at(b"three"));
        (d, id, one, three)
    };
    for flaw in [0, 99] { // deleted and asked about, and its name used again: a device that only receives keeps the old one too
        let mut d = pair(99, flaw, &[("a.md", b"one")]);
        (d[0].0.core.kept, d[1].0.core.keep) = (true, true);
        std::fs::remove_file(d[0].1.join("a.md")).unwrap();
        rest();
        d[0].0.ask(0).unwrap();
        assert_eq!(d[0].0.core.asked.files.len(), 1);
        std::fs::write(d[0].1.join("a.md"), b"another file").unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        tell(0, 1, &mut d);
        d[1].0.disk.arrived_small(b"another file").unwrap();
        d[1].0.apply().unwrap();
        let there = |b: &[u8]| std::fs::read_dir(&d[1].1).unwrap().flatten().any(|e| std::fs::read(e.path()).is_ok_and(|x| x == b));
        assert_eq!((there(b"another file"), there(b"one")), (true, flaw == 0), "mistake {flaw}");
    }
    for flaw in [0, 101] { // of two versions one was deleted, and a device that only receives still has it: it stays when this one takes part again,
        // also if it had not come to that yet
        let (mut d, _, _, three) = two(101, flaw);
        d[1].0.core.keep = true;
        std::fs::remove_file(d[0].1.join(&three)).unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        tell(0, 1, &mut d);
        let there = |d: &Two| std::fs::read_dir(&d[1].1).unwrap().flatten().any(|e| std::fs::read(e.path()).is_ok_and(|x| x == b"three"));
        (d[1].0.core.keep, d[1].0.core.again) = (false, true);
        d[1].0.scan(9).unwrap();
        d[1].0.apply().unwrap();
        assert_eq!(there(&d), flaw == 0, "mistake {flaw}");
    }
    for flaw in [0, 14] { // a file that has just been changed is not even touched for a moment: it is looked at first
        let mut d = pair(14, flaw, &[("a.md", b"one")]);
        std::fs::write(d[0].1.join("a.md"), b"two, and longer").unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        tell(0, 1, &mut d);
        d[1].0.disk.arrived_small(b"two, and longer").unwrap();
        std::fs::write(d[1].1.join("a.md"), b"just now").unwrap();
        d[1].0.apply().unwrap();
        assert_eq!(std::fs::read(d[1].1.join("a.md")).unwrap(), b"just now");
        assert_eq!(d[1].0.core.index["a.md"].hash == sum(b"one"), flaw == 0, "mistake {flaw}");
    }
    for flaw in [0, 56] { // a program writes on into a file of a safe copy just while it is moved: what was given stays
        let mut d = pair(56, flaw, &[("a.md", b"one")]);
        d[1].0.core.keep = true;
        d[1].0.core.rescued("a.md", body(b"own", 2));
        let c = &d[1].0.core;
        assert_eq!(c.recs[&c.index["a.md"].id].body.live.iter().any(|b| b.1.hash == sum(b"one")), flaw == 0, "mistake {flaw}");
    }
    for flaw in [0, 61] { // two that both were the main one: the one that lies at the plain name keeps it, else they change places for ever
        let mut d = pair(61, flaw, &[("a.md", b"one")]);
        let id = d[0].0.core.index["a.md"].id;
        std::fs::write(d[0].1.join("a.md"), b"two, and longer").unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        d[0].0.core.again(id, "a.md", body(b"three", 2));
        tell(0, 1, &mut d);
        let mut e = d[1].0.core.index["a.md"].clone();
        (e.path, e.hash) = ("a (2).md".into(), sum(b"nine"));
        d[1].0.core.index.insert("a (2).md".into(), e);
        assert_eq!(d[1].0.core.plan().iter().any(|o| matches!(o, Op::Swap { key, .. } if key == "a.md")), flaw == 0, "mistake {flaw}");
    }
    for flaw in [0, 65] { // what is put back takes the place of the version that lies there, and not of the other one
        let (mut d, id, one, three) = two(65, flaw);
        let (first, second) = if d[1].0.core.index[&one].main { (sum(b"one"), three) } else { (sum(b"three"), one) };
        d[1].0.core.bring_back(id, &second, body(b"older", 2), None, false);
        assert_eq!(d[1].0.core.recs[&id].body.live.iter().any(|b| b.1.hash == first), flaw == 0, "mistake {flaw}");
    }
    for flaw in [0, 73] { // deleted on one device, moved and then changed on the other: it does not come back once more
        let mut d = pair(73, flaw, &[("a.md", b"one")]);
        std::fs::remove_file(d[0].1.join("a.md")).unwrap();
        d[0].0.scan(9).unwrap();
        std::fs::rename(d[1].1.join("a.md"), d[1].1.join("b.md")).unwrap();
        rest();
        d[1].0.scan(9).unwrap();
        tell(0, 1, &mut d);
        std::fs::write(d[1].1.join("b.md"), b"two, and longer").unwrap();
        std::fs::write(d[0].1.join("a.md"), b"new").unwrap();
        rest();
        for i in 0..2 { d[i].0.scan(9).unwrap(); }
        for i in 0..2 { tell(i, 1 - i, &mut d); }
        for i in 0..2 { assert_eq!(!d[i].0.core.view().0.values().any(|x| x.hash == sum(b"one")), flaw == 0, "mistake {flaw}"); }
    }
    for flaw in [0, 77] { // somebody said the same contents once more, and then gave up on them: who has them still has them
        let (mut d, id, one, three) = two(77, flaw);
        std::fs::remove_file(d[0].1.join(d[0].0.core.index[&three].path.clone())).unwrap();
        d[0].0.core.discard(&three);
        d[0].0.core.again(id, "a.md", body(b"four", 2));
        d[0].0.core.lost(&one);
        d[0].0.core.give_up(&sum(b"one"));
        tell(0, 1, &mut d);
        assert_eq!(d[1].0.core.view().0.values().any(|x| x.hash == sum(b"one")), flaw == 0, "mistake {flaw}");
    }
    let told = |d: &Two| -> Vec<Step> { d[1].0.disk.diary.0.values().flat_map(|s| s.steps.values().flatten().cloned()).collect() };
    for flaw in [0, 79] { // the diary names who made the contents
        let mut d = pair(79, flaw, &[("a.md", b"one")]);
        std::fs::write(d[0].1.join("a.md"), b"two, and longer").unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        tell(0, 1, &mut d);
        d[1].0.disk.arrived_small(b"two, and longer").unwrap();
        d[1].0.apply().unwrap();
        let s: Vec<Step> = told(&d).into_iter().filter(|s| s.now.as_ref().is_some_and(|n| n.hash == sum(b"two, and longer"))).collect();
        assert_eq!((s.len(), s.iter().all(|s| s.by == 1)), (1, flaw == 0), "mistake {flaw}: {s:?}");
    }
    for (flaw, new) in [(0, false), (107, false), (0, true), (107, true)] { // one of two equal files is put back, then the other one is changed: what was put back stays so
        let first: &[(&str, &[u8])] = if new { &[] } else { &[("a.md", b"one"), ("b.md", b"two")] };
        let mut d = pair(if new { 1070 } else { 107 }, flaw, first);
        d[1].0.scan(9).unwrap(); // what was there before is no news
        for n in ["a.md", "b.md"] { std::fs::write(d[1].1.join(n), b"the same").unwrap(); }
        rest();
        d[1].0.scan(9).unwrap();
        let s: Vec<Step> = told(&d).into_iter().filter(|s| s.now.as_ref().is_some_and(|n| n.path == "a.md")).collect();
        assert_eq!(d[1].0.put_back(&s.iter().collect::<Vec<_>>(), 1).unwrap(), [true]);
        std::fs::write(d[1].1.join("b.md"), b"written since").unwrap();
        rest();
        d[1].0.scan(9).unwrap();
        d[1].0.disk.arrived_small(b"one").unwrap();
        d[1].0.apply().unwrap();
        let there: Vec<(String, Vec<u8>)> = d[1].0.core.index.values().map(|e| (e.path.clone(), std::fs::read(d[1].1.join(&e.path)).unwrap())).collect();
        let b = ("b.md".to_string(), b"written since".to_vec());
        assert_eq!(there == if new { vec![b] } else { vec![("a.md".into(), b"one".to_vec()), b] }, flaw == 0, "mistake {flaw}, new {new}: {there:?}");
    }
    for flaw in [0, 80] { // one of two versions was deleted: the diary knows that another one stayed
        let (mut d, _, _, three) = two(80, flaw);
        std::fs::remove_file(d[1].1.join(d[1].0.core.index[&three].path.clone())).unwrap();
        d[1].0.scan(9).unwrap();
        d[1].0.apply().unwrap();
        let s: Vec<Step> = told(&d).into_iter().filter(|s| s.now.is_none()).collect();
        assert_eq!((s.len(), s.iter().all(|s| s.left)), (1, flaw == 0), "mistake {flaw}: {s:?}");
    }
    for flaw in [0, 89] { // the folder of a safe copy that makes room takes no name under which a kept file lies
        let mut d = pair(89, flaw, &[("x/a.md", b"one"), ("x (2)", b"two")]);
        (d[0].0.core.gives, d[1].0.core.keep) = (true, true);
        std::fs::remove_dir_all(d[0].1.join("x")).unwrap();
        std::fs::remove_file(d[0].1.join("x (2)")).unwrap();
        d[0].0.scan(9).unwrap();
        tell(0, 1, &mut d);
        d[1].0.apply().unwrap();
        std::fs::write(d[0].1.join("x"), b"a file").unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        tell(0, 1, &mut d);
        d[1].0.disk.arrived_small(b"a file").unwrap();
        d[1].0.apply().unwrap();
        assert_eq!(std::fs::read(d[1].1.join("x")).unwrap(), b"a file");
        assert_eq!(std::fs::read(d[1].1.join("x (2)")).is_ok_and(|b| b == b"two"), flaw == 0, "mistake {flaw}");
        assert_eq!(std::fs::read(d[1].1.join("x (3)/a.md")).is_ok_and(|b| b == b"one"), flaw == 0, "mistake {flaw}");
    }
    for flaw in [0, 90] { // of two versions the first is deleted, then the other one gets a name of its own: it lies there once, not twice
        let (mut d, _, one, three) = two(90, flaw);
        let (first, second) = if d[1].0.core.index[&one].main { (one, three) } else { (three, one) };
        let second = d[1].0.core.index[&second].path.clone();
        std::fs::remove_file(d[1].1.join(&first)).unwrap();
        d[1].0.scan(9).unwrap();
        std::fs::rename(d[1].1.join(&second), d[1].1.join("mine.md")).unwrap();
        rest();
        d[1].0.scan(9).unwrap();
        d[1].0.apply().unwrap();
        assert_eq!(d[1].0.core.view().0.keys().cloned().collect::<Vec<_>>() == ["mine.md"], flaw == 0, "mistake {flaw}");
        tell(1, 0, &mut d);
        d[0].0.apply().unwrap();
        if flaw == 0 { assert_eq!(d[0].0.core.index.keys().cloned().collect::<Vec<_>>(), ["mine.md"]); }
    }
    for flaw in [0, 91] { // what somebody gave up on lies here under its old name: it is found, and gets the new one
        let mut d = pair(91, flaw, &[("a.md", b"one")]);
        // a copy of a device: the other one takes the file for one that nobody else knows, and gives it a record of its own
        d[0].0.core.alone = BTreeMap::from([(d[0].0.core.life, 0)]);
        std::fs::rename(d[0].1.join("a.md"), d[0].1.join("b.md")).unwrap();
        d[0].0.scan(9).unwrap();
        d[0].0.core.lost("b.md");
        d[0].0.core.give_up(&sum(b"one"));
        tell(0, 1, &mut d);
        d[1].0.apply().unwrap();
        assert_eq!(std::fs::read(d[1].1.join("b.md")).is_ok_and(|b| b == b"one"), flaw == 0, "mistake {flaw}");
    }
    for flaw in [0, 92] { // what somebody gave up on had only been put out of the way here for a moment: it comes back
        let mut d = pair(92, flaw, &[("a.md", b"one")]);
        d[0].0.core.lost("a.md");
        d[0].0.core.give_up(&sum(b"one"));
        // the other one has it in its history at the moment, and is about to put it back
        let e = d[1].0.core.index["a.md"].clone();
        d[1].0.disk.remove(77, &e).unwrap().unwrap();
        d[1].0.core.lost("a.md");
        d[1].0.core.alone.clear();
        d[1].0.told().unwrap();
        tell(0, 1, &mut d);
        d[1].0.apply().unwrap();
        assert_eq!(std::fs::read(d[1].1.join("a.md")).is_ok_and(|b| b == b"one"), flaw == 0, "mistake {flaw}");
    }
    for flaw in [0, 34] { // the newest version is lost for good: the one before it stays
        let mut d = pair(34, flaw, &[("a.md", b"one")]);
        std::fs::write(d[0].1.join("a.md"), b"two, and longer").unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        tell(0, 1, &mut d);
        let w = d[1].0.apply().unwrap().waiting;
        assert_eq!(w.len(), 1);
        for h in &w { d[1].0.core.give_up(h); }
        d[1].0.apply().unwrap();
        d[1].0.scan(9).unwrap();
        d[1].0.apply().unwrap();
        assert_eq!(std::fs::read(d[1].1.join("a.md")).is_ok_and(|b| b == b"one"), flaw == 0, "mistake {flaw}");
    }
    for flaw in [0, 36] { // a folder that is spelled otherwise here: what comes goes into the one that is here
        let mut d = pair(36, flaw, &[("x/a.md", b"a")]);
        std::fs::rename(d[0].1.join("x"), d[0].1.join("X")).unwrap();
        std::fs::write(d[0].1.join("X/b.md"), b"b").unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        tell(0, 1, &mut d);
        let into: Vec<String> = d[1].0.core.plan().into_iter().filter_map(|o| if let Op::Create { item } = o { Some(item.path) } else { None }).collect();
        assert_eq!(into == ["x/b.md"], flaw == 0, "mistake {flaw}: {into:?}");
    }
    for flaw in [0, 37] { // a file gets the name of a program's working file: that is no deletion
        let mut d = pair(37, flaw, &[("a.md", b"one")]);
        std::fs::rename(d[0].1.join("a.md"), d[0].1.join("a.md.tmp")).unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        tell(0, 1, &mut d);
        d[1].0.apply().unwrap();
        assert_eq!(d[1].1.join("a.md").exists(), flaw == 0, "mistake {flaw}");
        assert!(d[0].1.join("a.md.tmp").exists());
    }
    for flaw in [0, 46] { // the person says that it goes: also if it got another name elsewhere meanwhile
        let mut d = pair(46, flaw, &[("a.md", b"one"), ("b.md", b"two")]);
        std::fs::remove_file(d[0].1.join("a.md")).unwrap();
        assert_eq!(d[0].0.ask(1).unwrap().asked, 1);
        std::fs::rename(d[1].1.join("a.md"), d[1].1.join("z.md")).unwrap();
        rest();
        d[1].0.scan(9).unwrap();
        tell(1, 0, &mut d);
        d[0].0.apply().unwrap();
        let shown = d[0].0.core.asked.files.keys().cloned().collect();
        assert_eq!(d[0].0.answer(&shown, &|_| false).unwrap(), 1);
        tell(0, 1, &mut d);
        d[1].0.apply().unwrap();
        assert_eq!(!d[1].1.join("z.md").exists(), flaw == 0, "mistake {flaw}");
    }
    for flaw in [0, 47] { // what is asked about does not come back before the answer
        let mut d = pair(47, flaw, &[("a.md", b"one"), ("b.md", b"two")]);
        std::fs::remove_file(d[0].1.join("a.md")).unwrap();
        d[0].0.ask(1).unwrap();
        assert_eq!(d[0].0.apply().unwrap().waiting.is_empty(), flaw == 0, "mistake {flaw}");
    }
    for flaw in [0] { // a new file keeps its name, also if a folder of that name has just vanished
        let mut d = pair(1049, flaw, &[("x/a.md", b"one"), ("b.md", b"two")]);
        std::fs::rename(d[0].1.join("x/a.md"), d[0].1.join("a.md")).unwrap();
        std::fs::remove_dir(d[0].1.join("x")).unwrap();
        std::fs::remove_file(d[0].1.join("b.md")).unwrap();
        assert_eq!(d[0].0.ask(1).unwrap().asked, 1);
        std::fs::write(d[0].1.join("x"), b"a file").unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        d[0].0.apply().unwrap();
        assert_eq!(d[0].1.join("x").exists(), flaw == 0, "mistake {flaw}");
    }
    for flaw in [0, 52] { // the folders go only after the question has begun: they do not come back empty, and go with the answer
        let mut d = pair(52, flaw, &[("x/e/a.md", b"one"), ("b.md", b"two")]);
        std::fs::create_dir_all(d[0].1.join("x/empty")).unwrap();
        std::fs::remove_file(d[0].1.join("x/e/a.md")).unwrap();
        assert_eq!(d[0].0.ask(1).unwrap().asked, 1);
        std::fs::remove_dir_all(d[0].1.join("x")).unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        d[0].0.apply().unwrap();
        assert_eq!(!d[0].1.join("x").exists(), flaw == 0, "mistake {flaw}");
        tell(0, 1, &mut d);
        d[1].0.apply().unwrap();
        assert!(d[1].1.join("x/e/a.md").exists());
        let shown = d[0].0.core.asked.files.keys().cloned().collect();
        d[0].0.answer(&shown, &|_| false).unwrap();
        for _ in 0..3 { for i in 0..2 { d[i].0.scan(9).unwrap(); d[i].0.apply().unwrap(); tell(i, 1 - i, &mut d); } }
        if flaw == 0 { for i in 0..2 { assert!(!d[i].1.join("x").exists(), "the empty folder stayed on {i}"); } }
    }
    for flaw in [0, 53] { // days after the question a new file gets the old name: the old one is no older version of it, and waits on
        for keep in [true, false] {
            let mut d = pair(53 + keep as u32 * 1000, flaw, &[("a.md", b"one"), ("b.md", b"two")]);
            std::fs::remove_file(d[0].1.join("a.md")).unwrap();
            assert_eq!(d[0].0.ask(1).unwrap().asked, 1);
            d[0].0.core.young = Some(BTreeSet::new());
            std::fs::write(d[0].1.join("a.md"), b"new").unwrap();
            rest();
            d[0].0.scan(9).unwrap();
            d[0].0.apply().unwrap();
            tell(0, 1, &mut d);
            d[1].0.disk.arrived_small(b"new").unwrap();
            d[1].0.apply().unwrap();
            assert_eq!(std::fs::read(d[1].1.join("a.md")).unwrap(), b"new");
            assert_eq!(std::fs::read(d[1].1.join("a (2).md")).is_ok_and(|b| b == b"one"), flaw == 0, "mistake {flaw}");
            if flaw != 0 { continue; }
            let shown: BTreeSet<(String, Id)> = d[0].0.core.asked.files.keys().cloned().collect();
            assert_eq!(shown.first().map(|s| s.0.as_str()), Some("a (2).md"));
            d[0].0.answer(&shown, &|_| keep).unwrap();
            d[0].0.disk.arrived_small(b"one").unwrap();
            for _ in 0..3 { for i in 0..2 { d[i].0.scan(9).unwrap(); d[i].0.apply().unwrap(); tell(i, 1 - i, &mut d); } }
            for i in 0..2 { assert!(d[i].1.join("a (2).md").exists() == keep && std::fs::read(d[i].1.join("a.md")).unwrap() == b"new"); }
        }
    }
    for flaw in [0, 54] { // one says keep, another deletes the same at the same time: it stays
        let mut d = pair(54, flaw, &[("a.md", b"one"), ("b.md", b"two")]);
        for i in 0..2 { std::fs::remove_file(d[i].1.join("a.md")).unwrap(); }
        assert_eq!(d[0].0.ask(1).unwrap().asked, 1);
        let shown = d[0].0.core.asked.files.keys().cloned().collect();
        d[0].0.answer(&shown, &|_| true).unwrap();
        d[1].0.scan(9).unwrap();
        for i in 0..2 { tell(i, 1 - i, &mut d); }
        for i in 0..2 { d[i].0.disk.arrived_small(b"one").unwrap(); d[i].0.apply().unwrap(); assert_eq!(d[i].1.join("a.md").exists(), flaw == 0, "mistake {flaw}"); }
    }
    for flaw in [0, 49, 55] { // on a device that only gives a file gets the name of the vanished folder: that is no answer
        let mut d = pair(1055, flaw, &[("x/e/a.md", b"one"), ("b.md", b"two")]);
        d[0].0.core.gives = true;
        std::fs::remove_dir_all(d[0].1.join("x")).unwrap();
        assert_eq!(d[0].0.ask(1).unwrap().asked, 1);
        std::fs::write(d[0].1.join("x"), b"a file").unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        d[0].0.apply().unwrap();
        assert_eq!(d[0].1.join("x").is_file(), flaw != 49, "mistake {flaw}");
        if flaw == 49 { continue; }
        assert_eq!(d[0].0.core.asked.files.keys().map(|k| k.0.as_str()).collect::<Vec<_>>(), if flaw == 0 { vec!["x (2)/e/a.md"] } else { vec![] }, "mistake {flaw}");
        tell(0, 1, &mut d);
        d[1].0.disk.arrived_small(b"a file").unwrap();
        d[1].0.apply().unwrap();
        assert_eq!(d[1].1.join("x (2)/e/a.md").exists() && d[1].1.join("x").is_file() , flaw == 0, "mistake {flaw}");
    }
    for flaw in [0, 48] { // of two versions one is copied over the other, and its own name vanishes: that is no question, it lies here
        let mut d = pair(48, flaw, &[("a.md", b"one"), ("b.md", b"two")]);
        for (i, new) in [b"mine".as_slice(), b"yours"].into_iter().enumerate() { std::fs::write(d[i].1.join("a.md"), new).unwrap(); rest(); d[i].0.scan(9).unwrap(); }
        tell(1, 0, &mut d);
        for b in [b"mine".as_slice(), b"yours"] { d[0].0.disk.arrived_small(b).unwrap(); }
        d[0].0.apply().unwrap();
        let other = std::fs::read_dir(&d[0].1).unwrap().flatten().map(|f| f.file_name().into_string().unwrap()).find(|n| n.starts_with("a (")).expect("a second version");
        let held = std::fs::read(d[0].1.join(&other)).unwrap();
        rest();
        std::fs::write(d[0].1.join("a.md"), &held).unwrap();
        std::fs::remove_file(d[0].1.join(&other)).unwrap();
        rest();
        d[0].0.ask(1).unwrap();
        d[0].0.apply().unwrap();
        assert_eq!(std::fs::read(d[0].1.join("a.md")).is_ok_and(|b| b == held), flaw == 0, "mistake {flaw}");
    }
    for flaw in [0, 50] { // much is to be deleted, and somebody wrote a note: the note comes first
        let mut d = pair(50, flaw, &[("a.md", b"one"), ("b.md", b"two"), ("c.md", b"three"), ("d.md", b"four")]);
        for n in ["a.md", "b.md", "c.md"] { std::fs::remove_file(d[0].1.join(n)).unwrap(); }
        std::fs::write(d[0].1.join("new.md"), b"new").unwrap();
        rest();
        d[0].0.scan(9).unwrap();
        tell(0, 1, &mut d);
        d[1].0.disk.arrived_small(b"new").unwrap();
        d[1].0.portion = (1, Duration::ZERO);
        assert!(d[1].0.apply().unwrap().more);
        assert_eq!(d[1].1.join("new.md").exists(), flaw == 0, "mistake {flaw}");
        while d[1].0.apply().unwrap().more {}
        assert!(["a.md", "b.md", "c.md"].iter().all(|n| !d[1].1.join(n).exists()) && d[1].1.join("new.md").exists() && d[1].1.join("d.md").exists());
    }
    for flaw in [0, 38] { // kept again after a while: what lies here stays, also if it was deleted elsewhere before
        let mut d = pair(38, flaw, &[("a.md", b"one")]);
        std::fs::remove_file(d[1].1.join("a.md")).unwrap();
        d[1].0.scan(9).unwrap();
        tell(1, 0, &mut d);
        d[0].0.core.again = true;
        d[0].0.scan(9).unwrap();
        d[0].0.apply().unwrap();
        assert_eq!(d[0].1.join("a.md").exists(), flaw == 0, "mistake {flaw}");
    }
    let _ = std::fs::remove_dir_all(&base);
}
include!("pretend/calm.rs");
