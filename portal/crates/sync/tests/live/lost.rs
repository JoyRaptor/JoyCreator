//! While Joy Portal was closed, a file was replaced by another one, which then went away too; meanwhile somebody else renamed the old one.
use super::*;

#[test]
fn m1_replaced_and_gone_while_another_renames() {
    let mut bad = vec![];
    for way in ["file", "folder"] { for replaced_by in ["moved", "new"] { for then in ["away", "deleted"] {
        let r = place(&format!("m1-{way}-{replaced_by}-{then}"));
        let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
        put(&a, "x/y/a.md", b"the old one");
        put(&a, "other.md", b"the other one");
        put(&a, "z.md", b"z");
        let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
        let c = cable(&a, &b, 0);
        b.hub.accept(&offered(&b, &f), &b.at).unwrap();
        calm(&[&a, &b], &f, 30);
        c.cut.store(true, Relaxed);
        a.hub.stop();
        let at = a.at.clone();
        drop(a);
        fs::remove_file(at.join("x/y/a.md")).unwrap();
        if replaced_by == "moved" { fs::rename(at.join("other.md"), at.join("x/y/a.md")).unwrap(); } else { fs::write(at.join("x/y/a.md"), b"a new one").unwrap(); }
        if way == "file" { fs::rename(b.at.join("x/y/a.md"), b.at.join("x/y/mine.md")).unwrap(); } else { fs::rename(b.at.join("x/y"), b.at.join("Y")).unwrap(); }
        let a = dev(&r.0, 1, "Laptop");
        ms(2500);
        if then == "away" { fs::create_dir_all(at.join("c")).unwrap(); fs::write(at.join("c/q.md"), b"the other one, and more").unwrap(); }
        fs::remove_file(at.join("x/y/a.md")).unwrap();
        ms(2500);
        let _c = cable(&a, &b, 0);
        ms(1500);
        calm(&[&a, &b], &f, 30);
        let t = tree(&b.at);
        let there = t.values().any(|v| v == b"the old one");
        let kept = |d: &Path| { let (mut n, mut todo) = (0, vec![d.join(".joy-portal")]); while let Some(x) = todo.pop() { for e in fs::read_dir(x).into_iter().flatten().flatten() { let p = e.path(); if p.is_dir() { todo.push(p) } else if fs::read(&p).is_ok_and(|b| b == b"the old one") { n += 1; } } } n };
        println!("   in the history: laptop {}, phone {}", kept(&at), kept(&b.at));
        println!("{way}, {replaced_by}, {then}: {} {:?}", if there { "there" } else { "GONE" }, t.iter().map(|(k, v)| (k.as_str(), String::from_utf8_lossy(v).into_owned())).collect::<Vec<_>>());
        if !there { bad.push((way, replaced_by, then)); }
        stops(&[&a, &b]);
    } } }
    assert!(bad.is_empty(), "the renamed file is gone: {bad:?}");
}

