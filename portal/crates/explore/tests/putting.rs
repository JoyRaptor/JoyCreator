//! Copying, moving, renaming, making a folder and taking them back, on the
//! real disk in a folder this test makes and removes itself. Whatever goes
//! wrong at whatever step, nothing of his is overwritten or lost, and nothing
//! of ours is left lying about.

use joyportal_explore::Explore;
use joyportal_explore::disk::RealDisk;
use joyportal_explore::hands::{Hands, RealHands, Shell, Sink};
use joyportal_explore::places::Place;
use joyportal_explore::put::{self, How, Run, Work};
use serde_json::{Value, json};
use std::fs;
use std::io;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU32, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

/// A made-up tree: `shown/` is his folder, `outside/` is not, `own/` is the
/// program's, `bin/` stands for the system's bin.
struct Tree(PathBuf);

impl Tree {
    fn new(tag: &str) -> Self {
        let top = std::env::temp_dir().join(format!("joyportal-put-{tag}-{}", std::process::id()));
        let _ = fs::remove_dir_all(&top);
        for dir in ["shown/sub", "outside", "own", "bin"] {
            fs::create_dir_all(top.join(dir)).unwrap();
        }
        Tree(RealDisk::real_of(&top))
    }

    fn at(&self, rest: &str) -> PathBuf {
        rest.split('/')
            .filter(|p| !p.is_empty())
            .fold(self.0.clone(), |p, part| p.join(part))
    }

    fn write(&self, rest: &str, bytes: &[u8]) -> PathBuf {
        let path = self.at(rest);
        fs::create_dir_all(path.parent().unwrap()).unwrap();
        fs::write(&path, bytes).unwrap();
        path
    }

    fn work(&self, hands: Arc<dyn Hands>) -> Work {
        Work {
            disk: Arc::new(RealDisk),
            hands,
            shell: Some(Arc::new(PretendShell(self.at("bin")))),
            dir: self.at("own"),
        }
    }

    /// Every file under `shown/`, with its length, by its path from there.
    fn all(&self) -> Vec<(String, u64)> {
        fn walk(dir: &Path, top: &Path, out: &mut Vec<(String, u64)>) {
            for e in fs::read_dir(dir).unwrap().map(Result::unwrap) {
                let meta = e.metadata().unwrap();
                if meta.is_dir() {
                    walk(&e.path(), top, out);
                } else {
                    let rest = e
                        .path()
                        .strip_prefix(top)
                        .unwrap()
                        .to_string_lossy()
                        .replace('\\', "/");
                    out.push((rest, meta.len()));
                }
            }
        }
        let mut out = Vec::new();
        walk(&self.at("shown"), &self.at("shown"), &mut out);
        out.sort();
        out
    }

    /// Nothing of ours lies about: no half file, and no empty file that only held a name.
    fn tidy(&self, empty_ok: &[&str]) {
        for (path, len) in self.all() {
            assert!(!path.ends_with(".joypart"), "a half file was left: {path}");
            assert!(
                len > 0 || empty_ok.contains(&path.as_str()),
                "an empty file was left: {path}"
            );
        }
    }
}

impl Drop for Tree {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.0);
    }
}

trait RealOf {
    fn real_of(path: &Path) -> PathBuf;
}

impl RealOf for RealDisk {
    fn real_of(path: &Path) -> PathBuf {
        use joyportal_explore::disk::Disk;
        RealDisk.real(path).unwrap()
    }
}

fn text(path: &Path) -> String {
    path.to_string_lossy().into_owned()
}

/// The bin and shortcuts, made up: the bin is a folder, a shortcut a small file.
struct PretendShell(PathBuf);

impl Shell for PretendShell {
    fn bin(&self, path: &Path) -> io::Result<Option<String>> {
        let name = path.file_name().unwrap().to_string_lossy().into_owned();
        fs::rename(path, self.0.join(format!("{}-{name}", put::fresh_id()))).map(|()| None)
    }

    fn shortcut(&self, target: &Path, dir: &Path) -> io::Result<PathBuf> {
        let name = target.file_name().unwrap().to_string_lossy().into_owned();
        let at = dir.join(format!("{name} - Shortcut.lnk"));
        io::Write::write_all(&mut fs::File::create_new(&at)?, text(target).as_bytes())?;
        Ok(at)
    }
}

/// Hands that fail at a chosen step: once, as a full or locked disk does, or
/// from then on for good, as when the power goes.
struct Faulty {
    steps: AtomicU32,
    fail_at: u32,
    kind: io::ErrorKind,
    dies: bool,
    dead: AtomicBool,
    /// Says every two places lie on different volumes, so a move is a copy.
    apart: bool,
}

impl Faulty {
    fn new(fail_at: u32, kind: io::ErrorKind, dies: bool, apart: bool) -> Arc<Self> {
        Arc::new(Faulty {
            steps: AtomicU32::new(0),
            fail_at,
            kind,
            dies,
            dead: AtomicBool::new(false),
            apart,
        })
    }

    fn step(&self) -> io::Result<()> {
        if self.dead.load(Ordering::Relaxed) {
            return Err(io::ErrorKind::BrokenPipe.into());
        }
        if self.steps.fetch_add(1, Ordering::Relaxed) == self.fail_at {
            self.dead.store(self.dies, Ordering::Relaxed);
            return Err(self.kind.into());
        }
        Ok(())
    }

    /// Whether the chosen step was reached at all.
    fn struck(&self) -> bool {
        self.steps.load(Ordering::Relaxed) > self.fail_at
    }
}

struct FaultySink(Box<dyn Sink>, Arc<Faulty>);

impl Sink for FaultySink {
    fn write(&mut self, bytes: &[u8]) -> io::Result<()> {
        self.1.step()?;
        self.0.write(bytes)
    }

    fn finish(self: Box<Self>, at: i64) -> io::Result<()> {
        self.1.step()?;
        self.0.finish(at)
    }
}

struct FaultyHands(Arc<Faulty>);

impl Hands for FaultyHands {
    fn new_file(&self, path: &Path) -> io::Result<Box<dyn Sink>> {
        self.0.step()?;
        Ok(Box::new(FaultySink(
            RealHands.new_file(path)?,
            self.0.clone(),
        )))
    }

    fn new_dir(&self, path: &Path) -> io::Result<()> {
        self.0.step()?;
        RealHands.new_dir(path)
    }

    fn rename(&self, from: &Path, to: &Path) -> io::Result<()> {
        self.0.step()?;
        RealHands.rename(from, to)
    }

    fn remove_file(&self, path: &Path) -> io::Result<()> {
        self.0.step()?;
        RealHands.remove_file(path)
    }

    fn remove_dir(&self, path: &Path) -> io::Result<()> {
        self.0.step()?;
        RealHands.remove_dir(path)
    }

    fn one_volume(&self, a: &Path, b: &Path) -> bool {
        !self.0.apart && RealHands.one_volume(a, b)
    }
}

type Told = Arc<Mutex<Vec<(String, Value)>>>;

