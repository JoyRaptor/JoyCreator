//! What the folder should look like, worked out from changes alone. No disk, no network and no clock in here.
//!
//! Every file is one record with two separate stories: what is in it (`body`) and where it is (`place`). Records are only
//! ever merged, and merging gives the same result in any order, twice or late. If anything is unsure, both versions stay.
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, BTreeSet};

/// A file's lasting number, made from the path it was born at.
pub type Id = [u8; 16];
/// BLAKE3 of the whole contents.
pub type Hash = [u8; 32];

/// The name of one change: the random name of one run of the engine, and a number within that run.
#[derive(Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Debug, Default, Serialize, Deserialize)]
pub struct Dot {
    /// Random, new at every start, so a copied computer or an old backup cannot repeat a number.
    pub life: u64,
    /// Counts up within that run.
    pub seq: u64,
}

/// How many runs a file remembers. Beyond that a very old version counts as unknown, and then both stay.
const LIVES: usize = 128;

/// A value that several devices may change at once. Nobody's value is dropped unless its replacer had seen it.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct Reg<T> {
    /// The values nobody has replaced. More than one: changed in two places at once.
    pub live: Vec<(Dot, T)>,
    /// Up to which number each run's changes to this value are known here.
    pub seen: Vec<(u64, u64)>,
}
impl<T> Default for Reg<T> {
    fn default() -> Self { Reg { live: vec![], seen: vec![] } }
}
impl<T: Clone + PartialEq> Reg<T> {
    fn saw(&self, d: Dot) -> bool { self.seen.iter().any(|s| s.0 == d.life && s.1 >= d.seq) }
    fn note(&mut self, life: u64, seq: u64) {
        let seq = match self.seen.iter().position(|s| s.0 == life) { Some(i) if self.seen[i].1 >= seq => return, Some(i) => { self.seen.remove(i); seq } None => seq };
        self.seen.push((life, seq));
        while self.seen.len() > LIVES {
            let Some(i) = self.seen.iter().position(|s| self.live.iter().all(|l| l.0.life != s.0)) else { break };
            self.seen.remove(i);
        }
    }
    /// A new value in place of exactly those in `over`.
    fn write(&mut self, over: &[Dot], d: Dot, v: T) {
        self.live.retain(|l| !over.contains(&l.0));
        self.live.push((d, v));
        self.live.sort_by_key(|l| l.0);
        self.note(d.life, d.seq);
    }
    fn drop(&mut self, over: &[Dot]) { self.live.retain(|l| !over.contains(&l.0)); }
    fn dots(&self) -> Vec<Dot> { self.live.iter().map(|l| l.0).collect() }
    /// Merges what another device knows. True if anything changed here.
    fn join(&mut self, o: &Reg<T>) -> bool {
        let mut live: Vec<(Dot, T)> = self.live.iter().filter(|l| o.live.iter().any(|x| x.0 == l.0) || !o.saw(l.0)).cloned().collect();
        live.extend(o.live.iter().filter(|l| !self.saw(l.0)).cloned());
        live.sort_by_key(|l| l.0);
        let before = self.seen.clone();
        let changed = live != self.live;
        self.live = live;
        for &(l, s) in &o.seen { self.note(l, s); }
        changed || before != self.seen
    }
}

/// Where a file is.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub enum Place {
    /// Somebody put it there.
    At {
        /// Where.
        path: String,
        /// The contents the person had in hand. A deletion elsewhere of the same contents does not count against that.
        with: Vec<Hash>,
    },
    /// Deleted, and exactly which contents were deleted. Other contents bring the file back.
    Gone {
        /// Where it was.
        path: String,
        /// The contents the person had in front of them when deleting.
        over: Vec<Hash>,
    },
}
/// What is in a file.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct Body {
    /// BLAKE3 of all of it.
    pub hash: Hash,
    /// Length in bytes.
    pub size: u64,
    /// The file's own time, in billionths of a second since 1970. Only carried and shown; it decides nothing about what is kept.
    pub mtime: i64,
    /// The device it was made on, for the name of a second version.
    pub by: u64,
}
/// All that is known about one file or folder.
#[derive(Clone, Debug, PartialEq, Default, Serialize, Deserialize)]
pub struct Rec {
    /// A folder has only a place.
    pub dir: bool,
    /// Where it is.
    pub place: Reg<Place>,
    /// What is in it.
    pub body: Reg<Body>,
    /// A time set afterwards, without a change of these contents. Apart from the contents, so that it never makes a second version.
    pub time: Reg<(Hash, i64)>,
    /// The beginnings of the fingerprints of earlier contents. Only for a device that joins with an old copy; nothing else rests on it.
    pub past: Vec<[u8; 8]>,
    /// Contents that gave way because their name was used again after a deletion, not because somebody changed them. If it turns out
    /// that somebody had moved or kept them at the same time, they come back, see `mend`. Only the newest few.
    pub dead: Vec<Body>,
    /// Changes with which somebody gave up looking for contents, because nobody within reach had them. Whoever has them after all says
    /// so, see `merge`: giving up must never take away what somebody has.
    pub missed: Vec<Dot>,
}
/// So many earlier contents are remembered for each file.
const PAST: usize = 64;
/// Stands among the changes that nobody could find for these contents, whoever wrote them down, and when. No real change has such a name.
fn sought(h: &Hash) -> Dot { let n = |a: usize| u64::from_be_bytes(h[a..a + 8].try_into().unwrap_or_default()); Dot { life: n(0), seq: n(8) } }
fn short(h: &Hash) -> [u8; 8] { h[..8].try_into().unwrap_or_default() }
struct Group { hash: Hash, size: u64, mtime: i64, by: u64, dots: Vec<Dot> }
impl Rec {
    /// Some place has it, as far as is known.
    pub fn is_somewhere(&self) -> bool { self.place.live.iter().any(|p| matches!(p.1, Place::At { .. })) }
    /// Merges what another device knows about it.
    pub fn join(&mut self, o: &Rec) -> bool {
        self.dir |= o.dir;
        let mut more = false;
        for p in &o.past { more |= self.remember(*p); }
        for b in &o.dead { more |= self.bury(b); }
        for d in &o.missed { more |= self.miss(*d); }
        more | self.place.join(&o.place) | self.body.join(&o.body) | self.time.join(&o.time)
    }
    fn remember(&mut self, p: [u8; 8]) -> bool { if self.past.contains(&p) { return false; } self.past.push(p); if self.past.len() > PAST { self.past.remove(0); } true }
    fn bury(&mut self, b: &Body) -> bool {
        if b.size == 0 || self.dead.iter().any(|x| x.hash == b.hash) { return false; }
        self.dead.push(b.clone());
        self.dead.sort_by_key(|x| (std::cmp::Reverse(x.mtime), x.hash));
        self.dead.truncate(8);
        self.dead.iter().any(|x| x.hash == b.hash)
    }
    fn miss(&mut self, d: Dot) -> bool { if self.missed.contains(&d) { return false; } self.missed.push(d); if self.missed.len() > 32 { self.missed.remove(0); } true }
    /// Whoever had these contents in hand has given them up: of these places, none speaks for them any more.
    fn unclaim(&mut self, seen: &[Dot], d: Dot, h: &Hash) { if self.dead.iter().any(|b| b.hash == *h) { self.let_go(seen, d, h); } }
    fn let_go(&mut self, seen: &[Dot], d: Dot, h: &Hash) {
        let mut with = BTreeSet::new();
        let over: Vec<Dot> = self.place.live.iter().filter(|p| seen.contains(&p.0) && matches!(&p.1, Place::At { with, .. } if with.contains(h))).map(|p| { if let Place::At { with: w, .. } = &p.1 { with.extend(w.iter().filter(|x| *x != h)); } p.0 }).collect();
        // also where nothing else is to be seen any more: a claim that stays would call these contents back again and again
        let Some(path) = self.path().map(String::from).or_else(|| self.place.live.iter().find_map(|p| match &p.1 { Place::At { path, .. } if over.contains(&p.0) => Some(path.clone()), _ => None })) else { return };
        if !over.is_empty() { self.place.write(&over, d, Place::At { path, with: with.into_iter().collect() }); }
    }
    /// Whether somebody has these contents in hand.
    fn claimed(&self, h: &Hash) -> bool { self.place.live.iter().any(|p| matches!(&p.1, Place::At { with, .. } if with.contains(h))) }
    /// These places are replaced by somebody who has only `with` in hand. What else was claimed there, and would be gone without it,
    /// goes on being claimed: a move of one version must never take away the other.
    fn claims(&self, over: &[Dot], with: Hash) -> Vec<Hash> {
        let mut v = vec![with];
        for p in self.place.live.iter().filter(|p| over.contains(&p.0)) {
            let Place::At { with: w, .. } = &p.1 else { continue };
            for h in w { if !v.contains(h) && self.body.live.iter().any(|b| b.1.hash == *h) && self.place.live.iter().any(|q| !over.contains(&q.0) && matches!(&q.1, Place::Gone { over, .. } if over.contains(h))) { v.push(*h); } }
        }
        v
    }
    /// Whether these contents should lie somewhere.
    pub(crate) fn wants(&self, h: &Hash) -> bool { self.placed() && self.shown(h) && self.body.live.iter().any(|b| b.1.hash == *h) }
    /// The run and the number of the change that made these contents.
    pub(crate) fn written_in(&self, h: &Hash) -> (u64, u64) { self.body.live.iter().find(|b| b.1.hash == *h).map_or((0, 0), |b| (b.0.life, b.0.seq)) }
    /// The device that made these contents, by its number; 0 if they are not known. Not always the one that said them last: whoever
    /// deletes one of two equal files says the other once more.
    pub(crate) fn written_by(&self, h: &Hash) -> u64 { self.body.live.iter().find(|b| b.1.hash == *h).map_or(0, |b| b.1.by) }
    /// The run in which it got this name; 0 if nobody gave it, because it only made room for another file.
    pub(crate) fn named_in(&self, path: &str) -> u64 {
        // somebody else may write the folder with other capitals
        let by = |same: &dyn Fn(&str) -> bool| self.place.live.iter().find(|p| matches!(&p.1, Place::At { path: q, with } if same(q) && !with.is_empty())).map(|p| p.0.life);
        by(&|q| q == path).or_else(|| by(&|q| key(q) == key(path))).unwrap_or(0)
    }
    /// The run in which these contents were deleted; 0 if that was not written down, because only one of two versions went.
    pub(crate) fn gone_in(&self, h: &Hash) -> u64 {
        let by = |all: bool| self.place.live.iter().find(|p| matches!(&p.1, Place::Gone { over, .. } if all || over.contains(h))).map(|p| p.0.life);
        // or somebody changed it first and then deleted it
        by(false).or_else(|| by(true).filter(|_| self.path().is_none() && self.past.contains(&short(h)) && !self.dead.iter().any(|b| b.hash == *h))).unwrap_or(0)
    }
    fn placed(&self) -> bool { self.place.live.iter().any(|p| matches!(p.1, Place::At { .. })) }
    fn covered(&self, h: &Hash) -> bool { self.place.live.iter().any(|p| matches!(&p.1, Place::Gone { over, .. } if over.contains(h))) }
    /// Whether somebody really deleted these contents, and did not only give up looking for them.
    fn deleted(&self, h: &Hash) -> bool { self.place.live.iter().any(|p| matches!(&p.1, Place::Gone { over, .. } if over.contains(h)) && !self.missed.contains(&p.0)) }
    /// What says that these contents are gone.
    fn gone_over(&self, h: &Hash) -> Vec<Dot> { self.place.live.iter().filter(|p| matches!(&p.1, Place::Gone { over, .. } if over.contains(h))).map(|p| p.0).collect() }
    /// Whether these contents are to be seen: nobody deleted them, or somebody else had them in hand at the same time.
    fn shown(&self, h: &Hash) -> bool { !self.covered(h) || self.place.live.iter().any(|p| matches!(&p.1, Place::At { with, .. } if with.contains(h))) }
    /// Where it should be, or nothing if it is deleted.
    pub(crate) fn path(&self) -> Option<&str> {
        if !self.dir && !self.body.live.iter().any(|b| self.shown(&b.1.hash)) { return None; }
        let at = self.place.live.iter().rev().find_map(|p| match &p.1 { Place::At { path, .. } => Some(path.as_str()), _ => None });
        if at.is_some() || self.dir { return at; }
        self.place.live.iter().rev().find_map(|p| match &p.1 { Place::Gone { path, .. } => Some(path.as_str()), _ => None })
    }
    /// Its versions, the one that keeps the name first. Equal contents count once.
    fn groups(&self) -> Vec<Group> {
        let mut v: Vec<Group> = vec![];
        for (d, b) in &self.body.live {
            if !self.shown(&b.hash) { continue; }
            match v.iter_mut().find(|g| g.hash == b.hash) {
                Some(g) => { g.dots.push(*d); if (b.mtime, b.by) < (g.mtime, g.by) { g.mtime = b.mtime; g.by = b.by; } }
                None => v.push(Group { hash: b.hash, size: b.size, mtime: b.mtime, by: b.by, dots: vec![*d] }),
            }
        }
        for g in &mut v { if let Some(t) = self.time.live.iter().filter(|t| t.1.0 == g.hash).map(|t| t.1.1).max() { g.mtime = t; } }
        v.sort_by(|a, b| (b.mtime, b.hash).cmp(&(a.mtime, a.hash)));
        v
    }
    /// Somebody puts it there, with these contents in hand. If that ends a deletion, what was deleted stays deleted.
    fn set_at(&mut self, over: &[Dot], d: Dot, path: &str, with: Hash, no: bool) { self.put_at(over, d, path, with, no, true, false) }
    /// `person`: somebody has it in hand, so it stays even if somebody else deletes it at the same time.
    fn put_at(&mut self, over: &[Dot], d: Dot, path: &str, with: Hash, no: bool, person: bool, any: bool) {
        // a deletion that this very step ends does not count any more
        let hidden = self.place.live.iter().any(|p| (!over.contains(&p.0) || any) && matches!(&p.1, Place::Gone { over, .. } if over.contains(&with)));
        let gone: Vec<Dot> = self.body.live.iter().filter(|b| self.place.live.iter().any(|p| over.contains(&p.0) && matches!(&p.1, Place::Gone { over, .. } if b.1.hash != with && over.contains(&b.1.hash))) && (!self.claimed(&b.1.hash) || no)).map(|b| b.0).collect();
        if gone.len() < self.body.live.len() { for b in self.body.live.clone() { if gone.contains(&b.0) { self.bury(&b.1); } } self.body.drop(&gone); }
        let mut all = if no { vec![with] } else { self.claims(over, with) };
        if !person && !hidden { all.retain(|h| *h != with); }
        self.place.write(over, d, Place::At { path: path.into(), with: all });
    }
}

