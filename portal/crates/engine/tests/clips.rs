//! Pictures and long texts in the omniclip, and the colour of each device.

mod common;

use std::{fs, io::Cursor, sync::atomic::Ordering};

use common::*;
use serde_json::{Value, json};

fn list(n: &Node) -> Vec<Value> {
    n.ok("clips", json!({})).as_array().unwrap().clone()
}

/// A picture that does not compress, so that it travels in many pieces.
fn noise(width: u32, height: u32, format: image::ImageFormat) -> Vec<u8> {
    let mut seed = 7u32;
    let picture = image::RgbImage::from_fn(width, height, |_, _| {
        seed = seed.wrapping_mul(1_103_515_245).wrapping_add(12_345);
        image::Rgb([(seed >> 8) as u8, (seed >> 16) as u8, (seed >> 24) as u8])
    });
    let mut out = Vec::new();
    picture
        .write_to(&mut Cursor::new(&mut out), format)
        .unwrap();
    out
}

#[test]
fn a_picture_copied_on_one_side_pastes_on_the_other() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let png = noise(640, 360, image::ImageFormat::Png);
    let file = a.dir.path().join("shot.png");
    fs::write(&file, &png).unwrap();

    // A private one is not even read, and nothing is listed.
    na.ok("copied", json!({"picture": file, "private": true}));
    assert!(list(&na).is_empty());

    na.ok("copied", json!({"picture": file, "private": false}));
    fs::remove_file(&file).unwrap();
    let ours = list(&na)[0].clone();
    assert_eq!(ours["kind"], "picture");
    assert_eq!((&ours["width"], &ours["height"]), (&json!(640), &json!(360)));
    assert_eq!(ours["size"], png.len());

    until("the paste", || {
        (b.shell.pictures.lock().unwrap().first() == Some(&png)).then_some(())
    });
    until("its shape there", || (list(&nb)[0]["width"] == 640).then_some(()));
    until("who holds it", || {
        (list(&na)[0]["on"].as_array().unwrap().len() == 2).then_some(())
    });
    // What the other side's clipboard watcher sees of our own write does not come back as a new copy.
    let echo = b.dir.path().join("echo.png");
    fs::write(&echo, &png).unwrap();
    nb.ok("copied", json!({"picture": echo, "private": false}));
    assert_eq!((list(&na).len(), list(&nb).len()), (1, 1));

    let id = list(&nb)[0]["id"].clone();
    let small = nb.ok("clip_picture", json!({"id": id, "side": 100}));
    assert!(small["jpeg"].as_str().unwrap().starts_with("/9j/"), "{small}");
    assert!(nb.ask("clip_text", json!({"id": id}))["ok"] == false);

    // Sent on by hand.
    let at_b = na.other();
    na.ok("clip_use", json!({"id": list(&na)[0]["id"], "to": at_b}));
    until("pasted again", || (b.shell.pictures.lock().unwrap().len() >= 2).then_some(()));
    assert_eq!(list(&nb).len(), 1);
}

#[test]
fn a_phone_gets_a_picture_file_that_goes_with_the_clip_and_a_jpeg_is_taken_too() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    b.shell.like_a_phone.store(true, Ordering::SeqCst);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let file = a.dir.path().join("photo.jpg");
    fs::write(&file, noise(300, 200, image::ImageFormat::Jpeg)).unwrap();
    na.ok("copied", json!({"picture": file, "private": false}));
    let path = nb.event("paste_picture", |_| true)["path"].as_str().unwrap().to_owned();
    assert!(path.starts_with(b.dir.path().join("data").to_str().unwrap()), "{path}");
    let got = fs::read(&path).unwrap();
    assert_eq!(&got[1..4], b"PNG");
    nb.ok("clip_delete", json!({"id": list(&nb)[0]["id"]}));
    assert!(!fs::exists(&path).unwrap(), "the file goes with the clip");

    let bad = a.dir.path().join("not.png");
    fs::write(&bad, b"not a picture").unwrap();
    assert_eq!(na.ask("copied", json!({"picture": bad, "private": false}))["ok"], false);
}

