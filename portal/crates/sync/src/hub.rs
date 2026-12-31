//! The live service: one per app. It runs the folders, talks to the other devices, and tells the screens what to show.
//!
//! The app gives it a [`Line`] for every device that is connected, and the paths that the system reports as changed. Everything
//! else happens in here, in threads of its own; no call waits for the network.
use crate::core::*;
use crate::diary::{Sitting, Step, Trace, What};
use crate::disk::*;
use crate::engine::*;
use crate::sys::{self, Kind};
use crate::watch::Watch;
use crate::zoom::{self, OnDisk, Pipe};
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, BTreeSet, HashMap, HashSet};
use std::fs::{self, File};
use std::hash::{BuildHasher, Hasher};
use std::io;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU8, AtomicUsize, AtomicU32, AtomicU64, Ordering::Relaxed};
use std::sync::mpsc::{Receiver, RecvTimeoutError, Sender, SyncSender, channel};
use std::sync::{Arc, Condvar, Mutex, MutexGuard};
use std::thread;
use std::time::{Duration, Instant};

/// Which folder, the same number on all devices.
pub type Fid = [u8; 16];
type Sum = [u8; 16];

/// The connection to one device. Both senders carry whole frames of at most [`FRAME`] bytes, each sender in order.
pub struct Line {
    /// For small urgent things: Portal's Talk lane.
    pub quick: SyncSender<Vec<u8>>,
    /// For contents: Portal's Files lane.
    pub bulk: SyncSender<Vec<u8>>,
    /// Everything that comes from there. When its other end is dropped, the device counts as gone.
    pub from: Receiver<Vec<u8>>,
}
/// The longest frame.
pub const FRAME: usize = 60_000;
/// Of what is said on the line. Whoever changes a message counts it up: two different ones do not talk to each other, and say so.
const VERSION: u16 = 3;
/// The list of folders begins with this. The last sign is its version; the very first had none.
const FOLDERS: &[u8] = b"joy-portal folders3";
/// And that of the first versions.
const FOLDERS2: &[u8] = b"joy-portal folders2";
/// A folder as those remembered it.
#[derive(Deserialize)]
struct Setup2 { id: Fid, name: String, path: PathBuf, mode: Mode, with: BTreeSet<u64>, heard_of: BTreeSet<u64>, without: BTreeSet<u64>, paused: bool, skip: Vec<String> }
const SMALL: u64 = 48_000;
/// So much of a drive is never filled.
const ROOM: u64 = 32 << 20;
/// While there is too little room, it is looked at again after this long.
/// From so many damaged files on a person is asked.
const DAMAGED: usize = 50;
const ROOM_AGAIN: Duration = Duration::from_secs(15);
/// More conversations about large files than any number of healthy devices would hold at once.
const MANY: usize = 64;
const WINDOW: i64 = 4 << 20;

/// What a folder is for. The person chooses it once.
#[derive(Clone, Copy, PartialEq, Eq, Debug, Serialize, Deserialize)]
pub enum Mode {
    /// The same everywhere, changes go both ways.
    Same,
    /// This device gives: the others keep a safe copy, also of what is deleted here.
    Give,
    /// This device keeps a safe copy of what another gives.
    Keep,
}
/// A folder on this device, as it is remembered.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Setup {
    /// Its number.
    pub id: Fid,
    /// Its name for people.
    pub name: String,
    /// Where it lies here.
    pub path: PathBuf,
    /// What it is for.
    pub mode: Mode,
    /// The devices it is shared with.
    pub with: BTreeSet<u64>,
    /// Devices that the others share it with. They join in as soon as they are connected here.
    pub heard_of: BTreeSet<u64>,
    /// Devices the person took out again.
    pub without: BTreeSet<u64>,
    /// Stopped by the person.
    pub paused: bool,
    /// What is left out on this device, see [`Skip`].
    pub skip: Vec<String>,
    /// This device only receives, although the others share among themselves: what is done here goes to nobody, and what is deleted there
    /// stays here. Only with [`Mode::Same`]; see [`Hub::accept_as`] and [`Hub::set_mode`].
    pub receives: bool,
    /// Which devices of this folder said that they only receive, or do not any more, and when; also this one.
    pub kinds: BTreeMap<u64, (i64, bool)>,
}
impl Setup {
    /// Whether this device keeps what is deleted elsewhere, and passes nothing on.
    pub fn keeps(&self) -> bool { self.mode == Mode::Keep || self.receives }
    /// Whether that device only receives, as far as is known here.
    pub fn receives(&self, device: u64) -> bool { match self.mode { Mode::Give => true, Mode::Keep => false, Mode::Same => self.kinds.get(&device).is_some_and(|k| k.1) } }
    fn say(&mut self, me: u64, yes: bool) { self.receives = yes; let t = self.kinds.get(&me).map_or(0, |k| k.0); self.kinds.insert(me, (now().max(t.saturating_add(1)), yes)); }
    /// What another device says about who only receives. The newest word counts, and what a device says about itself in any case.
    fn hear_kinds(&mut self, me: u64, from: u64, said: &BTreeMap<u64, (i64, bool)>) {
        for (d, k) in said.iter().take(200) {
            let old = self.kinds.get(d).copied();
            if *d == me { if k.1 != self.receives && old.is_none_or(|o| o.0 <= k.0) { self.kinds.insert(me, (k.0.saturating_add(1), self.receives)); } continue; }
            if (*d == from || old.is_none_or(|o| o.0 < k.0)) && old != Some(*k) { self.kinds.insert(*d, *k); }
        }
    }
}
/// Ready sets of things to leave out: a name for people, and the patterns.
pub const READY: &[(&str, &[&str])] = &[
    ("Obsidian's open windows and tabs", &[".obsidian/workspace*.json", ".trash"]),
    ("Files that programs only need for a while", &["*.tmp", "*.temp", "~$*", "*.crdownload", "*.part"]),
    ("Search indexes that programs make again", &[".smart-env", "vault-index-cache*"]),
    ("Films", &["*.mp4", "*.mkv", "*.mov", "*.avi", "*.webm"]),
    ("What programmers can make again", &["node_modules", "target", "build", ".gradle", "__pycache__"]),
];
/// How busy the sync may be.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Pace {
    /// As fast as it goes, up to four large files at once.
    Full = 0,
    /// About 3 MB a second, one large file at a time: while somebody draws or watches a screen.
    Gentle,
    /// Only small files, up to 48 KB each: on mobile data.
    Small,
}
/// A folder another device wants to share.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct Offer {
    /// Its number.
    pub id: Fid,
    /// Its name.
    pub name: String,
    /// What it would be for on this device.
    pub mode: Mode,
    /// Which device offers it.
    pub from: u64,
    /// So many files; 0 also as long as they are not counted.
    pub files: u64,
    /// So many bytes.
    pub bytes: u64,
    /// The device that offers it only receives itself. Whoever takes it from there gets nothing before another device of the folder comes.
    pub receives: bool,
}
/// The one thing to say about a folder right now. The first that applies.
#[derive(Clone, Debug, PartialEq, Default)]
pub enum Now {
    /// The person stopped it.
    Paused,
    /// Its drive is not there.
    DriveAway,
    /// The drive is there, but the folder does not lie where it was: moved, renamed, or gone. See [`Hub::moved`].
    NotFound,
    /// Something is wrong; the text is for the log, not for the person.
    Trouble(String),
    /// So many files vanished at once, here or on another device. Nothing was passed on; ask the person whether that was meant, see
    /// [`State::vanished`].
    Vanished(usize),
    /// Not enough room; so many bytes are needed for the next file.
    NoRoom(u64),
    /// Looking through the folder for the first time.
    #[default]
    Looking,
    /// Working: so many files and bytes still to come. A file that has come but is not in its place yet counts half, so near the end there
    /// can be files and no bytes.
    Coming {
        /// Files.
        files: usize,
        /// Bytes.
        bytes: u64,
    },
    /// So many files here are not taken in, or could not be put in their place: see [`State::stuck`], which says why. Links and the
    /// working files of programs do not count.
    Held(usize),
    /// Nothing more to get here; the other devices are still getting theirs.
    Giving,
    /// Nothing to do, or nobody to begin with, because no other device is connected that keeps the folder and is not paused.
    Alone,
    /// Everything is the same on all connected devices.
    Same,
}
/// One other device of a folder.
#[derive(Clone, Debug, PartialEq)]
pub struct With {
    /// Which.
    pub device: u64,
    /// Its name.
    pub name: String,
    /// Connected at the moment.
    pub here: bool,
    /// It keeps this folder too. If not, its person has not said yes to the offer yet, or has stopped keeping it. Only known while it is
    /// connected.
    pub joined: bool,
    /// It has everything that lies here: this device could be wiped without loss. Never true while this device does not know for sure
    /// what lies here, while anything in [`State::stuck`] or [`State::apart`] is only here, or while the other one misses anything.
    pub has_all: bool,
    /// Files and bytes it still lacks, as it last said; nothing if that is not known.
    pub lacks: Option<(u64, u64)>,
    /// It has not enough room: so many bytes are needed for its next file. 0 if it has.
    pub short: u64,
    /// So many files that device leaves out because its person said so. `has_all` does not count them.
    pub left_out: u64,
    /// It is connected, but the person paused the folder there, or its drive is not there: what it has is not known at the moment, and
    /// nothing goes on with it.
    pub resting: bool,
    /// When it last had everything, in billionths of a second since 1970; 0 if never since the start.
    pub last: i64,
    /// It only receives: what is deleted here stays there, and what is done there does not come here.
    pub receives: bool,
}
/// Two versions of one file that a person should look at.
#[derive(Clone, Debug, PartialEq)]
pub struct Double {
    /// The one with the plain name.
    pub main: String,
    /// The one lying beside it.
    pub other: String,
    /// Which device the other one comes from.
    pub from: String,
    /// Times of the two, in billionths of a second since 1970.
    pub times: (i64, i64),
    /// Lengths of the two.
    pub sizes: (u64, u64),
    /// Fingerprints of the two: which versions the person was shown.
    pub hashes: (Hash, Hash),
}
/// Many files vanished at once on one device, and a person has to say whether that was meant.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct Vanished {
    /// On which device.
    pub device: u64,
    /// So many files, the damaged ones too.
    pub files: usize,
    /// So many of them did not vanish, but were damaged: a program wrote something into them that their names do not promise.
    pub damaged: usize,
    /// So many more were damaged within the ten minutes before, one by one or a few at a time, and are everywhere already. This question is
    /// not about them: undoing their entry in the list of what happened brings them back, see [`Hub::put_back`].
    pub earlier: usize,
    /// So many bytes together.
    pub bytes: u64,
    /// The first 200 of them. For all of them there is [`Hub::gone`].
    pub names: Vec<String>,
    /// When it was noticed, in billionths of a second since 1970.
    pub when: i64,
    /// Fingerprint of all their names, so that a yes counts for these very files and no others.
    pub what: [u8; 16],
}
/// One of the files of such a question.
#[derive(Clone, Debug, PartialEq)]
pub struct Gone {
    /// Where it lay.
    pub path: String,
    /// Its length.
    pub size: u64,
    /// Its time, in billionths of a second since 1970.
    pub time: i64,
    /// Where the same contents lie on this device, to show them; nothing if they are not here.
    pub here: Option<String>,
    /// It did not vanish: what lies there now is damaged.
    pub damaged: bool,
}
/// A file that is not taken in at the moment.
#[derive(Clone, Debug, PartialEq)]
pub struct Stuck {
    /// Which.
    pub path: String,
    /// Why.
    pub why: Reason,
}
/// Why a file is not taken in, or not put in its place.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Reason {
    /// A program is still writing it or holds on to it. It will come by itself.
    Busy,
    /// It suddenly holds nothing but zeros, so it is probably damaged. The person can have the good version back: [`Hub::repair`].
    Zeros,
    /// It is a link to another place, has a name that cannot be read, or is a folder that cannot be looked into: it is not kept, so it
    /// is not safe anywhere else.
    Link,
    /// Another file here has the same name but for capitals. Not every device can keep both, so this one is not kept until it gets
    /// another name.
    Capitals,
    /// Its name looks like that of a working file that a program needs only for a while (`.tmp`, `.part`), or it is the hidden `.git` of a
    /// programmer: it is not kept, so it is not safe anywhere else. Under another name it would be.
    Working,
    /// Its contents have come from another device, but it cannot be put in its place: a program holds on to the old one, something that
    /// is not kept stands in the way, or this disk cannot write its name. It is tried again.
    NoPlace,
}
/// Puts back a choice between two versions, see [`Hub::undo`].
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Undo { n: u64, by: u64 }
/// What was found in a folder that is not kept yet.
#[derive(Clone, Copy, Debug, PartialEq, Default)]
pub struct Found {
    /// Files in it.
    pub files: u64,
    /// Bytes in it.
    pub bytes: u64,
    /// Free bytes on its drive.
    pub room: u64,
}
/// How much of an offered folder seems to be here already, by names and lengths.
#[derive(Clone, Copy, Debug, PartialEq, Default)]
pub struct Already {
    /// So many files are here.
    pub here: u64,
    /// Of so many.
    pub files: u64,
    /// So many bytes would have to come.
    pub bytes: u64,
    /// Free bytes on the drive.
    pub room: u64,
}
/// Something on its way.
#[derive(Clone, Debug, PartialEq)]
pub struct Moving {
    /// Which file.
    pub path: String,
    /// So many bytes of it stand.
    pub done: u64,
    /// Of so many.
    pub size: u64,
}
/// Everything a screen shows about one folder.
#[derive(Clone, Debug, PartialEq, Default)]
pub struct State {
    /// The one thing to say.
    pub now: Now,
    /// Files in it.
    pub files: u64,
    /// Bytes in it.
    pub bytes: u64,
    /// Grows whenever something is added to the list of what happened, see [`Hub::diary`]. Then it is time to ask for it again.
    pub happened: u64,
    /// The other devices.
    pub with: Vec<With>,
    /// Files with two versions.
    pub doubles: Vec<Double>,
    /// What is on its way.
    pub moving: Vec<Moving>,
    /// Files that are not taken in at the moment, and why.
    pub stuck: Vec<Stuck>,
    /// Questions that a person has to answer with [`Hub::allow`], from this device and from others that are connected.
    pub vanished: Vec<Vanished>,
    /// So many files lie here in what this device leaves out, and no other device is known to have them. Nobody keeps them safe.
    pub apart: u64,
    /// This device only receives, or keeps a safe copy: nothing that is done here goes to anybody.
    pub receives: bool,
    /// And so many files lie here that the others do not have: they were deleted there, or made here. If this device takes part like the
    /// others again, these go to all of them, see [`Hub::set_mode`]. 0 where [`receives`](Self::receives) is false.
    pub extra: u64,
    /// These could not be brought back, or never came, because no device has their contents any more: the person said "keep them", but
    /// everywhere else they were left out, for example. The last 200 since the start, without those that lie here again. Then as many that
    /// should become again what they were, see [`Hub::put_back`], and cannot: these stay as they are, and are named until they are changed.
    pub lost: Vec<String>,
}
/// What the app is told.
#[derive(Clone, Debug, PartialEq)]
pub enum Event {
    /// Something about this folder changed: ask [`Hub::state`].
    Changed(Fid),
    /// Another device offers a folder. It comes again for the same folder and device when there is something new about it, such as how many
    /// files are in it: right after the folder was chosen there, nobody has counted them yet.
    Offered(Offer),
    /// This device has another version of the app, so nothing can go on with it until one of the two is updated: this one if `newer`, the
    /// other one if not. Comes with each try to connect.
    OtherVersion {
        /// Which.
        device: u64,
        /// It has the newer one.
        newer: bool,
    },
}
/// Something in history.
#[derive(Clone, Debug, PartialEq)]
pub struct Old {
    /// Its number, for bringing it back.
    pub n: u64,
    /// What it was.
    pub past: Past,
}

/// One entry in the list of what happened: what one device did in one sitting. A sitting ends when nothing came for two minutes, or
/// after an hour.
#[derive(Clone, Debug, Default, PartialEq)]
pub struct Happened {
    /// Its number, on this device only.
    pub n: u64,
    /// Where it was done. 0 if that is not known, or if nobody did it: a file only made room for another one.
    pub device: u64,
    /// The first and the last moment, in billionths of a second since 1970. Where it was done that is the time itself, on the other devices
    /// the time when it came.
    pub time: (i64, i64),
    /// New files.
    pub made: usize,
    /// Files with other contents, each counted once, however often it was saved.
    pub changed: usize,
    /// Files with only another name or place.
    pub renamed: usize,
    /// Deleted files.
    pub deleted: usize,
    /// Bytes in all of them together.
    pub bytes: u64,
    /// The 200 that were touched last, the last one first, and what was done to each.
    pub names: Vec<(String, What)>,
    /// It may still go on.
    pub growing: bool,
    /// So many of them still are as this left them, and can be put back.
    pub back: usize,
    /// It undoes the entry with this number, or 0. Known only on the device where it was put back.
    pub undoes: u64,
    /// So many of its files were put back since.
    pub undone: usize,
    /// So many were changed since in another way: these stay as they are when the rest is put back.
    pub since: usize,
}
/// What this program itself took away or renamed in one folder on this device, for other programs here that keep copies of its files.
/// Paths are relative to `root`, with `/`, as the files lay on this disk.
#[derive(Clone, Debug, Default, PartialEq)]
pub struct Traces {
    /// Where the folder lies.
    pub root: PathBuf,
    /// Until this moment it is all of that, in billionths of a second since 1970.
    pub until: i64,
    /// What was done in the last half year, the oldest first, and when it was written down: soon after it was done.
    pub done: Vec<(i64, Trace)>,
    /// These were taken away, or are missing, and come back to the same place: nobody deleted them.
    pub coming: Vec<String>,
}
/// The answer to [`Hub::put_back`].
#[derive(Clone, Debug, Default, PartialEq)]
pub struct PutBack {
    /// So many files become again what they were.
    pub back: usize,
    /// So many stay as they are, because they were changed since.
    pub since: usize,
    /// Names of the first 200 of those.
    pub names_since: Vec<String>,
    /// So many of `back` have to come from another device first, because their old contents are not here.
    pub coming: usize,
    /// Names of the first 200 of those.
    pub names_coming: Vec<String>,
}
/// One file of such an entry.
#[derive(Clone, Debug, PartialEq)]
pub struct Did {
    /// Where it lies, or lay when it was deleted.
    pub path: String,
    /// Its name before, if it was another one.
    pub was: Option<String>,
    /// What was done.
    pub what: What,
    /// Bytes in it.
    pub size: u64,
    /// It still is as this left it, so it can be put back.
    pub back: bool,
    /// The number of its version before in the history here, for [`Hub::old_file`]. Nothing if there was none, or if it is not here.
    pub old: Option<u64>,
    /// The number of its version after in the history here, if that does not lie there any more.
    pub new: Option<u64>,
}