/// What is left out on this device. `*` stands for anything within a name, `**` also across folders, `?` for one sign. Without a `/`
/// it means a name anywhere, with one a place counted from the top. What matches a folder leaves out all that is in it. A `!` in
/// front makes an exception, which always wins. Capitals do not matter.
#[derive(Clone, Default, Debug, PartialEq)]
pub struct Skip(Vec<(bool, Vec<char>)>);
impl Skip {
    /// One pattern each.
    pub fn new<S: AsRef<str>>(all: &[S]) -> Skip {
        Skip(all.iter().map(|s| s.as_ref().trim()).filter(|s| !s.is_empty()).map(|s| { let (no, s) = s.strip_prefix('!').map_or((false, s), |s| (true, s)); let s = key(s.trim_matches('/')); (no, if s.contains('/') { s } else { format!("**/{s}") }.chars().collect()) }).collect())
    }
    /// Whether this place is left out.
    pub fn has(&self, path: &str) -> bool {
        if self.0.is_empty() { return false; }
        let p: Vec<char> = std::iter::once('/').chain(key(path).chars()).collect();
        let ends: Vec<usize> = (1..=p.len()).filter(|i| *i == p.len() || p[*i] == '/').collect();
        let hit = |no: bool| self.0.iter().filter(|x| x.0 == no).any(|(_, m)| ends.iter().any(|e| fits(m, &p[1..*e]) || m.starts_with(&['*', '*', '/']) && fits(&m[3..], &p[1..*e])));
        hit(false) && !hit(true)
    }
}
fn fits(m: &[char], p: &[char]) -> bool {
    match m {
        [] => p.is_empty(),
        ['*', '*', rest @ ..] => (0..=p.len()).any(|i| fits(rest, &p[i..])),
        ['*', rest @ ..] => (0..=p.iter().position(|c| *c == '/').unwrap_or(p.len())).any(|i| fits(rest, &p[i..])),
        ['?', rest @ ..] => p.first().is_some_and(|c| *c != '/') && fits(rest, &p[1..]),
        [c, rest @ ..] => p.first() == Some(c) && fits(rest, &p[1..]),
    }
}

/// What the system says about a file on this disk.
#[derive(Clone, Copy, Debug, Default, Serialize, Deserialize)]
pub struct Stat {
    /// The system's own number for the file; 0 if this disk has none that lasts.
    pub ino: u64,
    /// Length in bytes.
    pub size: u64,
    /// Time of the last change, as this disk stores it.
    pub mtime: i64,
    /// When anything about the file last changed, its name and its date too. No program can set this one, so it betrays an edit that
    /// kept length and date. Only the same or not the same counts; 0 if the disk does not say.
    pub changed: i64,
}
/// `changed` stands apart: a mere rename changes it.
impl PartialEq for Stat { fn eq(&self, o: &Stat) -> bool { (self.ino, self.size, self.mtime) == (o.ino, o.size, o.mtime) } }
impl Eq for Stat {}
impl Stat {
    /// Nothing at all happened to the file between these two.
    pub fn untouched(&self, o: &Stat) -> bool { self == o && (self.changed == 0 || o.changed == 0 || self.changed == o.changed) }
}
/// A file the engine knows to lie on this disk, and exactly which version it is.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct Entry {
    /// Whose file.
    pub id: Id,
    /// Its path here.
    pub path: String,
    /// Fingerprint, length and time of the version lying here.
    pub hash: Hash,
    /// Length of it.
    pub size: u64,
    /// Its time as it should be.
    pub mtime: i64,
    /// The changes this version stands for.
    pub dots: Vec<Dot>,
    /// The changes its place stands for.
    pub place: Vec<Dot>,
    /// False for a second version lying beside the main one.
    pub main: bool,
    /// What the system said right after it was put there or read.
    pub stat: Stat,
}
impl Entry {
    /// The changes to the contents that the person had in front of them here: those it was last seen to stand for, and no others. Equal
    /// ones that became known since do not count, somebody else has those in hand.
    fn bodies(&self, r: &Rec) -> Vec<Dot> { r.body.live.iter().filter(|b| self.dots.contains(&b.0)).map(|b| b.0).collect() }
    /// The same for the place.
    fn places(&self, r: &Rec) -> Vec<Dot> { r.place.live.iter().filter(|p| self.place.contains(&p.0)).map(|p| p.0).collect() }
}
/// One thing that should lie in the folder.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct Item {
    /// Whose file.
    pub id: Id,
    /// Where.
    pub path: String,
    /// Which contents.
    pub hash: Hash,
    /// Length of it.
    pub size: u64,
    /// Its time.
    pub mtime: i64,
    /// The device it was made on.
    pub by: u64,
    dots: Vec<Dot>,
    pub(crate) place: Vec<Dot>,
    main: bool,
}
/// One thing to do on the disk.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub enum Op {
    /// Give a file its new name.
    Rename { /** Key of the entry. */ from: String, /** New path. */ to: String, /** The changes this place stands for. */ place: Vec<Dot> },
    /// Put new contents where there is nothing.
    Create { /** What and where. */ item: Item },
    /// Put new contents in place of the known ones.
    Swap { /** Key of the entry. */ key: String, /** What and where. */ item: Item },
    /// Take a file away, into history.
    Remove { /** Key of the entry. */ key: String },
    /// Only the time differs.
    Time { /** Key of the entry. */ key: String, /** The right one. */ mtime: i64 },
    /// Make a folder.
    Mkdir { /** Where. */ path: String },
    /// Take an empty folder away.
    Rmdir { /** Key of it. */ key: String },
    /// The very contents are here already, and only what is known about them is new. To be believed only after a look at the disk: if
    /// the person deleted or changed the file before this was known, that must not count against it.
    Known { /** Key of the entry. */ key: String, /** What and where. */ item: Item },
}

/// Paths that no two files may share, on any device: capitals do not count.
pub fn key(p: &str) -> String { p.to_lowercase() }
fn leaf(p: &str) -> &str { p.rsplit('/').next().unwrap_or(p) }
fn parent(p: &str) -> Option<&str> { p.rfind('/').map(|i| &p[..i]) }
fn same(a: &str, b: &str) -> bool { leaf(a) == leaf(b) && key(a) == key(b) }
fn born(kind: &str, path: &str, n: u32) -> Id {
    let mut h = blake3::Hasher::new();
    h.update(kind.as_bytes()).update(&n.to_le_bytes()).update(key(path).as_bytes());
    h.finalize().as_bytes()[..16].try_into().unwrap_or_default()
}
/// `Note.md` becomes `Note (from Laptop).md`, then `Note (from Laptop 2).md`; without a device `Note (2).md`.
fn other_name(path: &str, from: Option<&str>, n: u32) -> String {
    let l = leaf(path);
    // an "ending" of more than 20 letters is none
    let dot = l.rfind('.').filter(|&i| i > 0 && l.len() - i <= 20).unwrap_or(l.len());
    let what = match (from.map(plain), n) { (Some(f), 1) => format!(" (from {f})"), (Some(f), n) => format!(" (from {f} {n})"), (None, n) => format!(" ({n})") };
    let stem = cut_to(&l[..dot], NAME.saturating_sub(what.len() + l.len() - dot)).trim_end();
    format!("{}{stem}{what}{}", &path[..path.len() - l.len()], &l[dot..])
}
/// So many bytes fit into one name on every system.
pub const NAME: usize = 255;
/// The beginning of it, no longer than so many bytes.
pub fn cut_to(s: &str, most: usize) -> &str { let mut i = s.len().min(most); while !s.is_char_boundary(i) { i -= 1; } &s[..i] }
/// A device may be called anything; in the name of a file only what every system can write.
fn plain(name: &str) -> String {
    let s: String = name.chars().map(|c| if c.is_control() || "/\\:*?\"<>|".contains(c) { ' ' } else { c }).collect();
    let s = s.split_whitespace().collect::<Vec<_>>().join(" ");
    let s = cut_to(&s, 60).trim_end_matches(['.', ' ']);
    if s.is_empty() { "another device".into() } else { s.into() }
}

