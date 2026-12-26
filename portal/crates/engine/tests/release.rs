//! Nothing another device holds down may stay down.

mod common;

use common::*;
use joyportal_engine::Input;
use serde_json::{Value, json};

const CTRL_UP: Input = Input::Key { usage: 0xE0, down: false };

fn count(d: &Device, want: &Input) -> usize {
    d.shell.inputs.lock().unwrap().iter().filter(|(i, _)| i == want).count()
}

/// Press Ctrl there, run `then`, and wait for Ctrl to come up.
fn let_go_after(what: &str, then: impl FnOnce(Node, Node) -> (Option<Node>, Option<Node>)) {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    na.ok("front", json!({"app": "krita.exe", "title": "one"}));
    nb.ok("input", json!({"to": nb.other(), "ev": [{"t": "key", "k": "ctrl", "down": true}]}));
    until("the key", || (count(&a, &Input::Key { usage: 0xE0, down: true }) == 1).then_some(()));
    std::thread::sleep(std::time::Duration::from_millis(300));
    assert_eq!(count(&a, &CTRL_UP), 0, "{what}: held until then");
    let _kept = then(na, nb);
    until(what, || (count(&a, &CTRL_UP) > 0).then_some(()));
}

fn pad(name: &str) -> Value {
    json!({"format": 1, "name": name, "for": {}, "parts": []})
}

#[test]
fn a_held_key_comes_up() {
    let_go_after("the phone's app goes", |na, nb| {
        drop(nb);
        (Some(na), None)
    });
    let_go_after("Portal closes on the computer", |na, nb| {
        drop(na);
        (None, Some(nb))
    });
    let_go_after("the phone's screen is left", |na, nb| {
        nb.ok("background", json!({"on": true}));
        (Some(na), Some(nb))
    });
    let_go_after("the page says so", |na, nb| {
        nb.ok("input", json!({"to": nb.other(), "ev": [{"t": "letgo"}]}));
        (Some(na), Some(nb))
    });
    let_go_after("another program comes to the front", |na, nb| {
        na.ok("front", json!({"app": "blender.exe", "title": "two"}));
        (Some(na), Some(nb))
    });
    let_go_after("a pad changes", |na, nb| {
        nb.ok("pad_save", json!({"pad": pad("Ink")}));
        (Some(na), Some(nb))
    });
    let_go_after("a pad is deleted", |na, nb| {
        let made = na.ok("pad_save", json!({"pad": pad("Ink")}));
        // Saving let go already: press again, then delete.
        nb.ok("input", json!({"to": nb.other(), "ev": [{"t": "key", "k": "shift", "down": true}]}));
        std::thread::sleep(std::time::Duration::from_millis(500));
        na.ok("pad_delete", json!({"id": made["id"]}));
        (Some(na), Some(nb))
    });
}

#[test]
fn a_scrub_is_given_up_with_escape_when_the_phone_goes_and_not_after_it_ended() {
    let esc = Input::Key { usage: 0x29, down: true };
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let send = |on: bool| nb.ok("input", json!({"to": nb.other(), "ev": [{"t": "iflost", "on": on}]}));
    send(true);
    send(false);
    nb.ok("input", json!({"to": nb.other(), "ev": [{"t": "letgo"}]}));
    std::thread::sleep(std::time::Duration::from_millis(300));
    assert_eq!(count(&a, &esc), 0, "it had ended");
    send(true);
    std::thread::sleep(std::time::Duration::from_millis(300));
    assert_eq!(count(&a, &esc), 0, "only when lost");
    drop(nb);
    until("Escape", || (count(&a, &esc) == 1).then_some(()));
}
