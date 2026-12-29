//! Lists on the real disk, in a folder this test makes and removes itself:
//! reading changes nothing, links lead nowhere, hidden things stay hidden.

use joyportal_explore::disk::RealDisk;
use joyportal_explore::list::{self, Ask};
use joyportal_explore::places::{Place, Places};
use std::collections::BTreeSet;
use std::fs;
use std::path::{Path, PathBuf};
use std::time::SystemTime;

/// A made-up tree in the system's folder for temporary files: `shown/` beside `secret/`.
struct Tree(PathBuf);

impl Tree {
    fn new(tag: &str) -> Self {
        let top =
            std::env::temp_dir().join(format!("joyportal-explore-{tag}-{}", std::process::id()));
        let _ = fs::remove_dir_all(&top);
        fs::create_dir_all(top.join("shown").join("sub")).unwrap();
        fs::create_dir_all(top.join("secret")).unwrap();
        fs::write(top.join("secret").join("no.txt"), "no").unwrap();
        Tree(top)
    }

    fn shown(&self) -> PathBuf {
        self.0.join("shown")
    }

    fn places(&self) -> Places {
        Places::new(
            &RealDisk,
            vec![Place {
                id: "shown".into(),
                name: "Shown".into(),
                path: self.shown(),
            }],
        )
    }
}

impl Drop for Tree {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.0);
    }
}

fn text(path: &Path) -> String {
    path.to_string_lossy().into_owned()
}

/// Everything under `dir`: name, size, time of change and contents.
fn state(dir: &Path) -> Vec<(PathBuf, u64, SystemTime, Vec<u8>)> {
    let mut out = Vec::new();
    let mut waiting = vec![dir.to_path_buf()];
    while let Some(d) = waiting.pop() {
        for item in fs::read_dir(&d).unwrap() {
            let item = item.unwrap();
            // Asked of the file itself: what a folder tells of its files' times can lag behind on Windows.
            let meta = fs::metadata(item.path()).unwrap();
            if meta.is_dir() {
                waiting.push(item.path());
                out.push((item.path(), 0, meta.modified().unwrap(), Vec::new()));
            } else {
                out.push((
                    item.path(),
                    meta.len(),
                    meta.modified().unwrap(),
                    fs::read(item.path()).unwrap(),
                ));
            }
        }
    }
    out.sort();
    out
}

#[test]
fn reading_changes_nothing_and_adds_nothing() {
    let tree = Tree::new("reads");
    let shown = tree.shown();
    let names = [
        "日本語.png",
        "emoji 🎨.txt",
        "two  spaces.md",
        "UPPER.MP4",
        "no ending",
        "clip.ts",
        "set.ase",
        "a.key",
        "x.sprite.json",
    ];
    for (i, name) in names.iter().enumerate() {
        fs::write(shown.join(name), vec![b'a' + i as u8; i * 100]).unwrap();
    }
    for i in 0..3_000 {
        fs::write(shown.join("sub").join(format!("{i}.txt")), b"x").unwrap();
    }
    let before = state(&tree.0);
    let places = tree.places();

    let page = list::folder(&RealDisk, &places, &text(&shown), &Ask::default()).unwrap();
    assert_eq!(
        page.items
            .iter()
            .map(|i| i.name.as_str())
            .collect::<BTreeSet<_>>(),
        names.iter().copied().collect::<BTreeSet<_>>()
    );
    assert_eq!(
        page.folders
            .iter()
            .map(|i| i.name.as_str())
            .collect::<Vec<_>>(),
        ["sub"]
    );
    assert_eq!(page.left_out, 0);
    let size = |name: &str| page.items.iter().find(|i| i.name == name).unwrap().size;
    assert_eq!((size("日本語.png"), size("UPPER.MP4")), (0, 300));

    // Every page of the large folder, the newest of all, the first page, the counts, with and without filters.
    let mut after = None;
    let mut n = 0;
    loop {
        let page = list::folder(
            &RealDisk,
            &places,
            &text(&shown.join("sub")),
            &Ask {
                after,
                count: 400,
                ..Ask::default()
            },
        )
        .unwrap();
        n += page.items.len();
        if !page.more {
            break;
        }
        after = page.mark;
    }
    assert_eq!(n, 3_000);
    for kinds in [
        vec![],
        vec![
            "video".to_string(),
            "code".into(),
            "palette".into(),
            "key".into(),
        ],
    ] {
        let ask = Ask {
            kinds,
            text: "".into(),
            ..Ask::default()
        };
        list::newest(&RealDisk, &places, &ask).unwrap();
        list::home(&RealDisk, &places, &ask).unwrap();
        list::folder(&RealDisk, &places, &text(&shown), &ask).unwrap();
    }
    list::kinds_count(&RealDisk, &places);

    let after = state(&tree.0);
    assert_eq!(
        after.len(),
        before.len(),
        "reading added or removed something"
    );
    for (was, is) in before.iter().zip(&after) {
        assert!(
            was == is,
            "reading changed {:?}: {:?} then, {:?} now",
            was.0,
            (was.1, was.2),
            (is.1, is.2)
        );
    }
}

