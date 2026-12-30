//! Into the bin and out of it again, on the real disk in a folder this test
//! makes and removes itself, with a bin that is made up: a folder beside it.
//! Nothing is ever removed for good, and nothing is ever put over something.

use joyportal_explore::Explore;
use joyportal_explore::disk::{Disk, RealDisk};
use joyportal_explore::hands::{RealHands, Shell};
use joyportal_explore::places::Place;
use joyportal_explore::put;
use serde_json::{Value, json};
use std::fs;
use std::io;
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};

struct Tree(PathBuf);

impl Tree {
    fn new(tag: &str) -> Self {
        let top = std::env::temp_dir().join(format!("joyportal-bin-{tag}-{}", std::process::id()));
        let _ = fs::remove_dir_all(&top);
        for dir in ["shown/sub", "outside", "own", "bin"] {
            fs::create_dir_all(top.join(dir)).unwrap();
        }
        Tree(RealDisk.real(&top).unwrap())
    }

    fn at(&self, rest: &str) -> PathBuf {
        rest.split('/')
            .filter(|p| !p.is_empty())
            .fold(self.0.clone(), |p, part| p.join(part))
    }

    fn write(&self, rest: &str, bytes: &[u8]) -> String {
        let path = self.at(rest);
        fs::create_dir_all(path.parent().unwrap()).unwrap();
        fs::write(&path, bytes).unwrap();
        text(&path)
    }

    fn in_bin(&self) -> usize {
        fs::read_dir(self.at("bin")).unwrap().count()
    }
}

impl Drop for Tree {
    fn drop(&mut self) {
        // A link first, by itself: one that points nowhere any more is in the way of removing the rest.
        let _ = fs::remove_dir(self.at("shown/pointer"));
        let _ = fs::remove_file(self.at("shown/pointer"));
        let _ = fs::remove_dir_all(&self.0);
    }
}

fn text(path: &Path) -> String {
    path.to_string_lossy().into_owned()
}

/// A made-up bin: a folder. With `tokens` it can bring a thing back, without
/// it only the person could; `refuses` stands for a drive that has no bin.
struct Bin {
    dir: PathBuf,
    tokens: bool,
    refuses: AtomicBool,
}

impl Shell for Bin {
    fn bin(&self, path: &Path) -> io::Result<Option<String>> {
        if self.refuses.load(Ordering::Relaxed) {
            return Err(io::ErrorKind::Unsupported.into());
        }
        let token = put::fresh_id();
        fs::rename(path, self.dir.join(&token))?;
        Ok(self.tokens.then_some(token))
    }

    fn unbin(&self, token: &str, was: &Path) -> io::Result<()> {
        if !put::is_id(token) || !self.dir.join(token).exists() {
            return Err(io::ErrorKind::NotFound.into());
        }
        if fs::symlink_metadata(was).is_ok() {
            return Err(io::ErrorKind::AlreadyExists.into());
        }
        fs::rename(self.dir.join(token), was)
    }

    fn shortcut(&self, _: &Path, _: &Path) -> io::Result<PathBuf> {
        Err(io::ErrorKind::Unsupported.into())
    }
}

type Told = Arc<std::sync::Mutex<Vec<(String, Value)>>>;

fn explore(tree: &Tree, tokens: bool) -> (Explore, Arc<Bin>, Told) {
    let bin = Arc::new(Bin {
        dir: tree.at("bin"),
        tokens,
        refuses: AtomicBool::new(false),
    });
    let told: Told = Arc::default();
    let keep = told.clone();
    let place = Place {
        id: "shown".into(),
        name: "Shown".into(),
        path: tree.at("shown"),
    };
    let explore = Explore::new(Arc::new(RealDisk), "pc", vec![place])
        .listen(Arc::new(move |name, data| {
            keep.lock().unwrap().push((name.into(), data))
        }))
        .writes(tree.at("own"), Arc::new(RealHands), Some(bin.clone()));
    (explore, bin, told)
}

