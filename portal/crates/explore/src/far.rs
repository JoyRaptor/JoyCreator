//! Putting files into a folder of another of his own devices.
//!
//! The device that gets them fetches them itself. So they go through the very
//! same copying as at home ([`Run`]): written beside their place, read back,
//! given a number where the name is taken, noted in a diary, taken back by
//! that diary. What is new here is only where the bytes come from: a
//! [`Source`], which the Portal engine answers from the other device.
//!
//! The device that gives keeps an [`Offer`]: these things and no others, for
//! that device and no other, until the job ends. When they are to be moved it
//! reads each original once more, compares it with what the other device read
//! back, and only then puts the original into its bin.
//!
//! Nothing here knows how two devices talk.

use crate::disk::{Disk, Seen};
use crate::places::{self, Fault};
use crate::preview::Made;
use crate::put::{self, How, Report, Run, Work};
use crate::{Explore, Inner, Tell, read};
use serde_json::{Value, json};
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::io;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Instant;

/// How much is fetched at a time.
pub const BLOCK: usize = 4 << 20;
/// A file up to this size is fetched together with others.
const SMALL: u64 = 256 << 10;
/// The most files fetched together. Stopping waits for no more than these.
pub const TOGETHER: usize = 64;
/// How much is read at a time to compare an original.
const CHUNK: usize = 1 << 20;
/// How deep a folder is gone into.
const DEPTH: usize = 64;

/// The things another device offers, as the receiving side asks for them.
/// A cut is the source's own affair: it waits and asks again, and only gives
/// an error when it has given up.
///
/// The kind of an error tells what it was: `Interrupted`, he stopped it;
/// `ConnectionAborted`, the other device is gone; `PermissionDenied`, this
/// device may not (any more).
pub trait Source: Send + Sync {
    /// `each`: what is in the folder `rel` of thing `i`. Otherwise that thing itself.
    fn things(&self, i: usize, rel: &str, each: bool) -> io::Result<Value>;
    /// Bytes of a file from `from` on, at most `most`; fewer where the file ends.
    fn bytes(&self, i: usize, rel: &str, from: u64, most: usize) -> io::Result<Vec<u8>>;
    /// Small files whole, several at once, each by its thing and its place in it: what it looked like, the same
    /// before and after it was read, and its bytes. `None`: this one is to be fetched by itself.
    fn many(&self, files: &[(usize, String)]) -> io::Result<Vec<Option<(Value, Vec<u8>)>>> {
        Ok(files.iter().map(|_| None).collect())
    }
    /// The job here has ended, with what it did.
    fn done(&self, report: Value);
}

fn lock<T>(m: &Mutex<T>) -> std::sync::MutexGuard<'_, T> {
    m.lock().unwrap_or_else(|e| e.into_inner())
}

/// The disk here, and below `top`, a path that no disk has, the other device's things.
struct Both {
    disk: Arc<dyn Disk>,
    source: Arc<dyn Source>,
    top: PathBuf,
    stop: Arc<AtomicBool>,
    /// The piece fetched last: a file is read from front to back in smaller steps.
    block: Mutex<Option<(PathBuf, u64, Vec<u8>)>>,
    /// Small files still to come, in the order they will be asked for.
    soon: Mutex<Vec<(PathBuf, u64)>>,
    /// Those that were fetched together and not copied yet.
    small: Mutex<HashMap<PathBuf, (Seen, Vec<u8>)>>,
    /// The one of them that is being copied.
    now: Mutex<Option<PathBuf>>,
    /// Things whose names cannot be given here.
    odd: Mutex<Vec<(PathBuf, Fault)>>,
}

impl Both {
    /// Which thing, and where in it; `None` for a path of this device.
    fn far(&self, path: &Path) -> Option<io::Result<(usize, String)>> {
        let rest = path.strip_prefix(&self.top).ok()?;
        let mut parts = rest.iter().map(|p| p.to_str());
        let i = parts.next().flatten().and_then(|i| i.parse().ok());
        let rel: Option<Vec<&str>> = parts.collect();
        Some(
            i.zip(rel)
                .map(|(i, rel)| (i, rel.join("/")))
                .ok_or_else(|| io::ErrorKind::NotFound.into()),
        )
    }

    /// A small file that was fetched with others; fetches it, and those after it, when it is one of those to come.
    fn together<T>(&self, path: &Path, take: impl Fn(&Seen, &[u8]) -> T) -> io::Result<Option<T>> {
        {
            let mut small = lock(&self.small);
            if let Some((seen, bytes)) = small.get(path) {
                let found = take(seen, bytes);
                // The one before it is done with.
                let before = lock(&self.now).replace(path.to_path_buf());
                if let Some(before) = before.filter(|b| b != path) {
                    small.remove(&before);
                }
                return Ok(Some(found));
            }
        }
        let some: Vec<PathBuf> = {
            let mut soon = lock(&self.soon);
            let Some(at) = soon.iter().position(|(p, _)| p == path) else {
                return Ok(None);
            };
            let mut room = BLOCK as u64;
            let count = soon[at..]
                .iter()
                .take(TOGETHER)
                .take_while(|(_, size)| {
                    let fits = *size <= room;
                    room = room.saturating_sub(*size);
                    fits
                })
                .count();
            // What lies before it was passed over and will not be asked for again.
            soon.drain(..at + count).skip(at).map(|(p, _)| p).collect()
        };
        let asked = some
            .iter()
            .filter_map(|p| self.far(p))
            .collect::<io::Result<Vec<_>>>()?;
        let got = self.heard(self.source.many(&asked))?;
        let mut small = lock(&self.small);
        if small.values().map(|(_, bytes)| bytes.len()).sum::<usize>() > 8 * BLOCK {
            small.clear();
        }
        for (path, one) in some.iter().zip(got) {
            if let Some((seen, bytes)) = one {
                let seen = seen_of(&seen)?;
                // Anything that does not fit together is fetched by itself, with all that is checked there.
                if !seen.dir
                    && !seen.link
                    && !seen.away
                    && seen.size == bytes.len() as u64
                    && seen.size <= SMALL
                {
                    small.insert(path.clone(), (seen, bytes));
                }
            }
        }
        Ok(small.get(path).map(|(seen, bytes)| take(seen, bytes)))
    }

