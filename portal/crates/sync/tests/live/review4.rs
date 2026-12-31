//! The fourth independent review: what it found around an open question, and that it is repaired. By the reviewer, shortened.
use super::*;
use super::review2::{every_name, question};

fn camera(name: &str) -> (Place, Dev, Dev, Fid, Cable) {
    let r = place(name);
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    for i in 0..30 { put(&a, &format!("DCIM/IMG_{i:04}.jpg"), &stuff(i, 5000 + i as usize)); }
    for i in 0..5 { put(&a, &format!("other/{i}.md"), &stuff(100 + i, 40)); }
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2]).unwrap();
    let c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 30);
    (r, a, b, f, c)
}
fn holds(d: &Dev, x: &[u8]) -> bool { tree(&d.at).values().any(|y| y == x) }
fn empty(d: &Dev) { super::review3::all_gone(d); }

/// "Delete", and at once "pause", as after a wrong tap. When the pause ends, the question is there again and nothing is deleted.
#[test]
fn t94_yes_then_pause() {
    for i in 0..2 {
        let (_r, a, b, f, _c) = camera(&format!("t94{i}"));
        empty(&a);
        let (v, va) = (question(&b, &f, 30), question(&a, &f, 30));
        if i == 0 { a.hub.allow(&f, &va, true); } else { b.hub.allow(&f, &v, true); }
        a.hub.pause(&f, true).unwrap();
        ms(1500);
        let during = tree(&b.at).len();
        a.hub.pause(&f, false).unwrap();
        ms(3000);
        let (after, open) = (tree(&b.at).len(), !st(&a, &f).vanished.is_empty());
        println!("round {i}: laptop has {during} while paused, {after} afterwards, question open {open}");
        // the yes may have been quicker than the pause. But then all is done before it
        assert!(after == during && open == (after == 35), "deleted after the pause");
        if open {
            assert!(b.hub.allow(&f, &question(&b, &f, 30), false));
            calm(&[&a, &b], &f, 30);
            assert_eq!(tree(&a.at).len(), 35);
        }
        stops(&[&a, &b]);
    }
}

/// Thirty photos are asked about, long ago. Then one note is deleted and joins them. The photos are no younger for that: a new photo with
/// an old name is a file of its own.
#[test]
fn t95_one_more_makes_the_others_no_younger() {
    let (_r, a, b, f, _c) = camera("t95");
    a.hub.hurry(3);
    empty(&a);
    question(&a, &f, 30);
    ms(4000);
    a.hub.hurry(600);
    fs::remove_file(a.at.join("other/0.md")).unwrap();
    question(&a, &f, 31);
    a.hub.hurry(3);
    put(&a, "DCIM/IMG_0000.jpg", &stuff(777, 6000));
    until("the new photo", 20, || holds(&b, &stuff(777, 6000)));
    ms(1000);
    let old = holds(&b, &stuff(0, 5000));
    stops(&[&a, &b]);
    assert!(old, "nobody has answered, and the old photo was replaced everywhere");
}

