//! Folders that land by themselves, and which device keeps which, set from any of them. Real engines on loopback,
//! made-up files only.

mod common;

use std::{
    fs,
    path::{Path, PathBuf},
    time::{Duration, Instant},
};

use common::*;
use joyportal_contract::{
    DeviceId, Id, Message,
    messages::{FolderHere, FolderWish, FoldersHere},
    wire::{Line, List},
};
use serde_json::{Value, json};

fn place(d: &Device, name: &str) -> PathBuf {
    let p = d.dir.path().join(name);
    fs::create_dir_all(&p).unwrap();
    p
}

/// This device takes folders by itself, into here.
fn lands(d: &Device) -> PathBuf {
    let p = d.dir.path().join("lands");
    *d.shell.landing.lock().unwrap() = Some(p.clone());
    p
}

fn wait(n: &Node, cmd: &str, args: Value) -> Value {
    let ask = n.ok(cmd, args)["ask"].clone();
    n.event("folder_answer", |e| e["ask"] == ask)
}

fn done(n: &Node, cmd: &str, args: Value) -> Value {
    let a = wait(n, cmd, args);
    assert_eq!(a["ok"], true, "{cmd}: {a}");
    a["data"].clone()
}

fn not_done(n: &Node, cmd: &str, args: Value) -> String {
    let a = wait(n, cmd, args);
    assert_eq!(a["ok"], false, "{cmd}: {a}");
    a["error"].as_str().unwrap().to_owned()
}

fn text(p: &Path) -> Option<String> {
    fs::read_to_string(p).ok()
}

fn has(n: &Node, name: &str) -> Option<Value> {
    n.devices().into_iter().find(|d| d["name"] == name)
}

fn id_of(n: &Node, name: &str) -> String {
    until(name, || has(n, name))["id"].as_str().unwrap().to_owned()
}

fn online(n: &Node, name: &str) -> String {
    until(name, || n.devices().into_iter().find(|d| d["name"] == name && d["state"] == "online"))["id"]
        .as_str()
        .unwrap()
        .to_owned()
}

/// Each calls the other its own, by name.
fn own(a: &Node, b: &Node, a_name: &str, b_name: &str) {
    let (at_b, at_a) = (online(a, b_name), online(b, a_name));
    a.ok("set_mine", json!({"id": at_b, "mine": true}));
    b.ok("set_mine", json!({"id": at_a, "mine": true}));
    until("the rights", || {
        let may = |n: &Node, to: &str| n.ask("input", json!({"to": to, "ev": []}))["ok"] == true;
        (may(a, &at_b) && may(b, &at_a)).then_some(())
    });
}

fn join(a: &Node, b: &Node, a_name: &str, b_name: &str) {
    a.events.lock().unwrap().clear();
    b.events.lock().unwrap().clear();
    let (x, y) = numbers(a, b);
    assert_eq!(x["number"], y["number"]);
    a.ok("pair_answer", json!({"yes": true}));
    b.ok("pair_answer", json!({"yes": true}));
    until("paired", || has(a, b_name).map(drop));
    own(a, b, a_name, b_name);
}

fn hexed(id: &[u8]) -> String {
    id.iter().map(|b| format!("{b:02x}")).collect()
}

fn bytes<const N: usize>(id: &str) -> [u8; N] {
    std::array::from_fn(|i| u8::from_str_radix(&id[i * 2..i * 2 + 2], 16).unwrap())
}

/// `a` offers a new folder of this name to these.
fn give(a: &Node, from: &Path, name: &str, mode: &str, with: &[&str]) -> String {
    let made = done(a, "folder_add", json!({"path": from, "mode": mode, "name": name, "with": with}));
    made["id"].as_str().unwrap().to_owned()
}

/// What the map of `n` says of this folder on this device; null if nothing.
fn on(n: &Node, id: &str, device: &str) -> Value {
    let map = n.ok("folder_map", json!({}));
    let f = map["folders"].as_array().unwrap().iter().find(|f| f["id"] == id).cloned().unwrap_or_default();
    f["on"].as_array().into_iter().flatten().find(|e| e["device"] == device).cloned().unwrap_or_default()
}

fn says(n: &Node, id: &str, device: &str, how: &str, want: &str, waits: bool) {
    let mut last = Value::Null;
    let end = Instant::now() + LIMIT;
    while Instant::now() < end {
        last = on(n, id, device);
        if last["how"] == how && last["want"] == want && last["waits"] == waits {
            return;
        }
        std::thread::sleep(Duration::from_millis(20));
    }
    panic!("the map never said {how}, {want}, waits {waits}. Last: {last}");
}

fn keeps(n: &Node, id: &str) -> bool {
    n.ask("folder_state", json!({"id": id}))["ok"] == true
}

fn state(n: &Node, id: &str) -> Value {
    n.ok("folder_state", json!({"id": id}))
}

fn offers(n: &Node) -> Vec<Value> {
    n.ok("folders", json!({}))["offers"].as_array().unwrap().clone()
}

fn offered(n: &Node, id: &str, why: &str) -> Value {
    let end = Instant::now() + LIMIT;
    loop {
        let all = offers(n);
        if let Some(o) = all.iter().find(|o| o["id"] == id && o["why"] == why) {
            return o.clone();
        }
        assert!(Instant::now() < end, "never asked with {why}. Offers: {all:?}, map: {}", n.ok("folder_map", json!({})));
        std::thread::sleep(Duration::from_millis(20));
    }
}

fn arrives(path: &Path, words: &str) {
    until(&path.display().to_string(), || (text(path).as_deref() == Some(words)).then_some(()));
}

fn a_while() {
    std::thread::sleep(Duration::from_secs(3));
}

#[test]
fn a_folder_lands_by_itself_and_both_see_where_it_is() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let to = lands(&b);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let x = place(&a, "art");
    fs::write(x.join("note.md"), "one").unwrap();
    let id = give(&na, &x, "Art", "same", &[&na.other()]);
    let said = nb.event("folder_landed", |e| e["id"] == id.as_str());
    assert_eq!((said["name"].as_str(), said["from"].as_str()), (Some("Art"), Some(nb.other().as_str())));
    assert_eq!(said["path"].as_str(), Some(to.join("Art").to_string_lossy().as_ref()));
    // That stands until he has seen it.
    let landed = &state(&nb, &id)["landed"];
    assert!(landed["from"] == nb.other().as_str() && landed["at_ms"].as_u64() > Some(0), "{landed}");
    assert!(state(&na, &id)["landed"].is_null());
    arrives(&to.join("Art/note.md"), "one");
    fs::write(to.join("Art/back.md"), "two").unwrap();
    arrives(&x.join("back.md"), "two");
    // Nothing was asked, not for a moment.
    let asked = nb.events.lock().unwrap().iter().filter(|e| e["name"] == "folder_offer").count();
    assert_eq!((asked, offers(&nb).len()), (0, 0));

    let (at_b, at_a) = (na.other(), nb.other());
    for (n, other) in [(&na, &at_b), (&nb, &at_a)] {
        says(n, &id, "here", "same", "on", false);
        says(n, &id, other, "same", "on", false);
        until("both files are counted there", || {
            let e = on(n, &id, other);
            (e["files"] == 2 && e["bytes"] == 6 && e["behind"] == 0 && e["now"] == "same" && e["age_ms"] == 0).then_some(())
        });
    }
    assert_eq!(on(&na, &id, &at_b)["by"], "here");
    assert_eq!(on(&nb, &id, "here")["by"], at_a.as_str());
    assert!(na.ok("folder_map", json!({}))["room"].is_null() && nb.ok("folder_map", json!({}))["room"].as_u64() > Some(0));

    // Also after a start in between, and then no more.
    drop(nb);
    let nb = b.start();
    assert!(state(&nb, &id)["landed"]["from"] == at_a.as_str());
    nb.ok("folder_seen", json!({"id": id}));
    assert!(state(&nb, &id)["landed"].is_null());
    drop(nb);
    let nb = b.start();
    assert!(state(&nb, &id)["landed"].is_null());
    nb.other();
    // It counts after a start, and what it had counted stands until it is done. Never is it nothing.
    until("it counted again", || {
        let e = on(&na, &id, &at_b);
        assert!(e["files"] == 2 && e["bytes"] == 6, "{e}");
        (e["age_ms"] == 0 && e["counted_ms"] == 0 && e["now"] == "same").then_some(())
    });

    // Away: its last word stays, and says how old it is.
    drop(nb);
    until("it is away", || (has(&na, "Laptop")?["state"] != "online").then_some(()));
    std::thread::sleep(Duration::from_millis(300));
    let e = on(&na, &id, &at_b);
    assert!(e["age_ms"].as_u64() > Some(200) && e["files"] == 2, "{e}");
    // Also when this one was started again.
    drop(na);
    let na = a.start();
    let e = on(&na, &id, &at_b);
    assert!(e["age_ms"].as_u64() > Some(200) && e["files"] == 2 && e["how"] == "same", "{e}");
}