fn explore(tree: &Tree) -> (Explore, Told) {
    let told: Told = Arc::default();
    let keep = told.clone();
    let explore = Explore::new(
        Arc::new(RealDisk),
        "pc",
        vec![Place {
            id: "shown".into(),
            name: "Shown".into(),
            path: tree.at("shown"),
        }],
    )
    .listen(Arc::new(move |name, data| {
        keep.lock().unwrap().push((name.into(), data));
    }))
    .writes(
        tree.at("own"),
        Arc::new(RealHands),
        Some(Arc::new(PretendShell(tree.at("bin")))),
    );
    (explore, told)
}

fn call(explore: &Explore, cmd: &str, args: Value) -> Result<Value, String> {
    explore.command(cmd, &args).expect("a call of the explorer")
}

/// Puts things somewhere and waits for the job's last word.
fn put(explore: &Explore, told: &Told, args: Value) -> Value {
    let job = call(explore, "files_put", args).unwrap()["job"]
        .as_str()
        .unwrap()
        .to_string();
    let until = Instant::now() + Duration::from_secs(30);
    loop {
        let end = told.lock().unwrap().iter().rev().find_map(|(name, data)| {
            (name == "files_job" && data["job"] == job.as_str() && data["state"] != "moving")
                .then(|| data.clone())
        });
        if let Some(end) = end {
            return end;
        }
        assert!(Instant::now() < until, "the job never ended");
        std::thread::sleep(Duration::from_millis(5));
    }
}

/// Bytes that differ from place to place, so a wrong copy shows.
fn bytes(len: usize, salt: u8) -> Vec<u8> {
    (0..len)
        .map(|i| (i.wrapping_mul(31).wrapping_add(i >> 9) as u8) ^ salt)
        .collect()
}

#[test]
fn a_copy_keeps_both_and_overwrites_nothing() {
    let tree = Tree::new("copy");
    let from = tree.write("shown/a.txt", b"the one that is copied");
    tree.write("shown/sub/a.txt", b"the one that was there");
    let (explore, told) = explore(&tree);
    let before = fs::metadata(&from).unwrap().modified().unwrap();

    let end = put(
        &explore,
        &told,
        json!({"from": [text(&from)], "to": text(&tree.at("shown/sub")), "how": "copy"}),
    );
    assert_eq!(end["state"], "done", "{end}");
    assert_eq!(end["count"], 1);
    assert_eq!(end["kept_both"], json!(["a (2).txt"]));
    assert_eq!(end["failed"], json!([]));

    assert_eq!(
        fs::read(tree.at("shown/sub/a.txt")).unwrap(),
        b"the one that was there"
    );
    assert_eq!(
        fs::read(tree.at("shown/sub/a (2).txt")).unwrap(),
        b"the one that is copied"
    );
    assert_eq!(fs::read(&from).unwrap(), b"the one that is copied");
    // The copy carries the original's time, and the original's did not move.
    assert_eq!(fs::metadata(&from).unwrap().modified().unwrap(), before);
    let copied = fs::metadata(tree.at("shown/sub/a (2).txt"))
        .unwrap()
        .modified()
        .unwrap();
    let apart = copied
        .duration_since(before)
        .or_else(|_| before.duration_since(copied))
        .unwrap();
    assert!(
        apart < Duration::from_millis(2),
        "the copy's time is {apart:?} off"
    );
    tree.tidy(&[]);
    // The page was told which folder to read again.
    assert!(told.lock().unwrap().iter().any(|(n, d)| n == "files_changed" && d["path"] == text(&tree.at("shown/sub")).as_str()));
}

#[test]
fn nothing_held_down_moves_within_a_drive() {
    let tree = Tree::new("how");
    let from = tree.write("shown/film.mp4", &bytes(5000, 1));
    let (explore, told) = explore(&tree);
    let end = put(
        &explore,
        &told,
        json!({"from": [{"path": text(&from)}], "to": {"path": text(&tree.at("shown/sub"))}}),
    );
    assert_eq!(
        (end["state"].as_str(), end["what"].as_str()),
        (Some("done"), Some("move")),
        "{end}"
    );
    assert!(!from.exists());
    assert_eq!(
        fs::read(tree.at("shown/sub/film.mp4")).unwrap(),
        bytes(5000, 1)
    );
    tree.tidy(&[]);
}

#[test]
fn a_folder_is_copied_whole_but_never_what_is_the_programs_own() {
    let tree = Tree::new("folder");
    tree.write("shown/album/x.jpg", &bytes(3000, 2));
    tree.write("shown/album/deep/down/y.jpg", &bytes(70_000, 3));
    tree.write("shown/album/empty.txt", b"");
    tree.write("shown/album/.joy-portal/state", b"ours");
    fs::create_dir_all(tree.at("shown/album/nothing in it")).unwrap();
    fs::create_dir_all(tree.at("shown/sub/album")).unwrap();
    let (explore, told) = explore(&tree);
    let album = text(&tree.at("shown/album"));
    let sub = text(&tree.at("shown/sub"));

    let end = put(
        &explore,
        &told,
        json!({"from": [album], "to": sub, "how": "copy"}),
    );
    assert_eq!(end["state"], "done", "{end}");
    assert_eq!(end["kept_both"], json!(["album (2)"]));
    assert_eq!(
        fs::read(tree.at("shown/sub/album (2)/x.jpg")).unwrap(),
        bytes(3000, 2)
    );
    assert_eq!(
        fs::read(tree.at("shown/sub/album (2)/deep/down/y.jpg")).unwrap(),
        bytes(70_000, 3)
    );
    assert!(tree.at("shown/sub/album (2)/empty.txt").exists());
    assert!(tree.at("shown/sub/album (2)/nothing in it").is_dir());
    assert!(
        !tree.at("shown/sub/album (2)/.joy-portal").exists(),
        "our own folder was copied"
    );
    assert!(tree.at("shown/album/.joy-portal/state").exists());
    tree.tidy(&["album/empty.txt", "sub/album (2)/empty.txt"]);

    // Into itself, and to where it already is.
    let end = put(
        &explore,
        &told,
        json!({"from": [album], "to": text(&tree.at("shown/album/deep")), "how": "copy"}),
    );
    assert_eq!(end["state"], "failed");
    assert_eq!(
        end["failed"][0]["why"],
        "A folder cannot be put into itself"
    );
    let end = put(
        &explore,
        &told,
        json!({"from": [album], "to": text(&tree.at("shown")), "how": "move"}),
    );
    assert_eq!(end["failed"][0]["why"], "It is already there");
    assert!(end.get("undo").is_none());
}

