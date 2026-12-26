//! Pairing: honest, interrupted, and with somebody in between.

use joyportal_contract::door::{Refusal, Rights};
use joyportal_contract::messages::*;
use joyportal_contract::pairing::{Card, DESK_MS, Step, Word, attempt, commit};
use joyportal_contract::wire::Line;
use joyportal_contract::{Conn, DeviceId, Door, Event, Message};

const A: DeviceId = DeviceId([0xA; 32]);
const B: DeviceId = DeviceId([0xB; 32]);
const EVE: DeviceId = DeviceId([0xE; 32]);

fn card(name: &str) -> Card {
    Card {
        device: DeviceKind::Other,
        name: Line::tidy(name),
    }
}

/// One pairing message through the real door and desk.
fn give(to: &mut Door, from: DeviceId, m: &Message, now: u64) -> Result<Vec<Step>, Refusal> {
    let mut c = Conn::new(from);
    let frame = m.frame(1).unwrap();
    match c.next(to, m.kind().lane(), &mut &frame[..]) {
        Some(Event::Do(ok)) => to.pair_step(ok, &card("answerer"), now),
        Some(Event::Close(why)) => Err(why),
        _ => panic!("neither allowed nor closed"),
    }
}

fn sent(steps: &[Step]) -> Message {
    let m = steps.iter().find_map(|s| {
        if let Step::Send(_, m) = s {
            Some(m.clone())
        } else {
            None
        }
    });
    m.expect("nothing to send")
}
fn shown(steps: &[Step]) -> String {
    let n = steps.iter().find_map(|s| {
        if let Step::Show { number, .. } = s {
            Some(number.clone())
        } else {
            None
        }
    });
    n.expect("no number")
}
fn paired(steps: &[Step]) -> bool {
    steps.iter().any(|s| matches!(s, Step::Paired(_)))
}

/// The attempt that `both_show` makes.
fn this() -> [u8; 32] {
    attempt(&A, &B, &[1; 32], &[2; 32])
}

/// Up to the point where both screens show a number.
fn both_show(a: &mut Door, b: &mut Door) -> (String, String) {
    let _ = b.desk.open(Word([2; 32]), 0);
    let ask = sent(&a.desk.ask(B, &card("a"), Word([1; 32]), 0));
    let word = sent(&give(b, A, &ask, 0).unwrap());
    let steps = give(a, B, &word, 0).unwrap();
    let there = give(b, A, &sent(&steps), 0).unwrap();
    (shown(&steps), shown(&there))
}

#[test]
fn both_show_the_same_number_and_both_must_say_yes() {
    for a_first in [true, false] {
        let (mut a, mut b) = (Door::new(A), Door::new(B));
        let (na, nb) = both_show(&mut a, &mut b);
        assert_eq!(na, nb);
        assert_eq!(na.len(), 6);
        assert!(
            a.peers().next().is_none() && b.peers().next().is_none(),
            "a number alone pairs nobody"
        );
        let (first, second, f, s) = if a_first {
            (&mut a, &mut b, A, B)
        } else {
            (&mut b, &mut a, B, A)
        };
        let yes = first.pair_answer(this(), Some(Rights::MINE), 0);
        assert!(!paired(&yes));
        assert!(
            !paired(&give(second, f, &sent(&yes), 0).unwrap()),
            "their yes is not ours"
        );
        assert!(second.peer(&f).is_none());
        let yes = second.pair_answer(this(), Some(Rights::CAREFUL), 0);
        assert!(paired(&yes));
        assert!(paired(&give(first, s, &sent(&yes), 0).unwrap()));
        assert!(
            first.peer(&s).unwrap().rights == Rights::MINE,
            "each side keeps its own choice"
        );
        assert!(second.peer(&f).unwrap().rights == Rights::CAREFUL);
    }
}

#[test]
fn a_no_ends_it_on_both() {
    let (mut a, mut b) = (Door::new(A), Door::new(B));
    both_show(&mut a, &mut b);
    a.pair_answer(this(), Some(Rights::MINE), 0);
    let no = b.pair_answer(this(), None, 0);
    assert!(matches!(
        give(&mut a, B, &sent(&no), 0).unwrap()[..],
        [Step::Ended(PairEnd::No)]
    ));
    assert!(a.peers().next().is_none() && b.peers().next().is_none());
    assert_eq!(
        give(&mut b, A, &PairYes { attempt: this() }.into(), 0).err(),
        Some(Refusal::PairingShut),
        "one opening, one try"
    );
}

