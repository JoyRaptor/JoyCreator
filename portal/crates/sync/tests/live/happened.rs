//! What happened, and undoing it.
use super::*;
use super::review2::question;
use joyportal_sync::diary::{Diary, Side, Step, What};

fn pair(name: &str, first: &[(&str, &[u8])]) -> (Place, Dev, Dev, Fid, Cable) {
    let r = place(name);
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for (p, x) in first { put(&a, p, x); }
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 30);
    ms(700);
    (r, a, b, f, c)
}
fn ms(n: u64) { std::thread::sleep(Duration::from_millis(n)); }
/// Device, made, changed, renamed, deleted, can be put back.
type Short = (u64, usize, usize, usize, usize, usize);
fn back(d: &Dev, f: &Fid, n: u64, only: Option<&[String]>) -> Option<(usize, usize)> { d.hub.put_back(f, n, only).map(|r| (r.back, r.since)) }
fn all(d: &Dev, f: &Fid) -> Vec<Short> { d.hub.diary(f, None, 100).iter().map(|h| (h.device, h.made, h.changed, h.renamed, h.deleted, h.back)).collect() }
fn told(d: &Dev, f: &Fid, want: &[Short]) {
    let t = Instant::now();
    while all(d, f) != want { assert!(t.elapsed() < Duration::from_secs(15), "{} says {:#?}", d.name, d.hub.diary(f, None, 100)); ms(20); }
}

/// Somebody says yes while the other device still counts what is in the folder. Nothing of it is news.
#[test]
fn h17_yes_while_it_counts() {
    let r = place("h17");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..3000 { put(&a, &format!("{}/{i}.md", i % 30), format!("note {i}").as_bytes()); }
    let _c = cable(&a, &b, 0);
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 150); // this is not about speed, and many tests share the disk
    for d in [&a, &b] { assert_eq!(all(d, &f), [], "the first copy is no news on {}", d.name); }
    put(&a, "1/1.md", b"changed");
    calm(&[&a, &b], &f, 20);
    for d in [&a, &b] { told(d, &f, &[(1, 0, 1, 0, 0, 1)]); }
}

/// Who did what, on both devices the same; what was there from the beginning is no news.
#[test]
fn h1_who_did_what() {
    let (_r, a, b, f, _c) = pair("h1", &[("one.md", b"1"), ("two.md", b"2"), ("three.md", b"3"), ("sea.psd", &stuff(1, 300_000)), ("old.txt", b"old")]);
    for d in [&a, &b] { assert_eq!(all(d, &f), [], "the first copy is no news on {}: {:#?}", d.name, d.hub.happened(&f, d.hub.diary(&f, None, 9)[0].n, None, 9)); }
    for i in 0..5 { put(&a, "one.md", format!("1.{i}").as_bytes()); ms(120); }
    put(&a, "new.md", b"new");
    fs::rename(a.at.join("two.md"), a.at.join("second.md")).unwrap();
    fs::remove_file(a.at.join("old.txt")).unwrap();
    calm(&[&a, &b], &f, 20);
    for d in [&a, &b] { told(d, &f, &[(1, 1, 1, 1, 1, 4)]); }
    // and now from the phone: a sitting of its own, in both lists
    put(&b, "three.md", b"3 from the phone");
    calm(&[&a, &b], &f, 20);
    for d in [&a, &b] { told(d, &f, &[(2, 0, 1, 0, 0, 1), (1, 1, 1, 1, 1, 4)]); }
    let h = b.hub.diary(&f, None, 1);
    assert_eq!((h.len(), h[0].names.as_slice(), h[0].growing), (1, &[("three.md".to_string(), What::Changed)][..], true));
    let h = b.hub.diary(&f, Some(h[0].n), 10);
    let mut names = h[0].names.clone();
    names.sort();
    assert_eq!((h.len(), names), (1, vec![("new.md".to_string(), What::Made), ("old.txt".into(), What::Deleted), ("one.md".into(), What::Changed), ("second.md".into(), What::Renamed)]));
    let d = b.hub.happened(&f, h[0].n, None, 2).unwrap();
    assert_eq!(d.iter().map(|d| (d.path.as_str(), d.what, d.back)).collect::<Vec<_>>(), [("new.md", What::Made, true), ("old.txt", What::Deleted, true)]);
    let d = b.hub.happened(&f, h[0].n, Some("old.txt"), 10).unwrap();
    assert_eq!(d.iter().map(|d| (d.path.as_str(), d.was.as_deref(), d.what)).collect::<Vec<_>>(), [("one.md", None, What::Changed), ("second.md", Some("two.md"), What::Renamed)]);
    // before and after, side by side
    let one = b.hub.happened(&f, h[0].n, None, 10).unwrap().into_iter().map(|d| (d.path, d.old.map(|n| fs::read(b.hub.old_file(&f, n).unwrap()).unwrap()), d.new)).collect::<Vec<_>>();
    assert!(one.iter().all(|x| x.2.is_none()), "{one:?}");
    assert_eq!(one.iter().map(|x| x.1.is_some()).collect::<Vec<_>>(), [false, true, true, false], "{one:?}");
    assert_eq!(b.hub.happened(&f, 77, None, 10), None);
    // it is still there after a start
    let before = a.hub.diary(&f, None, 100);
    a.hub.stop();
    let (hub, ev) = Hub::start(&_r.0.join("Laptop-app"), 1, "Laptop").unwrap();
    let a = Dev { hub, at: a.at.clone(), me: 1, name: "Laptop", _ev: Mutex::new(ev) };
    until("the folder", 10, || a.hub.state(&f).is_some_and(|s| s.files == 5));
    let after = a.hub.diary(&f, None, 100);
    assert_eq!(before.iter().map(|h| (h.n, h.device, h.time, h.back, &h.names)).collect::<Vec<_>>(), after.iter().map(|h| (h.n, h.device, h.time, h.back, &h.names)).collect::<Vec<_>>());
    a.hub.stop();
    b.hub.stop();
}

