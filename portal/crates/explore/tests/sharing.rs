//! The folders lent for what is fetched to be shared. Made-up files only.

use std::{
    fs,
    sync::Arc,
    time::{Duration, SystemTime},
};

use joyportal_explore::{Explore, disk::RealDisk, places::Place};

#[test]
fn what_was_fetched_goes_after_a_day_and_nothing_else_does() {
    let dir = std::env::temp_dir().join(format!("Claude test sharing {}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let (his, root) = (dir.join("Claude test his"), dir.join("own/files-share"));
    fs::create_dir(&his).unwrap();
    let place = Place {
        id: "1".into(),
        name: "His".into(),
        path: his.clone(),
    };
    let explore = Explore::new(Arc::new(RealDisk), "me", vec![place]);
    assert!(
        explore.lend(&his).is_err() && explore.lend(&his.join("new")).is_err(),
        "never in a folder of his"
    );
    assert_eq!(fs::read_dir(&his).unwrap().count(), 0);

    let [ready, short, wrong, going] = [(); 4].map(|()| explore.lend(&root).unwrap());
    for file in [
        ready.join("a.txt"),
        short.join("a.txt"),
        wrong.join("a.txt"),
        going.join("a.txt"),
    ] {
        fs::write(file, "Claude test").unwrap();
    }
    fs::create_dir(wrong.join("folder")).unwrap();
    assert!(explore.arrived(&short, 2).is_err());
    assert!(explore.arrived(&wrong, 2).is_err());
    assert_eq!(explore.arrived(&ready, 1).unwrap(), [ready.join("a.txt")]);
    explore.discard(&short);
    explore.discard(&wrong);
    assert!(!short.exists() && !wrong.exists());
    let other = root.join("Claude test other");
    fs::create_dir(&other).unwrap();

    let hours = |h: u64| Duration::from_secs(h * 3600);
    explore.sweep_shared(&root, SystemTime::now() + hours(23));
    assert!(ready.exists());
    explore.sweep_shared(&root, SystemTime::now() + hours(25));
    assert!(!ready.exists());
    // What is still under way, and what is not ours to name, stays.
    assert!(going.join("a.txt").exists() && other.exists());
    // A clock that was set back does not keep it for ever.
    explore.arrived(&going, 1).unwrap();
    explore.sweep_shared(&root, SystemTime::now() - hours(25));
    assert!(!going.exists() && other.exists());
    explore.sweep_shared(&dir.join("nowhere"), SystemTime::now());
    fs::remove_dir_all(&dir).unwrap();
}
