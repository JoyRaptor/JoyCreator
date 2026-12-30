//! Real folders on a real disk, in the temp folder, with made-up files only.
//!   `everyday`: two or three devices, a person who does everything imaginable, at the end all must agree and nothing be lost.
//!   `killed`: the engine runs as a program of its own and is killed again and again while a person goes on working in the
//!   same folder at the same moment.
//!   CASES=50 SEED=1 cargo test --test real -- --nocapture
use joyportal_sync::core::*;
use joyportal_sync::disk::*;
use joyportal_sync::engine::*;
use std::collections::{BTreeMap, BTreeSet};
use std::fs;
use std::path::{Path, PathBuf};

struct Rng(u64);
impl Rng {
    fn next(&mut self) -> u64 { self.0 = self.0.wrapping_add(0x9E3779B97F4A7C15); let mut z = self.0; z = (z ^ (z >> 30)).wrapping_mul(0xBF58476D1CE4E5B9); z = (z ^ (z >> 27)).wrapping_mul(0x94D049BB133111EB); z ^ (z >> 31) }
    fn below(&mut self, n: usize) -> usize { (self.next() % n.max(1) as u64) as usize }
}
fn get(k: &str, d: u64) -> u64 { std::env::var(k).ok().and_then(|x| x.parse().ok()).unwrap_or(d) }
fn life() -> u64 { std::collections::hash_map::RandomState::new().build_hasher().finish() | 1 << 40 }
use std::hash::{BuildHasher, Hasher};

/// What people wrote and what they did with it.
#[derive(Default)]
struct Book { n: u64, alive: BTreeSet<String>, said: Vec<String> }
impl Book { fn write(&mut self, rng: &mut Rng) -> String { self.n += 1; let t = format!("text {} {}", self.n, "x".repeat(rng.below(60))); self.alive.insert(t.clone()); t } }

fn tree(root: &Path) -> BTreeMap<String, String> {
    let (mut out, mut todo) = (BTreeMap::new(), vec![root.to_path_buf()]);
    while let Some(d) = todo.pop() { for e in fs::read_dir(&d).into_iter().flatten().flatten() { let p = e.path(); if e.file_name() == SIDE { continue; } if p.is_dir() { todo.push(p) } else { out.insert(p.strip_prefix(root).unwrap().to_string_lossy().replace('\\', "/"), fs::read_to_string(&p).unwrap_or_else(|e| format!("cannot read: {e}"))); } } }
    out
}
fn history(root: &Path) -> BTreeSet<String> { ["out", "in"].iter().flat_map(|d| fs::read_dir(root.join(SIDE).join(d)).into_iter().flatten().flatten()).filter_map(|e| fs::read_to_string(e.path()).ok()).collect() }

