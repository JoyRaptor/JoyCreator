//! What the third independent review found: one test for each, by the reviewer. The numbers are those of the report.
use super::*;
use super::review2::{every_name, question};

/// Thirty photos in `DCIM`, a few other things, on the phone; the laptop keeps them the same, or keeps a safe copy.
fn camera(name: &str, mode: Mode) -> (Place, Dev, Dev, Fid, Cable) {
    let r = place(name);
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    for i in 0..30 { put(&a, &format!("DCIM/IMG_{i:04}.jpg"), &stuff(i, 5000 + i as usize)); }
    for i in 0..5 { put(&a, &format!("other/{i}.md"), &stuff(100 + i, 40)); }
    let f = rested(&a).hub.add(&a.at, "Photos", mode, &[2]).unwrap();
    let c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    until("the copy", 20, || tree(&b.at).len() == 35 && all_of(&a, &f));
    (r, a, b, f, c)
}
/// All 30 photos at once: on a busy machine, deleting them one by one takes so long that the first ones pass as single deletions.
pub fn all_gone(d: &Dev) {
    until("they can be moved out", 10, || fs::rename(d.at.join("DCIM"), d.at.with_file_name("thrown away")).is_ok());
    fs::create_dir(d.at.join("DCIM")).unwrap();
}
fn past(d: &Dev, f: &Fid) -> Vec<(String, u64)> { d.hub.history(f, "", None, 99).iter().map(|o| (o.past.path.clone(), o.past.stat.size)).collect() }
fn holds(d: &Dev, x: &[u8]) -> bool { tree(&d.at).values().any(|y| y == x) }

