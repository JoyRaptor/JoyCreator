//! Whole drives with the system's folders shut in them, a bin of our own, and
//! live lists: on the real disk, in folders this test makes and removes itself.

use joyportal_explore::bin::{Deleted, FOLDER, OwnBin};
use joyportal_explore::disk::{Disk, RealDisk};
use joyportal_explore::hands::{RealHands, Shell};
use joyportal_explore::places::{Around, Place};
use joyportal_explore::{Explore, put};
use serde_json::{Value, json};
use std::fs;
use std::io;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

struct Tree(PathBuf);

impl Tree {
    /// A made-up drive with a system folder, a home folder and a folder he chose.
    fn new(tag: &str) -> Self {
        let top =
            std::env::temp_dir().join(format!("joyportal-around-{tag}-{}", std::process::id()));
        let _ = fs::remove_dir_all(&top);
        for dir in [
            "drive/System/deep",
            "drive/home/Documents",
            "drive/home/chosen/sub",
            "drive/loose",
            "outside",
            "own",
        ] {
            fs::create_dir_all(top.join(dir)).unwrap();
        }
        Tree(RealDisk.real(&top).unwrap())
    }

    fn at(&self, rest: &str) -> PathBuf {
        rest.split('/').fold(self.0.clone(), |p, part| p.join(part))
    }

    fn text(&self, rest: &str) -> String {
        self.at(rest).to_string_lossy().into_owned()
    }

    fn write(&self, rest: &str, bytes: &[u8]) -> String {
        fs::write(self.at(rest), bytes).unwrap();
        self.text(rest)
    }
}

impl Drop for Tree {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.0);
    }
}

/// What a phone brings.
struct Phone(OwnBin, Mutex<Vec<PathBuf>>);

impl Shell for Phone {
    fn bin(&self, path: &Path) -> io::Result<Option<String>> {
        self.0.bin(path).map(Some)
    }
    fn unbin(&self, token: &str, was: &Path) -> io::Result<()> {
        self.0.unbin(token, was)
    }
    fn deleted(&self) -> Option<Vec<Deleted>> {
        Some(self.0.list())
    }
    fn own_bin(&self) -> Option<&OwnBin> {
        Some(&self.0)
    }
    fn windows(&self) -> bool {
        false
    }
    fn changed(&self, paths: &[PathBuf]) {
        self.1.lock().unwrap().extend_from_slice(paths);
    }
    fn shortcut(&self, _: &Path, _: &Path) -> io::Result<PathBuf> {
        Err(io::ErrorKind::Unsupported.into())
    }
}

const DAY: i64 = 86_400_000;

/// Puts it in the bin and says it went in `days` ago.
fn binned(tree: &Tree, explore: &Explore, name: &str, size: usize, days: i64) -> String {
    let path = tree.at(&format!("drive/loose/{name}"));
    fs::write(&path, vec![7; size]).unwrap();
    call(
        explore,
        "files_bin",
        json!({"items": [path.to_string_lossy()]}),
    )
    .unwrap();
    let all = call(explore, "files_deleted", json!({})).unwrap();
    let id = all["items"]
        .as_array()
        .unwrap()
        .iter()
        .find(|i| i["name"] == name)
        .unwrap()["id"]
        .as_str()
        .unwrap()
        .to_string();
    let note = tree.at("drive").join(FOLDER).join(format!("{id}.json"));
    let mut said: Value = serde_json::from_slice(&fs::read(&note).unwrap()).unwrap();
    said["at"] = (said["at"].as_i64().unwrap() - days * DAY).into();
    fs::write(&note, said.to_string()).unwrap();
    id
}

fn now() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap()
        .as_millis() as i64
}

fn left(explore: &Explore) -> Vec<String> {
    let all = call(explore, "files_deleted", json!({"sort": "size"})).unwrap();
    names(&all["items"]).into_iter().map(String::from).collect()
}

