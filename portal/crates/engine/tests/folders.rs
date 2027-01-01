//! Folders kept the same, over real engines on loopback. Made-up files only.

mod common;

use std::{
    fs,
    path::{Path, PathBuf},
    time::{Duration, Instant},
};

use common::*;
use joyportal_contract::{messages::SyncTalk, wire::Bytes};
use serde_json::{Value, json};

fn place(d: &Device, name: &str) -> PathBuf {
    let p = d.dir.path().join(name);
    fs::create_dir_all(&p).unwrap();
    p
}

/// The answer to a command that takes a while.
fn wait(n: &Node, cmd: &str, args: Value) -> Value {
    let ask = n.ok(cmd, args)["ask"].clone();
    n.event("folder_answer", |e| e["ask"] == ask)
}

fn done(n: &Node, cmd: &str, args: Value) -> Value {
    let a = wait(n, cmd, args);
    assert_eq!(a["ok"], true, "{cmd}: {a}");
    a["data"].clone()
}

fn state(n: &Node, id: &str) -> Value {
    n.ok("folder_state", json!({"id": id}))
}

fn text(p: &Path) -> Option<String> {
    fs::read_to_string(p).ok()
}

/// `a` shares `from`, `b` takes it to `to`. Gives its id, once both say it is the same.
fn share(a: &Node, b: &Node, from: &Path, to: &Path, mode: &str) -> String {
    let made = done(a, "folder_add", json!({"path": from, "mode": mode, "name": "Art", "with": [a.other()]}));
    let id = made["id"].as_str().unwrap().to_owned();
    let offer = b.event("folder_offer", |o| o["id"] == id.as_str());
    assert_eq!((offer["name"].as_str(), offer["from"].as_str()), (Some("Art"), Some(b.other().as_str())));
    // The page names a place that is not there yet.
    let new = !to.exists();
    let about = done(b, "folder_compare", json!({"id": id, "path": to}));
    assert!(about["room"].as_u64().unwrap() > 0, "{about}");
    assert_eq!(to.exists(), !new, "only asking makes nothing");
    done(b, "folder_accept", json!({"id": id, "path": to}));
    calm(a, b, &id);
    id
}

fn calm(a: &Node, b: &Node, id: &str) {
    until("both the same", || {
        let ok = |n: &Node| {
            let s = state(n, id);
            s["now"]["is"] == "same" && s["with"][0]["has_all"] == true
        };
        (ok(a) && ok(b)).then_some(())
    });
}

#[test]
fn changes_go_both_ways_and_survive_restarts() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let (x, y) = (place(&a, "art"), b.dir.path().join("chosen/Art"));
    fs::write(x.join("note.md"), "one").unwrap();
    let big = write_random(&x.join("sea.psd"), 9 << 20);
    let id = share(&na, &nb, &x, &y, "same");
    assert_eq!(text(&y.join("note.md")).as_deref(), Some("one"));
    assert!(fs::read(y.join("sea.psd")).unwrap() == big);

    fs::write(y.join("back.md"), "two").unwrap();
    until("the way back", || (text(&x.join("back.md")).as_deref() == Some("two")).then_some(()));
    calm(&na, &nb, &id);

    // Changed while apart, on both, and the devices meet again.
    drop(nb);
    fs::write(x.join("note.md"), "one and a half").unwrap();
    fs::write(y.join("alone.md"), "three").unwrap();
    let nb = b.start();
    until("what was done apart", || {
        (text(&y.join("note.md")).as_deref() == Some("one and a half")
            && text(&x.join("alone.md")).as_deref() == Some("three"))
        .then_some(())
    });
    drop(na);
    let na = a.start();
    calm(&na, &nb, &id);

    // History, and back again.
    let old = done(&nb, "folder_history", json!({"id": id, "path": "note.md"}));
    let n = old["files"][0]["n"].clone();
    assert_eq!(old["files"][0]["why"], "replaced");
    let at = nb.ok("folder_old_file", json!({"id": id, "n": n}));
    assert_eq!(text(Path::new(at["path"].as_str().unwrap())).as_deref(), Some("one"));
    nb.ok("folder_bring_back", json!({"id": id, "n": n}));
    until("the old one on both", || {
        (text(&x.join("note.md")).as_deref() == Some("one") && text(&y.join("note.md")).as_deref() == Some("one"))
            .then_some(())
    });

    // No longer kept: all stays, nothing travels.
    done(&na, "folder_forget", json!({"id": id}));
    na.refused("folder_state", json!({"id": id}));
    fs::write(y.join("after.md"), "x").unwrap();
    std::thread::sleep(Duration::from_secs(2));
    assert!(!x.join("after.md").exists() && x.join("note.md").exists());
}