/// Android and Windows take `NÄIVE 4.md` and `näive 4.md` for the same file. Somebody writes into it under the other spelling, and what
/// they write is as long as what was there: that has to arrive like any other change.
#[test]
fn m2_written_under_other_capitals() {
    let r = place("m2");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    if { fs::write(r.0.join("X"), b"").unwrap(); !r.0.join("x").exists() } { println!("here these are two files"); return; }
    // up to Android 10 the shared storage does so only with plain English letters: there these two are two files, and the second one is named
    let two = { fs::write(r.0.join("\u{c4}"), b"").unwrap(); !r.0.join("\u{e4}").exists() };
    let _c = cable(&a, &b, 0);
    put(&a, "Studies/one/N\u{c4}IVE 4.md", b"first");
    put(&a, "Studies/one/BREAD.md", b"first");
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 30);
    for (i, (d, o)) in [(&a, &b), (&b, &a), (&a, &b), (&b, &a)].into_iter().enumerate() {
        for (as_, is) in [("Studies/one/n\u{e4}ive 4.md", "Studies/one/N\u{c4}IVE 4.md"), ("Studies/one/bread.md", "Studies/one/BREAD.md")] {
            if two && !as_.is_ascii() { continue; }
            let t = if i < 2 { format!("turn{i}") } else { format!("now it is longer {i}") };
            put(d, as_, t.as_bytes());
            println!("{} writes {as_}: there after {:?}", d.name, until("the change", 20, || fs::read(o.at.join(is)).is_ok_and(|x| x == t.as_bytes())));
        }
    }
    calm(&[&a, &b], &f, 20);
    assert_eq!(tree(&a.at).len(), 2);
    if two {
        put(&b, "Studies/one/n\u{e4}ive 4.md", b"another one");
        until("it is named", 20, || st(&b, &f).stuck.iter().any(|s| s.path == "Studies/one/n\u{e4}ive 4.md" && s.why == Reason::Capitals));
        assert!(fs::read(a.at.join("Studies/one/N\u{c4}IVE 4.md")).is_ok_and(|x| x == b"first") && tree(&a.at).len() == 2);
        return stops(&[&a, &b]);
    }
    // and while the app is not running
    b.hub.stop();
    put(&b, "Studies/one/n\u{e4}ive 4.md", b"turnX");
    let b = dev(&r.0, 2, "Phone");
    let _c = cable(&a, &b, 0);
    println!("written while the app was closed: there after {:?}", until("the change", 20, || fs::read(a.at.join("Studies/one/N\u{c4}IVE 4.md")).is_ok_and(|x| x == b"turnX")));
    calm(&[&a, &b], &f, 20);
}

/// On one device only the capitals of a name are changed, and something is written into the file as well. Android 10 refuses such a rename,
/// because the new name is there already: it is the same file. That stood still for ever, and the phone said that all was done.
#[test]
fn m3_only_the_capitals() {
    let r = place("m3");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    let _c = cable(&a, &b, 0);
    for n in ["Studies/river 4.md", "Studies/n\u{e4}ive.md", "Songs/one.md", "Songs/\u{fc}ber.md"] { put(&a, n, n.as_bytes()); }
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 30);
    let names = |d: &Dev| { let mut v = vec![]; for s in ["Studies", "Songs"] { for e in fs::read_dir(d.at.join(s)).unwrap().flatten() { v.push(format!("{s}/{}", e.file_name().to_string_lossy())); } } v.sort(); v };
    for (d, o, turn, new) in [(&a, &b, 1, ["Studies/RIVER 4.md", "Studies/N\u{c4}IVE.md", "Songs/One.md", "Songs/\u{dc}ber.md"]), (&b, &a, 2, ["Studies/River 4.md", "Studies/N\u{e4}ive.md", "Songs/ONE.md", "Songs/\u{dc}BER.md"]), (&a, &b, 3, ["Studies/river 4.md", "Studies/n\u{e4}ive.md", "Songs/one.md", "Songs/\u{fc}ber.md"])] {
        let old = names(d);
        for n in new {
            let was = old.iter().find(|x| x.to_lowercase() == n.to_lowercase()).unwrap();
            let t = d.at.join("Studies/for a moment");
            fs::rename(d.at.join(was), &t).unwrap(); // in two steps, as some systems do nothing otherwise
            fs::rename(&t, d.at.join(n)).unwrap();
            if n.starts_with("Studies") { fs::write(d.at.join(n), format!("{n} in turn {turn}")).unwrap(); }
        }
        println!("{} changes capitals: there after {:?}", d.name, until("the names", 30, || names(o) == names(d) && tree(&o.at) == tree(&d.at)));
        assert_eq!(names(d).len(), 4);
    }
    calm(&[&a, &b], &f, 20);
    assert_eq!(tree(&a.at).len(), 4);
}