/// Mistakes put in on purpose, to see whether the tests notice. 0 is none.
#[doc(hidden)]
#[derive(Clone, Copy, Default, Debug)]
pub struct Flaw(pub u32);
impl Flaw { #[doc(hidden)] pub fn is(self, n: u32) -> bool { cfg!(any(test, debug_assertions, feature = "flaws")) && self.0 == n } }

/// Files that vanished in such numbers that a person is asked whether that was meant. Until the answer nothing is said of them to the
/// others, and they do not come back either; everything else goes on.
#[derive(Clone, Debug, Default, PartialEq, Serialize, Deserialize)]
pub struct Asked {
    /// The files as they lay here, by key and record: something else may have come to the same place since, and vanished too.
    pub files: BTreeMap<(String, Id), Entry>,
    /// The folders that vanished along with them.
    pub dirs: BTreeMap<String, String>,
    /// Since when.
    pub since: i64,
}
/// What a look at the disk brought.
#[derive(Debug, Default, PartialEq)]
pub struct Learned {
    /// Changes taken in.
    pub changes: usize,
    /// So many damaged files wait, see [`Damage`](crate::engine::Damage).
    pub odd: usize,
    /// So many files vanished at once that nothing was taken in; see [`Engine::ask`](crate::engine::Engine::ask).
    pub held: usize,
    /// So many more files wait for an answer now.
    pub asked: usize,
    /// The first 200 of those that vanished.
    pub names: Vec<String>,
    /// So many deletions were taken in.
    pub deleted: usize,
    /// Files that cannot be kept because another one here has the same name but for capitals.
    pub twice: Vec<String>,
    /// So many files lie here that this device leaves out, and that no other device is known to have.
    pub apart: usize,
    /// Files that could not be taken in yet.
    pub waiting: Vec<String>,
    /// Places that are not kept: links, names that not every system can write, folders that cannot be looked into.
    pub dark: Vec<String>,
    /// Places that look like the working files of a program, and are not kept.
    pub left: Vec<String>,
    /// So many files could not be read yet, because somebody is writing them or did so a moment ago. Look again soon.
    pub unread: usize,
}

/// The whole knowledge about one folder on one device.
#[derive(Clone, Debug, Default)]
pub struct Core {
    /// Every file and folder ever known, deleted ones too.
    pub recs: BTreeMap<Id, Rec>,
    /// What lies on this disk.
    pub index: BTreeMap<String, Entry>,
    /// Folders on this disk; false: only still here because something unknown is in it.
    pub dirs: BTreeMap<String, (String, bool)>,
    /// Names of the devices, for second versions.
    pub names: BTreeMap<u64, String>,
    /// This device.
    pub me: u64,
    /// This run.
    pub life: u64,
    /// The last number given in this run.
    pub seq: u64,
    /// This device is new in this folder, or has lost its notebook. It has to hear from another device before it looks at its
    /// own files; what it brings is then recognised instead of taken for new.
    pub joining: bool,
    /// So many times this notebook was written down and flushed. The disk keeps the same count apart from it: if the notebook
    /// is behind, it is an old one that somebody put back.
    pub count: u64,
    /// Records changed since they were last written down.
    pub new_recs: BTreeSet<Id>,
    /// Entries changed since they were last written down.
    pub new_index: BTreeSet<String>,
    /// Records changed since the other devices were last told. Whoever tells them empties this.
    pub tell: BTreeSet<Id>,
    /// This device keeps a safe copy: what is deleted elsewhere stays here.
    pub keep: bool,
    /// Files of a safe copy that made room for others, and the name they got by that. Nobody renamed them.
    pub aside: BTreeMap<Id, String>,
    /// This device gives and another keeps a safe copy: a file that disappears here must not be taken for one that was renamed and changed.
    pub gives: bool,
    /// All share here, but one of the others only receives and never deletes: the same care for its sake.
    pub kept: bool,
    /// This system gives the number of a deleted file to the next new one, so an equal number alone does not mean the same file.
    pub reused: bool,
    /// What is left out here. Set it with [`leave_out`](Self::leave_out).
    pub skip: Skip,
    /// Of what is asked about, only this vanished just now, so that what is written in its place may be a new version of it. Nothing
    /// given: all of it.
    pub young: Option<BTreeSet<(Id, Hash)>>,
    /// So many files are left out here because of [`leave_out`](Self::leave_out), as of the last plan.
    pub left_out: usize,
    /// What a person is asked about.
    pub asked: Asked,
    /// It was changed since it was last written down.
    pub new_asked: bool,
    /// Whatever is missing at this look is asked about; and the time now.
    pub asking: Option<i64>,
    /// Deleted here just now.
    pub dropped: BTreeSet<(Id, Hash)>,
    /// What this program itself took away, replaced or renamed on this disk since that was last written down: where it lay, which contents,
    /// and the time that it had there.
    pub ours: BTreeMap<(String, Hash), i64>,
    /// The disk did not take the time of these. It is not tried again before the next start.
    pub undated: BTreeSet<String>,
    /// What this device wrote down in each of these runs after that number, nobody else has heard of.
    pub alone: BTreeMap<u64, u64>,
    /// Of those that are asked about, the ones that did not vanish: what lies in their place was damaged. With what lies there.
    pub odd: BTreeMap<(String, Id), (Stat, Hash)>,
    /// These contents lay or lie here in a file whose name they do not fit, and nobody minded. What such a file becomes is no damage.
    pub strange: BTreeSet<Hash>,
    /// Those of them that are not written down yet.
    pub new_strange: Vec<Hash>,
    /// So many pages of the list of what happened belong to what is known here. A crash can leave more of them on the disk.
    pub pages: u64,
    /// These lie under another name than before, and what is in them does not fit the old one: they are not taken for that file.
    pub not_it: BTreeSet<String>,
    /// This folder was not kept for a while and is kept again: whatever lies here now is there because a person wants it there, and what
    /// is missing is only missing. Ends with the first look.
    pub again: bool,
    /// Files that could not be read while this device joined. When they can, it counts as if it were still joining.
    pub late_join: BTreeSet<String>,
    /// Who made these contents, that somebody else took out of the file: if they still lie here and are said once more, it is not this
    /// device that made them. Only for the names, so it is not written down.
    pub wrote: BTreeMap<(Id, Hash), u64>,
    #[doc(hidden)]
    pub flaw: Flaw,
}
impl Core {
    fn dot(&mut self) -> Dot { self.seq += 1; Dot { life: self.life, seq: self.seq } }
    fn put_entry(&mut self, e: Entry) { let k = key(&e.path); self.new_index.insert(k.clone()); self.index.insert(k, e); }
    fn take_entry(&mut self, k: &str) -> Option<Entry> { let e = self.index.remove(k); if e.is_some() { self.new_index.insert(k.into()); } e }

