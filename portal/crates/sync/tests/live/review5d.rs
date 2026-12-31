//! The fifth independent review, fourth part.
use super::*;
use super::review5::{alone, jpg, list, locked, ms, pair};
use super::review2::question;

fn is(d: &Dev, p: &str, x: &[u8]) -> bool { fs::read(d.at.join(p)).is_ok_and(|y| y == x) }
fn texts(d: &Dev) -> Vec<(String, String)> { tree(&d.at).iter().map(|x| (x.0.clone(), String::from_utf8_lossy(&x.1[..x.1.len().min(60)]).to_string())).collect() }
fn photos(name: &str, n: usize) -> (Place, Dev, Dev, Fid, Cable) {
    let r = place(name);
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..n { put(&a, &format!("P/{i}.jpg"), &jpg(i)); }
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2]).unwrap();
    let c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    ms(700);
    (r, a, b, f, c)
}

/// 60 pictures are ruined on the laptop and the question is open. The phone puts back what the laptop changed before, in some of them, and
/// says "put them back". Its pictures have to be good ones then.
#[test]
fn y1_good_after_the_answer() {
    let (_r, a, b, f, _c) = photos("y1", 100);
    for i in 0..30 { put(&a, &format!("P/{i}.jpg"), &jpg(500 + i)); }
    until("changed", 20, || (0..30).all(|i| is(&b, &format!("P/{i}.jpg"), &jpg(500 + i))));
    calm(&[&a, &b], &f, 20);
    for i in 0..60 { put(&a, &format!("P/{i}.jpg"), &locked(i)); }
    question(&b, &f, 60);
    let n = b.hub.diary(&f, None, 1)[0].n;
    println!("{:?}", b.hub.put_back(&f, n, None).map(|p| p.back));
    ms(3000);
    let v = st(&b, &f).vanished;
    println!("asked: {:?}", v.first().map(|v| (v.files, v.damaged)));
    if let Some(v) = v.first() { println!("\"put them back\": {}", b.hub.allow(&f, v, false)); }
    calm(&[&a, &b], &f, 60);
    ms(2000);
    for d in [&a, &b] {
        let t = tree(&d.at);
        println!("{}: under their own name {} of 30 are ruined; {} files; good ones that lie nowhere any more: {}", d.name, (0..30).filter(|i| t[&format!("P/{i}.jpg")] == locked(*i)).count(), t.len(), (0..30).filter(|i| !t.values().any(|x| *x == jpg(*i))).count());
    }
    let bad = (0..30).filter(|i| is(&b, &format!("P/{i}.jpg"), &locked(*i))).count();
    let old: std::collections::BTreeSet<[u8; 32]> = [&a, &b].iter().flat_map(|d| d.hub.history(&f, "", None, 999)).map(|o| o.past.hash).collect();
    println!("of the good ones {} of 30 are in some history", (0..30).filter(|i| old.contains(blake3::hash(&jpg(*i)).as_bytes())).count());
    stops(&[&a, &b]);
    assert_eq!(bad, 0, "ruined pictures lie in the place of good ones on the phone, although nobody ever allowed it");
}

/// The app was closed while a person wrote in a file. The first thing after the start is an undo from the old list.
#[test]
fn y2_put_back_right_after_a_start() {
    for round in 0..4 {
        let (r, a, b, f, c) = pair(&format!("y2-{round}"), &[("one.md", b"1"), ("two.md", b"2")]);
        put(&b, "one.md", b"changed");
        put(&b, "new.md", b"new");
        calm(&[&a, &b], &f, 20);
        c.cut.store(true, Relaxed);
        let n = a.hub.diary(&f, None, 1)[0].n;
        a.hub.stop();
        drop(a);
        put_in(&r.0.join("Laptop"), "one.md", b"written while it was closed");
        put_in(&r.0.join("Laptop"), "new.md", b"new, written on");
        let a = dev(&r.0, 1, "Laptop");
        let p = a.hub.put_back(&f, n, None);
        ms(1500);
        println!("{p:?} {:?}\n{}", texts(&a), list(&a, &f));
        let t = tree(&a.at);
        stops(&[&a, &b]);
        assert!(t["one.md"] == b"written while it was closed" && t["new.md"] == b"new, written on", "{t:?}");
    }
}
fn put_in(at: &Path, p: &str, x: &[u8]) { let p = at.join(p); assert!(p.exists(), "{p:?}"); fs::write(p, x).unwrap(); }