    fn heard<T>(&self, answer: io::Result<T>) -> io::Result<T> {
        if answer
            .as_ref()
            .is_err_and(|e| e.kind() == io::ErrorKind::Interrupted)
        {
            self.stop.store(true, Ordering::Relaxed);
        }
        answer
    }
}

/// One thing as the other device tells it. Nothing of it is believed but its size and time.
fn seen_of(v: &Value) -> io::Result<Seen> {
    let name = v["name"].as_str().ok_or(io::ErrorKind::InvalidData)?;
    Ok(Seen {
        name: name.into(),
        dir: v["dir"] == true,
        size: v["size"].as_u64().unwrap_or(0),
        at: v["at"].as_i64().unwrap_or(0),
        hidden: false,
        link: v["link"] == true,
        away: v["away"] == true,
    })
}

fn told(seen: &Seen) -> Value {
    json!({"name": seen.name, "dir": seen.dir, "size": seen.size, "at": seen.at, "link": seen.link, "away": seen.away})
}

impl Disk for Both {
    fn real(&self, path: &Path) -> io::Result<PathBuf> {
        match self.far(path) {
            Some(_) => Ok(path.to_path_buf()),
            None => self.disk.real(path),
        }
    }

    fn each(&self, dir: &Path, each: &mut dyn FnMut(Seen) -> bool) -> io::Result<u32> {
        let Some(at) = self.far(dir) else {
            return self.disk.each(dir, each);
        };
        let (i, rel) = at?;
        let all = self.heard(self.source.things(i, &rel, true))?;
        let mut left_out = u32::try_from(all["left_out"].as_u64().unwrap_or(0)).unwrap_or(u32::MAX);
        let mut soon = Vec::new();
        for thing in all["items"].as_array().into_iter().flatten() {
            let seen = seen_of(thing)?;
            if !seen.dir
                && !seen.link
                && !seen.away
                && seen.size <= SMALL
                && put::safe_name(&seen.name).is_ok()
            {
                soon.push((dir.join(&seen.name), seen.size));
            }
            // The name becomes a path here, so it is judged here, whatever the other device is.
            if let Err(why) = put::safe_name(&seen.name) {
                left_out = left_out.saturating_add(1);
                lock(&self.odd).push((dir.join("?"), format!("{}: {why}", seen.name)));
                continue;
            }
            if !each(seen) {
                break;
            }
        }
        // A folder is gone through by name, and a folder in it before what comes after it.
        soon.sort();
        lock(&self.soon).splice(0..0, soon);
        Ok(left_out)
    }

    fn seen(&self, path: &Path) -> io::Result<Seen> {
        let Some(at) = self.far(path) else {
            return self.disk.seen(path);
        };
        let (i, rel) = at?;
        if let Some(seen) = self.together(path, |seen, _| seen.clone())? {
            return Ok(seen);
        }
        seen_of(&self.heard(self.source.things(i, &rel, false))?)
    }

    fn read(&self, path: &Path, from: u64, most: usize) -> io::Result<Vec<u8>> {
        let Some(at) = self.far(path) else {
            return self.disk.read(path, from, most);
        };
        let (i, rel) = at?;
        let part = |_: &Seen, bytes: &[u8]| {
            let from = usize::try_from(from).unwrap_or(usize::MAX).min(bytes.len());
            bytes[from..bytes.len().min(from + most)].to_vec()
        };
        if let Some(bytes) = self.together(path, part)? {
            return Ok(bytes);
        }
        let mut block = lock(&self.block);
        if let Some((of, start, bytes)) = &*block
            && of == path
            && let Some(skip) = from
                .checked_sub(*start)
                .and_then(|n| usize::try_from(n).ok())
            // One that came shorter than was asked for was the last of the file.
            && (skip < bytes.len() || skip == bytes.len() && skip < BLOCK)
        {
            return Ok(bytes[skip..bytes.len().min(skip + most)].to_vec());
        }
        let bytes = self.heard(self.source.bytes(i, &rel, from, BLOCK))?;
        if bytes.len() > BLOCK {
            return Err(io::ErrorKind::InvalidData.into());
        }
        let first = bytes[..bytes.len().min(most)].to_vec();
        *block = Some((path.to_path_buf(), from, bytes));
        Ok(first)
    }
}

