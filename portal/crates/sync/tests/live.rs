//! The live service on real folders: several devices in one process, joined by lines that are slow, or cut at any moment.
#[path = "live/lost.rs"]
mod lost;
#[path = "live/review2.rs"]
mod review2;
#[path = "live/review3.rs"]
mod review3;
#[path = "live/review3b.rs"]
mod review3b;
#[path = "live/happened.rs"]
mod happened;
#[path = "live/damaged.rs"]
mod damaged;
#[path = "live/review4.rs"]
mod review4;
#[path = "live/review5.rs"]
mod review5;
#[path = "live/review5b.rs"]
mod review5b;
#[path = "live/review5c.rs"]
mod review5c;
#[path = "live/review5d.rs"]
mod review5d;
#[path = "live/review5e.rs"]
mod review5e;
#[path = "live/review5f.rs"]
mod review5f;
#[path = "live/keeps.rs"]
mod keeps;
#[path = "live/closing.rs"]
mod closing;
#[path = "live/dates.rs"]
mod dates;
#[path = "live/traces.rs"]
mod traces;
#[path = "live/full.rs"]
mod full;
use joyportal_sync::{disk::*, hub::*};
use std::collections::BTreeMap;
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering::Relaxed};
use std::sync::mpsc::{Receiver, SyncSender, sync_channel};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

fn get(n: &str, or: u64) -> u64 { std::env::var(n).ok().and_then(|v| v.parse().ok()).unwrap_or(or) }
struct Rng(u64);
impl Rng {
    fn n(&mut self) -> u64 { self.0 = self.0.wrapping_add(0x9E3779B97F4A7C15); let mut z = self.0; z = (z ^ (z >> 30)).wrapping_mul(0xBF58476D1CE4E5B9); z = (z ^ (z >> 27)).wrapping_mul(0x94D049BB133111EB); z ^ (z >> 31) }
    fn r(&mut self, n: usize) -> usize { (self.n() % n as u64) as usize }
}
fn stuff(seed: u64, n: usize) -> Vec<u8> { let mut r = Rng(seed); let mut v = Vec::with_capacity(n + 8); while v.len() < n { v.extend_from_slice(&r.n().to_le_bytes()); } v.truncate(n); v }