/// One thing a person does in a real folder. What is overwritten or deleted by hand no longer counts as alive.
fn person(root: &Path, rng: &mut Rng, book: &mut Book) {
    let names = ["a.md", "b.md", "Übung.md", "x/a.md", "x/b.md", "y/a.md", "x/y/c.md", "y/日記.md", "long name with spaces.md", "x/A long, odd (2) name.md"];
    let p = root.join(names[rng.below(names.len())]);
    let here: Vec<String> = tree(root).keys().cloned().collect();
    let some = if here.is_empty() { None } else { Some(root.join(&here[rng.below(here.len())])) };
    let short = |p: &Path| p.strip_prefix(root).unwrap().to_string_lossy().replace('\\', "/");
    let who = root.file_name().unwrap().to_string_lossy().to_string();
    match (rng.below(100), some) {
        (0..35, Some(f)) => {
            let old = fs::read_to_string(&f).unwrap_or_default();
            let t = book.write(rng);
            if rng.below(3) == 0 { // as many programs save: a new file beside it, then swapped in
                let tmp = f.with_extension("tmp");
                if fs::write(&tmp, &t).is_ok() && fs::rename(&tmp, &f).is_ok() { book.alive.remove(&old); } else { let _ = fs::remove_file(&tmp); book.alive.remove(&t); return; }
            } else if fs::write(&f, &t).is_ok() { book.alive.remove(&old); } else { book.alive.remove(&t); return; }
            book.said.push(format!("{} {who} edits {}: {old} -> {t}", now() / 1000, short(&f)));
        }
        (35..62, _) | (_, None) => if !p.exists() {
            let _ = fs::create_dir_all(p.parent().unwrap());
            let t = book.write(rng);
            if fs::write(&p, &t).is_err() { book.alive.remove(&t); return; }
            book.said.push(format!("{} {who} makes {}: {t}", now() / 1000, short(&p)));
        },
        (62..72, Some(f)) => { let old = fs::read_to_string(&f).unwrap_or_default(); if fs::remove_file(&f).is_ok() { book.alive.remove(&old); book.said.push(format!("{} {who} deletes {}: {old}", now() / 1000, short(&f))); } }
        (72..88, Some(f)) => if !p.exists() { let _ = fs::create_dir_all(p.parent().unwrap()); if rename_new(&f, &p).is_ok_and(|x| x) { book.said.push(format!("{} {who} renames {} to {}", now() / 1000, short(&f), short(&p))); } },
        (88..93, _) => { // renames a folder
            let (a, b) = (root.join(["x", "y", "x/y"][rng.below(3)]), root.join(["z", "x", "y"][rng.below(3)]));
            if a.is_dir() && !b.exists() && rename_new(&a, &b).is_ok_and(|x| x) { book.said.push(format!("{} {who} renames folder {} to {}", now() / 1000, short(&a), short(&b))); }
        }
        (93..96, _) => { // deletes a folder with all in it
            let a = root.join(["x", "y", "x/y"][rng.below(3)]);
            if a.is_dir() { let doomed = root.parent().unwrap().join("doomed"); if fs::rename(&a, &doomed).is_err() { return; } for t in tree(&doomed).values() { book.alive.remove(t); } let a = doomed; book.said.push(format!("{} {who} deletes a folder", now() / 1000)); let _ = fs::remove_dir_all(&a); }
        }
        (_, Some(f)) => if let Ok(x) = fs::File::options().write(true).open(&f) { let _ = x.set_modified(std::time::SystemTime::now()); book.said.push(format!("{} {who} touches {}", now() / 1000, short(&f))); },
    }
}

