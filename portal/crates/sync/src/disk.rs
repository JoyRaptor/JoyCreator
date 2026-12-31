//! A real folder on a real disk.
//!
//! Everything the engine needs lies in one hidden folder inside the synced one, so that moving a file in or out is a mere
//! rename: `folder` (which folder this is), `notebook` (all that is known, only ever added to), `in/` (contents that arrived
//! and were checked), `out/` (history: everything that was ever taken away). Nothing of a person's is ever written over.
use crate::core::*;
use crate::diary::{Diary, Noted, Notes, Step, Trace};
use crate::engine::*;
use crate::sys::{self, Kind, absent, busy};
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, BTreeSet, HashMap, HashSet};
use std::fs::{self, File};
use std::io::{self, Read, Seek, SeekFrom, Write};
use std::path::{Path, PathBuf};
use std::time::{SystemTime, UNIX_EPOCH};

/// The hidden folder inside a synced folder.
pub const SIDE: &str = ".joy-portal";
/// The last sign is the version of the notebook. Whoever changes what is written into one counts it up, and reads the older ones too.
const HEAD: &[u8; 16] = b"joy-portal sync3";
const BEFORE: [&[u8; 16]; 2] = [b"joy-portal sync2", b"joy-portal sync1"];

/// Now, in billionths of a second since 1970.
pub fn now() -> i64 { SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| d.as_nanos() as i64) }
/// Renames, but never onto something that is there; false then.
pub fn rename_new(from: &Path, to: &Path) -> io::Result<bool> { sys::rename_new(from, to) }
#[doc(hidden)]
pub fn tight(root: &Path, left: Option<u64>) { sys::tight(root, left) }
/// Fingerprint as text.
pub fn hex(b: &[u8]) -> String { b.iter().map(|x| format!("{x:02x}")).collect() }
fn unhex(s: &str) -> Option<Vec<u8>> { if s.len() % 2 != 0 || !s.is_ascii() { return None; } (0..s.len() / 2).map(|i| u8::from_str_radix(&s[2 * i..2 * i + 2], 16).ok()).collect() }
fn stop(what: &str, p: &Path) -> impl FnOnce(io::Error) -> Stop { let s = format!("{what} {}", p.display()); move |e| Stop(format!("{s}: {e}")) }

/// Why something is in history.
#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
pub enum Why {
    /// A newer version took its place.
    Replaced,
    /// It was deleted, or made room for another file.
    Deleted,
}
/// One thing in history.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct Past {
    /// Whose file it was.
    pub id: Id,
    /// Where it lay.
    pub path: String,
    /// What is in it.
    pub hash: Hash,
    /// When it was taken away, in billionths of a second since 1970.
    pub when: i64,
    /// Why.
    pub why: Why,
    /// The device whose newer version took its place; 0 if that is not known.
    pub by: u64,
    /// Length and time of the file.
    pub stat: Stat,
    /// When it was taken away, in the folder's own time. That one never jumps: a clock that is wrong for a while, on a computer with an
    /// empty battery for example, must not make everything look old at once.
    pub aged: i64,
}

/// One addition to the notebook. It counts as a whole or not at all.
#[derive(Serialize, Deserialize, Default)]
struct Chunk {
    count: u64,
    me: u64,
    joining: bool,
    names: BTreeMap<u64, String>,
    recs: Vec<(Id, Rec)>,
    index: Vec<(String, Option<Entry>)>,
    dirs: Option<BTreeMap<String, (String, bool)>>,
    plans: Vec<(u64, Op)>,
    past: Vec<(u64, Option<Past>)>,
    /// What the clock said when this was written, and the folder's own time.
    clock: (i64, i64),
    asked: Option<Asked>,
    /// Which of those are damaged, and with what.
    odd: Option<BTreeMap<(String, Id), (Stat, Hash)>>,
    /// What nobody else has heard of yet.
    alone: Option<BTreeMap<u64, u64>>,
    /// More contents that do not fit the name of their file, although nobody minds.
    strange: Vec<Hash>,
    /// So many pages of the list belong to this.
    pages: u64,
}

/// Why a folder cannot be opened or made.
#[derive(Debug, PartialEq)]
pub enum Refuse {
    /// The drive is not there, or it is another one.
    NotThere,
    /// Another program keeps this folder the same already. Two at once would fight.
    Other(String),
    /// It lies in a folder that is synced already, or has one inside.
    Nested(String),
    /// Windows, the programs, a whole drive: not a folder for this.
    System,
    /// A newer Joy Portal has kept this folder. This one must be updated first; it changes nothing.
    Newer,
    /// Something went wrong with the disk.
    Broken(String),
}
impl From<Stop> for Refuse { fn from(s: Stop) -> Self { Refuse::Broken(s.0) } }

/// What a name says about whose file it is.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Whose {
    /// The person's: it is kept.
    Person,
    /// It looks like the working file of a program that will be gone soon, or like the hidden workshop of a program: it is not kept, but
    /// mentioned, because a person may have named it so.
    Working,
    /// Made by the system or by a program, and worth nothing: it is not looked at.
    Nobody,
}
/// Whose is what lies here? `at` is the folder it lies in.
pub fn whose(at: &str, name: &str) -> Whose {
    let n = name.to_lowercase();
    // the hidden folder has a second, short name on some disks
    if n.starts_with("joy-po~") || n.len() == 8 && n.starts_with("jo") && n.as_bytes()[6] == b'~' && n.as_bytes()[2..6].iter().all(u8::is_ascii_hexdigit) { return Whose::Nobody; }
    if matches!(n.as_str(), SIDE | ".stfolder" | ".stversions" | ".stignore" | ".joycreator" | "desktop.ini" | "thumbs.db" | ".ds_store" | "$recycle.bin" | "system volume information" | ".thumbnails" | "found.000")
        || [".stfolder", "~syncthing~", ".syncthing.", "~$", ".trashed-", ".pending-", ".~lock."].iter().any(|p| n.starts_with(p))
        // which notes are open is different on every device, and so is what Joy Creator keeps for itself: its list, its Trash, what it is
        // just writing. It makes all that anew by itself, and a third one writing there could cost it its list
        || matches!(n.as_str(), "workspace.json" | "workspace-mobile.json") && key(at).split('/').next_back() == Some(".obsidian") { return Whose::Nobody; }
    if n == ".git" || [".tmp", ".crdownload", ".part", ".partial", ".swp", ".blend@", ".arriving"].iter().any(|p| n.ends_with(p)) { return Whose::Working; }
    Whose::Person
}
/// Whether any part of this path is not the person's: then it is not kept.
pub fn skipped(path: &str) -> bool { first(path).is_some() }
/// The place on this path that looks like a program's working file, unless it lies in something that is nobody's.
pub fn working(path: &str) -> Option<&str> { first(path).filter(|f| f.1 == Whose::Working).map(|f| f.0) }
fn first(path: &str) -> Option<(&str, Whose)> {
    let mut from = 0;
    for part in path.split('/') { let w = whose(path[..from].trim_end_matches('/'), part); if w != Whose::Person { return Some((&path[..from + part.len()], w)); } from += part.len() + 1; }
    None
}
/// Whether every device can take a file at this place, as far as names go: it must stay inside the folder and out of its hidden part.
pub fn fits(path: &str) -> bool {
    !path.is_empty() && path.len() < 4000 && path.split('/').count() < 64 && path.split('/').all(|x| !x.is_empty() && x != "." && x != ".." && x.len() <= 765 && x.encode_utf16().count() <= 255 && !x.contains('\0')) && !skipped(path)
}
/// A name as this system can store it. Forbidden signs become look-alikes.
fn storable(n: &str) -> String {
    let mut o: String = n.chars().map(|c| match c { ':' => '\u{ff1a}', '*' => '\u{ff0a}', '?' => '\u{ff1f}', '"' => '\u{ff02}', '<' => '\u{ff1c}', '>' => '\u{ff1e}', '|' => '\u{ff5c}', '\\' => '\u{ff3c}', c if (c as u32) < 32 => char::from_u32(0x2400 + c as u32).unwrap_or('_'), c => c }).collect();
    if o.ends_with('.') { o.pop(); o.push('\u{ff0e}'); }
    if o.ends_with(' ') { o.pop(); o.push('\u{2420}'); }
    let stem = o.split('.').next().unwrap_or("").trim_end().to_uppercase();
    if matches!(stem.as_str(), "CON" | "PRN" | "AUX" | "NUL") || (stem.len() == 4 && (stem.starts_with("COM") || stem.starts_with("LPT")) && stem.ends_with(|c: char| c.is_ascii_digit())) { let at = stem.len(); o.insert(at, '_'); }
    o
}

/// A name of 255 letters can take up three times as many bytes. Phones and Linux allow only 255 bytes: there it is shortened, and ends
/// in a fingerprint of the whole.
fn shorter(n: &str) -> String {
    if cfg!(windows) || n.len() <= crate::core::NAME { return n.into(); }
    let dot = n.rfind('.').filter(|&i| i > 0 && n.len() - i <= 20).unwrap_or(n.len());
    format!("{}~{}{}", crate::core::cut_to(&n[..dot], 200), &hex(&blake3::hash(n.as_bytes()).as_bytes()[..4]), &n[dot..])
}