// ---------- 1: a name that is used again while its old file is asked about ----------
/// A program empties the camera folder of the phone; the question is open; the camera begins again with IMG_0000.jpg. The laptop keeps a safe copy.
#[test]
fn t50_safe_copy_name_used_again_while_asked() {
    let (_r, a, b, f, _c) = camera("t50", Mode::Give);
    let old = stuff(0, 5000);
    all_gone(&a);
    question(&a, &f, 30);
    assert!(holds(&b, &old));
    put(&a, "DCIM/IMG_0000.jpg", &stuff(777, 6000));
    until("the new photo in the copy", 20, || holds(&b, &stuff(777, 6000)));
    ms(1500);
    println!("laptop has {} files; question now {:?}; laptop's history {:?}", tree(&b.at).len(), st(&a, &f).vanished.first().map(|v| v.files), past(&b, &f));
    let there = holds(&b, &old);
    stops(&[&a, &b]);
    assert!(there, "nobody answered, and the old photo is not in the safe copy any more, only in its history");
}
/// The same with the answer given first: then rule 46 holds.
#[test]
fn t50_control_answered_first() {
    let (_r, a, b, f, _c) = camera("t50c", Mode::Give);
    let old = stuff(0, 5000);
    all_gone(&a);
    let v = question(&a, &f, 30);
    a.hub.allow(&f, &v, true);
    until("answered", 10, || st(&a, &f).vanished.is_empty());
    ms(1000);
    put(&a, "DCIM/IMG_0000.jpg", &stuff(777, 6000));
    until("the new photo in the copy", 20, || holds(&b, &stuff(777, 6000)));
    ms(1500);
    let there = holds(&b, &old);
    stops(&[&a, &b]);
    assert!(there);
}
/// The same folder on both devices. Nobody has answered; some minutes later the names are used again; then the answer is "keep them".
#[test]
fn t51_same_name_used_again_then_keep() {
    let (_r, a, b, f, _c) = camera("t51", Mode::Same);
    let old: Vec<Vec<u8>> = (0..5).map(|i| stuff(i, 5000 + i as usize)).collect();
    all_gone(&a);
    question(&a, &f, 30);
    a.hub.hurry(0);
    for i in 0..5 { put(&a, &format!("DCIM/IMG_{i:04}.jpg"), &stuff(777 + i, 6000)); }
    until("the new photos", 20, || (0..5).all(|i| holds(&b, &stuff(777 + i, 6000))));
    ms(1500);
    let before = old.iter().filter(|x| holds(&b, x)).count();
    let v = st(&a, &f).vanished[0].clone();
    a.hub.allow(&f, &v, false);
    until("answered", 20, || st(&a, &f).vanished.is_empty());
    calm(&[&a, &b], &f, 30);
    let after = old.iter().filter(|x| holds(&b, x)).count();
    println!("before the answer the laptop has {before} of the 5 old photos; the question names {} files; after 'keep them' {after} of 5", v.files);
    let (x, y) = (tree(&a.at), tree(&b.at));
    stops(&[&a, &b]);
    assert_eq!((before, after, v.files), (5, 5, 30), "old photos were replaced everywhere before anybody had answered");
    assert!(x == y && x.len() == 40 && (0..5).all(|i| x[&format!("DCIM/IMG_{i:04}.jpg")] == stuff(777 + i, 6000)), "the new ones keep their names");
}
/// A program deletes all it has and writes it anew within seconds: these are new versions, and the question goes away by itself.
#[test]
fn t51_written_anew_at_once() {
    let (_r, a, b, f, _c) = camera("t51b", Mode::Same);
    all_gone(&a);
    question(&a, &f, 30);
    for i in 0..30 { put(&a, &format!("DCIM/IMG_{i:04}.jpg"), &stuff(777 + i, 6000)); }
    until("no question", 20, || st(&a, &f).vanished.is_empty() && st(&b, &f).vanished.is_empty());
    calm(&[&a, &b], &f, 20);
    let (x, y, old) = (tree(&a.at), tree(&b.at), past(&b, &f).len());
    stops(&[&a, &b]);
    assert!(x == y && x.len() == 35 && old == 30, "{} files, {old} old ones", x.len());
}
/// On the laptop somebody sees that a file is about to go, and gives it a new name. Then the phone makes a new file under the old name.
#[test]
fn t52_renamed_elsewhere_and_name_used_again() {
    let (_r, a, b, f, _c) = camera("t52", Mode::Same);
    let old = stuff(0, 5000);
    all_gone(&a);
    question(&a, &f, 30);
    fs::create_dir_all(b.at.join("Best")).unwrap();
    fs::rename(b.at.join("DCIM/IMG_0000.jpg"), b.at.join("Best/mother.jpg")).unwrap();
    until("the phone knows the new folder", 10, || a.at.join("Best").is_dir());
    ms(1000);
    put(&a, "DCIM/IMG_0000.jpg", &stuff(777, 6000));
    until("the new photo", 20, || holds(&b, &stuff(777, 6000)));
    ms(1500);
    let t = tree(&b.at);
    println!("laptop: Best/mother.jpg is the old one: {}, is the new one: {}; DCIM/IMG_0000.jpg exists: {}; the phone has it at DCIM/IMG_0000.jpg: {}", t.get("Best/mother.jpg") == Some(&old), t.get("Best/mother.jpg") == Some(&stuff(777, 6000)), t.contains_key("DCIM/IMG_0000.jpg"), a.at.join("DCIM/IMG_0000.jpg").exists());
    stops(&[&a, &b]);
    assert!(t.values().any(|x| *x == old), "the photo that was given a new name to keep it was replaced by another one");
}
/// Without a question this goes well: the control.
#[test]
fn t52_control_one_deletion() {
    let (_r, a, b, f, c) = camera("t52c", Mode::Same);
    let old = stuff(0, 5000);
    c.cut.store(true, Relaxed);
    until("alone", 10, || !st(&a, &f).with[0].here);
    fs::remove_file(a.at.join("DCIM/IMG_0000.jpg")).unwrap();
    ms(1500);
    fs::create_dir_all(b.at.join("Best")).unwrap();
    fs::rename(b.at.join("DCIM/IMG_0000.jpg"), b.at.join("Best/mother.jpg")).unwrap();
    ms(1000);
    let _c = cable(&a, &b, 0);
    calm(&[&a, &b], &f, 20);
    put(&a, "DCIM/IMG_0000.jpg", &stuff(777, 6000));
    until("the new photo", 20, || holds(&b, &stuff(777, 6000)));
    calm(&[&a, &b], &f, 20);
    let t = tree(&b.at);
    stops(&[&a, &b]);
    assert!(t.get("Best/mother.jpg") == Some(&old) && t.contains_key("DCIM/IMG_0000.jpg"));
}

// ---------- 2: a yes counts for names, not for what is in the files ----------
/// The person on the laptop looks at the list. Meanwhile the phone writes one of the files anew and it vanishes again. The yes was for the old one.
#[test]
fn t54_yes_deletes_a_later_version() {
    let (_r, a, b, f, _c) = camera("t54", Mode::Same);
    all_gone(&a);
    let v = question(&b, &f, 30);
    let seen = every_name(&b, &f, &v, 1000);
    let new = b"three hours of work that nobody was asked about".to_vec();
    put(&a, "DCIM/IMG_0007.jpg", &new);
    until("the new one on the laptop", 20, || fs::read(b.at.join("DCIM/IMG_0007.jpg")).is_ok_and(|x| x == new) && st(&b, &f).vanished.first().is_some_and(|v| v.files == 29));
    fs::remove_file(a.at.join("DCIM/IMG_0007.jpg")).unwrap();
    let w = question(&b, &f, 30);
    println!("when, what, bytes: seen {} {:02x?} {}, now {} {:02x?} {}", v.when, &v.what[..4], v.bytes, w.when, &w.what[..4], w.bytes);
    println!("shown to the person for this file: {:?}", seen.iter().find(|g| g.path.ends_with("0007.jpg")));
    b.hub.allow(&f, &v, true); // the old list
    ms(4000);
    let there = fs::read(b.at.join("DCIM/IMG_0007.jpg")).is_ok();
    println!("after the yes to the old list: laptop has {} files, question {:?}", tree(&b.at).len(), st(&b, &f).vanished.first().map(|v| v.files));
    stops(&[&a, &b]);
    assert!(there, "a yes to the first list deleted a version that was never shown");
}