#[test]
fn a_move_to_another_volume_removes_the_original_only_after_the_copy_is_checked() {
    let tree = Tree::new("apart");
    let big = bytes(2_500_000, 4);
    let from = tree.write("shown/big.bin", &big);
    tree.write("shown/album/a.jpg", &bytes(900, 5));
    tree.write("shown/album/in/b.jpg", &bytes(1900, 6));
    let work = tree.work(Arc::new(FaultyHands(Faulty::new(
        u32::MAX,
        io::ErrorKind::Other,
        false,
        true,
    ))));
    let stop = AtomicBool::new(false);
    let mut quiet = |_: &str, _: u64| {};
    let mut run = Run::begin(&work, &put::fresh_id(), "move", &stop, &mut quiet).unwrap();
    assert!(run.one(&from, &tree.at("shown/sub"), How::Move, None, false));
    assert!(run.one(
        &tree.at("shown/album"),
        &tree.at("shown/sub"),
        How::Move,
        None,
        false
    ));
    let report = run.end();
    assert!(report.failed.is_empty(), "{:?}", report.failed);
    assert!(!from.exists() && !tree.at("shown/album").exists());
    assert_eq!(fs::read(tree.at("shown/sub/big.bin")).unwrap(), big);
    assert_eq!(
        fs::read(tree.at("shown/sub/album/in/b.jpg")).unwrap(),
        bytes(1900, 6)
    );
    tree.tidy(&[]);
}

/// One file to copy, one to move, a folder to move, with a name that is taken at the far end.
fn laid_out(tree: &Tree) -> (Vec<u8>, Vec<u8>) {
    let (one, two) = (bytes(1_300_000, 7), bytes(40_000, 8));
    tree.write("shown/one.bin", &one);
    tree.write("shown/two.bin", &two);
    tree.write("shown/album/a.jpg", &bytes(900, 9));
    tree.write("shown/album/in/b.jpg", &bytes(1900, 10));
    tree.write("shown/sub/one.bin", b"was there before");
    (one, two)
}

/// After anything at all: what was there before is as it was, every original
/// is still there or whole at the far end, and nothing of ours lies about.
fn nothing_lost(tree: &Tree, one: &[u8], two: &[u8], what: &str) {
    assert_eq!(
        fs::read(tree.at("shown/sub/one.bin")).unwrap(),
        b"was there before",
        "{what}"
    );
    assert_eq!(
        fs::read(tree.at("shown/one.bin")).unwrap(),
        one,
        "{what}: the original of a copy"
    );
    let whole = |rest: &str, bytes: &[u8]| fs::read(tree.at(rest)).is_ok_and(|b| b == bytes);
    assert!(
        whole("shown/two.bin", two) || whole("shown/sub/two.bin", two),
        "{what}: the moved file is nowhere whole"
    );
    for (rest, salt, len) in [("a.jpg", 9, 900), ("in/b.jpg", 10, 1900)] {
        let b = bytes(len, salt);
        assert!(
            whole(&format!("shown/album/{rest}"), &b)
                || whole(&format!("shown/sub/album/{rest}"), &b),
            "{what}: {rest} of the moved folder is nowhere whole"
        );
    }
    if let Ok(copy) = fs::read(tree.at("shown/sub/one (2).bin")) {
        assert_eq!(copy, one, "{what}: a copy under a real name is not whole");
    }
    tree.tidy(&[]);
}

fn all_three(run: &mut Run<'_>, tree: &Tree) {
    let sub = tree.at("shown/sub");
    run.one(&tree.at("shown/one.bin"), &sub, How::Copy, None, false);
    run.one(&tree.at("shown/two.bin"), &sub, How::Move, None, false);
    run.one(&tree.at("shown/album"), &sub, How::Move, None, false);
}

#[test]
fn a_full_or_locked_disk_at_any_step_loses_nothing() {
    for apart in [false, true] {
        for kind in [io::ErrorKind::StorageFull, io::ErrorKind::PermissionDenied] {
            for step in 0.. {
                let tree = Tree::new(&format!("full-{apart}-{step}"));
                let (one, two) = laid_out(&tree);
                let faulty = Faulty::new(step, kind, false, apart);
                let work = tree.work(Arc::new(FaultyHands(faulty.clone())));
                let stop = AtomicBool::new(false);
                let mut quiet = |_: &str, _: u64| {};
                let id = put::fresh_id();
                let mut run = Run::begin(&work, &id, "put", &stop, &mut quiet).unwrap();
                all_three(&mut run, &tree);
                let report = run.end();
                let what = format!("{kind:?} at step {step}, volumes apart: {apart}");
                nothing_lost(&tree, &one, &two, &what);
                if !faulty.struck() {
                    assert!(report.failed.is_empty(), "{what}: {:?}", report.failed);
                    assert!(step > 8, "{what}: too few steps were tried");
                    break;
                }
                assert!(
                    !report.failed.is_empty(),
                    "{what}: nothing was said to have failed"
                );
                // What did happen can still be taken back, and that loses nothing either.
                put::undo(&tree.work(Arc::new(RealHands)), &id).unwrap();
                nothing_lost(&tree, &one, &two, &format!("{what}, taken back"));
            }
        }
    }
}

#[test]
fn the_power_going_at_any_step_loses_nothing_and_the_next_start_tidies() {
    for apart in [false, true] {
        for step in 0.. {
            let tree = Tree::new(&format!("cut-{apart}-{step}"));
            let (one, two) = laid_out(&tree);
            let faulty = Faulty::new(step, io::ErrorKind::BrokenPipe, true, apart);
            let work = tree.work(Arc::new(FaultyHands(faulty.clone())));
            let stop = AtomicBool::new(false);
            let mut quiet = |_: &str, _: u64| {};
            let id = put::fresh_id();
            let mut run = Run::begin(&work, &id, "put", &stop, &mut quiet).unwrap();
            all_three(&mut run, &tree);
            let what = format!("cut at step {step}, volumes apart: {apart}");
            if !faulty.struck() {
                run.end();
                nothing_lost(&tree, &one, &two, &what);
                break;
            }
            // The program ends here without another word: the diary has no end.
            drop(run);
            let after = tree.work(Arc::new(RealHands));
            assert_eq!(put::recover(&after), 1, "{what}");
            assert_eq!(put::recover(&after), 0, "{what}: tidied twice");
            nothing_lost(&tree, &one, &two, &what);
            // And what had happened before the cut can be taken back.
            put::undo(&after, &id).unwrap();
            nothing_lost(&tree, &one, &two, &format!("{what}, taken back"));
        }
    }
}

#[test]
fn stopping_leaves_no_half_file() {
    let tree = Tree::new("stop");
    let from = tree.write("shown/big.bin", &bytes(3_500_000, 11));
    let small = tree.write("shown/small.bin", &bytes(10, 12));
    let work = tree.work(Arc::new(RealHands));
    let stop = AtomicBool::new(false);
    // He stops it when the first part of the big file is written.
    let mut tick = |_: &str, _: u64| stop.store(true, Ordering::Relaxed);
    let mut run = Run::begin(&work, &put::fresh_id(), "copy", &stop, &mut tick).unwrap();
    assert!(!run.one(&from, &tree.at("shown/sub"), How::Copy, None, false));
    assert!(!run.one(&small, &tree.at("shown/sub"), How::Copy, None, false));
    let report = run.end();
    assert!(report.stopped && report.done == 0 && report.failed.is_empty());
    assert_eq!(fs::read_dir(tree.at("shown/sub")).unwrap().count(), 0);
    tree.tidy(&[]);
}