/// What this device gives another, for one job.
pub struct Offer {
    /// The job's id here, by which it is stopped and taken back.
    pub id: String,
    /// The device it is for.
    pub device: String,
    /// The folder there.
    pub to: String,
    how: How,
    sources: Vec<PathBuf>,
    /// Dropped in from outside his folders, by the window itself.
    outside: Vec<bool>,
    sizes: Vec<Option<u64>>,
    gone: Vec<Gone>,
    /// The job that is carried on with this one.
    old: Option<String>,
    total: u64,
    done: AtomicU64,
    told: Mutex<Option<Instant>>,
    stop: Arc<AtomicBool>,
    work: Arc<Work>,
    tell: Option<Tell>,
}

/// What this device wants from another one.
pub struct Wanted {
    /// The job's id here, by which it is stopped and taken back.
    pub id: String,
    /// The folder here.
    pub to: String,
    how: How,
    stop: Arc<AtomicBool>,
    work: Arc<Work>,
    /// The job that is carried on with this one.
    old: Option<String>,
    lent: bool,
}

impl Wanted {
    /// It goes to a folder of the program's own ([`Explore::lend`]): he is told of it as sharing.
    pub fn lent(&self) -> bool {
        self.lent
    }

    /// The word for what is done.
    pub fn how(&self) -> &'static str {
        self.how.word()
    }

    /// He stopped it.
    pub fn stopped(&self) -> bool {
        self.stop.load(Ordering::Relaxed)
    }
}

/// Whether a thing of a job that is carried on is gone from its place.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Gone {
    No,
    /// It had arrived and went into the bin.
    Done,
    /// He, or something else, took it away.
    Lost,
}

impl Offer {
    /// The things that are not there any more, by their place in the list: the other device need not ask for them.
    pub fn gone(&self) -> Vec<usize> {
        (0..self.gone.len()).filter(|i| self.gone[*i] != Gone::No).collect()
    }

    /// The size of each thing; `None` for a folder.
    pub fn sizes(&self) -> Vec<Option<u64>> {
        self.sizes.clone()
    }

    /// The word for what is done.
    pub fn how(&self) -> &'static str {
        self.how.word()
    }

    /// Ends it.
    pub fn stop(&self) {
        self.stop.store(true, Ordering::Relaxed);
    }

    /// He stopped it.
    pub fn stopped(&self) -> bool {
        self.stop.load(Ordering::Relaxed)
    }

    fn say(&self, state: &str, name: &str, end: Option<&Value>) {
        let Some(tell) = &self.tell else { return };
        let mut told = json!({
            "job": self.id, "what": self.how.word(), "to": {"device": self.device, "path": self.to}, "name": name,
            "done": self.done.load(Ordering::Relaxed).min(self.total), "total": self.total, "state": state,
        });
        for (key, value) in end.and_then(Value::as_object).into_iter().flatten() {
            told[key] = value.clone();
        }
        tell("files_job", told);
    }

    /// The path here of what the other device calls `rel` in thing `i`. Each
    /// part is looked at: no way up, no link, nothing of the program's own.
    fn path(&self, disk: &dyn Disk, i: usize, rel: &str) -> io::Result<(PathBuf, Seen)> {
        let no = || io::Error::from(io::ErrorKind::NotFound);
        if self.gone.get(i) != Some(&Gone::No) {
            return Err(no());
        }
        let mut path = self.sources.get(i).ok_or_else(no)?.clone();
        let mut seen = disk.seen(&path)?;
        for part in rel.split('/').filter(|_| !rel.is_empty()) {
            if part.is_empty()
                || part == "."
                || part == ".."
                || part.contains(['\\', ':', '\0'])
                || places::ours(part)
                || !seen.dir
                || seen.link
            {
                return Err(no());
            }
            path.push(part);
            seen = disk.seen(&path)?;
        }
        Ok((path, seen))
    }
}

/// What the receiving device read back: size and sum by thing and place in it.
type Sums = HashMap<(usize, String), (u64, String)>;

/// Whether the original is, byte for byte, what arrived: every file of it, and nothing in it that did not go.
fn arrived(
    disk: &dyn Disk,
    path: &Path,
    seen: &Seen,
    i: usize,
    rel: &str,
    sums: &Sums,
    depth: usize,
    stop: &AtomicBool,
) -> bool {
    if seen.link || depth > DEPTH {
        return false;
    }
    if !seen.dir {
        let Some((size, sum)) = sums.get(&(i, rel.to_string())) else {
            return false;
        };
        let (mut hash, mut at) = (Sha256::new(), 0u64);
        loop {
            if stop.load(Ordering::Relaxed) {
                return false;
            }
            match disk.read(path, at, CHUNK) {
                Ok(bytes) if bytes.is_empty() => break,
                Ok(bytes) => {
                    hash.update(&bytes);
                    at += bytes.len() as u64;
                }
                Err(_) => return false,
            }
        }
        return at == *size && put::hex(&hash.finalize()) == *sum;
    }
    let mut list = Vec::new();
    let Ok(0) = disk.each(path, &mut |seen| {
        list.push(seen);
        true
    }) else {
        return false;
    };
    list.iter().all(|seen| {
        let rel = if rel.is_empty() {
            seen.name.clone()
        } else {
            format!("{rel}/{}", seen.name)
        };
        !places::ours(&seen.name)
            && arrived(
                disk,
                &path.join(&seen.name),
                seen,
                i,
                &rel,
                sums,
                depth + 1,
                stop,
            )
    })
}