    /// Whether this file is left out here.
    pub fn left_out_there(&self, r: &Rec) -> bool { r.path().is_some_and(|p| self.skip.has(&key(p))) }
    /// Of each run the last change that is known here.
    pub fn known(&self) -> BTreeMap<u64, u64> {
        let mut m = BTreeMap::new();
        for r in self.recs.values() { for (l, s) in r.body.seen.iter().chain(&r.place.seen) { let x = m.entry(*l).or_insert(0); *x = (*x).max(*s); } }
        m
    }
    /// Whether it is not deleted.
    pub fn is_somewhere(&self, r: &Rec) -> bool { r.path().is_some() }
    /// Says what is left out here. What lies there already stays there, but is not looked at any more and belongs to this device alone.
    pub fn leave_out(&mut self, skip: Skip) {
        if skip == self.skip { return; }
        self.skip = skip;
        for k in self.index.keys().filter(|k| self.skip.has(k)).cloned().collect::<Vec<_>>() { self.take_entry(&k); }
        let s = self.skip.clone();
        self.dirs.retain(|k, _| !s.has(k));
        let n = self.asked.files.len() + self.asked.dirs.len();
        self.asked.files.retain(|k, _| !s.has(&k.0));
        self.asked.dirs.retain(|k, _| !s.has(k));
        self.new_asked |= n > self.asked.files.len() + self.asked.dirs.len();
    }
    /// This version does not keep files with these names any more, and an earlier one did. All that is known of them is forgotten, on every
    /// device alike. What lies there stays, and nobody has deleted it.
    pub fn never_kept(&mut self, no: &dyn Fn(&str) -> bool) {
        self.recs.retain(|_, r| !r.place.live.iter().any(|p| { let (Place::At { path, .. } | Place::Gone { path, .. }) = &p.1; no(path) }));
        for k in self.index.iter().filter(|x| no(&x.1.path) || !self.recs.contains_key(&x.1.id)).map(|x| x.0.clone()).collect::<Vec<_>>() { self.take_entry(&k); }
        self.dirs.retain(|_, d| !no(&d.0));
        let n = self.asked.files.len() + self.asked.dirs.len();
        let recs = &self.recs;
        self.asked.files.retain(|_, e| !no(&e.path) && recs.contains_key(&e.id));
        self.asked.dirs.retain(|_, p| !no(p));
        self.new_asked |= n > self.asked.files.len() + self.asked.dirs.len();
    }
    /// A file that is asked about lies here again.
    /// What was asked about lies here again. Meanwhile another version may have got the plain name, or somebody has moved it.
    fn put_again(&mut self, mut e: Entry) -> Entry {
        if self.flaw.is(60) { return e; }
        if let Some(i) = self.view().0.into_values().find(|i| i.id == e.id && i.hash == e.hash) { (e.dots, e.place, e.main) = (i.dots, i.place, i.main); }
        e
    }
    fn unask(&mut self, k: &str) -> Option<Entry> {
        let at = self.asked.files.range((k.to_string(), [0; 16])..=(k.to_string(), [255; 16])).next()?.0.clone();
        self.new_asked = true;
        self.asked.files.remove(&at)
    }
    /// Two versions of one file, and one was put over the other: the vanished name is no question, what it held lies here.
    fn no_question(&mut self) {
        if self.asked.files.is_empty() || self.flaw.is(48) { return; }
        let ids: BTreeSet<Id> = self.asked.files.keys().map(|k| k.1).collect();
        let here: BTreeSet<(Id, Hash)> = self.index.values().filter(|e| ids.contains(&e.id)).map(|e| (e.id, e.hash)).collect();
        let n = self.asked.files.len();
        // where something damaged lies it is one all the same
        self.asked.files.retain(|at, e| !here.contains(&(e.id, e.hash)) || self.odd.contains_key(at) && !self.flaw.is(82));
        self.new_asked |= n > self.asked.files.len();
    }
    /// A folder that was deleted along with its files goes for good as soon as nothing from it is asked about any more, unless somebody
    /// has something in it by now.
    fn asked_folders(&mut self) {
        if self.asked == Asked::default() { return; }
        let inside = self.asked_in();
        let over: Vec<String> = self.asked.dirs.keys().filter(|k| !inside.contains(*k)).cloned().collect();
        if !over.is_empty() {
            let items = self.view().0;
            self.new_asked = true;
            for k in over {
                let b = format!("{k}/");
                let stays = items.range(b.clone()..).next().is_some_and(|x| x.0.starts_with(&b));
                if let Some(p) = self.asked.dirs.remove(&k).filter(|_| !stays && !self.flaw.is(57)) { self.folder_gone(&p); }
            }
        }
        if self.asked.files.is_empty() { self.asked = Asked::default(); self.new_asked = true; }
    }
    /// On a device that only gives nothing is ever renamed. So if a file lies now where a folder was that vanished, that folder gets
    /// another name, with all in it that is still asked about. (Elsewhere the file steps aside, as long as others have the folder.)
    fn no_folder(&mut self) {
        if self.asked.files.is_empty() || !self.gives || self.flaw.is(49) { return; }
        let under = |k: &str| k.match_indices('/').enumerate().find(|(_, i)| self.index.contains_key(&k[..i.0])).map(|x| x.0 + 1);
        let (main, second): (Vec<_>, Vec<_>) = self.asked.files.iter().filter_map(|(k, e)| under(&k.0).map(|n| ((k.clone(), n), e.main))).partition(|x| x.1);
        // a second version has no place of its own; the copy keeps it all the same
        let gone: BTreeSet<(String, Id)> = second.iter().chain(main.iter().filter(|_| self.flaw.is(55))).map(|x| x.0.0.clone()).collect();
        if !gone.is_empty() { self.answer(&gone, &|_| false); }
        self.rename_asked(main.into_iter().map(|x| x.0).collect());
    }
    /// What lies in the place of this file is damaged: a person is asked about it, as if it had vanished.
    pub fn doubt(&mut self, k: &str, now: i64, s: Stat, h: Hash) {
        let Some(e) = self.take_entry(k) else { return };
        if self.asked.files.is_empty() { self.asked.since = now; }
        self.odd.insert((k.into(), e.id), (s, h));
        self.ask_about(k.into(), e);
    }
    /// What was in this file lies under another name now, and is damaged: the same.
    pub fn vanished(&mut self, k: &str, now: i64) {
        let Some(e) = self.take_entry(k) else { return };
        if self.asked.files.is_empty() { self.asked.since = now; }
        self.ask_about(k.into(), e);
    }
    /// These contents do not fit the name of their file, and that is all right.
    pub fn is_strange(&mut self, h: Hash) { if self.strange.insert(h) { self.new_strange.push(h); } }
    /// It is no question any more: the next look takes in what lies there now like any other change.
    pub fn right(&mut self, at: &(String, Id)) {
        self.odd.remove(at);
        let Some(e) = self.asked.files.remove(at) else { return };
        self.new_asked = true;
        let e = self.put_again(e);
        self.put_entry(e);
        if self.asked.files.is_empty() { self.asked = Asked::default(); }
    }
    /// The person says that it is right as it lies there now, damaged or not: it is taken in like any other change.
    pub fn accept(&mut self, at: &(String, Id), s: Stat, h: Hash) {
        let Some(old) = self.asked.files.get(at).map(|e| e.hash) else { return };
        self.is_strange(h);
        self.right(at);
        self.take_in(&at.0, Body { hash: h, size: s.size, mtime: s.mtime, by: self.me }, s);
        self.hold_twins(&BTreeSet::from([old]), &BTreeSet::new());
    }
    fn ask_about(&mut self, k: String, mut e: Entry) {
        self.new_asked = true;
        if let Some(mut old) = self.asked.files.remove(&(k, e.id)).filter(|o| o.hash != e.hash && !self.flaw.is(59)) {
            // of two versions of one file each was deleted when it had the plain name: each is asked about under the name it has now
            let names: BTreeMap<Hash, (String, bool)> = self.view().0.into_values().filter(|i| i.id == e.id).map(|i| (i.hash, (i.path, i.main))).collect();
            if let Some(n) = names.get(&e.hash) { (e.path, e.main) = n.clone(); }
            if let Some(n) = names.get(&old.hash) { (old.path, old.main) = n.clone(); self.asked.files.insert((key(&old.path), old.id), old); }
        }
        self.asked.files.insert((key(&e.path), e.id), e);
    }
    /// Whether something is asked about that lay in this folder.
    fn waits(&self, k: &str) -> bool { let b = format!("{k}/"); self.asked.files.range((b.clone(), [0; 16])..).next().is_some_and(|x| x.0.0.starts_with(&b)) }
    /// The folders in which something is asked about, also under the name that it has got elsewhere meanwhile.
    fn asked_in(&self) -> BTreeSet<String> {
        let mut v = BTreeSet::new();
        let now = self.asked.files.iter().filter_map(|(k, e)| self.recs.get(&e.id).and_then(|r| r.path()).map(key).filter(|p| *p != k.0));
        for k in self.asked.files.keys().map(|k| k.0.clone()).chain(now) { let mut p = parent(&k); while let Some(x) = p { if !v.insert(x.to_string()) { break; } p = parent(x); } }
        v
    }
    /// Files that lie at places where others are asked about. With the same contents it is that very file, put back. Soon after they
    /// vanished a program has written it anew: a new version. Later it is a file of its own, and the old one steps aside until the answer.
    fn used_again(&mut self, fresh: &[(String, Stat, Body)]) {
        let mut aside = vec![];
        let mut known: Option<BTreeSet<Hash>> = None;
        for f in fresh {
            let k = key(&f.0);
            if self.index.contains_key(&k) { continue; }
            let at: Vec<(String, Id)> = self.asked.files.range((k.clone(), [0; 16])..=(k.clone(), [255; 16])).map(|x| x.0.clone()).collect();
            let same = at.iter().find(|a| self.asked.files[*a].hash == f.2.hash || self.flaw.is(53));
            // one that got another name elsewhere meanwhile does not lie here any more
            let here = at.iter().find(|a| self.asked.files[*a].main && self.recs.get(&a.1).and_then(|r| r.path()).is_some_and(|p| key(p) == k));
            let Some(a) = same.or(here).cloned() else { continue };
            // where this device only gives, the other one keeps the old file beside the new one, so it is never a new version of it
            // and what lay here already under another name was not written just now
            let moved = same.is_none() && known.get_or_insert_with(|| self.index.values().map(|e| e.hash).collect()).contains(&f.2.hash);
            // nor is it known what this is a new version of, if another version of that very file was to be put here: a power cut may have made
            // this device forget that it was
            let coming = same.is_none() && !self.flaw.is(106) && self.recs.get(&a.1).is_some_and(|r| r.body.live.iter().any(|b| b.1.hash != self.asked.files[&a].hash && r.shown(&b.1.hash) && !self.index.values().any(|e| e.id == a.1 && e.hash == b.1.hash)));
            if same.is_none() && (coming || self.gives || self.kept && !self.flaw.is(99) || moved || self.young.as_ref().is_some_and(|y| self.asked.files.get(&a).is_some_and(|e| !y.contains(&(e.id, e.hash))))) { aside.push((a, k.split('/').count())); continue; }
            self.new_asked = true;
            if let Some(e) = self.asked.files.remove(&a) { let e = self.put_again(e); self.put_entry(e); }
        }
        self.rename_asked(aside);
    }
    /// Files that are asked about get another name, because something new lies in their place, or where their folder was. The number says
    /// how many steps of the path count: all for the file itself, fewer for a folder. They stay in the question under the new name.
    fn rename_asked(&mut self, which: Vec<((String, Id), usize)>) {
        if which.is_empty() { return; }
        let (items, dirs) = self.view();
        let mut tops: BTreeMap<String, String> = BTreeMap::new();
        for (a, steps) in which {
            let Some(mut e) = self.asked.files.remove(&a) else { continue };
            self.new_asked = true;
            let cut = e.path.match_indices('/').nth(steps - 1).map_or(e.path.len(), |i| i.0);
            let top = &e.path[..cut];
            let to = tops.entry(key(top)).or_insert_with(|| {
                // the new file itself was to get that name, as long as the old folder had its own
                let moves = |k: &String, i: &Item| self.index.iter().any(|(at, e)| at != k && e.id == i.id && e.hash == i.hash);
                let taken = |k: &String| items.get(k).is_some_and(|i| !moves(k, i)) || dirs.contains_key(k) || self.index.contains_key(k) || self.asked.dirs.contains_key(k) || self.waits(k)
                    || self.asked.files.range((k.clone(), [0; 16])..=(k.clone(), [255; 16])).next().is_some();
                (2..).map(|n| other_name(top, None, n)).find(|p| !taken(&key(p))).unwrap_or_default()
            });
            let to = format!("{to}{}", &e.path[cut..]);
            let d = self.dot();
            // that is not a person who has it in hand: if somebody deletes it at the same time, it goes
            if let Some(r) = self.recs.get_mut(&e.id) { let over = e.places(r); r.put_at(&over, d, &to, e.hash, false, self.flaw.is(58), self.flaw.is(97)); self.new_recs.insert(e.id); }
            (e.path, e.place) = (to, vec![d]);
            self.asked.files.insert((key(&e.path), e.id), e);
        }
    }
    /// Files that are asked about and lie here again just as they did.
    pub fn back(&mut self, files: &[(String, Stat)]) {
        if self.asked.files.is_empty() { return; }
        for (p, s) in files {
            let k = key(p);
            let it_is = !self.index.contains_key(&k) && self.asked.files.range((k.clone(), [0; 16])..=(k.clone(), [255; 16])).next().is_some_and(|e| e.1.stat.untouched(s) && e.1.path == *p);
            if it_is { if let Some(e) = self.unask(&k) { let e = self.put_again(e); self.put_entry(e); } }
        }
    }
    /// The answer. Those of `shown` that are to be kept come back from the other devices, all others are deleted everywhere. What is asked
    /// about and was not shown waits on. Returns how many were deleted.
    pub fn answer(&mut self, shown: &BTreeSet<(String, Id)>, keep: &dyn Fn(&str) -> bool) -> usize {
        self.no_question();
        let now: BTreeMap<(Id, Hash), Item> = self.view().0.into_values().map(|i| ((i.id, i.hash), i)).collect();
        let (mut going, mut hashes) = (vec![], BTreeSet::new());
        for s in shown {
            let Some(mut e) = self.asked.files.remove(s) else { continue };
            if keep(&s.0) != self.flaw.is(45) {
                // said aloud: whoever deletes it elsewhere at the same time does not win against that
                if let Some(i) = now.get(&(e.id, e.hash)).filter(|_| !self.flaw.is(54)) { (e.dots, e.place, e.main) = (i.dots.clone(), i.place.clone(), i.main); self.hold_it(&mut e); }
                // somebody gave up looking for it meanwhile: it is looked for once more
                else if self.recs.get(&e.id).is_some_and(|r| self.given_up(r, &e)) { self.hold_it(&mut e); }
                continue;
            }
            // the person has seen it and says it goes, so another name that it got meanwhile elsewhere does not bring it back
            if let Some(i) = now.get(&(e.id, e.hash)).filter(|_| !self.flaw.is(46)) { (e.dots, e.place, e.main) = (i.dots.clone(), i.place.clone(), i.main); }
            hashes.insert(e.hash);
            going.push(e);
        }
        self.hold_twins(&hashes, &BTreeSet::new());
        let n = going.len();
        for e in going { self.bury(e); }
        // a folder goes with its files, unless one of them stays or still waits
        let left = self.view().0;
        let inside = self.asked_in();
        let below = |k: &str| { let b = format!("{k}/"); (left.range(b.clone()..).next().is_some_and(|x| x.0.starts_with(&b)), inside.contains(k)) };
        let dirs: Vec<(String, String, (bool, bool))> = self.asked.dirs.iter().map(|(k, p)| (k.clone(), p.clone(), below(k))).collect();
        for (k, p, (stays, waits)) in dirs {
            if waits { continue; }
            self.asked.dirs.remove(&k);
            if !stays && n > 0 { self.folder_gone(&p); }
        }
        if self.asked.files.is_empty() { self.asked = Asked::default(); }
        self.new_asked = true;
        n
    }
    fn folder_gone(&mut self, p: &str) -> bool {
        let (d, id) = (self.dot(), born("folder", p, 0));
        let Some(r) = self.recs.get_mut(&id).filter(|r| r.path().is_some()) else { return false };
        let all = r.place.dots();
        r.place.write(&all, d, Place::Gone { path: p.into(), over: vec![] });
        self.new_recs.insert(id);
        true
    }
    /// Whoever deletes or changes one of two equal files wants to keep the other: said aloud, so that a deletion elsewhere cannot take the
    /// last.
    fn hold_twins(&mut self, left: &BTreeSet<Hash>, going: &BTreeSet<&String>) {
        if left.is_empty() || self.flaw.is(18) { return; }
        let mut twins: BTreeMap<Hash, String> = BTreeMap::new();
        for (k, e) in &self.index { if left.contains(&e.hash) && !going.contains(k) && !self.given_away(e) { twins.entry(e.hash).or_insert_with(|| k.clone()); } }
        for k in twins.into_values() { self.hold(&k); }
    }
    /// Whether this version only still lies here: this very device has said just now that it goes, or that something else takes its place,
    /// and that is not done on the disk yet.
    fn given_away(&self, e: &Entry) -> bool {
        !self.flaw.is(107) && self.recs.get(&e.id).is_some_and(|r| !r.wants(&e.hash) && (r.gone_in(&e.hash) == self.life || r.body.live.iter().any(|b| b.0.life == self.life && b.1.by == self.me)))
    }
    /// Whether this place is left out here.
    pub fn leaves_out(&self, path: &str) -> bool { self.skip.has(path) }
    /// Merges a record from another device.
    pub fn merge(&mut self, id: Id, r: &Rec) -> bool {
        let changed = match self.recs.get_mut(&id) {
            Some(x) if self.flaw.is(1) => { let c = x != r; *x = r.clone(); c }
            Some(x) => {
                let before: Vec<(Hash, u64)> = x.body.live.iter().map(|b| (b.1.hash, b.1.by)).collect();
                let c = x.join(r);
                if self.wrote.len() > 4096 { self.wrote.clear(); }
                if c && !self.flaw.is(110) { self.wrote.extend(before.into_iter().filter(|b| !x.body.live.iter().any(|n| n.1.hash == b.0)).map(|b| ((id, b.0), b.1))); }
                c
            }
            None => { self.recs.insert(id, r.clone()); true }
        };
        if changed { self.new_recs.insert(id); self.mend(&id); self.still_held(&id); self.have_it(&id); }
        changed
    }
    /// Whether this version is gone only because somebody could not find it, and not because a person wanted that.
    fn given_up(&self, r: &Rec, e: &Entry) -> bool {
        if r.missed.is_empty() || self.flaw.is(26) { return false; }
        if r.body.live.iter().any(|b| b.1.hash == e.hash) { return !r.shown(&e.hash) && !r.deleted(&e.hash); }
        // nothing is left of the file but versions that nobody can find any more: then the one from before counts again
        let only_lost = r.path().is_none() && !r.body.live.is_empty() && !r.body.live.iter().any(|b| r.deleted(&b.1.hash)) && !self.flaw.is(34);
        if only_lost && !r.deleted(&e.hash) { return true; }
        // a version that a person replaced on purpose stays replaced
        let replaced = r.past.contains(&short(&e.hash)) && !r.dead.iter().any(|b| b.hash == e.hash);
        // or it was written anew meanwhile without a change, and given up as that
        let sought = r.missed.contains(&sought(&e.hash)) && !self.flaw.is(77);
        !replaced && !e.dots.is_empty() && (sought || e.dots.iter().all(|d| r.missed.contains(d)))
    }
    /// Somebody gave up looking for contents that lie here: they are not lost.
    fn have_it(&mut self, id: &Id) {
        let Some(r) = self.recs.get(id).filter(|r| !r.missed.is_empty()) else { return };
        let mine: Vec<String> = self.index.iter().filter(|(_, e)| e.id == *id && self.given_up(r, e)).map(|e| e.0.clone()).collect();
        for k in mine { self.hold(&k); }
    }
    /// Somebody gave up looking for contents that lie here as another file, and that one is about to go: then they are what was looked for.
    pub fn found_here(&mut self) {
        // Or as that very file: it was asked about when the news came, or had only just been put here before a power cut. Looked at once more
        // before anything is taken away.
        if !self.flaw.is(103) {
            let given: Vec<Id> = self.recs.iter().filter(|(_, r)| !r.missed.is_empty()).map(|r| *r.0).collect();
            for id in given { self.have_it(&id); }
        }
        if self.keep || self.flaw.is(91) { return; }
        let mut all: Vec<(Id, Hash, String)> = vec![];
        // also where somebody else has made a new file of that name since: then these are a second version of it
        for (id, r) in self.recs.iter().filter(|(_, r)| !r.missed.is_empty() && (r.path().is_none() || !self.flaw.is(93))) {
            let Some(at) = r.path().or_else(|| r.place.live.iter().find_map(|p| if let Place::Gone { path, .. } = &p.1 { Some(path.as_str()) } else { None })) else { continue };
            all.extend(r.body.live.iter().filter(|b| r.missed.contains(&sought(&b.1.hash)) && !r.deleted(&b.1.hash) && !r.shown(&b.1.hash)).map(|b| (*id, b.1.hash, at.to_string())));
        }
        for (id, h, at) in all {
            let alone = self.recs.get(&id).is_none_or(|r| r.path().is_none());
            if self.index.values().any(|e| e.id == id && (alone || e.hash == h)) { continue; }
            let Some(k) = self.index.iter().find(|(_, e)| e.hash == h && self.recs.get(&e.id).is_none_or(|r| !r.wants(&h))).map(|x| x.0.clone()) else { continue };
            let Some(mut e) = self.take_entry(&k) else { continue };
            let d = self.dot();
            let Some(r) = self.recs.get_mut(&id) else { continue };
            let over = if alone { r.place.dots() } else { r.gone_over(&h) };
            r.set_at(&over, d, &at, h, false);
            (e.id, e.dots, e.place, e.main) = (id, r.body.live.iter().filter(|b| b.1.hash == h).map(|b| b.0).collect(), vec![d], alone);
            self.new_recs.insert(id);
            self.put_entry(e);
        }
    }
    /// Whether somebody only gave up looking for these contents, and nobody deleted them.
    /// Also if somebody has made a new file of that name since, and they gave way to it without anybody changing them, or if the file goes on
    /// with another version. What a person replaced on purpose stays replaced, see [`Core::given_up`].
    pub(crate) fn only_missed(&self, id: &Id, h: &Hash) -> bool {
        let gave_way = |r: &Rec| r.missed.contains(&sought(h)) && !self.flaw.is(104) && if r.dead.iter().any(|b| b.hash == *h) { true } else { !r.past.contains(&short(h)) && !self.flaw.is(105) };
        !self.flaw.is(92) && self.recs.get(id).is_some_and(|r| !r.missed.is_empty() && !r.deleted(h) && if r.body.live.iter().any(|b| b.1.hash == *h) { !r.shown(h) } else { gave_way(r) })
    }
    pub(crate) fn as_item(id: Id, path: String, hash: Hash, size: u64, mtime: i64) -> Item { Item { id, path, hash, size, mtime, by: 0, dots: vec![], place: vec![], main: true } }
    /// Somebody gave up looking for contents that this device had only put out of the way for a moment, and has at hand: they are not lost,
    /// and go where they were to go.
    pub(crate) fn still_have(&mut self, id: &Id, it: &Item) {
        let (d, d2) = (self.dot(), self.dot());
        let Some(r) = self.recs.get_mut(id) else { return };
        let (over, at) = (r.gone_over(&it.hash), r.path().unwrap_or(&it.path).to_string());
        r.set_at(&over, d, &at, it.hash, false);
        if !r.body.live.iter().any(|b| b.1.hash == it.hash) && !r.dead.iter().any(|b| b.hash == it.hash) { r.body.write(&[], d2, Body { hash: it.hash, size: it.size, mtime: it.mtime, by: self.me }); }
        self.new_recs.insert(*id);
        self.mend(id);
    }
    /// Somebody has contents in hand that gave way elsewhere to a new file of the same name, without anybody changing them: they are
    /// a version again.
    fn mend(&mut self, id: &Id) {
        let Some(r) = self.recs.get(id).filter(|r| !r.dead.is_empty() && !self.flaw.is(21)) else { return };
        let back: Vec<Body> = r.dead.iter().filter(|b| !r.body.live.iter().any(|l| l.1.hash == b.hash) && r.place.live.iter().any(|p| matches!(&p.1, Place::At { with, .. } if with.contains(&b.hash)))).cloned().collect();
        for b in back { let d = self.dot(); if let Some(r) = self.recs.get_mut(id) { r.body.write(&[], d, b); } self.new_recs.insert(*id); }
    }

