//! The file explorer's pages through the engine: only the owner's chosen folders, and nothing written into them.

mod common;

use std::fs;

use common::*;
use serde_json::{Value, json};

fn names(list: &Value) -> Vec<&str> {
    list.as_array().unwrap().iter().map(|i| i["name"].as_str().unwrap()).collect()
}

#[test]
fn his_folders_answer_and_nothing_else_does() {
    let a = Device::new("Desk");
    fs::create_dir_all(a.inbox()).unwrap();
    fs::write(a.inbox().join("came.png"), "1").unwrap();
    fs::write(a.shell.share.join("mine.txt"), "22").unwrap();
    fs::write(a.dir.path().join("secret.txt"), "3").unwrap();
    let n = a.start();

    let home = n.ok("files_home", json!({"device": "here"}));
    let folders = home["folders"].as_array().unwrap();
    assert_eq!(folders.iter().map(|f| f["count"].as_u64().unwrap()).collect::<Vec<_>>(), [1, 1]);
    assert_eq!(folders[1]["name"], "Share");
    let mut recent = names(&home["recent"]);
    recent.sort_unstable();
    assert_eq!(recent, ["came.png", "mine.txt"]);
    assert_eq!(home["recent"][0]["on"].as_array().unwrap().len(), 1);
    assert_eq!(n.ok("files_kinds", json!({}))["kinds"]["picture"], 1);

    let list = |p: &std::path::Path| json!({"path": p.to_string_lossy()});
    assert_eq!(names(&n.ok("files_list", list(&a.shell.share))["items"]), ["mine.txt"]);
    n.refused("files_list", list(a.dir.path()));
    n.refused("files_list", list(&a.shell.share.join("..")));
    let said = n.ask("files_dance", json!({}));
    assert_eq!(said["error"], "This version of Joy Portal cannot do that.");

    // What it remembers lies with the engine's own things.
    assert!(a.dir.path().join("data").join("files-index").is_file());
    for dir in [a.inbox(), a.shell.share.clone()] {
        assert_eq!(fs::read_dir(dir).unwrap().count(), 1);
    }
}

#[test]
fn another_receive_folder_counts_at_once_and_a_restart_remembers() {
    let a = Device::new("Desk");
    let other = a.dir.path().join("other");
    fs::create_dir_all(&other).unwrap();
    fs::write(other.join("new.pdf"), "1").unwrap();
    let n = a.start();
    assert_eq!(names(&n.ok("files_home", json!({}))["recent"]).len(), 0);
    n.ok("receive_folder", json!({"path": other.to_string_lossy()}));
    let first = n.ok("files_home", json!({}));
    assert_eq!(names(&first["recent"]), ["new.pdf"]);
    drop(n);
    let n = a.start();
    let again = n.ok("files_home", json!({}));
    assert_eq!(names(&again["recent"]), ["new.pdf"]);
    assert_eq!(again["as_of"], first["as_of"], "from the index, not walked again");
}

#[test]
fn small_pictures_go_by_short_name_and_leave_with_their_folder() {
    let a = Device::new("Desk");
    fs::create_dir_all(a.inbox()).unwrap();
    let file = a.inbox().join("came.png");
    fs::write(&file, "1").unwrap();
    let ask = json!({"path": file.to_string_lossy(), "side": 240});
    let data = a.dir.path().join("data");
    let kept = || fs::read_dir(data.join("previews")).unwrap().count();
    let made = |n: &Node| {
        for _ in 0..200 {
            if let Some(name) = n.ok("files_preview", ask.clone())["file"].as_str() {
                return name.to_string();
            }
            std::thread::sleep(std::time::Duration::from_millis(20));
        }
        panic!("no picture came");
    };

    let n = a.start();
    let name = made(&n);
    assert_eq!(joyportal_engine::preview(&data, &name).unwrap(), (b"240 came.png".to_vec(), "image/jpeg"));
    let note = name.replace(".jpg", ".json");
    for no in ["", "..", "../settings.json", "files-index", note.as_str(), &format!("../previews/{name}"), &name.to_uppercase()] {
        assert!(joyportal_engine::preview(&data, no).is_none(), "{no}");
    }
    // Another folder: at once, without the explorer being asked anything.
    let other = a.dir.path().join("other");
    fs::create_dir_all(&other).unwrap();
    n.ok("receive_folder", json!({"path": other.to_string_lossy()}));
    assert_eq!(kept(), 0);
    n.ok("receive_folder", json!({"path": a.inbox().to_string_lossy()}));
    made(&n);
    drop(n);

    // Changed while Portal was closed: gone at the first look.
    fs::write(data.join("settings.json"), json!({"receive_dir": other.to_string_lossy()}).to_string()).unwrap();
    let n = a.start();
    n.ok("files_home", json!({}));
    assert_eq!(kept(), 0);
}

#[test]
fn without_a_bin_nothing_is_changed() {
    let a = Device::new("Desk");
    fs::write(a.shell.share.join("mine.txt"), "1").unwrap();
    let n = a.start();
    assert_eq!(n.ok("files_home", json!({}))["can"], json!([]));
    let share = a.shell.share.to_string_lossy();
    n.refused("files_new_folder", json!({"path": share, "name": "New"}));
    n.refused("files_put", json!({"from": [a.shell.share.join("mine.txt").to_string_lossy()], "to": share, "how": "copy"}));
    assert_eq!(fs::read_dir(&a.shell.share).unwrap().count(), 1);
}

#[test]
fn files_are_put_and_taken_back_and_a_drop_from_outside_needs_its_ticket() {
    let a = Device::new("Desk");
    let bin = a.dir.path().join("bin");
    fs::create_dir_all(&bin).unwrap();
    fs::create_dir_all(a.inbox()).unwrap();
    *a.shell.bin.lock().unwrap() = Some(bin.clone());
    let (mine, outside) = (a.shell.share.join("mine.txt"), a.dir.path().join("outside.txt"));
    fs::write(&mine, "mine").unwrap();
    fs::write(&outside, "outside").unwrap();
    let n = a.start();
    assert!(n.engine.drop_ticket(vec![outside.clone()]).is_none(), "no file page was opened yet");
    assert!(n.ok("files_home", json!({}))["can"].as_array().unwrap().contains(&json!("undo")));

    let text = |p: &std::path::Path| p.to_string_lossy().into_owned();
    let put = |args: Value| {
        let job = n.ok("files_put", args)["job"].clone();
        n.event("files_job", |d| d["job"] == job && d["state"] == "done")
    };
    let done = put(json!({"from": [text(&mine)], "to": text(&a.inbox()), "how": "copy"}));
    let copy = a.inbox().join("mine.txt");
    assert_eq!(fs::read_to_string(&copy).unwrap(), "mine");
    assert_eq!(n.ok("files_undo", json!({"undo": done["undo"]}))["back"], 1);
    assert!(mine.is_file() && !copy.exists() && bin.join("mine.txt").is_file());

    // A page cannot name what lies outside; the window's ticket can, once.
    let to = text(&a.shell.share);
    n.refused("files_put", json!({"from": [text(&outside)], "to": to, "how": "copy"}));
    let ticket = n.engine.drop_ticket(vec![outside.clone()]).unwrap();
    put(json!({"ticket": ticket, "to": to, "how": "copy"}));
    assert_eq!(fs::read_to_string(a.shell.share.join("outside.txt")).unwrap(), "outside");
    assert!(outside.is_file());
    n.refused("files_put", json!({"ticket": ticket, "to": to, "how": "copy"}));
    assert!(a.dir.path().join("data").join("files-jobs").is_dir());
}
