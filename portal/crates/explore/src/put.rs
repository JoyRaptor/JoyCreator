//! Copying, moving, renaming and making a folder, and taking each of them back.
//!
//! The rules that hold whatever happens, also when the disk fills, a file is
//! locked, he stops it, or the power goes:
//!
//! - Nothing that is there is ever overwritten. A name that is taken gets a
//!   number (`Name (2)`), and the job says so.
//! - A copy is written under a name of our own beside its place, read back
//!   and compared, and only then given its name. Half a file never stands
//!   under a real name.
//! - The original of a move is removed only after its copy has been checked,
//!   and only while it is still as it was when the copy began.
//! - Every step is written into a diary first, in the program's own folder.
//!   At the next start an unfinished diary is used to take half steps back.
//! - Taking back never removes for good: a copy we made goes to the system's
//!   bin, a moved thing goes back, and whatever he changed since stays.

use crate::disk::{Disk, Seen};
use crate::hands::{Hands, Shell};
use crate::places::{self, Fault};
use serde_json::{Value, json};
use sha2::{Digest, Sha256};
use std::collections::{HashMap, HashSet};
use std::io::{self, Write};
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};

/// How much of a file is read and written at a time.
const CHUNK: usize = 1 << 20;
/// How deep a folder is copied.
const DEPTH: usize = 64;
/// How many diaries are kept: that many jobs back can still be taken back.
const KEPT: usize = 50;
/// The most numbers tried for a name that is taken.
pub(crate) const NUMBERS: u32 = 9_999;
/// The most things looked at to weigh a folder.
const WEIGH: u64 = 200_000;

/// What writing needs: the disk to read, the hands to change it, the shell
/// for the bin and shortcuts where there is one, and the program's own
/// folder for the diaries.
pub struct Work {
    /// The disk, for reading.
    pub disk: Arc<dyn Disk>,
    /// What changes the disk.
    pub hands: Arc<dyn Hands>,
    /// The system's shell, where the host brought one.
    pub shell: Option<Arc<dyn Shell>>,
    /// The program's own folder. Never one of his.
    pub dir: PathBuf,
}

/// What is done with a thing.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum How {
    /// A second one is made; the first stays.
    Copy,
    /// It goes there and is no longer here.
    Move,
    /// A shortcut to it is made there.
    Link,
}

impl How {
    /// The word the pages use.
    pub fn word(self) -> &'static str {
        match self {
            How::Copy => "copy",
            How::Move => "move",
            How::Link => "link",
        }
    }

    /// From the word the pages use.
    pub fn of(word: &str) -> Option<How> {
        match word {
            "copy" => Some(How::Copy),
            "move" => Some(How::Move),
            "link" => Some(How::Link),
            _ => None,
        }
    }
}

/// Why a step ended early.
#[derive(Debug)]
pub enum Halt {
    /// He stopped the job.
    Stopped,
    /// It could not be done, in plain words.
    Why(Fault),
}

impl From<&str> for Halt {
    fn from(why: &str) -> Self {
        Halt::Why(why.into())
    }
}

impl From<io::Error> for Halt {
    fn from(e: io::Error) -> Self {
        Halt::Why(why(&e))
    }
}

/// What the disk said, in plain words.
pub fn why(e: &io::Error) -> Fault {
    match e.kind() {
        io::ErrorKind::StorageFull | io::ErrorKind::QuotaExceeded => "The disk is full",
        io::ErrorKind::PermissionDenied | io::ErrorKind::ResourceBusy => {
            "That is locked or may not be changed"
        }
        io::ErrorKind::NotFound => "That is no longer there",
        io::ErrorKind::AlreadyExists => "A thing of that name is already there",
        io::ErrorKind::ReadOnlyFilesystem => "That disk can only be read",
        io::ErrorKind::DirectoryNotEmpty => "That folder is not empty",
        io::ErrorKind::ConnectionAborted => "The other device is gone",
        _ => "The disk did not allow it",
    }
    .into()
}

/// Whether a name may be given to a file or folder. The same on every
/// system, so that what is named here can live on his other devices too.
pub fn good_name(name: &str) -> Result<(), Fault> {
    safe_name(name)?;
    if places::unseen(name) {
        return Err("That name is kept for the system's own files".into());
    }
    Ok(())
}

