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