// ---------- 3: a yes that waits cannot be taken back ----------
/// The folder is paused on the phone. The person presses "delete", nothing happens, and presses "keep them". Then the pause ends.
#[test]
fn t55_yes_then_no_while_paused() {
    let (_r, a, b, f, _c) = camera("t55", Mode::Same);
    all_gone(&a);
    let v = question(&a, &f, 30);
    a.hub.pause(&f, true).unwrap();
    until("paused", 5, || st(&a, &f).now == Now::Paused);
    assert!(!a.hub.allow(&f, &v, true), "paused: nobody takes the answer, and it says so");
    ms(1500);
    assert!(st(&a, &f).vanished.len() == 1, "the question is still shown");
    a.hub.pause(&f, false).unwrap();
    until("awake", 5, || st(&a, &f).now != Now::Paused);
    ms(1500);
    assert_eq!((tree(&b.at).len(), st(&a, &f).vanished.len()), (35, 1), "an answer that was refused is carried out later");
    assert!(a.hub.allow(&f, &v, false)); // the last word: keep them
    until("answered", 20, || st(&a, &f).vanished.is_empty());
    calm(&[&a, &b], &f, 20);
    let n = tree(&b.at).len();
    stops(&[&a, &b]);
    assert_eq!(n, 35, "the last word was 'keep them', and yet they were deleted everywhere");
}

// ---------- 4 and 5: the other device is paused, or its drive is away ----------
#[test]
fn t56_nobody_can_look_after_a_pause() {
    let (_r, a, b, f, _c) = camera("t56", Mode::Same);
    all_gone(&a);
    let v = question(&b, &f, 30);
    assert_eq!(b.hub.gone(&f, &v, None, 200).map(|l| l.len()), Some(30));
    a.hub.pause(&f, true).unwrap();
    until("resting", 10, || st(&b, &f).with[0].resting);
    println!("while the phone is paused the laptop says {:?}, {} question(s)", st(&b, &f).now, st(&b, &f).vanished.len());
    println!("a look while it is paused: {:?}", b.hub.gone(&f, &v, None, 200).map(|l| l.len()));
    a.hub.pause(&f, false).unwrap();
    until("awake", 10, || !st(&b, &f).with[0].resting);
    ms(2000);
    let mut got = vec![];
    for i in 0..3 { let t = Instant::now(); let v = st(&b, &f).vanished[0].clone(); let l = b.hub.gone(&f, &v, None, 200).map(|l| l.len()); println!("look {i} after the pause: {l:?} after {:?}", t.elapsed()); got.push(l); }
    stops(&[&a, &b]);
    assert!(got.iter().all(|g| *g == Some(30)), "the list can never be seen again on this line: {got:?}");
}
#[test]
fn t57_allow_says_true_and_nobody_heard() {
    let (_r, a, b, f, _c) = camera("t57", Mode::Same);
    all_gone(&a);
    let v = question(&b, &f, 30);
    a.hub.pause(&f, true).unwrap();
    until("resting", 10, || st(&b, &f).with[0].resting);
    let said = b.hub.allow(&f, &v, false);
    ms(1500);
    a.hub.pause(&f, false).unwrap();
    ms(4000);
    let open = !st(&b, &f).vanished.is_empty();
    println!("allow said {said}; after the pause the question is still open: {open}");
    stops(&[&a, &b]);
    assert!(!(said && open), "true was returned, and the answer was thrown away");
}

