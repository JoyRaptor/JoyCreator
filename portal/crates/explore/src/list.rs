//! Lists: one folder, or the newest out of all places. Newest first, a page
//! at a time, with a mark to go on from.
//!
//! Each of these is a pure function of the disk and the places: the allowed
//! folders are checked again at every page, nothing is remembered between
//! pages, and only as many items are held as one page has. So a folder of a
//! hundred thousand files costs a walk a page, not memory.

use crate::disk::{Disk, Seen};
use crate::kinds;
use crate::places::{Fault, Place, Places, unseen};
use sha2::{Digest, Sha256};
use std::cmp::{Ordering, Reverse};
use std::collections::BinaryHeap;
use std::path::{Path, PathBuf};

/// The most items in one page.
pub const PAGE: usize = 500;
/// The most things a walk through all places looks at before it says it stopped.
pub const WALK_LIMIT: u64 = 200_000;
/// How many bytes of a file are read where the name alone does not say what it is.
const LOOK: usize = 16;

/// One file or folder.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Item {
    /// Its name, with its ending.
    pub name: String,
    /// Where it really is.
    pub path: PathBuf,
    /// A folder.
    pub dir: bool,
    /// Bytes; 0 for a folder.
    pub size: u64,
    /// Last changed: milliseconds since 1970.
    pub at: i64,
    /// What it is: an id of the kinds table.
    pub kind: &'static str,
    /// Its contents are not on this disk; it is told by its name alone and never opened.
    pub away: bool,
}

/// What is asked of a list.
#[derive(Clone, Debug, Default)]
pub struct Ask {
    /// The mark of the page before; none for the first page.
    pub after: Option<String>,
    /// How many items; 0 means a full page.
    pub count: usize,
    /// Only these kinds; empty for all.
    pub kinds: Vec<String>,
    /// Only names with all of these words in them, capitals aside.
    pub text: String,
    /// Of one folder, only the folders in it that come after the one of this name.
    pub folders_after: Option<String>,
}

/// One page.
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct Page {
    /// Files, newest first.
    pub items: Vec<Item>,
    /// The folders in it, by name; only with the first page of one folder.
    pub folders: Vec<Item>,
    /// How many folders are in it, on all pages together.
    pub folders_total: u64,
    /// There are more folders after these: ask again with the last one's name.
    pub folders_more: bool,
    /// How many files fit what was asked, on all pages together.
    pub total: u64,
    /// There are more after these.
    pub more: bool,
    /// Where to go on from; at most 64 bytes.
    pub mark: Option<String>,
    /// Things that could not be read or whose names are not text.
    pub left_out: u32,
    /// The walk stopped at its limit: there may be more that was not looked at.
    pub cut: bool,
    /// Of one folder: a number that changes when anything it shows does. Not told to the page.
    pub print: u64,
}

/// Where an item stands in the order: newest first, and among those of one
/// moment by a fingerprint of the path, so the order is the same on every page.
#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord)]
pub(crate) struct Rank(pub(crate) Reverse<i64>, [u8; 16]);

pub(crate) fn rank(at: i64, path: &Path) -> Rank {
    let hash = Sha256::digest(path.to_string_lossy().as_bytes());
    let mut short = [0; 16];
    short.copy_from_slice(&hash[..16]);
    Rank(Reverse(at), short)
}

pub(crate) fn mark_of(r: &Rank) -> String {
    let mut out = String::with_capacity(48);
    for b in r.0.0.to_be_bytes().iter().chain(&r.1) {
        out.push_str(&format!("{b:02x}"));
    }
    out
}

pub(crate) fn rank_of(mark: &str) -> Result<Rank, Fault> {
    let bad = || "That list cannot be gone on from: ask it from the start".to_string();
    if mark.len() != 48 || !mark.is_ascii() {
        return Err(bad());
    }
    let mut bytes = [0u8; 24];
    for (i, b) in bytes.iter_mut().enumerate() {
        *b = u8::from_str_radix(&mark[i * 2..i * 2 + 2], 16).map_err(|_| bad())?;
    }
    let (at, hash) = bytes.split_at(8);
    let mut short = [0; 16];
    short.copy_from_slice(hash);
    let mut eight = [0; 8];
    eight.copy_from_slice(at);
    Ok(Rank(Reverse(i64::from_be_bytes(eight)), short))
}

/// An item with its place in the order, so a heap can keep the best of them.
struct Ranked(Rank, Item);