#[test]
fn one_press_takes_a_whole_batch_back_once() {
    let tree = Tree::new("undo");
    for name in ["a.txt", "b.txt", "c.txt"] {
        tree.write(&format!("shown/{name}"), name.as_bytes());
    }
    tree.write("shown/album/x.jpg", &bytes(300, 13));
    let (explore, told) = explore(&tree);
    let sub = text(&tree.at("shown/sub"));
    let from: Vec<String> = ["a.txt", "b.txt", "c.txt", "album"]
        .iter()
        .map(|n| text(&tree.at(&format!("shown/{n}"))))
        .collect();

    let end = put(
        &explore,
        &told,
        json!({"from": from, "to": sub, "how": "move"}),
    );
    assert_eq!(end["count"], 4, "{end}");
    assert!(!tree.at("shown/a.txt").exists() && tree.at("shown/sub/album/x.jpg").exists());
    let undo = end["undo"].as_str().unwrap().to_string();
    let back = call(&explore, "files_undo", json!({"undo": undo})).unwrap();
    assert_eq!(back, json!({"back": 4, "stayed": []}));
    assert_eq!(fs::read(tree.at("shown/b.txt")).unwrap(), b"b.txt");
    assert!(tree.at("shown/album/x.jpg").exists());
    assert_eq!(fs::read_dir(tree.at("shown/sub")).unwrap().count(), 0);
    assert_eq!(
        call(&explore, "files_undo", json!({"undo": undo})).unwrap_err(),
        "That was already taken back"
    );
    assert_eq!(
        call(&explore, "files_undo", json!({"undo": "../../x"})).unwrap_err(),
        "That cannot be taken back any more"
    );

    // A copy goes into the bin, not away; one he changed since stays.
    let end = put(
        &explore,
        &told,
        json!({"from": [from[0], from[1]], "to": sub, "how": "copy"}),
    );
    fs::write(tree.at("shown/sub/b.txt"), b"he wrote into the copy").unwrap();
    let back = call(&explore, "files_undo", json!({"undo": end["undo"]})).unwrap();
    assert_eq!(back, json!({"back": 1, "stayed": ["b.txt"]}));
    assert!(!tree.at("shown/sub/a.txt").exists());
    assert_eq!(
        fs::read(tree.at("shown/sub/b.txt")).unwrap(),
        b"he wrote into the copy"
    );
    let binned: Vec<_> = fs::read_dir(tree.at("bin"))
        .unwrap()
        .map(|e| e.unwrap().path())
        .collect();
    assert_eq!(binned.len(), 1);
    assert_eq!(fs::read(&binned[0]).unwrap(), b"a.txt");

    // A moved thing whose old name was taken meanwhile stays where it went.
    let end = put(
        &explore,
        &told,
        json!({"from": [from[2]], "to": sub, "how": "move"}),
    );
    tree.write("shown/c.txt", b"a new one of that name");
    let back = call(&explore, "files_undo", json!({"undo": end["undo"]})).unwrap();
    assert_eq!(back, json!({"back": 0, "stayed": ["c.txt"]}));
    assert_eq!(
        fs::read(tree.at("shown/c.txt")).unwrap(),
        b"a new one of that name"
    );
    assert_eq!(fs::read(tree.at("shown/sub/c.txt")).unwrap(), b"c.txt");
    tree.tidy(&[]);
}

#[test]
fn a_new_folder_and_a_new_name_and_back() {
    let tree = Tree::new("name");
    let file = tree.write("shown/draft.txt", b"words");
    tree.write("shown/final.txt", b"other words");
    let (explore, _) = explore(&tree);
    let shown = text(&tree.at("shown"));

    let made = call(
        &explore,
        "files_new_folder",
        json!({"path": shown, "name": "Films"}),
    )
    .unwrap();
    assert_eq!(made["item"]["dir"], true);
    assert_eq!(made["item"]["kind"], "folder");
    let again = call(
        &explore,
        "files_new_folder",
        json!({"path": shown, "name": "Films"}),
    )
    .unwrap();
    assert_eq!(
        (again["name"].as_str(), again["kept_both"].as_bool()),
        (Some("Films (2)"), Some(true))
    );
    // An empty new folder goes again; one he put something into stays.
    tree.write("shown/Films (2)/in.txt", b"x");
    assert_eq!(
        call(&explore, "files_undo", json!({"undo": made["undo"]})).unwrap()["back"],
        1
    );
    assert_eq!(
        call(&explore, "files_undo", json!({"undo": again["undo"]})).unwrap()["stayed"],
        json!(["Films (2)"])
    );
    assert!(!tree.at("shown/Films").exists() && tree.at("shown/Films (2)/in.txt").exists());

    // A name he typed that is taken keeps both, and the answer says which name it got.
    let named = call(
        &explore,
        "files_rename",
        json!({"path": text(&file), "name": "final.txt"}),
    )
    .unwrap();
    assert_eq!(named["name"], "final (2).txt");
    assert_eq!(
        fs::read(tree.at("shown/final.txt")).unwrap(),
        b"other words"
    );
    assert_eq!(fs::read(tree.at("shown/final (2).txt")).unwrap(), b"words");
    assert_eq!(
        call(&explore, "files_undo", json!({"undo": named["undo"]})).unwrap()["back"],
        1
    );
    assert_eq!(fs::read(&file).unwrap(), b"words");

    // Only its capitals: one file, under the new name.
    let named = call(
        &explore,
        "files_rename",
        json!({"path": text(&file), "name": "DRAFT.txt"}),
    )
    .unwrap();
    assert_eq!(named["name"], "DRAFT.txt");
    let names: Vec<String> = fs::read_dir(tree.at("shown"))
        .unwrap()
        .map(|e| e.unwrap().file_name().to_string_lossy().into_owned())
        .collect();
    assert!(
        names.contains(&"DRAFT.txt".to_string()) && !names.contains(&"draft.txt".to_string()),
        "{names:?}"
    );

    for bad in [
        "",
        ".",
        "..",
        "a/b",
        r"a\b",
        "a:b",
        "what?",
        "trailing.",
        "trailing ",
        " leading",
        "CON",
        "nul.txt",
        "COM1",
        ".joy-portal",
        ".hidden",
        "desktop.ini",
    ] {
        let said = call(
            &explore,
            "files_rename",
            json!({"path": text(&tree.at("shown/DRAFT.txt")), "name": bad}),
        );
        assert!(said.is_err(), "the name {bad:?} was taken");
    }
    assert_eq!(fs::read(tree.at("shown/DRAFT.txt")).unwrap(), b"words");
    tree.tidy(&[]);
}