fn open(root: &Path, id: [u8; 16], names: &[(u64, &str)]) -> Engine<RealDisk> {
    for i in 0.. {
        match RealDisk::open(root, id, &root.with_extension("count")) {
            Ok((mut core, plans, mut disk)) => { disk.rest = (0, 0); disk.told = fs::File::options().append(true).create(true).open(root.with_extension("log")).ok(); core.names = names.iter().map(|n| (n.0, n.1.to_string())).collect(); return Engine::open(core, plans, disk, life()).unwrap(); }
            Err(e) => { assert!(i < 50, "{}: {e:?}", root.display()); std::thread::sleep(std::time::Duration::from_millis(20)); }
        }
    }
    unreachable!()
}
/// Hands over contents, as the transport will do.
fn give(from: &mut Engine<RealDisk>, to: &mut Engine<RealDisk>, want: &BTreeSet<Hash>) {
    for h in want {
        let p = from.disk.aside(h).or_else(|| from.core.index.values().find(|e| e.hash == *h).map(|e| e.path.clone()).and_then(|p| from.disk.open_file(&p).ok().map(|_| PathBuf::from(p))));
        let Some(p) = p else { continue };
        let b = if p.is_absolute() { fs::read(&p).unwrap_or_default() } else { let mut b = vec![]; use std::io::Read; let _ = from.disk.open_file(&p.to_string_lossy()).and_then(|mut f| f.read_to_end(&mut b)); b };
        if blake3::hash(&b).as_bytes() == h { to.disk.arrived_small(&b).unwrap(); }
    }
}
fn tell(from: &Engine<RealDisk>, to: &mut Engine<RealDisk>) { for (i, r) in &from.core.recs { to.core.merge(*i, r); } to.heard = true; }
/// Of the files that are asked about some are to be kept, and the others go.
fn answer(e: &mut Engine<RealDisk>, luck: u64) {
    let shown = e.core.asked.files.keys().cloned().collect();
    e.answer(&shown, &|k| (blake3::hash(k.as_bytes()).as_bytes()[0] as u64 ^ luck) & 1 == 0).unwrap();
}
fn rest(devs: &mut [Engine<RealDisk>]) -> bool {
    for (i, d) in devs.iter_mut().enumerate() { answer(d, i as u64); }
    let mut calm = 0;
    for round in 0..60 {
        let mut still = true;
        for d in 0..devs.len() {
            let l = devs[d].scan(usize::MAX).unwrap();
            let a = devs[d].apply().unwrap();
            if get("TALK", 0) == 1 || round > 57 { println!("      round {round} device {d}: {l:?} done {} waiting {} look {}; knows {} files, has {}, listed {:?}, joining {}", a.done, a.waiting.len(), a.look, devs[d].core.recs.len(), devs[d].core.index.len(), devs[d].disk.list().unwrap(), devs[d].core.joining); }
            still &= l.changes == 0 && l.unread == 0 && a.done == 0 && a.waiting.is_empty() && !a.look;
            for o in 0..devs.len() { if o != d { let [x, y] = devs.get_disjoint_mut([o, d]).unwrap(); give(x, y, &a.waiting); tell(y, x); tell(x, y); } }
            // written over before anybody could fetch it: nobody has it any more
            if round > 5 { for h in &a.waiting { if devs.iter().all(|o| o.disk.aside(h).is_none() && o.core.index.values().all(|e| e.hash != *h)) { devs[d].core.give_up(h); } } }
        }
        calm = if still && devs.iter().all(|d| d.core.digest() == devs[0].core.digest()) { calm + 1 } else { 0 };
        if calm == 2 { return true; }
    }
    false
}
fn times(root: &Path) -> BTreeMap<String, u128> { tree(root).into_keys().map(|k| { let m = fs::metadata(root.join(&k)).unwrap().modified().unwrap(); (k, m.duration_since(std::time::UNIX_EPOCH).unwrap().as_nanos()) }).collect() }
/// Returns how many contents are only in history: a person saved over them in the very moment they had arrived.
fn check(devs: &mut [Engine<RealDisk>], roots: &[PathBuf], book: &Book, what: &str, at_once: bool) -> usize {
    // the engine had put something there, and within 3 ms a program saved over it: nobody could prevent that
    let over = || roots.iter().any(|r| {
        let who = r.file_name().unwrap().to_string_lossy().to_string();
        let log = fs::read_to_string(r.with_extension("log")).unwrap_or_default();
        let did: Vec<(u64, &str)> = log.lines().filter_map(|l| { let (t, x) = l.split_once(' ')?; Some((t.parse().ok()?, x)) }).collect();
        book.said.iter().filter(|s| s.contains(&who)).any(|s| { let t: u64 = s.split(' ').next().unwrap().parse().unwrap(); did.iter().any(|(e, x)| *e <= t && t - e < 3000 && (x.starts_with("puts") || x.starts_with("swaps") || x.starts_with("renames")) && s.split(':').next().unwrap().split(['/', ' ']).next_back().is_some_and(|n| x.contains(n))) })
    });
    let trouble = |why: String| -> ! {
        let mut all: Vec<String> = book.said.clone();
        for r in roots { let who = r.file_name().unwrap().to_string_lossy().to_string(); all.extend(fs::read_to_string(r.with_extension("log")).unwrap_or_default().lines().map(|l| { let (t, x) = l.split_once(' ').unwrap_or((l, "")); format!("{t} {who} ENGINE {x}") })); }
        all.sort();
        for s in &all { let mut s = s.clone(); if let Some(i) = s.rfind("text ") { let t = &s[i..]; s = format!("{s} [{}]", &hex(blake3::hash(t.as_bytes()).as_bytes())[..8]); } println!("    {}", s.replace("xxxx", "")); }
        for r in roots { println!("  {}: {:?}", r.display(), tree(r)); }
        panic!("{what}: {why}")
    };
    if !rest(devs) { trouble("does not come to rest".into()); }
    let t = tree(&roots[0]);
    for r in &roots[1..] { if tree(r) != t { trouble("the folders differ".into()); } if times(r) != times(&roots[0]) { trouble("the times differ".into()); } }
    let mut n = 0;
    for a in &book.alive { if !t.values().any(|v| v == a) { let kept = roots.iter().any(|r| history(r).contains(a)); if at_once && (kept || over()) { n += 1; } else { trouble(format!("LOST from the folder: {a} (in history: {kept})")); } } }
    n
}
fn place(name: &str) -> PathBuf { let d = std::env::temp_dir().join(format!("joyportal-test-{name}-{}", std::process::id())); let _ = fs::remove_dir_all(&d); fs::create_dir_all(&d).unwrap(); d }

