//! The remembered index: it answers as the walk does, corrects itself by
//! telling what changed, and comes back after a restart.

use joyportal_explore::disk::{PretendDisk, Seen};
use joyportal_explore::index::Index;
use joyportal_explore::list::{self, Ask};
use joyportal_explore::places::{Place, Places};
use joyportal_explore::{Explore, Tell};
use serde_json::{Value, json};
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};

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

fn place(id: &str, rest: &str) -> Place {
    Place {
        id: id.into(),
        name: id.into(),
        path: at(rest),
    }
}

/// A disk with films, pictures and odd things in several places, one inside another.
fn busy_disk() -> PretendDisk {
    let disk = PretendDisk::new();
    for i in 0..400 {
        disk.file(
            at(&format!("joy/project {}", i % 7)),
            &format!("a{i}.png"),
            1,
            i64::from(i / 3),
        );
        disk.file(
            at(&format!("joy/kept/deep/{}", i % 3)),
            &format!("b{i}.mp4"),
            2,
            1_000 + i64::from(i / 2),
        );
        disk.file(at("picked"), &format!("c{i}.MP4"), 3, 2_000 + i64::from(i));
    }
    disk.file(at("picked"), "clip.ts", 4, 5_000);
    disk.begins(at("picked").join("clip.ts"), b"G@\0\x10");
    disk.file(at("picked"), "app.ts", 4, 5_001);
    disk.begins(at("picked").join("app.ts"), b"export {}");
    disk.file(at("picked/.hidden"), "no.png", 1, 9_000);
    disk.put(
        at("picked"),
        Seen {
            name: "far.ts".into(),
            dir: false,
            size: 9,
            at: 5_002,
            hidden: false,
            link: false,
            away: true,
        },
    );
    disk
}

fn busy_places(disk: &PretendDisk) -> Places {
    Places::new(
        disk,
        vec![
            place("joy", "joy"),
            place("kept", "joy/kept"),
            place("picked", "picked"),
        ],
    )
}

#[test]
fn the_index_answers_exactly_as_the_walk_does() {
    let disk = busy_disk();
    let places = busy_places(&disk);
    let index = Index::build(&disk, &places, None, 77);
    assert_eq!((index.len(), index.as_of, index.cut), (1_203, 77, false));
    let asks = [
        Ask::default(),
        Ask {
            count: 7,
            ..Ask::default()
        },
        Ask {
            kinds: vec!["video".into()],
            count: 50,
            ..Ask::default()
        },
        Ask {
            kinds: vec!["code".into(), "picture".into()],
            count: 33,
            ..Ask::default()
        },
        Ask {
            text: "B1 mp4".into(),
            count: 9,
            ..Ask::default()
        },
        Ask {
            kinds: vec!["video".into()],
            text: "c3".into(),
            ..Ask::default()
        },
        Ask {
            text: "nothing like it".into(),
            ..Ask::default()
        },
    ];
    for ask in asks {
        // Page by page, to the end, both give the same.
        let mut after = None;
        let mut pages = 0;
        loop {
            let ask = Ask {
                after: after.clone(),
                ..ask.clone()
            };
            let walked = list::newest(&disk, &places, &ask).unwrap();
            let kept = index.newest(&ask).unwrap();
            assert_eq!(kept, walked, "{ask:?}");
            pages += 1;
            if !walked.more {
                break;
            }
            after = walked.mark;
        }
        assert!(pages >= 1);
        let (walked_shelves, walked_page) = list::home(&disk, &places, &ask).unwrap();
        let (kept_shelves, kept_page) = index.home(&places, &ask).unwrap();
        assert_eq!(kept_shelves, walked_shelves);
        assert_eq!(kept_page, walked_page);
    }
    assert_eq!(index.kinds_count().iter().map(|c| c.1).sum::<u64>(), 1_203);
    // The one file whose name does not say it was looked into once, the one in the cloud never.
    let opened = disk.opened();
    assert!(opened.contains(&at("picked").join("app.ts")));
    assert!(!opened.contains(&at("picked").join("far.ts")));
    assert!(
        index
            .newest(&Ask {
                kinds: vec!["no-such-kind".into()],
                ..Ask::default()
            })
            .is_err()
    );
    assert!(
        index
            .newest(&Ask {
                after: Some("x".into()),
                ..Ask::default()
            })
            .is_err()
    );
}