impl PartialEq for Ranked {
    fn eq(&self, other: &Self) -> bool {
        self.0 == other.0
    }
}
impl Eq for Ranked {}
impl PartialOrd for Ranked {
    fn partial_cmp(&self, other: &Self) -> Option<Ordering> {
        Some(self.cmp(other))
    }
}
impl Ord for Ranked {
    fn cmp(&self, other: &Self) -> Ordering {
        self.0.cmp(&other.0)
    }
}

/// Keeps the first `room` of what it is given, in the order of [`Rank`].
struct Best {
    room: usize,
    heap: BinaryHeap<Ranked>,
}

impl Best {
    fn new(room: usize) -> Self {
        Best {
            room,
            heap: BinaryHeap::with_capacity(room + 1),
        }
    }

    /// Whether something of this rank would be kept.
    fn wants(&self, r: &Rank) -> bool {
        self.heap.len() < self.room || self.heap.peek().is_some_and(|worst| *r < worst.0)
    }

    /// Whether something changed at `at` could be kept, before its fingerprint is worked out.
    fn could(&self, at: i64, after: Option<&Rank>) -> bool {
        after.is_none_or(|a| at <= a.0.0)
            && (self.heap.len() < self.room
                || self.heap.peek().is_some_and(|worst| at >= worst.0.0.0))
    }

    fn offer(&mut self, r: Rank, item: Item) {
        self.heap.push(Ranked(r, item));
        if self.heap.len() > self.room {
            self.heap.pop();
        }
    }

    fn done(self) -> Vec<Ranked> {
        self.heap.into_sorted_vec()
    }
}

/// What a list lets through.
struct Sieve {
    kinds: Vec<String>,
    words: Vec<String>,
}

impl Sieve {
    fn new(ask: &Ask) -> Result<Self, Fault> {
        if let Some(k) = ask.kinds.iter().find(|k| !kinds::known(k)) {
            return Err(format!("There is no kind called {k}"));
        }
        Ok(Sieve {
            kinds: ask.kinds.clone(),
            words: ask
                .text
                .to_lowercase()
                .split_whitespace()
                .map(String::from)
                .collect(),
        })
    }

    /// The kind of a file if it is let through. The file is looked into only
    /// where a kind is asked for and the name alone does not settle it.
    fn kind(&self, disk: &dyn Disk, dir: &Path, seen: &Seen) -> Option<&'static str> {
        if !self.words.is_empty() {
            let small = seen.name.to_lowercase();
            if !self.words.iter().all(|w| small.contains(w.as_str())) {
                return None;
            }
        }
        let by_name = kinds::of(&seen.name, None);
        if self.kinds.is_empty() {
            return Some(by_name);
        }
        let kind = if kinds::needs_look(&seen.name) && !seen.away {
            looked(disk, &dir.join(&seen.name), &seen.name)
        } else {
            by_name
        };
        self.kinds.iter().any(|k| k == kind).then_some(kind)
    }
}

pub(crate) fn looked(disk: &dyn Disk, path: &Path, name: &str) -> &'static str {
    match disk.head(path, LOOK) {
        Ok(head) if !head.is_empty() => kinds::of(name, Some(&head)),
        _ => kinds::of(name, None),
    }
}

fn item(dir: &Path, seen: Seen, kind: &'static str) -> Item {
    Item {
        path: dir.join(&seen.name),
        name: seen.name,
        dir: seen.dir,
        size: seen.size,
        at: seen.at,
        kind,
        away: seen.away,
    }
}

/// Turns what the heap kept into a page: one more than asked was kept, to know whether there is more.
fn finish(disk: &dyn Disk, best: Best, count: usize, page: &mut Page) {
    let mut kept = best.done();
    page.more = kept.len() > count;
    kept.truncate(count);
    page.mark = if page.more {
        kept.last().map(|r| mark_of(&r.0))
    } else {
        None
    };
    page.items = kept
        .into_iter()
        .map(|Ranked(_, mut it)| {
            if kinds::needs_look(&it.name) && !it.away {
                it.kind = looked(disk, &it.path, &it.name);
            }
            it
        })
        .collect();
}

pub(crate) fn count_of(ask: &Ask) -> usize {
    if ask.count == 0 {
        PAGE
    } else {
        ask.count.min(PAGE)
    }
}

/// A number for a thing as it is now: another name, size or time gives another one.
fn print(seen: &Seen) -> u64 {
    use std::hash::{Hash, Hasher};
    let mut hash = std::collections::hash_map::DefaultHasher::new();
    // The time of a folder changes with what is in it, which this list does not show.
    let at = if seen.dir { 0 } else { seen.at };
    (&seen.name, seen.dir, seen.size, at).hash(&mut hash);
    hash.finish()
}

