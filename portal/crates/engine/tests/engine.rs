//! Pairing, files, rights, clips and browsing between real engines.

mod common;

use std::fs;

use common::*;
use joyportal_engine::{Config, Engine, Input, Kind, Relay};
use serde_json::json;

fn done(n: &Node, job: &serde_json::Value) {
    n.event("job", |d| &d["job"] == job && d["state"] == "done");
}

#[test]
fn pairing_and_files_both_ways() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    let list = na.devices();
    assert_eq!(list.len(), 1);
    assert_eq!(list[0]["name"], "Phone");
    assert_eq!(list[0]["mine"], false);
    assert_eq!(list[0]["path"], "direct");

    let folder = a.dir.path().join("photos");
    fs::create_dir_all(folder.join("deep")).unwrap();
    let inside = write_random(&folder.join("deep/x.bin"), 300_000);
    let single = write_random(&a.dir.path().join("one.bin"), 100_000);
    let paths = json!([folder, a.dir.path().join("one.bin")]);
    let job = na.ok("send_files", json!({"to": na.other(), "paths": paths}))["job"].clone();
    done(&na, &job);
    until("the files", || {
        (b.inbox().join("one.bin").exists() && b.inbox().join("photos/deep/x.bin").exists())
            .then_some(())
    });
    assert_eq!(fs::read(b.inbox().join("one.bin")).unwrap(), single);
    assert_eq!(
        fs::read(b.inbox().join("photos/deep/x.bin")).unwrap(),
        inside
    );
    let end = na.event("job", |d| d["job"] == job && d["state"] == "done");
    assert_eq!(end["total"], 400_000);
    assert_eq!(end["dir"], "out");
    nb.event("job", |d| d["dir"] == "in" && d["state"] == "done");

    // Back again, into a folder chosen while running.
    let other = a.dir.path().join("elsewhere");
    na.ok("receive_folder", json!({"path": other}));
    let back = write_random(&b.dir.path().join("back.bin"), 50_000);
    let paths = json!([b.dir.path().join("back.bin")]);
    let job = nb.ok("send_files", json!({"to": nb.other(), "paths": paths}))["job"].clone();
    done(&nb, &job);
    assert_eq!(fs::read(other.join("back.bin")).unwrap(), back);

    na.ok("forget", json!({"id": na.other()}));
    assert!(na.devices().is_empty());
    nb.event("error", |_| true);
}

#[test]
fn a_no_or_one_yes_pairs_nothing() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    na.refused("pair_answer", json!({"yes": true}));
    numbers(&na, &nb);
    na.ok("pair_answer", json!({"yes": true}));
    assert!(na.devices().is_empty() && nb.devices().is_empty());
    nb.ok("pair_answer", json!({"yes": false}));
    na.event("error", |_| true);
    assert!(na.devices().is_empty() && nb.devices().is_empty());
}

#[test]
fn a_stranger_is_refused() {
    let (a, b) = (Device::new("Desk"), Device::new("Stranger"));
    let (na, nb) = (a.start(), b.start());
    let ticket = na.ok("pair_open", json!({}))["ticket"].clone();
    na.ok("pair_close", json!({}));
    nb.ok("pair_join", json!({"ticket": ticket}));
    nb.event("error", |_| true);
    assert!(na.devices().is_empty() && nb.devices().is_empty());
    assert!(
        !na.events
            .lock()
            .unwrap()
            .iter()
            .any(|e| e["name"] == "pair_number")
    );
}

#[test]
fn nothing_but_files_before_mine_then_keys_are_let_go() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    let desk = nb.other();
    let press = json!({"to": desk, "ev": [{"t": "key", "k": "ctrl", "down": true},
                                          {"t": "button", "b": "left", "down": true}]});
    nb.refused("input", press.clone());
    nb.refused("browse", json!({"to": desk, "path": ""}));
    nb.refused("just_now", json!({"to": desk}));
    nb.refused("fetch", json!({"from": desk, "paths": ["Share/a"]}));
    nb.refused("media", json!({"to": desk, "do": "play"}));
    assert!(a.shell.inputs.lock().unwrap().is_empty());

    mine(&na, &nb);
    nb.ok("input", press);
    let has = |want: &Input| {
        a.shell
            .inputs
            .lock()
            .unwrap()
            .iter()
            .any(|(i, _)| i == want)
    };
    let up = Input::Key {
        usage: 0xE0,
        down: false,
    };
    until("the key", || {
        has(&Input::Key {
            usage: 0xE0,
            down: true,
        })
        .then_some(())
    });
    assert!(!has(&up));
    drop(nb);
    until("the release", || has(&up).then_some(()));
    until("the button", || {
        has(&Input::Button {
            button: joyportal_engine::Button::Left,
            down: false,
        })
        .then_some(())
    });
}