// ---------- the wire ----------
#[derive(Serialize, Deserialize)]
enum Msg {
    /// `room`: free bytes where the app of the sender lives.
    Hello { version: u16, room: u64, names: Names, folders: Vec<(Offer, BTreeSet<u64>, BTreeMap<u64, (i64, bool)>)> },
    /// What changed, small contents along with it, and with the last part the sum of all the sender knows.
    Know { f: Fid, recs: Vec<(Id, Rec)>, small: Vec<Vec<u8>>, sum: Option<Sum>, answer: bool },
    /// 256 sums, one for each first byte of an id. `knows` is false as long as the sender itself has heard from nobody who knows the folder.
    Sums { f: Fid, sums: Vec<Sum>, knows: bool },
    /// The sum of each record in the parts that differ.
    Lists { f: Fid, lists: Vec<(u8, Vec<(Id, Sum)>)> },
    Ask { f: Fid, ids: Vec<Id> },
    GetSmall { f: Fid, want: Vec<Hash> },
    /// `lack` it does not have; `later` it cannot get at now.
    Small { f: Fid, got: Vec<Vec<u8>>, lack: Vec<Hash>, later: Vec<Hash> },
    Get { f: Fid, hash: Hash, chan: u32 },
    Lack { f: Fid, hash: Hash },
    /// All that the sender knows is also on its disk, except for `waits` files; the highest number if it cannot say. `told` is the sum it
    /// last heard from the one it tells this. `rests`: it is paused, or its drive is away.
    Done { f: Fid, sum: Sum, told: Sum, waits: u64, left_out: u64, bytes: u64, short: u64, rests: bool },
    /// So many files vanished at once on the sender's disk; 0 files if that is settled.
    Vanished { f: Fid, v: Vanished },
    /// The answer to it, for the very files the person was shown: these are to be kept, all others go. Nothing: all are kept.
    Allow { f: Fid, when: i64, what: Sum, keep: Option<Vec<Sum>> },
    /// What is in the folder you offer?
    Peek { f: Fid },
    /// For every file a short fingerprint of its name and length, and the length.
    Peeked { f: Fid, all: Vec<(u64, u64)> },
    /// Which files are those that vanished, after this one?
    Which { f: Fid, when: i64, what: Sum, after: Option<String>, most: usize },
    /// Path, length, time and fingerprint of each. Nothing if the question is not that one any more.
    These { f: Fid, when: i64, after: Option<String>, list: Option<Vec<Lost>> },
}
type Lost = (String, u64, i64, Hash, bool);
/// A file is named by this in the answer to a question.
fn mark(k: &str) -> Sum { blake3::hash(k.as_bytes()).as_bytes()[..16].try_into().unwrap_or_default() }
/// And all of them by this.
fn marks(c: &Core) -> Sum {
    let mut h = blake3::Hasher::new();
    for (at, e) in &c.asked.files { h.update(at.0.as_bytes()).update(&[0]).update(&at.1).update(&e.hash); if let Some(o) = c.odd.get(at) { h.update(&o.1); } }
    h.finalize().as_bytes()[..16].try_into().unwrap_or_default()
}
/// A part of the list, by place, so that the files of one folder stand together. Two of the same name always stand in the same part.
fn part(c: &Core, after: Option<&str>, most: usize) -> Vec<Lost> {
    let a = &c.asked;
    let from = after.map_or(std::ops::Bound::Unbounded, |p| std::ops::Bound::Excluded((key(p), [255; 16])));
    let (mut n, mut last) = (0, "");
    a.files.range((from, std::ops::Bound::Unbounded)).take_while(|((k, _), _)| { n += 1; let on = n <= most.clamp(1, 1000) || k == last; last = k; on }).map(|(k, e)| (e.path.clone(), e.size, e.mtime, e.hash, c.odd.contains_key(k))).collect()
}

/// How busy it may be, and how many conversations about large files there are: fetched by this device, and all.
#[derive(Default)]
struct Traffic { pace: AtomicU8, fetching: AtomicUsize, open: AtomicUsize }
/// So many large files are fetched at once, all folders together.
const LARGE: usize = 4;
struct Peer { /** The folders it keeps, as it last said. */ keeps: Mutex<BTreeSet<Fid>>, id: u64, room: AtomicU64, traffic: Arc<Traffic>, quick: Mutex<Sender<Vec<u8>>>, bulk: SyncSender<Vec<u8>>, chans: Mutex<HashMap<(u32, bool), Chan>>, next: AtomicU32, alive: AtomicBool }
struct Chan { to: Sender<(bool, Vec<u8>)>, credit: Arc<(Mutex<i64>, Condvar)> }
fn lock<T>(m: &Mutex<T>) -> MutexGuard<'_, T> { m.lock().unwrap_or_else(|e| e.into_inner()) }
fn cut() -> io::Error { io::ErrorKind::ConnectionAborted.into() }
impl Peer {
    fn say(&self, m: &Msg) -> bool {
        let Ok(b) = postcard::to_stdvec(m) else { return false };
        let q = lock(&self.quick); // one message after the other, its parts together
        let n = b.chunks(FRAME - 8).count();
        for (i, c) in b.chunks(FRAME - 8).enumerate() { let mut o = vec![(i + 1 == n) as u8]; o.extend_from_slice(c); if q.send(o).is_err() { self.end(); return false; } }
        true
    }
    fn end(&self) {
        self.alive.store(false, Relaxed);
        let mut all = lock(&self.chans);
        for c in all.values() { *lock(&c.credit.0) = i64::MIN / 2; c.credit.1.notify_all(); }
        all.clear();
    }
    fn open(self: &Arc<Self>, chan: u32, mine: bool, halt: Arc<AtomicBool>) -> Stream {
        let (to, from) = channel();
        let credit = Arc::new((Mutex::new(WINDOW), Condvar::new()));
        if self.alive.load(Relaxed) { lock(&self.chans).insert((chan, mine), Chan { to, credit: credit.clone() }); }
        self.traffic.open.fetch_add(1, Relaxed);
        Stream { halt, peer: self.clone(), chan, mine, from, credit, eaten: 0 }
    }
}
/// A conversation about one file, beside all others. Neither side may have more than [`WINDOW`] bytes on the way, so that a large file
/// never stands in front of a small one.
struct Stream { halt: Arc<AtomicBool>, peer: Arc<Peer>, chan: u32, mine: bool, from: Receiver<(bool, Vec<u8>)>, credit: Arc<(Mutex<i64>, Condvar)>, eaten: u32 }
impl Stream {
    /// Waits as long as the pace asks for. Ends it if the person paused the folder or wants only small things now: what has come so far
    /// stays, and it goes on from there later.
    fn easy(&self) -> io::Result<()> {
        let t = &self.peer.traffic;
        if self.halt.load(Relaxed) || t.pace.load(Relaxed) == Pace::Small as u8 { return Err(cut()); }
        if t.pace.load(Relaxed) == Pace::Gentle as u8 { thread::sleep(Duration::from_millis(20 * t.open.load(Relaxed).clamp(1, 20) as u64)); }
        Ok(())
    }
}
impl Pipe for Stream {
    fn put(&mut self, b: &[u8]) -> io::Result<()> {
        let n = b.chunks(FRAME - 8).count().max(1);
        for i in 0..n {
            if !self.mine { self.easy()?; }
            let c = &b[i * (FRAME - 8)..b.len().min((i + 1) * (FRAME - 8))];
            let mut have = lock(&self.credit.0);
            while *have <= 0 && *have > i64::MIN / 4 { have = self.credit.1.wait(have).unwrap_or_else(|e| e.into_inner()); }
            if *have <= i64::MIN / 4 { return Err(cut()); }
            *have -= c.len() as i64 + 8;
            drop(have);
            let mut o = vec![2 | (self.mine as u8) << 2 | ((i + 1 == n) as u8) << 3];
            o.extend_from_slice(&self.chan.to_le_bytes());
            o.extend_from_slice(c);
            // what is asked for goes the same way as the question, so that it cannot overtake it
            if self.mine { lock(&self.peer.quick).send(o).map_err(|_| cut())?; } else { self.peer.bulk.send(o).map_err(|_| cut())?; }
        }
        Ok(())
    }
    fn get(&mut self) -> io::Result<Vec<u8>> {
        let mut out = vec![];
        loop {
            let (last, b) = self.from.recv_timeout(Duration::from_secs(1800)).map_err(|_| cut())?;
            self.eaten += b.len() as u32 + 8;
            if out.is_empty() { out = b } else { out.extend_from_slice(&b); }
            if self.mine { self.easy()?; }
            if self.eaten > WINDOW as u32 / 4 || last {
                let mut o = vec![4 | (self.mine as u8) << 3];
                o.extend_from_slice(&self.chan.to_le_bytes());
                o.extend_from_slice(&self.eaten.to_le_bytes());
                self.eaten = 0;
                let _ = lock(&self.peer.quick).send(o);
            }
            if last { return Ok(out); }
            if out.len() > 1 << 28 { return Err(io::ErrorKind::InvalidData.into()); }
        }
    }
}
impl Drop for Stream {
    fn drop(&mut self) {
        self.peer.traffic.open.fetch_sub(1, Relaxed);
        lock(&self.peer.chans).remove(&(self.chan, self.mine));
        let mut o = vec![5 | (self.mine as u8) << 3];
        o.extend_from_slice(&self.chan.to_le_bytes());
        if self.peer.alive.load(Relaxed) { let _ = lock(&self.peer.quick).send(o); }
    }
}

enum Cmd {
    Changed(Vec<String>),
    Look,
    Here(Arc<Peer>),
    Gone(u64),
    From(u64, Msg),
    Get(u64, Hash, Stream),
    /// Whether it is complete, what it can be if that is known, and from whom.
    Arrived(Hash, bool, Option<u16>, u64),
    Allow { when: i64, what: Sum, keep: Option<Vec<Sum>> },
    Which(Vanished, Option<String>, usize, Sender<Vec<Gone>>),
    History(String, Option<(i64, u64)>, usize, Sender<Vec<Old>>),
    Diary(Option<u64>, usize, Sender<Vec<Happened>>),
    Happened(u64, Option<String>, usize, Sender<Option<Vec<Did>>>),
    PutBack(u64, Option<HashSet<String>>, Sender<Option<PutBack>>),
    Traces(Sender<Traces>),
    BringBack(u64),
    /// Which of the two goes, if they are still what the person saw.
    Choose(Double, bool, Sender<Option<Undo>>),
    Undo(Undo),
    Fetch,
    KeepBoth(String),
    Repair(String),
    /// Whether this device keeps the folder.
    Keeps(u64, bool),
    Set(Setup),
    Names,
    Stop,
}
struct Folder { moving: Arc<Mutex<BTreeMap<Hash, Moving>>>, halt: Arc<AtomicBool>, tx: Sender<Cmd>, setup: Setup, state: Arc<Mutex<State>>, stopped: Option<thread::JoinHandle<()>> }
/// What people call the devices, and since when. All devices must agree on it, because second versions are named after them.
type Names = BTreeMap<u64, (i64, String)>;
struct Shared { me: u64, dir: PathBuf, folders: Mutex<BTreeMap<Fid, Folder>>, peers: Mutex<BTreeMap<u64, Arc<Peer>>>, names: Mutex<Names>, offers: Mutex<Vec<Offer>>, /** With whom else a folder is shared that is offered here. */ others: Mutex<HashMap<Fid, BTreeSet<u64>>>, events: Mutex<Sender<Event>>, traffic: Arc<Traffic>, peeks: Mutex<HashMap<(u64, Fid), Sender<Vec<(u64, u64)>>>>, writing: Mutex<()>, starting: Mutex<()>, hold: Mutex<Option<File>>, /** It is being stopped. */ over: AtomicBool, /** So many seconds after a question whatever vanishes still belongs to it. */ calm: AtomicU64 }

/// The service.
#[derive(Clone)]
pub struct Hub(Arc<Shared>);

/// The random name of a run, 48 bits of it, and in the lowest 14 bits a mark of the device. So every change that was ever recorded can
/// tell where it was made, also a deletion or a new name, without a word more in the records.
fn new_life(me: u64) -> u64 { 1 << 62 | random() >> 16 << 14 | mark_of(me) }
fn random() -> u64 { let mut h = std::collections::hash_map::RandomState::new().build_hasher(); h.write_i64(now()); h.finish() }
fn write_whole(p: &Path, b: &[u8]) -> io::Result<()> { let t = p.with_extension("new"); sys::put_whole(&t, b)?; File::options().write(true).open(&t)?.sync_all()?; fs::rename(&t, p) }

impl Hub {
    /// Starts it. `dir` is a folder of the app's own, `me` a lasting number of this device (from its key), `name` what people call it.
    pub fn start(dir: &Path, me: u64, name: &str) -> io::Result<(Hub, Receiver<Event>)> {
        fs::create_dir_all(dir)?;
        // one at a time: a second program would write its own list of folders over this one
        let hold = File::options().write(true).create(true).truncate(false).open(dir.join("in-use"))?;
        if matches!(hold.try_lock(), Err(fs::TryLockError::WouldBlock)) { return Err(io::Error::new(io::ErrorKind::AddrInUse, "Joy Portal is running already")); }
        let (tx, rx) = channel();
        let setups: Vec<Setup> = match fs::read(dir.join("folders")) { Ok(b) if b.starts_with(&FOLDERS[..FOLDERS.len() - 1]) && !b.starts_with(FOLDERS) && !b.starts_with(FOLDERS2) => return Err(io::Error::other("the list of folders was written by a newer version of this app")),
            Ok(b) if b.starts_with(FOLDERS) => postcard::from_bytes(&b[FOLDERS.len()..]).map_err(io::Error::other)?,
            Ok(b) => postcard::from_bytes::<Vec<Setup2>>(b.strip_prefix(FOLDERS2).unwrap_or(&b)).map_err(io::Error::other)?.into_iter()
                .map(|s| Setup { id: s.id, name: s.name, path: s.path, mode: s.mode, with: s.with, heard_of: s.heard_of, without: s.without, paused: s.paused, skip: s.skip, receives: false, kinds: BTreeMap::new() }).collect(), Err(e) if e.kind() == io::ErrorKind::NotFound => vec![], Err(e) => return Err(e) };
        let mut names: Names = fs::read(dir.join("names")).ok().and_then(|b| postcard::from_bytes(&b).ok()).unwrap_or_default();
        if names.get(&me).is_none_or(|n| n.1 != name) { names.insert(me, (now(), name.into())); }
        let hub = Hub(Arc::new(Shared { me, dir: dir.into(), folders: Mutex::default(), peers: Mutex::default(), names: Mutex::new(names), offers: Mutex::default(), others: Mutex::default(), events: Mutex::new(tx), traffic: Arc::default(), peeks: Mutex::default(), writing: Mutex::default(), starting: Mutex::default(), hold: Mutex::new(Some(hold)), over: AtomicBool::new(false), calm: AtomicU64::new(600) }));
        for s in setups { hub.run(s); }
        Ok((hub, rx))
    }
    /// Stops everything and waits until all is written down.
    pub fn stop(&self) {
        // whoever takes a folder at this moment comes first, and nobody after that
        { let _one_at_a_time = lock(&self.0.starting); self.0.over.store(true, Relaxed); }
        let all: Vec<Folder> = std::mem::take(&mut *lock(&self.0.folders)).into_values().collect();
        for f in &all { f.halt.store(true, Relaxed); let _ = f.tx.send(Cmd::Stop); }
        for f in all { if let Some(t) = f.stopped { let _ = t.join(); } }
        *lock(&self.0.hold) = None;
        for p in std::mem::take(&mut *lock(&self.0.peers)).into_values() { p.end(); }
    }
    fn run(&self, setup: Setup) {
        let (tx, rx) = channel();
        let halt = Arc::new(AtomicBool::new(setup.paused));
        let names = lock(&self.0.names).clone();
        let with = setup.with.iter().map(|d| With { device: *d, name: names.get(d).map(|n| n.1.clone()).unwrap_or_default(), here: false, joined: false, has_all: false, lacks: None, short: 0, left_out: 0, resting: false, last: 0, receives: setup.receives(*d) }).collect();
        let state = Arc::new(Mutex::new(State { with, receives: setup.keeps(), ..State::default() }));
        let mut w = Worker::new(self.0.clone(), setup.clone(), rx, tx.clone(), state.clone(), halt.clone());
        let moving = w.moving.clone();
        for p in lock(&self.0.peers).values() { let _ = tx.send(Cmd::Here(p.clone())); }
        let t = thread::spawn(move || w.run());
        lock(&self.0.folders).insert(setup.id, Folder { moving, halt, tx, setup, state, stopped: Some(t) });
    }
    fn remember(&self) -> io::Result<()> {
        let _one_at_a_time = lock(&self.0.writing);
        let all: Vec<Setup> = { let all = lock(&self.0.folders); if self.0.over.load(Relaxed) { return Err(io::Error::other("Joy Portal is closing")); } all.values().map(|f| f.setup.clone()).collect() };
        write_whole(&self.0.dir.join("folders"), &[FOLDERS, &postcard::to_stdvec(&all).map_err(io::Error::other)?].concat())
    }
    /// `from`: who says so. What a device says about itself always counts, whatever its clock said when it had another name.
    fn learn_names(&self, new: Names, from: u64) {
        let one_at_a_time = lock(&self.0.writing);
        let mut all = lock(&self.0.names);
        let mut changed = false;
        for (d, mut n) in new {
            if n.1.len() >= 200 || n.0 > i64::MAX / 2 { continue; }
            let old = all.get(&d).cloned().unwrap_or((i64::MIN, String::new()));
            if d == self.0.me && old < n { n = (n.0 + (n.1 != old.1) as i64, old.1.clone()); } // nobody else names this device
            if d == from && n.1 != old.1 && old >= n { n.0 = old.0 + 1; }
            if old < n { all.insert(d, n); changed = true; }
        }
        if !changed { return; }
        if let Ok(b) = postcard::to_stdvec(&*all) { let _ = write_whole(&self.0.dir.join("names"), &b); }
        drop(all);
        drop(one_at_a_time);
        for f in lock(&self.0.folders).values() { let _ = f.tx.send(Cmd::Names); }
        self.hello();
    }
    fn hello(&self) { let all: Vec<_> = lock(&self.0.peers).values().cloned().collect(); for p in all { self.greet(&p); } }
    fn greet(&self, p: &Arc<Peer>) {
        let folders = lock(&self.0.folders).values().filter(|f| f.setup.with.contains(&p.id) || f.setup.heard_of.contains(&p.id)).map(|f| {
            let s = lock(&f.state);
            (Offer { id: f.setup.id, name: f.setup.name.clone(), mode: match f.setup.mode { Mode::Same => Mode::Same, Mode::Give => Mode::Keep, Mode::Keep => Mode::Give }, from: self.0.me, files: s.files, bytes: s.bytes, receives: f.setup.receives }, if f.setup.mode == Mode::Same { &f.setup.with | &f.setup.heard_of } else { BTreeSet::new() }, f.setup.kinds.clone())
        }).collect();
        p.say(&Msg::Hello { version: VERSION, room: sys::free(&self.0.dir).unwrap_or(u64::MAX), names: lock(&self.0.names).clone(), folders });
    }

