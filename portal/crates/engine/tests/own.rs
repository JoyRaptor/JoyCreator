//! What the owner's devices know of each other without being asked (contract 1.22): one pairing brings all of them, an
//! app installed again takes its own old place, and one that is not his any more is a guest everywhere.

mod common;

use std::{sync::Arc, time::Duration};

use common::*;
use joyportal_contract::{
    DeviceId, Message, Rights,
    messages::{DeviceKind, Gone, Introduce, MachineMark, Parted, Standing, YouMay},
    wire::{Line, List},
};
use joyportal_engine::{Kind, Machine};
use serde_json::{Value, json};

const GUID: &str = "0f1e2d3c-0000-4000-8000-a1b2c3d4e5f6";

fn on_machine(name: &'static str, id: &str, install: &str) -> Device {
    let d = Device::new(name);
    *d.shell.machine.lock().unwrap() = Some(Machine { id: id.into(), install: install.into() });
    d
}

fn has(n: &Node, name: &str) -> Option<Value> {
    n.devices().into_iter().find(|d| d["name"] == name)
}

fn here(n: &Node, name: &str) -> String {
    let online = || n.devices().into_iter().find(|d| d["name"] == name && d["state"] == "online");
    until(name, online)["id"].as_str().unwrap().to_owned()
}

fn bytes(id: &str) -> [u8; 32] {
    std::array::from_fn(|i| u8::from_str_radix(&id[i * 2..i * 2 + 2], 16).unwrap())
}

fn key(id: &str) -> DeviceId {
    DeviceId(bytes(id))
}

fn names_of(n: &Node) -> Vec<String> {
    let mut out: Vec<String> = n.devices().iter().map(|d| d["name"].as_str().unwrap().to_owned()).collect();
    out.sort();
    out
}

fn settle() {
    std::thread::sleep(Duration::from_secs(2));
}

fn count(n: &Node, event: &str) -> usize {
    n.events.lock().unwrap().iter().filter(|e| e["name"] == event).count()
}

/// Paired by hand, both ways his own.
fn join(a: &Node, a_name: &str, b: &Node, b_name: &str) {
    guest(a, b, b_name);
    let (at_b, at_a) = (here(a, b_name), here(b, a_name));
    a.ok("set_mine", json!({"id": at_b, "mine": true}));
    b.ok("set_mine", json!({"id": at_a, "mine": true}));
    until("the rights", || (may(a, &at_b) && may(b, &at_a)).then_some(()));
}

/// Introduced to each other, and connected.
fn meet(a: &Node, a_name: &str, b: &Node, b_name: &str) {
    here(a, b_name);
    here(b, a_name);
    settle();
}

/// Paired by hand and no more.
fn guest(a: &Node, b: &Node, b_name: &str) {
    let kept: Vec<Vec<Value>> = [a, b].map(|n| std::mem::take(&mut *n.events.lock().unwrap())).into();
    let (x, y) = numbers(a, b);
    assert_eq!(x["number"], y["number"]);
    a.ok("pair_answer", json!({"yes": true}));
    b.ok("pair_answer", json!({"yes": true}));
    a.event("paired", |_| true);
    b.event("paired", |_| true);
    here(a, b_name);
    for (n, old) in [a, b].into_iter().zip(kept) {
        n.events.lock().unwrap().splice(0..0, old);
    }
}

fn may(n: &Node, to: &str) -> bool {
    n.ask("input", json!({"to": to, "ev": []}))["ok"] == true
}

fn is_own(n: &Node, name: &str) -> bool {
    has(n, name).is_some_and(|d| d["mine"] == true)
}

fn say(from: &Node, to: &str, m: impl Into<Message>) {
    let (to, m) = (bytes(&here(from, to)), m.into());
    until("it is sent", || from.engine.send_as_is(to, &m).then_some(()));
}

fn brought(who: [u8; 32], name: &str) -> Introduce {
    Introduce {
        who: DeviceId(who),
        name: Line::tidy(name),
        device: DeviceKind::Windows,
        relay: Line::tidy(""),
        addrs: List::new(Vec::new()).unwrap(),
    }
}

// ---------------------------------------------------------------- one pairing

