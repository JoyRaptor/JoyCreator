//! A program ruins many files at once, or a disk does: nothing is missing, every file still has its name, and yet a person is asked
//! before any of it goes to the other devices.
use super::*;
use super::review2::{every_name, question};

fn ms(n: u64) { std::thread::sleep(Duration::from_millis(n)); }
fn note(i: usize) -> Vec<u8> { format!("# Note {i}\n\nWritten by a person, {}.\n", "word ".repeat(i % 40)).into_bytes() }
fn name(i: usize) -> String { match i % 4 { 0 => format!("Notes/{i}.md"), 1 => format!("Notes/Old/{i}.txt"), 2 => format!("Pictures/{i}.jpg"), _ => format!("Paint/{i}.psd") } }
fn good(i: usize) -> Vec<u8> { let mut b = match i % 4 { 0 | 1 => return note(i), 2 => b"\xff\xd8\xff\xe1".to_vec(), _ => b"8BPS\0\x01".to_vec() }; b.extend(stuff(i as u64, 700 + i)); b }
/// What a program that takes files hostage leaves. (A very short one can look like text by chance, but not this.)
fn bad(i: usize) -> Vec<u8> { let mut b = vec![0, 1, 2, 3, 4, 5]; b.extend(stuff(90_000 + i as u64, good(i).len() + 16)); b }
fn ruin(d: &Dev, i: usize) { put(d, &name(i), &bad(i)); }
fn two(t: &str, n: usize) -> (Place, Dev, Dev, Fid, Cable) {
    let r = place(t);
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..n { put(&a, &name(i), &good(i)); }
    let f = rested(&a).hub.add(&a.at, "Work", Mode::Same, &[2]).unwrap();
    let c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    ms(500);
    (r, a, b, f, c)
}
fn are_good(d: &Dev, all: impl Iterator<Item = usize>) -> bool { all.into_iter().all(|i| fs::read(d.at.join(name(i))).is_ok_and(|b| b == good(i))) }

/// A whole folder is ruined. The phone keeps the good ones, and one answer brings them all back.
#[test]
fn d1_a_whole_folder() {
    for on_phone in [true, false] {
        let (_r, a, b, f, _c) = two(&format!("d1{on_phone}"), 200);
        for i in 0..160 { ruin(&a, i); }
        put(&a, "Notes/new.md", b"written at the same time");
        let v = question(if on_phone { &b } else { &a }, &f, 160);
        assert_eq!((v.device, v.files, v.damaged), (1, 160, 160));
        // all else goes on, and nothing of the damage
        until("the new note", 15, || b.at.join("Notes/new.md").exists());
        put(&b, "Notes/from phone.md", b"and back");
        until("a note from the phone", 15, || a.at.join("Notes/from phone.md").exists());
        assert!(are_good(&b, 0..200), "something damaged came over");
        let all = every_name(if on_phone { &b } else { &a }, &f, &v, 70);
        assert!(all.len() == 160 && all.iter().all(|g| g.damaged));
        assert!((if on_phone { &b } else { &a }).hub.allow(&f, &v, false));
        until("the good ones are back", 40, || are_good(&a, 0..200));
        calm(&[&a, &b], &f, 30);
        assert!(st(&a, &f).vanished.is_empty() && st(&b, &f).vanished.is_empty() && are_good(&b, 0..200));
        // the damaged ones are in the history of the laptop
        let old = a.hub.history(&f, &name(7), None, 10);
        assert!(old.iter().any(|o| a.hub.old_file(&f, o.n).is_some_and(|p| fs::read(p).is_ok_and(|b| b == bad(7)))), "{old:?}");
        stops(&[&a, &b]);
    }
}