    /// Whether this folder could be kept, before anything is done. Changes nothing. Looks for folders inside it that are kept already,
    /// so it can take seconds in a large one.
    pub fn check(&self, path: &Path) -> Result<(), Refuse> {
        if self.keeps(path) { return Err(Refuse::Other("Joy Portal".into())); }
        crate::disk::suits(path)
    }
    /// Whether this very place is kept already, by this program or another one with its own list.
    fn keeps(&self, path: &Path) -> bool {
        let at = fs::canonicalize(path).ok();
        RealDisk::in_use(path) || at.is_some() && lock(&self.0.folders).values().any(|f| fs::canonicalize(&f.setup.path).ok() == at)
    }
    /// What is in a folder that is not kept yet, without what would be left out. Changes nothing; takes seconds in a large one.
    pub fn count(&self, path: &Path, leave_out: &[String]) -> Found {
        let mut f = Found { room: sys::free(path).unwrap_or(0), ..Found::default() };
        walk(path, &Skip::new(leave_out), &mut |_, n| { f.files += 1; f.bytes += n; });
        f
    }
    /// How much of an offered folder seems to be in this one already. Changes nothing. Nothing if the other device does not answer
    /// within 20 seconds.
    pub fn compare(&self, offer: &Offer, path: &Path) -> Option<Already> {
        let p = lock(&self.0.peers).get(&offer.from).cloned()?;
        let (tx, rx) = channel();
        lock(&self.0.peeks).insert((offer.from, offer.id), tx);
        p.say(&Msg::Peek { f: offer.id });
        let all = rx.recv_timeout(Duration::from_secs(20));
        lock(&self.0.peeks).remove(&(offer.from, offer.id));
        let mut mine = HashSet::new();
        walk(path, &Skip::default(), &mut |p, n| { mine.insert(like(p, n)); });
        let mut a = Already { room: sys::free(path).unwrap_or(0), ..Already::default() };
        for (h, n) in all.ok()? { a.files += 1; if mine.contains(&h) { a.here += 1; } else { a.bytes = a.bytes.saturating_add(n); } }
        Some(a)
    }
    /// Free bytes on a connected device, on the drive where its app lives. Its folders may lie on another one.
    pub fn room(&self, device: u64) -> Option<u64> { lock(&self.0.peers).get(&device).filter(|p| p.alive.load(Relaxed)).map(|p| p.room.load(Relaxed)).filter(|r| *r != u64::MAX) }
    /// Starts keeping a folder. `with` are the devices it is offered to.
    pub fn add(&self, path: &Path, name: &str, mode: Mode, with: &[u64]) -> Result<Fid, Refuse> {
        let mut id = [0; 16];
        id[..8].copy_from_slice(&random().to_le_bytes());
        id[8..].copy_from_slice(&random().to_le_bytes());
        self.begin(Setup { id, name: name.into(), path: path.into(), mode, with: with.iter().copied().collect(), heard_of: BTreeSet::new(), without: BTreeSet::new(), paused: false, skip: vec![], receives: false, kinds: BTreeMap::new() }, false)
    }
    /// Takes an offered folder, to lie at `path`, which may be empty or already hold (most of) the same files.
    pub fn accept(&self, offer: &Offer, path: &Path) -> Result<(), Refuse> { self.accept_as(offer, path, offer.mode, vec![]) }
    /// The same, and the person here chooses. Of a folder that the others share among themselves ([`Mode::Same`]) this device can also be
    /// one that only receives ([`Mode::Keep`]): what is deleted elsewhere stays here, what is changed elsewhere comes, and what is done here
    /// goes to nobody. With any other offer there is no choice, and it is taken as it is. `skip`: what this device leaves out, from the
    /// first moment, see [`leave_out`](Self::leave_out).
    pub fn accept_as(&self, offer: &Offer, path: &Path, mode: Mode, skip: Vec<String>) -> Result<(), Refuse> {
        fs::create_dir_all(path).map_err(|_| Refuse::NotThere)?;
        // it has to be known from the first moment that there are more: one of them may know what this one does not
        let mut heard_of: BTreeSet<u64> = lock(&self.0.others).get(&offer.id).cloned().unwrap_or_default();
        // whoever else offers the same folder is one of them too
        let mut with: BTreeSet<u64> = [offer.from].into();
        if offer.mode == Mode::Same { with.extend(lock(&self.0.offers).iter().filter(|o| o.id == offer.id && o.mode == Mode::Same).map(|o| o.from)); }
        heard_of.remove(&self.0.me);
        let heard_of = &heard_of - &with;
        let mut s = Setup { id: offer.id, name: offer.name.clone(), path: path.into(), mode: offer.mode, with, heard_of, without: BTreeSet::new(), paused: false, skip, receives: false, kinds: BTreeMap::new() };
        if offer.mode == Mode::Same { s.say(self.0.me, mode == Mode::Keep); if offer.receives { s.kinds.insert(offer.from, (0, true)); } }
        self.begin(s, true)?;
        // an offer that came at this very moment
        let more: Vec<u64> = { let mut all = lock(&self.0.offers); let v = all.iter().filter(|o| o.id == offer.id && o.mode == Mode::Same).map(|o| o.from).collect(); all.retain(|o| o.id != offer.id); v };
        let new = |s: &Setup| more.iter().any(|d| !s.with.contains(d) && !s.without.contains(d));
        if offer.mode == Mode::Same && lock(&self.0.folders).get(&offer.id).is_some_and(|f| new(&f.setup)) {
            self.change(&offer.id, |s| { s.with.extend(&more); s.heard_of = &s.heard_of - &s.with; }).map_err(|e| Refuse::Broken(e.to_string()))?;
        }
        Ok(())
    }
    fn begin(&self, mut s: Setup, joining: bool) -> Result<Fid, Refuse> {
        let _one_at_a_time = lock(&self.0.starting);
        if self.0.over.load(Relaxed) { return Err(Refuse::Broken("Joy Portal is closing".into())); }
        let runs = |id: &Fid| lock(&self.0.folders).contains_key(id);
        if runs(&s.id) || self.keeps(&s.path) { return Err(Refuse::Other("Joy Portal".into())); }
        match RealDisk::whose(&s.path) {
            // it was kept here before: what is known of it stays, but what is not there now was not deleted
            Some(old) if !joining && !runs(&old) => { s.id = old; RealDisk::again(&s.path)?; }
            Some(old) if old == s.id => RealDisk::again(&s.path)?,
            _ => RealDisk::make(&s.path, s.id, self.0.me, joining)?,
        }
        let id = s.id;
        self.run(s);
        self.remember().map_err(|e| Refuse::Broken(e.to_string()))?;
        self.hello();
        Ok(id)
    }
    /// Another name for people.
    pub fn rename(&self, id: &Fid, name: &str) -> io::Result<()> { self.change(id, |s| s.name = name.into()) }
    /// Stops it for a while, or goes on. Once the state says [`Paused`](Now::Paused), nothing in the folder is open any more: a person can
    /// rename or move it, or a folder above it, which Windows does not allow before that. If it lies somewhere else when it goes on, the
    /// state says [`NotFound`](Now::NotFound), until [`moved`](Self::moved) tells where.
    pub fn pause(&self, id: &Fid, yes: bool) -> io::Result<()> { self.change(id, |s| s.paused = yes) }
    /// Of a folder that is shared among several devices: this one only receives from now on ([`Mode::Keep`]), or takes part like the others
    /// again ([`Mode::Same`]). When it takes part again, nothing is deleted here: what the others had deleted, and what was made here
    /// meanwhile, goes to all of them. [`State::extra`] says beforehand how many files that is. False if there is nothing to choose, because
    /// the other device only gives, or this one does.
    pub fn set_mode(&self, id: &Fid, mode: Mode) -> Result<bool, Refuse> {
        let Some(s) = lock(&self.0.folders).get(id).map(|f| f.setup.clone()) else { return Ok(false) };
        if s.mode != Mode::Same || mode == Mode::Give { return Ok(false); }
        let yes = mode == Mode::Keep;
        if s.receives == yes { return Ok(true); }
        // first this, or a power cut in between would let everything go that is only kept here
        if !yes { if RealDisk::whose(&s.path) != Some(*id) { return Err(Refuse::NotThere); } RealDisk::again(&s.path)?; }
        let me = self.0.me;
        self.change(id, |s| s.say(me, yes)).map_err(|e| Refuse::Broken(e.to_string()))?;
        Ok(true)
    }
    /// The person has moved or renamed the folder on this device, and says where it lies now. It has to be that very folder. What is missing
    /// in it then was not deleted, and comes back. [`Refuse::NotThere`]: that is not this folder. [`Refuse::Other`]: it still lies where it was.
    pub fn moved(&self, id: &Fid, path: &Path) -> Result<(), Refuse> {
        let Some(old) = lock(&self.0.folders).get(id).map(|f| f.setup.path.clone()) else { return Err(Refuse::NotThere) };
        if RealDisk::whose(path) != Some(*id) { return Err(Refuse::NotThere); }
        if RealDisk::whose(&old) == Some(*id) || self.keeps(path) { return Err(Refuse::Other("Joy Portal".into())); }
        RealDisk::again(path)?;
        self.change(id, |s| s.path = path.into()).map_err(|e| Refuse::Broken(e.to_string()))
    }
    /// What this device leaves out of it, see [`Skip`] and [`READY`]. What lies here already stays here.
    pub fn leave_out(&self, id: &Fid, skip: Vec<String>) -> io::Result<()> { self.change(id, |s| s.skip = skip) }
    /// How busy it may be, for all folders, from now on.
    pub fn pace(&self, p: Pace) { self.0.traffic.pace.store(p as u8, Relaxed); for f in lock(&self.0.folders).values() { let _ = f.tx.send(Cmd::Names); } self.hello(); }
    /// Offers it to one more device.
    pub fn share(&self, id: &Fid, device: u64) -> io::Result<()> { self.change(id, |s| { s.without.remove(&device); s.with.insert(device); }) }
    /// Shares it with this device no longer. What is there stays there.
    pub fn unshare(&self, id: &Fid, device: u64) -> io::Result<()> { self.change(id, |s| { s.with.remove(&device); s.heard_of.remove(&device); s.without.insert(device); }) }
    /// A device is not trusted any more: nothing is shared with it, its offers go, and its line ends at once. Pairing it again does not
    /// bring anything back; for that there is [`share`](Self::share). This counts for this device only: others that share with it go on.
    pub fn drop_device(&self, device: u64) -> io::Result<()> {
        let p = lock(&self.0.peers).remove(&device);
        if let Some(p) = p { p.end(); }
        lock(&self.0.offers).retain(|o| o.from != device);
        for x in lock(&self.0.folders).values_mut() {
            let s = &mut x.setup;
            s.with.remove(&device);
            s.heard_of.remove(&device);
            s.without.insert(device);
            let _ = x.tx.send(Cmd::Set(s.clone()));
            let _ = x.tx.send(Cmd::Gone(device));
        }
        self.remember()?;
        self.hello();
        Ok(())
    }
    fn change(&self, id: &Fid, f: impl FnOnce(&mut Setup)) -> io::Result<()> {
        { let mut all = lock(&self.0.folders); let Some(x) = all.get_mut(id) else { return Ok(()) }; f(&mut x.setup); x.halt.store(x.setup.paused, Relaxed); let _ = x.tx.send(Cmd::Set(x.setup.clone())); }
        self.remember()?;
        self.hello();
        Ok(())
    }
    /// Stops keeping a folder. All files stay where they are, history too.
    pub fn forget(&self, id: &Fid) -> io::Result<()> {
        let f = lock(&self.0.folders).remove(id);
        if let Some(f) = f { f.halt.store(true, Relaxed); let _ = f.tx.send(Cmd::Stop); if let Some(t) = f.stopped { let _ = t.join(); } }
        self.remember()?;
        self.hello();
        Ok(())
    }
    /// All folders of this device.
    pub fn folders(&self) -> Vec<Setup> { lock(&self.0.folders).values().map(|f| f.setup.clone()).collect() }
    /// The same for whoever clears up after folders that are not kept any more: nothing once this has been stopped, because then they are
    /// not gone, only closed.
    pub fn all_folders(&self) -> Option<Vec<Setup>> { let all = self.folders(); (!self.0.over.load(Relaxed)).then_some(all) }
    /// What to show for one.
    pub fn state(&self, id: &Fid) -> Option<State> { let mut s = lock(&self.0.folders).get(id).map(|f| State { moving: lock(&f.moving).values().cloned().collect(), ..lock(&f.state).clone() })?;
        // known at once, even while the folder is busy with something long
        let peers = lock(&self.0.peers);
        for w in &mut s.with { w.here = peers.get(&w.device).is_some_and(|p| p.alive.load(Relaxed)); }
        Some(s)
    }
    /// Folders that other devices offer and that are not here yet. Of several who offer the same one, one who is connected.
    pub fn offers(&self) -> Vec<Offer> {
        let here: BTreeSet<u64> = lock(&self.0.peers).values().filter(|p| p.alive.load(Relaxed)).map(|p| p.id).collect();
        let mut v = lock(&self.0.offers).clone();
        v.sort_by_key(|o| (o.id, !here.contains(&o.from)));
        v.dedup_by_key(|o| o.id);
        v
    }
    fn tell(&self, id: &Fid, c: Cmd) { if let Some(f) = lock(&self.0.folders).get(id) { let _ = f.tx.send(c); } }
    /// The system reported changes at these places, relative to the folder, with `/` between the parts.
    pub fn changed(&self, id: &Fid, paths: Vec<String>) { self.tell(id, Cmd::Changed(paths)); }
    /// Look through the whole folder now.
    pub fn look(&self, id: &Fid) { self.tell(id, Cmd::Look); }
    /// The answer to one of [`State::vanished`]: yes, delete them everywhere, or no, bring them back from the other devices. There is no
    /// hurry: until then these files wait, on every device, also if this one is started again, and everything else goes on. A yes counts
    /// only for the files the person was shown; if the list is another one by now, nothing happens and the question stays, with the new
    /// list. A no brings back all. False if the folder is paused, or its drive away, on the
    /// device where it happened, or if that one is not connected: then nobody was told. True means that it was passed on; it is carried
    /// out when the question is gone from the state. A yes that is still waiting when the folder is paused is dropped, and the question
    /// stays. If two people answer at the same time, whatever one of them wants to keep stays.
    pub fn allow(&self, id: &Fid, v: &Vanished, yes: bool) -> bool { self.reply(id, v, yes.then(Vec::new)) }
    /// The same answer for each file: those in `keep`, named as in [`gone`](Self::gone), come back, and all others are deleted everywhere.
    /// It is one step, carried out wholly or not at all. If one of `keep` is not in the list, nothing happens.
    pub fn allow_but(&self, id: &Fid, v: &Vanished, keep: &[String]) -> bool { self.reply(id, v, Some(keep.iter().map(|p| mark(&key(p))).collect())) }
    fn reply(&self, id: &Fid, v: &Vanished, keep: Option<Vec<Sum>>) -> bool {
        let Some(s) = self.state(id) else { return false };
        if v.device == self.0.me { let on = !matches!(s.now, Now::Paused | Now::DriveAway | Now::NotFound); if on { self.tell(id, Cmd::Allow { when: v.when, what: v.what, keep }); } return on; }
        if s.with.iter().any(|w| w.device == v.device && w.resting) { return false; }
        let p = lock(&self.0.peers).get(&v.device).cloned();
        p.is_some_and(|p| p.alive.load(Relaxed) && p.say(&Msg::Allow { f: *id, when: v.when, what: v.what, keep }))
    }
    /// All files of one of [`State::vanished`], a part at a time and at most 1000, those of one folder together. To go on, give the last
    /// path of the part before as `after`; an empty part is the end. Two files of the same name always come in one part, so a part can be
    /// a little longer than `most`. Nothing if that device does not answer, or if the list is another
    /// one by now: then there is a new one in the state. It may take a while, so not from the thread that draws.
    pub fn gone(&self, id: &Fid, v: &Vanished, after: Option<&str>, most: usize) -> Option<Vec<Gone>> { let (tx, rx) = channel(); self.tell(id, Cmd::Which(v.clone(), after.map(String::from), most, tx)); rx.recv_timeout(Duration::from_secs(20)).ok() }
    #[doc(hidden)]
    pub fn hurry(&self, seconds: u64) { self.0.calm.store(seconds, Relaxed); }
    /// History of one file, or of everything at or below a folder; an empty path means all. Newest first, at most `most`; to go on, give
    /// the last one of the part before as `after`.
    pub fn history(&self, id: &Fid, path: &str, after: Option<&Old>, most: usize) -> Vec<Old> { let (tx, rx) = channel(); self.tell(id, Cmd::History(path.into(), after.map(|o| (o.past.when, o.n)), most, tx)); rx.recv_timeout(Duration::from_secs(20)).unwrap_or_default() }
    /// What happened in this folder in the last half year, the newest first, at most `most` entries; to go on, give the number of the last
    /// one as `before`.
    pub fn diary(&self, id: &Fid, before: Option<u64>, most: usize) -> Vec<Happened> { let (tx, rx) = channel(); self.tell(id, Cmd::Diary(before, most, tx)); rx.recv_timeout(Duration::from_secs(20)).unwrap_or_default() }
    /// The files of one entry, by name, at most `most`; to go on, give the last name as `after`. Nothing if there is no such entry (any
    /// more). Files with the same name always come together, so there may be a few more.
    pub fn happened(&self, id: &Fid, n: u64, after: Option<&str>, most: usize) -> Option<Vec<Did>> { let (tx, rx) = channel(); self.tell(id, Cmd::Happened(n, after.map(String::from), most, tx)); rx.recv_timeout(Duration::from_secs(20)).ok()? }
    /// What this program itself did in the folder here, and until when that is all. What was done here by a person or another program is not
    /// in it. Nothing while it cannot be said: the folder is paused, its drive is away, or something was cut off and not looked at since.
    /// Then what was said last still holds, until the moment named there.
    pub fn traces(&self, id: &Fid) -> Option<Traces> { let (tx, rx) = channel(); self.tell(id, Cmd::Traces(tx)); rx.recv_timeout(Duration::from_secs(20)).ok() }
    /// Undoes an entry on all devices, or only the files named: each becomes again what it was before. What was changed since stays as it
    /// is, and what goes now goes to history. This is an entry of its own, so it can be undone in the same way. Nothing if it cannot be done now, because the folder is paused, its
    /// drive is away, this device only keeps a safe copy, or the entry is too old. Contents that no device has any more: see
    /// [`State::lost`].
    pub fn put_back(&self, id: &Fid, n: u64, only: Option<&[String]>) -> Option<PutBack> { let (tx, rx) = channel(); self.tell(id, Cmd::PutBack(n, only.map(|o| o.iter().map(|p| key(p)).collect()), tx)); rx.recv_timeout(Duration::from_secs(60)).ok()? }
    /// Where something from history lies, to show it. It must not be changed.
    pub fn old_file(&self, id: &Fid, n: u64) -> Option<PathBuf> { let at = lock(&self.0.folders).get(id)?.setup.path.join(".joy-portal").join("out").join(format!("{n:016x}")); at.exists().then_some(at) }
    /// Puts something from history back in its place; what lies there goes to history.
    pub fn bring_back(&self, id: &Fid, n: u64) { self.tell(id, Cmd::BringBack(n)); }
    /// Of two versions, the one with the plain name stays and the other goes to history. Nothing happens, and nothing comes back, if
    /// one of them is not what `d` says any more: show the person the new state.
    pub fn keep_main(&self, id: &Fid, d: &Double) -> Option<Undo> { self.choose(id, d, false) }
    fn choose(&self, id: &Fid, d: &Double, main_goes: bool) -> Option<Undo> { let (tx, rx) = channel(); self.tell(id, Cmd::Choose(d.clone(), main_goes, tx)); rx.recv_timeout(Duration::from_secs(20)).ok()? }
    /// Takes back [`keep_main`](Self::keep_main) or [`keep_other`](Self::keep_other): both versions lie side by side again.
    pub fn undo(&self, id: &Fid, u: &Undo) { self.tell(id, Cmd::Undo(*u)); }
    /// The other one takes its place, and the one with the plain name goes to history.
    pub fn keep_other(&self, id: &Fid, d: &Double) -> Option<Undo> { self.choose(id, d, true) }
    /// A file that [`State::stuck`] names as damaged: what lies there goes to history, and the good version comes back, from here or from
    /// another device.
    pub fn repair(&self, id: &Fid, path: &str) { self.tell(id, Cmd::Repair(path.into())); }
    /// Both stay, as two files.
    pub fn keep_both(&self, id: &Fid, d: &Double) { self.tell(id, Cmd::KeepBoth(d.other.clone())); }

