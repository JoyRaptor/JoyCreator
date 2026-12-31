//! The second half of the third independent review: what happens around an open question. By the reviewer.
use super::*;
use super::review2::{every_name, question};

fn photos(d: &Dev, n: u64) { for i in 0..n { put(d, &format!("DCIM/IMG_{i:04}.jpg"), &stuff(i, 5000 + i as usize)); } for i in 0..5 { put(d, &format!("other/{i}.md"), &stuff(100 + i, 40)); } }
fn two(name: &str) -> (Place, Dev, Dev, Fid, Cable) {
    let r = place(name);
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    photos(&a, 30);
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2]).unwrap();
    let c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 30);
    (r, a, b, f, c)
}
fn empty(d: &Dev) { super::review3::all_gone(d); }

/// "Delete", and at once "no, keep them". Nothing is paused.
#[test]
fn t67_yes_then_no_at_once() {
    let (_r, a, b, f, _c) = two("t67b");
    empty(&a);
    let v = question(&a, &f, 30);
    a.hub.allow(&f, &v, true);
    a.hub.allow(&f, &v, false);
    until("answered", 20, || st(&a, &f).vanished.is_empty());
    calm(&[&a, &b], &f, 20);
    let n = tree(&b.at).len();
    stops(&[&a, &b]);
    // on a busy machine the second answer can come when the first one is carried out already: then all of it can be put back
    let held = fs::read_dir(b.at.join(".joy-portal/out")).unwrap().flatten().map(|d| if d.path().is_dir() { fs::read_dir(d.path()).unwrap().count() } else { 1 }).sum::<usize>();
    println!("files left after 'delete' and then 'keep': {n} of 35, in the history {held}");
    assert!(n == 35 || n == 5 && held >= 30);
}
/// The whole folder gets another name on the laptop while it is asked about on the phone. Then "keep".
#[test]
fn t68_folder_renamed_elsewhere() {
    let (_r, a, b, f, _c) = two("t68b");
    fs::remove_dir_all(a.at.join("DCIM")).unwrap();
    question(&a, &f, 30);
    fs::rename(b.at.join("DCIM"), b.at.join("Pictures")).unwrap();
    ms(3000);
    let v = question(&b, &f, 30);
    let list = every_name(&b, &f, &v, 7);
    println!("first line of the list: {:?}", list.first());
    assert!(list.iter().all(|g| g.here.as_ref().is_some_and(|h| h.starts_with("Pictures/"))));
    assert!(b.hub.allow(&f, &v, false));
    calm(&[&a, &b], &f, 30);
    let t = tree(&a.at);
    println!("phone after 'keep': {} files, DCIM is there: {}", t.len(), a.at.join("DCIM").exists());
    stops(&[&a, &b]);
    assert!(t.len() == 35 && t.keys().filter(|k| k.starts_with("Pictures/")).count() == 30);
}
/// A third device is away the whole time; there one of the files is changed and another renamed. The answer is "delete".
#[test]
fn t69_third_device_comes_back_after_the_answer() {
    let r = place("t69");
    let (a, b, c) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"), dev(&r.0, 3, "Tablet"));
    photos(&a, 30);
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2, 3]).unwrap();
    let _ab = cable(&a, &b, 0);
    let (ac, bc) = (cable(&a, &c, 0), cable(&b, &c, 0));
    for d in [&b, &c] { d.hub.accept(&offered(d, &f), &d.at).unwrap(); }
    calm(&[&a, &b, &c], &f, 30);
    for l in [&ac, &bc] { l.cut.store(true, Relaxed); }
    until("alone", 10, || st(&c, &f).with.iter().all(|w| !w.here));
    empty(&a);
    let v = question(&a, &f, 30);
    put(&c, "DCIM/IMG_0003.jpg", b"painted over on the tablet");
    fs::rename(c.at.join("DCIM/IMG_0004.jpg"), c.at.join("DCIM/best.jpg")).unwrap();
    ms(1500);
    assert!(a.hub.allow(&f, &v, true));
    until("deleted on the laptop", 20, || tree(&b.at).len() == 5);
    let _l = (cable(&a, &c, 0), cable(&b, &c, 0));
    calm(&[&a, &b, &c], &f, 30);
    let t = tree(&a.at);
    println!("after the tablet came back: {:?}", t.keys().filter(|k| k.starts_with("DCIM")).collect::<Vec<_>>());
    stops(&[&a, &b, &c]);
    assert_eq!(t.len(), 7);
    assert_eq!(t["DCIM/IMG_0003.jpg"], b"painted over on the tablet");
    assert_eq!(t["DCIM/best.jpg"], stuff(4, 5004));
}
/// While a question is open nobody says that everything is safe or the same.
#[test]
fn t70_nothing_is_called_the_same() {
    let (_r, a, b, f, _c) = two("t70");
    empty(&a);
    question(&b, &f, 30);
    let t = Instant::now();
    let mut said = vec![];
    while t.elapsed() < Duration::from_secs(4) { let (x, y) = (st(&a, &f), st(&b, &f)); if y.with[0].has_all { said.push(format!("laptop: the phone has everything at {:?}", t.elapsed())); } for (d, s) in [("phone", &x), ("laptop", &y)] { if !matches!(s.now, Now::Vanished(30)) { said.push(format!("{d}: {:?}", s.now)); } } ms(20); }
    said.dedup();
    let x = st(&a, &f).with[0].clone();
    println!("wrong words: {said:?}; the phone says of the laptop: has_all {}, lacks {:?}", x.has_all, x.lacks);
    stops(&[&a, &b]);
    assert!(said.is_empty());
}
/// Odd sizes and odd beginnings.
#[test]
fn t71_odd_parts() {
    let (_r, a, b, f, _c) = two("t71");
    empty(&a);
    let v = question(&b, &f, 30);
    let n = |d: &Dev, after: Option<&str>, most: usize| d.hub.gone(&f, &v, after, most).map(|l| l.len());
    for d in [&a, &b] {
        let all = [n(d, None, 0), n(d, None, 1), n(d, None, usize::MAX), n(d, Some(""), 100), n(d, Some("DCIM/IMG_0010x"), 100), n(d, Some("zzz"), 100), n(d, Some("dcim/img_0010.JPG"), 100), n(d, Some("\u{10ffff}"), 5)];
        println!("{}: {all:?}", d.name);
        assert_eq!(all[2..], [Some(30), Some(30), Some(19), Some(0), Some(19), Some(0)]);
    }
    stops(&[&a, &b]);
}
/// Names with capitals and letters that can be written in two ways, chosen by the paths that `gone` gave.
#[test]
fn t72_keep_by_odd_names() {
    let r = place("t72");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    let odd = ["d/A\u{308}rger.md", "d/ÜBER.md", "d/İstanbul.md", "d/ﬁn.md", "d/straße.md", "d/a b (from Phone).md"];
    for (i, p) in odd.iter().enumerate() { put(&a, p, &stuff(i as u64, 100 + i)); }
    for i in 0..30 { put(&a, &format!("d/{i}.md"), &stuff(50 + i, 60)); }
    put(&a, "stays.md", b"x");
    let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    until("the copy", 20, || tree(&b.at).len() == 37);
    calm(&[&a, &b], &f, 20);
    fs::remove_dir_all(a.at.join("d")).unwrap();
    let v = question(&b, &f, 36);
    let keep: Vec<String> = every_name(&b, &f, &v, 5).into_iter().map(|g| g.path).filter(|p| odd.iter().any(|o| joyportal_sync::core::key(o) == joyportal_sync::core::key(p))).collect();
    assert_eq!(keep.len(), 6);
    assert!(b.hub.allow_but(&f, &v, &keep));
    until("answered", 20, || st(&b, &f).vanished.is_empty());
    calm(&[&a, &b], &f, 30);
    let n = (tree(&a.at).len(), tree(&b.at).len());
    stops(&[&a, &b]);
    assert_eq!(n, (7, 7));
}
/// The phone stops keeping the folder while the question is open, and takes it up again: nothing may be deleted, nobody has answered.
#[test]
fn t73_forget_and_take_up_again() {
    let (_r, a, b, f, _c) = two("t73");
    empty(&a);
    question(&b, &f, 30);
    a.hub.forget(&f).unwrap();
    until("the question goes away", 10, || st(&b, &f).vanished.is_empty());
    assert_eq!(tree(&b.at).len(), 35);
    a.hub.accept(&offered(&a, &f), &a.at).unwrap();
    calm(&[&a, &b], &f, 30);
    let n = (tree(&a.at).len(), tree(&b.at).len());
    stops(&[&a, &b]);
    assert_eq!(n, (35, 35));
}
/// A new device joins through the laptop while the question of the phone is open; then "delete".
#[test]
fn t74_new_device_while_asked() {
    let (r, a, b, f, _c) = two("t74");
    empty(&a);
    question(&a, &f, 30);
    let c = dev(&r.0, 3, "Tablet");
    a.hub.share(&f, 3).unwrap();
    b.hub.share(&f, 3).unwrap();
    let _l = (cable(&b, &c, 0), cable(&a, &c, 0));
    c.hub.accept(&offered(&c, &f), &c.at).unwrap();
    let t = Instant::now();
    while tree(&c.at).len() != 35 && t.elapsed() < Duration::from_secs(25) { ms(100); }
    println!("the tablet has {} of 35 files after {:?}", tree(&c.at).len(), t.elapsed());
    for d in [&a, &b, &c] { let s = st(d, &f); println!("   {}: now {:?}, files {}, moving {}, stuck {:?}, vanished {:?}, with {:?}", d.name, s.now, s.files, s.moving.len(), s.stuck, s.vanished.iter().map(|v| (v.device, v.files)).collect::<Vec<_>>(), s.with); }
    assert_eq!(tree(&c.at).len(), 35);
    ms(1000);
    assert_eq!((tree(&a.at).len(), tree(&b.at).len()), (5, 35));
    until("the question on the tablet", 10, || st(&c, &f).vanished.first().is_some_and(|v| v.files == 30));
    let v = st(&c, &f).vanished[0].clone();
    assert!(c.hub.allow_but(&f, &v, &["DCIM/IMG_0002.jpg".into()]));
    until("answered", 20, || [&a, &b, &c].iter().all(|d| st(d, &f).vanished.is_empty()));
    calm(&[&a, &b, &c], &f, 30);
    let n: Vec<usize> = [&a, &b, &c].iter().map(|d| tree(&d.at).len()).collect();
    stops(&[&a, &b, &c]);
    assert_eq!(n, [6, 6, 6]);
}
/// The same without any question: the control.
#[test]
fn t74_control_no_question() {
    let (r, a, b, f, _c) = two("t74c");
    let c = dev(&r.0, 3, "Tablet");
    a.hub.share(&f, 3).unwrap();
    b.hub.share(&f, 3).unwrap();
    let _l = (cable(&b, &c, 0), cable(&a, &c, 0));
    c.hub.accept(&offered(&c, &f), &c.at).unwrap();
    until("the tablet has all", 20, || tree(&c.at).len() == 35);
    stops(&[&a, &b, &c]);
}
/// And with the question, but the tablet is connected only to the laptop, which has everything.
#[test]
fn t74_only_the_laptop() {
    let (r, a, b, f, _c) = two("t74b");
    empty(&a);
    question(&a, &f, 30);
    let c = dev(&r.0, 3, "Tablet");
    a.hub.share(&f, 3).unwrap();
    b.hub.share(&f, 3).unwrap();
    let _l = cable(&b, &c, 0);
    c.hub.accept(&offered(&c, &f), &c.at).unwrap();
    until("the tablet has all", 20, || tree(&c.at).len() == 35);
    stops(&[&a, &b, &c]);
}
/// A phone's file manager moves a folder by copying it slowly, or somebody takes the files out of the bin into another folder. The old
/// folder was deleted: it must not come back.
#[test]
fn t75_moved_slowly() {
    let (_r, a, b, f, _c) = two("t75");
    let was = tree(&a.at);
    fs::remove_dir_all(a.at.join("DCIM")).unwrap();
    question(&a, &f, 30);
    for (p, x) in was.iter().filter(|x| x.0.starts_with("DCIM/")) { put(&a, &p.replace("DCIM/", "Pictures/"), x); }
    until("no question", 20, || st(&a, &f).vanished.is_empty());
    calm(&[&a, &b], &f, 30);
    ms(1000);
    let there = (a.at.join("DCIM").exists(), b.at.join("DCIM").exists(), tree(&b.at).len());
    println!("the deleted folder DCIM is on the phone: {}, on the laptop: {}; files {}", there.0, there.1, there.2);
    stops(&[&a, &b]);
    assert_eq!(there, (false, false, 35));
}
/// "What is deleted lies in the history of every device that had it."
#[test]
fn t76_history_of_every_device() {
    let (_r, a, b, f, _c) = two("t76");
    empty(&a);
    let v = question(&a, &f, 30);
    a.hub.allow(&f, &v, true);
    until("deleted", 20, || tree(&b.at).len() == 5);
    calm(&[&a, &b], &f, 20);
    let n = (a.hub.history(&f, "", None, 99).len(), b.hub.history(&f, "", None, 99).len());
    println!("in the history: on the phone, where they vanished, {}; on the laptop {}", n.0, n.1);
    stops(&[&a, &b]);
    assert_eq!(n.1, 30);
}
/// Another file on the phone is given the name of one that is asked about.
#[test]
fn t77_another_file_gets_the_name() {
    let (_r, a, b, f, _c) = two("t77");
    empty(&a);
    question(&a, &f, 30);
    fs::rename(a.at.join("other/1.md"), a.at.join("DCIM/IMG_0005.jpg")).unwrap();
    ms(4000);
    let t = tree(&b.at);
    let (old, new) = (t.values().filter(|x| **x == stuff(5, 5005)).count(), t.values().filter(|x| **x == stuff(101, 40)).count());
    println!("on the laptop: the old photo {old} times, the renamed note {new} times; the question is about {:?} files: {:?}", st(&a, &f).vanished.first().map(|v| v.files), st(&a, &f).vanished.first().map(|v| v.names.iter().filter(|n| !n.starts_with("DCIM")).cloned().collect::<Vec<_>>()));
    stops(&[&a, &b]);
    assert!(old == 1, "nobody has answered, and the old photo is only in the history");
}
/// The phone is switched off and on between the question and the answer, and once more right after the answer.
#[test]
fn t78_restarts_around_the_answer() {
    let (r, a, b, f, c) = two("t78");
    empty(&a);
    let v = question(&b, &f, 30);
    c.cut.store(true, Relaxed);
    a.hub.stop();
    until("away", 10, || st(&b, &f).vanished.is_empty());
    assert!(!b.hub.allow(&f, &v, true));
    let a = dev(&r.0, 1, "Phone");
    let c = cable(&a, &b, 0);
    let w = question(&b, &f, 30);
    assert_eq!((w.when, w.what), (v.when, v.what));
    assert!(b.hub.allow_but(&f, &v, &["DCIM/IMG_0001.jpg".into()]));
    a.hub.stop();
    c.cut.store(true, Relaxed);
    let a = dev(&r.0, 1, "Phone");
    let _c = cable(&a, &b, 0);
    ms(3000);
    let q = st(&a, &f).vanished.first().map(|v| v.files);
    println!("after a restart right after the answer: question {q:?}, laptop {} files", tree(&b.at).len());
    if let Some(v) = st(&a, &f).vanished.first() { assert_eq!((v.files, tree(&b.at).len()), (30, 35)); a.hub.allow_but(&f, v, &["DCIM/IMG_0001.jpg".into()]); }
    until("answered", 20, || st(&a, &f).vanished.is_empty());
    calm(&[&a, &b], &f, 30);
    let n = (tree(&a.at).len(), tree(&b.at).len());
    stops(&[&a, &b]);
    assert_eq!(n, (6, 6));
}
/// The laptop stops sharing with the phone while the question is open; then the phone says "delete".
#[test]
fn t79_unshared_while_asked() {
    let (_r, a, b, f, _c) = two("t79");
    empty(&a);
    let v = question(&a, &f, 30);
    b.hub.unshare(&f, 1).unwrap();
    ms(1500);
    a.hub.allow(&f, &v, true);
    ms(3000);
    let n = tree(&b.at).len();
    stops(&[&a, &b]);
    assert_eq!(n, 35);
}
/// Leaving out a kind of file while such files are asked about: nobody has answered, so nothing goes.
#[test]
fn t80_left_out_while_asked() {
    let (_r, a, b, f, _c) = two("t80");
    empty(&a);
    question(&a, &f, 30);
    a.hub.leave_out(&f, vec!["*.jpg".into()]).unwrap();
    ms(3000);
    println!("question {:?}, laptop {}", st(&a, &f).vanished.first().map(|v| v.files), tree(&b.at).len());
    assert_eq!(tree(&b.at).len(), 35);
    a.hub.leave_out(&f, vec![]).unwrap();
    ms(1000);
    until("all of them back, or asked about", 10, || tree(&a.at).len() == 35 || st(&a, &f).vanished.first().is_some_and(|v| v.files == 30));
    let n = (tree(&a.at).len(), tree(&b.at).len(), st(&a, &f).vanished.first().map(|v| v.files));
    println!("no longer left out: phone {}, laptop {}, question {:?}", n.0, n.1, n.2);
    stops(&[&a, &b]);
    assert!(n.1 == 35 && (n.0 == 35 || n.2 == Some(30)));
}