/// Everything back as it was, from either device, and that undone again. The dates of the files come back as well.
#[test]
fn h2_put_back() {
    for by in [0, 1] {
        let (_r, a, b, f, _c) = pair(&format!("h2-{by}"), &[("one.md", b"1"), ("two.md", b"2"), ("d/three.md", b"3"), ("sea.psd", &stuff(1, 300_000)), ("old.txt", b"old"), ("stays.md", b"stays")]);
        let long_ago = std::time::SystemTime::now() - Duration::from_secs(400 * 24 * 3600);
        fs::File::options().write(true).open(a.at.join("one.md")).unwrap().set_modified(long_ago).unwrap();
        calm(&[&a, &b], &f, 20);
        until("the date", 10, || fs::metadata(b.at.join("one.md")).unwrap().modified().unwrap().elapsed().unwrap().as_secs() > 300 * 24 * 3600);
        assert_eq!(all(&a, &f), [], "only another date is no news");
        let before = tree(&a.at);
        put(&a, "one.md", b"damaged");
        put(&a, "sea.psd", &stuff(2, 200_000));
        put(&a, "new/new.md", b"new");
        fs::rename(a.at.join("two.md"), a.at.join("second.md")).unwrap();
        fs::rename(a.at.join("d/three.md"), a.at.join("drei.md")).unwrap();
        ms(400);
        put(&a, "drei.md", b"3, but longer");
        fs::remove_file(a.at.join("old.txt")).unwrap();
        calm(&[&a, &b], &f, 20);
        let damaged = tree(&a.at);
        for d in [&a, &b] { told(d, &f, &[(1, 1, 3, 1, 1, 6)]); }
        let d = [&a, &b][by];
        let n = d.hub.diary(&f, None, 1)[0].n;
        assert_eq!(back(d, &f, n, None), Some((6, 0)));
        until("all as before", 20, || tree(&a.at) == before && tree(&b.at) == before);
        calm(&[&a, &b], &f, 20);
        assert!(fs::metadata(b.at.join("one.md")).unwrap().modified().unwrap().elapsed().unwrap().as_secs() > 300 * 24 * 3600, "the old date is back too");
        assert_eq!(st(&a, &f).doubles.len() + st(&b, &f).doubles.len(), 0);
        // that is an entry of its own
        until("the entry", 10, || d.hub.diary(&f, None, 10).len() == 2);
        let h = d.hub.diary(&f, None, 10);
        assert_eq!((h[0].undoes, h[0].back, h[0].device, h[1].back, h[1].undone), (n, 6, [1, 2][by], 0, 6), "{h:?}");
        assert_eq!(back(d, &f, h[1].n, None), Some((0, 6)), "it is undone already");
        assert_eq!(back(d, &f, h[0].n, None), Some((6, 0)));
        until("undone again", 20, || tree(&a.at) == damaged && tree(&b.at) == damaged);
        calm(&[&a, &b], &f, 20);
        assert_eq!(d.hub.diary(&f, None, 10).last().map(|h| (h.undone, h.back)), Some((0, 6)), "as if it had never been put back");
        // only one of them
        let n = d.hub.diary(&f, None, 10).last().unwrap().n;
        assert_eq!(back(d, &f, n, Some(&["Sea.psd".into()])), Some((1, 0)));
        until("the painting", 20, || [&a, &b].iter().all(|d| tree(&d.at).get("sea.psd") == before.get("sea.psd")));
        calm(&[&a, &b], &f, 20);
        assert_eq!(tree(&b.at)["one.md"], b"damaged");
        a.hub.stop();
        b.hub.stop();
    }
}