#[test]
fn one_pairing_makes_a_new_device_known_to_all_with_nobody_choosing_anything() {
    let all = ["Desk", "Phone", "Laptop"].map(Device::new);
    // As every device wrote it before 1.22, though nobody had chosen.
    for d in &all {
        std::fs::create_dir_all(d.dir.path().join("data")).unwrap();
        std::fs::write(d.dir.path().join("data/introduce.json"), r#"{"by":{},"forgotten":{},"on":false,"paired":{}}"#).unwrap();
    }
    let [a, b, c] = &all;
    let (na, nb, nc) = (a.start(), b.start(), c.start());
    join(&na, "Desk", &nb, "Phone");
    join(&na, "Desk", &nc, "Laptop");
    until("the two", || (is_own(&nb, "Laptop") && is_own(&nc, "Phone")).then_some(()));
    let d = Device::new("Tablet");
    let nd = d.start();
    join(&na, "Desk", &nd, "Tablet");
    until("all of them", || (names_of(&nd) == ["Desk", "Laptop", "Phone"]).then_some(()));
    until("known to all", || (is_own(&nb, "Tablet") && is_own(&nc, "Tablet")).then_some(()));
    here(&nd, "Phone");
    assert_eq!([&na, &nb, &nc, &nd].map(|n| count(n, "introduced")), [0, 2, 2, 2]);
    // All of them begin anew at once, as after an update: nothing is told twice to him, and nobody is added.
    drop((na, nb, nc, nd));
    let nodes = [a.start(), b.start(), c.start(), d.start()];
    for n in &nodes {
        until("all are here", || {
            let list = n.devices();
            (list.len() == 3 && list.iter().all(|d| d["state"] == "online")).then_some(())
        });
    }
    settle();
    for n in &nodes {
        assert_eq!((n.devices().len(), count(n, "introduced"), count(n, "removed_by")), (3, 0, 0));
        // Each other device is told once over a conversation, not again and again.
        for t in n.ok("traffic", json!({})).as_array().unwrap() {
            let went = t["kinds"]["Introduce"][0].as_u64().unwrap_or(0);
            assert!(went <= 2, "{t}");
        }
    }
}

#[test]
fn what_he_chose_is_kept_and_only_that() {
    let a = Device::new("Desk");
    let na = a.start();
    let file = a.dir.path().join("data/introduce.json");
    let on = |n: &Node| n.ok("introduce", json!({}))["on"].clone();
    // `demote`: a page can tell this engine from one that has no such command.
    assert_eq!(na.ok("introduce", json!({})), json!({"on": true, "demote": true}));
    assert_eq!(na.ok("introduce", json!({"on": false})), json!({"on": false, "demote": true}));
    drop(na);
    let na = a.start();
    assert_eq!(on(&na), false);
    na.ok("introduce", json!({"on": true}));
    let saved: Value = serde_json::from_slice(&std::fs::read(file).unwrap()).unwrap();
    assert_eq!((&saved["introduce"], &saved["on"]), (&json!(true), &Value::Null));
}

// ---------------------------------------------------------------- installed again

#[test]
fn an_app_installed_again_takes_its_place_on_every_device_also_on_one_that_was_away() {
    let phone = || on_machine("Phone", "a1b2c3d4e5f60718", "an.app");
    let (a, p, t, l) = (Device::new("Desk"), phone(), Device::new("Tablet"), Device::new("Laptop"));
    let (na, np, nt, nl) = (a.start(), p.start(), t.start(), l.start());
    join(&na, "Desk", &np, "Phone");
    join(&na, "Desk", &nt, "Tablet");
    join(&na, "Desk", &nl, "Laptop");
    until("all know the phone", || (is_own(&nt, "Phone") && is_own(&nl, "Phone")).then_some(()));
    let old = here(&na, "Phone");
    np.ok("copied", json!({"text": "kept through it", "private": false}));
    let clip = until("the copy", || na.ok("clips", json!({})).as_array().unwrap().first().cloned());
    na.ok("clip_pin", json!({"id": clip["id"], "pinned": true}));
    drop((nl, np));
    // Gone with the app: its key, its list, everything but the machine it was on.
    drop(p);
    let p = phone();
    let np = p.start();
    join(&na, "Desk", &np, "Phone");
    let new = here(&na, "Phone");
    let said = na.event("replaced", |_| true);
    assert_eq!(said, json!({"id": new, "name": "Phone", "old": old}));
    for n in [&na, &nt] {
        until("one phone, the new one", || {
            let phones: Vec<Value> = n.devices().into_iter().filter(|d| d["name"] == "Phone").collect();
            (phones.len() == 1 && phones[0]["id"] == new.as_str() && phones[0]["mine"] == true).then_some(())
        });
    }
    let nl = l.start();
    until("the laptop too", || {
        let phones: Vec<Value> = nl.devices().into_iter().filter(|d| d["name"] == "Phone").collect();
        (phones.len() == 1 && phones[0]["id"] == new.as_str()).then_some(())
    });
    until("the phone knows them all again", || (names_of(&np) == ["Desk", "Laptop", "Tablet"]).then_some(()));
    // What he had copied on the phone is still here, after a restart too. Nothing was asked.
    assert_eq!(count(&na, "same_again"), 0);
    drop(na);
    let na = a.start();
    assert_eq!(na.ok("clips", json!({}))[0]["preview"], "kept through it");
    assert_eq!(names_of(&na), ["Laptop", "Phone", "Tablet"]);
}

#[test]
fn what_the_old_one_had_brought_stays_and_goes_with_the_new_one() {
    let desk = || on_machine("Desk", GUID, r"C:\Data\Portal");
    let (d, p, l) = (desk(), Device::new("Phone"), Device::new("Laptop"));
    let (nd, np, nl) = (d.start(), p.start(), l.start());
    join(&nd, "Desk", &np, "Phone");
    join(&nd, "Desk", &nl, "Laptop");
    until("the laptop", || is_own(&np, "Laptop").then_some(()));
    until("its mark", || (count_in(&np, "MachineMark") > 0).then_some(()));
    drop((nd, d));
    let d = desk();
    let nd = d.start();
    join(&np, "Phone", &nd, "Desk");
    np.event("replaced", |_| true);
    assert_eq!(names_of(&np), ["Desk", "Laptop"]);
    let also = np.ok("forget", json!({"id": here(&np, "Desk"), "everywhere": false}))["also"].clone();
    assert_eq!(also[0]["name"], "Laptop");
}

/// How many of a kind came, over all conversations that stand.
fn count_in(n: &Node, kind: &str) -> u64 {
    n.ok("traffic", json!({})).as_array().unwrap().iter().filter_map(|t| t["kinds"][kind][1].as_u64()).sum()
}

#[test]
fn two_living_devices_with_one_mark_never_take_each_others_place() {
    // A Windows that was copied: the same number on both, and the same folder.
    let (a, x, y) = (Device::new("Desk"), on_machine("One", GUID, "x"), on_machine("Two", GUID, "x"));
    let (na, nx, ny) = (a.start(), x.start(), y.start());
    join(&na, "Desk", &nx, "One");
    join(&na, "Desk", &ny, "Two");
    settle();
    assert_eq!(names_of(&na), ["One", "Two"]);
    // Nor when the first one goes later, or this one begins anew.
    drop(nx);
    until("away", || (has(&na, "One")?["state"] != "online").then_some(()));
    settle();
    assert_eq!((names_of(&na), count(&na, "replaced")), (vec!["One".to_owned(), "Two".into()], 0));
    drop(na);
    let na = a.start();
    here(&na, "Two");
    settle();
    assert_eq!((names_of(&na), count(&na, "replaced")), (vec!["One".to_owned(), "Two".into()], 0));
}

#[test]
fn one_wrongly_taken_for_gone_comes_back_by_hand_and_it_never_happens_again() {
    let (a, x, y) = (Device::new("Desk"), on_machine("One", GUID, "x"), on_machine("Two", GUID, "x"));
    let (na, nx) = (a.start(), x.start());
    join(&na, "Desk", &nx, "One");
    until("its mark", || (count_in(&na, "MachineMark") > 0).then_some(()));
    drop(nx);
    let ny = y.start();
    join(&na, "Desk", &ny, "Two");
    na.event("replaced", |_| true);
    assert_eq!(names_of(&na), ["Two"]);
    drop(ny);
    let nx = x.start();
    nx.ok("forget", json!({"id": has(&nx, "Desk").unwrap()["id"]}));
    join(&na, "Desk", &nx, "One");
    settle();
    assert_eq!((names_of(&na), count(&na, "replaced")), (vec!["One".to_owned(), "Two".into()], 1));
}

#[test]
fn a_guest_and_one_that_repeats_a_mark_take_nobodys_place_but_the_app_itself_does_however_it_came() {
    let of = |name| on_machine(name, GUID, "x");
    let (t, old, a) = (Device::new("Tablet"), of("Old"), Device::new("Desk"));
    let (nt, no, na) = (t.start(), old.start(), a.start());
    join(&nt, "Tablet", &no, "Old");
    until("its mark", || (count_in(&nt, "MachineMark") > 0).then_some(()));
    drop(no);
    // A guest here, that calls us its own and says the mark.
    let g = of("Guest");
    let ng = g.start();
    guest(&nt, &ng, "Guest");
    ng.ok("set_mine", json!({"id": here(&ng, "Tablet"), "mine": true}));
    let machine = Machine { id: GUID.into(), install: "x".into() };
    let to_tablet = MachineMark { mark: machine.mark_for_tests(bytes(&here(&ng, "Tablet"))) };
    say(&ng, "Tablet", to_tablet);
    join(&nt, "Tablet", &na, "Desk");
    // An own device that says the mark another one had told it.
    let to_desk = MachineMark { mark: machine.mark_for_tests(bytes(&here(&nt, "Desk"))) };
    say(&na, "Tablet", to_desk);
    settle();
    assert_eq!((names_of(&nt), count(&nt, "replaced")), (["Desk", "Guest", "Old"].map(str::to_owned).to_vec(), 0));
    // The app itself, that the desk brings: the mark was made for the tablet.
    let i = of("Brought");
    let ni = i.start();
    join(&na, "Desk", &ni, "Brought");
    until("brought", || is_own(&nt, "Brought").then_some(()));
    nt.event("replaced", |_| true);
    settle();
    assert_eq!((names_of(&nt), count(&nt, "replaced")), (["Brought", "Desk", "Guest"].map(str::to_owned).to_vec(), 1));
    assert_eq!(has(&nt, "Brought").unwrap()["added_by"], Value::Null, "it stands where the old one stood");
}

#[test]
fn an_entry_that_is_no_own_device_is_left_alone() {
    let (t, x, y) = (Device::new("Tablet"), on_machine("One", GUID, "x"), on_machine("Two", GUID, "x"));
    let (nt, nx) = (t.start(), x.start());
    join(&nt, "Tablet", &nx, "One");
    until("its mark", || (count_in(&nt, "MachineMark") > 0).then_some(()));
    nt.ok("set_mine", json!({"id": here(&nt, "One"), "mine": false}));
    drop(nx);
    let ny = y.start();
    join(&nt, "Tablet", &ny, "Two");
    until("its mark", || (count_in(&nt, "MachineMark") > 0).then_some(()));
    settle();
    assert_eq!(names_of(&nt), ["One", "Two"]);
}

#[test]
fn a_mark_that_is_no_machine_counts_for_nothing_and_so_does_none() {
    let (a, x, y) = (Device::new("Desk"), Device::new("One"), Device::new("One"));
    let (na, nx) = (a.start(), x.start());
    join(&na, "Desk", &nx, "One");
    say(&nx, "Desk", MachineMark { mark: [0x41; 32] });
    until("it came", || (count_in(&na, "MachineMark") > 0).then_some(()));
    assert!(!nx.engine.send_as_is(bytes(&here(&nx, "Desk")), &MachineMark { mark: [0; 32] }.into()));
    drop(nx);
    let ny = y.start();
    join(&na, "Desk", &ny, "One");
    say(&ny, "Desk", MachineMark { mark: [0x41; 32] });
    settle();
    assert_eq!((names_of(&na).len(), count(&na, "replaced")), (2, 0));
}

// ---------------------------------------------------------------- a guest from now on

#[test]
fn a_guest_from_now_on_everywhere_at_once_and_his_own_again_everywhere() {
    let (a, t, l, p) = (Device::new("Desk"), Device::new("Tablet"), Device::new("Laptop"), Device::new("Phone"));
    let screens = Arc::new(FakeScreens::default());
    *t.shell.screens.lock().unwrap() = Some(screens.clone());
    let (na, nt, nl, np) = (a.start(), t.start(), l.start(), p.start());
    join(&na, "Desk", &nt, "Tablet");
    join(&na, "Desk", &nl, "Laptop");
    // The tablet knows the laptop by hand, the phone only through the desk.
    meet(&nt, "Tablet", &nl, "Laptop");
    join(&nt, "Tablet", &nl, "Laptop");
    join(&na, "Desk", &np, "Phone");
    until("the phone knows the laptop", || is_own(&np, "Laptop").then_some(()));
    until("and the tablet", || is_own(&np, "Tablet").then_some(()));
    let tablet = here(&nl, "Tablet");
    nl.ok("watch", json!({"to": tablet}));
    nl.event("watch", |e| e["state"] == "started");
    drop(np);
    let laptop = here(&na, "Laptop");
    assert_eq!(na.ok("demote", json!({"id": laptop})), json!({"removed": false, "also": []}));
    // Here at once.
    assert!(!is_own(&na, "Laptop"));
    let told = nt.event("demoted", |_| true);
    assert_eq!((&told["id"], &told["name"], &told["by"], &told["removed"]), (&json!(laptop), &json!("Laptop"), &json!("Desk"), &json!(false)));
    nl.event("watch", |e| e["state"] == "ended");
    until("the screen is let go", || (screens.closed.load(std::sync::atomic::Ordering::SeqCst) > 0).then_some(()));
    for (n, name) in [(&na, "Desk"), (&nt, "Tablet")] {
        assert_eq!(has(n, "Laptop").unwrap()["mine"], false, "still paired");
        here(n, "Laptop");
        let id = here(&nl, name);
        until("it may no longer", || (!may(&nl, &id)).then_some(()));
    }
    // It may still do what any paired device may.
    let file = l.dir.path().join("a.txt");
    std::fs::write(&file, "hello").unwrap();
    nl.ok("send_files", json!({"to": here(&nl, "Desk"), "paths": [file]}));
    until("the file", || a.inbox().join("a.txt").exists().then_some(()));
    // His copies no longer go there.
    na.ok("copied", json!({"text": "not for a guest", "private": false}));
    settle();
    assert!(!nl.ok("clips", json!({})).to_string().contains("not for a guest"));
    // The phone was away, and knew it only through the desk.
    let np = p.start();
    let told = np.event("demoted", |_| true);
    assert_eq!((&told["name"], &told["removed"]), (&json!("Laptop"), &json!(true)));
    say(&na, "Phone", brought(bytes(&laptop), "Laptop"));
    settle();
    assert_eq!(names_of(&np), ["Desk", "Tablet"], "nobody brings it back");
    // He takes it back, on one device.
    na.ok("set_mine", json!({"id": here(&na, "Laptop"), "mine": true}));
    nt.event("mine_again", |e| e["by"] == "Desk");
    until("own again", || (is_own(&na, "Laptop") && is_own(&nt, "Laptop") && is_own(&np, "Laptop")).then_some(()));
    // Nobody still says the older word.
    drop((na, nt, np));
    let (na, nt, np) = (a.start(), t.start(), p.start());
    for n in [&na, &nt, &np] {
        here(n, "Laptop");
    }
    settle();
    assert!([&na, &nt, &np].iter().all(|n| is_own(n, "Laptop") && count(n, "demoted") == 0));
}

#[test]
fn what_a_guest_had_brought_goes_and_making_it_his_own_by_hand_wins_over_an_older_word() {
    let (a, x, t) = (Device::new("Desk"), Device::new("Other"), Device::new("Tablet"));
    let (na, nx, nt) = (a.start(), x.start(), t.start());
    join(&na, "Desk", &nx, "Other");
    join(&na, "Desk", &nt, "Tablet");
    meet(&nt, "Tablet", &nx, "Other");
    join(&nt, "Tablet", &nx, "Other");
    say(&nx, "Desk", brought([9; 32], "Stranger"));
    until("brought", || is_own(&na, "Stranger").then_some(()));
    let other = here(&na, "Other");
    // Said ten minutes ago elsewhere, and called his own by hand here since: the newer word counts.
    say(&nt, "Desk", Standing { who: key(&other), own: false, age_ms: 600_000 });
    settle();
    assert!(is_own(&na, "Other") && count(&na, "demoted") == 0);
    // Newer than the pairing, but older than what he said by hand just now.
    settle();
    na.ok("set_mine", json!({"id": other, "mine": true}));
    say(&nt, "Desk", Standing { who: key(&other), own: false, age_ms: 1_000 });
    settle();
    assert!(is_own(&na, "Other") && count(&na, "demoted") == 0);
    // Newer than that.
    say(&nt, "Desk", Standing { who: key(&other), own: false, age_ms: 0 });
    let told = na.event("demoted", |_| true);
    assert_eq!(told["also"][0]["name"], "Stranger");
    assert_eq!(names_of(&na), ["Other", "Tablet"]);
    // It brings nobody any more, and nobody brings it.
    let to = bytes(&here(&nx, "Desk"));
    nx.engine.send_as_is(to, &brought([8; 32], "Second").into());
    settle();
    assert_eq!(names_of(&na), ["Other", "Tablet"]);
    na.ok("set_mine", json!({"id": here(&na, "Other"), "mine": true}));
    settle();
    assert!(is_own(&na, "Other") && is_own(&nt, "Other"));
}

#[test]
fn a_word_that_a_stop_interrupted_is_finished_at_the_next_start() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    join(&na, "Desk", &nb, "Phone");
    let phone = here(&na, "Phone");
    drop(na);
    // As it lies on the disk when the list of devices was not saved any more.
    let file = a.dir.path().join("data/introduce.json");
    let mut saved: Value = serde_json::from_slice(&std::fs::read(&file).unwrap()).unwrap();
    saved["said"] = json!({ phone: [true, 1, true] });
    std::fs::write(&file, saved.to_string()).unwrap();
    let na = a.start();
    assert_eq!(has(&na, "Phone").unwrap()["mine"], false);
}

