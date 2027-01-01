//! What is where (contract 1.24): which of his devices keeps which folder, set from any of them, and folders that land
//! by themselves on the device he wished them on. CONTRACT.md, "What is where".
//!
//! **A wish is a state, not an order.** For each folder and device the newest one counts, every own device keeps them
//! all and tells them on, and each carries out what concerns it as often as it looks. So a wish reaches a device that
//! was away for a month, through any other one, and a stop in the middle loses nothing.
//!
//! **From afar only the careful way works.** No message can name a place; a place with files in it is asked about; and
//! what was only received here, or kept as a safe copy, takes part in deletions again only by a tap on this very device.

use std::{
    collections::{BTreeMap, HashMap, HashSet},
    fs::{self, File},
    io::{self, Write},
    path::{Path, PathBuf},
    sync::{Arc, Mutex},
    thread,
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};

use joyportal_contract::{
    DeviceId, Id, Kind,
    messages::{DeviceKind, FolderHere, FolderWish, FoldersHere},
    names::Name,
    wire::{Line, List},
};
use joyportal_link::{Talk, lock};
use joyportal_sync::{
    disk::{RealDisk, SIDE},
    hub::{Fid, Hub, Mode, Now, Offer, Setup, State},
};
use serde_json::{Value, json};

use crate::{
    bell::Bell,
    core::{Inner, hex, unhex},
    folders::{hub_of, number, own},
};

const FILE: &str = "folder_wishes.json";
const SAID: &str = "folder_map.json";
/// How a folder was kept here, in its own hidden folder: it goes where the folder goes, and outlives this app.
const HOW: &str = "portal.json";
/// The number of a wish is the time it was made, ms since 1970, and higher than any before it. One further above the
/// highest known one, and the time, than this (12 days) counts as that much above it: whoever says a huge number gains
/// nothing by it, and nobody is locked out.
const STEP: u64 = 1 << 30;
/// Wishes that are kept. Fifty folders on twenty devices are a thousand.
const WISHES: usize = 8_000;
/// As many folders as one message can name.
const NAMED: usize = 128;
/// So many offers of one device are looked at.
const OFFERS: usize = 256;
/// So many land from one device in a day without asking.
const IN_A_DAY: usize = 20;
const DAY_MS: u64 = 24 * 3600 * 1000;
/// More than this asks first on a phone.
const BIG: u64 = 2_000_000_000;
/// So much stays free, or a tenth of the drive if that is less.
const FREE: u64 = 10_000_000_000;
/// Between two words about our folders: when what is going on is another thing, and when only the numbers moved.
const SOON: Duration = Duration::from_secs(3);
const CALMLY: Duration = Duration::from_secs(10);
/// How long the last words of others may be unsaved: losing them costs nothing.
const UNSAVED: Duration = Duration::from_secs(60);

/// What he wants of one folder on one device. The later is the more careful one: at the same number it counts.
#[derive(Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Debug)]
pub(crate) enum Want {
    On,
    Receive,
    Off,
}

impl Want {
    fn word(self) -> &'static str {
        match self {
            Want::On => "on",
            Want::Receive => "receive",
            Want::Off => "off",
        }
    }

    fn read(s: &str) -> Option<Want> {
        [Want::On, Want::Receive, Want::Off].into_iter().find(|w| w.word() == s)
    }
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
struct Wish {
    want: Want,
    n: u64,
    by: DeviceId,
    /// It is about this device and was made on it: his yes to what is only done here with one.
    here: bool,
    /// That device was removed or made a guest after this wish: it says nothing any more, also when the device is his
    /// again. Known on this device alone; whoever hears of the removal does the same.
    void: bool,
}

/// How a device keeps a folder.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
enum How {
    Same = 1,
    Receives = 2,
    Gives = 3,
    Copy = 4,
}

impl How {
    const ALL: [How; 4] = [How::Same, How::Receives, How::Gives, How::Copy];

    fn of(f: &Setup) -> How {
        match f.mode {
            Mode::Same if f.receives => How::Receives,
            Mode::Same => How::Same,
            Mode::Give => How::Gives,
            Mode::Keep => How::Copy,
        }
    }

    fn word(self) -> &'static str {
        ["same", "receives", "gives", "copy"][self as usize - 1]
    }

    /// What was wished, where nobody ever said it.
    fn wanted(self) -> Want {
        if self == How::Receives { Want::Receive } else { Want::On }
    }

    /// Whether what was wished is so.
    fn is(self, want: Want) -> bool {
        match want {
            Want::Off => false,
            Want::On => self != How::Receives,
            Want::Receive => self != How::Same,
        }
    }

    /// Nothing that is deleted elsewhere goes here.
    fn careful(self) -> bool {
        matches!(self, How::Receives | How::Copy)
    }
}

/// What is going on with it there. The first that applies.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
enum Is {
    Same = 1,
    Working = 2,
    Waits = 3,
    Asks = 4,
    Room = 5,
    Paused = 6,
    Missing = 7,
    Stuck = 8,
    Counting = 9,
}

impl Is {
    const ALL: [Is; 9] = [
        Is::Same,
        Is::Working,
        Is::Waits,
        Is::Asks,
        Is::Room,
        Is::Paused,
        Is::Missing,
        Is::Stuck,
        Is::Counting,
    ];

    fn word(self) -> &'static str {
        ["same", "working", "waits", "asks", "room", "paused", "missing", "stuck", "working"][self as usize - 1]
    }
}

/// One folder on one device, as that device said it.
#[derive(Clone, PartialEq, Debug)]
struct Here {
    id: Fid,
    name: String,
    how: How,
    now: Is,
    files: u64,
    bytes: u64,
    behind: u64,
}

impl Here {
    /// All there will be, once somebody has counted.
    fn whole(&self) -> Option<u64> {
        match (self.now, self.behind, self.files) {
            (Is::Counting, ..) => None,
            (_, 0, _) => Some(self.bytes),
            (_, _, 0) => None,
            (_, behind, files) => {
                Some(self.bytes.saturating_add((self.bytes as u128 * behind as u128 / files as u128) as u64))
            }
        }
    }
}

/// How much is in a folder, and until when that was so, ms since 1970.
#[derive(Clone, Copy, PartialEq, Debug)]
struct Count {
    files: u64,
    bytes: u64,
    behind: u64,
    at: u64,
}

/// The last word of another device about its folders.
#[derive(Clone, Default)]
struct Word {
    /// When it was known to be so, ms since 1970. It is so now as long as that device is connected.
    at: u64,
    all: Vec<Here>,
    /// What it does not keep yet, because its person is asked first. Not on the disk: it says so again when it is here.
    asks: Vec<(Fid, String)>,
    /// What it had counted before, of those it counts again now. One that is not here was never counted to the end.
    before: BTreeMap<Fid, Count>,
}

impl Word {
    /// How much is there. `None` as long as nobody knows: what a device says while it counts is no number.
    fn count(&self, f: &Here) -> Option<Count> {
        if f.now == Is::Counting {
            return self.before.get(&f.id).copied();
        }
        Some(Count { files: f.files, bytes: f.bytes, behind: f.behind, at: self.at })
    }

    /// Its next word. `same`: it was connected all the time since this one.
    fn next(&self, all: Vec<Here>, asks: Vec<(Fid, String)>, same: bool, now: u64) -> Word {
        let counts = all.iter().filter(|f| f.now == Is::Counting);
        let before = counts.filter_map(|f| {
            let old = self.all.iter().find(|o| o.id == f.id)?;
            let c = self.count(old)?;
            let at = if same && old.now != Is::Counting { now } else { c.at };
            Some((f.id, Count { at, ..c }))
        });
        Word { at: now, before: before.collect(), all, asks }
    }
}

/// What a device has been told on this conversation, or told us.
struct Told {
    /// It said which folders it has, and before that all its wishes.
    said: bool,
    talk: Arc<Talk>,
    wishes: HashMap<(Fid, DeviceId), (u64, Want)>,
    /// All wishes went out once, and only then our folders: whoever hears of those knows what he wants of them.
    here: Option<(Vec<Here>, Vec<(Fid, String)>, Instant)>,
}

/// A folder that is no longer kept here, and lies there still.
#[derive(Clone)]
struct Left {
    path: PathBuf,
    name: String,
    how: How,
    /// Of all that lay in it then. As long as it is the same, nothing was put there that nobody shared.
    seal: Option<String>,
}

/// An offer that waits for his answer.
#[derive(Clone, PartialEq)]
struct Ask {
    offer: Offer,
    /// Why it did not land. Nothing: it is asked about as ever.
    why: Option<&'static str>,
    /// Where it would go.
    path: Option<PathBuf>,
}

/// A move that has begun, so that a stop in the middle can be made good. `folder_move`.
#[derive(Clone)]
pub(crate) struct Moving {
    pub from: PathBuf,
    pub to: PathBuf,
    /// Where it is copied to first, on another drive.
    pub half: Option<PathBuf>,
    /// The folder was paused before.
    pub paused: bool,
}