#[test]
fn clips_merge_and_private_ones_stay() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    na.ok("copied", json!({"text": "a password", "private": true}));
    na.ok("copied", json!({"text": "hello", "private": false}));
    let list = |n: &Node| n.ok("clips", json!({})).as_array().unwrap().clone();
    until("the clip", || (list(&nb).len() == 1).then_some(()));
    until("the paste", || {
        (*b.shell.clipboard.lock().unwrap() == ["hello"]).then_some(())
    });
    // The same words copied there as well are one clip.
    nb.ok("copied", json!({"text": "other", "private": false}));
    until("the second", || (list(&na).len() == 2).then_some(()));
    nb.ok("copied", json!({"text": "hello", "private": false}));
    let end = std::time::Instant::now() + std::time::Duration::from_secs(20);
    while !(list(&na).len() == 2 && list(&na)[0]["preview"] == "hello") {
        let late = std::time::Instant::now() > end;
        assert!(!late, "not one again. Desk: {:?}\nPhone: {:?}", list(&na), list(&nb));
        std::thread::sleep(std::time::Duration::from_millis(10));
    }
    assert_eq!(list(&nb).len(), 2);

    // A long one does not travel with the offer: it is fetched, and pastes as the newest.
    let long = "long ".repeat(10_000);
    na.ok("copied", json!({"text": long, "private": false}));
    until("its paste", || {
        (b.shell.clipboard.lock().unwrap().last() == Some(&long)).then_some(())
    });
    assert!(
        !b.shell
            .clipboard
            .lock()
            .unwrap()
            .iter()
            .any(|t| t.contains("password"))
    );
}

#[test]
fn the_last_copy_is_first_however_fast_they_come() {
    let a = Device::new("Desk");
    let na = a.start();
    for i in 0..300 {
        na.ok("copied", json!({"text": format!("copy {i}"), "private": false}));
        let first = na.ok("clips", json!({}))[0]["preview"].clone();
        assert_eq!(first, format!("copy {i}"));
    }
}

#[test]
fn browse_and_fetch() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let data = write_random(&a.dir.path().join("share/pic.bin"), 500_000);
    fs::write(a.dir.path().join("share/empty"), b"").unwrap();
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let desk = nb.other();
    nb.ok("browse", json!({"to": desk, "path": ""}));
    nb.event("browse", |d| d["items"][0]["name"] == "Share");
    nb.ok("browse", json!({"to": desk, "path": "Share"}));
    let seen = nb.event("browse", |d| d["path"] == "Share");
    assert_eq!(seen["items"].as_array().unwrap().len(), 2);
    let job = nb.ok(
        "fetch",
        json!({"from": desk, "paths": ["Share/pic.bin", "Share/empty"]}),
    )["job"]
        .clone();
    done(&nb, &job);
    assert_eq!(fs::read(b.inbox().join("pic.bin")).unwrap(), data);
    assert!(b.inbox().join("empty").exists());
}

#[test]
fn a_cut_resumes_and_a_queued_job_survives_restarts() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    let data = write_random(&a.dir.path().join("big.bin"), 150 << 20);
    let to = na.other();
    let paths = json!([a.dir.path().join("big.bin")]);
    let job = na.ok("send_files", json!({"to": to, "paths": paths}))["job"].clone();
    na.event("job", |d| {
        d["state"] == "moving" && d["done"].as_u64() > Some(20 << 20)
    });
    drop(nb);
    until("asleep or gone", || {
        (na.devices()[0]["state"] != "online").then_some(())
    });
    assert!(!b.inbox().join("big.bin").exists(), "the cut came too late");

    // The sender restarts with the job queued; the receiver comes back after that.
    drop(na);
    let na = a.start();
    let nb = b.start();
    done(&na, &job);
    assert!(fs::read(b.inbox().join("big.bin")).unwrap() == data);
    drop(nb);
}