#[test]
fn only_an_own_device_is_believed_about_who_is_a_guest() {
    let (a, f, l, t) = (Device::new("Desk"), Device::new("Friend"), Device::new("Laptop"), Device::new("Tablet"));
    let (na, nf, nl, nt) = (a.start(), f.start(), l.start(), t.start());
    join(&na, "Desk", &nl, "Laptop");
    join(&na, "Desk", &nt, "Tablet");
    guest(&na, &nf, "Friend");
    nf.ok("set_mine", json!({"id": here(&nf, "Desk"), "mine": true}));
    until("each other", || (is_own(&nl, "Tablet") && is_own(&nt, "Laptop")).then_some(()));
    let friend = here(&na, "Friend");
    // A guest says it of an own device, and of itself that it is one.
    say(&nf, "Desk", Standing { who: key(&here(&na, "Laptop")), own: false, age_ms: 0 });
    say(&nf, "Desk", Standing { who: key(&friend), own: true, age_ms: 0 });
    // An own one raises a guest that never was his own; it is not raised. Nor does it speak of the desk itself.
    say(&nl, "Desk", Standing { who: key(&friend), own: true, age_ms: 0 });
    say(&nl, "Desk", Standing { who: key(&here(&nl, "Desk")), own: false, age_ms: 0 });
    settle();
    assert!(is_own(&na, "Laptop") && is_own(&nt, "Desk") && !is_own(&na, "Friend"));
    assert_eq!([&na, &nt].map(|n| (count(n, "demoted"), count(n, "mine_again"))), [(0, 0); 2]);
}

