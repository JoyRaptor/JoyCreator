//! The fifth independent review, second part.
use super::*;
use super::review5::{alone, jpg, list, locked, ms, pair};
use super::review2::question;

fn is(d: &Dev, p: &str, x: &[u8]) -> bool { fs::read(d.at.join(p)).is_ok_and(|y| y == x) }
fn texts(d: &Dev) -> Vec<(String, String)> { tree(&d.at).iter().map(|x| (x.0.clone(), String::from_utf8_lossy(&x.1[..x.1.len().min(60)]).to_string())).collect() }

/// One note that was always encrypted is written in for two minutes; the program saves it every two seconds. It is one file, and it was odd
/// from the beginning.
#[test]
fn w1_one_odd_file_saved_often() {
    let (_r, a, b, f, _c) = pair("w1", &[("secret.md", &locked(1)), ("x.md", b"x"), ("y.md", b"y")]);
    let mut at = None;
    for i in 0..70 {
        while fs::write(a.at.join("secret.md"), locked(100 + i)).is_err() { ms(5); }
        ms(700);
        if !st(&a, &f).vanished.is_empty() { at = Some(i); break; }
    }
    println!("asked after {at:?} times: {:?}", st(&a, &f).vanished);
    ms(1000);
    println!("on the phone the newest one lies: {}", is(&b, "secret.md", &fs::read(a.at.join("secret.md")).unwrap()));
    stops(&[&a, &b]);
    assert_eq!(at, None, "a question about one file");
}

/// "It was meant", and then the app is started again.
#[test]
fn w2_meant_and_started_again() {
    let r = place("w2");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..160 { put(&a, &format!("d/{i}.md"), format!("note {i}").as_bytes()); }
    let f = rested(&a).hub.add(&a.at, "Notes", Mode::Same, &[2]).unwrap();
    let c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    ms(700);
    for i in 0..60 { put(&a, &format!("d/{i}.md"), &locked(i)); }
    let v = question(&a, &f, 60);
    assert!(a.hub.allow(&f, &v, true));
    until("they go over", 30, || (0..60).all(|i| is(&b, &format!("d/{i}.md"), &locked(i))));
    calm(&[&a, &b], &f, 20);
    c.cut.store(true, Relaxed);
    a.hub.stop();
    drop(a);
    let a = dev(&r.0, 1, "Laptop");
    let _c = cable(&a, &b, 0);
    calm(&[&a, &b], &f, 30);
    for i in 0..60 { put(&a, &format!("d/{i}.md"), &locked(1000 + i)); }
    let t = Instant::now();
    while t.elapsed() < Duration::from_secs(12) && st(&a, &f).vanished.is_empty() && !(0..60).all(|i| is(&b, &format!("d/{i}.md"), &locked(1000 + i))) { ms(50); }
    let asked = st(&a, &f).vanished.first().map(|v| (v.files, v.damaged));
    println!("asked again: {asked:?}");
    stops(&[&a, &b]);
    assert_eq!(asked, None, "asked again about files that a person called right");
}

/// Put back while the only device with the old contents is away. The app is started again, and then the other one comes.
#[test]
fn w3_put_back_and_started_again() {
    let (r, a, b, f, c) = pair("w3", &[("one.md", b"1"), ("two.md", b"2")]);
    put(&a, "one.md", b"changed");
    calm(&[&a, &b], &f, 20);
    c.cut.store(true, Relaxed);
    alone(&a, &f);
    let n = a.hub.diary(&f, None, 1)[0].n;
    let p = a.hub.put_back(&f, n, None).unwrap();
    println!("{p:?}");
    assert_eq!((p.back, p.coming), (1, 1));
    ms(800);
    a.hub.stop();
    drop(a);
    // so that it is a sitting of its own
    ms(125_000);
    let a = dev(&r.0, 1, "Laptop");
    let _c = cable(&a, &b, 0);
    until("the old one", 20, || is(&a, "one.md", b"1") && is(&b, "one.md", b"1"));
    calm(&[&a, &b], &f, 20);
    println!("the list on the laptop:\n{}", list(&a, &f));
    let first = a.hub.diary(&f, None, 9).into_iter().find(|h| h.n == n).unwrap();
    stops(&[&a, &b]);
    assert_eq!((first.undone, first.since), (1, 0), "what was put back counts as changed since in another way");
}

/// Something is put back while a program has the file open, and then the program saves.
#[cfg(windows)]
#[test]
fn w4_put_back_while_it_is_open() {
    use std::io::Write;
    let (_r, a, b, f, _c) = pair("w4", &[("one.md", b"1"), ("two.md", b"2")]);
    put(&a, "one.md", b"changed");
    calm(&[&a, &b], &f, 20);
    let n = b.hub.diary(&f, None, 1)[0].n;
    let mut h = fs::File::options().write(true).open(b.at.join("one.md")).unwrap();
    println!("{:?}", b.hub.put_back(&f, n, None));
    until("the laptop has the old one", 20, || is(&a, "one.md", b"1"));
    ms(1500);
    h.write_all(b"changed, and a long new thought").unwrap();
    drop(h);
    ms(500);
    calm(&[&a, &b], &f, 30);
    println!("{:?}\n{}", texts(&b), list(&b, &f));
    let t = tree(&a.at);
    stops(&[&a, &b]);
    assert!(t.values().any(|x| x == b"changed, and a long new thought"), "what the program saved is gone");
}

