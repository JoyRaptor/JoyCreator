//! Own devices are told of each other, and of removals.

mod common;

use common::*;
use joyportal_contract::{
    DeviceId, Message, Rights,
    door::{Door, Peer},
    messages::{DeviceKind, Introduce},
    wire::{Line, List},
};
use serde_json::{Value, json};

fn has(n: &Node, name: &str) -> Option<Value> {
    n.devices().into_iter().find(|d| d["name"] == name)
}

/// `a` and `b`, already paired, mark each other as own. `other` helpers assume one device; these go by name.
fn own(a: &Node, b: &Node, a_name: &str, b_name: &str) {
    // Two may have the name: the one that is here.
    let online = |n: &Node, name: &str| n.devices().into_iter().find(|d| d["name"] == name && d["state"] == "online");
    let id = |n: &Node, name: &str| until(name, || online(n, name))["id"].clone();
    let (at_b, at_a) = (id(a, b_name), id(b, a_name));
    a.ok("set_mine", json!({"id": at_b, "mine": true}));
    b.ok("set_mine", json!({"id": at_a, "mine": true}));
    until("the rights", || {
        let may = |n: &Node, to: &Value| n.ask("input", json!({"to": to, "ev": []}))["ok"] == true;
        (may(a, &at_b) && may(b, &at_a)).then_some(())
    });
}

/// Pair a second device to `a`, whose first pairing's events are done with.
fn pair_more(a: &Node, b: &Node, b_name: &str) {
    a.events.lock().unwrap().clear();
    let (x, y) = numbers(a, b);
    assert_eq!(x["number"], y["number"]);
    a.ok("pair_answer", json!({"yes": true}));
    b.ok("pair_answer", json!({"yes": true}));
    until("paired", || has(a, b_name).map(drop));
}

#[test]
fn own_devices_are_introduced_only_with_the_setting_on_and_removals_reach_one_that_was_away() {
    let (a, b, c) = (Device::new("Desk"), Device::new("Phone"), Device::new("Laptop"));
    let (na, nb, nc) = (a.start(), b.start(), c.start());
    all_off(&[&na, &nb, &nc]);
    pair(&na, &nb);
    own(&na, &nb, "Desk", "Phone");
    pair_more(&na, &nc, "Laptop");
    own(&na, &nc, "Desk", "Laptop");
    // Off: nothing is said.
    std::thread::sleep(std::time::Duration::from_secs(1));
    assert!(has(&nb, "Laptop").is_none() && has(&nc, "Phone").is_none());
    for n in [&na, &nb, &nc] {
        n.ok("introduce", json!({"on": true}));
    }
    until("each knows the other", || (has(&nb, "Laptop").is_some() && has(&nc, "Phone").is_some()).then_some(()));
    let there = has(&nb, "Laptop").unwrap();
    assert_eq!((&there["added_by"], &there["mine"]), (&json!("Desk"), &json!(true)));
    assert_eq!(nb.event("introduced", |_| true)["mark"], there["mark"]);
    until("they connect by themselves", || (has(&nb, "Laptop")?["state"] == "online").then_some(()));
    // The phone knows the laptop only by introduction: it does not believe it about removing anybody.
    nc.ok("forget", json!({"id": has(&nc, "Desk").unwrap()["id"], "everywhere": true}));
    std::thread::sleep(std::time::Duration::from_secs(2));
    assert!(has(&nb, "Desk").is_some(), "the phone kept the desk");
    // The desk removes the laptop while the phone is away.
    let laptop = has(&na, "Laptop").unwrap()["id"].clone();
    drop(nb);
    na.ok("forget", json!({"id": laptop, "everywhere": true}));
    let nb = b.start();
    until("the removal arrives", || has(&nb, "Laptop").is_none().then_some(()));
    assert_eq!(nb.event("removed_by", |_| true)["by"], "Desk");
    std::thread::sleep(std::time::Duration::from_secs(1));
    assert!(has(&nb, "Laptop").is_none(), "it does not come back");
}

/// For those who are more private.
fn all_off(nodes: &[&Node]) {
    for n in nodes {
        assert_eq!(n.ok("introduce", json!({}))["on"], true, "on by itself");
        assert_eq!(n.ok("introduce", json!({"on": false}))["on"], false);
    }
}

fn bytes(id: &str) -> [u8; 32] {
    std::array::from_fn(|i| u8::from_str_radix(&id[i * 2..i * 2 + 2], 16).unwrap())
}

fn id_of(n: &Node, name: &str) -> String {
    until(name, || has(n, name))["id"].as_str().unwrap().to_owned()
}