fn call(explore: &Explore, cmd: &str, args: Value) -> Result<Value, String> {
    explore.command(cmd, &args).expect("a call of the explorer")
}

#[test]
fn into_the_bin_and_one_press_brings_all_of_it_back() {
    let tree = Tree::new("back");
    let a = tree.write("shown/a.txt", b"first");
    let b = tree.write("shown/sub/b.txt", b"second");
    tree.write("shown/album/x.jpg", b"picture");
    tree.write("shown/album/deep/y.jpg", b"another");
    let album = text(&tree.at("shown/album"));
    let (explore, _, told) = explore(&tree, true);
    assert!(
        call(&explore, "files_home", json!({})).unwrap()["can"]
            .as_array()
            .unwrap()
            .contains(&json!("bin"))
    );

    // Asking changes nothing and says how much it is.
    let ask = call(&explore, "files_bin_ask", json!({"items": [a, b, album]})).unwrap();
    assert_eq!(
        ask,
        json!({"files": 5, "bytes": 5 + 6 + 7 + 7, "reaches": ["pc"], "in_kept": false, "others": "cannot tell"})
    );
    assert!(Path::new(&a).exists() && tree.in_bin() == 0);

    // The same thing named twice goes once.
    let went = call(
        &explore,
        "files_bin",
        json!({"items": [a, {"path": b}, album, a]}),
    )
    .unwrap();
    assert_eq!(
        (
            went["count"].as_u64(),
            went["by_hand"].as_u64(),
            went["failed"].clone()
        ),
        (Some(3), Some(0), json!([]))
    );
    assert!(!Path::new(&a).exists() && !Path::new(&b).exists() && !Path::new(&album).exists());
    assert_eq!(tree.in_bin(), 3);
    for dir in ["shown", "shown/sub"] {
        let dir = text(&tree.at(dir));
        assert!(
            told.lock()
                .unwrap()
                .iter()
                .any(|(n, d)| n == "files_changed" && d["path"] == dir.as_str())
        );
    }

    let back = call(&explore, "files_undo", json!({"undo": went["undo"]})).unwrap();
    assert_eq!(back, json!({"back": 3, "stayed": []}));
    assert_eq!(fs::read(&a).unwrap(), b"first");
    assert_eq!(fs::read(&b).unwrap(), b"second");
    assert_eq!(
        fs::read(tree.at("shown/album/deep/y.jpg")).unwrap(),
        b"another"
    );
    assert_eq!(tree.in_bin(), 0);
    assert_eq!(
        call(&explore, "files_undo", json!({"undo": went["undo"]})).unwrap_err(),
        "That was already taken back"
    );
}

#[test]
fn what_cannot_come_back_stays_in_the_bin_and_nothing_is_put_over_anything() {
    let tree = Tree::new("taken");
    let a = tree.write("shown/a.txt", b"the one that was binned");
    let b = tree.write("shown/b.txt", b"this one comes back");
    let (explore, _, _) = explore(&tree, true);
    let went = call(&explore, "files_bin", json!({"items": [a, b]})).unwrap();
    // Meanwhile he made a new one of that name.
    tree.write("shown/a.txt", b"a new one of that name");
    let back = call(&explore, "files_undo", json!({"undo": went["undo"]})).unwrap();
    assert_eq!(back, json!({"back": 1, "stayed": ["a.txt"]}));
    assert_eq!(fs::read(&a).unwrap(), b"a new one of that name");
    assert_eq!(fs::read(&b).unwrap(), b"this one comes back");
    // The binned one is still in the bin, whole, for him to bring back by hand.
    let left: Vec<_> = fs::read_dir(tree.at("bin"))
        .unwrap()
        .map(|e| e.unwrap().path())
        .collect();
    assert_eq!(left.len(), 1);
    assert_eq!(fs::read(&left[0]).unwrap(), b"the one that was binned");
}