/// While a folder is paused, a person can rename it, or a folder above it, also on Windows. What is known can still be looked at, and it goes
/// on at the new place as if nothing had been.
#[test]
fn m4_paused_can_be_moved() {
    let r = place("m4");
    let (mut a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    let _c = cable(&a, &b, 0);
    let (top, new) = (r.0.join("Above"), r.0.join("Above, renamed"));
    let at = top.join("Art");
    a.at = at.clone();
    fs::create_dir_all(at.join("Studies")).unwrap();
    for i in 0..5 { fs::write(at.join(format!("Studies/{i}.md")), format!("text {i}")).unwrap(); }
    let f = a.hub.add(&at, "Art", Mode::Same, &[2]).unwrap();
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 30);
    fs::remove_file(b.at.join("Studies/4.md")).unwrap();
    until("the deletion", 20, || !at.join("Studies/4.md").exists());
    calm(&[&a, &b], &f, 20);
    let go = |x: &std::path::Path, y: &std::path::Path| { let r = fs::rename(x, y); if r.is_ok() { fs::rename(y, x).unwrap(); } r };
    println!("while it runs: the folder {:?}, the one above {:?}", go(&at, &top.join("Art 2")), go(&top, &new));
    a.hub.pause(&f, true).unwrap();
    println!("paused: the one above can be renamed after {:?}", until("letting go", 5, || go(&top, &new).is_ok()));
    go(&at, &top.join("Art 2")).unwrap();
    until("it says so", 5, || a.hub.state(&f).is_some_and(|s| s.now == Now::Paused));
    let s = a.hub.state(&f).unwrap();
    assert!(s.now == Now::Paused && s.files == 4, "{:?} {}", s.now, s.files);
    assert_eq!(a.hub.history(&f, "Studies/4.md", None, 9).len(), 1);
    assert!(!a.hub.diary(&f, None, 9).is_empty());
    // the other one works on meanwhile, and a person here as well
    put(&b, "Studies/1.md", b"from the phone meanwhile");
    fs::rename(&top, &new).unwrap();
    fs::write(new.join("Art/Studies/2.md"), b"at the new place").unwrap();
    ms(500);
    a.hub.pause(&f, false).unwrap();
    until("it is said to be gone", 20, || a.hub.state(&f).is_some_and(|s| s.now == Now::NotFound));
    assert_eq!(tree(&b.at).len(), 4);
    a.hub.pause(&f, true).unwrap();
    a.hub.moved(&f, &new.join("Art")).unwrap();
    a.hub.pause(&f, false).unwrap();
    println!("found again: the same after {:?}", until("both the same", 30, || tree(&new.join("Art")) == tree(&b.at) && fs::read(b.at.join("Studies/2.md")).is_ok_and(|x| x == b"at the new place") && fs::read(new.join("Art/Studies/1.md")).is_ok_and(|x| x == b"from the phone meanwhile")));
    assert_eq!(tree(&b.at).len(), 4);
    // pause and go on without a move
    for i in 0..5 { a.hub.pause(&f, true).unwrap(); fs::write(new.join("Art/Studies/3.md"), format!("again {i}")).unwrap(); a.hub.pause(&f, false).unwrap(); until("the change", 20, || fs::read(b.at.join("Studies/3.md")).is_ok_and(|x| x == format!("again {i}").as_bytes())); }
    until("at rest", 30, || [&a, &b].iter().all(|d| d.hub.state(&f).is_some_and(|s| s.now == Now::Same && s.doubles.is_empty())));
}

/// A file is deleted, and one with the same name in other capitals is made: at once, after everybody knows of the deletion, and while the
/// deletion is still asked about. The name is the new one everywhere.
#[test]
fn m5_made_again_in_other_capitals() {
    let r = place("m5");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    let _c = cable(&a, &b, 0);
    for n in ["one.md", "two.md", "three.md", "four.md"] { put(&a, &format!("Studies/{n}"), n.as_bytes()); }
    for i in 0..30 { put(&a, &format!("Many/{i}.md"), format!("many {i}").as_bytes()); }
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 30);
    let names = |d: &Dev| { let mut v: Vec<String> = fs::read_dir(d.at.join("Studies")).unwrap().flatten().map(|e| e.file_name().to_string_lossy().to_string()).collect(); v.sort(); v };
    fs::remove_file(b.at.join("Studies/one.md")).unwrap();
    put(&b, "Studies/ONE.md", b"made again at once");
    fs::remove_file(b.at.join("Studies/two.md")).unwrap();
    until("the deletion", 20, || !a.at.join("Studies/two.md").exists());
    ms(300);
    put(&b, "Studies/TWO.md", b"made again later");
    // so many that it is asked about
    fs::remove_file(b.at.join("Studies/three.md")).unwrap();
    for i in 0..30 { fs::remove_file(b.at.join(format!("Many/{i}.md"))).unwrap(); }
    until("the question", 60, || matches!(b.hub.state(&f).unwrap().now, Now::Vanished(_)));
    put(&b, "Studies/THREE.md", b"made again while it is asked about");
    ms(1500);
    println!("asked: {:?}, there {:?}, here {:?}", b.hub.state(&f).unwrap().now, names(&a), names(&b));
    let v = b.hub.state(&f).unwrap().vanished[0].clone();
    assert!(b.hub.allow(&f, &v, true));
    println!("the same after {:?}", until("the same names", 40, || { let (x, y) = (names(&a), names(&b)); if x != y { ms(100); } x == y && tree(&a.at) == tree(&b.at) }));
    calm(&[&a, &b], &f, 30);
    assert_eq!(names(&a), ["ONE.md", "THREE.md", "TWO.md", "four.md"]);
}