#[test]
fn a_hundred_thousand_files_answer_from_the_index_without_the_disk() {
    let disk = PretendDisk::new();
    for i in 0..100_000u32 {
        let kind = if i % 10 == 0 { "mp4" } else { "png" };
        disk.file(
            at(&format!("big/{}", i % 50)),
            &format!("file {i:06}.{kind}"),
            1,
            i64::from(i % 9_973),
        );
    }
    let places = Places::new(&disk, vec![place("big", "big")]);
    let index = Index::build(&disk, &places, None, 1);
    assert_eq!(index.len(), 100_000);
    // Every page of the films, with no disk at all behind it.
    let started = std::time::Instant::now();
    let mut seen = std::collections::BTreeSet::new();
    let mut after = None;
    let mut last = i64::MAX;
    loop {
        let page = index
            .newest(&Ask {
                after,
                count: 500,
                kinds: vec!["video".into()],
                ..Ask::default()
            })
            .unwrap();
        assert_eq!(page.total, 10_000);
        for item in &page.items {
            assert!(item.at <= last);
            last = item.at;
            assert!(seen.insert(item.path.clone()));
        }
        if !page.more {
            break;
        }
        after = page.mark;
    }
    assert_eq!(seen.len(), 10_000);
    // Twenty pages out of a hundred thousand files: far under a second each, even unoptimised.
    assert!(started.elapsed().as_secs() < 20, "{:?}", started.elapsed());
}

#[test]
fn it_is_the_same_after_being_written_and_read_and_a_damaged_file_is_not_used() {
    let disk = busy_disk();
    disk.file(at("picked"), "odd \"name\"\t\n日本語 🎨.png", 1, 3);
    let places = busy_places(&disk);
    let index = Index::build(&disk, &places, None, 123);
    let mut bytes = Vec::new();
    index.save(&mut bytes).unwrap();
    let back = Index::load(&mut bytes.as_slice()).unwrap();
    assert!(back.fits(&places));
    assert_eq!(
        (back.len(), back.as_of, back.cut),
        (index.len(), 123, false)
    );
    for ask in [
        Ask::default(),
        Ask {
            kinds: vec!["code".into()],
            ..Ask::default()
        },
        Ask {
            text: "日本語".into(),
            ..Ask::default()
        },
    ] {
        assert_eq!(back.newest(&ask).unwrap(), index.newest(&ask).unwrap());
        assert_eq!(
            back.home(&places, &ask).unwrap(),
            index.home(&places, &ask).unwrap()
        );
    }
    assert_eq!(back.changes(&index), (Vec::new(), Vec::new()));

    // Cut off anywhere, or not ours: not used, and nothing panics.
    for cut in [0, 1, 10, bytes.len() / 2, bytes.len() - 2] {
        assert!(Index::load(&mut &bytes[..cut]).is_none(), "cut at {cut}");
    }
    let whole = String::from_utf8(bytes).unwrap();
    let other_format = whole.replacen("\"format\":1", "\"format\":2", 1);
    assert!(Index::load(&mut other_format.as_bytes()).is_none());
    for junk in [
        "",
        "{}",
        "[]",
        "not json at all\n",
        "{\"format\":1}\n",
        "\u{feff}{\"format\":1,\"as_of\":1,\"cut\":false,\"left_out\":0,\"places\":[],\"files\":0}",
    ] {
        assert!(Index::load(&mut junk.as_bytes()).is_none(), "{junk}");
    }
    let wrong_dir = "{\"format\":1,\"as_of\":1,\"cut\":false,\"left_out\":0,\"places\":[],\"files\":1}\n[\"f\",7,\"a.png\",1,1,\"picture\",false]\n";
    assert!(Index::load(&mut wrong_dir.as_bytes()).is_none());
    // Made for other places: it does not fit, so it is not answered from.
    let fewer = Places::new(&disk, vec![place("joy", "joy")]);
    assert!(!back.fits(&fewer));
}