#[test]
fn five_megabytes_of_text_paste_whole_and_the_list_shows_the_start() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let text: String = (0..).map(|n| format!("line {n} \u{e9}\u{1f600}\n")).take(300_000).collect();
    assert!(text.len() > 5 << 20, "{}", text.len());
    na.ok("copied", json!({"text": text, "private": false}));
    until("the paste", || {
        (b.shell.clipboard.lock().unwrap().last() == Some(&text)).then_some(())
    });
    for n in [&na, &nb] {
        let first = list(n)[0].clone();
        let preview = first["preview"].as_str().unwrap();
        assert_eq!(preview.chars().count(), 600);
        assert!(text.starts_with(preview) && preview.contains('\n'));
        assert_eq!(first["cut"], true);
        assert_eq!(first["chars"], text.chars().count());
    }
    let id = list(&nb)[0]["id"].clone();
    assert_eq!(nb.ok("clip_text", json!({"id": id}))["text"], text.as_str());

    // Above the limit it stays here, and the person is told.
    na.ok("copied", json!({"text": "x".repeat((16 << 20) + 1), "private": false}));
    na.event("error", |d| d["text"].as_str().unwrap().contains("16 MB"));
    assert_eq!(list(&na).len(), 1);
}

#[test]
fn both_devices_give_each_device_the_same_colour_from_its_wallpaper() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let (na, nb) = (a.start(), b.start());
    let mut blue = Vec::new();
    image::RgbImage::from_pixel(40, 30, image::Rgb([30, 90, 230]))
        .write_to(&mut Cursor::new(&mut blue), image::ImageFormat::Jpeg)
        .unwrap();
    na.engine.set_wallpaper(blue.clone());
    nb.engine.set_wallpaper(blue);
    pair(&na, &nb);
    mine(&na, &nb);
    let own = |n: &Node| n.ok("status", json!({}))["color"].clone();
    let other = |n: &Node| {
        n.other();
        n.devices()[0]["color"].clone()
    };
    until("agreement", || {
        let (x, y) = (own(&na), own(&nb));
        let blues = [x["name"].as_str()?, y["name"].as_str()?];
        (blues.contains(&"Lagoon") && blues.contains(&"Iris") && other(&na) == y && other(&nb) == x)
            .then_some(())
    });
    assert_eq!(own(&na)["stops"].as_array().unwrap().len(), 3);
    na.ok("copied", json!({"text": "mine", "private": false}));
    until("the clip", || (!list(&nb).is_empty()).then_some(()));
    assert_eq!(list(&nb)[0]["color"], own(&na));
}

#[test]
fn own_devices_tell_each_other_how_they_are_powered_and_others_hear_nothing() {
    use joyportal_engine::Power;
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let (na, nb) = (a.start(), b.start());
    let battery = |charge| Power { plugged: false, charge: Some(charge) };
    nb.engine.set_power(battery(61));
    pair(&na, &nb);
    let seen = || na.devices()[0]["power"].clone();
    std::thread::sleep(std::time::Duration::from_millis(500));
    assert!(seen().is_null(), "not yet each other's own");
    mine(&na, &nb);
    until("the charge", || (seen() == json!({"plugged": false, "charge": 61})).then_some(()));
    // A percent waits for its turn; the plug does not.
    nb.engine.set_power(battery(60));
    std::thread::sleep(std::time::Duration::from_millis(500));
    assert_eq!(seen()["charge"], 61);
    nb.engine.set_power(Power { plugged: true, charge: Some(60) });
    until("the plug", || (seen() == json!({"plugged": true, "charge": 60})).then_some(()));
    assert_eq!(nb.ok("status", json!({}))["power"]["plugged"], true);
    nb.engine.stop();
    until("nothing old", || seen().is_null().then_some(()));
}

fn copy(n: &Node, files: &[&std::path::Path]) -> Value {
    n.ok("copied", json!({"files": files, "private": false}));
    list(n)[0].clone()
}

fn over_there(n: &Node, id: &Value) {
    until("the clip there", || list(n).iter().any(|c| c["id"] == *id).then_some(()));
}