/// It was meant: a program keeps its own things in files that are called like that.
#[test]
fn d2_it_was_meant() {
    let (_r, a, b, f, _c) = two("d2", 100);
    for i in 0..60 { ruin(&a, i); }
    let v = question(&b, &f, 60);
    // some of them were not meant
    let keep: Vec<String> = (0..5).map(name).collect();
    assert!(b.hub.allow_but(&f, &v, &keep));
    until("the changes go over", 30, || (5..60).all(|i| fs::read(b.at.join(name(i))).is_ok_and(|x| x == bad(i))));
    calm(&[&a, &b], &f, 30);
    assert!(are_good(&a, (0..5).chain(60..100)) && are_good(&b, (0..5).chain(60..100)));
    // and once said, it is not asked again
    for i in 5..60 { put(&a, &name(i), &stuff(70_000 + i as u64, 900)); }
    until("the next changes, without a question", 30, || (5..60).all(|i| fs::read(b.at.join(name(i))).is_ok_and(|x| x == stuff(70_000 + i as u64, 900))));
    assert!(st(&a, &f).vanished.is_empty());
    stops(&[&a, &b]);
}

/// The question outlives the app, and is over when a person repairs the files.
#[test]
fn d3_started_again_and_repaired() {
    let (r, a, b, f, c) = two("d3", 100);
    for i in 0..70 { ruin(&a, i); }
    question(&a, &f, 70);
    c.cut.store(true, Relaxed);
    a.hub.stop();
    drop(a);
    let a = dev(&r.0, 1, "Laptop");
    let _c = cable(&a, &b, 0);
    let v = question(&a, &f, 70);
    until("still damaged, not gone", 15, || st(&a, &f).vanished.first().is_some_and(|v| v.damaged == 70));
    assert_eq!(v.files, 70);
    ms(1500);
    assert!(are_good(&b, 0..100), "something damaged came over after the start");
    for i in 0..70 { put(&a, &name(i), &good(i)); }
    until("no question any more", 20, || st(&a, &f).vanished.is_empty() && st(&b, &f).vanished.is_empty());
    calm(&[&a, &b], &f, 30);
    assert!(are_good(&a, 0..100) && are_good(&b, 0..100));
    stops(&[&a, &b]);
}

/// Some are deleted, some ruined, some emptied, and of the ruined ones some are deleted while the question is open.
#[test]
fn d4_some_of_each() {
    let (_r, a, b, f, _c) = two("d4", 160);
    for i in 30..80 { ruin(&a, i); }
    // phones cannot read what was written a moment ago, but see at once what is gone: 30 of 160 alone would be no question
    let gone = || for i in 0..30 { fs::remove_file(a.at.join(name(i))).unwrap(); };
    if !cfg!(unix) { gone(); }
    for i in 80..90 { put(&a, &name(i), b""); }
    for i in 90..100 { ruin(&a, i); }
    if cfg!(unix) { question(&b, &f, 70); gone(); }
    let v = question(&b, &f, 100);
    assert_eq!(v.damaged, 70);
    // long enough that no look at everything is due any more: the short one has to see it
    ms(3000);
    for i in 30..40 { fs::remove_file(a.at.join(name(i))).unwrap(); }
    until("ten of them are gone now", 20, || st(&b, &f).vanished.first().is_some_and(|v| (v.files, v.damaged) == (100, 60)));
    let v = question(&b, &f, 100);
    assert!(are_good(&b, 0..160));
    assert!(b.hub.allow(&f, &v, false));
    until("all are back", 40, || are_good(&a, 0..160));
    calm(&[&a, &b], &f, 30);
    stops(&[&a, &b]);
}

/// They got another ending as well, as such programs like to do.
#[test]
fn d5_locked() {
    let (_r, a, b, f, _c) = two("d5", 120);
    for i in 0..60 {
        ruin(&a, i);
        fs::rename(a.at.join(name(i)), a.at.join(format!("{}.locked", name(i)))).unwrap();
    }
    let v = question(&b, &f, 60);
    assert!(are_good(&b, 0..120));
    assert!(b.hub.allow(&f, &v, false));
    until("all are back", 40, || are_good(&a, 0..120));
    calm(&[&a, &b], &f, 30);
    assert!(are_good(&b, 0..120));
    stops(&[&a, &b]);
}