    /// Somebody renamed or saved a file here, while somebody else changed it first and then deleted it. What was deleted there is not what
    /// lies here: this stays, or it would be gone although a person had it in hand. In an empty file there is nothing to lose.
    fn still_held(&mut self, id: &Id) {
        let Some(r) = self.recs.get(id).filter(|r| !r.dir && r.path().is_none() && !self.keep && !self.flaw.is(102)) else { return };
        let mine: Vec<(Dot, Hash)> = r.place.live.iter().filter_map(|p| match &p.1 { Place::At { with, .. } => Some(with.iter().filter(|h| !r.body.live.iter().any(|b| b.1.hash == **h)).map(|h| (p.0, *h)).collect::<Vec<_>>()), _ => None }).flatten().collect();
        if mine.is_empty() { return; }
        let here: Vec<String> = self.index.iter().filter(|(_, e)| e.id == *id && e.size > 0 && mine.iter().any(|(d, h)| *h == e.hash && e.place.contains(d))).map(|x| x.0.clone()).collect();
        for k in here { self.hold(&k); }
    }

    // ---------- what the person did here ----------
    fn edited(&mut self, k: &str, mut body: Body, stat: Stat) {
        let (d, d2, d3) = (self.dot(), self.dot(), self.dot());
        body.by = self.me;
        let Some(e) = self.index.get_mut(k) else { return };
        let r = self.recs.entry(e.id).or_default();
        let claim = r.path().unwrap_or(&e.path).to_string();
        let deleted = (!r.placed() || r.covered(&body.hash)) && !self.flaw.is(2);
        if deleted && self.flaw.is(88) { let all = r.place.dots(); r.set_at(&all, d2, &claim, body.hash, self.flaw.is(29)); e.place = vec![d2]; }
        let mut over = if self.flaw.is(3) { r.body.dots() } else { e.bodies(r) };
        // a safe copy keeps what it was given, whatever anybody does with the file over there
        let kept: Vec<Dot> = if self.keep { r.body.live.iter().filter(|b| b.1.by != self.me).map(|b| b.0).collect() } else { vec![] };
        over.retain(|d| !kept.contains(d));
        for l in r.body.live.clone() { if over.contains(&l.0) { r.remember(short(&l.1.hash)); } }
        r.body.write(&over, d, body.clone());
        // it is there again. Only now, with the new contents beside them, can newer ones that somebody else deleted stay deleted
        if deleted && !self.flaw.is(88) { let all = r.place.dots(); r.set_at(&all, d2, &claim, body.hash, self.flaw.is(29)); e.place = vec![d2]; }
        if e.hash != body.hash && !self.keep {
            let (seen, old) = (e.places(r), e.hash);
            // They were deleted once and brought back, and now they are replaced. Somebody who only knows of the deletion may have used the
            // name again: then nothing here may speak for them any more, or they would come back as one version too many
            if r.covered(&old) && !self.flaw.is(73) { r.let_go(&seen, d3, &old); } else { r.unclaim(&seen, d3, &old); }
        }
        r.time.live.clear();
        (e.hash, e.size, e.mtime, e.dots, e.stat) = (body.hash, body.size, body.mtime, vec![d], stat);
        self.new_recs.insert(e.id);
        self.new_index.insert(k.into());
    }
    fn touched(&mut self, k: &str, mtime: i64, stat: Stat) {
        let d = self.dot();
        let Some(e) = self.index.get_mut(k) else { return };
        let r = self.recs.entry(e.id).or_default();
        let all = r.time.dots();
        r.time.write(&all, d, (e.hash, mtime));
        (e.mtime, e.stat) = (mtime, stat);
        self.new_recs.insert(e.id);
        self.new_index.insert(k.into());
    }
    /// Everything up to now is about to be told to somebody. Says whether that is news, and has to be written down first.
    pub fn told(&mut self) -> bool { let now = BTreeMap::from([(self.life, self.seq)]); let news = self.alone != now; self.alone = now; news }
    /// Whether nobody else can know this file yet, as it is now.
    fn only_here(&self, r: &Rec) -> bool { !self.flaw.is(72) && !self.keep && !self.joining && !r.body.live.is_empty() && r.body.live.iter().map(|b| b.0).chain(r.place.live.iter().map(|p| p.0)).all(|d| self.alone.get(&d.life).is_some_and(|n| d.seq > *n)) }
    fn moved(&mut self, from: &str, to: &str, stat: Stat, u: &mut Option<BTreeMap<String, BTreeSet<Id>>>) { if let Some(e) = self.take_entry(from) { self.move_it(e, to, stat, u); } }
    /// `u`: the files that are not on this disk, if somebody has looked for them already.
    fn move_it(&mut self, mut e: Entry, to: &str, stat: Stat, u: &mut Option<BTreeMap<String, BTreeSet<Id>>>) {
        // if the other one was deleted meanwhile, this is simply the file, and it moves: else it would stay under the old name too
        let alone = self.recs.get(&e.id).is_some_and(|r| !r.body.live.is_empty() && e.bodies(r).len() == r.body.live.len()) && !self.flaw.is(90);
        if !e.main && !alone { // a second version got a name of its own: from now on it is a file of its own
            let body = Body { hash: e.hash, size: e.size, mtime: e.mtime, by: self.me };
            let d = self.dot();
            // and nothing here speaks for it any more under the old name, or it would come back there as well
            if let Some(r) = self.recs.get_mut(&e.id) { let (mine, seen) = (e.bodies(r), e.places(r)); if mine.len() < r.body.live.len() { r.body.drop(&mine); if !self.flaw.is(94) { r.unclaim(&seen, d, &e.hash); } self.new_recs.insert(e.id); } }
            let mut u = self.unclaimed();
            return self.fresh(to, body, stat, &mut u);
        }
        // Nobody else knows it yet, so it was born under the name that it gets now. Every new note is called "Untitled" at first: if two
        // devices make one while apart, and each gives its own a name, these are two files and not two versions of one
        if key(to) != key(&e.path) && self.recs.get(&e.id).is_some_and(|r| self.only_here(r)) {
            let body = Body { hash: e.hash, size: e.size, mtime: e.mtime, by: self.me };
            let (id, k, h) = (e.id, key(&e.path), e.hash);
            self.bury(e);
            self.dropped.remove(&(id, h));
            let mut all = u.take().unwrap_or_else(|| self.unclaimed());
            if let Some(x) = all.get_mut(&k) { x.remove(&id); }
            self.fresh(to, body, stat, &mut all);
            *u = Some(all);
            return;
        }
        let d = self.dot();
        let r = self.recs.entry(e.id).or_default();
        let over = e.places(r);
        r.set_at(&over, d, to, e.hash, self.flaw.is(29));
        self.new_recs.insert(e.id);
        (e.path, e.place, e.stat, e.main) = (to.into(), vec![d], stat, true);
        self.put_entry(e);
    }
    /// A person has this file in hand and keeps it. That is said of its contents too: if somebody else changes or replaces the file at
    /// the same time, these stay beside the new ones. Rarely that is one version too many; without it, it can be the last one lost.
    fn hold(&mut self, k: &str) {
        let Some(mut e) = self.index.get(k).cloned() else { return };
        self.hold_it(&mut e);
        self.put_entry(e);
    }
    fn hold_it(&mut self, e: &mut Entry) {
        let (d, d2) = (self.dot(), self.dot());
        let Some(r) = self.recs.get_mut(&e.id) else { return };
        let (over, path) = (e.places(r), r.path().unwrap_or(&e.path).to_string());
        r.set_at(&over, d, &path, e.hash, self.flaw.is(29));
        e.place = vec![d];
        if (e.size > 0 || !r.body.live.iter().any(|b| b.1.hash == e.hash)) && !self.flaw.is(25) {
            let old = e.bodies(r);
            let by = r.body.live.iter().find(|b| old.contains(&b.0) && b.1.hash == e.hash).map(|b| b.1.by).or_else(|| self.wrote.get(&(e.id, e.hash)).copied()).unwrap_or(self.me);
            r.body.write(&old, d2, Body { hash: e.hash, size: e.size, mtime: e.mtime, by });
            e.dots = vec![d2];
        }
        self.new_recs.insert(e.id);
    }
    fn gone(&mut self, k: &str) { if let Some(e) = self.take_entry(k) { self.bury(e); } }
    fn bury(&mut self, e: Entry) {
        let d = self.dot();
        let Some(r) = self.recs.get_mut(&e.id) else { return };
        self.new_recs.insert(e.id);
        if !self.flaw.is(66) { self.dropped.insert((e.id, e.hash)); }
        // of two versions one was deleted: the other stays and takes the plain name. The same if a newer one is on its way.
        let mine = e.bodies(r);
        // unless somebody else has put just this one somewhere: then only the place it had here goes
        let seen = e.places(r);
        let held = r.place.live.iter().any(|p| !seen.contains(&p.0) && matches!(&p.1, Place::At { with, .. } if with.contains(&e.hash)));
        if mine.len() < r.body.live.len() && (!held || self.flaw.is(24)) && !self.flaw.is(4) {
            // said to be deleted, not replaced: a safe copy keeps it
            if !self.flaw.is(62) { for (_, b) in r.body.live.clone() { if b.hash == e.hash { r.bury(&b); } } }
            r.body.drop(&mine);
            return r.unclaim(&seen, d, &e.hash);
        }
        let path = r.path().unwrap_or(&e.path).to_string();
        let over = if self.flaw.is(4) { r.body.live.iter().map(|b| b.1.hash).collect() } else { vec![e.hash] };
        // where somebody has another version of it in hand, that stays said
        let seen: Vec<Dot> = seen.into_iter().filter(|s| self.flaw.is(29) || !r.place.live.iter().any(|p| p.0 == *s && matches!(&p.1, Place::At { with, .. } if with.iter().any(|h| *h != e.hash && r.covered(h) && r.body.live.iter().any(|b| b.1.hash == *h))))).collect();
        r.place.write(&seen, d, Place::Gone { path, over });
    }
    /// This version goes, as if a person had deleted it here. The file itself is taken away with the next plan.
    pub fn unmake(&mut self, e: Entry) { self.bury(e); }
    /// What a person sees in the list as lying there, although its contents may still be on their way: then not what lies here so far
    /// counts, but what will.
    pub fn as_listed(&self, id: Id, path: &str, hash: &Hash, view: &BTreeMap<String, Item>) -> Option<Entry> {
        let k = key(path);
        if let Some(e) = self.index.get(&k).filter(|e| e.id == id && (e.hash == *hash || self.flaw.is(74))) { return Some(e.clone()); }
        let i = view.get(&k).filter(|i| i.id == id && i.hash == *hash && !self.flaw.is(74))?;
        Some(Entry { id, path: i.path.clone(), hash: i.hash, size: i.size, mtime: i.mtime, dots: i.dots.clone(), place: i.place.clone(), main: i.main, stat: Stat::default() })
    }
    /// These files have got another place, or are gone: folders above them with nothing left in them go too, if `stay` has nothing in them.
    pub fn emptied(&mut self, files: &[String], stay: &[String]) {
        let up = |all: &[String]| -> BTreeSet<String> { all.iter().flat_map(|p| p.match_indices('/').map(|i| p[..i.0].to_string())).collect() };
        let kept: BTreeSet<String> = up(stay).iter().map(|p| key(p)).collect();
        let (items, mut dirs) = self.view();
        let mut all: Vec<String> = up(files).into_iter().filter(|p| !kept.contains(&key(p))).collect();
        all.sort_by_key(|p| std::cmp::Reverse(p.len()));
        for p in all {
            let (k, b) = (key(&p), format!("{}/", key(&p)));
            if items.range(b.clone()..).next().is_some_and(|x| x.0.starts_with(&b)) || dirs.range(b.clone()..).next().is_some_and(|x| x.0.starts_with(&b)) { continue; }
            if let Some(p) = dirs.remove(&k) { self.folder_gone(&p); }
        }
    }
    /// The main version of this file gets that name, as if a person had renamed it here. That too is done with the next plan.
    pub fn name_back(&mut self, id: Id, from: &str, to: &str, with: Hash) {
        let d = self.dot();
        let seen = self.index.get(&key(from)).filter(|e| e.id == id).cloned();
        let Some(r) = self.recs.get_mut(&id) else { return };
        let over = seen.map_or_else(|| r.place.dots(), |e| e.places(r));
        r.set_at(&over, d, to, with, false);
        self.new_recs.insert(id);
    }
    /// Files that are known but not on this disk, by place.
    fn unclaimed(&self) -> BTreeMap<String, BTreeSet<Id>> {
        let known: BTreeSet<Id> = self.index.values().map(|e| e.id).collect();
        let mut m: BTreeMap<String, BTreeSet<Id>> = BTreeMap::new();
        for (id, r) in &self.recs { if !r.dir && !known.contains(id) { if let Some(p) = r.path() { m.entry(key(p)).or_default().insert(*id); } } }
        m
    }
    fn fresh(&mut self, path: &str, mut body: Body, stat: Stat, unclaimed: &mut BTreeMap<String, BTreeSet<Id>>) {
        body.by = self.me;
        let k = key(path);
        let joining = self.joining || self.late_join.remove(&k);
        let (d, d2) = (self.dot(), self.dot());
        // the same file may be on its way from elsewhere: then this is a version of it, or the very same
        let here: Vec<Id> = unclaimed.get(&k).into_iter().flatten().copied().collect();
        let mut here = here.into_iter();
        let same = here.clone().find(|id| self.recs[id].body.live.iter().any(|b| b.1.hash == body.hash)).or_else(|| here.next());
        let mut entry = Entry { id: [0; 16], path: path.into(), hash: body.hash, size: body.size, mtime: body.mtime, dots: vec![d], place: vec![d2], main: true, stat };
        if let Some(id) = same {
            let Some(r) = self.recs.get_mut(&id) else { return };
            if let Some(u) = unclaimed.get_mut(&k) { u.remove(&id); }
            (entry.id, entry.place) = (id, r.place.dots());
            let equal: Vec<Dot> = r.body.live.iter().filter(|b| b.1.hash == body.hash).map(|b| b.0).collect();
            // a device that joins may bring an older version: that one is known, and is brought up to date
            if !equal.is_empty() { entry.dots = equal; } else if joining && r.past.contains(&short(&body.hash)) && !self.flaw.is(5) { entry.dots = vec![]; } else {
                let over = if self.flaw.is(5) { r.body.dots() } else { vec![] };
                r.body.write(&over, d, body);
                self.new_recs.insert(id);
            }
            if (!joining || !r.deleted(&entry.hash)) && !r.shown(&entry.hash) { // deleted elsewhere, and yet somebody put it here
                let path = r.path().unwrap_or(path).to_string();
                r.place.write(&[], d2, Place::At { path, with: vec![entry.hash] });
                entry.place = r.place.dots();
                self.new_recs.insert(id);
            }
            return self.put_entry(entry);
        }
        for n in 0.. {
            let id = born("file", path, n);
            let r = self.recs.entry(id).or_default();
            if r.path().is_some() { continue; }
            entry.id = id;
            // a device that joins still has what was deleted elsewhere: that is not a new file
            if joining && (r.deleted(&body.hash) || r.past.contains(&short(&body.hash))) { (entry.dots, entry.place) = (r.body.dots(), r.place.dots()); return self.put_entry(entry); }
            let (all, places) = (r.body.dots(), r.place.dots());
            // what was only given up is not an earlier version: whoever still has it, has something of its own
            for l in r.body.live.clone() { if !r.missed.contains(&l.0) { r.remember(short(&l.1.hash)); } if l.1.hash != body.hash { r.bury(&l.1); } }
            r.time.live.clear();
            r.body.write(&all, d, body);
            r.place.write(&places, d2, Place::At { path: path.into(), with: vec![entry.hash] });
            self.new_recs.insert(id);
            return self.put_entry(entry);
        }
    }
    /// A file was read: is it changed, only its time, or nothing at all?
    fn take_in(&mut self, k: &str, b: Body, s: Stat) -> bool {
        let Some(e) = self.index.get_mut(k) else { return false };
        if e.hash != b.hash { self.edited(k, b, s); return true; }
        if e.mtime != b.mtime && e.stat.mtime != s.mtime { self.touched(k, b.mtime, s); return true; }
        if e.stat != s || e.stat.changed != s.changed { e.stat = s; self.new_index.insert(k.into()); }
        false
    }
    /// A folder got other capitals: the files in it lie at another place now, for disks that know capitals apart.
    pub fn respell(&mut self, files: &[(String, Stat)]) {
        for (p, _) in files {
            let k = key(p);
            if let Some(e) = self.index.get_mut(&k).filter(|e| e.path != *p && leaf(&e.path) == leaf(p)) { e.path = p.clone(); self.new_index.insert(k); }
        }
    }
    /// Which files of a listing have to be read: `(changed or new, missing)`.
    pub fn compare(&self, files: &[(String, Stat)]) -> (Vec<String>, Vec<String>) {
        let mut left: BTreeSet<&str> = self.index.keys().map(|k| k.as_str()).collect();
        let mut read = vec![];
        for (p, s) in files {
            let k = key(p);
            left.remove(k.as_str());
            if self.index.get(&k).is_none_or(|e| !e.stat.untouched(s) || leaf(&e.path) != leaf(p)) { read.push(p.clone()); }
        }
        (read, left.into_iter().map(String::from).collect())
    }
    /// Takes in what was found: `fresh` are the files read, `missing` the entries not found, `busy` the system numbers of files
    /// that are just being written, `dirs` all folders. If more than `limit` files vanished, nothing is taken in.
    pub fn learn(&mut self, fresh: Vec<(String, Stat, Body)>, missing: Vec<String>, busy: &[u64], dirs: &[String], limit: usize) -> Learned {
        let mut news: Vec<(String, Stat, Body)> = vec![];
        let mut changes = 0;
        let mut edits = vec![];
        if !self.asked.files.is_empty() { self.used_again(&fresh); }
        for f in fresh { if self.index.contains_key(&key(&f.0)) { edits.push(f) } else { news.push(f) } }
        let mut moves = vec![];
        let mut gone = vec![];
        for k in missing {
            let Some(e) = self.index.get(&k) else { continue };
            // a safe copy keeps what it was given, as long as the giver has it
            if self.keep && self.recs.get(&e.id).is_some_and(|r| r.shown(&e.hash) && r.body.live.iter().any(|b| b.1.hash == e.hash && b.1.by != self.me)) { self.lost(&k); changes += 1; continue; }
            if e.stat.ino != 0 && busy.contains(&e.stat.ino) { continue; }
            // Android gives the number of a deleted file to the next new one: 60 files deleted and one note written would be 59 deleted
            // and one renamed. Without the same contents it counts as deleted and new; both ways nothing is lost
            let by_number = news.iter().position(|n| self.is_it(e, n));
            match by_number.or_else(|| news.iter().position(|n| n.2.hash == e.hash)) { Some(i) if !self.flaw.is(6) => moves.push((k, news.remove(i))), _ => gone.push(k) }
        }
        // what is asked about may lie here under another name by now
        let mut found = vec![];
        if !self.asked.files.is_empty() && !news.is_empty() {
            let (numbers, all): (BTreeSet<u64>, BTreeSet<Hash>) = (news.iter().map(|n| n.1.ino).collect(), news.iter().map(|n| n.2.hash).collect());
            for (at, e) in self.asked.files.iter().filter(|e| numbers.contains(&e.1.stat.ino) || all.contains(&e.1.hash)) {
                if let Some(i) = news.iter().position(|n| self.is_it(e, n)).or_else(|| news.iter().position(|n| e.size > 0 && n.2.hash == e.hash)) { found.push((at.clone(), news.remove(i))); }
            }
        }
        // taken out before others come in: another version of the same file may be deleted at the same time
        let found: Vec<_> = found.into_iter().filter_map(|(at, n)| Some((self.asked.files.remove(&at)?, n))).collect();
        if self.again { for k in std::mem::take(&mut gone) { self.lost(&k); changes += 1; } self.asked = Asked::default(); self.new_asked = true; }
        let mut asked = 0;
        if let Some(now) = self.asking { for k in std::mem::take(&mut gone) { if let Some(e) = self.take_entry(&k) {
            if self.asked.files.is_empty() { self.asked.since = now; }
            asked += 1;
            self.ask_about(k, e);
        } } }
        if gone.len() > limit { for (e, _) in found { self.asked.files.insert((key(&e.path), e.id), e); } return Learned { held: gone.len(), names: gone.iter().filter_map(|k| self.index.get(k)).take(200).map(|e| e.path.clone()).collect(), ..Default::default() }; }
        let mut left: BTreeSet<Hash> = BTreeSet::new();
        let mut u = None;
        for (p, s, b) in edits {
            let k = key(&p);
            let Some(e) = self.index.get_mut(&k) else { continue };
            if e.hash != b.hash { left.insert(e.hash); }
            if leaf(&e.path) != leaf(&p) {
                changes += 1;
                let (before, second) = (e.stat, !e.main);
                // a second version that was given to a safe copy stays wanted, whatever name it gets here
                if second && self.given(&k) && !self.flaw.is(43) { if let Some(e) = self.index.get_mut(&k) { e.path = p.clone(); self.new_index.insert(k.clone()); } } else { self.moved(&k, &p, before, &mut u); }
            }
            changes += self.take_in(&k, b, s) as usize;
        }
        for (k, (p, s, b)) in moves {
            changes += 1;
            let before = self.index[&k].stat;
            self.moved(&k, &p, before, &mut u);
            self.take_in(&key(&p), b, s);
        }
        for (e, (p, s, b)) in found {
            changes += 1;
            self.new_asked = true;
            let e = self.put_again(e);
            let before = e.stat;
            self.move_it(e, &p, before, &mut u);
            self.take_in(&key(&p), b, s);
        }
        left.extend(gone.iter().filter_map(|k| self.index.get(k)).map(|e| e.hash));
        self.hold_twins(&left, &gone.iter().collect());
        let deleted = gone.len();
        for k in gone { changes += 1; self.gone(&k); }
        if !news.is_empty() { let mut u = self.unclaimed(); for (p, s, b) in news { changes += 1; self.fresh(&p, b, s, &mut u); } }
        for id in self.new_recs.clone() { self.mend(&id); }
        // folders
        let here: BTreeMap<String, &String> = dirs.iter().map(|d| (key(d), d)).collect();
        let inside = self.asked_in();
        for k in self.dirs.keys().filter(|k| !here.contains_key(*k)).cloned().collect::<Vec<_>>() {
            if let Some((p, true)) = self.dirs.remove(&k) {
                if self.again { continue; }
                // it belongs to the question, also if it goes only after that has begun: whoever deletes a folder deletes its files first
                let late = !self.flaw.is(52) && (inside.contains(&k) || k.match_indices('/').any(|i| self.asked.dirs.contains_key(&k[..i.0])));
                if !self.asked.files.is_empty() && (self.asking.is_some() || late) { self.asked.dirs.insert(k, p); self.new_asked = true; continue; }
                changes += self.folder_gone(&p) as usize;
            }
        }
        let spelled: BTreeSet<&String> = dirs.iter().collect();
        for (k, p) in here {
            self.new_asked |= self.asked.dirs.remove(&k).is_some();
            if let Some(d) = self.dirs.get_mut(&k) { if !spelled.contains(&d.0) { d.0 = p.clone(); } continue; }
            self.dirs.insert(k, (p.clone(), true));
            let (d, id) = (self.dot(), born("folder", p, 0));
            let r = self.recs.entry(id).or_default();
            r.dir = true;
            if r.path().is_none() { changes += 1; let all = r.place.dots(); r.place.write(&all, d, Place::At { path: p.clone(), with: vec![] }); self.new_recs.insert(id); }
        }
        self.no_question();
        self.no_folder();
        self.asked_folders();
        Learned { changes, deleted, asked, ..Default::default() }
    }
    /// Whether the system says that this new file is that missing one, moved.
    fn is_it(&self, e: &Entry, n: &(String, Stat, Body)) -> bool { !self.not_it.contains(&key(&n.0)) && e.stat.ino != 0 && n.1.ino == e.stat.ino && (!self.gives && (!self.reused || self.flaw.is(32)) || n.2.hash == e.hash) }
    /// Someone saved at the very moment the engine swapped or removed the file: what they saved becomes a version of its own.
    pub fn rescued(&mut self, k: &str, mut body: Body) {
        let d = self.dot();
        body.by = self.me;
        if self.flaw.is(7) { return; }
        let Some(e) = self.index.get(k) else { return };
        let r = self.recs.entry(e.id).or_default();
        let over: Vec<Dot> = e.bodies(r).into_iter().filter(|d| !self.keep || self.flaw.is(56) || r.body.live.iter().any(|b| b.0 == *d && b.1.by == self.me)).collect();
        let h = body.hash;
        r.body.write(&over, d, body);
        if !r.shown(&h) { let path = r.path().unwrap_or(&e.path).to_string(); let d = Dot { life: self.life, seq: self.seq + 1 }; self.seq += 1; r.place.write(&[], d, Place::At { path, with: vec![h] }); }
        self.new_recs.insert(e.id);
    }