/// A program that keeps files of its own wants to know which of them went because somebody deleted them elsewhere. The history here says it,
/// also after a start, and a new name is told apart from that, also if only its capitals differ.
#[test]
fn m6_what_was_taken_away_here() {
    let r = place("m6");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for n in ["Clips/gone.mp4", "Clips/old name.mp4", "Clips/river.mp4", "Clips/own.mp4", "stays.md"] { put(&a, n, n.as_bytes()); }
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 30);
    std::thread::sleep(Duration::from_secs(3));
    fs::remove_file(a.at.join("Clips/gone.mp4")).unwrap();
    fs::rename(a.at.join("Clips/old name.mp4"), a.at.join("Clips/new name.mp4")).unwrap();
    // in two steps, because some systems do nothing if only the capitals differ
    fs::rename(a.at.join("Clips/river.mp4"), a.at.join("river.tmp~")).unwrap();
    fs::rename(a.at.join("river.tmp~"), a.at.join("Clips/RIVER.mp4")).unwrap();
    until("all of it there", 60, || { let t = tree(&b.at); !t.contains_key("Clips/gone.mp4") && t.contains_key("Clips/new name.mp4") && t.contains_key("Clips/RIVER.mp4") });
    calm(&[&a, &b], &f, 30);
    fs::remove_file(b.at.join("Clips/own.mp4")).unwrap(); // by the person here: not taken away by this program
    until("told", 30, || !a.at.join("Clips/own.mp4").exists());
    calm(&[&a, &b], &f, 30);
    let says = |d: &Dev| {
        let taken: Vec<(String, u64)> = d.hub.history(&f, "", None, 99).into_iter().filter(|o| o.past.why == Why::Deleted).map(|o| (o.past.path, o.past.stat.size)).collect();
        let mut new: Vec<(String, String)> = d.hub.diary(&f, None, 99).iter().flat_map(|h| d.hub.happened(&f, h.n, None, 99).unwrap()).filter_map(|x| x.was.map(|w| (w, x.path))).collect();
        new.sort();
        (taken, new)
    };
    let want = (vec![("Clips/gone.mp4".to_string(), 14)], vec![("Clips/old name.mp4".to_string(), "Clips/new name.mp4".to_string()), ("Clips/river.mp4".into(), "Clips/RIVER.mp4".into())]);
    println!("{:?}", says(&b));
    assert_eq!(says(&b), want);
    b.hub.stop();
    drop(b);
    let b = dev(&r.0, 2, "Phone");
    until("open again", 30, || says(&b) == want);
    stops(&[&a, &b]);
}