/// What was changed since stays, also if that was only a moment ago.
#[test]
fn h3_changed_since() {
    let (_r, a, b, f, _c) = pair("h3", &[("one.md", b"1"), ("two.md", b"2"), ("three.md", b"3")]);
    for n in ["one.md", "two.md", "three.md"] { put(&a, n, b"damaged"); }
    calm(&[&a, &b], &f, 20);
    told(&b, &f, &[(1, 0, 3, 0, 0, 3)]);
    put(&b, "two.md", b"written since");
    let n = b.hub.diary(&f, None, 10).last().unwrap().n;
    let r = b.hub.put_back(&f, n, None).unwrap();
    assert_eq!((r.back, r.since, r.names_since, r.coming), (2, 1, vec!["two.md".to_string()], 0));
    until("the others", 20, || fs::read(a.at.join("one.md")).is_ok_and(|b| b == b"1") && fs::read(a.at.join("three.md")).is_ok_and(|b| b == b"3"));
    calm(&[&a, &b], &f, 20);
    assert_eq!((fs::read(a.at.join("two.md")).unwrap(), st(&a, &f).doubles.len()), (b"written since".to_vec(), 0));
    a.hub.stop();
    b.hub.stop();
}

/// While somebody is asked, nothing counts as deleted; after a "delete" the whole can be put back from the other device's history.
#[test]
fn h4_question() {
    let r = place("h4");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..60 { put(&a, &format!("d/{i}.md"), format!("n {i}").as_bytes()); }
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 30);
    ms(700);
    let before = tree(&a.at);
    fs::remove_dir_all(a.at.join("d")).unwrap();
    let v = question(&a, &f, 60);
    for d in [&a, &b] { assert_eq!(all(d, &f), [], "nothing is deleted yet"); }
    assert!(a.hub.allow(&f, &v, true));
    until("deleted", 20, || tree(&b.at).is_empty());
    for d in [&a, &b] { told(d, &f, &[(1, 0, 0, 0, 60, 60)]); }
    let n = a.hub.diary(&f, None, 1)[0].n;
    assert_eq!(back(&a, &f, n, None), Some((60, 0)));
    until("all back", 20, || tree(&a.at) == before && tree(&b.at) == before);
    calm(&[&a, &b], &f, 20);
    a.hub.stop();
    b.hub.stop();
}

/// Leaving out, taking in again and repairing are no news. A sitting ends after two quiet minutes, or after an hour.
#[test]
fn h5_no_news() {
    let (_r, a, b, f, _c) = pair("h5", &[("one.md", b"1"), ("film.mp4", &stuff(3, 90_000))]);
    b.hub.leave_out(&f, vec!["*.mp4".into()]).unwrap();
    ms(500);
    put(&a, "two.mp4", &stuff(4, 90_000));
    until("it is known", 10, || st(&a, &f).with[0].left_out == 2);
    b.hub.leave_out(&f, vec![]).unwrap();
    until("both", 10, || b.at.join("two.mp4").exists());
    calm(&[&a, &b], &f, 20);
    b.hub.repair(&f, "one.md");
    ms(1000);
    calm(&[&a, &b], &f, 20);
    told(&a, &f, &[(1, 1, 0, 0, 0, 1)]);
    assert_eq!(all(&b, &f), []);
    a.hub.stop();
    b.hub.stop();
    let side = |p: &str, h: u8| Some(Side { path: p.into(), hash: [h; 32], size: 1, mtime: 0 });
    let step = |id: u8, was, now| Step { id: [id; 16], life: 1, by: 0, was, now, left: false, undoes: 0 };
    let sec = 1_000_000_000;
    let mark = |s: &joyportal_sync::diary::Step| s.life;
    let mut d = Diary::default();
    d.add(1000 * sec, &[step(1, None, side("a", 1))], &mark);
    d.add(1100 * sec, &[step(1, side("a", 1), side("a", 2)), step(2, None, side("b", 1))], &mark);
    d.add(1101 * sec, &[step(2, side("b", 1), None)], &mark);
    assert_eq!((d.0.len(), d.0.values().next().unwrap().steps.len()), (1, 1), "made and changed is made; made and deleted is nothing");
    d.add(1222 * sec, &[step(1, side("a", 2), side("a", 3))], &mark);
    assert_eq!(d.0.len(), 2);
    for i in 0..70 { d.add((1223 + 100 * i) * sec, &[step(1, side("a", 3 + i as u8), side("a", 4 + i as u8))], &mark); }
    assert_eq!(d.0.len(), 3, "after an hour a new one");
}

