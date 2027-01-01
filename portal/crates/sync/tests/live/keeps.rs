//! A folder that some devices share among themselves, while another one only receives; and a folder that lies somewhere else now.
use super::*;

/// The laptop and the desktop share a folder; the old phone only receives.
fn three(name: &str, n: u64) -> (Place, Dev, Dev, Dev, Fid, Vec<Cable>) {
    let r = place(name);
    let (a, b, c) = (dev(&r.0, 1, "Laptop"), dev(&r.0, 2, "Desktop"), dev(&r.0, 3, "Old phone"));
    for i in 0..n { put(&a, &format!("P/{i}.jpg"), &stuff(i, 20_000)); }
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Same, &[2, 3]).unwrap();
    let l = vec![cable(&a, &b, 0), cable(&a, &c, 0), cable(&b, &c, 0)];
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    let o = offered(&c, &f);
    assert!(o.mode == Mode::Same && !o.receives);
    c.hub.accept_as(&o, &c.at, Mode::Keep, vec![]).unwrap();
    calm(&[&a, &b, &c], &f, 40);
    (r, a, b, c, f, l)
}
fn has(d: &Dev, p: &str) -> bool { d.at.join(p).exists() }
fn reads(d: &Dev, p: &str) -> Vec<u8> { fs::read(d.at.join(p)).unwrap_or_default() }
fn quiet(all: &[&Dev], f: &Fid) { until("quiet", 30, || all.iter().all(|d| st(d, f).now == Now::Same)); }
/// The others see that it has everything, and that it only receives.
fn seen(d: &Dev, f: &Fid, who: u64) -> bool { st(d, f).with.iter().any(|w| w.device == who && w.receives && w.has_all) }

#[test]
fn k1_one_only_receives() {
    let (_r, a, b, c, f, l) = three("k1", 20);
    until("seen from both", 20, || seen(&a, &f, 3) && seen(&b, &f, 3));
    assert!(st(&c, &f).receives && !st(&a, &f).receives && st(&c, &f).with.iter().all(|w| !w.receives));
    // deleted elsewhere: it stays here, and its name can be used again
    fs::remove_file(b.at.join("P/3.jpg")).unwrap();
    until("gone at the other one", 20, || !has(&a, "P/3.jpg"));
    ms(700);
    assert!(has(&c, "P/3.jpg"));
    until("counted", 10, || st(&c, &f).extra == 1);
    put(&a, "P/3.jpg", b"another picture");
    until("both", 20, || reads(&c, "P/3.jpg") == b"another picture" && tree(&c.at).values().any(|v| *v == stuff(3, 20_000)));
    // changed elsewhere: the new one comes, and the old one is in the history
    put(&b, "P/4.jpg", b"painted over");
    until("the new one", 20, || reads(&c, "P/4.jpg") == b"painted over" && reads(&a, "P/4.jpg") == b"painted over");
    assert!(!tree(&c.at).values().any(|v| *v == stuff(4, 20_000)));
    assert!(c.hub.history(&f, "P/4.jpg", None, 10).iter().any(|o| o.past.stat.size == 20_000));
    // done here: it goes to nobody
    put(&c, "P/5.jpg", b"scribbled over");
    put(&c, "P/new.jpg", b"made here");
    fs::remove_file(c.at.join("P/6.jpg")).unwrap();
    fs::rename(c.at.join("P/7.jpg"), c.at.join("P/seven.jpg")).unwrap();
    until("what was deleted here again", 20, || reads(&c, "P/6.jpg") == stuff(6, 20_000));
    until("both versions", 20, || { let t = tree(&c.at); t.values().any(|v| *v == stuff(5, 20_000)) && t.values().any(|v| v == b"scribbled over") });
    quiet(&[&a, &b, &c], &f);
    ms(1000);
    for d in [&a, &b] { assert!(!has(d, "P/new.jpg") && reads(d, "P/5.jpg") == stuff(5, 20_000) && has(d, "P/6.jpg") && has(d, "P/7.jpg") && !has(d, "P/seven.jpg"), "{}: {:?}", d.name, tree(&d.at).keys()); }
    assert_eq!(tree(&a.at), tree(&b.at));
    assert!(tree(&c.at).values().any(|v| *v == stuff(7, 20_000)));
    assert_eq!(st(&c, &f).extra, 4, "{:?}", tree(&c.at).keys());
    until("still seen", 20, || seen(&a, &f, 3) && seen(&b, &f, 3));
    // and then it is quiet: nobody asks again and again
    let sent = || l.iter().map(|x| x.sent.load(Relaxed)).sum::<u64>();
    let before = sent();
    ms(6000);
    println!("at rest {} bytes in 6 seconds", sent() - before);
    assert!(sent() - before < 6000, "{} bytes in 6 seconds", sent() - before);
    stops(&[&a, &b, &c]);
}