#[test]
fn a_device_that_went_away_while_it_counted_is_never_shown_with_no_files() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let (at_b, to_a) = (na.other(), bytes::<32>(&nb.other()));
    // Said as the folder service would say it, so that it is surely still counting when it goes.
    let id = hexed(&[0xC1; 16]);
    let say = |n: &Node, now: u8, files: u64| {
        let f = FolderHere { id: Id([0xC1; 16]), name: Line::tidy("Claude test"), how: 1, now, files, bytes: files * 10, behind: 0 };
        let m: Message = FoldersHere { all: List::new(vec![f]).unwrap() }.into();
        assert!(n.engine.send_as_is(to_a, &m));
    };
    let sees = |n: &Node, files: Value, online: bool| {
        until("the count", || {
            let e = on(n, &id, &at_b);
            assert!(e.is_null() || e["files"] != 0, "{e}");
            let fits = e["files"] == files && e["now"] == "working" && (e["age_ms"] == 0) == online;
            fits.then_some(e)
        })
    };
    // Its own word comes of itself after a start, and would replace what is said for it here. A folder it really has
    // shows when that is over.
    let own = give(&nb, &place(&b, "Claude test own"), "Claude test own", "same", &[]);
    let settled = || {
        until("its own word", || {
            let e = on(&na, &own, &at_b);
            (e["now"] == "same" && e["age_ms"] == 0).then_some(())
        });
        a_while();
    };
    settled();
    // Never counted to the end: no number, here or away.
    say(&nb, 9, 0);
    let e = sees(&na, Value::Null, true);
    assert!(e["bytes"].is_null() && e["behind"].is_null() && e["counted_ms"].is_null(), "{e}");
    drop(nb);
    sees(&na, Value::Null, false);
    // Counted, and then away in the middle of the next count: the last one, and how old it is.
    let nb = b.start();
    settled();
    say(&nb, 1, 12);
    until("counted", || (on(&na, &id, &at_b)["counted_ms"] == 0).then_some(()));
    say(&nb, 9, 0);
    sees(&na, json!(12), true);
    drop(nb);
    let e = sees(&na, json!(12), false);
    assert!(e["bytes"] == 120 && e["counted_ms"].as_u64() >= e["age_ms"].as_u64(), "{e}");
    // Also when this one was started again.
    drop(na);
    let na = a.start();
    let e = sees(&na, json!(12), false);
    assert!(e["counted_ms"].as_u64() > Some(0), "{e}");
}

#[test]
fn a_folder_that_was_let_go_does_not_come_back_until_it_is_wished_again() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let to = lands(&b);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let x = place(&a, "art");
    fs::write(x.join("note.md"), "one").unwrap();
    let at_b = na.other();
    let id = give(&na, &x, "Art", "same", &[&at_b]);
    let y = to.join("Art");
    arrives(&y.join("note.md"), "one");
    done(&nb, "folder_forget", json!({"id": id}));
    until("the other hears of it", || on(&na, &id, &at_b).is_null().then_some(()));
    fs::write(x.join("later.md"), "two").unwrap();
    a_while();
    drop((na, nb));
    let (na, nb) = (a.start(), b.start());
    na.other();
    a_while();
    assert!(!keeps(&nb, &id) && offers(&nb).is_empty() && !y.join("later.md").exists() && y.join("note.md").exists());

    // He put something there that nobody shares. From afar that is not touched: it is asked about, there.
    fs::remove_file(y.join("note.md")).unwrap();
    fs::write(y.join("made.md"), "three").unwrap();
    let r = done(&na, "folder_set", json!({"id": id, "device": at_b, "want": "on"}));
    assert_eq!(r, json!({"waits": true}));
    let o = offered(&nb, &id, "files_there");
    assert_eq!(o["path"].as_str(), Some(y.to_string_lossy().as_ref()));
    a_while();
    assert!(!keeps(&nb, &id) && !x.join("made.md").exists() && !y.join("later.md").exists());
    // His tap there: it goes on in its old place. What was deleted while it was not kept says nothing, and comes back.
    done(&nb, "folder_set", json!({"id": id, "device": "here", "want": "on"}));
    arrives(&y.join("note.md"), "one");
    arrives(&y.join("later.md"), "two");
    arrives(&x.join("made.md"), "three");
    says(&na, &id, &at_b, "same", "on", false);
    assert_eq!(fs::read_dir(&to).unwrap().count(), 1, "in its old place, not beside it");

    // The other way round, and the answer says where the files stay.
    let r = done(&nb, "folder_set", json!({"id": id, "device": "here", "want": "off"}));
    assert_eq!(r["path"].as_str(), Some(y.to_string_lossy().as_ref()));
    assert!(!keeps(&nb, &id) && y.join("note.md").exists());
    until("it is off for all", || on(&na, &id, &at_b).is_null().then_some(()));

    // The last one lets go too: nobody has it now. Undone, it goes on where it lies, for the last one alone.
    done(&na, "folder_set", json!({"id": id, "device": "here", "want": "off"}));
    until("nobody has it", || (na.ok("folder_map", json!({}))["folders"] == json!([])).then_some(()));
    assert!(not_done(&na, "folder_set", json!({"id": id, "device": at_b, "want": "on"})).contains("not shared"));
    fs::remove_file(x.join("later.md")).unwrap();
    done(&na, "folder_set", json!({"id": id, "device": "here", "want": "on"}));
    assert!(keeps(&na, &id) && state(&na, &id)["name"] == "Art" && !keeps(&nb, &id));
    // Nothing was put there meanwhile, so it goes on by itself.
    done(&na, "folder_set", json!({"id": id, "device": at_b, "want": "on"}));
    until("it is there again", || keeps(&nb, &id).then_some(()));
    arrives(&x.join("later.md"), "two");
}

/// The drive was away when it was told to only receive, so that could not be written down in the folder.
#[test]
fn what_only_received_stays_careful_also_when_its_drive_was_away_then() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let to = lands(&b);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let at_b = na.other();
    let x = place(&a, "art");
    fs::write(x.join("note.md"), "one").unwrap();
    let id = give(&na, &x, "Art", "same", &[&at_b]);
    let y = to.join("Art");
    arrives(&y.join("note.md"), "one");
    until("how it is kept is written down", || text(&y.join(".joy-portal/portal.json"))?.contains("same").then_some(()));
    // Windows lets nobody take it away while it is open.
    nb.ok("folder_pause", json!({"id": id, "on": true}));
    until("it lets go", || (state(&nb, &id)["now"]["is"] == "paused").then_some(()));
    let away = b.dir.path().join("away");
    until("it is away", || fs::rename(&y, &away).ok());
    for want in ["receive", "off"] {
        done(&na, "folder_set", json!({"id": id, "device": at_b, "want": want}));
        until(want, || if want == "off" { !keeps(&nb, &id) } else { state(&nb, &id)["receives"] == true }.then_some(()));
    }
    a_while();
    fs::rename(&away, &y).unwrap();
    let how = y.join(".joy-portal/portal.json");
    assert!(text(&how).unwrap().contains("same"));
    done(&na, "folder_set", json!({"id": id, "device": at_b, "want": "on"}));
    // What lies there could not be looked at when it was let go, so it is asked about. And his yes from afar is none.
    offered(&nb, &id, "files_there");
    a_while();
    assert!(!keeps(&nb, &id));
    // Taken there as one that only receives, and let go once more. The folder says something bolder of itself.
    done(&nb, "folder_accept", json!({"id": id, "path": y, "receive": true}));
    until("it says so", || text(&how)?.contains("receives").then_some(()));
    done(&na, "folder_set", json!({"id": id, "device": at_b, "want": "off"}));
    until("off", || (!keeps(&nb, &id)).then_some(()));
    a_while();
    fs::write(&how, r#"{"how":"same","leave_out":[]}"#).unwrap();
    done(&na, "folder_set", json!({"id": id, "device": at_b, "want": "on"}));
    until("nothing was put there, so it goes on", || keeps(&nb, &id).then_some(()));
    says(&na, &id, &at_b, "receives", "on", true);
}