#[test]
fn a_guest_gets_nothing_and_a_device_taken_back_is_cut_off() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    let (x, y) = (place(&a, "art"), place(&b, "art"));
    fs::write(x.join("note.md"), "one").unwrap();
    na.refused("folder_add", json!({"path": x, "mode": "same", "with": [na.other()]}));
    // Only one of the two says "mine".
    na.ok("set_mine", json!({"id": na.other(), "mine": true}));
    done(&na, "folder_add", json!({"path": x, "mode": "same", "name": "Early", "with": [na.other()]}));
    std::thread::sleep(Duration::from_secs(2));
    assert_eq!(nb.ok("folders", json!({}))["offers"], json!([]), "a guest was told of a folder");
    let early = na.ok("folders", json!({}))["folders"][0]["id"].clone();
    done(&na, "folder_forget", json!({"id": early}));

    mine(&na, &nb);
    let id = share(&na, &nb, &x, &y, "same");
    na.ok("set_mine", json!({"id": na.other(), "mine": false}));
    std::thread::sleep(Duration::from_millis(500));
    fs::write(x.join("secret.md"), "not for you").unwrap();
    fs::write(y.join("theirs.md"), "nor for me").unwrap();
    std::thread::sleep(Duration::from_secs(3));
    assert!(!y.join("secret.md").exists() && !x.join("theirs.md").exists());
    assert_eq!(text(&y.join("note.md")).as_deref(), Some("one"), "what was there stays");

    // Its own again: still nothing, until it is shared again.
    na.ok("set_mine", json!({"id": na.other(), "mine": true}));
    std::thread::sleep(Duration::from_secs(4));
    assert!(!y.join("secret.md").exists(), "it began again by itself");
    na.ok("folder_share", json!({"id": id, "with": na.other()}));
    until("shared again", || y.join("secret.md").exists().then_some(()));

    // Removed for good, while the other is away.
    let gone = na.other();
    drop(nb);
    na.ok("forget", json!({"id": gone}));
    // The service tells its state a moment later.
    until("shared with nobody", || (state(&na, &id)["with"] == json!([])).then_some(()));
    fs::write(x.join("later.md"), "not for you either").unwrap();
    let _nb = b.start();
    std::thread::sleep(Duration::from_secs(4));
    assert!(!y.join("later.md").exists(), "a removed device was given a file");
}

#[test]
fn a_line_that_was_spoilt_begins_again() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let (x, y) = (place(&a, "art"), place(&b, "art"));
    let id = share(&na, &nb, &x, &y, "same");
    // Nonsense with a line number nobody chose, both ways; one of the two is the device that may begin one.
    let key = |hex: String| -> [u8; 32] {
        std::array::from_fn(|i| u8::from_str_radix(&hex[i * 2..i * 2 + 2], 16).unwrap())
    };
    for i in 0..3 {
        for n in [&na, &nb] {
            let m = SyncTalk { line: 40 + i, bytes: Bytes::new(vec![1, 255, 255, 255]).unwrap() };
            assert!(n.engine.send_as_is(key(n.other()), &m.into()));
        }
        let (name, words) = (format!("{i}.md"), format!("round {i}"));
        fs::write(x.join(&name), &words).unwrap();
        fs::write(y.join(format!("back {name}")), &words).unwrap();
        until("news after nonsense", || {
            (text(&y.join(&name)).as_ref() == Some(&words)
                && text(&x.join(format!("back {name}"))).as_ref() == Some(&words))
            .then_some(())
        });
    }
    calm(&na, &nb, &id);
}

