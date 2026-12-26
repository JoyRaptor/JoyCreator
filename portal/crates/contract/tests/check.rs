//! Written by the independent checker, not by the author of the contract.
//!
//! 24 of the checker's tests, here and in `crates/pretend/tests/check.rs`, showed gaps; see `reports/part-0-check.md`.
//! The gaps are closed. The author changed the tests only where messages or calls have a new shape, and rewrote one:
//! `a_cancel_that_overtakes_its_offer_ends_the_transfer` says why.

use joyportal_contract::conn::OPEN_MAX;
use joyportal_contract::door::{Peer, Refusal, Right, Rights};
use joyportal_contract::messages::*;
use joyportal_contract::names::{Name, RelPath};
use joyportal_contract::pairing::{Card, DESK_MS, Step, Word, attempt};
use joyportal_contract::pen::{Point, TOUCHING, Take, Track};
use joyportal_contract::wire::{Bytes, Field, Id, Line, List, Private};
use joyportal_contract::{Conn, DeviceId, Door, Event, Kind, Lane, Message, samples};

const A: DeviceId = DeviceId([0xA; 32]);
const B: DeviceId = DeviceId([0xB; 32]);
const X: Id = Id([0x55; 16]);

// ---- pairing: a yes on both devices, in every order ----

fn card(name: &str) -> Card {
    Card {
        device: DeviceKind::Other,
        name: Line::tidy(name),
    }
}

fn give(to: &mut Door, from: DeviceId, m: &Message, now: u64) -> Result<Vec<Step>, Refusal> {
    let mut c = Conn::new(from);
    match c.next(to, Lane::Input, &mut &m.frame(1).unwrap()[..]) {
        Some(Event::Do(ok)) => to.pair_step(ok, &card("me"), now),
        Some(Event::Close(why)) => Err(why),
        e => panic!("{e:?}"),
    }
}

fn sent(steps: &[Step]) -> Option<Message> {
    steps.iter().find_map(|s| match s {
        Step::Send(_, m) => Some(m.clone()),
        _ => None,
    })
}

/// A asks B; both screens show a number. Words differ per round so that the numbers do.
fn show(a: &mut Door, b: &mut Door, round: u8, now: u64) {
    let _ = b.desk.open(Word([round; 32]), now);
    // The last step is the question; an older attempt may be ended before it.
    let steps = a.desk.ask(B, &card("a"), Word([round + 100; 32]), now);
    let ask = sent(&steps[steps.len() - 1..]).unwrap();
    let word = sent(&give(b, A, &ask, now).unwrap()).unwrap();
    let shown = sent(&give(a, B, &word, now).unwrap()).unwrap();
    give(b, A, &shown, now).unwrap();
}

/// What names the numbers of that round.
fn numbers(round: u8) -> [u8; 32] {
    attempt(&A, &B, &[round + 100; 32], &[round; 32])
}

fn yes_to(round: u8) -> Message {
    let attempt = numbers(round);
    PairYes { attempt }.into()
}

fn doors() -> (Door, Door) {
    (Door::new(A), Door::new(B))
}

fn has(d: &Door, who: DeviceId) -> bool {
    d.peer(&who).is_some()
}

const YES: Option<Rights> = Some(Rights::CAREFUL);

#[test]
fn the_other_side_first_a_double_yes_and_a_no_never_store_without_our_yes() {
    // Theirs first: nothing stored, nothing else accepted.
    let (mut a, mut b) = doors();
    show(&mut a, &mut b, 1, 0);
    give(&mut b, A, &yes_to(1), 0).unwrap();
    assert!(!has(&b, A));
    let ping = Ping { token: 1 }.into();
    let e = Conn::new(A).next(&b, Lane::Input, &mut &Message::frame(&ping, 1).unwrap()[..]);
    assert_eq!(e, Some(Event::Close(Refusal::NotPaired)));
    // A second yes of theirs is not ours: it ends the attempt.
    give(&mut b, A, &yes_to(1), 0).unwrap();
    assert!(!has(&b, A));
    b.pair_answer(numbers(1), YES, 0);
    assert!(!has(&b, A));
    // Our own yes twice is not theirs.
    let (mut a, mut b) = doors();
    show(&mut a, &mut b, 1, 0);
    b.pair_answer(numbers(1), YES, 0);
    b.pair_answer(numbers(1), YES, 0);
    assert!(!has(&b, A));
    // Their yes, then their no.
    let (mut a, mut b) = doors();
    show(&mut a, &mut b, 1, 0);
    give(&mut b, A, &yes_to(1), 0).unwrap();
    give(&mut b, A, &PairNo { why: PairEnd::No }.into(), 0).unwrap();
    b.pair_answer(numbers(1), YES, 0);
    assert!(!has(&b, A));
}

