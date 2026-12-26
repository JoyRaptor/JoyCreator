//! Second look, by the independent checker; see `reports/part-0-check-2.md`. All of it holds now. Two tests were changed
//! to what was decided afterwards: a spare connection stays while something is held over it, and a No that crosses the
//! other Yes is shown.

use joyportal_contract::door::{Right, Rights};
use joyportal_contract::messages::*;
use joyportal_contract::pairing::{DESK_MS, Step};
use joyportal_contract::pen::{Point, TOUCHING};
use joyportal_contract::wire::{Id, Line, List};
use joyportal_contract::{Conn, DeviceId, Kind, Lane, Message, digest};
use joyportal_link::{HOLD_MS, Link, lock};
use joyportal_pretend::{Air, Pretend, Raw, settle};
use std::sync::Arc;
use std::time::Duration;

const YES: Option<Rights> = Some(Rights::CAREFUL);

fn two(air: &Arc<Air>) -> (Pretend, Pretend) {
    (Pretend::new(air, "laptop"), Pretend::new(air, "phone"))
}

fn pair(air: &Arc<Air>) -> (Pretend, Pretend) {
    let (mut a, mut b) = two(air);
    a.trust(&b.id(), Rights::MINE);
    b.trust(&a.id(), Rights::MINE);
    a.connect(&b.id()).unwrap();
    settle(&mut [&mut a, &mut b]);
    (a, b)
}

/// Both show the number.
fn showing(air: &Arc<Air>) -> (Pretend, Pretend) {
    let (mut a, mut b) = two(air);
    b.open_pairing(2);
    a.connect(&b.id()).unwrap();
    a.ask_to_pair(&b.id(), 1);
    settle(&mut [&mut a, &mut b]);
    assert!(a.number().is_some() && a.number() == b.number());
    (a, b)
}

fn has(p: &Pretend, other: &DeviceId) -> bool {
    lock(&p.door).peer(other).is_some()
}

fn key(down: bool) -> Message {
    Key { usage: 4, down }.into()
}

fn touch(x: u32, at_us: u32) -> Point {
    Point {
        at_us,
        x,
        flags: TOUCHING,
        ..Point::default()
    }
}

// ---- pairing ----

#[test]
fn beginning_a_new_pairing_ends_the_old_one_on_both_sides() {
    let mut bad = Vec::new();
    for asks in [false, true] {
        let air = Air::new();
        let (mut a, mut b) = showing(&air);
        let c = Pretend::new(&air, "tablet");
        let (ia, ib) = (a.id(), b.id());
        a.answer_pairing(&ib, YES);
        settle(&mut [&mut a, &mut b]);
        // The owner starts over on A, without leaving the screen first.
        if asks {
            a.connect(&c.id()).unwrap();
            a.ask_to_pair(&c.id(), 7);
        } else {
            a.open_pairing(7);
        }
        settle(&mut [&mut a, &mut b]);
        b.answer_pairing(&ia, YES);
        settle(&mut [&mut a, &mut b]);
        if has(&a, &ib) != has(&b, &ia) {
            bad.push(asks);
        }
    }
    assert!(bad.is_empty(), "only one saved; A asks another: {bad:?}");
}

#[test]
fn a_no_that_crosses_the_other_yes_is_shown() {
    let air = Air::new();
    let (mut a, mut b) = showing(&air);
    let (ia, ib) = (a.id(), b.id());
    a.answer_pairing(&ib, YES);
    settle(&mut [&mut a, &mut b]);
    a.answer_pairing(&ib, None);
    b.answer_pairing(&ia, YES); // The No is still under way.
    settle(&mut [&mut a, &mut b]);
    assert!(!has(&a, &ib));
    assert!(
        has(&b, &ia),
        "no message can prevent that, and only B's owner removes A"
    );
    let shown = b.pairing.last();
    assert!(matches!(shown, Some(Step::TakenBack { peer, .. }) if *peer == ia));
}

#[test]
fn a_pairing_nobody_answers_ends_although_somebody_else_is_connected() {
    let air = Air::new();
    let (mut a, mut c) = pair(&air);
    let nobody = air.join("away");
    use joyportal_link::Network;
    a.ask_to_pair(&nobody.me(), 1); // No connection to it.
    for _ in 0..5 * DESK_MS / 1000 {
        a.now_ms += 1000;
        c.now_ms += 1000;
        settle(&mut [&mut a, &mut c]);
    }
    assert_eq!(a.connections(&c.id()), 1);
    assert!(!a.pairing.is_empty(), "ten minutes later it still waits");
}

// ---- keys and pen ----