/// Two devices, apart, put back the same entry; one of them undoes that again. And the other way round.
#[test]
fn w5_both_put_back() {
    let (_r, a, b, f, c) = pair("w5", &[("one.md", b"1"), ("two.md", b"2"), ("gone.md", b"gone"), ("old name.md", b"name")]);
    put(&a, "one.md", b"changed");
    put(&a, "new.md", b"new");
    fs::remove_file(a.at.join("gone.md")).unwrap();
    fs::rename(a.at.join("old name.md"), a.at.join("new name.md")).unwrap();
    calm(&[&a, &b], &f, 20);
    let changed = tree(&a.at);
    c.cut.store(true, Relaxed);
    alone(&a, &f);
    alone(&b, &f);
    // the laptop has no old contents of its own changes, so these can only come later
    for d in [&a, &b] { let n = d.hub.diary(&f, None, 1)[0].n; println!("{} {:?}", d.name, d.hub.put_back(&f, n, None)); }
    ms(1200);
    let undo = b.hub.diary(&f, None, 9).into_iter().find(|h| h.undoes != 0).unwrap().n;
    println!("and the phone undoes it: {:?}", b.hub.put_back(&f, undo, None));
    for i in 0..5 { ms(1200); println!("{i}: {:?} {:?}\n{}", st(&b, &f).now, texts(&b), list(&b, &f)); if tree(&b.at) == changed { break; } }
    assert!(tree(&b.at) == changed, "{:?}", texts(&b));
    let _c = cable(&a, &b, 0);
    calm(&[&a, &b], &f, 30);
    println!("{:?}\nlaptop:\n{}phone:\n{}", texts(&a), list(&a, &f), list(&b, &f));
    stops(&[&a, &b]);
}

/// The old contents are only on a device that never comes back, and the person takes it out of the folder.
#[test]
fn w6_only_on_a_device_that_is_gone() {
    let (_r, a, b, f, c) = pair("w6", &[("one.md", b"1"), ("two.md", b"2"), ("gone.md", b"gone")]);
    put(&a, "one.md", b"changed");
    fs::remove_file(a.at.join("gone.md")).unwrap();
    calm(&[&a, &b], &f, 20);
    c.cut.store(true, Relaxed);
    alone(&a, &f);
    b.hub.stop();
    let n = a.hub.diary(&f, None, 1)[0].n;
    println!("{:?}", a.hub.put_back(&f, n, None));
    ms(1000);
    println!("waiting: {:?} {:?}\n{}", st(&a, &f).now, texts(&a), list(&a, &f));
    a.hub.drop_device(2).unwrap();
    ms(15_000);
    println!("without that device: {:?} lost {:?} {:?}\n{}", st(&a, &f).now, st(&a, &f).lost, texts(&a), list(&a, &f));
    let lost: std::collections::BTreeSet<String> = st(&a, &f).lost.into_iter().collect();
    assert_eq!(lost.iter().map(|x| x.as_str()).collect::<Vec<_>>(), ["gone.md", "one.md"], "it is not said that these can never come back");
    put(&a, "one.md", b"changed, and written on");
    ms(1500);
    println!("written on: {:?} {:?}\n{}", st(&a, &f).now, texts(&a), list(&a, &f));
    assert_eq!(st(&a, &f).lost, ["gone.md"], "that one is a new file by now");
    let t = tree(&a.at);
    stops(&[&a]);
    assert!(t.get("one.md").is_some_and(|x| x == b"changed, and written on"));
    assert_eq!(t.len(), 2);
}

/// A safe copy: what was deleted or changed here is put back here, and only the copy has the old contents.
#[test]
fn w7_with_a_safe_copy() {
    let r = place("w7");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    for i in 0..10 { put(&a, &format!("DCIM/{i}.jpg"), &jpg(i)); }
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Give, &[2]).unwrap();
    let _l = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    until("the copy", 20, || tree(&b.at).len() == 10);
    ms(1500);
    let before = tree(&a.at);
    fs::remove_file(a.at.join("DCIM/3.jpg")).unwrap();
    put(&a, "DCIM/4.jpg", &jpg(1004));
    fs::rename(a.at.join("DCIM/5.jpg"), a.at.join("DCIM/five.jpg")).unwrap();
    put(&a, "DCIM/new.jpg", &jpg(77));
    until("over there", 20, || is(&b, "DCIM/4.jpg", &jpg(1004)) && b.at.join("DCIM/five.jpg").exists() && b.at.join("DCIM/new.jpg").exists());
    ms(1000);
    println!("phone:\n{}laptop:\n{}", list(&a, &f), list(&b, &f));
    let n = a.hub.diary(&f, None, 1)[0].n;
    println!("the copy puts back: {:?}", b.hub.put_back(&f, b.hub.diary(&f, None, 1)[0].n, None));
    println!("{:?}", a.hub.put_back(&f, n, None));
    until("as before", 20, || tree(&a.at) == before);
    ms(2500);
    println!("phone {:?}\nlaptop {:?}\nphone:\n{}laptop:\n{}", tree(&a.at).keys(), tree(&b.at).keys(), list(&a, &f), list(&b, &f));
    let t = tree(&b.at);
    stops(&[&a, &b]);
    assert!(before.iter().all(|x| t.get(x.0) == Some(x.1)), "the copy does not have it under its name");
}

