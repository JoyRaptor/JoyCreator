//! A controller on the computer, pretended: no real one, and no real key is pressed.

mod common;

use common::*;
use joyportal_engine::{Controller, Input};
use serde_json::{Value, json};

fn plug(d: &Device, buttons: Option<u16>) {
    let pad = buttons.map(|buttons| Controller { key: "xbox:1:0".into(), name: "Pad".into(), buttons, axes: [0.0; 6] });
    *d.shell.pads.lock().unwrap() = pad.into_iter().collect();
}

fn count(d: &Device, down: bool) -> usize {
    let want = Input::Key { usage: 0xE0, down };
    d.shell.inputs.lock().unwrap().iter().filter(|(i, _)| *i == want).count()
}

#[test]
fn a_mapped_button_holds_its_keys_and_leaving_lets_go() {
    const A: u16 = 1 << 12;
    let a = Device::new("Desk");
    let na = a.start();
    let pad = na.ok(
        "pad_save",
        json!({"pad": {"format": 1, "name": "P", "for": {}, "parts": [
            {"kind": "key", "x": 0, "y": 0, "w": 1, "h": 1, "steps": [{"keys": "ctrl+z"}]}]}}),
    );
    na.ok("controller_map", json!({"key": "xbox:1:0", "map": {"a": {"pad": pad["id"], "part": 0}}}));
    na.refused("controller_map", json!({"key": "x", "map": {"q": {}}}));
    let there = |on: bool| {
        until("the controller", || {
            let list: Value = na.ok("controllers", json!({}));
            (list["controllers"].as_array()?.is_empty() != on).then_some(())
        })
    };
    plug(&a, Some(0));
    there(true);
    plug(&a, Some(A));
    until("down", || (count(&a, true) == 1).then_some(()));
    assert_eq!(count(&a, false), 0, "held while the button is");
    plug(&a, Some(0));
    until("up", || (count(&a, false) == 1).then_some(()));
    plug(&a, Some(A));
    until("down again", || (count(&a, true) == 2).then_some(()));
    plug(&a, None);
    until("let go when it leaves", || (count(&a, false) == 2).then_some(()));
    plug(&a, Some(0));
    there(true);
    plug(&a, Some(A));
    until("down once more", || (count(&a, true) == 3).then_some(()));
    // In Portal's own window nothing runs, and what was held comes up.
    a.shell.own_front.store(true, std::sync::atomic::Ordering::SeqCst);
    until("let go in our window", || (count(&a, false) == 3).then_some(()));
    plug(&a, Some(0));
    std::thread::sleep(std::time::Duration::from_millis(100));
    plug(&a, Some(A));
    std::thread::sleep(std::time::Duration::from_millis(200));
    assert_eq!(count(&a, true), 3, "nothing runs there");
    a.shell.own_front.store(false, std::sync::atomic::Ordering::SeqCst);
    plug(&a, Some(0));
    std::thread::sleep(std::time::Duration::from_millis(100));
    plug(&a, Some(A));
    until("down elsewhere", || (count(&a, true) == 4).then_some(()));
    drop(na);
    assert_eq!(count(&a, false), 4, "let go when Portal closes");
}

#[test]
fn hold_double_and_sticks() {
    const A: u16 = 1 << 12;
    let a = Device::new("Desk");
    let na = a.start();
    let key = |k: &str| json!({"kind": "key", "x": 0, "y": 0, "w": 1, "h": 1, "steps": [{"keys": k}]});
    let ways = json!({"kind": "stick", "x": 0, "y": 0, "w": 1, "h": 1, "up": [{"keys": "w"}], "right": [{"keys": "d"}]});
    let parts = json!([key("b"), key("h"), key("j"), ways]);
    let pad = na.ok("pad_save", json!({"pad": {"format": 2, "name": "P", "for": {}, "parts": parts}}));
    let part = |n: u64| json!({"pad": pad["id"], "part": n});
    let map = |sticks: Value| {
        let mut button = part(0);
        button["hold"] = part(1);
        button["double"] = part(2);
        na.ok("controller_map", json!({"key": "xbox:1:0", "map": {"a": button, "sticks": sticks}}));
    };
    na.refused("controller_map", json!({"key": "x", "map": {"sticks": {"left": {"as": "mouse", "speed": 900}}}}));
    map(json!({"left": {"as": "keys", "pad": pad["id"], "part": 3}, "right": {"as": "mouse"}}));
    let set = |buttons: u16, axes: [f32; 6]| {
        *a.shell.pads.lock().unwrap() = vec![Controller { key: "xbox:1:0".into(), name: "Pad".into(), buttons, axes }];
    };
    let wait = |ms| std::thread::sleep(std::time::Duration::from_millis(ms));
    let n = |usage: u16, down: bool| {
        let want = Input::Key { usage, down };
        a.shell.inputs.lock().unwrap().iter().filter(|(i, _)| *i == want).count()
    };
    let (b, h, j, d, w) = (0x05, 0x0B, 0x0D, 0x07, 0x1A);
    set(0, [0.0; 6]);
    wait(700);
    // A tap: nothing until it is clear that no second one comes.
    set(A, [0.0; 6]);
    wait(60);
    set(0, [0.0; 6]);
    wait(60);
    assert_eq!(n(b, true), 0);
    until("the tap", || (n(b, false) == 1).then_some(()));
    // Held: the other meaning, for as long as it is held.
    set(A, [0.0; 6]);
    until("hold", || (n(h, true) == 1).then_some(()));
    assert_eq!(n(h, false), 0);
    set(0, [0.0; 6]);
    until("hold ends", || (n(h, false) == 1).then_some(()));
    // Twice.
    for buttons in [A, 0, A] {
        set(buttons, [0.0; 6]);
        wait(60);
    }
    until("double", || (n(j, true) == 1).then_some(()));
    set(0, [0.0; 6]);
    until("double ends", || (n(j, false) == 1).then_some(()));
    assert_eq!((n(b, true), n(h, true)), (1, 1));
    // The stick: within the dead zone nothing; pushed up and right, two keys.
    set(0, [0.1, 0.1, 0.15, 0.0, 0.0, 0.0]);
    wait(80);
    assert!(!a.shell.inputs.lock().unwrap().iter().any(|(i, _)| matches!(i, Input::Move { .. })));
    set(0, [0.7, 0.7, 1.0, 0.0, 0.0, 0.0]);
    until("both ways and the pointer", || {
        let moved = a.shell.inputs.lock().unwrap().iter().any(|(i, _)| *i == Input::Move { dx: 12, dy: 0 });
        (n(w, true) == 1 && n(d, true) == 1 && moved).then_some(())
    });
    // Another program: all up, and not down again until the stick has been in the middle.
    na.ok("front", json!({"app": "a.exe", "title": ""}));
    na.ok("front", json!({"app": "b.exe", "title": ""}));
    until("let go", || (n(w, false) == 1 && n(d, false) == 1).then_some(()));
    wait(80);
    assert_eq!(n(w, true), 1);
    set(0, [0.0; 6]);
    wait(80);
    set(0, [0.0, 1.0, 0.0, 0.0, 0.0, 0.0]);
    until("up again", || (n(w, true) == 2).then_some(()));
    a.shell.pads.lock().unwrap().clear();
    until("gone", || (n(w, false) == 2).then_some(()));
}