#[derive(Default)]
struct Inside {
    wishes: BTreeMap<(Fid, DeviceId), Wish>,
    said: BTreeMap<DeviceId, Word>,
    /// One for each conversation.
    told: Vec<Told>,
    /// Up to which number nothing that was wished for a device counts: it was removed, or a guest, then.
    gone: BTreeMap<DeviceId, u64>,
    /// Who gave a folder that landed here, and when.
    landed: Vec<(DeviceId, u64)>,
    /// Those that landed and that he has not seen here yet: from whom, and when.
    fresh: BTreeMap<Fid, (Option<DeviceId>, u64)>,
    left: BTreeMap<Fid, Left>,
    /// Old places of folders that were moved to another drive, which was away before it could be told that it is no
    /// longer the shared one.
    old: Vec<(Fid, PathBuf)>,
    asks: BTreeMap<Fid, Ask>,
    /// Those that could not land, and why: not tried again before something is chosen or this starts again.
    failed: HashMap<Fid, &'static str>,
    moving: BTreeMap<Fid, Moving>,
    /// Those of them that somebody is at just now.
    at_it: HashSet<Fid>,
    /// What [`HOW`] says of each folder, so that it is written only when it changes.
    how: HashMap<Fid, (PathBuf, String)>,
    /// The phone's app said that its line costs nothing by the megabyte.
    free_line: bool,
    unsaved: bool,
    /// The words of others changed since they were saved.
    heard: Option<Instant>,
}

/// All of this device's map.
#[derive(Default)]
pub(crate) struct Map {
    /// Never held while anything else is locked, or while something is said or done.
    inside: Mutex<Inside>,
    /// One at a time decides what is kept here. Taken before all others.
    doing: Mutex<()>,
    bell: Bell,
}

fn now_ms() -> u64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| d.as_millis() as u64)
}

fn read(path: &Path) -> Value {
    fs::read(path).ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or_default()
}

/// Whole or not at all, also when the power fails.
fn write(path: &Path, v: &Value) -> io::Result<()> {
    let next = path.with_extension("new");
    let mut f = File::create(&next)?;
    f.write_all(v.to_string().as_bytes())?;
    f.sync_all()?;
    drop(f);
    fs::rename(&next, path)
}

fn each<'a>(v: &'a Value, key: &str) -> impl Iterator<Item = &'a Value> {
    v[key].as_array().into_iter().flatten()
}

fn device_in(v: &Value) -> Option<DeviceId> {
    unhex(v.as_str()?).map(DeviceId)
}

fn place_in(v: &Value) -> Option<PathBuf> {
    v.as_str().map(PathBuf::from).filter(|p| p.is_absolute())
}

impl Inside {
    fn load(dir: &Path) -> Inside {
        let v = read(&dir.join(FILE));
        let wish = |w: &Value| -> Option<((Fid, DeviceId), Wish)> {
            let wish = Wish {
                want: Want::read(w[2].as_str()?)?,
                n: w[3].as_u64()?,
                by: device_in(&w[4])?,
                here: w[5].as_bool()?,
                void: w[6].as_bool()?,
            };
            Some(((unhex(w[0].as_str()?)?, device_in(&w[1])?), wish))
        };
        let moving = |m: &Value| -> Option<(Fid, Moving)> {
            let is = Moving {
                from: place_in(&m[1])?,
                to: place_in(&m[2])?,
                half: place_in(&m[3]),
                paused: m[4].as_bool()?,
            };
            Some((unhex(m[0].as_str()?)?, is))
        };
        let s = read(&dir.join(SAID));
        let here = |f: &Value| -> Option<Here> {
            Some(Here {
                id: unhex(f[0].as_str()?)?,
                name: f[1].as_str()?.to_owned(),
                how: *How::ALL.get((f[2].as_u64()? as usize).checked_sub(1)?)?,
                now: *Is::ALL.get((f[3].as_u64()? as usize).checked_sub(1)?)?,
                files: f[4].as_u64()?,
                bytes: f[5].as_u64()?,
                behind: f[6].as_u64()?,
            })
        };
        let word = |w: &Value| -> Option<(DeviceId, Word)> {
            let all = w[2].as_array()?.iter().filter_map(here).collect();
            let count = |c: &Value| -> Option<(Fid, Count)> {
                let [files, bytes, behind, at] = [1, 2, 3, 4].map(|i| c[i].as_u64());
                Some((unhex(c[0].as_str()?)?, Count { files: files?, bytes: bytes?, behind: behind?, at: at? }))
            };
            let before = w[3].as_array().into_iter().flatten().filter_map(count).collect();
            Some((device_in(&w[0])?, Word { at: w[1].as_u64()?, all, asks: Vec::new(), before }))
        };
        Inside {
            wishes: each(&v, "wishes").filter_map(wish).collect(),
            landed: each(&v, "landed").filter_map(|l| Some((device_in(&l[0])?, l[1].as_u64()?))).collect(),
            fresh: each(&v, "fresh")
                .filter_map(|l| Some((unhex(l[0].as_str()?)?, (device_in(&l[1]), l[2].as_u64()?))))
                .collect(),
            gone: each(&v, "gone").filter_map(|g| Some((device_in(&g[0])?, g[1].as_u64()?))).collect(),
            left: each(&v, "left")
                .filter_map(|p| {
                    let how = *How::ALL.get((p[3].as_u64()? as usize).checked_sub(1)?)?;
                    let seal = p[4].as_str().map(str::to_owned);
                    Some((unhex(p[0].as_str()?)?, Left { path: place_in(&p[1])?, name: p[2].as_str()?.to_owned(), how, seal }))
                })
                .collect(),
            old: each(&v, "old").filter_map(|o| Some((unhex(o[0].as_str()?)?, place_in(&o[1])?))).collect(),
            moving: each(&v, "moving").filter_map(moving).collect(),
            said: each(&s, "said").filter_map(word).collect(),
            ..Inside::default()
        }
    }

    fn save(&mut self, dir: &Path) -> io::Result<()> {
        let wishes = self.wishes.iter().map(|((f, who), w)| {
            json!([hex(f), hex(&who.0), w.want.word(), w.n, hex(&w.by.0), w.here, w.void])
        });
        let moving = self.moving.iter().map(|(f, m)| json!([hex(f), m.from, m.to, m.half, m.paused]));
        let v = json!({
            "wishes": wishes.collect::<Vec<_>>(),
            "landed": self.landed.iter().map(|(d, at)| json!([hex(&d.0), at])).collect::<Vec<_>>(),
            "fresh": self.fresh.iter().map(|(f, (d, at))| json!([hex(f), d.map(|d| hex(&d.0)), at])).collect::<Vec<_>>(),
            "gone": self.gone.iter().map(|(d, n)| json!([hex(&d.0), n])).collect::<Vec<_>>(),
            "left": self.left.iter().map(|(f, l)| json!([hex(f), l.path, l.name, l.how as u8, l.seal])).collect::<Vec<_>>(),
            "old": self.old.iter().map(|(f, p)| json!([hex(f), p])).collect::<Vec<_>>(),
            "moving": moving.collect::<Vec<_>>(),
        });
        write(&dir.join(FILE), &v)?;
        self.unsaved = false;
        Ok(())
    }

    fn save_said(&mut self, dir: &Path) {
        let here = |f: &Here| json!([hex(&f.id), f.name, f.how as u8, f.now as u8, f.files, f.bytes, f.behind]);
        let said = self.said.iter().map(|(d, w)| {
            let before = w.before.iter().map(|(f, c)| json!([hex(f), c.files, c.bytes, c.behind, c.at]));
            json!([hex(&d.0), w.at, w.all.iter().map(here).collect::<Vec<_>>(), before.collect::<Vec<_>>()])
        });
        let _ = write(&dir.join(SAID), &json!({"said": said.collect::<Vec<_>>()}));
        self.heard = None;
    }

    /// Those of one folder.
    fn of(&self, f: &Fid) -> BTreeMap<DeviceId, Wish> {
        let all = self.wishes.range((*f, DeviceId([0; 32]))..=(*f, DeviceId([255; 32])));
        all.map(|((_, who), w)| (*who, *w)).collect()
    }

    fn told(&mut self, talk: &Arc<Talk>) -> &mut Told {
        let at = self.told.iter().position(|t| Arc::ptr_eq(&t.talk, talk)).unwrap_or_else(|| {
            self.told.push(Told { said: false, talk: talk.clone(), wishes: HashMap::new(), here: None });
            self.told.len() - 1
        });
        &mut self.told[at]
    }

    /// The number of a choice made now.
    fn next(&self, who: &DeviceId, old: Option<u64>) -> u64 {
        let above = |n: Option<u64>| n.map_or(0, |n| n.saturating_add(1));
        now_ms().max(above(old)).max(above(self.gone.get(who).copied()))
    }

    /// Room for one more. Those of folders nobody has and of devices that are not his go first, so that one that fills it
    /// with made-up ones does not keep his own out.
    fn room(&mut self, held: &HashMap<Fid, How>, own: &HashSet<DeviceId>) -> bool {
        if self.wishes.len() < WISHES {
            return true;
        }
        let known: HashSet<Fid> = self.said.values().flat_map(|w| w.all.iter().map(|f| f.id)).collect();
        self.wishes.retain(|(f, who), _| own.contains(who) && (held.contains_key(f) || known.contains(f)));
        for t in &mut self.told {
            t.wishes.retain(|k, _| self.wishes.contains_key(k));
        }
        self.wishes.len() < WISHES
    }
}

