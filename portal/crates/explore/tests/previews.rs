//! Previews: made once, kept under a limit in the program's own folder,
//! two at a time, and never anything written where the file lies.

use joyportal_explore::disk::{PretendDisk, RealDisk, Seen};
use joyportal_explore::places::{Fault, Place};
use joyportal_explore::preview::{self, Cache, Made, Maker, Want};
use joyportal_explore::{Explore, Tell};
use serde_json::{Value, json};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::{Arc, Condvar, Mutex};
use std::time::{Duration, Instant};

fn at(rest: &str) -> PathBuf {
    let top = if cfg!(windows) {
        PathBuf::from(r"C:\made-up")
    } else {
        PathBuf::from("/made-up")
    };
    rest.split('/')
        .filter(|p| !p.is_empty())
        .fold(top, |p, part| p.join(part))
}

fn text(path: &Path) -> String {
    path.to_string_lossy().into_owned()
}

/// A made-up folder of the program's own, removed again when the test ends.
struct Own(PathBuf);

impl Own {
    fn new(tag: &str) -> Self {
        let dir = std::env::temp_dir().join(format!(
            "joyportal-explore-previews-{tag}-{}",
            std::process::id()
        ));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        Own(dir)
    }
}

impl Drop for Own {
    fn drop(&mut self) {
        let _ = std::fs::remove_dir_all(&self.0);
    }
}

/// A maker for tests: a "picture" of `bytes` bytes, counted, and held at a gate while it is shut.
struct Pretend {
    bytes: usize,
    calls: AtomicUsize,
    inside: AtomicUsize,
    most_inside: AtomicUsize,
    began: Mutex<Vec<String>>,
    shut: Mutex<bool>,
    opened: Condvar,
}

impl Pretend {
    fn new(bytes: usize) -> Arc<Self> {
        Arc::new(Pretend {
            bytes,
            calls: AtomicUsize::new(0),
            inside: AtomicUsize::new(0),
            most_inside: AtomicUsize::new(0),
            began: Mutex::default(),
            shut: Mutex::new(false),
            opened: Condvar::new(),
        })
    }

    fn shut(&self, shut: bool) {
        *self.shut.lock().unwrap() = shut;
        self.opened.notify_all();
    }

    fn calls(&self) -> usize {
        self.calls.load(Ordering::SeqCst)
    }
}

impl Maker for Pretend {
    fn make(&self, want: &Want) -> Result<Made, Fault> {
        self.calls.fetch_add(1, Ordering::SeqCst);
        let name = want
            .file
            .file_name()
            .unwrap()
            .to_string_lossy()
            .into_owned();
        self.began.lock().unwrap().push(name.clone());
        let inside = self.inside.fetch_add(1, Ordering::SeqCst) + 1;
        self.most_inside.fetch_max(inside, Ordering::SeqCst);
        let mut shut = self.shut.lock().unwrap();
        while *shut {
            shut = self.opened.wait(shut).unwrap();
        }
        drop(shut);
        self.inside.fetch_sub(1, Ordering::SeqCst);
        if name.contains("panic") {
            panic!("a maker that breaks (meant, in a test)");
        }
        if name.contains("bad") {
            return Err("That file is damaged".into());
        }
        Ok(Made {
            form: if want.moving { "strip" } else { "picture" }.into(),
            ext: "jpg".into(),
            bytes: vec![7; self.bytes],
            more: json!({"side_made": want.side, "kind": want.kind, "length_ms": want.length_ms}),
        })
    }
}

type Told = Arc<Mutex<Vec<(String, Value)>>>;

fn listener() -> (Told, Tell) {
    let told: Told = Arc::default();
    let tell: Tell = {
        let told = told.clone();
        Arc::new(move |name: &str, data: Value| told.lock().unwrap().push((name.to_string(), data)))
    };
    (told, tell)
}