/// Somebody moves many files into another folder, one after the other, as every file manager does. That is no deletion: nobody is asked, and
/// on the other device they move too instead of coming anew.
#[test]
fn m7_many_are_moved_one_by_one() {
    let r = place("m7");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    for i in 0..120u64 { put(&a, &format!("Clips/{i}.mp4"), &stuff(i, 2000)); }
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    std::thread::sleep(Duration::from_secs(3));
    fs::create_dir_all(a.at.join("Best")).unwrap();
    for i in 0..120 { fs::rename(a.at.join(format!("Clips/{i}.mp4")), a.at.join(format!("Best/{i}.mp4"))).unwrap(); ms(25); }
    let t = Instant::now();
    let mut asked = 0;
    while t.elapsed() < Duration::from_secs(60) {
        asked = asked.max(st(&a, &f).vanished.iter().chain(&st(&b, &f).vanished).map(|v| v.files).max().unwrap_or(0));
        if asked > 0 || tree(&b.at).keys().filter(|k| k.starts_with("Best/")).count() == 120 && st(&a, &f).now == Now::Same && st(&b, &f).now == Now::Same { break; }
        ms(50);
    }
    let sum = |d: &Dev| d.hub.diary(&f, None, 99).iter().fold((0, 0, 0, 0), |s, h| (s.0 + h.made, s.1 + h.changed, s.2 + h.renamed, s.3 + h.deleted));
    println!("asked about {asked}; made, changed, renamed, deleted: here {:?}, there {:?}; taken away there {}", sum(&a), sum(&b), b.hub.history(&f, "", None, 999).len());
    let got = (asked, sum(&a), sum(&b));
    stops(&[&a, &b]);
    assert_eq!(got, (0, (0, 0, 120, 0), (0, 0, 120, 0)));
}

/// Notes get new names at any moment, while others are being saved, as a program does that corrects the links to them. Each is still the same
/// note: nothing counts as deleted, and nothing of it goes to history on the other device.
#[test]
fn m8_renamed_while_others_are_saved() {
    let r = place("m8");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    for i in 0..40 { put(&a, &format!("Notes/n{i}.md"), format!("note {i}, and what is in it").as_bytes()); }
    for i in 0..3 { put(&a, &format!("links {i}.md"), b"links"); }
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    std::thread::sleep(Duration::from_secs(3));
    let (mut dice, mut names) = (0x2545_f491_4f6c_dd1du64, (0..40).map(|i| format!("Notes/n{i}.md")).collect::<Vec<_>>());
    let mut throw = |n: u64| { dice ^= dice << 13; dice ^= dice >> 7; dice ^= dice << 17; dice % n };
    for turn in 0..get("TURNS", 150) {
        let i = throw(40) as usize;
        let to = format!("{}/n{i} {turn}.md", if throw(2) == 0 { "Notes" } else { "Other" });
        fs::create_dir_all(a.at.join("Other")).unwrap();
        fs::rename(a.at.join(&names[i]), a.at.join(&to)).unwrap();
        names[i] = to;
        if throw(3) == 0 { put(&a, &format!("links {}.md", throw(3)), format!("links, corrected {turn}").as_bytes()); }
        ms(throw(120));
    }
    until("the same", 90, || tree(&a.at) == tree(&b.at));
    calm(&[&a, &b], &f, 60);
    let taken = b.hub.history(&f, "", None, 9999).into_iter().filter(|o| o.past.why == Why::Deleted).count();
    let gone = |d: &Dev| d.hub.diary(&f, None, 999).iter().map(|h| h.deleted).sum::<usize>();
    let got = (taken, gone(&a), gone(&b));
    println!("taken away on the other device {}, deleted in the list here {}, there {}", got.0, got.1, got.2);
    assert_eq!(tree(&a.at).len(), 43);
    stops(&[&a, &b]);
    assert_eq!(got, (0, 0, 0));
}