/// Phone and laptop keep a folder the same. The laptop shares it with a tablet that is connected to both; so both offer it. The person
/// accepts once. Then the laptop is switched off: do phone and tablet, which are connected, go on with each other?
#[test]
fn t81_accepted_once_offered_twice() {
    let (r, a, b, f, _c) = two("t81");
    let c = dev(&r.0, 3, "Tablet");
    let _l = (cable(&b, &c, 0), cable(&a, &c, 0));
    ms(500);
    b.hub.share(&f, 3).unwrap();
    until("offered", 10, || !c.hub.offers().is_empty());
    ms(2000); // the person reads it
    let o = c.hub.offers();
    println!("offers shown: {}", o.len());
    c.hub.accept(&o[0], &c.at).unwrap();
    until("the tablet has all", 20, || tree(&c.at).len() == 35);
    ms(3000);
    for d in [&a, &b, &c] { println!("   {} knows of {:?}", d.name, st(d, &f).with.iter().map(|w| (w.name.clone(), w.here, w.joined, w.has_all)).collect::<Vec<_>>()); }
    b.hub.stop();
    ms(1000);
    put(&c, "drawn on the tablet.md", b"new");
    put(&a, "written on the phone.md", b"new");
    ms(15_000);
    let n = (a.at.join("drawn on the tablet.md").exists(), c.at.join("written on the phone.md").exists());
    println!("15 s after the laptop went off: tablet -> phone {}, phone -> tablet {}; tablet says {:?}, phone says {:?}", n.0, n.1, st(&c, &f).now, st(&a, &f).now);
    stops(&[&a, &c]);
    assert_eq!(n, (true, true));
}