/// One that was removed can still talk to those who do not know that yet.
#[test]
fn what_a_removed_device_chose_is_undone_also_when_another_passes_it_on() {
    let (a, b, c) = (Device::new("Desk"), Device::new("Laptop"), Device::new("Thief"));
    lands(&b);
    let (na, nb, nc) = (a.start(), b.start(), c.start());
    join(&na, &nb, "Desk", "Laptop");
    join(&na, &nc, "Desk", "Thief");
    let thief: [u8; 32] = bytes(&online(&na, "Thief"));
    let (at_a, at_b) = (online(&nb, "Desk"), online(&na, "Laptop"));
    let x = place(&a, "art");
    fs::write(x.join("note.md"), "one").unwrap();
    let id = give(&na, &x, "Art", "same", &[&at_b]);
    let new = give(&na, &place(&a, "new"), "New", "same", &[]);
    says(&nb, &id, "here", "same", "on", false);
    na.ok("forget", json!({"id": hexed(&thief)}));
    a_while();
    let soon = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).unwrap().as_millis() as u64 + 5000;
    let say = |f: &str, by: [u8; 32], n: u64| {
        let m = FolderWish { id: Id(bytes(f)), who: DeviceId(bytes(&at_a)), want: 0, n, by: DeviceId(by) };
        until("it is said", || nb.engine.send_as_is(bytes(&at_a), &m.clone().into()).then_some(()));
    };
    // By its own name, and by the name of the one it is about. Also where nothing was ever wished.
    say(&id, thief, soon);
    say(&id, bytes(&at_a), soon + 10);
    say(&new, thief, soon);
    a_while();
    assert!(keeps(&na, &id) && keeps(&na, &new));
    for f in [&id, &new] {
        says(&na, f, "here", "same", "on", false);
        says(&nb, f, &at_a, "same", "on", false);
    }
    // What it had chosen while it was still his counts.
    say(&id, thief, soon - 600_000);
    fs::write(x.join("more.md"), "two").unwrap();
    until("all goes on", || (on(&nb, &id, "here")["files"] == 2).then_some(()));
    // His own choice comes after all that.
    done(&nb, "folder_set", json!({"id": id, "device": at_a, "want": "off"}));
    until("it is let go", || (!keeps(&na, &id)).then_some(()));
}

/// The first one who offered it has left before it could land; another one has it too.
#[test]
fn it_lands_from_whoever_is_there() {
    let (a, b, c) = (Device::new("Desk"), Device::new("Laptop"), Device::new("Phone"));
    lands(&b);
    let to = lands(&c);
    let (na, nb, nc) = (a.start(), b.start(), c.start_as(joyportal_engine::Kind::Phone, None));
    join(&na, &nb, "Desk", "Laptop");
    join(&na, &nc, "Desk", "Phone");
    online(&nb, "Phone");
    let x = place(&a, "art");
    fs::write(x.join("note.md"), "one").unwrap();
    let id = give(&na, &x, "Art", "same", &[&id_of(&na, "Laptop"), &id_of(&na, "Phone")]);
    says(&nb, &id, "here", "same", "on", false);
    until("the laptop offers it too", || (on(&nb, &id, &id_of(&nb, "Phone"))["want"] == "on").then_some(()));
    a_while();
    // Whichever of the two offered it first: with either one alone it lands.
    drop(na);
    until("it is away", || (has(&nc, "Desk")?["state"] != "online").then_some(()));
    nc.ok("folder_pace", json!({"pace": "gentle"}));
    arrives(&to.join("Art/note.md"), "one");
}

#[test]
fn it_asks_where_something_is_in_the_way_and_touches_nothing() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let to = lands(&b);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let at_b = na.other();
    fs::create_dir_all(to.join("Art")).unwrap();
    fs::write(to.join("Art/old.md"), "his").unwrap();
    let x = place(&a, "art");
    fs::write(x.join("note.md"), "one").unwrap();
    let id = give(&na, &x, "Art", "same", &[&at_b]);
    let o = offered(&nb, &id, "files_there");
    assert_eq!(o["path"].as_str(), Some(to.join("Art").to_string_lossy().as_ref()));
    nb.event("folder_offer", |e| e["id"] == id.as_str() && e["why"] == "files_there");
    says(&na, &id, &at_b, "", "on", true);
    // The other one hears that it asks there.
    until("both say that it asks", || (on(&na, &id, &at_b)["now"] == "asks" && on(&nb, &id, "here")["now"] == "asks").then_some(()));
    // A tap on this very device is no yes to files either.
    done(&nb, "folder_set", json!({"id": id, "device": "here", "want": "on"}));
    a_while();
    assert_eq!(fs::read_dir(to.join("Art")).unwrap().count(), 1);
    // He says no: the offer goes, on this one without a place.
    let r = done(&nb, "folder_set", json!({"id": id, "device": "here", "want": "off"}));
    assert_eq!(r, json!({"waits": false}));
    until("the offer is gone", || offers(&nb).is_empty().then_some(()));
    until("it asks no more", || (on(&na, &id, &at_b)["now"] != "asks").then_some(()));
    // Yes after all, and what was in the way is gone.
    done(&nb, "folder_set", json!({"id": id, "device": "here", "want": "on"}));
    offered(&nb, &id, "files_there");
    fs::rename(to.join("Art"), to.join("Other")).unwrap();
    arrives(&to.join("Art/note.md"), "one");
    assert_eq!(text(&to.join("Other/old.md")).as_deref(), Some("his"));

    // It would be the one that gives: never by itself.
    let z = place(&a, "copy");
    let give_id = give(&na, &z, "Copy", "keep", &[&at_b]);
    let o = offered(&nb, &give_id, "gives");
    assert!(o["path"].is_null() && o["mode"] == "give", "{o}");
    // The other way round it lands, as the safe copy that it is.
    let w = place(&a, "gives");
    fs::write(w.join("song.md"), "la").unwrap();
    let copy = give(&na, &w, "Songs", "give", &[&at_b]);
    arrives(&to.join("Songs/song.md"), "la");
    says(&na, &copy, &at_b, "copy", "on", false);
    says(&na, &copy, "here", "gives", "on", false);
    assert!(not_done(&na, "folder_set", json!({"id": copy, "device": at_b, "want": "on"})).contains("safe copy"));
    assert!(not_done(&nb, "folder_set", json!({"id": copy, "device": na_id(&nb), "want": "receive"})).contains("cannot only receive"));
}

fn na_id(nb: &Node) -> String {
    nb.other()
}

#[test]
fn odd_names_and_two_of_one_name_each_get_a_place() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let to = lands(&b);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let at_b = na.other();
    let names = [
        ("Art", "Art"),
        ("Art", "Art (2)"),
        ("ART", "ART (3)"),
        ("a/../b\\c:d?", "a .. b c d"),
        ("CON", "Folder"),
        ("..", "Folder (2)"),
        ("Gr\u{fc}\u{df}e \u{1f98b}", "Gr\u{fc}\u{df}e \u{1f98b}"),
    ];
    for (i, (name, folder)) in names.iter().enumerate() {
        let x = place(&a, &format!("from {i}"));
        fs::write(x.join("which.md"), format!("{i}")).unwrap();
        give(&na, &x, name, "same", &[&at_b]);
        arrives(&to.join(folder).join("which.md"), &format!("{i}"));
    }
    assert_eq!(fs::read_dir(&to).unwrap().count(), names.len());
    assert!(offers(&nb).is_empty());
}

#[test]
fn what_only_received_takes_part_again_by_a_tap_on_that_device_alone() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let to = lands(&b);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let at_b = na.other();
    let x = place(&a, "art");
    fs::write(x.join("note.md"), "one").unwrap();
    let id = give(&na, &x, "Art", "same", &[&at_b]);
    let y = to.join("Art");
    arrives(&y.join("note.md"), "one");
    // The careful way works from afar.
    done(&na, "folder_set", json!({"id": id, "device": at_b, "want": "receive"}));
    says(&na, &id, &at_b, "receives", "receive", false);
    let note = nb.event("folder_set_by", |e| e["id"] == id.as_str());
    assert_eq!((note["device"].as_str(), note["want"].as_str()), (Some("here"), Some("receive")));
    assert_eq!(note["by"], nb.other());
    // The other way asks there, and changes nothing meanwhile.
    done(&na, "folder_set", json!({"id": id, "device": at_b, "want": "on"}));
    says(&na, &id, &at_b, "receives", "on", true);
    until("it asks", || (on(&na, &id, &at_b)["now"] == "asks").then_some(()));
    assert!(state(&nb, &id)["asked"] == true && state(&na, &id)["asked"] == false);
    fs::remove_file(x.join("note.md")).unwrap();
    a_while();
    assert!(state(&nb, &id)["receives"] == true && y.join("note.md").exists());
    // Not by switching it off and on again either.
    done(&na, "folder_set", json!({"id": id, "device": at_b, "want": "off"}));
    until("it is let go", || (!keeps(&nb, &id)).then_some(()));
    done(&na, "folder_set", json!({"id": id, "device": at_b, "want": "on"}));
    until("it is here again", || keeps(&nb, &id).then_some(()));
    until("it asks", || (on(&na, &id, &at_b)["now"] == "asks").then_some(()));
    a_while();
    assert!(state(&nb, &id)["receives"] == true && y.join("note.md").exists());
    // Nor after a start in between.
    drop(nb);
    let nb = b.start();
    na.other();
    a_while();
    assert!(state(&nb, &id)["receives"] == true && y.join("note.md").exists());
    // His tap there.
    done(&nb, "folder_receive", json!({"id": id, "on": false}));
    says(&na, &id, &at_b, "same", "on", false);
    assert_eq!(state(&nb, &id)["asked"], false);
    arrives(&x.join("note.md"), "one");
    fs::remove_file(x.join("note.md")).unwrap();
    until("now deletions count", || (!y.join("note.md").exists()).then_some(()));
}

