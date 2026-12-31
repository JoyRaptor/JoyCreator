//! The fifth independent review, third part.
use super::*;
use super::review5::{alone, jpg, list, ms, pair};
use super::review2::question;

fn is(d: &Dev, p: &str, x: &[u8]) -> bool { fs::read(d.at.join(p)).is_ok_and(|y| y == x) }
fn names(d: &Dev) -> Vec<String> { tree(&d.at).into_keys().collect() }

/// Of a file with two versions somebody deletes one by mistake, and wants it back from the list, at once.
#[test]
fn x1_one_of_two_versions_deleted() {
    let (_r, a, b, f, c) = pair("x1", &[("x.md", b"x")]);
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
    let mut wrong = vec![];
    for p in ["one.md", &second] {
        fs::remove_file(a.at.join(p)).unwrap();
        until("one of them", 20, || [&a, &b].iter().all(|d| tree(&d.at).len() == 2));
        calm(&[&a, &b], &f, 20);
        for d in [&a, &b] {
            println!("{p} was deleted on the laptop. {}:\n{}", d.name, list(d, &f));
            let h = d.hub.diary(&f, None, 9).into_iter().find(|h| h.deleted > 0);
            if let Some(h) = h { let r = d.hub.put_back(&f, h.n, None).unwrap(); println!("   put back: {r:?}"); if r.back == 0 { wrong.push((p.to_string(), d.name)); } else { ms(1500); calm(&[&a, &b], &f, 20); println!("   {:?}", names(d)); break; } }
        }
        // once more from the beginning
        let old = b.hub.history(&f, "", None, 99).into_iter().find(|o| o.past.hash == *blake3::hash(&before[p]).as_bytes());
        if tree(&a.at).len() == 2 { if let Some(o) = old { b.hub.bring_back(&f, o.n); ms(1500); calm(&[&a, &b], &f, 20); } }
        println!("now {:?}", names(&a));
        if tree(&a.at).len() != 3 { break; }
    }
    stops(&[&a, &b]);
    assert!(wrong.is_empty(), "nobody has touched it since, and it cannot be put back: {wrong:?}");
}

/// The same, more than two minutes later: a sitting of its own, in which nothing else happened.
#[test]
#[ignore]
fn x1b_one_of_two_versions_deleted_later() {
    let (_r, a, b, f, c) = pair("x1b", &[("x.md", b"x")]);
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
    ms(125_000);
    fs::remove_file(a.at.join("one.md")).unwrap();
    until("one of them", 20, || [&a, &b].iter().all(|d| tree(&d.at).len() == 2));
    calm(&[&a, &b], &f, 20);
    println!("laptop:\n{}phone:\n{}", list(&a, &f), list(&b, &f));
    let mut r = vec![];
    for d in [&a, &b] {
        let h = d.hub.diary(&f, None, 9).into_iter().find(|h| h.deleted > 0).unwrap();
        r.push(d.hub.put_back(&f, h.n, Some(&["one.md".to_string()])).unwrap());
        println!("{}: {:?}", d.name, r.last().unwrap());
    }
    ms(1500);
    println!("{:?}", names(&a));
    let t = tree(&a.at);
    stops(&[&a, &b]);
    assert!(t.values().collect::<std::collections::BTreeSet<_>>() == before.values().collect(), "it was deleted a moment ago, nobody has touched it since, and it does not come back: {r:?}");
}

/// The laptop makes a picture and a copy of it. The phone deletes the copy. A tablet that was away: who does it say made the picture?
#[test]
fn x2_who_made_it() {
    let r = place("x2");
    let (a, b, c) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"), dev(&r.0, 3, "Tablet"));
    put(&a, "x.md", b"x");
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2, 3]).unwrap();
    let (_ab, ac) = (cable(&a, &b, 0), cable(&a, &c, 0));
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    c.hub.accept(&offered(&c, &f), &c.at).unwrap();
    calm(&[&a, &b, &c], &f, 40);
    ms(700);
    ac.cut.store(true, Relaxed);
    until("away", 10, || !st(&c, &f).with.iter().any(|w| w.here));
    put(&a, "sea.jpg", &jpg(1));
    put(&a, "sea - copy.jpg", &jpg(1));
    until("both on the phone", 10, || is(&b, "sea.jpg", &jpg(1)) && is(&b, "sea - copy.jpg", &jpg(1)));
    ms(700);
    fs::remove_file(b.at.join("sea - copy.jpg")).unwrap();
    until("the copy is gone", 10, || !a.at.join("sea - copy.jpg").exists());
    ms(500);
    let _ac = cable(&a, &c, 0);
    calm(&[&a, &b, &c], &f, 30);
    println!("laptop:\n{}phone:\n{}tablet:\n{}", list(&a, &f), list(&b, &f), list(&c, &f));
    let h = c.hub.diary(&f, None, 9);
    stops(&[&a, &b, &c]);
    let who = h.iter().find(|h| h.names.iter().any(|n| n.0 == "sea.jpg")).map(|h| h.device);
    assert_eq!(who, Some(1), "the laptop made it");
}

