//! Opening a file with the system's own program, and handing files to
//! another program by dragging them out. The shell is made up: it only
//! writes down what it was asked, so no test ever opens a window or moves a
//! pointer. What runs is never opened, and dragging out changes nothing.

use joyportal_explore::Explore;
use joyportal_explore::disk::{Disk, RealDisk};
use joyportal_explore::hands::{RealHands, Shell};
use joyportal_explore::places::Place;
use joyportal_explore::put;
use serde_json::{Value, json};
use std::fs;
use std::io;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};

struct Tree(PathBuf);

impl Tree {
    fn new(tag: &str) -> Self {
        let top = std::env::temp_dir().join(format!("joyportal-open-{tag}-{}", std::process::id()));
        let _ = fs::remove_dir_all(&top);
        for dir in ["shown/sub", "outside", "own"] {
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

    /// Every file and folder under the tree with its length and time, to see that nothing changed.
    fn all(&self) -> Vec<(PathBuf, u64, std::time::SystemTime)> {
        fn walk(dir: &Path, out: &mut Vec<(PathBuf, u64, std::time::SystemTime)>) {
            for e in fs::read_dir(dir).unwrap().map(Result::unwrap) {
                let meta = fs::symlink_metadata(e.path()).unwrap();
                out.push((e.path(), meta.len(), meta.modified().unwrap()));
                if meta.is_dir() && !e.path().ends_with("own") {
                    walk(&e.path(), out);
                }
            }
        }
        let mut out = Vec::new();
        walk(&self.0, &mut out);
        out.sort();
        out
    }
}

impl Drop for Tree {
    fn drop(&mut self) {
        // A link first, by itself, so that removing the rest never meets one.
        let _ = fs::remove_dir(self.at("shown/pointer"));
        let _ = fs::remove_file(self.at("shown/pointer"));
        let _ = fs::remove_dir_all(&self.0);
    }
}

fn text(path: &Path) -> String {
    path.to_string_lossy().into_owned()
}

/// A shell that opens nothing: it writes down what it was asked to open.
#[derive(Default)]
struct Shown {
    opens: bool,
    opened: Mutex<Vec<PathBuf>>,
    /// Names the system itself would call a program, whatever their ending.
    system_says_runs: Vec<&'static str>,
    /// No program is set up for these.
    no_program: Vec<&'static str>,
}

impl Shell for Shown {
    fn bin(&self, _: &Path) -> io::Result<Option<String>> {
        Err(io::ErrorKind::Unsupported.into())
    }

    fn shortcut(&self, _: &Path, _: &Path) -> io::Result<PathBuf> {
        Err(io::ErrorKind::Unsupported.into())
    }

    fn opens(&self) -> bool {
        self.opens
    }

    fn open(&self, path: &Path) -> io::Result<()> {
        let name = path.file_name().unwrap().to_string_lossy();
        if self.no_program.contains(&&*name) {
            return Err(io::ErrorKind::NotFound.into());
        }
        self.opened.lock().unwrap().push(path.to_path_buf());
        Ok(())
    }

    fn runs(&self, path: &Path) -> bool {
        let name = path.file_name().unwrap().to_string_lossy();
        self.system_says_runs.contains(&&*name)
    }
}

fn explore(tree: &Tree, shell: Option<Arc<Shown>>) -> Explore {
    let place = Place {
        id: "shown".into(),
        name: "Shown".into(),
        path: tree.at("shown"),
    };
    let shell = shell.map(|s| s as Arc<dyn Shell>);
    Explore::new(Arc::new(RealDisk), "pc", vec![place]).writes(
        tree.at("own"),
        Arc::new(RealHands),
        shell,
    )
}

fn call(explore: &Explore, cmd: &str, args: Value) -> Result<Value, String> {
    explore.command(cmd, &args).expect("a call of the explorer")
}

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

const RUNS: &str = "That is a program or a script. The explorer does not run things; open it from Windows if you mean to";

#[test]
fn a_file_of_his_is_opened_by_the_system_and_nothing_about_it_changes() {
    let tree = Tree::new("open");
    let letter = tree.write("shown/letter.txt", b"dear");
    let film = tree.write("shown/sub/a film.mp4", b"frames");
    let shell = Arc::new(Shown {
        opens: true,
        ..Shown::default()
    });
    let explore = explore(&tree, Some(shell.clone()));
    assert!(
        call(&explore, "files_home", json!({})).unwrap()["can"]
            .as_array()
            .unwrap()
            .contains(&json!("open"))
    );
    let before = tree.all();

    assert_eq!(
        call(&explore, "files_open", json!({"path": letter})).unwrap(),
        json!({"ok": true})
    );
    assert_eq!(
        call(&explore, "files_open", json!({"path": film})).unwrap(),
        json!({"ok": true})
    );
    assert_eq!(
        *shell.opened.lock().unwrap(),
        [PathBuf::from(&letter), PathBuf::from(&film)]
    );
    assert_eq!(tree.all(), before, "opening changed something");
}

#[test]
fn what_runs_is_never_opened() {
    let tree = Tree::new("runs");
    let shell = Arc::new(Shown {
        opens: true,
        system_says_runs: vec!["looks harmless.xyz"],
        ..Shown::default()
    });
    let explore = explore(&tree, Some(shell.clone()));
    let names = [
        "setup.exe",
        "SETUP.EXE",
        "holiday.jpg.exe",
        "run.bat",
        "run.cmd",
        "tool.ps1",
        "macro.vbs",
        "page.js",
        "job.wsf",
        "install.msi",
        "saver.scr",
        "shortcut.lnk",
        "site.url",
        "keys.reg",
        "app.hta",
        "thing.jar",
        "old.com",
        "panel.cpl",
        "pack.msix",
        "script.py",
        "lib.dll",
        "help.chm",
        // Nothing in its name says so, but the system does.
        "looks harmless.xyz",
    ];
    for name in names {
        let path = tree.write(&format!("shown/{name}"), b"MZ");
        assert_eq!(
            call(&explore, "files_open", json!({"path": path})).unwrap_err(),
            RUNS,
            "{name}"
        );
    }
    assert!(
        shell.opened.lock().unwrap().is_empty(),
        "something that runs was opened"
    );

    // The ending is found however it is dressed up.
    for name in [
        "a.exe.",
        "a.exe ",
        "a.exe . .",
        "A.BaT",
        ".exe",
        "a.txt.LNK",
        "a.exe:Zone.Identifier",
    ] {
        assert!(
            put::runs(name),
            "{name:?} was not taken for something that runs"
        );
    }
    for name in [
        "a.txt",
        "exe",
        "a.exe.txt",
        "notes about setup.exe.md",
        "a.",
        "",
        "film.mp4",
        "a.txt:b.exe",
    ] {
        assert!(
            !put::runs(name),
            "{name:?} was taken for something that runs"
        );
    }
}

#[test]
fn only_a_file_of_his_and_only_where_the_shell_opens() {
    let tree = Tree::new("limits");
    let letter = tree.write("shown/letter.txt", b"dear");
    let odd = tree.write("shown/odd.qqq", b"?");
    let secret = tree.write("outside/secret.txt", b"not his");
    tree.write("shown/.joy-portal/state", b"ours");
    tree.write("shown/real/in.txt", b"x");
    link(&tree.at("shown/pointer"), &tree.at("shown/real"));
    let shell = Arc::new(Shown {
        opens: true,
        no_program: vec!["odd.qqq"],
        ..Shown::default()
    });
    let explore_ = explore(&tree, Some(shell.clone()));
    let no = "That is not in a folder the explorer may show";

    assert_eq!(
        call(&explore_, "files_open", json!({"path": secret})).unwrap_err(),
        no
    );
    assert_eq!(
        call(
            &explore_,
            "files_open",
            json!({"path": text(&tree.at("shown/.joy-portal/state"))})
        )
        .unwrap_err(),
        no
    );
    assert_eq!(
        call(&explore_, "files_open", json!({"path": ""})).unwrap_err(),
        no
    );
    assert_eq!(
        call(
            &explore_,
            "files_open",
            json!({"path": text(&tree.at("shown/sub"))})
        )
        .unwrap_err(),
        "That is a folder"
    );
    assert_eq!(
        call(
            &explore_,
            "files_open",
            json!({"path": text(&tree.at("shown/pointer"))})
        )
        .unwrap_err(),
        "A link is left where it is"
    );
    assert_eq!(
        call(
            &explore_,
            "files_open",
            json!({"path": text(&tree.at("shown/gone.txt"))})
        )
        .unwrap_err(),
        "That is no longer there"
    );
    assert_eq!(
        call(&explore_, "files_open", json!({"path": odd})).unwrap_err(),
        "No program is set up to open that"
    );
    assert!(shell.opened.lock().unwrap().is_empty());

    // A shell that does not open, and no shell at all: not offered, and refused.
    for shell in [Some(Arc::new(Shown::default())), None] {
        let explore = explore(&tree, shell);
        assert!(
            !call(&explore, "files_home", json!({})).unwrap()["can"]
                .as_array()
                .unwrap()
                .contains(&json!("open"))
        );
        assert_eq!(
            call(&explore, "files_open", json!({"path": letter})).unwrap_err(),
            "Files cannot be opened from here yet"
        );
    }
}

#[test]
fn dragging_out_hands_over_real_paths_as_copies_and_changes_nothing() {
    let tree = Tree::new("drag");
    let letter = tree.write("shown/letter.txt", b"dear");
    let film = tree.write("shown/sub/a film.mp4", b"frames");
    tree.write("shown/album/x.jpg", b"picture");
    let album = text(&tree.at("shown/album"));
    let explore = explore(&tree, Some(Arc::new(Shown::default())));
    assert!(
        call(&explore, "files_home", json!({})).unwrap()["can"]
            .as_array()
            .unwrap()
            .contains(&json!("drag"))
    );
    let before = tree.all();

    // Files and folders together; one named twice goes once; a path that stands still is the real one.
    let sep = std::path::MAIN_SEPARATOR;
    let still = format!("{}{sep}.{sep}letter.txt", text(&tree.at("shown")));
    let out = call(
        &explore,
        "files_drag",
        json!({"items": [letter, {"path": film}, album, still]}),
    )
    .unwrap();
    assert_eq!(
        out,
        json!({"paths": [letter, film, album], "effect": "copy"})
    );
    assert_eq!(tree.all(), before, "dragging out changed something");
}

#[test]
fn nothing_is_dragged_out_that_may_not_go() {
    let tree = Tree::new("nodrag");
    let letter = tree.write("shown/letter.txt", b"dear");
    let secret = tree.write("outside/secret.txt", b"not his");
    let song = tree.write("shown/kept/songs/song.mp3", b"la");
    tree.write("shown/kept/.joy-portal/state", b"ours");
    tree.write("shown/holder/in/kept too/.joycreator/state", b"ours");
    tree.write("shown/real/in.txt", b"x");
    link(&tree.at("shown/pointer"), &tree.at("shown/real"));
    let explore_ = explore(&tree, Some(Arc::new(Shown::default())));
    let no = "That is not in a folder the explorer may show";
    let kept =
        "A folder that is kept the same on his devices, or holds one, cannot be dragged out yet";

    let refused = [
        (json!([secret]), no),
        // One that may not go among others: nothing at all is handed over.
        (json!([letter, secret]), no),
        (json!([text(&tree.at("shown/kept/.joy-portal"))]), no),
        (json!([text(&tree.at("shown/kept/.joy-portal/state"))]), no),
        (
            json!([text(&tree.at("shown"))]),
            "A whole place cannot be dragged out",
        ),
        (
            json!([letter, text(&tree.at("shown/pointer"))]),
            "A link is left where it is",
        ),
        (json!([text(&tree.at("shown/kept"))]), kept),
        (json!([letter, text(&tree.at("shown/holder"))]), kept),
        (
            json!([text(&tree.at("shown/gone.txt"))]),
            "That is no longer there",
        ),
        (json!([]), "Nothing was given to drag"),
    ];
    for (items, why) in refused {
        assert_eq!(
            call(&explore_, "files_drag", json!({"items": items})).unwrap_err(),
            why,
            "{items}"
        );
    }
    // What lies in a kept folder is his to hand over; the folder's inner workings never come along.
    let out = call(
        &explore_,
        "files_drag",
        json!({"items": [song, text(&tree.at("shown/kept/songs"))]}),
    )
    .unwrap();
    assert_eq!(
        out["paths"],
        json!([song, text(&tree.at("shown/kept/songs"))])
    );
    // Without the engine being allowed to change anything, nothing is handed out either.
    let place = Place {
        id: "shown".into(),
        name: "Shown".into(),
        path: tree.at("shown"),
    };
    let bare = Explore::new(Arc::new(RealDisk), "pc", vec![place]);
    assert_eq!(
        call(&bare, "files_drag", json!({"items": [letter]})).unwrap_err(),
        "Nothing can be changed here yet"
    );
}