#[test]
fn the_bin_lets_go_after_thirty_days_and_tells_him_until_he_saw_it() {
    let tree = Tree::new("old");
    let (explore, told, _) = explore(&tree);
    binned(&tree, &explore, "Claude test old.txt", 10, 31);
    binned(&tree, &explore, "Claude test young.txt", 5, 29);
    // A day that is not known, and one still to come, are no reason to lose anything.
    let id = binned(&tree, &explore, "Claude test odd.txt", 3, 0);
    let note = tree.at("drive").join(FOLDER).join(format!("{id}.json"));
    let mut said: Value = serde_json::from_slice(&fs::read(&note).unwrap()).unwrap();
    said["at"] = 0.into();
    fs::write(&note, said.to_string()).unwrap();
    explore.sweep_bin(now());
    assert_eq!(
        left(&explore),
        ["Claude test young.txt", "Claude test odd.txt"]
    );
    let want = json!({"old": {"count": 1, "bytes": 10}});
    assert_eq!(
        call(&explore, "files_home", json!({})).unwrap()["emptied"],
        want
    );
    assert!(
        told.lock()
            .unwrap()
            .iter()
            .any(|(n, d)| n == "files_emptied" && *d == want)
    );
    call(&explore, "files_emptied_seen", json!({})).unwrap();
    assert!(call(&explore, "files_home", json!({})).unwrap()["emptied"].is_null());
    // Nothing of it is left on the disk, and nothing beside the bin was touched.
    let bin = fs::read_dir(tree.at("drive").join(FOLDER)).unwrap().count();
    assert_eq!(bin, 5, "two things, two notes and the gallery's sign");
    assert!(tree.at("drive/home/Documents").is_dir() && tree.at("drive/System").is_dir());
}

#[test]
fn he_empties_part_of_it_or_all_he_was_shown() {
    let tree = Tree::new("empty");
    let (explore, _, _) = explore(&tree);
    let huge = binned(&tree, &explore, "Claude test huge.bin", 90_000, 0);
    binned(&tree, &explore, "Claude test a.txt", 2, 0);
    binned(&tree, &explore, "Claude test b.txt", 1, 0);
    assert_eq!(left(&explore)[0], "Claude test huge.bin");
    let shown = call(&explore, "files_deleted", json!({})).unwrap();
    assert!(shown["items"][0]["until"].as_i64().unwrap() > now() + 29 * DAY);
    let outside = tree.at("drive/home/chosen").to_string_lossy().into_owned();
    for bad in [
        json!({}),
        json!({"items": []}),
        json!({"all": true}),
        json!({"items": [huge], "all": true, "as_of": now()}),
    ] {
        assert!(call(&explore, "files_empty", bad).is_err());
    }
    for bad in ["..", "../home", &outside, ""] {
        let said = call(&explore, "files_empty", json!({"items": [bad]})).unwrap();
        assert_eq!(
            (&said["gone"], said["failed"].as_array().unwrap().len()),
            (&json!(0), 1),
            "{bad}"
        );
    }
    assert!(tree.at("drive/home/chosen").is_dir());
    let said = call(&explore, "files_empty", json!({"items": [huge, huge]})).unwrap();
    assert_eq!((&said["gone"], &said["bytes"]), (&json!(1), &json!(90_000)));
    assert_eq!(left(&explore), ["Claude test a.txt", "Claude test b.txt"]);
    assert!(
        call(&explore, "files_restore", json!({"items": [huge]})).unwrap()["back"]
            .as_array()
            .is_none_or(|b| b.is_empty())
    );
    // What went in after he looked stays.
    let as_of = now();
    std::thread::sleep(Duration::from_millis(5));
    binned(&tree, &explore, "Claude test later.txt", 4, 0);
    call(
        &explore,
        "files_empty",
        json!({"all": true, "as_of": as_of}),
    )
    .unwrap();
    assert_eq!(left(&explore), ["Claude test later.txt"]);
}

