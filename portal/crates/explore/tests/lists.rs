//! Lists on a made-up disk: huge folders, odd names, what is never shown,
//! filters, and a folder that changes between pages.

use joyportal_explore::Explore;
use joyportal_explore::disk::{PretendDisk, Seen};
use joyportal_explore::list::{self, Ask, PAGE, Page, WALK_LIMIT};
use joyportal_explore::places::{Place, Places};
use serde_json::json;
use std::collections::BTreeSet;
use std::path::PathBuf;
use std::sync::Arc;

/// A full path on the made-up disk, in this system's way of writing one.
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

fn text(path: &std::path::Path) -> String {
    path.to_string_lossy().into_owned()
}

fn place(id: &str, rest: &str) -> Place {
    Place {
        id: id.into(),
        name: id.into(),
        path: at(rest),
    }
}

fn places(disk: &PretendDisk, all: &[(&str, &str)]) -> Places {
    Places::new(disk, all.iter().map(|(id, rest)| place(id, rest)).collect())
}

fn ask(after: Option<String>, count: usize) -> Ask {
    Ask {
        after,
        count,
        ..Ask::default()
    }
}

/// Every page of a folder, one after the other.
fn all_pages(
    disk: &PretendDisk,
    places: &Places,
    path: &str,
    count: usize,
    mut between: impl FnMut(usize),
) -> Vec<Page> {
    let mut pages = Vec::new();
    let mut after = None;
    loop {
        let page = list::folder(disk, places, path, &ask(after.clone(), count)).unwrap();
        after = page.mark.clone();
        let more = page.more;
        pages.push(page);
        if !more {
            return pages;
        }
        assert!(
            after.as_ref().is_some_and(|m| m.len() <= 64),
            "a mark is at most 64 bytes"
        );
        between(pages.len());
    }
}

#[test]
fn a_hundred_thousand_files_come_once_each_newest_first() {
    let disk = PretendDisk::new();
    // Many share a moment, as files copied together do.
    for i in 0..100_000u32 {
        disk.file(
            at("big"),
            &format!("file {i:06}.png"),
            u64::from(i),
            i64::from(i % 997) * 1000,
        );
    }
    let places = places(&disk, &[("big", "big")]);
    let pages = all_pages(&disk, &places, &text(&at("big")), PAGE, |_| {});
    assert_eq!(pages.len(), 200);
    let mut seen = BTreeSet::new();
    let mut last = i64::MAX;
    for page in &pages {
        assert_eq!(page.total, 100_000);
        assert!(page.items.len() <= PAGE);
        for item in &page.items {
            assert!(item.at <= last, "newest first");
            last = item.at;
            assert!(seen.insert(item.name.clone()), "{} came twice", item.name);
            assert_eq!(item.kind, "picture");
        }
    }
    assert_eq!(seen.len(), 100_000);
}

#[test]
fn a_folder_that_changes_between_pages_loses_and_doubles_nothing_that_stayed() {
    let disk = PretendDisk::new();
    for i in 0..2_000u32 {
        disk.file(at("busy"), &format!("stays {i}.txt"), 1, i64::from(i / 7));
        disk.file(at("busy"), &format!("goes {i}.txt"), 1, i64::from(i / 7));
    }
    let places = places(&disk, &[("busy", "busy")]);
    let pages = all_pages(&disk, &places, &text(&at("busy")), 100, |n| {
        // After each page some go, and new ones arrive, older and newer than what was shown.
        for i in 0..40 {
            disk.remove(at("busy"), &format!("goes {}.txt", (n * 40 + i) % 2_000));
        }
        disk.file(at("busy"), &format!("new {n}.txt"), 1, 1_000_000 + n as i64);
        disk.file(at("busy"), &format!("old {n}.txt"), 1, -5);
    });
    let mut stayed = BTreeSet::new();
    let mut all = BTreeSet::new();
    for item in pages.iter().flat_map(|p| &p.items) {
        assert!(all.insert(item.name.clone()), "{} came twice", item.name);
        if item.name.starts_with("stays") {
            stayed.insert(item.name.clone());
        }
    }
    assert_eq!(
        stayed.len(),
        2_000,
        "everything that stayed came exactly once"
    );
}

