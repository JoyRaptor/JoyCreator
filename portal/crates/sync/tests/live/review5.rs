//! The fifth independent review: the list of what happened, undoing, the question after damage, and files that nobody else knows yet.
use super::*;

pub fn ms(n: u64) { std::thread::sleep(Duration::from_millis(n)); }
pub fn pair(name: &str, first: &[(&str, &[u8])]) -> (Place, Dev, Dev, Fid, Cable) {
    let r = place(name);
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for (p, x) in first { put(&a, p, x); }
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    ms(700);
    (r, a, b, f, c)
}
pub fn alone(d: &Dev, f: &Fid) { until("alone", 10, || !st(d, f).with[0].here); }
pub fn list(d: &Dev, f: &Fid) -> String { d.hub.diary(f, None, 50).iter().map(|h| format!("   n..{} device {} +{} ~{} r{} -{} back {} undoes ..{} undone {} since {} {:?}\n", h.n % 1_000_000_000_000, h.device, h.made, h.changed, h.renamed, h.deleted, h.back, h.undoes % 1_000_000_000_000, h.undone, h.since, h.names.iter().take(6).collect::<Vec<_>>())).collect() }
pub fn jpg(i: usize) -> Vec<u8> { let mut b = b"\xff\xd8\xff\xe1".to_vec(); b.extend(stuff(i as u64, 700 + i % 90)); b }
pub fn locked(i: usize) -> Vec<u8> { let mut b = vec![0, 1, 2, 3, 4, 5]; b.extend(stuff(90_000 + i as u64, 720 + i % 90)); b }

/// After something was put back, a person simply writes in that file. That is a change like any other, and undoes nothing.
#[test]
fn v1_writing_after_an_undo() {
    let (_r, a, b, f, _c) = pair("v1", &[("one.md", b"1"), ("two.md", b"2")]);
    for n in ["one.md", "two.md"] { put(&a, n, b"changed by mistake"); }
    calm(&[&a, &b], &f, 20);
    let first = b.hub.diary(&f, None, 9)[0].n;
    assert_eq!(b.hub.put_back(&f, first, None).unwrap().back, 2);
    until("back", 20, || [&a, &b].iter().all(|d| fs::read(d.at.join("one.md")).is_ok_and(|x| x == b"1")));
    calm(&[&a, &b], &f, 20);
    let undo = b.hub.diary(&f, None, 9).into_iter().find(|h| h.undoes == first).unwrap().n;
    // the laptop writes in it
    put(&a, "one.md", b"a new thought from the laptop");
    calm(&[&a, &b], &f, 20);
    println!("the list on the phone, after the laptop wrote in one.md:\n{}", list(&b, &f));
    let wrong = b.hub.diary(&f, None, 9).iter().filter(|h| h.device == 1 && h.undoes != 0).count();
    // and the phone too
    put(&b, "two.md", b"a new thought from the phone");
    calm(&[&a, &b], &f, 20);
    println!("the list on the phone, after the phone wrote in two.md:\n{}", list(&b, &f));
    // the person thinks better of it and undoes the undoing. What was written since must stay
    let r = b.hub.put_back(&f, undo, None).unwrap();
    println!("undoing the undoing: {r:?}");
    calm(&[&a, &b], &f, 20);
    let two = fs::read(b.at.join("two.md")).unwrap();
    println!("two.md is now {:?}", String::from_utf8_lossy(&two));
    stops(&[&a, &b]);
    assert_eq!(wrong, 0, "a change on the laptop is said to undo something");
    assert_eq!(two, b"a new thought from the phone", "what was written after the undo was written over");
}