// ---------- 6: a "keep" is told to nobody ----------
/// The same photos vanish on two devices, a third one has them all. On the phone the person says "keep them", on the tablet "delete them".
#[test]
fn t58_opposite_answers() {
    for phone_first in [true, false] {
        let r = place(&format!("t58{phone_first}"));
        let (a, b, c) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"), dev(&r.0, 3, "Tablet"));
        for i in 0..35 { put(&b, &format!("{}/{i}.jpg", if i < 30 { "d" } else { "e" }), &stuff(i, 3000)); }
        let f = b.hub.add(&b.at, "Photos", Mode::Same, &[1, 3]).unwrap();
        let (l1, l2) = (cable(&a, &b, 0), cable(&b, &c, 0));
        for d in [&a, &c] { d.hub.accept(&offered(d, &f), &d.at).unwrap(); }
        until("all three", 30, || [&a, &b, &c].iter().all(|d| tree(&d.at).len() == 35));
        for l in [&l1, &l2] { l.cut.store(true, Relaxed); }
        until("alone", 10, || [&a, &c].iter().all(|d| st(d, &f).with.iter().all(|w| !w.here)));
        for d in [&a, &c] { fs::remove_dir_all(d.at.join("d")).unwrap(); }
        let own = |d: &Dev| { until("its own question", 15, || st(d, &f).vanished.iter().any(|v| v.device == d.me && v.files == 30)); st(d, &f).vanished.into_iter().find(|v| v.device == d.me).unwrap() };
        let (va, vc) = (own(&a), own(&c));
        // both answers are given while nobody is connected; one of the two came long before
        let give = [(&a, va, false), (&c, vc, true)];
        for (d, v, yes) in if phone_first { [&give[0], &give[1]] } else { [&give[1], &give[0]] } { assert!(d.hub.allow(&f, v, *yes)); ms(1500); }
        let _l = (cable(&a, &b, 0), cable(&b, &c, 0));
        until("no question", 20, || [&a, &b, &c].iter().all(|d| st(d, &f).vanished.is_empty()));
        // on a busy PC the way back took more than the five seconds that were waited here before
        let t = Instant::now();
        while t.elapsed() < Duration::from_secs(40) && [&a, &b, &c].iter().any(|d| tree(&d.at).len() != 35) { ms(100); }
        ms(3000);
        let n: Vec<usize> = [&a, &b, &c].iter().map(|d| tree(&d.at).len()).collect();
        println!("'keep them' came {}: files on phone, laptop, tablet {n:?}", if phone_first { "first" } else { "last" });
        stops(&[&a, &b, &c]);
        assert_eq!(n, [35, 35, 35], "somebody said 'keep them', and they are gone everywhere");
    }
}

// ---------- 7: the notebook of the version before ----------
/// How long this part of a notebook would be in the very first version, which did not know the last five fields: no question and nothing
/// damaged (a zero each), what nobody else has heard of (nothing, or pairs of numbers), contents that do not fit their name (32 bytes each), and the
/// number of pages of the list.
fn as_first(c: &[u8]) -> usize {
    fn number(c: &[u8], i: &mut usize) -> Option<u64> { let mut n = 0u64; for k in 0..10 { let b = *c.get(*i)?; *i += 1; n |= ((b & 127) as u64) << (7 * k); if b < 128 { return Some(n); } } None }
    let fits = |from: usize| -> Option<()> {
        let mut i = from + 2;
        if c.get(from..i)? != [0, 0] { return None; }
        let some = *c.get(i)?;
        i += 1;
        match some { 0 => {}, 1 => for _ in 0..2 * number(c, &mut i)?.min(1000) { number(c, &mut i)?; }, _ => return None }
        i += 32 * number(c, &mut i)?.min(1000) as usize;
        number(c, &mut i)?;
        (i == c.len()).then_some(())
    };
    // the shortest that fits: what stands before it ends with a long number that is not zero
    let all: Vec<usize> = (c.len().saturating_sub(4000)..c.len()).filter(|f| fits(*f).is_some()).collect();
    *all.last().expect("a question in it, or something else that is new")
}
/// The notebook as the very first version wrote it.
#[test]
fn t59_notebook_of_the_version_before() {
    let r = place("t59");
    let at = r.0.join("F");
    let mut e = engine(&at, 1);
    fs::write(at.join("a.md"), b"one").unwrap();
    ms(50);
    e.scan(9).unwrap();
    drop(e);
    let p = at.join(".joy-portal/notebook");
    let b = fs::read(&p).unwrap();
    let (mut out, mut i, mut n) = (b"joy-portal sync1".to_vec(), 16, 0);
    while i < b.len() {
        let len = u32::from_le_bytes(b[i..i + 4].try_into().unwrap()) as usize;
        let c = &b[i + 12..i + 12 + len];
        let c = &c[..as_first(c)];
        out.extend((c.len() as u32).to_le_bytes());
        out.extend(&blake3::hash(c).as_bytes()[..8]);
        out.extend(c);
        i += 12 + len;
        n += 1;
    }
    fs::write(&p, out).unwrap();
    let x = RealDisk::open(&at, [5; 16], &at.with_extension("count"));
    let what = match &x { Ok((c, ..)) => format!("opened, {} files known", c.index.len()), Err(e) => format!("{e:?}") };
    println!("a notebook of {n} parts without the new field: {what}");
    let good = x.is_ok_and(|x| x.0.index.len() == 1);
    assert!(good, "{what}");
}

// ---------- 8: an empty folder that cannot be deleted ----------
#[test]
fn t60_an_empty_folder_comes_back() {
    let (_r, a, b, f, _c) = camera("t60", Mode::Same);
    all_gone(&a);
    question(&a, &f, 30);
    a.hub.hurry(0); // ten minutes later
    let mut back = 0;
    for _ in 0..3 { fs::remove_dir(a.at.join("DCIM")).unwrap(); ms(2500); back += a.at.join("DCIM").exists() as u32; if !a.at.join("DCIM").exists() { break; } }
    println!("the empty folder was deleted 3 times and came back {back} times");
    stops(&[&a, &b]);
    assert_eq!(back, 0);
}