struct Dev { hub: Hub, at: PathBuf, me: u64, name: &'static str, _ev: Mutex<Receiver<Event>> }
struct Place(PathBuf);
impl Drop for Place { fn drop(&mut self) { if !std::thread::panicking() { let _ = fs::remove_dir_all(&self.0); } } }
/// Phones cannot tell whether somebody is still writing a file, and on Windows the virus scanner may still have it open. So one that was
/// saved a moment ago is left alone, and counts as news when the folder is given to somebody in that moment. A test that wrote its files
/// just now waits for that.
fn rested(d: &Dev) -> &Dev { std::thread::sleep(Duration::from_millis(if cfg!(unix) { 700 } else { 400 })); d }
fn place(name: &str) -> Place { let p = std::env::temp_dir().join(format!("joyportal-test-{name}-{}", std::process::id())); let _ = fs::remove_dir_all(&p); fs::create_dir_all(&p).unwrap(); Place(p) }
fn dev(root: &Path, me: u64, name: &'static str) -> Dev {
    let at = root.join(name);
    fs::create_dir_all(&at).unwrap();
    let (hub, ev) = Hub::start(&root.join(format!("{name}-app")), me, name).unwrap();
    Dev { hub, at, me, name, _ev: Mutex::new(ev) }
}
/// A cable between two devices. `cut` ends it; `speed` is bytes a second, 0 for no limit.
struct Cable { cut: Arc<AtomicBool>, sent: Arc<AtomicU64> }
impl Drop for Cable { fn drop(&mut self) { self.cut.store(true, Relaxed); } }
fn cable(a: &Dev, b: &Dev, speed: u64) -> Cable {
    let (cut, sent) = (Arc::new(AtomicBool::new(false)), Arc::new(AtomicU64::new(0)));
    let ends = |to: SyncSender<Vec<u8>>, from: Receiver<Vec<u8>>, bulk: Receiver<Vec<u8>>| {
        // the quick lane first, as Portal does
        let (cut, sent) = (cut.clone(), sent.clone());
        std::thread::spawn(move || loop {
            if cut.load(Relaxed) { return; }
            let m = match from.try_recv() { Ok(m) => m, Err(std::sync::mpsc::TryRecvError::Disconnected) => return, Err(_) => match bulk.recv_timeout(Duration::from_micros(300)) { Ok(m) => m, Err(std::sync::mpsc::RecvTimeoutError::Disconnected) => return, Err(_) => continue } };
            assert!(m.len() <= FRAME, "frame too long: {}", m.len());
            sent.fetch_add(m.len() as u64, Relaxed);
            if speed > 0 { std::thread::sleep(Duration::from_secs_f64(m.len() as f64 / speed as f64)); }
            if to.send(m).is_err() { return; }
        });
    };
    let line = |to: SyncSender<Vec<u8>>, from| { let (q, q2) = sync_channel(8); let (b, b2) = sync_channel(8); ends(to, q2, b2); Line { quick: q, bulk: b, from } };
    let ((ta, fa), (tb, fb)) = (sync_channel(64), sync_channel(64));
    a.hub.connect(b.me, b.name, line(tb, fa));
    b.hub.connect(a.me, a.name, line(ta, fb));
    Cable { cut, sent }
}
fn tree(root: &Path) -> BTreeMap<String, Vec<u8>> {
    let (mut out, mut todo) = (BTreeMap::new(), vec![root.to_path_buf()]);
    while let Some(d) = todo.pop() { for e in fs::read_dir(&d).into_iter().flatten().flatten() { let p = e.path(); let at = p.strip_prefix(root).unwrap().to_string_lossy().replace('\\', "/"); if skipped(&at) { continue; } if p.is_dir() { todo.push(p) } else if let Ok(b) = fs::read(&p) { out.insert(at, b); } } }
    out
}
fn short(t: &BTreeMap<String, Vec<u8>>) -> String { t.iter().map(|(k, v)| format!("{k}:{}:{}", v.len(), &hex(blake3::hash(v).as_bytes())[..6])).collect::<Vec<_>>().join(" ") }
/// Waits until all say "the same everywhere" and it is true.
fn calm(devs: &[&Dev], f: &Fid, most: u64) -> Duration {
    let t = Instant::now();
    loop {
        let st: Vec<State> = devs.iter().map(|d| d.hub.state(f).unwrap_or_default()).collect();
        if st.iter().all(|s| s.now == Now::Same) {
            let all: Vec<_> = devs.iter().map(|d| tree(&d.at)).collect();
            if all.windows(2).all(|w| w[0] == w[1]) { return t.elapsed(); }
        }
        if t.elapsed() > wait(most) { for (d, s) in devs.iter().zip(&st) { println!("{}: {:?}\n   {}", d.name, State { with: s.with.clone(), ..s.clone() }, short(&tree(&d.at)).chars().take(3000).collect::<String>()); } panic!("not the same after {:?}", wait(most)); }
        std::thread::sleep(Duration::from_millis(15 * SLOW));
    }
}
/// A phone is slower, and there the tests hinder each other more: they look less often and wait longer.
const SLOW: u64 = if cfg!(target_os = "android") { 4 } else { 1 };
/// `WAIT=3`: other things run on this machine too, so wait three times as long before something counts as wrong.
fn wait(s: u64) -> Duration { Duration::from_secs(s * SLOW * get("WAIT", 1).max(1)) }
fn until(what: &str, most: u64, f: impl Fn() -> bool) -> Duration { let t = Instant::now(); while !f() { assert!(t.elapsed() < wait(most), "waited {:?} for: {what}", wait(most)); std::thread::sleep(Duration::from_millis(3 * SLOW)); } t.elapsed() }
fn offered(d: &Dev, f: &Fid) -> Offer { until("the offer", 10, || d.hub.offers().iter().any(|o| o.id == *f)); d.hub.offers().into_iter().find(|o| o.id == *f).unwrap() }
fn put(d: &Dev, p: &str, b: &[u8]) { let p = d.at.join(p); fs::create_dir_all(p.parent().unwrap()).unwrap(); fs::write(p, b).unwrap(); }

/// What a person would try in the first quarter of an hour.
#[test]
fn a_first_day() {
    let r = place("day");
    let (a, b, c) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"), dev(&r.0, 3, "Tablet"));
    put(&a, "notes/today.md", b"hello");
    put(&a, "big.psd", &stuff(1, 20_000_000));
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let ab = cable(&a, &b, 0);
    let o = offered(&b, &f);
    assert_eq!((o.name.as_str(), o.from, o.mode), ("Art", 1, Mode::Same));
    b.hub.accept(&o, &b.at).unwrap();
    println!("first copy, 20 MB: {:?}", calm(&[&a, &b], &f, 30));
    // a note saved here is there at once
    let mut times = vec![];
    for i in 0..30u32 { let t = format!("line {i}"); put(&a, "notes/today.md", t.as_bytes()); times.push(until("the note", 10, || fs::read(b.at.join("notes/today.md")).is_ok_and(|x| x == t.as_bytes()))); }
    times.sort();
    println!("a saved note is on the other device after {:?} (middle), {:?} (slowest of 30)", times[15], times[29]);
    calm(&[&a, &b], &f, 10);
    // a stroke in a painting sends the stroke
    let before = ab.sent.load(Relaxed);
    let mut p = stuff(1, 20_000_000);
    p[9_000_000..9_000_500].fill(7);
    put(&b, "big.psd", &p);
    let t = calm(&[&a, &b], &f, 30);
    let sent = ab.sent.load(Relaxed) - before;
    println!("a stroke in 20 MB: {t:?}, {sent} bytes sent");
    assert!(sent < 400_000);
    // a third device hears of it from the first and then also talks to the second
    a.hub.share(&f, 3).unwrap();
    let _ac = cable(&a, &c, 0);
    c.hub.accept(&offered(&c, &f), &c.at).unwrap();
    let _bc = cable(&b, &c, 0);
    calm(&[&a, &b, &c], &f, 30);
    ab.cut.store(true, Relaxed);
    put(&b, "from phone.txt", b"through the tablet");
    until("news over the third device", 10, || a.at.join("from phone.txt").exists());
    let ab = cable(&a, &b, 0);
    calm(&[&a, &b, &c], &f, 20);
    // rename, move, delete
    let before = ab.sent.load(Relaxed);
    fs::create_dir_all(a.at.join("Paintings")).unwrap();
    fs::rename(a.at.join("big.psd"), a.at.join("Paintings/sea.psd")).unwrap();
    until("the move", 10, || b.at.join("Paintings/sea.psd").exists() && !b.at.join("big.psd").exists());
    println!("moving 20 MB sent {} bytes", ab.sent.load(Relaxed) - before);
    fs::remove_file(b.at.join("notes/today.md")).unwrap();
    until("the deletion", 10, || !a.at.join("notes/today.md").exists());
    let h = a.hub.history(&f, "notes/today.md", None, 100);
    assert!(!h.is_empty(), "nothing in history");
    a.hub.bring_back(&f, h[0].n);
    until("what was brought back", 10, || fs::read(b.at.join("notes/today.md")).is_ok_and(|x| x == b"line 29"));
    calm(&[&a, &b, &c], &f, 20);
    // the same note on two devices without a line between them
    let cut = |x: &Cable| x.cut.store(true, Relaxed);
    cut(&ab); cut(&_ac); cut(&_bc);
    until("alone", 10, || a.hub.state(&f).unwrap().now == Now::Alone && b.hub.state(&f).unwrap().now == Now::Alone);
    put(&a, "notes/today.md", b"written on the laptop");
    put(&b, "notes/today.md", b"written on the phone");
    std::thread::sleep(Duration::from_millis(400));
    let (_ab, _ac, _bc) = (cable(&a, &b, 0), cable(&a, &c, 0), cable(&b, &c, 0));
    calm(&[&a, &b, &c], &f, 20);
    until("two versions", 10, || a.hub.state(&f).unwrap().doubles.len() == 1);
    let d = a.hub.state(&f).unwrap().doubles[0].clone();
    println!("two versions: {} and {} (from {})", d.main, d.other, d.from);
    c.hub.keep_other(&f, &c.hub.state(&f).unwrap().doubles[0].clone());
    until("one version again", 10, || [&a, &b, &c].iter().all(|x| x.hub.state(&f).unwrap().doubles.is_empty()));
    calm(&[&a, &b, &c], &f, 20);
    assert_eq!(tree(&a.at).keys().filter(|k| k.starts_with("notes/")).collect::<Vec<_>>(), ["notes/today.md"]);
    // many files vanish at once: first a question
    for i in 0..60 { put(&a, &format!("many/{i}.txt"), format!("n {i}").as_bytes()); }
    until("many", 20, || tree(&c.at).len() == tree(&a.at).len());
    calm(&[&a, &b, &c], &f, 20);
    fs::remove_dir_all(b.at.join("many")).unwrap();
    until("the question", 10, || matches!(b.hub.state(&f).unwrap().now, Now::Vanished(60)));
    put(&b, "meanwhile.txt", b"x");
    std::thread::sleep(Duration::from_millis(300));
    assert!(a.at.join("many/5.txt").exists() && matches!(b.hub.state(&f).unwrap().now, Now::Vanished(60)), "{} {:?} {:?}", a.at.join("many/5.txt").exists(), b.hub.state(&f), a.hub.state(&f));
    b.hub.allow(&f, &b.hub.state(&f).unwrap().vanished[0].clone(), false);
    until("all back", 20, || b.at.join("many/59.txt").exists());
    calm(&[&a, &b, &c], &f, 20);
    fs::remove_dir_all(b.at.join("many")).unwrap();
    until("the question", 10, || matches!(b.hub.state(&f).unwrap().now, Now::Vanished(60)));
    b.hub.allow(&f, &b.hub.state(&f).unwrap().vanished[0].clone(), true);
    until("all gone", 20, || !a.at.join("many/5.txt").exists());
    calm(&[&a, &b, &c], &f, 20);
    // one device leaves the folder and is not taken in again by itself
    a.hub.unshare(&f, 3).unwrap();
    b.hub.unshare(&f, 3).unwrap();
    std::thread::sleep(Duration::from_millis(200));
    put(&a, "not for the tablet.txt", b"x");
    calm(&[&a, &b], &f, 20);
    std::thread::sleep(Duration::from_millis(300));
    assert!(!c.at.join("not for the tablet.txt").exists());
    // closing the app and starting it again
    b.hub.stop();
    put(&b, "while closed.txt", b"x");
    drop(b);
    let b = dev(&r.0, 2, "Phone");
    let _ab = cable(&a, &b, 0);
    until("what happened while it was closed", 20, || a.at.join("while closed.txt").exists());
    calm(&[&a, &b], &f, 20);
    for d in [&a, &b, &c] { d.hub.stop(); }
}

/// A safe copy: what is deleted here stays there, and what is changed there stays there.
#[test]
fn a_safe_copy() {
    let r = place("copy");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    for i in 0..30 { put(&a, &format!("DCIM/{i}.jpg"), &stuff(i, 100_000)); }
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Give, &[2]).unwrap();
    let _l = cable(&a, &b, 0);
    let o = offered(&b, &f);
    assert_eq!(o.mode, Mode::Keep);
    b.hub.accept(&o, &b.at).unwrap();
    let safe = || a.hub.state(&f).unwrap().with.first().is_some_and(|w| w.has_all);
    until("safe to wipe", 30, || safe() && tree(&b.at).len() == 30);
    fs::remove_file(a.at.join("DCIM/3.jpg")).unwrap();
    put(&a, "DCIM/new.jpg", b"new");
    until("the new one", 10, || b.at.join("DCIM/new.jpg").exists());
    put(&b, "DCIM/mine.txt", b"made on the laptop");
    fs::remove_file(b.at.join("DCIM/4.jpg")).unwrap();
    std::thread::sleep(Duration::from_millis(800));
    assert!(b.at.join("DCIM/3.jpg").exists() && a.at.join("DCIM/4.jpg").exists() && !a.at.join("DCIM/mine.txt").exists());
    // what was given stays: a deletion over there brings the file back, and a change over there makes a second version
    until("the deleted one again", 10, || b.at.join("DCIM/4.jpg").exists() && safe());
    put(&b, "DCIM/5.jpg", b"scribbled over");
    let original = stuff(5, 100_000);
    until("both versions", 10, || { let t = tree(&b.at); t.values().any(|v| *v == original) && t.values().any(|v| v == b"scribbled over") && safe() });
    put(&b, "DCIM/5.jpg", b"scribbled over twice");
    std::thread::sleep(Duration::from_millis(1500));
    let t = tree(&b.at);
    assert!(t.keys().filter(|k| k.starts_with("DCIM/5")).count() <= 3 && t.values().any(|v| *v == original), "{:?}", t.keys());
    assert_eq!(fs::read(a.at.join("DCIM/5.jpg")).unwrap(), original);
    a.hub.stop();
    b.hub.stop();
}

/// What one device leaves out, it neither gets nor gives nor deletes; and it does not pretend to have it.
#[test]
fn a_leaving_out() {
    let r = place("skip");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    put(&a, ".obsidian/workspace.json", b"windows on the laptop");
    put(&a, ".obsidian/app.json", b"settings");
    put(&a, "Films/long.mp4", &stuff(1, 300_000));
    put(&a, "note.md", b"note");
    let f = rested(&a).hub.add(&a.at, "Vault", Mode::Same, &[2]).unwrap();
    let _l = cable(&a, &b, 0);
    put(&b, ".obsidian/workspace.json", b"windows on the phone");
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    b.hub.leave_out(&f, vec![".obsidian/workspace*.json".into(), "*.mp4".into()]).unwrap();
    until("the note", 10, || b.at.join("note.md").exists() && b.at.join(".obsidian/app.json").exists());
    std::thread::sleep(Duration::from_millis(1500));
    println!("{}\n{}", short(&tree(&a.at)), short(&tree(&b.at)));
    let w = a.hub.state(&f).unwrap().with[0].clone();
    assert!(w.has_all && w.left_out >= 1, "{w:?}");
    assert_eq!(fs::read(b.at.join(".obsidian/workspace.json")).unwrap(), b"windows on the phone");
    put(&b, "mine.mp4", b"only here");
    b.hub.look(&f);
    std::thread::sleep(Duration::from_millis(500));
    assert!(!a.at.join("mine.mp4").exists() && !b.at.join("Films/long.mp4").exists() && a.at.join("Films/long.mp4").exists());
    // small files only: the painting waits, the note does not
    a.hub.pace(Pace::Small);
    b.hub.pace(Pace::Small);
    put(&a, "paint.psd", &stuff(5, 3_000_000));
    put(&a, "note.md", b"note 2");
    until("the small one", 10, || fs::read(b.at.join("note.md")).is_ok_and(|x| x == b"note 2"));
    std::thread::sleep(Duration::from_millis(500));
    assert!(!b.at.join("paint.psd").exists());
    a.hub.pace(Pace::Full);
    b.hub.pace(Pace::Full);
    until("the large one", 20, || b.at.join("paint.psd").exists());
    // everything after all
    b.hub.leave_out(&f, vec![]).unwrap();
    until("the film", 20, || b.at.join("Films/long.mp4").exists() && a.at.join("mine.mp4").exists());
    calm(&[&a, &b], &f, 20);
    a.hub.stop();
    b.hub.stop();
}