#[test]
fn odd_names_are_listed_as_they_are() {
    let disk = PretendDisk::new();
    let long = "x".repeat(250) + ".png";
    let names = [
        "日本語の名前.png",
        "Ελληνικά.txt",
        "عربى.md",
        "עברית.mp4",
        "हिन्दी.jpg",
        "emoji 🎨🖌️.png",
        "ZA\u{30a}LGO.txt",
        "a\u{301}.txt",
        "á.txt",
        " leading space.txt",
        "trailing space .txt",
        "two  spaces.txt",
        "dots...in...name.txt",
        "name.",
        "name..",
        "CON.txt",
        "nul",
        "a:b.txt",
        "a*b?.txt",
        "quote\"s.txt",
        "back\\slash.txt",
        "tab\there.txt",
        "new\nline.txt",
        "%41.txt",
        "&amp;.txt",
        "<script>.html",
        "'; DROP.sql",
        "UPPER.PNG",
        "upper.png",
        "no ending",
        long.as_str(),
    ];
    for (i, name) in names.iter().enumerate() {
        disk.file(at("odd"), name, 1, i as i64);
    }
    let places = places(&disk, &[("odd", "odd")]);
    let page = list::folder(&disk, &places, &text(&at("odd")), &Ask::default()).unwrap();
    let got: BTreeSet<&str> = page.items.iter().map(|i| i.name.as_str()).collect();
    assert_eq!(got, names.iter().copied().collect::<BTreeSet<_>>());
    assert_eq!(page.total, names.len() as u64);
    // Through the bridge they come back letter for letter.
    let explore = Explore::new(Arc::new(disk), "this-device", vec![place("odd", "odd")]);
    let reply = explore
        .command("files_list", &json!({"path": text(&at("odd"))}))
        .unwrap()
        .unwrap();
    let back: BTreeSet<String> = reply["items"]
        .as_array()
        .unwrap()
        .iter()
        .map(|i| i["name"].as_str().unwrap().to_string())
        .collect();
    assert_eq!(
        back,
        names.iter().map(|n| n.to_string()).collect::<BTreeSet<_>>()
    );
    let again: serde_json::Value = serde_json::from_str(&reply.to_string()).unwrap();
    assert_eq!(again, reply);
}

fn hidden(name: &str) -> Seen {
    Seen {
        name: name.into(),
        dir: false,
        size: 1,
        at: 9,
        hidden: true,
        link: false,
        away: false,
    }
}

fn link(name: &str, dir: bool) -> Seen {
    Seen {
        name: name.into(),
        dir,
        size: 0,
        at: 9,
        hidden: false,
        link: true,
        away: false,
    }
}