#[test]
fn nothing_outside_the_place_is_reached() {
    let tree = Tree::new("outside");
    let places = tree.places();
    let shown = tree.shown();
    fs::write(shown.join("in.txt"), "in").unwrap();
    let sep = std::path::MAIN_SEPARATOR;
    for path in [
        text(&tree.0.join("secret")),
        text(&tree.0),
        format!("{}{sep}..{sep}secret", text(&shown)),
        format!("{}{sep}sub{sep}..{sep}..{sep}secret", text(&shown)),
        format!("{}{sep}not there", text(&shown)),
        "shown".to_string(),
        String::new(),
    ] {
        assert!(
            list::folder(&RealDisk, &places, &path, &Ask::default()).is_err(),
            "{path}"
        );
    }
    // Written in other capitals, or with a dot on the way, it is still the same folder inside.
    assert!(
        list::folder(
            &RealDisk,
            &places,
            &format!("{}{sep}.{sep}sub", text(&shown)),
            &Ask::default()
        )
        .is_ok()
    );
    #[cfg(windows)]
    {
        let upper = text(&shown).to_uppercase();
        let page = list::folder(&RealDisk, &places, &upper, &Ask::default()).unwrap();
        assert_eq!(
            page.items[0].path,
            places.all()[0].path.join("in.txt"),
            "the answer names the real path"
        );
    }
}

#[cfg(windows)]
#[test]
fn a_junction_that_leads_out_is_neither_shown_nor_entered() {
    let tree = Tree::new("junction");
    let shown = tree.shown();
    let made = std::process::Command::new("cmd")
        .args(["/C", "mklink", "/J"])
        .arg(shown.join("out"))
        .arg(tree.0.join("secret"))
        .output()
        .unwrap()
        .status
        .success();
    assert!(made, "the test could not make its junction");
    // One that leads back inside is passed by as well: a walk must never go in circles.
    let _ = std::process::Command::new("cmd")
        .args(["/C", "mklink", "/J"])
        .arg(shown.join("loop"))
        .arg(&shown)
        .output();
    fs::write(shown.join("in.txt"), "in").unwrap();
    let places = tree.places();

    let page = list::folder(&RealDisk, &places, &text(&shown), &Ask::default()).unwrap();
    assert_eq!(
        page.folders
            .iter()
            .map(|f| f.name.as_str())
            .collect::<Vec<_>>(),
        ["sub"]
    );
    let newest = list::newest(&RealDisk, &places, &Ask::default()).unwrap();
    assert_eq!(
        newest
            .items
            .iter()
            .map(|f| f.name.as_str())
            .collect::<Vec<_>>(),
        ["in.txt"]
    );
    assert!(
        list::folder(
            &RealDisk,
            &places,
            &text(&shown.join("out")),
            &Ask::default()
        )
        .is_err()
    );

    // Windows removes a junction as a folder; what it led to stays.
    fs::remove_dir(shown.join("out")).unwrap();
    let _ = fs::remove_dir(shown.join("loop"));
    assert!(tree.0.join("secret").join("no.txt").exists());
}

#[cfg(windows)]
#[test]
fn what_windows_marks_hidden_or_its_own_is_left_out() {
    let tree = Tree::new("hidden");
    let shown = tree.shown();
    for name in ["seen.txt", "hidden.txt", "system.txt"] {
        fs::write(shown.join(name), "x").unwrap();
    }
    fs::create_dir(shown.join("hidden folder")).unwrap();
    fs::write(shown.join("hidden folder").join("inside.txt"), "x").unwrap();
    let mark = |flag: &str, name: &str| {
        assert!(
            std::process::Command::new("attrib")
                .arg(flag)
                .arg(shown.join(name))
                .output()
                .unwrap()
                .status
                .success()
        );
    };
    mark("+h", "hidden.txt");
    mark("+s", "system.txt");
    mark("+h", "hidden folder");
    let places = tree.places();
    let page = list::folder(&RealDisk, &places, &text(&shown), &Ask::default()).unwrap();
    assert_eq!(
        page.items
            .iter()
            .map(|f| f.name.as_str())
            .collect::<Vec<_>>(),
        ["seen.txt"]
    );
    assert_eq!(
        page.folders
            .iter()
            .map(|f| f.name.as_str())
            .collect::<Vec<_>>(),
        ["sub"]
    );
    let newest = list::newest(&RealDisk, &places, &Ask::default()).unwrap();
    assert_eq!(newest.total, 1);
    // So that the tree can be removed again.
    mark("-h", "hidden.txt");
    mark("-s", "system.txt");
    mark("-h", "hidden folder");
}
