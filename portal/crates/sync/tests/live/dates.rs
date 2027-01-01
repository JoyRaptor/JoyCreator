//! Every file keeps its own date, also when another one holds the same.
use super::*;
use joyportal_sync::core::Flaw;
use joyportal_sync::engine::Disk;

const DAY: u64 = 86_400;
fn date(root: &Path, p: &str, days: u64) { fs::File::options().write(true).open(root.join(p)).unwrap().set_modified(std::time::UNIX_EPOCH + Duration::from_secs(1_600_000_000 + days * DAY)).unwrap(); }
/// In days, as it was given; -1 if the file is not there.
fn day(root: &Path, p: &str) -> i64 { fs::metadata(root.join(p)).and_then(|m| m.modified()).map_or(-1, |t| (t.duration_since(std::time::UNIX_EPOCH).unwrap().as_secs() as i64 - 1_600_000_000) / DAY as i64) }
fn days(root: &Path, all: &[(String, u64)]) -> Vec<(String, i64)> { all.iter().map(|(p, _)| (p.clone(), day(root, p))).collect() }
fn wanted(all: &[(String, u64)]) -> Vec<(String, i64)> { all.iter().map(|(p, d)| (p.clone(), *d as i64)).collect() }
fn ms(n: u64) { std::thread::sleep(Duration::from_millis(n)); }

/// Three small ones, one of a few MB and an empty one, each five times.
fn twins(d: &Dev, dir: &str, from: u64) -> Vec<(String, u64)> {
    let mut out = vec![];
    for (k, n) in [3000usize, 3001, 40_000, 5_000_000, 0].into_iter().enumerate() {
        for i in 0..5u64 {
            let p = format!("{dir}/{k} {i}.bin");
            put(d, &p, &stuff(k as u64, n));
            // the first by name is neither the oldest nor the newest
            let at = from + 7 * k as u64 + (i * 3 + 2) % 5;
            date(&d.at, &p, at);
            out.push((p, at));
        }
    }
    out
}

#[test]
fn d1_equal_files_keep_their_own_dates() {
    let r = place("dates1");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    let mut all = twins(&a, "there", 10);
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 40);
    assert_eq!(days(&b.at, &all), wanted(&all));
    // The other way, and now a twin of each lies there already.
    b.hub.pause(&f, true).unwrap();
    until("paused", 10, || b.hub.state(&f).unwrap().now == Now::Paused);
    all.extend(twins(&b, "back", 200));
    ms(700);
    b.hub.pause(&f, false).unwrap();
    until("they come", 40, || a.at.join("back/4 4.bin").exists());
    calm(&[&a, &b], &f, 40);
    assert_eq!((days(&a.at, &all), days(&b.at, &all)), (wanted(&all), wanted(&all)));
    // Another name, and new contents that another file holds already.
    fs::rename(a.at.join("there/0 1.bin"), a.at.join("there/other.bin")).unwrap();
    let at = all.iter().position(|x| x.0 == "there/0 1.bin").unwrap();
    all[at].0 = "there/other.bin".into();
    put(&a, "there/1 1.bin", &stuff(2, 40_000));
    date(&a.at, "there/1 1.bin", 400);
    all.iter_mut().find(|x| x.0 == "there/1 1.bin").unwrap().1 = 400;
    until("both are there", 30, || b.at.join("there/other.bin").exists() && fs::metadata(b.at.join("there/1 1.bin")).is_ok_and(|m| m.len() == 40_000));
    calm(&[&a, &b], &f, 30);
    until("the dates", 20, || days(&b.at, &all) == wanted(&all));
    // Deleted, and brought back from what is kept.
    fs::remove_file(a.at.join("there/2 3.bin")).unwrap();
    until("deleted", 20, || !b.at.join("there/2 3.bin").exists());
    calm(&[&a, &b], &f, 20);
    let n = b.hub.diary(&f, None, 1)[0].n;
    assert_eq!(b.hub.put_back(&f, n, Some(&["there/2 3.bin".to_string()])).unwrap().back, 1);
    until("brought back", 20, || a.at.join("there/2 3.bin").exists() && b.at.join("there/2 3.bin").exists());
    calm(&[&a, &b], &f, 20);
    assert_eq!((days(&a.at, &all), days(&b.at, &all)), (wanted(&all), wanted(&all)));
    a.hub.stop();
    b.hub.stop();
}

/// An earlier version put files in place with the date of another one. That is set right by itself, and is never taken for a change.
#[test]
fn d2_wrong_dates_are_set_right_and_never_travel() {
    let r = place("dates2");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    let all = twins(&a, "x", 10);
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 40);
    let entries = b.hub.diary(&f, None, 9).len();
    drop(c);
    b.hub.stop();
    let open = || RealDisk::open(&b.at, f, &r.0.join("Laptop-app").join(format!("{}.count", hex(&f)))).unwrap();
    // As it was left: the file has the date of its twin, and the notebook knows both that and the right one.
    let wrong = |p: &str| p.ends_with("1.bin") || p.ends_with("3.bin");
    let (mut core, plans, mut disk) = open();
    for (p, d) in all.iter().filter(|x| wrong(&x.0)) {
        date(&b.at, p, d + 60);
        let s = disk.stat(p).unwrap().unwrap();
        let k = core.index.iter().find(|e| e.1.path == *p).unwrap().0.clone();
        core.index.get_mut(&k).unwrap().stat = s;
        core.new_index.insert(k);
    }
    disk.save(&mut core, &plans, true).unwrap();
    drop(disk);
    // The version that did it, started again: it looks through everything, and takes nothing for a change.
    let (mut core, plans, disk) = open();
    core.flaw = Flaw(112);
    let before = core.recs.clone();
    let mut e = joyportal_sync::engine::Engine::open(core, plans, disk, 77 << 8).unwrap();
    e.scan(0).unwrap();
    assert!(before == e.core.recs, "a wrong date was taken for a change");
    assert!(days(&b.at, &all) != wanted(&all), "nothing was wrong");
    drop(e);
    // This version: right again without a word from the other device, which is away.
    let b = dev(&r.0, 2, "Laptop");
    until("the dates are right", 20, || days(&b.at, &all) == wanted(&all));
    let c = cable(&a, &b, 0);
    calm(&[&a, &b], &f, 20);
    ms(1500);
    assert_eq!((days(&a.at, &all), days(&b.at, &all)), (wanted(&all), wanted(&all)));
    assert_eq!(b.hub.diary(&f, None, 9).len(), entries, "it is no news");
    assert!(c.sent.load(Relaxed) < 1_000_000, "nothing was sent again");
    // What a person does to a date still counts.
    date(&b.at, "x/0 0.bin", 900);
    until("his date travels", 20, || day(&a.at, "x/0 0.bin") == 900);
    a.hub.stop();
    b.hub.stop();
}