    /// A program went on writing into a file after it was taken away (it had it open). What it wrote is a version of its own.
    pub fn late(&mut self, id: Id, path: &str, old: &Hash, mut body: Body) {
        let (d, d2) = (self.dot(), self.dot());
        body.by = self.me;
        let r = self.recs.entry(id).or_default();
        let (h, path) = (body.hash, r.path().unwrap_or(path).to_string());
        // a safe copy keeps what it was given
        let over: Vec<Dot> = r.body.live.iter().filter(|b| b.1.hash == *old && (!self.keep || b.1.by == self.me || self.flaw.is(56))).map(|b| b.0).collect();
        if r.body.live.iter().any(|b| b.1.hash == h) && r.shown(&h) { return; }
        r.body.write(&over, d, body);
        if r.path().is_none() || !r.shown(&h) { r.place.write(&[], d2, Place::At { path, with: vec![h] }); }
        self.new_recs.insert(id);
    }

    /// A person takes back a choice: this version lies beside the other one again.
    pub fn again(&mut self, id: Id, path: &str, body: Body) {
        let (d, d2) = (self.dot(), self.dot());
        let r = self.recs.entry(id).or_default();
        let (h, path) = (body.hash, r.path().unwrap_or(path).to_string());
        if r.body.live.iter().any(|b| b.1.hash == h) && r.shown(&h) { return; }
        r.body.write(&[], d, body);
        if r.path().is_none() || !r.shown(&h) { r.place.write(&[], d2, Place::At { path, with: vec![h] }); }
        self.new_recs.insert(id);
    }
    /// A person chose: this version goes. If another version lies beside it, that one takes the plain name. The file itself has to be
    /// taken away first.
    pub fn discard(&mut self, k: &str) {
        self.by_us(k);
        let id = self.index.get(k).map(|e| e.id);
        self.gone(k);
        // the other one is chosen, and that is said aloud: if somebody else chooses the other way round at the same time, both stay
        let others: Vec<String> = self.index.iter().filter(|(_, e)| Some(e.id) == id).map(|e| e.0.clone()).collect();
        for k in others { self.hold(&k); }
    }
    /// A person wants an earlier version back: it counts as if they had just saved it. What lies there now gives way to it: of a file
    /// with two versions the one at `path`, and the main one if none of them lies there.
    /// `known`: what it takes the place of, if that is not simply what lies here. `beside`: it takes nobody's place, and is a version beside
    /// the others again.
    pub fn bring_back(&mut self, id: Id, path: &str, mut body: Body, known: Option<Entry>, beside: bool) {
        let (d, d2, d3) = (self.dot(), self.dot(), self.dot());
        body.by = self.me;
        // nobody knows any more whose it was: a new file
        let id = if id != [0; 16] { id } else { let mut n = 0; loop { let i = born("file", path, n); if self.recs.get(&i).is_none_or(|r| r.path().is_none()) { break i; } n += 1; } };
        let here = if beside { None } else { known.as_ref().or_else(|| self.index.get(&key(path)).filter(|e| e.id == id && !self.flaw.is(65))).or_else(|| self.index.values().find(|e| e.id == id && e.main)).cloned() };
        let r = self.recs.entry(id).or_default();
        let (h, path) = (body.hash, r.path().unwrap_or(path).to_string());
        let over = match &here { Some(e) if !self.keep => e.bodies(r), _ => r.body.live.iter().filter(|b| b.1.hash == h).map(|b| b.0).collect() };
        for l in r.body.live.clone() { if over.contains(&l.0) && l.1.hash != h { r.remember(short(&l.1.hash)); } }
        r.body.write(&over, d, body);
        if let Some(e) = &here { if e.hash != h { let seen = e.places(r); r.unclaim(&seen, d3, &e.hash); } }
        if !r.placed() || !r.shown(&h) { r.place.write(&[], d2, Place::At { path, with: vec![h] }); }
        r.time.live.clear();
        self.new_recs.insert(id);
    }
    /// The person moved this file to a place that is left out here. For the others it has moved there; here it is not kept any more.
    pub fn put_apart(&mut self, k: &str, to: &str) {
        let Some(s) = self.index.get(k).map(|e| e.stat) else { return };
        self.moved(k, to, s, &mut None);
        self.take_entry(&key(to));
    }
    /// This file gets a record of its own here, and with it another name if the one it has is wanted for something else. What it was
    /// before goes on without it.
    /// `up`: the folder it lies in that has to go, so that it is this one that gets another name.
    fn split(&mut self, k: &str, from: Option<&str>, up: Option<&str>, items: &BTreeMap<String, Item>, dirs: &BTreeMap<String, String>) {
        let Some(mut e) = self.index.get(k).cloned() else { return };
        let free = from.is_none() && up.is_none() && !items.contains_key(k) && !dirs.contains_key(k);
        for n in if from.is_some() || free { 1 } else { 2 }.. {
            let parts = up.map_or(e.path.split('/').count(), |u| u.split('/').count());
            let cut = e.path.match_indices('/').nth(parts - 1).map_or(e.path.len(), |i| i.0);
            let top = other_name(&e.path[..cut], from, n);
            let path = if free && n == 1 { e.path.clone() } else { format!("{top}{}", &e.path[cut..]) };
            let (at, id) = (key(&path), born("kept", &path, 0));
            // no folder where a file lies already, not even one that only this copy still keeps: that one would have to go to history
            if up.is_some() && at.match_indices('/').map(|i| &at[..i.0]).any(|u| items.contains_key(u) || self.index.contains_key(u) && !self.flaw.is(89)) { continue; }
            if items.contains_key(&at) || dirs.contains_key(&at) || at != k && self.index.contains_key(&at) || self.recs.get(&id).is_some_and(|r| r.path().is_some()) { continue; }
            let (d, d2, d3) = (self.dot(), self.dot(), self.dot());
            if let Some(r) = self.recs.get_mut(&e.id) {
                let (mine, seen) = (e.bodies(r), e.places(r));
                if mine.len() < r.body.live.len() { r.body.drop(&mine); r.unclaim(&seen, d3, &e.hash); }
            }
            self.new_recs.extend([e.id, id]);
            if from.is_none() { self.aside.insert(id, path.clone()); }
            let r = self.recs.entry(id).or_default();
            let (all, places) = (r.body.dots(), r.place.dots());
            r.body.write(&all, d, Body { hash: e.hash, size: e.size, mtime: e.mtime, by: self.me });
            r.place.write(&places, d2, Place::At { path, with: vec![e.hash] });
            (e.id, e.dots, e.place, e.main) = (id, vec![d], vec![d2], true);
            return self.put_entry(e);
        }
    }
    /// A safe copy keeps what was deleted where it came from. If such a file lies where something new has to go, it steps aside, and does
    /// not go to history.
    pub fn step_aside(&mut self) {
        if !self.keep || self.flaw.is(35) { return; }
        // contents that were deleted there, perhaps under another name that this device never heard of
        let buried: BTreeSet<&Hash> = self.recs.values().flat_map(|r| &r.place.live).filter_map(|p| match &p.1 { Place::Gone { over, .. } => Some(over), _ => None }).flatten()
            .chain(self.recs.values().flat_map(|r| &r.dead).map(|b| &b.hash)).collect();
        let old = |e: &Entry| self.recs.get(&e.id).is_some_and(|r| if r.body.live.iter().any(|b| b.1.hash == e.hash) { !r.shown(&e.hash) } else { r.path().is_none() || buried.contains(&e.hash) && !self.flaw.is(39) });
        let all: Vec<(String, Hash)> = self.index.iter().filter(|x| old(x.1)).map(|x| (x.0.clone(), x.1.hash)).collect();
        if all.is_empty() { return; }
        let (items, dirs) = self.view();
        for (k, h) in all {
            // a file has to go where the folder is that this one lies in
            let up = k.match_indices('/').map(|i| &k[..i.0]).find(|u| items.contains_key(*u) && !self.flaw.is(40));
            // or its record goes on with something else, and it would have to give way to that
            let on = self.index.get(&k).and_then(|e| self.recs.get(&e.id)).is_some_and(|r| r.path().is_some()) && !self.flaw.is(41);
            // with its record the plan would let it go, which is right only where the same contents go on lying at another place
            if (up.is_some() || items.contains_key(&k) || dirs.contains_key(&k)) && !on || on && !items.values().any(|i| i.hash == h) { self.split(&k, None, up, &items, &dirs); }
        }
    }
    /// So many files lie here that the others do not have: they were deleted there, or made here and told to nobody.
    pub fn extra(&self) -> usize {
        let untold = |d: &Dot| self.alone.get(&d.life).is_some_and(|n| d.seq > *n);
        self.index.values().filter(|e| self.recs.get(&e.id).is_none_or(|r| {
            let own = r.body.live.iter().map(|b| &b.0).chain(r.place.live.iter().map(|p| &p.0)).all(untold);
            !r.wants(&e.hash) || r.body.live.iter().filter(|b| b.1.hash == e.hash).all(|b| untold(&b.0) && (own || b.1.by == self.me))
        })).count()
    }
    /// Whether this version was given to a safe copy, and not made here.
    pub fn given(&self, k: &str) -> bool { self.keep && self.index.get(k).is_some_and(|e| self.recs.get(&e.id).is_some_and(|r| r.body.live.iter().any(|b| b.1.hash == e.hash && b.1.by != self.me))) }
    /// Both versions stay. On a safe copy the one that was made here becomes a file of its own, so that the given one goes on being kept.
    pub fn part(&mut self, k: &str) {
        let Some(id) = self.index.get(k).map(|e| e.id) else { return };
        let own = self.index.iter().filter(|x| x.1.id == id).map(|x| x.0.clone()).find(|k| !self.given(k)).filter(|_| self.keep);
        match own {
            Some(o) if self.index[&o].main => {
                let (items, dirs) = self.view();
                let me = self.names.get(&self.me).cloned().unwrap_or_else(|| "this device".into());
                self.split(&o, Some(&me), None, &items, &dirs);
            }
            Some(o) => self.detach(&o),
            None => self.detach(k),
        }
    }
    /// What lies here at the first look after a while in which the folder was not kept is there because the person wants it, also what
    /// had been deleted elsewhere before, or was only kept by a safe copy.
    pub fn claim_all(&mut self) {
        let all: Vec<String> = self.index.iter().filter(|x| self.recs.get(&x.1.id).is_some_and(|r| r.path().is_none() || !r.wants(&x.1.hash) && !self.flaw.is(101))).map(|x| x.0.clone()).collect();
        for k in all { self.hold(&k); }
    }
    /// A person chose: both stay, and this second version is a file of its own from now on, under the name it has.
    pub fn detach(&mut self, k: &str) {
        if let Some(e) = self.index.get(k).filter(|e| !e.main) { let (p, s) = (e.path.clone(), e.stat); self.moved(k, &p, s, &mut None); }
    }
    /// Not deleted by a person, only lost: these files are to come back from the other devices.
    pub fn lost(&mut self, k: &str) { self.take_entry(k); }