#[test]
fn an_older_version_among_them_goes_on_as_before_and_hears_it_after_its_update() {
    let (a, o, l) = (on_machine("Desk", GUID, "x"), Device::new("Older"), Device::new("Laptop"));
    let (na, no, nl) = (a.start(), o.start_as(Kind::Computer, Some(20)), l.start());
    join(&na, "Desk", &no, "Older");
    join(&na, "Desk", &nl, "Laptop");
    until("introduced as ever", || (is_own(&no, "Laptop") && is_own(&nl, "Older")).then_some(()));
    na.ok("demote", json!({"id": here(&na, "Laptop")}));
    settle();
    assert!(is_own(&no, "Laptop") && !is_own(&na, "Laptop"));
    assert_eq!((count_in(&no, "MachineMark"), count_in(&no, "Standing"), count_in(&no, "NotUnderstood")), (0, 0, 0));
    drop(no);
    let no = o.start();
    no.event("demoted", |e| e["name"] == "Laptop" && e["removed"] == true);
    assert_eq!(names_of(&no), ["Desk"]);
}

// ---------------------------------------------------------------- it does not matter which two are paired

const DAY: u64 = 24 * 3600 * 1000;

fn now_ms() -> u64 {
    std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).unwrap().as_millis() as u64
}

fn all_know_all(nodes: &[(&Node, &str)]) {
    until("all know all", || {
        nodes
            .iter()
            .all(|(n, me)| {
                let mut others: Vec<&str> = nodes.iter().map(|o| o.1).filter(|o| o != me).collect();
                others.sort();
                names_of(n) == others && n.devices().iter().all(|d| d["mine"] == true)
            })
            .then_some(())
    });
}

/// How many introductions went over each conversation of `n`: never more than there are devices.
fn told_at_most(n: &Node, most: u64) {
    for t in n.ok("traffic", json!({})).as_array().unwrap() {
        let went = t["kinds"]["Vouch"][0].as_u64().unwrap_or(0);
        assert!(went <= most, "{went} of {most}: {t}");
    }
}

#[test]
fn a_chain_of_four_each_paired_only_with_the_next_ends_as_all_know_all() {
    let all = ["One", "Two", "Three", "Four"].map(Device::new);
    let n = [0, 1, 2, 3].map(|i| all[i].start());
    // The last pairing joins two halves that did not know each other.
    join(&n[0], "One", &n[1], "Two");
    join(&n[2], "Three", &n[3], "Four");
    join(&n[1], "Two", &n[2], "Three");
    all_know_all(&[(&n[0], "One"), (&n[1], "Two"), (&n[2], "Three"), (&n[3], "Four")]);
    until("the ends meet", || (has(&n[0], "Four")?["state"] == "online").then_some(()));
    settle();
    for x in &n {
        assert_eq!(count(x, "introduced"), x.devices().iter().filter(|d| !d["added_by"].is_null()).count());
        assert_eq!(count(x, "removed_by"), 0);
        // The two in the middle may have said one again that was paired again.
        told_at_most(x, 4);
    }
}

#[test]
fn a_new_one_hears_at_once_also_of_those_that_are_away() {
    let all = ["One", "Two", "Three", "Four"].map(Device::new);
    let n = [1, 2, 3].map(|i| all[i].start());
    join(&n[0], "Two", &n[1], "Three");
    join(&n[1], "Three", &n[2], "Four");
    all_know_all(&[(&n[0], "Two"), (&n[1], "Three"), (&n[2], "Four")]);
    let [two, three, four] = n;
    drop((three, four));
    // It is paired with the only one that is here, which knows the fourth only through the third.
    let one = all[0].start();
    join(&two, "Two", &one, "One");
    until("all of them", || (names_of(&one) == ["Four", "Three", "Two"]).then_some(()));
    assert_eq!(has(&one, "Four").unwrap()["added_by"], "Three");
    // And the fourth hears of the new one when it is back, from the second.
    let four = all[3].start();
    until("the fourth", || is_own(&four, "One").then_some(()));
}

#[test]
fn six_at_once_know_each_other_without_a_storm_and_a_restart_says_nothing_to_him() {
    const NAMES: [&str; 6] = ["Desk", "P1", "P2", "P3", "P4", "P5"];
    let all = NAMES.map(Device::new);
    let nodes: Vec<Node> = all.iter().map(|d| d.start()).collect();
    for n in &nodes[1..] {
        n.ok("introduce", json!({"on": false}));
    }
    for i in 1..6 {
        join(&nodes[0], "Desk", &nodes[i], NAMES[i]);
    }
    for n in &nodes[1..] {
        n.ok("introduce", json!({"on": true}));
    }
    let named: Vec<(&Node, &str)> = nodes.iter().zip(NAMES).collect();
    all_know_all(&named);
    settle();
    assert!(nodes[1..].iter().all(|n| count(n, "introduced") == 4));
    drop(named);
    drop(nodes);
    let nodes: Vec<Node> = all.iter().map(|d| d.start()).collect();
    for n in &nodes {
        until("all are here", || {
            let list = n.devices();
            (list.len() == 5 && list.iter().all(|d| d["state"] == "online")).then_some(())
        });
    }
    settle();
    for n in &nodes {
        assert_eq!((n.devices().len(), count(n, "introduced"), count(n, "removed_by")), (5, 0, 0));
        told_at_most(n, 5);
    }
}

#[test]
fn the_one_all_were_paired_with_is_installed_again_and_paired_with_any_one_of_them() {
    let hub = || on_machine("Hub", GUID, "x");
    let (h, a, b, c) = (hub(), Device::new("Aa"), Device::new("Bb"), Device::new("Cc"));
    let (nh, na, nb, nc) = (h.start(), a.start(), b.start(), c.start());
    for (n, name) in [(&na, "Aa"), (&nb, "Bb"), (&nc, "Cc")] {
        join(&nh, "Hub", n, name);
    }
    all_know_all(&[(&nh, "Hub"), (&na, "Aa"), (&nb, "Bb"), (&nc, "Cc")]);
    for n in [&na, &nb, &nc] {
        until("its mark", || (count_in(n, "MachineMark") > 0).then_some(()));
    }
    let old = here(&na, "Hub");
    drop((nh, nc, h));
    let h = hub();
    let nh = h.start();
    join(&nb, "Bb", &nh, "Hub");
    let new = here(&nb, "Hub");
    let one = |n: &Node| {
        until("one hub, the new one", || {
            let hubs: Vec<Value> = n.devices().into_iter().filter(|d| d["name"] == "Hub").collect();
            (hubs.len() == 1 && hubs[0]["id"] == new.as_str() && hubs[0]["mine"] == true).then_some(())
        });
    };
    one(&na);
    one(&nb);
    // This one was away.
    let nc = c.start();
    one(&nc);
    all_know_all(&[(&nh, "Hub"), (&na, "Aa"), (&nb, "Bb"), (&nc, "Cc")]);
    settle();
    all_know_all(&[(&nh, "Hub"), (&na, "Aa"), (&nb, "Bb"), (&nc, "Cc")]);
    for n in [&na, &nb, &nc] {
        assert_eq!(n.event("replaced", |_| true)["old"], old.as_str());
        assert_eq!(count(n, "removed_by"), 0, "nobody was lost on the way");
    }
    // A second time, with another of them, and one that joins only then hears of no old ones.
    drop((nh, h));
    let h = hub();
    let nh = h.start();
    join(&nc, "Cc", &nh, "Hub");
    let d = Device::new("Dd");
    let nd = d.start();
    join(&na, "Aa", &nd, "Dd");
    let all = [(&nh, "Hub"), (&na, "Aa"), (&nb, "Bb"), (&nc, "Cc"), (&nd, "Dd")];
    all_know_all(&all);
    settle();
    all_know_all(&all);
    // It is all kept.
    drop((na, nh));
    let (na, nh) = (a.start(), h.start());
    settle();
    all_know_all(&[(&nh, "Hub"), (&na, "Aa"), (&nb, "Bb"), (&nc, "Cc"), (&nd, "Dd")]);
}