#[test]
fn everyday() {
    let base = place("everyday");
    let (cases, seed) = (get("CASES", 30), get("SEED", 1));
    let mut read = 0;
    for c in get("FROM", 0)..cases {
        let mut rng = Rng(seed * 1_000_003 + c);
        let mut book = Book::default();
        let n = 2 + rng.below(2);
        let names = [(1, "Laptop"), (2, "Tablet"), (3, "Phone")];
        let roots: Vec<PathBuf> = (0..n).map(|i| base.join(format!("{c}-{}", names[i].1))).collect();
        for (i, r) in roots.iter().enumerate() { fs::create_dir_all(r).unwrap(); RealDisk::make(r, [7; 16], i as u64 + 1, false).unwrap(); }
        let mut devs: Vec<_> = roots.iter().map(|r| open(r, [7; 16], &names)).collect();
        for _ in 0..rng.below(60) {
            let d = rng.below(n);
            match rng.below(10) {
                0..5 => person(&roots[d], &mut rng, &mut book),
                5 => { let all: Vec<String> = tree(&roots[d]).into_keys().filter(|_| rng.below(3) == 0).collect(); devs[d].glance(&all).unwrap(); }
                6 => match rng.below(4) { 0 => { devs[d].ask(1).unwrap(); } 1 => answer(&mut devs[d], rng.0), _ => { devs[d].scan(usize::MAX).unwrap(); } },
                7 => { let w = devs[d].apply().unwrap().waiting; let o = (d + 1) % n; let [x, y] = devs.get_disjoint_mut([o, d]).unwrap(); give(x, y, &w); }
                8 => { let o = (d + 1) % n; let [x, y] = devs.get_disjoint_mut([o, d]).unwrap(); tell(x, y); }
                _ => { let e = devs.remove(d); drop(e); devs.insert(d, open(&roots[d], [7; 16], &names)); }
            }
        }
        check(&mut devs, &roots, &book, &format!("case {c} seed {seed}"), false);
        // at rest nothing has to be read again: what the listing says and what single files say must fit
        for d in &mut devs { let l = d.disk.list().unwrap(); read += d.core.compare(&l.files).0.len(); }
        drop(devs);
        for r in &roots { let _ = fs::remove_dir_all(r); let _ = fs::remove_file(r.with_extension("count")); }
    }
    println!("{cases} everyday cases on the real disk: all folders equal, nothing lost, files that would be read again for nothing: {read}");
    let _ = fs::remove_dir_all(&base);
}