/// It only received, was switched off there, and is switched on again on that very device: what is only there goes to nobody
/// before he said yes to that. The folder asks, as it does when that was chosen on another device.
#[test]
fn what_only_received_asks_also_when_it_is_switched_on_again_there() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let to = lands(&b);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let at_b = na.other();
    let x = place(&a, "art");
    fs::write(x.join("note.md"), "one").unwrap();
    let id = give(&na, &x, "Art", "same", &[&at_b]);
    let y = to.join("Art");
    arrives(&y.join("note.md"), "one");
    let set = |want: &str| done(&nb, "folder_set", json!({"id": id, "device": "here", "want": want}));
    set("receive");
    until("it only receives", || (state(&nb, &id)["receives"] == true).then_some(()));
    fs::write(y.join("only here.md"), "mine").unwrap();
    until("it is counted", || (state(&nb, &id)["extra"] == 1).then_some(()));
    let quiet = |n: &Node| {
        until("it asks", || {
            assert!(!x.join("only here.md").exists(), "it went out without a question");
            (keeps(n, &id) && state(n, &id)["asked"] == true && state(n, &id)["extra"].as_u64() > Some(0)).then_some(())
        });
        a_while();
        assert!(state(n, &id)["receives"] == true && !x.join("only here.md").exists() && !x.join("later.md").exists());
    };
    set("off");
    until("it is let go", || (!keeps(&nb, &id)).then_some(()));
    set("on");
    quiet(&nb);
    // Also with what he put there while it was off.
    set("off");
    until("it is let go", || (!keeps(&nb, &id)).then_some(()));
    fs::write(y.join("later.md"), "mine too").unwrap();
    set("on");
    quiet(&nb);
    // Nor after a start in between.
    drop(nb);
    let nb = b.start();
    nb.other();
    quiet(&nb);
    // No: it stays as it was, and asks no more.
    done(&nb, "folder_set", json!({"id": id, "device": "here", "want": "receive"}));
    until("it asks no more", || (state(&nb, &id)["asked"] == false).then_some(()));
    a_while();
    assert!(!x.join("only here.md").exists());
    // Yes.
    done(&nb, "folder_receive", json!({"id": id, "on": false}));
    arrives(&x.join("only here.md"), "mine");
    arrives(&x.join("later.md"), "mine too");
    assert_eq!(state(&nb, &id)["asked"], false);
}

#[test]
fn a_new_app_goes_on_with_the_folder_that_lies_there_and_is_never_bolder_than_the_old_one() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let to = lands(&b);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let at_b = na.other();
    let mut all = Vec::new();
    for (name, want) in [("Art", "on"), ("Notes", "receive"), ("Old", "on")] {
        let x = place(&a, name);
        fs::write(x.join("note.md"), name).unwrap();
        let id = give(&na, &x, name, "same", &[&at_b]);
        arrives(&to.join(name).join("note.md"), name);
        done(&na, "folder_set", json!({"id": id, "device": at_b, "want": want}));
        says(&na, &id, &at_b, if want == "on" { "same" } else { "receives" }, want, false);
        until("how it is kept is written down", || {
            let how = text(&to.join(name).join(".joy-portal/portal.json"))?;
            how.contains(if want == "on" { "\"same\"" } else { "\"receives\"" }).then_some(())
        });
        all.push((id, x, to.join(name)));
    }
    drop(nb);
    // Installed anew: nothing known, another key. One folder is from an app that did not write down how it was kept.
    fs::remove_dir_all(b.data()).unwrap();
    b.vault.lose_everything();
    fs::remove_file(to.join("Old/.joy-portal/portal.json")).unwrap();
    for (_, _, y) in &all {
        fs::remove_file(y.join("note.md")).unwrap();
    }
    let nb = b.start();
    na.events.lock().unwrap().clear();
    pair(&na, &nb);
    own(&na, &nb, "Desk", "Laptop");
    let at_b = online(&na, "Laptop");
    a_while();
    assert!(nb.ok("folders", json!({}))["folders"] == json!([]), "nothing by itself: nobody wished it on this one");
    // The new app cannot know what was put there since, so it asks, there, and touches nothing.
    for (id, _, y) in &all {
        done(&na, "folder_set", json!({"id": id, "device": at_b, "want": "on"}));
        let o = offered(&nb, id, "files_there");
        assert_eq!(o["path"].as_str(), Some(y.to_string_lossy().as_ref()));
        assert!(!y.join("note.md").exists());
    }
    // One tap there, and it goes on where it lies. Nothing says how the last one was kept: that takes the place too.
    done(&nb, "folder_set", json!({"id": all[0].0, "device": "here", "want": "on"}));
    done(&nb, "folder_set", json!({"id": all[1].0, "device": "here", "want": "receive"}));
    done(&nb, "folder_accept", json!({"id": all[2].0, "path": all[2].2}));
    arrives(&all[0].2.join("note.md"), "Art");
    arrives(&all[1].2.join("note.md"), "Notes");
    arrives(&all[2].2.join("note.md"), "Old");
    says(&na, &all[0].0, &at_b, "same", "on", false);
    says(&na, &all[1].0, &at_b, "receives", "receive", false);
    for (_, x, _) in &all {
        assert!(x.join("note.md").exists(), "what was missing there was not deleted");
    }
    assert_eq!(fs::read_dir(&to).unwrap().count(), 3);
}

#[test]
fn a_device_that_is_no_longer_his_is_off_the_map_and_stays_off_when_it_is_his_again() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let to = lands(&b);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let at_b = na.other();
    let x = place(&a, "art");
    fs::write(x.join("note.md"), "one").unwrap();
    let id = give(&na, &x, "Art", "same", &[&at_b]);
    arrives(&to.join("Art/note.md"), "one");
    says(&na, &id, &at_b, "same", "on", false);
    na.ok("set_mine", json!({"id": at_b, "mine": false}));
    assert!(on(&na, &id, &at_b).is_null());
    std::thread::sleep(Duration::from_secs(1));
    fs::write(x.join("secret.md"), "not for you").unwrap();
    // His again, on both.
    na.ok("set_mine", json!({"id": online(&na, "Laptop"), "mine": true}));
    nb.ok("set_mine", json!({"id": online(&nb, "Desk"), "mine": true}));
    a_while();
    assert!(!to.join("Art/secret.md").exists(), "it was shared again without a word");
    assert!(on(&na, &id, "here")["how"] == "same" && keeps(&nb, &id), "nobody lost his own");
    // Both have it, and the map does not say that they share it.
    says(&na, &id, &at_b, "same", "off", false);
    done(&na, "folder_set", json!({"id": id, "device": at_b, "want": "on"}));
    arrives(&to.join("Art/secret.md"), "not for you");
    says(&na, &id, &at_b, "same", "on", false);
    // One tap on one of them is enough for both ways.
    says(&nb, &id, &online(&nb, "Desk"), "same", "on", false);
    fs::write(to.join("Art/back.md"), "back").unwrap();
    arrives(&x.join("back.md"), "back");
}

#[test]
fn set_from_any_device_for_one_that_is_away() {
    let (a, b, c) = (Device::new("Desk"), Device::new("Laptop"), Device::new("Tablet"));
    let (to_b, to_c) = (lands(&b), lands(&c));
    let (na, nb, nc) = (a.start(), b.start(), c.start());
    join(&na, &nb, "Desk", "Laptop");
    join(&na, &nc, "Desk", "Tablet");
    for (n, name) in [(&nb, "Tablet"), (&nc, "Laptop")] {
        online(n, name);
    }
    let x = place(&a, "art");
    fs::write(x.join("note.md"), "one").unwrap();
    let id = give(&na, &x, "Art", "same", &[&id_of(&na, "Laptop")]);
    arrives(&to_b.join("Art/note.md"), "one");
    // The tablet has no part in it, and sees it all the same.
    says(&nc, &id, &id_of(&nc, "Desk"), "same", "on", false);
    says(&nc, &id, &id_of(&nc, "Laptop"), "same", "on", false);
    assert!(on(&nc, &id, "here").is_null());
    // From the laptop, for the tablet that is away; the desk is away when it comes back.
    drop(nc);
    until("it is away", || (has(&nb, "Tablet")?["state"] != "online").then_some(()));
    let r = done(&nb, "folder_set", json!({"id": id, "device": id_of(&nb, "Tablet"), "want": "on"}));
    assert_eq!(r, json!({"waits": true}));
    says(&na, &id, &id_of(&na, "Tablet"), "", "on", true);
    assert_eq!(na.event("folder_set_by", |e| e["id"] == id.as_str())["by"], id_of(&na, "Laptop"));
    drop(na);
    let nc = c.start();
    arrives(&to_c.join("Art/note.md"), "one");
    // It is switched off from afar while the laptop is away: passed on by the one in the middle.
    let na = a.start();
    online(&nc, "Desk");
    drop(nb);
    done(&nc, "folder_set", json!({"id": id, "device": id_of(&nc, "Laptop"), "want": "off"}));
    says(&na, &id, &id_of(&na, "Laptop"), "same", "off", true);
    drop(nc);
    let nb = b.start();
    until("it is let go there", || (!keeps(&nb, &id)).then_some(()));
    assert!(to_b.join("Art/note.md").exists(), "its files stay");
    until("and the map says so", || on(&na, &id, &id_of(&na, "Laptop")).is_null().then_some(()));
}

