//! What guards the two decisions of the second look, and what the third one asked for beyond the checker's own tests.

use joyportal_contract::door::Rights;
use joyportal_contract::messages::*;
use joyportal_contract::pairing::Step;
use joyportal_contract::pen::Point;
use joyportal_contract::wire::{Id, List};
use joyportal_contract::{DeviceId, Kind, Message};
use joyportal_link::{Heard, Link, Network, Talk, lock, pick};
use joyportal_pretend::{Air, Node, Pretend, Raw, settle};
use std::sync::Arc;
use std::time::Duration;

const VISIT: Id = Id([7; 16]);
const YES: Option<Rights> = Some(Rights::CAREFUL);

fn point(flags: u8) -> List<Point, 64> {
    let p = Point {
        flags,
        ..Point::default()
    };
    List::new(vec![p]).unwrap()
}

/// A pretend device that decides about spares, with one connection to a device whose every byte we choose.
struct Two {
    node: Node,
    b: Pretend,
    who: DeviceId,
}

impl Two {
    fn new() -> (Two, Raw) {
        let air = Air::new();
        let mut b = Pretend::new(&air, "phone");
        // The one with the smaller key decides.
        let mut nodes = (0..).map(|n| air.join(&format!("raw {n}")));
        let node = nodes.find(|n| n.me() > b.id()).unwrap();
        let who = node.me();
        b.trust(&who, Rights::MINE);
        let mut two = Two { node, b, who };
        let old = two.connect();
        (two, old)
    }
    fn connect(&mut self) -> Raw {
        let mut raw = Raw::connect(&self.node, &self.b.id()).unwrap();
        raw.greet();
        self.settle();
        raw
    }
    fn settle(&mut self) {
        settle(&mut [&mut self.b]);
    }
    fn count(&self) -> usize {
        self.b.connections(&self.who)
    }
}

/// The kinds that came over this connection since the last look.
fn came(raw: &Raw) -> Vec<Kind> {
    let mut kinds = Vec::new();
    while let Ok(Some((_, bytes))) = raw.link.recv(Duration::ZERO) {
        let mut b = &bytes[..];
        while b.len() >= HEAD {
            kinds.extend(Kind::from_number(u16::from_be_bytes([b[0], b[1]])));
            let len = u32::from_be_bytes([b[2], b[3], b[4], b[5]]) as usize;
            b = &b[HEAD + len..];
        }
    }
    kinds
}

fn hop_in() -> Message {
    HopIn {
        req: VISIT,
        edge: Edge::Left,
        screen: 0,
    }
    .into()
}

#[test]
fn a_spare_is_closed_when_nothing_uses_it() {
    let (mut two, _old) = Two::new();
    let _new = two.connect();
    assert_eq!(two.count(), 1);
}

#[test]
fn a_pointer_that_visits_us_keeps_its_connection_open() {
    let (mut two, mut old) = Two::new();
    old.say(&hop_in());
    two.settle();
    let _new = two.connect();
    assert_eq!(two.count(), 2);
    old.say(&HopEnd { req: VISIT }.into());
    two.settle();
    assert_eq!(two.count(), 1);
}

#[test]
fn while_our_pointer_visits_all_input_stays_on_that_connection() {
    let (mut two, old) = Two::new();
    two.b.tell(&two.who, &hop_in()).unwrap();
    let new = two.connect();
    assert_eq!(two.count(), 2);
    came(&old);
    two.b
        .tell(&two.who, &PointerMove { dx: 1, dy: 1 }.into())
        .unwrap();
    assert!(came(&old).contains(&Kind::PointerMove));
    assert!(!came(&new).contains(&Kind::PointerMove));
}

#[test]
fn a_hovering_pen_keeps_its_connection_open() {
    let (mut two, mut old) = Two::new();
    let pen = Pen {
        stream: 1,
        first: 0,
        screen: 0,
        points: point(0),
    };
    old.say(&pen.into());
    two.settle();
    assert!(two.b.held.is_empty(), "it only hovers");
    let _new = two.connect();
    assert_eq!(two.count(), 2);
    old.say(
        &PenGone {
            stream: 1,
            points: 1,
        }
        .into(),
    );
    two.settle();
    assert_eq!(two.count(), 1);
}