/// The program that is killed: looks, does, and swaps letters with the test through a folder.
#[test]
fn child() {
    let Ok(root) = std::env::var("CHILD") else { return };
    let (root, mail) = (PathBuf::from(&root), PathBuf::from(std::env::var("MAIL").unwrap()));
    let mut e = open(&root, [7; 16], &[(1, "Laptop"), (2, "Tablet")]);
    loop {
        if let Some(r) = fs::read(mail.join("to")).ok().and_then(|b| postcard::from_bytes::<Vec<(Id, Rec)>>(&b).ok()) { for (i, r) in r { e.core.merge(i, &r); } }
        // now and then the person is asked first about what is missing, and answers later
        let luck = life() / 7;
        if if luck % 3 == 0 { e.ask(1) } else { e.scan(usize::MAX) }.is_err() { std::process::exit(3); }
        if luck % 5 == 0 { answer(&mut e, luck / 5); }
        let Ok(a) = e.apply() else { std::process::exit(4) };
        for h in a.waiting { if let Ok(b) = fs::read(mail.join(hex(&h))) { if *blake3::hash(&b).as_bytes() == h { e.disk.arrived_small(&b).unwrap(); } } }
        let r: Vec<(Id, Rec)> = e.core.recs.iter().map(|(i, r)| (*i, r.clone())).collect();
        let t = mail.join("from.new");
        if fs::write(&t, postcard::to_stdvec(&r).unwrap()).is_ok() { let _ = fs::rename(&t, mail.join("from")); }
    }
}
#[test]
fn killed() {
    let base = place("killed");
    let (cases, seed) = (get("CASES", 8), get("SEED", 1));
    let (mut kills, mut unfinished, mut at_once, mut written) = (0, 0, 0, 0);
    for c in 0..cases {
        let mut rng = Rng(seed * 7_000_003 + c);
        let mut book = Book::default();
        let (a, b, mail) = (base.join(format!("{c}-Laptop")), base.join(format!("{c}-Tablet")), base.join(format!("{c}-mail")));
        for d in [&a, &b, &mail] { fs::create_dir_all(d).unwrap(); }
        RealDisk::make(&a, [7; 16], 1, false).unwrap();
        RealDisk::make(&b, [7; 16], 2, false).unwrap();
        let names = [(1, "Laptop"), (2, "Tablet")];
        let mut there = open(&b, [7; 16], &names);
        for _ in 0..12 {
            let mut p = std::process::Command::new(std::env::current_exe().unwrap()).args(["child", "--exact", "--nocapture"]).env("CHILD", &a).env("MAIL", &mail).stdout(std::process::Stdio::null()).stderr(std::process::Stdio::null()).spawn().unwrap();
            let end = std::time::Instant::now() + std::time::Duration::from_millis(30 + rng.below(250) as u64);
            while std::time::Instant::now() < end {
                match rng.below(8) { // the person works in both folders while the program runs
                    0..3 => person(&a, &mut rng, &mut book),
                    3..5 => person(&b, &mut rng, &mut book),
                    _ => {
                        there.scan(usize::MAX).unwrap();
                        for e in there.core.index.values().cloned().collect::<Vec<_>>() { let to = mail.join(hex(&e.hash)); if !to.exists() { let mut x = vec![]; use std::io::Read; if there.disk.open_file(&e.path).and_then(|mut f| f.read_to_end(&mut x)).is_ok() { let _ = fs::write(&to, x); } } }
                        if let Some(r) = fs::read(mail.join("from")).ok().and_then(|b| postcard::from_bytes::<Vec<(Id, Rec)>>(&b).ok()) { for (i, r) in r { there.core.merge(i, &r); } }
                        there.apply().unwrap();
                        let r: Vec<(Id, Rec)> = there.core.recs.iter().map(|(i, r)| (*i, r.clone())).collect();
                        let t = mail.join("to.new");
                        if fs::write(&t, postcard::to_stdvec(&r).unwrap()).is_ok() { let _ = fs::rename(&t, mail.join("to")); }
                    }
                }
                std::thread::sleep(std::time::Duration::from_millis(rng.below(12) as u64));
            }
            let _ = p.kill();
            p.wait().unwrap();
            kills += 1;
            if let Ok((_, plans, _)) = RealDisk::open(&a, [7; 16], &a.with_extension("count")) { unfinished += !plans.is_empty() as usize; }
        }
        let mut devs = vec![open(&a, [7; 16], &names), there];
        at_once += check(&mut devs, &[a.clone(), b.clone()], &book, &format!("case {c} seed {seed}"), true);
        written += book.n;
        drop(devs);
        for d in [&a, &b, &mail] { let _ = fs::remove_dir_all(d); let _ = fs::remove_file(d.with_extension("log")); }
    }
    println!("{kills} times killed, {unfinished} times with work half done, {written} contents written: all folders equal, nothing lost; {at_once} were saved over by the person within 3 ms of arriving");
    let _ = fs::remove_dir_all(&base);
}