#[test]
fn what_is_hidden_linked_or_our_own_is_never_shown() {
    let disk = PretendDisk::new();
    disk.file(at("home/art"), "seen.png", 1, 5);
    disk.file(at("home/art/.joy-portal"), "state.db", 1, 50);
    disk.file(at("home/art/.JoyCreator/Trash"), "gone.png", 1, 60);
    disk.file(at("home/art/.cache"), "thumb.jpg", 1, 70);
    disk.file(at("home/art"), "desktop.ini", 1, 80);
    disk.file(at("home/art"), "Thumbs.db", 1, 80);
    disk.file(at("home/art"), ".nomedia", 0, 80);
    disk.put(at("home/art"), hidden("hidden.png"));
    disk.put(at("home/art"), link("shortcut.png", false));
    disk.put(at("home/art"), link("junction", true));
    disk.file(at("home/art/junction"), "elsewhere.png", 1, 90);
    disk.file(at("secret"), "no.png", 1, 99);
    let places = places(&disk, &[("art", "home/art")]);

    let page = list::folder(&disk, &places, &text(&at("home/art")), &Ask::default()).unwrap();
    assert_eq!(
        page.items
            .iter()
            .map(|i| i.name.as_str())
            .collect::<Vec<_>>(),
        ["seen.png"]
    );
    assert!(page.folders.is_empty(), "{:?}", page.folders);
    assert_eq!(page.total, 1, "not even counted");

    let newest = list::newest(&disk, &places, &Ask::default()).unwrap();
    assert_eq!(
        newest
            .items
            .iter()
            .map(|i| i.name.as_str())
            .collect::<Vec<_>>(),
        ["seen.png"]
    );
    assert_eq!(newest.total, 1);
    let (shelves, recent) = list::home(&disk, &places, &Ask::default()).unwrap();
    assert_eq!(
        (
            shelves[0].count,
            shelves[0].newest.len(),
            recent.items.len()
        ),
        (1, 1, 1)
    );
    let (counts, _) = list::kinds_count(&disk, &places);
    assert_eq!(counts, [("picture", 1)]);

    // Asked for by name, they are refused too, whatever the capitals.
    for path in [
        "home/art/.joy-portal",
        "home/art/.JOY-PORTAL",
        "home/art/.JoyCreator/Trash",
        "home/art/.cache",
        "secret",
        "home",
        "",
    ] {
        assert!(
            list::folder(&disk, &places, &text(&at(path)), &Ask::default()).is_err(),
            "{path}"
        );
    }
}

#[test]
fn a_path_never_leads_out_of_its_place() {
    let disk = PretendDisk::new();
    disk.file(at("home/art/sub"), "in.png", 1, 1);
    disk.file(at("secret"), "no.png", 1, 1);
    let places = places(&disk, &[("art", "home/art")]);
    let art = text(&at("home/art"));
    let sep = std::path::MAIN_SEPARATOR;
    for path in [
        format!("{art}{sep}..{sep}..{sep}secret"),
        format!("{art}{sep}sub{sep}..{sep}..{sep}..{sep}secret"),
        format!("{art}{sep}.."),
        "..".into(),
        "sub".into(),
        format!("sub{sep}in.png"),
        String::new(),
        text(&at("secret")),
        text(&at("home")),
        text(&at("home/artful")),
    ] {
        assert!(
            list::folder(&disk, &places, &path, &Ask::default()).is_err(),
            "{path}"
        );
    }
    // What is outside is refused in the same words whether it is there or not.
    let words =
        |rest: &str| list::folder(&disk, &places, &text(&at(rest)), &Ask::default()).unwrap_err();
    assert_eq!(words("secret"), words("secret that is not there"));
    assert_ne!(words("secret"), words("home/art/gone"));
    // A folder whose name only begins like the place is not inside it.
    disk.file(at("home/artful"), "no.png", 1, 1);
    assert!(list::folder(&disk, &places, &text(&at("home/artful")), &Ask::default()).is_err());
    assert!(list::folder(&disk, &places, &format!("{art}{sep}sub"), &Ask::default()).is_ok());
    assert!(
        list::folder(
            &disk,
            &places,
            &format!("{art}{sep}.{sep}sub"),
            &Ask::default()
        )
        .is_ok()
    );
}

#[test]
fn folders_come_first_by_name_with_the_first_page_only() {
    let disk = PretendDisk::new();
    for name in ["beta", "Alpha", "gamma", "alpha2", "Beta2"] {
        disk.folder(at("mix").join(name));
    }
    for i in 0..5 {
        disk.file(at("mix"), &format!("{i}.txt"), 1, i);
    }
    let places = places(&disk, &[("mix", "mix")]);
    let first = list::folder(&disk, &places, &text(&at("mix")), &ask(None, 2)).unwrap();
    assert_eq!(
        first
            .folders
            .iter()
            .map(|f| f.name.as_str())
            .collect::<Vec<_>>(),
        ["Alpha", "alpha2", "beta", "Beta2", "gamma"]
    );
    assert!(
        first
            .folders
            .iter()
            .all(|f| f.dir && f.kind == "folder" && f.size == 0)
    );
    assert_eq!(
        first
            .items
            .iter()
            .map(|f| f.name.as_str())
            .collect::<Vec<_>>(),
        ["4.txt", "3.txt"]
    );
    assert!(first.more);
    let second = list::folder(&disk, &places, &text(&at("mix")), &ask(first.mark, 2)).unwrap();
    assert!(second.folders.is_empty());
    assert_eq!(
        second
            .items
            .iter()
            .map(|f| f.name.as_str())
            .collect::<Vec<_>>(),
        ["2.txt", "1.txt"]
    );
}

