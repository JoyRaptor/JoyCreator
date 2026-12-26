//! The history of what played, with made-up players.

mod common;

use common::*;
use serde_json::{Value, json};
use std::sync::atomic::Ordering;

fn find(n: &Node, title: &str, mine: bool) -> Option<Value> {
    let list = n.ok("plays", json!({}));
    list.as_array()?.iter().find(|p| p["title"] == title && (p["device"] == "") == mine).cloned()
}

#[test]
fn what_plays_here_and_on_an_own_device_is_listed_and_can_be_cleared() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    a.shell.playing.store(true, Ordering::SeqCst);
    let (na, nb) = (a.start(), b.start());
    let here = until("its own", || find(&na, "Song", true));
    assert_eq!((&here["artist"], &here["here"]), (&json!("Band"), &json!(false)));
    na.refused("play_on", json!({"id": here["id"]}));
    pair(&na, &nb);
    mine(&na, &nb);
    let far = until("the other's", || find(&nb, "Song", false));
    assert_eq!((&far["position"], &far["length"]), (&json!(5_000), &json!(200_000)));
    // Paused: what is here can go on; what the other has paused under the same name too.
    a.shell.playing.store(false, Ordering::SeqCst);
    na.ok("playing_changed", json!({}));
    let here = until("paused", || find(&na, "Song", true).filter(|p| p["here"] == true));
    na.ok("play_on", json!({"id": here["id"]}));
    na.ok("plays_clear", json!({}));
    std::thread::sleep(std::time::Duration::from_secs(7));
    assert!(find(&na, "Song", true).is_none(), "something paused is not put back");
}

#[test]
fn nothing_is_asked_by_the_clock_on_a_resting_device_or_one_that_tells() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let asks = |d: &Device| d.shell.played_asks.load(Ordering::SeqCst);
    let quiet = |d: &Device| {
        std::thread::sleep(std::time::Duration::from_secs(2));
        let before = asks(d);
        std::thread::sleep(std::time::Duration::from_secs(4));
        asks(d) - before
    };
    // Listened to and in use, without notices: once a second.
    assert!(quiet(&a) >= 2);
    na.ok("background", json!({"on": true}));
    assert_eq!(quiet(&a), 0);
    na.ok("background", json!({"on": false}));
    assert!(quiet(&a) >= 2);
    // With notices: only when told.
    nb.ok("playing_changed", json!({}));
    assert_eq!(quiet(&b), 0);
    b.shell.playing.store(true, Ordering::SeqCst);
    nb.ok("playing_changed", json!({}));
    until("told of the change", || find(&na, "Song", false));
}