#[test]
fn nothing_outside_his_folders_without_a_ticket_from_the_window() {
    let tree = Tree::new("outside");
    let secret = tree.write("outside/secret.txt", b"not his to see from a page");
    let inside = tree.write("shown/mine.txt", b"mine");
    tree.write("shown/.joy-portal/state", b"ours");
    let (explore, told) = explore(&tree);
    let shown = text(&tree.at("shown"));
    let no = "That is not in a folder the explorer may show";

    assert_eq!(
        call(
            &explore,
            "files_put",
            json!({"from": [text(&secret)], "to": shown, "how": "copy"})
        )
        .unwrap_err(),
        no
    );
    assert_eq!(
        call(
            &explore,
            "files_put",
            json!({"from": [text(&inside)], "to": text(&tree.at("outside")), "how": "copy"})
        )
        .unwrap_err(),
        no
    );
    let climb = format!(
        "{shown}{}..{}outside",
        std::path::MAIN_SEPARATOR,
        std::path::MAIN_SEPARATOR
    );
    assert_eq!(
        call(
            &explore,
            "files_put",
            json!({"from": [text(&inside)], "to": climb, "how": "copy"})
        )
        .unwrap_err(),
        no
    );
    assert_eq!(call(&explore, "files_put", json!({"from": [text(&tree.at("shown/.joy-portal"))], "to": text(&tree.at("shown/sub")), "how": "copy"})).unwrap_err(), no);
    assert_eq!(
        call(
            &explore,
            "files_put",
            json!({"from": [shown], "to": text(&tree.at("shown/sub")), "how": "copy"})
        )
        .unwrap_err(),
        "A whole place cannot be moved or copied"
    );
    assert_eq!(
        call(
            &explore,
            "files_new_folder",
            json!({"path": text(&tree.at("outside")), "name": "x"})
        )
        .unwrap_err(),
        no
    );
    assert_eq!(
        call(
            &explore,
            "files_rename",
            json!({"path": text(&secret), "name": "x"})
        )
        .unwrap_err(),
        no
    );
    assert_eq!(
        call(
            &explore,
            "files_put",
            json!({"ticket": "0123456789abcdef", "to": shown})
        )
        .unwrap_err(),
        "That drop is no longer known"
    );
    assert_eq!(fs::read_dir(tree.at("outside")).unwrap().count(), 1);

    // Dropped in from outside: the window hands the paths over, the page only the ticket. Once.
    let ticket = explore.ticket(vec![secret.clone()]);
    let end = put(
        &explore,
        &told,
        json!({"ticket": ticket, "to": shown, "how": "copy"}),
    );
    assert_eq!(end["state"], "done", "{end}");
    assert_eq!(
        fs::read(tree.at("shown/secret.txt")).unwrap(),
        b"not his to see from a page"
    );
    assert!(secret.exists());
    assert_eq!(
        call(
            &explore,
            "files_put",
            json!({"ticket": ticket, "to": shown})
        )
        .unwrap_err(),
        "That drop is no longer known"
    );
    assert!(!explore.working());
}

#[test]
fn without_a_shell_nothing_is_binned_and_no_shortcut_is_made() {
    let tree = Tree::new("noshell");
    let from = tree.write("shown/a.txt", b"a");
    let told: Told = Arc::default();
    let keep = told.clone();
    let place = Place {
        id: "shown".into(),
        name: "Shown".into(),
        path: tree.at("shown"),
    };
    let explore = Explore::new(Arc::new(RealDisk), "pc", vec![place.clone()])
        .listen(Arc::new(move |name, data| {
            keep.lock().unwrap().push((name.into(), data))
        }))
        .writes(tree.at("own"), Arc::new(RealHands), None);
    let sub = text(&tree.at("shown/sub"));
    assert_eq!(
        call(&explore, "files_home", json!({})).unwrap()["can"],
        json!(["move", "copy", "rename", "new_folder", "undo", "fetch"])
    );
    assert_eq!(
        call(
            &explore,
            "files_put",
            json!({"from": [text(&from)], "to": sub, "how": "link"})
        )
        .unwrap_err(),
        "Shortcuts cannot be made here yet"
    );
    let end = put(
        &explore,
        &told,
        json!({"from": [text(&from)], "to": sub, "how": "copy"}),
    );
    // The copy cannot go into a bin, so it stays rather than being removed for good.
    assert_eq!(
        call(&explore, "files_undo", json!({"undo": end["undo"]})).unwrap(),
        json!({"back": 0, "stayed": ["a.txt"]})
    );
    assert!(tree.at("shown/sub/a.txt").exists());

    // The program's own folder may not lie in a folder of his: then nothing can be changed.
    let wrong = Explore::new(Arc::new(RealDisk), "pc", vec![place]).writes(
        tree.at("shown/sub"),
        Arc::new(RealHands),
        None,
    );
    assert_eq!(
        call(
            &wrong,
            "files_put",
            json!({"from": [text(&from)], "to": sub})
        )
        .unwrap_err(),
        "Nothing can be changed here yet"
    );
    assert_eq!(
        call(&wrong, "files_home", json!({})).unwrap()["can"],
        json!([])
    );
    assert!(!tree.at("shown/sub/jobs").exists());
}

#[test]
fn a_shortcut_is_made_by_the_shell_and_goes_to_the_bin_when_taken_back() {
    let tree = Tree::new("link");
    let from = tree.write("shown/a.txt", b"a");
    let (explore, told) = explore(&tree);
    let end = put(
        &explore,
        &told,
        json!({"from": [text(&from)], "to": text(&tree.at("shown/sub")), "how": "link"}),
    );
    assert_eq!(
        (end["state"].as_str(), end["what"].as_str()),
        (Some("done"), Some("link")),
        "{end}"
    );
    assert!(tree.at("shown/sub/a.txt - Shortcut.lnk").exists() && from.exists());
    assert_eq!(
        call(&explore, "files_undo", json!({"undo": end["undo"]})).unwrap()["back"],
        1
    );
    assert!(!tree.at("shown/sub/a.txt - Shortcut.lnk").exists() && from.exists());
}

#[test]
fn the_tree_shows_the_folders_right_under_one() {
    let tree = Tree::new("tree");
    tree.write("shown/Films/2026/a.mp4", b"x");
    tree.write("shown/Films/b.mp4", b"x");
    tree.write("shown/Songs/c.mp3", b"x");
    tree.write("shown/.joy-portal/state", b"ours");
    tree.write("shown/.git/config", b"hidden");
    let (explore, _) = explore(&tree);

    let top = call(&explore, "files_folders", json!({})).unwrap();
    assert_eq!(top["folders"][0]["name"], "Shown");
    assert_eq!(top["folders"][0]["inside"], true);

    let under = call(
        &explore,
        "files_folders",
        json!({"path": text(&tree.at("shown"))}),
    )
    .unwrap();
    let names: Vec<(&str, bool)> = under["folders"]
        .as_array()
        .unwrap()
        .iter()
        .map(|f| (f["name"].as_str().unwrap(), f["inside"].as_bool().unwrap()))
        .collect();
    assert_eq!(names, [("Films", true), ("Songs", false), ("sub", false)]);
    assert_eq!(under["hidden"], 2);
    assert_eq!(under["levels"].as_array().unwrap().len(), 1);

    let deep = call(
        &explore,
        "files_folders",
        json!({"path": text(&tree.at("shown/Films/2026"))}),
    )
    .unwrap();
    let levels: Vec<&str> = deep["levels"]
        .as_array()
        .unwrap()
        .iter()
        .map(|l| l["name"].as_str().unwrap())
        .collect();
    assert_eq!(levels, ["Shown", "Films", "2026"]);
    assert_eq!(
        deep["levels"][2]["path"],
        text(&tree.at("shown/Films/2026")).as_str()
    );
    assert_eq!(deep["folders"], json!([]));
    assert!(
        call(
            &explore,
            "files_folders",
            json!({"path": text(&tree.at("outside"))})
        )
        .is_err()
    );
    assert!(
        call(
            &explore,
            "files_folders",
            json!({"path": text(&tree.at("shown/.git"))})
        )
        .is_err()
    );
}