#[test]
fn when_room_is_short_the_oldest_go_first_and_only_as_many_as_needed() {
    use std::sync::atomic::{AtomicU64, Ordering};
    let tree = Tree::new("room");
    let (explore, _, _) = explore(&tree);
    for (n, days) in [("a", 20), ("b", 10), ("c", 5), ("d", 0)] {
        binned(&tree, &explore, &format!("Claude test {n}.bin"), 1000, days);
    }
    let volume = tree.at("drive");
    let bin = volume.join(FOLDER);
    // A volume of 100 000 bytes: short below 5000, enough at 10 000. Each thing in the bin takes 4000 of them.
    let base = Arc::new(AtomicU64::new(0));
    let (free, of) = (base.clone(), bin.clone());
    let own = OwnBin::new(Box::new(move || vec![volume.clone()])).with_room(Box::new(move |_| {
        let things = fs::read_dir(&of)
            .unwrap()
            .flatten()
            .filter(|e| e.path().is_dir())
            .count() as u64;
        Some((free.load(Ordering::SeqCst) + (4 - things) * 4000, 100_000))
    }));
    base.store(5000, Ordering::SeqCst);
    assert_eq!(own.sweep(now()).1.count, 0, "not short yet");
    base.store(4000, Ordering::SeqCst);
    assert_eq!((own.sweep(now()).1.count, left(&explore).len()), (2, 2));
    assert_eq!(left(&explore).len(), 2);
    // However short it is: what he deleted within the last day is still there.
    let free = base.clone();
    let volume = tree.at("drive");
    let own = OwnBin::new(Box::new(move || vec![volume.clone()])).with_room(Box::new(move |_| {
        Some((free.load(Ordering::SeqCst), 100_000))
    }));
    base.store(0, Ordering::SeqCst);
    own.sweep(now());
    assert_eq!(left(&explore), ["Claude test d.bin"]);
}

type Told = Arc<Mutex<Vec<(String, Value)>>>;

fn place(id: &str, path: PathBuf) -> Place {
    Place {
        id: id.into(),
        name: id.into(),
        path,
    }
}

fn explore(tree: &Tree) -> (Explore, Told, Arc<Phone>) {
    let told: Told = Arc::default();
    let keep = told.clone();
    // Another way to write the same storage.
    let volume = tree.at("drive/System").join("..");
    let phone = Arc::new(Phone(
        OwnBin::new(Box::new(move || vec![volume.clone()])),
        Mutex::default(),
    ));
    let explore = Explore::new(
        Arc::new(RealDisk),
        "me",
        vec![place("chosen", tree.at("drive/home/chosen"))],
    )
    .around(Around {
        drives: vec![place("drive", tree.at("drive"))],
        shut: vec![tree.at("drive/System"), tree.at("not-there")],
        fixed: vec![tree.at("drive/home/Documents")],
    })
    .listen(Arc::new(move |name, data| {
        keep.lock().unwrap().push((name.into(), data))
    }))
    .writes(tree.at("own"), Arc::new(RealHands), Some(phone.clone()));
    (explore, told, phone)
}

fn call(explore: &Explore, cmd: &str, args: Value) -> Result<Value, String> {
    explore.command(cmd, &args).expect("a call of the explorer")
}

fn names(list: &Value) -> Vec<&str> {
    list.as_array()
        .unwrap()
        .iter()
        .map(|i| i["name"].as_str().unwrap())
        .collect()
}

/// The ending of a job, as the page hears of it.
fn put(explore: &Explore, told: &Told, args: Value) -> Value {
    let job = call(explore, "files_put", args).unwrap()["job"].clone();
    let until = Instant::now() + Duration::from_secs(20);
    loop {
        let end = told
            .lock()
            .unwrap()
            .iter()
            .find(|(n, d)| n == "files_job" && d["job"] == job && d["state"] != "moving")
            .map(|(_, d)| d.clone());
        if let Some(end) = end {
            return end;
        }
        assert!(Instant::now() < until, "the job never ended");
        std::thread::sleep(Duration::from_millis(5));
    }
}