/// A number for everything a list of this folder shows: the same as
/// [`Page::print`] while nothing in it changed.
pub fn print_of(disk: &dyn Disk, places: &Places, dir: &Path) -> std::io::Result<u64> {
    let mut sum = 0u64;
    disk.each(dir, &mut |seen| {
        let left = seen.hidden
            || seen.link
            || unseen(&seen.name)
            || (seen.dir && places.shut(&dir.join(&seen.name)));
        if !left {
            sum = sum.wrapping_add(print(&seen));
        }
        true
    })?;
    Ok(sum)
}

/// One page of one folder. The folders in it come with the first page, by
/// name without regard to capitals, [`PAGE`] at a time: more of them are asked
/// for with [`Ask::folders_after`], and then only folders are answered.
pub fn folder(disk: &dyn Disk, places: &Places, path: &str, ask: &Ask) -> Result<Page, Fault> {
    let (dir, _) = places.resolve(disk, path)?;
    let after = ask.after.as_deref().map(rank_of).transpose()?;
    let sieve = Sieve::new(ask)?;
    let count = count_of(ask);
    let mut best = Best::new(count + 1);
    let mut page = Page::default();
    let mut folders = Vec::new();
    let only_folders = ask.folders_after.is_some();
    let read = disk.each(&dir, &mut |seen| {
        if seen.hidden || seen.link || unseen(&seen.name) {
            return true;
        }
        if seen.dir && places.shut(&dir.join(&seen.name)) {
            return true;
        }
        page.print = page.print.wrapping_add(print(&seen));
        if seen.dir {
            page.folders_total += 1;
            if after.is_none() || only_folders {
                folders.push(item(&dir, seen, kinds::FOLDER));
            }
            return true;
        }
        let Some(kind) = sieve.kind(disk, &dir, &seen) else {
            return true;
        };
        page.total += 1;
        if only_folders || !best.could(seen.at, after.as_ref()) {
            return true;
        }
        let r = rank(seen.at, &dir.join(&seen.name));
        if after.is_none_or(|a| r > a) && best.wants(&r) {
            best.offer(r, item(&dir, seen, kind));
        }
        true
    });
    page.left_out = read.map_err(|e| words(&e))?;
    // A folder swapped for a link while it was read shows here.
    if places.resolve(disk, path).map(|(again, _)| again) != Ok(dir) {
        return Err("That folder changed while it was read".into());
    }
    let order = |name: &str| (name.to_lowercase(), name.to_string());
    if let Some(last) = ask.folders_after.as_deref().map(order) {
        folders.retain(|f| order(&f.name) > last);
    }
    folders.sort_by_cached_key(|f| order(&f.name));
    page.folders_more = folders.len() > PAGE;
    folders.truncate(PAGE);
    page.folders = folders;
    finish(disk, best, count, &mut page);
    Ok(page)
}

/// Goes through every place and all folders in them, and hands each file
/// to `each`, with the numbers of all places it lies in. Hidden things, links
/// and our own folders are passed by. Stops at [`WALK_LIMIT`] and says so. A
/// place inside another place is walked once, as part of the outer one, and
/// its files count for both.
pub(crate) fn walk(
    disk: &dyn Disk,
    allowed: &Places,
    each: &mut dyn FnMut(&[usize], &Path, Seen),
) -> (u32, bool) {
    let places = allowed.all();
    let (mut left_out, mut looked_at, mut cut) = (0, 0u64, false);
    // Outer places first, so that a place inside another is met on the way.
    // One that is not met, because it lies in a hidden folder of the outer
    // one, is walked by itself afterwards: a folder he chose himself counts
    // wherever it lies, and what is hidden around it still counts for nobody.
    let mut order: Vec<usize> = (0..places.len()).collect();
    order.sort_by_key(|&n| places[n].path.as_os_str().len());
    let mut met = vec![false; places.len()];
    for n in order {
        if met[n] {
            continue;
        }
        // Each folder to read, with the places it counts for.
        let mut waiting: Vec<(PathBuf, Vec<usize>)> = vec![(places[n].path.clone(), Vec::new())];
        while let Some((dir, mut within)) = waiting.pop() {
            for (m, place) in places.iter().enumerate() {
                if place.path == dir {
                    met[m] = true;
                    within.push(m);
                }
            }
            let mut below = Vec::new();
            let read = disk.each(&dir, &mut |seen| {
                looked_at += 1;
                if looked_at > WALK_LIMIT {
                    cut = true;
                    return false;
                }
                if seen.hidden || seen.link || unseen(&seen.name) {
                    return true;
                }
                if seen.dir {
                    let inner = dir.join(&seen.name);
                    if !allowed.shut(&inner) {
                        below.push(inner);
                    }
                } else {
                    each(&within, &dir, seen);
                }
                true
            });
            // A folder that went away or may not be read is passed by.
            left_out += read.unwrap_or(1);
            if cut {
                return (left_out, cut);
            }
            waiting.extend(below.into_iter().map(|d| (d, within.clone())));
        }
    }
    (left_out, cut)
}

