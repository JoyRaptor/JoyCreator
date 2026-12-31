//! What this program itself took away or renamed in a folder, for other programs that keep copies of its files. And what is Joy Creator's own.
use super::*;
use joyportal_sync::{core::Place as At, engine::Disk};

fn two(name: &str, first: &[(&str, &[u8])]) -> (Place, Dev, Dev, Fid, Cable) {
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
/// Where it lay and where it went, in the order in which it was done; what was done together, by name.
fn went(d: &Dev, f: &Fid) -> Vec<(String, Option<String>)> { let mut v: Vec<_> = d.hub.traces(f).unwrap().done; v.sort_by(|a, b| (a.0, &a.1.path).cmp(&(b.0, &b.1.path))); v.into_iter().map(|t| (t.1.path, t.1.to)).collect() }
fn pairs(v: &[(&str, &str)]) -> Vec<(String, Option<String>)> { v.iter().map(|x| (x.0.into(), (!x.1.is_empty()).then(|| x.1.into()))).collect() }
fn since_1970(t: std::time::SystemTime) -> i64 { t.duration_since(std::time::UNIX_EPOCH).unwrap().as_nanos() as i64 }

#[test]
fn t1_what_it_did_here() {
    let (r, a, b, f, c) = two("t1", &[("gone.json", b"gone"), ("old.json", b"old name"), ("caps.json", b"caps"), ("Set/a.json", b"a"), ("Set/b.json", b"b"), ("twice.json", b"twice"), ("both.json", b"both"), ("mine.json", b"mine"), ("moved.json", b"moved"), ("new.json", b"new")]);
    assert_eq!((went(&a, &f), went(&b, &f)), (vec![], vec![]), "the first copy takes nothing away");
    let time = since_1970(fs::metadata(b.at.join("gone.json")).unwrap().modified().unwrap());
    // on the phone itself: none of it is this program's doing, there. On the laptop it is
    fs::remove_file(b.at.join("mine.json")).unwrap();
    fs::rename(b.at.join("moved.json"), b.at.join("here.json")).unwrap();
    put(&b, "new.json", b"changed here");
    calm(&[&a, &b], &f, 20);
    assert_eq!(went(&b, &f), vec![]);
    assert_eq!(went(&a, &f), pairs(&[("mine.json", ""), ("moved.json", "here.json")]));
    // elsewhere: deleted, renamed, only its capitals, a whole folder
    let before = since_1970(std::time::SystemTime::now());
    fs::remove_file(a.at.join("gone.json")).unwrap();
    calm(&[&a, &b], &f, 20);
    let t = b.hub.traces(&f).unwrap();
    assert_eq!((t.root.clone(), t.done.len(), t.coming.len()), (b.at.clone(), 1, 0));
    assert!(before < t.done[0].0 && t.done[0].0 <= t.until && t.until <= since_1970(std::time::SystemTime::now()));
    assert_eq!((t.done[0].1.size, t.done[0].1.mtime), (4, time), "the time that it had on this disk");
    fs::rename(a.at.join("old.json"), a.at.join("later.json")).unwrap();
    calm(&[&a, &b], &f, 20);
    fs::rename(a.at.join("caps.json"), a.at.join("Caps.json")).unwrap();
    until("the capitals", 20, || went(&b, &f).len() == 3);
    fs::rename(a.at.join("Set"), a.at.join("Sets")).unwrap();
    calm(&[&a, &b], &f, 20);
    let mut all = vec![("gone.json", ""), ("old.json", "later.json"), ("caps.json", "Caps.json"), ("Set/a.json", "Sets/a.json"), ("Set/b.json", "Sets/b.json")];
    assert_eq!(went(&b, &f), pairs(&all));
    // renamed and then deleted, while it was there for both and in one go
    fs::rename(a.at.join("twice.json"), a.at.join("second.json")).unwrap();
    until("the new name", 20, || b.at.join("second.json").exists());
    fs::remove_file(a.at.join("second.json")).unwrap();
    calm(&[&a, &b], &f, 20);
    c.cut.store(true, Relaxed);
    ms(300);
    fs::rename(a.at.join("both.json"), a.at.join("other.json")).unwrap();
    ms(500);
    fs::remove_file(a.at.join("other.json")).unwrap();
    ms(500);
    let _c = cable(&a, &b, 0);
    until("gone", 20, || !b.at.join("both.json").exists());
    calm(&[&a, &b], &f, 20);
    all.extend([("twice.json", "second.json"), ("second.json", ""), ("both.json", "")]);
    assert_eq!(went(&b, &f), pairs(&all));
    // changed and renamed is renamed; and something else is there under the old name again
    put(&a, "Caps.json", b"changed too");
    fs::rename(a.at.join("Caps.json"), a.at.join("caps2.json")).unwrap();
    until("changed too", 20, || fs::read(b.at.join("caps2.json")).is_ok_and(|x| x == b"changed too"));
    calm(&[&a, &b], &f, 20);
    let is = went(&b, &f);
    assert!(is.contains(&("Caps.json".into(), Some("caps2.json".into()))) && !is.contains(&("Caps.json".into(), None)), "{is:?}");
    // paused: nothing is said, and what was said last still holds
    b.hub.pause(&f, true).unwrap();
    until("paused", 10, || st(&b, &f).now == Now::Paused);
    assert_eq!(b.hub.traces(&f), None);
    b.hub.pause(&f, false).unwrap();
    until("again", 20, || b.hub.traces(&f).is_some());
    assert_eq!(went(&b, &f), is);
    // and it is still known after a restart
    b.hub.stop();
    assert_eq!((b.hub.traces(&f), b.hub.all_folders().is_none(), b.hub.folders().len()), (None, true, 0), "closed is not given up");
    let b = dev(&r.0, 2, "Phone");
    until("said again", 20, || b.hub.traces(&f).is_some());
    assert_eq!((went(&b, &f), b.hub.all_folders().unwrap().len()), (is, 1));
    a.hub.stop();
    b.hub.stop();
}

/// A new file that is taken back by "put back" on this very device is taken away by this program, and so is an answer to a question.
#[test]
fn t2_put_back_and_answers() {
    let (_r, a, b, f, _c) = two("t2", &[("one.json", b"one"), ("two.json", b"two")]);
    put(&a, "more.json", b"more");
    fs::remove_file(a.at.join("one.json")).unwrap();
    calm(&[&a, &b], &f, 20);
    assert_eq!(went(&b, &f), pairs(&[("one.json", "")]));
    let n = b.hub.diary(&f, None, 1)[0].n;
    assert_eq!(b.hub.put_back(&f, n, None).unwrap().back, 2);
    until("put back", 20, || !b.at.join("more.json").exists() && b.at.join("one.json").exists());
    calm(&[&a, &b], &f, 20);
    assert_eq!(went(&b, &f), pairs(&[("one.json", ""), ("more.json", "")]));
    assert_eq!(went(&a, &f), pairs(&[("more.json", "")]));
    // two versions of one file, and the person on this device keeps one of them
    b.hub.pause(&f, true).unwrap();
    until("paused", 10, || st(&b, &f).now == Now::Paused);
    put(&a, "two.json", b"from the laptop");
    put(&b, "two.json", b"from the phone");
    ms(700);
    b.hub.pause(&f, false).unwrap();
    until("two versions", 20, || st(&b, &f).doubles.len() == 1 && tree(&b.at).values().filter(|v| v.starts_with(b"from")).count() == 2);
    calm(&[&a, &b], &f, 20);
    let (before, d) = (tree(&b.at), st(&b, &f).doubles[0].clone());
    assert!(b.hub.keep_other(&f, &d).is_some());
    until("one version", 20, || tree(&b.at).values().filter(|v| v.starts_with(b"from")).count() == 1);
    calm(&[&a, &b], &f, 20);
    // of the two names one is gone, and that is said on the device where it was chosen too
    let missing: Vec<String> = before.keys().filter(|k| !b.at.join(k).exists()).cloned().collect();
    assert_eq!(missing.len(), 1);
    assert!(went(&b, &f).iter().any(|t| t.0 == missing[0]), "{missing:?}: {:?}", went(&b, &f));
    assert!(b.at.join("two.json").exists(), "the one that stays takes the plain name");
    a.hub.stop();
    b.hub.stop();
}

/// A device that already has files takes part: what is renamed there at the very beginning is no news for a person, but it is said.
#[test]
fn t5_two_that_had_files_already() {
    let r = place("t5");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for (d, x) in [(&a, "the laptop's"), (&b, "the phone's")] {
        for n in ["one.json", "Set/two.json", "three.json"] { put(d, n, format!("{x} {n}").as_bytes()); }
        put(d, "same.json", b"same");
    }
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(rested(&b), &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 30);
    ms(700);
    let mut stepped = 0;
    for (d, x) in [(&a, "the laptop's"), (&b, "the phone's")] {
        let is = went(d, &f);
        for n in ["one.json", "Set/two.json", "three.json"] {
            // where the file that lay here under this name lies now
            let own = format!("{x} {n}").into_bytes();
            let at = tree(&d.at).into_iter().find(|t| t.1 == own).unwrap().0;
            let said: Vec<_> = is.iter().filter(|t| t.0 == n).collect();
            if at == n { assert!(said.is_empty(), "{}: {is:?}", d.name); } else { stepped += 1; assert_eq!(said, [&(n.to_string(), Some(at))], "{}", d.name); }
        }
        assert!(is.iter().all(|t| t.1.is_some()), "nothing was taken away: {is:?}");
    }
    assert_eq!(stepped, 3);
    a.hub.stop();
    b.hub.stop();
}

/// The power fails after a step was written down, and the notebook does not know of it: it was done all the same.
#[test]
fn t6_a_page_that_the_notebook_does_not_know() {
    use joyportal_sync::diary::{Notes, Trace};
    let (r, a, b, f, _c) = two("t6", &[("one.json", b"one"), ("two.json", b"two")]);
    fs::remove_file(a.at.join("one.json")).unwrap();
    calm(&[&a, &b], &f, 20);
    let before = went(&b, &f);
    assert_eq!(before, pairs(&[("one.json", "")]));
    a.hub.stop();
    b.hub.stop();
    let open = || RealDisk::open(&b.at, f, &r.0.join("Phone-app").join(format!("{}.count", hex(&f)))).unwrap();
    let last = Trace { path: "two.json".into(), to: Some("three.json".into()), size: 3, mtime: 7 };
    let (core, _, mut disk) = open();
    let pages = core.pages;
    disk.note(pages + 1, &[], &[], Notes::default()).unwrap();
    disk.note(pages + 2, &[], std::slice::from_ref(&last), Notes::default()).unwrap();
    drop(disk);
    // The next start finds it done and says it again: it stands there once. What is done later is told each time.
    let (_, _, mut disk) = open();
    disk.note(pages + 1, &[], std::slice::from_ref(&last), Notes::default()).unwrap();
    assert_eq!(disk.traces.len(), 2);
    drop(disk);
    for _ in 0..3 {
        let (core, _, disk) = open();
        assert_eq!((core.pages, disk.traces.len(), &disk.traces[1].1), (pages, 2, &last));
    }
    let (mut core, plans, mut disk) = open();
    disk.save(&mut core, &plans, false).unwrap();
    disk.note(pages + 4, &[], std::slice::from_ref(&last), Notes::default()).unwrap();
    assert_eq!(disk.traces.len(), 3);
}

/// Joy Creator's own things stay where they are, in any capitals and at any depth.
#[test]
fn t3_joy_creators_own() {
    let own = [".joycreator/index.json", "Books/.JoyCreator/Trash/old.json", ".joycreator/tmp/half"];
    let (_r, a, b, f, _c) = two("t3", &[("a.json", b"a"), (own[0], b"the laptop's list"), (own[1], b"trash"), (own[2], b"half")]);
    assert_eq!(st(&a, &f).files, 1);
    assert_eq!(a.hub.count(&a.at, &[]).files, 1);
    assert_eq!(tree(&b.at).keys().collect::<Vec<_>>(), ["a.json"]);
    put(&b, own[0], b"the phone's list");
    put(&a, own[2], b"half and half");
    fs::remove_dir_all(a.at.join("Books")).unwrap();
    put(&a, "b.json", b"b");
    until("b", 20, || b.at.join("b.json").exists());
    ms(1500);
    assert_eq!((fs::read(a.at.join(own[0])).unwrap(), fs::read(b.at.join(own[0])).unwrap()), (b"the laptop's list".to_vec(), b"the phone's list".to_vec()));
    for d in [&a, &b] { let s = st(d, &f); assert_eq!((s.files, s.vanished.len(), s.doubles.len(), s.stuck.len(), s.now), (2, 0, 0, 0, Now::Same), "{}", d.name); }
    assert!(!b.at.join(own[2]).exists());
    a.hub.stop();
    b.hub.stop();
}

/// An earlier version kept them: then they are forgotten, and not deleted anywhere.
#[test]
fn t4_known_from_before() {
    let (r, a, b, f, c) = two("t4", &[("a.json", b"a"), ("xjoycreator/index.json", b"list"), ("xjoycreator/Trash/old.json", b"old"), ("xjoycreator/Trash/older.json", b"older")]);
    assert_eq!(st(&b, &f).files, 4);
    drop(c);
    a.hub.stop();
    b.hub.stop();
    // as if that folder had had this name all along
    for d in [&a, &b] {
        fs::rename(d.at.join("xjoycreator"), d.at.join(".joycreator")).unwrap();
        let (mut core, _, mut disk) = RealDisk::open(&d.at, f, &r.0.join(format!("{}-app", d.name)).join(format!("{}.count", hex(&f)))).unwrap();
        let new = |p: &str| p.replace("xjoycreator", ".joycreator");
        for (id, x) in &mut core.recs { for p in &mut x.place.live { let (At::At { path, .. } | At::Gone { path, .. }) = &mut p.1; *path = new(path); } core.new_recs.insert(*id); }
        for (k, mut e) in std::mem::take(&mut core.index) { e.path = new(&e.path); core.new_index.insert(k.clone()); core.new_index.insert(new(&k)); core.index.insert(new(&k), e); }
        core.dirs = std::mem::take(&mut core.dirs).into_iter().map(|(k, v)| (new(&k), (new(&v.0), v.1))).collect();
        assert_eq!(core.index.keys().filter(|k| k.starts_with(".joycreator/")).count(), 3);
        disk.save(&mut core, &[], true).unwrap();
    }
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    let _c = cable(&a, &b, 0);
    calm(&[&a, &b], &f, 30);
    fs::remove_file(a.at.join(".joycreator/index.json")).unwrap();
    put(&b, "b.json", b"b");
    until("b", 20, || a.at.join("b.json").exists());
    ms(1500);
    for d in [&a, &b] {
        let s = st(d, &f);
        assert_eq!((s.files, s.vanished.len(), s.stuck.len(), s.now), (2, 0, 0, Now::Same), "{}", d.name);
        assert_eq!(fs::read(d.at.join(".joycreator/Trash/old.json")).unwrap(), b"old");
        assert_eq!(went(d, &f), vec![]);
        assert!(d.hub.history(&f, "", None, 10).is_empty() && d.hub.diary(&f, None, 10).iter().all(|h| h.deleted == 0));
    }
    assert!(b.at.join(".joycreator/index.json").exists() && !a.at.join(".joycreator/index.json").exists());
    a.hub.stop();
    b.hub.stop();
}