/// Waits until `n` things were told, and gives them.
fn wait_for(told: &Told, n: usize) -> Vec<(String, Value)> {
    let began = Instant::now();
    while told.lock().unwrap().len() < n && began.elapsed() < Duration::from_secs(30) {
        std::thread::sleep(Duration::from_millis(5));
    }
    let got = told.lock().unwrap().clone();
    assert!(
        got.len() >= n,
        "only {} of {n} were told: {got:?}",
        got.len()
    );
    got
}

fn wait_until(what: &str, mut is: impl FnMut() -> bool) {
    let began = Instant::now();
    while !is() {
        assert!(
            began.elapsed() < Duration::from_secs(30),
            "waited in vain for {what}"
        );
        std::thread::sleep(Duration::from_millis(5));
    }
}

fn joy() -> Vec<Place> {
    vec![Place {
        id: "joy".into(),
        name: "Joy".into(),
        path: at("joy"),
    }]
}

fn ask(explore: &Explore, path: &Path, side: u32, moving: bool) -> Result<Value, Fault> {
    explore
        .command(
            "files_preview",
            &json!({"path": text(path), "side": side, "moving": moving}),
        )
        .unwrap()
}

#[test]
fn a_preview_is_made_once_and_kept_also_over_a_restart() {
    let own = Own::new("once");
    let disk = Arc::new(PretendDisk::new());
    disk.file(at("joy"), "film.mp4", 5_000, 10);
    disk.file(at("joy"), "odd 日本語 🎨 'name'.png", 50, 11);
    let film = at("joy").join("film.mp4");
    let maker = Pretend::new(1_000);
    let (told, tell) = listener();
    let explore = Explore::new(disk.clone(), "this-device", joy())
        .listen(tell.clone())
        .previews(&own.0, 1_000_000, maker.clone());

    // Not there yet: nothing now, and the event when it is made.
    assert_eq!(
        ask(&explore, &film, 200, false).unwrap(),
        json!({"form": "none", "wait": true})
    );
    let events = wait_for(&told, 1);
    let (name, ready) = &events[0];
    assert_eq!(name, "files_preview_ready");
    assert_eq!(
        (
            ready["path"].clone(),
            ready["side"].clone(),
            ready["moving"].clone()
        ),
        (json!(text(&film)), json!(240), json!(false))
    );
    assert_eq!(
        (ready["form"].clone(), ready["kind"].clone()),
        (json!("picture"), json!("video"))
    );
    let short = ready["file"].as_str().unwrap();
    assert!(
        short.len() == 36 && short.ends_with(".jpg") && !short.contains(['/', '\\', ':']),
        "a short name, never a path: {short}"
    );
    let file = own.0.join(short);
    assert_eq!(std::fs::read(&file).unwrap(), vec![7; 1_000]);

    // Asked again, and a few pixels smaller: the same picture, at once, not made again.
    for side in [200, 240, 161] {
        let again = ask(&explore, &film, side, false).unwrap();
        assert_eq!(
            (again["form"].clone(), again["file"].clone()),
            (json!("picture"), ready["file"].clone()),
            "side {side}"
        );
    }
    assert_eq!(maker.calls(), 1);
    // A larger one and a strip are their own.
    assert_eq!(ask(&explore, &film, 700, false).unwrap()["wait"], true);
    assert_eq!(ask(&explore, &film, 320, true).unwrap()["wait"], true);
    let events = wait_for(&told, 3);
    assert!(
        events
            .iter()
            .any(|e| e.1["side"] == 720 && e.1["form"] == "picture")
    );
    assert!(
        events
            .iter()
            .any(|e| e.1["side"] == 320 && e.1["form"] == "strip" && e.1["moving"] == true)
    );
    // Odd names are no trouble: the name of what is kept is made of plain letters.
    let odd = at("joy").join("odd 日本語 🎨 'name'.png");
    ask(&explore, &odd, 240, false).unwrap();
    let events = wait_for(&told, 4);
    assert_eq!(events[3].1["path"], json!(text(&odd)));
    assert_eq!(maker.calls(), 4);
    wait_until("the line to empty", || !explore.making());
    drop(explore);

    // After a restart all of it is still there.
    let explore = Explore::new(disk.clone(), "this-device", joy())
        .listen(tell)
        .previews(&own.0, 1_000_000, maker.clone());
    assert_eq!(
        ask(&explore, &film, 240, false).unwrap()["file"],
        ready["file"]
    );
    assert_eq!(ask(&explore, &film, 320, true).unwrap()["form"], "strip");
    assert_eq!(maker.calls(), 4);

    // The film changed: its preview is made anew, under a new name.
    disk.file(at("joy"), "film.mp4", 6_000, 20);
    assert_eq!(ask(&explore, &film, 240, false).unwrap()["wait"], true);
    let events = wait_for(&told, 5);
    assert_ne!(events[4].1["file"], ready["file"]);
    assert_eq!(maker.calls(), 5);
    // Only the store's own names lie in its folder.
    for item in std::fs::read_dir(&own.0).unwrap() {
        let name = item.unwrap().file_name().into_string().unwrap();
        let (stem, end) = name.split_once('.').unwrap();
        assert!(
            stem.len() == 32 && (end == "jpg" || end == "json"),
            "{name}"
        );
    }
}