#[test]
fn garbage_is_answered_not_suffered() {
    let a = Device::new("Desk");
    let na = a.start();
    for junk in [
        "",
        "null",
        "[]",
        "{",
        "{\"cmd\":5}",
        "{\"cmd\":\"nope\"}",
        "{\"cmd\":\"input\"}",
        "{\"cmd\":\"send_files\",\"args\":{\"to\":\"zz\"}}",
        "{\"cmd\":\"pair_join\",\"args\":{\"ticket\":\"x\"}}",
        "{\"cmd\":\"cancel\",\"args\":{\"job\":\"é\"}}",
        "{\"cmd\":\"forget\",\"args\":{\"id\":\"ééé\"}}",
    ] {
        let reply: serde_json::Value = serde_json::from_str(&na.engine.command(junk)).unwrap();
        assert_eq!(reply["ok"], false, "{junk}");
    }
}

#[test]
fn the_watcher_hears_what_has_the_keyboard_and_can_let_go() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    *a.shell.field.lock().unwrap() = Some((joyportal_engine::FieldKind::Text, 1));
    mine(&na, &nb);
    let first = nb.event("field", |d| d["field"] == "text");
    *a.shell.field.lock().unwrap() = Some((joyportal_engine::FieldKind::Password, 2));
    let second = nb.event("field", |d| d["field"] == "password");
    assert!(second["seq"].as_u64() > first["seq"].as_u64());

    let to = nb.other();
    nb.ok("input", json!({"to": to, "ev": [{"t": "key", "k": 4, "down": true}]}));
    nb.ok("input", json!({"to": to, "ev": [{"t": "letgo"}]}));
    until("the key let go", || {
        let inputs = a.shell.inputs.lock().unwrap();
        inputs
            .iter()
            .any(|(i, _)| matches!(i, Input::Key { down: false, .. }))
            .then_some(())
    });
}

#[test]
fn a_folder_is_fetched_whole_and_never_over_another() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let album = a.dir.path().join("share/album");
    fs::create_dir_all(album.join("inner/deeper")).unwrap();
    fs::create_dir_all(album.join("nothing")).unwrap();
    let one = write_random(&album.join("one.bin"), 100_000);
    let two = write_random(&album.join("inner/deeper/two.bin"), 70_000);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let desk = nb.other();
    for name in ["album", "album (2)"] {
        let args = json!({"from": desk, "paths": ["Share/album"]});
        let job = nb.ok("fetch", args)["job"].clone();
        done(&nb, &job);
        let got = b.inbox().join(name);
        assert_eq!(fs::read(got.join("one.bin")).unwrap(), one, "{name}");
        assert_eq!(fs::read(got.join("inner/deeper/two.bin")).unwrap(), two);
        assert!(got.join("nothing").is_dir());
    }
}

#[test]
fn a_cut_fetch_goes_on_when_the_device_is_back() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let data = write_random(&a.dir.path().join("share/big.bin"), 150 << 20);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let args = json!({"from": nb.other(), "paths": ["Share/big.bin"]});
    let job = nb.ok("fetch", args)["job"].clone();
    nb.event("job", |d| {
        d["job"] == job && d["done"].as_u64() > Some(20 << 20)
    });
    drop(na);
    let cut = nb.event("job", |d| d["job"] == job && d["state"] == "waiting" && d["done"] != 0);
    assert!(cut["done"].as_u64() < Some(150 << 20), "the cut came too late");
    let na = a.start();
    done(&nb, &job);
    assert!(fs::read(b.inbox().join("big.bin")).unwrap() == data);
    drop(na);
}