#[test]
fn ten_thousand_folders_are_told_quickly() {
    let tree = Tree::new("many");
    for n in 0..10_000 {
        let dir = tree.at(&format!("shown/many/folder {n:05}"));
        fs::create_dir_all(&dir).unwrap();
        if n % 10 == 0 {
            fs::create_dir(dir.join("inner")).unwrap();
        }
    }
    let (explore, _) = explore(&tree);
    let path = text(&tree.at("shown/many"));
    call(&explore, "files_folders", json!({"path": path})).unwrap();
    // The first screenful, as the tree asks for it.
    let began = Instant::now();
    let under = call(&explore, "files_folders", json!({"path": path})).unwrap();
    let took = began.elapsed();
    assert_eq!(under["folders"].as_array().unwrap().len(), 200);
    assert_eq!(
        (under["total"].as_u64(), under["more"].as_bool()),
        (Some(10_000), Some(true))
    );
    println!(
        "files_folders, the first 200 of 10,000 folders: {} ms",
        took.as_millis()
    );
    assert!(
        took < Duration::from_millis(1000),
        "the first 200 of 10,000 folders took {took:?}"
    );
    // And on through all of them: every folder once, in order, none twice.
    let (mut seen, mut inside, mut after) = (0, 0, Value::Null);
    loop {
        let page = call(
            &explore,
            "files_folders",
            json!({"path": path, "after": after, "count": 500}),
        )
        .unwrap();
        let folders = page["folders"].as_array().unwrap();
        for (i, folder) in folders.iter().enumerate() {
            assert_eq!(folder["name"], format!("folder {:05}", seen + i).as_str());
        }
        seen += folders.len();
        inside += folders.iter().filter(|f| f["inside"] == true).count();
        after = page["after"].clone();
        if page["more"] != true {
            break;
        }
    }
    assert_eq!((seen, inside), (10_000, 1000));
}

/// Hands that say every two places are on different drives, and that do
/// something of the test's choosing right before the n-th original is removed.
struct Meddler {
    under: PathBuf,
    calls: AtomicU32,
    acts: Vec<(u32, Box<dyn Fn() + Send + Sync>)>,
}

impl Hands for Meddler {
    fn new_file(&self, path: &Path) -> io::Result<Box<dyn Sink>> {
        RealHands.new_file(path)
    }

    fn new_dir(&self, path: &Path) -> io::Result<()> {
        RealHands.new_dir(path)
    }

    fn rename(&self, from: &Path, to: &Path) -> io::Result<()> {
        RealHands.rename(from, to)
    }

    fn remove_file(&self, path: &Path) -> io::Result<()> {
        if path.starts_with(&self.under) {
            let n = self.calls.fetch_add(1, Ordering::Relaxed);
            for (at, act) in &self.acts {
                if *at == n {
                    act();
                }
            }
        }
        RealHands.remove_file(path)
    }

    fn remove_dir(&self, path: &Path) -> io::Result<()> {
        RealHands.remove_dir(path)
    }

    fn one_volume(&self, _: &Path, _: &Path) -> bool {
        false
    }
}

/// Writes other bytes of the same length into a file, as a program saving it again would.
fn saved_again(path: &Path, bytes: &[u8]) {
    let file = fs::File::options()
        .write(true)
        .truncate(true)
        .open(path)
        .unwrap();
    io::Write::write_all(&mut &file, bytes).unwrap();
    file.set_modified(std::time::SystemTime::now() + Duration::from_secs(5))
        .unwrap();
}

#[test]
fn what_is_new_or_changed_in_a_moved_folder_stays_in_the_original() {
    let tree = Tree::new("meddle");
    for (rest, salt) in [
        ("a.jpg", 20),
        ("b.jpg", 21),
        ("c.jpg", 22),
        ("in/d.jpg", 23),
    ] {
        tree.write(&format!("shown/album/{rest}"), &bytes(5000, salt));
    }
    let album = tree.at("shown/album");
    let (new, b, c) = (
        album.join("in").join("saved meanwhile.txt"),
        album.join("b.jpg"),
        album.join("in").join("d.jpg"),
    );
    let (new2, b2, c2) = (new.clone(), b.clone(), c.clone());
    let hands = Meddler {
        under: album.clone(),
        calls: AtomicU32::new(0),
        acts: vec![
            // After the whole folder was copied, before the first original goes:
            // a new file appears, and one is saved again at the same length.
            (
                0,
                Box::new(move || {
                    fs::write(&new2, b"saved after the folder was copied").unwrap();
                    saved_again(&b2, &bytes(5000, 91));
                }),
            ),
            // And one is saved again between two removals: b.jpg stayed, so the second to go is c.jpg,
            // and the one after it is saved again while c.jpg goes.
            (1, Box::new(move || saved_again(&c2, &bytes(5000, 92)))),
        ],
    };
    let work = tree.work(Arc::new(hands));
    let stop = AtomicBool::new(false);
    let mut quiet = |_: &str, _: u64| {};
    let id = put::fresh_id();
    let mut run = Run::begin(&work, &id, "move", &stop, &mut quiet).unwrap();
    assert!(!run.one(&album, &tree.at("shown/sub"), How::Move, None, false));
    let report = run.end();
    assert_eq!(report.failed.len(), 1, "{:?}", report.failed);
    assert!(
        report.failed[0].1.contains("stays there"),
        "{:?}",
        report.failed
    );

    // All three are still in the original, as he left them.
    assert_eq!(
        fs::read(&new).unwrap(),
        b"saved after the folder was copied"
    );
    assert_eq!(fs::read(&b).unwrap(), bytes(5000, 91));
    assert_eq!(fs::read(&c).unwrap(), bytes(5000, 92));
    // What was copied and not touched since is gone from there, and whole at the far end.
    assert!(!album.join("a.jpg").exists() && !album.join("c.jpg").exists());
    for (rest, salt) in [
        ("a.jpg", 20),
        ("b.jpg", 21),
        ("c.jpg", 22),
        ("in/d.jpg", 23),
    ] {
        assert_eq!(
            fs::read(tree.at(&format!("shown/sub/album/{rest}"))).unwrap(),
            bytes(5000, salt)
        );
    }
    // Taking it back does not put anything over what stayed.
    let back = put::undo(&tree.work(Arc::new(RealHands)), &id).unwrap();
    assert_eq!(back, json!({"back": 0, "stayed": ["album"]}));
    assert_eq!(fs::read(&b).unwrap(), bytes(5000, 91));
    assert!(tree.at("shown/sub/album/a.jpg").exists());
    tree.tidy(&[]);
}