// ---------- 9: the list in parts ----------
/// Two files of one name are asked about: the first was renamed on the laptop and its name used again there.
#[test]
fn t61_two_of_one_name() {
    let (_r, a, b, f, _c) = camera("t61", Mode::Same);
    all_gone(&a);
    question(&a, &f, 30);
    fs::rename(b.at.join("DCIM/IMG_0009.jpg"), b.at.join("DCIM/first.jpg")).unwrap();
    ms(1000);
    put(&b, "DCIM/IMG_0009.jpg", &stuff(900, 7000));
    until("the second one on the phone", 10, || a.at.join("DCIM/IMG_0009.jpg").exists());
    ms(500);
    fs::remove_file(a.at.join("DCIM/IMG_0009.jpg")).unwrap();
    let v = question(&b, &f, 31);
    let parts = every_name(&b, &f, &v, 10).len();
    let one = every_name(&b, &f, &v, 1000).len();
    println!("the question says 31 files; in one part {one}, in parts of 10 {parts}");
    // the person now puts the second one back by hand
    let first = holds(&b, &stuff(9, 5009));
    put(&a, "DCIM/IMG_0009.jpg", &stuff(900, 7000));
    ms(3000);
    println!("after the second one was put back by hand: the first one is on the laptop: {first} -> {}", holds(&b, &stuff(9, 5009)));
    let still = holds(&b, &stuff(9, 5009));
    stops(&[&a, &b]);
    assert!(still, "putting one file back replaced another one");
    assert_eq!((one, parts), (31, 31));
}
#[cfg(windows)]
#[test]
fn t62_a_very_long_path() {
    let r = place("t62");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    let long = format!("{}/z.md", vec!["n".repeat(220); 5].join("/"));
    let wide = |d: &Dev, p: &str| PathBuf::from(format!(r"{}\{}", fs::canonicalize(&d.at).unwrap().display(), p.replace('/', "\\")));
    fs::create_dir_all(wide(&a, &long).parent().unwrap()).unwrap();
    fs::write(wide(&a, &long), b"deep").unwrap();
    for i in 0..25 { put(&a, &format!("d/{i}.md"), &stuff(i, 50)); }
    put(&a, "x.md", b"stays");
    let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    until("the copy", 20, || st(&b, &f).files == 27 && all_of(&a, &f));
    fs::remove_dir_all(a.at.join("d")).unwrap();
    fs::remove_dir_all(wide(&a, &"n".repeat(220))).unwrap();
    let v = question(&b, &f, 26);
    let (mut n, mut after, mut last) = (0, None::<String>, String::new());
    for _ in 0..60 { let p = b.hub.gone(&f, &v, after.as_deref(), 5).unwrap(); if p.is_empty() { break; } n += p.len(); last = p.last().unwrap().path.clone(); after = Some(last.clone()); }
    println!("26 files; in 60 parts of 5 it gave {n}; the last path has {} letters of {}", last.chars().count(), long.chars().count());
    let keep = b.hub.allow_but(&f, &v, &[last]);
    ms(3000);
    println!("keeping it by the path that was given: allow_but says {keep}, the question is still open: {}", !st(&b, &f).vanished.is_empty());
    let _ = fs::remove_dir_all(wide(&b, &"n".repeat(220)));
    stops(&[&a, &b]);
    assert_eq!(n, 26, "the list never ends");
}

// ---------- 10: an old question and a restart ----------
fn until_open(at: &Path, f: Fid, tally: &Path) -> (joyportal_sync::core::Core, Vec<(u64, joyportal_sync::core::Op)>, RealDisk) {
    let t = Instant::now();
    loop { match RealDisk::open(at, f, tally) { Ok(x) => return x, Err(e) => assert!(t.elapsed() < Duration::from_secs(10), "{e:?}") } ms(100); }
}
#[test]
fn t63_restart_makes_an_old_question_grow() {
    let (r, a, b, f, c) = camera("t63", Mode::Same);
    all_gone(&a);
    question(&a, &f, 30);
    a.hub.hurry(0); // days later
    fs::remove_file(a.at.join("other/0.md")).unwrap();
    until("a single deletion goes on", 10, || !b.at.join("other/0.md").exists());
    c.cut.store(true, Relaxed);
    a.hub.stop();
    // these days later
    let tally = r.0.join("Phone-app").join(format!("{}.count", hex(&f)));
    let (core, plans, disk) = until_open(&a.at, f, &tally);
    let mut e = joyportal_sync::engine::Engine::open(core, plans, disk, 77).unwrap();
    e.core.asked.since -= 3 * 86_400 * 1_000_000_000;
    e.core.new_asked = true;
    e.scan(9).unwrap();
    e.apply().unwrap();
    drop(e);
    let a = dev(&r.0, 1, "Phone"); // the app is opened again
    let _c = cable(&a, &b, 0);
    question(&a, &f, 30);
    ms(1500);
    fs::remove_file(a.at.join("other/1.md")).unwrap();
    ms(4000);
    let (n, there) = (st(&a, &f).vanished[0].files, b.at.join("other/1.md").exists());
    println!("after a restart one note is deleted: the old question has {n} files, the note is still on the laptop: {there}");
    stops(&[&a, &b]);
    assert!(!there && n == 30);
}