/// The phone shares a folder with laptop and tablet at once. Both accept, one after the other. Then the phone is switched off.
fn both_ticked(name: &str, also_shared_by_laptop: bool) -> (bool, bool) {
    let r = place(name);
    let (a, b, c) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"), dev(&r.0, 3, "Tablet"));
    photos(&a, 30);
    let _l = (cable(&a, &b, 0), cable(&b, &c, 0), cable(&a, &c, 0));
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2, 3]).unwrap();
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    until("the laptop has all", 20, || tree(&b.at).len() == 35);
    if also_shared_by_laptop { b.hub.share(&f, 3).unwrap(); }
    ms(2000); // the person takes the tablet
    let o = c.hub.offers();
    println!("offers shown {}: from {:?}", o.len(), o.iter().map(|o| o.from).collect::<Vec<_>>());
    c.hub.accept(&o[0], &c.at).unwrap();
    until("the tablet has all", 20, || tree(&c.at).len() == 35);
    ms(3000);
    for d in [&a, &b, &c] { println!("   {} knows of {:?}, now {:?}", d.name, st(d, &f).with.iter().map(|w| (w.name.clone(), w.here, w.joined, w.has_all)).collect::<Vec<_>>(), st(d, &f).now); }
    a.hub.stop();
    ms(1000);
    put(&c, "drawn on the tablet.md", b"new");
    put(&b, "written on the laptop.md", b"new");
    ms(15_000);
    let n = (b.at.join("drawn on the tablet.md").exists(), c.at.join("written on the laptop.md").exists());
    println!("15 s after the phone went off: tablet -> laptop {}, laptop -> tablet {}; tablet says {:?}, laptop says {:?}", n.0, n.1, st(&c, &f).now, st(&b, &f).now);
    stops(&[&b, &c]);
    n
}
#[test]
fn t82_shared_with_two_at_once() { assert_eq!(both_ticked("t82", false), (true, true)); }
#[test]
fn t83_shared_by_both() { assert_eq!(both_ticked("t83", true), (true, true)); }