/// 400 notes damaged by one program, and one undo.
#[test]
fn h6_many_damaged() {
    let r = place("h6");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..400 { put(&a, &format!("d{}/{i}.md", i % 7), format!("note {i}, and what is in it").as_bytes()); }
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    ms(700);
    let before = tree(&a.at);
    for i in 0..400 { put(&a, &format!("d{}/{i}.md", i % 7), format!("replaced by mistake, {i}").as_bytes()); }
    println!("400 damaged notes on the other device after {:?}", calm(&[&a, &b], &f, 60));
    told(&b, &f, &[(1, 0, 400, 0, 0, 400)]);
    let n = b.hub.diary(&f, None, 1)[0].n;
    let t = Instant::now();
    assert_eq!(back(&b, &f, n, None), Some((400, 0)));
    until("all back here", 60, || tree(&b.at) == before);
    println!("400 notes back here after {:?}", t.elapsed());
    until("all back", 60, || tree(&a.at) == before && tree(&b.at) == before);
    println!("400 notes back on both devices after {:?}", t.elapsed());
    if get("KEEPLOG", 0) == 1 { for n in ["Laptop", "Phone"] { for e in fs::read_dir(r.0.join(format!("{n}-app"))).unwrap().flatten() { if e.path().extension().is_some_and(|x| x == "log") { fs::copy(e.path(), std::env::temp_dir().join(format!("joyportal-test-{n}.log"))).unwrap(); } } } }
    calm(&[&a, &b], &f, 20);
    a.hub.stop();
    b.hub.stop();
}

/// Old versions of notes stay for years, one a week, and paintings cannot push them out.
#[test]
fn h7_notes_stay_longer() {
    use joyportal_sync::disk::{Past, Why};
    const DAY: i64 = 24 * 3600 * 1_000_000_000;
    let r = place("h7");
    let mut e = engine(&r.0.join("F"), 1);
    // the folder has a time of its own: whatever is found again gets it
    fs::write(r.0.join("F/.joy-portal/out/000000000000ffff"), b"x").unwrap();
    e.disk.thin(180, 1 << 50, None).unwrap();
    let t = e.disk.past.remove(&0xffff).unwrap().aged;
    let mut n = 1 << 40;
    let mut had = |e: &mut joyportal_sync::engine::Engine<RealDisk>, path: &str, id: u8, size: u64, days: i64, why| {
        n += 1;
        let when = t - days * DAY - DAY / 2;
        e.disk.past.insert(n, Past { id: [id; 16], path: path.into(), hash: [7; 32], when, why, by: 0, stat: joyportal_sync::core::Stat { size, ..Default::default() }, aged: when });
    };
    for d in 0..900 { had(&mut e, "Bible/John 3.md", 1, 5000, d, Why::Replaced); had(&mut e, "Sea.kra", 2, 5_000_000, d, Why::Replaced); had(&mut e, "All.md", 3, 2 << 20, d, Why::Replaced); }
    had(&mut e, "Bible/given up.TXT", 4, 300, 2000, Why::Deleted);
    let of = |e: &joyportal_sync::engine::Engine<RealDisk>, id: u8, from: i64| e.disk.past.values().filter(|p| p.id == [id; 16] && t - p.aged >= from * DAY).count();
    e.disk.thin(180, 1 << 50, None).unwrap();
    println!("a note: {} versions, {} of them older than half a year", of(&e, 1, 0), of(&e, 1, 180));
    assert!((102..=104).contains(&of(&e, 1, 180)) && of(&e, 1, 0) - of(&e, 1, 180) == 180);
    assert_eq!((of(&e, 2, 0), of(&e, 2, 180), of(&e, 3, 180), of(&e, 4, 0)), (180, 0, 0, 1), "a painting, a huge text, and a note deleted years ago");
    let all = of(&e, 1, 0);
    // too little room for the paintings: the notes stay
    e.disk.thin(180, 50_000_000, None).unwrap();
    assert!(of(&e, 1, 0) == all && of(&e, 4, 0) == 1 && of(&e, 2, 0) < 11, "{} {} {}", of(&e, 1, 0), of(&e, 4, 0), of(&e, 2, 0));
    // and with next to no room the oldest notes go too
    e.disk.thin(180, 1_000_000, None).unwrap();
    assert!((10..=30).contains(&of(&e, 1, 0)) && of(&e, 1, 180) == 0, "{}", of(&e, 1, 0));
}