impl Map {
    pub fn load(dir: &Path) -> Map {
        Map { inside: Mutex::new(Inside::load(dir)), ..Map::default() }
    }

    /// What is kept here is decided by one at a time. Hold this for everything that takes a folder or lets one go.
    pub fn alone(&self) -> std::sync::MutexGuard<'_, ()> {
        lock(&self.doing)
    }
}

/// Something may have changed: look soon.
pub(crate) fn stir(inner: &Inner) {
    inner.folder_map.bell.ring();
}

/// The one thread that carries wishes out, lands folders and tells the others.
pub(crate) fn keep(inner: &Arc<Inner>) {
    while !inner.stopping() {
        let next = work(inner);
        // What came in a crowd is done in one go.
        let began = Instant::now();
        inner.folder_map.bell.wait(next);
        if !inner.stopping() {
            thread::sleep(Duration::from_millis(100).saturating_sub(began.elapsed()));
        }
    }
    let mut s = lock(&inner.folder_map.inside);
    if s.heard.is_some() {
        s.save_said(&inner.data_dir);
    }
}

/// One round. Gives how long nothing is due.
fn work(inner: &Arc<Inner>) -> Duration {
    let alone = inner.folder_map.alone();
    let Ok(hub) = hub_of(inner) else { return Duration::from_secs(60) };
    if inner.stopping() {
        return Duration::ZERO;
    }
    crate::folder_move::again(inner);
    crate::folder_move::unmark(inner, &hub);
    settle(inner, &hub);
    write_how(inner, &hub);
    let waits = look_at_offers(inner, &hub);
    drop(alone);
    let said = tell_others(inner, &hub);
    let mut s = lock(&inner.folder_map.inside);
    if s.unsaved
        && let Err(e) = s.save(&inner.data_dir)
    {
        drop(s);
        inner.error(&format!("What you chose for your folders could not be saved: {e}"));
        return Duration::from_secs(10);
    }
    let rests = inner.resting.load(std::sync::atomic::Ordering::SeqCst);
    let mut next = Duration::from_secs(if rests { 900 } else { 30 });
    if let Some(at) = s.heard {
        if at.elapsed() >= UNSAVED {
            s.save_said(&inner.data_dir);
        } else {
            next = next.min(UNSAVED);
        }
    }
    if waits && !rests {
        next = next.min(Duration::from_secs(5));
    }
    said.map_or(next, |s| next.min(s))
}

// ---------------------------------------------------------------- wishes

/// He chose this here. It stands on the disk before anything is done.
pub(crate) fn choose(inner: &Inner, f: Fid, who: DeviceId, want: Want) -> Result<(), String> {
    let here = who == inner.me;
    let mut s = lock(&inner.folder_map.inside);
    s.failed.remove(&f);
    let old = s.wishes.get(&(f, who)).copied();
    let new = match old {
        Some(o) if o.want == want && !o.void && (o.here || !here) => return Ok(()),
        // The same was wished from afar: his tap here is only a yes to it.
        Some(o) if o.want == want && !o.void => Wish { here, ..o },
        _ => Wish { want, n: s.next(&who, old.map(|o| o.n)), by: inner.me, here, void: false },
    };
    s.wishes.insert((f, who), new);
    if let Err(e) = s.save(&inner.data_dir) {
        match old {
            Some(o) => s.wishes.insert((f, who), o),
            None => s.wishes.remove(&(f, who)),
        };
        return Err(format!("This could not be saved: {e}"));
    }
    Ok(())
}

/// He added a folder that he had let go of here.
pub(crate) fn again_here(inner: &Inner, f: Fid) -> Result<(), String> {
    let off = lock(&inner.folder_map.inside).wishes.get(&(f, inner.me)).is_some_and(|w| w.want == Want::Off);
    if off { choose(inner, f, inner.me, Want::On) } else { Ok(()) }
}

/// What is wished for this device, once more as of now: one that had stopped counting it hears it anew.
fn renew(inner: &Inner, f: &Setup) {
    let mut s = lock(&inner.folder_map.inside);
    let old = s.wishes.get(&(f.id, inner.me)).copied();
    let want = old.map_or(How::of(f).wanted(), |o| o.want);
    let n = s.next(&inner.me, old.map(|o| o.n));
    s.wishes.insert((f.id, inner.me), Wish { want, n, by: inner.me, here: old.is_some_and(|o| o.here), void: false });
    s.unsaved = true;
    let _ = s.save(&inner.data_dir);
}

/// It was taken from that device, so that one has it, whatever was wished for it before it was removed.
pub(crate) fn taken_from(inner: &Inner, f: Fid, from: u64) {
    let Some((who, _)) = own(inner).into_iter().find(|d| d.1 == from) else { return };
    let old = lock(&inner.folder_map.inside).wishes.get(&(f, who)).copied();
    if let Some(o) = old.filter(|o| o.void || o.want == Want::Off) {
        let _ = choose(inner, f, who, if o.want == Want::Receive { Want::Receive } else { Want::On });
    }
}

/// Another own device passed one on.
pub(crate) fn wish_came(inner: &Arc<Inner>, talk: &Arc<Talk>, m: &FolderWish) {
    let want = [Want::Off, Want::On, Want::Receive][m.want.min(2) as usize];
    let key = (m.id.0, m.who);
    let held: HashMap<Fid, How> =
        hub_of(inner).map(|h| h.folders().iter().map(|f| (f.id, How::of(f))).collect()).unwrap_or_default();
    let own: HashSet<DeviceId> = own(inner).into_iter().map(|d| d.0).chain([inner.me]).collect();
    let out = crate::intro::out_since(inner, &m.by).is_some_and(|at| m.n > at);
    let news = {
        let mut s = lock(&inner.folder_map.inside);
        let old = s.wishes.get(&key).copied();
        let n = m.n.min(old.map_or(0, |o| o.n).max(now_ms()).saturating_add(STEP));
        let newer = old.is_none_or(|o| (n, want) > (o.n, o.want));
        let taken = newer && (old.is_some() || s.room(&held, &own));
        // Chosen by one that is not his any more, or in our name and not by us. Others may not know that yet, and
        // passed it on: they hear that all stays as it was.
        let mine = held.get(&m.id.0).filter(|_| m.who == inner.me);
        let was = old.filter(|o| !o.void).map(|o| (o.want, o.here));
        let was = was.or(mine.filter(|_| old.is_none() && want == Want::Off).map(|how| (how.wanted(), false)));
        let undone = was.filter(|w| w.0 != want && (out || m.by == inner.me));
        if let Some((want, here)) = undone.filter(|_| taken) {
            s.wishes.insert(key, Wish { want, n: n.saturating_add(1), by: inner.me, here, void: false });
            s.unsaved = true;
            false
        } else if taken {
            // From before that device was removed here, whoever still knows it.
            let void = s.gone.get(&m.who).is_some_and(|g| n <= *g);
            s.wishes.insert(key, Wish { want, n, by: m.by, here: false, void });
            s.failed.remove(&m.id.0);
            s.unsaved = true;
            let concerns = if m.who == inner.me {
                // One that is not here yet lands, or is asked about: that says it.
                held.get(&m.id.0).is_some_and(|how| !how.is(want))
            } else {
                held.contains_key(&m.id.0)
            };
            old.is_none_or(|o| o.want != want) && concerns && m.by != inner.me && !void
        } else {
            false
        }
    };
    {
        // Theirs is what they have now. If ours is another one, it is said to them at the next look. Only of those that
        // are kept here: whoever makes up any number of them fills nothing.
        let mut s = lock(&inner.folder_map.inside);
        if s.wishes.contains_key(&key) {
            s.told(talk).wishes.insert(key, (m.n, want));
        }
    }
    if news {
        let id = |d: &DeviceId| if *d == inner.me { "here".to_owned() } else { hex(&d.0) };
        inner.emit(
            "folder_set_by",
            json!({"id": hex(&m.id.0), "device": id(&m.who), "want": want.word(), "by": known_as(inner, &m.by)}),
        );
    }
    stir(inner);
}

/// A device as the pages know it; nothing for one that is not his here.
fn known_as(inner: &Inner, d: &DeviceId) -> Option<String> {
    if *d == inner.me {
        return Some("here".into());
    }
    inner.peer(d).filter(|p| p.rights.is_mine()).map(|_| hex(&d.0))
}

