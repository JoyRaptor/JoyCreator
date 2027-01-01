//! The fifth independent review, fifth part.
use super::*;
use super::review5::{alone, jpg, list, locked, ms, pair};
use super::review2::question;
use joyportal_sync::diary::What;

fn is(d: &Dev, p: &str, x: &[u8]) -> bool { fs::read(d.at.join(p)).is_ok_and(|y| y == x) }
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

/// A program locks a picture every 0.7 seconds. How many have gone over when the question comes, and do all come back?
#[test]
fn z1_slowly() {
    let (_r, a, b, f, _c) = photos("z1", 100);
    for i in 0..70 { put(&a, &format!("P/{i}.jpg"), &locked(i)); ms(700); }
    until("the question", 20, || !st(&b, &f).vanished.is_empty());
    ms(3000);
    let v = st(&b, &f).vanished[0].clone();
    let n = |d: &Dev| (0..70).filter(|i| is(d, &format!("P/{i}.jpg"), &locked(*i))).count();
    println!("asked {:?}, ruined on the phone {}", (v.files, v.damaged, v.earlier), n(&b));
    assert_eq!((v.files, v.damaged, v.earlier), (21, 21, 49));
    b.hub.allow(&f, &v, false);
    calm(&[&a, &b], &f, 40);
    println!("after \"put them back\": ruined on the laptop {}, on the phone {}\n{}", n(&a), n(&b), list(&b, &f));
    let left = n(&b);
    if let Some(h) = b.hub.diary(&f, None, 9).iter().find(|h| h.changed > 20) { println!("{:?}", b.hub.put_back(&f, h.n, None).map(|p| (p.back, p.since, p.coming))); let t = Instant::now(); while n(&a) + n(&b) > 0 && t.elapsed() < Duration::from_secs(20) { ms(100); } calm(&[&a, &b], &f, 40); println!("after undoing it: {} {}", n(&a), n(&b)); }
    let end = n(&a) + n(&b);
    stops(&[&a, &b]);
    assert_eq!((left, end), (49, 0), "still ruined after \"put them back\", which is said to be about the other 21; and after undoing the entry too");
}

/// "It was meant" by mistake. Then the entry is undone, and that again.
#[test]
fn z2_meant_by_mistake() {
    let (_r, a, b, f, _c) = photos("z2", 100);
    for i in 0..60 { put(&a, &format!("P/{i}.jpg"), &locked(i)); }
    let v = question(&b, &f, 60);
    b.hub.allow(&f, &v, true);
    let n = |d: &Dev| (0..60).filter(|i| is(d, &format!("P/{i}.jpg"), &locked(*i))).count();
    until("they go over", 30, || n(&b) == 60);
    calm(&[&a, &b], &f, 30);
    println!("laptop:\n{}phone:\n{}", list(&a, &f), list(&b, &f));
    let h = b.hub.diary(&f, None, 1).remove(0);
    println!("{:?}", b.hub.put_back(&f, h.n, None).map(|p| (p.back, p.since, p.coming)));
    until("good again", 30, || n(&a) + n(&b) == 0);
    calm(&[&a, &b], &f, 30);
    println!("{}", list(&b, &f));
    assert_eq!((st(&a, &f).vanished.len(), st(&b, &f).vanished.len()), (0, 0));
    stops(&[&a, &b]);
}

/// Of a file with two versions somebody deletes one on the phone, and wants it back: on the phone, or on the laptop.
#[test]
fn z3_one_of_two_versions() {
    let mut bad = vec![];
    for round in 0..4 {
        let (_r, a, b, f, c) = pair(&format!("z3-{round}"), &[("x.md", b"x")]);
        c.cut.store(true, Relaxed);
        alone(&a, &f);
        alone(&b, &f);
        put(&a, "one.md", b"from the laptop");
        put(&b, "one.md", b"from the phone");
        ms(1500);
        let _c = cable(&a, &b, 0);
        until("two of them", 20, || [&a, &b].iter().all(|d| tree(&d.at).len() == 3));
        calm(&[&a, &b], &f, 20);
        let before = tree(&a.at);
        let second = before.keys().find(|k| k.contains("(from")).unwrap().clone();
        let which = if round % 2 == 0 { "one.md" } else { &second };
        fs::remove_file(b.at.join(which)).unwrap();
        until("one of them", 20, || [&a, &b].iter().all(|d| tree(&d.at).len() == 2));
        calm(&[&a, &b], &f, 20);
        let d = if round < 2 { &b } else { &a };
        println!("{which} ({}) deleted on the phone; left {:?}. The list on the {}:\n{}", String::from_utf8_lossy(&before[which]), tree(&a.at).keys(), d.name, list(d, &f));
        let all = d.hub.diary(&f, None, 9);
        // made and deleted here within two minutes: that is nothing, and only the old files of the other device have it
        let Some(h) = all.iter().find(|h| h.deleted > 0) else {
            assert_eq!(round, 0);
            assert!(a.hub.history(&f, "", None, 99).iter().any(|o| o.past.hash == *blake3::hash(&before[which]).as_bytes()), "not even there");
            stops(&[&a, &b]);
            continue;
        };
        let gone: Vec<String> = h.names.iter().filter(|n| n.1 == What::Deleted).map(|n| n.0.clone()).collect();
        println!("   put back {}: {:?}", all.iter().position(|x| x.n == h.n).unwrap(), d.hub.put_back(&f, h.n, Some(&gone)));
        ms(1500);
        calm(&[&a, &b], &f, 20);
        let (x, y) = (tree(&a.at), tree(&b.at));
        println!("   now {:?}", x.iter().map(|x| (x.0, String::from_utf8_lossy(x.1))).collect::<Vec<_>>());
        if x != y || !before.values().all(|v| x.values().any(|w| w == v)) { bad.push((which.to_string(), d.name)); }
        stops(&[&a, &b]);
    }
    assert!(bad.is_empty(), "not both versions are there again: {bad:?}");
}