/// While paused.
#[test]
fn y3_paused() {
    let (_r, a, b, f, _c) = pair("y3", &[("one.md", b"1"), ("two.md", b"2")]);
    put(&a, "one.md", b"changed");
    fs::remove_file(a.at.join("two.md")).unwrap();
    calm(&[&a, &b], &f, 20);
    b.hub.pause(&f, true).unwrap();
    ms(500);
    let n = b.hub.diary(&f, None, 1).first().map(|h| h.n);
    println!("the list while paused: {n:?}");
    let t = Instant::now();
    if let Some(n) = n { println!("{:?} after {:?}", b.hub.put_back(&f, n, None), t.elapsed()); }
    ms(1500);
    println!("paused: {:?}", texts(&b));
    b.hub.pause(&f, false).unwrap();
    calm(&[&a, &b], &f, 30);
    println!("{:?}\n{}", texts(&b), list(&b, &f));
    stops(&[&a, &b]);
}

/// A person puts back an entry in which very many files were made: more than half of the folder goes. Nobody has to be asked again, and
/// the other one is not asked either.
#[test]
fn y4_a_large_undo() {
    let (_r, a, b, f, _c) = photos("y4", 40);
    for i in 0..100 { put(&a, &format!("Q/{i}.jpg"), &jpg(1000 + i)); }
    until("came", 30, || (0..100).all(|i| b.at.join(format!("Q/{i}.jpg")).exists()));
    calm(&[&a, &b], &f, 20);
    let h = a.hub.diary(&f, None, 1).remove(0);
    println!("{:?}", a.hub.put_back(&f, h.n, None).map(|p| (p.back, p.since)));
    ms(4000);
    let q = (st(&a, &f).vanished.first().map(|v| v.files), st(&b, &f).vanished.first().map(|v| v.files));
    println!("asked: {q:?}; left {} {}\n{}", tree(&a.at).len(), tree(&b.at).len(), list(&b, &f));
    println!("folder Q: {} {}", a.at.join("Q").exists(), b.at.join("Q").exists());
    println!("laptop:\n{}", list(&a, &f));
    // within one sitting they came and went on the phone: that is nothing. On the laptop the undoing is an entry of its own. And back again
    assert!(b.hub.diary(&f, None, 9).is_empty());
    let h = a.hub.diary(&f, None, 1).remove(0);
    println!("{:?}", a.hub.put_back(&f, h.n, None).map(|p| (p.back, p.since, p.coming)));
    calm(&[&a, &b], &f, 30);
    println!("{} {}", tree(&a.at).len(), tree(&b.at).len());
    let n = tree(&a.at).len();
    stops(&[&a, &b]);
    assert_eq!(n, 140);
}

/// The numbers of the question, while files that it is about are changed elsewhere.
#[test]
fn y12_the_numbers() {
    let (_r, a, b, f, _c) = photos("y12", 100);
    for i in 0..60 { put(&a, &format!("P/{i}.jpg"), &locked(i)); }
    question(&b, &f, 60);
    for i in 0..30 { put(&b, &format!("P/{i}.jpg"), &jpg(900 + i)); }
    ms(5000);
    let q: Vec<_> = [&a, &b].iter().map(|d| st(d, &f).vanished.first().map(|v| (v.files, v.damaged))).collect();
    let came = (0..30).filter(|i| tree(&b.at).values().any(|x| *x == locked(*i))).count();
    println!("{q:?}; {came} of the 30 ruined ones are on the phone now");
    stops(&[&a, &b]);
    // the damaged ones stay on the laptop until somebody has said something, whatever the phone does meanwhile
    assert_eq!(came, 0, "they got past the question");
    for (n, d) in q.into_iter().flatten() { assert!(d <= n, "{d} damaged of {n} files"); }
}