/// An export first empties all 60 pictures and then fills them, one after the other.
#[test]
fn x3_emptied_and_filled() {
    let r = place("x3");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..100 { put(&a, &format!("P/{i}.jpg"), &jpg(i)); }
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    ms(700);
    for i in 0..60 { put(&a, &format!("P/{i}.jpg"), b""); }
    ms(1500);
    println!("while it works: {:?}", st(&b, &f).vanished.first().map(|v| (v.files, v.damaged)));
    for i in 0..60 { put(&a, &format!("P/{i}.jpg"), &jpg(1000 + i)); }
    until("all of them", 30, || (0..60).all(|i| is(&b, &format!("P/{i}.jpg"), &jpg(1000 + i))));
    calm(&[&a, &b], &f, 20);
    println!("afterwards: {:?}\n{}", st(&b, &f).vanished, list(&b, &f));
    stops(&[&a, &b]);
}

/// Many pictures vanish, and "put them back" is the answer. How large does the list of what happened get by that?
fn list_size(name: &str, n: usize, size: usize, speed: u64) -> u64 {
    let r = place(name);
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..n { let mut x = jpg(i); x.extend(stuff(i as u64, size)); put(&a, &format!("Camera/2026/IMG_{i:05}.jpg"), &x); }
    put(&a, "x.md", b"x");
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    println!("first copy {:?}", calm(&[&a, &b], &f, 600));
    ms(1000);
    // over a line like a real one the pictures come one after the other
    let _d = if speed > 0 { _c.cut.store(true, Relaxed); alone(&a, &f); alone(&b, &f); Some(cable(&a, &b, speed)) } else { None };
    calm(&[&a, &b], &f, 60);
    let at = a.at.join(".joy-portal/diary");
    let before = fs::metadata(&at).unwrap().len();
    fs::remove_dir_all(a.at.join("Camera")).unwrap();
    let v = question(&a, &f, n);
    let t = Instant::now();
    assert!(a.hub.allow(&f, &v, false));
    until("back", 600, || a.at.join("Camera/2026").read_dir().is_ok_and(|d| d.count() == n));
    calm(&[&a, &b], &f, 60);
    let after = fs::metadata(&at).unwrap().len();
    println!("{n} pictures of {size}: back after {:?}; the list grew from {before} to {after} bytes, the notebook has {}; the entries:\n{}", t.elapsed(), fs::metadata(a.at.join(".joy-portal/notebook")).unwrap().len(), list(&a, &f));
    stops(&[&a, &b]);
    after - before
}
#[test]
#[ignore]
fn x4_how_large_the_list_gets() {
    let (one, two) = (list_size("x4a", get("N", 500) as usize, 50_000, get("SPEED", 0)), list_size("x4b", 2 * get("N", 500) as usize, 50_000, get("SPEED", 0)));
    println!("{one} and for twice as many {two}");
    assert!(two < 3 * one && two < 5_000_000, "it grows with the square of the number");
}

/// The same with what was left out and is taken in again.
#[test]
#[ignore]
fn x5_left_out_and_taken_in() {
    let r = place("x5");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    let n = get("N", 1000) as usize;
    for i in 0..n { let mut x = jpg(i); x.extend(stuff(i as u64, 50_000)); put(&a, &format!("Camera/2026/IMG_{i:05}.jpg"), &x); }
    put(&a, "x.md", b"x");
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    b.hub.leave_out(&f, vec!["*.jpg".into()]).unwrap();
    until("x", 20, || b.at.join("x.md").exists());
    ms(5000);
    let at = b.at.join(".joy-portal/diary");
    let before = fs::metadata(&at).unwrap().len();
    b.hub.leave_out(&f, vec![]).unwrap();
    until("all", 600, || b.at.join("Camera/2026").read_dir().is_ok_and(|d| d.count() == n));
    calm(&[&a, &b], &f, 60);
    let after = fs::metadata(&at).unwrap().len();
    println!("{n} pictures: the list grew from {before} to {after} bytes");
    stops(&[&a, &b]);
    assert!(after - before < 3_000_000);
}