#[test]
fn kinds_and_words_filter_and_three_endings_are_looked_into() {
    let disk = PretendDisk::new();
    let dir = at("work");
    for (i, name) in [
        "Holiday film.MP4",
        "holiday notes.md",
        "Hero.sprite.json",
        "hero.json",
        "clip.ts",
        "app.ts",
        "set.ase",
        "hero.ase",
    ]
    .iter()
    .enumerate()
    {
        disk.file(&dir, name, 1, i as i64);
    }
    disk.begins(dir.join("clip.ts"), b"G@\0\x10");
    disk.begins(dir.join("app.ts"), b"export {}");
    disk.begins(dir.join("set.ase"), b"ASEF\0\x01");
    disk.begins(dir.join("hero.ase"), b"\xe0\xa5\0\0");
    let places = places(&disk, &[("work", "work")]);
    let names = |kinds: &[&str], words: &str| {
        let ask = Ask {
            kinds: kinds.iter().map(|k| k.to_string()).collect(),
            text: words.into(),
            ..Ask::default()
        };
        let page = list::folder(&disk, &places, &text(&dir), &ask).unwrap();
        assert_eq!(page.total as usize, page.items.len());
        page.items
            .iter()
            .map(|i| format!("{}={}", i.name, i.kind))
            .collect::<Vec<_>>()
    };
    assert_eq!(
        names(&["video"], ""),
        ["clip.ts=video", "Holiday film.MP4=video"]
    );
    assert_eq!(names(&["code"], ""), ["app.ts=code", "hero.json=code"]);
    assert_eq!(names(&["palette"], ""), ["set.ase=palette"]);
    assert_eq!(
        names(&["sprites"], ""),
        ["hero.ase=sprites", "Hero.sprite.json=sprites"]
    );
    assert_eq!(
        names(&["sprites", "code"], "HERO"),
        [
            "hero.ase=sprites",
            "hero.json=code",
            "Hero.sprite.json=sprites"
        ]
    );
    assert_eq!(names(&[], "holiday  FILM"), ["Holiday film.MP4=video"]);
    assert_eq!(names(&[], "nothing like it"), Vec::<String>::new());
    // Without a filter the three endings are looked into as well, for what is shown.
    assert!(names(&[], "").contains(&"app.ts=code".to_string()));
    let bad = Ask {
        kinds: vec!["no-such-kind".into()],
        ..Ask::default()
    };
    assert!(list::folder(&disk, &places, &text(&dir), &bad).is_err());
}