// ---------- the giver, and a file with the name of the vanished folder ----------
#[test]
fn t64_a_file_answers_the_question() {
    let (_r, a, b, f, _c) = camera("t64", Mode::Give);
    fs::remove_dir_all(a.at.join("DCIM")).unwrap();
    let v = question(&b, &f, 30);
    put(&a, "DCIM", b"a note that happens to have this name");
    ms(4000);
    let q = st(&b, &f).vanished.first().map(|v| v.files);
    b.hub.allow(&f, &v, false); // keep them
    ms(4000);
    println!("nobody has answered; the question is {q:?}; after 'keep them' the phone has {} files, the laptop {}", tree(&a.at).len(), tree(&b.at).len());
    let t = tree(&b.at).len();
    stops(&[&a, &b]);
    assert!(q == Some(30), "the question was answered with 'delete' by a file");
    assert!(t >= 35);
}

// ---------- sentences of the brief ----------
/// "What no other device has cannot come back: this happens only if somebody makes a file and deletes it before it could go anywhere."
#[test]
fn t65_keep_what_the_other_leaves_out() {
    let r = place("t65");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..30 { put(&a, &format!("d/{i}.psd"), &stuff(i, 3000)); }
    for i in 0..5 { put(&a, &format!("e/{i}.md"), &stuff(50 + i, 40)); }
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    b.hub.leave_out(&f, vec!["*.psd".into()]).unwrap();
    until("all of it counted", 60, || st(&a, &f).files == 35);
    ms(3000);
    for p in tree(&b.at).into_keys().filter(|p| p.ends_with(".psd")) { fs::remove_file(b.at.join(p)).unwrap(); }
    ms(1000);
    fs::remove_dir_all(a.at.join("d")).unwrap();
    let v = question(&a, &f, 30);
    println!("question on the laptop: {} files; the phone holds {} psd", v.files, tree(&b.at).keys().filter(|p| p.ends_with(".psd")).count());
    a.hub.allow(&f, &v, false);
    ms(20_000);
    println!("20 s after 'keep them': {:?}, {} files; phone {:?}", st(&a, &f).now, tree(&a.at).len(), st(&b, &f).now);
    stops(&[&a, &b]);
}
/// A yes to an old list does nothing (t54). A no can do no harm, so it counts for all that is missing by now.
#[test]
fn t66_a_no_to_the_old_entry() {
    let (_r, a, b, f, _c) = camera("t66", Mode::Same);
    all_gone(&a);
    let v = question(&b, &f, 30);
    fs::remove_file(a.at.join("other/3.md")).unwrap();
    question(&b, &f, 31);
    b.hub.allow(&f, &v, false);
    ms(4000);
    println!("after a 'keep them' to the old entry: question {:?}, phone has {} files", st(&b, &f).vanished.first().map(|v| v.files), tree(&a.at).len());
    let (q, n) = (st(&b, &f).vanished.len(), tree(&a.at).len());
    stops(&[&a, &b]);
    assert_eq!((q, n), (0, 35));
}

// ---------- another version of the app ----------
/// One of two devices has been updated and the other has not. Nothing goes on between them, nothing breaks, and both can say why.
#[test]
fn t67_another_version() {
    let r = place("t67");
    let a = dev(&r.0, 1, "Laptop");
    for (first, newer) in [(vec![1u8, 0, 99, 7, 7, 7], true), (vec![1, 0, 1], false)] {
        let (to, from) = sync_channel(100);
        let (quick, _q) = sync_channel(100);
        let (bulk, _b) = sync_channel(100);
        a.hub.connect(2, "Phone", Line { quick, bulk, from });
        to.send(first).unwrap();
        let t = Instant::now();
        loop { match a._ev.lock().unwrap().recv_timeout(Duration::from_secs(5)) { Ok(Event::OtherVersion { device: 2, newer: n }) => { assert_eq!(n, newer); break; } Ok(_) if t.elapsed() < Duration::from_secs(5) => {} x => panic!("{x:?}") } }
        until("the line is dropped", 5, || to.send(vec![1, 0, 99]).is_err());
    }
    stops(&[&a]);
}
/// A newer version has kept this folder, and somebody installs the older one again: it says so and touches nothing.
#[test]
fn t68_notebook_of_a_later_version() {
    let r = place("t68");
    let at = r.0.join("F");
    let mut e = engine(&at, 1);
    fs::write(at.join("a.md"), b"one").unwrap();
    ms(50);
    e.scan(9).unwrap();
    drop(e);
    let p = at.join(".joy-portal/notebook");
    let good = fs::read(&p).unwrap();
    let mut later = good.clone();
    later[15] += 1;
    // or its end has something in it that is whole and that this version does not know
    let mut more = good.clone();
    let c = vec![255u8; 40];
    more.extend((c.len() as u32).to_le_bytes());
    more.extend(&blake3::hash(&c).as_bytes()[..8]);
    more.extend(c);
    for b in [later, more] {
        fs::write(&p, &b).unwrap();
        assert_eq!(RealDisk::open(&at, [5; 16], &at.with_extension("count")).err(), Some(Refuse::Newer));
        assert!(fs::read(&p).unwrap() == b, "it was changed");
    }
    // half a sentence at the end is only a power cut
    let mut torn = good.clone();
    torn.extend([9, 0, 0, 0, 1, 2]);
    fs::write(&p, &torn).unwrap();
    assert_eq!(RealDisk::open(&at, [5; 16], &at.with_extension("count")).unwrap().0.index.len(), 1);
}