#[test]
fn a_phone_lands_nothing_on_a_line_that_costs() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let to = lands(&b);
    let (na, nb) = (a.start(), b.start_as(joyportal_engine::Kind::Phone, None));
    pair(&na, &nb);
    mine(&na, &nb);
    let at_b = na.other();
    let x = place(&a, "art");
    fs::write(x.join("note.md"), "one").unwrap();
    let id = give(&na, &x, "Art", "same", &[&at_b]);
    a_while();
    assert!(!to.exists() && offers(&nb).is_empty(), "nobody said yet which line it is");
    nb.ok("folder_pace", json!({"pace": "small"}));
    a_while();
    assert!(!to.join("Art").exists() && offers(&nb).is_empty());
    says(&na, &id, &at_b, "", "on", true);
    nb.ok("folder_pace", json!({"pace": "gentle"}));
    arrives(&to.join("Art/note.md"), "one");
}

#[test]
fn an_older_portal_is_asked_and_told_as_ever() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let to = lands(&a);
    lands(&b);
    let (na, nb) = (a.start(), b.start_as(joyportal_engine::Kind::Computer, Some(23)));
    pair(&na, &nb);
    mine(&na, &nb);
    let (at_b, at_a) = (na.other(), nb.other());
    let y = place(&b, "notes");
    // Its offer says nothing of a wish: it is asked about, with a place to take.
    fs::write(y.join("theirs.md"), "two").unwrap();
    let theirs = give(&nb, &y, "Notes", "same", &[&at_a]);
    let o = until("the offer", || offers(&na).into_iter().find(|o| o["id"] == theirs.as_str()));
    assert!(o["why"].is_null() && o["path"].as_str() == Some(to.join("Notes").to_string_lossy().as_ref()), "{o}");
    done(&na, "folder_accept", json!({"id": theirs, "path": o["path"]}));
    arrives(&to.join("Notes/theirs.md"), "two");
    // It is on the map by what the folder service knows of it.
    until("it is on the map", || {
        let e = on(&na, &theirs, &at_b);
        (e["how"] == "same" && e["now"] == "same" && e["files"] == 1 && e["waits"] == false).then_some(())
    });
    // And as ever it is asked about a folder of ours: nothing lands there, and nothing waits here for ever.
    let x = place(&a, "art");
    fs::write(x.join("note.md"), "one").unwrap();
    let id = give(&na, &x, "Art", "same", &[&at_b]);
    nb.event("folder_offer", |o| o["id"] == id.as_str());
    says(&na, &id, &at_b, "", "on", true);
    let y = b.dir.path().join("Art");
    done(&nb, "folder_accept", json!({"id": id, "path": y}));
    arrives(&y.join("note.md"), "one");
    says(&na, &id, &at_b, "same", "on", false);
}

#[test]
fn what_a_stolen_device_says_moves_no_file_of_his() {
    let (a, b) = (Device::new("Desk"), Device::new("Liar"));
    let to = lands(&a);
    lands(&b);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    let (at_b, at_a) = (na.other(), nb.other());
    let say = |m: Message| until("it is said", || nb.engine.send_as_is(bytes(&at_a), &m).then_some(()));
    let wish = |id: &str, who: [u8; 32], want: u8, n: u64| -> Message {
        FolderWish { id: Id(bytes(id)), who: DeviceId(who), want, n, by: DeviceId(bytes(&at_b)) }.into()
    };
    let x = place(&a, "art");
    fs::write(x.join("note.md"), "one").unwrap();
    // As a guest it is not even heard.
    let id = give(&na, &x, "Art", "same", &[]);
    na.ok("set_mine", json!({"id": at_b, "mine": false}));
    nb.ok("set_mine", json!({"id": at_a, "mine": true}));
    say(wish(&id, bytes(&at_b), 1, 5));
    say(wish(&id, bytes(&at_a), 0, 5));
    a_while();
    assert!(keeps(&na, &id) && offers(&nb).is_empty() && on(&na, &id, &at_b).is_null());

    mine(&na, &nb);
    // A stranger gets nothing, and is on no map.
    say(wish(&id, [7; 32], 1, 9));
    a_while();
    assert_eq!(state(&na, &id)["with"], json!([]));
    assert_eq!(na.ok("folder_map", json!({}))["folders"][0]["on"].as_array().unwrap().len(), 1);

    // A folder that nobody has ends nowhere, and has no name to be shown.
    say(wish(&"ab".repeat(16), bytes(&at_a), 1, 1));
    // The highest number there is: whoever says it does not have the last word.
    say(wish(&id, bytes(&at_a), 0, u64::MAX));
    until("off is always allowed: the files stay", || (!keeps(&na, &id)).then_some(()));
    assert!(x.join("note.md").exists());
    assert_eq!(na.ok("folder_map", json!({}))["folders"], json!([]));

    // What it says it has goes on the map as its own word only. No name of it is a place.
    let here = |name: &str, how: u8, now: u8| -> Message {
        let f = FolderHere { id: Id([3; 16]), name: Line::tidy(name), how, now, files: u64::MAX, bytes: u64::MAX, behind: u64::MAX };
        FoldersHere { all: List::new(vec![f.clone(), f]).unwrap() }.into()
    };
    for (how, now) in [(0, 0), (9, 200), (1, 9), (3, 1)] {
        say(here("..\\..\\Windows", how, now));
        a_while();
        let map = na.ok("folder_map", json!({}));
        let all = map["folders"].as_array().unwrap();
        assert!(all.len() <= 1 && all.iter().all(|f| f["on"].as_array().unwrap().len() == 1), "{map}");
    }
    done(&na, "folder_set", json!({"id": "03".repeat(16), "device": "here", "want": "on"}));
    a_while();
    assert!(!to.exists() || fs::read_dir(&to).unwrap().count() == 0);

    // His own next choice counts, whatever number came before.
    let w = place(&a, "songs");
    let songs = give(&na, &w, "Songs", "same", &[]);
    say(wish(&songs, bytes(&at_b), 0, u64::MAX));
    a_while();
    done(&na, "folder_set", json!({"id": songs, "device": at_b, "want": "on"}));
    until("it is there", || keeps(&nb, &songs).then_some(()));
}

#[test]
fn nonsense_is_refused_in_plain_words() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    let id = give(&na, &place(&a, "art"), "Art", "same", &[]);
    let at_b = na.other();
    for args in [
        json!({"id": id, "device": at_b, "want": "on"}),
        json!({"id": id, "device": "here", "want": "maybe"}),
        json!({"id": id, "device": "zz", "want": "on"}),
        json!({"id": "00".repeat(16), "device": "here", "want": "on"}),
    ] {
        not_done(&na, "folder_set", args);
    }
    let y = place(&a, "more");
    for with in [json!([null]), json!([{"id": at_b}]), json!(at_b)] {
        na.refused("folder_add", json!({"path": y, "mode": "same", "with": with}));
    }
    assert_eq!(na.ok("folders", json!({}))["folders"].as_array().unwrap().len(), 1);
    na.refused("folder_set", json!({"id": "x", "device": "here", "want": "on"}));
    na.refused("folder_set", json!({"id": id, "device": "here"}));
    assert!(keeps(&na, &id));
    drop(nb);
}

// ---------------------------------------------------------------- another place