#[test]
fn the_newest_out_of_all_places_come_in_pages_and_a_place_inside_another_counts_once() {
    let disk = PretendDisk::new();
    for i in 0..300 {
        disk.file(
            at(&format!("joy/project {}", i % 7)),
            &format!("a{i}.png"),
            1,
            i,
        );
        disk.file(
            at(&format!("joy/kept/deep/{}", i % 3)),
            &format!("b{i}.mp4"),
            1,
            1_000 + i,
        );
        disk.file(at("picked"), &format!("c{i}.mp4"), 1, 2_000 + i);
    }
    let places = places(
        &disk,
        &[
            ("joy", "joy"),
            ("kept", "joy/kept"),
            ("picked", "picked"),
            ("again", "picked"),
            ("gone", "not there"),
        ],
    );
    assert_eq!(
        places.all().len(),
        4,
        "a place that is not there is left out"
    );
    let mut seen = BTreeSet::new();
    let mut after = None;
    let mut last = i64::MAX;
    loop {
        let page = list::newest(&disk, &places, &ask(after, 64)).unwrap();
        assert_eq!(page.total, 900);
        assert!(!page.cut);
        for item in &page.items {
            assert!(item.at <= last);
            last = item.at;
            assert!(seen.insert(item.path.clone()), "{:?} came twice", item.path);
        }
        if !page.more {
            break;
        }
        after = page.mark;
    }
    assert_eq!(seen.len(), 900);

    // Films only, from every folder at once: what Android's picker could not do.
    let films = Ask {
        kinds: vec!["video".into()],
        count: 5,
        ..Ask::default()
    };
    let page = list::newest(&disk, &places, &films).unwrap();
    assert_eq!(page.total, 600);
    assert_eq!(
        page.items
            .iter()
            .map(|i| i.name.as_str())
            .collect::<Vec<_>>(),
        ["c299.mp4", "c298.mp4", "c297.mp4", "c296.mp4", "c295.mp4"]
    );

    // A place inside another is walked once, and its files count for both.
    let (shelves, recent) = list::home(&disk, &places, &ask(None, 10)).unwrap();
    let of = |id: &str| shelves.iter().find(|s| s.place.id == id).unwrap();
    let names = |id: &str| {
        of(id)
            .newest
            .iter()
            .map(|i| i.name.clone())
            .collect::<Vec<_>>()
    };
    assert_eq!(
        (
            of("joy").count,
            of("kept").count,
            of("picked").count,
            of("again").count
        ),
        (600, 300, 300, 300)
    );
    assert_eq!(names("joy"), ["b299.mp4", "b298.mp4", "b297.mp4"]);
    assert_eq!(names("kept"), ["b299.mp4", "b298.mp4", "b297.mp4"]);
    assert_eq!(names("picked"), ["c299.mp4", "c298.mp4", "c297.mp4"]);
    assert_eq!(names("again"), names("picked"));
    assert_eq!(recent.items.len(), 10);
    assert!(recent.more);
    assert_eq!(
        recent.total, 900,
        "in the list of all, each file still comes once"
    );
    assert_eq!(recent.items[0].name, "c299.mp4");
}

#[test]
fn a_kept_folder_inside_a_picked_one_is_not_shown_as_empty() {
    let disk = PretendDisk::new();
    disk.file(at("outer"), "top.txt", 1, 1);
    disk.file(at("outer/Kept"), "one.png", 1, 5);
    disk.file(at("outer/Kept/deeper"), "two.png", 1, 6);
    // In either order of the places.
    for order in [
        [("outer", "outer"), ("kept", "outer/Kept")],
        [("kept", "outer/Kept"), ("outer", "outer")],
    ] {
        let places = places(&disk, &order);
        let (shelves, recent) = list::home(&disk, &places, &Ask::default()).unwrap();
        let of = |id: &str| shelves.iter().find(|s| s.place.id == id).unwrap();
        assert_eq!((of("outer").count, of("kept").count), (3, 2));
        assert_eq!(
            of("kept")
                .newest
                .iter()
                .map(|i| i.name.as_str())
                .collect::<Vec<_>>(),
            ["two.png", "one.png"]
        );
        assert_eq!(
            of("outer")
                .newest
                .iter()
                .map(|i| i.name.as_str())
                .collect::<Vec<_>>(),
            ["two.png", "one.png", "top.txt"]
        );
        assert_eq!(recent.total, 3);
        assert_eq!(
            list::newest(&disk, &places, &Ask::default())
                .unwrap()
                .items
                .len(),
            3
        );
        assert_eq!(
            list::kinds_count(&disk, &places).0,
            [("picture", 2), ("text", 1)]
        );
    }
}