#[test]
fn a_bin_that_only_he_can_bring_back_from_offers_no_taking_back() {
    let tree = Tree::new("byhand");
    let a = tree.write("shown/a.txt", b"a");
    let (explore, _, _) = explore(&tree, false);
    let went = call(&explore, "files_bin", json!({"items": [a]})).unwrap();
    assert_eq!(
        (went["count"].as_u64(), went["by_hand"].as_u64()),
        (Some(1), Some(1))
    );
    assert!(went.get("undo").is_none(), "{went}");
    assert_eq!(tree.in_bin(), 1);
}

#[test]
fn where_the_bin_will_not_take_it_the_thing_stays() {
    let tree = Tree::new("refuse");
    let a = tree.write("shown/a.txt", b"stays");
    let (explore, bin, _) = explore(&tree, true);
    bin.refuses.store(true, Ordering::Relaxed);
    let went = call(&explore, "files_bin", json!({"items": [a]})).unwrap();
    assert_eq!(went["count"], 0);
    assert_eq!(went["failed"][0]["path"], a.as_str());
    assert!(went.get("undo").is_none());
    assert_eq!(fs::read(&a).unwrap(), b"stays");
    assert_eq!(tree.in_bin(), 0);

    // And without any shell there is no bin at all.
    let place = Place {
        id: "shown".into(),
        name: "Shown".into(),
        path: tree.at("shown"),
    };
    let bare = Explore::new(Arc::new(RealDisk), "pc", vec![place]).writes(
        tree.at("own"),
        Arc::new(RealHands),
        None,
    );
    assert_eq!(
        call(&bare, "files_bin", json!({"items": [a]})).unwrap_err(),
        "Nothing can be put in the bin here yet"
    );
    assert_eq!(
        call(&bare, "files_bin_ask", json!({"items": [a]})).unwrap_err(),
        "Nothing can be put in the bin here yet"
    );
    assert!(Path::new(&a).exists());
}

#[test]
fn only_what_is_his_and_never_a_kept_folder() {
    let tree = Tree::new("limits");
    let secret = tree.write("outside/secret.txt", b"not his to bin from a page");
    let song = tree.write("shown/kept/songs/song.mp3", b"la");
    tree.write("shown/kept/.joy-portal/state", b"ours");
    tree.write("shown/holder/in/kept too/.joycreator/state", b"ours");
    let free = tree.write("shown/free.txt", b"free");
    let (explore, _, _) = explore(&tree, true);
    let no = "That is not in a folder the explorer may show";

    for cmd in ["files_bin_ask", "files_bin"] {
        assert_eq!(
            call(&explore, cmd, json!({"items": [secret]})).unwrap_err(),
            no
        );
        assert_eq!(
            call(
                &explore,
                cmd,
                json!({"items": [text(&tree.at("shown/kept/.joy-portal"))]})
            )
            .unwrap_err(),
            no
        );
        assert_eq!(
            call(&explore, cmd, json!({"items": [text(&tree.at("shown"))]})).unwrap_err(),
            "A whole place cannot be put in the bin"
        );
        assert_eq!(
            call(&explore, cmd, json!({"items": []})).unwrap_err(),
            "Nothing was given to put in the bin"
        );
        // One that is not his among several: nothing at all is done.
        assert_eq!(
            call(&explore, cmd, json!({"items": [free, secret]})).unwrap_err(),
            no
        );
    }
    assert!(Path::new(&free).exists() && Path::new(&secret).exists());

    // A kept folder, or one that holds one, stays; the answer says why.
    for folder in ["shown/kept", "shown/holder"] {
        let went = call(
            &explore,
            "files_bin",
            json!({"items": [text(&tree.at(folder))]}),
        )
        .unwrap();
        assert_eq!(went["count"], 0);
        assert_eq!(
            went["failed"][0]["why"],
            "A folder that is kept the same on his devices, or holds one, cannot be put in the bin yet"
        );
        assert!(tree.at(folder).exists());
    }
    // What lies in a kept folder may go, and he is told that it lies in one.
    assert_eq!(
        call(&explore, "files_bin_ask", json!({"items": [song]})).unwrap()["in_kept"],
        true
    );
    assert_eq!(
        call(&explore, "files_bin_ask", json!({"items": [free]})).unwrap()["in_kept"],
        false
    );
    let went = call(&explore, "files_bin", json!({"items": [song]})).unwrap();
    assert_eq!(
        (went["count"].as_u64(), went["in_kept"].as_bool()),
        (Some(1), Some(true))
    );
    assert!(tree.at("shown/kept/.joy-portal/state").exists());
    assert_eq!(
        call(&explore, "files_undo", json!({"undo": went["undo"]})).unwrap()["back"],
        1
    );
    assert_eq!(fs::read(&song).unwrap(), b"la");
}