#[test]
fn an_answer_goes_over_the_connection_the_question_came_over() {
    let (mut two, mut old) = Two::new();
    old.say(&hop_in());
    two.settle();
    let new = two.connect();
    assert_eq!(two.count(), 2);
    came(&old);
    two.b.pointer_leaves(&two.who.clone(), Edge::Left);
    assert!(came(&old).contains(&Kind::HopOut));
    assert!(!came(&new).contains(&Kind::HopOut));
}

#[test]
fn after_have_let_go_what_was_pressed_is_let_go_first() {
    let key = |down| Message::from(Key { usage: 6, down });
    let (two, mut raw) = Two::new();
    let mut b = two.b;
    // Nothing was pressed: nothing to say.
    raw.say(&HaveLetGo { stream: None }.into());
    settle(&mut [&mut b]);
    assert!(!came(&raw).contains(&Kind::LetGo));
    b.tell(&two.who, &key(true)).unwrap();
    raw.say(&HaveLetGo { stream: None }.into());
    settle(&mut [&mut b]);
    b.tell(&two.who, &key(true)).unwrap();
    let said = came(&raw);
    assert!(
        said.ends_with(&[Kind::Key, Kind::LetGo, Kind::Key]),
        "{said:?}"
    );
    // A newer stream goes on: only the key goes up, and `LetGo` would have ended the stroke.
    b.pen.begin();
    b.draw(&two.who, point(1).as_slice().to_vec()).unwrap();
    raw.say(&HaveLetGo { stream: Some(99) }.into());
    settle(&mut [&mut b]);
    let said = came(&raw);
    assert!(said.ends_with(&[Kind::Pen, Kind::Key]), "{said:?}");
}

/// Two devices with an attempt that ran over an older connection, and one that runs over a newer one.
fn again() -> (Pretend, Pretend) {
    let air = Air::new();
    let (mut a, mut b) = (Pretend::new(&air, "laptop"), Pretend::new(&air, "phone"));
    let ib = b.id();
    for round in 0..2 {
        a.connect(&ib).unwrap();
        b.open_pairing(round);
        settle(&mut [&mut a, &mut b]);
        a.ask_to_pair(&ib, round + 100);
        settle(&mut [&mut a, &mut b]);
        assert!(a.number().is_some() && a.number() == b.number());
    }
    assert_eq!((a.connections(&ib), b.connections(&a.id())), (2, 2));
    (a, b)
}

fn saved(a: &Pretend, b: &Pretend) -> (bool, bool) {
    let (ia, ib) = (a.id(), b.id());
    let (a, b) = (lock(&a.door), lock(&b.door));
    (a.peer(&ib).is_some(), b.peer(&ia).is_some())
}

#[test]
fn a_second_attempt_over_a_newer_connection_goes_through() {
    let (mut a, mut b) = again();
    let (ia, ib) = (a.id(), b.id());
    a.answer_pairing(&ib, YES);
    settle(&mut [&mut a, &mut b]);
    b.answer_pairing(&ia, YES);
    settle(&mut [&mut a, &mut b]);
    assert_eq!(saved(&a, &b), (true, true));
}

#[test]
fn a_no_over_the_newer_connection_ends_it_on_both() {
    for a_says_it in [true, false] {
        let (mut a, mut b) = again();
        let (ia, ib) = (a.id(), b.id());
        let (says, hears) = if a_says_it {
            a.answer_pairing(&ib, None);
            (&mut a, &mut b)
        } else {
            b.answer_pairing(&ia, None);
            (&mut b, &mut a)
        };
        settle(&mut [says, hears]);
        let last = hears.pairing.last();
        assert!(matches!(last, Some(Step::Ended(PairEnd::No))));
    }
}

#[test]
fn time_running_out_is_told_over_the_connection_the_attempt_runs_on() {
    let (mut a, mut b) = again();
    b.pairing.clear();
    // A's clock is ahead, and the first of its connections to look at it is the older one.
    a.now_ms += joyportal_contract::pairing::DESK_MS;
    a.step();
    settle(&mut [&mut b]);
    assert!(matches!(b.pairing[..], [Step::Ended(PairEnd::Late)]));
}

