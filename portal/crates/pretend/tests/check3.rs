//! Third look, by the independent checker; see `reports/part-0-check-3.md`. The four gaps it found are
//! closed; only the ignore marks were taken off.

use joyportal_contract::conn::Event;
use joyportal_contract::door::{Right, Rights};
use joyportal_contract::messages::*;
use joyportal_contract::names::Name;
use joyportal_contract::pairing::{Card, Step, Word, attempt};
use joyportal_contract::pen::Point;
use joyportal_contract::wire::{Line, List};
use joyportal_contract::{Conn, DeviceId, Door, Kind, Message, samples};
use joyportal_link::{HOLD_MS, Link, Network, SILENT_MS, lock};
use joyportal_pretend::{Air, Pretend, Raw, settle};
use std::sync::Arc;
use std::time::Duration;

const YES: Option<Rights> = Some(Rights::CAREFUL);
const A: DeviceId = DeviceId([1; 32]);
const B: DeviceId = DeviceId([2; 32]);

fn key(usage: u16, down: bool) -> Message {
    Key { usage, down }.into()
}

fn touch(at_us: u32) -> Point {
    Point {
        at_us,
        flags: 1,
        ..Point::default()
    }
}

fn pair(air: &Arc<Air>) -> (Pretend, Pretend) {
    let (mut a, mut b) = (Pretend::new(air, "laptop"), Pretend::new(air, "phone"));
    a.trust(&b.id(), Rights::MINE);
    b.trust(&a.id(), Rights::MINE);
    a.connect(&b.id()).unwrap();
    settle(&mut [&mut a, &mut b]);
    (a, b)
}

fn raw(air: &Arc<Air>, b: &mut Pretend) -> Raw {
    let n = air.join("raw");
    b.trust(&n.me(), Rights::MINE);
    let mut raw = Raw::connect(&n, &b.id()).unwrap();
    raw.greet();
    settle(&mut [b]);
    raw
}

fn heard(raw: &Raw, kind: Kind) -> bool {
    let mut got = false;
    while let Ok(Some((_, bytes))) = raw.link.recv(Duration::ZERO) {
        // Whole messages only, one after the other.
        let mut b = &bytes[..];
        while b.len() >= HEAD {
            got |= b[..2] == (kind as u16).to_be_bytes();
            let len = u32::from_be_bytes([b[2], b[3], b[4], b[5]]) as usize;
            b = &b[HEAD + len..];
        }
    }
    got
}

// ---- keys and pen ----

/// A press crosses `HaveLetGo`. The sender forgets it, presses again over the newer connection and lets go there.
#[test]
fn a_press_that_crosses_have_let_go_does_not_stay_down() {
    // The receiver is the one that closes spares: it has the smaller key.
    let air = Air::new();
    let mut names = ["laptop", "phone"];
    names.sort_by_key(|n| std::cmp::Reverse(air.join(n).me()));
    let air = Air::new();
    let [mut a, mut b] = names.map(|n| Pretend::new(&air, n));
    a.trust(&b.id(), Rights::MINE);
    b.trust(&a.id(), Rights::MINE);
    a.connect(&b.id()).unwrap();
    settle(&mut [&mut a, &mut b]);
    let (ia, ib) = (a.id(), b.id());
    a.send_file(&ib, Name::new("film").unwrap(), vec![1; 12_000_000]);
    a.pen.begin();
    a.draw(&ib, vec![touch(0)]).unwrap();
    let step = |a: &mut Pretend, b: &mut Pretend| {
        a.now_ms += 100;
        b.now_ms += 100;
        a.step();
        b.step();
    };
    step(&mut a, &mut b);
    a.connect(&ib).unwrap();
    for _ in 0..5 {
        step(&mut a, &mut b);
    }
    assert_eq!((a.connections(&ib), b.connections(&ia)), (2, 2));
    // The owner takes the Pen right away; at that moment a key goes down on the other device.
    lock(&b.door).allow(&ia, Rights::MINE.with(Right::Pen, false));
    a.tell(&ib, &key(6, true)).unwrap();
    b.step();
    for _ in 0..5 {
        step(&mut a, &mut b);
    }
    assert!(a.did.contains(&Kind::HaveLetGo));
    // As the contract says: press again what is still held. Later the finger goes up.
    a.tell(&ib, &key(6, true)).unwrap();
    step(&mut a, &mut b);
    a.tell(&ib, &key(6, false)).unwrap();
    for n in 1..=60 {
        step(&mut a, &mut b);
        assert!(a.waiting() == 1, "the test needs a longer file");
        if b.held.is_empty() {
            assert!(n < 5, "it stayed down for {n} steps");
            return;
        }
    }
    panic!("six seconds after the finger went up the key is still down");
}