#[test]
fn a_file_sent_by_hand_is_not_held_up_by_a_first_copy() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let (x, y) = (place(&a, "art"), place(&b, "art"));
    for i in 0..6 {
        write_random(&x.join(format!("{i}.psd")), 30 << 20);
    }
    let loose = place(&a, "loose").join("photo.jpg");
    write_random(&loose, 4 << 20);
    let made = done(&na, "folder_add", json!({"path": x, "mode": "give", "name": "Art", "with": [na.other()]}));
    let id = made["id"].as_str().unwrap().to_owned();
    nb.event("folder_offer", |_| true);
    done(&nb, "folder_accept", json!({"id": id, "path": y}));
    until("the copy under way", || {
        (state(&nb, &id)["moving"].as_array().is_some_and(|m| !m.is_empty())).then_some(())
    });
    let began = Instant::now();
    na.ok("send_files", json!({"to": na.other(), "paths": [loose]}));
    until("the photo", || b.inbox().join("photo.jpg").exists().then_some(()));
    println!("4 MB by hand beside a first copy: {:?}; the copy is {}", began.elapsed(), state(&nb, &id)["now"]);
    calm(&na, &nb, &id);
    for i in 0..6 {
        let name = format!("{i}.psd");
        assert!(fs::read(x.join(&name)).unwrap() == fs::read(y.join(&name)).unwrap());
    }
}

#[test]
fn a_page_can_look_into_a_folder_and_never_out_of_it() {
    let a = Device::new("Desk");
    let na = a.start();
    let x = place(&a, "art");
    fs::create_dir_all(x.join("Sea")).unwrap();
    fs::write(x.join("Note.md"), "waves \u{1F98B}").unwrap();
    fs::write(x.join("raw.bin"), [0u8, 159, 1, 255]).unwrap();
    fs::write(x.join("long.txt"), "\u{e9}".repeat(200_000)).unwrap();
    fs::write(a.dir.path().join("secret.txt"), "not in it").unwrap();
    image::RgbImage::from_pixel(600, 300, image::Rgb([10, 120, 200])).save(x.join("Sea/blue.png")).unwrap();
    image::RgbImage::from_pixel(600, 300, image::Rgb([10, 120, 200])).save(x.join("Sea/red.jpg")).unwrap();
    let id = done(&na, "folder_add", json!({"path": x, "mode": "same", "with": []}))["id"].clone();

    let list = done(&na, "folder_files", json!({"id": id}));
    let names: Vec<&str> = list["files"].as_array().unwrap().iter().map(|f| f["name"].as_str().unwrap()).collect();
    assert_eq!(names, ["Sea", "long.txt", "Note.md", "raw.bin"]);
    assert_eq!((list["files"][0]["folder"].clone(), list["more"].clone()), (json!(true), json!(false)));
    let rest = done(&na, "folder_files", json!({"id": id, "after": "long.txt"}));
    assert_eq!(rest["files"][0]["name"], "Note.md");
    let sea = done(&na, "folder_files", json!({"id": id, "path": "Sea"}));
    assert_eq!(sea["files"].as_array().unwrap().len(), 2);

    assert_eq!(done(&na, "folder_text", json!({"id": id, "path": "Note.md"}))["text"], "waves \u{1F98B}");
    assert_eq!(done(&na, "folder_sound", json!({"id": id, "path": "long.txt", "from": 1_u64 << 40}))["data"], "");
    let two = done(&na, "folder_apart", json!({"id": id, "path": "Note.md", "other": "long.txt"}));
    assert_eq!((&two["same"], two["alike"]["of"].as_u64() > Some(1000)), (&json!(false), true));
    let long = done(&na, "folder_text", json!({"id": id, "path": "long.txt"}));
    assert_eq!((long["cut"].clone(), long["text"].as_str().unwrap().len()), (json!(true), 256 << 10));
    assert_eq!(wait(&na, "folder_text", json!({"id": id, "path": "raw.bin"}))["ok"], false);

    for path in ["Sea/blue.png", "Sea/red.jpg"] {
        let got = done(&na, "folder_picture", json!({"id": id, "path": path, "side": 64}));
        assert!(got["jpeg"].as_str().unwrap().starts_with("/9j/"), "{path}");
    }
    let pile = done(&na, "folder_pile", json!({"id": id}));
    assert_eq!(pile["paths"].as_array().unwrap().len(), 2);

    let outside = a.dir.path().join("secret.txt");
    for path in ["../secret.txt", "Sea/../../secret.txt", outside.to_str().unwrap()] {
        for cmd in ["folder_text", "folder_apart", "folder_sound", "folder_files", "folder_show", "folder_picture"] {
            na.refused(cmd, json!({"id": id, "path": path, "side": 64}));
        }
    }
}