/// Folders that the first version kept go on: `tests/before` was written by it. 40 files, 30 of them deleted, and the question was open.
#[test]
fn h8_from_the_version_before() {
    let from = Path::new(env!("CARGO_MANIFEST_DIR")).join("tests/before");
    if !from.exists() { println!("not here"); return; }
    fn copy(a: &Path, b: &Path) { fs::create_dir_all(b).unwrap(); for e in fs::read_dir(a).unwrap() { let e = e.unwrap(); if e.file_type().unwrap().is_dir() { copy(&e.path(), &b.join(e.file_name())); } else { fs::copy(e.path(), b.join(e.file_name())).unwrap(); } } }
    let r = place("h8");
    copy(&from.join("folder"), &r.0.join("folder"));
    fs::rename(r.0.join("folder/joy-portal"), r.0.join("folder/.joy-portal")).unwrap();
    copy(&from.join("app"), &r.0.join("app"));
    // the list of folders names the place where it lay
    let p = r.0.join("app/folders");
    let id = RealDisk::whose(&r.0.join("folder")).unwrap();
    let tally = r.0.join("app").join(format!("{}.count", id.iter().map(|b| format!("{b:02x}")).collect::<String>()));
    let (core, plans, mut disk) = RealDisk::open(&r.0.join("folder"), id, &tally).unwrap();
    disk.rest = (0, 0);
    assert!(!disk.afresh);
    let mut e = joyportal_sync::engine::Engine::open(core, plans, disk, 99 << 8).unwrap();
    assert_eq!((e.core.index.len(), e.core.asked.files.len(), e.core.odd.len()), (10, 30, 0));
    // whoever fetches these files from a repository gets them with the time of that moment
    for x in e.core.index.values() { fs::File::options().write(true).open(r.0.join("folder").join(&x.path)).unwrap().set_modified(std::time::UNIX_EPOCH + Duration::from_nanos(x.stat.mtime as u64)).unwrap(); }
    let before = e.core.recs.clone();
    let l = e.scan(0).unwrap();
    assert_eq!((l.deleted, l.asked, l.held), (0, 0, 0), "{l:?}");
    assert!(before == e.core.recs, "something was taken for a change");
    assert!(fs::read(r.0.join("folder/.joy-portal/notebook")).unwrap().starts_with(b"joy-portal sync3"));
    drop(e);
    let (hub, _ev) = Hub::start(&r.0.join("app"), 1, "Laptop").unwrap();
    assert_eq!(hub.folders().len(), 1);
    assert!(fs::read(&p).unwrap().starts_with(b"joy-portal folders2"));
    hub.rename(&id, "Another name").unwrap();
    assert!(fs::read(&p).unwrap().starts_with(b"joy-portal folders3") && !hub.folders()[0].receives);
    hub.stop();
}