#[test]
fn a_drive_is_looked_through_but_only_chosen_folders_count_for_the_newest() {
    let tree = Tree::new("drive");
    tree.write("drive/home/chosen/mine.txt", b"1");
    tree.write("drive/loose/far.txt", b"2");
    tree.write("drive/System/deep/secret.txt", b"3");
    tree.write("outside/no.txt", b"4");
    let (explore, _, _) = explore(&tree);

    let home = call(&explore, "files_home", json!({})).unwrap();
    assert_eq!(names(&home["recent"]), ["mine.txt"]);
    assert_eq!(names(&home["folders"]), ["chosen"]);

    let top = call(&explore, "files_folders", json!({})).unwrap();
    assert_eq!(names(&top["folders"]), ["chosen", "drive"]);
    assert_eq!(top["folders"][1]["drive"], true);
    assert!(top["folders"][0].get("drive").is_none());

    let drive = json!({"path": tree.text("drive")});
    let list = call(&explore, "files_list", drive.clone()).unwrap();
    assert_eq!(names(&list["folders"]), ["home", "loose"]);
    let list = call(&explore, "files_folders", drive).unwrap();
    assert_eq!(names(&list["folders"]), ["home", "loose"]);
    let loose = call(
        &explore,
        "files_list",
        json!({"path": tree.text("drive/loose")}),
    );
    assert_eq!(names(&loose.unwrap()["items"]), ["far.txt"]);

    // Also not where a chosen folder has a shut one in it.
    let whole = Explore::new(
        Arc::new(RealDisk),
        "me",
        vec![place("all", tree.at("drive"))],
    )
    .around(Around {
        drives: vec![],
        shut: vec![tree.at("drive/System")],
        fixed: vec![],
    });
    let home = call(&whole, "files_home", json!({})).unwrap();
    assert_eq!(home["folders"][0]["count"], 2, "{home}");

    // Shut by its path too, and so is everything in it; outside of the drive nothing is known at all.
    for no in [
        "drive/System",
        "drive/System/deep",
        "drive/System/gone",
        "outside",
    ] {
        let said = call(&explore, "files_list", json!({"path": tree.text(no)})).unwrap_err();
        assert_eq!(
            said, "That is not in a folder the explorer may show",
            "{no}"
        );
    }
}

#[test]
fn a_folder_he_chose_in_a_shut_one_is_his() {
    let tree = Tree::new("chose");
    tree.write("drive/System/deep/mine.txt", b"1");
    let explore = Explore::new(
        Arc::new(RealDisk),
        "me",
        vec![place("deep", tree.at("drive/System/deep"))],
    )
    .around(Around {
        drives: vec![place("drive", tree.at("drive"))],
        shut: vec![tree.at("drive/System")],
        fixed: vec![],
    });
    let home = call(&explore, "files_home", json!({})).unwrap();
    assert_eq!(names(&home["recent"]), ["mine.txt"]);
    let deep = json!({"path": tree.text("drive/System/deep")});
    assert_eq!(
        names(&call(&explore, "files_list", deep).unwrap()["items"]),
        ["mine.txt"]
    );
    call(
        &explore,
        "files_list",
        json!({"path": tree.text("drive/System")}),
    )
    .unwrap_err();
}

#[test]
fn what_the_system_needs_stays_where_it_is() {
    let tree = Tree::new("stays");
    let (explore, told, _) = explore(&tree);
    let loose = tree.text("drive/loose");
    // Documents itself, the home folder around it, and the folder around the one he chose.
    for path in ["drive/home/Documents", "drive/home"] {
        let path = tree.text(path);
        for (cmd, args) in [
            ("files_bin", json!({"items": [path]})),
            ("files_bin_ask", json!({"items": [path]})),
            ("files_rename", json!({"path": path, "name": "Other"})),
            (
                "files_put",
                json!({"from": [path], "to": loose, "how": "move"}),
            ),
        ] {
            assert_eq!(
                call(&explore, cmd, args).unwrap_err(),
                "That folder is needed where it is",
                "{cmd} {path}"
            );
        }
    }
    call(
        &explore,
        "files_bin",
        json!({"items": [tree.text("drive")]}),
    )
    .unwrap_err();
    // Copying one that only has a kept name is fine.
    let copied = put(
        &explore,
        &told,
        json!({"from": [tree.text("drive/home/Documents")], "to": loose, "how": "copy"}),
    );
    assert_eq!(copied["state"], "done");
    // One with something of the system in it is not even copied.
    let holds = Explore::new(Arc::new(RealDisk), "me", vec![])
        .around(Around {
            drives: vec![place("drive", tree.at("drive"))],
            shut: vec![tree.at("drive/System/deep")],
            fixed: vec![],
        })
        .writes(tree.at("own"), Arc::new(RealHands), None);
    assert_eq!(
        call(
            &holds,
            "files_put",
            json!({"from": [tree.text("drive/System")], "to": loose, "how": "copy"})
        )
        .unwrap_err(),
        "There is something of the system in that folder"
    );
    assert!(tree.at("drive/home/Documents").is_dir() && tree.at("drive/System/deep").is_dir());
}

