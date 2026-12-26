//! Edge hopping, with pretend computers only.

mod common;

use std::sync::{Arc, atomic::Ordering};

use common::*;
use serde_json::json;

#[test]
fn the_pointer_crosses_over_is_pushed_back_and_can_always_be_fetched_home() {
    let (desk, home) = (Device::new("Desk"), Device::new("Home"));
    let screens = Arc::new(FakeScreens::default());
    screens.picture_len.store(10, Ordering::SeqCst);
    *desk.shell.screens.lock().unwrap() = Some(screens);
    *desk.shell.at.lock().unwrap() = Some((0, 0));
    let (there, here) = (desk.start(), home.start());
    pair(&there, &here);
    let to = here.other();
    let cross = json!({"to": to, "edge": "right", "along": 0.5});
    here.refused("hop", cross.clone());
    mine(&there, &here);
    until("a visit", || {
        (here.ask("hop", cross.clone())["ok"] == true).then_some(())
    });
    there.event("visited", |d| d["on"] == true);
    // It comes in by the left of the screen furthest left.
    until("the place", || {
        let at = desk.shell.pointed.lock().unwrap().clone();
        at.iter().any(|p| p.0 < -1900).then_some(())
    });
    // A twitch against the edge is not leaving.
    *desk.shell.at.lock().unwrap() = Some((-1920, 900));
    let push = |dx: i32| {
        here.ok("input", json!({"to": to, "ev": [{"t": "move", "dx": dx, "dy": 0}]}));
    };
    push(-5);
    push(8);
    push(-10);
    push(-30);
    let home_again = here.event("crossing", |d| d["on"] == false);
    assert_eq!(home_again["edge"], "right");
    assert!((home_again["along"].as_f64().unwrap() - 0.5).abs() < 0.01);
    there.event("visited", |d| d["on"] == false);

    let clear = || {
        there.events.lock().unwrap().clear();
        here.events.lock().unwrap().clear();
    };
    // The key that brings it back.
    clear();
    here.ok("hop", cross.clone());
    there.event("visited", |d| d["on"] == true);
    here.ok("hop_end", json!({}));
    there.event("visited", |d| d["on"] == false);

    // The visited computer can send it away too.
    clear();
    here.ok("hop", cross.clone());
    there.event("visited", |d| d["on"] == true);
    there.ok("hop_end", json!({}));
    here.event("crossing", |d| d["why"] == "stopped there");

    // A computer that cannot say where its pointer is takes no visit.
    clear();
    *desk.shell.at.lock().unwrap() = None;
    here.ok("hop", cross);
    here.event("crossing", |d| d["why"] == "stopped there");
}
