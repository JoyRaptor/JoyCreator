//! A pen on one engine draws on another, onto a stand-in that only writes down what it is told.

mod common;

use std::sync::{Arc, Mutex};

use common::*;
use joyportal_contract::messages::PointerTrack;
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

/// A finger pointed at the far picture, then the pen drags a window there. Windows' own loop for moving a window goes
/// after every mouse movement, so one repeat of the finger's old place for each pen message makes the window jump
/// there and back all along the drag.
#[test]
fn a_pen_stroke_does_not_bring_the_mouse_back_to_where_a_finger_pointed_before() {
    let (computer, phone) = (Device::new("Desk"), Device::new("Phone"));
    let said = Arc::new(Mutex::new(Vec::new()));
    *computer.shell.pen.lock().unwrap() = Some(said.clone());
    *computer.shell.screens.lock().unwrap() = Some(Arc::new(FakeScreens::default()));
    let (desk, phone_on) = (computer.start(), phone.start());
    pair(&desk, &phone_on);
    mine(&desk, &phone_on);
    let to = phone_on.other();
    phone_on.ok(
        "input",
        json!({"to": to, "ev": [{"t": "to", "screen": 0, "x": 0.1, "y": 0.1}]}),
    );
    until("the finger", || (!computer.shell.pointed.lock().unwrap().is_empty()).then_some(()));
    for i in 0..50u64 {
        let touching = u8::from(i >= 20); // It comes near first.
        let p = json!([i * 4000, 0.5 + i as f64 / 1000.0, 0.5, 0.5, 0, 0, 0, touching]);
        phone_on.ok("pen", json!({"to": to, "screen": 0, "pts": [p]}));
    }
    until("the stroke", || (said.lock().unwrap().len() >= 50).then_some(()));
    // The place may be said once more, to settle it before the stroke.
    let pointed = computer.shell.pointed.lock().unwrap().len();
    assert!(pointed <= 2, "the mouse was put back {} times in a stroke of 50", pointed - 1);

    // A phone with the older engine still says its old place again: while its pen touches, that moves nothing.
    let desk_id = device_id(&to);
    let again = PointerTrack { seq: 1_000_000, mark: 1_000_000, stays: true, screen: 0, x: 1 << 20, y: 1 << 20 };
    assert!(phone_on.engine.send_as_is(desk_id, &again.into()));
    let p = json!([400_000, 0.6, 0.5, 0.5, 0, 0, 0, 1]);
    phone_on.ok("pen", json!({"to": to, "screen": 0, "pts": [p]}));
    until("the last point", || (said.lock().unwrap().len() >= 51).then_some(()));
    assert_eq!(computer.shell.pointed.lock().unwrap().len(), pointed);
}

#[test]
fn the_buttons_of_a_pen_do_what_he_chose_and_a_stuck_one_does_nothing() {
    let (computer, phone) = (Device::new("Desk"), Device::new("Phone"));
    let said = Arc::new(Mutex::new(Vec::new()));
    *computer.shell.pen.lock().unwrap() = Some(said.clone());
    *computer.shell.screens.lock().unwrap() = Some(Arc::new(FakeScreens::default()));
    let (desk, phone_on) = (computer.start(), phone.start());
    pair(&desk, &phone_on);
    mine(&desk, &phone_on);
    let to = phone_on.other();
    let pen = json!({"id": "1:2:glass", "name": "glass", "hover": true});
    let now = std::cell::Cell::new(0);
    let feel = |flags: &[u32]| {
        let pts: Vec<_> = flags
            .iter()
            .map(|f| {
                now.set(now.get() + 4000);
                json!([now.get(), 0.5, 0.5, 0.5, 0, 0, 0, f])
            })
            .collect();
        phone_on.ok("pen", json!({"to": to, "screen": 0, "pen": pen, "pts": pts}));
    };
    let flags = |n: usize| -> Vec<u32> {
        let said = said.clone();
        until("points", move || {
            let said = said.lock().unwrap();
            let all: Vec<u32> = said.iter().filter(|w| w.contains(' ') && !w.starts_with("end"))
                .map(|w| w.rsplit(' ').next().unwrap().parse().unwrap()).collect();
            (all.len() >= n).then_some(all)
        })
    };
    // Claims the side button from the first moment: it draws. Then a real press.
    feel(&[2, 3, 3, 0, 2, 3]);
    assert_eq!(flags(6), [0, 1, 1, 0, 2, 3]);
    phone_on.ok("pen", json!({"to": to, "leave": true}));

    // The second one is the middle button, held while the pen moves as a mouse.
    feel(&[0, 4, 5, 5, 0]);
    let mouse = |down: bool| joyportal_engine::Input::Button { button: joyportal_engine::Button::Middle, down };
    until("the middle button", || {
        let got = computer.shell.inputs.lock().unwrap();
        let got: Vec<_> = got.iter().map(|g| g.0.clone()).collect();
        (got == [mouse(true), mouse(false)]).then_some(())
    });
    assert_eq!(flags(7), [0, 1, 1, 0, 2, 3, 0], "none of it drew");

    // Keys, held as long as the button, and up again when the pen goes with it held.
    let pens = phone_on.ok("pen_set", json!({"id": "1:2:glass", "side": "keys:ctrl+z"}));
    assert_eq!(pens["pens"][0]["side"], "keys:ctrl+z");
    computer.shell.did.lock().unwrap().clear();
    feel(&[0, 2]);
    phone_on.ok("pen", json!({"to": to, "leave": true}));
    until("the keys", || {
        let did = computer.shell.did.lock().unwrap().clone();
        let did: Vec<_> = did.into_iter().filter(|d| d != "mask").collect();
        (did == ["e0 down", "1d down", "1d up", "e0 up"]).then_some(())
    });

    // Learning: the pen draws nothing and the button is heard.
    let before = said.lock().unwrap().len();
    phone_on.ok("pen_learn", json!({}));
    phone_on.ok("pen_feel", json!({"pen": pen, "flags": 0}));
    phone_on.ok("pen_feel", json!({"pen": pen, "flags": 64}));
    let heard = phone_on.event("pen_heard", |_| true);
    assert_eq!((&heard["what"], &heard["invert"]), (&json!("third"), &json!(false)));
    assert_eq!(said.lock().unwrap().len(), before);
}

/// The 32 bytes of a device's name in the commands.
fn device_id(hex: &str) -> [u8; 32] {
    std::array::from_fn(|i| u8::from_str_radix(&hex[2 * i..2 * i + 2], 16).unwrap())
}