/// Few at a time: at most 49 get through, and then the question comes. A few damaged files a day are nobody's business.
#[test]
fn d6_slowly() {
    let (_r, a, b, f, _c) = two("d6", 120);
    for i in 0..10 { ruin(&a, i); }
    until("ten go over like any change", 20, || (0..10).all(|i| fs::read(b.at.join(name(i))).is_ok_and(|x| x != good(i))));
    assert!(st(&a, &f).vanished.is_empty());
    for i in 10..90 { ruin(&a, i); ms(60); }
    until("the question", 20, || st(&b, &f).vanished.first().is_some_and(|v| v.damaged >= 41));
    ms(2500);
    let v = st(&b, &f).vanished[0].clone();
    let through = (0..120).filter(|i| fs::read(b.at.join(name(*i))).is_ok_and(|x| x != good(*i))).count();
    println!("{through} got through, {} are asked about", v.damaged);
    assert!(through < 50 && v.damaged == 90 - through);
    assert!(b.hub.allow(&f, &v, false));
    until("they are back", 40, || are_good(&a, through..120) || st(&a, &f).vanished.is_empty());
    calm(&[&a, &b], &f, 30);
    assert_eq!((0..120).filter(|i| fs::read(a.at.join(name(*i))).is_ok_and(|x| x != good(*i))).count(), through);
    stops(&[&a, &b]);
}

/// While the question is open, some of the files are changed on the phone.
#[test]
fn d7_changed_elsewhere() {
    for yes in [false, true] {
        let (_r, a, b, f, _c) = two(&format!("d7{yes}"), 100);
        for i in 0..60 { ruin(&a, i); }
        question(&b, &f, 60);
        for i in 0..4 { put(&b, &name(i), format!("newer, on the phone {i}").as_bytes()); }
        ms(2500);
        let v = st(&b, &f).vanished[0].clone();
        let lies = |d: &Dev, i: usize| tree(&d.at).values().any(|x| *x == bad(i));
        assert!((0..60).all(|i| !lies(&b, i)));
        // no answer: nothing on the laptop is written over
        assert!((0..60).all(|i| lies(&a, i)), "a damaged file was taken away before the answer");
        assert!(b.hub.allow(&f, &v, yes));
        until("the answer is carried out", 30, || st(&b, &f).vanished.is_empty());
        calm(&[&a, &b], &f, 40);
        for d in [&a, &b] {
            let t = tree(&d.at);
            for i in 0..4 { assert!(t.values().any(|x| *x == format!("newer, on the phone {i}").as_bytes()), "what was written on the phone is lost on {}", d.name); }
            assert!((4..60).all(|i| t.get(&name(i)).is_some_and(|x| (*x == good(i)) != yes)), "{yes} on {}", d.name);
        }
        stops(&[&a, &b]);
    }
}

/// On the phone a folder gets the name of a picture that is damaged on the laptop, and there the question is still open. The folder waits,
/// quietly, and all else goes on.
#[test]
fn d8_in_the_way_of_a_folder() {
    let (r, a, b, f, _c) = two("d8", 200);
    for i in 0..60 { ruin(&a, i); }
    let v = question(&a, &f, 60);
    fs::rename(b.at.join("Pictures/2.jpg"), b.at.join("Pictures/two.jpg")).unwrap();
    ms(300);
    put(&b, "Pictures/2.jpg/in.md", b"in a folder of that name");
    put(&b, "Notes/new.md", b"goes on");
    until("the new note", 20, || a.at.join("Notes/new.md").exists());
    ms(3000);
    assert!(fs::read(a.at.join("Pictures/2.jpg")).is_ok_and(|x| x == bad(2)), "it stays until the answer");
    assert_eq!(st(&a, &f).vanished[0].files, 60);
    let lines = || fs::read_dir(r.0.join("Laptop-app")).unwrap().flatten().filter(|e| e.path().extension().is_some_and(|x| x == "log")).map(|e| fs::read_to_string(e.path()).unwrap().lines().count()).sum::<usize>();
    let before = lines();
    ms(5000);
    println!("in five quiet seconds {} lines in the log", lines() - before);
    assert!(lines() - before < 12, "it tries again and again");
    assert!(a.hub.allow(&f, &v, false));
    until("the good ones, and the folder", 40, || are_good(&a, (0..200).filter(|i| *i != 2)) && fs::read(a.at.join("Pictures/two.jpg")).is_ok_and(|x| x == good(2)) && a.at.join("Pictures/2.jpg/in.md").exists());
    calm(&[&a, &b], &f, 30);
    stops(&[&a, &b]);
}