/// Put back, thought better of it, and put back once more, all within a minute: each is an entry of its own, and the numbers stay right.
#[test]
fn h9_back_and_forth() {
    let (_r, a, b, f, _c) = pair("h9", &[("one.md", b"1"), ("two.md", b"2"), ("three.md", b"3")]);
    for n in ["one.md", "two.md", "three.md"] { put(&a, n, b"changed"); }
    calm(&[&a, &b], &f, 20);
    let first = b.hub.diary(&f, None, 10).last().unwrap().n;
    let is = |x: &[u8]| until("the contents", 20, || [&a, &b].iter().all(|d| fs::read(d.at.join("one.md")).is_ok_and(|c| c == x)));
    let numbers = |n: u64| b.hub.diary(&f, None, 50).into_iter().find(|h| h.n == n).map(|h| (h.back, h.undone, h.since)).unwrap();
    let newest = |undoes: u64| b.hub.diary(&f, None, 50).into_iter().find(|h| h.undoes == undoes).unwrap().n;
    put(&a, "three.md", b"and once more");
    calm(&[&a, &b], &f, 20);
    // still the same sitting on the phone: it only goes on from there
    assert_eq!(numbers(first), (3, 0, 0));
    let mut back = vec![];
    for round in 0..3 {
        assert_eq!(b.hub.put_back(&f, first, None).unwrap().back, 3);
        is(b"1");
        calm(&[&a, &b], &f, 20);
        assert_eq!(numbers(first), (0, 3, 0), "round {round}");
        let n = newest(first);
        assert!(!back.contains(&n), "the same entry again");
        back.push(n);
        assert_eq!(b.hub.put_back(&f, n, None).unwrap().back, 3);
        is(b"changed");
        calm(&[&a, &b], &f, 20);
        assert_eq!((numbers(first), numbers(n)), ((3, 0, 0), (0, 3, 0)), "round {round}");
    }
    put(&b, "two.md", b"something else");
    calm(&[&a, &b], &f, 20);
    assert_eq!(numbers(first), (2, 0, 1));
    stops(&[&a, &b]);
}
/// Of two versions of one file the second one was changed, and that is undone: from the list, and from the old versions. The first one
/// stays as it is.
#[test]
fn h10_the_second_version() {
    let (_r, a, b, f, c) = pair("h10", &[("x.md", b"x")]);
    c.cut.store(true, Relaxed);
    until("alone", 10, || [&a, &b].iter().all(|d| !st(d, &f).with[0].here));
    put(&a, "one.md", b"from the laptop");
    put(&b, "one.md", b"from the phone");
    ms(1500);
    let _c = cable(&a, &b, 0);
    until("two of them", 20, || [&a, &b].iter().all(|d| tree(&d.at).len() == 3));
    calm(&[&a, &b], &f, 20);
    let before = tree(&a.at);
    let second = before.keys().find(|k| k.contains("(from")).unwrap().clone();
    for by_list in [true, false] {
        put(&a, &second, b"changed by mistake");
        calm(&[&a, &b], &f, 20);
        assert!(tree(&a.at) != before);
        if by_list {
            let h = b.hub.diary(&f, None, 10);
            // the changed one is the newest now, so it has the plain name
            let x = h.iter().find(|x| x.changed == 1).unwrap();
            let name = x.names.iter().find(|x| x.1 == What::Changed).unwrap().0.clone();
            assert_eq!(b.hub.put_back(&f, x.n, Some(&[name])).unwrap().back, 1, "{h:?}");
        } else {
            let old = b.hub.history(&f, "", None, 99).into_iter().find(|o| o.past.hash == *blake3::hash(&before[&second]).as_bytes()).unwrap();
            b.hub.bring_back(&f, old.n);
        }
        until("both versions as before", 20, || [&a, &b].iter().all(|d| { let t = tree(&d.at); t.len() == 3 && t.values().collect::<std::collections::BTreeSet<_>>() == before.values().collect() }));
        calm(&[&a, &b], &f, 20);
        // from now on it may be called after the device where it was put back
        if tree(&a.at) != before { break; }
    }
    stops(&[&a, &b]);
}
/// Every new note is called "Untitled" at first, and empty. Two devices make one while apart, each gives its own a name, and then writes in it.
/// These are two notes, and each keeps its name. The phone is started anew in between, as phones do.
#[test]
fn h11_untitled() {
    let (r, a, b, f, c) = pair("h11", &[("x.md", b"x")]);
    c.cut.store(true, Relaxed);
    until("alone", 10, || [&a, &b].iter().all(|d| !st(d, &f).with[0].here));
    for d in [&a, &b] { put(d, "Untitled.md", b""); put(d, "New/Untitled.md", b""); }
    ms(1500);
    fs::rename(a.at.join("Untitled.md"), a.at.join("Groceries.md")).unwrap();
    fs::rename(a.at.join("New/Untitled.md"), a.at.join("New/Milk.md")).unwrap();
    b.hub.stop();
    let b = dev(&r.0, 2, "Phone");
    until("the phone knows its folder again", 10, || st(&b, &f).files == 3);
    fs::rename(b.at.join("Untitled.md"), b.at.join("Sermon.md")).unwrap();
    fs::rename(b.at.join("New"), b.at.join("Ideas")).unwrap();
    ms(1500);
    put(&a, "Groceries.md", b"bread");
    put(&b, "Sermon.md", b"grace");
    ms(1500);
    let _c = cable(&a, &b, 0);
    until("all of them on both", 20, || [&a, &b].iter().all(|d| tree(&d.at).len() == 5));
    calm(&[&a, &b], &f, 20);
    let t = tree(&a.at);
    assert_eq!(t.keys().map(|k| k.as_str()).collect::<Vec<_>>(), ["Groceries.md", "Ideas/Untitled.md", "New/Milk.md", "Sermon.md", "x.md"]);
    assert_eq!((&t["Groceries.md"][..], &t["Sermon.md"][..]), (&b"bread"[..], &b"grace"[..]));
    assert!(st(&a, &f).doubles.is_empty() && st(&b, &f).doubles.is_empty());
    // from now on it is a rename like any other
    let id = |d: &Dev| d.hub.diary(&f, None, 10).into_iter().next().unwrap();
    fs::rename(a.at.join("Sermon.md"), a.at.join("Grace.md")).unwrap();
    until("the new name", 20, || b.at.join("Grace.md").exists() && !b.at.join("Sermon.md").exists());
    calm(&[&a, &b], &f, 20);
    assert_eq!((id(&b).device, id(&b).renamed), (1, 1), "{:?}", id(&b));
    stops(&[&a, &b]);
}
/// Whoever shows the list is told when it has grown, also if nothing else about the folder has changed: here nobody else is there, and a file
/// only gets its old name back.
#[test]
fn h12_the_list_has_grown() {
    let (_r, a, b, f, c) = pair("h12", &[("x.md", b"x"), ("y.md", b"y")]);
    c.cut.store(true, Relaxed);
    until("alone", 10, || [&a, &b].iter().all(|d| !st(d, &f).with[0].here));
    ms(1500);
    let before = st(&a, &f);
    fs::rename(a.at.join("x.md"), a.at.join("z.md")).unwrap();
    until("the list has grown", 10, || st(&a, &f).happened > before.happened);
    let h = a.hub.diary(&f, None, 1);
    assert_eq!((h[0].renamed, &h[0].names[0].0[..]), (1, "z.md"));
    let now = st(&a, &f);
    assert_eq!(a.hub.put_back(&f, h[0].n, None).unwrap().back, 1);
    until("it has grown again", 10, || st(&a, &f).happened > now.happened);
    let again = a.hub.diary(&f, None, 1);
    assert_eq!((again[0].undoes, &again[0].names[0].0[..]), (h[0].n, "x.md"));
    // the name that the list gives is the one that undoes this again
    let did = a.hub.happened(&f, again[0].n, None, 10).unwrap();
    assert_eq!((&did[0].path[..], did[0].was.as_deref()), ("x.md", Some("z.md")));
    assert_eq!(a.hub.put_back(&f, again[0].n, Some(&["x.md".to_string()])).unwrap().back, 1);
    until("and once more", 10, || a.at.join("z.md").exists());
    stops(&[&a, &b]);
}
/// Deleted, put back and deleted again, over and over, all within a minute: the list always says how it is now.
#[test]
fn h13_the_same_again() {
    let (_r, a, b, f, _c) = pair("h13", &[("x.md", b"x"), ("y.md", b"y")]);
    let list = || a.hub.diary(&f, None, 20);
    let delete = || {
        fs::remove_file(a.at.join("x.md")).unwrap();
        until("gone on both", 20, || !b.at.join("x.md").exists());
        calm(&[&a, &b], &f, 20);
    };
    delete();
    for turn in 0..3 {
        let last = list()[0].n;
        assert_eq!(a.hub.put_back(&f, last, None).unwrap().back, 1, "turn {turn}");
        until("back on both", 20, || a.at.join("x.md").exists() && b.at.join("x.md").exists());
        calm(&[&a, &b], &f, 20);
        let h = list();
        assert_eq!((h.iter().filter(|x| x.undoes == last).count(), h.iter().find(|x| x.n == last).map(|x| (x.back, x.undone))), (1, Some((0, 1))), "turn {turn}: {h:?}");
        delete();
        let h = list();
        // deleted again: that is an entry of its own, and only this one can be put back
        assert_eq!((h[0].deleted, h[0].back, h[0].undoes), (1, 1, 0), "turn {turn}: {h:?}");
        assert!(a.hub.happened(&f, last, None, 9).unwrap().iter().all(|d| !d.back), "turn {turn}: {h:?}");
        assert_eq!(h.iter().map(|x| x.back).sum::<usize>(), 1, "turn {turn}: {h:?}");
    }
    stops(&[&a, &b]);
}