/// A program saves its files again and again, sometimes twice within a moment. It never hears that a file is in use: this program may look at
/// everything, but it must not be in the way.
#[test]
fn m9_never_in_the_way() {
    let r = place("m9");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..5 { put(&a, &format!("Notes/{i}.md"), b"first"); }
    // the same outside of the folder, where nobody but the system looks
    fs::create_dir_all(r.0.join("beside/Notes")).unwrap();
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    let (mut dice, mut in_use) = (0x9e37_79b9_7f4a_7c15u64, [vec![], vec![]]);
    let mut throw = |n: u64| { dice ^= dice << 13; dice ^= dice >> 7; dice ^= dice << 17; dice % n };
    // like a virus scanner: opens what lies there for a moment, again and again, and is in nobody's way
    let (stop, at) = (std::sync::Arc::new(std::sync::atomic::AtomicBool::new(get("SCAN", 1) == 0)), a.at.clone());
    let done = stop.clone();
    let scanner = std::thread::spawn(move || while !done.load(std::sync::atomic::Ordering::Relaxed) { for i in 0..5 { let f = fs::File::open(at.join(format!("Notes/{i}.md"))); std::thread::sleep(Duration::from_millis(3)); drop(f); } std::thread::sleep(Duration::from_millis(10)); });
    for turn in 0..get("TURNS", 2000) {
        let (n, t) = (throw(5), throw(40));
        for (at, bad) in [a.at.clone(), r.0.join("beside")].iter().zip(&mut in_use) {
            if let Err(e) = fs::write(at.join(format!("Notes/{n}.md")), format!("turn {turn} of {n}")) { bad.push((turn, e.raw_os_error())); }
        }
        std::thread::sleep(Duration::from_millis(t));
    }
    println!("saved {} times; in use: {} in the folder, {} beside it {:?}", get("TURNS", 2000), in_use[0].len(), in_use[1].len(), in_use[0].iter().take(5).collect::<Vec<_>>());
    stop.store(true, std::sync::atomic::Ordering::Relaxed);
    scanner.join().unwrap();
    calm(&[&a, &b], &f, 60);
    stops(&[&a, &b]);
    // if somebody goes on reading it for long, the old way is left: next to never, but not never
    assert!(in_use[0].len() as u64 * 1000 <= get("TURNS", 2000), "a program could not save: {:?}", in_use[0]);
}

/// What a program still has open for writing is not sent half done, however long it takes (Windows; elsewhere nobody can tell).
#[cfg(windows)]
#[test]
fn m10_half_written_waits() {
    use std::io::Write;
    let r = place("m10");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    put(&a, "one.md", b"one");
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    let mut w = fs::File::create(a.at.join("film.mp4")).unwrap();
    w.write_all(&stuff(7, 300_000)).unwrap();
    // the date is an old one, as when a file is copied: only that it is open tells that more will follow
    w.set_modified(std::time::SystemTime::now() - Duration::from_secs(86400)).unwrap();
    let t = Instant::now();
    while t.elapsed() < Duration::from_secs(6) { assert!(!b.at.join("film.mp4").exists(), "half a film arrived after {:?}", t.elapsed()); std::thread::sleep(Duration::from_millis(20)); }
    w.write_all(&stuff(8, 300_000)).unwrap();
    drop(w);
    until("the whole film", 60, || fs::read(b.at.join("film.mp4")).is_ok_and(|x| x.len() == 600_000));
    calm(&[&a, &b], &f, 60);
    stops(&[&a, &b]);
}
/// How long the first look at many small files takes, and how often a program that saves at the pace of a person is refused.
#[test]
#[ignore]
fn m11_pace() {
    let r = place("m11");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..get("FILES", 5000) { put(&a, &format!("Notes/{}/{i}.md", i % 50), format!("note {i}").as_bytes()); }
    std::thread::sleep(Duration::from_secs(3));
    let t = Instant::now();
    let f = a.hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    until("all counted", 300, || a.hub.state(&f).is_some_and(|s| s.files as u64 == get("FILES", 5000)));
    println!("first look at {} files: {:?}", get("FILES", 5000), t.elapsed());
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 300);
    let (mut dice, mut bad) = (0x9e37_79b9_7f4a_7c15u64, vec![]);
    for turn in 0..get("TURNS", 300) {
        dice ^= dice << 13; dice ^= dice >> 7; dice ^= dice << 17;
        if let Err(e) = fs::write(a.at.join("Notes/0/0.md"), format!("turn {turn}")) { bad.push((turn, e.raw_os_error())); }
        std::thread::sleep(Duration::from_millis(get("PAUSE", 300) + dice % get("PAUSE", 300).max(1)));
    }
    println!("saved {} times, {} ms apart or more; in use: {} {:?}", get("TURNS", 300), get("PAUSE", 300), bad.len(), bad.iter().take(5).collect::<Vec<_>>());
    stops(&[&a, &b]);
}