/// Do what is wished and not so yet, as far as it is this device's to do.
pub(crate) fn settle(inner: &Arc<Inner>, hub: &Hub) {
    let own = own(inner);
    for f in hub.folders() {
        let (wishes, moving, at_it, gone) = {
            let s = lock(&inner.folder_map.inside);
            let gone: HashSet<DeviceId> = s.gone.keys().copied().collect();
            (s.of(&f.id), s.moving.contains_key(&f.id), s.at_it.contains(&f.id), gone)
        };
        // One whose move cannot be made good, because a drive is away for good, can still be let go of.
        if at_it || moving && wishes.get(&inner.me).is_none_or(|w| w.want != Want::Off) {
            continue;
        }
        match wishes.get(&inner.me) {
            Some(w) if w.want == Want::Off => {
                let left = |seal| {
                    let mut s = lock(&inner.folder_map.inside);
                    s.fresh.remove(&f.id);
                    s.left.insert(f.id, Left { path: f.path.clone(), name: f.name.clone(), how: How::of(&f), seal });
                    s.unsaved = true;
                };
                left(None);
                // How it was kept is known there before it is let go.
                write_how_of(inner, &f, How::of(&f));
                let _ = hub.forget(&f.id);
                left(crate::folder_move::seal(&f.path));
                crate::folders::ring(inner);
                inner.emit("folder", json!({"id": hex(&f.id)}));
                continue;
            }
            Some(w) if w.want == Want::Receive && How::of(&f) == How::Same => {
                // First this: whatever happens now, it is not taken for one that takes part.
                write_how_of(inner, &f, How::Receives);
                let _ = hub.set_mode(&f.id, Mode::Keep);
            }
            Some(w) if w.want == Want::On && w.here && f.receives => {
                let _ = hub.set_mode(&f.id, Mode::Same);
            }
            _ => {}
        }
        for (who, device) in &own {
            let (wish, out) = (wishes.get(who), f.without.contains(device));
            let off = match wish {
                Some(w) => w.void || w.want == Want::Off,
                // It was removed here once, and others still share it with that one.
                None => gone.contains(who) && f.heard_of.contains(device) && !f.with.contains(device),
            };
            // A safe copy passes nothing on. Only the one it comes from has a part in it.
            let its = f.without.is_empty() || f.without.contains(device);
            let passes = f.mode != Mode::Keep || f.with.is_empty() && its;
            if off {
                if !out {
                    let _ = hub.unshare(&f.id, *device);
                }
            } else if wish.is_some() && !f.with.contains(device) && passes {
                let _ = hub.share(&f.id, *device);
                if out {
                    // When the two parted, that one stopped counting what was wished for this one too.
                    renew(inner, &f);
                }
            }
        }
    }
}

/// It was removed, or is a guest from now on: nothing of it is on the map, and nothing is shared with it when it is his
/// again, until he switches it on once more. This is not told on as an "off": a device that was thrown out would throw
/// out the others in the same way.
pub(crate) fn forget_device(inner: &Inner, id: DeviceId) {
    let mut s = lock(&inner.folder_map.inside);
    let had = s.said.remove(&id).is_some();
    s.told.retain(|t| t.talk.peer() != id);
    let mut last = now_ms();
    for (_, w) in s.wishes.iter_mut().filter(|((_, who), _)| *who == id) {
        last = last.max(w.n);
        w.void |= w.want != Want::Off;
    }
    // Also what only others know yet.
    s.gone.insert(id, last);
    s.unsaved = true;
    let _ = s.save(&inner.data_dir);
    if had {
        s.heard = Some(Instant::now());
    }
    drop(s);
    inner.emit("folder_map", json!({}));
    stir(inner);
}

/// The phone's app said on what line it is. As long as it has not, it counts as one that costs.
pub(crate) fn line_is(inner: &Inner, free: bool) {
    lock(&inner.folder_map.inside).free_line = free;
    stir(inner);
}

// ---------------------------------------------------------------- how it was kept here

/// Only this: whether a folder that lies somewhere already may take part again without a tap.
fn write_how_of(inner: &Inner, f: &Setup, how: How) {
    let text = json!({"how": how.word(), "leave_out": f.skip}).to_string();
    if lock(&inner.folder_map.inside).how.get(&f.id).is_some_and(|(p, t)| *p == f.path && *t == text) {
        return;
    }
    // Only into that very folder, and never where the drive is away.
    if RealDisk::whose(&f.path) == Some(f.id)
        && serde_json::from_str(&text).is_ok_and(|v| write(&f.path.join(SIDE).join(HOW), &v).is_ok())
    {
        lock(&inner.folder_map.inside).how.insert(f.id, (f.path.clone(), text));
    }
}

fn write_how(inner: &Inner, hub: &Hub) {
    for f in hub.folders() {
        write_how_of(inner, &f, How::of(&f));
    }
}

/// How the folder that lies there was kept, and what was left out of it. Nothing where nobody wrote it down.
fn read_how(path: &Path) -> Option<(How, Vec<String>)> {
    let v = read(&path.join(SIDE).join(HOW));
    let how = How::ALL.into_iter().find(|h| v["how"] == h.word())?;
    Some((how, each(&v, "leave_out").filter_map(|x| x.as_str().map(str::to_owned)).collect()))
}

// ---------------------------------------------------------------- landing

/// A name for people, as a folder can be called on every system.
pub(crate) fn clean(name: &str) -> String {
    let bad = |c: char| c.is_control() || "<>:\"/\\|?*".contains(c);
    let s: String = name.chars().map(|c| if bad(c) { ' ' } else { c }).take(80).collect();
    let s = s.trim_matches(|c: char| c == '.' || c.is_whitespace());
    Name::new(s).map_or_else(|_| "Folder".into(), |n| n.as_str().to_owned())
}

/// What lies where a folder would go.
enum Place {
    /// Nothing.
    New(PathBuf),
    /// This very folder, from before; how it was kept, and what was left out.
    Again(PathBuf, Option<(How, Vec<String>)>),
    /// Something else.
    Files(PathBuf),
}

fn nothing_in(path: &Path) -> bool {
    match fs::symlink_metadata(path) {
        Err(e) => e.kind() == io::ErrorKind::NotFound,
        // What a stop in the middle of the last try left does not count.
        Ok(m) if m.is_dir() => {
            fs::read_dir(path).is_ok_and(|mut d| d.all(|e| e.is_ok_and(|e| e.file_name() == SIDE)))
                && RealDisk::whose(path).is_none()
        }
        Ok(_) => false,
    }
}

fn place(base: &Path, hub: &Hub, f: &Offer, before: Option<&Left>) -> Place {
    let mine = |p: &Path| RealDisk::whose(p) == Some(f.id);
    let there = fs::read_dir(base).into_iter().flatten().flatten().map(|e| e.path());
    if let Some(p) = before.map(|l| l.path.clone()).into_iter().chain(there).find(|p| mine(p)) {
        let how = read_how(&p);
        return Place::Again(p, how);
    }
    // To Windows and to a phone's shared storage "ART" and "Art" are one place. So not the name is asked, but the folder.
    let all = hub.folders();
    let kept: HashSet<PathBuf> = all.iter().filter_map(|f| fs::canonicalize(&f.path).ok()).collect();
    let is_kept = |p: &Path| {
        RealDisk::whose(p).is_some_and(|id| all.iter().any(|f| f.id == id)) || fs::canonicalize(p).is_ok_and(|p| kept.contains(&p))
    };
    let name = clean(&f.name);
    let names = std::iter::once(name.clone()).chain((2..100).map(|n| format!("{name} ({n})")));
    let first = base.join(&name);
    for path in names.map(|n| base.join(n)) {
        if nothing_in(&path) {
            return Place::New(path);
        }
        if !is_kept(&path) {
            return Place::Files(path);
        }
    }
    Place::Files(first)
}

/// Whether so many bytes more leave enough room on a drive.
fn fits(free: u64, all: u64, more: u64) -> bool {
    // What is hardly anything beside what is free fits on a full phone too.
    more <= free / 100 || free.saturating_sub(more) >= FREE.min(all / 10)
}

/// Why he is asked although there is room and nothing in the way. Chosen on this very device (`here`), he knows what he
/// takes.
fn much(here: bool, phone: bool, size: u64, many: bool) -> Option<&'static str> {
    if here {
        None
    } else if phone && size > BIG {
        Some("big")
    } else {
        many.then_some("many")
    }
}