fn as_before(at: &Path) -> usize {
    let p = at.join(".joy-portal/notebook");
    let b = fs::read(&p).unwrap();
    let (mut out, mut i, mut n) = (b"joy-portal sync1".to_vec(), 16, 0);
    while i < b.len() {
        let len = u32::from_le_bytes(b[i..i + 4].try_into().unwrap()) as usize;
        let c = &b[i + 12..i + 12 + len];
        let c = &c[..as_first(c)];
        out.extend((c.len() as u32).to_le_bytes());
        out.extend(&blake3::hash(c).as_bytes()[..8]);
        out.extend(c);
        i += 12 + len;
        n += 1;
    }
    fs::write(&p, out).unwrap();
    n
}
/// The same with the whole service: what does the person see, and does stopping and taking the folder up again help?
#[test]
fn t59_service_with_the_old_notebook() {
    let (r, a, b, f, c) = camera("t59s", Mode::Same);
    c.cut.store(true, Relaxed);
    b.hub.stop();
    ms(500);
    let n = as_before(&b.at);
    let b = dev(&r.0, 2, "Laptop");
    let _c = cable(&a, &b, 0);
    ms(4000);
    let first = st(&b, &f).now;
    println!("a notebook of {n} parts; the laptop says {first:?}; the phone says {:?}", st(&a, &f).now);
    b.hub.forget(&f).unwrap();
    ms(1000);
    let again = b.hub.offers().iter().find(|o| o.id == f).map(|o| b.hub.accept(o, &b.at).map_err(|e| format!("{e:?}")));
    ms(4000);
    println!("stopped and taken up again: {again:?}, now {:?}; files {}", b.hub.state(&f).map(|s| s.now), tree(&b.at).len());
    stops(&[&a, &b]);
    assert!(!matches!(first, Now::Trouble(_)), "{first:?}");
}

// ---------- how bad it is: is the file at least in a history? ----------
fn kept_in_history(d: &Dev, f: &Fid, x: &[u8]) -> bool { d.hub.history(f, "", None, 999).iter().any(|o| { let p = d.at.join(".joy-portal").join("out").join(format!("{:016x}", o.n)); fs::read(p).is_ok_and(|y| y == x) }) }
/// The three ways in which a file goes without a yes: whether its contents are still somewhere on the laptop.
#[test]
fn t90_what_is_left_in_the_history() {
    let mut all = vec![];
    { // finding 1, both kinds of folder
        for mode in [Mode::Same, Mode::Give] {
            let (_r, a, b, f, _c) = camera(&format!("t90{mode:?}"), mode);
            all_gone(&a);
            question(&a, &f, 30);
            put(&a, "DCIM/IMG_0000.jpg", &stuff(777, 6000));
            until("the new photo", 20, || holds(&b, &stuff(777, 6000)));
            ms(1000);
            all.push((format!("replaced while asked about, {mode:?}"), holds(&b, &stuff(0, 5000)), kept_in_history(&b, &f, &stuff(0, 5000))));
            stops(&[&a, &b]);
        }
    }
    { // finding 2, the natural way: somebody on the laptop changes the file after the list was shown, so it comes back to the phone, and the program there deletes it again
        let (_r, a, b, f, _c) = camera("t90b", Mode::Same);
        all_gone(&a);
        let v = question(&a, &f, 30);
        let new = b"three hours of retouching on the laptop".to_vec();
        put(&b, "DCIM/IMG_0007.jpg", &new);
        until("the new version on the phone", 20, || a.at.join("DCIM/IMG_0007.jpg").exists());
        ms(500);
        fs::remove_file(a.at.join("DCIM/IMG_0007.jpg")).unwrap();
        let w = question(&a, &f, 30);
        println!("the entry that was shown and the one of now are the same to the engine: {}", (v.when, v.what) == (w.when, w.what));
        a.hub.allow(&f, &v, true);
        ms(4000);
        all.push(("a later version deleted by a yes to the old list".into(), holds(&b, &new), kept_in_history(&b, &f, &new)));
        stops(&[&a, &b]);
    }
    for (what, there, old) in &all { println!("{what}: still in the laptop's folder {there}, in its history {old}"); }
    // written anew within seconds, in a folder that is the same everywhere: that is a new version, and the old one lies in the history
    assert!(all.iter().all(|x| x.1 || x.2 && x.0.ends_with("Same")), "gone from the folder without a yes");
}