/// `liar` says to the device it knows as `to` that `who` is one of the owner's.
fn lie(liar: &Node, to: &str, who: [u8; 32], name: &str) {
    let to = bytes(&id_of(liar, to));
    let m: Message = Introduce {
        who: DeviceId(who),
        name: Line::tidy(name),
        device: DeviceKind::Windows,
        relay: Line::tidy(""),
        addrs: List::new(Vec::new()).unwrap(),
    }
    .into();
    until("the lie is sent", || liar.engine.send_as_is(to, &m).then_some(()));
}

fn pair_fresh(a: &Node, b: &Node, b_name: &str) {
    a.events.lock().unwrap().clear();
    b.events.lock().unwrap().clear();
    pair_more(a, b, b_name);
}

fn settle() {
    std::thread::sleep(std::time::Duration::from_secs(1));
}

fn names_of(n: &Node) -> Vec<String> {
    let mut out: Vec<String> = n.devices().iter().map(|d| d["name"].as_str().unwrap().to_owned()).collect();
    out.sort();
    out
}

#[test]
fn a_device_that_lies_gets_nowhere_and_what_it_brought_goes_with_it() {
    let (a, b, f, c) = (Device::new("Desk"), Device::new("Liar"), Device::new("Friend"), Device::new("Laptop"));
    let (na, nb, nf, nc) = (a.start(), b.start(), f.start(), c.start());
    pair(&na, &nb);
    own(&na, &nb, "Desk", "Liar");
    pair_fresh(&na, &nf, "Friend");
    pair_fresh(&nb, &nc, "Laptop");
    for n in [&na, &nb] {
        n.ok("introduce", json!({"on": true}));
    }
    settle();
    let friend = bytes(&id_of(&na, "Friend"));
    let me = bytes(&id_of(&nb, "Desk"));
    let liar = bytes(&id_of(&na, "Liar"));
    // Itself, the desk, and a friend the desk knows: nothing changes, and the friend is not raised.
    lie(&nb, "Desk", liar, "Self");
    lie(&nb, "Desk", me, "Me");
    lie(&nb, "Desk", friend, "Raised");
    settle();
    assert_eq!(names_of(&na), ["Friend", "Liar"]);
    assert_eq!(has(&na, "Friend").unwrap()["mine"], false);
    // A removed key does not come back.
    lie(&nb, "Desk", [1; 32], "One");
    let one = id_of(&na, "One");
    na.ok("forget", json!({"id": one, "everywhere": true}));
    lie(&nb, "Desk", [1; 32], "One");
    // One by hand: the laptop, introduced first, then paired.
    let laptop = bytes(&id_of(&nb, "Laptop"));
    lie(&nb, "Desk", laptop, "Laptop");
    until("introduced", || has(&na, "Laptop").map(drop));
    assert_eq!(has(&na, "Laptop").unwrap()["added_by"], "Liar");
    pair_fresh(&na, &nc, "Laptop");
    until("by hand", || has(&na, "Laptop").filter(|d| d["added_by"].is_null() && d["mine"] == false).map(drop));
    // Twenty an hour: two are used.
    for n in 12..=40 {
        lie(&nb, "Desk", [n; 32], &format!("Extra {n}"));
    }
    settle();
    let extras: Vec<String> = (12..30).map(|n| format!("Extra {n}")).collect();
    let mut now = extras.clone();
    now.extend(["Friend", "Laptop", "Liar"].map(str::to_owned));
    assert_eq!(names_of(&na), now);
    // Removing the liar takes what it brought, and says so.
    let answer = na.ok("forget", json!({"id": id_of(&na, "Liar"), "everywhere": true}));
    let mut also: Vec<&str> = answer["also"].as_array().unwrap().iter().map(|g| g["name"].as_str().unwrap()).collect();
    also.sort();
    assert_eq!(also, extras);
    assert_eq!(names_of(&na), ["Friend", "Laptop"]);
    // A removed one paired by hand again stays, also after a restart.
    na.ok("forget", json!({"id": id_of(&na, "Friend"), "everywhere": true}));
    nf.ok("forget", json!({"id": id_of(&nf, "Desk")}));
    pair_fresh(&na, &nf, "Friend");
    settle();
    drop(na);
    let na = a.start();
    assert_eq!(names_of(&na), ["Friend", "Laptop"]);
}