fn moved(a: &Device, apart: bool) {
    let b = Device::new("Laptop");
    let to = lands(&b);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let x = place(a, "art");
    fs::create_dir_all(x.join("deep/er")).unwrap();
    fs::create_dir_all(x.join("empty")).unwrap();
    fs::write(x.join("deep/er/note.md"), "one").unwrap();
    let big = write_random(&x.join("sea.psd"), 5 << 20);
    let old = std::time::SystemTime::now() - Duration::from_secs(4_000_000);
    fs::File::options().write(true).open(x.join("sea.psd")).unwrap().set_modified(old).unwrap();
    let id = give(&na, &x, "Art", "same", &[&na.other()]);
    let y = to.join("Art");
    until("it came", || (fs::read(y.join("sea.psd")).ok()? == big).then_some(()));
    // From the other device, so that this one keeps the older one.
    fs::write(y.join("deep/er/note.md"), "one and a half").unwrap();
    arrives(&x.join("deep/er/note.md"), "one and a half");
    let mv = |to: &Path| json!({"id": id, "path": to, "apart": apart});

    // Into itself, where it lies, and where something is: no, and nothing changes.
    not_done(&na, "folder_move", mv(&x));
    let up = json!({"id": id, "path": x.parent().unwrap(), "apart": apart});
    na.ok("folder_rename", json!({"id": id, "name": "art"}));
    assert!(not_done(&na, "folder_move", up).contains("lies there already"));
    na.ok("folder_rename", json!({"id": id, "name": "Art"}));
    not_done(&na, "folder_move", mv(&x.join("deep")));
    not_done(&na, "folder_move", mv(&x.join("new")));
    let full = place(a, "full");
    fs::create_dir_all(full.join("Art")).unwrap();
    fs::write(full.join("Art/his.md"), "his").unwrap();
    assert!(not_done(&na, "folder_move", mv(&full)).contains("already"));
    assert!(!x.join("new").exists() && state(&na, &id)["paused"] == false);

    // To a place that has other things in it: inside, under its name.
    fs::remove_file(full.join("Art/his.md")).unwrap();
    fs::write(full.join("other.md"), "o").unwrap();
    let r = done(&na, "folder_move", mv(&full));
    let new = full.join("Art");
    assert_eq!(r["path"].as_str(), Some(new.to_string_lossy().as_ref()));
    assert_eq!(state(&na, &id)["path"], r["path"]);
    assert_eq!(r["old"].as_str(), apart.then(|| x.to_string_lossy()).as_deref());
    assert!(fs::read(new.join("sea.psd")).unwrap() == big && new.join("empty").is_dir());
    assert_eq!(fs::metadata(new.join("sea.psd")).unwrap().modified().unwrap(), old, "its time goes with it");
    assert_eq!(x.exists(), apart, "to another drive the old one stays");
    if apart {
        assert!(fs::read(x.join("sea.psd")).unwrap() == big);
    }
    fs::write(new.join("after.md"), "two").unwrap();
    arrives(&y.join("after.md"), "two");
    fs::remove_file(y.join("after.md")).unwrap();
    until("deleted at the new place", || (!new.join("after.md").exists()).then_some(()));
    assert!(fs::read(y.join("sea.psd")).unwrap() == big && y.join("empty").is_dir());
    // What it knew before goes along.
    let before = done(&na, "folder_history", json!({"id": id, "path": "deep/er/note.md"}));
    assert_eq!(before["files"][0]["why"], "replaced", "{before}");
    if apart {
        // The old one is a folder like any other now.
        fs::write(x.join("on its own.md"), "x").unwrap();
        a_while();
        assert!(!new.join("on its own.md").exists() && !y.join("on its own.md").exists());
    }

    // Paused before, paused after.
    na.ok("folder_pause", json!({"id": id, "on": true}));
    let last = a.dir.path().join("somewhere/new");
    done(&na, "folder_move", mv(&last));
    assert!(state(&na, &id)["paused"] == true && last.join("sea.psd").exists());
    na.ok("folder_pause", json!({"id": id, "on": false}));
    fs::write(last.join("again.md"), "three").unwrap();
    arrives(&y.join("again.md"), "three");
    let left: Vec<_> = fs::read_dir(a.dir.path().join("somewhere")).unwrap().flatten().map(|e| e.file_name()).collect();
    assert_eq!(left, ["new"], "no half copy stays");
}

#[test]
fn a_folder_gets_another_place_on_the_same_drive() {
    moved(&Device::new("Desk"), false);
}

#[test]
fn a_folder_gets_another_place_on_another_drive() {
    moved(&Device::new("Desk"), true);
}

/// A stop at each step of a move, as it would lie on the disk then.
#[test]
fn a_move_that_was_cut_short_is_made_good() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    let to = lands(&b);
    let (mut na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let first = place(&a, "art");
    fs::write(first.join("note.md"), "one").unwrap();
    let id = give(&na, &first, "Art", "same", &[&na.other()]);
    let y = to.join("Art");
    arrives(&y.join("note.md"), "one");
    let copy = |from: &Path, to: &Path, mark: bool| {
        fs::create_dir_all(to.join(".joy-portal/in")).unwrap();
        fs::create_dir_all(to.join(".joy-portal/out")).unwrap();
        for e in fs::read_dir(from).unwrap().flatten().filter(|e| e.path().is_file()) {
            fs::copy(e.path(), to.join(e.file_name())).unwrap();
        }
        for e in fs::read_dir(from.join(".joy-portal")).unwrap().flatten().filter(|e| e.path().is_file()) {
            if e.file_name() != "in-use" && (mark || e.file_name() != "folder") {
                fs::copy(e.path(), to.join(".joy-portal").join(e.file_name())).unwrap();
            }
        }
    };
    let mut at = first;
    let steps = ["begun", "half", "whole", "named", "taken over", "not named", "moved", "away"];
    for (round, step) in steps.iter().enumerate() {
        // The service writes down that it is paused before the first step.
        na.ok("folder_pause", json!({"id": id, "on": true}));
        until("it lets go", || (state(&na, &id)["now"]["is"] == "paused").then_some(()));
        std::thread::sleep(Duration::from_secs(1));
        drop(na);
        let new = a.dir.path().join(format!("new {round}"));
        let half = a.dir.path().join(format!("new {round} (coming 1)"));
        let mark = at.join(".joy-portal/folder");
        let taken = match *step {
            "begun" => false,
            "half" => {
                fs::create_dir_all(half.join("deep")).unwrap();
                fs::write(half.join("note.md"), "o").unwrap();
                false
            }
            "whole" => {
                copy(&at, &half, true);
                false
            }
            "named" => {
                copy(&at, &new, true);
                false
            }
            "taken over" => {
                copy(&at, &new, true);
                fs::rename(&mark, mark.with_extension("moved")).unwrap();
                true
            }
            // The last step is on the disk and the one before it is not.
            "not named" => {
                copy(&at, &half, true);
                fs::rename(&mark, mark.with_extension("moved")).unwrap();
                true
            }
            "moved" => {
                fs::rename(&at, &new).unwrap();
                true
            }
            // Neither place is there: a drive that comes back later.
            _ => {
                fs::rename(&at, a.dir.path().join("away")).unwrap();
                false
            }
        };
        let file = a.data().join("folder_wishes.json");
        let mut v: Value = serde_json::from_slice(&fs::read(&file).unwrap()).unwrap();
        v["moving"] = json!([[id, at, new, half, false]]);
        fs::write(&file, v.to_string()).unwrap();
        na = a.start();
        na.other();
        if *step == "away" {
            a_while();
            assert_eq!(state(&na, &id)["paused"], true, "nothing is done while neither is there");
            na.refused("folder_pause", json!({"id": id, "on": false}));
            drop(na);
            fs::rename(a.dir.path().join("away"), &at).unwrap();
            na = a.start();
            na.other();
        }
        until(step, || (state(&na, &id)["paused"] == false).then_some(()));
        let old = at.clone();
        at = if taken { new.clone() } else { at };
        assert_eq!(state(&na, &id)["path"].as_str(), Some(at.to_string_lossy().as_ref()), "{step}");
        let word = format!("after {step}.md");
        fs::write(at.join(&word), step).unwrap();
        arrives(&y.join(&word), step);
        assert_eq!(text(&y.join("note.md")).as_deref(), Some("one"), "{step}: nothing counts as deleted");
        assert!(!half.exists(), "{step}: the half copy is gone");
        assert_eq!(new.exists(), taken || *step == "named", "{step}");
        assert_eq!(old.exists(), *step != "moved", "{step}");
        let v: Value = serde_json::from_slice(&fs::read(&file).unwrap()).unwrap();
        assert_eq!(v["moving"], json!([]), "{step}");
    }
}