#[test]
fn a_device_that_only_receives_keeps_what_is_deleted_and_can_take_part_again() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let (x, y) = (place(&a, "art"), b.dir.path().join("Art"));
    fs::write(x.join("note.md"), "one").unwrap();
    fs::write(x.join("stays.md"), "two").unwrap();
    fs::write(x.join("skipped.tmp"), "three").unwrap();
    let made = done(&na, "folder_add", json!({"path": x, "mode": "same", "name": "Art", "with": [na.other()]}));
    let id = made["id"].as_str().unwrap().to_owned();
    let offer = nb.event("folder_offer", |o| o["id"] == id.as_str());
    assert_eq!(offer["receives"], false);
    done(&nb, "folder_accept", json!({"id": id, "path": y, "receive": true, "leave_out": ["*.tmp"]}));
    until("both came", || (text(&y.join("note.md")).is_some() && text(&y.join("stays.md")).is_some()).then_some(()));
    until("it is said there", || (state(&na, &id)["with"][0]["receives"] == true).then_some(()));
    assert_eq!(state(&nb, &id)["receives"], true);

    fs::remove_file(x.join("note.md")).unwrap();
    fs::write(y.join("mine.md"), "here only").unwrap();
    until("two are only here", || (state(&nb, &id)["extra"] == 2).then_some(()));
    assert_eq!(text(&y.join("note.md")).as_deref(), Some("one"));
    assert!(!x.join("mine.md").exists() && !y.join("skipped.tmp").exists());

    done(&nb, "folder_receive", json!({"id": id, "on": false}));
    until("they go to all", || {
        (text(&x.join("note.md")).as_deref() == Some("one") && text(&x.join("mine.md")).is_some()).then_some(())
    });
}

#[test]
fn what_happened_can_be_put_back_and_only_the_files_that_were_named() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let (x, y) = (place(&a, "art"), b.dir.path().join("Art"));
    for n in ["one.md", "two.md"] {
        fs::write(x.join(n), n).unwrap();
    }
    let id = share(&na, &nb, &x, &y, "same");
    fs::remove_file(x.join("one.md")).unwrap();
    fs::remove_file(x.join("two.md")).unwrap();
    until("gone on both", || (!y.join("one.md").exists() && !y.join("two.md").exists()).then_some(()));
    let entry = until("the list says it", || {
        let all = done(&na, "folder_diary", json!({"id": id}))["entries"].clone();
        all.as_array().unwrap().iter().find(|e| e["deleted"] == 2 && e["back"].as_u64() >= Some(2)).cloned()
    });
    assert_eq!(entry["device"], "here");
    let files = done(&na, "folder_happened", json!({"id": id, "n": entry["n"]}))["files"].clone();
    assert!(files.as_array().unwrap().iter().any(|q| q["path"] == "one.md" && q["what"] == "deleted" && q["back"] == true));
    // Names that make no sense are never read as "all of them".
    for only in [json!([]), json!([7]), json!("one.md")] {
        na.refused("folder_put_back", json!({"id": id, "n": entry["n"], "only": only}));
    }
    let r = done(&na, "folder_put_back", json!({"id": id, "n": entry["n"], "only": ["one.md"]}));
    assert_eq!((r["back"].as_u64(), r["since"].as_u64()), (Some(1), Some(0)), "{r}");
    until("back on both", || (x.join("one.md").exists() && text(&y.join("one.md")).as_deref() == Some("one.md")).then_some(()));
    assert!(!x.join("two.md").exists() && !y.join("two.md").exists());
}