fn made(bytes: usize) -> Made {
    Made {
        form: "picture".into(),
        ext: "webp".into(),
        bytes: vec![1; bytes],
        more: Value::Null,
    }
}

fn key_of(n: u32) -> String {
    preview::key(Path::new("made-up"), u64::from(n), 0, 240, false)
}

#[test]
fn the_store_stays_under_its_limit_and_throws_out_what_was_used_longest_ago() {
    let own = Own::new("limit");
    std::fs::write(own.0.join("not the store's.txt"), b"stays").unwrap();
    std::fs::write(own.0.join("notes.json"), b"{}").unwrap();
    let cap = 10_000;
    let cache = Cache::open(&own.0, cap).unwrap();
    assert!(cache.is_empty());
    for n in 0..5 {
        cache.put(&key_of(n), &made(1_000)).unwrap();
    }
    // The first is asked for, so it is in use.
    assert_eq!(cache.get(&key_of(0)).unwrap()["form"], "picture");
    for n in 5..40 {
        cache.put(&key_of(n), &made(1_000)).unwrap();
        assert!(cache.total() <= cap, "{} bytes after {n}", cache.total());
        cache.get(&key_of(0)).unwrap();
    }
    assert!(cache.get(&key_of(0)).is_some(), "what is in use stays");
    assert!(cache.get(&key_of(39)).is_some(), "what was made last stays");
    assert!(
        cache.get(&key_of(1)).is_none() && cache.get(&key_of(20)).is_none(),
        "what was used longest ago went"
    );
    let on_disk = |dir: &Path| -> u64 {
        std::fs::read_dir(dir)
            .unwrap()
            .map(|i| i.unwrap())
            .filter(|i| {
                i.file_name()
                    .to_string_lossy()
                    .split('.')
                    .next()
                    .unwrap()
                    .len()
                    == 32
            })
            .map(|i| i.metadata().unwrap().len())
            .sum()
    };
    assert_eq!(
        on_disk(&own.0),
        cache.total(),
        "what it counts is what lies there"
    );
    assert!(cache.total() > cap / 2);

    // One that is larger than everything may be is not kept, and pushes nothing out.
    let before = cache.len();
    assert!(cache.put(&key_of(100), &made(20_000)).is_err());
    assert_eq!(cache.len(), before);
    // No name that could lead out of the folder, or be taken for the store's notes.
    for ext in ["../x", "a/b", "json", "new", "", "j pg"] {
        let bad = Made {
            ext: ext.into(),
            ..made(10)
        };
        assert!(cache.put(&key_of(101), &bad).is_err(), "{ext:?}");
    }
    assert!(cache.put("../../outside", &made(10)).is_err());
    // All in the note, no picture: kept too.
    let words = Made {
        form: "words".into(),
        ext: String::new(),
        bytes: Vec::new(),
        more: json!({"words": "Once upon a time"}),
    };
    assert_eq!(
        cache.put(&key_of(102), &words).unwrap(),
        json!({"form": "words", "words": "Once upon a time"})
    );
    assert_eq!(
        cache.get(&key_of(102)).unwrap(),
        json!({"form": "words", "words": "Once upon a time"})
    );

    // Someone took a picture away: it is not answered from.
    let kept = cache.get(&key_of(39)).unwrap();
    std::fs::remove_file(own.0.join(kept["file"].as_str().unwrap())).unwrap();
    assert!(cache.get(&key_of(39)).is_none());
    drop(cache);

    // Opened again, with halves left from a stop and a smaller limit: it tidies up and fits.
    std::fs::write(own.0.join(format!("{}.webp.new", key_of(200))), [0; 500]).unwrap();
    std::fs::write(own.0.join(format!("{}.webp", key_of(201))), [0; 500]).unwrap();
    let cache = Cache::open(&own.0, 3_500).unwrap();
    assert!(
        cache.total() <= 3_500 && cache.len() >= 2,
        "{} bytes, {} kept",
        cache.total(),
        cache.len()
    );
    assert_eq!(on_disk(&own.0), cache.total());
    assert!(
        cache.get(&key_of(0)).is_some() || cache.get(&key_of(102)).is_some(),
        "the newest survive"
    );
    cache.clear();
    assert_eq!((cache.len(), cache.total(), on_disk(&own.0)), (0, 0, 0));
    // What is not the store's own was never touched.
    assert_eq!(
        std::fs::read(own.0.join("not the store's.txt")).unwrap(),
        b"stays"
    );
    assert_eq!(std::fs::read(own.0.join("notes.json")).unwrap(), b"{}");
}