#[test]
fn a_folder_he_chose_counts_even_inside_a_hidden_folder_of_another_place() {
    let disk = PretendDisk::new();
    disk.file(at("outer"), "top.txt", 1, 1);
    disk.file(at("outer/.config"), "settings.json", 1, 9);
    disk.file(at("outer/.config/Chosen"), "one.png", 1, 5);
    disk.file(at("outer/.config/Chosen/deeper"), "two.png", 1, 6);
    disk.put(
        at("outer"),
        Seen {
            name: "Tucked".into(),
            dir: true,
            size: 0,
            at: 0,
            hidden: true,
            link: false,
            away: false,
        },
    );
    disk.file(at("outer/Tucked"), "private.txt", 1, 8);
    disk.file(at("outer/Tucked/Also chosen"), "three.png", 1, 7);
    let all = [
        ("outer", "outer"),
        ("chosen", "outer/.config/Chosen"),
        ("also", "outer/Tucked/Also chosen"),
    ];
    for order in [
        [all[0], all[1], all[2]],
        [all[2], all[1], all[0]],
        [all[1], all[0], all[2]],
    ] {
        let places = places(&disk, &order);
        let (shelves, recent) = list::home(&disk, &places, &Ask::default()).unwrap();
        let of = |id: &str| shelves.iter().find(|s| s.place.id == id).unwrap();
        let names = |id: &str| {
            of(id)
                .newest
                .iter()
                .map(|i| i.name.clone())
                .collect::<Vec<_>>()
        };
        // The chosen ones count; what is hidden around them counts for nobody, and not for the outer place.
        assert_eq!(
            (of("outer").count, of("chosen").count, of("also").count),
            (1, 2, 1)
        );
        assert_eq!(names("outer"), ["top.txt"]);
        assert_eq!(names("chosen"), ["two.png", "one.png"]);
        assert_eq!(names("also"), ["three.png"]);
        let all_names: Vec<&str> = recent.items.iter().map(|i| i.name.as_str()).collect();
        assert_eq!(all_names, ["three.png", "two.png", "one.png", "top.txt"]);
        assert_eq!(recent.total, 4);
    }
}

#[test]
fn more_folders_than_a_page_come_in_pages_and_none_is_silently_missing() {
    let disk = PretendDisk::new();
    for i in 0..1_234 {
        // Capitals mixed, so the order is by name without regard to them.
        let name = if i % 2 == 0 {
            format!("Folder {i:04}")
        } else {
            format!("folder {i:04}")
        };
        disk.folder(at("many").join(name));
    }
    disk.file(at("many"), "a file.txt", 1, 1);
    let places = places(&disk, &[("many", "many")]);
    let dir = text(&at("many"));
    let first = list::folder(&disk, &places, &dir, &Ask::default()).unwrap();
    assert_eq!(
        (first.folders.len(), first.folders_total, first.folders_more),
        (PAGE, 1_234, true)
    );
    assert_eq!(first.items.len(), 1);
    let mut all: Vec<String> = first.folders.iter().map(|f| f.name.clone()).collect();
    let mut more = first.folders_more;
    while more {
        let ask = Ask {
            folders_after: all.last().cloned(),
            ..Ask::default()
        };
        let page = list::folder(&disk, &places, &dir, &ask).unwrap();
        assert!(page.items.is_empty(), "only folders are answered then");
        assert_eq!((page.folders_total, page.total), (1_234, 1));
        all.extend(page.folders.iter().map(|f| f.name.clone()));
        more = page.folders_more;
    }
    assert_eq!(all.len(), 1_234);
    let numbers: Vec<usize> = all.iter().map(|n| n[7..].parse().unwrap()).collect();
    assert_eq!(
        numbers,
        (0..1_234).collect::<Vec<_>>(),
        "by name, capitals aside, each once"
    );
    // Exactly a page of folders: nothing more is promised.
    let exact = PretendDisk::new();
    for i in 0..PAGE {
        exact.folder(at("exact").join(format!("{i}")));
    }
    let page = list::folder(
        &exact,
        &Places::new(&exact, vec![place("exact", "exact")]),
        &text(&at("exact")),
        &Ask::default(),
    )
    .unwrap();
    assert_eq!(
        (page.folders.len(), page.folders_total, page.folders_more),
        (PAGE, PAGE as u64, false)
    );
    // Through the bridge.
    let explore = Explore::new(Arc::new(disk), "this-device", vec![place("many", "many")]);
    let reply = explore
        .command(
            "files_list",
            &json!({"path": dir, "folders_after": "folder 1233"}),
        )
        .unwrap()
        .unwrap();
    assert_eq!(reply["folders"], json!([]));
    assert_eq!(
        (
            reply["folders_total"].as_u64(),
            reply["folders_more"].as_bool()
        ),
        (Some(1_234), Some(false))
    );
}