/// 60 pictures are ruined, and the question is open. On the phone four of these pictures are changed, or put back to how they were. Nothing
/// ruined may come to the phone before the answer.
fn while_asked(name: &str, back: bool) {
    let r = place(name);
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..100 { put(&a, &format!("P/{i}.jpg"), &jpg(i)); }
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    ms(700);
    for i in 0..4 { put(&a, &format!("P/{i}.jpg"), &jpg(500 + i)); }
    calm(&[&a, &b], &f, 20);
    for i in 0..60 { put(&a, &format!("P/{i}.jpg"), &locked(i)); }
    question(&b, &f, 60);
    if back { println!("{:?}", b.hub.put_back(&f, b.hub.diary(&f, None, 1)[0].n, None)); } else { for i in 0..4 { put(&b, &format!("P/{i}.jpg"), &jpg(700 + i)); } }
    ms(2000);
    a.hub.look(&f);
    ms(4000);
    let came: Vec<String> = tree(&b.at).iter().filter(|x| (0..60).any(|i| **x.1 == locked(i))).map(|x| x.0.clone()).collect();
    println!("ruined ones on the phone before any answer: {came:?}\nasked: {:?}", st(&b, &f).vanished.first().map(|v| (v.files, v.damaged)));
    if let Some(v) = st(&b, &f).vanished.first() { b.hub.allow(&f, v, false); }
    calm(&[&a, &b], &f, 40);
    println!("after \"put them back\": {:?}", tree(&b.at).iter().filter(|x| (0..60).any(|i| **x.1 == locked(i))).map(|x| x.0.clone()).collect::<Vec<_>>());
    stops(&[&a, &b]);
    assert!(came.is_empty(), "ruined ones went over although a person is still asked");
}
#[test]
fn w8_changed_elsewhere_while_asked() { while_asked("w8", false); }
#[test]
fn w8b_put_back_while_asked() { while_asked("w8b", true); }

/// The laptop puts back its own changes, and at the same moment the phone writes in the same files.
#[test]
fn w9_put_back_and_written() {
    let (_r, a, b, f, c) = pair("w9", &[("one.md", b"1"), ("two.md", b"2"), ("gone.md", b"gone")]);
    put(&a, "one.md", b"changed");
    put(&a, "new.md", b"new");
    fs::remove_file(a.at.join("gone.md")).unwrap();
    calm(&[&a, &b], &f, 20);
    c.cut.store(true, Relaxed);
    alone(&a, &f);
    alone(&b, &f);
    println!("{:?}", b.hub.put_back(&f, b.hub.diary(&f, None, 1)[0].n, None));
    put(&a, "one.md", b"changed again");
    put(&a, "new.md", b"new, and more");
    put(&a, "gone.md", b"a new one of that name");
    ms(1200);
    let _c = cable(&a, &b, 0);
    calm(&[&a, &b], &f, 30);
    println!("{:?}\nlaptop:\n{}phone:\n{}", texts(&a), list(&a, &f), list(&b, &f));
    let t = tree(&a.at);
    stops(&[&a, &b]);
    for x in [&b"changed again"[..], b"new, and more", b"a new one of that name", b"1", b"gone"] { assert!(t.values().any(|y| y == x), "{:?} is lost", String::from_utf8_lossy(x)); }
}

/// 12,000 files in a folder that gets another name: how long does the list keep everything else waiting?
#[test]
#[ignore]
fn w10_many() {
    let r = place("w10");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    let n = get("N", 12_000) as usize;
    for i in 0..n { put(&a, &format!("Old/{}/{i}.md", i / 200), format!("note {i}").as_bytes()); }
    let f = rested(&a).hub.add(&a.at, "Notes", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    println!("first copy {:?}", calm(&[&a, &b], &f, 900));
    ms(1000);
    fs::rename(a.at.join("Old"), a.at.join("New")).unwrap();
    let t = Instant::now();
    calm(&[&a, &b], &f, 900);
    println!("renamed on both after {:?}", t.elapsed());
    let t = Instant::now();
    let h = b.hub.diary(&f, None, 50);
    println!("the list, {} entries, in {:?}: {:?}", h.len(), t.elapsed(), (h[0].renamed, h[0].made, h[0].deleted, h[0].back));
    let t = Instant::now();
    let p = b.hub.put_back(&f, h[0].n, None);
    println!("put back in {:?}: {:?}", t.elapsed(), p.map(|p| (p.back, p.since)));
    let t = Instant::now();
    calm(&[&a, &b], &f, 900);
    println!("on both after {:?}", t.elapsed());
    println!("{}", list(&b, &f));
    stops(&[&a, &b]);
}