/// It takes part again: nothing is deleted there, and all that it kept goes to the others. Also if the power goes at that very moment.
#[test]
fn k2_takes_part_again() {
    for cut in [false, true] {
        let (r, a, b, c, f, l) = three(&format!("k2-{cut}"), 20);
        for i in 0..5 { fs::remove_file(a.at.join(format!("P/{i}.jpg"))).unwrap(); }
        until("gone", 20, || (0..5).all(|i| !has(&b, &format!("P/{i}.jpg"))));
        put(&c, "P/new.jpg", b"made here");
        put(&b, "P/9.jpg", b"newer");
        until("counted", 20, || st(&c, &f).extra == 6 && reads(&c, "P/9.jpg") == b"newer");
        let c = if cut {
            drop(l);
            assert!(c.hub.set_mode(&f, Mode::Same).unwrap());
            c.hub.stop();
            drop(c);
            dev(&r.0, 3, "Old phone")
        } else { std::mem::forget(l); assert!(c.hub.set_mode(&f, Mode::Same).unwrap()); c };
        let _l = cut.then(|| [cable(&a, &b, 0), cable(&a, &c, 0), cable(&b, &c, 0)]);
        until("everything everywhere", 40, || [&a, &b, &c].iter().all(|d| tree(&d.at).len() == 21 && reads(d, "P/new.jpg") == b"made here"));
        calm(&[&a, &b, &c], &f, 40);
        assert!(reads(&a, "P/9.jpg") == b"newer" && (0..5).all(|i| reads(&b, &format!("P/{i}.jpg")) == stuff(i, 20_000)));
        assert!(!st(&c, &f).receives && st(&c, &f).extra == 0);
        until("known", 20, || st(&a, &f).with.iter().chain(&st(&b, &f).with).all(|w| !w.receives));
        // and from now on it is like the others
        fs::remove_file(c.at.join("P/8.jpg")).unwrap();
        until("gone everywhere", 20, || !has(&a, "P/8.jpg") && !has(&b, "P/8.jpg"));
        // and back once more
        assert!(c.hub.set_mode(&f, Mode::Keep).unwrap());
        until("known", 20, || seen(&a, &f, 3) && seen(&b, &f, 3));
        fs::remove_file(a.at.join("P/10.jpg")).unwrap();
        until("gone", 20, || !has(&b, "P/10.jpg"));
        ms(700);
        assert!(has(&c, "P/10.jpg"));
        stops(&[&a, &b, &c]);
    }
}

/// A question is answered while one only receives: it is not asked there, and it does not lose anything.
#[test]
fn k3_the_question() {
    let (_r, a, b, c, f, _l) = three("k3", 40);
    for i in 0..30 { fs::remove_file(a.at.join(format!("P/{i}.jpg"))).unwrap(); }
    until("the question", 20, || st(&a, &f).vanished.iter().any(|v| v.files == 30));
    let v = st(&a, &f).vanished[0].clone();
    assert!(a.hub.allow(&f, &v, true));
    until("gone", 30, || tree(&a.at).len() == 10 && tree(&b.at).len() == 10);
    ms(1000);
    assert_eq!(tree(&c.at).len(), 40);
    until("counted", 20, || st(&c, &f).extra == 30);
    assert!(c.hub.put_back(&f, 1, None).is_none(), "whoever only receives has nothing to put back for all");
    stops(&[&a, &b, &c]);
}

/// Where the other one only gives, there is nothing to choose; and an offer that comes from one that only receives says so.
#[test]
fn k4_choices() {
    let r = place("k4");
    let (a, b, c) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"), dev(&r.0, 3, "Tablet"));
    put(&a, "x.jpg", b"x");
    let f = rested(&a).hub.add(&a.at, "Photos", Mode::Give, &[2]).unwrap();
    let l1 = cable(&a, &b, 0);
    b.hub.accept_as(&offered(&b, &f), &b.at, Mode::Same, vec![]).unwrap();
    until("it", 20, || has(&b, "x.jpg"));
    assert!(st(&b, &f).receives && !b.hub.set_mode(&f, Mode::Same).unwrap() && !a.hub.set_mode(&f, Mode::Keep).unwrap());
    assert!(st(&a, &f).with[0].receives);
    let (a2, b2, c2) = (r.0.join("a2"), r.0.join("b2"), r.0.join("c2"));
    for x in [&a2, &b2, &c2] { fs::create_dir_all(x).unwrap(); }
    fs::write(a2.join("n.md"), b"a note").unwrap();
    fs::write(a2.join("n.tmp"), b"nothing for the other one").unwrap();
    let g = a.hub.add(&a2, "Notes", Mode::Same, &[2]).unwrap();
    b.hub.accept_as(&offered(&b, &g), &b2, Mode::Keep, vec!["*.tmp".into()]).unwrap();
    until("the note", 20, || b2.join("n.md").exists());
    ms(500);
    assert!(!b2.join("n.tmp").exists(), "left out from the first moment");
    // the one that only receives offers it to a third one
    b.hub.share(&g, 3).unwrap();
    let _l2 = cable(&b, &c, 0);
    let o = offered(&c, &g);
    assert!(o.receives && o.mode == Mode::Same);
    c.hub.accept(&o, &c2).unwrap();
    ms(1500);
    assert!(!c2.join("n.md").exists(), "whoever only receives gives nothing");
    // as soon as the first one is there it comes
    let _l3 = cable(&a, &c, 0);
    until("the note", 20, || c2.join("n.md").exists());
    ms(1500); // whoever deletes it in the very instant in which it arrives gets it once more
    fs::remove_file(c2.join("n.md")).unwrap();
    until("gone at the first one", 20, || !a2.join("n.md").exists());
    ms(500);
    assert!(b2.join("n.md").exists());
    drop(l1);
    stops(&[&a, &b, &c]);
}