impl Explore {
    /// Whether files can be put into folders here at all, which another device asks before it offers that.
    pub fn takes(&self) -> bool {
        read(&self.inner.work).is_some()
    }

    /// Begins to give what `files_put` named to the folder `to` of `device`.
    /// Nothing has left yet: the other device is told of the offer and comes for it.
    /// With `asked` it is that device which wants them: its own page tells how it goes, and only what it asked for can
    /// it take back.
    pub fn offer(
        &self,
        args: &Value,
        device: &str,
        to: &str,
        asked: Option<Tell>,
    ) -> Result<Arc<Offer>, Fault> {
        let inner = &self.inner;
        let work = inner.work()?;
        let how = match args["how"].as_str() {
            Some(word) => How::of(word).ok_or("That is not a way to put something")?,
            None => How::Copy,
        };
        if how == How::Link {
            return Err("A shortcut cannot lead to another device".into());
        }
        let places = read(&inner.places);
        let sources = inner.given(args, &places)?;
        inner.may_go(&sources, &places, how)?;
        let outside = sources.len() - args["from"].as_array().map_or(0, Vec::len);
        let about = put::About {
            from: sources.iter().map(|s| s.to_string_lossy().into_owned()).collect(),
            outside,
            to: json!({"device": device, "path": to}),
            of: None,
        };
        self.offer_of_these(work, how, sources, Vec::new(), about, device, to, None, asked)
    }

    /// The same once more for a job `id` that was cut: with the same things in the same order, so that the other device
    /// knows which it has. Also says what its job there was, if it ever began.
    pub fn offer_again(&self, id: &str, asked: Option<Tell>) -> Result<(Arc<Offer>, Option<String>), Fault> {
        let inner = &self.inner;
        let work = inner.work()?;
        let old = put::latest(&work, id);
        let (how, about) = put::over(&work, &old)?;
        let text = |key: &str| about.to[key].as_str().map(String::from);
        let (Some(device), Some(to)) = (text("device"), text("path")) else {
            return Err("That cannot be carried on any more".into());
        };
        let there = inner.given_again(&about, &read(&inner.places), how)?;
        let done = put::done_with(&work, &old);
        let gone = there
            .iter()
            .zip(&about.from)
            .map(|(now, was)| match now {
                Some(_) => Gone::No,
                None if done.contains(was) => Gone::Done,
                None => Gone::Lost,
            })
            .collect();
        let sources = there
            .into_iter()
            .zip(&about.from)
            .map(|(now, was)| now.unwrap_or_else(|| was.into()))
            .collect();
        let far = put::far_of(&work, &old).map(|(_, job)| job);
        let offer = self.offer_of_these(work, how, sources, gone, about, &device, &to, Some(old), asked)?;
        Ok((offer, far))
    }

    #[allow(clippy::too_many_arguments)]
    fn offer_of_these(
        &self,
        work: Arc<Work>,
        how: How,
        sources: Vec<PathBuf>,
        mut gone: Vec<Gone>,
        about: put::About,
        device: &str,
        to: &str,
        old: Option<String>,
        asked: Option<Tell>,
    ) -> Result<Arc<Offer>, Fault> {
        let inner = &self.inner;
        gone.resize(sources.len(), Gone::No);
        let places = read(&inner.places);
        if how == How::Move {
            if work.shell.is_none() {
                return Err("Nothing can be put in the bin here yet".into());
            }
            for source in &sources {
                if inner.disk.seen(source).is_ok_and(|s| s.dir && !s.link)
                    && put::holds_ours(&*inner.disk, source) != Some(false)
                {
                    return Err("A folder that is kept the same on his devices, or holds one, cannot be moved yet".into());
                }
            }
        }
        let id = put::fresh_id();
        // Its diary stays open until the job ends; one that was cut is closed at the next start.
        Run::begin(
            &work,
            &id,
            how.word(),
            &AtomicBool::new(false),
            &mut |_, _| {},
        )?;
        if asked.is_some() {
            put::note(&work, &id, "asked")?;
        }
        put::about(&work, &id, &about)?;
        if let Some(old) = &old {
            put::carry(&work, old, &id, None)?;
        }
        let stop = Arc::new(AtomicBool::new(false));
        lock(&inner.running).insert(id.clone(), stop.clone());
        let sources_sizes = sources
            .iter()
            .map(|s| inner.disk.seen(s).ok().filter(|s| !s.dir).map(|s| s.size))
            .collect();
        let total = sources
            .iter()
            .map(|s| match inner.disk.seen(s) {
                Ok(seen) if seen.dir => put::weigh(&*inner.disk, s).1,
                Ok(seen) => seen.size,
                Err(_) => 0,
            })
            .sum();
        drop(about);
        let outside = sources
            .iter()
            .map(|s| places.resolve(&*inner.disk, &s.to_string_lossy()).is_err())
            .collect();
        Ok(Arc::new(Offer {
            outside,
            id,
            device: device.into(),
            to: to.into(),
            how,
            sources,
            sizes: sources_sizes,
            gone,
            old,
            total,
            done: AtomicU64::new(0),
            told: Mutex::new(None),
            stop,
            work,
            tell: asked.or_else(|| read(&inner.tell)),
        }))
    }