/// How often does a new device that accepts right after it was connected miss one of the two others? `wait` in thousandths of a second.
#[test]
fn t84_accepted_at_once() {
    let mut lines = vec![];
    for wait in [0u64, 0, 0, 0, 20, 20, 200, 200, 2000] {
        let (r, a, b, f, _c) = two(&format!("t84-{}", lines.len()));
        let c = dev(&r.0, 3, "Tablet");
        a.hub.share(&f, 3).unwrap();
        b.hub.share(&f, 3).unwrap();
        ms(300);
        let _l = (cable(&b, &c, 0), cable(&a, &c, 0));
        until("offered", 10, || !c.hub.offers().is_empty());
        ms(wait);
        c.hub.accept(&c.hub.offers()[0], &c.at).unwrap();
        // on a busy computer it can take longer; whoever is missed stays missed
        let t = Instant::now();
        while st(&c, &f).with.len() < 2 && t.elapsed() < super::wait(5) { ms(50); }
        ms(500);
        let knows: Vec<String> = st(&c, &f).with.iter().map(|w| w.name.clone()).collect();
        put(&a, "from the phone.md", b"x");
        ms(1500);
        lines.push((wait, knows.len() == 2));
        println!("accepted after {wait} ms: the tablet knows of {knows:?}, has {} of 36 files", tree(&c.at).len());
        stops(&[&a, &b, &c]);
    }
    assert!(lines.iter().all(|l| l.1), "{lines:?}");
}

