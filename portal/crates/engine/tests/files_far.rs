//! The file explorer on another own device, over two real engines on loopback. Made-up files only.

mod common;

use std::{
    fs,
    path::{Path, PathBuf},
    time::Duration,
};

use common::*;
use serde_json::{Value, json};

/// A device whose bin gives back what it took, and what it shows.
fn device(name: &'static str) -> Device {
    let d = Device::new(name);
    let bin = d.dir.path().join("gives-back");
    fs::create_dir_all(&bin).unwrap();
    fs::create_dir_all(d.inbox()).unwrap();
    *d.shell.bin.lock().unwrap() = Some(bin);
    d
}

fn text(p: &Path) -> String {
    p.to_string_lossy().into_owned()
}

fn names(list: &Value) -> Vec<&str> {
    list.as_array().unwrap().iter().map(|i| i["name"].as_str().unwrap()).collect()
}

fn there(dir: &Path) -> Vec<String> {
    let mut all: Vec<String> =
        fs::read_dir(dir).unwrap().map(|e| e.unwrap().file_name().into_string().unwrap()).collect();
    all.sort();
    all
}

fn begin(n: &Node, from: &[&PathBuf], to: &Path, how: &str) -> Value {
    let from: Vec<Value> = from.iter().map(|p| json!({"device": "here", "path": text(p)})).collect();
    n.ok("files_put", json!({"from": from, "to": {"device": n.other(), "path": text(to)}, "how": how}))
}

fn end(n: &Node, put: &Value) -> Value {
    let news = || -> Vec<Value> {
        let all = n.events.lock().unwrap();
        all.iter().filter(|e| e["name"] == "files_job" && e["data"]["job"] == put["job"]).map(|e| e["data"].clone()).collect()
    };
    for _ in 0..1200 {
        if let Some(j) = news().into_iter().find(|j| j["state"] != "moving") {
            return j;
        }
        std::thread::sleep(Duration::from_millis(50));
    }
    panic!("it never ended; the last news: {:?}; devices: {:?}", news().last(), n.devices());
}

