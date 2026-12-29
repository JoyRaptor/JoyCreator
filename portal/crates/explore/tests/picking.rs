//! Choosing files for a room: what it cannot open is dimmed, never left
//! out, and what was chosen is checked once more before the room gets it.

use joyportal_explore::Explore;
use joyportal_explore::disk::{PretendDisk, Seen};
use joyportal_explore::places::Place;
use serde_json::{Value, json};
use std::path::{Path, PathBuf};
use std::sync::Arc;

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

fn explore() -> (Arc<PretendDisk>, Explore) {
    let disk = Arc::new(PretendDisk::new());
    disk.file(at("joy"), "film.mp4", 9, 50);
    disk.file(at("joy"), "picture.png", 9, 40);
    disk.file(at("joy"), "song.mp3", 9, 30);
    disk.file(at("joy"), "letter.txt", 9, 20);
    disk.file(at("joy/trip"), "second film.mov", 9, 10);
    disk.file(at("elsewhere"), "secret.mp4", 9, 1);
    disk.put(
        at("joy"),
        Seen {
            name: "far.mp4".into(),
            dir: false,
            size: 9,
            at: 5,
            hidden: false,
            link: false,
            away: true,
        },
    );
    disk.put(
        at("joy"),
        Seen {
            name: "linked.mp4".into(),
            dir: false,
            size: 9,
            at: 4,
            hidden: false,
            link: true,
            away: false,
        },
    );
    let places = vec![Place {
        id: "joy".into(),
        name: "Joy".into(),
        path: at("joy"),
    }];
    (disk.clone(), Explore::new(disk, "this-device", places))
}

fn by_name<'a>(list: &'a Value, name: &str) -> &'a Value {
    list.as_array()
        .unwrap()
        .iter()
        .find(|i| i["name"] == name)
        .unwrap_or_else(|| panic!("{name} is missing"))
}

#[test]
fn what_the_room_cannot_open_is_dimmed_and_never_left_out() {
    let (_, explore) = explore();
    let studio = json!({"path": text(&at("joy")), "opens": ["video", "picture", "music"], "opener": "Studio"});
    let reply = explore.command("files_list", &studio).unwrap().unwrap();
    assert_eq!(
        reply["items"].as_array().unwrap().len(),
        5,
        "all of them are there"
    );
    for name in ["film.mp4", "picture.png", "song.mp3", "far.mp4"] {
        assert!(
            by_name(&reply["items"], name).get("can").is_none(),
            "{name}"
        );
    }
    let letter = by_name(&reply["items"], "letter.txt");
    assert_eq!(
        (letter["can"].clone(), letter["why"].clone()),
        (json!(false), json!("Studio cannot open this"))
    );
    assert!(
        by_name(&reply["folders"], "trip").get("can").is_none(),
        "a folder is never dimmed"
    );

    // The same in the list of all folders and on the first page; without a room's name, plain words.
    let films_only = json!({"opens": ["video"]});
    let all = explore.command("files_list", &films_only).unwrap().unwrap();
    assert_eq!(
        by_name(&all["items"], "song.mp3")["why"],
        "This cannot be opened here"
    );
    assert!(
        by_name(&all["items"], "second film.mov")
            .get("can")
            .is_none()
    );
    let home = explore.command("files_home", &films_only).unwrap().unwrap();
    assert_eq!(by_name(&home["recent"], "picture.png")["can"], false);
    assert_eq!(
        by_name(&home["folders"][0]["newest"], "picture.png")["can"],
        false
    );
    assert!(by_name(&home["recent"], "film.mp4").get("can").is_none());
    assert!(home["folders"][0].get("can").is_none());
    // Nothing asked: nothing marked.
    let plain = explore.command("files_list", &json!({})).unwrap().unwrap();
    assert!(
        plain["items"]
            .as_array()
            .unwrap()
            .iter()
            .all(|i| i.get("can").is_none())
    );
    // Filtering and dimming are two things: only films listed, none dimmed.
    let only = explore
        .command(
            "files_list",
            &json!({"kinds": ["video"], "opens": ["video"]}),
        )
        .unwrap()
        .unwrap();
    assert_eq!(only["items"].as_array().unwrap().len(), 3);
    assert!(
        only["items"]
            .as_array()
            .unwrap()
            .iter()
            .all(|i| i.get("can").is_none())
    );
    for bad in [
        json!({"opens": ["no-such-kind"]}),
        json!({"opens": "video"}),
        json!({"opens": [7]}),
    ] {
        assert!(
            explore.command("files_list", &bad).unwrap().is_err(),
            "{bad}"
        );
    }
    // A name that is no name is not put into words.
    let long = explore
        .command(
            "files_list",
            &json!({"opens": ["video"], "opener": "x".repeat(500)}),
        )
        .unwrap()
        .unwrap();
    assert_eq!(
        by_name(&long["items"], "song.mp3")["why"],
        "This cannot be opened here"
    );
    // Calls that give no lists are left as they are.
    let kinds = explore
        .command("files_kinds", &films_only)
        .unwrap()
        .unwrap();
    assert!(
        kinds.get("items").is_none()
            && kinds.get("recent").is_none()
            && kinds.get("picked").is_none()
    );
}