#[test]
fn a_new_introduction_after_the_number_ends_the_attempt() {
    let (mut a, mut b) = doors();
    show(&mut a, &mut b, 1, 0);
    // The PairNo before it got lost.
    let again = a.desk.ask(B, &card("another name"), Word([9; 32]), 0);
    let _ = give(&mut b, A, &sent(&again[again.len() - 1..]).unwrap(), 0);
    b.pair_answer(numbers(1), YES, 0);
    assert!(!has(&b, A));
}

#[test]
fn an_old_yes_from_an_earlier_attempt_does_not_count() {
    let (mut a, mut b) = doors();
    show(&mut a, &mut b, 1, 0);
    // A's owner says yes to the first number. The message hangs on an old connection.
    let old_yes = sent(&a.pair_answer(numbers(1), YES, 0)).unwrap();
    // A second attempt over a new connection. A's owner has said nothing about its number.
    let _ = (a.desk.shut(), b.desk.shut());
    show(&mut a, &mut b, 2, 0);
    let _ = give(&mut b, A, &old_yes, 0);
    b.pair_answer(numbers(2), YES, 0);
    assert!(!has(&b, A), "B stored A without A's yes to this number");
}

#[test]
fn our_own_old_yes_does_not_count_for_a_new_number() {
    let (mut a, mut b) = doors();
    show(&mut a, &mut b, 1, 0);
    // The owner reads number 1. Before the finger lands, a second attempt replaces it.
    let _ = b.desk.shut();
    show(&mut a, &mut b, 2, 0);
    give(&mut b, A, &yes_to(2), 0).unwrap();
    b.pair_answer(numbers(1), YES, 0); // The tap was about number 1.
    assert!(!has(&b, A), "a yes to number 1 was taken for number 2");
}

#[test]
fn a_no_after_our_own_yes_wins() {
    let (mut a, mut b) = doors();
    show(&mut a, &mut b, 1, 0);
    b.pair_answer(numbers(1), YES, 0);
    b.pair_answer(numbers(1), None, 0);
    let _ = give(&mut b, A, &yes_to(1), 0);
    assert!(!has(&b, A), "the owner's last word was no");
}

#[test]
fn time_running_out_on_one_side_does_not_leave_the_other_paired() {
    let (mut a, mut b) = doors();
    show(&mut a, &mut b, 1, 0);
    // A's owner says yes just in time, then A's time is up. B's clock was put back by that yes.
    let late = DESK_MS - 1;
    let yes = sent(&a.pair_answer(numbers(1), YES, late)).unwrap();
    give(&mut b, A, &yes, late).unwrap();
    let ended = a.desk.tick(DESK_MS);
    assert!(matches!(
        ended[..],
        [Step::Send(..), Step::Ended(PairEnd::Late)]
    ));
    // Even if that No is lost on the way: B's owner says yes a second later.
    let yes = sent(&b.pair_answer(numbers(1), YES, DESK_MS + 1000)).unwrap();
    let _ = give(&mut a, B, &yes, DESK_MS + 1000);
    assert_eq!(has(&a, B), has(&b, A), "one side is paired, the other not");
}

#[test]
fn leaving_on_one_side_does_not_leave_the_other_paired() {
    let (mut a, mut b) = doors();
    show(&mut a, &mut b, 1, 0);
    let yes = sent(&a.pair_answer(numbers(1), YES, 0)).unwrap();
    give(&mut b, A, &yes, 0).unwrap();
    let gone = sent(&a.desk.shut()).unwrap();
    give(&mut b, A, &gone, 0).unwrap();
    assert!(b.pair_answer(numbers(1), YES, 0).is_empty());
    assert_eq!(has(&a, B), has(&b, A), "one side is paired, the other not");
}

#[test]
fn pairing_is_open_for_two_minutes_in_all() {
    let (mut a, mut b) = doors();
    let _ = b.desk.open(Word([1; 32]), 0);
    let t = DESK_MS - 1;
    let ask = sent(&a.desk.ask(B, &card("a"), Word([2; 32]), t)).unwrap();
    let word = sent(&give(&mut b, A, &ask, t).unwrap()).unwrap();
    let shown = sent(&give(&mut a, B, &word, t).unwrap()).unwrap();
    assert!(give(&mut b, A, &shown, 2 * t).is_err(), "open after 4 min");
}

// ---- the door ----

/// `them` = B, seen from A.
struct Pair {
    d: Door,
    c: Conn,
    n: [u64; 4],
}