/// The person moved the folder. It is told apart from a drive that is not there, only the very same folder counts, and nothing gets lost.
#[test]
fn k5_moved() {
    let (r, a, b, f, l) = pair("k5", &[("a.md", b"a"), ("b.md", b"b"), ("c.md", b"c")]);
    drop(l);
    a.hub.stop();
    drop(a);
    fs::rename(r.0.join("Laptop"), r.0.join("Notes 2026")).unwrap();
    fs::create_dir_all(r.0.join("Laptop")).unwrap();
    let a = dev(&r.0, 1, "Laptop");
    until("not found", 20, || st(&a, &f).now == Now::NotFound);
    let _l = cable(&a, &b, 0);
    ms(500);
    assert_eq!(tree(&b.at).len(), 3);
    let to = r.0.join("Notes 2026");
    assert!(matches!(a.hub.moved(&f, &r.0.join("Phone-app")), Err(Refuse::NotThere)));
    fs::remove_file(to.join("a.md")).unwrap();
    fs::write(to.join("b.md"), b"written after the move").unwrap();
    a.hub.moved(&f, &to).unwrap();
    until("all there", 30, || fs::read(to.join("a.md")).is_ok_and(|x| x == b"a") && reads(&b, "b.md") == b"written after the move");
    until("quiet", 20, || st(&a, &f).now == Now::Same && st(&b, &f).now == Now::Same);
    assert_eq!(tree(&to), tree(&b.at));
    assert!(matches!(a.hub.moved(&f, &to), Err(Refuse::Other(_))));
    fs::write(to.join("d.md"), b"d").unwrap();
    until("goes on", 20, || has(&b, "d.md"));
    // remembered
    a.hub.stop();
    drop(a);
    let a = dev(&r.0, 1, "Laptop");
    assert_eq!(a.hub.folders()[0].path, to);
    until("quiet", 20, || st(&a, &f).now == Now::Same || st(&a, &f).now == Now::Alone);
    stops(&[&a, &b]);
}

/// The switch is turned back and forth while things happen everywhere: nothing that somebody still wants is lost.
#[test]
fn k6_back_and_forth() {
    let (_r, a, b, c, f, _l) = three("k6", 30);
    let mut r = Rng(get("SEED", 7));
    let mut written = std::collections::BTreeSet::new();
    for i in 0..40u64 {
        let d = [&a, &b, &c][r.r(3)];
        let x = format!("text {i}").into_bytes();
        put(d, &format!("N/{i}.md"), &x);
        written.insert(x);
        if r.r(4) == 0 { let _ = c.hub.set_mode(&f, if r.r(2) == 0 { Mode::Keep } else { Mode::Same }); }
        ms(r.r(300) as u64);
    }
    c.hub.set_mode(&f, Mode::Same).unwrap();
    until("all", 60, || [&a, &b, &c].iter().all(|d| { let t = tree(&d.at); written.iter().all(|w| t.values().any(|v| v == w)) }));
    calm(&[&a, &b, &c], &f, 60);
    assert_eq!(tree(&a.at).len(), 70, "{:?}", tree(&a.at).keys());
    stops(&[&a, &b, &c]);
}