#[test]
fn a_file_that_lies_only_in_the_cloud_is_never_opened() {
    let disk = PretendDisk::new();
    let dir = at("cloud");
    let away = |name: &str, at: i64| Seen {
        name: name.into(),
        dir: false,
        size: 5_000_000,
        at,
        hidden: false,
        link: false,
        away: true,
    };
    disk.put(&dir, away("far film.ts", 3));
    disk.put(&dir, away("far.ase", 2));
    disk.put(&dir, away("far.key", 1));
    disk.file(&dir, "near.ts", 10, 0);
    for name in ["far film.ts", "far.ase", "far.key", "near.ts"] {
        // What they would turn into if they were looked into.
        disk.begins(dir.join(name), b"export {}");
    }
    let places = places(&disk, &[("cloud", "cloud")]);
    let all: Vec<Ask> = vec![
        Ask::default(),
        Ask {
            kinds: vec![
                "video".into(),
                "code".into(),
                "sprites".into(),
                "slides".into(),
                "key".into(),
                "palette".into(),
            ],
            ..Ask::default()
        },
    ];
    for ask in &all {
        let page = list::folder(&disk, &places, &text(&dir), ask).unwrap();
        let got: Vec<String> = page
            .items
            .iter()
            .map(|i| format!("{}={}{}", i.name, i.kind, if i.away { " away" } else { "" }))
            .collect();
        // Told by the name alone, where the near one is looked into.
        assert_eq!(
            got,
            [
                "far film.ts=video away",
                "far.ase=sprites away",
                "far.key=slides away",
                "near.ts=code"
            ]
        );
        list::newest(&disk, &places, ask).unwrap();
        list::home(&disk, &places, ask).unwrap();
    }
    list::kinds_count(&disk, &places);
    let opened: BTreeSet<PathBuf> = disk.opened().into_iter().collect();
    assert_eq!(
        opened,
        BTreeSet::from([dir.join("near.ts")]),
        "only the file that is on the disk was opened"
    );
    let explore = Explore::new(Arc::new(disk), "this-device", vec![place("cloud", "cloud")]);
    let reply = explore
        .command("files_list", &json!({"path": text(&dir)}))
        .unwrap()
        .unwrap();
    assert_eq!(reply["items"][0]["away"], true);
    assert!(reply["items"][3].get("away").is_none());
}

#[test]
fn a_walk_stops_at_its_limit_and_says_so() {
    let disk = PretendDisk::new();
    for i in 0..WALK_LIMIT + 500 {
        disk.file(at("vast"), &format!("{i}.txt"), 1, i as i64);
    }
    let places = places(&disk, &[("vast", "vast")]);
    let page = list::newest(&disk, &places, &ask(None, 3)).unwrap();
    assert!(page.cut);
    assert_eq!(page.total, WALK_LIMIT);
    // One folder is still read whole, however large.
    let whole = list::folder(&disk, &places, &text(&at("vast")), &ask(None, 3)).unwrap();
    assert_eq!(whole.total, WALK_LIMIT + 500);
    assert_eq!(whole.items[0].name, format!("{}.txt", WALK_LIMIT + 499));
}

