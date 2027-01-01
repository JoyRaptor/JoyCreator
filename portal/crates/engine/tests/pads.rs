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

#[test]
fn second_actions_are_judged_like_the_first_and_only_new_things_raise_the_format() {
    let a = Device::new("Desk");
    let na = a.start();
    let part = |extra: serde_json::Value| {
        let mut p = json!({"kind": "key", "x": 0, "y": 0, "w": 1, "h": 1, "steps": [{"keys": "b"}]});
        for (k, v) in extra.as_object().unwrap() {
            p[k] = v.clone();
        }
        p
    };
    let save = |p| json!({"pad": {"format": 2, "name": "Ink", "for": {}, "parts": [p]}});
    let plain = na.ok("pad_save", save(part(json!({"nonsense": 1}))));
    assert_eq!(plain["format"], 1);
    for extra in [
        json!({"onHold": [{"keys": "ctrl+v"}]}),
        json!({"shifted": {"steps": [{"keys": "delete"}]}}),
        json!({"items": [null, {"steps": [{"text": "hi"}]}]}),
    ] {
        let pad = na.ok("pad_save", save(part(extra.clone())));
        assert_eq!((&pad["format"], &pad["parts"][0]["ask"]), (&json!(2), &json!(true)), "{extra}");
    }
    for bad in [
        json!({"repeat": 50}),
        json!({"stays": true, "onDouble": [{"keys": "c"}]}),
        json!({"keys": "win"}),
        json!({"up": [{"keys": "a"}, {"keys": "a"}, {"keys": "a"}, {"keys": "a"}, {"keys": "a"}]}),
    ] {
        na.refused("pad_save", save(part(bad)));
    }
    // Saying "let go" is no way round the permission.
    let b = Device::new("Phone");
    let nb = b.start();
    pair(&na, &nb);
    mine(&na, &nb);
    let pad = nb.ok("pad_save", save(part(json!({"onHold": [{"keys": "delete"}]}))));
    nb.refused("pad_run", json!({"to": nb.other(), "id": pad["id"], "part": 0, "down": false}));
}

#[test]
fn what_a_switch_or_a_condition_leads_to_asks_and_limits_hold() {
    let a = Device::new("Desk");
    let na = a.start();
    let key = |extra: serde_json::Value| {
        let mut p = json!({"kind": "key", "x": 0, "y": 0, "w": 1, "h": 1, "steps": [{"keys": "b"}]});
        for (k, v) in extra.as_object().unwrap() {
            p[k] = v.clone();
        }
        p
    };
    let switch = json!({"kind": "shift", "id": "s", "x": 0, "y": 0, "w": 1, "h": 1});
    let save = |p| json!({"pad": {"format": 2, "name": "Ink", "for": {}, "tabs": ["One"], "parts": [switch, p]}});
    let delete = json!([{"keys": "delete"}]);
    for extra in [
        json!({"shifted": [{"by": "s", "steps": delete}]}),
        json!({"when": [{"is": "tab", "value": "One", "steps": delete}]}),
        json!({"turns": [{"steps": [{"keys": "c"}]}, {"steps": delete}]}),
        json!({"times": 4}),
        json!({"steps": [{"keys": "rctrl+w"}]}),
    ] {
        let pad = na.ok("pad_save", save(key(extra.clone())));
        assert_eq!(pad["parts"][1]["ask"], true, "{extra}");
    }
    assert_eq!(na.ok("pad_save", save(key(json!({"tab": 0, "times": 3}))))["parts"][1]["ask"], false);
    for bad in [
        json!({"tab": 1}),
        json!({"times": 51}),
        json!({"times": 50, "every": 5000}),
        json!({"shifted": [{"by": "gone", "steps": []}]}),
        json!({"when": [{"is": "moon", "value": "full", "steps": []}]}),
    ] {
        na.refused("pad_save", save(key(bad)));
    }
}

#[test]
fn a_pad_with_two_layouts_travels_whole_and_only_steps_can_ask() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let part = |n: usize| {
        json!({"kind": "slider", "form": "half", "job": "Zoom", "x": 0, "y": 0, "w": 1, "h": 1, "steps": [],
               "wide": {"x": 0.5, "y": 0.0, "w": 0.5, "h": 1.0}, "up": [{"keys": "b"}], "label": format!("Part {n}"),
               "items": (0..12).map(|_| json!({"steps": [{"keys": "b"}], "icon": "brush",
                                               "own": {"opens": true}})).collect::<Vec<_>>(),
               "look": {"shape": "corner", "corner": "chop"}, "own": {"side": "l", "per": 0.02, "thin": true, "n": 12, "tk": 1.5, "tp": -0.4, "len": 2.2, "turn": 0.5, "sn": 15, "kind": "gyro", "later": "x"}})
    };
    let pad = |parts: Vec<Value>| json!({"format": 3, "name": "Paint", "for": {}, "parts": parts, "own": {"0.Shift": "Line"}});
    let big = pad((0..50).map(part).collect());
    let made = na.ok("pad_save", json!({"pad": big}));
    assert_eq!((&made["format"], &made["own"]["0.Shift"], &made["parts"][3]["ask"]), (&json!(3), &json!("Line"), &json!(false)));
    for key in ["form", "job", "wide", "items", "own", "look"] {
        assert_eq!(made["parts"][3][key], big["parts"][3][key], "{key}");
    }
    assert!(made["parts"].to_string().len() > 20_000);
    until("shared", || (named(&nb) == ["Paint"]).then_some(()));
    assert_eq!(nb.ok("pads", json!({}))[0]["parts"], made["parts"]);

    // A place far down a list is judged like any other.
    let mut p = part(0);
    p["items"][11]["steps"] = json!([{"keys": "delete"}]);
    assert_eq!(na.ok("pad_save", json!({"pad": pad(vec![p])}))["parts"][0]["ask"], true);
    // Nothing of the new, nothing of the new format; and what the page keeps is only names, numbers and yes or no.
    let mut plain = pad(vec![json!({"kind": "key", "x": 0, "y": 0, "w": 1, "h": 1, "steps": [{"keys": "b"}]})]);
    plain.as_object_mut().unwrap().remove("own");
    assert_eq!(na.ok("pad_save", json!({"pad": plain}))["format"], 1);
    for (key, bad) in [("own", json!({"a": {"keys": "b"}})), ("own", json!({"a": "x".repeat(60)})),
                       ("wide", json!({"x": 2, "y": 0, "w": 1, "h": 1})), ("only", json!("both"))] {
        let mut p = part(0);
        p[key] = bad;
        na.refused("pad_save", json!({"pad": pad(vec![p])}));
    }
    na.refused("pad_save", json!({"pad": pad((0..161).map(part).collect())}));
}