#[test]
fn what_changed_between_two_walks_is_told_as_added_and_gone() {
    let disk = busy_disk();
    let places = busy_places(&disk);
    let before = Index::build(&disk, &places, None, 1);
    let opened_before = disk.opened().len();

    disk.file(at("picked"), "new film.mp4", 10, 9_999);
    disk.file(at("picked"), "c7.MP4", 3_000, 2_007 + 50);
    disk.remove(at("picked"), "c8.MP4");
    disk.remove(at("joy/project 1"), "a1.png");
    let after = Index::build(&disk, &places, Some(&before), 2);
    let (added, gone) = after.changes(&before);
    let mut names: Vec<&str> = added.iter().map(|i| i.name.as_str()).collect();
    names.sort_unstable();
    assert_eq!(names, ["c7.MP4", "new film.mp4"]);
    assert_eq!(
        added.iter().find(|i| i.name == "c7.MP4").unwrap().size,
        3_000
    );
    let mut gone = gone;
    gone.sort();
    assert_eq!(
        gone,
        [
            at("joy/project 1").join("a1.png"),
            at("picked").join("c8.MP4")
        ]
    );
    assert_eq!(after.len(), before.len() - 1);
    // What is as it was is not looked into a second time.
    assert_eq!(disk.opened().len(), opened_before);
    // Nothing changed: nothing told.
    let same = Index::build(&disk, &places, Some(&after), 3);
    assert_eq!(same.changes(&after), (Vec::new(), Vec::new()));
}

/// A made-up folder for the index file, removed again when the test ends.
struct Kept(PathBuf);

impl Kept {
    fn new(tag: &str) -> Self {
        let dir = std::env::temp_dir().join(format!(
            "joyportal-explore-index-{tag}-{}",
            std::process::id()
        ));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        Kept(dir)
    }

    fn file(&self) -> PathBuf {
        self.0.join("files-index")
    }
}

impl Drop for Kept {
    fn drop(&mut self) {
        let _ = std::fs::remove_dir_all(&self.0);
    }
}

fn names(reply: &Value, key: &str) -> Vec<String> {
    reply[key]
        .as_array()
        .unwrap()
        .iter()
        .map(|i| i["name"].as_str().unwrap().to_string())
        .collect()
}

#[test]
fn the_explorer_answers_at_once_from_what_it_remembered_and_then_corrects_itself() {
    let kept = Kept::new("behind");
    let disk = Arc::new(PretendDisk::new());
    disk.file(at("joy"), "old film.mp4", 1, 10);
    disk.file(at("joy/sub"), "older film.mp4", 1, 5);
    let places = || vec![place("joy", "joy")];
    let told: Arc<Mutex<Vec<(String, Value)>>> = Arc::default();
    let tell: Tell = {
        let told = told.clone();
        Arc::new(move |name: &str, data: Value| told.lock().unwrap().push((name.to_string(), data)))
    };

    // First start: nothing remembered, so the first answer walks, and the index is written.
    let first = Explore::new(disk.clone(), "this-device", places())
        .remember(kept.file())
        .listen(tell.clone())
        .behind(i64::MAX);
    let films = json!({"kinds": ["video"]});
    let reply = first.command("files_list", &films).unwrap().unwrap();
    assert_eq!(names(&reply, "items"), ["old film.mp4", "older film.mp4"]);
    assert!(reply["as_of"].as_i64().unwrap() > 0);
    assert!(kept.file().exists(), "the index was written");
    assert!(
        !kept.0.join("files-index.new").exists(),
        "and no half file is left beside it"
    );
    drop(first);

    // The disk changes while the program is not running.
    disk.file(at("joy"), "new film.mp4", 1, 20);
    disk.remove(at("joy/sub"), "older film.mp4");

    // Second start: the answer comes from what was remembered, at once, with its age.
    let second = Explore::new(disk.clone(), "this-device", places())
        .remember(kept.file())
        .listen(tell.clone())
        .behind(i64::MAX);
    let again = second.command("files_list", &films).unwrap().unwrap();
    assert_eq!(
        names(&again, "items"),
        ["old film.mp4", "older film.mp4"],
        "as it was remembered"
    );
    assert_eq!(again["as_of"], reply["as_of"]);
    let home = second.command("files_home", &json!({})).unwrap().unwrap();
    assert_eq!(home["folders"][0]["count"], 2);
    assert_eq!(home["as_of"], reply["as_of"]);
    assert!(told.lock().unwrap().is_empty());

    // Then it corrects itself, and tells only what changed.
    assert_eq!(second.refresh(), (1, 1));
    let events = told.lock().unwrap().clone();
    assert_eq!(events.len(), 1);
    assert_eq!(events[0].0, "files_recent");
    assert_eq!(names(&events[0].1, "added"), ["new film.mp4"]);
    assert_eq!(events[0].1["added"][0]["on"], json!(["this-device"]));
    assert_eq!(
        events[0].1["gone"],
        json!([text(&at("joy/sub").join("older film.mp4"))])
    );
    let now = second.command("files_list", &films).unwrap().unwrap();
    assert_eq!(names(&now, "items"), ["new film.mp4", "old film.mp4"]);
    assert!(now["as_of"].as_i64().unwrap() >= reply["as_of"].as_i64().unwrap());
    // Nothing changed: nothing is told again.
    assert_eq!(second.refresh(), (0, 0));
    assert_eq!(told.lock().unwrap().len(), 1);

    // A folder taken away: what was remembered of it is not answered from, and not kept for the next start.
    second.set_places(vec![place("other", "other")]);
    assert_eq!(
        names(
            &second.command("files_list", &json!({})).unwrap().unwrap(),
            "items"
        ),
        Vec::<String>::new()
    );
    drop(second);
    let third = Explore::new(disk.clone(), "this-device", places())
        .remember(kept.file())
        .behind(i64::MAX);
    assert_eq!(
        names(
            &third.command("files_list", &films).unwrap().unwrap(),
            "items"
        ),
        ["new film.mp4", "old film.mp4"]
    );
}

