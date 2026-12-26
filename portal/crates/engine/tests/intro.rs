//! Own devices are told of each other, and of removals.

mod common;

use common::*;
use serde_json::{Value, json};

fn has(n: &Node, name: &str) -> Option<Value> {
    n.devices().into_iter().find(|d| d["name"] == name)
}

/// `a` and `b`, already paired, mark each other as own. `other` helpers assume one device; these go by name.
fn own(a: &Node, b: &Node, a_name: &str, b_name: &str) {
    let id = |n: &Node, name: &str| until(name, || has(n, name).filter(|d| d["state"] == "online")).clone()["id"].clone();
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
    nc.ok("forget", json!({"id": has(&nc, "Desk").unwrap()["id"]}));
    std::thread::sleep(std::time::Duration::from_secs(2));
    assert!(has(&nb, "Desk").is_some(), "the phone kept the desk");
    // The desk removes the laptop while the phone is away.
    let laptop = has(&na, "Laptop").unwrap()["id"].clone();
    drop(nb);
    na.ok("forget", json!({"id": laptop}));
    let nb = b.start();
    until("the removal arrives", || has(&nb, "Laptop").is_none().then_some(()));
    assert_eq!(nb.event("removed_by", |_| true)["by"], "Desk");
    std::thread::sleep(std::time::Duration::from_secs(1));
    assert!(has(&nb, "Laptop").is_none(), "it does not come back");
}