    /// A device is connected. Call this only for devices the person trusts. A newer connection to the same device replaces the older.
    pub fn connect(&self, device: u64, name: &str, line: Line) {
        // nobody in here waits for a slow line: small messages queue up in a thread of their own
        let (quick, queue) = channel::<Vec<u8>>();
        thread::spawn(move || while let Ok(b) = queue.recv() { if line.quick.send(b).is_err() { return; } });
        let p = Arc::new(Peer { keeps: Mutex::default(), id: device, room: AtomicU64::new(u64::MAX), traffic: self.0.traffic.clone(), quick: Mutex::new(quick), bulk: line.bulk, chans: Mutex::default(), next: AtomicU32::new(1), alive: AtomicBool::new(true) });
        self.learn_names([(device, (0, name.to_string()))].into(), 0);
        if let Some(old) = lock(&self.0.peers).insert(device, p.clone()) { old.end(); }
        for f in lock(&self.0.folders).values() { let _ = f.tx.send(Cmd::Here(p.clone())); }
        let (hub, from) = (self.clone(), line.from);
        thread::spawn(move || {
            hub.greet(&p);
            let mut m = vec![];
            while let Ok(b) = from.recv() {
                if !p.alive.load(Relaxed) || hub.frame(&p, b, &mut m).is_none() { break; }
            }
            p.end();
            let mut all = lock(&hub.0.peers);
            if all.get(&p.id).is_some_and(|x| Arc::ptr_eq(x, &p)) { all.remove(&p.id); drop(all); for f in lock(&hub.0.folders).values() { let _ = f.tx.send(Cmd::Gone(p.id)); } }
        });
    }
    /// One frame. `None` if it makes no sense: then the line is dropped.
    fn frame(&self, p: &Arc<Peer>, b: Vec<u8>, m: &mut Vec<u8>) -> Option<()> {
        let head = *b.first()?;
        let chan = || Some(u32::from_le_bytes(b.get(1..5)?.try_into().ok()?));
        match head & 7 {
            0 | 1 => {
                m.extend_from_slice(&b[1..]);
                if m.len() > 1 << 28 { return None; }
                if head == 1 {
                    // the greeting comes first, and begins with the version, whatever else a later version puts into it
                    if m.first() == Some(&0) {
                        let v = postcard::take_from_bytes::<u16>(&m[1..]).ok()?.0;
                        if v != VERSION { let _ = lock(&self.0.events).send(Event::OtherVersion { device: p.id, newer: v > VERSION }); return None; }
                    }
                    let x = postcard::from_bytes(m).ok()?;
                    m.clear();
                    self.hear(p, x)?;
                }
            }
            4 | 5 => {
                let k = (chan()?, head & 8 == 0);
                if head & 7 == 5 { if let Some(c) = lock(&p.chans).remove(&k) { *lock(&c.credit.0) = i64::MIN / 2; c.credit.1.notify_all(); } } else {
                    let n = u32::from_le_bytes(b.get(5..9)?.try_into().ok()?);
                    if let Some(c) = lock(&p.chans).get(&k) { let mut x = lock(&c.credit.0); if *x > i64::MIN / 4 { *x += n as i64; } c.credit.1.notify_all(); }
                }
            }
            _ => { // contents: bit 1 set, bit 2 says who asked, bit 3 whether it is the last part
                let k = (chan()?, head & 4 == 0);
                if let Some(c) = lock(&p.chans).get(&k) { let _ = c.to.send((head & 8 != 0, b[5..].to_vec())); }
            }
        }
        Some(())
    }
    fn hear(&self, p: &Arc<Peer>, m: Msg) -> Option<()> {
        let f = match &m {
            Msg::Hello { room, names, folders, .. } => {
                p.room.store(*room, Relaxed);
                let before = std::mem::replace(&mut *lock(&p.keeps), folders.iter().map(|x| x.0.id).collect());
                self.learn_names(names.clone(), p.id);
                let mut new = vec![];
                for (o, with, kinds) in folders {
                    let o = Offer { from: p.id, ..o.clone() };
                    let mut all = lock(&self.0.folders);
                    match all.get_mut(&o.id) {
                        Some(f) if f.setup.without.contains(&p.id) => {}
                        Some(f) => {
                            let was = f.setup.clone();
                            // it was shared with this device under a number that nobody can guess: so whoever names it is one of them
                            if f.setup.mode == Mode::Same && o.mode == Mode::Same {
                                f.setup.with.insert(p.id);
                                f.setup.hear_kinds(self.0.me, p.id, kinds);
                                f.setup.heard_of.extend(with.iter().filter(|d| **d != self.0.me && !was.without.contains(d)));
                            }
                            f.setup.heard_of = &f.setup.heard_of - &f.setup.with;
                            if !f.setup.with.contains(&p.id) { continue; }
                            if f.setup.with != was.with || f.setup.heard_of != was.heard_of || f.setup.kinds != was.kinds { let _ = f.tx.send(Cmd::Set(f.setup.clone())); new.push(None); }
                            let _ = f.tx.send(Cmd::Here(p.clone()));
                        }
                        // still holding the list of folders: if this one is being taken at this moment, either it is seen here or the offer is seen there
                        None => { lock(&self.0.others).entry(o.id).or_default().extend(with); let mut offers = lock(&self.0.offers); match offers.iter_mut().find(|x| x.id == o.id && x.from == o.from) { Some(x) => if *x != o { *x = o.clone(); new.push(Some(o)); }, None => { offers.push(o.clone()); new.push(Some(o)); } } }
                    }
                }
                let mut again = false;
                for (id, f) in lock(&self.0.folders).iter() { if f.setup.with.contains(&p.id) { again |= before.contains(id) && !lock(&p.keeps).contains(id); let _ = f.tx.send(Cmd::Keeps(p.id, folders.iter().any(|x| x.0.id == *id))); } }
                // it has stopped keeping one of these: it is offered again
                if again { self.greet(p); }
                lock(&self.0.offers).retain(|o| o.from != p.id || folders.iter().any(|f| f.0.id == o.id));
                if new.iter().any(|n| n.is_none()) { let _ = self.remember(); self.hello(); }
                for o in new.into_iter().flatten() { let _ = lock(&self.0.events).send(Event::Offered(o)); }
                return Some(());
            }
            Msg::Peeked { f, all } => { if let Some(t) = lock(&self.0.peeks).get(&(p.id, *f)) { let _ = t.send(all.clone()); } return Some(()); }
            // its end of the conversation must stand before the next frame comes
            Msg::Get { f, hash, chan } => { let halt = lock(&self.0.folders).get(f).map(|x| x.halt.clone()).unwrap_or_default(); let s = p.open(*chan, false, halt); if let Some(x) = lock(&self.0.folders).get(f) { if x.setup.with.contains(&p.id) { let _ = x.tx.send(Cmd::Get(p.id, *hash, s)); } } return Some(()); }
            Msg::Know { f, .. } | Msg::Sums { f, .. } | Msg::Lists { f, .. } | Msg::Ask { f, .. } | Msg::GetSmall { f, .. } | Msg::Small { f, .. } | Msg::Lack { f, .. } | Msg::Done { f, .. } | Msg::Vanished { f, .. } | Msg::Allow { f, .. } | Msg::Peek { f } | Msg::Which { f, .. } | Msg::These { f, .. } => *f,
        };
        // only for a folder that is shared with this very device
        if let Some(x) = lock(&self.0.folders).get(&f) { if x.setup.with.contains(&p.id) { let _ = x.tx.send(Cmd::From(p.id, m)); } }
        Some(())
    }
}

// ---------- one folder ----------
struct Want { item: Item, lacked: BTreeSet<u64>, from: Option<u64>, asked: Instant, not_before: Instant, rounds: u32, came: bool, fails: u32, rest: u64, /** How often each device could not give it when asked, although it did not say that it lacks it. */ tired: BTreeMap<u64, u32> }
impl Want { fn later(&mut self, s: u64) { self.from = None; self.not_before = Instant::now() + Duration::from_secs(s); } }
#[derive(Default)]
struct Friend { /** It answered the sums of this device. */ answered: bool, /** It has heard from nobody who knows the folder. */ ignorant: bool, /** It is paused, or its drive is away. */ rests: bool, /** What it said and was not believed. */ refused: BTreeSet<Id>, joined: bool, tries: (Sum, Sum, u32), asks: Option<Vanished>, lacks: Option<(u64, u64)>, short: u64, peer: Option<Arc<Peer>>, sent: HashMap<Id, Sum>, compared: bool, told: Sum, has: Option<(Sum, Sum, u64, u64)>, said: Option<(Sum, Sum, u64, u64, u64, u64)>, recheck: Option<Instant>, last: i64 }
struct Worker {
    /// Contents that are here but could not be put in place, and how long to wait before the next look because of it.
    undone: Vec<String>, /** It is paused, and nothing in the folder is open. */ loose: bool, /** Files and bytes, as the devices that have not said yes yet were told, and when. */ offered: Option<(u64, u64, Instant)>, /** So many things can be put in their place and are not yet. */ placing: usize, settled: bool, stubborn: Duration,
    /// Deletions of the last ten minutes, so that many small steps count as one large one; when the open question last grew, and when each of its files vanished; and the
    /// answer to it, for these files, with those that are to be kept: before it counts, one more look at the disk.
    recent: Vec<(Instant, usize)>, /** Damaged files that were let through lately, and how many wait at the moment. */ ruined: HashMap<String, Instant>, earlier: usize, odd: usize, grew: Instant, vanished_at: HashMap<(Id, Hash), Instant>, answer: Option<(BTreeSet<(String, Id)>, Option<BTreeSet<Sum>>)>,
    /// Who here wants to know what vanished on another device.
    which: Vec<(u64, i64, Option<String>, Sender<Vec<Gone>>)>,
    /// What looks like the working files of programs, and since when.
    left: BTreeMap<String, Instant>,
    lost: Vec<String>,
    /// Files that should become what they were, but nobody has that any more; and what lies there instead.
    in_vain: Vec<(String, Hash)>,
    twice: Vec<String>, apart: usize, swept: Option<Instant>, halt: Arc<AtomicBool>,
    hub: Arc<Shared>, setup: Setup, rx: Receiver<Cmd>, tx: Sender<Cmd>, state: Arc<Mutex<State>>,
    eng: Option<Engine<RealDisk>>, friends: BTreeMap<u64, Friend>,
    sums: BTreeMap<Id, Sum>, parts: Vec<Sum>, wants: HashMap<Hash, Want>, moving: Arc<Mutex<BTreeMap<Hash, Moving>>>,
    paths: BTreeSet<String>, soon: Option<Instant>, full: Option<Instant>, apply: Option<Instant>, again: Option<Instant>, thin: Option<Instant>, shown: Instant, stale: bool,
    vanished: Option<Vanished>, dark: Vec<String>, waiting: BTreeSet<String>, told_at: Instant, trouble: Option<String>, /** So many files are only here, and when that was counted. */ extra: (u64, Instant), away: bool, first: bool, first_unread: Option<Instant>, retry: Option<Instant>, tries: u32, eng_since: Option<Instant>, full_up: bool, going: usize, begun: Instant, watch: Option<Watch>,
}
fn xor(a: &mut Sum, b: &Sum) { for i in 0..16 { a[i] ^= b[i]; } }
fn sooner(t: &mut Option<Instant>, d: Duration) { let n = Instant::now() + d; if t.is_none_or(|x| x > n) { *t = Some(n); } }
const EVERY: Duration = Duration::from_secs(600);

impl Worker {
    fn new(hub: Arc<Shared>, setup: Setup, rx: Receiver<Cmd>, tx: Sender<Cmd>, state: Arc<Mutex<State>>, halt: Arc<AtomicBool>) -> Worker {
        let n = Some(Instant::now());
        Worker { undone: vec![], loose: false, offered: None, placing: 0, settled: false, stubborn: Duration::from_millis(250), recent: vec![], ruined: HashMap::new(), earlier: 0, in_vain: vec![], odd: 0, grew: Instant::now(), vanished_at: HashMap::new(), answer: None, which: vec![], left: BTreeMap::new(), lost: vec![], twice: vec![], apart: 0, swept: Some(Instant::now() + Duration::from_secs(20)), halt, hub, setup, rx, tx, state, eng: None, friends: BTreeMap::new(), sums: BTreeMap::new(), parts: vec![[0; 16]; 256], wants: HashMap::new(), moving: Arc::default(), paths: BTreeSet::new(), soon: None, full: n, apply: n, again: n, thin: Some(Instant::now() + Duration::from_secs(300)),
            shown: Instant::now(), stale: true, vanished: None, dark: vec![], waiting: BTreeSet::new(), told_at: Instant::now(), trouble: None, extra: (0, Instant::now()), away: false, first: true, first_unread: None, retry: None, tries: 0, eng_since: None, full_up: false, going: 0, begun: Instant::now(), watch: None }
    }
    fn run(&mut self) {
        loop {
            let next = [self.soon, self.full, self.apply, self.again, self.thin, self.swept, self.stale.then(|| self.shown + Duration::from_millis(100))].into_iter().flatten().min();
            let wait = next.map_or(EVERY, |n| n.saturating_duration_since(Instant::now()));
            let mut c = match self.rx.recv_timeout(wait) { Ok(c) => Some(c), Err(RecvTimeoutError::Timeout) => None, Err(_) => return };
            let mut r = Ok(());
            let (mut n, begun) = (0, Instant::now());
            while let Some(x) = c { // everything that is waiting, before anything slow is done
                if matches!(x, Cmd::Stop) { return; }
                r = self.take(x);
                n += 1;
                // who only gives files to others has time in between for what happens in its own folder
                if r.is_err() || n > 2000 || self.wants.is_empty() && begun.elapsed() > Duration::from_secs(1) { break; }
                // thousands of files are coming: a person sees how it goes on
                if self.stale && self.shown.elapsed() > Duration::from_millis(250) { self.show_if(false); }
                c = self.rx.try_recv().ok();
            }
            if let Err(Stop(why)) = r.and_then(|_| self.work()) {
                // begin afresh from the notebook: that is always safe
                self.log(|| format!("TROUBLE {why}"));
                self.eng = None;
                self.trouble = Some(why);
                self.try_later();
                self.stale = true;
            }
            if self.eng.as_ref().is_some_and(|e| e.disk.noted != lock(&self.state).happened) { self.stale = true; }
            if self.stale && self.shown.elapsed() > Duration::from_millis(100) { self.show(); }
        }
    }
    fn online(&self) -> Vec<Arc<Peer>> { self.friends.iter().filter(|(d, _)| self.setup.with.contains(d)).filter_map(|(_, f)| f.peer.clone()).filter(|p| p.alive.load(Relaxed)).collect() }
    fn sum(&self) -> Sum { let mut s = [0; 16]; for p in &self.parts { xor(&mut s, p); } s }
    /// This device's own changes are told to nobody if it only keeps a safe copy.
    fn tells(&self) -> bool { !self.setup.keeps() }
    /// Somebody else in this folder only receives and never deletes.
    fn kept(&self) -> bool { self.setup.mode == Mode::Same && !self.setup.receives && self.setup.kinds.iter().any(|(d, k)| k.1 && *d != self.hub.me && !self.setup.without.contains(d)) }
    fn hears(&self) -> bool { self.setup.mode != Mode::Give }