/// What the screens ask for: before a folder is added or taken, about vanished files on another device, and taking back a choice.
#[test]
fn a_asking() {
    let r = place("ask");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..100 { put(&a, &format!("n/{i}.txt"), format!("number {i}").as_bytes()); }
    put(&a, "film.mp4", &stuff(1, 100_000));
    // before adding
    assert_eq!(a.hub.check(&a.at), Ok(()));
    let c = a.hub.count(&a.at, &[]);
    assert!(c.files == 101 && c.bytes > 100_000 && c.room > 0, "{c:?}");
    assert_eq!(a.hub.count(&a.at, &["*.mp4".into()]).files, 100);
    assert!(!a.at.join(".joy-portal").exists(), "only asking left something behind");
    let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    assert!(a.hub.check(&a.at).is_err() && a.hub.check(&a.at.join("n")).is_err() && a.hub.check(&r.0.join("nowhere")) == Err(Refuse::NotThere));
    let _l = cable(&a, &b, 0);
    // before accepting: 40 are here already
    for i in 0..40 { put(&b, &format!("n/{i}.txt"), format!("number {i}").as_bytes()); }
    let o = offered(&b, &f);
    until("the first look", 10, || a.hub.state(&f).unwrap().files == 101);
    let x = b.hub.compare(&o, &b.at).unwrap();
    assert!(x.here == 40 && x.files == 101 && x.bytes >= 100_000 && x.room > 0, "{x:?}");
    assert!(!b.at.join(".joy-portal").exists() && b.hub.room(1).is_some() && b.hub.room(9).is_none());
    b.hub.accept(&o, &b.at).unwrap();
    calm(&[&a, &b], &f, 20);
    assert_eq!(a.hub.state(&f).unwrap().with[0].lacks, Some((0, 0)));
    // vanished on the phone, asked and answered on the laptop
    fs::rename(b.at.join("n"), r.0.join("away 1")).unwrap(); // all at once: a deletion that falters is a small one first, and then a question about the rest
    let asks = |d: &Dev| d.hub.state(&f).unwrap().vanished;
    let t = Instant::now();
    while !([&a, &b].iter().all(|d| asks(d).first().is_some_and(|v| v.files == 100 && v.names.len() == 100 && v.device == 2 && v.when > 0))) { assert!(t.elapsed() < wait(10), "the question on both: {:?}, here {} there {}", [&a, &b].map(|d| asks(d).iter().map(|v| (v.files, v.names.len(), v.device, v.when)).collect::<Vec<_>>()), tree(&a.at).len(), tree(&b.at).len()); std::thread::sleep(Duration::from_millis(3)); }
    let old = asks(&a)[0].clone();
    // more vanish before he answers: the answer counts for what he saw
    fs::remove_file(b.at.join("film.mp4")).unwrap();
    b.hub.look(&f);
    until("the larger question", 10, || asks(&a).first().is_some_and(|v| v.files == 101));
    a.hub.allow(&f, &old, true);
    std::thread::sleep(Duration::from_millis(1500));
    assert!(a.at.join("film.mp4").exists() && a.at.join("n/5.txt").exists() && asks(&a).len() == 1, "more was deleted than he agreed to");
    a.hub.allow(&f, &asks(&a)[0].clone(), false);
    until("all back", 20, || b.at.join("film.mp4").exists() && b.at.join("n/99.txt").exists());
    until("no question any more", 10, || asks(&a).is_empty() && asks(&b).is_empty());
    calm(&[&a, &b], &f, 20);
    fs::rename(b.at.join("n"), r.0.join("away 2")).unwrap();
    let t = Instant::now();
    while !asks(&a).first().is_some_and(|v| v.files == 100) { assert!(t.elapsed() < wait(10), "the question again: {:?}, here {} there {}", [&a, &b].map(|d| asks(d).iter().map(|v| (v.files, v.names.len(), v.device, v.when)).collect::<Vec<_>>()), tree(&a.at).len(), tree(&b.at).len()); std::thread::sleep(Duration::from_millis(3)); }
    a.hub.allow(&f, &asks(&a)[0].clone(), true);
    until("deleted everywhere", 20, || !a.at.join("n/5.txt").exists() && !a.at.join("n/99.txt").exists());
    calm(&[&a, &b], &f, 20);
    // two versions, a choice, and the choice taken back; for both choices
    put(&a, "note.md", b"first");
    calm(&[&a, &b], &f, 20);
    until("the note", 10, || b.at.join("note.md").exists());
    let two = |s: &str| {
        for d in [&a, &b] { d.hub.pause(&f, true).unwrap(); }
        std::thread::sleep(Duration::from_millis(200));
        put(&a, "note.md", format!("laptop {s}").as_bytes());
        put(&b, "note.md", format!("phone {s}").as_bytes());
        std::thread::sleep(Duration::from_millis(200));
        assert!(!a.hub.state(&f).unwrap().with[0].has_all, "calls it safe although it looked at nothing");
        for d in [&a, &b] { d.hub.pause(&f, false).unwrap(); }
        until("two versions", 15, || [&a, &b].iter().all(|d| d.hub.state(&f).unwrap().doubles.len() == 1));
        calm(&[&a, &b], &f, 20);
    };
    for (i, main_stays) in [true, false].into_iter().enumerate() {
        two(&format!("{i}"));
        let d = a.hub.state(&f).unwrap().doubles[0].clone();
        let both: std::collections::BTreeSet<Vec<u8>> = [&d.main, &d.other].iter().map(|p| fs::read(a.at.join(p)).unwrap()).collect();
        // somebody writes on meanwhile: the choice was for something else
        let stale = Double { hashes: ([7; 32], d.hashes.1), ..d.clone() };
        assert_eq!(a.hub.keep_main(&f, &stale), None);
        let u = if main_stays { a.hub.keep_main(&f, &d) } else { a.hub.keep_other(&f, &d) }.expect("the choice was not carried out");
        until("one version", 15, || [&a, &b].iter().all(|d| d.hub.state(&f).unwrap().doubles.is_empty()));
        calm(&[&a, &b], &f, 20);
        a.hub.undo(&f, &u);
        until("two versions again", 15, || [&a, &b].iter().all(|d| d.hub.state(&f).unwrap().doubles.len() == 1));
        calm(&[&a, &b], &f, 20);
        let d = a.hub.state(&f).unwrap().doubles[0].clone();
        assert_eq!(both, [&d.main, &d.other].iter().map(|p| fs::read(a.at.join(p)).unwrap()).collect(), "undone, but not the same two");
        a.hub.keep_main(&f, &d).unwrap();
        until("one version", 15, || [&a, &b].iter().all(|d| d.hub.state(&f).unwrap().doubles.is_empty()));
        calm(&[&a, &b], &f, 20);
    }
    // history in parts, with the device whose version took its place
    for i in 0..7 { put(&a, "h.md", format!("text {i}").as_bytes()); until("the text", 10, || fs::read(b.at.join("h.md")).is_ok_and(|x| x == format!("text {i}").as_bytes())); }
    let all = b.hub.history(&f, "h.md", None, 100);
    assert!(all.len() == 6 && all.iter().all(|o| o.past.by == 1), "{all:?}");
    let (x, y) = (b.hub.history(&f, "h.md", None, 4), b.hub.history(&f, "h.md", Some(&all[3]), 4));
    assert_eq!([x, y].concat(), all);
    // a file that suddenly holds nothing but zeros: the good one stays elsewhere, and nobody calls this one safe
    put(&a, "paint.psd", &stuff(7, 200_000));
    until("the painting", 10, || b.at.join("paint.psd").exists());
    calm(&[&a, &b], &f, 20);
    put(&a, "paint.psd", &vec![0; 200_000]);
    until("the warning", 15, || a.hub.state(&f).unwrap().stuck.iter().any(|s| s.why == Reason::Zeros && s.path == "paint.psd"));
    let s = a.hub.state(&f).unwrap();
    assert!(!s.with[0].has_all && s.now == Now::Held(1), "{s:?}");
    assert_eq!(fs::read(b.at.join("paint.psd")).unwrap(), stuff(7, 200_000));
    a.hub.stop();
    b.hub.stop();
}