/// The folder and its hidden part.
pub struct RealDisk {
    root: PathBuf,
    side: PathBuf,
    /// Which folder this is, the same on all devices.
    pub id: [u8; 16],
    tally_at: PathBuf,
    book: File,
    size: u64,
    base: u64,
    numbers: bool,
    strict: bool,
    /// Real places whose name here is not the true one: real path to true last part.
    odd_names: HashMap<String, String>,
    /// Places that a person named in a way this system calls forbidden, and yet they are there: these are taken as they are.
    exact: HashSet<String>,
    /// History.
    pub past: BTreeMap<u64, Past>,
    new_past: BTreeSet<u64>,
    fresh_past: BTreeSet<u64>,
    dirs: BTreeMap<String, (String, bool)>,
    odd: BTreeMap<(String, Id), (Stat, Hash)>,
    /// So often something was added to the list of what happened since the start.
    pub noted: u64,
    plans: Vec<(u64, Op)>,
    unsynced: Vec<PathBuf>,
    dirty: BTreeSet<PathBuf>,
    /// Files with nothing but zeros in them: a crash does that. They are not taken for a new version.
    pub hollow: BTreeSet<String>,
    /// So much could not be put in place for lack of room.
    pub short_of_room: u64,
    /// How long a file has to have been left alone before it is read, for small and for large ones, in billionths of a second.
    pub rest: (i64, i64),
    clock: (i64, i64),
    names: BTreeMap<u64, String>,
    joining: bool,
    /// It has just begun afresh, see [`again`](Self::again).
    pub afresh: bool,
    /// What was done, one line each, for finding out afterwards what happened.
    pub told: Option<File>,
    /// What happened here in the last half year.
    pub diary: Diary,
    /// What this program itself took away or renamed here in that time, the oldest first, and when.
    pub traces: Vec<(i64, Trace)>,
    /// Those of them that the notebook did not know at the start. What they tell of is found once more then, and is not said twice.
    cut: Vec<Trace>,
    pages: Option<File>,
    page: u64,
    notes: Noted,
    alone: BTreeMap<u64, u64>,
    /// Of the files that were read last, whether the beginning fits the name.
    fit: HashMap<String, bool>,
    /// What the contents that came lately can be, see [`all`](crate::odd::all). Opening each new file once more for that would cost more
    /// than all the rest where a virus scanner watches.
    came: HashMap<Hash, u16>,
    /// So many files were opened only to see whether they fit their names.
    pub opened: u64,
    _hold: File,
}

/// What stands in a notebook, up to the first thing that does not read right.
fn read_book(f: &mut File) -> io::Result<(Vec<Chunk>, u64)> {
    let mut all = vec![];
    f.seek(SeekFrom::Start(0))?;
    f.read_to_end(&mut all)?;
    let (mut out, mut at) = (vec![], HEAD.len());
    let newer = || io::Error::new(io::ErrorKind::Unsupported, "from a newer version");
    let head = all.get(..HEAD.len()).unwrap_or_default();
    if head != HEAD && !BEFORE.iter().any(|b| head == *b) { return Err(if head.starts_with(&HEAD[..15]) { newer() } else { io::Error::new(io::ErrorKind::InvalidData, "not a notebook") }); }
    while let Some(h) = all.get(at..at + 12) {
        let n = u32::from_le_bytes([h[0], h[1], h[2], h[3]]) as usize;
        let Some(b) = all.get(at + 12..at + 12 + n) else { break };
        if blake3::hash(b).as_bytes()[..8] != h[4..12] { break; }
        // earlier versions knew less, and what they did not know is nothing: so many zeros. What is whole and yet cannot be read is not
        // damaged, so nothing of it is cut off
        let c = postcard::from_bytes(&[b, &[0; 5]].concat()).map_err(|_| newer())?;
        out.push(c);
        at += 12 + n;
    }
    Ok((out, at as u64))
}
/// One piece of the list of what happened.
#[derive(Serialize, Deserialize, Default)]
struct Page { n: u64, when: i64, notes: Notes, steps: Vec<Step>, /** Nothing if an earlier version wrote it, which did not say it. */ traces: Option<Vec<Trace>> }
const DIARY: &[u8] = b"joy-portal diary1\n";
/// So long it is remembered what happened.
pub const REMEMBER: i64 = 180 * 24 * 3600 * 1_000_000_000;
/// The mark of a device, 14 bits. It also stands in the name of each of its runs.
pub fn mark_of(device: u64) -> u64 { let h = blake3::hash(&device.to_le_bytes()); u64::from_le_bytes(h.as_bytes()[..8].try_into().unwrap_or_default()) & 0x3fff }
/// The mark of the device that did this, and one bit so that it is never 0; 0 if nobody did it.
fn mark(s: &Step) -> u64 { match (s.by, s.life) { (0, 0) => 0, (0, l) => 0x4000 | l & 0x3fff, (d, _) => 0x4000 | mark_of(d) } }
impl RealDisk {
    /// Files with the same contents wait in one place, which has the time of whichever was asked for last. So each gets its own time just
    /// before it is put in place, and on the drive as well: after a power cut it must not look as if somebody had touched it.
    fn own_date(&self, from: &Path, item: &Item) -> Res<()> {
        if fs::metadata(from).and_then(|m| m.modified()).map_or(true, |t| t == at_time(item.mtime)) { return Ok(()); }
        File::options().write(true).open(from).and_then(|f| { f.set_modified(at_time(item.mtime))?; f.sync_all() }).map_err(stop("cannot set the time of", from))
    }
}
/// Reads the list, up to the first thing in it that is damaged, or that the notebook does not know after a crash, and opens it for writing.
/// Of what the notebook does not know only that stays which this program did to the files here: it was done all the same.
/// What is older than half a year goes, now and then.
/// Also given: how many pages at the end the notebook does not know.
fn open_diary(at: &Path, known: u64) -> io::Result<(File, Vec<Page>, usize)> {
    let mut all = fs::read(at).unwrap_or_default();
    if !all.starts_with(DIARY) { if !all.is_empty() { let _ = sys::rename_over(at, &at.with_extension("before")); } all = DIARY.to_vec(); }
    let (mut pages, mut good, mut at_end): (Vec<Page>, usize, usize) = (vec![], DIARY.len(), DIARY.len());
    let mut more = vec![];
    while let Some(h) = all.get(at_end..at_end + 12) {
        let n = u32::from_le_bytes([h[0], h[1], h[2], h[3]]) as usize;
        let Some(p) = all.get(at_end + 12..at_end + 12 + n).filter(|b| blake3::hash(b).as_bytes()[..8] == h[4..12]).and_then(|b| postcard::from_bytes::<Page>(&[b, &[0]].concat()).ok()) else { break };
        at_end += 12 + n;
        if p.n <= known && more.is_empty() { pages.push(p); good = at_end; } else { more.push(Page { n: known, notes: Notes::default(), steps: vec![], ..p }); }
    }
    more.retain(|p| p.traces.as_ref().is_some_and(|t| !t.is_empty()));
    let old = now() - REMEMBER;
    let (anew, unknown) = (!more.is_empty(), more.len());
    pages.append(&mut more);
    let aged = pages.iter().any(|p| p.when < old - REMEMBER / 6);
    if aged {
        let mut all = Noted::default();
        for p in &mut pages { all.take(std::mem::take(&mut p.notes)); }
        pages.retain(|p| p.when >= old);
        pages.insert(0, Page { n: 0, when: now(), notes: all.all(), steps: vec![], traces: Some(vec![]) });
    }
    if aged || anew {
        let mut b = DIARY.to_vec();
        for p in &pages { b.extend(packed(p)?); }
        let t = at.with_extension("new");
        sys::put_whole(&t, &b).and_then(|_| sys::rename_over(&t, at))?;
        good = b.len();
    } else if !at.exists() { sys::put_whole(at, DIARY)?; }
    let mut f = File::options().write(true).open(at)?;
    f.set_len(good as u64)?;
    f.seek(SeekFrom::End(0))?;
    Ok((f, pages, unknown))
}
fn packed<T: Serialize>(c: &T) -> io::Result<Vec<u8>> {
    let b = postcard::to_stdvec(c).map_err(io::Error::other)?;
    let mut o = (b.len() as u32).to_le_bytes().to_vec();
    o.extend_from_slice(&blake3::hash(&b).as_bytes()[..8]);
    o.extend_from_slice(&b);
    Ok(o)
}