    /// Notes for whoever has to find out one day what happened. They stay on this device.
    fn log(&self, s: impl FnOnce() -> String) {
        use std::io::Write;
        let p = self.hub.dir.join(format!("{}.log", hex(&self.setup.id)));
        if fs::metadata(&p).is_ok_and(|m| m.len() > 2 << 20) { let _ = fs::rename(&p, p.with_extension("log-before")); }
        if let Ok(mut f) = File::options().append(true).create(true).open(&p) { let _ = writeln!(f, "{} {}", now() / 1000, s()); }
    }
    fn names(&self) -> BTreeMap<u64, String> { lock(&self.hub.names).iter().map(|n| (*n.0, n.1.1.clone())).collect() }
    fn begin(&mut self) -> Res<bool> {
        if self.eng.is_some() { return Ok(true); }
        // it could not write any more: as soon as it can again, it goes on
        if self.full_up {
            if self.full_disk() { sooner(&mut self.again, Duration::from_secs(5)); return Ok(false); }
            (self.full_up, self.retry, self.tries) = (false, None, 0);
        }
        if self.retry.is_some_and(|t| t > Instant::now()) { return Ok(false); }
        let tally = self.hub.dir.join(format!("{}.count", hex(&self.setup.id)));
        match RealDisk::open(&self.setup.path, self.setup.id, &tally) {
            Ok((mut core, plans, mut disk)) => {
                self.log(|| format!("begins: {} files, {} plans, joining {}", core.index.len(), plans.len(), core.joining));
                disk.told = File::options().append(true).create(true).open(self.hub.dir.join(format!("{}.log", hex(&self.setup.id)))).ok();
                core.names = self.names();
                core.me = self.hub.me;
                core.keep = self.setup.keeps();
                core.gives = self.setup.mode == Mode::Give;
                core.kept = self.kept();
                core.never_kept(&skipped);
                core.leave_out(Skip::new(&self.setup.skip));
                let mut e = Engine::open(core, plans, disk, new_life(self.hub.me))?;
                if self.setup.mode == Mode::Give { e.heard = true; }
                e.portion = (200, Duration::from_secs(1));
                self.sums.clear();
                self.parts = vec![[0; 16]; 256];
                for (i, r) in &e.core.recs { let s = r.digest(i); xor(&mut self.parts[i[0] as usize], &s); self.sums.insert(*i, s); }
                e.core.tell.clear();
                // the clock went on while this was not running
                // if it says that the question comes from the future, it was wrong then or is wrong now, and nothing is known about the age
                let age = u64::try_from(now().saturating_sub(e.core.asked.since)).map_or(3600, |n| n / 1_000_000_000).min(3600);
                self.eng = Some(e);
                self.begun = Instant::now();
                self.eng_since = Some(self.begun);
                self.settled = false;
                self.grew = Instant::now().checked_sub(Duration::from_secs(age)).unwrap_or_else(Instant::now);
                self.vanished_at.clear();
                self.note_vanished(self.grew);
                self.ask();
                (self.away, self.trouble, self.full, self.apply) = (false, None, Some(Instant::now()), Some(Instant::now()));
                // what it was told and had not written down yet is gone
                for f in self.friends.values_mut() { f.compared = false; f.sent.clear(); f.said = None; f.told = [0; 16]; f.refused.clear(); }
                let tx = self.tx.clone();
                self.watch = Watch::start(&self.setup.path, move |c| tx.send(match c { Some(p) => Cmd::Changed(p), None => Cmd::Look }).is_ok());
                self.stale = true;
                Ok(true)
            }
            Err(why) => {
                self.away = why == Refuse::NotThere;
                self.tell_rest();
                if !self.away { self.trouble = Some(format!("{why:?}")); }
                self.watch = None;
                self.try_later();
                self.stale = true;
                Ok(false)
            }
        }
    }
    /// After something failed: soon again, and ever more slowly while it goes on failing. A disk can stay full for days.
    fn try_later(&mut self) {
        // it went well for a while in between
        if self.eng_since.is_some_and(|t| t.elapsed() > Duration::from_secs(120)) { self.tries = 0; }
        self.eng_since = None;
        self.full_up = !self.away && self.full_disk();
        let t = Duration::from_secs(if self.away { 5 } else { (3u64 << self.tries.min(7)).min(300) });
        self.tries += !self.away as u32;
        self.retry = Some(Instant::now() + t);
        sooner(&mut self.again, t + Duration::from_millis(10));
    }
    /// How often to look through everything even if the system reported nothing. Once more soon after the start, to be sure.
    fn every(&self) -> Duration { if self.watch.as_ref().is_some_and(|w| w.alive()) { if self.begun.elapsed() < Duration::from_secs(90) { Duration::from_secs(60) } else { EVERY } } else { Duration::from_secs(30) } }
    fn due(t: &mut Option<Instant>) -> bool { if t.is_some_and(|x| x <= Instant::now()) { *t = None; true } else { false } }
    fn work(&mut self) -> Res<()> {
        Self::due(&mut self.again);
        if self.setup.paused {
            // a person may want to rename or move the folder now, and Windows allows that only if nothing in it is open
            if let Some(e) = self.eng.as_mut().filter(|_| !self.loose) { e.save(false)?; self.loose = e.disk.let_go(&self.hub.dir.join("in-use")).is_ok(); self.watch = None; self.stale = true; }
            self.soon = None; self.full = None; self.apply = None; self.thin = None; self.swept = None; self.tell_rest(); return Ok(());
        }
        if !self.begin()? { self.soon = None; self.full = None; self.apply = None; return Ok(()); }
        self.compare();
        // nobody is left to hear from
        // or everybody there is has only just come: then nobody knows more than the others. Whoever only receives never tells what it
        // knows, so nobody waits for it, not even while it is away
        let new = |d: &u64| self.friends.get(d).is_some_and(|f| f.joined && f.ignorant && f.peer.as_ref().is_some_and(|p| p.alive.load(Relaxed)));
        let all_new = self.setup.heard_of.iter().all(|d| self.setup.receives(*d)) && self.setup.with.iter().all(|d| self.setup.receives(*d) || new(d));
        if all_new { if let Some(e) = &mut self.eng { if !e.heard { e.heard = true; self.full = Some(Instant::now()); } } }
        // whoever deletes all and writes it anew, as many programs do, needs seconds for it, not minutes
        if let Some(e) = &mut self.eng { let soon = Duration::from_secs(self.hub.calm.load(Relaxed).min(120)); e.core.young = Some(self.vanished_at.iter().filter(|v| v.1.elapsed() < soon).map(|v| *v.0).collect()); }
        let mut looked = None;
        let joining = self.eng.as_ref().is_some_and(|e| e.core.joining);
        let whole = Self::due(&mut self.full);
        if whole { self.soon = None; self.paths.clear(); looked = Some(self.look_at_all()?); } else if Self::due(&mut self.soon) {
            let p: Vec<String> = std::mem::take(&mut self.paths).into_iter().collect();
            self.log(|| format!("glance at {}", p.iter().take(20).cloned().collect::<Vec<_>>().join(" | ")));
            let Some(e) = &mut self.eng else { return Ok(()) };
            let these = p.clone();
            looked = Some(match if p.len() > 3000 || self.going + self.odd > 0 { None } else { e.glance(&p)? } { Some(l) => { if l.apart > 0 { self.apart = self.apart.max(l.apart); sooner(&mut self.full, Duration::from_secs(20)); } if l.unread > 0 { self.paths.extend(p); } for x in &these { let k = key(x); self.waiting.retain(|w| { let w = key(w); w != k && !w.starts_with(&format!("{k}/")) }); } self.waiting.extend(l.waiting.iter().cloned()); l } None => self.look_at_all()? });
        }
        if let Some(l) = looked {
            self.note_vanished(Instant::now());
            self.log(|| format!("looked: {} changes, {} missing, {} not readable", l.changes, l.asked + l.held, l.unread));
            if l.unread == 0 { self.first_unread = None; } else {
                // a file that is just being saved: soon again, and slower if a program holds on to it for long
                let t = self.first_unread.get_or_insert_with(Instant::now).elapsed();
                sooner(if self.paths.is_empty() { &mut self.full } else { &mut self.soon }, (t / 4).clamp(Duration::from_millis(25), Duration::from_secs(30)));
            }
            if l.changes > 0 { self.stubborn = Duration::from_millis(250); self.work_soon(Duration::from_millis(5)); }
            if !self.eng.as_ref().is_some_and(|e| e.core.joining) { let new = self.new_here(); self.first = false; if joining || new { self.work_soon(Duration::ZERO); } }
            let t = self.every();
            sooner(&mut self.full, t);
            self.stale = true;
            // now that it is known what was only moved or put back
            if whole && self.eng.is_some() { if let Some((shown, keep)) = self.answer.take() { if let Some(e) = &mut self.eng {
                let shown = if keep.is_some() { shown } else { e.core.asked.files.keys().cloned().collect() };
                let n = e.answer(&shown, &|k| keep.as_ref().is_none_or(|x| x.contains(&mark(k))))?;
                self.log(|| format!("answered: of {} files {n} are deleted", shown.len()));
                self.work_soon(Duration::ZERO);
            } } }
            self.ask();
            self.tell_done();
        }
        self.spread();
        if Self::due(&mut self.apply) { self.do_all()?; }
        if Self::due(&mut self.swept) { self.sweep(); }
        if self.full.is_none() { let t = self.every(); sooner(&mut self.full, t); }
        if Self::due(&mut self.thin) {
            sooner(&mut self.thin, Duration::from_secs(6 * 3600));
            if let Some(e) = &mut self.eng { let most = (e.disk.room() / 4).clamp(1 << 30, 100 << 30); e.disk.thin(180, most, self.vanished.as_ref().map(|v| v.when))?; }
        }
        Ok(())
    }
    /// Since when each file is asked about. What was not among them before vanished at `when`.
    fn note_vanished(&mut self, when: Instant) {
        let Some(e) = &self.eng else { return };
        let mut old = std::mem::take(&mut self.vanished_at);
        self.vanished_at = e.core.asked.files.values().map(|x| (x.id, x.hash)).map(|k| (k, old.remove(&k).unwrap_or(when))).collect();
    }
    /// A yes that was not carried out yet does not wait: until then the person may have thought better of it. The question stays.
    fn no_yes(&mut self) { if self.answer.as_ref().is_some_and(|a| a.1.is_some()) { self.answer = None; } }
    fn look_at_all(&mut self) -> Res<Learned> {
        let Some(e) = &mut self.eng else { return Ok(Learned::default()) };
        let there = e.disk.there()?;
        self.log(|| format!("look at everything, there {there}"));
        let Some(e) = &mut self.eng else { return Ok(Learned::default()) };
        if !there { self.gone_away(); return Ok(Learned::default()); }
        e.impatient = self.first_unread.is_some_and(|t| t.elapsed() > Duration::from_secs(8));
        // so many within ten minutes are rarely meant, and all of them never without a question
        self.recent.retain(|r| r.0.elapsed() < Duration::from_secs(600));
        let (all, before) = (e.core.index.len(), self.recent.iter().map(|r| r.1).sum::<usize>());
        let mut limit = ((all + before) / 4).max(20).saturating_sub(before);
        if all > 2 { limit = limit.min(all - 1); }
        // what vanishes soon after a question belongs to it
        let still = !e.core.asked.files.is_empty() && self.grew.elapsed() < Duration::from_secs(self.hub.calm.load(Relaxed));
        // and damage belongs to a question about damage, however slowly more of it comes
        let more = if e.core.odd.is_empty() { Damage::Hold } else { Damage::Ask(now()) };
        e.damage = more;
        let mut l = if still { e.ask(now())? } else { e.scan(0)? };
        if l.held > limit { l = e.ask(now())?; }
        if l.held > 0 {
            // something is being deleted. Only when no more goes is it clear how much it is
            if self.going == l.held && self.odd == l.odd { l = e.scan(limit)?; self.going = 0; if l.held > 0 { l = e.ask(now())?; } } else { self.going = l.held; l.held = 0; sooner(&mut self.full, Duration::from_millis(200)); }
        } else { self.going = 0; }
        if l.odd > 0 {
            // one damaged file is an everyday thing. Many within ten minutes are a question, and whether it is many shows only when no
            // more come
            // the same file again and again is one file
            self.ruined.retain(|_, t| t.elapsed() < Duration::from_secs(600));
            let before = self.ruined.keys().filter(|k| !e.held().contains(*k)).count();
            let many = l.odd + before >= DAMAGED;
            if many || self.odd == l.odd {
                e.damage = if many { Damage::Ask(now()) } else { Damage::Let };
                if !many { self.ruined.extend(e.held().iter().map(|k| (k.clone(), Instant::now()))); }
                // whoever ruins many has also deleted what is missing
                let m = if many || still { e.ask(now())? } else { e.scan(if self.going > 0 { 0 } else { limit })? };
                if many { self.going = 0; }
                e.damage = Damage::Hold;
                l = Learned { changes: l.changes + m.changes, deleted: l.deleted + m.deleted, asked: l.asked + m.asked, held: 0, ..m };
                if m.held > 0 { sooner(&mut self.full, Duration::from_millis(200)); }
                if many { (self.grew, self.earlier) = (Instant::now(), self.earlier.max(before)); }
                self.odd = l.odd;
                if l.odd > 0 { sooner(&mut self.full, Duration::from_millis(200)); }
            } else { self.odd = l.odd; sooner(&mut self.full, Duration::from_millis(200)); }
        } else { self.odd = 0; }
        if l.asked > 0 { self.grew = Instant::now(); }
        if l.deleted > 0 { self.recent.push((Instant::now(), l.deleted)); }
        let old = std::mem::take(&mut self.left);
        self.left = l.left.iter().take(10_000).map(|p| (p.clone(), old.get(p).copied().unwrap_or_else(Instant::now))).collect();
        if !self.left.is_empty() { sooner(&mut self.again, Duration::from_secs(21)); }
        (self.waiting, self.dark, self.twice, self.apart) = (l.waiting.iter().cloned().collect(), l.dark.iter().take(200).cloned().collect(), l.twice.iter().take(200).cloned().collect(), l.apart);
        Ok(l)
    }
    /// The drive is not there any more: nothing is known about what lies on it, and that is said at once.
    /// Whether it does not work because nothing more can be written.
    fn full_disk(&self) -> bool { sys::free(&self.setup.path).is_ok_and(|n| n < ROOM) || sys::free(&self.hub.dir).is_ok_and(|n| n < 1 << 20) }
    fn gone_away(&mut self) {
        self.no_yes();
        (self.eng, self.watch, self.away, self.settled, self.stale, self.placing) = (None, None, true, false, true, 0);
        sooner(&mut self.again, Duration::from_secs(5));
        self.tell_rest();
    }
    /// Tells the others that this device cannot say what it has.
    fn tell_rest(&mut self) {
        let sum = self.sum();
        for p in self.online() {
            let Some(f) = self.friends.get_mut(&p.id) else { continue };
            let said = (sum, f.told, u64::MAX, 0, 0, u64::MAX);
            if f.said != Some(said) { f.said = Some(said); p.say(&Msg::Done { f: self.setup.id, sum, told: f.told, waits: u64::MAX, left_out: 0, bytes: 0, short: 0, rests: true }); }
        }
    }
    /// So many files vanished at once: the person is asked, on every device, or there is nothing to ask any more.
    fn ask(&mut self) {
        let Some(c) = self.eng.as_ref().map(|e| &e.core) else { return };
        let a = &c.asked;
        if a.files.is_empty() { self.earlier = 0; }
        if a.files.is_empty() && self.vanished.is_none() { return; }
        let v = Vanished { device: self.hub.me, files: a.files.len(), damaged: c.odd.keys().filter(|at| a.files.contains_key(*at)).count(), earlier: self.earlier, bytes: a.files.values().map(|e| e.size).sum(), names: a.files.values().take(200).map(|e| e.path.clone()).collect(), when: a.since, what: marks(c) };
        if self.vanished.as_ref() == Some(&v) { return; }
        self.vanished = (v.files > 0).then_some(v.clone());
        self.show(); // at once: nobody may read here that all is well while the others are already asked
        for p in self.online() { p.say(&Msg::Vanished { f: self.setup.id, v: v.clone() }); }
    }
    /// The same contents on this device, to show them.
    fn shown_here(&self, list: Vec<Lost>) -> Vec<Gone> {
        let wanted: HashSet<Hash> = list.iter().map(|l| l.3).collect();
        let here: HashMap<Hash, &String> = self.eng.iter().flat_map(|e| e.core.index.values()).filter(|e| wanted.contains(&e.hash)).map(|e| (e.hash, &e.path)).collect();
        list.into_iter().map(|(path, size, time, h, damaged)| Gone { here: here.get(&h).map(|p| p.to_string()), path, size, time, damaged }).collect()
    }
    /// Tells the others how far this device is.
    /// What is known has changed, so what is missing here has to be worked out anew. Until then nobody is told that all is here.
    fn work_soon(&mut self, t: Duration) { self.settled = false; sooner(&mut self.apply, t); }
    fn tell_done(&mut self) {
        if self.setup.paused { return; }
        let Some(e) = &self.eng else { return };
        let (left_out, short, joining) = (e.core.left_out as u64, e.disk.short_of_room, e.core.joining);
        // in the midst of it only how much is still to come can be said, and not that nothing is
        if !joining && !self.settled && self.to_come().0 == 0 { return; }
        let (sum, waits, bytes) = (self.sum(), if joining { u64::MAX } else { (self.to_come().0 + self.undone.len() + self.going + self.odd + e.core.asked.files.len() + e.disk.hollow.len()) as u64 }, self.to_come().1);
        self.told_at = Instant::now();
        for p in self.online() {
            let Some(f) = self.friends.get_mut(&p.id) else { continue };
            let said = (sum, f.told, waits, left_out, bytes, short);
            if f.said != Some(said) { f.said = Some(said); p.say(&Msg::Done { f: self.setup.id, sum, told: f.told, waits, left_out, bytes, short, rests: false }); }
        }
    }
    /// Files and bytes that are still to come. A file that has come and only has to be put in its place counts half: so the number goes down
    /// evenly, and it is never none before the last one is in its place.
    fn to_come(&self) -> (usize, u64) {
        let (n, bytes) = self.wants.values().filter(|w| !w.came).fold((0, 0u64), |n, w| (n.0 + 1, n.1.saturating_add(w.item.size)));
        (n + (self.wants.len() - n + self.placing).div_ceil(2), bytes.saturating_sub(lock(&self.moving).values().map(|m| m.done).sum()))
    }
    /// Tells the others what is new here.
    fn spread(&mut self) {
        let Some(e) = &mut self.eng else { return };
        let news = std::mem::take(&mut e.core.tell);
        if news.is_empty() { return; }
        for i in &news {
            let s = e.core.recs.get(i).map_or([0; 16], |r| r.digest(i));
            let old = self.sums.insert(*i, s).unwrap_or([0; 16]);
            xor(&mut self.parts[i[0] as usize], &old);
            xor(&mut self.parts[i[0] as usize], &s);
        }
        self.stale = true;
        if self.tells() { let all: Vec<Id> = news.into_iter().collect(); for p in self.online() { self.know(&p, &all, false); } }
    }
    fn know(&mut self, p: &Arc<Peer>, ids: &[Id], answer: bool) {
        let (sum, new) = (self.sum(), self.new_here());
        let (Some(e), Some(f)) = (&mut self.eng, self.friends.get_mut(&p.id)) else { return };
        let mut todo: Vec<Id> = ids.iter().filter(|i| answer || self.sums.get(*i) != f.sent.get(*i)).copied().collect();
        if todo.is_empty() && !answer { return; }
        // what is there comes before what is gone: if the line breaks in between, nobody knows of a move only that the old place is empty
        todo.sort_by_key(|i| e.core.recs.get(i).is_some_and(|r| !r.is_somewhere()));
        let at: HashMap<Hash, String> = if todo.len() < 200 { let w: HashSet<Id> = todo.iter().copied().collect(); e.core.index.values().filter(|x| w.contains(&x.id)).map(|x| (x.hash, x.path.clone())).collect() } else { HashMap::new() };
        let mut room = 1usize << 20;
        // whoever has not heard from somebody who knows the folder says what it has heard, but not that this is all
        let knows = (e.heard || !e.core.joining) && !new;
        loop {
            let rest = todo.split_off(todo.len().min(2000));
            let (mut recs, mut small) = (vec![], vec![]);
            for i in &todo {
                let Some(r) = e.core.recs.get(i) else { continue };
                // small contents travel along, so that a note is there with the first message
                for (_, b) in &r.body.live { if b.size <= 16_384 && b.size as usize <= room { if let Some(b) = at.get(&b.hash).and_then(|p| read_small(&mut e.disk, p, &b.hash)) { room -= b.len(); small.push(b); } } }
                recs.push((*i, r.clone()));
                if let Some(s) = self.sums.get(i) { f.sent.insert(*i, *s); }
            }
            if !recs.is_empty() && e.told().is_err() { return; } // it cannot be written down: then nothing goes on here in any case
            if !p.say(&Msg::Know { f: self.setup.id, recs, small, sum: (rest.is_empty() && knows).then_some(sum), answer: answer && knows && rest.is_empty() }) { return; }
            if rest.is_empty() { return; }
            todo = rest;
        }
    }
    /// Whether this device has heard from somebody who knows the folder, or knows it itself.
    fn knows(&self) -> bool { self.eng.as_ref().is_some_and(|e| e.heard || !e.core.joining) }
    /// This device brought the folder and has not looked through it yet. What it says before that is not all there is: another device
    /// that has just said yes would take everything that comes later for news.
    fn new_here(&self) -> bool { self.first && self.eng.as_ref().is_some_and(|e| !e.core.joining && e.watch.quiet) }
    /// With every device that has just come: find out where the two differ.
    fn compare(&mut self) {
        if self.new_here() { return; }
        let knows = self.knows();
        for p in self.online() {
            let f = self.friends.entry(p.id).or_default();
            if f.compared { continue; }
            f.compared = true;
            (f.said, f.recheck, f.answered) = (None, None, false);
            f.refused.clear();
            p.say(&Msg::Sums { f: self.setup.id, sums: self.parts.clone(), knows });
            if let Some(v) = &self.vanished { p.say(&Msg::Vanished { f: self.setup.id, v: v.clone() }); }
            self.work_soon(Duration::from_millis(1));
        }
        // it said it is done, but knows something else than this device, and nothing has come since
        let mine = self.sum();
        for p in self.online() {
            let Some(f) = self.friends.get_mut(&p.id) else { continue };
            if Self::due(&mut f.recheck) && f.has.is_some_and(|h| h.0 != mine) { p.say(&Msg::Sums { f: self.setup.id, sums: self.parts.clone(), knows }); }
            if let Some(t) = f.recheck { sooner(&mut self.again, t.saturating_duration_since(Instant::now())); }
        }
    }
    fn do_all(&mut self) -> Res<()> {
        let Some(e) = &mut self.eng else { return Ok(()) };
        e.disk.short_of_room = 0;
        let a = e.apply()?;
        if a.away { self.gone_away(); return Ok(()); }
        self.undone = a.undone;
        (self.settled, self.placing) = (!a.more, a.left);
        if a.more { sooner(&mut self.apply, Duration::ZERO); }
        // something is in the way: again and again, but not all the time
        if a.done > 0 { self.stubborn = Duration::from_millis(250); }
        if a.look { sooner(&mut self.full, self.stubborn); }
        // what is still missing
        let mut old = std::mem::take(&mut self.wants);
        for i in a.wanted { let w = old.remove(&i.hash).unwrap_or(Want { item: i.clone(), lacked: BTreeSet::new(), from: None, asked: Instant::now(), not_before: Instant::now(), rounds: 0, came: false, fails: 0, rest: 0, tired: BTreeMap::new() }); self.wants.insert(i.hash, Want { item: i, came: false, ..w }); }
        for (h, w) in old { if w.from.is_some() && lock(&self.moving).contains_key(&h) { self.wants.insert(h, w); } }
        self.ask(); // perhaps somebody else has deleted some of them
        self.spread();
        self.fetch();
        // a file that a program holds on to: again in a while
        if a.waiting.is_empty() && a.look { sooner(&mut self.apply, self.stubborn.max(Duration::from_secs(2))); }
        if a.look { self.stubborn = (self.stubborn * 2).min(Duration::from_secs(60)); }
        self.tell_done();
        self.stale = true;
        Ok(())
    }
    /// What arrived for versions that nobody needs any more goes.
    fn sweep(&mut self) {
        let Some(e) = &mut self.eng else { return };
        let here: HashSet<Hash> = e.core.index.values().map(|x| x.hash).collect();
        let mut needed: HashSet<Hash> = e.core.recs.values().flat_map(|r| r.body.live.iter().map(|b| b.1.hash)).filter(|h| !here.contains(h)).collect();
        needed.extend(lock(&self.moving).keys().copied());
        let _ = e.disk.sweep(&|h| needed.contains(h));
    }
    /// Asks for what is missing: small things many at once, large ones one conversation each, the newest first.
    fn fetch(&mut self) {
        let online: Vec<Arc<Peer>> = self.online();
        // if the folder is on no other device any more, nobody can have it
        if self.wants.is_empty() || online.is_empty() && !(self.setup.with.is_empty() && self.setup.heard_of.is_empty()) { return; }
        // only those that keep the folder can have it
        let keep: Vec<Arc<Peer>> = online.iter().filter(|p| self.friends.get(&p.id).is_some_and(|f| f.joined)).cloned().collect();
        let now = Instant::now();
        let everybody = self.setup.heard_of.is_empty() && self.setup.with.iter().all(|d| online.iter().any(|p| p.id == *d));
        let mut order: Vec<Hash> = vec![];
        let mut under_way: BTreeMap<u64, u64> = BTreeMap::new();
        for (h, w) in &mut self.wants {
            if w.came { continue; } // it is here, and only has to be put in its place
            // a question that was never answered is asked again
            if let Some(d) = w.from { if w.item.size <= SMALL && w.asked.elapsed() > Duration::from_secs(90) { *w.tired.entry(d).or_default() += 1; w.later(0); } }
            if let Some(d) = w.from { if w.item.size <= SMALL { *under_way.entry(d).or_default() += w.item.size + 100; } } else if w.not_before > now { sooner(&mut self.apply, w.not_before - now); } else { order.push(*h); }
        }
        order.sort_by_key(|h| { let i = &self.wants[h].item; (i.size > SMALL, std::cmp::Reverse(i.mtime)) });
        let mut small: BTreeMap<u64, Vec<Hash>> = BTreeMap::new();
        let mut give_up = vec![];
        let (room, mut short) = (self.eng.as_ref().map_or(0, |e| e.disk.room()), false);
        for h in order {
            let w = &self.wants[&h];
            // whoever could not give it is asked last: one that is paused or silent must not stand in front of the others
            let Some(p) = keep.iter().filter(|p| !w.lacked.contains(&p.id)).min_by_key(|p| (self.friends.get(&p.id).is_some_and(|f| f.rests), w.tired.get(&p.id).copied().unwrap_or(0))) else {
                // nobody who is here has it. If everybody is here, it was written over before anyone could fetch it
                if everybody && w.rounds >= 3 { give_up.push(h); } else if let Some(w) = self.wants.get_mut(&h) { w.lacked.clear(); w.rounds += 1; w.later(2); sooner(&mut self.apply, Duration::from_secs(2)); }
                continue;
            };
            let (item, from) = (w.item.clone(), p.id);
            if item.size <= SMALL {
                if room < item.size + ROOM { short = true; continue; }
                let sum = under_way.entry(from).or_default();
                if *sum > 4 << 20 { continue; }
                *sum += item.size + 100;
                small.entry(from).or_default().push(h);
            } else {
                let pace = self.hub.traffic.pace.load(Relaxed);
                if pace == Pace::Small as u8 || lock(&self.moving).contains_key(&h) { continue; }
                let Some(turn) = Turn::take(&self.hub, self.setup.id, if pace == Pace::Full as u8 { LARGE } else { 1 }) else { continue };
                if !self.fetch_large(p, &item, turn) { continue; }
            }
            if let Some(w) = self.wants.get_mut(&h) { (w.from, w.asked) = (Some(from), now); }
        }
        // the notebook must always have room left to write in
        if short { if let Some(e) = &mut self.eng { e.disk.short_of_room = e.disk.short_of_room.max(ROOM); } self.stale = true; sooner(&mut self.apply, ROOM_AGAIN); }
        for (d, want) in small { if let Some(p) = online.iter().find(|p| p.id == d) { p.say(&Msg::GetSmall { f: self.setup.id, want }); } }
        if let (Some(e), false) = (&mut self.eng, give_up.is_empty()) { let mut lost = vec![];
            for h in give_up {
                e.core.give_up(&h);
                let Some(w) = self.wants.remove(&h) else { continue };
                lost.push(format!("{} {}", w.item.path, &hex(&h)[..8]));
                // unless an older version of it stays
                if !e.core.recs.get(&w.item.id).is_some_and(|r| e.core.is_somewhere(r)) { self.lost.push(w.item.path); self.stale = true; }
                // or a person wanted just these back: then it is said, as long as nothing else becomes of the file
                else if e.watch.is_put_back(&w.item.id) { if let Some(x) = e.core.index.values().find(|x| x.id == w.item.id && x.main) { self.in_vain.push((x.path.clone(), x.hash)); self.stale = true; } }
                e.watch.in_vain(&w.item.id);
            }
            let n = self.lost.len().saturating_sub(200);
            self.lost.drain(..n);
            let n = self.in_vain.len().saturating_sub(200);
            self.in_vain.drain(..n);
             e.core.tell.extend(e.core.new_recs.iter()); self.work_soon(Duration::from_millis(10)); self.log(|| format!("nobody has these any more: {}", lost.join(" | "))); }
    }
    fn fetch_large(&mut self, p: &Arc<Peer>, item: &Item, mut turn: Turn) -> bool {
        let Some(e) = &mut self.eng else { return false };
        if e.disk.room() < item.size.saturating_add(sys::spare(&self.setup.path, item.size)) { e.disk.short_of_room = item.size; self.stale = true; sooner(&mut self.apply, ROOM_AGAIN); return false; }
        // an older version of the same file is the best start
        let base = e.core.index.values().filter(|x| x.id == item.id).max_by_key(|x| x.size).map(|x| x.path.clone()).and_then(|q| e.disk.open_file(&q).ok());
        let (out, rest, hash, chan) = (e.disk.arriving(&item.hash), e.disk.unfinished(&item.hash), item.hash, p.next.fetch_add(1, Relaxed));
        let mut s = p.open(chan, true, self.halt.clone());
        if !p.say(&Msg::Get { f: self.setup.id, hash, chan }) { return false; }
        turn.used = true;
        let (d, path) = (p.id, item.path.clone());
        self.log(|| format!("asks {d} for {path} {}, {} bytes", &hex(&hash)[..8], item.size));
        lock(&self.moving).insert(hash, Moving { path: item.path.clone(), done: 0, size: item.size });
        let (tx, moving, from, size_of) = (self.tx.clone(), self.moving.clone(), p.id, item.size);
        thread::spawn(move || {
            let size = |p: &Path| fs::metadata(p).map(|m| m.len()).unwrap_or(0);
            // what an interrupted try left is used again; of two, the longer one
            let tidy = || { if size(&out) > size(&rest) { let _ = fs::remove_file(&rest); let _ = fs::rename(&out, &rest); } else { let _ = fs::remove_file(&out); } };
            tidy();
            let src = |f: Option<File>| -> Box<dyn zoom::Src> { match f.and_then(|f| OnDisk::new(f).ok()) { Some(d) => Box::new(d), None => Box::new(Vec::new()) } };
            let r = (|| {
                let (old, part) = (src(base), src(File::open(&rest).ok()));
                let mut f = File::options().read(true).write(true).create(true).truncate(true).open(&out)?;
                zoom::recv(&mut s, &*old, &*part, &mut f, &hash, size_of, &mut |done, _| if let Some(m) = lock(&moving).get_mut(&hash) { m.done = done; })?;
                // it is still open: to look at its beginning costs nothing now
                let mut b = vec![];
                Ok::<_, io::Error>({ use io::{Read, Seek}; f.rewind().and_then(|_| (&mut f).take(crate::odd::HEAD as u64).read_to_end(&mut b)).ok().map(|_| crate::odd::all(size_of, &b)) })
            })();
            if r.is_err() { tidy(); }
            lock(&moving).remove(&hash);
            let _ = tx.send(Cmd::Arrived(hash, r.is_ok(), r.ok().flatten(), from));
            drop(s);
            drop(turn); // the next folder may fetch one now
        });
        true
    }