/// While thousands of files come, the state says how it goes on: a person must see that something moves.
#[test]
fn h15_the_count_goes_down() {
    let r = place("h15");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    for i in 0..6000u64 { put(&a, &format!("d{}/{i}.md", i % 40), &stuff(i, 30)); }
    let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    let (t, mut said) = (Instant::now(), Vec::<(u64, String, String)>::new());
    while t.elapsed() < Duration::from_secs(240) {
        let (x, y) = (st(&a, &f), st(&b, &f));
        let l = (t.elapsed().as_millis() as u64, format!("{:?} lacks {:?}", x.now, x.with[0].lacks), format!("{:?} moving {} files {}", y.now, y.moving.len(), y.files));
        if said.last().is_none_or(|s| (&s.1, &s.2) != (&l.1, &l.2)) { said.push(l); }
        if matches!(x.now, Now::Same) && matches!(y.now, Now::Same) && y.files == 6000 { break; }
        std::thread::sleep(Duration::from_millis(50));
    }
    for s in &said { println!("{s:?}"); }
    let steps = |f: &dyn Fn(&(u64, String, String)) -> &String, w: &str| { let mut l: Vec<&String> = said.iter().map(f).filter(|s| s.contains(w) && !s.contains("None")).collect(); l.dedup(); l.len() };
    let (here, there) = (steps(&|s| &s.2, "Coming"), steps(&|s| &s.1, "Giving"));
    println!("{here} steps on the laptop, {there} on the phone");
    // phones take seconds to put thousands of files safely on their drive, all in one step, and the count stands still for that long
    if cfg!(unix) { assert!(here >= 3 && there >= 2, "it stands still"); } else { assert!(here >= 8 && there >= 4, "it stands still"); }
    stops(&[&a, &b]);
}