/// Why this place is not for syncing, if so.
pub fn suits(root: &Path) -> Result<(), Refuse> {
    let root = fs::canonicalize(root).map_err(|_| Refuse::NotThere)?;
    if root.parent().is_none() { return Err(Refuse::System); }
    #[cfg(windows)]
    {
        let me = root.to_string_lossy().trim_start_matches(r"\\?\").to_lowercase();
        for v in ["SystemRoot", "ProgramFiles", "ProgramFiles(x86)", "ProgramData", "APPDATA", "LOCALAPPDATA", "USERPROFILE"] {
            let Ok(p) = std::env::var(v) else { continue };
            let p = p.to_lowercase();
            if p == me || p.starts_with(&format!("{me}\\")) || (v != "USERPROFILE" && me.starts_with(&format!("{p}\\")) && !me.contains("\\temp\\")) { return Err(Refuse::System); }
        }
        for v in ["OneDrive", "OneDriveConsumer", "OneDriveCommercial"] {
            let Ok(p) = std::env::var(v) else { continue };
            let p = p.to_lowercase();
            if !p.is_empty() && (p == me || me.starts_with(&format!("{p}\\")) || p.starts_with(&format!("{me}\\"))) { return Err(Refuse::Other("OneDrive".into())); }
        }
    }
    for (i, d) in root.ancestors().enumerate() {
        for (n, who) in [(".stfolder", "Syncthing"), (".dropbox", "Dropbox"), (".dropbox.cache", "Dropbox"), (".tmp.drivedownload", "Google Drive")] { if d.join(n).exists() { return Err(Refuse::Other(who.into())); } }
        if i > 0 && d.join(SIDE).join("folder").exists() { return Err(Refuse::Nested(d.display().to_string())); }
    }
    let (mut look, mut seen) = (vec![root.clone()], 0);
    while let Some(d) = look.pop() {
        for (n, k, _) in sys::list(&d).unwrap_or_default() {
            seen += 1;
            if n == ".stfolder" { return Err(Refuse::Other("Syncthing".into())); }
            if k == Kind::Dir { let p = d.join(&n); if n == SIDE && d != root { return Err(Refuse::Nested(d.display().to_string())); } if n != SIDE && seen < 200_000 { look.push(p); } }
        }
    }
    Ok(())
}

impl RealDisk {
    /// Makes a folder ready. Nothing in it is changed; the hidden folder is added.
    pub fn make(root: &Path, id: [u8; 16], me: u64, joining: bool) -> Result<(), Refuse> {
        suits(root)?;
        let side = root.join(SIDE);
        let e = |e: io::Error| Refuse::Broken(e.to_string());
        for d in ["in", "out"] { fs::create_dir_all(side.join(d)).map_err(e)?; }
        sys::hide(&side);
        sys::put_whole(&side.join(".nomedia"), b"").map_err(e)?;
        // a notebook from another folder, or from one that was never finished, says nothing about this one. History stays
        if side.join("notebook").exists() { sys::rename_over(&side.join("notebook"), &side.join("notebook.before")).map_err(e)?; }
        if side.join("diary").exists() { sys::rename_over(&side.join("diary"), &side.join("diary.before")).map_err(e)?; }
        {
            let mut b = HEAD.to_vec();
            b.extend(packed(&Chunk { me, joining, ..Default::default() }).map_err(e)?);
            let t = side.join("notebook.new");
            sys::put_whole(&t, &b).and_then(|_| File::options().write(true).open(&t)?.sync_all()).map_err(e)?;
            sys::rename_over(&t, &side.join("notebook")).map_err(e)?;
        }
        // the marker comes last: only a complete folder counts as one
        let t = side.join("folder.new");
        sys::put_whole(&t, hex(&id).as_bytes()).and_then(|_| File::options().write(true).open(&t)?.sync_all()).map_err(e)?;
        sys::rename_over(&t, &side.join("folder")).map_err(e)?;
        let _ = sys::flush_dir(&side);
        Ok(())
    }
    /// This folder was kept here before, and is to be kept again. What is known of its files stays; what lies here is looked at afresh.
    pub fn again(root: &Path) -> Result<(), Refuse> { suits(root)?; fs::write(root.join(SIDE).join("afresh"), b"").map_err(|e| Refuse::Broken(e.to_string())) }
    /// Lets go of all that is kept open in the folder, so that a person can rename or move it, or a folder above it. What is known stays for
    /// looking at, but nothing can be written any more: to go on, it has to be opened anew. `other` is any file that lies somewhere else.
    pub fn let_go(&mut self, other: &Path) -> io::Result<()> { let (a, b) = (File::open(other)?, File::open(other)?); (self.book, self.pages, self._hold) = (a, None, b); Ok(()) }
    /// Whether some program, this one too, keeps the folder at this moment.
    pub fn in_use(root: &Path) -> bool { File::options().write(true).open(root.join(SIDE).join("in-use")).is_ok_and(|f| matches!(f.try_lock(), Err(fs::TryLockError::WouldBlock))) }
    /// Which folder lies here, if any.
    pub fn whose(root: &Path) -> Option<[u8; 16]> { fs::read_to_string(root.join(SIDE).join("folder")).ok().and_then(|s| unhex(s.trim())?.try_into().ok()) }

    /// Opens it, with all that is known. `tally_at` is a small file somewhere else on this device.
    pub fn open(root: &Path, id: [u8; 16], tally_at: &Path) -> Result<(Core, Vec<(u64, Op)>, RealDisk), Refuse> {
        if Self::whose(root) != Some(id) { return Err(Refuse::NotThere); }
        let root = fs::canonicalize(root).map_err(|_| Refuse::NotThere)?;
        let side = root.join(SIDE);
        let e = |e: io::Error| Refuse::Broken(e.to_string());
        for d in ["in", "out"] { fs::create_dir_all(side.join(d)).map_err(e)?; }
        // one at a time: a second program with the same notebook would write over the first one's
        let hold = File::options().write(true).create(true).truncate(false).open(side.join("in-use")).map_err(e)?;
        if matches!(hold.try_lock(), Err(fs::TryLockError::WouldBlock)) { return Err(Refuse::Other("Joy Portal".into())); }
        let mut book = File::options().read(true).write(true).open(side.join("notebook")).map_err(e)?;
        let (chunks, good) = read_book(&mut book).map_err(|x| if x.kind() == io::ErrorKind::Unsupported { Refuse::Newer } else { e(x) })?;
        if chunks.is_empty() { return Err(Refuse::Broken("the notebook cannot be read".into())); }
        book.seek(SeekFrom::Start(0)).and_then(|_| sys::put(&mut book, &side.join("notebook"), HEAD)).and_then(|_| book.set_len(good)).and_then(|_| book.seek(SeekFrom::End(0))).map_err(e)?;
        let (mut core, mut plans, mut past, mut clock) = (Core::default(), vec![], BTreeMap::new(), (0, 0));
        for c in chunks {
            (core.count, core.me, core.joining, core.names, plans, clock) = (c.count, c.me, c.joining, c.names, c.plans, c.clock);
            core.recs.extend(c.recs);
            for (k, v) in c.index { match v { Some(v) => { core.index.insert(k, v); } None => { core.index.remove(&k); } } }
            if let Some(d) = c.dirs { core.dirs = d; }
            if let Some(a) = c.asked { core.asked = a; }
            if let Some(o) = c.odd { core.odd = o; }
            if let Some(a) = c.alone { core.alone = a; }
            core.strange.extend(c.strange);
            core.pages = c.pages;
            for (n, p) in c.past { match p { Some(p) => { past.insert(n, p); } None => { past.remove(&n); } } }
        }
        // it was given up here for a while, and the person may have cleared it out: what is not there was not deleted, it is only missing.
        // What is known of the files that lay here still tells what the person has changed since
        if side.join("afresh").exists() { core.again = true; core.joining |= core.recs.is_empty(); }
        let strict = cfg!(windows) || { let t = side.join("in").join("a:b"); let bad = File::create(&t).is_err(); let _ = fs::remove_file(&t); bad };
        let afresh = side.join("afresh").exists();
        let mut d = RealDisk {
            numbers: sys::numbers(&root), root, side, id, tally_at: tally_at.into(), book, size: good, base: good, strict, odd_names: HashMap::new(), exact: HashSet::new(), fresh_past: BTreeSet::new(), past, new_past: BTreeSet::new(),
            clock, afresh, noted: 0, odd: core.odd.clone(), dirs: core.dirs.clone(), plans: plans.clone(), unsynced: vec![], dirty: BTreeSet::new(), hollow: BTreeSet::new(), came: HashMap::new(), opened: 0, short_of_room: 0, rest: if cfg!(windows) { (40_000_000, 300_000_000) } else { (150_000_000, 2_000_000_000) }, names: core.names.clone(), joining: core.joining, told: None, diary: Diary::default(), traces: vec![], cut: vec![], pages: None, page: core.pages, notes: Noted::default(), alone: core.alone.clone(), fit: HashMap::new(), _hold: hold,
        };
        // the folder is kept all the same if this list cannot be
        // an old notebook that somebody put back does not know what happened since, but that is no reason to forget it
        let old = fs::read_to_string(&d.tally_at).ok().and_then(|s| s.trim().parse::<u64>().ok()).is_some_and(|n| n > core.count);
        if let Ok((f, pages, unknown)) = open_diary(&d.side.join("diary"), if old { u64::MAX } else { core.pages }) {
            d.pages = Some(f);
            core.pages = core.pages.max(pages.iter().map(|p| p.n).max().unwrap_or(0));
            let sure = pages.len().saturating_sub(unknown);
            for (i, p) in pages.into_iter().enumerate() {
                d.diary.add(p.when, &p.steps, &mark);
                let own = 0x4000 | mark_of(core.me);
                let traces = p.traces.unwrap_or_else(|| p.steps.iter().filter(|s| (mark(s) != own || s.undoes != 0) && !(s.left && s.now.is_none())).filter_map(|s| {
                    let was = s.was.as_ref().filter(|w| s.now.as_ref().is_none_or(|n| n.path != w.path))?;
                    Some(Trace { path: d.lies_at(&was.path), to: s.now.as_ref().map(|n| d.lies_at(&n.path)), size: was.size, mtime: was.mtime })
                }).collect());
                if i >= sure { d.cut.extend(traces.iter().cloned()); }
                d.traces.extend(traces.into_iter().map(|t| (p.when, t)));
                d.notes.take(p.notes);
            }
        }
        let late = now() - 3600 * 1_000_000_000;
        d.fresh_past = d.past.iter().filter(|p| p.1.when > late).map(|p| *p.0).collect();
        for p in core.index.values().map(|e| e.path.clone()).chain(core.dirs.values().map(|x| x.0.clone())).chain(core.asked.files.values().map(|e| e.path.clone())).collect::<Vec<_>>() { d.real(&p); }
        // what arrived before a power cut may be damaged: looked through once more
        for (n, _, _) in sys::list(&d.side.join("in")).map_err(e)? {
            let p = d.side.join("in").join(&n);
            let name = n.to_string_lossy().to_string();
            // the beginning of something large, checked piece by piece when it goes on; a file whose name is just being changed
            if name.ends_with(".rest") || name.ends_with(".parked") { continue; }
            if let Some(h) = name.strip_suffix(".arriving").and_then(unhex) {
                let rest = d.side.join("in").join(format!("{}.rest", hex(&h)));
                let size = |p: &Path| fs::metadata(p).map_or(0, |m| m.len());
                if size(&p) > size(&rest) { let _ = fs::remove_file(&rest); let _ = fs::rename(&p, &rest); }
            }
            if unhex(&name).is_none_or(|h| hash_file(&p).ok().map(|x| x.to_vec()) != Some(h)) { let _ = fs::remove_file(&p); }
        }
        Ok((core, plans, d))
    }
    /// The real path of a true one. Remembers where the two differ.
    fn real(&mut self, path: &str) -> PathBuf {
        let mut p = self.root.clone();
        let mut so_far = String::new();
        for part in path.split('/') {
            let r = if self.exact.contains(&key(&format!("{so_far}/{part}"))) { part.to_string() } else { shorter(&if self.strict { storable(part) } else { part.to_string() }) };
            // it may really have that name, although this system calls it forbidden: then it is taken as it is
            if r != part && self.strict && !part.contains([':', '\\']) && !self.odd_names.contains_key(&key(&format!("{so_far}/{r}"))) && matches!(sys::stat(&p.join(part)), Ok(Some(_))) {
                self.exact.insert(key(&format!("{so_far}/{part}")));
                p.push(part);
                so_far = format!("{so_far}/{part}");
                continue;
            }
            if r != part { self.odd_names.insert(key(&format!("{so_far}/{r}")), part.into()); }
            p.push(&r);
            so_far = format!("{so_far}/{part}");
        }
        p
    }
    /// Where a true path lies on this disk, as other programs see it.
    pub fn lies_at(&mut self, path: &str) -> String {
        let p = self.real(path);
        p.strip_prefix(&self.root).map_or(path.into(), |p| p.iter().map(|x| x.to_string_lossy()).collect::<Vec<_>>().join("/"))
    }
    fn stat_at(&self, p: &Path) -> io::Result<Option<(Kind, Stat)>> { Ok(sys::stat(p)?.map(|(k, s)| (k, self.trim(s)))) }
    fn trim(&self, s: Stat) -> Stat { if self.numbers { s } else { Stat { ino: 0, ..s } } }
    /// The folder's own time goes on with the clock, but never back, and never more than a week at once.
    fn own_time(&mut self) -> i64 {
        let t = now();
        self.clock = (t, self.clock.1 + (t - self.clock.0).clamp(0, 7 * 24 * 3600 * 1_000_000_000));
        self.clock.1
    }
    /// Lists everything below these folders.
    fn walk(&mut self, mut todo: Vec<(PathBuf, String)>, mut l: Listing) -> Res<Listing> {
        let mut in_there = vec![];
        while let Some((dir, at)) = todo.pop() {
            let all = match sys::list(&dir) { Ok(a) => a, Err(e) if absent(&e) && !at.is_empty() => continue, Err(e) if at.is_empty() => return Err(stop("cannot look into", &dir)(e)), Err(_) => { l.dark.push(at); continue; } };
            for (n, k, s) in all {
                let Some(name) = n.to_str() else { let n = n.to_string_lossy(); l.dark.push(if at.is_empty() { n.into() } else { format!("{at}/{n}") }); continue };
                match whose(&at, name) {
                    Whose::Nobody => continue,
                    Whose::Working => {
                        let path = if at.is_empty() { name.to_string() } else { format!("{at}/{name}") };
                        match k { Kind::File => l.hidden.push((path.clone(), self.trim(s))), Kind::Dir if name.to_lowercase() != ".git" => in_there.push((dir.join(&n), path.clone())), _ => {} }
                        l.left.push(path);
                        continue;
                    }
                    Whose::Person => {}
                }
                let name = self.odd_names.get(&key(&format!("{}/{name}", if at.is_empty() { String::new() } else { format!("/{at}") }))).map_or(name, |x| x.as_str());
                let path = if at.is_empty() { name.to_string() } else { format!("{at}/{name}") };
                if self.strict && n.to_str() == Some(name) && storable(name) != name { self.exact.insert(key(&format!("/{path}"))); }
                if !fits(&path) { l.dark.push(path); continue; } // no other device would take it
                match k { Kind::File => l.files.push((path, self.trim(s))), Kind::Dir => { l.dirs.push(path.clone()); todo.push((dir.join(&n), path)); } Kind::Other => l.dark.push(path) }
            }
        }
        while let Some((dir, at)) = in_there.pop() { for (n, k, s) in sys::list(&dir).unwrap_or_default() { let path = format!("{at}/{}", n.to_string_lossy()); match k { Kind::File => l.hidden.push((path, self.trim(s))), Kind::Dir => in_there.push((dir.join(&n), path)), Kind::Other => {} } } }
        Ok(l)
    }
    /// Whether all folders above this place are real ones, so that nothing is ever written through a link to somewhere else.
    fn safe(&self, p: &Path) -> bool { p.ancestors().skip(1).take_while(|a| *a != self.root).all(|a| matches!(sys::stat(a), Ok(Some((Kind::Dir, _))))) && !self.by_short_name(p) }
    /// Windows gives long names a short second one (`JOY-PO~1`). None of them may lead into the hidden folder.
    fn by_short_name(&self, p: &Path) -> bool {
        if !cfg!(windows) { return false; }
        let Some(first) = p.ancestors().take_while(|a| *a != self.root).last() else { return false };
        first.file_name().is_some_and(|n| n.to_string_lossy().contains('~')) && fs::canonicalize(first).is_ok_and(|a| fs::canonicalize(&self.side).is_ok_and(|b| a == b))
    }
    fn parked(&self, to: &str) -> PathBuf { self.side.join("in").join(format!("{}.parked", hex(&blake3::hash(key(to).as_bytes()).as_bytes()[..16]))) }
    /// Takes away what arrived, or began to arrive, and is not needed any more.
    pub fn sweep(&mut self, needed: &dyn Fn(&Hash) -> bool) -> io::Result<u64> {
        let mut n = 0;
        for (name, k, s) in sys::list(&self.side.join("in"))? {
            let name = name.to_string_lossy().to_string();
            let Some(h) = name.split('.').next().and_then(unhex).and_then(|h| Hash::try_from(h).ok()) else { continue };
            if k != Kind::File || name.ends_with(".parked") || needed(&h) { continue; }
            let p = self.side.join("in").join(&name);
            if fs::remove_file(&p).is_ok() { n += s.size; self.unsynced.retain(|u| *u != p); }
        }
        Ok(n)
    }
    fn arrived_at(&self, h: &Hash) -> PathBuf { self.side.join("in").join(hex(h)) }
    /// What lies here now is what was just put here, if its numbers say so. If somebody saved it in the first moment, the numbers from
    /// before are given back, so that the next look notices.
    fn as_put(&self, p: &Path, mine: Stat) -> Res<Option<Stat>> { Ok(self.stat_at(p).map_err(stop("cannot look at", p))?.map(|s| if (s.1.size, s.1.mtime) == (mine.size, mine.mtime) { s.1 } else { mine })) }
    /// Where a file from history lies.
    pub fn out(&self, n: u64) -> PathBuf { self.side.join("out").join(format!("{n:016x}")) }
    /// Where something large is put together while it arrives.
    pub fn arriving(&self, h: &Hash) -> PathBuf { self.side.join("in").join(format!("{}.arriving", hex(h))) }
    /// What an interrupted try left.
    pub fn unfinished(&self, h: &Hash) -> PathBuf { self.side.join("in").join(format!("{}.rest", hex(h))) }
    /// Contents that were put together at [`arriving`](Self::arriving) are complete and were checked.
    /// False if they are not there after all.
    pub fn arrived(&mut self, h: &Hash) -> Res<bool> { let r = self.keep(&self.arriving(h), h)?; let _ = fs::remove_file(self.unfinished(h)); Ok(r) }
    fn keep(&mut self, from: &Path, h: &Hash) -> Res<bool> {
        let to = self.arrived_at(h);
        match sys::rename_over(from, &to) { Err(e) if absent(&e) || to.exists() => return Ok(to.exists()), r => r.map_err(stop("cannot keep", &to))? }
        self.unsynced.push(to);
        Ok(true)
    }
    /// Small contents that came along with a message.
    pub fn arrived_small(&mut self, b: &[u8]) -> Res<Hash> { self.arrived_small_from(b, None) }
    /// The same, and it gets the time that belongs to it at once: where a virus scanner watches, opening it again for that costs more than
    /// writing it.
    pub fn arrived_small_from(&mut self, b: &[u8], time: Option<i64>) -> Res<Hash> {
        let h: Hash = *blake3::hash(b).as_bytes();
        let p = self.side.join("in").join(format!("{}.small", hex(&h)));
        sys::put_whole_at(&p, b, time.map(at_time)).map_err(stop("cannot write", &p))?;
        self.keep(&p, &h)?;
        self.can_be(h, crate::odd::all(b.len() as u64, &b[..b.len().min(crate::odd::HEAD)]));
        Ok(h)
    }
    /// What these contents can be, as [`all`](crate::odd::all) says.
    pub fn can_be(&mut self, h: Hash, all: u16) { if self.came.len() > 50_000 { self.came.clear(); } self.came.insert(h, all); }
    /// Opens a file for reading, for another device or as the base of a newer version.
    pub fn open_file(&mut self, path: &str) -> io::Result<File> { let p = self.real(path); File::open(p) }
    /// Contents that are here but not (or no longer) in the folder itself.
    pub fn aside(&self, h: &Hash) -> Option<PathBuf> {
        let a = self.arrived_at(h);
        if a.exists() { return Some(a); }
        self.past.iter().rev().find(|p| p.1.hash == *h).map(|p| self.out(*p.0)).filter(|p| p.exists())
    }
    fn sort_out(&mut self, path: &str, r: Got) -> Option<(Body, Stat)> {
        match r { Got::NotNow => None, Got::Hollow => { self.hollow.insert(path.into()); None } Got::Yes(b, s, fits) => { self.hollow.remove(path); self.fit.insert(path.into(), fits); Some((b, self.trim(s))) } }
    }
    /// Free room on this drive.
    pub fn room(&self) -> u64 { sys::free(&self.root).unwrap_or(u64::MAX) }
    fn kept(&mut self, n: u64, old: &Entry, why: Why, by: u64) -> Res<Body> {
        let p = self.out(n);
        let s = self.stat_at(&p).map_err(stop("cannot look at", &p))?.ok_or_else(|| Stop("history lost a file".into()))?.1;
        let hash = if s == old.stat { old.hash } else { hash_file(&p).map_err(stop("cannot read", &p))? };
        let aged = self.own_time();
        self.past.insert(n, Past { id: old.id, path: old.path.clone(), hash, when: now(), why, by, stat: s, aged });
        self.new_past.insert(n);
        self.fresh_past.insert(n);
        self.dirty.insert(self.side.join("out"));
        Ok(Body { hash, size: s.size, mtime: s.mtime, by: 0 })
    }
    fn say(&mut self, s: String) { if let Some(f) = &mut self.told { let _ = writeln!(f, "{} {s}", now() / 1000); } }
    fn spoil(&mut self, p: &Path) { if let Some(d) = p.parent() { self.dirty.insert(d.into()); } }
    fn sync_new(&mut self) -> Res<()> {
        let all = std::mem::take(&mut self.unsynced);
        let one = |p: &PathBuf| -> io::Result<()> { match File::options().write(true).open(p) { Ok(f) => f.sync_all(), Err(e) if absent(&e) => Ok(()), Err(e) => Err(e) } };
        let per = all.len().div_ceil(8).max(1);
        std::thread::scope(|s| { let t: Vec<_> = all.chunks(per).map(|c| s.spawn(move || c.iter().try_for_each(one))).collect(); t.into_iter().try_for_each(|t| t.join().unwrap_or_else(|_| Err(io::Error::other("crashed")))) })
            .map_err(|e| Stop(format!("cannot flush: {e}")))?;
        if !all.is_empty() { let d = self.side.join("in"); sys::flush_dir(&d).map_err(stop("cannot flush", &d))?; }
        Ok(())
    }
    /// Starts the notebook afresh with only what still counts, once it has grown to several times that.
    fn shrink(&mut self, core: &mut Core) -> Res<()> {
        if self.size < 1 << 20 || self.size < self.base * 3 { return Ok(()); }
        // it is only to save room, and needs some for a while
        if self.room() < self.size + (32 << 20) { return Ok(()); }
        // of contents that are nowhere any more nobody has to know that
        let here: HashSet<Hash> = core.index.values().chain(core.asked.files.values()).map(|e| e.hash).chain(core.odd.values().map(|o| o.1)).collect();
        core.strange.retain(|h| here.contains(h));
        let strange = core.strange.clone();
        let c = Chunk {
            count: core.count, me: core.me, joining: core.joining, names: core.names.clone(), recs: core.recs.iter().map(|(i, r)| (*i, r.clone())).collect(), index: core.index.iter().map(|(k, e)| (k.clone(), Some(e.clone()))).collect(),
            asked: Some(core.asked.clone()), odd: Some(core.odd.clone()), alone: Some(core.alone.clone()), strange: strange.into_iter().collect(), pages: core.pages, dirs: Some(core.dirs.clone()), plans: self.plans.clone(), past: self.past.iter().map(|(n, p)| (*n, Some(p.clone()))).collect(), clock: self.clock,
        };
        let (t, p) = (self.side.join("notebook.new"), self.side.join("notebook"));
        (|| {
            let mut b = HEAD.to_vec();
            b.extend(packed(&c)?);
            let mut f = File::options().read(true).write(true).create(true).truncate(true).open(&t)?;
            sys::put(&mut f, &t, &b)?;
            f.sync_all()?;
            drop(f);
            // the open notebook must be let go first, or Windows does not allow the swap
            self.book = File::open(&t)?;
            sys::rename_over(&t, &p).or_else(|_| { self.book = File::open(self.side.join("folder"))?; sys::rename_over(&t, &p) })?;
            sys::flush_dir(&self.side)?;
            self.book = File::options().read(true).write(true).open(&p)?;
            self.book.seek(SeekFrom::End(0))?;
            (self.size, self.base) = (b.len() as u64, b.len() as u64);
            Ok(())
        })().map_err(stop("cannot renew", &p))
    }

    /// Thins history out: everything of the last day stays, however much it is. Then of each file one an hour, after a month one a
    /// day; nothing longer than `days`, and no more than `most` bytes; if that is too little, what was only replaced is let go first,
    /// and what was deleted last. Of a note one a week stays after that, without an end, and a tenth of `most` is for notes alone: they
    /// need next to nothing, and no painting may push them out. What is needed for a plan stays. While a person is asked about vanished files, everything of the day
    /// before and the day after `since`, when that began, stays too: whatever deleted so much may have written over things as well.
    pub fn thin(&mut self, days: i64, most: u64, since: Option<i64>) -> Res<u64> {
        const H: i64 = 3600 * 1_000_000_000;
        let t = self.own_time();
        let busy: BTreeSet<u64> = self.plans.iter().map(|p| p.0).collect();
        let mut taken: HashSet<(Id, String, (u8, i64))> = HashSet::new();
        let (mut sum, mut notes, mut go) = (0u64, 0u64, vec![]);
        let mut by_age: Vec<(i64, u64)> = self.past.iter().map(|(n, p)| (p.aged, *n)).collect();
        let late = |p: &(i64, u64)| t - p.0 >= 24 * H && self.past[&p.1].why != Why::Deleted;
        by_age.sort_unstable_by(|a, b| (late(a), std::cmp::Reverse(*a)).cmp(&(late(b), std::cmp::Reverse(*b))));
        for (when, n) in by_age {
            let p = &self.past[&n];
            let age = (t - when).max(0);
            let slot = if age < 24 * H { None } else if age < 30 * 24 * H { Some((0, when.div_euclid(H))) } else if age < days * 24 * H { Some((1, when.div_euclid(24 * H))) } else { Some((2, when.div_euclid(7 * 24 * H))) };
            let note = is_note(&p.path, p.stat.size);
            let room = sum + p.stat.size <= most || note && notes + p.stat.size <= most / 10;
            let keep = age < 24 * H || since.is_some_and(|s| p.when.abs_diff(s) < 24 * H as u64) || (note || age < days * 24 * H) && room && slot.is_none_or(|s| p.id == [0; 16] || taken.insert((p.id, key(&p.path), s)));
            if keep || busy.contains(&n) { sum += p.stat.size; if note { notes += p.stat.size; } } else { go.push(n); }
        }
        for n in go { let p = self.out(n); match fs::remove_file(&p) { Err(e) if !absent(&e) => {} _ => { self.past.remove(&n); self.fresh_past.remove(&n); self.new_past.insert(n); } } }
        // leftovers that no line of the notebook knows
        for (name, _, s) in sys::list(&self.side.join("out")).unwrap_or_default() {
            let Ok(n) = u64::from_str_radix(&name.to_string_lossy(), 16) else { continue };
            if !self.past.contains_key(&n) && !busy.contains(&n) { let p = self.out(n); let Ok(hash) = hash_file(&p) else { continue }; sum += s.size; self.past.insert(n, Past { id: [0; 16], path: "found again".into(), hash, when: now(), why: Why::Deleted, by: 0, stat: self.trim(s), aged: t }); self.new_past.insert(n); }
        }
        Ok(sum)
    }
}

/// Something written, and not large.
fn is_note(path: &str, size: u64) -> bool {
    let end = path.rsplit('/').next().and_then(|n| n.rsplit_once('.')).map(|n| n.1.to_ascii_lowercase());
    size <= 1 << 20 && matches!(end.as_deref(), Some("md" | "markdown" | "txt" | "canvas" | "org" | "rtf" | "tex" | "fountain"))
}
/// The new version keeps the date of birth of the file. Only Windows has one that can be set.
fn keep_birth(_old: &Path, _new: &Path) {
    #[cfg(windows)]
    {
        use std::os::windows::fs::FileTimesExt;
        if let Ok(t) = fs::metadata(_old).and_then(|m| m.created()) { let _ = File::options().write(true).open(_new).and_then(|f| f.set_times(fs::FileTimes::new().set_created(t))); }
    }
}
/// What came of reading a file.
///
/// The last says whether the beginning fits the name.
enum Got { NotNow, Hollow, Yes(Body, Stat, bool) }
fn read_at(p: &Path, rest: (i64, i64)) -> Res<Got> {
    if !matches!(mild(sys::stat(p), "cannot look at", p)?, Some(Some((Kind::File, _)))) || sys::being_written(p) { return Ok(Got::NotNow); }
    let Some(mut f) = mild(File::open(p), "cannot open", p)? else { return Ok(Got::NotNow) };
    let Some(before) = mild(sys::stat_open(&f), "cannot look at", p)? else { return Ok(Got::NotNow) };
    // changed a moment ago: more may follow, and a second change within the same tick of the clock would go unnoticed
    let (age, rest) = (now().saturating_sub(before.mtime), if before.size > 1 << 20 { rest.1 } else { rest.0 });
    if (-2_000_000_000..rest).contains(&age) { return Ok(Got::NotNow); }
    let Some((hash, some, head, read)) = mild(hash_open(&mut f), "cannot read", p)? else { return Ok(Got::NotNow) };
    let after = mild(sys::stat(p), "cannot look at", p)?.flatten();
    if after != Some((Kind::File, before)) { return Ok(Got::NotNow); }
    if before.size > 0 && !some { return Ok(Got::Hollow); }
    let fits = p.file_name().and_then(|n| n.to_str()).is_none_or(|n| crate::odd::fits(n, before.size, &head));
    let size = if sys::doubtful(p) { read } else { before.size };
    Ok(Got::Yes(Body { hash, size, mtime: before.mtime, by: 0 }, before, fits))
}
/// Fingerprint of a file.
pub fn hash_file(p: &Path) -> io::Result<Hash> { hash_open(&mut File::open(p)?).map(|h| h.0) }
/// Fingerprint, whether there is anything but zeros in it, the beginning, and how much was read.
fn hash_open(f: &mut File) -> io::Result<(Hash, bool, Vec<u8>, u64)> {
    let (mut h, mut b, mut some, mut head, mut read) = (blake3::Hasher::new(), vec![0u8; 1 << 18], false, vec![], 0);
    loop {
        let n = f.read(&mut b)?;
        if n == 0 { return Ok((*h.finalize().as_bytes(), some, head, read)); }
        read += n as u64;
        if head.len() < crate::odd::HEAD { head.extend(&b[..n.min(crate::odd::HEAD - head.len())]); }
        some = some || b[..n].iter().any(|x| *x != 0);
        h.update(&b[..n]);
    }
}
fn copy_checked(from: &Path, to: &Path) -> io::Result<Hash> {
    let (mut f, mut t) = (File::open(from)?, File::create(to)?);
    let (mut h, mut b) = (blake3::Hasher::new(), vec![0u8; 1 << 18]);
    loop { let n = f.read(&mut b)?; if n == 0 { return Ok(*h.finalize().as_bytes()); } h.update(&b[..n]); sys::put(&mut t, to, &b[..n])?; }
}
fn at_time(ns: i64) -> SystemTime { if ns >= 0 { UNIX_EPOCH + std::time::Duration::from_nanos(ns as u64) } else { UNIX_EPOCH - std::time::Duration::from_nanos(ns.unsigned_abs()) } }
/// This disk cannot write such a name.
fn odd(e: &io::Error) -> bool { if cfg!(windows) { matches!(e.raw_os_error(), Some(123 | 206)) } else { matches!(e.raw_os_error(), Some(36 | 84 | 22)) } }
/// `None` if it is only in use or gone, a stop if something is really wrong.
fn mild<T>(r: io::Result<T>, what: &str, p: &Path) -> Res<Option<T>> { match r { Ok(x) => Ok(Some(x)), Err(e) if busy(&e) || absent(&e) || odd(&e) => Ok(None), Err(e) => Err(stop(what, p)(e)) } }

impl Disk for RealDisk {
    fn reuses(&self) -> bool { !cfg!(windows) }
    fn there(&mut self) -> Res<bool> { Ok(Self::whose(&self.root) == Some(self.id)) }
    fn list(&mut self) -> Res<Listing> {
        let l = self.walk(vec![(self.root.clone(), String::new())], Listing::default())?;
        if !self.hollow.is_empty() { let here: HashSet<&str> = l.files.iter().map(|f| f.0.as_str()).collect(); self.hollow.retain(|p| here.contains(p.as_str())); }
        Ok(l)
    }
    fn list_at(&mut self, paths: &[String]) -> Res<Listing> {
        let (mut l, mut todo, mut up) = (Listing::default(), vec![], BTreeSet::new());
        'next: for p in paths {
            let mut at = String::new();
            let mut real = self.root.clone();
            let parts: Vec<&str> = p.split('/').collect();
            for (i, part) in parts.iter().enumerate() {
                if whose(&at, part) != Whose::Person { continue 'next; }
                // a name that Windows once forbade, and that is there all the same
                if self.strict && storable(part) != *part && !part.contains([':', '\\']) { let lit = real.join(part); if matches!(self.stat_at(&lit), Ok(Some(_))) { self.exact.insert(key(&format!("/{}", if at.is_empty() { part.to_string() } else { format!("{at}/{part}") }))); } }
                real = { let _ = real; at = if at.is_empty() { part.to_string() } else { format!("{at}/{part}") }; self.real(&at) };
                match self.stat_at(&real) {
                    Ok(Some((Kind::File, s))) if i + 1 == parts.len() => { let at = self.spelled(&at)?.map_or(at.clone(), |n| match at.rfind('/') { Some(i) => format!("{}/{n}", &at[..i]), None => n }); l.files.push((at, s)); }
                    Ok(Some((Kind::Dir, _))) => { up.insert(at.clone()); if i + 1 == parts.len() { todo.push((real.clone(), at.clone())); } }
                    Ok(None) => continue 'next,
                    _ => { l.dark.push(at.clone()); continue 'next; }
                }
            }
        }
        l.dirs.extend(up);
        let mut l = self.walk(todo, l)?;
        // a file and the folder it lies in may both have been named
        for v in [&mut l.dirs, &mut l.dark] { v.sort(); v.dedup(); }
        l.files.sort_by(|a, b| a.0.cmp(&b.0));
        l.files.dedup_by(|a, b| a.0 == b.0);
        Ok(l)
    }
    fn read(&mut self, path: &str) -> Res<Option<(Body, Stat)>> { let p = self.real(path); let r = read_at(&p, self.rest)?; Ok(self.sort_out(path, r)) }
    fn read_many(&mut self, paths: &[String]) -> Res<Vec<Option<(Body, Stat)>>> {
        self.fit.clear();
        let (real, rest): (Vec<PathBuf>, _) = (paths.iter().map(|p| self.real(p)).collect(), self.rest);
        // small ones eight at a time, because a virus scanner looks at each new one first; large ones one after the other
        let next = std::sync::atomic::AtomicUsize::new(0);
        let work = || { let mut done = vec![]; loop { let i = next.fetch_add(1, std::sync::atomic::Ordering::Relaxed); let Some(p) = real.get(i) else { return Ok(done) }; if real.len() < 4 || matches!(sys::stat(p), Ok(Some((Kind::File, s))) if s.size < 1 << 20) { done.push((i, read_at(p, rest)?)); } } };
        let mut got: Vec<Option<Got>> = real.iter().map(|_| None).collect();
        let parts: Vec<Res<Vec<(usize, Got)>>> = if real.len() < 4 { vec![work()] } else { std::thread::scope(|s| { let t: Vec<_> = (0..8).map(|_| s.spawn(work)).collect(); t.into_iter().map(|t| t.join().unwrap_or_else(|_| Err(Stop("reading crashed".into())))).collect() }) };
        for p in parts { for (i, r) in p? { got[i] = Some(r); } }
        let mut out = vec![];
        for (i, g) in got.into_iter().enumerate() { let r = match g { Some(r) => r, None => read_at(&real[i], rest)? }; out.push(self.sort_out(&paths[i], r)); }
        Ok(out)
    }
    fn fits(&mut self, path: &str, name: &str) -> Res<bool> {
        if !crate::odd::known(name) { return Ok(true); }
        if let Some(f) = self.fit.get(path).filter(|_| path == name) { return Ok(*f); }
        self.opened += 1;
        let mut b = Vec::with_capacity(crate::odd::HEAD);
        // who cannot read it now does not say that it is damaged
        let Ok(f) = File::open(self.real(path)) else { return Ok(true) };
        let Ok(size) = f.metadata().map(|m| m.len()) else { return Ok(true) };
        if f.take(crate::odd::HEAD as u64).read_to_end(&mut b).is_err() { return Ok(true); }
        Ok(crate::odd::fits(name, size, &b))
    }
    fn came_fit(&self, h: &Hash, name: &str) -> Option<bool> { self.came.get(h).map(|a| crate::odd::among(name, *a)) }
    fn stat(&mut self, path: &str) -> Res<Option<Stat>> { let p = self.real(path); match self.stat_at(&p) { Err(e) if odd(&e) => Ok(None), r => Ok(r.map_err(stop("cannot look at", &p))?.map(|s| s.1)) } }
    fn spelled(&mut self, path: &str) -> Res<Option<String>> {
        let p = self.real(path);
        let (Some(d), Some(n)) = (p.parent(), p.file_name().and_then(|n| n.to_str())) else { return Ok(None) };
        let Some(all) = mild(sys::list(d), "cannot look into", d)? else { return Ok(None) };
        let all: Vec<&str> = all.iter().filter_map(|x| x.0.to_str()).collect();
        Ok(all.iter().find(|x| **x == n).or_else(|| all.iter().find(|x| key(x) == key(n))).copied().map(|x| if x == n { path.rsplit('/').next().unwrap_or(path).to_string() } else { x.to_string() }))
    }
    fn have(&mut self, item: &Item, at: Option<&str>) -> Res<bool> {
        let to = self.arrived_at(&item.hash);
        if !to.exists() {
            let mut from: Vec<PathBuf> = at.iter().map(|p| self.real(p)).collect();
            from.extend(self.past.iter().rev().filter(|p| p.1.hash == item.hash).map(|p| self.out(*p.0)));
            let tmp = self.side.join("in").join(format!("{}.copy", hex(&item.hash))); // not the name under which it may be arriving right now
            let (mut found, mut tried) = (false, false);
            for f in from {
                if !matches!(self.stat_at(&f), Ok(Some((Kind::File, s))) if s.size == item.size) { continue; }
                if self.room() < item.size.saturating_add(sys::spare(&self.root, item.size)) { self.short_of_room = item.size; return Ok(false); }
                tried = true;
                if copy_checked(&f, &tmp).is_ok_and(|h| h == item.hash) { found = true; break; }
            }
            if !found { if tried { let _ = fs::remove_file(&tmp); } return Ok(false); }
            if !self.keep(&tmp, &item.hash)? { return Ok(false); }
        }
        // the right time belongs to it before it is flushed: after a power cut it must not look as if somebody had touched it
        // only looked at unless it is wrong: where a virus scanner watches, each opening for writing can cost a tenth of a second
        if fs::metadata(&to).and_then(|m| m.modified()).ok() != Some(at_time(item.mtime)) { File::options().write(true).open(&to).and_then(|f| f.set_modified(at_time(item.mtime))).map_err(stop("cannot set the time of", &to))?; if !self.unsynced.contains(&to) { self.unsynced.push(to); } }
        Ok(true)
    }
    fn create(&mut self, item: &Item) -> Res<Option<Stat>> {
        self.fit.remove(&item.path);
        let (from, to) = (self.arrived_at(&item.hash), self.real(&item.path));
        self.own_date(&from, item)?;
        let Ok(Some((_, mine))) = self.stat_at(&from) else { return Ok(None) };
        if !self.safe(&to) { return Ok(None); }
        match self.stat_at(&to) { Ok(None) => {} Err(e) if odd(&e) => return Ok(None), _ => return Ok(None) }
        if mild(sys::rename_new(&from, &to), "cannot put in place", &to)? != Some(true) { return Ok(None); }
        self.hollow.remove(&item.path);
        self.say(format!("puts {} {}", item.path, &hex(&item.hash)[..8]));
        self.spoil(&to);
        self.spoil(&from);
        self.as_put(&to, mine)
    }
    fn swap(&mut self, n: u64, item: &Item, old: &Entry) -> Res<Option<(Option<Stat>, Body)>> {
        self.fit.remove(&item.path);
        let (from, at, to, out) = (self.arrived_at(&item.hash), self.real(&old.path), self.real(&item.path), self.out(n));
        if out.exists() || !from.exists() || !self.safe(&at) || sys::being_written(&at) { return Ok(None); }
        keep_birth(&at, &from);
        self.own_date(&from, item)?;
        let Ok(Some((_, mine))) = self.stat_at(&from) else { return Ok(None) };
        // Two steps, neither of which can ever write over something. (The one call that Windows has for this does: it destroys a file
        // that somebody saves in its midst.) The plan in the notebook covers the moment between them.
        if mild(sys::rename_new(&at, &out), "cannot take away", &at)? != Some(true) { return Ok(None); }
        let mut there = mild(sys::rename_new(&from, &at), "cannot put in place", &at)?;
        for _ in 0..20 { if there.is_some() { break; } std::thread::sleep(std::time::Duration::from_millis(5)); there = mild(sys::rename_new(&from, &at), "cannot put in place", &at)?; }
        if at != to { let _ = sys::rename_new(&at, &to); } // only capitals differ
        self.spoil(&to);
        self.spoil(&from);
        let b = self.kept(n, old, Why::Replaced, item.by)?;
        self.hollow.remove(&item.path);
        self.say(format!("swaps {} {} -> {}, expected {}", item.path, &hex(&b.hash)[..8], &hex(&item.hash)[..8], &hex(&old.hash)[..8]));
        // not there: somebody saved a file of their own in between, or took it away at once. The next look sees what it is.
        Ok(Some((if there == Some(true) { self.as_put(&to, mine)? } else { None }, b)))
    }
    fn remove(&mut self, n: u64, old: &Entry) -> Res<Option<Body>> {
        let (at, out) = (self.real(&old.path), self.out(n));
        if !self.safe(&at) || sys::being_written(&at) || mild(sys::rename_new(&at, &out), "cannot take away", &at)? != Some(true) { return Ok(None); }
        self.spoil(&at);
        let b = self.kept(n, old, Why::Deleted, 0)?;
        self.hollow.remove(&old.path);
        self.say(format!("takes away {} {}, expected {}", old.path, &hex(&b.hash)[..8], &hex(&old.hash)[..8]));
        Ok(Some(b))
    }
    fn taken(&mut self, n: u64, whose: &Entry) -> Res<Taken> {
        let p = self.out(n);
        let Some((_, s)) = self.stat_at(&p).map_err(stop("cannot look at", &p))? else { return Ok(Taken::No) };
        let body = |hash| Taken::Yes(Body { hash, size: s.size, mtime: s.mtime, by: 0 });
        if let Some(x) = self.past.get(&n) { if x.stat == s { return Ok(body(x.hash)); } }
        let Ok(hash) = hash_file(&p) else { return Ok(Taken::Busy) };
        let aged = self.own_time();
        // the plan says whose it was
        let who = self.plans.iter().find(|x| x.0 == n).map(|x| match &x.1 { Op::Swap { item, .. } => (item.id, item.path.clone(), Why::Replaced, item.by), Op::Remove { .. } => (whose.id, whose.path.clone(), Why::Deleted, 0), _ => ([0; 16], String::new(), Why::Deleted, 0) });
        if let Some((id, path, why, by)) = who { self.past.insert(n, Past { id, path, hash, when: now(), why, by, stat: s, aged }); self.new_past.insert(n); self.fresh_past.insert(n); }
        Ok(body(hash))
    }
    fn late(&mut self) -> Res<Vec<(Id, String, Hash, Body)>> {
        let old = now() - 3600 * 1_000_000_000;
        let mut out = vec![];
        for n in self.fresh_past.clone() {
            let Some(p) = self.past.get(&n).cloned() else { self.fresh_past.remove(&n); continue };
            let at = self.out(n);
            let Ok(Some((_, s))) = self.stat_at(&at) else { continue };
            if s != p.stat {
                if sys::being_written(&at) || now().saturating_sub(s.mtime) < self.rest.0 { continue; } // still at it
                let Ok(hash) = hash_file(&at) else { continue };
                if hash != p.hash { out.push((p.id, p.path.clone(), p.hash, Body { hash, size: s.size, mtime: s.mtime, by: 0 })); }
                self.past.insert(n, Past { hash, stat: s, ..p });
                self.new_past.insert(n);
            } else if p.when < old { self.fresh_past.remove(&n); }
        }
        Ok(out)
    }
    fn rename(&mut self, from: &str, to: &str) -> Res<Option<Stat>> {
        self.fit.clear();
        let (a, b) = (self.real(from), self.real(to));
        if !self.safe(&a) || !self.safe(&b) || sys::being_written(&a) { return Ok(None); }
        if mild(sys::rename_new(&a, &b), "cannot rename", &a)? != Some(true) { self.say(format!("cannot rename {from} to {to} now")); return Ok(None); }
        if key(from) == key(to) && self.spelled(to)?.as_deref() != to.rsplit('/').next() { // some systems do nothing if only capitals differ
            // the plan in the notebook covers the moment between the two, see `unpark`
            let t = self.parked(to);
            if !sys::rename_new(&b, &t).map_err(stop("cannot rename", &b))? { return Ok(None); }
            // somebody made a file of that name in that moment: nothing may stay behind out of sight
            if mild(sys::rename_new(&t, &b), "cannot rename", &b)? != Some(true) { self.unpark(to)?; return Ok(None); }
        }
        self.say(format!("renames {from} to {to}"));
        self.spoil(&a);
        self.spoil(&b);
        Ok(self.stat_at(&b).map_err(stop("cannot look at", &b))?.map(|s| s.1))
    }
    fn doubtful(&self, path: &str) -> bool { !self.numbers && !path.is_ascii() && sys::doubtful(Path::new(path)) }
    fn truly(&self, path: &str) -> String {
        let (mut real, mut out) = (String::new(), String::new());
        for part in path.split('/') {
            real = format!("{}/{part}", if out.is_empty() { String::new() } else { format!("/{out}") });
            let name = self.odd_names.get(&key(&real)).map_or(part, |x| x.as_str());
            out = if out.is_empty() { name.into() } else { format!("{out}/{name}") };
        }
        let _ = real;
        out
    }
    fn unpark(&mut self, to: &str) -> Res<()> {
        let (t, b) = (self.parked(to), self.real(to));
        if !t.exists() || mild(sys::rename_new(&t, &b), "cannot rename", &b)? == Some(true) { return Ok(()); }
        // somebody made a new file of that name meanwhile: beside it, where it is seen
        let (stem, end) = (b.file_stem().unwrap_or_default().to_string_lossy().to_string(), b.extension().map(|e| format!(".{}", e.to_string_lossy())).unwrap_or_default());
        for n in 2..100 { if matches!(sys::rename_new(&t, &b.with_file_name(format!("{stem} ({n}){end}"))), Ok(true)) { break; } }
        Ok(())
    }
    fn set_time(&mut self, path: &str, mtime: i64, known: &Stat) -> Res<Option<Stat>> {
        let p = self.real(path);
        if !self.safe(&p) { return Ok(None); }
        let Some(f) = mild(sys::open_alone(&p), "cannot open", &p)? else { return Ok(None) };
        // on Windows nobody can write to it while it is open here
        if !sys::stat_open(&f).is_ok_and(|s| (s.size, s.mtime) == (known.size, known.mtime)) { return Ok(None); }
        f.set_modified(at_time(mtime)).map_err(stop("cannot set the time of", &p))?;
        let set = sys::stat_open(&f).map_err(stop("cannot look at", &p))?;
        drop(f);
        // whoever saves right now is noticed at the next look
        Ok(self.stat_at(&p).map_err(stop("cannot look at", &p))?.map(|s| if (s.1.size, s.1.mtime) == (known.size, set.mtime) { s.1 } else { *known }))
    }
    fn mkdir(&mut self, path: &str) -> Res<bool> {
        let p = self.real(path);
        if matches!(self.stat_at(&p), Ok(Some((Kind::Dir, _)))) { return Ok(true); }
        if !self.safe(&p) || !matches!(self.stat_at(&p), Ok(None)) || mild(fs::create_dir(&p), "cannot make", &p)?.is_none() { return Ok(false); }
        self.spoil(&p);
        Ok(true)
    }
    fn rmdir(&mut self, path: &str) -> Res<bool> {
        let p = self.real(path);
        if !self.safe(&p) { return Ok(false); }
        match fs::remove_dir(&p) { Ok(()) => { self.spoil(&p); Ok(true) } Err(e) => Ok(absent(&e)) }
    }
    fn settle(&mut self) -> Res<()> {
        for d in std::mem::take(&mut self.dirty) { match sys::flush_dir(&d) { Err(e) if !absent(&e) => return Err(stop("cannot flush", &d)(e)), _ => {} } }
        // something new is written and flushed: with it the journal of the disk, and so everything before it
        let p = self.side.join("in").join("settled.arriving");
        File::create(&p).and_then(|mut f| { sys::put(&mut f, &p, &now().to_le_bytes())?; f.sync_all() }).map_err(stop("cannot flush", &p))
    }
    fn tally(&mut self) -> Res<u64> { Ok(fs::read_to_string(&self.tally_at).ok().and_then(|s| s.trim().parse().ok()).unwrap_or(0)) }
    fn noted(&mut self, _pages: u64) -> Noted { self.notes.clone() }
    fn note(&mut self, page: u64, steps: &[Step], traces: &[Trace], notes: Notes) -> Res<()> {
        let mut traces: Vec<Trace> = traces.iter().map(|t| Trace { path: self.lies_at(&t.path), to: t.to.as_ref().map(|to| self.lies_at(to)), ..t.clone() }).collect();
        for c in std::mem::take(&mut self.cut) {
            match traces.iter().position(|t| (&t.path, &t.to, t.size) == (&c.path, &c.to, c.size)) { Some(i) => { traces.remove(i); } None => self.cut.push(c) }
        }
        self.noted += (!steps.is_empty() || !traces.is_empty()) as u64;
        let p = Page { n: page, when: now(), notes, steps: steps.to_vec(), traces: Some(traces.clone()) };
        self.diary.add(p.when, &p.steps, &mark);
        // if this fails, only the list has a gap
        if let (Some(f), Ok(b)) = (&mut self.pages, packed(&p)) { if sys::put(f, &self.side.join("diary"), &b).and_then(|_| if traces.is_empty() { Ok(()) } else { f.sync_data() }).is_err() { self.pages = None; } }
        self.traces.extend(traces.into_iter().map(|t| (p.when, t)));
        self.notes.take(p.notes);
        Ok(())
    }
    fn save(&mut self, core: &mut Core, plans: &[(u64, Op)], flush: bool) -> Res<()> {
        if flush { self.sync_new()?; }
        self.cut.clear();      // from here on the same thing is done anew
        let past: Vec<(u64, Option<Past>)> = std::mem::take(&mut self.new_past).into_iter().map(|n| (n, self.past.get(&n).cloned())).collect();
        if core.new_recs.is_empty() && core.new_index.is_empty() && !core.new_asked && past.is_empty() && plans == self.plans && core.dirs == self.dirs && core.odd == self.odd && core.names == self.names && core.joining == self.joining && core.alone == self.alone && core.pages == self.page && core.new_strange.is_empty() { return Ok(()); }
        let c = Chunk {
            count: core.count, me: core.me, joining: core.joining, names: core.names.clone(), plans: plans.to_vec(), past, clock: (self.own_time(), self.clock).1,
            recs: std::mem::take(&mut core.new_recs).into_iter().filter_map(|i| core.recs.get(&i).map(|r| (i, r.clone()))).collect(),
            index: std::mem::take(&mut core.new_index).into_iter().map(|k| { let e = core.index.get(&k).cloned(); (k, e) }).collect(),
            dirs: (core.dirs != self.dirs).then(|| core.dirs.clone()),
            asked: std::mem::take(&mut core.new_asked).then(|| core.asked.clone()),
            odd: (core.odd != self.odd).then(|| core.odd.clone()),
            alone: (core.alone != self.alone).then(|| core.alone.clone()),
            strange: std::mem::take(&mut core.new_strange),
            pages: core.pages,
        };
        let bad = |e: io::Error| Stop(format!("cannot write the notebook: {e}"));
        let b = packed(&c).map_err(bad)?;
        let p = self.side.join("notebook");
        sys::put(&mut self.book, &p, &b).map_err(bad)?;
        self.size += b.len() as u64;
        (self.plans, self.odd, self.dirs, self.names, self.joining, self.alone, self.page) = (plans.to_vec(), core.odd.clone(), core.dirs.clone(), core.names.clone(), core.joining, core.alone.clone(), core.pages);
        if flush {
            self.book.sync_data().map_err(bad)?;
            // only now, and apart from it: a notebook that is behind this number is an old one
            let t = self.tally_at.with_extension("new");
            sys::put_whole(&t, core.count.to_string().as_bytes()).and_then(|_| sys::rename_over(&t, &self.tally_at)).map_err(bad)?;
            self.shrink(core)?;
            if self.afresh && !core.again { let _ = fs::remove_file(self.side.join("afresh")); self.afresh = false; }
        }
        Ok(())
    }
}
