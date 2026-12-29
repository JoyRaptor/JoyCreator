//! Items carry the shape of a picture and the length of a film, read once
//! from the file's head, and never from a file that lies only in the cloud.

use joyportal_explore::Explore;
use joyportal_explore::disk::{PretendDisk, Seen};
use joyportal_explore::places::Place;
use serde_json::{Value, json};
use std::path::PathBuf;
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

fn png(w: u32, h: u32) -> Vec<u8> {
    [
        &b"\x89PNG\r\n\x1a\n\0\0\0\rIHDR"[..],
        &w.to_be_bytes(),
        &h.to_be_bytes(),
        &[8, 6, 0, 0, 0],
    ]
    .concat()
}

fn boxed(name: &[u8; 4], body: &[u8]) -> Vec<u8> {
    [&((body.len() + 8) as u32).to_be_bytes()[..], name, body].concat()
}

/// A film as a phone's camera writes it: the film first, its list of contents at the end.
fn film(w: u32, h: u32, ms: u32) -> Vec<u8> {
    let mut mvhd = vec![0; 12];
    mvhd.extend(1000u32.to_be_bytes());
    mvhd.extend(ms.to_be_bytes());
    mvhd.extend([0; 80]);
    let mut tkhd = vec![0; 40];
    let one = 0x0001_0000u32.to_be_bytes();
    tkhd.extend(
        [
            one,
            [0; 4],
            [0; 4],
            [0; 4],
            one,
            [0; 4],
            [0; 4],
            [0; 4],
            0x4000_0000u32.to_be_bytes(),
        ]
        .concat(),
    );
    tkhd.extend((w << 16).to_be_bytes());
    tkhd.extend((h << 16).to_be_bytes());
    let moov = boxed(
        b"moov",
        &[
            boxed(b"mvhd", &mvhd),
            boxed(b"trak", &boxed(b"tkhd", &tkhd)),
        ]
        .concat(),
    );
    [
        boxed(b"ftyp", b"isom\0\0\x02\0isom"),
        boxed(b"mdat", &vec![7; 20_000]),
        moov,
    ]
    .concat()
}

fn item<'a>(reply: &'a Value, name: &str) -> &'a Value {
    reply["items"]
        .as_array()
        .unwrap()
        .iter()
        .find(|i| i["name"] == name)
        .unwrap()
}

#[test]
fn pictures_and_films_come_with_their_shape_and_length() {
    let disk = Arc::new(PretendDisk::new());
    let dir = at("joy");
    let put = |name: &str, bytes: Vec<u8>, at: i64| {
        disk.file(&dir, name, bytes.len() as u64, at);
        disk.begins(dir.join(name), &bytes);
    };
    put("wide.png", png(1920, 1080), 9);
    put("tall.png", png(1080, 1920), 8);
    put("holiday.mp4", film(1280, 720, 61_500), 7);
    put("song.m4a", film(0, 0, 200_000), 6);
    put(
        "broken.png",
        b"\x89PNG\r\n\x1a\n and then nothing of use".to_vec(),
        5,
    );
    put(
        "notes.txt",
        b"\x89PNG\r\n\x1a\n\0\0\0\rIHDR looks like one, is called a text".to_vec(),
        4,
    );
    put(
        "other family.mkv",
        b"\x1aE\xdf\xa3 not read here".to_vec(),
        3,
    );
    disk.put(
        &dir,
        Seen {
            name: "far.png".into(),
            dir: false,
            size: 99,
            at: 2,
            hidden: false,
            link: false,
            away: true,
        },
    );
    disk.begins(dir.join("far.png"), &png(10, 10));
    let explore = Explore::new(
        disk.clone(),
        "this-device",
        vec![Place {
            id: "joy".into(),
            name: "Joy".into(),
            path: dir.clone(),
        }],
    );

    let folder = json!({"path": dir.to_string_lossy()});
    let reply = explore.command("files_list", &folder).unwrap().unwrap();
    assert_eq!(item(&reply, "wide.png")["ratio"], 1.7778);
    assert_eq!(item(&reply, "tall.png")["ratio"], 0.5625);
    assert!(item(&reply, "wide.png").get("length_ms").is_none());
    assert_eq!(
        (
            item(&reply, "holiday.mp4")["ratio"].clone(),
            item(&reply, "holiday.mp4")["length_ms"].clone()
        ),
        (json!(1.7778), json!(61_500))
    );
    assert_eq!(item(&reply, "song.m4a")["length_ms"], 200_000);
    assert!(item(&reply, "song.m4a").get("ratio").is_none());
    // No shape: the item comes all the same, without one.
    for name in ["broken.png", "notes.txt", "other family.mkv", "far.png"] {
        let it = item(&reply, name);
        assert!(
            it.get("ratio").is_none() && it.get("length_ms").is_none(),
            "{name}"
        );
    }
    let opened = disk.opened();
    assert!(
        !opened.contains(&dir.join("far.png")),
        "what lies only in the cloud is not opened"
    );
    assert!(
        !opened.contains(&dir.join("notes.txt")),
        "what is no picture or film by its name is not opened"
    );

    // The same in the list of all folders and on the first page; and nothing is read a second time.
    let before = disk.opened().len();
    let all = explore
        .command("files_list", &json!({"kinds": ["video"]}))
        .unwrap()
        .unwrap();
    assert_eq!(item(&all, "holiday.mp4")["length_ms"], 61_500);
    let home = explore.command("files_home", &json!({})).unwrap().unwrap();
    assert_eq!(home["recent"][0]["ratio"], 1.7778);
    assert_eq!(home["folders"][0]["newest"][1]["ratio"], 0.5625);
    explore.command("files_list", &folder).unwrap().unwrap();
    assert_eq!(
        disk.opened().len(),
        before,
        "shapes are remembered while the file stays as it is"
    );

    // A file that changed is read again.
    put("wide.png", png(100, 400), 10);
    let reply = explore.command("files_list", &folder).unwrap().unwrap();
    assert_eq!(item(&reply, "wide.png")["ratio"], 0.25);
}