/// Every device has forgotten the old contents. The person is told that they are coming.
#[test]
fn y5_nobody_has_it() {
    let (r, a, b, f, _c) = pair("y5", &[("one.md", b"1"), ("two.md", b"2"), ("gone.md", b"gone")]);
    put(&a, "one.md", b"changed");
    fs::remove_file(a.at.join("gone.md")).unwrap();
    calm(&[&a, &b], &f, 20);
    for d in [&a, &b] { for o in d.hub.history(&f, "", None, 99) { println!("{} has {} {}", d.name, o.past.path, o.n); } }
    a.hub.stop();
    b.hub.stop();
    drop((a, b));
    for d in ["Laptop", "Phone"] { let h = r.0.join(d).join(".joy-portal/out"); println!("{h:?} {}", h.exists()); let _ = fs::remove_dir_all(h); }
    // small contents may have come twice, and then lie here for half a minute more
    for d in ["Laptop", "Phone"] { for x in fs::read_dir(r.0.join(d).join(".joy-portal/in")).unwrap().flatten() { if x.file_name().len() == 64 { fs::remove_file(x.path()).unwrap(); } } }
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    let _c = cable(&a, &b, 0);
    calm(&[&a, &b], &f, 30);
    let n = a.hub.diary(&f, None, 1)[0].n;
    println!("{}", list(&a, &f));
    println!("{:?}", a.hub.put_back(&f, n, None));
    ms(8000);
    println!("{:?} {:?} lost {:?}\n{}", texts(&a), st(&a, &f).now, st(&a, &f).lost, list(&a, &f));
    let t = tree(&a.at);
    calm(&[&a, &b], &f, 40);
    println!("{:?} {:?}", texts(&a), texts(&b));
    stops(&[&a, &b]);
    assert_eq!(t.get("one.md").map(|x| x.as_slice()), Some(&b"changed"[..]));
}

/// 45 pictures are ruined on each of two devices, all different ones, at the same time.
#[test]
fn y6_two_halves() {
    let (_r, a, b, f, _c) = photos("y6", 100);
    for i in 0..45 { put(&a, &format!("P/{i}.jpg"), &locked(i)); put(&b, &format!("P/{}.jpg", 50 + i), &locked(50 + i)); }
    ms(6000);
    let q = [&a, &b].map(|d| st(d, &f).vanished.first().map(|v| (v.files, v.damaged)));
    println!("asked {q:?}; ruined on the laptop {}, on the phone {}", (0..100).filter(|i| is(&a, &format!("P/{i}.jpg"), &locked(*i))).count(), (0..100).filter(|i| is(&b, &format!("P/{i}.jpg"), &locked(*i))).count());
    stops(&[&a, &b]);
}

/// Half of each file is ruined, or only its end; and text that stays text.
#[test]
fn y7_not_seen() {
    let r = place("y7");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    let photo = |i: usize| { let mut x = jpg(i); x.extend(stuff(7000 + i as u64, 9000)); x };
    let hex = |i: usize| locked(i).iter().map(|b| format!("{b:02x}")).collect::<String>().into_bytes();
    for i in 0..100 { put(&a, &format!("P/{i}.jpg"), &photo(i)); put(&a, &format!("N/{i}.md"), format!("a note {i}").as_bytes()); put(&a, &format!("R/{i}.dng"), &photo(i + 300)); }
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    ms(700);
    for i in 0..100 {
        let mut x = photo(i);
        x.truncate(5000);
        x.extend(stuff(i as u64, 4700));
        put(&a, &format!("P/{i}.jpg"), &x);
        put(&a, &format!("N/{i}.md"), &hex(i));
        put(&a, &format!("R/{i}.dng"), &locked(i));
    }
    ms(6000);
    println!("asked {:?}; on the phone: {} notes, {} raw pictures ruined", st(&b, &f).vanished.first().map(|v| (v.files, v.damaged)), (0..100).filter(|i| is(&b, &format!("N/{i}.md"), &hex(*i))).count(), (0..100).filter(|i| is(&b, &format!("R/{i}.dng"), &locked(*i))).count());
    stops(&[&a, &b]);
}

/// A folder is deleted by mistake, with an empty one in it, and put back from the list.
#[test]
fn y8_a_folder_deleted_and_back() {
    let (_r, a, b, f, _c) = pair("y8", &[("x.md", b"x"), ("Old/a.md", b"a"), ("Old/sub/c.md", b"c")]);
    fs::create_dir_all(a.at.join("Old/empty")).unwrap();
    until("empty", 20, || b.at.join("Old/empty").exists());
    calm(&[&a, &b], &f, 20);
    fs::remove_dir_all(a.at.join("Old")).unwrap();
    until("gone", 20, || !b.at.join("Old").exists());
    calm(&[&a, &b], &f, 20);
    println!("{:?}", b.hub.put_back(&f, b.hub.diary(&f, None, 1)[0].n, None));
    until("back", 20, || is(&a, "Old/a.md", b"a") && is(&a, "Old/sub/c.md", b"c"));
    calm(&[&a, &b], &f, 20);
    println!("the empty one: {} {}", a.at.join("Old/empty").exists(), b.at.join("Old/empty").exists());
    stops(&[&a, &b]);
}