#[test]
fn two_are_made_at_a_time_the_one_asked_last_first_and_what_scrolled_away_is_not_made() {
    let own = Own::new("line");
    let disk = Arc::new(PretendDisk::new());
    for name in ["a", "b", "c", "d", "e", "f", "g", "h"] {
        disk.file(at("joy"), &format!("{name}.png"), 1, 1);
    }
    let path = |name: &str| at("joy").join(format!("{name}.png"));
    let maker = Pretend::new(10);
    let (told, tell) = listener();
    let explore = Explore::new(disk, "this-device", joy())
        .listen(tell)
        .previews(&own.0, 1_000_000, maker.clone());

    maker.shut(true);
    ask(&explore, &path("a"), 240, false).unwrap();
    ask(&explore, &path("b"), 240, false).unwrap();
    wait_until("two to be in the making", || {
        maker.inside.load(Ordering::SeqCst) == 2
    });
    for name in ["c", "d", "e", "f", "g", "h"] {
        ask(&explore, &path(name), 240, false).unwrap();
        // Asked twice while it waits: still made once.
        ask(&explore, &path(name), 240, false).unwrap();
    }
    std::thread::sleep(Duration::from_millis(50));
    assert_eq!(maker.calls(), 2, "the rest wait");
    // Three scroll away before their turn; one that is being made cannot be dropped.
    for name in ["d", "f", "g"] {
        assert_eq!(
            explore
                .command("files_preview_drop", &json!({"path": text(&path(name))}))
                .unwrap()
                .unwrap(),
            json!({"dropped": 1})
        );
    }
    assert_eq!(
        explore
            .command("files_preview_drop", &json!({"path": text(&path("a"))}))
            .unwrap()
            .unwrap(),
        json!({"dropped": 0})
    );
    maker.shut(false);
    let events = wait_for(&told, 5);
    wait_until("the line to empty", || !explore.making());
    assert_eq!(told.lock().unwrap().len(), 5);
    assert_eq!(maker.calls(), 5);
    assert_eq!(
        maker.most_inside.load(Ordering::SeqCst),
        2,
        "never more than two at a time"
    );
    let began = maker.began.lock().unwrap().clone();
    assert_eq!(
        began[4], "c.png",
        "the one asked first of those waiting is made last: {began:?}"
    );
    assert!(
        began[2..4].contains(&"h.png".to_string()) && began[2..4].contains(&"e.png".to_string()),
        "{began:?}"
    );
    assert!(events.iter().all(|e| e.1["form"] == "picture"));
    // What was dropped can be asked for again.
    assert_eq!(ask(&explore, &path("d"), 240, false).unwrap()["wait"], true);
    wait_for(&told, 6);
}