    /// The other device took the offer up as its job `far`: noted before anything is there, so that it can be taken back.
    pub fn offer_taken(&self, offer: &Offer, far: &str) -> Result<(), Fault> {
        put::add_far(&offer.work, &offer.id, &offer.device, far)?;
        if let Some(old) = &offer.old {
            put::went_on(&offer.work, old, &offer.id);
        }
        Ok(())
    }

    /// The other device did not take it up: nothing happened, and nothing is told.
    pub fn offer_dropped(&self, offer: &Offer) {
        put::close(&offer.work, &offer.id, "stopped", 0);
        lock(&self.inner.running).remove(&offer.id);
    }

    /// A small picture of another device's file that is kept here already.
    pub fn kept_picture(&self, key: &str) -> Option<Value> {
        read(&self.inner.previews)?.cache.get(key)
    }

    /// Keeps one, under the same limit as those of his files here.
    pub fn keep_picture(&self, key: &str, made: &Made) -> Option<Value> {
        read(&self.inner.previews)?.cache.put(key, made).ok()
    }

    /// Throws all kept pictures away; those of files here are made again when they are looked at.
    pub fn forget_pictures(&self) {
        if let Some(previews) = read(&self.inner.previews) {
            previews.cache.clear();
        }
    }

    fn still(&self, offer: &Offer, i: usize) -> io::Result<()> {
        if offer.stopped() {
            return Err(io::ErrorKind::Interrupted.into());
        }
        // A folder he took away meanwhile is no longer given.
        let source = offer.sources.get(i).ok_or(io::ErrorKind::NotFound)?;
        if offer.outside[i] {
            return Ok(());
        }
        let places = read(&self.inner.places);
        match places.resolve(&*self.inner.disk, &source.to_string_lossy()) {
            Ok((real, _)) if real == *source => Ok(()),
            _ => Err(io::ErrorKind::NotFound.into()),
        }
    }

    /// Answers [`Source::things`] on the giving device.
    pub fn offer_things(
        &self,
        offer: &Offer,
        i: usize,
        rel: &str,
        each: bool,
    ) -> io::Result<Value> {
        self.still(offer, i)?;
        let disk = &*self.inner.disk;
        let (path, seen) = offer.path(disk, i, rel)?;
        if !each {
            return Ok(told(&seen));
        }
        if !seen.dir || seen.link {
            return Err(io::ErrorKind::NotFound.into());
        }
        let (mut items, mut ours) = (Vec::new(), 0);
        let left_out = disk.each(&path, &mut |seen| {
            if places::ours(&seen.name) {
                ours += 1;
            } else {
                items.push(told(&seen));
            }
            true
        })?;
        Ok(json!({"items": items, "left_out": left_out + ours}))
    }

    /// Answers [`Source::many`] on the giving device.
    pub fn offer_many(
        &self,
        offer: &Offer,
        files: &[(usize, String)],
    ) -> io::Result<Vec<Option<(Value, Vec<u8>)>>> {
        let (mut all, mut room) = (Vec::new(), BLOCK);
        for (i, rel) in files.iter().take(TOGETHER) {
            self.still(offer, *i)?;
            let look = || offer.path(&*self.inner.disk, *i, rel).ok();
            let one = look()
                .filter(|(_, seen)| {
                    !seen.dir && !seen.link && !seen.away && seen.size <= SMALL.min(room as u64)
                })
                .and_then(|(_, seen)| {
                    let bytes = self.offer_bytes(offer, *i, rel, 0, SMALL as usize).ok()?;
                    let after = look()?.1;
                    (after == seen && bytes.len() as u64 == seen.size).then(|| (told(&seen), bytes))
                });
            room -= one.as_ref().map_or(0, |(_, bytes)| bytes.len());
            all.push(one);
        }
        Ok(all)
    }

    /// Answers [`Source::bytes`] on the giving device.
    pub fn offer_bytes(
        &self,
        offer: &Offer,
        i: usize,
        rel: &str,
        from: u64,
        most: usize,
    ) -> io::Result<Vec<u8>> {
        self.still(offer, i)?;
        let (path, seen) = offer.path(&*self.inner.disk, i, rel)?;
        if seen.dir || seen.link || seen.away {
            return Err(io::ErrorKind::PermissionDenied.into());
        }
        let bytes = self.inner.disk.read(&path, from, most.min(BLOCK))?;
        offer.done.fetch_add(bytes.len() as u64, Ordering::Relaxed);
        let now = {
            let mut told = lock(&offer.told);
            let now = told.is_none_or(|at| at.elapsed().as_millis() >= 150);
            if now {
                *told = Some(Instant::now());
            }
            now
        };
        if now {
            offer.say("moving", &seen.name, None);
        }
        Ok(bytes)
    }