/// A note is made and has come to the other device. The app is started again. Then the note gets a name here, and is written in there, at the
/// same time: both belong to one note.
fn renamed_and_written(name: &str, again: bool) -> BTreeMap<String, Vec<u8>> {
    let (r, a, b, f, c) = pair(name, &[("x.md", b"x")]);
    put(&a, "Untitled.md", b"first line\n");
    until("it came over", 20, || b.at.join("Untitled.md").exists());
    calm(&[&a, &b], &f, 20);
    ms(1500);
    c.cut.store(true, Relaxed);
    alone(&a, &f);
    let a = if again { a.hub.stop(); drop(a); dev(&r.0, 1, "Laptop") } else { a };
    until("it knows its folder", 10, || st(&a, &f).files == 2);
    ms(500);
    fs::rename(a.at.join("Untitled.md"), a.at.join("Sermon.md")).unwrap();
    put(&b, "Untitled.md", b"first line\nand a second one from the phone\n");
    ms(1500);
    let _c = cable(&a, &b, 0);
    calm(&[&a, &b], &f, 30);
    ms(500);
    println!("{name}: {:?}", tree(&a.at).iter().map(|x| (x.0.clone(), String::from_utf8_lossy(x.1).to_string())).collect::<Vec<_>>());
    println!("on the phone:\n{}", list(&b, &f));
    let t = tree(&a.at);
    stops(&[&a, &b]);
    t
}
#[test]
fn v2_renamed_after_a_start() {
    let t = renamed_and_written("v2", true);
    assert_eq!(t.keys().map(|k| k.as_str()).collect::<Vec<_>>(), ["Sermon.md", "x.md"]);
}
#[test]
fn v2_control() {
    let t = renamed_and_written("v2c", false);
    assert_eq!(t.keys().map(|k| k.as_str()).collect::<Vec<_>>(), ["Sermon.md", "x.md"]);
}

/// A program that takes files hostage changes each picture and gives it another ending. In a large folder 200 of them are less than a quarter.
#[test]
fn v3_locked_in_a_large_folder() {
    let r = place("v3");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..1000 { put(&a, &format!("P{}/{i}.jpg", i / 100), &jpg(i)); }
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 90);
    ms(700);
    for i in 0..200 { let p = format!("P{}/{i}.jpg", i / 100); put(&a, &p, &locked(i)); fs::rename(a.at.join(&p), a.at.join(format!("{p}.locked"))).unwrap(); }
    let t = Instant::now();
    let there = |i: usize| b.at.join(format!("P{}/{i}.jpg", i / 100)).exists();
    while t.elapsed() < Duration::from_secs(15) && st(&b, &f).vanished.is_empty() && (0..200).any(there) { ms(50); }
    let gone = (0..200).filter(|i| !there(*i)).count();
    let asked = st(&b, &f).vanished.first().map(|v| (v.files, v.damaged));
    println!("asked: {asked:?}; {gone} of the 200 good pictures are gone on the phone after {:?}", t.elapsed());
    stops(&[&a, &b]);
    assert!(gone < 50, "{gone} pictures were locked and nobody was asked");
}

/// Notes that were always encrypted are encrypted anew, all of them, as such programs do when the password changes.
#[test]
fn v4_always_encrypted() {
    let r = place("v4");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..60 { put(&a, &format!("Secret/{i}.md"), &locked(i)); }
    for i in 0..100 { put(&a, &format!("Open/{i}.md"), format!("open {i}").as_bytes()); }
    let f = rested(&a).hub.add(&a.at, "Notes", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    ms(700);
    for i in 0..60 { put(&a, &format!("Secret/{i}.md"), &locked(i + 1000)); }
    let t = Instant::now();
    while t.elapsed() < Duration::from_secs(12) && st(&b, &f).vanished.is_empty() && !(0..60).all(|i| fs::read(b.at.join(format!("Secret/{i}.md"))).is_ok_and(|x| x == locked(i + 1000))) { ms(50); }
    let asked = st(&b, &f).vanished.first().map(|v| (v.files, v.damaged));
    println!("asked: {asked:?}");
    stops(&[&a, &b]);
    assert_eq!(asked, None, "they were odd before already");
}

/// While the phone is away, the laptop gives a file another name and the tablet writes in it. Who does the phone say did what?
#[test]
fn v5_two_did_it() {
    let r = place("v5");
    let (a, b, c) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"), dev(&r.0, 3, "Tablet"));
    put(&a, "draft.md", b"1");
    put(&a, "x.md", b"x");
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2, 3]).unwrap();
    let (ab, _ac) = (cable(&a, &b, 0), cable(&a, &c, 0));
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    c.hub.accept(&offered(&c, &f), &c.at).unwrap();
    calm(&[&a, &b, &c], &f, 40);
    ms(700);
    ab.cut.store(true, Relaxed);
    until("away", 10, || !st(&b, &f).with.iter().any(|w| w.here));
    fs::rename(a.at.join("draft.md"), a.at.join("sermon.md")).unwrap();
    until("renamed there", 10, || c.at.join("sermon.md").exists());
    ms(300);
    put(&c, "sermon.md", b"1 and 2");
    until("written", 10, || fs::read(a.at.join("sermon.md")).is_ok_and(|x| x == b"1 and 2"));
    let _ab = cable(&a, &b, 0);
    calm(&[&a, &b, &c], &f, 30);
    println!("on the phone:\n{}{:?}", list(&b, &f), b.hub.happened(&f, b.hub.diary(&f, None, 1)[0].n, None, 9));
    println!("on the tablet:\n{}", list(&c, &f));
    stops(&[&a, &b, &c]);
}

