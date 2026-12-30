//! A pretend world: several devices with pretend disks, careless people, crashes, power cuts, old backups, copied computers and
//! wrong clocks, all driven by one number so that any failure can be played again. The engine code is the real one.
//!
//! Judged by a book-keeper who knows only what people did: which contents they wrote, replaced and deleted.
//!   CASES=100000 SEED=1 FLAW=0 cargo test --test pretend -- --nocapture
//! TIGHT=1: few names and short stories, so that rare tangles come often. WILD=1: people also give up wrongly, choose between
//! versions and bring things back from history. In the test `questions` what is missing is often asked about first, and answered later,
//! or only at the very end: some of it is to be kept and the rest goes.
use joyportal_sync::core::*;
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
struct Fs { files: BTreeMap<String, (String, Node)>, dirs: BTreeMap<String, String>, taken: BTreeMap<u64, Node>, staged: BTreeSet<u64> }
#[derive(Clone)]
struct World {
    name: usize, fs: Fs, undo: Vec<Fs>, saved: (Core, Vec<(u64, Op)>), durable: (Core, Vec<(u64, Op)>), mirror: Core,
    rng: Rc<RefCell<Rng>>, book: Rc<RefCell<Book>>, crash: u32, race: u32, busy: u32, gap: bool, numbers: bool, reuse: bool, coarse: bool, drift: i64, inos: u64, vacated: BTreeMap<String, u64>, tight: bool, quiet: bool, tally: u64, away: bool, dark: Option<String>, late: Vec<(u64, Id, String, Hash)>, late_saved: Vec<(u64, Id, String, Hash)>, late_durable: Vec<(u64, Id, String, Hash)>,
}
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
                for f in self.fs.files.keys().filter(|f| f.starts_with(&pre)).cloned().collect::<Vec<_>>() { let (p, n) = self.fs.files.remove(&f).unwrap(); self.unknown(&f); if !self.saved.0.index.contains_key(&f) { self.book.borrow_mut().twice.insert(n.what); } self.vacated.insert(f, n.what); self.person_puts(&format!("{to}{}", &p[d.len()..]), n); }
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
        if self.gap { self.fs.files.remove(&key(old)); self.tick()?; self.before(); }
        if self.gap && !self.quiet && self.rng.borrow_mut().chance(self.race) { // somebody saves a new file in the gap
            let (t, now, ino) = (self.fresh(), self.now(), self.ino());
            let m = self.time(now);
            self.fs.files.insert(key(old), (old.clone(), Node { ino, what: t, mtime: m }));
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
        assert!(self.mirror.recs == core.recs && self.mirror.index == core.index && self.mirror.asked == core.asked, "a change was not marked");
        self.saved = (core.clone(), plans.to_vec());
        self.late_saved = self.late.clone();
        if flush { self.late_durable = self.late.clone(); self.durable = self.saved.clone(); self.tick()?; self.tally = core.count; }
        self.tick()
    }
}