impl Pair {
    fn new(rights: Rights) -> Pair {
        let mut d = Door::new(A);
        let (name, device) = (Line::tidy("b"), DeviceKind::Other);
        d.restore(
            B,
            Peer {
                name,
                device,
                rights,
            },
        );
        let mut p = Pair {
            d,
            c: Conn::new(B),
            n: [0; 4],
        };
        p.hear(Conn::hello(DeviceKind::Other, Line::tidy("b")));
        p.hear(HelloBack {
            major: 1,
            minor: 0,
            you_may: Rights::MINE,
        });
        assert!(p.c.is_ready());
        p
    }
    fn hear(&mut self, m: impl Into<Message>) -> Vec<Event> {
        let m = m.into();
        let l = m.kind().lane();
        self.n[l as usize] += 1;
        self.raw(l, &m.frame(self.n[l as usize]).unwrap())
    }
    fn raw(&mut self, l: Lane, mut b: &[u8]) -> Vec<Event> {
        std::iter::from_fn(|| self.c.next(&self.d, l, &mut b)).collect()
    }
    fn body(&mut self, k: Kind, body: &[u8]) -> Vec<Event> {
        let l = k.lane();
        self.n[l as usize] += 1;
        let mut f = Vec::new();
        (k as u16).put(&mut f);
        (body.len() as u32).put(&mut f);
        self.n[l as usize].put(&mut f);
        f.extend_from_slice(body);
        self.raw(l, &f)
    }
}

fn did(e: &[Event]) -> bool {
    e.iter().any(|e| matches!(e, Event::Do(_)))
}

fn piece(req: Id, at: u64) -> Message {
    Piece {
        req,
        size: 100,
        changed_ms: 1,
        at,
        bytes: Bytes::new(*b"secret").unwrap(),
        last: false,
    }
    .into()
}

#[test]
fn a_right_that_was_taken_away_cannot_be_borrowed_from_another_request() {
    let mut p = Pair::new(Rights::MINE);
    let path = RelPath::parse("diary.txt").unwrap();
    p.hear(ReadFile {
        req: X,
        root: 1,
        path,
        from: 0,
        seen: None,
    });
    assert!(p.c.send(&p.d, &piece(X, 0)).is_ok());
    p.d.allow(&B, Rights::MINE.with(Right::Browse, false));
    assert_eq!(p.c.send(&p.d, &piece(X, 6)), Err(Refusal::NotAllowed));
    p.hear(ClipWant {
        req: X,
        clip: X,
        path: RelPath::parse("").unwrap(),
        from: 0,
        seen: None,
    });
    assert!(
        p.c.send(&p.d, &piece(X, 6)).is_err(),
        "the file goes on although browsing was taken away"
    );
}

#[test]
fn refused_requests_do_not_use_up_all_places() {
    let mut p = Pair::new(Rights::MINE);
    for n in 0..OPEN_MAX as u64 {
        let mut id = [0; 16];
        id[..8].copy_from_slice(&n.to_be_bytes());
        p.c.send(&p.d, &RootsAsk { req: Id(id) }.into()).unwrap();
        let kind = Kind::RootsAsk as u16;
        p.hear(Refused {
            kind,
            number: n + 1,
            why: Refusal::NotAllowed,
        });
    }
    let r = p.c.send(&p.d, &FocusWatch { req: X }.into());
    assert!(r.is_ok(), "nothing can be asked any more: {r:?}");
}

#[test]
fn a_cancel_that_overtakes_its_offer_ends_the_transfer() {
    let offer = Message::from(FileOffer {
        req: X,
        name: Name::new("a").unwrap(),
        items: 1,
        bytes: 1,
    });
    let from = Message::from(FileFrom {
        req: X,
        item: 0,
        have: 0,
    });
    // The receiver hears Cancel (Talk lane) before FileOffer (Files lane). It used to answer the offer, and this test
    // wanted the sender to refuse that answer. Now the receiver refuses the offer itself, which is what the report
    // proposed: so there is no answer left to refuse, and nothing stays open on either side.
    let mut receiver = Pair::new(Rights::MINE);
    receiver.hear(Cancel { req: X });
    let e = receiver.hear(offer.clone());
    let why = Refusal::Cancelled;
    assert!(
        matches!(e[..], [Event::Refused { why: w, .. }] if w == why),
        "{e:?}"
    );
    assert_eq!(receiver.c.send(&receiver.d, &from), Err(Refusal::NotAsked));
    let mut sender = Pair::new(Rights::MINE);
    sender.c.send(&sender.d, &offer).unwrap();
    sender.c.send(&sender.d, &Cancel { req: X }.into()).unwrap();
    let (kind, number) = (Kind::FileOffer as u16, 1);
    let e = sender.hear(Refused { kind, number, why });
    assert!(
        matches!(&e[..], [Event::Do(ok)] if ok.about().is_none()),
        "it had ended already: {e:?}"
    );
}
#[test]
fn a_later_version_can_still_greet_us() {
    // A ninth right ("Camera" is planned), sent by a newer minor version.
    let mut p = Pair::new(Rights::MINE);
    let e = p.body(Kind::HelloBack, &[0, 1, 0, 0, 0, 0, 1, 0xFF]);
    assert!(did(&e), "HelloBack with a ninth right: {e:?}");
}