#[test]
fn what_cannot_be_made_says_why_once_and_does_not_stop_the_rest() {
    let own = Own::new("fail");
    let disk = Arc::new(PretendDisk::new());
    for name in ["bad.png", "panic.png", "good.png"] {
        disk.file(at("joy"), name, 1, 1);
    }
    let maker = Pretend::new(10);
    let (told, tell) = listener();
    let explore = Explore::new(disk.clone(), "this-device", joy())
        .listen(tell)
        .previews(&own.0, 1_000_000, maker.clone());
    let bad = at("joy").join("bad.png");
    assert_eq!(ask(&explore, &bad, 240, false).unwrap()["wait"], true);
    let events = wait_for(&told, 1);
    assert_eq!(
        events[0].1,
        json!({"form": "none", "why": "That file is damaged", "path": text(&bad), "side": 240, "moving": false})
    );
    // Asked again: the same answer at once, and it is not tried again.
    assert_eq!(
        ask(&explore, &bad, 240, false).unwrap(),
        json!({"form": "none", "why": "That file is damaged"})
    );
    assert_eq!(maker.calls(), 1);
    // A maker that breaks takes nothing with it.
    ask(&explore, &at("joy").join("panic.png"), 240, false).unwrap();
    let events = wait_for(&told, 2);
    assert_eq!(
        (events[1].1["form"].clone(), events[1].1["why"].clone()),
        (json!("none"), json!("That preview could not be made"))
    );
    ask(&explore, &at("joy").join("good.png"), 240, false).unwrap();
    assert_eq!(wait_for(&told, 3)[2].1["form"], "picture");
    // The damaged file was replaced: it is tried anew.
    disk.file(at("joy"), "bad.png", 2, 2);
    assert_eq!(ask(&explore, &bad, 240, false).unwrap()["wait"], true);
    wait_for(&told, 4);
    assert_eq!(maker.calls(), 4);
    assert_eq!(
        std::fs::read_dir(&own.0).unwrap().count(),
        2,
        "only the good one was kept: its picture and its note"
    );
}

