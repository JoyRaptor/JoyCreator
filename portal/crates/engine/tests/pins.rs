//! Pinned clips outlive the app, within the owner's limits; nothing else is written.

mod common;

use std::{fs, io::Cursor, path::PathBuf};

use common::*;
use serde_json::{Value, json};

fn clips(n: &Node) -> Vec<Value> {
    n.ok("clips", json!({})).as_array().unwrap().clone()
}

fn copy(n: &Node, text: &str) {
    n.ok("copied", json!({"text": text, "private": false}));
}

fn pin(n: &Node, id: &Value, on: bool) {
    n.ok("clip_pin", json!({"id": id, "pinned": on}));
}

fn files(d: &Device) -> Vec<PathBuf> {
    let found = fs::read_dir(d.dir.path().join("data/pins"));
    found.into_iter().flatten().flatten().map(|e| e.path()).collect()
}

#[test]
fn what_is_pinned_comes_back_sealed_and_nothing_else_is_written() {
    let a = Device::new("Desk");
    let na = a.start();
    let mut blue = Vec::new();
    image::RgbImage::from_pixel(40, 30, image::Rgb([30, 90, 230]))
        .write_to(&mut Cursor::new(&mut blue), image::ImageFormat::Png)
        .unwrap();
    let shot = a.dir.path().join("shot.png");
    fs::write(&shot, &blue).unwrap();
    copy(&na, "pinned words");
    na.ok("copied", json!({"picture": shot, "private": false}));
    copy(&na, "not pinned");
    na.ok("copied", json!({"text": "a password", "private": true}));
    assert!(files(&a).is_empty(), "nothing before a pin");
    let list = clips(&na);
    assert_eq!(list.len(), 3, "the private one is not even kept");
    pin(&na, &list[1]["id"], true);
    pin(&na, &list[2]["id"], true);
    assert_eq!(files(&a).len(), 2);
    for f in files(&a) {
        let bytes = fs::read(f).unwrap();
        assert!(!bytes.windows(12).any(|w| w == b"pinned words"), "readable on disk");
    }
    let before = clips(&na);
    drop(na);

    let na = a.start();
    let after = clips(&na);
    assert_eq!(after.len(), 2);
    assert_eq!(after, before[1..].to_vec(), "order, pin, color and content");
    assert!(after[0]["color"]["name"].is_string());

    // Deleting takes the file at once; bringing it back writes it again.
    na.ok("clip_delete", json!({"id": after[0]["id"]}));
    assert_eq!(files(&a).len(), 1);
    na.ok("clip_restore", json!({"id": after[0]["id"]}));
    assert_eq!(files(&a).len(), 2);
    pin(&na, &after[0]["id"], false);
    pin(&na, &after[1]["id"], false);
    assert!(files(&a).is_empty(), "unpinning removes the file");
}

#[test]
fn a_damaged_file_is_passed_over() {
    let a = Device::new("Desk");
    let na = a.start();
    for text in ["one", "two"] {
        copy(&na, text);
        pin(&na, &clips(&na)[0]["id"], true);
    }
    drop(na);
    let broken = files(&a)[0].clone();
    let mut bytes = fs::read(&broken).unwrap();
    *bytes.last_mut().unwrap() ^= 1;
    fs::write(&broken, bytes).unwrap();
    fs::write(a.dir.path().join("data/pins/short.pin"), b"x").unwrap();
    let na = a.start();
    assert_eq!(clips(&na).len(), 1);
}

#[test]
fn full_pins_refuse_the_new_one_and_keep_the_old() {
    let a = Device::new("Desk");
    let na = a.start();
    let got = na.ok("clip_limits", json!({}));
    assert_eq!(got, json!({"pins": 50, "megabytes": 200, "days": 0, "list": 100, "used": {"pins": 0, "megabytes": 0}}));
    na.refused("clip_limits", json!({"pins": 5}));
    na.ok("clip_limits", json!({"pins": 20, "list": 25}));
    for n in 0..21 {
        copy(&na, &format!("clip {n}"));
        if n < 20 {
            pin(&na, &clips(&na)[0]["id"], true);
        }
    }
    let newest = clips(&na)[0]["id"].clone();
    let said = na.ask("clip_pin", json!({"id": newest, "pinned": true}));
    assert_eq!(said["error"], "Pins are full. Unpin something, or allow more room in Joybot's settings.");
    assert_eq!(na.ok("clip_limits", json!({}))["used"]["pins"], 20);
    // The ordinary list holds its own number; pins do not count in it.
    for n in 0..30 {
        copy(&na, &format!("loose {n}"));
    }
    assert_eq!(clips(&na).len(), 45);

    // Space: four of 13 MB are more than 50 MB. Lowering it deletes nothing.
    na.ok("clip_limits", json!({"pins": 500, "megabytes": 50}));
    for (n, letter) in ["a", "b", "c", "d"].iter().enumerate() {
        copy(&na, &letter.repeat(13 << 20));
        let id = clips(&na)[0]["id"].clone();
        let ok = na.ask("clip_pin", json!({"id": id, "pinned": true}))["ok"] == true;
        assert_eq!(ok, n < 3, "{n}");
    }
    let used = na.ok("clip_limits", json!({"megabytes": 50}))["used"].clone();
    assert_eq!((used["pins"].as_u64(), used["megabytes"].as_u64()), (Some(23), Some(40)));
    drop(na);
    let na = a.start();
    assert_eq!(na.ok("clip_limits", json!({}))["megabytes"], 50);
    assert_eq!(clips(&na).len(), 23);
}
