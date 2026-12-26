//! A pen on one engine draws on another, onto a stand-in that only writes down what it is told.

mod common;

use std::sync::{Arc, Mutex};

use common::*;
use serde_json::json;

#[test]
fn points_arrive_numbered_and_whole_and_the_pen_is_lifted_when_the_link_goes() {
    let (computer, phone) = (Device::new("Desk"), Device::new("Phone"));
    let said = Arc::new(Mutex::new(Vec::new()));
    *computer.shell.pen.lock().unwrap() = Some(said.clone());
    let (desk, phone_on) = (computer.start(), phone.start());
    pair(&desk, &phone_on);
    let to = phone_on.other();
    let down = |t: u64| json!([t, 0.5, 0.25, 1.0, 30.5, -10, 90, 1 | 16 | 32]);
    phone_on.refused("pen", json!({"to": to, "screen": 0, "pts": [down(5000)]}));
    mine(&desk, &phone_on);

    // 70 points: two messages of one stream.
    let pts: Vec<_> = (0..70).map(|i| down(1_000_000 + i * 1000)).collect();
    phone_on.ok("pen", json!({"to": to, "screen": 0, "pts": pts}));
    phone_on.ok(
        "pen",
        json!({"to": to, "screen": 0, "pts": [[1_070_000, 0, 0, 0.7, 5, 5, 5, 0]]}),
    );
    let has = |n: usize| {
        let said = said.clone();
        until("points", move || {
            let said = said.lock().unwrap().clone();
            (said.len() >= n).then_some(said)
        })
    };
    let got = has(71);
    assert_eq!(got[0], "1.0 0 32768 65535 3050 9000 49");
    assert_eq!(got[69], "1.69 69000 32768 65535 3050 9000 49");
    // Hovering has no pressure, and lean and turn that are not known are nothing.
    assert_eq!(got[70], "1.70 70000 0 0 0 0 0");

    phone_on.ok("pen", json!({"to": to, "leave": true}));
    assert_eq!(has(72)[71], "end 1");
    phone_on.ok("pen", json!({"to": to, "screen": 0, "pts": [down(2_000_000)]}));
    assert_eq!(has(73)[72], "2.0 0 32768 65535 3050 9000 49");

    // The phone goes away with its pen on the glass.
    phone_on.engine.stop();
    until("the lift", || {
        let said = said.lock().unwrap();
        (said.iter().any(|w| w == "release") && said.last()? == "dropped").then_some(())
    });
}