#[test]
fn nothing_is_made_of_what_may_not_be_shown_or_lies_only_in_the_cloud() {
    let own = Own::new("refuse");
    let disk = Arc::new(PretendDisk::new());
    disk.file(at("joy"), "here.png", 1, 1);
    disk.file(at("joy/sub"), "deep.png", 1, 1);
    disk.file(at("joy/.joy-portal"), "own.png", 1, 1);
    disk.file(at("elsewhere"), "secret.png", 1, 1);
    disk.put(
        at("joy"),
        Seen {
            name: "far.mp4".into(),
            dir: false,
            size: 9,
            at: 2,
            hidden: false,
            link: false,
            away: true,
        },
    );
    let maker = Pretend::new(10);
    let (told, tell) = listener();
    let explore = Explore::new(disk.clone(), "this-device", joy())
        .listen(tell.clone())
        .previews(&own.0, 1_000_000, maker.clone());

    assert_eq!(
        ask(&explore, &at("joy").join("far.mp4"), 240, false).unwrap(),
        json!({"form": "none", "away": true})
    );
    assert_eq!(
        ask(&explore, &at("joy/sub"), 240, false).unwrap(),
        json!({"form": "none"})
    );
    let refused = "That is not in a folder the explorer may show";
    for path in [
        at("elsewhere").join("secret.png"),
        at("elsewhere").join("not there.png"),
        at("joy/.joy-portal").join("own.png"),
        at("joy/sub/../../elsewhere").join("secret.png"),
    ] {
        assert_eq!(
            ask(&explore, &path, 240, false),
            Err(refused.into()),
            "{path:?}"
        );
    }
    assert_eq!(
        ask(&explore, &at("joy").join("gone.png"), 240, false),
        Err("That is no longer there".into())
    );
    for side in [0, 15, 2049, 100_000] {
        assert_eq!(
            ask(&explore, &at("joy").join("here.png"), side, false),
            Err("A side is between 16 and 2048".into())
        );
    }
    assert!(
        explore
            .command(
                "files_preview",
                &json!({"path": text(&at("joy").join("here.png"))})
            )
            .unwrap()
            .is_err(),
        "no side"
    );
    assert_eq!(
        explore
            .command(
                "files_preview",
                &json!({"device": "another", "path": "x", "side": 240})
            )
            .unwrap(),
        Err("That device is not this one".into())
    );
    std::thread::sleep(Duration::from_millis(50));
    assert_eq!((maker.calls(), told.lock().unwrap().len()), (0, 0));
    assert_eq!(std::fs::read_dir(&own.0).unwrap().count(), 0);

    // Without a maker there are no previews, and that is no error.
    let plain = Explore::new(disk.clone(), "this-device", joy());
    assert_eq!(
        ask(&plain, &at("joy").join("here.png"), 240, false).unwrap(),
        json!({"form": "none"})
    );
    assert_eq!(
        plain
            .command("files_preview_drop", &json!({"path": "x"}))
            .unwrap()
            .unwrap(),
        json!({"dropped": 0})
    );

    // A host that names a folder of his for the store gets no previews, and no folder is made there.
    let wrong = at("joy/sub/previews");
    let inside = Explore::new(disk.clone(), "this-device", joy())
        .listen(tell)
        .previews(&wrong, 1_000_000, maker.clone());
    assert_eq!(
        ask(&inside, &at("joy").join("here.png"), 240, false).unwrap(),
        json!({"form": "none"})
    );
    assert!(!wrong.exists());
    assert_eq!(maker.calls(), 0);
}

/// A maker that really reads the file, as a real one does.
struct Reads;

impl Maker for Reads {
    fn make(&self, want: &Want) -> Result<Made, Fault> {
        let bytes = std::fs::read(&want.file).map_err(|e| e.to_string())?;
        Ok(Made {
            form: "picture".into(),
            ext: "png".into(),
            bytes: bytes[..bytes.len().min(100)].to_vec(),
            more: Value::Null,
        })
    }
}

#[test]
fn on_a_real_disk_a_preview_changes_nothing_where_the_file_lies() {
    let his = Own::new("real-his");
    let own = Own::new("real-own");
    let folder = RealDisk.real_for_test(&his.0);
    for i in 0..20 {
        std::fs::write(
            folder.join(format!("picture {i}.png")),
            vec![i as u8; 2_000 + i],
        )
        .unwrap();
    }
    let state = |dir: &Path| -> Vec<(String, u64, std::time::SystemTime)> {
        let mut all: Vec<_> = std::fs::read_dir(dir)
            .unwrap()
            .map(|i| {
                let path = i.unwrap().path();
                let meta = std::fs::metadata(&path).unwrap();
                (
                    path.file_name().unwrap().to_string_lossy().into_owned(),
                    meta.len(),
                    meta.modified().unwrap(),
                )
            })
            .collect();
        all.sort();
        all
    };
    let before = state(&folder);
    let places = vec![Place {
        id: "his".into(),
        name: "His".into(),
        path: folder.clone(),
    }];
    let (told, tell) = listener();
    let explore = Explore::new(Arc::new(RealDisk), "this-device", places.clone())
        .listen(tell.clone())
        .previews(&own.0, 1_000_000, Arc::new(Reads));
    for i in 0..20 {
        ask(
            &explore,
            &folder.join(format!("picture {i}.png")),
            480,
            false,
        )
        .unwrap();
    }
    let events = wait_for(&told, 20);
    assert!(
        events.iter().all(
            |e| e.1["form"] == "picture" && own.0.join(e.1["file"].as_str().unwrap()).is_file()
        ),
        "{events:?}"
    );
    assert_eq!(
        state(&folder),
        before,
        "not a file more, not a byte or a time changed"
    );
    assert_eq!(std::fs::read_dir(&own.0).unwrap().count(), 40);

    // The store named inside his folder, also by a path that is not there yet: refused, nothing made there.
    let wrong = folder.join("cache").join("previews");
    let inside = Explore::new(Arc::new(RealDisk), "this-device", places)
        .listen(tell)
        .previews(&wrong, 1_000_000, Arc::new(Reads));
    assert_eq!(
        ask(&inside, &folder.join("picture 1.png"), 480, false).unwrap(),
        json!({"form": "none"})
    );
    assert!(!folder.join("cache").exists());
    assert_eq!(state(&folder), before);
}