/// A device that is not trusted any more gets nothing, not even when it is connected again; and many folders share four large transfers.
#[test]
fn a_dropped_device() {
    let r = place("drop");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    let _l = cable(&a, &b, 40_000_000);
    let mut all = vec![];
    for k in 0..3 {
        for i in 0..6 { put(&a, &format!("{k}/{i}.bin"), &stuff(k * 10 + i, 2_000_000)); }
        let f = rested(&a).hub.add(&a.at.join(k.to_string()), &format!("F{k}"), Mode::Same, &[2]).unwrap();
        b.hub.accept(&offered(&b, &f), &b.at.join(k.to_string())).unwrap();
        all.push(f);
    }
    let mut most = 0;
    until("all three folders", 60, || { (0..3).all(|k| (0..6).all(|i| b.at.join(format!("{k}/{i}.bin")).exists())) || { let n: usize = all.iter().map(|f| b.hub.state(f).unwrap().moving.len()).sum(); MOST.fetch_max(n, Relaxed); false } });
    most_of(&mut most, MOST.load(Relaxed));
    println!("at most {most} large files at once");
    assert!((1..=5).contains(&most)); // the three are not asked at the same moment
    for f in &all { calm_at(&a, &b, f); }
    put(&a, "3/x.txt", b"x");
    let g = rested(&a).hub.add(&a.at.join("3"), "F3", Mode::Same, &[2]).unwrap();
    offered(&b, &g);
    b.hub.drop_device(1).unwrap();
    assert!(b.hub.offers().is_empty() && b.hub.folders().iter().all(|f| f.with.is_empty() && f.without.contains(&1)));
    let _l2 = cable(&a, &b, 0);
    put(&a, "0/secret.txt", b"not for the phone");
    put(&b, "0/mine.txt", b"not for the laptop");
    std::thread::sleep(Duration::from_millis(1500));
    assert!(!b.at.join("0/secret.txt").exists() && !a.at.join("0/mine.txt").exists());
    // the person shares it again
    b.hub.share(&all[0], 1).unwrap();
    until("shared again", 15, || b.at.join("0/secret.txt").exists() && a.at.join("0/mine.txt").exists());
    a.hub.stop();
    b.hub.stop();
}
static MOST: std::sync::atomic::AtomicUsize = std::sync::atomic::AtomicUsize::new(0);
fn most_of(m: &mut usize, n: usize) { *m = (*m).max(n); }
fn calm_at(a: &Dev, b: &Dev, f: &Fid) { until("quiet", 20, || [a, b].iter().all(|d| d.hub.state(f).unwrap().now == Now::Same)); }

/// Lines that break all the time, large and small files, two and three devices, all changing things. In the end all is the same and
/// everything the last writer of each place wrote is there.
#[test]
fn bad_lines() {
    let cases = get("CASES", 4);
    for case in get("FROM", 0)..cases {
        let seed = get("SEED", 1) * 1000 + case;
        let mut g = Rng(seed);
        let r = place(&format!("lines{case}"));
        let n = 2 + g.r(2);
        let devs: Vec<Dev> = (0..n).map(|i| dev(&r.0, i as u64 + 1, ["Laptop", "Phone", "Tablet"][i])).collect();
        for i in 0..20 { put(&devs[0], &format!("d{}/{i}.md", i % 4), format!("start {i}").as_bytes()); }
        put(&devs[0], "paint.psd", &stuff(seed, 6_000_000));
        let f = devs[0].hub.add(&devs[0].at, "All", Mode::Same, &(2..=n as u64).collect::<Vec<_>>()).unwrap();
        let mut lines: BTreeMap<(usize, usize), Cable> = BTreeMap::new();
        for i in 1..n { let l = cable(&devs[0], &devs[i], 0); devs[i].hub.accept(&offered(&devs[i], &f), &devs[i].at).unwrap(); lines.insert((0, i), l); }
        let mut wrote: Vec<(String, Vec<u8>)> = vec![];
        for step in 0..40u64 {
            match g.r(10) {
                0..=2 => { let (i, j) = (g.r(n - 1), n - 1); if i != j { if let Some(l) = lines.insert((i, j), cable(&devs[i], &devs[j], [0, 300_000, 3_000_000][g.r(3)])) { l.cut.store(true, Relaxed); } } }
                3 | 4 => if let Some((_, l)) = lines.iter().nth(g.r(lines.len().max(1))) { l.cut.store(true, Relaxed); },
                5 => { let d = &devs[g.r(n)]; let mut b = fs::read(d.at.join("paint.psd")).unwrap_or_else(|_| stuff(seed, 6_000_000)); if b.is_empty() { b = stuff(seed, 6_000_000); } let i = g.r(b.len()); b.splice(i..i, step.to_le_bytes()); let _ = fs::write(d.at.join("paint.psd"), &b); }
                _ => { let d = g.r(n); let p = format!("d{}/{}-{step}.md", g.r(4), devs[d].name); let b = stuff(g.n(), g.r(120_000)); put(&devs[d], &p, &b); wrote.push((p, b)); }
            }
            std::thread::sleep(Duration::from_millis(g.r(120) as u64));
        }
        for l in lines.values() { l.cut.store(true, Relaxed); }
        let mut l = vec![];
        for i in 0..n { for j in i + 1..n { l.push(cable(&devs[i], &devs[j], 0)); } }
        let all: Vec<&Dev> = devs.iter().collect();
        let t = calm(&all, &f, 60);
        let now = tree(&devs[0].at);
        for (p, b) in &wrote { assert!(now.get(p) == Some(b), "case {case} seed {seed}: {p} is not there or not right"); }
        for i in 0..20 { assert!(now.contains_key(&format!("d{}/{i}.md", i % 4))); }
        println!("case {case}: {n} devices the same {t:?} after the lines were good again, {} files", now.len());
        for d in &devs { d.hub.stop(); }
    }
}

/// Large numbers.
#[test]
#[ignore]
fn many_files() {
    let r = place("many");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    let n = get("FILES", 50_000);
    for i in 0..n { let p = a.at.join(format!("{}/{}", i % 50, i / 50 % 20)); if i < 1000 { fs::create_dir_all(&p).unwrap(); } fs::write(p.join(format!("note {i}.md")), stuff(i, 200 + (i % 3000) as usize)).unwrap(); }
    let t = Instant::now();
    let f = rested(&a).hub.add(&a.at, "Many", Mode::Same, &[2]).unwrap();
    until("the first look", 600, || a.hub.state(&f).unwrap().files == n);
    println!("{n} files: first look {:?}", t.elapsed());
    let _l = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    println!("copied to the other device: {:?}", { let t = Instant::now(); until("all there", 1800, || b.hub.state(&f).unwrap().now == Now::Same && a.hub.state(&f).unwrap().now == Now::Same); t.elapsed() });
    for _ in 0..3 {
        let x = format!("{:?}", Instant::now());
        put(&a, "7/7/new.md", x.as_bytes());
        println!("one note: {:?}", until("the note", 60, || fs::read(b.at.join("7/7/new.md")).is_ok_and(|b| b == x.as_bytes())));
    }
    // it is known there only when it has been written down that it came
    until("written down", 60, || b.hub.state(&f).unwrap().now == Now::Same);
    fs::remove_file(b.at.join("7/7/new.md")).unwrap();
    println!("one deletion: {:?}", until("the deletion", 60, || !a.at.join("7/7/new.md").exists()));
    a.hub.stop();
    b.hub.stop();
}

#[test]
fn a_pattern() {
    use joyportal_sync::core::Skip;
    let s = Skip::new(&["*.tmp", ".obsidian/workspace*.json", "Films/", "a/**/z", "!keep.tmp"]);
    for (p, x) in [("x.tmp", true), ("d/X.TMP", true), ("x.tmp2", false), ("keep.tmp", false), (".obsidian/workspace-mobile.json", true), ("d/.obsidian/workspace.json", false), ("Films/a/b.mp4", true), ("old/films/b", true), ("myfilms/b", false), ("a/b/c/z", true), ("a/z", false), ("a/b/z/q", true)] { assert_eq!(s.has(p), x, "{p}"); }
}

/// The app started twice: the second one keeps its hands off, and takes over when the first one is gone.
#[test]
fn a_second_program() {
    let r = place("twice");
    let a = dev(&r.0, 1, "Laptop");
    put(&a, "x.md", b"x");
    let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    until("the first look", 10, || a.hub.state(&f).unwrap().files == 1);
    assert!(Hub::start(&r.0.join("Laptop-app"), 1, "Laptop").is_err(), "two programs with one list of folders");
    // with a list of its own it may run, but not keep the same folder
    let (c, _ev) = Hub::start(&r.0.join("Other-app"), 9, "Other").unwrap();
    assert!(matches!(c.check(&a.at), Err(Refuse::Other(_))) && c.add(&a.at, "F", Mode::Same, &[]).is_err());
    c.stop();
    a.hub.stop();
    let (b, _ev) = Hub::start(&r.0.join("Laptop-app"), 1, "Laptop").unwrap();
    until("taking over", 20, || b.state(&f).unwrap().files == 1);
    b.stop();
}

// ---------- what the first independent review found, one test for each; the numbers are those of the report ----------
/// Two devices with these files, already the same.
fn pair(name: &str, files: &[(&str, &[u8])]) -> (Place, Dev, Dev, Fid, Cable) {
    let r = place(name);
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for (p, x) in files { put(&a, p, x); }
    let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    let c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 30);
    (r, a, b, f, c)
}
fn ms(n: u64) { std::thread::sleep(Duration::from_millis(n)); }
fn st(d: &Dev, f: &Fid) -> State { d.hub.state(f).unwrap() }
fn all_of(d: &Dev, f: &Fid) -> bool { st(d, f).with[0].has_all }
fn stops(all: &[&Dev]) { for d in all { d.hub.stop(); } }

