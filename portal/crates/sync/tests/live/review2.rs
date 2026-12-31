//! What the second independent review found: one test for each, by the reviewer. The numbers are those of the report.
use super::*;

// ================= review 3 =================

/// A tablet changes a painting, the news arrives but not the contents, the tablet breaks and is taken out of the list. What happens to
/// the version that both other devices have?
#[test]
fn t01_giving_up_takes_the_old_one_too() {
    let r = place("t01");
    let (a, b, c) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "PC"), dev(&r.0, 3, "Tablet"));
    let v1 = stuff(1, 3_000_000);
    put(&a, "painting.kra", &v1);
    put(&a, "other.md", b"other");
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2, 3]).unwrap();
    let ab = cable(&a, &b, 0);
    let ac = cable(&a, &c, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    c.hub.accept(&offered(&c, &f), &c.at).unwrap();
    calm(&[&a, &b, &c], &f, 30);
    ac.cut.store(true, Relaxed);
    until("tablet alone", 10, || st(&c, &f).now == Now::Alone);
    let slow = cable(&a, &c, 100_000);
    ms(1500);
    let v2 = stuff(2, 3_000_000);
    put(&c, "painting.kra", &v2);
    until("the news is there", 20, || matches!(st(&a, &f).now, Now::Coming { .. }) && matches!(st(&b, &f).now, Now::Coming { .. }));
    slow.cut.store(true, Relaxed);
    c.hub.stop();
    ms(300);
    println!("before: laptop {} | pc {}", short(&tree(&a.at)), short(&tree(&b.at)));
    // the tablet is broken: the person takes it out on both
    a.hub.drop_device(3).unwrap();
    b.hub.drop_device(3).unwrap();
    for i in 0..40 { ms(1000); if tree(&a.at).len() == 1 && tree(&b.at).len() == 1 { println!("after {i} s both have only one file left"); break; } }
    println!("after: laptop {} {:?} | pc {} {:?}", short(&tree(&a.at)), st(&a, &f).now, short(&tree(&b.at)), st(&b, &f).now);
    let ok = [&a, &b].iter().all(|d| fs::read(d.at.join("painting.kra")).is_ok_and(|x| x == v1));
    println!("in history of laptop: {:?}", a.hub.history(&f, "painting.kra", None, 9).iter().map(|o| (o.past.why, o.past.stat.size)).collect::<Vec<_>>());
    drop(ab);
    stops(&[&a, &b]);
    assert!(ok, "the painting that both had is gone from both folders");
}

/// The drive is not there (its marker cannot be read), the other device has something new.
#[test]
fn t02_drive_away_says_all_here() {
    let (_r, a, b, f, _c) = pair("t02", &[("note.md", b"note")]);
    until("safe", 10, || all_of(&a, &f));
    let m = b.at.join(".joy-portal/folder");
    fs::rename(&m, b.at.join(".joy-portal/folder.away")).unwrap();
    put(&a, "painting.kra", &stuff(1, 200_000));
    let mut seen = false;
    let t = Instant::now();
    while t.elapsed() < Duration::from_secs(8) { ms(50); if all_of(&a, &f) && st(&a, &f).files == 2 { seen = true; } }
    println!("laptop: {:?} with {:?}", st(&a, &f).now, st(&a, &f).with);
    println!("phone: {:?}, has the painting: {}", st(&b, &f).now, b.at.join("painting.kra").exists());
    b.hub.look(&f);
    ms(7000);
    println!("after the phone noticed: phone {:?}, laptop {:?} has_all {}", st(&b, &f).now, st(&a, &f).now, all_of(&a, &f));
    let late = all_of(&a, &f);
    stops(&[&a, &b]);
    assert!(!seen && !late, "said to be safe, and is not there");
}

/// A file on the other device breaks later (nothing but zeros).
#[test]
fn t03_zeros_later() {
    let (_r, a, b, f, _c) = pair("t03", &[("paint.kra", &stuff(1, 50_000))]);
    until("safe", 10, || all_of(&a, &f));
    put(&b, "paint.kra", &[0; 50_000]);
    until("named", 40, || st(&b, &f).stuck.iter().any(|s| s.why == Reason::Zeros));
    ms(2000);
    let (s, n) = (all_of(&a, &f), st(&a, &f).now);
    println!("phone stuck {:?}; laptop {:?} has_all {}", st(&b, &f).stuck, n, s);
    stops(&[&a, &b]);
    assert!(!s, "the only good one is on the laptop, and it says it can be wiped");
}

/// The other device is paused, and there the files are cleared away.
#[test]
fn t04_paused_and_cleared() {
    let files: Vec<(String, Vec<u8>)> = (0..30).map(|i| (format!("{i}.jpg"), stuff(i, 5000))).collect();
    let (_r, a, b, f, _c) = pair("t04", &files.iter().map(|x| (x.0.as_str(), x.1.as_slice())).collect::<Vec<_>>());
    until("safe", 10, || all_of(&a, &f));
    b.hub.pause(&f, true).unwrap();
    ms(500);
    for x in tree(&b.at).keys() { fs::remove_file(b.at.join(x)).unwrap(); }
    until("the laptop hears of it", 20, || !st(&a, &f).with[0].has_all);
    ms(1000);
    let s = st(&a, &f);
    println!("phone has {} files, {:?}; laptop {:?} {:?}", tree(&b.at).len(), st(&b, &f).now, s.now, s.with);
    stops(&[&a, &b]);
    assert!(!s.with[0].has_all);
}

/// An empty folder that is paused is offered; the other one accepts it with files in it; then it goes on.
#[test]
fn t05_waits_for_ever() {
    let r = place("t05");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    put(&b, "note.md", b"note");
    let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    until("looked", 10, || st(&a, &f).now != Now::Looking);
    a.hub.pause(&f, true).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    ms(1500);
    a.hub.pause(&f, false).unwrap();
    for i in 0..60 { ms(500); if a.at.join("note.md").exists() { println!("came after {} ms", i * 500); break; } }
    println!("laptop {:?} {:?}\nphone {:?}", st(&a, &f).now, short(&tree(&a.at)), st(&b, &f));
    let ok = a.at.join("note.md").exists();
    stops(&[&a, &b]);
    assert!(ok, "the phone never begins");
}

