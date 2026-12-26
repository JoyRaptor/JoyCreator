//! Pads: kept, shared between own devices, never run by arriving, and never lost to each other.

mod common;

use common::*;
use serde_json::{Value, json};

fn pad(name: &str, steps: Value) -> Value {
    json!({"format": 1, "name": name, "for": {"programs": ["krita"]}, "ask": false,
           "parts": [{"kind": "key", "label": "Go", "x": 0.1, "y": 0.1, "w": 0.2, "h": 0.2, "ask": false,
                      "allowed": true, "steps": steps}]})
}

fn named(n: &Node) -> Vec<String> {
    let list = n.ok("pads", json!({}));
    list.as_array().unwrap().iter().map(|p| p["name"].as_str().unwrap().to_owned()).collect()
}

#[test]
fn the_engine_decides_what_asks_and_nothing_weighty_runs_unallowed() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let made = nb.ok("pad_save", json!({"pad": pad("Ink", json!([{"keys": "ctrl+j"}]))}));
    assert_eq!(made["parts"][0]["ask"], false);
    assert_eq!(made["parts"][0]["say"][0], "Press Ctrl+J");
    for steps in [json!([{"text": "hi"}]), json!([{"keys": "win+r"}]), json!([{"keys": "delete"}])] {
        let got = nb.ok("pad_save", json!({"pad": pad("x", steps)}));
        assert_eq!((&got["parts"][0]["ask"], &got["parts"][0]["allowed"]), (&json!(true), &json!(false)));
        let run = json!({"id": got["id"], "part": 0, "to": nb.other()});
        nb.refused("pad_run", run.clone());
        nb.ok("pad_allow", json!({"id": got["id"], "part": 0}));
        nb.ok("pad_run", run);
        assert_eq!(nb.ok("pad_get", json!({"id": got["id"]}))["parts"][0]["tried"], true);
    }
    nb.refused("pad_save", json!({"pad": pad("bad", json!([{"run": "cmd"}]))}));
    until("the pads there", || (named(&na).len() == 4).then_some(()));
    // Allowed on the phone says nothing about the desk.
    let there = na.ok("pads", json!({}));
    assert!(there.as_array().unwrap().iter().all(|p| p["parts"][0]["allowed"] == false));

    // A save from an old version is refused and hands back the newer one.
    let mut old = made.clone();
    let mut newer = made.clone();
    newer["name"] = "Ink 2".into();
    nb.ok("pad_save", json!({"pad": newer}));
    old["name"] = "Ink 3".into();
    let said = nb.ask("pad_save", json!({"pad": old}));
    assert_eq!(said["error"], "This pad was changed on Phone.");
    assert_eq!(said["pad"]["name"], "Ink 2");
    nb.ok("pad_restore", json!({"id": made["id"]}));
    assert_eq!(nb.ok("pad_get", json!({"id": made["id"]}))["name"], "Ink");
    nb.ok("pad_delete", json!({"id": made["id"]}));
    until("gone there", || (named(&na).len() == 3).then_some(()));
}

#[test]
fn two_changes_made_apart_are_both_kept() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let made = na.ok("pad_save", json!({"pad": pad("Ink", json!([{"keys": "e"}]))}));
    until("shared", || (named(&nb) == ["Ink"]).then_some(()));
    let id = made["id"].clone();
    let change = |n: &Node, key: &str| {
        let mut p = n.ok("pad_get", json!({"id": id}));
        p["parts"][0]["steps"] = json!([{ "keys": key }]);
        n.ok("pad_save", json!({"pad": p}));
    };
    drop(na);
    change(&nb, "b");
    drop(nb);
    let na = a.start();
    change(&na, "a");
    let nb = b.start();
    nb.other();
    for n in [&na, &nb] {
        until("both", || (named(n).len() == 2).then_some(()));
    }
    std::thread::sleep(std::time::Duration::from_secs(1));
    assert_eq!(na.ok("pads", json!({}))[0]["id"], nb.ok("pads", json!({}))[0]["id"]);
    let both = |n: &Node| {
        let list = n.ok("pads", json!({}));
        let mut keys: Vec<String> = list.as_array().unwrap().iter()
            .map(|p| format!("{} {}", p["name"], p["parts"][0]["steps"][0]["keys"]))
            .collect();
        keys.sort();
        keys
    };
    assert_eq!(both(&na), both(&nb));
    assert!(both(&na).iter().any(|s| s.starts_with("\"Ink (from ")), "{:?}", both(&na));
}

#[test]
fn an_own_device_hears_the_programs_and_no_other_does() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    let desk = nb.other();
    nb.ok("apps", json!({"to": desk}));
    std::thread::sleep(std::time::Duration::from_secs(1));
    assert!(!nb.events.lock().unwrap().iter().any(|e| e["name"] == "apps"), "told a device not marked own");
    mine(&na, &nb);
    let to = nb.other();
    until("asked", || (nb.ask("apps", json!({"to": to}))["ok"] == true).then_some(()));
    let got = nb.event("apps", |d| d["to"] == to);
    assert_eq!((&got["apps"][0]["id"], &got["apps"][0]["icon"]), (&json!("krita"), &json!("")), "too large an icon");
}