#[test]
fn a_mark_that_is_not_one_is_refused() {
    let disk = PretendDisk::new();
    disk.file(at("m"), "a.txt", 1, 1);
    let places = places(&disk, &[("m", "m")]);
    for mark in [
        "",
        "x",
        "zz",
        &"g".repeat(48),
        &"0".repeat(47),
        &"0".repeat(49),
        &"é".repeat(24),
        &"0".repeat(4_000),
    ] {
        assert!(
            list::folder(
                &disk,
                &places,
                &text(&at("m")),
                &ask(Some(mark.to_string()), 0)
            )
            .is_err(),
            "{mark}"
        );
        assert!(
            list::newest(&disk, &places, &ask(Some(mark.to_string()), 0)).is_err(),
            "{mark}"
        );
    }
    // A mark of the right shape that no item has simply goes on from where it would stand.
    let page = list::folder(
        &disk,
        &places,
        &text(&at("m")),
        &ask(Some("0".repeat(48)), 0),
    )
    .unwrap();
    assert!(page.items.is_empty());
}

#[test]
fn the_calls_answer_in_the_shapes_the_pages_expect() {
    let disk = PretendDisk::new();
    disk.file(at("joy/films"), "one.mp4", 10, 5);
    disk.file(at("joy"), "two.png", 20, 6);
    let explore = Explore::new(
        Arc::new(disk),
        "this-device",
        vec![Place {
            id: "joy".into(),
            name: "Joy Creator".into(),
            path: at("joy"),
        }],
    );
    assert!(explore.command("devices", &json!({})).is_none());
    assert!(explore.command("folder_list", &json!({})).is_none());

    let home = explore.command("files_home", &json!({})).unwrap().unwrap();
    assert_eq!(home["folders"][0]["id"], "joy");
    assert_eq!(home["folders"][0]["name"], "Joy Creator");
    assert_eq!(home["folders"][0]["count"], 2);
    assert_eq!(home["folders"][0]["newest"][0]["name"], "two.png");
    assert_eq!(home["recent"][1]["name"], "one.mp4");
    assert_eq!(home["more"], false);

    let two = &home["recent"][0];
    let path = text(&at("joy").join("two.png"));
    assert_eq!(
        *two,
        json!({"id": path, "name": "two.png", "path": path, "dir": false, "size": 20, "at": 6, "kind": "picture", "on": ["this-device"]})
    );

    let list = explore
        .command(
            "files_list",
            &json!({"device": "this-device", "path": text(&at("joy")), "count": 1}),
        )
        .unwrap()
        .unwrap();
    assert_eq!(list["items"].as_array().unwrap().len(), 1);
    assert_eq!(list["folders"][0]["name"], "films");
    assert_eq!(list["folders"][0]["dir"], true);
    assert_eq!(list["total"], 1);
    assert_eq!(list["more"], false);

    let films = explore
        .command("files_list", &json!({"device": "here", "kinds": ["video"]}))
        .unwrap()
        .unwrap();
    assert_eq!(films["items"][0]["name"], "one.mp4");
    assert_eq!(films["total"], 1);

    let kinds = explore.command("files_kinds", &json!({})).unwrap().unwrap();
    assert_eq!(kinds["kinds"], json!({"picture": 1, "video": 1}));

    assert!(
        explore
            .command("files_list", &json!({"device": "another"}))
            .unwrap()
            .is_err()
    );
    assert!(
        explore
            .command("files_list", &json!({"kinds": "video"}))
            .unwrap()
            .is_err()
    );
    assert!(
        explore
            .command("files_list", &json!({"kinds": [7]}))
            .unwrap()
            .is_err()
    );
    assert_eq!(
        explore.command("files_fly", &json!({})).unwrap(),
        Err("no files_fly".to_string())
    );

    // A folder taken away from the explorer is gone from every answer at once.
    explore.set_places(Vec::new());
    assert!(
        explore
            .command("files_list", &json!({"path": text(&at("joy"))}))
            .unwrap()
            .is_err()
    );
    assert_eq!(
        explore.command("files_home", &json!({})).unwrap().unwrap()["recent"],
        json!([])
    );
}