/// Whoever is asked whether to take a folder sees how much is in it, also if it was offered before anybody had counted.
#[test]
fn h16_how_much_is_offered() {
    let r = place("h16");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    for i in 0..700u64 { put(&a, &format!("d{}/{i}.md", i % 7), &stuff(i, 30)); }
    let _c = cable(&a, &b, 0);
    ms(700);
    let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    let first = offered(&b, &f);
    until("the number", 30, || offered(&b, &f).files == 700);
    println!("first {} files, then {:?}", first.files, offered(&b, &f));
    assert_eq!((offered(&b, &f).bytes, b.hub.offers().len()), (21_000, 1));
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    assert!(b.hub.offers().is_empty());
    stops(&[&a, &b]);
}

/// Renamed, back again and once more, before anybody else knows the file: the list ends with the name that it has.
#[test]
fn h18_there_and_back_and_there() {
    let (_r, a, b, f, c) = pair("h18", &[("one.md", b"1")]);
    drop(c);
    until("alone", 10, || a.hub.state(&f).is_some_and(|s| !s.with[0].here));
    let lists = |name: &str| a.hub.diary(&f, None, 9).iter().any(|e| e.names.iter().any(|n| n.0 == name));
    put(&a, "e.md", b"new");
    until("it is new", 10, || lists("e.md"));
    let mut n = a.hub.diary(&f, None, 9).len();
    for (from, to) in [("e.md", "c.md"), ("c.md", "e.md"), ("e.md", "c.md")] {
        fs::rename(a.at.join(from), a.at.join(to)).unwrap();
        ms(1500);
        n = n.max(a.hub.diary(&f, None, 9).len());
    }
    let list = a.hub.diary(&f, None, 9);
    assert_eq!(list[0].names, vec![("c.md".to_string(), What::Renamed)], "{list:#?}");
    let _c = cable(&a, &b, 0);
    calm(&[&a, &b], &f, 20);
}