#[test]
fn a_removal_takes_what_was_brought_on_a_device_that_was_away() {
    let (a, b, d) = (Device::new("Desk"), Device::new("Liar"), Device::new("Tablet"));
    let (na, nb, nd) = (a.start(), b.start(), d.start());
    pair(&na, &nb);
    own(&na, &nb, "Desk", "Liar");
    pair_fresh(&na, &nd, "Tablet");
    own(&na, &nd, "Desk", "Tablet");
    pair_fresh(&nd, &nb, "Liar");
    own(&nd, &nb, "Tablet", "Liar");
    for n in [&na, &nb, &nd] {
        n.ok("introduce", json!({"on": true}));
    }
    settle();
    lie(&nb, "Tablet", [9; 32], "Stranger");
    until("introduced", || has(&nd, "Stranger").map(drop));
    drop(nd);
    na.ok("forget", json!({"id": id_of(&na, "Liar"), "everywhere": true}));
    let nd = d.start();
    let told = nd.event("removed_by", |_| true);
    assert_eq!((&told["name"], &told["also"][0]["name"]), (&json!("Liar"), &json!("Stranger")));
    assert_eq!(names_of(&nd), ["Desk"]);
}

#[test]
fn the_door_decides_and_only_what_was_introduced_can_be_taken_back() {
    let id = |n: u8| DeviceId([n; 32]);
    let peer = |rights| Peer { name: Line::tidy("x"), device: DeviceKind::Windows, rights };
    let mut door = Door::new(id(0));
    door.restore(id(1), peer(Rights::MINE));
    door.restore(id(2), peer(Rights::CAREFUL));
    // Paired already, also as a friend: left alone. Only an own device brings others.
    assert!(!door.introduce(&id(1), id(2), peer(Rights::MINE)));
    assert_eq!(door.peer(&id(2)).unwrap().rights, Rights::CAREFUL);
    assert!(!door.introduce(&id(2), id(3), peer(Rights::MINE)));
    assert!(door.introduce(&id(1), id(3), peer(Rights::MINE)));
    // Then paired by hand: no longer one that was brought.
    door.restore(id(3), peer(Rights::CAREFUL));
    assert!(door.remove_introduced(&id(3)).is_none() && door.peer(&id(3)).is_some());
}

#[test]
fn a_device_that_switches_on_late_is_still_told() {
    let (a, b, c) = (Device::new("Desk"), Device::new("Phone"), Device::new("Laptop"));
    let (na, nb, nc) = (a.start(), b.start(), c.start());
    all_off(&[&na, &nb, &nc]);
    pair(&na, &nb);
    own(&na, &nb, "Desk", "Phone");
    pair_fresh(&na, &nc, "Laptop");
    own(&na, &nc, "Desk", "Laptop");
    na.ok("introduce", json!({"on": true}));
    settle();
    assert!(has(&nb, "Laptop").is_none() && has(&nc, "Phone").is_none());
    nb.ok("introduce", json!({"on": true}));
    nc.ok("introduce", json!({"on": true}));
    until("told after all", || (has(&nb, "Laptop").is_some() && has(&nc, "Phone").is_some()).then_some(()));
}

#[test]
fn only_here_stays_here_and_everywhere_reaches_the_owners_other_devices_without_any_setting() {
    let (a, b, c, f) = (Device::new("Desk"), Device::new("Phone"), Device::new("Laptop"), Device::new("Friend"));
    let (na, nb, nc, nf) = (a.start(), b.start(), c.start(), f.start());
    all_off(&[&na, &nb, &nc, &nf]);
    pair(&na, &nb);
    own(&na, &nb, "Desk", "Phone");
    pair_fresh(&na, &nc, "Laptop");
    own(&na, &nc, "Desk", "Laptop");
    pair_fresh(&nb, &nc, "Laptop");
    own(&nb, &nc, "Phone", "Laptop");
    // A friend of the phone, who also knows the laptop.
    pair_fresh(&nb, &nf, "Friend");
    pair_fresh(&nf, &nc, "Laptop");
    // Only here, which is also what no word about it means.
    na.ok("forget", json!({"id": id_of(&na, "Laptop"), "everywhere": false}));
    std::thread::sleep(std::time::Duration::from_secs(2));
    assert_eq!((names_of(&na), names_of(&nb)), (vec!["Phone".to_owned()], vec!["Desk".into(), "Friend".into(), "Laptop".into()]));
    // The friend says "everywhere": it is not the phone's owner, so the phone keeps the laptop.
    nf.ok("forget", json!({"id": id_of(&nf, "Laptop"), "everywhere": true}));
    std::thread::sleep(std::time::Duration::from_secs(2));
    assert_eq!(names_of(&nb), ["Desk", "Friend", "Laptop"]);
    // Paired again by hand, and then everywhere, while the phone is away.
    pair_fresh(&na, &nc, "Laptop");
    own(&na, &nc, "Desk", "Laptop");
    drop(nb);
    na.ok("forget", json!({"id": id_of(&na, "Laptop"), "everywhere": true}));
    let nb = b.start();
    assert_eq!(nb.event("removed_by", |_| true)["by"], "Desk");
    assert_eq!(names_of(&nb), ["Desk", "Friend"]);
    // Nobody was introduced to anybody by all this.
    assert_eq!(names_of(&na), ["Phone"]);
}