#[test]
fn the_programs_own_folder_may_lie_on_a_drive_but_only_where_it_is_shut() {
    let tree = Tree::new("own");
    let can = |shut: Vec<PathBuf>| {
        let explore = Explore::new(Arc::new(RealDisk), "me", vec![])
            .around(Around {
                drives: vec![place("all", tree.0.clone())],
                shut,
                fixed: vec![],
            })
            .writes(tree.at("own"), Arc::new(RealHands), None);
        !call(&explore, "files_home", json!({})).unwrap()["can"]
            .as_array()
            .unwrap()
            .is_empty()
    };
    assert!(!can(vec![]));
    assert!(can(vec![tree.at("own")]));
}

#[test]
fn deleted_things_are_listed_and_come_back_even_when_their_folder_is_gone() {
    let tree = Tree::new("deleted");
    let a = tree.write("drive/loose/a.txt", b"first");
    let b = tree.write("drive/home/chosen/sub/b.txt", b"second");
    let sub = tree.text("drive/home/chosen/sub");
    let (explore, _, phone) = explore(&tree);
    let can = call(&explore, "files_home", json!({})).unwrap()["can"].clone();
    let can = can.as_array().unwrap();
    assert!(can.contains(&json!("deleted")) && can.contains(&json!("bin")));
    assert!(!can.contains(&json!("link")) && !can.contains(&json!("drag")));

    assert_eq!(
        call(&explore, "files_deleted", json!({})).unwrap()["count"],
        0
    );
    let gone = call(&explore, "files_bin", json!({"items": [a, b]})).unwrap();
    assert_eq!((&gone["count"], &gone["by_hand"]), (&json!(2), &json!(0)));
    std::thread::sleep(Duration::from_millis(3));
    call(&explore, "files_bin", json!({"items": [sub]})).unwrap();
    assert!(!Path::new(&a).exists() && !Path::new(&sub).exists());
    assert!(phone.1.lock().unwrap().contains(&PathBuf::from(&a)));

    // Not in any list, not reachable by its path, and kept from the gallery.
    let list = call(&explore, "files_list", json!({"path": tree.text("drive")})).unwrap();
    assert_eq!(names(&list["folders"]), ["home", "loose"]);
    let hidden = tree.at("drive").join(FOLDER);
    assert!(hidden.join(".nomedia").is_file());
    call(
        &explore,
        "files_list",
        json!({"path": hidden.to_string_lossy()}),
    )
    .unwrap_err();

    let all = call(&explore, "files_deleted", json!({})).unwrap();
    assert_eq!(
        (&all["count"], &all["bytes"], &all["items"][0]["name"]),
        (&json!(3), &json!(5 + 6), &json!("sub"))
    );
    let id = |was: &str| {
        let all = all["items"].as_array().unwrap();
        all.iter().find(|d| d["was"] == was).unwrap()["id"].clone()
    };
    // The folder it lay in is in the bin itself: it is made again. And then the old folder keeps both.
    let back = call(&explore, "files_restore", json!({"items": [id(&b)]})).unwrap();
    assert_eq!(back["count"], 1);
    assert_eq!(fs::read(&b).unwrap(), b"second");
    let back = call(&explore, "files_restore", json!({"items": [id(&sub)]})).unwrap();
    assert_eq!(back["back"][0], format!("{sub} (2)"));

    // A new file of the old name stays as it is.
    fs::write(&a, b"newer").unwrap();
    let back = call(
        &explore,
        "files_restore",
        json!({"items": [id(&a), "nothing"]}),
    )
    .unwrap();
    assert_eq!(
        (&back["count"], back["failed"].as_array().unwrap().len()),
        (&json!(1), 1)
    );
    assert_eq!(fs::read(&a).unwrap(), b"newer");
    assert_eq!(
        fs::read(tree.at("drive/loose/a (2).txt")).unwrap(),
        b"first"
    );
    assert_eq!(
        call(&explore, "files_deleted", json!({})).unwrap()["count"],
        0
    );
    // What was brought back already is not brought back twice by the undo of before.
    let undone = call(&explore, "files_undo", json!({"undo": gone["undo"]})).unwrap();
    assert_eq!(undone["back"], 0);
}