#[test]
fn when_the_old_connection_dies_without_a_word_the_receiver_lets_go() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let id = air.join("raw").me();
    let mut old = raw(&air, &mut b);
    old.say(&key(4, true));
    let (stream, first, screen) = (1, 0, 0);
    let points = List::new(vec![touch(0)]).unwrap();
    old.say(
        &Pen {
            stream,
            first,
            screen,
            points,
        }
        .into(),
    );
    settle(&mut [&mut b]);
    let mut new = raw(&air, &mut b);
    assert_eq!((b.held.len(), b.connections(&id)), (2, 2));
    for second in 1..=SILENT_MS / 1000 {
        b.now_ms += 1000;
        new.say(&Ping { token: second }.into());
        settle(&mut [&mut b]);
        assert_eq!(b.held.is_empty(), second * 1000 >= HOLD_MS, "{second}");
    }
    assert_eq!(b.connections(&id), 1);
    new.say(&key(4, true));
    settle(&mut [&mut b]);
    assert_eq!(b.held.len(), 1);
}

#[test]
fn when_the_old_connection_dies_without_a_word_the_sender_goes_on_over_the_new_one() {
    let air = Air::new();
    let mut a = Pretend::new(&air, "laptop");
    let id = air.join("raw").me();
    let _old = raw(&air, &mut a);
    a.pen.begin();
    a.tell(&id, &key(4, true)).unwrap();
    a.draw(&id, vec![touch(0)]).unwrap();
    let stream = a.pen.gone().stream;
    let mut new = raw(&air, &mut a);
    heard(&new, Kind::Key);
    for second in 1..=SILENT_MS / 1000 {
        a.now_ms += 1000;
        new.say(&Ping { token: second }.into());
        settle(&mut [&mut a]);
    }
    assert_eq!(a.connections(&id), 1);
    assert!(a.pen.gone().stream != stream);
    a.tell(&id, &key(4, true)).unwrap();
    assert!(heard(&new, Kind::Key));
}

// ---- clips ----

#[test]
fn the_origin_can_still_say_who_holds_a_clip_after_the_connection_changed() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let (ia, ib) = (a.id(), b.id());
    let mut all = samples::said_by(ia).into_iter();
    let offer = all.find(|m| m.kind() == Kind::ClipOffer).unwrap();
    a.tell(&ib, &offer).unwrap();
    settle(&mut [&mut a, &mut b]);
    a.connect(&ib).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(a.connections(&ib), 1);
    let clip = samples::REQ;
    let held_by = List::new(vec![ia, ib]).unwrap();
    a.tell(&ib, &ClipHeld { clip, held_by }.into()).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(b.clips[&clip].held_by.as_slice(), [ia, ib]);
}

// ---- pairing ----

fn card() -> Card {
    Card {
        device: DeviceKind::Other,
        name: Line::tidy("x"),
    }
}

/// One connection as one side hears it.
struct Ear(Conn, u64);

impl Ear {
    fn new(of: DeviceId) -> Ear {
        Ear(Conn::new(of), 0)
    }
    fn hear(&mut self, d: &mut Door, m: &Message) -> Vec<Step> {
        self.1 += 1;
        let frame = m.frame(self.1).unwrap();
        match self.0.next(d, m.kind().lane(), &mut &frame[..]) {
            Some(Event::Do(ok)) => d.pair_step(ok, &card(), 0).unwrap_or_default(),
            _ => Vec::new(),
        }
    }
}