    fn take(&mut self, c: Cmd) -> Res<()> {
        // what a person wants to have done in a paused folder is written down there, so it is opened once more for a moment
        if self.loose && matches!(c, Cmd::BringBack(_) | Cmd::Repair(_) | Cmd::Choose(..) | Cmd::Undo(_) | Cmd::KeepBoth(_)) { (self.eng, self.loose) = (None, false); self.begin()?; }
        match c {
            Cmd::Stop => {}
            Cmd::Changed(p) => {
                for p in p {
                    if let Some(w) = working(&p) {
                        // not kept, but it is said that it is here
                        let there = fs::symlink_metadata(self.setup.path.join(w)).is_ok();
                        if there { self.left.entry(w.into()).or_insert_with(Instant::now); sooner(&mut self.again, Duration::from_secs(21)); } else { self.left.remove(w); }
                        self.stale = true;
                    } else if !p.is_empty() && !skipped(&p) { self.paths.insert(p); }
                }
                if !self.paths.is_empty() { sooner(&mut self.soon, Duration::from_millis(15)); }
            }
            Cmd::Look => { (self.full, self.retry) = (Some(Instant::now()), None); }
            Cmd::Here(p) => {
                let id = p.id;
                let f = self.friends.entry(p.id).or_default();
                f.joined = lock(&p.keeps).contains(&self.setup.id);
                let same = f.peer.as_ref().is_some_and(|x| Arc::ptr_eq(x, &p));
                if !same || !f.compared { (f.compared, f.has, f.ignorant, f.rests, f.said) = (false, None, false, false, None); f.sent.clear(); }
                // what was asked over the line before will not be answered any more
                if !same { for w in self.wants.values_mut() { if w.from == Some(p.id) { w.from = None; } } f.peer = Some(p); }
                for w in self.wants.values_mut() { w.tired.remove(&id); if w.fails > 0 { (w.fails, w.not_before) = (0, Instant::now()); } }
                self.stale = true;
                sooner(&mut self.again, Duration::ZERO);
            }
            Cmd::Gone(d) => { self.which.retain(|w| w.0 != d); if let Some(f) = self.friends.get_mut(&d) { f.peer = None; f.compared = false; f.asks = None; f.rests = false; } for w in self.wants.values_mut() { if w.from == Some(d) { w.from = None; } } self.stale = true; self.work_soon(Duration::from_millis(50)); }
            Cmd::Names => { let n = self.names(); if let Some(e) = &mut self.eng { e.core.names = n; } self.work_soon(Duration::ZERO); self.stale = true; }
            Cmd::Set(s) => { let was = self.setup.paused; if s.paused { self.no_yes(); }
                // it lies somewhere else now, or means something else here: it begins anew with what is written down
                if s.receives != self.setup.receives || s.path != self.setup.path {
                    self.no_yes();
                    // also what it heard a moment ago: what was deleted elsewhere and is only kept here goes to all from now on, and
                    // without that news it would count as deleted here too
                    if let Some(e) = self.eng.as_mut().filter(|_| !self.loose) { if let Err(e) = e.save(false) { self.log(|| format!("could not write down what was new: {}", e.0)); } }
                    (self.eng, self.watch, self.retry, self.tries, self.away, self.trouble, self.settled, self.placing) = (None, None, None, 0, false, None, false, 0);
                    self.first = true;
                }
                // it goes on after a pause: as at a start
                if self.loose && !s.paused { (self.eng, self.watch, self.retry, self.tries, self.settled, self.placing, self.first) = (None, None, None, 0, false, 0, true); }
                self.loose &= s.paused && self.eng.is_some();
                if let Some(e) = &mut self.eng { e.core.leave_out(Skip::new(&s.skip)); }
                // shared with somebody again: what happened in between is not known there
                for d in s.with.difference(&self.setup.with) { let f = self.friends.entry(*d).or_default(); (f.compared, f.has, f.said) = (false, None, None); f.joined = f.peer.as_ref().is_some_and(|p| lock(&p.keeps).contains(&self.setup.id)); f.sent.clear(); }
                for d in self.setup.with.difference(&s.with) { if let Some(f) = self.friends.get_mut(d) { (f.has, f.asks, f.joined) = (None, None, false); } for w in self.wants.values_mut() { if w.from == Some(*d) && w.item.size <= SMALL { w.from = None; } } }
                let was = (was, std::mem::replace(&mut self.setup, s).skip);
                let kept = self.kept(); if let Some(e) = &mut self.eng { e.core.kept = kept; } if was.0 && !self.setup.paused { (self.thin, self.swept) = (Some(Instant::now() + Duration::from_secs(300)), Some(Instant::now() + Duration::from_secs(30))); }
                if was != (self.setup.paused, self.setup.skip.clone()) { self.full = Some(Instant::now()); for f in self.friends.values_mut() { f.compared = false; } } self.stale = true; sooner(&mut self.again, Duration::ZERO); }
            Cmd::Get(d, hash, mut s) => {
                // whatever goes wrong: the conversation ends when `s` goes, and the other side asks again later
                if s.peer.traffic.open.load(Relaxed) > MANY || self.setup.paused || !self.begin()? || !self.online().iter().any(|p| p.id == d) { return Ok(()); }
                let id = self.setup.id;
                let Some(e) = &mut self.eng else { return Ok(()) };
                let at = e.core.index.values().find(|x| x.hash == hash).map(|x| x.path.clone());
                // it is coming here right now: soon, but not yet
                if lock(&self.moving).get(&hash).is_some_and(|m| m.done > 0) { return Ok(()); }
                if at.is_none() && e.disk.aside(&hash).is_none() && !e.core.joining { s.peer.say(&Msg::Lack { f: id, hash }); return Ok(()); }
                let f = at.and_then(|q| e.disk.open_file(&q).ok()).or_else(|| e.disk.aside(&hash).and_then(|q| File::open(q).ok()));
                let Some(src) = f.and_then(|f| OnDisk::new(f).ok()) else { return Ok(()) };
                thread::spawn(move || { let _ = zoom::send(&mut s, &src, &hash); });
            }
            Cmd::From(d, Msg::GetSmall { f, want }) if self.setup.paused => if let Some(p) = lock(&self.hub.peers).get(&d) { p.say(&Msg::Small { f, got: vec![], lack: vec![], later: want }); },
            // to show what is asked about, and to take an answer, needs no work on the folder
            Cmd::From(d, m @ (Msg::Which { .. } | Msg::These { .. } | Msg::Allow { .. })) if self.setup.paused && self.eng.is_some() => self.hear(d, m)?,
            Cmd::From(..) if self.setup.paused => {}
            Cmd::Fetch => self.fetch(),
            Cmd::Allow { when, what, keep } => {
                let Some(c) = self.eng.as_ref().map(|e| &e.core).filter(|c| !c.asked.files.is_empty() && c.asked.since == when) else { return Ok(()) };
                let a = &c.asked;
                // a yes counts for what the person was shown; a no can do no harm, so it counts for all that is missing by now
                let keep: Option<BTreeSet<Sum>> = keep.map(|k| k.into_iter().collect());
                if let Some(k) = &keep { if marks(c) != what || !k.is_empty() && !k.is_subset(&a.files.keys().map(|x| mark(&x.0)).collect()) { self.stale = true; return Ok(()); } }
                // paused, before the yes arrived
                if keep.is_some() && self.setup.paused { self.stale = true; return Ok(()); }
                // if several people answer at the same time, whatever one of them wants to keep stays
                let shown = a.files.keys().cloned().collect();
                let keep = match self.answer.take() { Some((_, None)) => None, Some((_, Some(x))) => keep.map(|k| &k | &x), None => keep };
                self.answer = Some((shown, keep));
                self.full = Some(Instant::now());
            }
            Cmd::Which(v, after, most, to) => if v.device == self.hub.me {
                let Some(a) = self.eng.as_ref().map(|e| &e.core).filter(|c| c.asked.since == v.when && marks(c) == v.what) else { return Ok(()) };
                let _ = to.send(self.shown_here(part(a, after.as_deref(), most)));
            } else if let Some(p) = self.friends.get(&v.device).and_then(|f| f.peer.clone()).filter(|p| p.alive.load(Relaxed)) {
                p.say(&Msg::Which { f: self.setup.id, when: v.when, what: v.what, after: after.clone(), most });
                // only one waits for the same part; whoever asked before has long stopped waiting
                self.which.retain(|w| (w.0, w.1, &w.2) != (v.device, v.when, &after));
                if self.which.len() > 50 { self.which.remove(0); }
                self.which.push((v.device, v.when, after, to));
            }
            Cmd::History(path, after, most, to) => {
                let k = key(&path);
                let mut v: Vec<Old> = self.eng.iter().flat_map(|e| e.disk.past.iter()).filter(|(_, p)| k.is_empty() || key(&p.path) == k || key(&p.path).starts_with(&format!("{k}/"))).map(|(n, p)| Old { n: *n, past: p.clone() }).collect();
                v.retain(|o| after.is_none_or(|a| (o.past.when, o.n) < a));
                v.sort_by_key(|o| std::cmp::Reverse((o.past.when, o.n)));
                v.truncate(most);
                let _ = to.send(v);
            }
            Cmd::Diary(before, most, to) => {
                let Some(e) = &self.eng else { return Ok(()) };
                let marks: Vec<(u64, u64)> = lock(&self.hub.names).keys().chain(&self.setup.with).chain([&self.hub.me]).collect::<BTreeSet<_>>().into_iter().map(|d| (0x4000 | mark_of(*d), *d)).collect();
                // two devices with the same mark: then nobody is named
                let whose = |m: u64| { let mut all = marks.iter().filter(|x| x.0 == m); match (all.next(), all.next()) { (Some(x), None) => x.1, _ => 0 } };
                let t = now();
                let some: Vec<&Sitting> = e.disk.diary.0.range(..before.unwrap_or(u64::MAX)).rev().take(most.min(500)).map(|x| x.1).collect();
                let steps: Vec<&Step> = some.iter().flat_map(|s| s.steps.values().flatten()).collect();
                let mut left = e.as_left(&steps).into_iter();
                let _ = to.send(some.into_iter().map(|s| {
                    let mut h = Happened { n: s.n, device: whose(s.mark), time: s.time, growing: s.goes_on(t), undoes: s.undoes, ..Happened::default() };
                    let undone = e.disk.diary.undone(s.n);
                    h.undone = undone.len();
                    let mut names = vec![];
                    for x in s.steps.values().flatten() {
                        match x.what() { What::Made => h.made += 1, What::Changed => h.changed += 1, What::Renamed => h.renamed += 1, What::Deleted => h.deleted += 1 }
                        let Some(f) = x.now.as_ref().or(x.was.as_ref()) else { continue };
                        h.bytes += f.size;
                        names.push((s.last.get(&x.id).copied().unwrap_or(0), f.path.clone(), x.what()));
                        let back = left.next().unwrap_or(false);
                        // what was undone and then done once more belongs to the newer entry
                        h.back += (back && !undone.contains(&x.id)) as usize;
                        h.since += (!back && !undone.contains(&x.id)) as usize;
                    }
                    names.sort_by(|a, b| (b.0, &a.1).cmp(&(a.0, &b.1)));
                    h.names = names.into_iter().take(200).map(|x| (x.1, x.2)).collect();
                    h
                }).collect());
            }
            Cmd::Happened(n, after, most, to) => {
                let Some((e, s)) = self.eng.as_ref().and_then(|e| Some((e, e.disk.diary.0.get(&n)?))) else { let _ = to.send(None); return Ok(()) };
                let steps: Vec<&Step> = s.steps.values().flatten().collect();
                // what is in history, by its contents; of several the newest, but the same file's own one first
                let ids: BTreeSet<Id> = steps.iter().map(|x| x.id).collect();
                let mut past: HashMap<Hash, u64> = HashMap::new();
                for own in [false, true] { for (n, p) in &e.disk.past { if ids.contains(&p.id) == own { past.insert(p.hash, *n); } } }
                let undone = e.disk.diary.undone(n);
                let here: HashSet<Hash> = e.core.index.values().filter(|x| ids.contains(&x.id)).map(|x| x.hash).collect();
                let mut all: Vec<Did> = steps.iter().zip(e.as_left(&steps)).filter_map(|(x, back)| {
                    let f = x.now.as_ref().or(x.was.as_ref())?;
                    let was = x.was.as_ref().filter(|w| x.now.is_some() && w.path != f.path).map(|w| w.path.clone());
                    let old = x.was.as_ref().filter(|w| x.now.as_ref().is_none_or(|n| n.hash != w.hash)).and_then(|w| past.get(&w.hash)).copied();
                    let new = x.now.as_ref().filter(|n| !here.contains(&n.hash)).and_then(|n| past.get(&n.hash)).copied();
                    Some(Did { path: f.path.clone(), was, what: x.what(), size: f.size, back: back && !undone.contains(&x.id), old, new })
                }).filter(|d| after.as_ref().is_none_or(|a| d.path > *a)).collect();
                all.sort_by(|a, b| (&a.path, a.what).cmp(&(&b.path, b.what)));
                let most = most.max(1);
                if all.len() > most { let last = all[most - 1].path.clone(); let n = all.iter().take_while(|d| d.path <= last).count(); all.truncate(n); }
                let _ = to.send(Some(all));
            }
            Cmd::Traces(to) => {
                // the time first: whatever is done later is later than that
                let until = now();
                let Some(e) = self.eng.as_ref().filter(|e| !self.setup.paused && e.all_noted()) else { return Ok(()) };
                let done = e.disk.traces.iter().filter(|t| t.0 >= until - REMEMBER).cloned().collect();
                let coming = e.watch.coming().filter(|p| !e.core.index.contains_key(&key(p))).map(String::from).collect::<Vec<_>>();
                let Some(e) = &mut self.eng else { return Ok(()) };
                let _ = to.send(Traces { root: self.setup.path.clone(), until, done, coming: coming.iter().map(|p| e.disk.lies_at(p)).collect() });
            }
            Cmd::PutBack(n, only, to) => {
                if self.setup.paused || self.setup.keeps() || !self.begin()? { let _ = to.send(None); return Ok(()); }
                // what a person did here a moment ago counts too
                let Some(e) = &mut self.eng else { return Ok(()) };
                let Some(s) = e.disk.diary.0.get(&n) else { let _ = to.send(None); return Ok(()) };
                let paths: Vec<String> = s.steps.values().flatten().flat_map(|x| [&x.was, &x.now]).flatten().map(|f| f.path.clone()).collect();
                let seen = if paths.len() > 3000 { None } else { e.glance(&paths)? };
                let seen = match seen { Some(l) => l, None => self.look_at_all()? };
                // somebody is just saving these: they have been changed since, even if nobody can read them yet
                let busy: HashSet<String> = seen.waiting.iter().map(|p| key(p)).collect();
                if !busy.is_empty() { sooner(&mut self.full, Duration::from_millis(100)); }
                let Some(e) = &mut self.eng else { return Ok(()) };
                let Some(s) = e.disk.diary.0.get(&n).cloned() else { let _ = to.send(Some(PutBack::default())); return Ok(()) };
                let steps: Vec<&Step> = s.steps.values().flatten().filter(|x| only.as_ref().is_none_or(|o| x.now.as_ref().or(x.was.as_ref()).is_some_and(|f| o.contains(&key(&f.path))))).collect();
                let quiet: Vec<&Step> = steps.iter().copied().filter(|x| !x.now.as_ref().is_some_and(|f| busy.contains(&key(&f.path)))).collect();
                let have: HashSet<Hash> = e.disk.past.values().map(|p| p.hash).chain(e.core.index.values().map(|x| x.hash)).collect();
                let ok = e.put_back(&quiet, n)?;
                let mut done = quiet.iter().zip(ok).filter(|x| x.1).map(|x| std::ptr::from_ref::<Step>(x.0)).collect::<HashSet<_>>();
                let mut r = PutBack::default();
                for x in &steps {
                    let Some(name) = x.now.as_ref().or(x.was.as_ref()).map(|f| f.path.clone()) else { continue };
                    if !done.remove(&std::ptr::from_ref::<Step>(x)) { r.since += 1; if r.names_since.len() < 200 { r.names_since.push(name); } continue; }
                    r.back += 1;
                    if x.was.as_ref().is_some_and(|w| !have.contains(&w.hash)) { r.coming += 1; if r.names_coming.len() < 200 { r.names_coming.push(name); } }
                }
                self.work_soon(Duration::ZERO);
                self.show(); // before the answer: whoever has it may not read here that all is well as long as nothing is done yet
                let _ = to.send(Some(r));
            }
            Cmd::BringBack(n) => if let Some(e) = &mut self.eng {
                if let Some(p) = e.disk.past.get(&n).cloned().filter(|_| e.disk.out(n).exists()) { e.bring_back(p.id, &p.path, Body { hash: p.hash, size: p.stat.size, mtime: now(), by: self.hub.me })?; }
                self.work_soon(Duration::ZERO);
            },
            Cmd::Repair(path) => { if let Some(e) = &mut self.eng { e.repair(&path)?; } self.full = Some(Instant::now()); self.work_soon(Duration::ZERO); }
            Cmd::Keeps(d, yes) => { let f = self.friends.entry(d).or_default(); if f.joined != yes { (f.joined, self.stale) = (yes, true); if !yes { (f.has, f.lacks, f.asks, f.compared) = (None, None, None, false); } else if !f.compared { sooner(&mut self.again, Duration::ZERO); } } }
            Cmd::Choose(d, main_goes, to) => {
                let Some(e) = &mut self.eng else { return Ok(()) };
                let is = |p: &str, h: &Hash| e.core.index.get(&key(p)).filter(|x| x.hash == *h);
                let (Some(m), Some(o)) = (is(&d.main, &d.hashes.0), is(&d.other, &d.hashes.1)) else { return Ok(()) };
                if m.id != o.id || !m.main || o.main { return Ok(()); }
                let x = if main_goes { m } else { o };
                let (path, by) = (x.path.clone(), e.core.recs.get(&x.id).and_then(|r| r.body.live.iter().find(|b| b.1.hash == x.hash)).map_or(0, |b| b.1.by));
                // a safe copy never throws away what it was given: there both stay, and the one that was made here gets a name of its own
                let given = e.core.given(&key(&path));
                let undo = if given { e.both(&d.other)?; None } else { e.discard(&path)?.map(|n| Undo { n, by }) };
                self.work_soon(Duration::ZERO);
                self.show();
                let _ = to.send(undo);
            }
            Cmd::Undo(u) => if let Some(e) = &mut self.eng {
                if let Some(p) = e.disk.past.get(&u.n).cloned() { e.core.again(p.id, &p.path, Body { hash: p.hash, size: p.stat.size, mtime: p.stat.mtime, by: u.by }); }
                e.core.tell.extend(e.core.new_recs.iter());
                self.work_soon(Duration::ZERO);
            },
            Cmd::KeepBoth(other) => { if let Some(e) = &mut self.eng { e.both(&other)?; } self.work_soon(Duration::ZERO); }
            Cmd::Arrived(h, ok, all, from) => {
                if !ok { self.log(|| format!("{} did not come from {from}", &hex(&h)[..8])); }
                sooner(&mut self.swept, Duration::from_secs(30));
                let ok = match (ok, &mut self.eng) { (true, Some(e)) => { if let Some(a) = all { e.disk.can_be(h, a); } e.disk.arrived(&h)? } _ => false };
                if let Some(w) = self.wants.get_mut(&h) { if w.from == Some(from) { w.from = None; }
                    w.came = ok;
                    // it said that it does not have it: no failure, the next one is asked at once
                    if !ok && w.lacked.contains(&from) { w.later(0); sooner(&mut self.apply, Duration::from_millis(20)); }
                    else if !ok {
                        // if nothing more came this time, the next try waits longer
                        let n = self.eng.as_ref().and_then(|e| fs::metadata(e.disk.unfinished(&h)).ok()).map_or(0, |m| m.len());
                        if n <= w.rest { *w.tired.entry(from).or_default() += 1; }
                        (w.fails, w.rest) = (if n > w.rest { 0 } else { w.fails + 1 }, n);
                        w.later(1 << w.fails.min(5));
                        let t = w.not_before - Instant::now();
                        sooner(&mut self.apply, t);
                    }
                }
                self.work_soon(Duration::from_millis(20));
            }
            Cmd::From(d, m) => self.hear(d, m)?,
        }
        Ok(())
    }
    fn hear(&mut self, d: u64, m: Msg) -> Res<()> {
        let ready = self.begin()?;
        let Some(p) = self.online().into_iter().find(|p| p.id == d) else { return Ok(()) };
        if !ready { if let Msg::GetSmall { f, want } = m { p.say(&Msg::Small { f, got: vec![], lack: vec![], later: want }); } return Ok(()); }
        let (hears, tells, id) = (self.hears(), self.tells(), self.setup.id);
        let Some(e) = &mut self.eng else { return Ok(()) };
        match m {
            Msg::Hello { .. } | Msg::Get { .. } | Msg::Peeked { .. } => {}
            Msg::Vanished { mut v, .. } => {
                (v.device, self.stale) = (d, true);
                v.names.truncate(200);
                for n in &mut v.names { *n = n.chars().take(4000).collect(); }
                if let Some(f) = self.friends.get_mut(&d) { f.asks = (v.files > 0).then_some(v); }
            }
            Msg::Allow { when, what, keep, .. } => self.take(Cmd::Allow { when, what, keep })?,
            Msg::Which { when, what, after, most, .. } => { let c = &e.core; p.say(&Msg::These { f: id, when, list: (c.asked.since == when && marks(c) == what).then(|| part(c, after.as_deref(), most)), after }); }
            Msg::These { when, after, list, .. } => if let Some(i) = self.which.iter().position(|w| w.0 == d && w.1 == when && w.2 == after) {
                let to = self.which.remove(i).3;
                if let Some(mut l) = list { l.truncate(2000); for x in &mut l { x.0 = x.0.chars().take(4000).collect(); } let _ = to.send(self.shown_here(l)); }
            },
            Msg::Peek { f } => { let all = e.core.index.values().map(|x| (like(&x.path, x.size), x.size)).collect(); p.say(&Msg::Peeked { f, all }); }
            Msg::Know { recs, small, sum, answer, .. } => {
                if !hears { return Ok(()); }
                let live: HashSet<Hash> = if e.disk.room() < 2 * ROOM { HashSet::new() } else { recs.iter().filter(|r| !e.core.left_out_there(&r.1)).flat_map(|r| r.1.body.live.iter().map(|b| b.1.hash)).collect() };
                for b in small { let h = *blake3::hash(&b).as_bytes(); if live.contains(&h) && e.disk.aside(&h).is_none() { e.disk.arrived_small(&b)?; } }
                let mut refused = std::mem::take(&mut self.friends.entry(d).or_default().refused);
                for (i, r) in &recs { if safe_rec(r) { e.core.merge(*i, r); refused.remove(i); } else if refused.len() < 10_000 { refused.insert(*i); } }
                e.core.tell.extend(e.core.new_recs.iter());
                let f = self.friends.entry(d).or_default();
                for (i, r) in &recs { f.sent.insert(*i, r.digest(i)); }
                // as long as anything of it was not believed, this device does not have all that the other one has
                if let Some(s) = sum { f.told = if refused.is_empty() { s } else { [0; 16] }; }
                f.refused = refused;
                self.spread();
                let same = sum == Some(self.sum());
                if let Some(e) = &mut self.eng { if (answer || same) && !e.heard {
                    e.heard = true;
                    if e.core.joining { self.full = Some(Instant::now()); }
                    // whoever waits for somebody who knows can ask here now
                    for f in self.friends.values_mut().filter(|f| f.ignorant) { f.compared = false; }
                    sooner(&mut self.again, Duration::ZERO);
                } }
                self.work_soon(Duration::from_millis(5));
            }
            Msg::Sums { sums, knows, .. } => {
                // it has just begun with this folder, or wants to be sure: it is told again how far this device is, and what is asked here
                let Some(f) = self.friends.get_mut(&d) else { return Ok(()) };
                (f.said, f.ignorant) = (None, !knows);
                let unanswered = !f.answered;
                self.work_soon(Duration::from_millis(5));
                let v = self.vanished.clone().unwrap_or(Vanished { device: self.hub.me, files: 0, damaged: 0, earlier: 0, bytes: 0, names: vec![], when: 0, what: [0; 16] });
                p.say(&Msg::Vanished { f: id, v });
                if sums.len() != 256 { return Ok(()); }
                if !tells { p.say(&Msg::Lists { f: id, lists: vec![] }); }
                let differ: Vec<u8> = (0..=255u8).filter(|i| sums[*i as usize] != self.parts[*i as usize]).collect();
                let lists = differ.into_iter().map(|b| { let mut lo = [0; 16]; lo[0] = b; let mut hi = [255; 16]; hi[0] = b; (b, self.sums.range(lo..=hi).map(|(i, s)| (*i, *s)).collect()) }).collect();
                if tells { p.say(&Msg::Lists { f: id, lists }); }
                // what this device asked before may have come while the other one was paused or had no drive, and nobody answered
                let mine = self.knows();
                if (unanswered || knows && !mine) && !self.new_here() { p.say(&Msg::Sums { f: id, sums: self.parts.clone(), knows: mine }); }
            }
            Msg::Lists { lists, .. } => {
                if let Some(f) = self.friends.get_mut(&d) { f.answered = true; }
                let (mut ask, mut give) = (vec![], vec![]);
                for (b, theirs) in lists {
                    let theirs: HashMap<Id, Sum> = theirs.into_iter().collect();
                    for (i, s) in &theirs { if self.sums.get(i) != Some(s) { ask.push(*i); } }
                    let mut lo = [0; 16]; lo[0] = b;
                    let mut hi = [255; 16]; hi[0] = b;
                    for (i, s) in self.sums.range(lo..=hi) { if theirs.get(i) != Some(s) { give.push(*i); } }
                }
                if tells && !give.is_empty() { if let Some(f) = self.friends.get_mut(&d) { for i in &give { f.sent.remove(i); } } self.know(&p, &give, false); }
                if hears { p.say(&Msg::Ask { f: id, ids: ask }); }
            }
            Msg::Ask { ids, .. } => if tells { self.know(&p, &ids, true); },
            Msg::GetSmall { mut want, .. } => {
                // a few at a time: meanwhile the others are heard, and the one who asked sees that it goes on
                let rest = want.split_off(want.len().min(200));
                let these: HashSet<Hash> = want.iter().copied().collect();
                let at: HashMap<Hash, String> = e.core.index.values().filter(|x| x.size <= SMALL && these.contains(&x.hash)).map(|x| (x.hash, x.path.clone())).collect();
                let (mut got, mut lack, mut later, mut sum) = (vec![], vec![], vec![], 0);
                for h in want {
                    let b = at.get(&h).and_then(|q| read_small(&mut e.disk, q, &h)).or_else(|| e.disk.aside(&h).and_then(|q| fs::read(q).ok()).filter(|b| b.len() as u64 <= SMALL && *blake3::hash(b).as_bytes() == h));
                    match b { Some(b) => { sum += b.len(); got.push(b) } None => if at.contains_key(&h) || e.core.joining || lock(&self.moving).get(&h).is_some_and(|m| m.done > 0) { later.push(h) } else { lack.push(h) } }
                    if sum > 512 << 10 { p.say(&Msg::Small { f: id, got: std::mem::take(&mut got), lack: vec![], later: vec![] }); sum = 0; }
                }
                p.say(&Msg::Small { f: id, got, lack, later });
                if !rest.is_empty() { let _ = self.tx.send(Cmd::From(d, Msg::GetSmall { f: id, want: rest })); }
            }
            Msg::Small { got, lack, later, .. } => {
                for b in got { let h = *blake3::hash(&b).as_bytes(); if let Some(w) = self.wants.get(&h).filter(|_| e.disk.aside(&h).is_none()) { e.disk.arrived_small_from(&b, Some(w.item.mtime))?; } if let Some(w) = self.wants.get_mut(&h) { (w.from, w.came) = (None, true); } }
                self.stale = true;
                // the rest is on its way too
                for w in self.wants.values_mut().filter(|w| w.from == Some(d)) { w.asked = Instant::now(); }
                for h in lack { if let Some(w) = self.wants.get_mut(&h) { w.from = None; w.lacked.insert(d); } }
                // another one may have it at once
                for h in later { if let Some(w) = self.wants.get_mut(&h) { let n = w.tired.entry(d).or_default(); *n += 1; let n = *n; w.later(if n > 1 { 3 } else { 0 }); } }
                self.work_soon(Duration::from_millis(20));
            }
            Msg::Lack { hash, .. } => {
                if let Some(w) = self.wants.get_mut(&hash) {
                    w.lacked.insert(d);
                    // the end of the conversation was noticed before this answer, and counted as a failure
                    if w.from.is_none() && !w.came && w.fails > 0 { w.fails -= 1; w.later(0); sooner(&mut self.apply, Duration::from_millis(20)); }
                }
                self.log(|| format!("{d} does not have {}", &hex(&hash)[..8])); }
            Msg::Done { sum, told, waits, left_out, bytes, short, rests, .. } => {
                let mine = self.sum();
                let give = self.setup.receives(d);
                let f = self.friends.entry(d).or_default();
                f.has = Some((sum, told, waits, left_out));
                (f.lacks, f.short, f.rests) = ((waits != u64::MAX).then_some((waits, bytes)), short, rests);
                if rests { f.recheck = None; return Ok(()); }
                self.stale = true;
                if waits == 0 && (sum == mine || give && told == mine) { f.last = now(); }
                if sum != mine && tells && hears && !give {
                    // if asking changed nothing, the next question waits longer
                    f.tries = if (f.tries.0, f.tries.1) == (sum, mine) { (sum, mine, f.tries.2 + 1) } else { (sum, mine, 0) };
                    let t = Duration::from_millis(800 << f.tries.2.min(8));
                    f.recheck = Some(Instant::now() + t);
                    sooner(&mut self.again, t + Duration::from_millis(10));
                }
            }
        }
        Ok(())
    }
    /// It has all that is kept here.
    /// `gets`: it only receives, so it may know more than this device.
    fn level(f: &Friend, sum: &Sum, gets: bool) -> bool { f.has.is_some_and(|h| h.2 == 0 && (h.0 == *sum || gets && h.1 == *sum)) }
    fn show(&mut self) { self.show_if(true); }
    /// `all`: whatever is known is worked in. If not, nothing is said of being done.
    fn show_if(&mut self, all: bool) {
        (self.shown, self.stale) = (Instant::now(), false);
        let (files, bytes) = self.to_come();
        let sum = self.sum();
        let names = self.names();
        let keep = self.setup.keeps();
        // while something here is not looked at or not readable, nobody can say that another device has it all
        let sure = !self.setup.paused && !self.away && self.trouble.is_none() && !self.first && self.waiting.is_empty() && self.dark.is_empty() && self.twice.is_empty() && self.left.is_empty() && self.apart == 0 && self.going + self.odd == 0 && self.paths.is_empty() && self.eng.as_ref().is_some_and(|e| e.disk.hollow.is_empty());
        if (files > 0 || !lock(&self.moving).is_empty()) && self.told_at.elapsed() > Duration::from_secs(1) { self.tell_done(); }
        let with: Vec<With> = self.setup.with.iter().map(|d| {
            let f = self.friends.get(d);
            // while files are asked about over there, they are missing there, whatever it said before
            let has_all = sure && f.filter(|f| f.joined && f.asks.is_none()).and_then(|f| f.has).is_some() && f.is_some_and(|f| Self::level(f, &sum, self.setup.receives(*d)));
            With { receives: self.setup.receives(*d), joined: f.is_some_and(|f| f.joined), lacks: f.and_then(|f| f.lacks), short: f.map_or(0, |f| f.short), left_out: f.and_then(|f| f.has).map_or(0, |h| h.3), resting: f.is_some_and(|f| f.rests && f.joined && f.peer.is_some()), device: *d, name: names.get(d).cloned().unwrap_or_default(), here: f.is_some_and(|f| f.peer.as_ref().is_some_and(|p| p.alive.load(Relaxed))), has_all, last: f.map_or(0, |f| f.last.max(0)) }
        }).collect();
        let moving: Vec<Moving> = lock(&self.moving).values().cloned().collect();
        let mut s = State { with, moving, receives: keep, ..State::default() };
        if let Some(e) = &self.eng {
            s.files = e.core.index.len() as u64;
            s.happened = e.disk.noted;
            s.bytes = e.core.index.values().map(|x| x.size).sum();
            s.apart = self.apart as u64;
            // to count these takes a while in a large folder, so not at each step of a long copy
            if keep && (self.placing == 0 && self.wants.is_empty() || self.extra.1.elapsed() > Duration::from_secs(5)) { self.extra = (e.core.extra() as u64, Instant::now()); }
            s.extra = if keep { self.extra.0 } else { 0 };
            let say = |v: &[String], why| v.iter().map(|p| Stuck { path: p.clone(), why }).collect::<Vec<_>>();
            // whatever lies here again is not lost
            self.lost.retain(|p| !e.core.index.contains_key(&key(p)));
            self.in_vain.retain(|(p, h)| e.core.index.get(&key(p)).is_some_and(|x| x.hash == *h));
            s.lost = self.lost.iter().chain(self.in_vain.iter().map(|x| &x.0)).cloned().collect();
            s.stuck = e.disk.hollow.iter().map(|p| Stuck { path: p.clone(), why: Reason::Zeros }).collect();
            if self.first_unread.is_some_and(|t| t.elapsed() > Duration::from_secs(20)) { s.stuck.extend(self.waiting.iter().filter(|p| !e.disk.hollow.contains(*p)).map(|p| Stuck { path: p.clone(), why: Reason::Busy })); }
            s.stuck.extend(say(&self.dark, Reason::Link));
            s.stuck.extend(say(&self.twice, Reason::Capitals));
            s.stuck.extend(self.left.iter().filter(|l| l.1.elapsed() > Duration::from_secs(20)).take(200).map(|l| Stuck { path: l.0.clone(), why: Reason::Working }));
            if self.stubborn > Duration::from_secs(4) { let known: BTreeSet<String> = s.stuck.iter().map(|x| x.path.clone()).collect(); s.stuck.extend(say(&self.undone, Reason::NoPlace).into_iter().filter(|x| !known.contains(&x.path)).take(200)); }
            for x in e.core.index.values().filter(|x| !x.main) {
                let Some(m) = e.core.index.values().find(|m| m.main && m.id == x.id) else { continue };
                let by = e.core.recs.get(&x.id).and_then(|r| r.body.live.iter().find(|b| b.1.hash == x.hash)).map_or(0, |b| b.1.by);
                s.doubles.push(Double { main: m.path.clone(), other: x.path.clone(), from: names.get(&by).cloned().unwrap_or_default(), times: (m.mtime, x.mtime), sizes: (m.size, x.size), hashes: (m.hash, x.hash) });
            }
        }
        s.vanished = self.vanished.iter().cloned().chain(self.friends.iter().filter(|f| self.setup.with.contains(f.0)).filter_map(|f| f.1.asks.clone())).collect();
        let gone: usize = s.vanished.iter().map(|v| v.files).fold(0, usize::saturating_add);
        let off = |w: &With| !w.here || !w.joined || w.resting;
        let quiet = |x: &Stuck| matches!(x.why, Reason::Link | Reason::Working);
        s.now = if self.setup.paused { Now::Paused } else if self.away { if sys::drive_there(&self.setup.path) { Now::NotFound } else { Now::DriveAway } } else if let Some(t) = &self.trouble { if self.full_disk() { Now::NoRoom(ROOM) } else { Now::Trouble(t.clone()) } } else if gone > 0 { Now::Vanished(gone) }
            else if let Some(n) = self.eng.as_ref().map(|e| e.disk.short_of_room).filter(|n| *n > 0) { Now::NoRoom(n) } else if self.first { if !self.knows() && s.with.iter().all(off) { Now::Alone } else { Now::Looking } } else if files > 0 { Now::Coming { files, bytes } }
            else if s.stuck.iter().any(|x| !quiet(x)) { Now::Held(s.stuck.iter().filter(|x| !quiet(x)).count()) } else if s.with.iter().all(off) { Now::Alone }
            else if self.settled && self.waiting.is_empty() && self.undone.is_empty() && self.going + self.odd == 0 && (keep || s.with.iter().all(|w| off(w) || self.friends.get(&w.device).is_some_and(|f| Self::level(f, &sum, self.setup.receives(w.device))))) { Now::Same } else { Now::Giving };
        if !s.moving.is_empty() { self.stale = true; }
        if !all && s.now == Now::Same { self.stale = true; return; }
        // whoever is asked whether to take this folder wants to know how much is in it
        let ask: Vec<u64> = s.with.iter().filter(|w| w.here && !w.joined).map(|w| w.device).collect();
        let tell = !self.first && !ask.is_empty() && self.offered.is_none_or(|o| (o.0, o.1) != (s.files, s.bytes) && o.2.elapsed() > Duration::from_secs(60));
        if tell { self.offered = Some((s.files, s.bytes, Instant::now())); }
        let mut st = lock(&self.state);
        if *st != s { *st = s; drop(st); let _ = lock(&self.hub.events).send(Event::Changed(self.setup.id)); } else { drop(st); }
        if tell { let hub = Hub(self.hub.clone()); for p in ask { let p = lock(&self.hub.peers).get(&p).cloned(); if let Some(p) = p { hub.greet(&p); } } }
    }
}
/// The right to fetch one large file. Given back when it goes, and then the next folder is told.
struct Turn { hub: Arc<Shared>, folder: Fid, used: bool }
impl Turn {
    fn take(hub: &Arc<Shared>, folder: Fid, most: usize) -> Option<Turn> { hub.traffic.fetching.try_update(Relaxed, Relaxed, |n| (n < most).then_some(n + 1)).ok()?; Some(Turn { hub: hub.clone(), folder, used: false }) }
}
impl Drop for Turn {
    fn drop(&mut self) {
        self.hub.traffic.fetching.fetch_sub(1, Relaxed);
        if !self.used { return; } // nothing was fetched: nobody has to try again because of this
        let all = lock(&self.hub.folders);
        let after = (std::ops::Bound::Excluded(self.folder), std::ops::Bound::Unbounded);
        for (_, f) in all.range::<Fid, _>(after).chain(all.range::<Fid, _>(..=self.folder)) { let _ = f.tx.send(Cmd::Fetch); }
    }
}
/// Every file below this place, with its length, without what is never kept.
fn walk(root: &Path, skip: &Skip, f: &mut dyn FnMut(&str, u64)) {
    let mut todo = vec![(root.to_path_buf(), String::new())];
    while let Some((d, at)) = todo.pop() {
        for (n, k, s) in sys::list(&d).unwrap_or_default() {
            let Some(name) = n.to_str() else { continue };
            let path = if at.is_empty() { name.to_string() } else { format!("{at}/{name}") };
            if whose(&at, name) != Whose::Person || skip.has(&path) { continue; }
            match k { Kind::File => f(&path, s.size), Kind::Dir => todo.push((d.join(name), path)), Kind::Other => {} }
        }
    }
}
/// A short fingerprint of a name and a length.
fn like(path: &str, size: u64) -> u64 { let mut h = blake3::Hasher::new(); h.update(key(path).as_bytes()).update(&[0]).update(&size.to_le_bytes()); u64::from_le_bytes(h.finalize().as_bytes()[..8].try_into().unwrap_or_default()) }
fn read_small(d: &mut RealDisk, path: &str, h: &Hash) -> Option<Vec<u8>> {
    use std::io::Read;
    let mut b = vec![];
    d.open_file(path).ok()?.take(SMALL + 1).read_to_end(&mut b).ok()?;
    (blake3::hash(&b).as_bytes() == h).then_some(b)
}
/// What another device says is checked before it is believed: a path must stay inside the folder and out of its hidden part.
fn safe_rec(r: &Rec) -> bool {
    r.place.live.iter().all(|p| {
        let (Place::At { path, .. } | Place::Gone { path, .. }) = &p.1;
        fits(path) && !(cfg!(windows) && path.starts_with('\\'))
    }) && r.place.live.len().max(r.body.live.len()).max(r.time.live.len()) <= 300 // more versions of one file than that are nonsense
}