#[test]
fn what_was_chosen_is_checked_again_and_comes_in_the_order_he_chose() {
    let (disk, explore) = explore();
    let chosen = [
        at("joy/trip").join("second film.mov"),
        at("joy").join("film.mp4"),
        at("joy").join("letter.txt"),
        at("joy").join("film.mp4"),
        at("joy").join("far.mp4"),
    ];
    let args = |paths: &[PathBuf], more: Value| {
        let mut args = json!({"paths": paths.iter().map(|p| text(p)).collect::<Vec<_>>()});
        for (k, v) in more.as_object().unwrap() {
            args[k] = v.clone();
        }
        args
    };
    let reply = explore
        .command(
            "files_picked",
            &args(&chosen, json!({"opens": ["video"], "opener": "Studio"})),
        )
        .unwrap()
        .unwrap();
    let names: Vec<&str> = reply["picked"]
        .as_array()
        .unwrap()
        .iter()
        .map(|i| i["name"].as_str().unwrap())
        .collect();
    assert_eq!(
        names,
        ["second film.mov", "film.mp4", "letter.txt", "far.mp4"],
        "his order, and nothing twice"
    );
    assert_eq!(reply["gone"], json!([]));
    assert_eq!(reply["picked"][0]["on"], json!(["this-device"]));
    assert_eq!(reply["picked"][2]["can"], false);
    assert_eq!(reply["picked"][3]["away"], true);

    // Removed since he chose it, never allowed, a folder, a link, or nonsense: named as gone, the rest still comes.
    disk.remove(at("joy"), "film.mp4");
    let odd = [
        at("joy").join("film.mp4"),
        at("elsewhere").join("secret.mp4"),
        at("joy/trip"),
        at("joy").join("linked.mp4"),
        PathBuf::from("relative.mp4"),
        at("joy/trip/../../elsewhere").join("secret.mp4"),
        at("joy").join("picture.png"),
    ];
    let reply = explore
        .command("files_picked", &args(&odd, json!({})))
        .unwrap()
        .unwrap();
    assert_eq!(reply["picked"].as_array().unwrap().len(), 1);
    assert_eq!(reply["picked"][0]["name"], "picture.png");
    assert_eq!(reply["gone"].as_array().unwrap().len(), 6);
    assert_eq!(
        explore
            .command("files_picked", &json!({"paths": []}))
            .unwrap()
            .unwrap(),
        json!({"picked": [], "gone": []})
    );
    assert!(
        explore
            .command("files_picked", &json!({}))
            .unwrap()
            .is_err()
    );
    assert!(
        explore
            .command("files_picked", &json!({"paths": vec!["x"; 501]}))
            .unwrap()
            .is_err()
    );
    assert_eq!(
        explore
            .command("files_picked", &json!({"paths": [7, null]}))
            .unwrap()
            .unwrap()["gone"],
        json!(["", ""])
    );
}