fn sent(steps: &[Step]) -> Message {
    let send = |s: &Step| match s {
        Step::Send(_, m) => Some(m.clone()),
        _ => None,
    };
    steps.iter().find_map(send).expect("something to send")
}

/// A asks, B shows. Both show the numbers of this round.
fn show(a: &mut Door, b: &mut Door, at_a: &mut Ear, at_b: &mut Ear, round: u8) -> [u8; 32] {
    let _ = b.desk.open(Word([round; 32]), 0);
    let ask = sent(&a.desk.ask(B, &card(), Word([round + 100; 32]), 0));
    let word = sent(&at_b.hear(b, &ask));
    let shown = sent(&at_a.hear(a, &word));
    at_b.hear(b, &shown);
    attempt(&A, &B, &[round + 100; 32], &[round; 32])
}

/// `PairNo` names no attempt. The No to the first numbers hangs on the old connection.
#[test]
fn a_no_to_earlier_numbers_does_not_end_the_attempt_that_runs_now() {
    let (mut a, mut b) = (Door::new(A), Door::new(B));
    let (mut old_a, mut old_b) = (Ear::new(B), Ear::new(A));
    let first = show(&mut a, &mut b, &mut old_a, &mut old_b, 1);
    let late_no = sent(&a.pair_answer(first, None, 0));
    let (mut new_a, mut new_b) = (Ear::new(B), Ear::new(A));
    let _ = b.desk.shut();
    let second = show(&mut a, &mut b, &mut new_a, &mut new_b, 2);
    let yes = sent(&b.pair_answer(second, YES, 0));
    new_a.hear(&mut a, &yes);
    old_b.hear(&mut b, &late_no);
    let yes = sent(&a.pair_answer(second, YES, 0));
    new_b.hear(&mut b, &yes);
    assert!(a.peer(&B).is_some());
    assert!(b.peer(&A).is_some(), "both owners said yes; only A saved");
}

/// The owner starts again on one device while the Yes of the other is under way. One good connection is enough.
#[test]
fn a_yes_to_earlier_numbers_does_not_spoil_a_new_opening() {
    let air = Air::new();
    let (mut a, mut b) = (Pretend::new(&air, "laptop"), Pretend::new(&air, "phone"));
    let ib = b.id();
    b.open_pairing(2);
    a.connect(&ib).unwrap();
    a.ask_to_pair(&ib, 1);
    settle(&mut [&mut a, &mut b]);
    a.answer_pairing(&ib, YES);
    b.open_pairing(3);
    settle(&mut [&mut a, &mut b]);
    a.connect(&ib).unwrap();
    a.ask_to_pair(&ib, 4);
    settle(&mut [&mut a, &mut b]);
    assert!(b.number().is_some() && a.number() == b.number());
    let ends = |s: &&Step| matches!(s, Step::Ended(PairEnd::Broken));
    assert_eq!(b.pairing.iter().filter(ends).count(), 0, "it was spoiled");
}

/// The No crosses the Yes the other way round: B said yes first, A's Yes makes B save, and A's No follows.
#[test]
fn a_no_after_the_second_yes_is_shown_too_and_only_once() {
    let (mut a, mut b) = (Door::new(A), Door::new(B));
    let (mut at_a, mut at_b) = (Ear::new(B), Ear::new(A));
    let this = show(&mut a, &mut b, &mut at_a, &mut at_b, 1);
    let _yes_under_way = b.pair_answer(this, YES, 0);
    let yes = sent(&a.pair_answer(this, YES, 0));
    let no = sent(&a.pair_answer(this, None, 0));
    at_b.hear(&mut b, &yes);
    assert!(b.peer(&A).is_some() && a.peer(&B).is_none());
    let back = |s: Vec<Step>| matches!(s[..], [Step::TakenBack { peer: A, .. }]);
    assert!(back(at_b.hear(&mut b, &no)));
    assert!(!back(at_b.hear(&mut b, &no)));
}