/// Both sides over connections that the test holds itself.
#[test]
fn the_end_of_an_older_connection_does_not_end_the_attempt_that_runs_now() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let a = air.join("laptop");
    let a_side = Pretend::new(&air, "laptop");
    let talk = || {
        let link = a.connect(&b.id()).unwrap();
        Arc::new(Talk::new(link, a_side.door.clone(), a_side.card.clone()))
    };
    let talks = [talk(), talk()];
    let mut shown = 0;
    for (round, t) in talks.iter().enumerate() {
        b.open_pairing(round as u8);
        for t in &talks {
            t.listen(Duration::ZERO, 0);
        }
        let word = joyportal_contract::pairing::Word([round as u8 + 50; 32]);
        let steps = lock(&a_side.door).desk.ask(b.id(), &a_side.card, word, 0);
        for s in steps {
            if let Step::Send(_, m) = s {
                let over = if m.kind() == Kind::PairAsk {
                    t
                } else {
                    pick(talks.iter(), &m).unwrap()
                };
                over.send(&m).unwrap();
            }
        }
        for _ in 0..5 {
            settle(&mut [&mut b]);
            for h in t.listen(Duration::ZERO, 0) {
                shown += usize::from(matches!(h, Heard::Pairing(Step::Show { .. })));
            }
        }
    }
    assert_eq!(shown, 2);
    b.pairing.clear();
    talks[0].link().close();
    settle(&mut [&mut b]);
    let over = talks[0].listen(Duration::ZERO, 0);
    assert!(matches!(over[..], [Heard::Closed(None)]));
    assert!(b.pairing.is_empty());
    assert_eq!(lock(&a_side.door).desk.with(), Some(b.id()));
    talks[1].link().close();
    let over = talks[1].listen(Duration::ZERO, 0);
    assert!(matches!(
        over[0],
        Heard::Pairing(Step::Ended(PairEnd::Gone))
    ));
}

#[test]
fn an_early_yes_does_nothing_while_we_wait_for_the_other_words() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let node = air.join("raw");
    let mut raw = Raw::connect(&node, &b.id()).unwrap();
    let yes = Message::from(PairYes { attempt: [1; 32] });
    settle(&mut [&mut b]);
    // B asks, and waits for an answer.
    b.ask_to_pair(&node.me(), 3);
    raw.say(&yes);
    settle(&mut [&mut b]);
    assert_eq!(lock(&b.door).desk.with(), Some(node.me()));
    let word = PairWord {
        major: 1,
        minor: 0,
        device: DeviceKind::Other,
        name: joyportal_contract::wire::Line::tidy("raw"),
        word: [9; 32],
    };
    raw.say(&word.into());
    settle(&mut [&mut b]);
    assert!(b.number().is_some());
    // B was asked, and waits for the second word.
    b.leave_pairing();
    b.pairing.clear();
    b.open_pairing(4);
    let ask = PairAsk {
        major: 1,
        minor: 0,
        device: DeviceKind::Other,
        name: joyportal_contract::wire::Line::tidy("raw"),
        commit: joyportal_contract::pairing::commit(&node.me(), &b.id(), &[5; 32]),
    };
    raw.say(&ask.into()).say(&yes);
    raw.say(&PairShow { word: [5; 32] }.into());
    settle(&mut [&mut b]);
    assert!(b.number().is_some() && lock(&b.door).peers().next().is_none());
}

#[test]
fn a_clip_taken_back_is_not_offered_again_on_a_new_connection() {
    let air = Air::new();
    let (mut a, mut b) = (Pretend::new(&air, "laptop"), Pretend::new(&air, "phone"));
    let (ia, ib) = (a.id(), b.id());
    a.trust(&ib, Rights::MINE);
    b.trust(&ia, Rights::MINE);
    a.connect(&ib).unwrap();
    settle(&mut [&mut a, &mut b]);
    let mut all = joyportal_contract::samples::said_by(ia).into_iter();
    let offer = all.find(|m| m.kind() == Kind::ClipOffer).unwrap();
    a.tell(&ib, &offer).unwrap();
    settle(&mut [&mut a, &mut b]);
    let offers = |b: &Pretend| b.did.iter().filter(|k| **k == Kind::ClipOffer).count();
    a.connect(&ib).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(offers(&b), 2);
    b.forget_clip(joyportal_contract::samples::REQ);
    settle(&mut [&mut a, &mut b]);
    a.connect(&ib).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(offers(&b), 2);
    assert!(b.clips.is_empty());
}
