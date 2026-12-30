//! Files between two real nodes on this PC, with `Talk` on both sides.

mod common;

use std::{fs, time::Instant};

use common::*;
use portal_net::{JobState, JobUpdate};

#[test]
fn one_gigabyte_resumes_after_each_side_is_dropped() {
    let size = 1024 * MB;
    let (a, b) = (Device::new(), Device::new());
    let source = a.dir.path().join("big.bin");
    let want = make_file(&source, size, 2);
    let (ra, rb) = pair(&a, &b);
    let started = Instant::now();
    let job = ra.courier().send_files(b.id(), vec![source]).unwrap()[0].clone();

    // Cut one: the receiver goes away.
    rb.job("first 300 MB", |u| moving(u) && u.done >= 300 * MB);
    drop(rb);
    let rb = b.start();
    introduce(&rb, &ra);
    let again = rb.job("resume after receiver restart", |u| {
        u.job == job && moving(u)
    });
    assert!(
        again.resumed_from >= 250 * MB,
        "started again: {}",
        again.resumed_from
    );
    println!(
        "receiver restarted: resumed from {} MB",
        again.resumed_from / MB
    );

    // Cut two: the sender goes away; its queue must bring the job back.
    let first = again.resumed_from;
    rb.job("600 MB", |u| moving(u) && u.done >= 600 * MB);
    drop(ra);
    rb.job("waiting", |u| u.state == JobState::Waiting);
    let before = rb.courier().stats().bytes_in;
    let ra = a.start();
    introduce(&ra, &rb);
    let third = rb.job("resume after sender restart", moving);
    assert!(
        third.resumed_from > first,
        "lost ground: {}",
        third.resumed_from
    );
    println!(
        "sender restarted: resumed from {} MB",
        third.resumed_from / MB
    );

    let done = rb.job("done", |u| u.state == JobState::Done);
    ra.job("sender done", |u| u.state == JobState::Done);
    // Proof it did not start again: only the missing bytes crossed this time.
    assert_eq!(
        rb.courier().stats().bytes_in - before,
        size - third.resumed_from
    );
    assert_eq!(ra.courier().stats().bytes_out, size - third.resumed_from);
    assert_eq!(done.saved.len(), 1);
    assert_eq!(hash_of(&done.saved[0]), want);
    assert_eq!(entries(&b.inbox()), ["big.bin"]);
    println!("1 GB with two cuts took {:?}", started.elapsed());
}

#[test]
fn a_job_waits_for_an_absent_device_and_survives_a_restart() {
    let (a, b) = (Device::new(), Device::new());
    a.allow(&b);
    b.allow(&a);
    let file = a.dir.path().join("later.bin");
    let want = make_file(&file, 3 * MB, 3);

    let ra = a.start();
    let job = ra.courier().send_files(b.id(), vec![file]).unwrap()[0].clone();
    ra.job("waiting", |u| u.state == JobState::Waiting);
    assert_eq!(ra.courier().waiting_for(), [b.id()]);
    drop(ra);

    let ra = a.start();
    let rb = b.start();
    introduce(&rb, &ra);
    let done = rb.job("done", |u| u.job == job && u.state == JobState::Done);
    assert_eq!(hash_of(&done.saved[0]), want);
    ra.job("sender done", |u| u.state == JobState::Done);
    // The list is written right after the news that it is done.
    let end = std::time::Instant::now() + std::time::Duration::from_secs(5);
    while !ra.courier().waiting_for().is_empty() {
        assert!(std::time::Instant::now() < end, "still waiting for it");
        std::thread::sleep(std::time::Duration::from_millis(5));
    }
}

#[test]
fn a_changed_source_starts_that_file_again() {
    let (a, b) = (Device::new(), Device::new());
    let source = a.dir.path().join("doc.bin");
    make_file(&source, 200 * MB, 4);
    let (ra, rb) = pair(&a, &b);
    let job = ra
        .courier()
        .send_files(b.id(), vec![source.clone()])
        .unwrap()[0]
        .clone();
    rb.job("some", |u| moving(u) && u.done >= 40 * MB);
    drop(ra);
    rb.job("waiting", |u| u.state == JobState::Waiting);

    let want = make_file(&source, 200 * MB, 5);
    let ra = a.start();
    introduce(&ra, &rb);
    let again = rb.job("restart", |u| u.job == job && moving(u));
    assert_eq!(again.resumed_from, 0);
    let done = rb.job("done", |u| u.state == JobState::Done);
    assert_eq!(hash_of(&done.saved[0]), want);
}