#[test]
fn a_removed_device_does_not_come_back_through_a_third_that_had_not_heard_of_it() {
    let (a, b, c, x) = (Device::new("Desk"), Device::new("Phone"), Device::new("Late"), Device::new("Gone"));
    let (na, nb, nc, nx) = (a.start(), b.start(), c.start(), x.start());
    join(&na, "Desk", &nb, "Phone");
    join(&na, "Desk", &nc, "Late");
    // The late one has it by hand: it says so itself, to everybody.
    join(&nc, "Late", &nx, "Gone");
    all_know_all(&[(&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&nx, "Gone")]);
    let gone = here(&na, "Gone");
    // Its clock is half a day fast.
    let fast = nc.engine.vouch_as_is(bytes(&gone), "Gone", now_ms() + DAY / 2, &[]).unwrap();
    say(&nc, "Desk", fast.clone());
    settle();
    drop(nc);
    na.ok("forget", json!({"id": gone, "everywhere": true}));
    until("the phone heard", || has(&nb, "Gone").is_none().then_some(()));
    for n in [&na, &nb] {
        n.events.lock().unwrap().clear();
    }
    let nc = c.start();
    // The one that was removed goes on saying who is whose.
    until("the late one hears it", || has(&nc, "Gone").is_none().then_some(()));
    settle();
    for n in [&na, &nb, &nc] {
        assert!(has(n, "Gone").is_none() && count(n, "introduced") == 0);
    }
    // Nor to one that joins later, nor with the word the late one had given before.
    let old = nc.engine.vouch_as_is(bytes(&gone), "Gone", now_ms() - 60_000, &[]).unwrap();
    say(&nc, "Desk", old);
    say(&nc, "Desk", fast.clone());
    say(&nc, "Phone", fast);
    settle();
    for n in [&na, &nb, &nc] {
        assert!(has(n, "Gone").is_none() && count(n, "introduced") == 0, "an older word counts for nothing");
    }
    // Nor by what it says of itself, or one that hangs on it.
    settle();
    let d = Device::new("New");
    let nd = d.start();
    join(&nb, "Phone", &nd, "New");
    all_know_all(&[(&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&nd, "New")]);
    settle();
    all_know_all(&[(&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&nd, "New")]);
    // By hand, on one of them: then all have it again.
    join(&nb, "Phone", &nx, "Gone");
    let all = [(&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&nd, "New"), (&nx, "Gone")];
    all_know_all(&all);
    settle();
    all_know_all(&all);
}

#[test]
fn a_guest_does_not_come_back_as_his_own_through_a_third_that_had_not_heard_of_it() {
    let (a, b, c, x) = (Device::new("Desk"), Device::new("Phone"), Device::new("Late"), Device::new("Friend"));
    let (na, nb, nc, nx) = (a.start(), b.start(), c.start(), x.start());
    join(&na, "Desk", &nb, "Phone");
    join(&na, "Desk", &nc, "Late");
    join(&nc, "Late", &nx, "Friend");
    all_know_all(&[(&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&nx, "Friend")]);
    let friend = here(&na, "Friend");
    drop(nc);
    assert_eq!(na.ok("demote", json!({"id": friend}))["removed"], true);
    until("the phone heard", || has(&nb, "Friend").is_none().then_some(()));
    let nc = c.start();
    until("the late one hears it", || (!is_own(&nc, "Friend")).then_some(()));
    say(&nc, "Desk", nc.engine.vouch_as_is(bytes(&friend), "Friend", now_ms(), &[]).unwrap());
    settle();
    assert!(has(&na, "Friend").is_none() && has(&nb, "Friend").is_none());
    assert_eq!(has(&nc, "Friend").unwrap()["mine"], false, "paired by hand there, so it stays as a guest");
    // His own again where it still is: all have it again.
    nc.ok("set_mine", json!({"id": friend, "mine": true}));
    all_know_all(&[(&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&nx, "Friend")]);
}

#[test]
fn a_statement_counts_only_as_it_was_signed_by_one_of_his_own() {
    let (a, b, l, f) = (Device::new("Desk"), Device::new("Phone"), Device::new("Liar"), Device::new("Friend"));
    let (na, nb, nl, nf) = (a.start(), b.start(), l.start(), f.start());
    join(&na, "Desk", &nb, "Phone");
    join(&na, "Desk", &nl, "Liar");
    guest(&na, &nf, "Friend");
    until("the liar", || is_own(&nb, "Liar").then_some(()));
    here(&nl, "Phone");
    let base = names_of(&na);
    let desk = bytes(&here(&nl, "Desk"));
    // In the phone's name, with the liar's own signature.
    let mut m = nl.engine.vouch_as_is([1; 32], "Forged", now_ms(), &[]).unwrap();
    m.by = key(&here(&nl, "Phone"));
    say(&nl, "Desk", m);
    // Changed on the way, from the day after tomorrow, or hanging on a stranger or a friend.
    let mut m = nb.engine.vouch_as_is([2; 32], "Changed", now_ms(), &[]).unwrap();
    m.who = DeviceId([3; 32]);
    say(&nl, "Desk", m);
    say(&nl, "Desk", nl.engine.vouch_as_is([4; 32], "Later", now_ms() + 2 * DAY, &[]).unwrap());
    say(&nl, "Desk", nl.engine.vouch_as_is([5; 32], "Hanging", now_ms(), &[[6; 32]]).unwrap());
    // Signed by a friend, who is nobody's own.
    say(&nl, "Desk", nf.engine.vouch_as_is([7; 32], "Befriended", now_ms(), &[]).unwrap());
    // Of the friend: it is not raised, and not passed on.
    let friend = bytes(&here(&na, "Friend"));
    say(&nl, "Desk", nl.engine.vouch_as_is(friend, "Friend", now_ms(), &[]).unwrap());
    settle();
    assert_eq!(names_of(&na), base);
    assert!(!is_own(&na, "Friend"));
    // A good one, passed on by another: it hangs on who signed it, not on who said it.
    say(&nl, "Desk", nb.engine.vouch_as_is([8; 32], "Good", now_ms(), &[]).unwrap());
    until("it is taken", || has(&na, "Good").filter(|d| d["added_by"] == "Phone").map(drop));
    // Twenty an hour of one origin, whoever passes them on: one of the phone's is used.
    for n in 20..45 {
        let m = nb.engine.vouch_as_is([n; 32], &format!("Many {n}"), now_ms(), &[]).unwrap();
        let from = if n % 2 == 0 { &nb } else { &nl };
        assert!(from.engine.send_as_is(desk, &m.into()));
    }
    settle();
    assert_eq!(names_of(&na).iter().filter(|n| n.starts_with("Many")).count(), 19);
}