/// The same entry is put back on both devices at the same moment, while they are connected; and twice, one after the other.
#[test]
fn y9_twice() {
    for round in 0..3 {
        let (_r, a, b, f, _c) = pair(&format!("y9-{round}"), &[("one.md", b"1"), ("two.md", b"2"), ("gone.md", b"gone"), ("old name.md", b"name")]);
        let before = tree(&a.at);
        put(&a, "one.md", b"changed");
        put(&a, "new.md", b"new");
        fs::remove_file(a.at.join("gone.md")).unwrap();
        fs::rename(a.at.join("old name.md"), a.at.join("new name.md")).unwrap();
        calm(&[&a, &b], &f, 20);
        let (n, m) = (a.hub.diary(&f, None, 1)[0].n, b.hub.diary(&f, None, 1)[0].n);
        let (p, q) = std::thread::scope(|s| { let h = s.spawn(|| a.hub.put_back(&f, n, None)); let q = b.hub.put_back(&f, m, None); (h.join().unwrap(), q) });
        println!("{p:?}\n{q:?}");
        println!("once more {:?}", a.hub.put_back(&f, n, None));
        ms(1000);
        calm(&[&a, &b], &f, 30);
        println!("{:?}\nlaptop:\n{}phone:\n{}", texts(&a), list(&a, &f), list(&b, &f));
        let t = tree(&a.at);
        stops(&[&a, &b]);
        assert!(t == before, "not as before");
    }
}

/// A question about deleted files is open, and the entry before it is put back, which has the same files.
#[test]
fn y10_put_back_while_asked_about_deletions() {
    let (_r, a, b, f, _c) = photos("y10", 60);
    for i in 0..10 { put(&a, &format!("P/{i}.jpg"), &jpg(700 + i)); }
    until("changed", 20, || (0..10).all(|i| is(&b, &format!("P/{i}.jpg"), &jpg(700 + i))));
    calm(&[&a, &b], &f, 20);
    fs::remove_dir_all(a.at.join("P")).unwrap();
    question(&a, &f, 60);
    let n = a.hub.diary(&f, None, 9).into_iter().find(|h| h.changed == 10).map(|h| h.n);
    println!("{}", list(&a, &f));
    if let Some(n) = n { println!("{:?}", a.hub.put_back(&f, n, None).map(|p| (p.back, p.since, p.coming))); }
    ms(3000);
    println!("laptop {} phone {}, asked {:?}", tree(&a.at).len(), tree(&b.at).len(), st(&a, &f).vanished.first().map(|v| v.files));
    let v = st(&a, &f).vanished.first().cloned();
    if let Some(v) = v { a.hub.allow(&f, &v, true); }
    calm(&[&a, &b], &f, 30);
    let (x, y) = (tree(&a.at).len(), tree(&b.at).len());
    println!("after yes: laptop {x} phone {y}\n{}", list(&a, &f));
    stops(&[&a, &b]);
    assert_eq!((x, y), (10, 10), "what a person put back goes although the question was about the others");
}

/// Of these the laptop is off for good, and the phone has the contents. Undoing works while the laptop is away, and the laptop, coming
/// back with something written meanwhile, keeps that.
#[test]
fn y11_away_and_written() {
    let (_r, a, b, f, c) = pair("y11", &[("one.md", b"1"), ("Folder/two.md", b"2")]);
    fs::rename(a.at.join("Folder"), a.at.join("Other")).unwrap();
    put(&a, "one.md", b"changed");
    calm(&[&a, &b], &f, 20);
    c.cut.store(true, Relaxed);
    alone(&a, &f);
    alone(&b, &f);
    println!("{:?}", b.hub.put_back(&f, b.hub.diary(&f, None, 1)[0].n, None));
    put(&a, "Other/two.md", b"2, written on");
    put(&a, "Other/three.md", b"3");
    fs::remove_file(a.at.join("one.md")).unwrap();
    ms(1500);
    let _c = cable(&a, &b, 0);
    calm(&[&a, &b], &f, 30);
    println!("{:?}\nphone:\n{}", texts(&a), list(&b, &f));
    let t = tree(&b.at);
    stops(&[&a, &b]);
    for x in [&b"2, written on"[..], b"3", b"1"] { assert!(t.values().any(|y| y == x), "{} is lost", String::from_utf8_lossy(x)); }
}