fn resolved(p: &Path) -> PathBuf {
    let real = fs::canonicalize(p).unwrap();
    PathBuf::from(text(&real).trim_start_matches(r"\\?\"))
}

#[test]
fn looking_at_an_own_device_shows_what_its_own_page_shows() {
    let (a, b) = (device("Phone"), device("Desk"));
    let share = resolved(&b.shell.share);
    fs::create_dir_all(share.join("Art/deep")).unwrap();
    fs::write(share.join("Art/sea.png"), "1").unwrap();
    fs::write(b.dir.path().join("secret.txt"), "2").unwrap();
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    let desk = na.other();
    // A guest sees nothing this way, also when only one of the two says "mine".
    na.refused("files_home", json!({"device": desk}));
    na.ok("set_mine", json!({"id": desk, "mine": true}));
    na.refused("files_home", json!({"device": desk}));
    mine(&na, &nb);

    let home = na.ok("files_home", json!({"device": desk}));
    assert_eq!(names(&home["folders"]), ["in", "Share"]);
    assert_eq!(home["can"], json!(["copy", "copy_out", "move_out"]));
    assert!(na.ok("files_home", json!({}))["can"].as_array().unwrap().contains(&json!("fetch")));
    assert_eq!(home["recent"][0]["on"], json!([desk]));
    let art = share.join("Art");
    let list = na.ok("files_list", json!({"device": desk, "path": text(&art)}));
    assert_eq!((names(&list["items"]), names(&list["folders"])), (vec!["sea.png"], vec!["deep"]));
    assert_eq!(names(&na.ok("files_folders", json!({"device": desk, "path": text(&share)}))["folders"]), ["Art"]);
    assert_eq!(na.ok("files_kinds", json!({"device": desk}))["kinds"]["picture"], 1);
    for bad in [b.dir.path().join("secret.txt"), b.dir.path().to_path_buf(), b.data(), share.join("..")] {
        na.refused("files_list", json!({"device": desk, "path": text(&bad)}));
    }
    // Whether what was listed is still so: one short number, and another one when something came, changed or went.
    let seen = |path: &str| na.ok("files_seen", json!({"device": desk, "path": path}))["print"].as_str().unwrap().to_owned();
    assert_eq!(list["print"], seen(&text(&art)).as_str());
    assert_eq!(home["print"], seen("").as_str());
    fs::write(art.join("Claude test.txt"), "new").unwrap();
    let with = seen(&text(&art));
    assert_ne!(list["print"], with.as_str());
    assert_eq!(na.ok("files_list", json!({"device": desk, "path": text(&art)}))["print"], with.as_str());
    until("the newest files show it too", || (seen("") != home["print"].as_str().unwrap()).then_some(()));
    fs::remove_file(art.join("Claude test.txt")).unwrap();
    assert_eq!(list["print"], seen(&text(&art)).as_str());
    na.refused("files_seen", json!({"device": desk, "path": text(b.dir.path())}));
    // Looking and putting, and nothing else.
    let sea = text(&art.join("sea.png"));
    for (cmd, args) in [
        ("files_bin", json!({"items": [sea]})),
        ("files_rename", json!({"path": sea, "name": "x.png"})),
        ("files_new_folder", json!({"path": text(&art), "name": "x"})),
        ("files_open", json!({"path": sea})),
        ("files_deleted", json!({})),
    ] {
        let mut args = args;
        args["device"] = desk.clone().into();
        na.refused(cmd, args);
    }
    na.refused("files_put", json!({"from": [{"device": desk, "path": sea}], "to": {"device": desk, "path": text(&share)}}));
    assert_eq!(there(&art), ["deep", "sea.png"]);

    // A small picture comes, by a short name of this device's own.
    let answer = na.ok("files_preview", json!({"device": desk, "path": sea, "side": 240}));
    assert_eq!(answer["wait"], true);
    let ready = na.event("files_preview_ready", |p| p["device"] == desk.as_str() && p["path"] == sea.as_str());
    assert_eq!(ready["side"], 240);

    nb.ok("set_mine", json!({"id": nb.other(), "mine": false}));
    until("the right is taken back", || {
        (na.ask("files_list", json!({"device": desk, "path": text(&art)}))["ok"] == false).then_some(())
    });
}

#[test]
fn a_move_into_a_folder_of_the_other_device_and_one_step_back() {
    let (a, b) = (device("Phone"), device("Desk"));
    let (from, to) = (resolved(&a.shell.share), resolved(&b.shell.share).join("Films"));
    fs::create_dir_all(&to).unwrap();
    fs::write(to.join("Claude test.mp4"), "his own").unwrap();
    let film = from.join("Claude test.mp4");
    let bytes = write_random(&film, 21 << 20);
    fs::create_dir_all(from.join("Trip/deep")).unwrap();
    fs::write(from.join("Trip/deep/one.txt"), "1").unwrap();
    let trip = from.join("Trip");
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    let args = json!({"from": [text(&film)], "to": {"device": na.other(), "path": text(&to)}});
    na.refused("files_put", args);
    mine(&na, &nb);

    let put = begin(&na, &[&film, &trip], &to, "move");
    assert_eq!(put["how"], "move");
    let done = end(&na, &put);
    assert_eq!((&done["state"], &done["count"], &done["failed"]), (&json!("done"), &json!(2), &json!([])), "{done}");
    assert_eq!(done["kept_both"], json!(["Claude test (2).mp4"]));
    assert_eq!((&done["done"], done["to"]["path"].as_str()), (&done["total"], Some(text(&to).as_str())));
    assert_eq!(there(&to), ["Claude test (2).mp4", "Claude test.mp4", "Trip"]);
    assert!(fs::read(to.join("Claude test (2).mp4")).unwrap() == bytes);
    assert_eq!(fs::read_to_string(to.join("Trip/deep/one.txt")).unwrap(), "1");
    assert!(!film.exists() && !trip.exists());
    assert_eq!(there(&a.dir.path().join("gives-back")), ["Claude test.mp4", "Trip"]);

    // Only together with the other device.
    let undo = json!({"undo": done["undo"]});
    drop(nb);
    until("the other device is gone", || (na.devices()[0]["state"] != "online").then_some(()));
    na.refused("files_undo", undo.clone());
    assert!(!film.exists(), "half a step back");
    let nb = b.start();
    na.other();
    let back = until("the step back", || {
        let said = na.ask("files_undo", undo.clone());
        (said["ok"] == true).then(|| said["data"].clone())
    });
    assert_eq!((&back["back"], &back["stayed"]), (&json!(2), &json!([])));
    assert!(fs::read(&film).unwrap() == bytes && trip.join("deep/one.txt").exists());
    assert_eq!(there(&to), ["Claude test.mp4"]);
    na.refused("files_undo", undo);
    drop(nb);
}

#[test]
fn not_into_what_it_does_not_show_and_not_out_of_what_this_one_does_not() {
    let (a, b) = (device("Phone"), device("Desk"));
    let (from, to) = (resolved(&a.shell.share), resolved(&b.shell.share));
    let good = from.join("good.txt");
    fs::write(&good, "1").unwrap();
    let secret = resolved(a.dir.path()).join("secret.txt");
    fs::write(&secret, "2").unwrap();
    fs::write(to.join("file.txt"), "3").unwrap();
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let put = |from: &Path, to: &Path| {
        na.ask("files_put", json!({"from": [{"path": text(from)}], "to": {"device": na.other(), "path": text(to)}, "how": "move"}))
    };
    for bad in [to.join(".."), resolved(b.dir.path()), b.data(), to.join("none"), to.join("file.txt"), to.join("../gives-back")] {
        assert_eq!(put(&good, &bad)["ok"], false, "{}", bad.display());
    }
    for bad in [secret, from.clone(), from.join("../secret.txt")] {
        assert_eq!(put(&bad, &to)["ok"], false, "{}", bad.display());
    }
    assert_eq!(na.ok("files_jobs", json!({}))["jobs"], json!([]), "what was refused is not under way");
    assert!(good.exists());
    assert_eq!(there(&to), ["file.txt"]);
}

#[test]
fn a_cut_in_the_middle_goes_on_and_arrives_whole() {
    let (a, b) = (device("Phone"), device("Desk"));
    let (from, to) = (resolved(&a.shell.share), resolved(&b.shell.share));
    let film = from.join("film.mp4");
    let bytes = write_random(&film, 90 << 20);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let put = begin(&na, &[&film], &to, "move");
    for part in [1u64, 3] {
        na.event("files_job", |j| j["job"] == put["job"] && j["done"].as_u64().unwrap() > part * (9 << 20));
        na.engine.cut_lines();
    }
    let done = end(&na, &put);
    assert_eq!((&done["state"], &done["failed"]), (&json!("done"), &json!([])), "{done}");
    assert!(fs::read(to.join("film.mp4")).unwrap() == bytes);
    assert_eq!(there(&to), ["film.mp4"]);
    assert!(!film.exists());
}

#[test]
fn a_restart_over_there_or_a_right_taken_back_leaves_the_original_and_nothing_half() {
    let (a, b) = (device("Phone"), device("Desk"));
    let (from, to) = (resolved(&a.shell.share), resolved(&b.shell.share));
    let film = from.join("film.mp4");
    write_random(&film, 160 << 20);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let moving = |n: &Node, put: &Value| {
        n.event("files_job", |j| j["job"] == put["job"] && j["done"].as_u64().unwrap() > 0);
    };
    let put = begin(&na, &[&film], &to, "move");
    moving(&na, &put);
    nb.ok("set_mine", json!({"id": nb.other(), "mine": false}));
    let done = end(&na, &put);
    assert_ne!(done["state"], "done", "{done}");
    assert!(film.exists());
    until("the half file is gone", || there(&to).is_empty().then_some(()));

    mine(&na, &nb);
    let put = begin(&na, &[&film], &to, "move");
    moving(&na, &put);
    drop(nb);
    let _nb = b.start();
    let done = end(&na, &put);
    assert_ne!(done["state"], "done", "{done}");
    assert!(film.exists());
    // It looks at its diary when its files are looked at first.
    na.other();
    until("the half file is gone", || {
        na.ask("files_home", json!({"device": na.other()}));
        there(&to).is_empty().then_some(())
    });
    std::thread::sleep(Duration::from_millis(200));
    assert!(there(&to).is_empty());
}

#[test]
fn a_move_that_was_cut_by_closing_the_app_is_told_once() {
    let (a, b) = (device("Phone"), device("Desk"));
    let (from, to) = (resolved(&a.shell.share), resolved(&b.shell.share));
    let film = from.join("Claude test.mp4");
    write_random(&film, 160 << 20);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    assert!(na.ok("files_home", json!({}))["unfinished"].is_null());
    let put = begin(&na, &[&film], &to, "move");
    na.event("files_job", |j| j["job"] == put["job"] && j["done"].as_u64().unwrap() > 0);
    drop(na);
    let na = a.start();
    let desk = na.other();
    let cut = na.ok("files_home", json!({}))["unfinished"].clone();
    assert_eq!(cut.as_array().unwrap().len(), 1, "{cut}");
    let one = &cut[0];
    assert_eq!((&one["first"], &one["count"], &one["what"]), (&json!("Claude test.mp4"), &json!(1), &json!("move")));
    assert_eq!((&one["to"]["device"], &one["undo"]), (&json!(desk), &put["job"]));
    assert!(film.exists());
    assert!(nb.ok("files_home", json!({"device": nb.other()}))["unfinished"].is_null(), "told to the other device");
    until("nothing half is left", || there(&to).iter().all(|n| !n.ends_with(".joypart")).then_some(()));
    // Until he was told, also after another start; and then no more.
    drop(na);
    let na = a.start();
    let still = na.ok("files_home", json!({}))["unfinished"].clone();
    assert_eq!((&still[0]["id"], &still[0]["undo"]), (&put["job"], &put["job"]));
    assert_eq!(na.ok("files_unfinished", json!({"seen": [put["job"]]}))["unfinished"], json!([]));
    assert!(na.ok("files_home", json!({}))["unfinished"].is_null());
}

fn want(n: &Node, from: &[&PathBuf], to: &Path, how: &str) -> Value {
    let from: Vec<Value> = from.iter().map(|p| json!({"device": n.other(), "path": text(p)})).collect();
    json!({"from": from, "to": {"device": "here", "path": text(to)}, "how": how})
}

#[test]
fn from_the_other_device_into_a_folder_here_and_one_step_back() {
    let (a, b) = (device("Phone"), device("Desk"));
    let (to, from) = (resolved(&a.shell.share), resolved(&b.shell.share));
    let film = from.join("Claude test.mp4");
    let bytes = write_random(&film, 21 << 20);
    fs::create_dir_all(from.join("Trip/deep")).unwrap();
    fs::write(from.join("Trip/deep/one.txt"), "1").unwrap();
    let trip = from.join("Trip");
    fs::write(to.join("Claude test.mp4"), "his own").unwrap();
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    na.refused("files_put", want(&na, &[&film], &to, "copy"));
    mine(&na, &nb);

    let put = na.ok("files_put", want(&na, &[&film, &trip], &to, "copy"));
    assert_eq!(put["how"], "copy");
    let done = end(&na, &put);
    assert_eq!((&done["state"], &done["count"], &done["failed"]), (&json!("done"), &json!(2), &json!([])), "{done}");
    assert_eq!((&done["from"]["device"], &done["to"]), (&json!(na.other()), &json!({"device": "here", "path": text(&to)})));
    assert!(film.exists() && trip.exists());
    assert_eq!(there(&to), ["Claude test (2).mp4", "Claude test.mp4", "Trip"]);
    na.ok("files_undo", json!({"undo": done["undo"]}));
    assert!(film.exists() && trip.exists());
    assert_eq!(there(&to), ["Claude test.mp4"]);
    na.refused("files_undo", json!({"undo": done["undo"]}));

    let bin = b.dir.path().join("gives-back");
    assert!(there(&bin).is_empty());
    for old in there(&a.dir.path().join("gives-back")) {
        let old = a.dir.path().join("gives-back").join(old);
        if old.is_dir() { fs::remove_dir_all(old).unwrap() } else { fs::remove_file(old).unwrap() }
    }
    let put = na.ok("files_put", want(&na, &[&film, &trip], &to, "move"));
    let done = end(&na, &put);
    assert_eq!((&done["state"], &done["count"], &done["failed"]), (&json!("done"), &json!(2), &json!([])), "{done}");
    assert!(!film.exists() && !trip.exists());
    assert_eq!(there(&bin), ["Claude test.mp4", "Trip"]);
    assert!(fs::read(to.join("Claude test (2).mp4")).unwrap() == bytes);
    // The other page is told nothing of a job it did not begin.
    assert!(!nb.events.lock().unwrap().iter().any(|e| e["name"] == "files_job"));
    let back = na.ok("files_undo", json!({"undo": done["undo"]}));
    assert_eq!(back["stayed"], json!([]));
    assert!(fs::read(&film).unwrap() == bytes && trip.join("deep/one.txt").exists());
    assert_eq!(there(&to), ["Claude test.mp4"]);
}

#[test]
fn what_cannot_go_into_the_bin_over_there_stays_and_is_said() {
    let (a, b) = (device("Phone"), device("Desk"));
    let (to, from) = (resolved(&a.shell.share), resolved(&b.shell.share));
    let film = from.join("Claude test.mp4");
    let bytes = write_random(&film, 3 << 20);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    // A bin that is gone: nothing can be put in it.
    let bin = b.dir.path().join("gives-back");
    fs::remove_dir(&bin).unwrap();
    let done = end(&na, &na.ok("files_put", want(&na, &[&film], &to, "move")));
    assert_eq!((&done["state"], done["failed"].as_array().unwrap().len()), (&json!("done"), 1), "{done}");
    assert!(done["failed"][0]["why"].as_str().unwrap().contains("the original stays"), "{done}");
    assert!(fs::read(&film).unwrap() == bytes && fs::read(to.join("Claude test.mp4")).unwrap() == bytes);
    drop(nb);
}

#[test]
fn nothing_is_fetched_that_it_does_not_show_and_nothing_undone_that_was_not_asked_for() {
    let (a, b) = (device("Phone"), device("Desk"));
    let (to, from) = (resolved(&a.shell.share), resolved(&b.shell.share));
    let good = from.join("good.txt");
    fs::write(&good, "1").unwrap();
    fs::write(to.join("file.txt"), "2").unwrap();
    let secret = resolved(b.dir.path()).join("secret.txt");
    fs::write(&secret, "3").unwrap();
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    for how in ["copy", "move"] {
        for bad in [secret.clone(), from.clone(), from.join("../secret.txt"), b.data(), from.join("none")] {
            na.refused("files_put", want(&na, &[&bad], &to, how));
        }
        for bad in [to.join(".."), a.data(), to.join("none"), to.join("file.txt")] {
            na.refused("files_put", want(&na, &[&good], &bad, how));
        }
    }
    na.refused("files_put", want(&na, &[&good], &to, "link"));
    let mut two = want(&na, &[&good], &to, "copy");
    two["from"].as_array_mut().unwrap().push(json!({"device": "here", "path": text(&to.join("file.txt"))}));
    na.refused("files_put", two);
    assert_eq!(na.ok("files_jobs", json!({}))["jobs"], json!([]), "what was refused is not under way");
    assert_eq!((there(&from), there(&to)), (vec!["good.txt".to_string()], vec!["file.txt".to_string()]));
    assert!(na.ok("files_home", json!({}))["unfinished"].is_null());
}

#[test]
fn fetching_goes_on_after_a_cut_and_stops_when_he_says_so() {
    let (a, b) = (device("Phone"), device("Desk"));
    let (to, from) = (resolved(&a.shell.share), resolved(&b.shell.share));
    let film = from.join("film.mp4");
    let bytes = write_random(&film, 90 << 20);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let under_way = |put: &Value, over: u64| {
        na.event("files_job", |j| j["job"] == put["job"] && j["done"].as_u64().unwrap() > over);
    };
    let put = na.ok("files_put", want(&na, &[&film], &to, "move"));
    under_way(&put, 0);
    na.ok("files_cancel", json!({"job": put["job"]}));
    let done = end(&na, &put);
    assert_eq!(done["state"], "stopped", "{done}");
    assert!(film.exists());
    until("nothing half is left", || there(&to).is_empty().then_some(()));

    let put = na.ok("files_put", want(&na, &[&film], &to, "move"));
    under_way(&put, 9 << 20);
    na.engine.cut_lines();
    let done = end(&na, &put);
    assert_eq!((&done["state"], &done["failed"]), (&json!("done"), &json!([])), "{done}");
    assert!(fs::read(to.join("film.mp4")).unwrap() == bytes && !film.exists());
    assert_eq!(there(&to), ["film.mp4"]);
}

#[test]
fn either_device_started_anew_in_the_middle_leaves_the_original() {
    let (a, b) = (device("Phone"), device("Desk"));
    let (to, from) = (resolved(&a.shell.share), resolved(&b.shell.share));
    let film = from.join("Claude test.mp4");
    write_random(&film, 160 << 20);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let under_way = |n: &Node, put: &Value| {
        n.event("files_job", |j| j["job"] == put["job"] && j["done"].as_u64().unwrap() > 0);
    };
    let half_gone = || until("nothing half is left", || there(&to).is_empty().then_some(()));
    let put = na.ok("files_put", want(&na, &[&film], &to, "move"));
    under_way(&na, &put);
    drop(nb);
    let nb = b.start();
    let done = end(&na, &put);
    assert_eq!(done["state"], "failed", "{done}");
    assert!(film.exists());
    half_gone();
    // The device that began it told him; the other one has nothing to tell.
    assert!(nb.ok("files_home", json!({}))["unfinished"].is_null());

    let put = na.ok("files_put", want(&na, &[&film], &to, "move"));
    under_way(&na, &put);
    drop(na);
    let na = a.start();
    na.other();
    let cut = na.ok("files_home", json!({}))["unfinished"].clone();
    assert_eq!((&cut[0]["first"], &cut[0]["what"], &cut[0]["undo"]), (&json!("Claude test.mp4"), &json!("move"), &put["job"]), "{cut}");
    half_gone();
    assert!(film.exists());
}

#[test]
fn a_move_cut_by_closing_either_app_is_carried_on_from_where_it_was() {
    // Either way, and either one closed: the one that began it, or the other.
    for (fetch, mine_closed) in [(false, true), (false, false), (true, true), (true, false)] {
        let what = format!("fetch {fetch}, his own closed {mine_closed}");
        let (a, b) = (device("Phone"), device("Desk"));
        let (pa, pb) = (resolved(&a.shell.share), resolved(&b.shell.share));
        let (from, to) = if fetch { (&pb, &pa) } else { (&pa, &pb) };
        let trip = from.join("Claude test");
        fs::create_dir_all(trip.join("deep")).unwrap();
        let first = write_random(&trip.join("a first.mp4"), 40 << 20);
        let large = write_random(&trip.join("large.mp4"), 160 << 20);
        let last = write_random(&trip.join("z.txt"), 3000);
        fs::write(trip.join("deep/one.txt"), "1").unwrap();
        let (mut na, mut nb) = (a.start(), b.start());
        pair(&na, &nb);
        mine(&na, &nb);
        let put = if fetch { na.ok("files_put", want(&na, &[&trip], to, "move")) } else { begin(&na, &[&trip], to, "move") };
        // The first file is there, and it is at the large one.
        na.event("files_job", |j| j["job"] == put["job"] && j["done"].as_u64().unwrap() > 45 << 20);
        let id = if mine_closed {
            drop(na);
            na = a.start();
            na.other();
            let cut = until("it can be carried on", || {
                let cut = na.ok("files_home", json!({}))["unfinished"].clone();
                (cut[0]["again"] == true).then_some(cut)
            });
            cut[0]["id"].clone()
        } else {
            drop(nb);
            nb = b.start();
            let done = end(&na, &put);
            assert_eq!((&done["state"], &done["again"]), (&json!("failed"), &put["job"]), "{what}: {done}");
            na.other();
            done["again"].clone()
        };
        assert!(trip.join("a first.mp4").exists() && trip.join("large.mp4").exists(), "{what}");
        let wrote = fs::metadata(to.join("Claude test/a first.mp4")).unwrap().created().unwrap();
        let again = until("it goes on", || {
            let said = na.ask("files_again", json!({"id": id}));
            (said["ok"] == true).then(|| said["data"].clone())
        });
        let done = end(&na, &again);
        assert_eq!((&done["state"], &done["failed"]), (&json!("done"), &json!([])), "{what}: {done}");
        let got = to.join("Claude test");
        assert_eq!(there(to), ["Claude test"], "{what}");
        assert_eq!(there(&got), ["a first.mp4", "deep", "large.mp4", "z.txt"], "{what}");
        assert_eq!(fs::metadata(got.join("a first.mp4")).unwrap().created().unwrap(), wrote, "{what}: sent twice");
        for (name, bytes) in [("a first.mp4", &first), ("large.mp4", &large), ("z.txt", &last)] {
            assert!(fs::read(got.join(name)).unwrap() == *bytes, "{what}: {name}");
        }
        assert!(!trip.exists(), "{what}");
        na.refused("files_again", json!({"id": id}));
        assert!(na.ok("files_home", json!({}))["unfinished"].is_null(), "{what}");
        // One step for both tries.
        let back = na.ok("files_undo", json!({"undo": done["undo"]}));
        assert_eq!(back["stayed"], json!([]), "{what}");
        assert!(fs::read(trip.join("large.mp4")).unwrap() == large && trip.join("deep/one.txt").exists(), "{what}");
        assert!(there(to).is_empty(), "{what}");
        drop(nb);
    }
}

#[test]
fn what_was_cut_cannot_go_on_while_the_other_device_is_away() {
    let (a, b) = (device("Phone"), device("Desk"));
    let film = resolved(&a.shell.share).join("Claude test.mp4");
    write_random(&film, 160 << 20);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let put = begin(&na, &[&film], &resolved(&b.shell.share), "move");
    na.event("files_job", |j| j["job"] == put["job"] && j["done"].as_u64().unwrap() > 0);
    drop((na, nb));
    let na = a.start();
    let cut = || na.ok("files_home", json!({}))["unfinished"].clone();
    assert_eq!((&cut()[0]["id"], &cut()[0]["again"]), (&put["job"], &json!(false)));
    na.refused("files_again", json!({"id": put["job"]}));
    for bad in ["", "..", "0123456789abcdef"] {
        na.refused("files_again", json!({"id": bad}));
    }
    // It is there again, but what was to go is not.
    let _nb = b.start();
    na.other();
    until("it can go on", || (cut()[0]["again"] == true).then_some(()));
    fs::remove_file(&film).unwrap();
    assert_eq!(cut()[0]["again"], false);
    na.refused("files_again", json!({"id": put["job"]}));
}

/// Not a check but a clock: `cargo test --test files_far -- --ignored --nocapture clock`.
#[test]
#[ignore = "only tells how long it takes"]
fn clock_of_many_small_files() {
    let (a, b) = (device("Phone"), device("Desk"));
    let (from, to) = (resolved(&a.shell.share).join("Claude test"), resolved(&b.shell.share));
    fs::create_dir_all(from.join("inner")).unwrap();
    for n in 0..300 {
        write_random(&from.join(if n % 2 == 0 { format!("{n}.bin") } else { format!("inner/{n}.bin") }), 20_000);
    }
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let begun = std::time::Instant::now();
    let put = begin(&na, &[&from], &to, "copy");
    let done = end(&na, &put);
    eprintln!("CLOCK 300 small files: {} ms, {}", begun.elapsed().as_millis(), done["state"]);
}