#[test]
fn what_a_stolen_device_brought_goes_with_it_whatever_the_thief_says() {
    let stolen = || on_machine("Stolen", GUID, "x");
    let (a, b, c, s, t) =
        (Device::new("Desk"), Device::new("Phone"), Device::new("Late"), stolen(), Device::new("Thief"));
    let (na, nb, nc, ns, nt) = (a.start(), b.start(), c.start(), s.start(), t.start());
    join(&na, "Desk", &nb, "Phone");
    join(&na, "Desk", &nc, "Late");
    join(&na, "Desk", &ns, "Stolen");
    until("known", || is_own(&nc, "Stolen").then_some(()));
    join(&ns, "Stolen", &nt, "Thief");
    all_know_all(&[(&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&ns, "Stolen"), (&nt, "Thief")]);
    // Installed again and brought by the thief's own: it takes its old place, and the thief's still hangs on it.
    for n in [&na, &nb, &nc] {
        until("its mark", || (count_in(n, "MachineMark") > 0).then_some(()));
    }
    drop((ns, s));
    let s = stolen();
    let ns = s.start();
    join(&nt, "Thief", &ns, "Stolen");
    for n in [&na, &nb, &nc] {
        n.event("replaced", |_| true);
    }
    settle();
    let id = here(&na, "Stolen");
    // The thief's device says of the stolen one that it is his, tomorrow.
    let late = nt.engine.vouch_as_is(bytes(&id), "Stolen", now_ms() + DAY / 2, &[]).unwrap();
    say(&nt, "Late", late.clone());
    drop(nc);
    let also = na.ok("forget", json!({"id": id, "everywhere": true}))["also"].clone();
    assert_eq!((also.as_array().unwrap().len(), &also[0]["name"]), (1, &json!("Thief")));
    until("the phone too", || (names_of(&nb) == ["Desk", "Late"]).then_some(()));
    let nc = c.start();
    until("and the late one", || (names_of(&nc) == ["Desk", "Phone"]).then_some(()));
    settle();
    for (n, others) in [(&na, ["Late", "Phone"]), (&nb, ["Desk", "Late"]), (&nc, ["Desk", "Phone"])] {
        assert_eq!(names_of(n), others);
    }
}

// ---------------------------------------------------------------- he says who stays

/// What `brought` lists, by name, and whether each is here.
fn hang_on(n: &Node, name: &str) -> Vec<(String, bool)> {
    let list = n.ok("brought", json!({"id": has(n, name).unwrap()["id"]}))["devices"].clone();
    let one = |d: &Value| {
        assert!(d["kind"] == "computer" && d["id"] == has(n, d["name"].as_str().unwrap()).unwrap()["id"]);
        (d["name"].as_str().unwrap().to_owned(), d["online"] == true)
    };
    let mut out: Vec<_> = list.as_array().unwrap().iter().map(one).collect();
    out.sort();
    out
}

fn part(n: &Node, cmd: &str, name: &str, everywhere: bool, keep: &[&str]) -> Vec<String> {
    let id = |k: &str| has(n, k).unwrap()["id"].clone();
    let keep: Vec<Value> = keep.iter().map(|k| id(k)).collect();
    let said = n.ok(cmd, json!({"id": id(name), "everywhere": everywhere, "keep": keep}));
    said["also"].as_array().unwrap().iter().map(|a| a["name"].as_str().unwrap().to_owned()).collect()
}

fn forget_events(nodes: &[&Node]) {
    nodes.iter().for_each(|n| n.events.lock().unwrap().clear());
}

/// Nobody was dropped, not even for a moment: nothing went along with another, and nobody came anew.
fn nobody_flickered(nodes: &[&Node]) {
    for n in nodes {
        assert_eq!(count(n, "introduced"), 0);
        for e in n.events.lock().unwrap().iter().filter(|e| e["name"] == "removed_by" || e["name"] == "demoted") {
            assert_eq!(e["data"]["also"], json!([]), "{e}");
        }
    }
}

#[test]
fn the_old_hub_goes_and_the_others_keep_each_other_also_one_that_was_away() {
    let all = ["Hub", "Desk", "Phone", "Late"].map(Device::new);
    let [h, a, b, c] = &all;
    let (nh, na, nb, nc) = (h.start(), a.start(), b.start(), c.start());
    for (n, name) in [(&na, "Desk"), (&nb, "Phone"), (&nc, "Late")] {
        join(&nh, "Hub", n, name);
    }
    all_know_all(&[(&nh, "Hub"), (&na, "Desk"), (&nb, "Phone"), (&nc, "Late")]);
    here(&na, "Phone");
    here(&nb, "Late");
    settle();
    drop(nc);
    until("away", || (has(&na, "Late")?["state"] != "online").then_some(()));
    assert_eq!(hang_on(&na, "Hub"), [("Late".into(), false), ("Phone".into(), true)]);
    assert_eq!(hang_on(&na, "Phone"), []);
    forget_events(&[&na, &nb]);
    assert_eq!(part(&na, "forget", "Hub", true, &["Late", "Phone"]), [""; 0]);
    until("the phone heard", || has(&nb, "Hub").is_none().then_some(()));
    settle();
    assert_eq!((names_of(&na), names_of(&nb)), (vec!["Late".into(), "Phone".into()], vec!["Desk".into(), "Late".into()]));
    nobody_flickered(&[&na, &nb]);
    // The one that was away hears it from the phone alone, in the desk's own words.
    drop(na);
    let nc = c.start();
    until("the late one heard", || has(&nc, "Hub").is_none().then_some(()));
    settle();
    assert_eq!(names_of(&nc), ["Desk", "Phone"]);
    let na = a.start();
    here(&nc, "Desk");
    settle();
    nobody_flickered(&[&nb, &nc]);
    // It is all kept, and nothing hangs on the hub any more: each of them brings a new one to all.
    drop((na, nb, nc));
    let (na, nb, nc) = (a.start(), b.start(), c.start());
    let d = Device::new("New");
    let nd = d.start();
    join(&nc, "Late", &nd, "New");
    all_know_all(&[(&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&nd, "New")]);
    drop(nh);
}

#[test]
fn a_chain_that_loses_a_link_holds_together_when_he_says_so() {
    let all = ["One", "Two", "Three", "Four"].map(Device::new);
    let mut n: Vec<Node> = all.iter().map(Device::start).collect();
    join(&n[0], "One", &n[1], "Two");
    join(&n[1], "Two", &n[2], "Three");
    join(&n[2], "Three", &n[3], "Four");
    all_know_all(&[(&n[0], "One"), (&n[1], "Two"), (&n[2], "Three"), (&n[3], "Four")]);
    here(&n[0], "Four");
    settle();
    let four = n.pop().unwrap();
    drop(four);
    let three = &n[2];
    assert_eq!(hang_on(&n[0], "Two").iter().map(|d| d.0.as_str()).collect::<Vec<_>>(), ["Four", "Three"]);
    // From the third one's side only the first is parted; the last hangs on it by hand.
    assert_eq!(hang_on(three, "Two").iter().map(|d| d.0.as_str()).collect::<Vec<_>>(), ["One"]);
    forget_events(&[&n[0], three]);
    assert_eq!(part(three, "forget", "Two", true, &["One"]), [""; 0]);
    until("the first heard", || has(&n[0], "Two").is_none().then_some(()));
    settle();
    let four = all[3].start();
    until("the last heard", || has(&four, "Two").is_none().then_some(()));
    all_know_all(&[(&n[0], "One"), (&n[2], "Three"), (&four, "Four")]);
    here(&n[0], "Four");
    settle();
    nobody_flickered(&[&n[0], three, &four]);
}