    /// The job is over there. `report` is what [`Source::done`] got; `Err` says why it never came.
    /// What was to be moved goes into the bin here now, each thing only if all of it arrived.
    pub fn offer_over(&self, offer: &Offer, report: Result<&Value, Fault>) {
        let inner = &self.inner;
        let mut failed = Vec::new();
        let (mut count, mut kept_both, mut state) = (0, json!([]), "failed");
        for (source, _) in offer.sources.iter().zip(&offer.gone).filter(|(_, g)| **g == Gone::Lost) {
            failed.push(json!({"path": source.to_string_lossy(), "why": "That is no longer there"}));
        }
        match &report {
            Ok(report) => {
                count = report["count"].as_u64().unwrap_or(0);
                kept_both = report["kept_both"].clone();
                state = match report["state"].as_str() {
                    Some("stopped") => "stopped",
                    Some("done") if count > 0 => "done",
                    _ => "failed",
                };
                let mut bad = vec![false; offer.sources.len()];
                for f in report["failed"].as_array().into_iter().flatten() {
                    let i = f["i"]
                        .as_u64()
                        .and_then(|i| usize::try_from(i).ok())
                        .unwrap_or(usize::MAX);
                    let Some(source) = offer.sources.get(i) else {
                        failed.push(json!({"path": offer.to, "why": f["why"]}));
                        continue;
                    };
                    bad[i] = true;
                    let path = match f["rel"].as_str() {
                        Some(rel) if !rel.is_empty() => source.join(rel),
                        _ => source.clone(),
                    };
                    failed.push(json!({"path": path.to_string_lossy(), "why": f["why"]}));
                }
                if offer.how == How::Move {
                    let sums = sums(report);
                    let mut quiet = |_: &str, _: u64| {};
                    let mut run = Run::again(&offer.work, &offer.id, &offer.stop, &mut quiet);
                    for (i, source) in offer.sources.iter().enumerate() {
                        if bad[i]
                            || !report["whole"]
                                .as_array()
                                .is_some_and(|w| w.contains(&json!(i)))
                        {
                            continue;
                        }
                        let whole = inner.disk.seen(source).is_ok_and(|seen| {
                            arrived(&*inner.disk, source, &seen, i, "", &sums, 0, &offer.stop)
                        });
                        if !whole {
                            failed.push(json!({"path": source.to_string_lossy(),
                                "why": "It was copied; the original changed meanwhile, or not all of it could go, and stays"}));
                        } else if run.bin(source)
                            && let Some(up) = source.parent()
                        {
                            inner.changed(up);
                        }
                    }
                    for (path, why) in std::mem::take(&mut run.report.failed) {
                        failed.push(json!({"path": path, "why": format!("It was copied; the original stays. {why}")}));
                    }
                }
            }
            Err(why) => {
                if offer.stopped() {
                    state = "stopped";
                }
                failed.push(json!({"path": offer.to, "why": why}));
            }
        }
        put::close(&offer.work, &offer.id, state, failed.len());
        if state == "done" && failed.is_empty() {
            // What stays behind on purpose was weighed as well.
            offer.done.store(offer.total, Ordering::Relaxed);
        }
        lock(&inner.running).remove(&offer.id);
        let mut end = json!({"count": count, "kept_both": kept_both, "failed": failed});
        // Also when nothing was heard: what had arrived by then can still be taken back.
        if put::far_of(&offer.work, &offer.id).is_some() && (count > 0 || report.is_err()) {
            end["undo"] = offer.id.clone().into();
        }
        if report.is_err() && !offer.stopped() {
            end["again"] = offer.id.clone().into();
        }
        if let Some(tell) = &offer.tell {
            tell(
                "files_changed",
                json!({"device": offer.device, "path": offer.to}),
            );
        }
        offer.say(state, "", Some(&end));
    }

    /// Which device and which job there a job of his went to, if it went to another device.
    pub fn offer_of(&self, id: &str) -> Option<(String, String)> {
        let work = read(&self.inner.work)?;
        put::far_of(&work, &put::latest(&work, id))
    }

    /// Whether `device` itself asked for that job.
    pub fn offer_asked(&self, id: &str, device: &str) -> bool {
        read(&self.inner.work).is_some_and(|work| {
            let id = &put::latest(&work, id);
            put::noted(&work, id, "asked")
                && put::far_of(&work, id).is_some_and(|(to, _)| to == device)
        })
    }

    /// Begins the job here for things of another device that are to come into the folder `args.to`.
    pub fn wanted(&self, args: &Value, device: &str, from: &[String]) -> Result<Wanted, Fault> {
        let inner = &self.inner;
        let work = inner.work()?;
        let how = match args["how"].as_str() {
            Some(word) => How::of(word).ok_or("That is not a way to put something")?,
            None => How::Copy,
        };
        if how == How::Link {
            return Err("A shortcut cannot lead to another device".into());
        }
        if from.is_empty() || from.len() > crate::list::PAGE {
            return Err("That is too many at once, or none".into());
        }
        let (dest, lent) = inner.landing(&crate::path_of(&args["to"]))?;
        if !inner.disk.seen(&dest).is_ok_and(|s| s.dir && !s.link) {
            return Err("That is not a folder".into());
        }
        let id = put::fresh_id();
        let stop = Arc::new(AtomicBool::new(false));
        Run::begin(&work, &id, how.word(), &stop, &mut |_, _| {})?;
        let to = dest.to_string_lossy().into_owned();
        let about = put::About {
            from: from.to_vec(),
            outside: 0,
            to: to.as_str().into(),
            of: Some(device.into()),
        };
        put::about(&work, &id, &about)?;
        if lent {
            // What was only to be shared is not carried on after a new start, and he is not asked about it.
            put::note(&work, &id, "told")?;
        }
        lock(&inner.running).insert(id.clone(), stop.clone());
        Ok(Wanted {
            id,
            to,
            how,
            stop,
            work,
            old: None,
            lent,
        })
    }