/// A link to a folder, made the way that needs no special right on each system.
fn link(at: &Path, to: &Path) {
    #[cfg(windows)]
    {
        let made = std::process::Command::new("cmd")
            .args(["/C", "mklink", "/J"])
            .arg(at)
            .arg(to)
            .output()
            .unwrap();
        assert!(made.status.success(), "{made:?}");
    }
    #[cfg(unix)]
    std::os::unix::fs::symlink(to, at).unwrap();
}

#[test]
fn a_link_is_never_binned_moved_or_renamed_in_place_of_what_it_points_at() {
    let tree = Tree::new("link");
    let inside = tree.write("shown/real/inside.txt", b"the original");
    link(&tree.at("shown/pointer"), &tree.at("shown/real"));
    let pointer = text(&tree.at("shown/pointer"));
    let sep = std::path::MAIN_SEPARATOR;
    let (explore, _, _) = explore(&tree, true);
    let no = "A link is left where it is";

    for asked in [pointer.clone(), format!("{pointer}{sep}")] {
        assert_eq!(
            call(&explore, "files_bin", json!({"items": [asked]})).unwrap_err(),
            no
        );
        assert_eq!(
            call(&explore, "files_bin_ask", json!({"items": [asked]})).unwrap_err(),
            no
        );
        assert_eq!(
            call(
                &explore,
                "files_rename",
                json!({"path": asked, "name": "other"})
            )
            .unwrap_err(),
            no
        );
        let sub = text(&tree.at("shown/sub"));
        assert_eq!(
            call(
                &explore,
                "files_put",
                json!({"from": [asked], "to": sub, "how": "move"})
            )
            .unwrap_err(),
            no
        );
        assert_eq!(
            call(
                &explore,
                "files_put",
                json!({"from": [asked], "to": sub, "how": "copy"})
            )
            .unwrap_err(),
            no
        );
        let ticket = explore.ticket(vec![PathBuf::from(&asked)]);
        assert_eq!(
            call(&explore, "files_put", json!({"ticket": ticket, "to": sub})).unwrap_err(),
            no
        );
    }
    // The original, the link and the bin are as they were.
    assert_eq!(fs::read(&inside).unwrap(), b"the original");
    assert!(fs::symlink_metadata(tree.at("shown/pointer")).is_ok());
    assert_eq!(tree.in_bin(), 0);
    assert_eq!(fs::read_dir(tree.at("shown/sub")).unwrap().count(), 0);
    // The folder itself, asked for by its own name, goes and comes back as ever.
    let went = call(
        &explore,
        "files_bin",
        json!({"items": [text(&tree.at("shown/real"))]}),
    )
    .unwrap();
    assert_eq!(went["count"], 1, "{went}");
    assert_eq!(
        call(&explore, "files_undo", json!({"undo": went["undo"]})).unwrap()["back"],
        1
    );
    assert_eq!(fs::read(&inside).unwrap(), b"the original");
    // Take the link away again before the tree is removed, so that removing never follows it.
    let _ = fs::remove_dir(tree.at("shown/pointer"));
    let _ = fs::remove_file(tree.at("shown/pointer"));
}