#[test]
fn it_does_not_matter_whether_who_stays_or_who_goes_is_heard_first() {
    // Five in a row, so that one of them stands on the other side of a second.
    let names = ["One", "Two", "Three", "Four", "Five"];
    let all = names.map(Device::new);
    let n: Vec<Node> = all.iter().map(Device::start).collect();
    for i in 0..4 {
        join(&n[i], names[i], &n[i + 1], names[i + 1]);
    }
    let each: Vec<(&Node, &str)> = n.iter().zip(names).collect();
    all_know_all(&each);
    here(&n[4], "One");
    here(&n[4], "Three");
    settle();
    let stay = [&n[0], &n[2], &n[3], &n[4]];
    forget_events(&stay);
    // It passes on no word of who is whose, so the removal comes alone.
    n[4].ok("introduce", json!({"on": false}));
    assert_eq!(part(&n[4], "forget", "Two", true, &["One"]), [""; 0]);
    until("all heard", || stay.iter().all(|x| has(x, "Two").is_none()).then_some(()));
    settle();
    let left: Vec<(&Node, &str)> = [0, 2, 3, 4].map(|i| each[i]).into();
    all_know_all(&left);
    nobody_flickered(&stay);
    // And with it, afterwards.
    n[4].ok("introduce", json!({"on": true}));
    settle();
    all_know_all(&left);
    nobody_flickered(&stay);
    // What hangs on the one between still does: with it, by the old way, goes who was behind it.
    n[4].ok("forget", json!({"id": here(&n[4], "Four"), "everywhere": true}));
    until("the third is gone there too", || (names_of(&n[4]) == ["One"]).then_some(()));
    // The word came first here: said before anything was removed.
    let (x, y, z) = (Device::new("Xx"), Device::new("Yy"), Device::new("Zz"));
    let (nx, ny, nz) = (x.start(), y.start(), z.start());
    join(&nx, "Xx", &ny, "Yy");
    join(&nx, "Xx", &nz, "Zz");
    here(&ny, "Zz");
    let h = Device::new("Ww");
    let nw = h.start();
    join(&nx, "Xx", &nw, "Ww");
    all_know_all(&[(&nx, "Xx"), (&ny, "Yy"), (&nz, "Zz"), (&nw, "Ww")]);
    let word = ny.engine.vouch_as_is(bytes(&here(&ny, "Ww")), "Ww", now_ms(), &[]).unwrap();
    say(&ny, "Zz", word);
    settle();
    forget_events(&[&ny, &nz, &nw]);
    part(&ny, "forget", "Xx", true, &["Zz", "Ww"]);
    until("heard", || (has(&nz, "Xx").is_none() && has(&nw, "Xx").is_none()).then_some(()));
    settle();
    all_know_all(&[(&ny, "Yy"), (&nz, "Zz"), (&nw, "Ww")]);
    nobody_flickered(&[&ny, &nz, &nw]);
}

#[test]
fn a_name_he_does_not_know_goes_everywhere_while_the_rest_stay() {
    let all = ["Hub", "Desk", "Phone", "Late", "Thief"].map(Device::new);
    let [h, a, b, c, t] = &all;
    let (nh, na, nb, nc, nt) = (h.start(), a.start(), b.start(), c.start(), t.start());
    for (n, name) in [(&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&nt, "Thief")] {
        join(&nh, "Hub", n, name);
    }
    // The thief had the phone in hand too: what stays would hold it.
    join(&nb, "Phone", &nt, "Thief");
    all_know_all(&[(&nh, "Hub"), (&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&nt, "Thief")]);
    here(&nc, "Phone");
    settle();
    drop(nc);
    assert_eq!(part(&na, "forget", "Hub", true, &["Late", "Phone"]), ["Thief"]);
    until("the phone too", || (names_of(&nb) == ["Desk", "Late"]).then_some(()));
    let nc = c.start();
    until("and the late one", || (names_of(&nc) == ["Desk", "Phone"]).then_some(()));
    // The thief's goes on talking of itself, and of the hub.
    let hub = bytes(has(&nt, "Hub").unwrap()["id"].as_str().unwrap());
    let word = nt.engine.vouch_as_is(hub, "Hub", now_ms(), &[]).unwrap();
    say(&nc, "Desk", word);
    settle();
    for (n, others) in [(&na, ["Late", "Phone"]), (&nb, ["Desk", "Late"]), (&nc, ["Desk", "Phone"])] {
        assert_eq!(names_of(n), others);
    }
}

#[test]
fn what_the_removed_one_says_later_against_those_that_stay_does_not_count_whoever_passes_it_on() {
    let all = ["Hub", "Desk", "Phone", "Late", "Extra", "More"].map(Device::new);
    let [h, a, b, c, e, m] = &all;
    let (nh, na, nb, nc, ne, nm) = (h.start(), a.start(), b.start(), c.start(), e.start(), m.start());
    for (n, name) in [(&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&ne, "Extra"), (&nm, "More")] {
        join(&nh, "Hub", n, name);
    }
    let all = [(&nh, "Hub"), (&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&ne, "Extra"), (&nm, "More")];
    all_know_all(&all);
    // This one the late one has by hand.
    join(&nc, "Late", &nm, "More");
    here(&nc, "Desk");
    settle();
    drop(nc);
    assert_eq!(part(&na, "forget", "Hub", true, &["Phone", "Late", "Extra", "More"]), [""; 0]);
    until("all heard", || [&nb, &ne, &nm].iter().all(|n| has(n, "Hub").is_none()).then_some(()));
    drop((na, nb, ne, nm));
    // The late one meets the hub alone, and believes it: it has heard nothing.
    let nc = c.start();
    let late = here(&nh, "Late");
    let id = |name: &str| has(&nh, name).unwrap()["id"].clone();
    let (phone, extra, more) = (id("Phone"), id("Extra"), id("More"));
    nh.ok("forget", json!({"id": phone, "everywhere": true}));
    // As an older version says it, and with a time that no word can beat.
    let who = key(extra.as_str().unwrap());
    let gone = Gone { who, age_ms: 0, seen_ms: now_ms() + 2 * DAY, again: false };
    assert!(nh.engine.send_as_is(bytes(&late), &gone.into()));
    nh.ok("demote", json!({"id": more}));
    until("it is believed there", || {
        (has(&nc, "Phone").is_none() && has(&nc, "Extra").is_none() && !is_own(&nc, "More")).then_some(())
    });
    drop(nh);
    // The desk alone puts it right.
    let na = a.start();
    until("they are back", || ["Phone", "Extra", "More"].iter().all(|x| is_own(&nc, x)).then_some(()));
    let (nb, ne, nm) = (b.start(), e.start(), m.start());
    all_know_all(&[(&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&ne, "Extra"), (&nm, "More")]);
    settle();
    all_know_all(&[(&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&ne, "Extra"), (&nm, "More")]);
    nobody_flickered(&[&na, &nb, &ne, &nm]);
    for n in [&na, &nb, &ne, &nm] {
        assert_eq!((count(n, "removed_by"), count(n, "demoted")), (0, 0));
    }
    // In another's name it needs that one's signature.
    let m = Parted {
        by: key(&here(&ne, "Desk")),
        who: key(&here(&ne, "Phone")),
        at_ms: now_ms(),
        guest: false,
        again: false,
        stays: List::new(Vec::new()).unwrap(),
        signature: Box::new([1; 64]),
        seen_ms: 0,
        age_ms: 0,
        told_ms: 0,
    };
    say(&ne, "Late", m);
    settle();
    assert!(is_own(&nc, "Phone"));
}