/// Two people answer in the same moment: what one of them wants to keep stays.
#[test]
fn t96_two_answers_at_once() {
    for i in 0..4 {
        let t0 = Instant::now();
        let r = place(&format!("t96{i}"));
        let (a, b, c) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"), dev(&r.0, 3, "Tablet"));
        for i in 0..30 { put(&a, &format!("DCIM/IMG_{i:04}.jpg"), &stuff(i, 5000)); }
        for i in 0..5 { put(&a, &format!("other/{i}.md"), &stuff(100 + i, 40)); }
        let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2, 3]).unwrap();
        let _l = (cable(&a, &b, 0), cable(&a, &c, 0), cable(&b, &c, 0));
        for d in [&b, &c] { d.hub.accept(&offered(d, &f), &d.at).unwrap(); }
        calm(&[&a, &b, &c], &f, 30);
        let t1 = t0.elapsed();
        empty(&a);
        let (va, vb, vc) = (question(&a, &f, 30), question(&b, &f, 30), question(&c, &f, 30));
        let some = |d: &Dev, v: &Vanished, x: usize| { let l: Vec<String> = every_name(d, &f, v, 50).into_iter().map(|g| g.path).skip(x).step_by(3).collect(); assert_eq!(l.len(), 10); l };
        let left = match i {
            // on the phone itself both come before it can begin
            0 => { a.hub.allow(&f, &va, true); a.hub.allow(&f, &va, false); 35 }
            1 => { a.hub.allow(&f, &va, false); a.hub.allow(&f, &va, true); 35 }
            2 => { let (x, y) = (some(&a, &va, 0), some(&a, &va, 1)); a.hub.allow_but(&f, &va, &x); a.hub.allow_but(&f, &va, &y); 25 }
            // from two others, over two lines: whichever arrives while nothing has begun yet. If it is the deletion, all of it can be brought back
            _ => { c.hub.allow(&f, &vc, false); b.hub.allow(&f, &vb, true); 0 }
        };
        let t2 = t0.elapsed();
        until("answered", 20, || st(&a, &f).vanished.is_empty());
        calm(&[&a, &b, &c], &f, 30);
        let n = tree(&b.at).len();
        println!("round {i}: first copy {t1:?}, asked {t2:?}, all done {:?}", t0.elapsed());
        let old = b.hub.history(&f, "", None, 100).len();
        stops(&[&a, &b, &c]);
        // where much else is running, the first answer can be carried out before the second one is even given. Then all of it can be brought back
        let first = match i { 0 | 3 => n == 5 && old == 30, 2 => n == 15 && old == 20, _ => false };
        assert!(first || n == if left == 0 { 35 } else { left }, "round {i}: {n} {old}");
    }
}

/// A photo that is asked about lies there again, but holds only zeros. "Get the good one back" brings it, and the others wait on.
#[test]
fn t97_repair_what_is_asked_about() {
    let (_r, a, b, f, _c) = camera("t97");
    empty(&a);
    question(&a, &f, 30);
    a.hub.hurry(0);
    ms(300);
    put(&a, "DCIM/IMG_0003.jpg", &vec![0u8; 5003]);
    until("damaged", 20, || st(&a, &f).stuck.iter().any(|s| s.why == Reason::Zeros));
    a.hub.repair(&f, "DCIM/IMG_0003.jpg");
    until("the good one", 20, || holds(&a, &stuff(3, 5003)));
    question(&a, &f, 29);
    let good = holds(&b, &stuff(3, 5003));
    assert!(a.hub.allow(&f, &question(&a, &f, 29), true));
    calm(&[&a, &b], &f, 30);
    let n = (tree(&a.at).len(), tree(&b.at).len());
    stops(&[&a, &b]);
    assert!(good && n == (6, 6), "{n:?}");
}

/// Files that nobody has any more are named. When they lie there again, they are not lost any longer.
#[test]
fn t98_lost_and_there_again() {
    let r = place("t98");
    let (a, b) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Phone"));
    for i in 0..5 { put(&a, &format!("e/{i}.md"), &stuff(50 + i, 40)); }
    let f = rested(&a).hub.add(&a.at, "Art", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 20);
    b.hub.leave_out(&f, vec!["*.psd".into()]).unwrap();
    ms(1000);
    for i in 0..30 { put(&a, &format!("d/{i}.psd"), &stuff(i, 3000)); }
    until("the phone knows of them", 20, || st(&a, &f).files == 35 && st(&a, &f).with[0].left_out == 30);
    ms(1000);
    fs::remove_dir_all(a.at.join("d")).unwrap();
    assert!(a.hub.allow(&f, &question(&a, &f, 30), false));
    until("lost", 30, || st(&a, &f).lost.len() == 30);
    for i in 0..20 { put(&a, &format!("d/{i}.psd"), &stuff(i, 3000)); }
    until("only ten are lost now", 20, || st(&a, &f).lost.len() == 10);
    stops(&[&a, &b]);
}