#[test]
fn somebody_in_between_makes_the_numbers_differ() {
    // Eve answers A as if she were the device A picked, and asks B as if she were A. Her keys are her own: the
    // encrypted connection proves that. So both numbers contain her key instead of the right one.
    let (mut a, mut b, mut eve_a, mut eve_b) =
        (Door::new(A), Door::new(B), Door::new(EVE), Door::new(EVE));
    let _ = eve_a.desk.open(Word([2; 32]), 0);
    let ask = sent(&a.desk.ask(EVE, &card("a"), Word([1; 32]), 0));
    let word = sent(&give(&mut eve_a, A, &ask, 0).unwrap());
    let na = shown(&give(&mut a, EVE, &word, 0).unwrap());

    let _ = b.desk.open(Word([2; 32]), 0);
    let ask = sent(&eve_b.desk.ask(B, &card("a"), Word([1; 32]), 0));
    let word = sent(&give(&mut b, EVE, &ask, 0).unwrap());
    let show = sent(&give(&mut eve_b, B, &word, 0).unwrap());
    let nb = shown(&give(&mut b, EVE, &show, 0).unwrap());
    assert_ne!(na, nb, "even with the very same random words");
}

#[test]
fn a_word_that_was_changed_after_the_fingerprint_is_refused() {
    let mut b = Door::new(B);
    let _ = b.desk.open(Word([2; 32]), 0);
    let ask = PairAsk {
        major: 1,
        minor: 0,
        device: DeviceKind::Other,
        name: Line::tidy("a"),
        commit: commit(&A, &B, &[1; 32]),
    };
    give(&mut b, A, &ask.into(), 0).unwrap();
    let steps = give(&mut b, A, &PairShow { word: [3; 32] }.into(), 0).unwrap();
    assert!(matches!(
        steps[..],
        [Step::Send(..), Step::Ended(PairEnd::Broken)]
    ));
    let again = give(&mut b, A, &PairShow { word: [1; 32] }.into(), 0);
    assert_eq!(again.err(), Some(Refusal::PairingShut), "no second guess");
}

#[test]
fn a_yes_before_the_number_pairs_nobody() {
    let mut b = Door::new(B);
    let _ = b.desk.open(Word([2; 32]), 0);
    let steps = give(&mut b, A, &PairYes { attempt: this() }.into(), 0).unwrap();
    assert!(!paired(&steps));
    assert!(b.pair_answer(this(), Some(Rights::MINE), 0).is_empty());
    assert!(b.peers().next().is_none());
}

#[test]
fn a_third_device_cannot_push_in() {
    let (mut a, mut b) = (Door::new(A), Door::new(B));
    both_show(&mut a, &mut b);
    let ask = sent(&Door::new(EVE).desk.ask(B, &card("a"), Word([7; 32]), 0));
    assert_eq!(give(&mut b, EVE, &ask, 0).err(), Some(Refusal::PairingShut));
    assert_eq!(
        give(&mut b, EVE, &PairYes { attempt: this() }.into(), 0).err(),
        Some(Refusal::PairingShut)
    );
    assert!(
        b.pair_answer([9; 32], Some(Rights::MINE), 0).is_empty(),
        "a yes about other numbers does nothing"
    );
    assert!(
        !b.pair_answer(this(), Some(Rights::MINE), 0).is_empty(),
        "the real one goes on"
    );
}

#[test]
fn pairing_shuts_by_itself() {
    let (mut a, mut b) = (Door::new(A), Door::new(B));
    both_show(&mut a, &mut b);
    assert!(matches!(
        b.pair_answer(this(), Some(Rights::MINE), DESK_MS)[..],
        [
            Step::Send(_, Message::PairNo(_)),
            Step::Ended(PairEnd::Late)
        ]
    ));
    let _ = a.desk.open(Word([1; 32]), 0);
    let ask = sent(&b.desk.ask(A, &card("b"), Word([2; 32]), 0));
    assert_eq!(
        give(&mut a, B, &ask, DESK_MS).err(),
        Some(Refusal::PairingShut)
    );
}