/// A second connection comes up in the middle of a stroke, with a key held.
#[test]
fn a_second_connection_does_not_break_a_stroke_or_a_held_key() {
    let mut bad = Vec::new();
    for a_dials in [true, false] {
        let air = Air::new();
        let (mut a, mut b) = pair(&air);
        let (ia, ib) = (a.id(), b.id());
        a.pen.begin();
        a.tell(&ib, &key(true)).unwrap();
        a.draw(&ib, vec![touch(0, 0)]).unwrap();
        settle(&mut [&mut a, &mut b]);
        if a_dials {
            a.connect(&ib).unwrap();
        } else {
            b.connect(&ia).unwrap();
        }
        for n in 1..30 {
            a.step();
            a.draw(&ib, vec![touch(n, n)]).unwrap();
            b.step();
        }
        settle(&mut [&mut a, &mut b]);
        assert_eq!((a.connections(&ib), b.connections(&ia)), (2, 2));
        let told = a.did.contains(&Kind::HaveLetGo);
        if !told && (b.drawn.len(), b.held.len()) != (30, 2) {
            bad.push((a_dials, b.drawn.len(), b.held.len()));
        }
        // The spare goes as soon as nothing is held over it.
        a.tell(&ib, &key(false)).unwrap();
        a.tell(&ib, &a.pen.gone().into()).unwrap();
        settle(&mut [&mut a, &mut b]);
        assert!(b.held.is_empty());
        assert_eq!((a.connections(&ib), b.connections(&ia)), (1, 1));
    }
    assert!(
        bad.is_empty(),
        "(A dials, points of 30, held of 2): {bad:?}, and no HaveLetGo"
    );
}
#[test]
fn after_a_lost_and_returned_pen_right_the_sender_can_draw_again() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let (ia, ib) = (a.id(), b.id());
    a.pen.begin();
    a.draw(&ib, vec![touch(0, 0)]).unwrap();
    settle(&mut [&mut a, &mut b]);
    for on in [false, true] {
        lock(&b.door).allow(&ia, Rights::MINE.with(Right::Pen, on));
        settle(&mut [&mut a, &mut b]);
    }
    a.draw(&ib, vec![touch(1, 1)]).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert!(
        b.drawn.len() == 2 || a.did.contains(&Kind::HaveLetGo),
        "nothing is drawn, and nobody says so"
    );
}

#[test]
fn after_we_were_let_go_we_stop_pinging_every_second() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    a.tell(&b.id(), &key(true)).unwrap();
    settle(&mut [&mut a, &mut b]);
    b.now_ms += HOLD_MS;
    settle(&mut [&mut b]);
    settle(&mut [&mut a, &mut b]);
    assert!(a.did.contains(&Kind::HaveLetGo) && b.held.is_empty());
    let before = b.did.len();
    for _ in 0..60 {
        a.now_ms += 1000;
        b.now_ms += 1000;
        settle(&mut [&mut a, &mut b]);
    }
    let pings = b.did[before..].iter().filter(|k| **k == Kind::Ping);
    let pings = pings.count();
    assert!(pings <= 14, "{pings} pings in a minute, nothing is held");
}

// ---- clips ----

#[test]
fn an_offer_and_a_held_that_do_not_come_from_the_origin_are_ignored() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let n = air.join("third");
    use joyportal_link::Network;
    b.trust(&n.me(), Rights::MINE);
    let mut raw = Raw::connect(&n, &b.id()).unwrap();
    raw.greet();
    let sample = joyportal_contract::samples::all().into_iter();
    let mut offers = sample.filter_map(|m| match m {
        Message::ClipOffer(o) => Some(o),
        _ => None,
    });
    let mut offer = offers.next().unwrap();
    offer.origin = a.id();
    offer.held_by = List::new(vec![a.id()]).unwrap();
    // The third device says that A copied this.
    raw.say(&offer.clone().into());
    settle(&mut [&mut a, &mut b]);
    let forged = b.clips.len();
    a.tell(&b.id(), &offer.clone().into()).unwrap();
    settle(&mut [&mut a, &mut b]);
    let held = ClipHeld {
        clip: offer.clip,
        held_by: List::new(vec![n.me()]).unwrap(),
    };
    raw.say(&held.into());
    settle(&mut [&mut a, &mut b]);
    let by = b.clips[&offer.clip].held_by.as_slice() == [a.id()];
    assert!(
        forged == 0 && by,
        "forged offers: {forged}, holders kept: {by}"
    );
}

// ---- NotPaired ----

fn greets(air: &Arc<Air>, who: &str, b: &mut Pretend) -> bool {
    let mut raw = Raw::connect(&air.join(who), &b.id()).unwrap();
    raw.say(&Conn::hello(DeviceKind::Other, Line::tidy("x")).into());
    settle(&mut [b]);
    let mut got = false;
    while let Ok(Some((lane, bytes))) = raw.link.recv(Duration::ZERO) {
        got |= lane == Lane::Input && bytes[..2] == [0, 0x0B];
    }
    got
}

#[test]
fn one_stranger_cannot_use_up_the_answers_for_a_device_we_removed() {
    let air = Air::new();
    let (a, mut b) = pair(&air);
    lock(&b.door).remove(&a.id());
    settle(&mut [&mut b]);
    let mut answered = 0;
    for _ in 0..20 {
        answered += usize::from(greets(&air, "stranger", &mut b));
    }
    let friend = greets(&air, "laptop", &mut b);
    assert!(
        friend,
        "one key took {answered} answers, the friend got none"
    );
}

// ---- requests ----

#[test]
fn a_cancel_that_comes_first_costs_only_that_request() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let n = air.join("raw");
    use joyportal_link::Network;
    b.trust(&n.me(), Rights::MINE);
    let mut raw = Raw::connect(&n, &b.id()).unwrap();
    raw.greet();
    for n in 0..600u32 {
        let mut req = [0; 16];
        req.copy_from_slice(&digest(&[&n.to_be_bytes()])[..16]);
        let req = Id(req);
        raw.say(&Cancel { req }.into());
        settle(&mut [&mut b]);
        raw.offer(req);
        settle(&mut [&mut b]);
    }
    assert!(b.ended.is_empty(), "{:?}", b.ended);
    raw.offer(Id([1; 16]));
    settle(&mut [&mut b]);
    assert_eq!(b.did.last(), Some(&Kind::FileOffer));
}