    /// Every device of this folder was asked, and none has these contents, not even in its history: nobody waits for them any
    /// longer. Should they turn up after all, they count as a new file.
    pub fn give_up(&mut self, hash: &Hash) {
        if self.index.values().any(|e| e.hash == *hash) { return; }
        let ids: Vec<Id> = self.recs.iter().filter(|(_, r)| r.path().is_some() && r.body.live.iter().any(|b| b.1.hash == *hash)).map(|r| *r.0).collect();
        for id in ids {
            let d = self.dot();
            let Some(r) = self.recs.get_mut(&id) else { continue };
            let dots: Vec<Dot> = r.body.live.iter().filter(|b| b.1.hash == *hash).map(|b| b.0).collect();
            for d in &dots { r.miss(*d); }
            r.miss(sought(hash));
            if dots.len() < r.body.live.len() { r.body.drop(&dots); let all = r.place.dots(); r.unclaim(&all, d, hash); } else if let Some(p) = r.path().map(String::from) { let all = r.place.dots(); r.miss(d); r.place.write(&all, d, Place::Gone { path: p, over: vec![*hash] }); }
            self.new_recs.insert(id);
            self.have_it(&id);
        }
    }

    // ---------- what the folder should look like ----------
    /// The files and the folders, the same on every device that knows the same.
    pub fn view(&self) -> (BTreeMap<String, Item>, BTreeMap<String, String>) {
        let mut dirs: BTreeMap<String, String> = BTreeMap::new();
        let mut files = vec![];
        for (id, r) in &self.recs {
            let Some(p) = r.path() else { continue };
            let mut up = if r.dir { Some(p) } else { files.push((key(p), *id, p, r)); parent(p) };
            while let Some(x) = up { let e = dirs.entry(key(x)).or_insert_with(|| x.into()); if x < e.as_str() { *e = x.into(); } up = parent(x); }
        }
        files.sort_by(|a, b| (&a.0, a.1).cmp(&(&b.0, b.1)));
        let wanted: BTreeSet<&str> = files.iter().map(|f| f.0.as_str()).collect();
        let mut out: BTreeMap<String, Item> = BTreeMap::new();
        let mut later = vec![];
        for (k, id, p, r) in &files {
            let place = r.place.dots();
            for (i, g) in r.groups().into_iter().enumerate() {
                let item = Item { id: *id, path: p.to_string(), hash: g.hash, size: g.size, mtime: g.mtime, by: g.by, dots: g.dots, place: place.clone(), main: i == 0 };
                if i == 0 && !dirs.contains_key(k) && !out.contains_key(k) { out.insert(k.clone(), item); } else { later.push((i > 0, item, g.by)); }
            }
        }
        later.sort_by(|a, b| (a.0, key(&a.1.path), a.1.id, a.1.hash).cmp(&(b.0, key(&b.1.path), b.1.id, b.1.hash)));
        for (second, mut item, by) in later {
            let from = if second { Some(self.names.get(&by).map_or("another device", |s| s.as_str())) } else { None };
            for n in if second { 1 } else { 2 }.. {
                let name = other_name(&item.path, from, n);
                let k = key(&name);
                if out.contains_key(&k) || dirs.contains_key(&k) || wanted.contains(k.as_str()) { continue; }
                item.path = name;
                out.insert(k, item);
                break;
            }
        }
        (out, dirs)
    }
    /// What has to be done on this disk now. Some of it may have to wait for the rest; then ask again afterwards.
    pub fn plan(&mut self) -> Vec<Op> {
        let (mut items, mut dirs) = self.view();
        let all = items.len();
        if self.skip != Skip::default() { items.retain(|k, _| !self.skip.has(k)); let mut up = BTreeSet::new(); for k in items.keys() { let mut p = parent(k); while let Some(x) = p { if !up.insert(x.to_string()) { break; } p = parent(x); } } dirs.retain(|k, _| !self.skip.has(k) || up.contains(k)); }
        self.left_out = all - items.len();
        // what a person is asked about does not come back before the answer. What the others have deleted or changed meanwhile is no
        // question any more
        self.no_question();
        if !self.asked.files.is_empty() && !self.flaw.is(47) {
            let asked: BTreeSet<(Id, Hash)> = self.asked.files.values().map(|e| (e.id, e.hash)).collect();
            let mut still = BTreeSet::new();
            items.retain(|_, i| { let is = asked.contains(&(i.id, i.hash)); if is { still.insert((i.id, i.hash)); } !is });
            if still.len() < asked.len() {
                // and that somebody could not find it is no answer
                let open: BTreeSet<(String, Id)> = self.asked.files.iter().filter(|(at, e)| still.contains(&(e.id, e.hash)) || !self.flaw.is(78) && self.recs.get(&e.id).is_some_and(|r| self.given_up(r, e))
                    // nor is it one that somebody has a newer version: something damaged lies here, and must not get past the question
                    || !self.flaw.is(82) && self.odd.contains_key(*at)).map(|x| x.0.clone()).collect();
                if open.len() < self.asked.files.len() { self.asked.files.retain(|at, _| open.contains(at)); self.new_asked = true; }
            }
            let up: BTreeSet<&str> = items.keys().flat_map(|k| k.match_indices('/').map(|i| &k[..i.0])).collect();
            let gone: BTreeSet<String> = self.asked.dirs.keys().cloned().collect();
            dirs.retain(|k, _| !gone.contains(k) || up.contains(k.as_str()));
            self.asked_folders();
        }
        // everything goes into the folder that is really there, however the others spell it: some disks know capitals apart
        let mut real: BTreeMap<String, String> = BTreeMap::new();
        for (k, p) in &mut dirs {
            let own = match (self.dirs.get(k), parent(k).and_then(|u| real.get(u))) { (Some(d), _) => d.0.clone(), (None, Some(u)) => format!("{u}/{}", leaf(p)), _ => p.clone() };
            if own != *p { *p = own.clone(); }
            real.insert(k.clone(), own);
        }
        if !self.flaw.is(36) { for (k, i) in &mut items { if let Some(u) = parent(k).and_then(|u| real.get(u)) { if parent(&i.path) != Some(u.as_str()) { i.path = format!("{u}/{}", leaf(&i.path)); } } } }
        let mut mine: BTreeMap<Id, Vec<String>> = BTreeMap::new();
        for (k, e) in &self.index { mine.entry(e.id).or_default().push(k.clone()); }
        let mut wants: BTreeMap<Id, Vec<&Item>> = BTreeMap::new();
        for i in items.values() { wants.entry(i.id).or_default().push(i); }
        let (mut ops, mut later) = (vec![], vec![]);
        for (id, mut want) in wants {
            let mut have = mine.remove(&id).unwrap_or_default();
            let mut pairs: Vec<(String, &Item)> = vec![];
            let mut pair = |f: &dyn Fn(&Entry, &Item) -> bool| {
                let mut i = 0;
                while i < want.len() { if let Some(j) = have.iter().position(|k| f(&self.index[k], want[i])) { pairs.push((have.remove(j), want.remove(i))); } else { i += 1; } }
            };
            pair(&|e, i| e.hash == i.hash && key(&e.path) == key(&i.path));
            pair(&|e, i| e.hash == i.hash);
            // what lies where a version belongs stays there, else names could go round in a circle for ever
            // and of two that were both the main one, the one that lies there already
            if !self.flaw.is(61) { pair(&|e, i| e.main && i.main && key(&e.path) == key(&i.path)); }
            if self.flaw.is(51) { pair(&|e, i| e.main == i.main); } else { pair(&|e, i| e.main && i.main); pair(&|e, i| key(&e.path) == key(&i.path)); }
            pair(&|_, _| true);
            for (k, i) in pairs {
                let Some(e) = self.index.get_mut(&k) else { continue };
                if same(&e.path, &i.path) || (k == key(&i.path) && leaf(&e.path) == leaf(&i.path)) {
                    if e.hash != i.hash { ops.push(Op::Swap { key: k, item: i.clone() }); continue; }
                    if (&e.dots, &e.place, e.main) != (&i.dots, &i.place, i.main) { ops.push(Op::Known { key: k.clone(), item: i.clone() }); }
                    // or an earlier version put it in place with the time of another file: nobody touched it since, so that is set right
                    let wrong = e.stat.mtime.abs_diff(i.mtime) >= 2_000_000_000 && !self.undated.contains(&k) && !self.flaw.is(112);
                    if e.mtime != i.mtime || wrong { ops.push(Op::Time { key: k, mtime: i.mtime }); }
                } else { ops.push(Op::Rename { from: k, to: i.path.clone(), place: i.place.clone() }); }
            }
            for i in want { later.push(Op::Create { item: i.clone() }); }
            for k in have { ops.push(Op::Remove { key: k }); }
        }
        if !self.keep { for k in mine.into_values().flatten() { ops.push(Op::Remove { key: k }); } }
        // folders that are needed, from the top down
        for (k, p) in &dirs {
            match self.dirs.get_mut(k) { Some(d) => d.1 = true, None => ops.push(Op::Mkdir { path: p.clone() }) }
        }
        for k in self.dirs.keys().rev() { if !dirs.contains_key(k) { ops.push(Op::Rmdir { key: k.clone() }); } }
        ops.extend(later);
        ops
    }