/// What follows from that: the laptop goes off, phone and tablet are connected with each other. And after the next new connection.
#[test]
fn t85_two_connected_and_silent() {
    let (r, a, b, f, _c) = two("t85");
    let c = dev(&r.0, 3, "Tablet");
    a.hub.share(&f, 3).unwrap();
    b.hub.share(&f, 3).unwrap();
    ms(300);
    let l = (cable(&b, &c, 0), cable(&a, &c, 0));
    until("offered", 10, || !c.hub.offers().is_empty());
    ms(2000);
    c.hub.accept(&c.hub.offers()[0], &c.at).unwrap();
    until("the tablet has all", 20, || tree(&c.at).len() == 35);
    b.hub.stop();
    ms(1000);
    put(&c, "drawn on the tablet.md", b"new");
    ms(20_000);
    let there = a.at.join("drawn on the tablet.md").exists();
    let w = st(&a, &f).with.iter().map(|w| (w.name.clone(), w.here, w.joined, w.has_all)).collect::<Vec<_>>();
    println!("20 s after: the drawing is on the phone: {there}; tablet says {:?}, phone says {:?} and knows {w:?}", st(&c, &f).now, st(&a, &f).now);
    l.1.cut.store(true, Relaxed);
    ms(1000);
    let _n = cable(&a, &c, 0);
    ms(5000);
    println!("after a new connection: {}", a.at.join("drawn on the tablet.md").exists());
    stops(&[&a, &c]);
    assert!(there);
}