#[test]
fn copied_files_come_when_they_are_used_and_paste_there() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let top = a.dir.path().join("work");
    fs::create_dir_all(top.join("Sea/deep/empty")).unwrap();
    let song = write_random(&top.join("song.wav"), 3 << 20);
    fs::write(top.join("Sea/deep/note.md"), "waves").unwrap();
    fs::write(top.join("nothing.txt"), "").unwrap();
    fs::write(top.join("secret.txt"), "not copied").unwrap();

    na.ok("copied", json!({"files": [top.join("song.wav")], "private": true}));
    assert!(list(&na).is_empty(), "a private copy is not even listed");

    let ours = copy(&na, &[&top.join("song.wav"), &top.join("Sea"), &top.join("nothing.txt")]);
    assert_eq!((ours["kind"].as_str(), ours["preview"].as_str()), (Some("files"), Some("song.wav\nSea\nnothing.txt")));
    assert_eq!(ours["folders"], json!([false, true, false]));
    over_there(&nb, &ours["id"]);
    std::thread::sleep(std::time::Duration::from_secs(1));
    assert!(!b.inbox().join("song.wav").exists(), "it came by itself");

    // Something of that name is there already: it stays.
    fs::create_dir_all(b.inbox()).unwrap();
    fs::write(b.inbox().join("song.wav"), "mine").unwrap();
    // Copied since: the older one can still be used.
    na.ok("copied", json!({"text": "later", "private": false}));
    nb.ok("clip_use", json!({"id": ours["id"]}));
    let got = until("the files on the clipboard", || b.shell.files.lock().unwrap().first().cloned());
    assert_eq!(got.len(), 3);
    assert!(fs::read(&got[0]).unwrap() == song);
    assert_eq!(got[0].file_name().unwrap(), "song (2).wav");
    assert_eq!(fs::read_to_string(got[1].join("deep/note.md")).unwrap(), "waves");
    assert!(got[1].join("deep/empty").is_dir());
    assert_eq!(fs::metadata(&got[2]).unwrap().len(), 0);
    assert_eq!(fs::read_to_string(b.inbox().join("song.wav")).unwrap(), "mine");
    let there = |n: &Node| list(n).into_iter().find(|c| c["id"] == ours["id"]).unwrap();
    assert_eq!(there(&nb)["on"].as_array().unwrap().len(), 2);

    // Again: they are here already.
    nb.ok("clip_use", json!({"id": ours["id"]}));
    assert_eq!(b.shell.files.lock().unwrap().len(), 2);
    assert!(!b.inbox().join("song (3).wav").exists());
    // On the device itself, the originals.
    na.ok("clip_use", json!({"id": ours["id"]}));
    assert_eq!(a.shell.files.lock().unwrap()[0][0], top.join("song.wav"));

    // One that is gone meanwhile: the rest comes, the clipboard stays, and nothing stands in for it.
    let two = copy(&na, &[&top.join("secret.txt"), &top.join("Sea/deep/note.md")]);
    over_there(&nb, &two["id"]);
    fs::remove_file(top.join("secret.txt")).unwrap();
    nb.ok("clip_use", json!({"id": two["id"]}));
    nb.event("job", |j| j["clip"] == two["id"] && j["state"] == "failed");
    assert!(b.inbox().join("note.md").exists() && !b.inbox().join("secret.txt").exists());
    assert_eq!(b.shell.files.lock().unwrap().len(), 2);

    // Sent on to the other's clipboard from here.
    let three = copy(&na, &[&top.join("nothing.txt")]);
    na.ok("clip_use", json!({"id": three["id"], "to": na.other()}));
    until("pushed there", || (b.shell.files.lock().unwrap().len() == 3).then_some(()));
}

#[test]
fn more_copied_things_than_an_offer_holds_all_come() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let top = a.dir.path().join("many");
    fs::create_dir_all(top.join("z folder")).unwrap();
    fs::write(top.join("z folder/in it.txt"), "x").unwrap();
    let mut all: Vec<std::path::PathBuf> = (0..299).map(|i| top.join(format!("{i:03}.txt"))).collect();
    for p in &all {
        fs::write(p, p.to_string_lossy().as_bytes()).unwrap();
    }
    all.push(top.join("z folder"));
    let ours = copy(&na, &all.iter().map(|p| p.as_path()).collect::<Vec<_>>());
    assert_eq!(ours["cut"], true);
    over_there(&nb, &ours["id"]);
    nb.ok("clip_use", json!({"id": ours["id"]}));
    let got = until("all of them", || b.shell.files.lock().unwrap().first().cloned());
    assert_eq!(got.len(), 300);
    assert_eq!(fs::read_to_string(b.inbox().join("298.txt")).unwrap(), all[298].to_string_lossy());
    assert!(b.inbox().join("z folder/in it.txt").exists());
}