/// The clock was a day ahead when the question began, and the app starts again: how old it is cannot be known, so it is old.
#[test]
fn t99_the_clock_was_ahead() {
    let (r, a, b, f, c) = camera("t99");
    empty(&a);
    question(&a, &f, 30);
    c.cut.store(true, Relaxed);
    a.hub.stop();
    {
        let tally = r.0.join("Phone-app").join(format!("{}.count", hex(&f)));
        let t = Instant::now();
        let (core, plans, disk) = loop { match RealDisk::open(&a.at, f, &tally) { Ok(x) => break x, Err(e) => assert!(t.elapsed() < Duration::from_secs(10), "{e:?}") } ms(100); };
        let mut e = joyportal_sync::engine::Engine::open(core, plans, disk, 77).unwrap();
        e.core.asked.since += 86_400 * 1_000_000_000;
        e.core.new_asked = true;
        e.scan(9).unwrap();
        e.apply().unwrap();
    }
    let a = dev(&r.0, 1, "Phone");
    let _c = cable(&a, &b, 0);
    question(&a, &f, 30);
    ms(1000);
    put(&a, "DCIM/IMG_0000.jpg", &stuff(777, 6000));
    until("the new photo", 20, || holds(&b, &stuff(777, 6000)));
    ms(1000);
    let old = holds(&b, &stuff(0, 5000));
    stops(&[&a, &b]);
    assert!(old, "nobody has answered, and the old photo was replaced everywhere");
}

/// The list of folders was written by a newer version of the app: this one says so, and leaves it as it is.
#[test]
fn t100_list_of_folders_of_a_newer_version() {
    let r = place("t100");
    let a = dev(&r.0, 1, "Laptop");
    put(&a, "a.md", b"one");
    rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    ms(500);
    a.hub.stop();
    drop(a);
    let p = r.0.join("Laptop-app/folders");
    let mut x = fs::read(&p).unwrap();
    let at = b"joy-portal folders".len();
    assert_eq!(x[at], b'3');
    x[at] = b'4';
    fs::write(&p, &x).unwrap();
    let e = Hub::start(&r.0.join("Laptop-app"), 1, "Laptop").err().expect("it started with a list that it cannot read").to_string();
    assert!(e.contains("newer version") && fs::read(&p).unwrap() == x, "{e}");
}

/// Files with impossible times, some with a time before 1970 and far in the future: carried over, changed, asked about.
#[test]
fn t101_odd_times() {
    use std::time::SystemTime;
    let r = place("t101");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    let (e, s) = (SystemTime::UNIX_EPOCH, Duration::from_secs);
    let times = [("1970", e), ("1602", e - s(11_600_000_000)), ("1969", e - s(1)), ("2099", e + s(4_070_908_800)), ("2255", e + s(9_000_000_000)), ("2300", e + s(10_413_792_000)), ("9999", e + s(253_370_764_800))];
    let set = |d: &Dev, p: &str, t: SystemTime| { let _ = fs::File::options().write(true).open(d.at.join(p)).and_then(|f| f.set_modified(t)); };
    for (n, t) in &times { put(&a, &format!("{n}.md"), n.as_bytes()); set(&a, &format!("{n}.md"), *t); }
    for i in 0..30 { put(&a, &format!("d/{i}.md"), &stuff(i, 50)); set(&a, &format!("d/{i}.md"), times[i as usize % times.len()].1); }
    let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 30);
    for x in [&b"longer than before"[..], &b"LONGER THAN BEFORE"[..]] {
        for (n, t) in &times { let p = format!("{n}.md"); put(&b, &p, x); set(&b, &p, *t); }
        until("the changes", 20, || times.iter().all(|(n, _)| fs::read(a.at.join(format!("{n}.md"))).is_ok_and(|b| b == x)));
        ms(500);
    }
    fs::remove_dir_all(a.at.join("d")).unwrap();
    let v = question(&a, &f, 30);
    let keep: Vec<String> = every_name(&a, &f, &v, 7).iter().step_by(2).map(|g| g.path.clone()).collect();
    assert!(a.hub.allow_but(&f, &v, &keep));
    calm(&[&a, &b], &f, 30);
    let n = (tree(&a.at).len(), tree(&b.at).len());
    stops(&[&a, &b]);
    assert_eq!(n, (22, 22));
}