#[test]
fn one_press_brings_back_from_the_own_bin_and_puts_nothing_over_anything() {
    let tree = Tree::new("undo");
    let a = tree.write("drive/loose/a.txt", b"first");
    let b = tree.write("drive/loose/b.txt", b"second");
    let (explore, _, _) = explore(&tree);
    let gone = call(&explore, "files_bin", json!({"items": [a, b]})).unwrap();
    fs::write(&b, b"newer").unwrap();
    let undone = call(&explore, "files_undo", json!({"undo": gone["undo"]})).unwrap();
    assert_eq!(undone, json!({"back": 1, "stayed": ["b.txt"]}));
    assert_eq!(fs::read(&a).unwrap(), b"first");
    assert_eq!(fs::read(&b).unwrap(), b"newer");
    let left = call(&explore, "files_deleted", json!({})).unwrap();
    assert_eq!(names(&left["items"]), ["b.txt"]);
}

#[test]
fn a_note_that_was_changed_by_another_program_leads_nowhere_new() {
    let tree = Tree::new("note");
    let a = tree.write("drive/loose/a.txt", b"first");
    let (explore, _, _) = explore(&tree);
    call(&explore, "files_bin", json!({"items": [a]})).unwrap();
    let id = call(&explore, "files_deleted", json!({})).unwrap()["items"][0]["id"]
        .as_str()
        .unwrap()
        .to_string();
    let note = tree.at("drive").join(FOLDER).join(format!("{id}.json"));
    for to in [
        tree.text("outside/a.txt"),
        tree.text("drive/System/a.txt"),
        tree.text("drive/System/new/a.txt"),
        tree.text("drive/.hidden/a.txt"),
        format!("{}/../../outside/a.txt", tree.text("drive/loose")),
        "a.txt".into(),
        String::new(),
    ] {
        fs::write(&note, json!({"was": to, "at": 1}).to_string()).unwrap();
        let said = call(&explore, "files_restore", json!({"items": [id]})).unwrap();
        assert_eq!(said["count"], 0, "{to}: {said}");
    }
    assert_eq!(fs::read_dir(tree.at("outside")).unwrap().count(), 0);
    assert!(!tree.at("drive/System/new").exists() && !tree.at("drive/.hidden").exists());
    // It is still there.
    assert!(
        tree.at("drive")
            .join(FOLDER)
            .join(&id)
            .join("a.txt")
            .is_file()
    );
}

#[test]
fn a_folder_of_another_device_is_never_taken_for_one_here() {
    let tree = Tree::new("far");
    let a = tree.write("drive/loose/a.txt", b"first");
    let (explore, told, _) = explore(&tree);
    let to = tree.text("drive/home/chosen");
    for args in [
        json!({"from": [a], "to": {"device": "other", "path": to}}),
        json!({"from": [{"device": "other", "path": a}], "to": to}),
    ] {
        assert_eq!(
            call(&explore, "files_put", args).unwrap_err(),
            "That device is not this one"
        );
    }
    let here = json!({"from": [{"device": "me", "path": a}], "to": {"device": "here", "path": to}});
    assert_eq!(put(&explore, &told, here)["state"], "done");
}

fn heard(told: &Told, dir: &str) -> usize {
    told.lock()
        .unwrap()
        .iter()
        .filter(|(n, d)| n == "files_changed" && d["path"] == dir)
        .count()
}

fn wait(what: &str, done: impl Fn() -> bool) {
    let until = Instant::now() + Duration::from_secs(12);
    while !done() {
        assert!(Instant::now() < until, "{what}");
        std::thread::sleep(Duration::from_millis(20));
    }
}