    /// Where a cut job went: `Some` when another device has a part in it, and whether the things are on that one.
    pub fn cut_with(&self, id: &str) -> Option<(String, bool)> {
        let work = read(&self.inner.work)?;
        let (_, about) = put::over(&work, &put::latest(&work, id)).ok()?;
        match (about.of, about.to["device"].as_str()) {
            (Some(of), _) => Some((of, true)),
            (None, Some(to)) => Some((to.into(), false)),
            _ => None,
        }
    }

    /// Begins a cut job anew here for things of another device, and says what they are and its job there, if it ever
    /// was told of it.
    pub fn wanted_again(&self, id: &str) -> Result<(Wanted, Vec<String>, Option<String>), Fault> {
        let work = self.inner.work()?;
        let old = put::latest(&work, id);
        let (how, about) = put::over(&work, &old)?;
        let of = about.of.as_deref().ok_or("That cannot be carried on any more")?;
        let far = put::far_of(&work, &old).map(|(_, job)| job);
        let mut wanted = self.wanted(&json!({"how": how.word(), "to": {"path": about.to}}), of, &about.from)?;
        wanted.old = Some(old);
        Ok((wanted, about.from, far))
    }

    /// The other device's job for it is known: from now on it can be taken back.
    pub fn wanted_taken(&self, wanted: &Wanted, device: &str, job: &str) -> Result<(), Fault> {
        if wanted.lent {
            // Nothing of his was changed, and what is only to be shared never goes into his bin.
            return Ok(());
        }
        put::add_far(&wanted.work, &wanted.id, device, job)?;
        if let Some(old) = &wanted.old {
            put::went_on(&wanted.work, old, &wanted.id);
        }
        Ok(())
    }

    /// It is over; `left` is how much of it could not be done.
    pub fn wanted_over(&self, wanted: &Wanted, state: &str, left: usize) {
        put::close(&wanted.work, &wanted.id, state, left);
        lock(&self.inner.running).remove(&wanted.id);
    }

    /// Takes the half of such a job back that was done here: the originals come out of the bin. Names of those that
    /// did not. What is over there may only go when there are none, or he would have neither.
    pub fn offer_undo(&self, id: &str) -> Result<Vec<String>, Fault> {
        let work = self.inner.work()?;
        let id = &put::latest(&work, id);
        if put::noted(&work, id, "stays") {
            return Err("That cannot be taken back any more".into());
        }
        if put::noted(&work, id, "undone") {
            // The first try got this far, and the other device did not answer.
            return Ok(Vec::new());
        }
        let answer = put::undo(&work, id)?;
        self.inner.touched.store(true, std::sync::atomic::Ordering::SeqCst);
        let stayed: Vec<String> = answer["stayed"]
            .as_array()
            .into_iter()
            .flatten()
            .filter_map(|n| n.as_str().map(String::from))
            .collect();
        if !stayed.is_empty() {
            put::note(&work, id, "stays")?;
        }
        Ok(stayed)
    }

    /// Fetches what `by` offers into the folder `to` here: as many things as there are `sizes`, which
    /// only help to fetch small ones together. Answers with the job's id at once. With `again` it goes on where that
    /// job of the same device was cut, and does not ask for the things named with it.
    pub fn receive(
        &self,
        to: &str,
        sizes: &[Option<u64>],
        by: &str,
        again: Option<(&str, &[usize])>,
        source: Arc<dyn Source>,
    ) -> Result<String, Fault> {
        let inner = self.inner.clone();
        let work = inner.work()?;
        if sizes.is_empty() || sizes.len() > crate::list::PAGE {
            return Err("That is too many at once".into());
        }
        let (dest, lent) = inner.landing(to)?;
        if lent && (again.is_some() || sizes.iter().any(Option::is_none)) {
            return Err("Only files can be shared, not folders".into());
        }
        if !inner.disk.seen(&dest).is_ok_and(|s| s.dir && !s.link) {
            return Err("That is not a folder".into());
        }
        let gone = again.map_or(&[][..], |(_, gone)| gone).to_vec();
        let old = match again {
            Some((old, _)) => {
                let old = put::latest(&work, old);
                if put::what(&work, &old).as_deref() != Some(from_far(by).as_str())
                    || put::noted(&work, &old, "undone")
                {
                    return Err("That cannot be carried on any more".into());
                }
                // It may not have noticed yet that the other device began anew.
                if let Some(stop) = lock(&inner.running).get(&old) {
                    stop.store(true, Ordering::Relaxed);
                }
                let begun = Instant::now();
                while !put::noted(&work, &old, "end") {
                    if begun.elapsed().as_secs() > 20 {
                        return Err("That is still under way".into());
                    }
                    std::thread::sleep(std::time::Duration::from_millis(50));
                }
                Some(old)
            }
            None => None,
        };
        let id = put::fresh_id();
        let stop = Arc::new(AtomicBool::new(false));
        // The diary is there before the answer, so that it can always be taken back by this id.
        Run::begin(&work, &id, &from_far(by), &stop, &mut |_, _| {})?;
        if let Some(old) = &old {
            put::carry(&work, old, &id, Some((&top_of(old), &top_of(&id))))?;
            put::went_on(&work, old, &id);
        }
        lock(&inner.running).insert(id.clone(), stop.clone());
        let (job, sizes) = (id.clone(), sizes.to_vec());
        std::thread::spawn(move || {
            let report = fetch(&inner, &work, &job, &dest, &sizes, &gone, &source, &stop);
            lock(&inner.running).remove(&job);
            if !lent {
                inner.changed(&dest);
            }
            source.done(report);
        });
        Ok(id)
    }