/// The phone has little room and leaves pictures out from the beginning. So the laptop has the only ones. A program deletes them, and the
/// person says "keep them". They cannot come back; is that said?
#[test]
fn t92_keep_what_nobody_else_ever_had() {
    let r = place("t92");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..5 { put(&a, &format!("e/{i}.md"), &stuff(50 + i, 40)); }
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 20);
    b.hub.leave_out(&f, vec!["*.psd".into()]).unwrap();
    ms(1000);
    for i in 0..30 { put(&a, &format!("d/{i}.psd"), &stuff(i, 3000)); }
    until("the phone knows of them", 20, || st(&a, &f).files == 35 && st(&a, &f).with[0].left_out == 30);
    ms(1000);
    let side = |d: &Dev| -> Vec<String> { let mut all = vec![]; for x in ["in", "out", "tmp"] { if let Ok(l) = fs::read_dir(d.at.join(".joy-portal").join(x)) { all.push(format!("{x}: {}", l.count())); } } all };
    println!("before: phone has {} pictures in its folder, workroom {:?}; laptop workroom {:?}", tree(&b.at).keys().filter(|p| p.ends_with(".psd")).count(), side(&b), side(&a));
    fs::remove_dir_all(a.at.join("d")).unwrap();
    let v = question(&a, &f, 30);
    let l = every_name(&a, &f, &v, 100);
    println!("question: {} files; in the list {} have a place `here`", v.files, l.iter().filter(|g| g.here.is_some()).count());
    assert!(a.hub.allow(&f, &v, false));
    let mut said: Vec<String> = vec![];
    let t = Instant::now();
    while t.elapsed() < Duration::from_secs(20) { let s = st(&a, &f); let l = format!("{:?}, stuck {}, questions {}", s.now, s.stuck.len(), s.vanished.len()); if said.last() != Some(&l) { said.push(l); } ms(50); }
    let right = (0..30).filter(|i| fs::read(a.at.join(format!("d/{i}.psd"))).is_ok_and(|x| x == stuff(*i, 3000))).count();
    println!("with the right contents: {right}; phone has {} in its folder", tree(&b.at).keys().filter(|p| p.ends_with(".psd")).count());
    let n = tree(&a.at).keys().filter(|p| p.ends_with(".psd")).count();
    let lost = st(&a, &f).lost.len();
    println!("after 'keep them' the laptop says, one after the other: {said:?}; pictures there: {n}; named as lost {lost}; phone {:?}", st(&b, &f).now);
    stops(&[&a, &b]);
    assert!(n == 30 || lost == 30, "30 files that were to be kept are not there, and the screen does not say so");
}

/// What a device leaves out it does not fetch either. How much of it lies in its workroom?
#[test]
fn t93_left_out_and_fetched_all_the_same() {
    let mut bad = 0;
    for size in [3000usize, 60_000, 3_000_000] {
        let r = place(&format!("t93-{size}"));
        let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
        put(&a, "one.md", b"x");
        let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
        let _c = cable(&a, &b, 0);
        b.hub.accept(&offered(&b, &f), &b.at).unwrap();
        calm(&[&a, &b], &f, 20);
        b.hub.leave_out(&f, vec!["*.psd".into()]).unwrap();
        ms(1500);
        for i in 0..20 { put(&a, &format!("d/{i}.psd"), &stuff(i, size + i as usize)); }
        until("known", 30, || st(&a, &f).with[0].left_out == 20);
        let weigh = || -> (usize, u64) { fs::read_dir(b.at.join(".joy-portal/in")).map(|l| l.flatten().filter_map(|e| e.metadata().ok()).filter(|m| m.is_file() && m.len() >= size as u64).fold((0, 0), |x, m| (x.0 + 1, x.1 + m.len()))).unwrap_or_default() };
        ms(5000);
        let first = weigh();
        b.hub.look(&f);
        ms(8000);
        let then = weigh();
        println!("20 pictures of {size} bytes that the phone leaves out: in its workroom after 5 s {first:?}, 8 s later {then:?} (files, bytes)");
        bad += then.0;
        stops(&[&a, &b]);
    }
    assert_eq!(bad, 0);
}