#[test]
fn another_major_version_with_a_new_device_kind_is_still_recognised() {
    let mut p = Pair::new(Rights::MINE);
    p.c = Conn::new(B);
    p.n = [0; 4];
    let e = p.body(Kind::Hello, b"JOYP\0\x02\0\0\x05\0\x01x");
    assert_eq!(e, [Event::Close(Refusal::Version)]);
}

#[test]
fn cancel_ends_only_the_senders_own_request() {
    let mut p = Pair::new(Rights::MINE);
    p.c.send(&p.d, &RootsAsk { req: X }.into()).unwrap();
    p.hear(Cancel { req: X });
    let e = p.hear(Roots {
        req: X,
        roots: List::new(vec![]).unwrap(),
    });
    assert!(did(&e), "our question was ended by the other side");
}

#[test]
fn a_device_with_only_the_pen_right_can_ask_for_the_screens() {
    let mut p = Pair::new(Rights::NONE.with(Right::Pen, true));
    assert!(did(&p.hear(ScreensAsk { req: X })));
}

#[test]
fn nothing_a_device_says_raises_its_rights() {
    let mut p = Pair::new(Rights::CAREFUL);
    p.hear(YouMay {
        rights: Rights::MINE,
    });
    p.hear(HelloBack {
        major: 1,
        minor: 0,
        you_may: Rights::MINE,
    });
    p.hear(PairYes { attempt: [0; 32] });
    assert!(p.d.peer(&B).unwrap().rights == Rights::CAREFUL);
}

#[test]
fn skipping_a_message_on_any_lane_ends_the_connection() {
    for l in Lane::ALL {
        let mut p = Pair::new(Rights::MINE);
        let n = p.n[*l as usize] + 2;
        let mut f = vec![0x77, 0x77, 0, 0, 0, 0];
        n.put(&mut f);
        assert_eq!(p.raw(*l, &f), [Event::Close(Refusal::Hole)]);
    }
}

// ---- sizes: the largest honest message must fit its own limit ----

#[test]
fn the_longest_honest_messages_fit() {
    let long = |n: usize| "x".repeat(n);
    let mut names = vec![Name::new(long(255)).unwrap(); 3];
    names.extend(vec![Name::new(long(9)).unwrap(); 28]);
    names.push(Name::new(long(7)).unwrap());
    let path = RelPath::new(names).unwrap();
    assert_eq!(path.names().len(), 32);
    let entry = Entry {
        name: Name::new(long(255)).unwrap(),
        folder: false,
        size: 1,
        changed_ms: 1,
    };
    let fresh = Fresh {
        root: 1,
        path: path.clone(),
        size: 1,
        changed_ms: 1,
    };
    let root = Root {
        root: 1,
        name: Line::new(long(255)).unwrap(),
    };
    let screen = ScreenShape {
        screen: 0,
        x: 0,
        y: 0,
        width: 1,
        height: 1,
    };
    let clip = samples::all().into_iter().find_map(|m| match m {
        Message::ClipOffer(c) => Some(c),
        _ => None,
    });
    let mut clip = clip.unwrap();
    clip.text = Some(Private::new(long(16384)).unwrap());
    clip.size = 16384;
    clip.hash = joyportal_contract::digest(&[long(16384).as_bytes()]);
    clip.held_by = List::new(vec![A; 32]).unwrap();
    let mut files = clip.clone();
    files.what = ClipKind::Files;
    files.text = None;
    files.files = List::new(vec![entry.clone(); 128]).unwrap();
    files.size = 128;
    files.hash = joyportal_contract::clip::files_hash(&files.origin, &files.files, false);
    let all: Vec<Message> = vec![
        Folder {
            req: X,
            entries: List::new(vec![entry; 128]).unwrap(),
            more: true,
            left_out: 1,
        }
        .into(),
        FreshList {
            req: X,
            items: List::new(vec![fresh; 32]).unwrap(),
        }
        .into(),
        Roots {
            req: X,
            roots: List::new(vec![root; 64]).unwrap(),
        }
        .into(),
        Screens {
            req: X,
            screens: List::new(vec![screen; 16]).unwrap(),
        }
        .into(),
        clip.into(),
        FileStart {
            req: X,
            item: 0,
            path: path.clone(),
            folder: false,
            size: 1,
            changed_ms: 1,
        }
        .into(),
        ReadFile {
            req: X,
            root: 1,
            path: path.clone(),
            from: 1,
            seen: Some(Seen {
                size: 1,
                changed_ms: 1,
            }),
        }
        .into(),
        ClipWant {
            req: X,
            clip: X,
            path,
            from: 1,
            seen: Some(Seen {
                size: 1,
                changed_ms: 1,
            }),
        }
        .into(),
        files.into(),
        Pen {
            stream: 1,
            first: 0,
            screen: 0,
            points: List::new(vec![Point::default(); 64]).unwrap(),
        }
        .into(),
        Type {
            text: Private::new(long(4096)).unwrap(),
        }
        .into(),
    ];
    for m in all {
        assert!(m.encode().is_ok(), "{m:?} does not fit its own limit");
    }
}