#[test]
fn an_old_index_is_made_anew_behind_the_answer() {
    let disk = Arc::new(PretendDisk::new());
    disk.file(at("joy"), "one.mp4", 1, 10);
    let told: Arc<Mutex<Vec<(String, Value)>>> = Arc::default();
    let tell: Tell = {
        let told = told.clone();
        Arc::new(move |name: &str, data: Value| told.lock().unwrap().push((name.to_string(), data)))
    };
    // Anything older than a moment is made anew behind the answer.
    let explore = Explore::new(disk.clone(), "this-device", vec![place("joy", "joy")])
        .listen(tell)
        .behind(-1);
    assert_eq!(
        names(
            &explore.command("files_list", &json!({})).unwrap().unwrap(),
            "items"
        ),
        ["one.mp4"]
    );
    disk.file(at("joy"), "two.mp4", 1, 20);
    std::thread::sleep(std::time::Duration::from_millis(5));
    // This answer is still the old one; the walk behind it brings the new file.
    let old = explore.command("files_list", &json!({})).unwrap().unwrap();
    assert_eq!(names(&old, "items"), ["one.mp4"]);
    let waited = std::time::Instant::now();
    while told.lock().unwrap().is_empty() && waited.elapsed().as_secs() < 30 {
        std::thread::sleep(std::time::Duration::from_millis(10));
    }
    let events = told.lock().unwrap().clone();
    assert_eq!(names(&events[0].1, "added"), ["two.mp4"]);
    while explore.walking() && waited.elapsed().as_secs() < 30 {
        std::thread::sleep(std::time::Duration::from_millis(10));
    }
    assert_eq!(
        names(
            &explore.command("files_list", &json!({})).unwrap().unwrap(),
            "items"
        )
        .len(),
        2
    );
}

#[test]
fn many_changes_at_once_tell_the_page_to_read_again() {
    let disk = Arc::new(PretendDisk::new());
    disk.file(at("joy"), "one.mp4", 1, 10);
    let told: Arc<Mutex<Vec<(String, Value)>>> = Arc::default();
    let tell: Tell = {
        let told = told.clone();
        Arc::new(move |name: &str, data: Value| told.lock().unwrap().push((name.to_string(), data)))
    };
    let explore = Explore::new(disk.clone(), "this-device", vec![place("joy", "joy")])
        .listen(tell)
        .behind(i64::MAX);
    explore.command("files_list", &json!({})).unwrap().unwrap();
    for i in 0..2_000 {
        disk.file(at("joy/unpacked"), &format!("{i}.png"), 1, i);
    }
    assert_eq!(explore.refresh(), (2_000, 0));
    let events = told.lock().unwrap().clone();
    assert_eq!(events.len(), 1);
    assert_eq!(events[0].1["again"], true);
    assert!(events[0].1.get("added").is_none());
}
