//! Teaching a button: one press, taken on the computer.

mod common;

use common::*;
use serde_json::{Value, json};

fn events(d: &Node, name: &str) -> Vec<Value> {
    d.events.lock().unwrap().iter().filter(|e| e["name"] == name).map(|e| e["data"].clone()).collect()
}

#[test]
fn one_press_comes_back_and_the_pad_does_not_switch() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    nb.refused("key_listen", json!({"to": nb.other(), "label": "Undo"}));
    mine(&na, &nb);
    na.ok("front", json!({"app": "krita.exe", "title": "one"}));
    let ask = json!({"to": nb.other(), "label": "Undo"});
    nb.ok("key_listen", ask.clone());
    until("the asking", || (!events(&na, "key_listen").is_empty()).then_some(()));
    na.refused("key_listened", json!({"keys": "nonsense"}));
    na.ok("key_listened", json!({"keys": "Ctrl+J"}));
    let heard = until("the press", || events(&nb, "key_heard").pop());
    assert_eq!(heard["keys"], "ctrl+j");
    // A second answer goes nowhere, and a lost link ends it.
    na.ok("key_listened", json!({"keys": "a"}));
    nb.ok("key_listen", ask);
    until("asked again", || (events(&na, "key_listen").len() == 3).then_some(()));
    assert_eq!(events(&nb, "key_heard").len(), 1);
    drop(nb);
    until("given up", || (events(&na, "key_listen").last()?["on"] == false).then_some(()));
}