/// What becomes of an offer.
enum Fate {
    /// Not a word of it: he does not want it here, or it lands as soon as it can.
    Quiet,
    /// The same, and it is worth looking again soon.
    Soon,
    /// Who offers it is not there: what was asked stays asked, and nothing new is.
    Away,
    Ask(Option<&'static str>, Option<PathBuf>),
    Land(PathBuf, Mode, Vec<String>),
}

fn judge(inner: &Inner, hub: &Hub, o: &Offer) -> Fate {
    let own: HashMap<u64, DeviceId> = own(inner).into_iter().map(|(id, n)| (n, id)).collect();
    let Some(from) = own.get(&o.from).copied() else { return Fate::Quiet };
    let online: HashSet<DeviceId> = own.values().filter(|d| !inner.talks(**d).is_empty()).copied().collect();
    let (wish, size, before, failed, many, free_line, told, beyond) = {
        let s = lock(&inner.folder_map.inside);
        let words = s.said.iter().filter(|(d, _)| online.contains(d)).flat_map(|(_, w)| &w.all).filter(|f| f.id == o.id);
        let since = now_ms().saturating_sub(DAY_MS);
        (
            s.wishes.get(&(o.id, inner.me)).copied(),
            words.filter_map(Here::whole).max(),
            s.left.get(&o.id).cloned(),
            s.failed.get(&o.id).copied(),
            s.landed.iter().filter(|(d, at)| *d == from && *at > since).count() >= IN_A_DAY,
            s.free_line,
            // All its wishes come before its first word about this folder.
            s.told.iter().any(|t| t.talk.peer() == from && t.said)
                && s.said.get(&from).is_some_and(|w| w.all.len() >= NAMED || w.all.iter().any(|f| f.id == o.id)),
            // It has more than it can name, and does not name this one.
            s.said.get(&from).is_some_and(|w| w.all.len() >= NAMED && !w.all.iter().any(|f| f.id == o.id)),
        )
    };
    let knows = inner.talks(from).iter().any(|t| t.is_ready() && t.knows(Kind::FoldersHere));
    let base = inner.host.landing();
    let look = || base.as_deref().map(|b| place(b, hub, o, before.as_ref()));
    let asked = || match look() {
        Some(Place::New(p) | Place::Again(p, _)) => Fate::Ask(None, Some(p)),
        Some(Place::Files(p)) => Fate::Ask(Some("files_there"), Some(p)),
        None => Fate::Ask(None, None),
    };
    match wish {
        Some(w) if w.want == Want::Off => return Fate::Quiet,
        _ if !online.contains(&from) => return Fate::Away,
        // What is wished may still be on its way.
        None if knows && !told => return Fate::Soon,
        _ if o.mode == Mode::Give => return Fate::Ask(Some("gives"), None),
        _ => {}
    }
    // Nobody wished it here since there are wishes: he may have let it go before that. As ever, it is asked.
    let Some(wish) = wish else { return asked() };
    let phone = inner.card.device == DeviceKind::Android;
    let Some(size) = size else {
        // Not counted yet. A device of before 1.24 never says how much there is.
        return if knows && !beyond { Fate::Soon } else { asked() };
    };
    let waits = phone && !free_line;
    let Some(base) = base.as_deref().filter(|b| waits || fs::create_dir_all(b).is_ok()) else {
        return Fate::Ask(Some("not_allowed"), None);
    };
    let (path, how, there) = match place(base, hub, o, before.as_ref()) {
        Place::Files(p) => return Fate::Ask(Some("files_there"), Some(p)),
        // It was kept here by an app that did not write down how: only he can say.
        Place::Again(p, None) => return Fate::Ask(Some("files_there"), Some(p)),
        // Nothing is made, counted or taken before the line costs nothing.
        _ if waits => return Fate::Quiet,
        // One device gave it to the others from here. Whoever offers it as one that all share asks for more than that.
        Place::Again(p, Some((how, _)))
            if o.mode != Mode::Give && (how == How::Gives || before.as_ref().is_some_and(|l| l.how == How::Gives)) =>
        {
            return Fate::Ask(Some("files_there"), Some(p));
        }
        Place::Again(p, Some(how)) if failed.is_none() => {
            // Chosen from afar, it goes on by itself only if all that lies there was shared before: he may have put
            // things there since that are nobody's.
            let same = || before.as_ref().is_some_and(|l| l.path == p && l.seal.is_some() && l.seal == crate::folder_move::seal(&p));
            if !wish.here && !same() {
                lock(&inner.folder_map.inside).failed.insert(o.id, "files_there");
                return Fate::Ask(Some("files_there"), Some(p));
            }
            let there = hub.count(&p, &[]).bytes;
            (p, Some(how), there)
        }
        Place::Again(p, how) => (p, how, 0),
        Place::New(p) => (p, None, 0),
    };
    if let Some(why) = failed {
        return Fate::Ask(Some(why), Some(path));
    }
    let Ok(drive) = fs4::statvfs(base) else { return Fate::Ask(Some("not_allowed"), Some(path)) };
    if !fits(drive.available_space(), drive.total_space(), size.saturating_sub(there)) {
        return Fate::Ask(Some("no_room"), Some(path));
    }
    if let Some(why) = much(wish.here, phone, size, many) {
        return Fate::Ask(Some(why), Some(path));
    }
    // What was only received here, or was a safe copy, takes part again only by a tap here, and one that comes after it is
    // seen what is only here: to switch it on again is not yet that.
    // Where that could not be written down there, because the drive was away or full, it is known here.
    let careful = how.is_some()
        && how.as_ref().map(|h| h.0).into_iter().chain(before.map(|l| l.how)).any(How::careful);
    let mode = if o.mode == Mode::Same && (wish.want == Want::Receive || careful) { Mode::Keep } else { o.mode };
    Fate::Land(path, mode, how.map(|h| h.1).unwrap_or_default())
}

/// Lands what may land, and says what is to be asked. Gives whether something waits that nobody tells of.
fn look_at_offers(inner: &Arc<Inner>, hub: &Hub) -> bool {
    let (mut asks, mut waits) = (BTreeMap::new(), false);
    let old = lock(&inner.folder_map.inside).asks.clone();
    let mut from: HashMap<u64, usize> = HashMap::new();
    for o in hub.offers() {
        if inner.stopping() {
            return false;
        }
        let n = from.entry(o.from).or_default();
        *n += 1;
        if *n > OFFERS {
            continue;
        }
        match judge(inner, hub, &o) {
            Fate::Quiet => {}
            Fate::Soon => waits = true,
            Fate::Away => asks.extend(old.get(&o.id).map(|a| (o.id, a.clone()))),
            Fate::Ask(why, path) => {
                // Room may come, and what lies in its place may go.
                waits |= why.is_some_and(|w| ["no_room", "files_there", "not_allowed"].contains(&w));
                asks.insert(o.id, Ask { offer: o, why, path });
            }
            Fate::Land(path, mode, leave_out) => land(inner, hub, &o, &path, mode, leave_out),
        }
    }
    lock(&inner.folder_map.inside).asks = asks.clone();
    for (id, a) in &asks {
        if old.get(id) != Some(a) {
            inner.emit("folder_offer", offer_json(inner, a));
        }
    }
    for id in old.keys().filter(|id| !asks.contains_key(*id)) {
        inner.emit("folder", json!({"id": hex(id)}));
    }
    waits
}

fn land(inner: &Arc<Inner>, hub: &Hub, o: &Offer, path: &Path, mode: Mode, leave_out: Vec<String>) {
    if o.mode == Mode::Same && mode == Mode::Keep {
        // It only receives, whatever is wished: that stays a question until the next tap here. Known before it is done.
        let mut s = lock(&inner.folder_map.inside);
        if let Some(w) = s.wishes.get_mut(&(o.id, inner.me)).filter(|w| w.want == Want::On && w.here) {
            w.here = false;
            if s.save(&inner.data_dir).is_err() {
                if let Some(w) = s.wishes.get_mut(&(o.id, inner.me)) {
                    w.here = true;
                }
                s.failed.insert(o.id, "not_allowed");
                return;
            }
        }
    }
    let new = !path.exists();
    if hub.accept_as(o, path, mode, leave_out).is_err() {
        // Only the empty one that was made for it.
        if new {
            let _ = fs::remove_dir(path);
        }
        lock(&inner.folder_map.inside).failed.insert(o.id, "not_allowed");
        return stir(inner);
    }
    let from = own(inner).into_iter().find(|d| d.1 == o.from).map(|d| d.0);
    {
        let mut s = lock(&inner.folder_map.inside);
        let since = now_ms().saturating_sub(DAY_MS);
        s.landed.retain(|(_, at)| *at > since);
        s.landed.extend(from.map(|d| (d, now_ms())));
        s.left.remove(&o.id);
        s.fresh.insert(o.id, (from, now_ms()));
        s.unsaved = true;
    }
    taken_from(inner, o.id, o.from);
    inner.emit(
        "folder_landed",
        json!({"id": hex(&o.id), "name": o.name, "from": from.map(|d| hex(&d.0)), "path": path.to_string_lossy(),
               "files": o.files, "bytes": o.bytes}),
    );
    inner.emit("folder", json!({"id": hex(&o.id)}));
    inner.emit("folder_map", json!({}));
    // How it is kept is written at the next look, and the others hear that it is here.
    stir(inner);
}

fn offer_json(inner: &Inner, a: &Ask) -> Value {
    let mut out = crate::folders::offer_json(inner, &a.offer);
    out["why"] = json!(a.why);
    out["path"] = json!(a.path.as_ref().map(|p| p.to_string_lossy()));
    out
}

/// What waits for his answer.
pub(crate) fn asks(inner: &Inner, hub: &Hub) -> Vec<Value> {
    // He may have taken one a moment ago.
    let still: HashSet<Fid> = hub.offers().into_iter().map(|o| o.id).collect();
    let all: Vec<Ask> =
        lock(&inner.folder_map.inside).asks.values().filter(|a| still.contains(&a.offer.id)).cloned().collect();
    all.iter().map(|a| offer_json(inner, a)).collect()
}

// ---------------------------------------------------------------- what is where

fn is(s: &State, how: How, me: u64, tap: bool) -> (Is, u64) {
    let there = |w: &joyportal_sync::hub::With| w.here && w.joined && !w.resting;
    match s.now {
        Now::Paused => (Is::Paused, 0),
        Now::DriveAway | Now::NotFound => (Is::Missing, 0),
        _ if tap || s.vanished.iter().any(|v| v.device == me) => (Is::Asks, 0),
        Now::NoRoom(_) => (Is::Room, 0),
        Now::Looking => (Is::Counting, 0),
        Now::Coming { files, .. } => {
            (if s.with.iter().any(there) { Is::Working } else { Is::Waits }, files as u64)
        }
        // A question on another device: here all has come, or is still coming.
        Now::Vanished(_) if !s.moving.is_empty() => (Is::Working, s.moving.len() as u64),
        Now::Held(_) | Now::Trouble(_) => (Is::Stuck, 0),
        // It has just been taken, and nobody who has it is here.
        Now::Alone if s.files == 0 && !s.with.is_empty() && how != How::Gives => (Is::Waits, 0),
        Now::Vanished(_) | Now::Giving | Now::Alone | Now::Same => (Is::Same, 0),
    }
}

/// What only the page needs to know of a folder that is kept here.
pub(crate) fn about(inner: &Inner, f: &Setup, out: &mut Value) {
    let s = lock(&inner.folder_map.inside);
    let wish = s.wishes.get(&(f.id, inner.me));
    out["asked"] = (How::of(f) == How::Receives && wish.is_some_and(|w| w.want == Want::On)).into();
    out["moves"] = s.moving.contains_key(&f.id).into();
    out["landed"] = json!(s.fresh.get(&f.id).map(|(d, at)| json!({"from": d.map(|d| hex(&d.0)), "at_ms": at})));
}

/// He has seen that this one landed here. `folder_seen`.
pub(crate) fn seen(inner: &Inner, id: Fid) {
    let mut s = lock(&inner.folder_map.inside);
    if s.fresh.remove(&id).is_some() {
        // If it cannot be saved now, it is at the next look; at worst he is told once more.
        s.unsaved = true;
        let _ = s.save(&inner.data_dir);
    }
}

/// Those that wait for his answer here and came from a device of his. What a friend offers is nobody else's business.
fn asked_here(inner: &Inner, hub: &Hub) -> Vec<(Fid, String)> {
    let own: HashSet<u64> = own(inner).into_iter().map(|d| d.1).collect();
    let still: HashSet<Fid> = hub.offers().into_iter().map(|o| o.id).collect();
    let s = lock(&inner.folder_map.inside);
    let all = s.asks.values().filter(|a| own.contains(&a.offer.from) && still.contains(&a.offer.id));
    all.map(|a| (a.offer.id, a.offer.name.clone())).collect()
}

/// The folders of this device, as the others hear of them.
fn mine(inner: &Inner, hub: &Hub) -> Vec<Here> {
    let all = hub.folders();
    let wishes: Vec<Option<Wish>> = {
        let s = lock(&inner.folder_map.inside);
        all.iter().map(|f| s.wishes.get(&(f.id, inner.me)).copied()).collect()
    };
    let me = number(&inner.me);
    let one = |(f, wish): (&Setup, Option<Wish>)| {
        let s = hub.state(&f.id).unwrap_or_default();
        let how = How::of(f);
        let tap = how == How::Receives && wish.is_some_and(|w| w.want == Want::On);
        let (now, behind) = is(&s, how, me, tap);
        Here { id: f.id, name: f.name.clone(), how, now, files: s.files, bytes: s.bytes, behind }
    };
    all.iter().zip(wishes).map(one).collect()
}

/// The newest conversation with an own device on which both know of this.
fn talk_with(inner: &Inner, peer: DeviceId) -> Option<Arc<Talk>> {
    let mine = inner.peer(&peer).is_some_and(|p| p.rights.is_mine());
    let ours = inner.state().you_may.get(&peer).is_some_and(|r| r.is_mine());
    let fit = |t: &Arc<Talk>| t.is_ready() && !t.retiring() && t.knows(Kind::FoldersHere);
    if mine && ours { inner.talks(peer).into_iter().rev().find(fit) } else { None }
}

/// Every own device that is here hears what it does not know yet. Gives when there is more to say.
fn tell_others(inner: &Arc<Inner>, hub: &Hub) -> Option<Duration> {
    let me_rests = inner.resting.load(std::sync::atomic::Ordering::SeqCst);
    let mut next: Option<Duration> = None;
    let mut later = |d: Duration| next = Some(next.map_or(d, |n| n.min(d)));
    let mut here: Option<(Vec<Here>, Vec<(Fid, String)>)> = None;
    for (peer, _) in own(inner) {
        let Some(talk) = talk_with(inner, peer) else { continue };
        let new: Vec<((Fid, DeviceId), Wish)> = {
            let mut s = lock(&inner.folder_map.inside);
            let known = std::mem::take(&mut s.told(&talk).wishes);
            // One that says nothing any more is only an answer to one that is older still.
            let new = s.wishes.iter().filter(|(k, w)| match known.get(*k) {
                None => !w.void,
                Some(n) => if w.void { *n < (w.n, w.want) } else { *n != (w.n, w.want) },
            });
            let new = new.map(|(k, w)| (*k, *w)).collect();
            s.told(&talk).wishes = known;
            new
        };
        let mut all = true;
        for (key, w) in new {
            let want = match w.want {
                Want::Off => 0,
                Want::On => 1,
                Want::Receive => 2,
            };
            let m = FolderWish { id: Id(key.0), who: key.1, want, n: w.n, by: w.by };
            // Known before it is sent: their answer may be here before this goes on.
            lock(&inner.folder_map.inside).told(&talk).wishes.insert(key, (w.n, w.want));
            if talk.send(&m.into()).is_err() {
                lock(&inner.folder_map.inside).told(&talk).wishes.remove(&key);
                later(Duration::from_millis(300));
                all = false;
                break;
            }
        }
        if !all {
            continue;
        }
        let (here, asks) = here.get_or_insert_with(|| {
            let (mut all, mut asks) = (mine(inner, hub), asked_here(inner, hub));
            all.truncate(NAMED);
            asks.truncate(NAMED - all.len());
            (all, asks)
        });
        let quiet = talk.is_quiet();
        let due = {
            let mut s = lock(&inner.folder_map.inside);
            match &s.told(&talk).here {
                None => Duration::ZERO,
                Some((said, asked, _)) if said == here && asked == asks => continue,
                Some((said, asked, at)) => {
                    let kind = |v: &[Here]| v.iter().map(|f| (f.id, f.how, f.now)).collect::<Vec<_>>();
                    let other = kind(said) != kind(here) || asked != asks;
                    // Whoever rests is told nothing before it wakes, and says only what is another thing now.
                    if !me_rests && quiet || me_rests && !other {
                        later(if me_rests { Duration::from_secs(900) } else { SOON });
                        continue;
                    }
                    let pause = if other && !me_rests { SOON } else { CALMLY };
                    pause.saturating_sub(at.elapsed())
                }
            }
        };
        if !due.is_zero() {
            later(due);
            continue;
        }
        let one = |f: &Here| {
            let (name, how, now) = (Line::tidy(&f.name), f.how as u8, f.now as u8);
            FolderHere { id: Id(f.id), name, how, now, files: f.files, bytes: f.bytes, behind: f.behind }
        };
        // `how` 0: not kept, it only asks. Whoever does not know that passes over it.
        let asking = |(id, name): &(Fid, String)| {
            FolderHere { id: Id(*id), name: Line::tidy(name), how: 0, now: Is::Asks as u8, files: 0, bytes: 0, behind: 0 }
        };
        let Ok(list) = List::new(here.iter().map(one).chain(asks.iter().map(asking)).collect()) else { continue };
        if talk.send(&FoldersHere { all: list }.into()).is_ok() {
            lock(&inner.folder_map.inside).told(&talk).here = Some((here.clone(), asks.clone(), Instant::now()));
        } else {
            later(Duration::from_millis(300));
        }
    }
    next
}

/// Another own device said which folders it has.
pub(crate) fn here_came(inner: &Arc<Inner>, talk: &Arc<Talk>, m: &FoldersHere) {
    let one = |f: &FolderHere| {
        Some(Here {
            id: f.id.0,
            name: f.name.as_str().to_owned(),
            // What a later version says of it we cannot name: it has it, and that is all we say.
            how: *How::ALL.get((f.how as usize).checked_sub(1)?).unwrap_or(&How::Same),
            now: *Is::ALL.get((f.now as usize).checked_sub(1)?).unwrap_or(&Is::Working),
            files: f.files,
            bytes: f.bytes,
            behind: f.behind,
        })
    };
    let mut seen = HashSet::new();
    let all: Vec<Here> = m.all.as_slice().iter().filter_map(one).filter(|f| seen.insert(f.id)).collect();
    let asks = m.all.as_slice().iter().filter(|f| f.how == 0 && f.now == Is::Asks as u8 && seen.insert(f.id.0));
    let asks: Vec<(Fid, String)> = asks.map(|f| (f.id.0, f.name.as_str().to_owned())).collect();
    let news = {
        let mut s = lock(&inner.folder_map.inside);
        let news = s.said.get(&talk.peer()).is_none_or(|w| w.all != all || w.asks != asks);
        let same = std::mem::replace(&mut s.told(talk).said, true);
        let next = s.said.get(&talk.peer()).cloned().unwrap_or_default().next(all, asks, same, now_ms());
        s.said.insert(talk.peer(), next);
        s.heard.get_or_insert_with(Instant::now);
        news
    };
    if news {
        inner.emit("folder_map", json!({}));
    }
    stir(inner);
}

/// A conversation is over: what that device said is as old as this moment.
pub(crate) fn closed(inner: &Inner, talk: &Arc<Talk>) {
    let mut s = lock(&inner.folder_map.inside);
    s.told.retain(|t| !Arc::ptr_eq(&t.talk, talk));
    if let Some(w) = s.said.get_mut(&talk.peer()) {
        w.at = now_ms();
        s.heard.get_or_insert_with(Instant::now);
    }
    drop(s);
    stir(inner);
}

/// A device of before 1.24, as far as the folder service knows.
fn guessed(f: &Setup, s: &State, device: u64) -> Option<Here> {
    let w = s.with.iter().find(|w| w.device == device)?;
    let how = match f.mode {
        Mode::Keep => How::Gives,
        Mode::Give => How::Copy,
        Mode::Same if w.receives => How::Receives,
        Mode::Same => How::Same,
    };
    let behind = w.lacks.map_or(0, |l| l.0);
    let now = match (w.here, w.joined) {
        (true, false) => return None,
        (false, _) if w.last == 0 => return None,
        (false, _) => Is::Same,
        _ if w.resting => Is::Paused,
        _ if w.short > 0 => Is::Room,
        _ if s.now == Now::Looking || w.lacks.is_none() => Is::Counting,
        _ if behind > 0 => Is::Working,
        _ => Is::Same,
    };
    let files = s.files.saturating_sub(behind);
    Some(Here { id: f.id, name: f.name.clone(), how, now, files, bytes: s.bytes, behind })
}

/// Everything that is shared, and where. `folder_map`.
pub(crate) fn map(inner: &Inner, hub: &Hub) -> Value {
    let own = own(inner);
    let new: HashSet<DeviceId> = own.iter().map(|d| d.0).filter(|d| talk_with(inner, *d).is_some()).collect();
    let online: HashSet<DeviceId> = own.iter().map(|d| d.0).filter(|d| !inner.talks(*d).is_empty()).collect();
    let held: BTreeMap<Fid, (Setup, State)> =
        hub.folders().into_iter().map(|f| (f.id, (f.clone(), hub.state(&f.id).unwrap_or_default()))).collect();
    let mine = mine(inner, hub);
    let asked: HashSet<Fid> = asked_here(inner, hub).into_iter().map(|a| a.0).collect();
    let mut names: BTreeMap<Fid, String> = mine.iter().map(|f| (f.id, f.name.clone())).collect();
    for o in hub.offers() {
        names.entry(o.id).or_insert(o.name);
    }
    let (wishes, said) = {
        let s = lock(&inner.folder_map.inside);
        (s.wishes.clone(), s.said.clone())
    };
    for f in own.iter().filter_map(|(d, _)| said.get(d)).flat_map(|w| &w.all) {
        names.entry(f.id).or_insert_with(|| f.name.clone());
    }
    for (id, name) in own.iter().filter_map(|(d, _)| said.get(d)).flat_map(|w| &w.asks) {
        names.entry(*id).or_insert_with(|| name.clone());
    }
    let now = now_ms();
    let entry = |id: &Fid, d: &DeviceId, device: Option<u64>| -> Option<Value> {
        let here = *d == inner.me;
        let held = held.get(id);
        let word = if here {
            mine.iter().find(|f| f.id == *id).cloned()
        } else if let Some(w) = said.get(d) {
            w.all.iter().find(|f| f.id == *id).cloned()
        } else {
            held.zip(device).and_then(|((f, s), n)| guessed(f, s, n))
        };
        let wish = wishes.get(&(*id, *d)).filter(|w| !w.void);
        // Not kept there yet: its person is asked first.
        let asks = word.is_none()
            && if here { asked.contains(id) } else { said.get(d).is_some_and(|w| w.asks.iter().any(|a| a.0 == *id)) };
        let shared = !here && held.zip(device).is_some_and(|((f, _), n)| f.with.contains(&n));
        // It was removed here once and still has it: the two do not share it, until he switches it on.
        let apart = !here && held.zip(device).is_some_and(|((f, _), n)| f.without.contains(&n));
        let wanted = match (&word, wish) {
            (_, Some(w)) => w.want,
            _ if apart => Want::Off,
            (Some(f), None) => f.how.wanted(),
            (None, None) if shared || asks => Want::On,
            (None, None) => return None,
        };
        if word.is_none() && wanted == Want::Off {
            return None;
        }
        let age = if here || online.contains(d) && (new.contains(d) || !said.contains_key(d)) {
            0
        } else {
            said.get(d).map_or(0, |w| now.saturating_sub(w.at))
        };
        // Of a word that still holds, so does the count; one from before is as old as it is.
        let count = word.as_ref().map(|f| match said.get(d).filter(|_| !here) {
            Some(w) => w.count(f).map(|c| (c, if f.now == Is::Counting { now.saturating_sub(c.at) } else { age })),
            None if f.now == Is::Counting => None,
            None => Some((Count { files: f.files, bytes: f.bytes, behind: f.behind, at: now }, age)),
        });
        // Where it is not kept, nothing is there.
        let count = count.unwrap_or(Some((Count { files: 0, bytes: 0, behind: 0, at: now }, age)));
        Some(json!({
            "device": if here { "here".to_owned() } else { hex(&d.0) },
            "how": word.as_ref().map_or("", |f| f.how.word()), "now": word.as_ref().map_or(if asks { "asks" } else { "" }, |f| f.now.word()),
            "files": count.map(|c| c.0.files), "bytes": count.map(|c| c.0.bytes), "behind": count.map(|c| c.0.behind),
            "counted_ms": count.map(|c| c.1), "age_ms": age, "want": wanted.word(),
            "by": wish.and_then(|w| known_as(inner, &w.by)),
            "waits": word.as_ref().is_none_or(|f| wish.is_some() && !f.how.is(wanted)),
        }))
    };
    let folders = names.iter().filter_map(|(id, name)| {
        let me = std::iter::once((inner.me, None));
        let on: Vec<Value> =
            me.chain(own.iter().map(|(d, n)| (*d, Some(*n)))).filter_map(|(d, n)| entry(id, &d, n)).collect();
        (!on.is_empty()).then(|| json!({"id": hex(id), "name": name, "on": on}))
    });
    let room = inner.host.landing().and_then(|b| {
        let there = b.ancestors().find(|p| p.is_dir())?.to_owned();
        fs4::statvfs(there).ok().map(|d| d.available_space())
    });
    json!({"room": room, "folders": folders.collect::<Vec<_>>()})
}

/// `folder_set`: from any device, for any. Hold [`Map::alone`].
pub(crate) fn set(inner: &Arc<Inner>, hub: &Hub, id: Fid, device: &str, want: &str) -> Result<Value, String> {
    let want = Want::read(want).ok_or("\"want\" is off, on or receive.")?;
    let who = if device == "here" {
        inner.me
    } else {
        let id = unhex(device).map(DeviceId);
        own(inner).into_iter().map(|d| d.0).find(|d| Some(*d) == id).ok_or("Folders are only for devices that are yours.")?
    };
    let known = |inner: &Inner| {
        let all = map(inner, hub);
        let f = each(&all, "folders").find(|f| f["id"] == hex(&id)).cloned();
        let word = if who == inner.me { "here".to_owned() } else { hex(&who.0) };
        let on = f.as_ref().and_then(|f| each(f, "on").find(|e| e["device"] == word.as_str()).cloned());
        (f, on.unwrap_or_default())
    };
    let (Some(f), on) = known(inner) else {
        if who == inner.me && want != Want::Off {
            return take_up(inner, hub, id, want);
        }
        return Err("That folder is not shared with your devices.".into());
    };
    crate::folder_move::again(inner);
    if at_it(inner, &id) {
        return Err("It is being moved. Wait until that is done.".into());
    }
    let name = f["name"].as_str().unwrap_or_default();
    match (on["how"].as_str(), want) {
        (Some("copy"), Want::On) if on["want"] != "off" => {
            return Err(format!("{name} is only given by one device. The others keep a safe copy of it."));
        }
        (Some("gives"), Want::Receive) => {
            return Err(format!("{name} comes from that device, so it cannot only receive it."));
        }
        _ => {}
    }
    let path = hub.folders().into_iter().find(|f| f.id == id).map(|f| f.path).filter(|_| who == inner.me && want == Want::Off);
    choose(inner, id, who, want)?;
    settle(inner, hub);
    inner.emit("folder_map", json!({}));
    if who == inner.me {
        // At once: it lands, or its offer goes from the list or says why it cannot.
        look_at_offers(inner, hub);
        inner.emit("folder", json!({"id": hex(&id)}));
    }
    stir(inner);
    let mut out = json!({"waits": known(inner).1["waits"] == true});
    if let Some(p) = path {
        out["path"] = p.to_string_lossy().into();
    }
    Ok(out)
}

/// He let go of it here as the last one, and wants it back: it goes on where it lies.
fn take_up(inner: &Arc<Inner>, hub: &Hub, id: Fid, want: Want) -> Result<Value, String> {
    let was = lock(&inner.folder_map.inside).left.get(&id).cloned();
    let Some(Left { path, name, how, .. }) = was.filter(|l| RealDisk::whose(&l.path) == Some(id)) else {
        return Err("That folder is not shared with your devices.".into());
    };
    let mode = match how {
        How::Same | How::Receives => Mode::Same,
        How::Gives => Mode::Give,
        How::Copy => Mode::Keep,
    };
    let kept = hub.add(&path, &name, mode, &[]).map_err(crate::folders::why_not)?;
    choose(inner, kept, inner.me, want)?;
    settle(inner, hub);
    inner.emit("folder", json!({"id": hex(&kept)}));
    inner.emit("folder_map", json!({}));
    stir(inner);
    Ok(json!({"waits": false}))
}

// ---------------------------------------------------------------- for a move

/// A move begins, goes on, or is over (`None`). It stands on the disk when this returns.
pub(crate) fn moving(inner: &Inner, id: Fid, m: Option<Moving>, at_it: bool) -> io::Result<()> {
    let mut s = lock(&inner.folder_map.inside);
    let old = match m {
        Some(m) => s.moving.insert(id, m),
        None => s.moving.remove(&id),
    };
    if let Err(e) = s.save(&inner.data_dir) {
        match old {
            Some(m) => s.moving.insert(id, m),
            None => s.moving.remove(&id),
        };
        return Err(e);
    }
    if at_it { s.at_it.insert(id) } else { s.at_it.remove(&id) };
    Ok(())
}

pub(crate) fn is_moving(inner: &Inner, id: &Fid) -> bool {
    lock(&inner.folder_map.inside).moving.contains_key(id)
}

/// Somebody is at it just now.
pub(crate) fn at_it(inner: &Inner, id: &Fid) -> bool {
    lock(&inner.folder_map.inside).at_it.contains(id)
}

/// Its old place is on a drive that is away: it is told later that it is no longer the shared one.
pub(crate) fn old_place(inner: &Inner, id: Fid, path: PathBuf) {
    let mut s = lock(&inner.folder_map.inside);
    s.old.retain(|o| o.1 != path);
    s.old.push((id, path));
    // The oldest are on drives that never came back.
    let more = s.old.len().saturating_sub(50);
    s.old.drain(..more);
    s.unsaved = true;
    let _ = s.save(&inner.data_dir);
}

pub(crate) fn old_places(inner: &Inner) -> Vec<(Fid, PathBuf)> {
    lock(&inner.folder_map.inside).old.clone()
}

pub(crate) fn told_old(inner: &Inner, path: &Path) {
    let mut s = lock(&inner.folder_map.inside);
    s.old.retain(|o| o.1 != path);
    s.unsaved = true;
}

pub(crate) fn the_move(inner: &Inner, id: &Fid) -> Option<Moving> {
    lock(&inner.folder_map.inside).moving.get(id).cloned()
}

/// Nobody is at it now: it is made good as soon as that can be done.
pub(crate) fn rests(inner: &Inner, id: &Fid) {
    lock(&inner.folder_map.inside).at_it.remove(id);
}

/// Moves that were cut short.
pub(crate) fn cut_short(inner: &Inner) -> Vec<Fid> {
    let s = lock(&inner.folder_map.inside);
    s.moving.keys().filter(|id| !s.at_it.contains(*id)).copied().collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_name_is_one_a_folder_can_have() {
        for (name, as_folder) in [
            ("Art", "Art"),
            (" a/b\\c:d ", "a b c d"),
            ("..", "Folder"),
            (".joy-portal", "joy-portal"),
            ("CON", "Folder"),
            ("nul.txt", "Folder"),
            ("", "Folder"),
            ("Gr\u{fc}\u{df}e \u{1f98b}...", "Gr\u{fc}\u{df}e \u{1f98b}"),
            ("a\u{0}\nb", "a  b"),
            ("../../Windows", "Windows"),
        ] {
            assert_eq!(clean(name), as_folder, "{name:?}");
        }
        assert!(clean(&"x".repeat(500)).len() <= 80);
    }

    #[test]
    fn of_two_wishes_with_one_number_the_careful_one_counts() {
        assert!((3, Want::Off) > (3, Want::Receive) && (3, Want::Receive) > (3, Want::On) && (4, Want::On) > (3, Want::Off));
    }

    #[test]
    fn a_folder_that_is_large_for_this_device_is_asked_about() {
        let gb = 1_000_000_000;
        // Ten free, or a tenth of the drive if that is less.
        assert!(fits(30 * gb, 900 * gb, 20 * gb) && !fits(30 * gb, 900 * gb, 21 * gb));
        assert!(fits(5 * gb, 32 * gb, gb) && !fits(5 * gb, 32 * gb, 2 * gb));
        // A few notes on a phone that is nearly full.
        assert!(fits(2 * gb, 128 * gb, gb / 100) && !fits(2 * gb, 128 * gb, gb / 10));
        assert_eq!(much(false, true, 2 * gb, false), None);
        assert_eq!(much(false, true, 2 * gb + 1, true), Some("big"));
        assert_eq!(much(true, true, 9 * gb, true), None);
        assert_eq!((much(false, false, 900 * gb, false), much(false, false, 1, true)), (None, Some("many")));
    }

    #[test]
    fn a_device_that_counts_keeps_its_last_count_and_one_that_never_did_has_none() {
        let f = |now, files| Here { id: [7; 16], name: "Art".into(), how: How::Same, now, files, bytes: files * 3, behind: 0 };
        let count = |w: &Word| w.count(&w.all[0]).map(|c| (c.files, c.bytes, c.at));
        let first = Word::default().next(vec![f(Is::Counting, 0)], Vec::new(), false, 10);
        assert_eq!(count(&first), None);
        // Whatever number comes with it, it is not the count.
        assert_eq!(count(&first.next(vec![f(Is::Counting, 5)], Vec::new(), true, 20)), None);
        let done = first.next(vec![f(Is::Same, 2)], Vec::new(), true, 30);
        assert_eq!(count(&done), Some((2, 6, 30)));
        // It was there until it began again: the old count was right up to then. After an absence, until it went.
        let again = done.next(vec![f(Is::Counting, 0)], Vec::new(), true, 90);
        assert_eq!(count(&again), Some((2, 6, 90)));
        let back = done.next(vec![f(Is::Counting, 0)], Vec::new(), false, 90);
        assert_eq!(count(&back), Some((2, 6, 30)));
        assert_eq!(count(&back.next(vec![f(Is::Counting, 1)], Vec::new(), true, 95)), Some((2, 6, 30)));
        assert_eq!(count(&back.next(vec![f(Is::Same, 0)], Vec::new(), true, 99)), Some((0, 0, 99)), "an empty folder is counted too");
        // Not kept there any more, and then again.
        let gone = back.next(Vec::new(), Vec::new(), true, 100);
        assert_eq!(count(&gone.next(vec![f(Is::Counting, 0)], Vec::new(), true, 101)), None);
        // On the disk as well, and a file from before this is read as ever.
        let dir = std::env::temp_dir().join(format!("Claude test count {}", std::process::id()));
        fs::create_dir_all(&dir).unwrap();
        let mut s = Inside { said: [(DeviceId([1; 32]), back.clone())].into(), ..Inside::default() };
        s.save_said(&dir);
        let read = Inside::load(&dir).said.remove(&DeviceId([1; 32])).unwrap();
        assert_eq!((count(&read), read.before), (Some((2, 6, 30)), back.before));
        write(&dir.join(SAID), &json!({"said": [[hex(&[1; 32]), 5, [[hex(&[7; 16]), "Art", 1, 1, 4, 12, 0]]]]})).unwrap();
        assert_eq!(count(&Inside::load(&dir).said[&DeviceId([1; 32])]), Some((4, 12, 5)));
        fs::remove_dir_all(&dir).unwrap();
    }

    #[test]
    fn what_is_still_to_come_is_part_of_the_size() {
        let f = |now, files, bytes, behind| {
            Here { id: [0; 16], name: String::new(), how: How::Same, now, files, bytes, behind }.whole()
        };
        assert_eq!(f(Is::Counting, 3, 30, 0), None);
        assert_eq!(f(Is::Working, 0, 0, 7), None);
        assert_eq!(f(Is::Same, 0, 0, 0), Some(0));
        assert_eq!(f(Is::Working, 10, 1000, 30), Some(4000));
        assert_eq!(f(Is::Working, 1, u64::MAX, u64::MAX), Some(u64::MAX));
    }
}
