//! The fifth independent review, sixth part.
use super::*;
use super::review5::{alone, jpg, list, locked, ms, pair};

/// The list in the folder of the laptop, in bytes, after `n` small pictures came back one after the other over a line of `speed` bytes a second.
fn grown(name: &str, n: usize, speed: u64) -> (u64, Duration) {
    let r = place(name);
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..n { put(&a, &format!("P/{i}.jpg"), &jpg(i)); }
    put(&a, "x.md", b"x");
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2]).unwrap();
    let c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 300);
    ms(1000);
    let at = b.at.join(".joy-portal/diary");
    b.hub.leave_out(&f, vec!["*.jpg".into()]).unwrap();
    until("left out", 60, || !b.at.join("P/0.jpg").exists() || st(&b, &f).files < 5);
    ms(1500);
    for i in 0..n { let _ = fs::remove_file(b.at.join(format!("P/{i}.jpg"))); }
    ms(1500);
    let before = fs::metadata(&at).unwrap().len();
    c.cut.store(true, Relaxed);
    alone(&b, &f);
    let _c = cable(&a, &b, speed);
    let t = Instant::now();
    b.hub.leave_out(&f, vec![]).unwrap();
    until("all", 600, || b.at.join("P").read_dir().is_ok_and(|d| d.filter(|x| x.as_ref().unwrap().path().extension().is_some_and(|e| e == "jpg")).count() == n));
    let t = t.elapsed();
    calm(&[&a, &b], &f, 60);
    let after = fs::metadata(&at).unwrap().len();
    println!("{name}: {n} small pictures, {speed} a second: {t:?}, the list grew by {} bytes", after - before);
    stops(&[&a, &b]);
    (after - before, t)
}
#[test]
#[ignore]
fn u1_the_list_grows() {
    let n = get("N", 400) as usize;
    let (one, two) = (grown("u1a", n, get("SPEED", 0)).0, grown("u1b", 2 * n, get("SPEED", 0)).0);
    assert!(two < 3 * one.max(100_000), "{one} for {n}, and {two} for twice as many");
}

/// Both of two people write in the same encrypted note for a while; nothing else is odd. Afterwards another file is deleted: does that wait too?
#[test]
fn u2_one_note_blocks() {
    let (_r, a, b, f, _c) = pair("u2", &[("secret.md", &locked(1)), ("x.md", b"x"), ("y.md", b"y")]);
    let mut asked = None;
    for i in 0..80 {
        while fs::write(a.at.join("secret.md"), locked(100 + i)).is_err() { ms(5); }
        ms(600);
        if !st(&a, &f).vanished.is_empty() { asked = Some(i); break; }
    }
    println!("asked after {asked:?}");
    let last = fs::read(a.at.join("secret.md")).unwrap();
    ms(5000);
    println!("the newest one is on the phone: {}\n{}", fs::read(b.at.join("secret.md")).is_ok_and(|x| x == last), list(&b, &f));
    if let Some(v) = st(&a, &f).vanished.first() { println!("\"put them back\": {}", a.hub.allow(&f, v, false)); }
    ms(4000);
    println!("after that the laptop has what was written last: {}", fs::read(a.at.join("secret.md")).is_ok_and(|x| x == last));
    stops(&[&a, &b]);
    assert_eq!(asked, None);
}

/// "It was meant" is said by mistake and undone at once: all pictures are good again. The program that locks them still runs, and locks them
/// once more. Somebody has to be asked again.
#[test]
fn u3_meant_undone_and_locked_again() {
    let r = place("u3");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..100 { put(&a, &format!("P/{i}.jpg"), &jpg(i)); }
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 60);
    ms(700);
    let n = |d: &Dev, x: usize| (0..60).filter(|i| fs::read(d.at.join(format!("P/{i}.jpg"))).is_ok_and(|y| y == locked(x + i))).count();
    for i in 0..60 { put(&a, &format!("P/{i}.jpg"), &locked(i)); }
    let v = super::review2::question(&a, &f, 60);
    assert!(a.hub.allow(&f, &v, true));
    until("they go over", 30, || n(&b, 0) == 60);
    calm(&[&a, &b], &f, 30);
    let h = a.hub.diary(&f, None, 1).remove(0);
    println!("undone: {:?}", a.hub.put_back(&f, h.n, None).map(|p| (p.back, p.since, p.coming)));
    until("good again", 30, || [&a, &b].iter().all(|d| (0..60).all(|i| fs::read(d.at.join(format!("P/{i}.jpg"))).is_ok_and(|x| x == jpg(i)))));
    calm(&[&a, &b], &f, 30);
    ms(1000);
    for i in 0..60 { put(&a, &format!("P/{i}.jpg"), &locked(2000 + i)); }
    let t = Instant::now();
    while t.elapsed() < Duration::from_secs(15) && st(&a, &f).vanished.is_empty() && n(&b, 2000) < 60 { ms(50); }
    let (asked, bad) = (st(&a, &f).vanished.first().map(|v| (v.files, v.damaged)), n(&b, 2000));
    println!("the second time: asked {asked:?}, {bad} locked pictures on the phone");
    stops(&[&a, &b]);
    assert!(asked.is_some() && bad == 0, "60 good pictures were locked, and nobody was asked");
}

/// 60 pictures are locked while the app is closed. The first thing after the start is an undo from the list. Somebody has to be asked all the same.
#[test]
fn u4_locked_while_closed_and_an_undo_first() {
    let mut passed = 0;
    for (round, undo) in [true, true, true, false].into_iter().enumerate() {
        let r = place(&format!("u4-{round}"));
        let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
        for i in 0..100 { put(&a, &format!("P/{i}.jpg"), &jpg(i)); }
        put(&a, "x.md", b"x");
        let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2]).unwrap();
        let c = cable(&a, &b, 0);
        b.hub.accept(&offered(&b, &f), &b.at).unwrap();
        calm(&[&a, &b], &f, 60);
        ms(700);
        put(&b, "x.md", b"changed");
        calm(&[&a, &b], &f, 20);
        let n = a.hub.diary(&f, None, 1)[0].n;
        c.cut.store(true, Relaxed);
        a.hub.stop();
        drop(a);
        for i in 0..60 { fs::write(r.0.join("Laptop").join(format!("P/{i}.jpg")), locked(i)).unwrap(); }
        let a = dev(&r.0, 1, "Laptop");
        if undo { println!("undo at once: {:?}", a.hub.put_back(&f, n, None).map(|p| (p.back, p.since))); }
        let _c = cable(&a, &b, 0);
        ms(6000);
        let bad = (0..60).filter(|i| fs::read(b.at.join(format!("P/{i}.jpg"))).is_ok_and(|y| y == locked(*i))).count();
        println!("undo first {undo}: asked {:?}, locked ones on the phone {bad}", st(&a, &f).vanished.first().map(|v| (v.files, v.damaged)));
        if bad > 0 { passed += 1; }
        stops(&[&a, &b]);
    }
    assert_eq!(passed, 0, "times the locked pictures went over without a question");
}