/// A large file was deleted where it was made, while that part was left out there, and before anybody had fetched it. Everybody says
/// clearly that they do not have it: that is no failed transfer, after which one waits longer each time, and all come to rest soon.
#[test]
fn r20_nobody_has_it() {
    let (_r, a, b, f, c) = pair("r20", &[("a.md", b"a")]);
    c.cut.store(true, Relaxed);
    until("the line is cut", 10, || !st(&a, &f).with[0].here);
    let n = st(&a, &f).files;
    put(&a, "x/big.bin", &stuff(9, 400_006));
    until("it is noted", 20, || st(&a, &f).files == n + 1);
    a.hub.leave_out(&f, vec!["x/".into()]).unwrap();
    ms(300);
    fs::remove_file(a.at.join("x/big.bin")).unwrap();
    ms(300);
    let _c = cable(&a, &b, 0);
    ms(300);
    a.hub.leave_out(&f, vec![]).unwrap();
    let t = Instant::now();
    calm(&[&a, &b], &f, 14);
    println!("at rest after {:?}", t.elapsed());
    assert!(!a.at.join("x/big.bin").exists() && !b.at.join("x/big.bin").exists());
    stops(&[&a, &b]);
}
/// A folder that was given up, cleared out and accepted again comes back in full, and nothing is deleted elsewhere.
#[test]
fn r01_accepted_again() {
    let files: Vec<(String, Vec<u8>)> = (0..15).map(|i| (format!("painting {i}.kra"), stuff(i, 5000))).collect();
    let (_r, a, b, f, _c) = pair("r01", &files.iter().map(|x| (x.0.as_str(), x.1.as_slice())).collect::<Vec<_>>());
    b.hub.forget(&f).unwrap();
    until("the laptop knows", 5, || !st(&a, &f).with[0].joined && !all_of(&a, &f));
    for x in tree(&b.at).keys() { fs::remove_file(b.at.join(x)).unwrap(); }
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 20);
    assert_eq!((tree(&a.at).len(), tree(&b.at).len()), (15, 15));
    // the same if the person adds it by hand, without anybody else there
    a.hub.forget(&f).unwrap();
    fs::remove_file(a.at.join("painting 3.kra")).unwrap();
    assert_eq!(rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap(), f);
    calm(&[&a, &b], &f, 20);
    assert_eq!((tree(&a.at).len(), tree(&b.at).len()), (15, 15));
    stops(&[&a, &b]);
}
/// A choice counts for what the person saw, and once. Opposite choices on two devices at the same time lose nothing.
#[test]
fn r02_choices() {
    let (_r, a, b, f, _c) = pair("r02", &[("note.md", b"start")]);
    let two = |n: &str| {
        for d in [&a, &b] { d.hub.pause(&f, true).unwrap(); }
        ms(150);
        put(&a, "note.md", format!("laptop {n}").as_bytes());
        ms(30);
        put(&b, "note.md", format!("phone {n}").as_bytes());
        for d in [&a, &b] { d.hub.pause(&f, false).unwrap(); }
        until("two versions", 15, || [&a, &b].iter().all(|d| st(d, &f).doubles.len() == 1));
        calm(&[&a, &b], &f, 20);
    };
    two("1");
    let d = st(&a, &f).doubles[0].clone();
    assert!(a.hub.keep_other(&f, &d).is_some());
    let again = a.hub.keep_other(&f, &d);
    until("one version", 10, || [&a, &b].iter().all(|d| st(d, &f).doubles.is_empty()));
    assert!(again.is_none() && a.hub.keep_other(&f, &d).is_none() && b.hub.keep_other(&f, &d).is_none());
    calm(&[&a, &b], &f, 20);
    assert_eq!(tree(&a.at).len(), 1);
    two("2");
    for d in [&a, &b] { d.hub.pause(&f, true).unwrap(); }
    ms(150);
    // paused, a choice still works on the device itself
    let d = st(&a, &f).doubles[0].clone();
    assert!(a.hub.keep_main(&f, &d).is_some() && b.hub.keep_other(&f, &d).is_some());
    for d in [&a, &b] { d.hub.pause(&f, false).unwrap(); }
    calm(&[&a, &b], &f, 20);
    let t = tree(&a.at);
    assert!(t.values().any(|v| v == b"laptop 2") && t.values().any(|v| v == b"phone 2"), "{}", short(&t));
    stops(&[&a, &b]);
}
/// "I have it not yet" is not "I do not have it", and giving up never takes away what somebody has.
#[test]
fn r04_giving_up() {
    let r = place("r04");
    let (a, b, c) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Tablet"), dev(&r.0, 3, "Phone"));
    put(&a, "x.md", b"x");
    let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    let _ab = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 20);
    b.hub.share(&f, 3).unwrap();
    let _bc = cable(&b, &c, 150_000);
    c.hub.accept(&offered(&c, &f), &c.at).unwrap();
    calm(&[&a, &b, &c], &f, 20);
    a.hub.unshare(&f, 3).unwrap();
    ms(300);
    let big = stuff(4, 3_000_000);
    put(&c, "painting.kra", &big);
    until("it arrives at the laptop", 90, || fs::read(a.at.join("painting.kra")).is_ok_and(|x| x == big));
    assert!(fs::read(c.at.join("painting.kra")).is_ok_and(|x| x == big) && fs::read(b.at.join("painting.kra")).is_ok_and(|x| x == big));
    stops(&[&a, &b, &c]);
}
fn engine(root: &Path, life: u64) -> joyportal_sync::engine::Engine<RealDisk> {
    if RealDisk::whose(root).is_none() { fs::create_dir_all(root).unwrap(); RealDisk::make(root, [5; 16], 1, false).unwrap(); }
    let (core, plans, mut disk) = RealDisk::open(root, [5; 16], &root.with_extension("count")).unwrap();
    disk.rest = (0, 0);
    joyportal_sync::engine::Engine::open(core, plans, disk, life << 8).unwrap()
}
/// History of the last day stays whatever the room, what was deleted stays longest, and a crash in the midst of many deletions mixes
/// nothing up.
#[test]
fn r05_history() {
    use joyportal_sync::core::Op;
    use joyportal_sync::engine::Disk;
    let r = place("r05");
    let at = r.0.join("F");
    let mut e = engine(&at, 1);
    for i in 0..30 { fs::write(at.join(format!("Painting {i}.kra")), stuff(i, 100_000)).unwrap(); }
    ms(50);
    e.scan(9999).unwrap();
    // killed after the files went, before it was written down
    let plans: Vec<(u64, Op)> = e.core.index.keys().enumerate().map(|(i, k)| (i as u64 + 1, Op::Remove { key: k.clone() })).collect();
    e.core.count += 1;
    { let joyportal_sync::engine::Engine { core, disk, .. } = &mut e; disk.save(core, &plans, true).unwrap(); }
    for (n, op) in &plans { if let Op::Remove { key } = op { let x = e.core.index[key].clone(); e.disk.remove(*n, &x).unwrap(); } }
    drop(e);
    let mut e = engine(&at, 2);
    assert!(e.disk.past.len() == 30 && e.disk.past.values().all(|p| p.id != [0; 16] && p.path.starts_with("Painting ")), "{:?}", e.disk.past.values().next());
    e.disk.thin(180, 1, None).unwrap();
    assert_eq!(e.disk.past.len(), 30, "history of today went");
    let old = |e: &mut joyportal_sync::engine::Engine<RealDisk>, h: i64| for p in e.disk.past.values_mut() { p.aged -= h * 3600 * 1_000_000_000; };
    old(&mut e, 25);
    // a question about vanished files has been open since then: the day around it stays, whatever the room
    let when = e.disk.past.values().next().unwrap().when;
    e.disk.thin(180, 1, Some(when)).unwrap();
    assert_eq!(e.disk.past.len(), 30, "what lay close to the question went");
    e.disk.thin(180, 1 << 30, None).unwrap();
    assert_eq!(e.disk.past.len(), 30, "one of thirty paintings stands for all");
    // little room: what was only replaced goes first
    for (i, p) in e.disk.past.values_mut().enumerate() { if i % 2 == 0 { p.why = Why::Replaced; } }
    e.disk.thin(180, 1_600_000, Some(when - 48 * 3600 * 1_000_000_000)).unwrap();
    assert!(e.disk.past.values().filter(|p| p.why == Why::Deleted).count() == 15 && e.disk.past.len() < 18, "{}", e.disk.past.len());
    old(&mut e, 24 * 200);
    e.disk.thin(180, 1 << 30, None).unwrap();
    assert!(e.disk.past.is_empty() && fs::read_dir(at.join(".joy-portal/out")).unwrap().count() == 0);
}
/// A name that this disk cannot write gets a look-alike, and an edit of it is an edit of that very file.
#[test]
fn r10_a_look_alike() {
    use joyportal_sync::core::{Body, Dot, Place as At, Rec};
    let r = place("r10");
    let at = r.0.join("F");
    let mut e = engine(&at, 1);
    let long = format!("Questions/{}?.md", "\u{3b1}".repeat(130));
    for (n, name) in ["Questions/What is faith?.md", &long].into_iter().enumerate() {
        let b = format!("from Linux {n}").into_bytes();
        let h = e.disk.arrived_small(&b).unwrap();
        let mut rec = Rec::default();
        rec.place.live.push((Dot { life: 9, seq: 1 }, At::At { path: name.into(), with: vec![h] }));
        rec.place.seen.push((9, 1));
        rec.body.live.push((Dot { life: 9, seq: 2 }, Body { hash: h, size: b.len() as u64, mtime: 1_700_000_000_000_000_000, by: 2 }));
        rec.body.seen.push((9, 2));
        e.core.merge([n as u8 + 1; 16], &rec);
    }
    e.apply().unwrap();
    assert_eq!(e.scan(99).unwrap().changes, 0);
    let real: Vec<String> = tree(&at).into_keys().collect();
    assert_eq!(real.len(), 2, "{real:?}");
    println!("{real:?}");
    for p in &real { fs::write(at.join(p), b"edited here").unwrap(); }
    ms(50);
    assert_eq!(e.glance(&real).unwrap().map(|l| l.changes), Some(2));
    let v = e.core.view().0;
    assert!(v.len() == 2 && v.values().any(|i| i.path == long) && v.values().any(|i| i.path == "Questions/What is faith?.md"), "{:?}", v.keys());
    drop(e);
    let mut e = engine(&at, 2);
    assert_eq!(e.scan(99).unwrap().changes, 0);
    assert_eq!(e.core.view().0.len(), 2);
}
/// Killed between the two steps of a rename that only changes capitals: the file comes out again, also if somebody took the name.
#[test]
fn r14_parked() {
    use joyportal_sync::core::{Op, key};
    use joyportal_sync::engine::Disk;
    for taken in [false, true] {
        let r = place(if taken { "r14b" } else { "r14a" });
        let at = r.0.join("F");
        let mut e = engine(&at, 1);
        fs::write(at.join("note.md"), b"the only copy").unwrap();
        ms(50);
        e.scan(9).unwrap();
        let place = e.core.index["note.md"].place.clone();
        e.core.count += 1;
        { let joyportal_sync::engine::Engine { core, disk, .. } = &mut e; disk.save(core, &[(1, Op::Rename { from: "note.md".into(), to: "Note.md".into(), place })], true).unwrap(); }
        drop(e);
        let name: String = blake3::hash(key("Note.md").as_bytes()).as_bytes()[..16].iter().map(|b| format!("{b:02x}")).collect();
        fs::rename(at.join("note.md"), at.join(format!(".joy-portal/in/{name}.parked"))).unwrap();
        if taken { fs::write(at.join("Note.md"), b"made meanwhile").unwrap(); }
        let mut e = engine(&at, 2);
        ms(50);
        e.scan(9).unwrap();
        let t = tree(&at);
        println!("{t:?}");
        assert!(t.values().any(|b| b == b"the only copy") && t.len() == 1 + taken as usize && t.contains_key("Note.md"), "{t:?}");
        assert_eq!(e.core.view().0.len(), t.len());
    }
}
/// No short name leads into the hidden folder, even past the check of what other devices send.
#[test]
#[cfg(windows)]
fn r16_short_name() {
    use joyportal_sync::core::{Body, Dot, Place as At, Rec};
    let r = place("r16");
    let at = r.0.join("F");
    let mut e = engine(&at, 1);
    let o = std::process::Command::new("cmd").args(["/c", "dir", "/x", "/a"]).arg(&at).output().unwrap();
    let Some(short) = String::from_utf8_lossy(&o.stdout).lines().find(|l| l.contains(".joy-portal")).and_then(|l| l.split_whitespace().rev().nth(1).map(String::from)).filter(|s| s.contains('~')) else { println!("this drive has no short names"); return };
    println!("{short}");
    for (n, name) in [format!("{short}/out/00000000000000ff"), format!("{short}/x.md"), "PROGRA~1/fine.md".into()].into_iter().enumerate() {
        let b = format!("from a peer {n}").into_bytes();
        let h = e.disk.arrived_small(&b).unwrap();
        let mut rec = Rec::default();
        rec.place.live.push((Dot { life: 9, seq: 1 }, At::At { path: name, with: vec![h] }));
        rec.place.seen.push((9, 1));
        rec.body.live.push((Dot { life: 9, seq: 2 }, Body { hash: h, size: b.len() as u64, mtime: 1_700_000_000_000_000_000, by: 2 }));
        rec.body.seen.push((9, 2));
        e.core.merge([n as u8 + 1; 16], &rec);
    }
    let _ = e.apply().unwrap();
    assert!(!at.join(".joy-portal/out/00000000000000ff").exists() && !at.join(".joy-portal/x.md").exists());
    assert_eq!(fs::read(at.join("PROGRA~1/fine.md")).unwrap(), b"from a peer 2");
}
/// Somebody saves a file within microseconds of its arrival, of a newer version of it, or of a new name for it: the next look notices.
#[test]
fn r17_at_once() {
    use joyportal_sync::core::{Body, Dot, Place as At, Rec};
    let r = place("r17");
    let at = r.0.join("F");
    let mut e = engine(&at, 1);
    let mut hits = [0; 3];
    // what the other device says: this file, there, with that in it
    let says = |e: &mut joyportal_sync::engine::Engine<RealDisk>, i: u32, seq: u64, name: &str, text: &str| {
        let hash = e.disk.arrived_small(text.as_bytes()).unwrap();
        let mut rec = Rec::default();
        rec.place.live.push((Dot { life: 9, seq }, At::At { path: name.into(), with: vec![hash] }));
        rec.place.seen.push((9, seq));
        rec.body.live.push((Dot { life: 9, seq: seq + 1 }, Body { hash, size: text.len() as u64, mtime: 1_700_000_000_000_000_000 + seq as i64 * 1_000_000_000, by: 2 }));
        rec.body.seen.push((9, seq + 1));
        let mut id = [7; 16];
        id[..4].copy_from_slice(&i.to_le_bytes());
        e.core.merge(id, &rec);
    };
    for i in 0..450u32 {
        let kind = i as usize % 3;
        let (first, second, mine) = (format!("{i}.md"), format!("new {i}.md"), format!("saved by the person {i:>6}"));
        if kind > 0 { says(&mut e, i, 1, &first, &format!("from the other side {i:>5}")); e.apply().unwrap(); }
        let (name, text) = match kind { 0 => (&first, format!("from the other side {i:>6}")), 1 => (&first, format!("changed over there  {i:>6}")), _ => (&second, format!("from the other side {i:>5}")) };
        says(&mut e, i, 3, name, &text);
        let (p, m) = (at.join(name), mine.clone());
        // waits for the very moment that the file has what the engine put there
        let person = std::thread::spawn(move || { let t = Instant::now(); while t.elapsed() < Duration::from_secs(2) {
            // a new name: the first one who can open it for writing; the same length, so that only the date tells
            if kind != 1 { if let Ok(mut f) = fs::File::options().write(true).open(&p) { use std::io::Write; return f.write_all(m.as_bytes()).is_ok(); } }
            else if fs::read(&p).is_ok_and(|x| x == text.as_bytes()) { return fs::write(&p, &m).is_ok(); }
        } false });
        e.apply().unwrap();
        let saved = person.join().unwrap();
        for _ in 0..50 { if e.scan(99).unwrap().unread == 0 { break; } ms(5); }
        let there = fs::read(at.join(name)).unwrap();
        if saved { hits[kind] += 1; assert_eq!(there, mine.as_bytes()); }
        let known = e.core.index.get(name).map(|x| x.hash);
        assert_eq!(known, Some(*blake3::hash(&there).as_bytes()), "round {i}, kind {kind}: the engine does not know what the person saved");
    }
    println!("saved at once after arriving, changing, moving: {hits:?} of 150 each");
}
/// An answer to a question that has grown meanwhile: a yes deletes nothing that was not shown, a no brings everything back.
#[test]
fn r19_old_answers() {
    let files: Vec<(String, Vec<u8>)> = (0..40).map(|i| (format!("d/{i}.md"), stuff(i, 50))).collect();
    let (_r, a, b, f, _c) = pair("r19", &files.iter().map(|x| (x.0.as_str(), x.1.as_slice())).collect::<Vec<_>>());
    fs::remove_dir_all(b.at.join("d")).unwrap();
    until("the question", 10, || st(&a, &f).vanished.first().is_some_and(|v| v.files == 40));
    let old = Vanished { files: 38, what: [7; 16], ..st(&a, &f).vanished[0].clone() };
    a.hub.allow(&f, &old, true);
    ms(1500);
    assert!(tree(&a.at).len() == 40 && st(&a, &f).now == Now::Vanished(40));
    a.hub.allow(&f, &old, false);
    until("all back", 20, || tree(&b.at).len() == 40);
    calm(&[&a, &b], &f, 20);
    assert_eq!(tree(&a.at).len(), 40);
    stops(&[&a, &b]);
}
/// Android gives the number of a deleted file to the next new one. Thirty deleted and some new ones written are still thirty deleted, and
/// all of them can come back.
#[test]
fn r18_used_again() {
    let r = place("r18");
    let at = r.0.join("F");
    let mut e = engine(&at, 1);
    for i in 0..30 { fs::write(at.join(format!("{i}.md")), format!("note {i}")).unwrap(); }
    fs::write(at.join("old name.md"), b"moved, not changed").unwrap();
    e.scan(99).unwrap();
    for i in 0..30 { fs::remove_file(at.join(format!("{i}.md"))).unwrap(); if i % 3 == 0 { fs::write(at.join(format!("new {i}.md")), format!("something else {i}")).unwrap(); } }
    fs::rename(at.join("old name.md"), at.join("new name.md")).unwrap();
    let l = e.scan(20).unwrap();
    assert_eq!((l.held, l.names.iter().any(|n| n == "old name.md")), (30, false), "{l:?}");
}
/// From the moment that watching has begun, nothing is missed. (Windows remembers what happens only from the first question on; a file
/// saved while the first look was going on was once not seen for ten minutes.)
#[test]
fn a_watcher() {
    let r = place("watch");
    for i in 0..300 {
        let at = r.0.join(i.to_string());
        fs::create_dir_all(at.join("sub")).unwrap();
        let (tx, rx) = std::sync::mpsc::channel();
        let w = joyportal_sync::watch::Watch::start(&at, move |c| { let _ = tx.send(c); true }).unwrap();
        fs::write(at.join("sub/note.md"), b"x").unwrap();
        let t = Instant::now();
        loop {
            match rx.recv_timeout(Duration::from_secs(5)) { Ok(Some(p)) if p.iter().any(|p| p == "sub/note.md") => break, Ok(None) => break, Ok(_) => {} Err(_) => panic!("round {i}: nothing heard for {:?}", t.elapsed()) }
        }
        drop(w);
    }
}
/// Bringing something back goes the same safe way as everything else, also while a program holds on to the file.
#[test]
fn r06_bringing_back() {
    let (_r, a, b, f, _c) = pair("r06", &[("d/note.md", b"first"), ("gone.md", b"gone")]);
    put(&a, "d/note.md", b"second");
    calm(&[&a, &b], &f, 10);
    until("history", 10, || !b.hub.history(&f, "d/note.md", None, 9).is_empty());
    let old = b.hub.history(&f, "d/note.md", None, 9)[0].clone();
    #[cfg(windows)]
    {
        use std::os::windows::fs::OpenOptionsExt;
        let hold = fs::File::options().read(true).share_mode(1).open(b.at.join("d/note.md")).unwrap();
        b.hub.bring_back(&f, old.n);
        ms(1500);
        drop(hold);
    }
    #[cfg(not(windows))]
    b.hub.bring_back(&f, old.n);
    until("the first one again", 20, || [&a, &b].iter().all(|d| fs::read(d.at.join("d/note.md")).is_ok_and(|x| x == b"first")));
    calm(&[&a, &b], &f, 20);
    assert!(b.hub.history(&f, "d/note.md", None, 9).iter().any(|o| fs::read(b.hub.old_file(&f, o.n).unwrap()).is_ok_and(|x| x == b"second")));
    fs::remove_dir_all(a.at.join("d")).unwrap();
    fs::remove_file(a.at.join("gone.md")).unwrap();
    until("deleted", 10, || tree(&b.at).is_empty());
    for (p, x) in [("d/note.md", b"first".as_slice()), ("gone.md", b"gone")] {
        let old = b.hub.history(&f, p, None, 1)[0].clone();
        assert_eq!(old.past.why, Why::Deleted);
        b.hub.bring_back(&f, old.n);
        until("the deleted one again", 20, || [&a, &b].iter().all(|d| fs::read(d.at.join(p)).is_ok_and(|y| y == x)));
    }
    calm(&[&a, &b], &f, 20);
    stops(&[&a, &b]);
}
/// "It has all" is only said when it is true.
#[test]
fn r07_has_all() {
    let files: Vec<(String, Vec<u8>)> = (0..60).map(|i| (format!("DCIM/{i}.jpg"), stuff(i, 50))).collect();
    let (r, a, b, f, _c) = pair("r07", &files.iter().map(|x| (x.0.as_str(), x.1.as_slice())).collect::<Vec<_>>());
    until("safe", 10, || all_of(&a, &f));
    // the phone was emptied, and its question is still open
    for x in tree(&b.at).keys() { fs::remove_file(b.at.join(x)).unwrap(); }
    until("the question", 10, || st(&b, &f).vanished.first().is_some_and(|v| v.files == 60) && st(&a, &f).vanished.first().is_some_and(|v| v.device == 2));
    until("not safe", 5, || !all_of(&a, &f)); // the number may still be growing: a no counts all the same
    let v = st(&a, &f).vanished[0].clone();
    a.hub.allow(&f, &v, false);
    calm(&[&a, &b], &f, 20);
    until("safe again", 10, || all_of(&a, &f) && tree(&b.at).len() == 60);
    // a folder on the phone is only a link to another place: nothing is put through it, and nobody pretends
    #[cfg(windows)]
    {
        let other = r.0.join("elsewhere");
        fs::create_dir_all(&other).unwrap();
        let link = b.at.join("Pics");
        assert!(std::process::Command::new("cmd").args(["/c", "mklink", "/J"]).arg(&link).arg(&other).output().unwrap().status.success());
        for i in 0..5 { put(&a, &format!("Pics/{i}.jpg"), &stuff(100 + i, 5000)); }
        until("not safe", 10, || !all_of(&a, &f));
        ms(3000);
        assert!(!all_of(&a, &f) && st(&a, &f).now != Now::Same && fs::read_dir(&other).unwrap().count() == 0);
        until("said on the phone", 20, || st(&b, &f).stuck.iter().any(|s| s.why == Reason::NoPlace && s.path.starts_with("Pics")));
        fs::remove_dir(&link).unwrap();
        calm(&[&a, &b], &f, 90);
        assert_eq!(tree(&b.at).len(), 65);
    }
    let _ = &r;
    // an exception inside something that is left out does arrive
    b.hub.leave_out(&f, vec!["Films/".into(), "!Films/keep.mp4".into()]).unwrap();
    put(&a, "Films/long.mp4", &stuff(1, 9000));
    put(&a, "Films/keep.mp4", &stuff(2, 9000));
    until("the exception", 15, || b.at.join("Films/keep.mp4").exists());
    ms(500);
    assert!(!b.at.join("Films/long.mp4").exists() && a.at.join("Films/keep.mp4").exists());
    stops(&[&a, &b]);
}
/// What is not kept is not called safe.
#[test]
fn r08_only_here() {
    let (r, a, b, f, _c) = pair("r08", &[("note.md", b"note"), ("clip.mp4", &stuff(1, 70_000)), ("tag.mp3", &stuff(2, 5000))]);
    until("safe", 10, || all_of(&a, &f) && all_of(&b, &f));
    // an edit that keeps length and date
    let p = a.at.join("tag.mp3");
    let t = fs::metadata(&p).unwrap().modified().unwrap();
    let new = stuff(3, 5000);
    fs::write(&p, &new).unwrap();
    fs::File::options().write(true).open(&p).unwrap().set_modified(t).unwrap();
    until("the edit that kept its date", 15, || fs::read(b.at.join("tag.mp3")).is_ok_and(|x| x == new));
    // moved into a part that this device leaves out: a move for the other one, not a deletion
    b.hub.leave_out(&f, vec!["Mine/".into()]).unwrap();
    ms(500);
    fs::create_dir_all(b.at.join("Mine")).unwrap();
    fs::rename(b.at.join("clip.mp4"), b.at.join("Mine/clip.mp4")).unwrap();
    until("moved", 15, || a.at.join("Mine/clip.mp4").exists() && !a.at.join("clip.mp4").exists());
    assert!(b.at.join("Mine/clip.mp4").exists());
    // something that is only there
    put(&b, "Mine/diary.txt", b"only on the phone");
    until("counted", 40, || st(&b, &f).apart == 1 && !all_of(&b, &f));
    #[cfg(windows)]
    {
        use std::os::windows::fs::OpenOptionsExt;
        // a name that Windows used to forbid; made the way that always works
        let raw = PathBuf::from(format!(r"\\?\{}\Con.md", a.at.display()));
        fs::write(&raw, b"a file called Con").unwrap();
        until("Con.md", 15, || tree(&b.at).values().any(|x| x == b"a file called Con"));
        // held by a program
        put(&a, "held.docx", b"written");
        let hold = fs::File::options().read(true).write(true).share_mode(0).open(a.at.join("held.docx")).unwrap();
        a.hub.look(&f);
        until("not safe while held", 10, || !all_of(&a, &f) && st(&a, &f).now != Now::Same);
        ms(1500);
        assert!(!all_of(&a, &f) && st(&a, &f).now != Now::Same);
        drop(hold);
        until("then it goes", 40, || b.at.join("held.docx").exists());
        // a link
        let other = r.0.join("elsewhere");
        fs::create_dir_all(&other).unwrap();
        assert!(std::process::Command::new("cmd").args(["/c", "mklink", "/J"]).arg(a.at.join("Link")).arg(&other).output().unwrap().status.success());
        until("the link is named", 15, || st(&a, &f).stuck.iter().any(|s| s.why == Reason::Link && s.path == "Link") && !all_of(&a, &f));
        fs::remove_dir(a.at.join("Link")).unwrap();
    }
    let _ = &r;
    stops(&[&a, &b]);
}
/// Names of devices and files: nothing leaves the folder, nothing stops it, nothing is swallowed.
#[test]
fn r09_r10_names() {
    let r = place("r09");
    let (a, b) = (dev(&r.0, 1, "Laptop"), Dev { name: "Mum/Dad ../../evil: * \u{7} and a name that goes on and on and on and on", ..dev(&r.0, 2, "Phone") });
    let long = format!("{}.md", "n".repeat(246));
    let greek = format!("{}.md", "\u{3b1}".repeat(if cfg!(windows) { 146 } else { 126 })); // no more fits on Android
    put(&a, &long, b"start");
    let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    let c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 20);
    c.cut.store(true, Relaxed);
    until("alone", 10, || [&a, &b].iter().all(|d| st(d, &f).now == Now::Alone));
    put(&a, &long, b"laptop");
    ms(50);
    put(&b, &long, b"phone");
    ms(500);
    let c = cable(&a, &b, 0);
    until("two versions", 20, || [&a, &b].iter().all(|d| st(d, &f).doubles.len() == 1));
    calm(&[&a, &b], &f, 20);
    let t = tree(&a.at);
    assert!(t.len() == 2 && t.values().any(|x| x == b"laptop") && t.values().any(|x| x == b"phone"), "{}", short(&t));
    println!("{:?}", t.keys().collect::<Vec<_>>());
    put(&a, &greek, b"a long Greek title");
    put(&a, "after.md", b"after");
    until("the notes after it", 15, || b.at.join("after.md").exists() && tree(&b.at).values().any(|x| x == b"a long Greek title"));
    calm(&[&a, &b], &f, 20);
    let n = c.sent.load(Relaxed);
    ms(4000);
    assert!(c.sent.load(Relaxed) - n < 3000, "{} bytes for nothing", c.sent.load(Relaxed) - n);
    // a sign that Windows cannot write, edited there, stays one file. (Only one of the two is strict here, so the true name is made by hand.)
    #[cfg(windows)]
    {
        // two names that differ only in capitals: the Kelvin sign
        put(&a, "10 k.md", b"small letter");
        until("it goes over", 10, || b.at.join("10 k.md").exists());
        put(&a, "10 \u{212a}.md", b"Kelvin");
        until("the second one is named", 20, || st(&a, &f).stuck.iter().any(|s| s.why == Reason::Capitals && s.path == "10 \u{212a}.md"));
        for _ in 0..10 { ms(100); a.hub.look(&f); assert_eq!(fs::read(b.at.join("10 k.md")).unwrap(), b"small letter"); }
        assert!(!all_of(&a, &f));
    }
    stops(&[&a, &b]);
}
/// One file that nobody can read does not keep all others away.
#[test]
fn r11_joining() {
    let r = place("r11");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..5 { put(&a, &format!("{i}.md"), format!("note {i}").as_bytes()); }
    put(&a, "paint.kra", &stuff(1, 50_000));
    put(&b, "zeros.bin", &[0; 5000]);
    put(&b, "paint.kra", &[0; 50_000]);
    let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    until("the notes", 25, || tree(&b.at).len() == 7);
    until("named", 25, || st(&b, &f).stuck.iter().filter(|s| s.why == Reason::Zeros).count() == 2);
    assert!(!all_of(&a, &f), "a damaged file is no safe copy: {:?} {:?}", st(&a, &f), st(&b, &f));
    b.hub.repair(&f, "paint.kra");
    until("the good painting", 20, || fs::read(b.at.join("paint.kra")).is_ok_and(|x| x == stuff(1, 50_000)));
    fs::remove_file(b.at.join("zeros.bin")).unwrap();
    calm(&[&a, &b], &f, 60);
    assert_eq!(tree(&a.at).len(), 6);
    // the same for one that breaks later
    put(&b, "paint.kra", &[0; 50_000]);
    until("named", 25, || st(&b, &f).stuck.iter().any(|s| s.why == Reason::Zeros));
    b.hub.repair(&f, "paint.kra");
    until("the good painting", 20, || fs::read(b.at.join("paint.kra")).is_ok_and(|x| x == stuff(1, 50_000)));
    assert_eq!(fs::read(a.at.join("paint.kra")).unwrap(), stuff(1, 50_000));
    stops(&[&a, &b]);
}
/// Many small deletions are one large one; and a yes counts for what was shown.
#[test]
fn r12_the_question() {
    let files: Vec<(String, Vec<u8>)> = (0..60).map(|i| (format!("{i}.md"), format!("note {i}").into_bytes())).collect();
    let (_r, a, b, f, _c) = pair("r12", &files.iter().map(|x| (x.0.as_str(), x.1.as_slice())).collect::<Vec<_>>());
    for i in 0..40 { fs::remove_file(a.at.join(format!("{i}.md"))).unwrap(); ms(350); if !st(&a, &f).vanished.is_empty() { break; } }
    until("a question", 10, || !st(&a, &f).vanished.is_empty());
    assert!(tree(&b.at).len() >= 38, "only {} left", tree(&b.at).len());
    let v = st(&a, &f).vanished[0].clone();
    a.hub.allow(&f, &v, false);
    calm(&[&a, &b], &f, 20);
    // more go after the question was asked
    let left: Vec<String> = tree(&a.at).into_keys().collect();
    for x in &left[..25] { fs::remove_file(a.at.join(x)).unwrap(); }
    until("a question", 10, || st(&a, &f).vanished.first().is_some_and(|v| v.files == 25));
    let v = st(&a, &f).vanished[0].clone();
    for x in &left[25..] { fs::remove_file(a.at.join(x)).unwrap(); }
    a.hub.allow(&f, &v, true);
    // the yes counts for the 25 that were shown, or for none if more had been noticed before it came. The others wait
    until("a new question", 10, || { let n = tree(&b.at).len(); st(&a, &f).vanished.first().is_some_and(|v| v.files == n) && (n == left.len() || n == left.len() - 25) });
    ms(1500);
    assert!(tree(&b.at).len() >= left.len() - 25);
    let v = st(&a, &f).vanished[0].clone();
    b.hub.allow(&f, &v, true);
    until("all gone", 10, || tree(&b.at).is_empty());
    // a small folder that is emptied is asked about too
    for i in 0..5 { put(&a, &format!("s{i}.md"), b"small"); }
    until("there", 10, || tree(&b.at).len() == 5);
    calm(&[&a, &b], &f, 10);
    for i in 0..5 { fs::remove_file(a.at.join(format!("s{i}.md"))).unwrap(); }
    until("a question", 10, || st(&a, &f).vanished.first().is_some_and(|v| v.files == 5));
    assert_eq!(tree(&b.at).len(), 5);
    stops(&[&a, &b]);
}
/// One place holds one folder.
#[test]
fn r13_one_place() {
    let r = place("r13");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    put(&a, "photo.jpg", b"photo");
    put(&b, "diary.md", b"diary");
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2]).unwrap();
    assert!(rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2]).is_err());
    let notes = b.hub.add(&b.at, "Notes", Mode::Same, &[]).unwrap();
    let _c = cable(&a, &b, 0);
    let o = offered(&b, &f);
    assert!(b.hub.accept(&o, &b.at).is_err());
    until("notes go on", 10, || st(&b, &notes).files == 1);
    // two taps on yes
    let to = r.0.join("Laptop photos");
    let ok = std::thread::scope(|s| { let t: Vec<_> = (0..4).map(|_| s.spawn(|| b.hub.accept(&o, &to).is_ok())).collect(); t.into_iter().filter(|_| true).map(|t| t.join().unwrap()).filter(|x| *x).count() });
    assert_eq!(ok, 1);
    until("the photo", 10, || to.join("photo.jpg").exists());
    // a folder that was another one before: that one's notebook says nothing about this one
    b.hub.forget(&notes).unwrap();
    b.hub.forget(&f).unwrap();
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    until("both", 15, || a.at.join("diary.md").exists() && b.at.join("photo.jpg").exists());
    calm(&[&a, &b], &f, 15);
    stops(&[&a, &b]);
}
/// What came for versions that nobody needs any more goes, and a pause is a pause.
#[test]
fn r14_r15_leftovers_and_switches() {
    let (_r, a, b, f, c) = pair("r14", &[("x.md", b"x")]);
    c.cut.store(true, Relaxed);
    let slow = cable(&a, &b, 1_500_000);
    let held = || walk(&b.at.join(".joy-portal/in"));
    put(&a, "painting.kra", &stuff(1, 6_000_000));
    until("it is on its way", 10, || slow.sent.load(Relaxed) > 1_500_000);
    for d in [&a, &b] { d.hub.pause(&f, true).unwrap(); }
    ms(1200); // what is in the pipe already
    let n = slow.sent.load(Relaxed);
    ms(1500);
    assert!(slow.sent.load(Relaxed) - n < 5_000, "{} bytes during the pause", slow.sent.load(Relaxed) - n);
    for d in [&a, &b] { d.hub.pause(&f, false).unwrap(); }
    for i in 2..5 { ms(700); put(&a, "painting.kra", &stuff(i, 6_000_000)); }
    until("the last one", 60, || fs::read(b.at.join("painting.kra")).is_ok_and(|x| x == stuff(4, 6_000_000)));
    until("nothing left over", 80, || held() < 100_000);
    // shared no longer, changed, and shared again over the same line
    for i in 0..4 {
        a.hub.unshare(&f, 2).unwrap();
        ms(200);
        put(&a, "x.md", format!("changed {i}").as_bytes());
        put(&b, "y.md", format!("changed there {i}").as_bytes());
        ms(400);
        a.hub.share(&f, 2).unwrap();
        until("the change", 15, || fs::read(b.at.join("x.md")).is_ok_and(|x| x == format!("changed {i}").as_bytes()) && fs::read(a.at.join("y.md")).is_ok_and(|x| x == format!("changed there {i}").as_bytes()));
    }
    calm(&[&a, &b], &f, 20);
    stops(&[&a, &b]);
}
fn walk(p: &Path) -> u64 { fs::read_dir(p).into_iter().flatten().flatten().map(|e| e.metadata().map_or(0, |m| m.len())).sum() }
/// A device that wants only small things now does not take the places of others.
#[test]
fn r15_small_things_only() {
    let r = place("r15");
    let (a, b, c) = (dev(&r.0, 1, "PC"), dev(&r.0, 2, "Phone"), dev(&r.0, 3, "Tablet"));
    let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2, 3]).unwrap();
    let (_x, _y) = (cable(&a, &b, 0), cable(&a, &c, 0));
    for d in [&b, &c] { d.hub.accept(&offered(d, &f), &d.at).unwrap(); }
    calm(&[&a, &b, &c], &f, 20);
    b.hub.pace(Pace::Small);
    for i in 0..6 { put(&b, &format!("film {i}.mp4"), &stuff(i, 2_000_000)); }
    put(&b, "note.md", b"small");
    until("the small one", 10, || a.at.join("note.md").exists() && c.at.join("note.md").exists());
    ms(500);
    put(&c, "painting.kra", &stuff(9, 500_000));
    let t = until("the painting of the tablet", 15, || fs::read(a.at.join("painting.kra")).is_ok_and(|x| x.len() == 500_000));
    println!("the painting came after {t:?}");
    b.hub.pace(Pace::Full);
    until("then the films", 45, || (0..6).all(|i| a.at.join(format!("film {i}.mp4")).exists()));
    stops(&[&a, &b, &c]);
}