/// The drive it was moved from broke in the middle: it can be let go of, or shown where it lies, and what was copied by
/// then stays. When the drive comes back after all, only one of the two is the shared one.
#[test]
fn a_move_that_can_never_be_made_good_does_not_hold_the_folder() {
    let a = Device::new("Desk");
    let mut na = a.start();
    let file = a.data().join("folder_wishes.json");
    let away = a.dir.path().join("away");
    for way in ["let go", "shown", "taken over"] {
        let (at, new) = (place(&a, way), a.dir.path().join(format!("{way} new")));
        let half = a.dir.path().join(format!("{way} new (coming 1)"));
        fs::write(at.join("note.md"), "one").unwrap();
        let id = give(&na, &at, "Art", "same", &[]);
        until("counted", || (state(&na, &id)["files"] == 1).then_some(()));
        na.ok("folder_pause", json!({"id": id, "on": true}));
        until("it lets go", || (state(&na, &id)["now"]["is"] == "paused").then_some(()));
        drop(na);
        let whole = if way == "taken over" { &new } else { &half };
        fs::create_dir_all(whole.join(".joy-portal/in")).unwrap();
        fs::create_dir_all(whole.join(".joy-portal/out")).unwrap();
        fs::copy(at.join("note.md"), whole.join("note.md")).unwrap();
        if way != "let go" {
            for e in fs::read_dir(at.join(".joy-portal")).unwrap().flatten().filter(|e| e.path().is_file()) {
                fs::copy(e.path(), whole.join(".joy-portal").join(e.file_name())).unwrap();
            }
        }
        fs::rename(&at, &away).unwrap();
        // Before the first choice there is no such file.
        let mut v: Value = fs::read(&file).ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or(json!({}));
        v["moving"] = json!([[id, at, new, half, false]]);
        fs::write(&file, v.to_string()).unwrap();
        na = a.start();
        if way == "let go" {
            a_while();
            done(&na, "folder_forget", json!({"id": id}));
            assert!(!keeps(&na, &id));
            a_while();
            assert_eq!(text(&half.join("note.md")).as_deref(), Some("one"), "it may be all there is");
        } else {
            if way == "shown" {
                a_while();
                done(&na, "folder_moved", json!({"id": id, "path": half}));
            }
            until("it goes on there", || {
                let s = state(&na, &id);
                (s["paused"] == false && s["path"].as_str() == Some(whole.to_string_lossy().as_ref())).then_some(())
            });
            // The drive is back, with its mark.
            fs::rename(&away, &at).unwrap();
            until("the old one is no longer the shared one", || at.join(".joy-portal/folder.moved").exists().then_some(()));
            assert!(!at.join(".joy-portal/folder").exists() && at.join("note.md").exists());
            assert_eq!(state(&na, &id)["path"].as_str(), Some(whole.to_string_lossy().as_ref()));
        }
        let _ = fs::remove_dir_all(&away);
        let v: Value = serde_json::from_slice(&fs::read(&file).unwrap()).unwrap();
        assert_eq!(v["moving"], json!([]), "{way}");
    }
}

// ---------------------------------------------------------------- one sample for the page's test too

/// Every value the page can meet, in the answer of a real `folder_map`. The page's own test reads the same file.
#[test]
fn the_page_and_the_engine_mean_the_same_words() {
    let (a, b) = (Device::new("Desk"), Device::new("Laptop"));
    lands(&a);
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let (at_b, at_a) = (na.other(), nb.other());
    let x = place(&a, "art");
    fs::write(x.join("note.md"), "one").unwrap();
    let id = give(&na, &x, "Art", "same", &[]);
    let copy = give(&na, &place(&a, "songs"), "Songs", "give", &[&at_b]);
    let keep = give(&na, &place(&a, "safe"), "Safe", "keep", &[]);
    until("counted", || (on(&na, &id, "here")["files"] == 1 && on(&na, &keep, "here")["now"] == "same").then_some(()));
    na.ok("folder_pause", json!({"id": keep, "on": true}));
    let one = |id: [u8; 16], name: &str, how: u8, now: u8, n: u64| FolderHere {
        id: Id(id),
        name: Line::tidy(name),
        how,
        now,
        files: 10 * n,
        bytes: 1000 * n,
        behind: n / 2,
    };
    // One by one what the other device can say of its own.
    let mut all = vec![one(bytes(&id), "Art", 1, 2, 4)];
    all.extend((1..=9).map(|now| one([now; 16], &format!("Word {now}"), [1, 2, 1, 2, 3, 4, 1, 2, 1][now as usize - 1], now, now.into())));
    let m: Message = FoldersHere { all: List::new(all).unwrap() }.into();
    // It speaks for itself as well, so this is said until it is what counts.
    let map = until("every word", || {
        nb.engine.send_as_is(bytes(&at_a), &m);
        std::thread::sleep(Duration::from_millis(200));
        if on(&na, &hexed(&[4; 16]), &at_b)["want"] == "receive" {
            done(&na, "folder_set", json!({"id": hexed(&[4; 16]), "device": at_b, "want": "on"}));
            done(&na, "folder_set", json!({"id": hexed(&[7; 16]), "device": at_b, "want": "off"}));
            return None;
        }
        let map = na.ok("folder_map", json!({}));
        let paused = map["folders"].as_array()?.iter().any(|f| f["id"] == keep.as_str() && f["on"][0]["now"] == "paused");
        (map["folders"].as_array()?.len() == 12 && paused && on(&na, &hexed(&[4; 16]), &at_b)["want"] == "on").then_some(map)
    });
    // Numbers of this run have no place in it.
    let mut names: Vec<(String, String)> = vec![(at_b, "d".repeat(64)), (at_a, "a".repeat(64))];
    for (i, id) in [id, copy, keep].into_iter().enumerate() {
        names.push((id, format!("{:032x}", 0xf0 + i)));
    }
    let mut said = map.to_string();
    for (is, shown) in &names {
        said = said.replace(is, shown);
    }
    let mut map: Value = serde_json::from_str(&said).unwrap();
    map["room"] = json!(200_000_000_000u64);
    let folders = map["folders"].as_array_mut().unwrap();
    folders.sort_by_key(|f| f["name"].as_str().unwrap().to_owned());
    for e in folders.iter_mut().flat_map(|f| f["on"].as_array_mut().unwrap()) {
        for age in ["age_ms", "counted_ms"] {
            if e[age].as_u64() > Some(0) {
                e[age] = 60_000.into();
            }
        }
    }
    let every = |key: &str, words: &[&str]| {
        let there = |w: &str| map["folders"].as_array().unwrap().iter().flat_map(|f| f["on"].as_array().unwrap()).any(|e| e[key] == w);
        for w in words {
            assert!(there(w), "no {key} says {w}: {map:#}");
        }
    };
    every("how", &["same", "receives", "gives", "copy", ""]);
    every("now", &["same", "working", "waits", "asks", "room", "paused", "missing", "stuck", ""]);
    every("want", &["on", "receive", "off"]);
    every("by", &["here"]);
    let file = Path::new(env!("CARGO_MANIFEST_DIR")).join("../../ui-test/folder_map.json");
    let new = serde_json::to_string_pretty(&map).unwrap() + "\n";
    if std::env::var_os("JOYPORTAL_WRITE_VECTORS").is_some() {
        fs::write(&file, &new).unwrap();
    }
    let kept = text(&file).unwrap_or_default().replace("\r\n", "\n");
    assert!(kept == new, "the page's sample is not what the engine says. JOYPORTAL_WRITE_VECTORS=1 writes it.\n{new}");
}

// ---------------------------------------------------------------- all at once

