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