    // ---------- what was done on the disk ----------
    /// The file is really there, so what is new about it holds for it too.
    pub fn did_know(&mut self, k: &str, i: &Item) { if let Some(e) = self.index.get_mut(k) { (e.dots, e.place, e.main) = (i.dots.clone(), i.place.clone(), i.main); self.new_index.insert(k.into()); } }
    /// A file has its new name.
    pub fn did_rename(&mut self, from: &str, to: &str, place: &[Dot], stat: Stat) { self.by_us(from); if let Some(mut e) = self.take_entry(from) { (e.path, e.stat) = (to.into(), stat); if !self.flaw.is(9) { e.place = place.to_vec(); } self.put_entry(e); } }
    /// New contents are in place.
    pub fn did_put(&mut self, i: &Item, stat: Stat) {
        self.by_us(&key(&i.path));
        self.put_entry(Entry { id: i.id, path: i.path.clone(), hash: i.hash, size: i.size, mtime: i.mtime, dots: i.dots.clone(), place: i.place.clone(), main: i.main, stat });
    }
    /// A file is no longer here, by the engine's own doing.
    pub fn did_remove(&mut self, k: &str) { self.by_us(k); self.take_entry(k); }
    /// What lies there goes, or gets another name, by the engine's own doing.
    fn by_us(&mut self, k: &str) { if let Some(e) = self.index.get(k) { self.ours.insert((k.into(), e.hash), e.stat.mtime); } }
    /// The time was set.
    pub fn did_time(&mut self, k: &str, mtime: i64, stat: Stat) { if let Some(e) = self.index.get_mut(k) { (e.mtime, e.stat) = (mtime, stat); self.new_index.insert(k.into()); if stat.mtime.abs_diff(mtime) >= 2_000_000_000 { self.undated.insert(k.into()); } } }
    /// A folder is there.
    pub fn did_mkdir(&mut self, p: &str) { self.dirs.insert(key(p), (p.into(), true)); }
    /// A folder is away, or could not be taken away because something unknown is in it.
    pub fn did_rmdir(&mut self, k: &str, away: bool) { if away { self.dirs.remove(k); } else if let Some(d) = self.dirs.get_mut(k) { d.1 = false; } }

    /// One fingerprint for all that a person could see of this folder. Equal on two devices: nothing left to tell.
    pub fn digest(&self) -> [u8; 16] {
        let mut sum = [0u8; 16];
        for (id, r) in &self.recs { let h = r.digest(id); for i in 0..16 { sum[i] ^= h[i]; } }
        sum
    }
}
impl Rec {
    /// Fingerprint of what is current in this record.
    pub fn digest(&self, id: &Id) -> [u8; 16] {
        let mut h = blake3::Hasher::new();
        h.update(id);
        for (d, p) in &self.place.live { h.update(&d.life.to_le_bytes()).update(&d.seq.to_le_bytes()); if let Place::At { path, .. } = p { h.update(path.as_bytes()); } }
        h.update(b"|");
        for (d, b) in &self.body.live { h.update(&d.life.to_le_bytes()).update(&d.seq.to_le_bytes()).update(&b.hash).update(&b.mtime.to_le_bytes()); }
        for (d, t) in &self.time.live { h.update(&d.life.to_le_bytes()).update(&d.seq.to_le_bytes()).update(&t.1.to_le_bytes()); }
        h.finalize().as_bytes()[..16].try_into().unwrap_or_default()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    /// One file, two versions, both in the hands of somebody at `p1`; elsewhere B was deleted at the same time. Whoever moves only A must
    /// leave standing that somebody has B: else nobody would hold it any more, and it would be gone everywhere. (Mistake 29.)
    #[test]
    fn a_move_leaves_the_other_version() {
        let (a, b) = ([1; 32], [2; 32]);
        let dot = |seq| Dot { life: 1, seq };
        let body = |hash| Body { hash, size: 1, mtime: 0, by: 1 };
        for careless in [false, true] {
            let mut r = Rec::default();
            r.body.write(&[], dot(1), body(a));
            r.body.write(&[], dot(2), body(b));
            r.place.write(&[], dot(3), Place::At { path: "x".into(), with: vec![a, b] });
            r.place.write(&[], dot(4), Place::Gone { path: "x".into(), over: vec![b] });
            assert!(r.shown(&a) && r.shown(&b));
            r.set_at(&[dot(3)], dot(5), "y", a, careless);
            assert!(r.shown(&a) && r.path() == Some("y"));
            assert_eq!(r.shown(&b), !careless);
        }
    }
}