#[test]
fn a_hub_that_is_a_guest_from_now_on_parts_nobody_he_keeps() {
    let all = ["Hub", "Desk", "Phone", "Late", "Thief"].map(Device::new);
    let [h, a, b, c, t] = &all;
    let (nh, na, nb, nc, nt) = (h.start(), a.start(), b.start(), c.start(), t.start());
    for (n, name) in [(&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&nt, "Thief")] {
        join(&nh, "Hub", n, name);
    }
    all_know_all(&[(&nh, "Hub"), (&na, "Desk"), (&nb, "Phone"), (&nc, "Late"), (&nt, "Thief")]);
    here(&nc, "Phone");
    settle();
    drop(nc);
    assert_eq!(part(&na, "demote", "Hub", true, &["Phone", "Late"]), ["Thief"]);
    until("the phone heard", || (!is_own(&nb, "Hub") && has(&nb, "Thief").is_none()).then_some(()));
    drop(na);
    let nc = c.start();
    until("the late one heard", || (!is_own(&nc, "Hub") && has(&nc, "Thief").is_none()).then_some(()));
    settle();
    let na = a.start();
    here(&na, "Late");
    settle();
    assert_eq!(names_of(&na), ["Hub", "Late", "Phone"]);
    assert_eq!(names_of(&nb), ["Desk", "Hub", "Late"]);
    assert_eq!(names_of(&nc), ["Desk", "Hub", "Phone"]);
    assert!([&na, &nb, &nc].iter().all(|n| !is_own(n, "Hub")));
    assert!(is_own(&na, "Phone") && is_own(&nb, "Late") && is_own(&nc, "Desk"));
}

#[test]
fn gone_only_here_leaves_here_whom_he_keeps_and_no_list_means_as_ever() {
    let all = ["Hub", "Desk", "Phone", "Late"].map(Device::new);
    let [h, a, b, c] = &all;
    let (nh, na, nb, nc) = (h.start(), a.start(), b.start(), c.start());
    for (n, name) in [(&na, "Desk"), (&nb, "Phone"), (&nc, "Late")] {
        join(&nh, "Hub", n, name);
    }
    all_know_all(&[(&nh, "Hub"), (&na, "Desk"), (&nb, "Phone"), (&nc, "Late")]);
    // The two stand by each other too, so the kept one goes on speaking of the other.
    join(&nb, "Phone", &nc, "Late");
    here(&na, "Phone");
    settle();
    let hub = has(&na, "Hub").unwrap()["id"].clone();
    for bad in [json!("Phone"), json!(["Phone"]), json!([1])] {
        assert_eq!(na.ask("forget", json!({"id": hub, "keep": bad}))["ok"], false);
    }
    assert_eq!(names_of(&na), ["Hub", "Late", "Phone"], "nothing was done by halves");
    assert_eq!(part(&na, "forget", "Hub", false, &["Phone"]), ["Late"]);
    settle();
    assert_eq!(names_of(&na), ["Phone"]);
    assert_eq!(has(&na, "Phone").unwrap()["added_by"], Value::Null);
    assert_eq!((names_of(&nb), names_of(&nc)), (vec!["Desk".into(), "Hub".into(), "Late".into()], vec!["Desk".into(), "Hub".into(), "Phone".into()]));
    drop(na);
    let na = a.start();
    here(&na, "Phone");
    settle();
    assert_eq!(names_of(&na), ["Phone"]);
    // None kept.
    let also = part(&nb, "forget", "Hub", false, &[]);
    assert_eq!((also, names_of(&nb)), (vec!["Desk".into()], vec!["Late".into()]));
    let (x, y, z) = (Device::new("Xx"), Device::new("Yy"), Device::new("Zz"));
    let (nx, ny, nz) = (x.start(), y.start(), z.start());
    join(&nx, "Xx", &ny, "Yy");
    join(&nx, "Xx", &nz, "Zz");
    until("known", || (is_own(&ny, "Zz") && is_own(&nz, "Yy")).then_some(()));
    assert_eq!(part(&ny, "forget", "Xx", false, &[]), ["Zz"]);
    assert_eq!(names_of(&ny), [""; 0]);
    let also = nz.ok("forget", json!({"id": here(&nz, "Xx"), "everywhere": false}))["also"].clone();
    assert_eq!((also[0]["name"].clone(), names_of(&nz)), (json!("Yy"), vec![]));
}

#[test]
fn paired_by_hand_while_new_connections_keep_coming_between_the_two() {
    let all = ["Hub", "Desk", "Phone"].map(Device::new);
    let (nh, na, nb) = (all[0].start(), all[1].start(), all[2].start());
    join(&nh, "Hub", &na, "Desk");
    join(&nh, "Hub", &nb, "Phone");
    meet(&na, "Desk", &nb, "Phone");
    let (at_b, at_a) = (here(&na, "Phone"), here(&nb, "Desk"));
    let by = |n: &Node, name: &str| has(n, name).unwrap()["added_by"].clone();
    assert_eq!((by(&na, "Phone"), by(&nb, "Desk")), (json!("Hub"), json!("Hub")));
    // Each asks once: whichever has the smaller key, it is the asker one time and the asked the other.
    for (asked, asker) in [(&na, &nb), (&nb, &na)] {
        for n in [asked, asker] {
            n.events.lock().unwrap().clear();
        }
        let over = std::sync::atomic::AtomicBool::new(false);
        std::thread::scope(|s| {
            for (n, to) in [(&na, &at_b), (&nb, &at_a)] {
                let over = &over;
                s.spawn(move || {
                    for _ in 0..40 {
                        if over.load(std::sync::atomic::Ordering::SeqCst) {
                            return;
                        }
                        n.engine.call_again(bytes(to));
                        std::thread::sleep(Duration::from_millis(15));
                    }
                });
            }
            let (x, y) = numbers(asked, asker);
            assert_eq!(x["number"], y["number"]);
            asker.ok("pair_answer", json!({"yes": true}));
            std::thread::sleep(Duration::from_millis(300));
            assert_eq!(count(asked, "paired") + count(asker, "paired"), 0, "one yes is not two");
            asked.ok("pair_answer", json!({"yes": true}));
            for n in [asked, asker] {
                n.event("paired", |_| true);
            }
            over.store(true, std::sync::atomic::Ordering::SeqCst);
        });
        until("one connection is left", || {
            (na.engine.lines(bytes(&at_b)) == 1 && nb.engine.lines(bytes(&at_a)) == 1).then_some(())
        });
        assert_eq!([&na, &nb].map(|n| (count(n, "paired"), count(n, "error"))), [(1, 0), (1, 0)]);
        assert_eq!((by(&na, "Phone"), by(&nb, "Desk")), (Value::Null, Value::Null), "it is by his own hand now");
    }
}

#[test]
fn an_older_word_over_an_older_connection_changes_nothing() {
    let all = ["Desk", "Phone"].map(Device::new);
    let (na, nb) = (all[0].start(), all[1].start());
    join(&na, "Desk", &nb, "Phone");
    let (at_b, at_a) = (bytes(&here(&na, "Phone")), here(&nb, "Desk"));
    // While pairing is open no connection is given up, so there are two to speak over.
    na.ok("pair_open", json!({}));
    nb.ok("pair_open", json!({}));
    let no: Message = YouMay { rights: Rights::CAREFUL }.into();
    let stays = |want: bool| (0..10).for_each(|_| {
        std::thread::sleep(Duration::from_millis(50));
        assert_eq!(may(&nb, &at_a), want);
    });
    assert!(na.engine.call_again(at_b));
    until("two of them", || (nb.engine.lines(bytes(&at_a)) == 2).then_some(()));
    settle();
    stays(true);
    // The older one says what was true a while ago.
    assert!(na.engine.over_one(at_b, false, Some(&no)));
    stays(true);
    // The newest is believed.
    assert!(na.engine.over_one(at_b, true, Some(&no)));
    until("the newest one's word", || (!may(&nb, &at_a)).then_some(()));
    stays(false);
    assert!(na.engine.call_again(at_b));
    until("the greeting of the next one", || may(&nb, &at_a).then_some(()));
    // It breaks off: what the one before it said last counts again.
    assert!(na.engine.over_one(at_b, true, None));
    until("the word of the one that is left", || (!may(&nb, &at_a)).then_some(()));
}