/// The list of folders as 1.1 and the first drafts of this version wrote it.
#[test]
fn k7_old_lists() {
    #[derive(serde::Serialize)]
    struct Old { id: Fid, name: String, path: PathBuf, mode: Mode, with: Vec<u64>, heard_of: Vec<u64>, without: Vec<u64>, paused: bool, skip: Vec<String> }
    for head in [&b""[..], b"joy-portal folders2"] {
        let (r, a, b, f, l) = pair("k7", &[("a.md", b"a")]);
        drop(l);
        a.hub.stop();
        drop(a);
        let list = r.0.join("Laptop-app/folders");
        assert!(fs::read(&list).unwrap().starts_with(b"joy-portal folders3"));
        let old = Old { id: f, name: "F".into(), path: r.0.join("Laptop"), mode: Mode::Same, with: vec![2], heard_of: vec![], without: vec![], paused: false, skip: vec!["*.tmp".into()] };
        fs::write(&list, [head, &postcard::to_allocvec(&vec![old]).unwrap()].concat()).unwrap();
        let a = dev(&r.0, 1, "Laptop");
        assert_eq!(a.hub.folders()[0].skip, ["*.tmp"]);
        let _l = cable(&a, &b, 0);
        put(&a, "b.md", b"b");
        calm(&[&a, &b], &f, 30);
        assert_eq!(tree(&b.at).len(), 2);
        assert!(!st(&a, &f).receives);
        stops(&[&a, &b]);
    }
}

/// The laptop and the desktop let the folder go and join anew, and all that is left of before is the old phone, which only receives.
/// It never tells what it knows, so nobody must wait for it: neither while it is there nor while it lies in a drawer.
#[test]
fn k8_only_the_one_that_receives_is_left() {
    for away in [false, true] {
        let (r, a, b, c, f, l) = three(if away { "k8b" } else { "k8a" }, 5);
        until("all", 20, || (0..5).all(|i| has(&c, &format!("P/{i}.jpg"))));
        put(&c, "mine.md", b"written on the old phone");
        for d in [&a, &b] { d.hub.forget(&f).unwrap(); }
        let (a2, b2) = (r.0.join("a2"), r.0.join("b2"));
        for x in [&a2, &b2] { fs::create_dir_all(x).unwrap(); }
        fs::write(a2.join("one.md"), b"one").unwrap();
        ms(300);
        let (oa, ob) = (offered(&a, &f), offered(&b, &f));
        a.hub.accept(&oa, &a2).unwrap();
        b.hub.accept(&ob, &b2).unwrap();
        if away { for x in &l[1..] { x.cut.store(true, Relaxed); } }
        until("one", 20, || fs::read(b2.join("one.md")).is_ok_and(|x| x == b"one"));
        fs::write(b2.join("two.md"), b"two").unwrap();
        until("two", 20, || fs::read(a2.join("two.md")).is_ok_and(|x| x == b"two"));
        until("done", 30, || [&a, &b].iter().all(|d| matches!(st(d, &f).now, Now::Same | Now::Alone)));
        // what the phone had stays there, and it gave nothing
        assert!((0..5).all(|i| has(&c, &format!("P/{i}.jpg"))) && has(&c, "mine.md") && tree(&a2).len() == 2);
        if !away {
            until("the phone receives", 20, || reads(&c, "one.md") == b"one" && reads(&c, "two.md") == b"two");
            // now it takes part again, and all of it comes
            assert!(c.hub.set_mode(&f, Mode::Same).unwrap());
            until("all of it", 30, || [&a2, &b2].iter().all(|x| x.join("mine.md").exists() && x.join("P/4.jpg").exists()));
        }
        stops(&[&a, &b, &c]);
    }
}

/// "Take part again" in the very moment in which something is deleted elsewhere: as soon as the screen says that a file is only here,
/// it goes to all. The news must not be forgotten because it was not written down yet.
#[test]
fn k9_takes_part_again_while_news_come() {
    // so many that nobody asks whether the deletions were meant
    let (_r, a, b, c, f, _l) = three("k9", 150);
    for i in 0..16 {
        let p = format!("n{i}.md");
        c.hub.set_mode(&f, Mode::Keep).unwrap();
        until("it is said there", 20, || st(&a, &f).with.iter().any(|w| w.device == 3 && w.receives));
        put(&a, &p, format!("note {i}").as_bytes());
        until("everywhere", 20, || has(&b, &p) && has(&c, &p));
        quiet(&[&a, &b, &c], &f);
        ms(100); // whoever deletes it in the very instant in which it arrives gets it once more
        let paused = i % 4 == 3;
        fs::remove_file(b.at.join(&p)).unwrap();
        let t = Instant::now();
        while st(&c, &f).extra == 0 { std::thread::yield_now(); assert!(t.elapsed() < Duration::from_secs(20), "{p} was never told: {:?}", st(&b, &f).now); }
        if paused { c.hub.pause(&f, true).unwrap(); }
        assert!(c.hub.set_mode(&f, Mode::Same).unwrap());
        if paused { c.hub.pause(&f, false).unwrap(); }
        until(&format!("{p} comes back everywhere"), 20, || has(&a, &p) && has(&b, &p) && has(&c, &p));
        quiet(&[&a, &b, &c], &f);
        until("nothing is only here", 20, || st(&c, &f).extra == 0);
    }
    stops(&[&a, &b, &c]);
}