/// A whole folder gets another name, and that is put back. All is as before.
#[test]
fn v6_a_folder_renamed_and_back() {
    let (_r, a, b, f, _c) = pair("v6", &[("Old/a.md", b"a"), ("Old/b.md", b"b"), ("Old/sub/c.md", b"c"), ("x.md", b"x")]);
    fs::create_dir_all(a.at.join("Old/empty")).unwrap();
    until("the empty one", 10, || b.at.join("Old/empty").is_dir());
    fs::rename(a.at.join("Old"), a.at.join("New")).unwrap();
    until("renamed", 10, || b.at.join("New/sub/c.md").exists() && !b.at.join("Old").exists());
    calm(&[&a, &b], &f, 20);
    println!("{}", list(&b, &f));
    let n = b.hub.diary(&f, None, 9)[0].n;
    assert_eq!(b.hub.put_back(&f, n, None).unwrap().back, 3);
    until("back", 20, || a.at.join("Old/sub/c.md").exists() && b.at.join("Old/sub/c.md").exists());
    calm(&[&a, &b], &f, 20);
    ms(1000);
    let dirs = |d: &Dev| ["New", "New/sub", "New/empty", "Old/empty"].into_iter().filter(|p| d.at.join(p).is_dir()).collect::<Vec<_>>();
    println!("folders: {:?} {:?}", dirs(&a), dirs(&b));
    let left = dirs(&b);
    stops(&[&a, &b]);
    // nothing in the list tells of folders with nothing in them, so that one keeps its new name
    assert_eq!(left, ["New", "New/empty"], "an undone name leaves empty folders");
}

/// One known file is copied over all pictures, and then goes itself.
#[test]
fn v7_one_file_over_all() {
    let r = place("v7");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..200 { put(&a, &format!("P/{i}.jpg"), &jpg(i)); }
    let page = b"<html>all your files are locked, pay here</html>".to_vec();
    put(&a, "P/read me.html", &page);
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    ms(700);
    fs::remove_file(a.at.join("P/read me.html")).unwrap();
    for i in 0..120 { put(&a, &format!("P/{i}.jpg"), &page); }
    let t = Instant::now();
    while t.elapsed() < Duration::from_secs(12) && st(&b, &f).vanished.is_empty() && !(0..120).all(|i| fs::read(b.at.join(format!("P/{i}.jpg"))).is_ok_and(|x| x == page)) { ms(50); }
    let bad = (0..120).filter(|i| fs::read(b.at.join(format!("P/{i}.jpg"))).is_ok_and(|x| x == page)).count();
    println!("asked {:?}, {bad} ruined on the phone", st(&b, &f).vanished.first().map(|v| (v.files, v.damaged)));
    stops(&[&a, &b]);
    assert!(bad < 50, "{bad} pictures were ruined and nobody was asked");
}
