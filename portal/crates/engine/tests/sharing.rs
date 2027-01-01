//! Files for another app, by a pretend share sheet, over two real engines on loopback. Made-up files only.

mod common;

use std::{
    fs,
    path::{Path, PathBuf},
    sync::{Arc, atomic::Ordering},
    time::Duration,
};

use common::*;
use serde_json::{Value, json};

fn device(name: &'static str, sheet: bool) -> (Device, Arc<Sheet>) {
    let d = Device::new(name);
    let bin = d.dir.path().join("gives-back");
    fs::create_dir_all(&bin).unwrap();
    fs::create_dir_all(d.inbox()).unwrap();
    *d.shell.bin.lock().unwrap() = Some(bin);
    let shown = Arc::new(Sheet::default());
    *d.shell.sheet.lock().unwrap() = sheet.then(|| shown.clone());
    (d, shown)
}

fn text(p: &Path) -> String {
    p.to_string_lossy().into_owned()
}

fn resolved(p: &Path) -> PathBuf {
    let real = fs::canonicalize(p).unwrap();
    PathBuf::from(text(&real).trim_start_matches(r"\\?\"))
}

fn there(n: &Node, path: &Path) -> Value {
    json!({"device": n.other(), "path": text(path)})
}

fn news(n: &Node, job: &Value) -> Vec<Value> {
    let all = n.events.lock().unwrap();
    all.iter().filter(|e| e["name"] == "files_job" && e["data"]["job"] == *job).map(|e| e["data"].clone()).collect()
}

fn end(n: &Node, job: &Value) -> Value {
    for _ in 0..1200 {
        if let Some(j) = news(n, job).into_iter().find(|j| j["state"] != "moving") {
            return j;
        }
        std::thread::sleep(Duration::from_millis(50));
    }
    panic!("it never ended: {:?}", news(n, job).last());
}

/// The folders where fetched things wait.
fn waiting(d: &Device) -> Vec<PathBuf> {
    fs::read_dir(d.data().join("files-share")).into_iter().flatten().map(|e| e.unwrap().path()).collect()
}

#[test]
fn files_here_go_to_the_sheet_where_they_lie_and_nothing_else_does() {
    let (a, sheet) = device("Phone", true);
    let (b, _) = device("Desk", false);
    let share = resolved(&a.shell.share);
    let (one, two) = (share.join("Claude test 1.txt"), share.join("Claude test 2.png"));
    fs::write(&one, "1").unwrap();
    fs::write(&two, "2").unwrap();
    fs::create_dir(share.join("Claude test folder")).unwrap();
    fs::write(a.dir.path().join("Claude test outside.txt"), "no").unwrap();
    let (na, nb) = (a.start(), b.start());
    assert!(na.ok("files_home", json!({}))["can"].as_array().unwrap().contains(&json!("share")));
    assert!(!nb.ok("files_home", json!({}))["can"].as_array().unwrap().contains(&json!("share")));

    let own = fs::read_dir(a.data()).unwrap().map(|e| e.unwrap().path()).find(|p| p.is_file()).unwrap();
    for bad in [
        share.join("Claude test folder"),
        share.join("Claude test gone.txt"),
        share.join("../Claude test outside.txt"),
        a.dir.path().join("Claude test outside.txt"),
        own,
        PathBuf::new(),
    ] {
        na.refused("app_share_files", json!({"files": [text(&one), text(&bad)]}));
    }
    na.refused("app_share_files", json!({"files": []}));
    na.refused("app_share_files", json!({}));
    na.refused("app_share_files", json!({"job": "0123456789abcdef"}));
    na.refused("app_share_files", json!({"files": [{"device": "00", "path": text(&one)}]}));
    nb.refused("app_share_files", json!({"files": [text(&one)]}));
    assert!(sheet.opened.lock().unwrap().is_empty());

    let here = json!({"device": "here", "path": text(&two)});
    assert_eq!(na.ok("app_share_files", json!({"files": [text(&one), here, text(&one)]})), json!({"shared": true}));
    assert_eq!(*sheet.opened.lock().unwrap(), [vec![one, two]]);
    assert!(waiting(&a).is_empty());
}

#[test]
fn files_of_another_device_are_fetched_first_and_he_keeps_nothing_of_it() {
    let ((a, sheet), (b, _)) = (device("Phone", true), device("Desk", false));
    let (to, from) = (resolved(&a.shell.share), resolved(&b.shell.share));
    let film = from.join("Claude test.mp4");
    let bytes = write_random(&film, 9 << 20);
    fs::create_dir(from.join("Claude test folder")).unwrap();
    fs::write(from.join("Claude test folder/Claude test.mp4"), "the other").unwrap();
    let same = from.join("Claude test folder/Claude test.mp4");
    let here = to.join("Claude test here.txt");
    fs::write(&here, "here").unwrap();
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    na.refused("app_share_files", json!({"files": [there(&na, &film)]}));
    mine(&na, &nb);
    let home = na.ok("files_home", json!({"device": na.other()}));
    assert!(home["can"].as_array().unwrap().contains(&json!("share")), "{home}");
    let home = nb.ok("files_home", json!({"device": nb.other()}));
    assert!(!home["can"].as_array().unwrap().contains(&json!("share")), "{home}");

    // A folder over there, or what its explorer does not show, and nothing is fetched.
    for bad in [from.join("Claude test folder"), b.dir.path().join("identity"), from.join("Claude test gone.txt")] {
        let reply = na.ask("app_share_files", json!({"files": [there(&na, &film), there(&na, &bad)]}));
        // A folder is known by its size before the first byte of anything comes.
        assert!(!bad.is_dir() || reply["ok"] == false || end(&na, &reply["data"]["job"])["done"] == 0, "{reply}");
        if reply["ok"] == true {
            assert_eq!(end(&na, &reply["data"]["job"])["state"], "failed", "{bad:?}");
        }
        assert!(waiting(&a).is_empty(), "{bad:?}");
    }
    assert!(sheet.opened.lock().unwrap().is_empty());

    let job = na.ok("app_share_files", json!({"files": [there(&na, &film), there(&na, &same), text(&here)]}))["job"].clone();
    let done = end(&na, &job);
    assert_eq!((&done["what"], &done["state"], &done["shared"]), (&json!("share"), &json!("done"), &json!(true)), "{done}");
    for one in news(&na, &job) {
        assert!(one["undo"].is_null() && one["again"].is_null() && !one.to_string().contains("files-share"), "{one}");
    }
    let opened = sheet.opened.lock().unwrap().clone();
    assert_eq!((opened.len(), opened[0].len(), &opened[0][0]), (1, 3, &here), "{opened:?}");
    let got: Vec<Vec<u8>> = opened[0][1..].iter().map(|p| fs::read(p).unwrap()).collect();
    assert!(got.contains(&bytes) && got.contains(&b"the other".to_vec()));
    // Nothing of it in his folders, nothing to take back or carry on, and no page can look into where it waits.
    assert_eq!(fs::read_dir(&to).unwrap().count(), 1);
    let held = opened[0][1].parent().unwrap();
    na.ask("files_undo", json!({"undo": job}));
    assert!(opened[0].iter().all(|f| f.is_file()), "an undo touched what is shared");
    assert_eq!(fs::read_dir(a.dir.path().join("gives-back")).unwrap().count(), 0);
    na.refused("files_again", json!({"id": job}));
    na.refused("files_list", json!({"path": text(held)}));
    na.refused("files_put", json!({"from": [there(&na, &film)], "to": {"device": "here", "path": text(held)}, "how": "copy"}));
    nb.refused("files_put", json!({"from": [text(&film)], "to": {"device": nb.other(), "path": text(held)}, "how": "copy"}));
    assert!(na.ok("files_unfinished", json!({}))["unfinished"].as_array().unwrap().is_empty());
    assert!(film.exists() && !nb.events.lock().unwrap().iter().any(|e| e["name"] == "files_job"));
    // Once more, as long as it is there.
    assert_eq!(na.ok("app_share_files", json!({"job": job})), json!({"shared": true}));
    assert_eq!(sheet.opened.lock().unwrap()[1], opened[0]);
    fs::remove_file(&opened[0][1]).unwrap();
    na.refused("app_share_files", json!({"job": job}));
}

#[test]
fn no_sheet_jumps_at_him_when_he_is_elsewhere_or_has_stopped_it() {
    let ((a, sheet), (b, _)) = (device("Phone", true), device("Desk", false));
    let film = resolved(&b.shell.share).join("Claude test.mp4");
    write_random(&film, 40 << 20);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let begin = || na.ok("app_share_files", json!({"files": [there(&na, &film)]}))["job"].clone();

    let job = begin();
    na.ok("files_cancel", json!({"job": job}));
    let done = end(&na, &job);
    assert_eq!(done["state"], "stopped", "{done}");
    na.refused("app_share_files", json!({"job": job}));
    assert!(sheet.opened.lock().unwrap().is_empty());

    sheet.away.store(true, Ordering::SeqCst);
    let job = begin();
    let done = end(&na, &job);
    assert_eq!((&done["state"], &done["shared"]), (&json!("done"), &json!(false)), "{done}");
    na.refused("app_share_files", json!({"job": job}));
    assert!(sheet.opened.lock().unwrap().is_empty());
    sheet.away.store(false, Ordering::SeqCst);
    assert_eq!(na.ok("app_share_files", json!({"job": job})), json!({"shared": true}));
    assert_eq!(fs::read(&sheet.opened.lock().unwrap()[0][0]).unwrap().len(), 40 << 20);
}

#[test]
fn closing_while_it_is_fetched_leaves_nothing_to_ask_him_about() {
    let ((a, sheet), (b, _)) = (device("Phone", true), device("Desk", false));
    let film = resolved(&b.shell.share).join("Claude test.mp4");
    write_random(&film, 60 << 20);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let job = na.ok("app_share_files", json!({"files": [there(&na, &film)]}))["job"].clone();
    drop(na);
    let na = a.start();
    assert!(na.ok("files_home", json!({}))["unfinished"].is_null());
    assert!(na.ok("files_unfinished", json!({}))["unfinished"].as_array().unwrap().is_empty());
    na.other();
    na.refused("files_again", json!({"id": job}));
    na.refused("app_share_files", json!({"job": job}));
    assert!(sheet.opened.lock().unwrap().is_empty(), "the test was too slow to close in the middle");
}