#[test]
fn clips_go_where_sent_stay_pinned_and_can_be_brought_back_and_what_plays_is_heard() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let list = |n: &Node| n.ok("clips", json!({})).as_array().unwrap().clone();
    let board = || b.shell.clipboard.lock().unwrap().clone();
    na.ok("copied", json!({"text": "first", "private": false}));
    // Clips are told apart by when they were copied.
    std::thread::sleep(std::time::Duration::from_millis(30));
    na.ok("copied", json!({"text": "second", "private": false}));
    until("both", || (list(&nb).len() == 2).then_some(()));
    until("the paste", || (board().last()? == "second").then_some(()));

    // An older one, sent over on purpose.
    let first = list(&na)[1]["id"].clone();
    na.ok("clip_use", json!({"id": first, "to": na.other()}));
    until("the first there", || (board().last()? == "first").then_some(()));
    assert_eq!(na.ok("clip_text", json!({"id": first}))["text"], "first");

    let theirs = list(&nb)[1]["id"].clone();
    nb.ok("clip_pin", json!({"id": theirs, "pinned": true}));
    assert_eq!(list(&nb)[1]["pinned"], true);
    nb.ok("clip_delete", json!({"id": theirs}));
    assert_eq!(list(&nb).len(), 1);
    assert_eq!(list(&na).len(), 2, "only off this list");
    nb.ok("clip_restore", json!({"id": theirs}));
    assert_eq!((list(&nb).len(), &list(&nb)[1]["pinned"]), (2, &json!(true)));

    let to = nb.other();
    nb.ok("media", json!({"to": to}));
    let heard = nb.event("media", |d| d["title"] == "Song");
    assert_eq!((&heard["artist"], &heard["volume"], &heard["position"]), (&json!("Band"), &json!(40), &json!(5000)));
    assert_eq!(nb.ok("media", json!({"to": to}))["title"], "Song");
}

/// Join with the other's code and say yes on both. The devices may know each other already.
fn pair_again(a: &Node, b: &Node) {
    a.events.lock().unwrap().clear();
    b.events.lock().unwrap().clear();
    let ticket = a.ok("pair_open", json!({}))["ticket"].clone();
    b.ok("pair_join", json!({"ticket": ticket}));
    a.event("pair_number", |_| true);
    b.event("pair_number", |_| true);
    a.ok("pair_answer", json!({"yes": true}));
    b.ok("pair_answer", json!({"yes": true}));
    a.event("paired", |_| true);
    b.event("paired", |_| true);
}

#[test]
fn one_that_forgot_this_device_says_so_and_can_be_added_again() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let (desk, phone) = (nb.other(), na.other());
    assert_eq!(nb.devices()[0]["stranger"], false);
    drop(nb);
    na.ok("forget", json!({"id": phone}));
    let nb = b.start();
    until("the word that it is a stranger there", || {
        (nb.devices()[0]["stranger"] == true).then_some(())
    });
    pair_again(&na, &nb);
    until("one device that knows it again", || {
        let list = nb.devices();
        (list.len() == 1 && list[0]["stranger"] == false && list[0]["state"] == "online").then_some(())
    });
    assert_eq!(nb.devices()[0]["id"], desk.as_str());
    assert!(!nb.events.lock().unwrap().iter().any(|e| e["name"] == "same_again"));
}

#[test]
fn one_that_lost_its_key_starts_over_and_the_old_entry_is_asked_about() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let old = nb.other();
    drop(na);
    let data = a.dir.path().join("data");
    let again = || joyportal_engine::start_over(&data, Box::new(a.vault.clone()));
    assert!(again().unwrap_err().starts_with("Nothing is lost"));
    a.vault.lose_everything();
    let config = Config {
        data_dir: data.clone(),
        receive_dir: a.inbox(),
        name: "Desk".into(),
        kind: Kind::Computer,
        vault: Box::new(a.vault.clone()),
        relay: Relay::Off,
        host: None,
        folder_record: None,
    };
    let why = Engine::start_local(config, std::sync::Arc::new(|_| ())).err().unwrap();
    assert!(why.starts_with(joyportal_engine::LOST), "{why}");
    again().unwrap();
    let na = a.start();
    assert!(na.devices().is_empty());
    until("the old one to be away", || (nb.devices()[0]["state"] != "online").then_some(()));
    pair_again(&na, &nb);
    let asked = nb.event("same_again", |_| true);
    assert_eq!((&asked["old"], &asked["name"]), (&json!(old), &json!("Desk")));
    assert_ne!(asked["id"], asked["old"]);
    assert_eq!(nb.devices().len(), 2, "nothing goes without his word");
    nb.ok("forget", json!({"id": old}));
    assert_eq!(nb.devices().len(), 1);
}