/// The real path of a made-up folder, as the explorer will name it.
trait RealForTest {
    fn real_for_test(&self, path: &Path) -> PathBuf;
}

impl RealForTest for RealDisk {
    fn real_for_test(&self, path: &Path) -> PathBuf {
        use joyportal_explore::disk::Disk;
        self.real(path).unwrap()
    }
}

#[test]
fn a_folder_he_takes_away_leaves_no_previews_and_no_saved_index_behind() {
    let own = Own::new("taken");
    let disk = Arc::new(PretendDisk::new());
    for name in ["a.png", "b.png", "c.png", "d.png"] {
        disk.file(at("joy"), name, 1, 1);
    }
    disk.file(at("other"), "stays.png", 1, 1);
    let index = own.0.join("files-index");
    let store = own.0.join("previews");
    let maker = Pretend::new(100);
    let (told, tell) = listener();
    let explore = Explore::new(disk.clone(), "this-device", joy())
        .remember(&index)
        .listen(tell)
        .previews(&store, 1_000_000, maker.clone());
    explore.command("files_list", &json!({})).unwrap().unwrap();
    assert!(index.is_file(), "the index was saved");
    ask(&explore, &at("joy").join("a.png"), 240, false).unwrap();
    wait_for(&told, 1);
    assert_eq!(std::fs::read_dir(&store).unwrap().count(), 2);

    // Two are being made and one waits when the folder is taken away.
    maker.shut(true);
    ask(&explore, &at("joy").join("b.png"), 240, false).unwrap();
    ask(&explore, &at("joy").join("c.png"), 240, false).unwrap();
    wait_until("two to be in the making", || {
        maker.inside.load(Ordering::SeqCst) == 2
    });
    ask(&explore, &at("joy").join("d.png"), 240, false).unwrap();
    explore.set_places(vec![Place {
        id: "other".into(),
        name: "Other".into(),
        path: at("other"),
    }]);
    assert!(!index.exists(), "the saved index went at once");
    assert_eq!(
        std::fs::read_dir(&store).unwrap().count(),
        0,
        "and so did the previews"
    );

    // What was in the making is not kept, and what waited is never made.
    maker.shut(false);
    wait_until("the line to empty", || !explore.making());
    assert_eq!(maker.calls(), 3, "d was never made");
    assert_eq!(
        std::fs::read_dir(&store).unwrap().count(),
        0,
        "nothing of the folder came back"
    );
    let events = told.lock().unwrap().clone();
    assert!(
        events[1..]
            .iter()
            .all(|e| e.1["form"] == "none" && e.1.get("file").is_none()),
        "{events:?}"
    );
    // Asking for it now is refused like any path outside.
    assert!(ask(&explore, &at("joy").join("a.png"), 240, false).is_err());
    // The folder he has now works as ever, and its index is saved anew.
    ask(&explore, &at("other").join("stays.png"), 240, false).unwrap();
    wait_until("the new folder's preview", || {
        std::fs::read_dir(&store).unwrap().count() == 2
    });
    explore.command("files_list", &json!({})).unwrap().unwrap();
    let saved = std::fs::read_to_string(&index).unwrap();
    assert!(saved.contains("stays.png") && !saved.contains("a.png"));
}
