//! A drive that is full: nothing is lost, it is said as such, and all goes on by itself as soon as there is room. The drive is a
//! pretend one: of what the engine writes, only so many bytes fit. The person's own programs are not hindered.
use super::*;
use super::review2::{question, wild_case};
use joyportal_sync::disk::tight;

fn two(name: &str) -> (Place, Dev, Dev, Fid, Cable) {
    let r = place(name);
    let (a, b) = (dev(&r.0, 1, "Phone"), dev(&r.0, 2, "Laptop"));
    for i in 0..60u64 { put(&a, &format!("n{}/{i}.md", i % 5), &stuff(i, 300)); }
    let f = rested(&a).hub.add(&a.at, "Notes", Mode::Same, &[2]).unwrap();
    let c = cable(&a, &b, 0);
    b.hub.accept(&offered(&b, &f), &b.at).unwrap();
    calm(&[&a, &b], &f, 30);
    (r, a, b, f, c)
}

/// Little room on the laptop: what does not fit waits, and says so. The laptop's own changes still go to the phone.
#[test]
fn t102_little_room() {
    let (_r, a, b, f, _c) = two("t102");
    tight(&b.at, Some(36 << 20));
    put(&a, "painting.psd", &stuff(900, 6 << 20));
    until("no room", 20, || matches!(st(&b, &f).now, Now::NoRoom(_)) && st(&a, &f).with[0].short > 0);
    assert!(!b.at.join("painting.psd").exists() && b.at.join("n0/0.md").exists());
    put(&b, "n0/0.md", b"written on the laptop meanwhile");
    until("it goes over all the same", 10, || fs::read(a.at.join("n0/0.md")).is_ok_and(|x| x == b"written on the laptop meanwhile"));
    tight(&b.at, None);
    b.hub.look(&f);
    calm(&[&a, &b], &f, 90);
    let same = tree(&a.at) == tree(&b.at);
    stops(&[&a, &b]);
    assert!(same && fs::read(b.at.join("painting.psd")).is_ok_and(|x| x == stuff(900, 6 << 20)));
}

/// Not one byte fits any more on the laptop, not even in the notebook, and work goes on on both devices. Then there is room again.
#[test]
fn t103_not_one_byte() {
    for (i, left) in [0u64, 0, 50, 700, 20_000].into_iter().enumerate() {
        let (r, a, mut b, f, mut c) = two(&format!("t103{i}"));
        tight(&b.at, Some(left));
        if i == 1 { tight(&r.0.join("Laptop-app"), Some(0)); }
        for k in 0..12u64 { put(&b, &format!("n{}/{k}.md", k % 5), &stuff(1000 + k, 400)); }
        for k in 12..17u64 { fs::remove_file(b.at.join(format!("n{}/{k}.md", k % 5))).unwrap(); }
        fs::rename(b.at.join("n0/20.md"), b.at.join("moved.md")).unwrap();
        for k in 30..42u64 { put(&a, &format!("n{}/{k}.md", k % 5), &stuff(2000 + k, 400)); }
        for k in 42..47u64 { fs::remove_file(a.at.join(format!("n{}/{k}.md", k % 5))).unwrap(); }
        put(&a, "new.md", b"new on the phone");
        let t = Instant::now();
        until("it says so", 30, || matches!(st(&b, &f).now, Now::NoRoom(_)));
        println!("{left} bytes: said after {:?}", t.elapsed());
        ms(3000);
        // the app is started again on the full drive
        if i % 2 == 0 { c.cut.store(true, Relaxed); b.hub.stop(); b = dev(&r.0, 2, "Laptop"); c = cable(&a, &b, 0); ms(1500); }
        // nothing here was touched that a person did not touch
        for k in 0..12u64 { assert!(fs::read(b.at.join(format!("n{}/{k}.md", k % 5))).is_ok_and(|x| x == stuff(1000 + k, 400))); }
        tight(&b.at, None);
        tight(&r.0.join("Laptop-app"), None);
        let t = Instant::now();
        until("it goes on by itself", 30, || a.at.join("moved.md").exists() && b.at.join("new.md").exists());
        println!("goes on {:?} after there is room", t.elapsed());
        calm(&[&a, &b], &f, 60);
        let (x, y) = (tree(&a.at), tree(&b.at));
        stops(&[&a, &b]);
        drop(c);
        assert!(x == y, "{} and {} files", x.len(), y.len());
        assert_eq!(x.len(), 60 - 10 + 1);
        for k in 0..12u64 { assert!(x[&format!("n{}/{k}.md", k % 5)] == stuff(1000 + k, 400)); }
        for k in 30..42u64 { assert!(x[&format!("n{}/{k}.md", k % 5)] == stuff(2000 + k, 400)); }
    }
}

/// Files vanish while the drive is full, and the person answers.
#[test]
fn t104_question_on_a_full_drive() {
    let (_r, a, b, f, _c) = two("t104");
    tight(&a.at, Some(0));
    for i in 0..5 { fs::remove_dir_all(a.at.join(format!("n{i}"))).unwrap(); }
    ms(6000);
    assert_eq!(tree(&b.at).len(), 60, "passed on although nothing could be written down");
    tight(&a.at, None);
    let v = question(&a, &f, 60);
    tight(&a.at, Some(0));
    a.hub.allow(&f, &v, false);
    ms(3000);
    tight(&a.at, None);
    // the answer may have been lost with the notebook: then it is asked again
    let t = Instant::now();
    while tree(&a.at).len() < 60 && t.elapsed() < Duration::from_secs(40) { if let Some(v) = st(&a, &f).vanished.first() { a.hub.allow(&f, v, false); } ms(300); }
    calm(&[&a, &b], &f, 30);
    let n = (tree(&a.at).len(), tree(&b.at).len());
    stops(&[&a, &b]);
    assert_eq!(n, (60, 60));
}

/// Random runs of the whole service, in which the drives are full now and then.
#[test]
fn t105_random_runs_with_full_drives() {
    let (from, cases) = (get("SEED", 1), get("CASES", 6));
    let bad: Vec<String> = (from..from + cases).filter_map(|i| match std::panic::catch_unwind(|| wild_case(i, true)).unwrap_or_else(|e| Err(format!("seed {i}: panic {:?}", e.downcast_ref::<String>()))) { Ok(x) => { println!("{x}"); None } Err(e) => { println!("seed {i} FAILED"); Some(e) } }).collect();
    if let Some(e) = bad.first() { panic!("{} of {cases} went wrong\n{e}", bad.len()); }
}