    /// Whether such a job is still under way here.
    pub fn receiving(&self, id: &str) -> bool {
        lock(&self.inner.running).contains_key(id)
    }

    /// Takes back what `by` put here with that job, and nothing else of anybody's.
    pub fn receive_undo(&self, id: &str, by: &str) -> Result<Value, Fault> {
        let work = self.inner.work()?;
        if put::what(&work, id).as_deref() != Some(from_far(by).as_str()) {
            return Err("That cannot be taken back any more".into());
        }
        // The other device may not have heard that it was carried on.
        let id = &put::latest(&work, id);
        let places = put::did_in(&work, id);
        let answer = put::undo(&work, id)?;
        for dir in places {
            self.inner.changed(&dir);
        }
        Ok(answer)
    }
}

/// How things of another device are called here while a job fetches them.
fn top_of(id: &str) -> String {
    format!("far-{id}")
}

fn from_far(by: &str) -> String {
    format!("far {by}")
}

fn sums(report: &Value) -> Sums {
    report["sums"]
        .as_array()
        .into_iter()
        .flatten()
        .filter_map(|s| {
            let i = usize::try_from(s[0].as_u64()?).ok()?;
            Some((
                (i, s[1].as_str()?.to_string()),
                (s[2].as_u64()?, s[3].as_str()?.to_string()),
            ))
        })
        .collect()
}

#[allow(clippy::too_many_arguments)]
/// The fetching itself. Gives the report for the other device.
fn fetch(
    inner: &Inner,
    work: &Work,
    id: &str,
    dest: &Path,
    sizes: &[Option<u64>],
    gone: &[usize],
    source: &Arc<dyn Source>,
    stop: &Arc<AtomicBool>,
) -> Value {
    let top = PathBuf::from(top_of(id));
    let soon = sizes
        .iter()
        .enumerate()
        .filter_map(|(i, size)| Some((top.join(i.to_string()), size.filter(|s| *s <= SMALL)?)))
        .collect();
    let both = Arc::new(Both {
        disk: inner.disk.clone(),
        source: source.clone(),
        top: top.clone(),
        stop: stop.clone(),
        block: Mutex::new(None),
        soon: Mutex::new(soon),
        now: Mutex::default(),
        small: Mutex::default(),
        odd: Mutex::default(),
    });
    let work = Work {
        disk: both.clone(),
        hands: work.hands.clone(),
        shell: work.shell.clone(),
        dir: work.dir.clone(),
    };
    let mut quiet = |_: &str, _: u64| {};
    let mut run = Run::again(&work, id, stop, &mut quiet);
    run.sums = Some(Vec::new());
    run.take_up();
    let mut whole = Vec::new();
    for i in (0..sizes.len()).filter(|i| !gone.contains(i)) {
        let src = top.join(i.to_string());
        // The name it gets here is the one it has there, if that can be a name here.
        let named = both.seen(&src).map_err(|e| put::why(&e)).and_then(|seen| {
            put::safe_name(&seen.name)?;
            Ok(seen.name)
        });
        match named {
            Ok(name) => {
                if run.one(&src, dest, How::Copy, Some(&name), false) {
                    whole.push(i);
                }
            }
            Err(_) if stop.load(Ordering::Relaxed) => run.report.stopped = true,
            Err(why) => run
                .report
                .failed
                .push((src.to_string_lossy().into_owned(), why)),
        }
        if run.report.stopped {
            break;
        }
    }
    let place = |path: &Path| {
        both.far(path)
            .and_then(Result::ok)
            .unwrap_or((usize::MAX, String::new()))
    };
    let sums: Vec<Value> = run
        .sums
        .take()
        .into_iter()
        .flatten()
        .map(|(path, size, sum)| {
            let (i, rel) = place(&path);
            json!([i, rel, size, sum])
        })
        .collect();
    let report: Report = run.end();
    let odd = std::mem::take(&mut *lock(&both.odd));
    let failed: Vec<Value> = report
        .failed
        .iter()
        .map(|(path, why)| (PathBuf::from(path), why.clone()))
        .chain(odd.into_iter().map(|(path, why)| {
            (
                path.parent().map(Path::to_path_buf).unwrap_or_default(),
                why,
            )
        }))
        .map(|(path, why)| {
            let (i, rel) = place(&path);
            json!({"i": i, "rel": rel, "why": why})
        })
        .collect();
    let state = match (report.stopped, report.done) {
        (true, _) => "stopped",
        (_, 0) => "failed",
        _ => "done",
    };
    json!({"state": state, "count": report.done, "kept_both": report.kept_both, "failed": failed, "sums": sums, "whole": whole})
}