#[test]
fn folders_with_odd_names_and_no_overwriting() {
    let (a, b) = (Device::new(), Device::new());
    let folder = "Holiday é 日本 (1)";
    let root = a.dir.path().join(folder);
    let odd = [
        "plain.txt",
        ".hidden",
        "spaces  inside .txt",
        "#%&;'=+,@[]{}!~$^`.bin",
        "🎨 art.png",
        "v1.0/no extension",
        "a/b/c/d/e/f/deep.txt",
        "empty file",
        "COM10",
        "Ω.tar.gz",
    ];
    for (i, name) in odd.iter().enumerate() {
        let p = root.join(name);
        fs::create_dir_all(p.parent().unwrap()).unwrap();
        let body = if *name == "empty file" {
            vec![]
        } else {
            vec![i as u8; 100_000 + i]
        };
        fs::write(&p, body).unwrap();
    }
    fs::create_dir_all(root.join("empty folder")).unwrap();
    // More small files than may be under way at once.
    for i in 0..60 {
        fs::write(root.join(format!("many {i:02}")), format!("{i}")).unwrap();
    }
    let outside = a.dir.path().join("outside");
    fs::create_dir_all(&outside).unwrap();
    fs::write(outside.join("private.txt"), "not yours").unwrap();
    #[cfg(windows)]
    assert!(
        std::process::Command::new("cmd")
            .args(["/C", "mklink", "/J"])
            .arg(root.join("escape"))
            .arg(&outside)
            .output()
            .unwrap()
            .status
            .success()
    );
    #[cfg(unix)]
    std::os::unix::fs::symlink(&outside, root.join("escape")).unwrap();
    let single = a.dir.path().join("note.txt");
    fs::write(&single, "one").unwrap();

    let (ra, rb) = pair(&a, &b);
    // Things already there that must not be touched.
    fs::write(b.inbox().join("note.txt"), "mine").unwrap();
    for _ in 0..2 {
        let jobs = ra
            .courier()
            .send_files(b.id(), vec![root.clone(), single.clone()])
            .unwrap();
        for job in &jobs {
            rb.job("done", |u| &u.job == job && u.state == JobState::Done);
        }
        let sent = ra.job("sent", |u| u.job == jobs[0] && u.state == JobState::Done);
        assert_eq!(sent.skipped, [format!("{folder}/escape")]);
        ra.job("sent", |u| u.job == jobs[1] && u.state == JobState::Done);
    }
    assert_eq!(
        entries(&b.inbox()),
        [
            folder.to_string(),
            format!("{folder} (2)"),
            "note (2).txt".into(),
            "note (3).txt".into(),
            "note.txt".into()
        ]
    );
    assert_eq!(
        fs::read_to_string(b.inbox().join("note.txt")).unwrap(),
        "mine"
    );
    for copy in [folder.to_string(), format!("{folder} (2)")] {
        for name in odd {
            assert_eq!(
                fs::read(b.inbox().join(&copy).join(name)).unwrap(),
                fs::read(root.join(name)).unwrap(),
                "{copy}/{name}"
            );
        }
        assert_eq!(
            fs::read_to_string(b.inbox().join(&copy).join("many 59")).unwrap(),
            "59"
        );
        assert!(b.inbox().join(&copy).join("empty folder").is_dir());
        assert!(!b.inbox().join(&copy).join("escape").exists());
    }
}

#[test]
fn either_side_can_cancel() {
    let (a, b) = (Device::new(), Device::new());
    let source = a.dir.path().join("big.bin");
    make_file(&source, 300 * MB, 6);
    let (ra, rb) = pair(&a, &b);
    let cancelled = |u: &JobUpdate| u.state == JobState::Cancelled;
    let send = |ra: &Station| {
        ra.courier()
            .send_files(b.id(), vec![source.clone()])
            .unwrap()[0]
            .clone()
    };
    let under_way = |rb: &Station, job: &str| {
        rb.job("moving", |u| u.job == job && moving(u) && u.done > 20 * MB);
    };
    let nothing_left = || {
        let end = Instant::now() + LIMIT;
        while !entries(&b.inbox()).is_empty() {
            assert!(Instant::now() < end, "{:?}", entries(&b.inbox()));
            std::thread::sleep(std::time::Duration::from_millis(20));
        }
    };

    // The sender cancels.
    let job = send(&ra);
    under_way(&rb, &job);
    ra.courier().cancel(&job);
    ra.job("sender told", cancelled);
    rb.job("receiver told", cancelled);
    nothing_left();

    // The receiver cancels.
    let job = send(&ra);
    under_way(&rb, &job);
    rb.courier().cancel(&job);
    rb.job("receiver", cancelled);
    ra.job("sender", |u| u.job == job && u.state == JobState::Cancelled);
    nothing_left();

    // The receiver cancels while the sender is away.
    let job = send(&ra);
    under_way(&rb, &job);
    drop(ra);
    rb.job("waiting", |u| u.state == JobState::Waiting);
    rb.courier().cancel(&job);
    rb.job("receiver", cancelled);
    let ra = a.start();
    introduce(&ra, &rb);
    ra.job("sender hears later", |u| {
        u.job == job && u.state == JobState::Cancelled
    });
    nothing_left();

    // The sender cancels while the receiver is away.
    let job = send(&ra);
    under_way(&rb, &job);
    drop(rb);
    ra.job("waiting", |u| u.job == job && u.state == JobState::Waiting);
    ra.courier().cancel(&job);
    ra.job("sender", cancelled);
    let rb = b.start();
    introduce(&rb, &ra);
    rb.job("receiver hears later", |u| {
        u.job == job && u.state == JobState::Cancelled
    });
    nothing_left();
}
