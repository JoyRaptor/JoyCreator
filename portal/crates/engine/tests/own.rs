//! What the owner's devices know of each other without being asked (contract 1.22): one pairing brings all of them, an
//! app installed again takes its own old place, and one that is not his any more is a guest everywhere.

mod common;

use std::{sync::Arc, time::Duration};

use common::*;
use joyportal_contract::{
    DeviceId, Message,
    messages::{DeviceKind, Introduce, MachineMark, Standing},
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
fn a_guest_an_introduced_one_and_one_without_a_mark_take_nobodys_place() {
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
    // One the desk brings.
    let i = of("Brought");
    let ni = i.start();
    join(&na, "Desk", &ni, "Brought");
    until("brought", || is_own(&nt, "Brought").then_some(()));
    let brought = here(&nt, "Brought");
    until("its mark", || {
        let all = nt.ok("traffic", json!({}));
        let all = all.as_array().unwrap().iter();
        all.into_iter().any(|t| t["device"] == brought.as_str() && t["kinds"]["MachineMark"][1] == 1).then_some(())
    });
    settle();
    assert_eq!((names_of(&nt), count(&nt, "replaced")), (["Brought", "Desk", "Guest", "Old"].map(str::to_owned).to_vec(), 0));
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
fn only_an_own_device_paired_by_hand_is_believed_about_who_is_a_guest() {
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
    // One that the tablet knows only through the desk.
    say(&nl, "Tablet", Standing { who: key(&here(&nt, "Desk")), own: false, age_ms: 0 });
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