/// The same in a sitting of its own, two minutes later: `which` is deleted on the phone and put back by its name on one of the devices.
fn two_versions_later(name: &str, plain: bool, on_phone: bool) {
    let (_r, a, b, f, c) = pair(name, &[("x.md", b"x")]);
    c.cut.store(true, Relaxed);
    alone(&a, &f);
    alone(&b, &f);
    put(&a, "one.md", b"from the laptop");
    put(&b, "one.md", b"from the phone");
    ms(1500);
    let _c = cable(&a, &b, 0);
    until("two of them", 20, || [&a, &b].iter().all(|d| tree(&d.at).len() == 3));
    calm(&[&a, &b], &f, 20);
    let before = tree(&a.at);
    let which = if plain { "one.md".to_string() } else { before.keys().find(|k| k.contains("(from")).unwrap().clone() };
    ms(125_000);
    fs::remove_file(b.at.join(&which)).unwrap();
    until("one of them", 20, || [&a, &b].iter().all(|d| tree(&d.at).len() == 2));
    calm(&[&a, &b], &f, 20);
    let d = if on_phone { &b } else { &a };
    let mut said = format!("{name}: {which} ({}) deleted on the phone. The list on the {}:\n{}", String::from_utf8_lossy(&before[&which]), d.name, list(d, &f));
    let h = d.hub.diary(&f, None, 9).into_iter().find(|h| h.deleted > 0).unwrap();
    said += &format!("   put back only what was deleted: {:?}\n", d.hub.put_back(&f, h.n, Some(&h.names.iter().filter(|x| x.1 == What::Deleted).map(|x| x.0.clone()).collect::<Vec<_>>())));
    ms(3000);
    calm(&[&a, &b], &f, 20);
    let t = tree(&a.at);
    println!("{said}   now {:?}", t.iter().map(|x| (x.0, String::from_utf8_lossy(x.1))).collect::<Vec<_>>());
    let by = h.device;
    stops(&[&a, &b]);
    assert!(before.values().all(|v| t.values().any(|w| w == v)) && (by == 2 || by == 0 && !on_phone), "nobody touched anything since, and it does not come back; said to be done by {by}, and it was 2");
}
#[test]
#[ignore]
fn z5a_later() { two_versions_later("z5a", true, true); }
#[test]
#[ignore]
fn z5b_later() { two_versions_later("z5b", true, false); }
#[test]
#[ignore]
fn z5c_later() { two_versions_later("z5c", false, true); }
#[test]
#[ignore]
fn z5d_later() { two_versions_later("z5d", false, false); }

/// The app is started again, and then the person renames a folder that everybody has had for long.
fn folder_after_start(name: &str, apart: bool, again: bool) {
    let (r, a, b, f, c) = photos(name, 60);
    let (mut a, mut c) = (a, c);
    if again {
        a.hub.stop();
        drop(a);
        a = dev(&r.0, 1, "Laptop");
        c.cut.store(true, Relaxed);
        if !apart { c = cable(&a, &b, 0); calm(&[&a, &b], &f, 30); } else { until("known", 20, || st(&a, &f).files == 60); ms(1000); }
    } else if apart { c.cut.store(true, Relaxed); alone(&a, &f); }
    fs::rename(a.at.join("P"), a.at.join("Holiday")).unwrap();
    ms(2500);
    if apart { c = cable(&a, &b, 0); }
    // not a fixed time: on a busy machine five seconds were too short
    let t = Instant::now();
    while t.elapsed() < wait(30) && !b.hub.diary(&f, None, 9).iter().any(|h| h.renamed == 60) { ms(50); }
    println!("{name}: asked {:?} {:?}; phone:\n{}", st(&a, &f).vanished.first().map(|v| v.files), st(&b, &f).vanished.first().map(|v| v.files), list(&b, &f));
    let h = b.hub.diary(&f, None, 9);
    drop(c);
    stops(&[&a, &b]);
    assert!(h.iter().any(|h| h.renamed == 60), "it was renamed");
}
#[test]
fn z4_folder_after_a_start() { folder_after_start("z4", false, true); }
#[test]
fn z4b_folder_after_a_start_and_apart() { folder_after_start("z4b", true, true); }
#[test]
fn z4c_control() { folder_after_start("z4c", true, false); }