#[test]
fn a_folder_that_is_shown_tells_what_others_do_in_it() {
    let tree = Tree::new("live");
    let (explore, told, _) = explore(&tree);
    let dir = tree.text("drive/loose");
    let list = || call(&explore, "files_list", json!({"path": dir})).unwrap();
    list();
    let file = tree.write("drive/loose/new.txt", b"1");
    wait("a new file", || heard(&told, &dir) == 1);
    // Once for each change, not again and again.
    std::thread::sleep(Duration::from_millis(3_500));
    assert_eq!(heard(&told, &dir), 1);
    fs::write(&file, b"longer").unwrap();
    wait("a changed file", || heard(&told, &dir) == 2);
    // The page asked again and has it already.
    fs::remove_file(&file).unwrap();
    list();
    std::thread::sleep(Duration::from_millis(3_500));
    assert_eq!(heard(&told, &dir), 2);
    // What no list shows is no change.
    tree.write("drive/loose/.half.joypart", b"1");
    std::thread::sleep(Duration::from_millis(3_500));
    assert_eq!(heard(&told, &dir), 2);

    // Nobody looks: nothing is told. Back again: what happened meanwhile is.
    explore.rest(true);
    tree.write("drive/loose/quiet.txt", b"1");
    std::thread::sleep(Duration::from_millis(3_500));
    assert_eq!(heard(&told, &dir), 2);
    explore.rest(false);
    wait("after resting", || heard(&told, &dir) == 3);

    // The page says it shows nothing any more.
    call(&explore, "files_watch", json!({"paths": []})).unwrap();
    tree.write("drive/loose/late.txt", b"1");
    std::thread::sleep(Duration::from_millis(3_500));
    assert_eq!(heard(&told, &dir), 3);
    call(
        &explore,
        "files_watch",
        json!({"paths": [tree.text("outside")]}),
    )
    .unwrap_err();

    // The folder itself goes: said once.
    list();
    fs::remove_dir_all(tree.at("drive/loose")).unwrap();
    wait("a folder that went", || heard(&told, &dir) == 4);
}

#[test]
fn a_drive_with_a_shut_folder_in_it_is_quiet_while_nothing_happens() {
    let tree = Tree::new("quiet");
    let (explore, told, _) = explore(&tree);
    let drive = tree.text("drive");
    call(&explore, "files_list", json!({"path": drive})).unwrap();
    std::thread::sleep(Duration::from_millis(3_500));
    assert_eq!(heard(&told, &drive), 0);
}

#[test]
fn the_newest_files_come_by_themselves() {
    let tree = Tree::new("newest");
    let told: Told = Arc::default();
    let keep = told.clone();
    let explore = Explore::new(
        Arc::new(RealDisk),
        "me",
        vec![place("chosen", tree.at("drive/home/chosen"))],
    )
    .listen(Arc::new(move |name, data| {
        keep.lock().unwrap().push((name.into(), data))
    }))
    .behind(50);
    call(&explore, "files_home", json!({})).unwrap();
    tree.write("drive/home/chosen/sub/came.png", b"1");
    wait("a new file", || {
        told.lock()
            .unwrap()
            .iter()
            .any(|(n, d)| n == "files_recent" && names(&d["added"]) == ["came.png"])
    });
}

/// More than 4 GB, where a length in 32 bits breaks. It needs 9 GB of room for a while, so it runs only when asked.
#[test]
#[ignore = "needs 9 GB of room"]
fn a_file_of_more_than_four_gigabytes_is_copied_whole() {
    let tree = Tree::new("huge");
    let big = tree.at("drive/loose/big.bin");
    let long: u64 = (4 << 30) + 12_345;
    {
        use std::io::{Seek, SeekFrom, Write};
        let mut file = fs::File::create(&big).unwrap();
        for at in [0, (4 << 30) - 4, long - 4] {
            file.seek(SeekFrom::Start(at)).unwrap();
            file.write_all(b"mark").unwrap();
        }
    }
    let (explore, told, _) = explore(&tree);
    let job = call(
        &explore,
        "files_put",
        json!({"from": [big.to_string_lossy()], "to": tree.text("drive/home/chosen"), "how": "copy"}),
    )
    .unwrap()["job"]
        .clone();
    let end = loop {
        std::thread::sleep(Duration::from_millis(100));
        let told = told.lock().unwrap();
        if let Some((_, d)) = told
            .iter()
            .find(|(n, d)| n == "files_job" && d["job"] == job && d["state"] != "moving")
        {
            break d.clone();
        }
    };
    assert_eq!(
        (&end["state"], &end["done"]),
        (&json!("done"), &json!(long))
    );
    let copy = tree.at("drive/home/chosen/big.bin");
    assert_eq!(fs::metadata(&copy).unwrap().len(), long);
    assert_eq!(RealDisk.read(&copy, (4 << 30) - 4, 4).unwrap(), b"mark");
    assert_eq!(RealDisk.read(&copy, long - 4, 9).unwrap(), b"mark");
    assert_eq!(put::weigh(&RealDisk, &tree.at("drive/loose")).1, long);
}