#[test]
fn a_folder_goes_into_itself_under_no_spelling() {
    let tree = Tree::new("spell");
    tree.write("shown/album/deep/x.jpg", &bytes(100, 30));
    let (explore, told) = explore(&tree);
    let album = text(&tree.at("shown/album"));
    // Other capitals, and a path that stands still on its way.
    let shown = text(&tree.at("shown"));
    let sep = std::path::MAIN_SEPARATOR;
    for to in [
        format!("{shown}{sep}ALBUM{sep}Deep"),
        format!("{shown}{sep}album{sep}.{sep}deep"),
    ] {
        let said = explore
            .command(
                "files_put",
                &json!({"from": [album], "to": to, "how": "copy"}),
            )
            .unwrap();
        if let Ok(began) = said {
            let job = began["job"].as_str().unwrap().to_string();
            let until = Instant::now() + Duration::from_secs(30);
            while !told.lock().unwrap().iter().any(|(n, d)| {
                n == "files_job" && d["job"] == job.as_str() && d["state"] == "failed"
            }) {
                assert!(
                    Instant::now() < until,
                    "copying a folder into itself did not fail: {to}"
                );
                std::thread::sleep(Duration::from_millis(5));
            }
        }
        assert_eq!(
            fs::read_dir(tree.at("shown/album/deep")).unwrap().count(),
            1,
            "{to}"
        );
    }
}

#[test]
fn a_folder_kept_the_same_on_his_devices_is_not_moved_or_renamed() {
    let tree = Tree::new("kept");
    tree.write("shown/kept/.joy-portal/state", b"ours");
    tree.write("shown/kept/song.mp3", b"la");
    tree.write("shown/holder/deeper/kept too/.joycreator/state", b"ours");
    tree.write("shown/free/in/x.txt", b"x");
    let (explore, told) = explore(&tree);
    let sub = text(&tree.at("shown/sub"));
    let no = "A folder that is kept the same on his devices, or holds one, cannot be moved or renamed yet";

    assert_eq!(
        call(
            &explore,
            "files_rename",
            json!({"path": text(&tree.at("shown/kept")), "name": "other"})
        )
        .unwrap_err(),
        no
    );
    for folder in ["shown/kept", "shown/holder"] {
        let end = put(
            &explore,
            &told,
            json!({"from": [text(&tree.at(folder))], "to": sub, "how": "move"}),
        );
        assert_eq!(
            (end["state"].as_str(), end["failed"][0]["why"].as_str()),
            (Some("failed"), Some(no)),
            "{end}"
        );
        assert!(tree.at(folder).exists());
    }
    assert_eq!(fs::read_dir(tree.at("shown/sub")).unwrap().count(), 0);
    // What lies in it is his to move, and a folder that holds none moves as ever.
    let from = [
        text(&tree.at("shown/kept/song.mp3")),
        text(&tree.at("shown/free")),
    ];
    let end = put(
        &explore,
        &told,
        json!({"from": from, "to": sub, "how": "move"}),
    );
    assert_eq!(end["count"], 2, "{end}");
    assert!(
        tree.at("shown/sub/free/in/x.txt").exists()
            && tree.at("shown/kept/.joy-portal/state").exists()
    );
}

#[cfg(windows)]
#[test]
fn the_mark_of_the_internet_travels_with_a_copy() {
    let tree = Tree::new("mark");
    let from = tree.write("shown/setup.bin", &bytes(3000, 40));
    let stream = |path: &Path| PathBuf::from(format!("{}:Zone.Identifier", text(path)));
    fs::write(stream(&from), "[ZoneTransfer]\r\nZoneId=3\r\n").unwrap();
    let before = fs::metadata(&from).unwrap().modified().unwrap();
    let (explore, told) = explore(&tree);
    let sub = text(&tree.at("shown/sub"));
    let end = put(
        &explore,
        &told,
        json!({"from": [text(&from)], "to": sub, "how": "copy"}),
    );
    assert_eq!(end["state"], "done", "{end}");
    let to = tree.at("shown/sub/setup.bin");
    assert_eq!(
        fs::read_to_string(stream(&to)).unwrap(),
        "[ZoneTransfer]\r\nZoneId=3\r\n"
    );
    assert_eq!(fs::read(&to).unwrap(), bytes(3000, 40));
    // Writing the mark did not move the copy's time (kept to the millisecond).
    let after = fs::metadata(&to).unwrap().modified().unwrap();
    let apart = after
        .duration_since(before)
        .or_else(|_| before.duration_since(after))
        .unwrap();
    assert!(
        apart < Duration::from_millis(2),
        "the mark moved the copy's time by {apart:?}"
    );
    // A file without the mark gets none.
    let plain = tree.write("shown/plain.bin", b"p");
    put(
        &explore,
        &told,
        json!({"from": [text(&plain)], "to": sub, "how": "copy"}),
    );
    assert!(fs::read(stream(&tree.at("shown/sub/plain.bin"))).is_err());
}

/// Ends the program at a step: from there on nothing reaches the disk, and the diary is as it was then.
struct Ending {
    left: std::sync::atomic::AtomicI64,
    jobs: PathBuf,
    kept: PathBuf,
}

impl Ending {
    fn step(&self) -> io::Result<()> {
        let left = self.left.fetch_sub(1, Ordering::SeqCst);
        if left == 0 {
            fs::create_dir_all(&self.kept).unwrap();
            for file in fs::read_dir(&self.jobs).unwrap().flatten() {
                fs::copy(file.path(), self.kept.join(file.file_name())).unwrap();
            }
        }
        if left <= 0 { Err(io::ErrorKind::Other.into()) } else { Ok(()) }
    }
}

struct EndingHands(Arc<Ending>);
struct EndingSink(Box<dyn Sink>, Arc<Ending>);

impl Sink for EndingSink {
    fn write(&mut self, bytes: &[u8]) -> io::Result<()> {
        self.1.step()?;
        self.0.write(bytes)
    }
    fn finish(self: Box<Self>, at: i64) -> io::Result<()> {
        self.1.step()?;
        self.0.finish(at)
    }
}

impl Hands for EndingHands {
    fn new_file(&self, path: &Path) -> io::Result<Box<dyn Sink>> {
        self.0.step()?;
        Ok(Box::new(EndingSink(RealHands.new_file(path)?, self.0.clone())))
    }
    fn new_dir(&self, path: &Path) -> io::Result<()> {
        self.0.step()?;
        RealHands.new_dir(path)
    }
    fn rename(&self, from: &Path, to: &Path) -> io::Result<()> {
        self.0.step()?;
        RealHands.rename(from, to)
    }
    fn remove_file(&self, path: &Path) -> io::Result<()> {
        self.0.step()?;
        RealHands.remove_file(path)
    }
    fn remove_dir(&self, path: &Path) -> io::Result<()> {
        self.0.step()?;
        RealHands.remove_dir(path)
    }
    fn one_volume(&self, _: &Path, _: &Path) -> bool {
        false
    }
}

/// The real disk, with every folder on a volume of its own.
struct Apart;

impl Hands for Apart {
    fn new_file(&self, path: &Path) -> io::Result<Box<dyn Sink>> {
        RealHands.new_file(path)
    }
    fn new_dir(&self, path: &Path) -> io::Result<()> {
        RealHands.new_dir(path)
    }
    fn rename(&self, from: &Path, to: &Path) -> io::Result<()> {
        RealHands.rename(from, to)
    }
    fn remove_file(&self, path: &Path) -> io::Result<()> {
        RealHands.remove_file(path)
    }
    fn remove_dir(&self, path: &Path) -> io::Result<()> {
        RealHands.remove_dir(path)
    }
    fn one_volume(&self, _: &Path, _: &Path) -> bool {
        false
    }
}