/// The same for a thing that has its name already and comes from another
/// device: it may be one the lists leave out, but never the program's own.
pub fn safe_name(name: &str) -> Result<(), Fault> {
    let bad = |why: &str| Err(why.to_string());
    if name.is_empty() || name == "." || name == ".." {
        return bad("A name is needed");
    }
    if name.len() > 255 {
        return bad("That name is too long");
    }
    if name
        .chars()
        .any(|c| c.is_control() || r#"<>:"/\|?*"#.contains(c))
    {
        return bad(r#"A name cannot have any of < > : " / \ | ? * in it"#);
    }
    if name.ends_with('.') || name.ends_with(' ') || name.starts_with(' ') {
        return bad("A name cannot begin with a space or end with a space or a dot");
    }
    if places::ours(name) || name.to_lowercase() == crate::bin::FOLDER {
        return bad("That name is kept for the system's own files");
    }
    let stem = name.split('.').next().unwrap_or_default().to_uppercase();
    let kept = ["CON", "PRN", "AUX", "NUL"];
    let numbered = (stem.starts_with("COM") || stem.starts_with("LPT"))
        && stem.len() == 4
        && stem.ends_with(|c: char| c.is_ascii_digit());
    if kept.contains(&stem.as_str()) || numbered {
        return bad("Windows keeps that name for itself");
    }
    Ok(())
}

/// Endings of files that run when they are opened, or that lead somewhere
/// else and run that. Never opened from the explorer, whatever is inside.
const RUNS: [&str; 62] = [
    "exe",
    "com",
    "bat",
    "cmd",
    "ps1",
    "psm1",
    "psd1",
    "ps1xml",
    "psc1",
    "vbs",
    "vbe",
    "js",
    "jse",
    "wsf",
    "wsh",
    "wsc",
    "msi",
    "msp",
    "mst",
    "scr",
    "lnk",
    "url",
    "reg",
    "hta",
    "jar",
    "pif",
    "cpl",
    "msc",
    "scf",
    "inf",
    "ins",
    "isp",
    "application",
    "appref-ms",
    "gadget",
    "appx",
    "appxbundle",
    "msix",
    "msixbundle",
    "appinstaller",
    "py",
    "pyw",
    "pyc",
    "sh",
    "bash",
    "command",
    "app",
    "apk",
    "dll",
    "sys",
    "drv",
    "ocx",
    "chm",
    "hlp",
    "shb",
    "shs",
    "sct",
    "website",
    "library-ms",
    "search-ms",
    "settingcontent-ms",
    "diagcab",
];

/// Whether a file of this name runs when it is opened, by its ending alone.
/// Dots and spaces at the end are not part of a name to Windows, and neither
/// is what follows a colon, so they do not hide an ending here either.
pub fn runs(name: &str) -> bool {
    let name = name.split(':').next().unwrap_or_default();
    let name = name.trim_end_matches(['.', ' ']).to_lowercase();
    match name.rsplit_once('.') {
        Some((_, ending)) => RUNS.contains(&ending),
        None => false,
    }
}

/// A new id: sixteen letters nobody can guess from the last one.
pub fn fresh_id() -> String {
    static COUNT: AtomicU64 = AtomicU64::new(0);
    let nanos = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map_or(0, |d| d.as_nanos());
    let mut hash = Sha256::new();
    hash.update(nanos.to_le_bytes());
    hash.update(COUNT.fetch_add(1, Ordering::Relaxed).to_le_bytes());
    hash.update(std::process::id().to_le_bytes());
    // Where this stands in memory differs from run to run.
    hash.update((std::ptr::from_ref(&COUNT) as usize).to_le_bytes());
    hash.finalize()[..8]
        .iter()
        .map(|b| format!("{b:02x}"))
        .collect()
}

/// Bytes as small letters and digits.
pub(crate) fn hex(bytes: &[u8]) -> String {
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}

/// Whether this is an id as [`fresh_id`] makes them.
pub fn is_id(id: &str) -> bool {
    id.len() == 16 && id.bytes().all(|b| b.is_ascii_hexdigit())
}

fn text(path: &Path) -> String {
    path.to_string_lossy().into_owned()
}

/// `Name (2).txt` for a file, `Name (2)` for a folder.
pub(crate) fn numbered(name: &str, n: u32, dir: bool) -> String {
    match name.rsplit_once('.') {
        Some((stem, ending)) if !dir && !stem.is_empty() => format!("{stem} ({n}).{ending}"),
        _ => format!("{name} ({n})"),
    }
}

/// How many things are in a folder and how many bytes, all the way down.
pub fn weigh(disk: &dyn Disk, dir: &Path) -> (u64, u64) {
    fn walk(disk: &dyn Disk, dir: &Path, depth: usize, sum: &mut (u64, u64)) {
        let mut list = Vec::new();
        let _ = disk.each(dir, &mut |seen| {
            list.push(seen);
            true
        });
        for seen in list {
            if sum.0 >= WEIGH {
                return;
            }
            sum.0 += 1;
            sum.1 += seen.size;
            if seen.dir && !seen.link && depth < DEPTH {
                walk(disk, &dir.join(&seen.name), depth + 1, sum);
            }
        }
    }
    let mut sum = (0, 0);
    walk(disk, dir, 0, &mut sum);
    sum
}

/// What a thing looks like now, to tell later whether he changed it.
fn stamp(disk: &dyn Disk, path: &Path) -> Value {
    match disk.seen(path) {
        Ok(seen) if seen.dir => {
            let (things, bytes) = weigh(disk, path);
            json!({"dir": true, "things": things, "bytes": bytes})
        }
        Ok(seen) => json!({"dir": false, "size": seen.size, "at": seen.at}),
        Err(_) => Value::Null,
    }
}

fn jobs_dir(work: &Work) -> PathBuf {
    work.dir.join("jobs")
}

fn diary_file(work: &Work, id: &str) -> PathBuf {
    jobs_dir(work).join(format!("{id}.jsonl"))
}

fn lines(file: &Path) -> Vec<Value> {
    std::fs::read_to_string(file)
        .unwrap_or_default()
        .lines()
        .filter_map(|line| serde_json::from_str(line).ok())
        .collect()
}

fn add_line(file: &Path, line: &Value) -> io::Result<()> {
    let mut file = std::fs::OpenOptions::new().append(true).open(file)?;
    writeln!(file, "{line}")?;
    file.sync_data()
}

/// What the job of this diary was, as it was begun.
pub(crate) fn what(work: &Work, id: &str) -> Option<String> {
    let first = lines(&is_id(id).then(|| diary_file(work, id))?)
        .into_iter()
        .next()?;
    first["what"].as_str().map(String::from)
}

/// Notes that this job goes on as the job `far` of another device.
pub(crate) fn add_far(work: &Work, id: &str, device: &str, far: &str) -> Result<(), Fault> {
    add_line(
        &diary_file(work, id),
        &json!({"k": "far", "device": device, "job": far}),
    )
    .map_err(|_| "The step could not be written down".into())
}

/// Which device and which job there this job went on as.
pub(crate) fn far_of(work: &Work, id: &str) -> Option<(String, String)> {
    let all = lines(&is_id(id).then(|| diary_file(work, id))?);
    let far = all.iter().find(|l| l["k"] == "far")?;
    Some((far["device"].as_str()?.into(), far["job"].as_str()?.into()))
}

/// Ends a job that is no [`Run`] any more.
/// `left`: how much of it could not be done.
pub(crate) fn close(work: &Work, id: &str, state: &str, left: usize) {
    let _ = add_line(&diary_file(work, id), &json!({"k": "end", "state": state, "left": left}));
}

/// Whether this line is in a job's diary.
pub(crate) fn noted(work: &Work, id: &str, k: &str) -> bool {
    is_id(id) && lines(&diary_file(work, id)).iter().any(|l| l["k"] == k)
}

/// Writes a bare line into a job's diary.
pub(crate) fn note(work: &Work, id: &str, k: &str) -> Result<(), Fault> {
    add_line(&diary_file(work, id), &json!({"k": k}))
        .map_err(|_| "The step could not be written down".into())
}

/// What a job is about: enough to tell him should it be cut, and to carry it on.
pub(crate) struct About {
    /// The things, in their order, as their own device writes them.
    pub from: Vec<String>,
    /// How many of them, the first ones, were dropped in from outside his folders.
    pub outside: usize,
    /// Where they go.
    pub to: Value,
    /// The device they are on, if it is another.
    pub of: Option<String>,
}

pub(crate) fn about(work: &Work, id: &str, about: &About) -> Result<(), Fault> {
    let first = about.from.first().map_or("", String::as_str);
    let first = first.rsplit(['/', '\\']).next().unwrap_or_default();
    let line = json!({"k": "about", "first": first, "count": about.from.len(), "to": about.to, "from": about.from,
        "outside": about.outside, "of": about.of});
    add_line(&diary_file(work, id), &line)
        .map_err(|_| "The step could not be written down".into())
}

/// The job this one was carried on as, and that one in its turn.
pub(crate) fn latest(work: &Work, id: &str) -> String {
    let mut id = id.to_string();
    for _ in 0..100 {
        let next = is_id(&id)
            .then(|| lines(&diary_file(work, &id)))
            .into_iter()
            .flatten()
            .find(|l| l["k"] == "on")
            .and_then(|l| l["job"].as_str().map(String::from));
        match next.filter(|n| is_id(n)) {
            Some(next) => id = next,
            None => break,
        }
    }
    id
}

/// A job that is over, was not taken back, and was not carried on: what it is about, and its way.
pub(crate) fn over(work: &Work, id: &str) -> Result<(How, About), Fault> {
    let gone = || "That cannot be carried on any more".to_string();
    let all = is_id(id)
        .then(|| lines(&diary_file(work, id)))
        .unwrap_or_default();
    let has = |k: &str| all.iter().any(|l| l["k"] == k);
    if has("undone") || has("on") {
        return Err(gone());
    }
    let about = all.iter().find(|l| l["k"] == "about").ok_or_else(gone)?;
    let how = all[0]["what"].as_str().and_then(How::of).ok_or_else(gone)?;
    let Some(end) = all.iter().find(|l| l["k"] == "end") else {
        return Err("That is still under way".into());
    };
    if end["state"] == "done" && end["left"].as_u64().unwrap_or(0) == 0 {
        return Err("Nothing of that is left to do".into());
    }
    let from: Vec<String> = about["from"]
        .as_array()
        .into_iter()
        .flatten()
        .filter_map(|f| f.as_str().map(String::from))
        .collect();
    if from.is_empty() {
        return Err(gone());
    }
    Ok((
        how,
        About {
            from,
            outside: usize::try_from(about["outside"].as_u64().unwrap_or(0)).unwrap_or(0),
            to: about["to"].clone(),
            of: about["of"].as_str().map(String::from),
        },
    ))
}

/// The new job takes over what the old one did: it goes on from there, and taking it back takes back both. `names`
/// says how the sources were called then, and how they are now.
pub(crate) fn carry(
    work: &Work,
    old: &str,
    new: &str,
    names: Option<(&str, &str)>,
) -> Result<(), Fault> {
    let mut all = String::new();
    for mut line in lines(&diary_file(work, old)) {
        if !["did", "made", "dir"].iter().any(|k| line["k"] == *k) {
            continue;
        }
        if let (Some((was, is)), Some(from)) = (names, line["from"].as_str())
            && let Some(rest) = from.strip_prefix(was)
        {
            line["from"] = format!("{is}{rest}").into();
        }
        all.push_str(&format!("{line}\n"));
    }
    std::fs::OpenOptions::new()
        .append(true)
        .open(diary_file(work, new))
        .and_then(|mut file| {
            file.write_all(all.as_bytes())?;
            file.sync_data()
        })
        .map_err(|_| "The step could not be written down".into())
}

/// The old job is carried on as the new one.
pub(crate) fn went_on(work: &Work, old: &str, new: &str) {
    let _ = add_line(&diary_file(work, old), &json!({"k": "on", "job": new}));
}

/// The things a job is done with: each was put there, moved or binned.
pub(crate) fn done_with(work: &Work, id: &str) -> HashSet<String> {
    lines(&diary_file(work, id))
        .iter()
        .filter(|l| l["k"] == "did")
        .filter_map(|l| l["from"].as_str().map(String::from))
        .collect()
}

/// What the job that is carried on had put there, by its sources.
#[derive(Default)]
struct Before {
    /// Whole files: where, the source's size and time then, and the sum of both.
    made: HashMap<String, (PathBuf, u64, i64, String)>,
    /// Folders that were being filled.
    dirs: HashMap<String, PathBuf>,
}

/// The jobs that were cut by an ending of the program and that he was not told of yet, the last one first.
pub(crate) fn unfinished(work: &Work) -> Vec<Value> {
    let mut all: Vec<(std::time::SystemTime, Value)> = Vec::new();
    for file in std::fs::read_dir(jobs_dir(work))
        .into_iter()
        .flatten()
        .flatten()
    {
        let lines = lines(&file.path());
        let has = |k: &str| lines.iter().any(|l| l["k"] == k);
        let cut = lines.iter().any(|l| l["k"] == "end" && l["cut"] == true);
        let Some(about) = lines.iter().find(|l| l["k"] == "about") else {
            continue;
        };
        let id = file
            .path()
            .file_stem()
            .unwrap_or_default()
            .to_string_lossy()
            .into_owned();
        // What another device asked for is that one's to tell.
        if !cut || ["told", "undone", "on", "asked"].iter().any(|k| has(k)) || !is_id(&id) {
            continue;
        }
        let when = file
            .metadata()
            .and_then(|m| m.modified())
            .unwrap_or(std::time::UNIX_EPOCH);
        let mut one = json!({"id": id, "what": lines[0]["what"], "first": about["first"], "count": about["count"], "to": about["to"]});
        let far = !about["of"].is_null();
        if far {
            one["from"] = json!({"device": about["of"]});
        }
        // Whether it can be carried on: whether the things are still there, as far as that can be seen from here.
        one["again"] = (far
            || about["from"]
                .as_array()
                .into_iter()
                .flatten()
                .filter_map(Value::as_str)
                .any(|p| work.disk.seen(Path::new(p)).is_ok()))
        .into();
        // Something of it may be there already, and can be taken back.
        if has("did") || has("far") {
            one["undo"] = one["id"].clone();
        }
        all.push((when, one));
    }
    all.sort_by_key(|(when, _)| std::cmp::Reverse(*when));
    all.into_iter().map(|(_, one)| one).collect()
}

/// The folders a job put things into.
pub(crate) fn did_in(work: &Work, id: &str) -> Vec<PathBuf> {
    let mut all: Vec<PathBuf> = Vec::new();
    for line in lines(&diary_file(work, id))
        .iter()
        .filter(|l| l["k"] == "did")
    {
        if let Some(up) = line["to"].as_str().and_then(|p| Path::new(p).parent())
            && !all.iter().any(|a| a == up)
        {
            all.push(up.to_path_buf());
        }
    }
    all
}

/// Drops the oldest diaries beyond [`KEPT`].
fn prune(work: &Work) {
    let Ok(dir) = std::fs::read_dir(jobs_dir(work)) else {
        return;
    };
    let mut all: Vec<(std::time::SystemTime, PathBuf)> = dir
        .filter_map(|e| {
            let e = e.ok()?;
            let path = e.path();
            (path.extension()? == "jsonl").then_some(())?;
            Some((e.metadata().ok()?.modified().ok()?, path))
        })
        .collect();
    all.sort();
    let over = all.len().saturating_sub(KEPT);
    for (_, path) in all.into_iter().take(over) {
        // Only one that is finished: an unfinished one is still needed to tidy up.
        if lines(&path).iter().any(|l| l["k"] == "end") {
            let _ = std::fs::remove_file(path);
        }
    }
}

/// What a job did, for its last event.
#[derive(Debug, Default)]
pub struct Report {
    /// How many things were moved, copied, linked, made or renamed.
    pub done: u32,
    /// The names of those that got a number because theirs was taken.
    pub kept_both: Vec<String>,
    /// What could not be done, and why.
    pub failed: Vec<(String, String)>,
    /// He stopped it.
    pub stopped: bool,
    /// The last thing that was made, for the answer of a single renaming or new folder.
    pub last: Option<PathBuf>,
    /// How many things went into the bin in a way that only he can bring back from there.
    pub by_hand: u32,
    /// How many things went into the bin and can be taken back from here.
    pub binned: u32,
}

/// One job under way: its diary, and what it did so far.
pub struct Run<'a> {
    work: &'a Work,
    id: String,
    diary: PathBuf,
    stop: &'a AtomicBool,
    tick: &'a mut dyn FnMut(&str, u64),
    parts: u32,
    /// While a folder is moved between volumes: every file of it that was
    /// copied, as it was then, and every folder that was gone through.
    copied: Option<Copied>,
    /// Where they are wanted: every file whose copy was read back, its size and its sum.
    pub sums: Option<Vec<(PathBuf, u64, String)>>,
    /// What it did so far.
    pub report: Report,
    /// What was there when it was carried on.
    before: Before,
    /// It is filling a folder that was begun before.
    onward: bool,
}

#[derive(Default)]
struct Copied {
    files: Vec<(PathBuf, u64, i64)>,
    dirs: Vec<PathBuf>,
}

impl<'a> Run<'a> {
    /// Begins a job and its diary. `tick` hears the name of the file being
    /// written and how many bytes more are done.
    pub fn begin(
        work: &'a Work,
        id: &str,
        what: &str,
        stop: &'a AtomicBool,
        tick: &'a mut dyn FnMut(&str, u64),
    ) -> Result<Self, Fault> {
        let no = |_| "The program's own folder cannot be written".to_string();
        std::fs::create_dir_all(jobs_dir(work)).map_err(no)?;
        prune(work);
        let diary = diary_file(work, id);
        std::fs::File::create_new(&diary).map_err(no)?;
        add_line(&diary, &json!({"k": "begin", "what": what})).map_err(no)?;
        Ok(Run::again(work, id, stop, tick))
    }

    /// Goes on with a job that was begun and not ended.
    pub(crate) fn again(
        work: &'a Work,
        id: &str,
        stop: &'a AtomicBool,
        tick: &'a mut dyn FnMut(&str, u64),
    ) -> Self {
        Run {
            work,
            id: id.into(),
            diary: diary_file(work, id),
            stop,
            tick,
            parts: 0,
            copied: None,
            sums: None,
            report: Report::default(),
            before: Before::default(),
            onward: false,
        }
    }

    /// Takes up what [`carry`] wrote into its diary.
    pub(crate) fn take_up(&mut self) {
        for line in lines(&self.diary) {
            let (Some(from), Some(to)) = (line["from"].as_str(), line["p"].as_str()) else {
                continue;
            };
            if line["k"] == "dir" {
                self.before.dirs.insert(from.into(), to.into());
            } else if let ("made", Some(size), Some(at), Some(sum)) = (
                line["k"].as_str().unwrap_or_default(),
                line["size"].as_u64(),
                line["at"].as_i64(),
                line["sum"].as_str(),
            ) {
                let made = (to.into(), size, at, sum.to_string());
                self.before.made.insert(from.into(), made);
            }
        }
    }

    /// The copy of this file that an earlier try made in `dir`, if the source is as it was then and the copy, read
    /// once more, still is what it was.
    fn arrived(&mut self, src: &Path, seen: &Seen, dir: &Path) -> Result<Option<PathBuf>, Halt> {
        let Some((to, size, at, sum)) = self.before.made.get(&text(src)).cloned() else {
            return Ok(None);
        };
        let disk = self.work.disk.clone();
        if (size, at) != (seen.size, seen.at)
            || to.parent() != Some(dir)
            || !disk.seen(&to).is_ok_and(|s| !s.dir && !s.link && !s.away && s.size == size)
        {
            return Ok(None);
        }
        let (mut hash, mut read) = (Sha256::new(), 0u64);
        loop {
            if self.stop.load(Ordering::Relaxed) {
                return Err(Halt::Stopped);
            }
            let bytes = disk.read(&to, read, CHUNK)?;
            if bytes.is_empty() {
                break;
            }
            hash.update(&bytes);
            read += bytes.len() as u64;
        }
        if read != size || hex(&hash.finalize()) != sum {
            return Ok(None);
        }
        if let Some(sums) = &mut self.sums {
            sums.push((src.to_path_buf(), size, sum));
        }
        (self.tick)(&seen.name, size);
        Ok(Some(to))
    }

    /// The folder to fill: the one an earlier try began, or a new one.
    fn dir_for(&mut self, src: &Path, dest: &Path, name: &str, exact: bool) -> Result<(PathBuf, bool), Halt> {
        let begun = self.before.dirs.get(&text(src)).cloned().filter(|to| {
            to.parent() == Some(dest) && self.work.disk.seen(to).is_ok_and(|s| s.dir && !s.link)
        });
        self.onward = begun.is_some();
        let (to, both) = match begun {
            Some(to) => (to, false),
            None => self.claim(dest, name, true, exact)?,
        };
        if let Err(halt) = self.note(json!({"k": "dir", "from": text(src), "p": text(&to)})) {
            // Only while it is empty.
            let _ = self.work.hands.remove_dir(&to);
            return Err(halt);
        }
        Ok((to, both))
    }

    /// Ends the job: its diary is closed, and it can be taken back from now on.
    pub fn end(self) -> Report {
        let state = if self.report.stopped {
            "stopped"
        } else {
            "done"
        };
        let _ = add_line(&self.diary, &json!({"k": "end", "state": state, "left": self.report.failed.len()}));
        self.report
    }

    fn note(&self, line: Value) -> Result<(), Halt> {
        add_line(&self.diary, &line).map_err(|_| Halt::from("The step could not be written down"))
    }

    fn did(&mut self, how: &str, from: &Path, to: &Path) -> Result<(), Halt> {
        let stamp = stamp(&*self.work.disk, to);
        self.note(
            json!({"k": "did", "how": how, "from": text(from), "to": text(to), "stamp": stamp}),
        )?;
        self.report.done += 1;
        self.report.last = Some(to.to_path_buf());
        if let Some(shell) = &self.work.shell {
            if how == "copy" {
                // The first one is as it was, and may be another device's.
                shell.changed(&[to.to_path_buf()]);
            } else {
                shell.changed(&[from.to_path_buf(), to.to_path_buf()]);
            }
        }
        Ok(())
    }

    fn both(&mut self, both: bool, to: &Path) {
        if both && let Some(name) = to.file_name() {
            self.report
                .kept_both
                .push(name.to_string_lossy().into_owned());
        }
    }

    /// Does one thing: `src` into the folder `dest`, under `name` or its own.
    /// `exact`: a taken name is a failure instead of getting a number.
    /// What could not be done is in the report; `true` when it was done.
    pub fn one(
        &mut self,
        src: &Path,
        dest: &Path,
        how: How,
        name: Option<&str>,
        exact: bool,
    ) -> bool {
        if self.report.stopped || self.stop.load(Ordering::Relaxed) {
            self.report.stopped = true;
            return false;
        }
        match self.try_one(src, dest, how, name, exact) {
            Ok(()) => true,
            Err(Halt::Stopped) => {
                self.report.stopped = true;
                false
            }
            Err(Halt::Why(_)) if self.stop.load(Ordering::Relaxed) => {
                self.report.stopped = true;
                false
            }
            Err(Halt::Why(why)) => {
                self.report.failed.push((text(src), why));
                false
            }
        }
    }

    /// Puts one thing into the system's bin. Never removes for good: where
    /// there is no bin, or the bin would not take it, it stays and the report
    /// says why. `true` when it went.
    pub fn bin(&mut self, path: &Path) -> bool {
        let went = self.try_bin(path);
        if let Err(Halt::Why(why)) = &went {
            self.report.failed.push((text(path), why.clone()));
        }
        went.is_ok()
    }

    fn try_bin(&mut self, path: &Path) -> Result<(), Halt> {
        let Some(shell) = self.work.shell.clone() else {
            return Err("Nothing can be put in the bin here yet".into());
        };
        let disk = self.work.disk.clone();
        let seen = disk.seen(path)?;
        if seen.dir && !seen.link {
            // As with moving: the folder service takes a kept folder that is gone for one that is unplugged.
            match holds_ours(&*disk, path) {
                Some(false) => {}
                Some(true) => {
                    return Err("A folder that is kept the same on his devices, or holds one, cannot be put in the bin yet".into());
                }
                None => return Err("That folder is too big to put in the bin yet".into()),
            }
        }
        // Written down before it goes: after a cut, the diary at least names what was on its way.
        self.note(json!({"k": "binning", "p": text(path)}))?;
        let token = shell.bin(path)?;
        match &token {
            Some(_) => self.report.binned += 1,
            None => self.report.by_hand += 1,
        }
        self.note(json!({"k": "did", "how": "bin", "from": text(path), "to": token, "stamp": Value::Null}))?;
        self.report.done += 1;
        shell.changed(&[path.to_path_buf()]);
        Ok(())
    }

    /// Makes a folder `name` in `dir`. A taken name gets a number.
    pub fn new_dir(&mut self, dir: &Path, name: &str) -> bool {
        let made = self.claim(dir, name, true, false).and_then(|(to, both)| {
            self.both(both, &to);
            self.did("newdir", dir, &to)
        });
        match made {
            Ok(()) => true,
            Err(Halt::Stopped) => false,
            Err(Halt::Why(why)) => {
                self.report.failed.push((text(&dir.join(name)), why));
                false
            }
        }
    }

    fn try_one(
        &mut self,
        src: &Path,
        dest: &Path,
        how: How,
        name: Option<&str>,
        exact: bool,
    ) -> Result<(), Halt> {
        let (disk, hands) = (self.work.disk.clone(), self.work.hands.clone());
        let seen = disk.seen(src)?;
        if seen.link {
            return Err("A link is left where it is".into());
        }
        if seen.dir && dest.starts_with(src) {
            return Err("A folder cannot be put into itself".into());
        }
        let same_dir = src.parent() == Some(dest);
        let name = name.unwrap_or(&seen.name).to_string();
        // The folder service takes a kept folder that is gone for one that is
        // unplugged, until it can tell a moved one apart: such a folder stays.
        let kept = if how == How::Move && seen.dir && !(same_dir && name == seen.name) {
            holds_ours(&*disk, src)
        } else {
            Some(false)
        };
        match how {
            How::Link => {
                let Some(shell) = self.work.shell.clone() else {
                    return Err("Shortcuts cannot be made here yet".into());
                };
                let to = shell.shortcut(src, dest)?;
                self.did("link", src, &to)
            }
            How::Copy if seen.dir => {
                let (to, both) = self.dir_for(src, dest, &name, exact)?;
                let filled = self.fill_dir(src, &to, 0);
                self.both(both, &to);
                // Also when he stopped it: what is whole stays, and can be taken back.
                self.did("copy", src, &to)?;
                filled.map(|_| ())
            }
            How::Copy => {
                let (to, both) = self.copy_file(src, &seen, dest, &name, exact)?;
                self.both(both, &to);
                self.did("copy", src, &to)
            }
            How::Move if same_dir && name == seen.name => Err("It is already there".into()),
            How::Move if kept == Some(true) => Err("A folder that is kept the same on his devices, or holds one, cannot be moved or renamed yet".into()),
            How::Move if kept.is_none() => Err("That folder is too big to move or rename yet".into()),
            // Only its capitals change, on a disk that takes both for one name.
            How::Move
                if same_dir
                    && name.to_lowercase() == seen.name.to_lowercase()
                    && disk
                        .real(&dest.join(&name))
                        .is_ok_and(|to| disk.real(src).is_ok_and(|from| from == to)) =>
            {
                let to = dest.join(&name);
                hands.rename(src, &to)?;
                self.did("move", src, &to)
            }
            How::Move if hands.one_volume(src, dest) => {
                let (to, both) = if seen.dir {
                    self.free_dir(dest, &name, exact)?
                } else {
                    self.claim(dest, &name, false, exact)?
                };
                let moved = self
                    .note(json!({"k": "moving", "from": text(src), "to": text(&to)}))
                    .and_then(|()| Ok(hands.rename(src, &to)?));
                if let Err(halt) = moved {
                    if !seen.dir {
                        // The empty file that held the name.
                        let _ = hands.remove_file(&to);
                    }
                    return Err(halt);
                }
                self.both(both, &to);
                self.did("move", src, &to)
            }
            How::Move if seen.dir => {
                let (to, both) = self.dir_for(src, dest, &name, exact)?;
                self.copied = Some(Copied::default());
                let filled = self.fill_dir(src, &to, 0);
                let copied = self.copied.take().unwrap_or_default();
                self.both(both, &to);
                let whole = matches!(filled, Ok(true));
                // Written down as a move before the first original goes: from
                // then on taking back must never treat this as a mere copy.
                self.did(if whole { "move" } else { "copy" }, src, &to)?;
                filled?;
                if !whole {
                    return Err("It was copied; what could not be moved stays where it was".into());
                }
                if !self.remove_copied(&copied) {
                    return Err("It was moved, but what was new or changed in the original, or could not be removed, stays there".into());
                }
                Ok(())
            }
            How::Move => {
                let (to, both) = self.copy_file(src, &seen, dest, &name, exact)?;
                self.both(both, &to);
                let same = disk
                    .seen(src)
                    .is_ok_and(|now| now.size == seen.size && now.at == seen.at);
                self.did(if same { "move" } else { "copy" }, src, &to)?;
                if !same {
                    return Err("It was copied; the original changed meanwhile and stays".into());
                }
                hands
                    .remove_file(src)
                    .map_err(|_| Halt::from("It was copied, but the original could not be removed"))
            }
        }
    }

    /// Takes a name in `dir` by making an empty file or folder there, which
    /// only succeeds where nothing is. Says whether it had to take a number.
    fn claim(
        &mut self,
        dir: &Path,
        name: &str,
        is_dir: bool,
        exact: bool,
    ) -> Result<(PathBuf, bool), Halt> {
        let hands = self.work.hands.clone();
        for n in 1..=NUMBERS {
            let to = dir.join(if n == 1 {
                name.to_string()
            } else {
                numbered(name, n, is_dir)
            });
            let made = if is_dir {
                hands.new_dir(&to)
            } else {
                hands.new_file(&to).map(drop)
            };
            match made {
                Ok(()) => {
                    if !is_dir && let Err(halt) = self.note(json!({"k": "claim", "p": text(&to)})) {
                        let _ = hands.remove_file(&to);
                        return Err(halt);
                    }
                    return Ok((to, n > 1));
                }
                Err(e) if e.kind() == io::ErrorKind::AlreadyExists && !exact => {}
                Err(e) => return Err(e.into()),
            }
        }
        Err("Too many things of that name are there".into())
    }

    /// A name in `dir` that nothing has, for a folder that is moved there whole.
    fn free_dir(&self, dir: &Path, name: &str, exact: bool) -> Result<(PathBuf, bool), Halt> {
        for n in 1..=NUMBERS {
            let to = dir.join(if n == 1 {
                name.to_string()
            } else {
                numbered(name, n, true)
            });
            match self.work.disk.seen(&to) {
                Err(e) if e.kind() == io::ErrorKind::NotFound => return Ok((to, n > 1)),
                Ok(_) if exact => return Err("A thing of that name is already there".into()),
                Ok(_) => {}
                Err(e) => return Err(e.into()),
            }
        }
        Err("Too many things of that name are there".into())
    }

    /// Copies one file into `dir`: under a name of our own first, read back
    /// and compared, then under its name.
    fn copy_file(
        &mut self,
        src: &Path,
        seen: &Seen,
        dir: &Path,
        name: &str,
        exact: bool,
    ) -> Result<(PathBuf, bool), Halt> {
        if seen.away {
            return Err("It lies only in the cloud; fetch it first".into());
        }
        if let Some(to) = self.arrived(src, seen, dir)? {
            return Ok((to, false));
        }
        let hands = self.work.hands.clone();
        self.parts += 1;
        let part = dir.join(format!(".{}-{}.joypart", self.id, self.parts));
        self.note(json!({"k": "part", "p": text(&part)}))?;
        let sum = match self.fill(src, seen, &part) {
            Ok(sum) => sum,
            Err(halt) => {
                let _ = hands.remove_file(&part);
                return Err(halt);
            }
        };
        let (to, both) = match self.claim(dir, name, false, exact) {
            Ok(claimed) => claimed,
            Err(halt) => {
                let _ = hands.remove_file(&part);
                return Err(halt);
            }
        };
        if let Err(e) = hands.rename(&part, &to) {
            let _ = hands.remove_file(&part);
            let _ = hands.remove_file(&to);
            return Err(e.into());
        }
        // From here on the file under that name is a whole copy, however small.
        let _ = self.note(json!({"k": "made", "p": text(&to), "from": text(src), "size": seen.size, "at": seen.at, "sum": sum}));
        Ok((to, both))
    }

    /// Writes `part` from `src` and checks it: as long as the original, the
    /// original unchanged meanwhile, and the same bytes when read back.
    fn fill(&mut self, src: &Path, seen: &Seen, part: &Path) -> Result<String, Halt> {
        let disk = self.work.disk.clone();
        let mut sink = self.work.hands.new_file(part)?;
        let mut hash = Sha256::new();
        let mut at = 0u64;
        loop {
            if self.stop.load(Ordering::Relaxed) {
                return Err(Halt::Stopped);
            }
            let bytes = disk.read(src, at, CHUNK)?;
            if bytes.is_empty() {
                break;
            }
            hash.update(&bytes);
            sink.write(&bytes)?;
            at += bytes.len() as u64;
            (self.tick)(&seen.name, bytes.len() as u64);
        }
        self.work.hands.marks(src, part);
        sink.finish(seen.at)?;
        let now = disk.seen(src)?;
        if at != seen.size || now.size != seen.size || now.at != seen.at {
            return Err("It changed while it was copied".into());
        }
        let mut back = Sha256::new();
        let mut read = 0u64;
        loop {
            if self.stop.load(Ordering::Relaxed) {
                return Err(Halt::Stopped);
            }
            let bytes = disk.read(part, read, CHUNK)?;
            if bytes.is_empty() {
                break;
            }
            back.update(&bytes);
            read += bytes.len() as u64;
        }
        let sum = back.finalize();
        if read != at || sum != hash.finalize() {
            return Err("The copy did not come out the same".into());
        }
        let sum = hex(&sum);
        if let Some(sums) = &mut self.sums {
            sums.push((src.to_path_buf(), read, sum.clone()));
        }
        Ok(sum)
    }

    /// Copies what is in `src` into the new folder `to`. `true`: all of it.
    /// What could not be copied is in the report and does not end the rest.
    fn fill_dir(&mut self, src: &Path, to: &Path, depth: usize) -> Result<bool, Halt> {
        if depth > DEPTH {
            self.report
                .failed
                .push((text(src), "That lies too deep".into()));
            return Ok(false);
        }
        let (disk, hands) = (self.work.disk.clone(), self.work.hands.clone());
        let mut list = Vec::new();
        let left_out = disk.each(src, &mut |seen| {
            list.push(seen);
            true
        })?;
        if let Some(copied) = &mut self.copied {
            copied.dirs.push(src.to_path_buf());
        }
        list.sort_by(|a, b| a.name.cmp(&b.name));
        let mut whole = left_out == 0;
        for seen in list {
            if self.stop.load(Ordering::Relaxed) {
                return Err(Halt::Stopped);
            }
            if places::ours(&seen.name) {
                // The program's own: never touched, so the folder is not all of it.
                whole = false;
                continue;
            }
            let from = src.join(&seen.name);
            let into = to.join(&seen.name);
            let done = if seen.link {
                Err("A link is left where it is".into())
            } else if seen.dir {
                match hands.new_dir(&into) {
                    Ok(()) => self.fill_dir(&from, &into, depth + 1),
                    // Begun before. Nothing in it is replaced: a name that is taken there is a failure.
                    Err(e)
                        if self.onward
                            && e.kind() == io::ErrorKind::AlreadyExists
                            && disk.seen(&into).is_ok_and(|s| s.dir && !s.link) =>
                    {
                        self.fill_dir(&from, &into, depth + 1)
                    }
                    Err(e) => Err(e.into()),
                }
            } else {
                let made = self.copy_file(&from, &seen, to, &seen.name, true);
                if let (Ok(_), Some(copied)) = (&made, &mut self.copied) {
                    copied.files.push((from.clone(), seen.size, seen.at));
                }
                made.map(|_| true)
            };
            match done {
                Ok(all) => whole &= all,
                Err(Halt::Stopped) => return Err(Halt::Stopped),
                Err(Halt::Why(_)) if self.stop.load(Ordering::Relaxed) => {
                    return Err(Halt::Stopped);
                }
                Err(Halt::Why(why)) => {
                    whole = false;
                    self.report.failed.push((text(&from), why));
                }
            }
        }
        Ok(whole)
    }

    /// Removes the original of a folder that was copied whole: only the very
    /// files that were copied, each looked at again right before and only
    /// while it is as it was when its copy was made; then the folders, deepest
    /// first, and only those that are empty by then. Whatever is new or
    /// changed stays, with every folder above it. `true`: all of it went.
    fn remove_copied(&self, copied: &Copied) -> bool {
        let (disk, hands) = (&*self.work.disk, &*self.work.hands);
        let mut all = true;
        for (path, size, at) in &copied.files {
            let same = disk
                .seen(path)
                .is_ok_and(|now| !now.dir && !now.link && now.size == *size && now.at == *at);
            all &= same && hands.remove_file(path).is_ok();
        }
        // Gone through from the top down, so the deepest come last.
        for dir in copied.dirs.iter().rev() {
            all &= hands.remove_dir(dir).is_ok();
        }
        all
    }
}

/// Whether a folder is one that is kept the same on his devices, or holds
/// one: such a folder has the program's own folder in it. `None`: too big to tell.
pub fn holds_ours(disk: &dyn Disk, dir: &Path) -> Option<bool> {
    fn walk(disk: &dyn Disk, dir: &Path, depth: usize, looked: &mut u64) -> Option<bool> {
        let mut list = Vec::new();
        let _ = disk.each(dir, &mut |seen| {
            list.push(seen);
            true
        });
        for seen in &list {
            *looked += 1;
            if *looked > WEIGH || depth > DEPTH {
                return None;
            }
            if seen.dir && places::ours(&seen.name) {
                return Some(true);
            }
        }
        for seen in list {
            if seen.dir && !seen.link && walk(disk, &dir.join(&seen.name), depth + 1, looked)? {
                return Some(true);
            }
        }
        Some(false)
    }
    walk(disk, dir, 0, &mut 0)
}

/// Takes a finished job back, once. A moved thing goes back where it was, a
/// copy or shortcut we made goes into the system's bin, a new folder is
/// removed while it is empty. Whatever he changed since, and whatever cannot
/// go back because its old name is taken, stays and is named.
pub fn undo(work: &Work, id: &str) -> Result<Value, Fault> {
    let gone = || "That cannot be taken back any more".to_string();
    if !is_id(id) {
        return Err(gone());
    }
    let file = diary_file(work, id);
    let all = lines(&file);
    if all.first().is_none_or(|l| l["what"] == "undo") {
        return Err(gone());
    }
    if !all.iter().any(|l| l["k"] == "end") {
        return Err("That is still under way".into());
    }
    if all.iter().any(|l| l["k"] == "undone") {
        return Err("That was already taken back".into());
    }
    if all.iter().any(|l| l["k"] == "on") {
        return Err(gone());
    }
    add_line(&file, &json!({"k": "undone"})).map_err(|_| gone())?;
    let stop = AtomicBool::new(false);
    let mut quiet = |_: &str, _: u64| {};
    let mut run = Run::begin(work, &fresh_id(), "undo", &stop, &mut quiet)?;
    let (mut back, mut stayed) = (0u32, Vec::new());
    let mut seen = HashSet::new();
    for line in all.iter().rev().filter(|l| l["k"] == "did") {
        // Of a thing that was carried on, the last word counts.
        if line["how"] != "bin" && !seen.insert(line["to"].as_str().unwrap_or_default()) {
            continue;
        }
        let from = PathBuf::from(line["from"].as_str().unwrap_or_default());
        let to = PathBuf::from(line["to"].as_str().unwrap_or_default());
        if line["how"] == "bin" {
            // Out of the bin again: that very thing, to where it lay, never over what is there now.
            let went = line["to"].as_str().is_some_and(|token| {
                work.shell
                    .as_ref()
                    .is_some_and(|s| s.unbin(token, &from).is_ok())
            });
            if went {
                back += 1;
                if let Some(shell) = &work.shell {
                    shell.changed(&[from]);
                }
            } else if let Some(name) = from.file_name() {
                stayed.push(name.to_string_lossy().into_owned());
            }
            continue;
        }
        let same = !line["stamp"].is_null() && stamp(&*work.disk, &to) == line["stamp"];
        let went = same
            && match line["how"].as_str().unwrap_or_default() {
                "copy" | "link" => work.shell.as_ref().is_some_and(|s| s.bin(&to).is_ok()),
                "newdir" => work.hands.remove_dir(&to).is_ok(),
                "move" => from
                    .parent()
                    .zip(from.file_name().and_then(|n| n.to_str()))
                    .is_some_and(|(up, name)| {
                        work.disk.seen(up).is_ok_and(|s| s.dir)
                            && run.one(&to, up, How::Move, Some(name), true)
                    }),
                _ => false,
            };
        if went {
            back += 1;
            if let Some(shell) = &work.shell {
                shell.changed(&[to]);
            }
        } else if let Some(name) = to.file_name() {
            stayed.push(name.to_string_lossy().into_owned());
        }
    }
    run.end();
    Ok(json!({"back": back, "stayed": stayed}))
}

/// After a start: every job that was cut is tidied. Half files of ours go,
/// names we held and never filled are freed, a move that had happened is
/// written down so it can still be taken back. Says how many jobs were cut.
pub fn recover(work: &Work) -> u32 {
    let Ok(dir) = std::fs::read_dir(jobs_dir(work)) else {
        return 0;
    };
    let mut cut = 0;
    for file in dir.filter_map(|e| Some(e.ok()?.path())) {
        let all = lines(&file);
        if all.is_empty() || all.iter().any(|l| l["k"] == "end") {
            continue;
        }
        cut += 1;
        let gone = |p: &Path| {
            work.disk
                .seen(p)
                .is_err_and(|e| e.kind() == io::ErrorKind::NotFound)
        };
        let mut did: HashSet<String> = all
            .iter()
            .filter_map(|l| match l["k"].as_str()? {
                "did" => l["to"].as_str(),
                "made" => l["p"].as_str(),
                _ => None,
            })
            .map(String::from)
            .collect();
        for line in &all {
            let path = |key: &str| PathBuf::from(line[key].as_str().unwrap_or_default());
            match line["k"].as_str().unwrap_or_default() {
                // A half file of ours. Its name is ours alone.
                "part" => {
                    let _ = work.hands.remove_file(&path("p"));
                }
                // The renaming had happened, only its note was cut.
                "moving" => {
                    let (from, to) = (path("from"), path("to"));
                    if !did.contains(&text(&to)) && gone(&from) && !gone(&to) {
                        let stamp = stamp(&*work.disk, &to);
                        let note = json!({"k": "did", "how": "move", "from": text(&from), "to": text(&to), "stamp": stamp});
                        if add_line(&file, &note).is_ok() {
                            did.insert(text(&to));
                        }
                    }
                }
                _ => {}
            }
        }
        for line in all.iter().filter(|l| l["k"] == "claim") {
            let held = PathBuf::from(line["p"].as_str().unwrap_or_default());
            // The empty file that held a name which was never filled.
            if !did.contains(&text(&held))
                && work
                    .disk
                    .seen(&held)
                    .is_ok_and(|s| !s.dir && !s.link && s.size == 0)
            {
                let _ = work.hands.remove_file(&held);
            }
        }
        // A folder that was being filled can be taken back as it is now, like one that he stopped.
        for (n, line) in all.iter().enumerate().filter(|(_, l)| l["k"] == "dir") {
            let to = PathBuf::from(line["p"].as_str().unwrap_or_default());
            let told = all[n..].iter().any(|l| l["k"] == "did" && l["to"] == line["p"]);
            if !told && work.disk.seen(&to).is_ok_and(|s| s.dir && !s.link) {
                let stamp = stamp(&*work.disk, &to);
                let _ = add_line(
                    &file,
                    &json!({"k": "did", "how": "copy", "from": line["from"], "to": line["p"], "stamp": stamp}),
                );
            }
        }
        let _ = add_line(&file, &json!({"k": "end", "state": "stopped", "cut": true}));
    }
    cut
}