/// Five devices, everybody switches everything on and off, some are stopped and started. In the end all know the same,
/// each folder is exactly where it is wished, nothing that lay anywhere is gone or changed, and nothing that only
/// received ever took part again without a tap on that device. `JOYPORTAL_ROUNDS`, `JOYPORTAL_SEED`.
#[test]
#[ignore = "takes minutes"]
fn everybody_sets_everything() {
    let number = |name: &str, or: u64| std::env::var(name).ok().and_then(|v| v.parse().ok()).unwrap_or(or);
    let (rounds, mut seed) = (number("JOYPORTAL_ROUNDS", 150), number("JOYPORTAL_SEED", 1));
    println!("seed {seed}, {rounds} rounds");
    let mut dice = move |n: usize| {
        seed = seed.wrapping_mul(6_364_136_223_846_793_005).wrapping_add(1_442_695_040_888_963_407);
        ((seed >> 33) as usize) % n
    };
    let names = ["Desk", "Laptop", "Tablet", "Fold", "Studio"];
    let all: Vec<Device> = names.iter().map(|n| Device::new(n)).collect();
    let bases: Vec<PathBuf> = all.iter().map(lands).collect();
    let mut nodes: Vec<Option<Node>> = all.iter().map(|d| Some(d.start())).collect();
    for i in 1..names.len() {
        join(nodes[0].as_ref().unwrap(), nodes[i].as_ref().unwrap(), names[0], names[i]);
    }
    let mut ids = vec![vec![String::new(); names.len()]; names.len()];
    for i in 0..names.len() {
        for j in (0..names.len()).filter(|j| *j != i) {
            ids[i][j] = online(nodes[i].as_ref().unwrap(), names[j]);
        }
    }
    let id_in = |i: usize, j: usize| if i == j { "here".to_owned() } else { ids[i][j].clone() };
    // What lay there before anything was shared, one of them in the place of a folder that will come.
    let mut lay: Vec<(PathBuf, String)> = Vec::new();
    for (i, b) in bases.iter().enumerate() {
        fs::create_dir_all(b.join("Private")).unwrap();
        lay.push((b.join("Private/diary.md"), format!("{i}")));
    }
    fs::create_dir_all(bases[2].join("From Desk")).unwrap();
    lay.push((bases[2].join("From Desk/his.md"), "his".into()));
    for (p, words) in &lay {
        fs::write(p, words).unwrap();
    }
    let mut folders = Vec::new();
    for i in 0..names.len() {
        let x = place(&all[i], "own");
        lay.push((x.join("first.md"), format!("first of {i}")));
        fs::write(&lay.last().unwrap().0, &lay.last().unwrap().1).unwrap();
        folders.push(give(nodes[i].as_ref().unwrap(), &x, &format!("From {}", names[i]), "same", &[]));
    }
    until("all are known everywhere", || {
        let map = |n: &Node| n.ok("folder_map", json!({}))["folders"].as_array().unwrap().len() == names.len();
        nodes.iter().flatten().all(map).then_some(())
    });
    let mut only_received = vec![vec![false; folders.len()]; names.len()];
    let mut written = 0;
    for round in 0..rounds {
        let i = dice(names.len());
        let act = dice(12);
        if nodes[i].is_none() {
            nodes[i] = Some(all[i].start());
            println!("{round}: {} starts", names[i]);
        } else if act == 0 && nodes.iter().flatten().count() > 2 {
            nodes[i] = None;
            println!("{round}: {} stops", names[i]);
        } else if act < 3 {
            // A new file in one that is kept here.
            let n = nodes[i].as_ref().unwrap();
            let kept = n.ok("folders", json!({}))["folders"].as_array().unwrap().clone();
            if !kept.is_empty() {
                let f = &kept[dice(kept.len())];
                let p = Path::new(f["path"].as_str().unwrap()).join(format!("{round} on {}.md", names[i]));
                fs::write(&p, format!("round {round}")).unwrap();
                lay.push((p, format!("round {round}")));
                written += 1;
            }
        } else if act == 3 {
            // His tap on the device itself.
            let n = nodes[i].as_ref().unwrap();
            let f = dice(folders.len());
            if only_received[i][f] && keeps(n, &folders[f]) {
                let r = wait(n, "folder_receive", json!({"id": folders[f], "on": false}));
                println!("{round}: {} takes part in {f} again: {r}", names[i]);
                if r["ok"] == true {
                    takes_part(n, &folders[f]);
                    only_received[i][f] = false;
                }
            }
        } else {
            let (f, j) = (dice(folders.len()), dice(names.len()));
            let want = ["on", "on", "on", "receive", "off"][dice(5)];
            let r = wait(nodes[i].as_ref().unwrap(), "folder_set", json!({"id": folders[f], "device": id_in(i, j), "want": want}));
            println!("{round}: {} wants {f} {want} on {}: {}", names[i], names[j], r["ok"]);
            if i == j && want == "on" && r["ok"] == true {
                // Also a tap on the device itself.
                takes_part(nodes[i].as_ref().unwrap(), &folders[f]);
                only_received[i][f] = false;
            }
        }
        std::thread::sleep(Duration::from_millis([20, 200, 1500][dice(3)]));
        for (i, n) in nodes.iter().enumerate().filter_map(|(i, n)| Some((i, n.as_ref()?))) {
            for (f, id) in folders.iter().enumerate() {
                let s = n.ask("folder_state", json!({"id": id}));
                if s["ok"] != true {
                    continue;
                }
                let receives = s["data"]["receives"] == true;
                assert!(receives || !only_received[i][f], "round {round}: {} takes part in {f} again without a tap", names[i]);
                only_received[i][f] = receives;
            }
        }
    }
    for (i, n) in nodes.iter_mut().enumerate() {
        n.get_or_insert_with(|| all[i].start());
    }
    let nodes: Vec<Node> = nodes.into_iter().flatten().collect();
    let want = |i: usize, f: usize, j: usize| on(&nodes[i], &folders[f], &id_in(i, j));
    let end = Instant::now() + Duration::from_secs(120);
    loop {
        let mut wrong = Vec::new();
        for f in 0..folders.len() {
            let nobody = nodes.iter().all(|n| !keeps(n, &folders[f]));
            for j in 0..names.len() {
                let first = want(j, f, j);
                let (how, wish) = (first["how"].as_str().unwrap_or_default(), first["want"].as_str().unwrap_or("off"));
                let asks = offers(&nodes[j]).iter().any(|o| o["id"] == folders[f].as_str());
                let right = match (how, wish) {
                    ("", "off") | ("same", "on") | ("receives", "receive") => true,
                    ("receives", "on") => first["now"] == "asks",
                    // His own files are in the way, or nobody has it any more.
                    ("", _) => asks || nobody,
                    _ => false,
                };
                if !right || !how.is_empty() != keeps(&nodes[j], &folders[f]) {
                    wrong.push(format!("{} has {f} as {how:?}, wished {wish}: {first}", names[j]));
                }
                for i in (0..names.len()).filter(|i| *i != j) {
                    let e = want(i, f, j);
                    if (e["how"].as_str().unwrap_or_default(), e["want"].as_str().unwrap_or("off")) != (how, wish) {
                        wrong.push(format!("{} thinks {} has {f} so: {e}, but it is so: {first}", names[i], names[j]));
                    }
                }
            }
        }
        // All that take part hold the same.
        for id in &folders {
            let tops: Vec<PathBuf> = nodes
                .iter()
                .map(|n| n.ask("folder_state", json!({"id": id})))
                .filter(|s| s["ok"] == true && s["data"]["receives"] == false)
                .map(|s| s["data"]["path"].as_str().unwrap().into())
                .collect();
            let sets: Vec<Vec<String>> = tops.iter().map(|t| in_it(t)).collect();
            if sets.windows(2).any(|w| w[0] != w[1]) {
                let f = folders.iter().position(|f| f == id).unwrap();
                wrong.push(format!("{f} is not the same everywhere: {:?}", sets.iter().map(Vec::len).collect::<Vec<_>>()));
                for (i, n) in nodes.iter().enumerate() {
                    let s = n.ask("folder_state", json!({"id": id}));
                    let with = s["data"]["with"].as_array().into_iter().flatten().map(|w| {
                        let who = ids[i].iter().position(|d| w["id"] == d.as_str()).map(|j| names[j]);
                        format!("{who:?} {w}")
                    });
                    wrong.push(format!("  {}: now {}, with {:#?}", names[i], s["data"]["now"], with.collect::<Vec<_>>()));
                    let file = all[i].data().join("folder_wishes.json");
                    let v: Value = serde_json::from_slice(&fs::read(file).unwrap()).unwrap();
                    let wishes = v["wishes"].as_array().unwrap().iter().filter(|w| w[0] == id.as_str()).map(|w| {
                        let who = (0..names.len()).find(|j| (0..names.len()).any(|k| w[1] == ids[k][*j].as_str()));
                        format!("{:?} {} {}{}", who.map(|j| names[j]), w[2], w[3], if w[6] == true { " void" } else { "" })
                    });
                    wrong.push(format!("    wishes {:?}", wishes.collect::<Vec<_>>()));
                }
            }
        }
        if wrong.is_empty() {
            break;
        }
        if Instant::now() > end {
            for (n, name) in nodes.iter().zip(names) {
                println!("{name}: {:?}", n.devices().iter().map(|d| format!("{} {} {}", d["name"], d["state"], d["route"])).collect::<Vec<_>>());
            }
            panic!("never settled:\n{}", wrong.join("\n"));
        }
        std::thread::sleep(Duration::from_millis(500));
    }
    for (p, words) in &lay {
        assert_eq!(text(p).as_ref(), Some(words), "{} is not as it was", p.display());
    }
    assert_eq!(fs::read_dir(bases[2].join("From Desk")).unwrap().count(), 1, "his own folder was left alone");
    println!("{written} files written, all of them where they were put");
}

/// What is shown follows a moment after the tap.
fn takes_part(n: &Node, id: &str) {
    until("it takes part", || {
        let s = n.ask("folder_state", json!({"id": id}));
        (s["ok"] != true || s["data"]["receives"] == false).then_some(())
    });
}

fn in_it(top: &Path) -> Vec<String> {
    let mut all: Vec<String> = fs::read_dir(top)
        .unwrap()
        .flatten()
        .filter(|e| e.file_name() != ".joy-portal")
        .map(|e| format!("{}: {}", e.file_name().to_string_lossy(), text(&e.path()).unwrap_or_default()))
        .collect();
    all.sort();
    all
}