struct Dev { eng: Option<Engine<World>>, w: Option<World> }
struct Case { devs: Vec<Dev>, rng: Rc<RefCell<Rng>>, book: Rc<RefCell<Book>>, flaw: Flaw, lives: u64, backup: Vec<(Core, Vec<(u64, Op)>)>, last: String, portion: (usize, Duration), open: Vec<BTreeMap<(String, Id), u64>> }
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
            // a question that was over, because somebody else had deleted the file, is there again: it is the same one, and was counted
            if let Some(open) = self.open.get_mut(d) { for (k, e) in &w.durable.0.asked.files {
                let elsewhere = |r: &joyportal_sync::core::Rec| r.place.live.iter().any(|p| p.0.life != w.saved.0.life && matches!(&p.1, Place::Gone { over, .. } if over.contains(&e.hash)));
                if !w.saved.0.asked.files.contains_key(k) && w.saved.0.recs.get(&k.1).is_some_and(elsewhere) { open.insert(k.clone(), what(&e.hash)); }
            } }
            let n = w.undo.len();
            if n > 0 { let i = self.rng.borrow_mut().below(n + 1); if i < n { w.fs = w.undo[i].clone(); w.say("(the last moves on the disk are undone)".into()); } }
            w.saved = w.durable.clone();
            w.late_saved = w.late_durable.clone();
            // whatever was put in place in the last moments and changed by the person at once: nobody noted which came from which
            for (_, op) in &w.saved.1 { if let Op::Create { item } | Op::Swap { item, .. } = op { w.book.borrow_mut().twice.insert(what(&item.hash)); } }
        } else { w.durable = w.saved.clone(); w.late_durable = w.late_saved.clone(); }
        w.late = w.late_saved.clone();
        w.undo.clear();
        w.say(if power { "POWER CUT, starts again".into() } else { "starts again".into() });
        for _ in 0..200 {
            let life = self.life();
            let (mut core, plans) = w.saved.clone();
            (core.new_recs, core.new_index, core.new_asked) = Default::default();
            core.asking = None; // the real notebook does not remember that
            w.mirror = core.clone();
            let spare = w.clone();
            match Engine::open(core, plans, w, life) { Ok(mut e) => { e.portion = self.portion; self.devs[d].eng = Some(e); return; } Err(_) => { w = spare; } } // crashed while starting: as if nothing had been written yet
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
    fn tell(&mut self, a: usize, b: usize, part: u32) {
        let (mut recs, mut rest): (Vec<(Id, Rec)>, usize) = (vec![], 0);
        for (i, r) in &self.devs[a].eng.as_ref().unwrap().core.recs { if part == 1000 || self.rng.borrow_mut().chance(part) { recs.push((*i, r.clone())); } else if r.is_somewhere() { rest += 1; } }
        if rest > 0 { recs.retain(|r| r.1.is_somewhere()); } // what is gone is told last
        let e = self.devs[b].eng.as_mut().unwrap();
        for (i, r) in recs { e.core.merge(i, &r); }
        if part == 1000 { e.heard = true; }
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

fn run(seed: u64, flaw: Flaw, tight: bool, wild: bool) -> Result<[u64; 4], String> { world(seed, flaw, tight, wild, false) }
fn world(seed: u64, flaw: Flaw, tight: bool, wild: bool, asks: bool) -> Result<[u64; 4], String> {
    let rng = Rc::new(RefCell::new(Rng(seed)));
    let book = Rc::new(RefCell::new(Book::default()));
    let mut c = Case { devs: vec![], rng: rng.clone(), book: book.clone(), flaw, lives: 0, backup: vec![], last: String::new(), portion: (usize::MAX, Duration::MAX), open: if asks { vec![BTreeMap::new()] } else { vec![] } };
    let r = |n: usize| rng.borrow_mut().below(n);
    let long_ago = asks && seed >> 40 & 1 == 0; // whatever is done comes long after the question
    let (n, turns) = (2 + r(if tight { 2 } else { 3 }), r(4) == 0 && !tight && !asks);
    let (crash, race, busy) = (if r(2) == 0 { 0 } else { 30 }, if turns || r(2) == 0 { 0 } else { 200 }, if r(2) == 0 { 0 } else { 100 });
    let names: BTreeMap<u64, String> = (1..9).map(|i| (i, format!("D{i}"))).collect();
    for d in 0..n {
        let core = Core { me: d as u64 + 1, names: names.clone(), flaw, young: long_ago.then(BTreeSet::new), ..Default::default() };
        let w = World { name: d + 1, fs: Fs::default(), undo: vec![], saved: (core.clone(), vec![]), durable: (core.clone(), vec![]), mirror: core, rng: rng.clone(), book: book.clone(), crash, race, busy, gap: r(2) == 0, numbers: r(4) != 0, reuse: seed.rotate_left(23).is_multiple_of(3), coarse: r(5) == 0,
            drift: [0, 0, -1_000_000, 1_000_000][r(4)], inos: d as u64 * 1_000_000, vacated: BTreeMap::new(), tight, quiet: false, tally: 0, away: false, dark: None, late: vec![], late_saved: vec![], late_durable: vec![] };
        c.devs.push(Dev { eng: None, w: Some(w) });
        if asks { c.portion = [(usize::MAX, Duration::MAX), (1, Duration::ZERO), (3, Duration::ZERO)][r(3)]; }
        c.start(d, false);
    }
    let fail = |c: &Case, why: String| -> String {
        let mut s = format!("seed {seed}: {why}\n  devices {n}, taking turns {turns}, crash {crash}, race {race}, busy {busy}\n");
        for l in &c.book.borrow().said { s += &format!("    {l}\n"); }
        for d in 0..c.devs.len() { s += &format!("  D{} has {:?}\n", d + 1, c.tree(d)); }
        if std::env::var("ONLY").is_ok() { for d in 0..c.devs.len() { let e = c.devs[d].eng.as_ref().unwrap(); s += &format!("  D{} knows\n", d + 1); for (i, r) in &e.core.recs { s += &format!("     {:02x}{:02x} {:?}\n        place {:?}\n        body {:?} seen {:?}\n", i[0], i[1], r.dir, r.place, r.body.live.iter().map(|b| (b.0, what(&b.1.hash))).collect::<Vec<_>>(), r.body.seen); } let mut k = e.core.clone(); s += &format!("     folders {:?} next {:?}\n", e.core.dirs, k.plan()); } }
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
                if o < c.devs.len() { let w = &mut c.devs[o].eng.as_mut().unwrap().disk; for e in w.saved.0.asked.files.values().chain(b.0.asked.files.values()) { for _ in 0..3 { book.borrow_mut().deleted.insert(what(&e.hash)); } } w.say("OLD NOTEBOOK RESTORED".into()); w.only_in_history(); { let mut b = book.borrow_mut(); let all: Vec<u64> = b.written.iter().copied().collect(); b.twice.extend(all); } /* it cannot know what replaced what: both may stay */ w.saved = b.clone(); w.durable = b; c.start(o, false); }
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
            let sd = seed.wrapping_mul(1_000_000_007).wrapping_add(c).wrapping_mul(0x9E3779B97F4A7C15);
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
/// The world, the mistake, whether it is a dense one (TIGHT) and a wild one (WILD), and the rule that was missing.
const ONCE_FAILED: &[(u64, u32, bool, bool, &str)] = &[
    (3906201511096903076, 30, true, false, "news about contents that are here already is believed only after a look at the disk"),
    (13806429367589398586, 0, true, false, "what is there is told before what is gone"),
    (7590073741271189766, 0, true, true, "what was saved in the moment of a choice comes back at once"),
    (5658902582783947851, 18, true, false, "whoever deletes or changes one of two equal files keeps the other"),
    (5487739029483666013, 25, true, true, "whoever keeps one of two equal files keeps its contents, also if they are just being replaced elsewhere"),
    (5798492059868709471, 26, true, true, "whoever really has what somebody gave up on says so and keeps it"),
    (15607587036056790609, 28, true, false, "what was saved in the very moment of a swap is noticed"),
    (10428196994009093960, 6, true, false, "a renamed file is known again"),
    (4200657982963162807, 14, true, true, "before a file is replaced or taken away the disk is asked once more"),
    (16755939076878772656, 19, true, false, "an old notebook that came back is recognized"),
    (8446580539195498698, 32, true, false, "where the system uses file numbers again, an equal number alone does not mean the same file"),
    (1657252800538650993, 33, false, false, "that news holds for a file that is here outlasts a power cut"),
    (5221494757986977677, 31, true, false, "what is saved between the look at a file and its new name is noticed"),
];
#[test]
fn once_failed() {
    let mut blind = vec![];
    for (seed, flaw, tight, wild, what) in ONCE_FAILED {
        if let Err(e) = run(*seed, Flaw(0), *tight, *wild) { panic!("again: {what}\n{e}"); }
        let r = std::panic::catch_unwind(|| run(*seed, Flaw(*flaw), *tight, *wild));
        if *flaw != 0 && matches!(r, Ok(Ok(_))) { blind.push((seed, what)); }
    }
    // and with questions
    for (seed, flaw, tight, wild, what) in ASKED_ONCE_FAILED {
        if let Err(e) = world(*seed, Flaw(0), *tight, *wild, true) { panic!("again: {what}\n{e}"); }
        if matches!(std::panic::catch_unwind(|| world(*seed, Flaw(*flaw), *tight, *wild, true)), Ok(Ok(_))) { blind.push((seed, what)); }
    }
    assert!(blind.is_empty(), "these worlds do not notice any more when a rule is missing: {blind:?}");
}
const ASKED_ONCE_FAILED: &[(u64, u32, bool, bool, &str)] = &[
    (18161331936534475651, 51, true, true, "five versions of one file, and two names went round in a circle"),
    (5231911061532857180, 61, false, true, "eleven versions, two of them the main one, and these two took turns at the plain name for ever"),
    (15656446318659157171, 77, true, true, "kept after a question, then given up, and somebody with the version from before took a new file of that name for it"),
    (14169768722789107651, 78, false, true, "somebody gave up looking for a file, and with that the question about it was gone on another device"),
];

// ---------- safe copies ----------
/// One device gives, one or two others keep a safe copy. Judged by what a person expects of that: nothing ever changes where it comes
/// from; in the end everything that lies there lies in every copy too; and what a copy once had stays in its folder, also when it is
/// deleted where it came from and its name is used again, unless a person wrote over it there or threw it away here.
fn run_copy(seed: u64, flaw: Flaw) -> Result<u64, String> { copy_world(seed, flaw, false) }
fn copy_world(seed: u64, flaw: Flaw, asks: bool) -> Result<u64, String> {
    let rng = Rc::new(RefCell::new(Rng(seed)));
    let book = Rc::new(RefCell::new(Book::default()));
    let mut c = Case { devs: vec![], rng: rng.clone(), book: book.clone(), flaw, lives: 0, backup: vec![], last: String::new(), portion: (usize::MAX, Duration::MAX), open: if asks { vec![BTreeMap::new()] } else { vec![] } };
    let r = |n: usize| rng.borrow_mut().below(n);
    let n = 2 + (r(4) == 0) as usize;
    let (crash, race, busy) = (if r(2) == 0 { 0 } else { 30 }, if r(2) == 0 { 0 } else { 200 }, if r(2) == 0 { 0 } else { 100 });
    let names: BTreeMap<u64, String> = (1..9).map(|i| (i, format!("D{i}"))).collect();
    let helps = r(2) == 0; // whether people do anything in the copies
    for d in 0..n {
        let core = Core { me: d as u64 + 1, names: names.clone(), flaw, gives: d == 0, keep: d > 0, joining: d > 0, ..Default::default() };
        let w = World { name: d + 1, fs: Fs::default(), undo: vec![], saved: (core.clone(), vec![]), durable: (core.clone(), vec![]), mirror: core, rng: rng.clone(), book: book.clone(), crash, race: if d > 0 && !helps { 0 } else { race }, busy, gap: r(2) == 0, numbers: r(4) != 0, reuse: r(3) == 0, coarse: r(5) == 0,
            drift: [0, 0, -1_000_000, 1_000_000][r(4)], inos: d as u64 * 1_000_000, vacated: BTreeMap::new(), tight: r(2) == 0, quiet: false, tally: 0, away: false, dark: None, late: vec![], late_saved: vec![], late_durable: vec![] };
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
        let n = c.book.borrow().said.iter().filter(|s| s.starts_with("D1 POWER CUT")).count();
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
            if asks { for d in 0..n { c.answer(d); } for i in 0..4 { let mut w = BTreeSet::new(); c.act(0, |e| { e.scan(usize::MAX)?; w = e.apply()?.waiting; Ok(()) }); for o in 1..n { c.give(o, 0, &w); }
                if i == 2 { for h in &w { if (1..n).all(|o| !c.devs[o].eng.as_ref().unwrap().disk.holds(h)) { c.devs[0].eng.as_mut().unwrap().core.give_up(h); } } } } }
        } else if asks && r(4) == 0 {
            if r(3) == 0 { c.answer(d); } else { let t = c.devs[d].eng.as_mut().unwrap().disk.now(); c.act(d, |e| e.ask(t).map(|_| ())); }
        } else { match r(100) {
            0..40 => if (d == 0 || helps && r(4) == 0) && !c.devs[d].eng.as_ref().unwrap().disk.away { c.devs[d].eng.as_mut().unwrap().disk.person(); person = true; },
            40..60 => c.act(d, |e| e.scan(usize::MAX).map(|_| ())),
            60..80 => { let mut w = BTreeSet::new(); c.act(d, |e| { w = e.apply()?.waiting; Ok(()) }); if d > 0 { c.give(0, d, &w); if r(2) == 0 { c.act(d, |e| e.apply().map(|_| ())); } } }
            80..92 => if d > 0 { let part = [1000, 1000, 300][r(3)]; c.tell(0, d, part); },
            92..96 => { let p = r(2) == 0; c.start(d, p); }
            _ => { let w = &mut c.devs[d].eng.as_mut().unwrap().disk; w.away = !w.away; let s = if w.away { "DRIVE UNPLUGGED" } else { "drive back" }; w.say(s.into()); }
        } }
        let after = all(&c, d);
        let here: BTreeSet<u64> = after.values().copied().collect();
        // also in the midst of the engine's work somebody may have saved: whatever goes while its name stays was written over
        if d == 0 { for (k, w) in &before { if !here.contains(w) && after.contains_key(k) { over.insert(*w); } } }
        if d > 0 { let b = book.borrow(); if person { for w in before.values() { if !here.contains(w) { thrown[d].insert(*w); } } } thrown[d].extend(b.replaced.iter().filter(|w| before.values().any(|x| x == *w) && !here.contains(w))); }
        // it followed a change before it could know that the old contents were deleted at another place: they are in its history
        if d > 0 && !person { let e = c.devs[d].eng.as_ref().unwrap(); for w in before.values().filter(|w| !here.contains(w)) {
            let h = hash(*w);
            if !e.core.recs.values().any(|r| r.dead.iter().any(|b| b.hash == h) || r.place.live.iter().any(|p| matches!(&p.1, Place::Gone { over, .. } if over.contains(&h)))) { thrown[d].insert(*w); }
        } }
        if d == 0 && !person && !last && before != after && !before.iter().all(|(k, w)| after.get(k) == Some(w) || asks && here.contains(w) /* what comes back may meet something new of that name */ || book.borrow().replaced.contains(w)) { return Err(fail(&c, "the engine changed something where it only gives".into())); }
        for d in 1..n { had[d].extend(all(&c, d).into_values()); }
        note(&c, &mut gone, &mut cuts);
    }
    let given = all(&c, 0);
    let mut calm = false;
    for round in 0..60 {
        let mut still = true;
        for d in 0..n {
            let mut waiting = BTreeSet::new();
            c.act(d, |e| { let l = e.scan(usize::MAX)?; let mut a = e.apply()?; let mut round = 0; while a.more { still = false; a = e.apply()?; round += 1; assert!(round < 3000, "goes round in a circle"); } still &= l.changes == 0 && a.done == 0 && a.waiting.is_empty() && !a.look && !a.more; waiting = a.waiting; Ok(()) });
            if d > 0 {
                c.give(0, d, &waiting);
                if round > 5 { for h in &waiting { if !c.devs[0].eng.as_ref().unwrap().disk.holds(h) { c.devs[d].eng.as_mut().unwrap().core.give_up(h); } } }
                had[d].extend(all(&c, d).into_values());
            } else { for o in 1..n { c.tell(0, o, 1000); } }
            note(&c, &mut gone, &mut cuts);
        }
        if still { calm = true; break; }
    }
    if !calm { return Err(fail(&c, "does not come to rest".into())); }
    if !asks && all(&c, 0) != given || !given.values().all(|w| all(&c, 0).values().any(|x| x == w)) { return Err(fail(&c, format!("changed where it only gives: it was {given:?}"))); }
    for d in 1..n {
        let t = all(&c, d);
        let here: BTreeSet<u64> = t.values().copied().collect();
        for (k, w) in &given { if !here.contains(w) { return Err(fail(&c, format!("D{} does not have {k}: {w}", d + 1))); } }
        for w in &had[d] { if w % 7 != 0 /* an empty file is nothing to keep */ && gone.contains(w) && !over.contains(w) && !thrown[d].contains(w) && !here.contains(w) { return Err(fail(&c, format!("LOST from the copy D{}: {w}, which was deleted where it came from", d + 1))); } }
    }
    let kept = (1..n).map(|d| { let t = all(&c, d); t.len().saturating_sub(given.len()) as u64 }).sum();
    Ok(kept)
}
/// Many worlds with safe copies. ONLY plays one again.
#[test]
fn safe_copies() { copies(false) }
#[test]
fn questions_and_copies() { copies(true) }
fn copies(asks: bool) {
    let run_copy = |seed, flaw| copy_world(seed, flaw, asks);
    let get = |k: &str, d: u64| std::env::var(k).ok().and_then(|x| x.parse().ok()).unwrap_or(d);
    let (cases, seed, flaw) = (get("CASES", 3000), get("SEED", 1), Flaw(get("FLAW", 0) as u32));
    if let Ok(s) = std::env::var("ONLY") { match run_copy(s.parse().unwrap(), flaw) { Ok(_) => println!("fine"), Err(e) => panic!("{e}") } return; }
    let threads = std::thread::available_parallelism().map_or(4, |n| n.get()).min(12) as u64;
    let (bad, kept) = (std::sync::Mutex::new(None::<(usize, String)>), std::sync::atomic::AtomicU64::new(0));
    let (t, wrong) = (std::time::Instant::now(), std::sync::atomic::AtomicU64::new(0));
    std::thread::scope(|s| for i in 0..threads { let (bad, kept, wrong) = (&bad, &kept, &wrong); s.spawn(move || for c in (i..cases).step_by(threads as usize) {
        let sd = seed.wrapping_mul(1_000_000_007).wrapping_add(c).wrapping_mul(0x9E3779B97F4A7C15);
        let r = std::panic::catch_unwind(|| run_copy(sd, flaw)).unwrap_or_else(|e| Err(format!("seed {sd}: panic {:?}", e.downcast_ref::<String>().map(|s| s.as_str()).or(e.downcast_ref::<&str>().copied()))));
        match r { Ok(k) => { kept.fetch_add(k, std::sync::atomic::Ordering::Relaxed); }, Err(e) => { wrong.fetch_add(1, std::sync::atomic::Ordering::Relaxed); println!("wrong: {}", e.lines().next().unwrap_or("")); let mut b = bad.lock().unwrap(); let l = e.lines().count(); if b.as_ref().is_none_or(|x| l < x.0) { *b = Some((l, e)); } } }
    }); });
    println!("{cases} worlds with safe copies, seed {seed}, {:.1} s: {} files kept that were deleted where they came from, {} went wrong", t.elapsed().as_secs_f64(), kept.into_inner(), wrong.into_inner());
    if let Some((_, e)) = bad.into_inner().unwrap() { panic!("shortest failure:\n{e}"); }
}
/// Worlds with a safe copy in which something once went wrong, and the repair. Fine now, and wrong again without it.
const COPIES_ONCE_FAILED: &[(u64, u32, &str)] = &[
    (5862593139663686136, 35, "what was deleted where it came from steps aside in the copy when its name is needed"),
    (13163235621507634721, 39, "also when it was deleted under a name that the copy never heard of"),
    (18206161488299558900, 39, "also when only another file's record still remembers that deletion"),
    (16035557001229194085, 40, "a kept folder steps aside for a file of that name"),
    (10325388946748647856, 41, "a given version stays also when a version made in the copy goes on under that name"),
    (4934111191366958993, 42, "where a file lies now, nothing lies under it any more"),
    (14397638641825920199, 42, "where a folder lies now, no file of that name lies any more"),
    (4903504863000581117, 43, "a given second version stays wanted, whatever name it gets in the copy"),
];
#[test]
fn copies_once_failed() {
    let mut blind = vec![];
    for (seed, flaw, what) in COPIES_ONCE_FAILED {
        if let Err(e) = run_copy(*seed, Flaw(0)) { panic!("again: {what}\n{e}"); }
        if matches!(std::panic::catch_unwind(|| run_copy(*seed, Flaw(*flaw))), Ok(Ok(_))) { blind.push((seed, what)); }
    }
    // a program that writes on into a file of the copy just while it is moved
    if let Err(e) = copy_world(8583905674264713670, Flaw(0), true) { panic!("again: what was given stays\n{e}"); }
    if matches!(std::panic::catch_unwind(|| copy_world(8583905674264713670, Flaw(56), true)), Ok(Ok(_))) { blind.push((&8583905674264713670, &"a program writes on into the copy")); }
    assert!(blind.is_empty(), "these worlds do not notice any more when a rule is missing: {blind:?}");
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