#[test]
fn another_major_version_is_told_so() {
    let mut b = Door::new(B);
    let _ = b.desk.open(Word([2; 32]), 0);
    let ask = PairAsk {
        major: 2,
        minor: 0,
        device: DeviceKind::Other,
        name: Line::tidy("new"),
        commit: [0; 32],
    };
    let steps = give(&mut b, A, &ask.into(), 0).unwrap();
    assert!(matches!(
        steps[..],
        [Step::Send(..), Step::Ended(PairEnd::Version)]
    ));
}

/// The same as `give`, over one connection that goes on.
fn over(c: &mut Conn, n: &mut u64, to: &mut Door, m: &Message) -> Vec<Step> {
    *n += 1;
    let frame = m.frame(*n).unwrap();
    match c.next(to, m.kind().lane(), &mut &frame[..]) {
        Some(Event::Do(ok)) => to.pair_step(ok, &card("b"), 0).unwrap(),
        e => panic!("{e:?}"),
    }
}

#[test]
fn a_late_no_is_shown_only_for_the_numbers_it_belongs_to_and_removes_nobody() {
    let no = || Message::from(PairNo { why: PairEnd::No });
    let saved = || {
        let (mut a, mut b) = (Door::new(A), Door::new(B));
        both_show(&mut a, &mut b);
        let (mut c, mut n) = (Conn::new(A), 0);
        over(&mut c, &mut n, &mut b, &PairYes { attempt: this() }.into());
        assert!(paired(&b.pair_answer(this(), Some(Rights::MINE), 0)));
        (b, c, n)
    };
    // It comes right behind the yes, over the same connection.
    let (mut b, mut c, mut n) = saved();
    let steps = over(&mut c, &mut n, &mut b, &no());
    assert!(matches!(
        steps[..],
        [Step::TakenBack {
            peer: A,
            why: PairEnd::No
        }]
    ));
    assert!(b.peer(&A).is_some(), "only the owner removes a device");

    // It comes over another connection, so it belongs to an attempt before this one.
    let (mut b, _, _) = saved();
    assert!(over(&mut Conn::new(A), &mut 0, &mut b, &no()).is_empty());
    assert!(b.peer(&A).is_some());

    // The next pairing has begun on the same connection. This No is about that one, and must end it.
    let (mut b, mut c, mut n) = saved();
    let _ = b.desk.open(Word([4; 32]), 0);
    let commit = commit(&A, &B, &[3; 32]);
    let ask = PairAsk {
        major: 1,
        minor: 0,
        device: DeviceKind::Other,
        name: Line::tidy("a"),
        commit,
    };
    over(&mut c, &mut n, &mut b, &ask.into());
    let steps = over(&mut c, &mut n, &mut b, &no());
    assert!(matches!(steps[..], [Step::Ended(PairEnd::No)]));

    // An old No does not shut a desk that waits for somebody.
    let mut b = Door::new(B);
    let _ = b.desk.open(Word([2; 32]), 0);
    assert!(give(&mut b, A, &no(), 0).unwrap().is_empty());
    let ask = sent(&Door::new(A).desk.ask(B, &card("a"), Word([1; 32]), 0));
    assert!(matches!(
        sent(&give(&mut b, A, &ask, 0).unwrap()),
        Message::PairWord(_)
    ));
}

#[test]
fn a_second_tap_on_yes_and_somebody_else_leaving_change_nothing() {
    let (mut a, mut b) = (Door::new(A), Door::new(B));
    both_show(&mut a, &mut b);
    let yes = a.pair_answer(this(), Some(Rights::MINE), 0);
    assert!(a.pair_answer(this(), Some(Rights::MINE), 0).is_empty());
    assert!(b.desk.lost(&EVE).is_empty());
    give(&mut b, A, &sent(&yes), 0).unwrap();
    assert!(paired(&b.pair_answer(this(), Some(Rights::MINE), 0)));
}