/// 6,000 files are deleted by an answer. What is said while the laptop is still deleting them?
#[test]
fn t86_words_while_deleting() {
    let r = place("t86");
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    for i in 0..6000u64 { put(&a, &format!("d{}/{i}.md", i % 40), &stuff(i, 30)); }
    put(&a, "stays.md", b"x");
    let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    let _c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 300);
    for i in 0..40 { fs::remove_dir_all(a.at.join(format!("d{i}"))).unwrap(); }
    let v = question(&a, &f, 6000);
    a.hub.allow(&f, &v, true);
    let (t, mut said, mut left) = (Instant::now(), Vec::<String>::new(), 6001);
    while left > 1 && t.elapsed() < Duration::from_secs(90) {
        let (x, y) = (st(&a, &f), st(&b, &f));
        left = tree(&b.at).len(); // counted after the words
        if left > 1 && x.vanished.is_empty() { let l = format!("phone {:?} (laptop has_all {}), laptop {:?}", x.now, x.with[0].has_all, y.now); if said.last() != Some(&l) { said.push(l); } }
    }
    println!("gone after {:?}; said meanwhile: {said:#?}", t.elapsed());
    calm(&[&a, &b], &f, 30);
    stops(&[&a, &b]);
    // until the answer has reached it, the laptop cannot know. The phone says "giving" from the first moment
    if said.first().is_some_and(|s| !s.contains("phone Same") && s.contains("laptop Same")) { said.remove(0); }
    assert!(!said.iter().any(|s| s.contains("phone Same") || s.contains("laptop Same")), "'the same' while files are still being deleted");
}
/// The same, and the laptop is stopped and started again five times in the middle; the phone twice right after the answer.
#[test]
fn t87_restarts_while_deleting() {
    let r = place("t87");
    let (a, mut b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    for i in 0..3000u64 { put(&a, &format!("d{}/{i}.md", i % 20), &stuff(i, 30)); }
    put(&a, "stays.md", b"x");
    let f = rested(&a).hub.add(&a.at, "F", Mode::Same, &[2]).unwrap();
    let mut c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 90);
    for i in 0..20 { until("it can be moved out", 10, || fs::rename(a.at.join(format!("d{i}")), r.0.join(format!("out {i}"))).is_ok()); }
    let v = question(&b, &f, 3000);
    let keep: Vec<String> = (0..3000).filter(|i| i % 100 == 0).map(|i| format!("d{}/{i}.md", i % 20)).collect();
    assert!(b.hub.allow_but(&f, &v, &keep));
    let mut seen = vec![];
    for i in 0..5 {
        ms(150 + 130 * i);
        c.cut.store(true, Relaxed);
        b.hub.stop();
        seen.push(tree(&b.at).len());
        b = dev(&r.0, 2, "Laptop");
        c = cable(&a, &b, 0);
    }
    calm(&[&a, &b], &f, 60);
    let n = (tree(&a.at).len(), tree(&b.at).len(), st(&a, &f).vanished.len());
    println!("files on the laptop at each stop: {seen:?}; at the end {n:?}");
    stops(&[&a, &b]);
    assert_eq!(n, (31, 31, 0));
}