/// One page of the newest files out of all places.
pub fn newest(disk: &dyn Disk, places: &Places, ask: &Ask) -> Result<Page, Fault> {
    let after = ask.after.as_deref().map(rank_of).transpose()?;
    let sieve = Sieve::new(ask)?;
    let count = count_of(ask);
    let mut best = Best::new(count + 1);
    let mut page = Page::default();
    let (left_out, cut) = walk(disk, places, &mut |_, dir, seen| {
        let Some(kind) = sieve.kind(disk, dir, &seen) else {
            return;
        };
        page.total += 1;
        if !best.could(seen.at, after.as_ref()) {
            return;
        }
        let r = rank(seen.at, &dir.join(&seen.name));
        if after.is_none_or(|a| r > a) && best.wants(&r) {
            best.offer(r, item(dir, seen, kind));
        }
    });
    (page.left_out, page.cut) = (left_out, cut);
    finish(disk, best, count, &mut page);
    Ok(page)
}

/// One place on the first page: how many files are in it, and its three newest.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Shelf {
    /// The place.
    pub place: Place,
    /// Files in it, in all its folders.
    pub count: u64,
    /// Its newest files, at most three.
    pub newest: Vec<Item>,
}

/// The first page: every place with its newest three, and the newest files out of all of them.
pub fn home(disk: &dyn Disk, places: &Places, ask: &Ask) -> Result<(Vec<Shelf>, Page), Fault> {
    let sieve = Sieve::new(ask)?;
    let count = count_of(ask);
    let mut best = Best::new(count + 1);
    let mut page = Page::default();
    let mut counts = vec![0u64; places.all().len()];
    let mut three: Vec<Best> = places.all().iter().map(|_| Best::new(3)).collect();
    let (left_out, cut) = walk(disk, places, &mut |within, dir, seen| {
        let r = rank(seen.at, &dir.join(&seen.name));
        for &n in within {
            counts[n] += 1;
            if three[n].wants(&r) {
                three[n].offer(r, item(dir, seen.clone(), kinds::of(&seen.name, None)));
            }
        }
        let Some(kind) = sieve.kind(disk, dir, &seen) else {
            return;
        };
        page.total += 1;
        if best.wants(&r) {
            best.offer(r, item(dir, seen, kind));
        }
    });
    (page.left_out, page.cut) = (left_out, cut);
    finish(disk, best, count, &mut page);
    let shelves = places
        .all()
        .iter()
        .zip(counts)
        .zip(three)
        .map(|((place, count), newest)| Shelf {
            place: place.clone(),
            count,
            newest: newest
                .done()
                .into_iter()
                .map(|Ranked(_, mut it)| {
                    // As in every list: what the name does not settle is looked into.
                    if kinds::needs_look(&it.name) && !it.away {
                        it.kind = looked(disk, &it.path, &it.name);
                    }
                    it
                })
                .collect(),
        })
        .collect();
    Ok((shelves, page))
}

/// How many files of each kind there are in all places, by name alone.
pub fn kinds_count(disk: &dyn Disk, places: &Places) -> (Vec<(&'static str, u64)>, bool) {
    let mut counts: Vec<(&'static str, u64)> = kinds::all().iter().map(|k| (*k, 0)).collect();
    let (_, cut) = walk(disk, places, &mut |_, _, seen| {
        let kind = kinds::of(&seen.name, None);
        if let Some(c) = counts.iter_mut().find(|c| c.0 == kind) {
            c.1 += 1;
        }
    });
    counts.retain(|c| c.1 > 0);
    (counts, cut)
}

/// A disk's refusal in plain words.
fn words(e: &std::io::Error) -> Fault {
    match e.kind() {
        std::io::ErrorKind::NotFound => "That folder is no longer there".into(),
        std::io::ErrorKind::PermissionDenied => "That folder may not be read".into(),
        _ => "That folder could not be read".into(),
    }
}