/// A safe copy of a very deep folder: refused by the other one, and then something ordinary is saved.
#[test]
fn t06_refused_and_yet_safe() {
    let r = place("t06");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    put(&a, "photo.jpg", b"photo");
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Give, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    until("safe", 20, || all_of(&a, &f));
    let deep = format!("{}only here.jpg", "d/".repeat(70));
    // Windows takes so long a path only in this form
    let p = if cfg!(windows) { PathBuf::from(format!(r"\\?\{}\{}", fs::canonicalize(&a.at).unwrap().display().to_string().trim_start_matches(r"\\?\"), deep.replace('/', "\\"))) } else { a.at.join(&deep) };
    fs::create_dir_all(p.parent().unwrap()).unwrap();
    fs::write(&p, b"deep").unwrap();
    ms(3000);
    println!("with the deep one: has_all {}", all_of(&a, &f));
    put(&a, "second.jpg", b"second");
    until("the second", 10, || b.at.join("second.jpg").exists());
    ms(3000);
    let s = st(&a, &f);
    println!("phone: {:?} stuck {:?} {:?}; laptop has {}", s.now, s.stuck, s.with, short(&tree(&b.at)));
    stops(&[&a, &b]);
    assert!(!s.with[0].has_all, "'only here.jpg' is not on the laptop");
}

/// Names that the engine itself never looks at.
#[test]
fn t07_never_looked_at() {
    let (_r, a, b, f, _c) = pair("t07", &[("note.md", b"note")]);
    put(&a, "Violin.part", b"notes for the violin");
    put(&a, "~Psalm 23.md", b"my own words");
    put(&a, "code/.git/objects/ab", b"commit");
    put(&a, "code/main.rs", b"fn main");
    until("main", 10, || b.at.join("code/main.rs").exists());
    calm(&[&a, &b], &f, 10);
    a.hub.look(&f);
    ms(3000);
    let s = st(&a, &f);
    println!("laptop {:?} stuck {:?} apart {} {:?}", s.now, s.stuck, s.apart, s.with);
    println!("phone: part {} psalm {} git {}", b.at.join("Violin.part").exists(), b.at.join("~Psalm 23.md").exists(), b.at.join("code/.git").exists());
    stops(&[&a, &b]);
    assert!(!s.with[0].has_all);
}

/// The keeper of the safe copy throws the given version away.
#[test]
fn t08_keeper_chooses_its_own() {
    let r = place("t08");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    put(&a, "photo.jpg", &stuff(1, 5000));
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Give, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    until("safe", 20, || all_of(&a, &f));
    put(&b, "photo.jpg", b"scribbled");
    until("two", 10, || st(&b, &f).doubles.len() == 1);
    until("safe", 20, || all_of(&a, &f));
    let d = st(&b, &f).doubles[0].clone();
    let given = d.sizes.0 == 5000;
    let undo = if given { b.hub.keep_other(&f, &d) } else { b.hub.keep_main(&f, &d) };
    assert!(undo.is_none(), "nothing went to history, so there is nothing to take back");
    until("one", 10, || st(&b, &f).doubles.is_empty());
    ms(3000);
    let s = st(&a, &f);
    println!("phone {:?} {:?}; laptop {}", s.now, s.with, short(&tree(&b.at)));
    stops(&[&a, &b]);
    // both stay on a safe copy: the given one under its name, the other one beside it
    assert_eq!(fs::read(b.at.join("photo.jpg")).unwrap(), stuff(1, 5000));
    assert!(tree(&b.at).values().any(|x| x == b"scribbled"));
}

/// A note in a part that this device leaves out is changed, and by chance is as long as before: a box is ticked.
#[test]
fn t31_only_here_and_as_long_as_before() {
    let (_r, a, b, f, _c) = pair("t31", &[("note.md", b"note"), ("Mine/list.md", b"[ ] call the bank, the code is 4711")]);
    until("safe", 10, || all_of(&a, &f) && all_of(&b, &f));
    a.hub.leave_out(&f, vec!["Mine/".into()]).unwrap();
    ms(1000);
    put(&a, "Mine/list.md", b"[x] call the bank, the code is 0815");
    ms(500);
    a.hub.look(&f);
    ms(23_000);
    let s = st(&a, &f);
    println!("laptop {:?} apart {} has_all {}; there: {:?}; here: {:?}", s.now, s.apart, s.with[0].has_all, String::from_utf8_lossy(&fs::read(b.at.join("Mine/list.md")).unwrap()), String::from_utf8_lossy(&fs::read(a.at.join("Mine/list.md")).unwrap()));
    stops(&[&a, &b]);
    assert!(!s.with[0].has_all, "the new list is only here");
}

/// Three devices, one of which cannot answer. Does the first get from the third what the third has?
fn one_does_not_answer(name: &str, how: u8) {
    let r = place(name);
    let (a, b, c) = (dev(&r.0, 5, "PC"), dev(&r.0, if how == 9 { 4 } else { 2 }, "Tablet"), dev(&r.0, 3, "Phone"));
    put(&a, "start.md", b"start");
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[b.me, 3]).unwrap();
    let _ab = cable(&a, &b, 0);
    let _ac = cable(&a, &c, 0);
    c.hub.accept(&offered(&c, &f), &c.at).unwrap();
    let o = offered(&b, &f);
    if how > 0 && how < 9 { b.hub.accept(&o, &b.at).unwrap(); calm(&[&a, &b, &c], &f, 30); } else { calm(&[&a, &c], &f, 30); }
    match how { 1 => b.hub.pause(&f, true).unwrap(), 2 => b.hub.forget(&f).unwrap(), 3 => { fs::rename(b.at.join(".joy-portal/folder"), b.at.join(".joy-portal/folder.away")).unwrap(); b.hub.look(&f); } _ => {} }
    ms(1500);
    put(&c, "painting.kra", &stuff(1, 200_000));
    put(&c, "sketch.png", &stuff(2, 30_000));
    put(&c, "note.md", b"small note");
    let t = Instant::now();
    let mut came = [None; 3];
    while t.elapsed() < Duration::from_secs(120) && came.iter().any(|x| x.is_none()) {
        ms(50);
        for (i, n) in ["painting.kra", "sketch.png", "note.md"].iter().enumerate() { if came[i].is_none() && a.at.join(n).exists() { came[i] = Some(t.elapsed()); } }
    }
    println!("{name}: PC got painting {:?}, sketch {:?}, note {:?} (of 120 s); PC says {:?}, phone here {:?}", came[0], came[1], came[2], st(&a, &f).now, st(&a, &f).with.iter().map(|w| (w.name.clone(), w.here, w.joined)).collect::<Vec<_>>());
    stops(&[&a, &b, &c]);
    assert!(came.iter().all(|x| x.is_some()), "{name}: the phone has it and is connected, and the PC never asks it");
}
#[test]
fn t09_offer_not_accepted_blocks_the_others() { one_does_not_answer("t09", 0); }
/// The same as t09, but the silent device has the higher number: then all is well.
#[test]
fn t09_control() { one_does_not_answer("t09c", 9); }
#[test]
fn t10_a_paused_device_blocks_the_others() { one_does_not_answer("t10", 1); }
#[test]
fn t11_a_device_that_left_blocks_the_others() { one_does_not_answer("t11", 2); }
#[test]
fn t11b_an_unplugged_drive_blocks_the_others() { one_does_not_answer("t11b", 3); }

/// A safe copy keeps what is deleted on the phone. Then the phone uses the same name for something else.
#[test]
fn t12_safe_copy_and_a_name_used_again() {
    let r = place("t12");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    let old = stuff(1, 50_000);
    put(&a, "DCIM/Scan 1.jpg", &old);
    put(&a, "DCIM/other.jpg", b"other");
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Give, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    until("safe", 20, || all_of(&a, &f));
    fs::remove_file(a.at.join("DCIM/Scan 1.jpg")).unwrap();
    ms(2500);
    assert!(b.at.join("DCIM/Scan 1.jpg").exists());
    put(&a, "DCIM/Scan 1.jpg", &stuff(2, 60_000));
    until("the new one", 20, || tree(&b.at).values().any(|x| x.len() == 60_000));
    ms(2000);
    let t = tree(&b.at);
    println!("laptop: {}; history {:?}", short(&t), b.hub.history(&f, "", None, 9).iter().map(|o| (o.past.path.clone(), o.past.why, o.past.stat.size)).collect::<Vec<_>>());
    stops(&[&a, &b]);
    assert!(t.values().any(|x| *x == old), "the photo that the safe copy was to keep is not in the folder any more");
}

/// The person says yes to 25 files. Meanwhile one of them has come back and another one is missing.
#[test]
fn t16_yes_to_another_list() {
    let files: Vec<(String, Vec<u8>)> = (0..60).map(|i| (format!("d/{i}.md"), stuff(i, 50))).collect();
    let (_r, a, b, f, _c) = pair("t16", &files.iter().map(|x| (x.0.as_str(), x.1.as_slice())).collect::<Vec<_>>());
    for i in 0..25 { fs::remove_file(b.at.join(format!("d/{i}.md"))).unwrap(); }
    until("the question", 10, || st(&a, &f).vanished.first().is_some_and(|v| v.files == 25));
    let shown = st(&a, &f).vanished[0].clone();
    put(&b, "d/0.md", &stuff(0, 50));
    fs::remove_file(b.at.join("d/40.md")).unwrap();
    until("the list has changed", 15, || st(&a, &f).vanished.first().is_some_and(|v| v.names.iter().any(|n| n == "d/40.md") && v.files == 25));
    assert!(!shown.names.iter().any(|n| n == "d/40.md"));
    a.hub.allow(&f, &shown, true);
    ms(4000);
    let there = a.at.join("d/40.md").exists();
    println!("d/40.md was not in the list that was shown; still on the laptop: {there}; {} files", tree(&a.at).len());
    stops(&[&a, &b]);
    assert!(there, "a yes deleted something that was not shown");
}

/// A question is open; meanwhile the person renames a folder; then: no, bring them back.
#[test]
fn t17_no_and_a_renamed_folder() {
    let mut files: Vec<(String, Vec<u8>)> = (0..30).map(|i| (format!("d/{i}.md"), stuff(i, 50))).collect();
    files.extend((0..12).map(|i| (format!("Project/{i}.kra"), stuff(100 + i, 500))));
    let (_r, a, b, f, _c) = pair("t17", &files.iter().map(|x| (x.0.as_str(), x.1.as_slice())).collect::<Vec<_>>());
    fs::remove_dir_all(b.at.join("d")).unwrap();
    until("the question", 10, || st(&b, &f).vanished.first().is_some_and(|v| v.files == 30));
    fs::rename(b.at.join("Project"), b.at.join("Project 2026")).unwrap();
    ms(2000);
    b.hub.allow(&f, &st(&b, &f).vanished[0].clone(), false);
    until("back", 20, || b.at.join("d/29.md").exists());
    calm(&[&a, &b], &f, 30);
    let t = tree(&a.at);
    println!("{} files; {:?}", t.len(), t.keys().filter(|k| k.starts_with('P')).collect::<Vec<_>>());
    stops(&[&a, &b]);
    assert_eq!(t.len(), 42, "every file of the renamed folder is there twice");
}

// ---------- keep some, delete the rest; and no hurry with the answer ----------
/// All names, a part at a time.
pub fn every_name(d: &Dev, f: &Fid, v: &Vanished, most: usize) -> Vec<Gone> {
    let mut all: Vec<Gone> = vec![];
    loop { let p = d.hub.gone(f, v, all.last().map(|g| g.path.as_str()), most).expect("no list"); assert!(p.len() <= most + 3); if p.is_empty() { return all; } all.extend(p); }
}
pub fn question(d: &Dev, f: &Fid, n: usize) -> Vanished { until("the question", 15, || st(d, f).vanished.first().is_some_and(|v| v.files == n)); st(d, f).vanished[0].clone() }
/// 430 of 450 pictures are deleted on the laptop. On the phone somebody looks at them, keeps 19 and deletes 411.
#[test]
fn t44_keep_some() {
    for (turn, on_phone) in [true, false].into_iter().enumerate() {
        let name = |i: usize| match i { 0..200 => format!("Paint/{i:03}.png"), 200..400 => format!("Paint/Old/{i:03}.png"), 400..430 => format!("Sketch\u{e9}s/{i:03}.png"), _ => format!("Stay/{i:03}.png") };
        let files: Vec<(String, Vec<u8>)> = (0..450).map(|i| (name(i), stuff(i as u64, 300 + i))).collect();
        let (_r, a, b, f, _c) = pair(&format!("t44{turn}"), &files.iter().map(|x| (x.0.as_str(), x.1.as_slice())).collect::<Vec<_>>());
        // all at once: on a busy machine deleting takes so long that the first ones go before there are enough for a question
        for d in ["Paint", "Sketch\u{e9}s"] { until("it can be moved out", 10, || fs::rename(a.at.join(d), _r.0.join(format!("out {d}"))).is_ok()); }
        let on = if on_phone { &b } else { &a };
        let v = question(on, &f, 430);
        assert_eq!((v.device, v.names.len(), v.bytes), (1, 200, (0..430).map(|i| 300 + i as u64).sum::<u64>()));
        let all = every_name(on, &f, &v, 97);
        let mut want: Vec<String> = (0..430).map(name).collect();
        want.sort_by_key(|p| p.to_lowercase());
        assert_eq!(all.iter().map(|g| g.path.clone()).collect::<Vec<_>>(), want);
        for g in &all { let i: usize = g.path[g.path.len() - 7..g.path.len() - 4].parse().unwrap(); assert!(g.size == 300 + i as u64 && g.time > 0 && g.here == on_phone.then(|| g.path.clone()), "{g:?}"); }
        assert_eq!(tree(&b.at).len(), 450, "something was deleted before the answer");
        until("the phone does not say that the laptop has all", 5, || !st(&b, &f).with[0].has_all);
        // a name that is not in the list: nothing happens
        assert!(on.hub.allow_but(&f, &v, &["Paint/000.png".into(), "Paint/999.png".into()]));
        ms(2000);
        assert!(tree(&b.at).len() == 450 && tree(&a.at).len() == 20 && st(on, &f).vanished.len() == 1);
        let keep: Vec<String> = (0..430).step_by(23).map(name).collect();
        assert_eq!(keep.len(), 19);
        assert!(on.hub.allow_but(&f, &v, &keep));
        until("19 stay", 20, || tree(&a.at).len() == 39 && tree(&b.at).len() == 39 && st(on, &f).vanished.is_empty());
        calm(&[&a, &b], &f, 20);
        let want: BTreeMap<String, Vec<u8>> = files.iter().enumerate().filter(|(i, _)| i % 23 == 0 && *i < 430 || *i >= 430).map(|(_, x)| x.clone()).collect();
        assert!(tree(&a.at) == want && tree(&b.at) == want);
        assert_eq!(b.hub.history(&f, "", None, 1000).len(), 411);
        stops(&[&a, &b]);
    }
}
/// The question stays open for days. Meanwhile everything else goes on, also through a restart, and what the others do with the files
/// that are asked about counts.
#[test]
fn t45_open_for_days() {
    let mut files: Vec<(String, Vec<u8>)> = (0..60).map(|i| (format!("d/{i}.md"), stuff(i, 50))).collect();
    files.extend((0..60).map(|i| (format!("n/{i}.md"), stuff(100 + i, 50))));
    files.push(("d/e/deep.md".into(), stuff(999, 40)));
    let (r, a, b, f, c) = pair("t45", &files.iter().map(|x| (x.0.as_str(), x.1.as_slice())).collect::<Vec<_>>());
    fs::create_dir_all(a.at.join("d/empty")).unwrap();
    until("the empty folder", 10, || b.at.join("d/empty").is_dir());
    fs::remove_dir_all(a.at.join("d")).unwrap();
    let v = question(&a, &f, 61);
    a.hub.hurry(0); // as if ten minutes had gone by
    let same = |d: &Dev| { let w = st(d, &f).vanished.first().cloned(); assert_eq!(w.as_ref().map(|w| (w.when, w.what, w.files)), Some((v.when, v.what, v.files)), "another question"); };
    // notes go on in both directions, new, changed, deleted, moved
    put(&a, "n/0.md", b"changed on the laptop");
    put(&a, "n/new.md", b"new on the laptop");
    put(&b, "n/1.md", b"changed on the phone");
    put(&b, "n/fresh.md", b"new on the phone");
    fs::remove_file(a.at.join("n/2.md")).unwrap();
    fs::rename(a.at.join("n/3.md"), a.at.join("n/three.md")).unwrap();
    until("all that goes on", 20, || { let (x, y) = (tree(&a.at), tree(&b.at)); let n: BTreeMap<_, _> = y.iter().filter(|k| k.0.starts_with("n/")).map(|k| (k.0.clone(), k.1.clone())).collect(); x == n && n.len() == 61 && n["n/0.md"] == b"changed on the laptop" && n["n/1.md"] == b"changed on the phone" && n.contains_key("n/three.md") && !n.contains_key("n/2.md") });
    same(&a);
    same(&b);
    assert!(!a.at.join("d").exists() && tree(&b.at).len() == 61 + 61, "{} folder d, {} files there: {:?}", a.at.join("d").exists(), tree(&b.at).len(), fs::read_dir(a.at.join("d")).map(|d| d.flatten().map(|e| e.path()).collect::<Vec<_>>()));
    // a restart: still the same question, and nothing has come back
    c.cut.store(true, Relaxed);
    a.hub.stop();
    let a = dev(&r.0, 1, "Laptop");
    until("the question is there at once", 5, || !st(&a, &f).vanished.is_empty());
    a.hub.hurry(0);
    let _c = cable(&a, &b, 0);
    ms(2500);
    same(&a);
    same(&b);
    assert!(!a.at.join("d").exists() && tree(&b.at).len() == 122, "{} {}", a.at.join("d").exists(), tree(&b.at).len());
    // a few more are deleted on the laptop: that is no part of it, and goes on by itself
    for i in 10..13 { fs::remove_file(a.at.join(format!("n/{i}.md"))).unwrap(); }
    until("three less", 10, || tree(&b.at).len() == 119);
    same(&a);
    // on the phone, one of them is changed: the new one comes. One is deleted: no question any more. One gets another name.
    put(&b, "d/5.md", b"changed on the phone");
    fs::remove_file(b.at.join("d/6.md")).unwrap();
    fs::rename(b.at.join("d/7.md"), b.at.join("d/seven.md")).unwrap();
    let v = question(&a, &f, 59);
    until("the changed one", 10, || a.at.join("d/5.md").exists());
    calm_but(&[&a, &b], &f);
    assert_eq!(tree(&a.at).keys().filter(|k| k.starts_with("d/")).count(), 1);
    // one is put back by hand, one under another name
    put(&a, "d/8.md", &stuff(8, 50));
    put(&a, "x/nine.md", &stuff(9, 50));
    let w = question(&a, &f, 57);
    assert_eq!(v.when, w.when);
    until("moved there too", 10, || b.at.join("x/nine.md").exists() && !b.at.join("d/9.md").exists());
    // the old list does not count any more
    assert!(b.hub.allow_but(&f, &v, &[]));
    ms(1500);
    assert!(b.at.join("d/20.md").exists());
    let w = question(&b, &f, 57);
    assert!(b.hub.allow_but(&f, &w, &["d/30.md".into(), "D/31.md".into()]));
    until("the end", 20, || st(&b, &f).vanished.is_empty() && st(&a, &f).vanished.is_empty() && tree(&a.at) == tree(&b.at));
    calm(&[&a, &b], &f, 20);
    let d: Vec<String> = tree(&b.at).into_keys().filter(|k| !k.starts_with("n/")).collect();
    assert_eq!(d, ["d/30.md", "d/31.md", "d/5.md", "d/8.md", "x/nine.md"], "seven.md must be gone too: the person said so");
    for x in [&a, &b] { assert!(!x.at.join("d/e").exists() && !x.at.join("d/empty").exists()); }
    stops(&[&a, &b]);
}
/// A device that only gives, and a safe copy: what is to be kept comes back from the copy, and the copy keeps all of it either way.
#[test]
fn t47_keep_some_from_the_copy() {
    let r = place("t47");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    let files: BTreeMap<String, Vec<u8>> = (0..60).map(|i| (format!("{}/{i}.png", if i < 30 { "d" } else { "e" }), stuff(i, 60_000))).collect();
    for (p, c) in &files { put(&a, p, c); }
    let f = rested(&a).hub.add(&a.at, "Paint", Mode::Give, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    until("the copy", 20, || tree(&b.at) == files);
    fs::remove_dir_all(a.at.join("d")).unwrap();
    let v = question(&b, &f, 30);
    assert_eq!(every_name(&b, &f, &v, 1000).iter().filter(|g| g.here.is_some()).count(), 30);
    assert!(b.hub.allow_but(&f, &v, &["d/3.png".into(), "d/4.png".into()]));
    until("two come back", 20, || tree(&a.at).len() == 32 && a.at.join("d/3.png").exists() && a.at.join("d/4.png").exists());
    calm_but(&[&a, &b], &f);
    assert!(tree(&b.at) == files && tree(&a.at).iter().all(|x| files[x.0] == *x.1) && st(&a, &f).vanished.is_empty());
    stops(&[&a, &b]);
}
/// A device that carries only one part: everything is left out but that. What moves out of the part leaves this device and is deleted
/// nowhere, whoever moves it; what moves into it arrives.
#[test]
fn t49_only_one_part() {
    let files: Vec<(String, Vec<u8>)> = (0..40).map(|i| (format!("{}/{}/{i}.mp3", ["Classical", "Techno"][i % 2], ["A", "B"][i / 20]), stuff(i as u64, 300))).collect();
    let r = place("t49");
    let (a, b) = (dev(&r.0, 1, "Media PC"), dev(&r.0, 2, "Phone"));
    for (p, x) in &files { put(&a, p, x); }
    put(&a, "loose.mp3", b"at the top");
    let f = rested(&a).hub.add(&a.at, "Music", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    let o = offered(&b, &f);
    b.hub.accept(&o, &b.at).unwrap();
    b.hub.leave_out(&f, vec!["*".into(), "!Classical/".into()]).unwrap();
    let part = |d: &Dev| -> BTreeMap<String, Vec<u8>> { tree(&d.at).into_iter().filter(|x| x.0.starts_with("Classical/")).collect() };
    until("only the part", 20, || { let t = tree(&b.at); st(&b, &f).now == Now::Same && part(&b).len() == 20 && part(&b) == part(&a) && t.keys().all(|k| k.starts_with("Classical/") || k.starts_with("Techno/") || k == "loose.mp3") });
    // moved out of the part here, and there; and into it there
    fs::create_dir_all(b.at.join("Techno/A")).unwrap();
    fs::rename(b.at.join("Classical/A/0.mp3"), b.at.join("Techno/A/0.mp3")).unwrap();
    fs::rename(a.at.join("Classical/A/2.mp3"), a.at.join("Techno/A/2.mp3")).unwrap();
    fs::rename(a.at.join("Techno/A/1.mp3"), a.at.join("Classical/A/1.mp3")).unwrap();
    until("the moves", 20, || { let t = tree(&a.at); t.contains_key("Techno/A/0.mp3") && t.len() == 41 && part(&a).len() == 19 && part(&b) == part(&a) });
    // a whole folder leaves the part: no question, no deletion
    fs::rename(a.at.join("Classical/B"), a.at.join("Techno/C")).unwrap();
    until("the folder left", 20, || part(&b) == part(&a) && part(&a).len() == 9);
    ms(1500);
    assert!(tree(&a.at).len() == 41 && st(&a, &f).vanished.is_empty() && st(&b, &f).vanished.is_empty());
    stops(&[&a, &b]);
}
/// 25 of 60 files vanish. While the question is open 300 new ones come from the phone, so that 25 are not many any more: still nothing is
/// deleted without an answer, also after a restart.
#[test]
fn t48_a_question_stays_one() {
    let files: Vec<(String, Vec<u8>)> = (0..60).map(|i| (format!("d/{i}.md"), stuff(i, 50))).collect();
    let (r, a, b, f, c) = pair("t48", &files.iter().map(|x| (x.0.as_str(), x.1.as_slice())).collect::<Vec<_>>());
    for i in 0..25 { fs::remove_file(a.at.join(format!("d/{i}.md"))).unwrap(); }
    question(&a, &f, 25);
    a.hub.hurry(0);
    for i in 0..300 { put(&b, &format!("e/{i}.md"), &stuff(1000 + i, 50)); }
    until("the new ones", 30, || tree(&a.at).len() == 335);
    for _ in 0..5 { a.hub.look(&f); ms(300); }
    assert!(tree(&b.at).len() == 360 && question(&b, &f, 25).device == 1);
    c.cut.store(true, Relaxed);
    a.hub.stop();
    let a = dev(&r.0, 1, "Laptop");
    a.hub.hurry(0);
    let _c = cable(&a, &b, 0);
    for _ in 0..5 { a.hub.look(&f); ms(400); }
    assert!(tree(&b.at).len() == 360 && tree(&a.at).len() == 335);
    let v = question(&b, &f, 25);
    assert!(b.hub.allow(&f, &v, true));
    until("now they go", 20, || tree(&b.at).len() == 335);
    calm(&[&a, &b], &f, 20);
    stops(&[&a, &b]);
}
/// Until nothing is under way any more, while a question is open.
fn calm_but(devs: &[&Dev], f: &Fid) { let mut n = 0; for _ in 0..200 { ms(50); if devs.iter().all(|d| { let s = st(d, f); s.moving.is_empty() && s.stuck.is_empty() }) { n += 1; } else { n = 0; } if n > 20 { return; } } panic!("no rest"); }
/// 20,000 of 25,000 files vanish. How long does each step take?
#[test]
#[ignore = "takes a minute"]
fn many_gone() {
    let files: Vec<(String, Vec<u8>)> = (0..25_000).map(|i| (format!("{}/{:02}/note {i}.md", if i < 20_000 { "d" } else { "e" }, i % 40), stuff(i, 200))).collect();
    let r = place("many-gone");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for (p, c) in &files { put(&a, p, c); }
    let f = rested(&a).hub.add(&a.at, "Many", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    until("the copy", 600, || st(&b, &f).files == 25_000 && st(&a, &f).now == Now::Same && st(&b, &f).now == Now::Same);
    fs::remove_dir_all(a.at.join("d")).unwrap();
    let mut t = Instant::now();
    let mut took = |what: &str| { println!("{what}: {:?}", t.elapsed()); t = Instant::now(); };
    until("the question", 60, || st(&b, &f).vanished.first().is_some_and(|v| v.files == 20_000));
    took("the question for all 20,000, after the last deletion");
    let v = st(&b, &f).vanished[0].clone();
    assert_eq!(b.hub.gone(&f, &v, None, 200).unwrap().len(), 200);
    took("the first 200 names on the other device");
    let all = every_name(&b, &f, &v, 1000);
    assert_eq!(all.len(), 20_000);
    took("all names, 1000 at a time");
    put(&a, "e/new.md", b"new");
    until("a note goes on", 30, || b.at.join("e/new.md").exists());
    took("a new note while the question is open");
    let keep: Vec<String> = all.iter().step_by(20).map(|g| g.path.clone()).collect();
    assert!(b.hub.allow_but(&f, &v, &keep));
    until("it has begun", 60, || st(&b, &f).files < 24_000);
    took("the first thousand are deleted");
    for i in 0..5 {
        put(&a, &format!("e/while {i}.md"), format!("written meanwhile {i}").as_bytes());
        until("a note in the midst of it", 60, || b.at.join(format!("e/while {i}.md")).exists());
        took("a new note in the midst of it");
    }
    assert!(st(&b, &f).files > 7000, "it was over too soon to prove anything");
    // two minutes on a quiet PC, several times that on a busy one
    until("1,000 stay", 1200, || { let s = (st(&a, &f), st(&b, &f)); s.0.files == 6006 && s.1.files == 6006 && s.0.now == Now::Same && s.1.now == Now::Same });
    took("1,000 kept and 19,000 deleted, on both");
    assert!(tree(&a.at) == tree(&b.at) && tree(&a.at).len() == 6006);
    stops(&[&a, &b]);
}
/// The connection breaks around the answer: all of it counts or nothing. And without a connection nobody is told, and that is said.
#[test]
fn t46_cut_at_the_answer() {
    let mut g = Rng(get("SEED", 3));
    let (mut whole, mut none) = (0, 0);
    for turn in 0..get("CASES", 8) {
        let files: Vec<(String, Vec<u8>)> = (0..300).map(|i| (format!("d/{i:03}.md"), stuff(i, 5000))).collect();
        let (r, a, b, f, c) = pair(&format!("t46{turn}"), &files.iter().map(|x| (x.0.as_str(), x.1.as_slice())).collect::<Vec<_>>());
        // at once, as when a person deletes a folder
        until("the folder is gone", 10, || fs::rename(a.at.join("d"), r.0.join("gone")).is_ok());
        let v = question(&b, &f, 300);
        let keep: Vec<String> = (0..300).step_by(10).map(|i| format!("d/{i:03}.md")).collect();
        assert!(b.hub.allow_but(&f, &v, &keep));
        if turn % 4 > 0 { ms(g.r([1, 30, 300][turn as usize % 4 - 1]) as u64); }
        c.cut.store(true, Relaxed);
        // the laptop starts again as well, in the midst of it
        let a = if turn % 2 == 0 { a.hub.stop(); dev(&r.0, 1, "Laptop") } else { a };
        until("the phone knows that it is alone", 10, || !st(&b, &f).with[0].here && st(&b, &f).vanished.is_empty());
        assert!(!b.hub.allow(&f, &v, true) && b.hub.gone(&f, &v, None, 10).is_none());
        ms(1500);
        let _c = cable(&a, &b, 0);
        until("whole or not at all", 30, || { let n = (tree(&a.at).len(), tree(&b.at).len(), st(&b, &f).vanished.first().map_or(0, |v| v.files)); n == (30, 30, 0) || n == (0, 300, 300) });
        if tree(&b.at).len() == 30 { whole += 1; } else {
            none += 1;
            assert!(b.hub.allow_but(&f, &st(&b, &f).vanished[0].clone(), &keep));
            until("then", 20, || (tree(&a.at).len(), tree(&b.at).len()) == (30, 30));
        }
        calm(&[&a, &b], &f, 20);
        assert!(tree(&a.at) == tree(&b.at) && keep.iter().all(|k| b.at.join(k).exists()));
        stops(&[&a, &b]);
    }
    println!("the answer counted {whole} times, and {none} times nothing had happened");
}

/// Any answer to a question, from any device that knows of it.
fn reply(g: &mut Rng, d: &Dev, f: &Fid, v: &Vanished) -> String {
    let how = g.r(3);
    if how < 2 { d.hub.allow(f, v, how == 0); } else if let Some(all) = d.hub.gone(f, v, None, 1000) { let keep: Vec<String> = all.into_iter().filter(|_| g.r(2) == 0).map(|x| x.path).collect(); d.hub.allow_but(f, v, &keep); }
    format!("{} is asked about {} files on {}: {}", d.name, v.files, v.device, ["yes", "no", "some"][how])
}
/// Everything at once on real folders with the real service: files that become folders and back, empty ones, odd names, locks, pauses,
/// restarts, parts left out and taken in again, bad lines. In the end all is the same, and nothing that nobody replaced or deleted is
/// missing. In between: whoever is told "it has all" must be right.
/// `full`: now and then the drives are full.
pub fn wild_case(seed: u64, full: bool) -> Result<String, String> {
    use std::io::{Read, Seek, SeekFrom, Write};
    let mut g = Rng(seed.wrapping_mul(0x9E37_79B9));
    let r = place(&format!("wild{seed}"));
    let n = 2 + g.r(2);
    let names = ["Laptop", "Phone", "Tablet"];
    let ids = [[1u64, 2, 3], [3, 1, 2], [2, 3, 1]][g.r(3)];
    let mut devs: Vec<Dev> = (0..n).map(|i| dev(&r.0, ids[i], names[i])).collect();
    for i in 0..12 { put(&devs[0], &format!("k/{i}.md"), format!("start {seed} {i}").as_bytes()); }
    let f = devs[0].hub.add(&devs[0].at, "All", Mode::Same, &ids[1..n]).unwrap();
    let mut lines: BTreeMap<(usize, usize), Cable> = BTreeMap::new();
    for i in 1..n { let l = cable(&devs[0], &devs[i], 0); devs[i].hub.accept(&offered(&devs[i], &f), &devs[i].at).unwrap(); lines.insert((0, i), l); }
    let long = format!("{} long.md", "\u{3b1}\u{3b2}".repeat(60));
    let pool = ["a.md", "b.md", "x", "x/a.md", "x/b.md", "x/y/c.md", "y/a.md", "Y/d.md", "y/x", "What is faith\u{ff1f}.md", "a (from Phone).md", "a (2).md", "\u{39b}\u{39f}\u{393}\u{39f}\u{3a3}.md", "sketch.kra", "x/paint.psd", long.as_str()];
    let mut alive: BTreeMap<String, String> = BTreeMap::new(); // fingerprint -> what it was
    let fp = |b: &[u8]| hex(blake3::hash(b).as_bytes())[..16].to_string();
    let (mut paused, mut out) = (vec![false; n], vec![false; n]);
    let (mut said, mut serial, mut lies) = (vec![], 0u64, vec![]);
    let steps = 25 + g.r(45);
    for step in 0..steps {
        let d = g.r(n);
        let at = devs[d].at.clone();
        let here: Vec<String> = tree(&at).into_keys().collect();
        let some = if here.is_empty() { None } else { Some(here[g.r(here.len())].clone()) };
        if full && g.r(3) == 0 { let left = [None, None, Some(0), Some(300), Some(5000), Some(33 << 20)][g.r(6)]; joyportal_sync::disk::tight(&at, left); said.push(format!("{step} {}: room for {left:?}", names[d])); if left.is_some() { ms(g.r(400) as u64); } }
        if let Some(v) = devs[d].hub.state(&f).unwrap().vanished.first().filter(|_| g.r(6) == 0) { said.push(reply(&mut g, &devs[d], &f, v)); }
        // where the disk knows capitals apart, people use the folder that is there: two that differ only in capitals are `t43`
        let fit = |p: &str| -> String {
            let (mut to, mut there) = (String::new(), at.clone());
            for x in p.split('/') {
                let own = fs::read_dir(&there).into_iter().flatten().flatten().map(|e| e.file_name().to_string_lossy().into_owned()).find(|n| n.to_lowercase() == x.to_lowercase() && n != x).filter(|_| !there.join(x).exists());
                let own = own.unwrap_or_else(|| x.into());
                there = there.join(&own);
                if !to.is_empty() { to.push('/'); }
                to += &own;
            }
            to
        };
        let p = fit(pool[g.r(pool.len())]);
        let mut text = |g: &mut Rng| { serial += 1; let n = [0, 30, 3000, 20_000, 70_000, 400_000][g.r(6)]; let mut b = format!("{seed}-{serial}-").into_bytes(); b.extend(stuff(seed * 1000 + serial, n)); b };
        let who = names[d];
        match g.r(100) {
            0..22 => if let Some(f) = &some { // saves over it, in place: what it replaces is what is in it at that moment
                let b = text(&mut g);
                if let Ok(mut h) = fs::File::options().read(true).write(true).open(at.join(f)) {
                    let mut old = vec![];
                    if h.read_to_end(&mut old).is_ok() && h.seek(SeekFrom::Start(0)).is_ok() && h.set_len(0).is_ok() && h.write_all(&b).is_ok() {
                        if g.r(3) == 0 { ms(g.r(60) as u64); }
                        drop(h);
                        alive.remove(&fp(&old));
                        alive.insert(fp(&b), format!("{who} edits {f} at step {step}"));
                        said.push(format!("{step} {who} edits {f}: {} -> {}", fp(&old), fp(&b)));
                    }
                }
            },
            22..45 => { let q = at.join(&p); if !q.exists() && fs::create_dir_all(q.parent().unwrap()).is_ok() {
                let b = text(&mut g);
                if let Ok(mut h) = fs::File::options().write(true).create_new(true).open(&q) { if h.write_all(&b).is_ok() { alive.insert(fp(&b), format!("{who} makes {p} at step {step}")); said.push(format!("{step} {who} makes {p}: {}", fp(&b))); } }
            } }
            45..55 => if let Some(f) = &some { let to = r.0.join(format!("doomed{step}")); if fs::rename(at.join(f), &to).is_ok() { if let Ok(b) = fs::read(&to) { alive.remove(&fp(&b)); said.push(format!("{step} {who} deletes {f}: {}", fp(&b))); } } },
            55..66 => if let Some(f) = &some { let q = at.join(&p); if !q.exists() && !p.starts_with(&format!("{f}/")) && fs::create_dir_all(q.parent().unwrap()).is_ok() && rename_new(&at.join(f), &q).unwrap_or(false) { said.push(format!("{step} {who} renames {f} to {p}")); } },
            66..70 => { let (a, b) = (["x", "y", "x/y", "k"][g.r(4)], ["z", "x", "y", "K"][g.r(4)]); let own = if a.to_lowercase() == b.to_lowercase() { b.to_string() } else { fit(b) }; let b = own.as_str(); if at.join(a).is_dir() && (!at.join(b).exists() || a.to_lowercase() == b.to_lowercase()) && !b.starts_with(&format!("{a}/")) && rename_new(&at.join(a), &at.join(b)).unwrap_or(false) { said.push(format!("{step} {who} renames folder {a} to {b}")); } }
            70..73 => if let Some(f) = &some { let _ = fs::create_dir_all(&at); if let Ok(b) = fs::read(at.join(f)) { let q = at.join(format!("copy {step}.md")); if fs::write(&q, &b).is_ok() { said.push(format!("{step} {who} copies {f}: {}", fp(&b))); } } },
            73..77 => { paused[d] = !paused[d]; devs[d].hub.pause(&f, paused[d]).unwrap(); said.push(format!("{step} {who} paused {}", paused[d])); }
            77..81 => { out[d] = !out[d]; devs[d].hub.leave_out(&f, if out[d] { vec!["x/".into(), "*.psd".into()] } else { vec![] }).unwrap(); said.push(format!("{step} {who} leaves out {}", out[d])); ms(100); }
            81..85 => { // the app is closed and started again
                devs[d].hub.stop();
                for ((i, j), l) in &lines { if *i == d || *j == d { l.cut.store(true, Relaxed); } }
                lines.retain(|k, _| k.0 != d && k.1 != d);
                devs[d] = dev(&r.0, ids[d], names[d]);
                said.push(format!("{step} {who} starts again"));
            }
            85..93 => { let (i, j) = (g.r(n), g.r(n)); if i < j { if let Some(l) = lines.insert((i, j), cable(&devs[i], &devs[j], [0, 200_000, 2_000_000][g.r(3)])) { l.cut.store(true, Relaxed); } said.push(format!("{step} line {} {}", names[i], names[j])); } }
            93..96 => if let Some((k, l)) = lines.iter().nth(g.r(lines.len().max(1))) { l.cut.store(true, Relaxed); said.push(format!("{step} line cut {k:?}")); },
            _ => {
                #[cfg(windows)]
                if let Some(f) = &some { use std::os::windows::fs::OpenOptionsExt; if let Ok(h) = fs::File::options().read(true).write(true).share_mode(0).open(at.join(f)) { let t = 100 + g.r(900) as u64; std::thread::spawn(move || { ms(t); drop(h); }); said.push(format!("{step} {who} locks {f} for {t} ms")); } }
            }
        }
        ms([0, 5, 40, 150, 600][g.r(5)]);
        if g.r(6) == 0 {
            ms(500);
            for i in 0..n { for w in devs[i].hub.state(&f).unwrap().with { if !w.has_all { continue; }
                let Some(j) = (0..n).find(|j| ids[*j] == w.device) else { continue };
                if paused[j] || out[j] || out[i] || !w.here { continue; }
                let t = Instant::now();
                let wrong = loop {
                    let (a, b) = (tree(&devs[i].at), tree(&devs[j].at));
                    let there: std::collections::BTreeSet<&Vec<u8>> = b.values().collect();
                    // what somebody replaced or deleted meanwhile may lie at the first one a while longer
                    let miss: Vec<&String> = a.iter().filter(|x| !there.contains(x.1) && alive.contains_key(&fp(x.1))).map(|x| x.0).collect();
                    if miss.is_empty() || !devs[i].hub.state(&f).unwrap().with.iter().any(|x| x.device == w.device && x.has_all) { break None; }
                    if t.elapsed() > Duration::from_secs(4) { break Some(format!("step {step}: {} says {} has all, but not {miss:?}", names[i], names[j])); }
                    ms(20);
                };
                lies.extend(wrong);
            } }
        }
    }
    // everything is good again
    if full { for d in &devs { joyportal_sync::disk::tight(&d.at, None); } }
    for l in lines.values() { l.cut.store(true, Relaxed); }
    ms(1200);
    for d in &devs { d.hub.leave_out(&f, vec![]).unwrap(); d.hub.pause(&f, false).unwrap(); }
    let mut l = vec![];
    for i in 0..n { for j in i + 1..n { l.push(cable(&devs[i], &devs[j], 0)); } }
    let t = Instant::now();
    let done = loop {
        for d in &devs { for v in d.hub.state(&f).unwrap().vanished { if v.device == d.me { said.push(reply(&mut g, d, &f, &v)); } } }
        let same = devs.iter().all(|d| d.hub.state(&f).unwrap().now == Now::Same);
        if same { let all: Vec<BTreeMap<String, Vec<u8>>> = devs.iter().map(|d| tree(&d.at).into_iter().map(|(k, v)| (k.to_lowercase(), v)).collect()).collect(); if all.windows(2).all(|w| w[0] == w[1]) { break true; } }
        if t.elapsed() > Duration::from_secs(get("PATIENCE", 80)) { break false; }
        ms(50);
    };
    let took = t.elapsed();
    let mut why = String::new();
    if !done { why += "NOT THE SAME after 80 s\n"; }
    if !lies.is_empty() { why += &format!("LIES: {lies:#?}\n"); }
    let all: std::collections::BTreeSet<String> = tree(&devs[0].at).values().map(|b| fp(b)).collect();
    let lost: Vec<String> = alive.iter().filter(|a| !all.contains(a.0)).map(|a| { let kept: Vec<&str> = devs.iter().filter(|d| fs::read_dir(d.at.join(".joy-portal/out")).into_iter().flatten().flatten().any(|e| fs::read(e.path()).is_ok_and(|b| fp(&b) == *a.0))).map(|d| d.name).collect(); format!("{} ({}) in history of {kept:?}", a.0, a.1) }).collect();
    if !lost.is_empty() { why += &format!("LOST: {lost:#?}\n"); }
    let files = all.len();
    if !why.is_empty() {
        why += &format!("seed {seed}, {n} devices, ids {ids:?}\n  {}\n", said.join("\n  "));
        for d in &devs { let s = d.hub.state(&f).unwrap(); why += &format!("{}: {:?} stuck {:?} with {:?}\n   {}\n", d.name, s.now, s.stuck, s.with, short(&tree(&d.at))); }
        if std::env::var("LOGS").is_ok() { for d in &devs { for e in fs::read_dir(r.0.join(format!("{}-app", d.name))).unwrap().flatten() { if e.path().extension().is_some_and(|x| x == "log") { why += &format!("---- log of {}\n{}\n", d.name, fs::read_to_string(e.path()).unwrap_or_default()); } } } }
    }
    for d in &devs { d.hub.stop(); }
    if why.is_empty() { Ok(format!("seed {seed}: {n} devices the same after {took:?}, {files} contents")) } else { Err(why) }
}
#[test]
#[ignore]
fn t30_wild() {
    let (from, cases, at_once) = (get("SEED", 1), get("CASES", 20), get("AT_ONCE", 4));
    let next = AtomicU64::new(from);
    let bad = Mutex::new(vec![]);
    std::thread::scope(|s| for _ in 0..at_once { s.spawn(|| loop {
        let i = next.fetch_add(1, Relaxed);
        if i >= from + cases { return; }
        match std::panic::catch_unwind(|| wild_case(i, false)).unwrap_or_else(|e| Err(format!("seed {i}: panic {:?}", e.downcast_ref::<String>()))) { Ok(x) => println!("{x}"), Err(e) => { println!("seed {i} FAILED: {}", e.lines().take(6).collect::<Vec<_>>().join(" | ")); bad.lock().unwrap().push((i, e)); } }
    }); });
    let bad = bad.into_inner().unwrap();
    for (_, e) in bad.iter().take(get("SHOW", 2) as usize) { println!("=========\n{e}"); }
    println!("{} of {cases} went wrong: {:?}", bad.len(), bad.iter().map(|b| b.0).collect::<Vec<_>>());
    assert!(bad.is_empty());
}

// ---------- one engine on a real disk, news from the other side made by hand ----------
type En = joyportal_sync::engine::Engine<RealDisk>;
/// What the other device says: this file, there, with that in it.
fn says(e: &mut En, id: u8, seq: u64, path: &str, text: &[u8]) {
    use joyportal_sync::core::{Body, Dot, Place as At, Rec};
    let h = e.disk.arrived_small(text).unwrap();
    let mut rec = Rec::default();
    rec.place.live.push((Dot { life: 9, seq }, At::At { path: path.into(), with: vec![h] }));
    rec.place.seen.push((9, seq));
    rec.body.live.push((Dot { life: 9, seq: seq + 1 }, Body { hash: h, size: text.len() as u64, mtime: 1_700_000_000_000_000_000 + seq as i64 * 1_000_000_000, by: 2 }));
    rec.body.seen.push((9, seq + 1));
    e.core.merge([id; 16], &rec);
}
fn round(e: &mut En) -> (usize, usize) { ms(60); let l = e.scan(99).unwrap(); let a = e.apply().unwrap(); (l.changes, a.done) }

/// A file here is really called "What is faith？.md" (wide sign); the other device sends "What is faith?.md".
#[test]
fn t23_look_alike_and_the_real_one() {
    let r = place("t23");
    let at = r.0.join("F");
    let mut e = engine(&at, 1);
    fs::write(at.join("What is faith\u{ff1f}.md"), b"written here").unwrap();
    round(&mut e);
    says(&mut e, 1, 1, "What is faith?.md", b"from the phone");
    let mut calm = 0;
    for i in 0..30 { let x = round(&mut e); if x == (0, 0) { calm += 1; if calm == 3 { println!("at rest after {i}"); break; } } else { calm = 0; println!("round {i}: {x:?} {:?}", tree(&at).iter().map(|(k, v)| format!("{k}={}", String::from_utf8_lossy(v))).collect::<Vec<_>>()); } }
    let t = tree(&at);
    println!("{:?}\nknown: {:?}", t.iter().map(|(k, v)| format!("{k}={}", String::from_utf8_lossy(v))).collect::<Vec<_>>(), e.core.view().0.values().map(|i| i.path.clone()).collect::<Vec<_>>());
    assert!(calm == 3, "never at rest");
    assert!(t.values().any(|v| v == b"written here") && t.values().any(|v| v == b"from the phone"));
}

/// A folder gets other capitals on the PC. Then a new file is made in it. A disk that knows capitals apart (a phone's own storage).
#[test]
fn t24_capitals_of_a_folder() {
    use joyportal_sync::core::{Core, Op};
    let r = place("t24");
    let at = r.0.join("F");
    let mut e = engine(&at, 1);
    fs::create_dir_all(at.join("Notes")).unwrap();
    fs::write(at.join("Notes/a.md"), b"a").unwrap();
    round(&mut e);
    fs::rename(at.join("Notes"), at.join("notes")).unwrap();
    fs::write(at.join("notes/c.md"), b"c").unwrap();
    round(&mut e);
    let mut phone = Core::default();
    for (i, x) in &e.core.recs { phone.merge(*i, x); }
    let ops = phone.plan();
    let folders: Vec<String> = ops.iter().filter_map(|o| match o { Op::Mkdir { path } => Some(path.clone()), _ => None }).collect();
    let files: Vec<String> = ops.iter().filter_map(|o| match o { Op::Create { item } => Some(item.path.clone()), _ => None }).collect();
    println!("the phone is to make the folders {folders:?} and the files {files:?}");
    assert!(files.iter().all(|f| folders.iter().any(|d| f.starts_with(&format!("{d}/")))), "a file is to go into a folder that will not be there");
}

/// The same on a folder that really knows capitals apart, if this Windows can do that for one folder.
#[test]
#[cfg(windows)]
fn t24b_capitals_for_real() {
    let r = place("t24b");
    let at = r.0.join("F");
    fs::create_dir_all(&at).unwrap();
    let o = std::process::Command::new("fsutil").args(["file", "setCaseSensitiveInfo"]).arg(&at).arg("enable").output().unwrap();
    println!("{}", String::from_utf8_lossy(&o.stdout));
    if !o.status.success() { println!("not possible here"); return; }
    let mut e = engine(&at, 1);
    says(&mut e, 1, 1, "Notes/a.md", b"a");
    says(&mut e, 2, 3, "notes/c.md", b"c");
    for _ in 0..5 { ms(30); e.scan(99).unwrap(); let a = e.apply().unwrap(); println!("done {} undone {:?}", a.done, a.undone); }
    let t = tree(&at);
    println!("{:?}", t.keys().collect::<Vec<_>>());
    assert_eq!(t.len(), 2);
}

/// History and a clock that was wrong for a while: thinned while the clock stands two years ahead.
#[test]
fn t25_clock_ahead() {
    let r = place("t25");
    let at = r.0.join("F");
    let mut e = engine(&at, 1);
    fs::write(at.join("a.md"), b"one").unwrap();
    round(&mut e);
    e.core.recs.keys().next().unwrap();
    let id = *e.core.recs.keys().next().unwrap();
    { use joyportal_sync::core::{Body, Dot}; let h = e.disk.arrived_small(b"two").unwrap(); let mut rec = e.core.recs[&id].clone(); let old = rec.body.live[0].0; rec.body.live = vec![(Dot { life: 9, seq: 1 }, Body { hash: h, size: 3, mtime: now(), by: 2 })]; rec.body.seen.push((9, 1)); rec.body.seen.push((old.life, old.seq)); e.core.merge(id, &rec); }
    round(&mut e);
    println!("history: {}", e.disk.past.len());
    // the same as the clock jumping two years ahead: the entry looks two years old
    for p in e.disk.past.values_mut() { p.when -= 2 * 365 * 24 * 3600 * 1_000_000_000; }
    e.disk.thin(180, 1 << 40, None).unwrap();
    println!("after a clean-up under a clock two years ahead: {}", e.disk.past.len());
    assert_eq!(e.disk.past.len(), 1);
}

/// One record with very many versions, as a broken device could send it.
#[test]
fn t26_many_versions() {
    use joyportal_sync::core::{Body, Core, Dot, Place as At, Rec};
    for n in [1000u64, 4000, 8000] {
        let mut rec = Rec::default();
        rec.place.live.push((Dot { life: 9, seq: 1 }, At::At { path: "a.md".into(), with: vec![] }));
        for i in 0..n { let mut h = [0; 32]; h[..8].copy_from_slice(&i.to_le_bytes()); rec.body.live.push((Dot { life: 9, seq: 2 + i }, Body { hash: h, size: 5, mtime: i as i64, by: 2 })); }
        let mut c = Core::default();
        c.merge([1; 16], &rec);
        let t = Instant::now();
        let v = c.view().0.len();
        println!("{n} versions of one file ({} KB): {v} files wanted, worked out in {:?}", postcard_size(n), t.elapsed());
    }
}
fn postcard_size(n: u64) -> u64 { n * 55 / 1024 }

/// A peer that says "100 KB" and then sends a list of the same piece again and again.
#[test]
fn t27_a_list_that_fills_the_disk() {
    use joyportal_sync::zoom;
    struct P(std::collections::VecDeque<Vec<u8>>);
    impl zoom::Pipe for P { fn put(&mut self, _: &[u8]) -> std::io::Result<()> { Ok(()) } fn get(&mut self) -> std::io::Result<Vec<u8>> { self.0.pop_front().ok_or_else(|| std::io::ErrorKind::ConnectionAborted.into()) } }
    fn v(o: &mut Vec<u8>, mut v: u64) { while v > 127 { o.push(v as u8 | 128); v >>= 7; } o.push(v as u8); }
    let r = place("t27");
    let (piece, times) = (vec![7u8; 1 << 20], 600u64);
    let mut a = vec![]; v(&mut a, times << 20);
    let mut list = vec![1u8];
    for _ in 0..times { v(&mut list, 1 << 20); list.extend_from_slice(&blake3::hash(&piece).as_bytes()[..16]); }
    let mut recipe = vec![]; v(&mut recipe, (1u64 << 20) << 1 | 1); recipe.extend_from_slice(&piece);
    let sent = a.len() + list.len() + recipe.len();
    let mut p = P([a, list, recipe].into());
    let mut f = fs::File::options().read(true).write(true).create(true).truncate(true).open(r.0.join("x.arriving")).unwrap();
    let e = zoom::recv(&mut p, &Vec::new(), &Vec::new(), &mut f, &[1; 32], 100_000, &mut |_, _| {});
    println!("{sent} bytes came, {} MB were written; {:?}", f.metadata().unwrap().len() >> 20, e.as_ref().err().map(|e| e.to_string()));
    assert!(e.is_err() && f.metadata().unwrap().len() <= 100_000);
}

/// The laptop keeps a safe copy of the phone's photos, also of those deleted there. Then the person stops that and shares the very same
/// folder in the ordinary way (a mode can only be chosen once).
#[test]
fn t32_a_safe_copy_becomes_an_ordinary_folder() {
    let r = place("t32");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    for i in 0..12 { put(&a, &format!("DCIM/{i}.jpg"), &stuff(i, 5000)); }
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Give, &[2]).unwrap();
    let c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    until("safe", 20, || all_of(&a, &f) && tree(&b.at).len() == 12);
    for i in 0..8 { fs::remove_file(a.at.join(format!("DCIM/{i}.jpg"))).unwrap(); }
    ms(3000);
    println!("deleted on the phone; the laptop has {} photos", tree(&b.at).len());
    assert_eq!(tree(&b.at).len(), 12);
    c.cut.store(true, Relaxed);
    b.hub.forget(&f).unwrap();
    println!("after 'stop keeping': {} photos", tree(&b.at).len());
    let g = b.hub.add(&b.at, "Photos", Mode::Same, &[]).unwrap();
    ms(4000);
    let t = tree(&b.at);
    println!("after adding the folder again as an ordinary one: {} photos, {:?}, question {:?}, history {}", t.len(), st(&b, &g).now, st(&b, &g).vanished.len(), b.hub.history(&g, "", None, 99).len());
    stops(&[&a, &b]);
    assert_eq!(t.len(), 12, "the photos that the safe copy kept are gone from the folder");
}

/// A note is deleted by mistake. The person stops keeping the folder, gets the note back out of the recycle bin, and adds the folder again.
#[test]
fn t33_put_back_while_not_kept() {
    let (_r, a, b, f, _c) = pair("t33", &[("diary.md", b"my diary"), ("other.md", b"other")]);
    let bin = a.at.parent().unwrap().join("bin.md");
    fs::rename(a.at.join("diary.md"), &bin).unwrap();
    until("deleted", 10, || !b.at.join("diary.md").exists());
    calm(&[&a, &b], &f, 10);
    a.hub.forget(&f).unwrap();
    fs::rename(&bin, a.at.join("diary.md")).unwrap();
    ms(300);
    rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    ms(4000);
    let t = (tree(&a.at), tree(&b.at));
    println!("laptop {}; phone {}; {:?}", short(&t.0), short(&t.1), st(&a, &f).now);
    stops(&[&a, &b]);
    assert!(t.0.contains_key("diary.md"), "the diary that was put back is taken away again");
}

/// Two real files on Windows, "Con.md" and "Con_.md", and the app starts again.
#[test]
#[cfg(windows)]
fn t28_con_and_its_look_alike() {
    let r = place("t28");
    let at = r.0.join("F");
    fs::create_dir_all(&at).unwrap();
    fs::write(PathBuf::from(format!(r"\\?\{}\Con.md", fs::canonicalize(&at).unwrap().display().to_string().trim_start_matches(r"\\?\"))), b"the real Con").unwrap();
    fs::write(at.join("Con_.md"), b"the other one").unwrap();
    let mut e = engine(&at, 1);
    println!("{:?}", round(&mut e));
    println!("{:?}", round(&mut e));
    drop(e);
    let mut e = engine(&at, 2);
    let mut n = 0;
    for _ in 0..6 { let x = round(&mut e); n += x.0; println!("{x:?} {:?}", e.core.view().0.values().map(|i| (i.path.clone(), i.size)).collect::<Vec<_>>()); }
    assert_eq!(n, 0, "nobody did anything, and yet there are changes at every look");
}

/// A program marks a file as read-only. Its time is changed on the other device.
#[test]
fn t34_read_only() {
    let (_r, a, b, f, _c) = pair("t34", &[("scan.pdf", b"scan"), ("note.md", b"n")]);
    let p = b.at.join("scan.pdf");
    let mut x = fs::metadata(&p).unwrap().permissions();
    x.set_readonly(true);
    fs::set_permissions(&p, x).unwrap();
    ms(500);
    put(&a, "scan.pdf", b"scan, now better");
    until("the better one", 15, || fs::read(&p).is_ok_and(|b| b == b"scan, now better"));
    calm(&[&a, &b], &f, 20);
    let mut x = fs::metadata(&p).unwrap().permissions();
    x.set_readonly(true);
    fs::set_permissions(&p, x).unwrap();
    ms(500);
    fs::File::options().write(true).open(a.at.join("scan.pdf")).unwrap().set_modified(std::time::SystemTime::now() - Duration::from_secs(5000)).unwrap();
    ms(6000);
    println!("laptop {:?}, phone {:?} stuck {:?}", st(&a, &f).now, st(&b, &f).now, st(&b, &f).stuck);
    let mut x = fs::metadata(&p).unwrap().permissions();
    #[allow(clippy::permissions_set_readonly_false)]
    x.set_readonly(false);
    fs::set_permissions(&p, x).unwrap();
    calm(&[&a, &b], &f, 60);
    stops(&[&a, &b]);
}

/// A file that both have gets a name here that the engine never looks at.
#[test]
fn t07b_renamed_to_such_a_name() {
    let (_r, a, b, f, _c) = pair("t07b", &[("note.md", b"note"), ("Violin.txt", b"notes for the violin")]);
    fs::rename(a.at.join("Violin.txt"), a.at.join("Violin.part")).unwrap();
    ms(4000);
    let s = st(&a, &f);
    println!("laptop {:?} apart {} stuck {:?} has_all {}; phone has {}", s.now, s.apart, s.stuck, s.with[0].has_all, short(&tree(&b.at)));
    let ok = !s.with[0].has_all;
    stops(&[&a, &b]);
    assert!(ok, "it is on the laptop only, was taken away on the phone, and the laptop may be wiped");
}

/// A device that joins with an old copy asks one that has only just joined itself and knows nothing yet.
#[test]
fn t36_hears_from_one_who_knows_nothing() {
    let r = place("t36");
    let (a, b, c) = (dev(&r.0, 1, "PC"), dev(&r.0, 2, "Phone"), dev(&r.0, 3, "Tablet"));
    let f = rested(&a).hub.add(&a.at, "Notes", Mode::Same, &[2]).unwrap();
    for i in 0..10 { put(&a, &format!("{i}.md"), format!("old {i}").as_bytes()); put(&c, &format!("{i}.md"), format!("old {i}").as_bytes()); }
    until("10", 10, || st(&a, &f).files == 10);
    ms(500);
    for i in 0..10 { put(&a, &format!("{i}.md"), format!("new and longer {i}").as_bytes()); }
    ms(1500);
    let slow = cable(&a, &b, 3_000);
    let o = offered(&b, &f);
    slow.cut.store(true, Relaxed);
    ms(300);
    b.hub.accept(&o, &b.at).unwrap(); // the PC is away already
    b.hub.share(&f, 3).unwrap();
    let _bc = cable(&b, &c, 0);
    c.hub.accept(&offered(&c, &f), &c.at).unwrap();
    ms(4000);
    println!("phone {:?} {}; tablet {:?}", st(&b, &f).now, tree(&b.at).len(), st(&c, &f).now);
    let _ab = cable(&a, &b, 0);
    let _ac = cable(&a, &c, 0);
    calm(&[&a, &b, &c], &f, 60);
    println!("{}", short(&tree(&a.at)));
    let n = tree(&a.at).len();
    stops(&[&a, &b, &c]);
    assert_eq!(n, 10, "a second version of every note that had changed");
}

/// Control for t36: the same old copy joins with the PC itself.
#[test]
fn t36_control() {
    let r = place("t36c");
    let (a, c) = (dev(&r.0, 1, "PC"), dev(&r.0, 3, "Tablet"));
    let f = rested(&a).hub.add(&a.at, "Notes", Mode::Same, &[3]).unwrap();
    for i in 0..10 { put(&a, &format!("{i}.md"), format!("old {i}").as_bytes()); put(&c, &format!("{i}.md"), format!("old {i}").as_bytes()); }
    until("10", 10, || st(&a, &f).files == 10);
    ms(500);
    for i in 0..10 { put(&a, &format!("{i}.md"), format!("new and longer {i}").as_bytes()); }
    ms(1500);
    let _ac = cable(&a, &c, 0);
    c.hub.accept(&offered(&c, &f), &c.at).unwrap();
    calm(&[&a, &c], &f, 60);
    println!("control: {}", short(&tree(&a.at)));
    let n = tree(&a.at).len();
    stops(&[&a, &c]);
    assert_eq!(n, 10);
}

/// A file becomes a folder of the same name and a folder becomes a file, back and forth, on both devices.
#[test]
fn t37_file_and_folder_change_places() {
    let (_r, a, b, f, _c) = pair("t37", &[("x", b"a file"), ("y/1.md", b"in a folder"), ("y/2.md", b"in a folder too")]);
    for i in 0..6 {
        let d = if i % 2 == 0 { &a } else { &b };
        fs::rename(d.at.join("x"), d.at.join("tmp")).unwrap();
        fs::rename(d.at.join("y"), d.at.join("x")).unwrap();
        fs::rename(d.at.join("tmp"), d.at.join("y")).unwrap();
        ms(2500);
        fs::rename(d.at.join("y"), d.at.join("tmp")).unwrap();
        fs::rename(d.at.join("x"), d.at.join("y")).unwrap();
        fs::rename(d.at.join("tmp"), d.at.join("x")).unwrap();
        ms(2500);
    }
    calm(&[&a, &b], &f, 60);
    let (x, y) = (tree(&a.at), tree(&b.at));
    println!("{} | {}", short(&x), short(&y));
    stops(&[&a, &b]);
    assert_eq!(x, y);
    assert_eq!(x.len(), 3);
}

/// t28 with two devices: what does the other one see?
#[test]
#[cfg(windows)]
fn t28b_con_and_the_other_device() {
    let (r, a, b, f, _c) = pair("t28b", &[("note.md", b"note")]);
    let long = |p: &str| PathBuf::from(format!(r"\\?\{}\{p}", fs::canonicalize(&a.at).unwrap().display().to_string().trim_start_matches(r"\\?\")));
    fs::write(long("Con.md"), b"the real Con").unwrap();
    fs::write(long("Con_.md"), b"the other one").unwrap();
    ms(4000);
    println!("before: phone {}", short(&tree(&b.at)));
    a.hub.stop();
    drop(a);
    let a = dev(&r.0, 1, "Laptop");
    let _c = cable(&a, &b, 0);
    until("both files on the phone", 20, || { let t = tree(&b.at); t.values().any(|v| v == b"the other one") && t.values().any(|v| v == b"the real Con") });
    println!("after a restart: phone {}; laptop names {:?}; history there {}", short(&tree(&b.at)), fs::read_dir(&a.at).unwrap().flatten().map(|e| e.file_name()).collect::<Vec<_>>(), b.hub.history(&f, "", None, 9).len());
    let there = tree(&b.at);
    stops(&[&a, &b]);
    assert!(there.values().any(|v| v == b"the other one") && there.values().any(|v| v == b"the real Con"));
}

/// The same, but the laptop is alone while the two files appear and the app starts again.
#[test]
#[cfg(windows)]
fn t28c_con_while_alone() {
    let (r, a, b, f, c) = pair("t28c", &[("note.md", b"note")]);
    until("joined", 10, || all_of(&a, &f) && all_of(&b, &f));
    c.cut.store(true, Relaxed);
    let long = |p: &str| PathBuf::from(format!(r"\\?\{}\{p}", fs::canonicalize(&a.at).unwrap().display().to_string().trim_start_matches(r"\\?\")));
    fs::write(long("Con.md"), b"the real Con").unwrap();
    fs::write(long("Con_.md"), b"the other one").unwrap();
    ms(3000);
    a.hub.stop();
    drop(a);
    let a = dev(&r.0, 1, "Laptop");
    ms(2000);
    let _c = cable(&a, &b, 0);
    ms(5000);
    let s = st(&a, &f);
    println!("phone {}; laptop names {:?}; laptop {:?} has_all {} stuck {:?} apart {}", short(&tree(&b.at)), fs::read_dir(&a.at).unwrap().flatten().map(|e| e.file_name()).collect::<Vec<_>>(), s.now, s.with[0].has_all, s.stuck, s.apart);
    let there = tree(&b.at);
    stops(&[&a, &b]);
    assert!(there.values().any(|v| v == b"the other one") && there.values().any(|v| v == b"the real Con"));
}

// ---------- a paired device that is broken: the same messages as in hub.rs, with nonsense in them ----------
mod broken {
    use super::*;
    use joyportal_sync::core::{Body, Dot, Hash, Id, Place as At, Rec};
    use std::collections::BTreeSet;
    type Sum = [u8; 16];
    #[derive(serde::Serialize)]
    #[allow(dead_code)]
    enum Msg {
        Hello { version: u16, room: u64, names: BTreeMap<u64, (i64, String)>, folders: Vec<(Offer, BTreeSet<u64>, BTreeMap<u64, (i64, bool)>)> },
        Know { f: Fid, recs: Vec<(Id, Rec)>, small: Vec<Vec<u8>>, sum: Option<Sum>, answer: bool },
        Sums { f: Fid, sums: Vec<Sum>, knows: bool },
        Lists { f: Fid, lists: Vec<(u8, Vec<(Id, Sum)>)> },
        Ask { f: Fid, ids: Vec<Id> },
        GetSmall { f: Fid, want: Vec<Hash> },
        Small { f: Fid, got: Vec<Vec<u8>>, lack: Vec<Hash>, later: Vec<Hash> },
        Get { f: Fid, hash: Hash, chan: u32 },
        Lack { f: Fid, hash: Hash },
        Done { f: Fid, sum: Sum, told: Sum, waits: u64, left_out: u64, bytes: u64, short: u64, rests: bool },
        Vanished { f: Fid, v: Vanished },
        Allow { f: Fid, when: i64, what: Sum, keep: Option<Vec<Sum>> },
        Peek { f: Fid },
        Peeked { f: Fid, all: Vec<(u64, u64)> },
        Which { f: Fid, when: i64, what: Sum, after: Option<String>, most: usize },
        These { f: Fid, when: i64, after: Option<String>, list: Option<Vec<(String, u64, i64, Hash)>> },
    }
    fn say(to: &SyncSender<Vec<u8>>, m: &Msg) -> bool {
        let b = postcard::to_stdvec(m).unwrap();
        let n = b.chunks(FRAME - 8).count();
        for (i, c) in b.chunks(FRAME - 8).enumerate() { let mut o = vec![(i + 1 == n) as u8]; o.extend_from_slice(c); if to.send(o).is_err() { return false; } }
        true
    }
    fn plug(a: &Dev, me: u64) -> SyncSender<Vec<u8>> {
        let ((q, q2), (b, b2), (to, from)) = (sync_channel(64), sync_channel::<Vec<u8>>(64), sync_channel(64));
        std::thread::spawn(move || while q2.recv().is_ok() {});
        std::thread::spawn(move || while b2.recv().is_ok() {});
        a.hub.connect(me, "Broken", Line { quick: q, bulk: b, from });
        to
    }
    fn hello(a: &Dev, f: &Fid, names: BTreeMap<u64, (i64, String)>) -> Msg { let _ = a; Msg::Hello { version: 1, room: 1 << 40, names, folders: vec![(Offer { id: *f, name: "F".into(), mode: Mode::Same, from: 2, files: 1, bytes: 1, receives: false }, [1, 2].into(), BTreeMap::new())] } }

    #[test]
    fn t40_nonsense() {
        let r = place("t40");
        let a = dev(&r.0, 1, "Laptop");
        for i in 0..5 { put(&a, &format!("n{i}.md"), format!("note {i}").as_bytes()); }
        fs::write(r.0.join("outside.txt"), b"outside").unwrap();
        let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
        until("looked", 10, || st(&a, &f).files == 5);
        let mut g = Rng(get("SEED", 1));
        let paths = ["../outside.txt", "a/../../outside.txt", ".joy-portal/notebook", ".joy-portal/folder", "JOY-PO~1/folder", ".joy-portal./folder", ".joy-portal /x", ".JOY-PORTAL/x", "C:\\Windows\\x", "\\\\srv\\x", "n1.md", "n2.md/x", "n3.md", "ok/new.md", "nul", "con.txt", "a:b", "a\u{0}b", "", "/", "x//y", "trailing. ", "\u{202e}x.md", "ok", "OK/new.md", " ", "...", "d/ /e"];
        for turn in 0..60 {
            let to = plug(&a, 2);
            say(&to, &hello(&a, &f, [(2, (5, "Broken".into()))].into()));
            for _ in 0..15 {
                let mut recs = vec![];
                for _ in 0..g.r(6) {
                    let mut rec = Rec { dir: g.r(6) == 0, ..Rec::default() };
                    let odd = |g: &mut Rng| [0, 1, 5, 16_384, 48_000, 48_001, 1 << 40, u64::MAX, u64::MAX - (64 << 20)][g.r(9)];
                    let when = |g: &mut Rng| [i64::MIN, i64::MIN + 1, -1, 0, 1, now(), now() + 1_000_000_000_000_000, i64::MAX][g.r(8)];
                    for _ in 0..g.r(4) { let d = Dot { life: g.r(5) as u64, seq: g.r(9) as u64 }; let p = paths[g.r(paths.len())].to_string(); rec.place.live.push((d, if g.r(3) > 0 { At::At { path: p, with: vec![[g.r(5) as u8; 32]] } } else { At::Gone { path: p, over: vec![[g.r(5) as u8; 32]] } })); }
                    for _ in 0..g.r(4) { let d = Dot { life: g.r(5) as u64, seq: g.r(9) as u64 }; let h = if g.r(3) == 0 { *blake3::hash(format!("note {}", g.r(5)).as_bytes()).as_bytes() } else { [g.r(5) as u8; 32] }; rec.body.live.push((d, Body { hash: h, size: odd(&mut g), mtime: when(&mut g), by: g.r(4) as u64 })); }
                    for _ in 0..g.r(4) { rec.time.live.push((Dot { life: 1, seq: 1 }, ([g.r(5) as u8; 32], when(&mut g)))); rec.place.seen.push((g.r(5) as u64, u64::MAX)); rec.missed.push(Dot { life: g.r(5) as u64, seq: g.r(9) as u64 }); rec.past.push([0; 8]); }
                    if g.r(3) == 0 { rec.dead.push(Body { hash: [3; 32], size: odd(&mut g), mtime: when(&mut g), by: 7 }); }
                    recs.push(([g.r(6) as u8; 16], rec));
                }
                let h = [g.r(5) as u8; 32];
                let m = match g.r(16) {
                    13 => Msg::Allow { f, when: 0, what: [0; 16], keep: [None, Some(vec![]), Some(vec![[1; 16]; 500])][g.r(3)].clone() },
                    14 => Msg::Which { f, when: 0, what: [0; 16], after: Some("x".into()), most: usize::MAX },
                    15 => Msg::These { f, when: 0, after: None, list: Some(vec![("../x".into(), u64::MAX, i64::MIN, h); 1500]) },
                    0..=4 => Msg::Know { f, recs, small: vec![vec![1; 10], vec![]], sum: Some([g.r(3) as u8; 16]), answer: g.r(2) == 0 },
                    5 => Msg::Sums { f, sums: vec![[1; 16]; [0, 1, 256, 1000][g.r(4)]], knows: g.r(2) == 0 },
                    6 => Msg::Lists { f, lists: vec![(3, vec![([3; 16], [1; 16]); 3]), (3, vec![])] },
                    7 => Msg::Ask { f, ids: vec![[1; 16]; 500] },
                    8 => Msg::GetSmall { f, want: vec![h; 500] },
                    9 => Msg::Small { f, got: vec![vec![0; 100], vec![]], lack: vec![h; 9], later: vec![h; 9] },
                    10 => Msg::Get { f, hash: h, chan: g.r(3) as u32 },
                    11 => Msg::Done { f, sum: [0; 16], told: [0; 16], waits: u64::MAX, left_out: u64::MAX, bytes: u64::MAX, short: u64::MAX, rests: g.r(2) == 0 },
                    _ => Msg::Vanished { f, v: Vanished { device: 1, files: usize::MAX, damaged: usize::MAX, earlier: usize::MAX, bytes: u64::MAX, names: vec!["\u{0}".into(); 300], when: i64::MIN, what: [0; 16] } },
                };
                if !say(&to, &m) { break; }
            }
            // and plain noise
            if turn % 5 == 0 { let n = g.r(200); let b: Vec<u8> = (0..n).map(|_| g.n() as u8).collect(); let _ = to.send(b); let _ = to.send(vec![]); }
            ms(20);
        }
        ms(1500);
        println!("{:?}", st(&a, &f));
        println!("{}", short(&tree(&a.at)));
        for e in fs::read_dir(r.0.join("Laptop-app")).unwrap().flatten() { if e.path().extension().is_some_and(|x| x == "log") { let l = fs::read_to_string(e.path()).unwrap(); println!("{} lines of log, the last:\n{}", l.lines().count(), l.lines().rev().take(12).collect::<Vec<_>>().join("\n")); } }
        put(&a, "still alive.md", b"yes");
        let n = st(&a, &f).files; until("it goes on", 30, || { a.hub.look(&f); ms(200); println!("files {}", st(&a, &f).files); st(&a, &f).files > n });
        assert_eq!(fs::read(r.0.join("outside.txt")).unwrap(), b"outside");
        assert_eq!(fs::read_dir(&r.0).unwrap().count(), 3, "something was made beside the folder");
        // is the worker of the folder still there?
        assert!(!a.hub.history(&f, "", None, 5).is_empty() || st(&a, &f).files > 0);
        let t = Instant::now();
        a.hub.history(&f, "", None, 1);
        println!("answers after {:?}", t.elapsed());
        assert!(t.elapsed() < Duration::from_secs(5));
        a.hub.stop();
    }

    /// A disk that knows capitals apart, as on a phone: "Y/x" is known, and a person makes "y/x" in a second folder, which is found first or
    /// last. The known one goes on, the new one is left alone and named, and under another name it is kept like any other.
    #[test]
    fn t43_two_folders_but_for_capitals() {
        for (old, new) in [("Y/x.md", "y/x.md"), ("y/x.md", "Y/x.md")] {
            let r = place("t43");
            let (one, two) = (r.0.join("try"), r.0.join("TRY"));
            fs::create_dir_all(&one).unwrap();
            if two.exists() { println!("this disk does not know capitals apart"); return; }
            let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
            put(&a, old, b"the known one");
            let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
            let _c = cable(&a, &b, 0);
            b.hub.accept(&offered(&b, &f), &b.at).unwrap();
            calm(&[&a, &b], &f, 30);
            put(&a, new, b"another one, in a second folder");
            until("it is named", 20, || st(&a, &f).stuck.iter().any(|s| s.path == new && s.why == Reason::Capitals));
            put(&a, old, b"the known one, changed");
            until("the known one goes on", 20, || fs::read(b.at.join(old)).is_ok_and(|x| x == b"the known one, changed"));
            assert!(!st(&a, &f).with[0].has_all, "the second one is only here");
            assert_eq!(fs::read(a.at.join(new)).unwrap(), b"another one, in a second folder");
            fs::rename(a.at.join(new), a.at.join("other.md")).unwrap();
            until("under another name it is kept", 20, || fs::read(b.at.join("other.md")).is_ok_and(|x| x == b"another one, in a second folder"));
            until("all is there", 20, || all_of(&a, &f));
            for d in [&a, &b] { d.hub.stop(); }
        }
    }

    /// One device once had a clock far ahead. Then its person gives it another name.
    #[test]
    fn t41_a_name_from_the_future() {
        let r = place("t41");
        let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
        put(&a, "x.md", b"x");
        let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
        let to = plug(&a, 2);
        say(&to, &hello(&a, &f, [(2, (now() + 12 * 365 * 86_400_000_000_000, "Phone".into()))].into()));
        ms(500);
        drop(to);
        b.hub.stop();
        drop(b);
        let b = dev(&r.0, 2, "Anna's old phone");
        let _c = cable(&a, &b, 0);
        ms(1500);
        let name = st(&a, &f).with[0].name.clone();
        println!("the laptop calls it {name:?}");
        for d in [&a, &b] { d.hub.stop(); }
        assert_eq!(name, "Anna's old phone");
    }
}