// ---- names ----

#[test]
fn whole_drives_can_be_opened_later_without_a_new_message() {
    let root = Root {
        root: 1,
        name: Line::new("C:\\").unwrap(),
    };
    let roots = List::new(vec![root]).unwrap();
    assert!(Message::from(Roots { req: X, roots }).encode().is_ok());
}

#[test]
fn every_direction_mark_is_refused() {
    for c in ['\u{200e}', '\u{200f}', '\u{61c}'] {
        assert!(Name::new(format!("a{c}b")).is_err(), "{c:?} was accepted");
    }
}

#[test]
fn unusual_spellings_of_a_way_out_are_refused() {
    for n in [
        "\\\\server\\share",
        "\\\\?\\C:\\x",
        "//server/share",
        "C:x",
        "a.txt::$DATA",
        "a:$I30",
        "COM\u{b2}.txt",
        "lpt\u{b3}",
        "Nul .a.b",
        "...",
        " .",
        "\u{202e}",
        "a\u{85}b",
    ] {
        assert!(Name::new(n).is_err(), "{n:?} was accepted");
    }
}

// ---- pen ----

#[test]
fn pen_time_never_runs_backwards_between_messages() {
    let pen = |first, at_us| Pen {
        stream: 1,
        first,
        screen: 0,
        points: List::new(vec![Point {
            at_us,
            flags: TOUCHING,
            ..Point::default()
        }])
        .unwrap(),
    };
    let mut t = Track::default();
    let _ = t.take(&pen(0, 5000));
    assert!(matches!(t.take(&pen(1, 10)), Take::Hole));
}

#[test]
fn the_published_examples_hold_the_letters_they_mean() {
    let v = include_str!("../../../vectors/v1.txt");
    let hex = |s: &str| s.bytes().map(|b| format!("{b:02x}")).collect::<String>();
    assert!(v.contains(&hex("gr\u{fc}\u{df}e\n")), "Type is damaged");
    assert!(v.contains(&hex("Skizze \u{e4}.png")), "paths are damaged");
}

#[test]
fn a_stream_that_the_receiver_ended_stays_ended_until_a_new_one() {
    // What the contract should say about three silent seconds: `Track::end` already behaves that way.
    let pen = |stream, first| Pen {
        stream,
        first,
        screen: 0,
        points: List::new(vec![Point {
            flags: TOUCHING,
            ..Point::default()
        }])
        .unwrap(),
    };
    let mut t = Track::default();
    assert!(matches!(t.take(&pen(1, 0)), Take::Draw([_])));
    t.end();
    assert!(matches!(t.take(&pen(1, 1)), Take::Hole));
    assert!(matches!(t.take(&pen(1, 2)), Take::Hole));
    assert!(matches!(t.take(&pen(2, 0)), Take::Draw([_])));
}

/// Worked out by a second program (.NET) from the words of CONTRACT.md chapter 10 alone, not from this code.
#[test]
fn the_fingerprint_and_the_number_are_what_the_words_say() {
    use joyportal_contract::pairing::{commit, number};
    let hex: String = commit(&A, &B, &[1; 32])
        .iter()
        .map(|b| format!("{b:02x}"))
        .collect();
    assert_eq!(
        hex,
        "1de0062434dd6f6a1319cf12f0dbb60103dbc611bf183a575c0b04cbb702d7e1"
    );
    assert_eq!(number(&A, &B, &[1; 32], &[2; 32]), "352665");
}