#[test]
fn a_moved_folder_is_not_a_deleted_one_and_goes_on_from_its_new_place() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let (x, y) = (place(&a, "art"), b.dir.path().join("Art"));
    fs::write(x.join("note.md"), "one").unwrap();
    let id = share(&na, &nb, &x, &y, "same");
    let (new, other) = (a.dir.path().join("moved"), place(&a, "other"));
    let still = wait(&na, "folder_moved", json!({"id": id, "path": x}));
    assert_eq!(still["error"], "It still lies where it was.");
    // Windows moves no folder in which a file is open, and the service keeps two open: so with Joy Portal closed.
    drop(na);
    until("moved", || fs::rename(&x, &new).ok());
    let na = a.start();
    until("it is missed", || (state(&na, &id)["now"]["is"] == "not_found").then_some(()));
    assert_eq!(text(&y.join("note.md")).as_deref(), Some("one"));
    let wrong = wait(&na, "folder_moved", json!({"id": id, "path": other}));
    assert_eq!(wrong["error"], "That is another folder. Choose the one that was moved.");
    done(&na, "folder_moved", json!({"id": id, "path": new}));
    fs::write(new.join("after.md"), "two").unwrap();
    until("it goes on", || (text(&y.join("after.md")).as_deref() == Some("two")).then_some(()));
    assert_eq!(text(&y.join("note.md")).as_deref(), Some("one"));
}

/// Before something is deleted in the file pages, they say on which of his devices it would go as well.
#[test]
fn the_file_pages_know_who_else_has_it() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    for d in [&a, &b] {
        let bin = d.dir.path().join("bin");
        fs::create_dir_all(&bin).unwrap();
        *d.shell.bin.lock().unwrap() = Some(bin);
    }
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let (both, given) = (a.shell.share.join("Both"), a.shell.share.join("Given"));
    for dir in [&both, &given] {
        fs::create_dir_all(dir).unwrap();
        fs::write(dir.join("note.md"), "one").unwrap();
    }
    fs::write(a.shell.share.join("alone.md"), "one").unwrap();
    share(&na, &nb, &both, &b.shell.share.join("Both"), "same");
    share(&na, &nb, &given, &b.shell.share.join("Given"), "give");
    let ask = |n: &Node, path: &Path| {
        let said = n.ok("files_bin_ask", json!({"items": [path.to_string_lossy()]}));
        (said["in_kept"].clone(), said["others"].clone(), said["reaches"].as_array().unwrap().len())
    };
    assert_eq!(ask(&na, &both.join("note.md")), (json!(true), json!(["Phone"]), 2));
    assert_eq!(ask(&nb, &b.shell.share.join("Both/note.md")), (json!(true), json!(["Desk"]), 2));
    assert_eq!(ask(&na, &given.join("note.md")).1, json!(["Phone"]));
    // A safe copy of another's folder: what is deleted in it goes nowhere.
    assert_eq!(ask(&nb, &b.shell.share.join("Given/note.md")), (json!(false), json!([]), 1));
    assert_eq!(ask(&na, &a.shell.share.join("alone.md")).0, json!(false));
}
