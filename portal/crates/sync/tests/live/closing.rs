//! The app closes at the very moment something is being changed: the list of folders is never written while it is taken apart.
use super::*;

#[test]
fn closing_while_something_changes_forgets_no_folder() {
    let p = place("closing");
    let app = p.0.join("app");
    let kept: Vec<Fid> = {
        let (hub, _ev) = Hub::start(&app, 1, "Desk").unwrap();
        let ids = (0..3).map(|n| { let at = p.0.join(format!("kept {n}")); fs::create_dir_all(&at).unwrap(); hub.add(&at, "kept", Mode::Same, &[]).unwrap() }).collect();
        hub.stop();
        ids
    };
    for round in 0..get("ROUNDS", 60) {
        let (hub, _ev) = Hub::start(&app, 1, "Desk").unwrap();
        assert!(kept.iter().all(|k| hub.folders().iter().any(|f| f.id == *k)), "round {round}: only {} of 3 are left", hub.folders().iter().filter(|f| kept.contains(&f.id)).count());
        // what was added at such a moment is known at the next start, or the person was told that it is not
        let new = p.0.join(format!("new {round}"));
        fs::create_dir_all(&new).unwrap();
        let over = AtomicBool::new(false);
        let added = std::thread::scope(|s| {
            let work: Vec<_> = (0..4u64).map(|n| { let (hub, kept, over) = (&hub, &kept, &over); s.spawn(move || { let mut i = n; while !over.load(Relaxed) { i += 1; match n { 0 => drop(hub.drop_device(i)), 1 => drop(hub.share(&kept[0], i)), 2 => drop(hub.rename(&kept[1], &format!("kept {i}"))), _ => drop(hub.pause(&kept[2], i % 2 == 0)) } } }) }).collect();
            let adds = s.spawn(|| { std::thread::sleep(Duration::from_millis(round % 12)); hub.add(&new, "new", Mode::Same, &[]) });
            std::thread::sleep(Duration::from_millis(5 + round % 7));
            hub.stop();
            let added = adds.join().unwrap();
            std::thread::sleep(Duration::from_millis(5));
            over.store(true, Relaxed);
            for w in work { w.join().unwrap(); }
            added
        });
        drop(hub);
        let (hub, _ev) = Hub::start(&app, 1, "Desk").unwrap();
        assert_eq!(added.is_ok(), hub.folders().iter().any(|f| f.path == new), "round {round}: {added:?}");
        if let Ok(id) = added { hub.forget(&id).unwrap(); }
        hub.stop();
    }
}