fn with_hands(tree: &Tree, hands: Arc<dyn Hands>) -> (Explore, Told) {
    let told: Told = Arc::default();
    let keep = told.clone();
    let place = Place { id: "shown".into(), name: "Shown".into(), path: tree.at("shown") };
    let explore = Explore::new(Arc::new(RealDisk), "pc", vec![place])
        .listen(Arc::new(move |name, data| keep.lock().unwrap().push((name.into(), data))))
        .writes(tree.at("own"), hands, Some(Arc::new(PretendShell(tree.at("bin")))));
    (explore, told)
}

fn ended(told: &Told, job: &Value) -> Value {
    for _ in 0..2000 {
        if let Some((_, j)) =
            told.lock().unwrap().iter().find(|(n, j)| n == "files_job" && j["job"] == *job && j["state"] != "moving")
        {
            return j.clone();
        }
        std::thread::sleep(Duration::from_millis(5));
    }
    panic!("it never ended");
}

/// Every file under a folder, with what is in it, and every folder.
fn all_in(dir: &Path) -> Vec<(String, Vec<u8>)> {
    fn walk(top: &Path, dir: &Path, all: &mut Vec<(String, Vec<u8>)>) {
        for e in fs::read_dir(dir).unwrap().flatten() {
            let path = e.path();
            let name = path.strip_prefix(top).unwrap().to_string_lossy().replace('\\', "/");
            if path.is_dir() {
                all.push((name + "/", Vec::new()));
                walk(top, &path, all);
            } else {
                all.push((name, fs::read(&path).unwrap()));
            }
        }
    }
    let mut all = Vec::new();
    walk(dir, dir, &mut all);
    all.sort();
    all
}

#[test]
fn what_an_ending_of_the_program_cut_at_any_step_goes_on() {
    // The last one is not carried on: what the cut left is taken back at once.
    for (how, on) in [("copy", true), ("move", true), ("copy", false)] {
        let mut step = 0;
        loop {
            let tree = Tree::new(&format!("goeson-{how}-{on}-{step}"));
            for (n, rest) in ["Trip/a.bin", "Trip/in/b.bin", "Trip/z.bin", "one.bin"].iter().enumerate() {
                tree.write(&format!("shown/from/{rest}"), &bytes(3000, n as u8));
            }
            tree.write("shown/sub/one.bin", b"his own");
            let (from, sub) = (tree.at("shown/from"), tree.at("shown/sub"));
            let (from_was, sub_was) = (all_in(&from), all_in(&sub));
            let want: Vec<(String, Vec<u8>)> = from_was
                .iter()
                .map(|(n, b)| (if n == "one.bin" { "one (2).bin".into() } else { n.clone() }, b.clone()))
                .chain(sub_was.clone())
                .collect::<std::collections::BTreeMap<_, _>>()
                .into_iter()
                .collect();
            let (jobs, kept) = (tree.at("own").join("jobs"), tree.at("own").join("kept"));
            let ending = Arc::new(Ending { left: step.into(), jobs: jobs.clone(), kept: kept.clone() });
            let (explore, told) = with_hands(&tree, Arc::new(EndingHands(ending)));
            let args = json!({"from": [text(&from.join("Trip")), text(&from.join("one.bin"))], "to": text(&sub), "how": how});
            let job = call(&explore, "files_put", args).unwrap()["job"].clone();
            ended(&told, &job);
            drop(explore);
            let what = format!("{how}, ended at step {step}");
            if !kept.exists() {
                assert!(step > 20, "{what}: it was never cut");
                break;
            }
            for file in fs::read_dir(&kept).unwrap().flatten() {
                fs::copy(file.path(), jobs.join(file.file_name())).unwrap();
            }
            let (explore, told) = with_hands(&tree, Arc::new(Apart));
            let cut = call(&explore, "files_home", json!({})).unwrap()["unfinished"].clone();
            assert_eq!((cut.as_array().unwrap().len(), &cut[0]["id"]), (1, &job), "{what}");
            let mut undo = cut[0]["undo"].clone();
            if !on {
                if !undo.is_null() {
                    let back = call(&explore, "files_undo", json!({"undo": undo})).unwrap();
                    assert_eq!(back["stayed"], json!([]), "{what}");
                }
                assert_eq!((all_in(&from), all_in(&sub)), (from_was, sub_was), "{what}, taken back at once");
                step += 1;
                continue;
            }
            if cut[0]["again"] == true {
                let again = call(&explore, "files_again", json!({"id": job})).unwrap();
                assert_eq!(again["how"], how);
                let end = ended(&told, &again["job"]);
                assert_eq!((&end["state"], &end["failed"]), (&json!("done"), &json!([])), "{what}: {end}");
                undo = end["undo"].clone();
                assert!(call(&explore, "files_home", json!({})).unwrap()["unfinished"].is_null(), "{what}");
                assert!(call(&explore, "files_again", json!({"id": job})).is_err(), "{what}: twice");
                assert!(call(&explore, "files_undo", json!({"undo": job})).is_err(), "{what}: only half of it");
            }
            assert_eq!(all_in(&sub), want, "{what}");
            assert_eq!(all_in(&from), if how == "copy" { from_was.clone() } else { Vec::new() }, "{what}");
            let back = call(&explore, "files_undo", json!({"undo": undo})).unwrap();
            assert_eq!(back["stayed"], json!([]), "{what}");
            assert_eq!((all_in(&from), all_in(&sub)), (from_was, sub_was), "{what}, taken back");
            step += 1;
        }
    }
}

#[test]
fn the_newest_follow_what_was_done_here_without_waiting_for_their_age() {
    let tree = Tree::new("follows");
    tree.write("shown/a.txt", b"a");
    let (explore, told) = explore(&tree);
    // So old an index that it would never be made anew for its age.
    let explore = explore.behind(i64::MAX);
    let paths = |explore: &Explore| -> Vec<String> {
        let home = call(explore, "files_home", json!({})).unwrap();
        let mut all: Vec<String> = home["recent"]
            .as_array()
            .unwrap()
            .iter()
            .map(|f| f["path"].as_str().unwrap().to_string())
            .collect();
        all.sort();
        all
    };
    let settled = |explore: &Explore| {
        let _ = paths(explore);
        for _ in 0..500 {
            if !explore.walking() {
                break;
            }
            std::thread::sleep(std::time::Duration::from_millis(10));
        }
        paths(explore)
    };
    let before = settled(&explore);
    let end = put(
        &explore,
        &told,
        json!({"from": [text(&tree.at("shown/a.txt"))], "to": text(&tree.at("shown/sub")), "how": "move"}),
    );
    let moved = settled(&explore);
    assert_ne!(moved, before);
    assert!(moved.contains(&text(&tree.at("shown/sub/a.txt"))), "{moved:?}");
    call(&explore, "files_undo", json!({"undo": end["undo"]})).unwrap();
    assert_eq!(settled(&explore), before);
}
