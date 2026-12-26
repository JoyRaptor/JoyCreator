//! Silence, lost rights, removal, and what is still told to whom. The clock is the pretend one, set by hand.

use joyportal_contract::door::{Peer, Refusal, Right, Rights};
use joyportal_contract::engine::Route;
use joyportal_contract::messages::*;
use joyportal_contract::names::{Name, RelPath};
use joyportal_contract::pairing::{Card, DESK_MS};
use joyportal_contract::pen::{Point, TOUCHING};
use joyportal_contract::wire::{Bytes, Id, Line, List};
use joyportal_contract::{Conn, DeviceId, Door, Kind, Lane, Message, digest, samples};
use joyportal_link::{HOLD_MS, Heard, Link, LinkError, Network, PING_MS, SILENT_MS, Talk, lock};
use joyportal_pretend::device::{AGAIN_MAX, AHEAD, Held};
use joyportal_pretend::{Air, Pretend, Raw, settle};
use std::collections::VecDeque;
use std::sync::{Arc, Mutex};
use std::time::Duration;

fn key(usage: u16, down: bool) -> Message {
    Key { usage, down }.into()
}

fn touch(x: u32, at_us: u32) -> Point {
    Point {
        at_us,
        x,
        flags: TOUCHING,
        ..Point::default()
    }
}

fn path(s: &str) -> RelPath {
    RelPath::parse(s).unwrap()
}

fn pair(air: &Arc<Air>) -> (Pretend, Pretend) {
    let (mut a, mut b) = (Pretend::new(air, "laptop"), Pretend::new(air, "phone"));
    a.trust(&b.id(), Rights::MINE);
    b.trust(&a.id(), Rights::MINE);
    a.connect(&b.id()).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert!(a.is_ready(&b.id()) && b.is_ready(&a.id()));
    (a, b)
}

/// A device with every byte chosen, paired with `b` and greeted. What it was told so far is thrown away.
fn raw(air: &Arc<Air>, b: &mut Pretend) -> (Raw, DeviceId) {
    let n = air.join("raw");
    b.trust(&n.me(), Rights::MINE);
    let mut raw = Raw::connect(&n, &b.id()).unwrap();
    raw.greet();
    settle(&mut [b]);
    told(&raw);
    (raw, n.me())
}

/// The messages that came for a raw device. Only whole ones are ever sent.
fn told(raw: &Raw) -> Vec<Message> {
    let mut lanes: [Vec<u8>; 4] = Default::default();
    while let Ok(Some((lane, b))) = raw.link.recv(Duration::ZERO) {
        lanes[lane as usize].extend(b);
    }
    let mut out = Vec::new();
    for mut b in lanes.iter().map(Vec::as_slice) {
        while !b.is_empty() {
            let kind = Kind::from_number(u16::from_be_bytes([b[0], b[1]])).unwrap();
            let len = u32::from_be_bytes([b[2], b[3], b[4], b[5]]) as usize;
            out.push(Message::decode(kind, &b[HEAD..HEAD + len]).unwrap());
            b = &b[HEAD + len..];
        }
    }
    out
}

fn kinds(m: &[Message]) -> Vec<Kind> {
    m.iter().map(Message::kind).collect()
}

// ---- silence ----

#[test]
fn three_silent_seconds_let_go_and_the_sender_can_go_on() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let (ia, ib) = (a.id(), b.id());
    a.pen.begin();
    a.tell(&ib, &key(4, true)).unwrap();
    a.draw(&ib, vec![touch(1, 0)]).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(b.held.len(), 2);

    // Only the receiver's clock runs: nothing comes from the other side.
    b.now_ms += HOLD_MS - 1;
    settle(&mut [&mut b]);
    assert_eq!(b.held.len(), 2, "too early");
    b.now_ms += 1;
    settle(&mut [&mut b]);
    assert!(b.held.is_empty());
    assert!(b.is_ready(&ia), "the connection stays");

    // This point was under way in the old stream. It must not be drawn.
    a.draw(&ib, vec![touch(2, 1)]).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(b.drawn.len(), 1, "the old stream went on");
    assert!(b.held.is_empty());
    assert!(a.did.contains(&Kind::HaveLetGo), "the sender knows");
    // It has begun a new stream by itself, and presses the key again.
    a.draw(&ib, vec![touch(3, 0)]).unwrap();
    a.tell(&ib, &key(4, true)).unwrap();
    settle(&mut [&mut a, &mut b]);
    let xs: Vec<u32> = b.drawn.iter().map(|p| p.x).collect();
    assert_eq!(xs, [1, 3]);
    assert_eq!(b.held.len(), 2);
}

#[test]
fn news_about_an_old_stream_does_nothing_to_the_new_one() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let ib = b.id();
    a.pen.begin();
    a.draw(&ib, vec![touch(1, 0)]).unwrap();
    settle(&mut [&mut a, &mut b]);
    let old = a.pen.gone();
    // The receiver lets go of the old stream, and its news is on the way ...
    b.now_ms += HOLD_MS;
    settle(&mut [&mut b]);
    // ... while the pen left and came back: a new stream has begun and is touching.
    a.tell(&ib, &old.into()).unwrap();
    a.pen.begin();
    a.draw(&ib, vec![touch(2, 0)]).unwrap();
    let present = a.pen.gone();
    settle(&mut [&mut a, &mut b]);
    assert!(a.did.contains(&Kind::HaveLetGo));
    assert!(a.pen.gone() == present, "the stroke was split in two");
    // And we still know that we hold it: we speak up every second, or silence would lift it.
    for _ in 0..5 {
        a.now_ms += 1000;
        b.now_ms += 1000;
        settle(&mut [&mut a, &mut b]);
    }
    assert_eq!(b.held.len(), 1);
    a.draw(&ib, vec![touch(3, 1)]).unwrap();
    settle(&mut [&mut a, &mut b]);
    let xs: Vec<u32> = b.drawn.iter().map(|p| p.x).collect();
    assert_eq!(xs, [1, 2, 3], "the new stream was broken off");
    assert_eq!(b.held.len(), 1);
}

#[test]
fn fifteen_silent_seconds_end_the_connection() {
    let air = Air::new();
    let (_a, mut b) = pair(&air);
    b.now_ms += SILENT_MS - 1;
    settle(&mut [&mut b]);
    assert!(b.ended.is_empty(), "nothing was held: too early");
    b.now_ms += 1;
    settle(&mut [&mut b]);
    assert_eq!(b.ended.len(), 1);
}

#[test]
fn a_quiet_but_living_connection_stays_and_a_key_can_be_held_for_minutes() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    for held in [false, true] {
        if held {
            a.tell(&b.id(), &key(4, true)).unwrap();
        }
        let before = b.did.len();
        for _ in 0..120 {
            a.now_ms += 1000;
            b.now_ms += 1000;
            settle(&mut [&mut a, &mut b]);
        }
        assert_eq!(b.held.len(), usize::from(held));
        assert!(a.ended.is_empty() && b.ended.is_empty());
        let pings = b.did[before..].iter().filter(|k| **k == Kind::Ping).count();
        let often = if held { 1 } else { PING_MS as usize / 1000 };
        assert!(
            pings >= 120 / often - 2 && pings <= 120 / often + 2,
            "{pings} pings, held: {held}"
        );
    }
}

// ---- rights and removal ----

#[test]
fn a_lost_right_ends_what_needed_it_and_nothing_else() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let (ia, ib) = (a.id(), b.id());
    a.pen.begin();
    a.tell(&ib, &key(4, true)).unwrap();
    a.draw(&ib, vec![touch(1, 0)]).unwrap();
    let (watch, visit) = (a.fresh_id(), a.fresh_id());
    a.tell(&ib, &FocusWatch { req: watch }.into()).unwrap();
    let edge = Edge::Left;
    let hop = HopIn {
        req: visit,
        edge,
        screen: 0,
    };
    a.tell(&ib, &hop.into()).unwrap();
    settle(&mut [&mut a, &mut b]);

    let less = Rights::MINE.with(Right::Control, false);
    let lost = lock(&b.door).allow(&ia, less).unwrap();
    assert!(lost == Rights::NONE.with(Right::Control, true));
    settle(&mut [&mut b]);
    assert!(b.held.iter().all(|(_, h)| *h == Held::Pen) && b.held.len() == 1);
    settle(&mut [&mut a, &mut b]);
    assert_eq!(
        a.failed,
        [visit],
        "the pointer comes home, the watch goes on"
    );
    assert!(a.did.contains(&Kind::YouMay), "and it is told");

    let less = less.with(Right::Pen, false).with(Right::Focus, false);
    lock(&b.door).allow(&ia, less);
    settle(&mut [&mut a, &mut b]);
    assert!(b.held.is_empty());
    assert_eq!(a.failed, [visit, watch]);
    assert_eq!(b.lost.len(), 2);
    assert!(a.is_ready(&ib), "the connection stays");
}

#[test]
fn the_greeting_tells_the_right_rights() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let n = air.join("raw");
    let rights = Rights::NONE.with(Right::Media, true);
    b.trust(&n.me(), rights);
    let mut raw = Raw::connect(&n, &b.id()).unwrap();
    raw.greet();
    settle(&mut [&mut b]);
    let back = told(&raw).into_iter().find_map(|m| match m {
        Message::HelloBack(h) => Some(h.you_may),
        _ => None,
    });
    assert!(back == Some(rights));
}

#[test]
fn a_removed_device_is_told_once_and_then_that_it_is_not_paired() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let (ia, ib) = (a.id(), b.id());
    a.tell(&ib, &key(4, true)).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert!(lock(&b.door).remove(&ia) == Some(Rights::MINE));
    settle(&mut [&mut b]);
    assert!(b.held.is_empty() && b.connections(&ia) == 0);
    settle(&mut [&mut a, &mut b]);
    assert!(a.did.ends_with(&[Kind::Going]));
    a.connect(&ib).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert!(a.did.ends_with(&[Kind::NotPaired]));
    assert_eq!(a.connections(&ib), 0);
    assert!(
        lock(&a.door).peer(&ib).unwrap().rights == Rights::MINE,
        "hearing that changes nothing in the own list"
    );
}

#[test]
fn an_unknown_caller_hears_not_paired_only_after_a_hello_only_once_and_only_so_often() {
    let air = Air::new();
    let (a, mut b) = pair(&air);
    let hello = Message::from(Conn::hello(DeviceKind::Other, Line::tidy("x")));
    let call = |b: &mut Pretend, who: &str, m: &Message| {
        let mut raw = Raw::connect(&air.join(who), &b.id()).unwrap();
        raw.say(m).say(m);
        settle(&mut [b]);
        kinds(&told(&raw))
    };
    for m in samples::all() {
        if m.kind() != Kind::Hello {
            assert!(call(&mut b, "one", &m).is_empty(), "{m:?} was answered");
        }
    }
    lock(&b.door).remove(&a.id());
    settle(&mut [&mut b]);
    for _ in 0..2 {
        // One key hears it once a minute.
        assert_eq!(call(&mut b, "one", &hello), [Kind::NotPaired]);
        assert!(call(&mut b, "one", &hello).is_empty());
        // All unknown keys together, ten times.
        let mut answers = 1;
        for n in 0..50 {
            answers += call(&mut b, &format!("caller {n}"), &hello).len();
        }
        assert_eq!(answers, joyportal_contract::door::UNKNOWN_PER_MINUTE);
        // A device we removed is not one of the ten, but it too hears it once.
        assert_eq!(call(&mut b, "laptop", &hello), [Kind::NotPaired]);
        assert!(call(&mut b, "laptop", &hello).is_empty());
        b.now_ms += 60_000;
    }
    lock(&b.door).answer_unknown = false;
    assert!(
        call(&mut b, "one", &hello).is_empty(),
        "it was switched off"
    );
    assert!(call(&mut b, "laptop", &hello).is_empty());
}
// ---- pen, keys, hopping ----

#[test]
fn a_hole_in_the_pen_let_go_and_the_end_of_a_hop_leave_nothing_down() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let (mut raw, _) = raw(&air, &mut b);
    let pen = |stream, first, at_us| {
        Message::from(Pen {
            stream,
            first,
            screen: 0,
            points: List::new(vec![touch(1, at_us)]).unwrap(),
        })
    };
    raw.say(&pen(1, 0, 9));
    settle(&mut [&mut b]);
    assert_eq!(b.held.len(), 1);
    raw.say(&pen(1, 2, 10));
    settle(&mut [&mut b]);
    assert!(b.held.is_empty(), "point 1 is missing, and the pen is down");
    raw.say(&pen(1, 1, 11));
    settle(&mut [&mut b]);
    assert_eq!((b.held.len(), b.drawn.len()), (0, 1));

    raw.say(&pen(2, 0, 9)).say(&pen(2, 1, 8));
    settle(&mut [&mut b]);
    assert!(b.held.is_empty(), "time ran backwards");

    let button = PointerButton {
        button: Button::Left,
        down: true,
    };
    let end = HopEnd { req: Id([1; 16]) };
    for (n, let_go) in [LetGo {}.into(), Message::from(end)].iter().enumerate() {
        raw.say(&key(4, true)).say(&button.clone().into());
        raw.say(&pen(3 + n as u32, 0, 0));
        settle(&mut [&mut b]);
        assert_eq!(b.held.len(), 3);
        raw.say(let_go);
        settle(&mut [&mut b]);
        assert!(b.held.is_empty(), "after {let_go:?}: {:?}", b.held);
    }
}

#[test]
fn a_refusal_is_never_answered_with_a_refusal() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let (mut raw, _) = raw(&air, &mut b);
    // Broken inside, so it must be refused: but quietly.
    raw.made_up(Lane::Input, Kind::Refused as u16, 1, &[0]);
    raw.made_up(Lane::Input, Kind::NotUnderstood as u16, 1, &[0]);
    settle(&mut [&mut b]);
    assert_eq!(b.refused, [Refusal::Malformed; 2]);
    assert!(told(&raw).is_empty());
    raw.made_up(Lane::Input, Kind::Volume as u16, 1, &[0]);
    settle(&mut [&mut b]);
    assert_eq!(kinds(&told(&raw)), [Kind::Refused], "others are answered");
}

// ---- pairing ----

#[test]
fn time_running_out_and_leaving_are_told_over_the_connection() {
    for leave in [false, true] {
        let air = Air::new();
        let (mut a, mut b) = (Pretend::new(&air, "laptop"), Pretend::new(&air, "phone"));
        let (ia, ib) = (a.id(), b.id());
        b.open_pairing(2);
        a.connect(&ib).unwrap();
        a.ask_to_pair(&ib, 1);
        settle(&mut [&mut a, &mut b]);
        a.answer_pairing(&ib, Some(Rights::CAREFUL));
        settle(&mut [&mut a, &mut b]);
        if leave {
            a.leave_pairing();
        } else {
            // Comparing takes long, but only the desk's own time ends it.
            a.now_ms += DESK_MS - 1;
            settle(&mut [&mut a]);
            assert_eq!(a.connections(&ib), 1);
            a.now_ms += 1;
        }
        settle(&mut [&mut a, &mut b]);
        b.answer_pairing(&ia, Some(Rights::CAREFUL));
        settle(&mut [&mut a, &mut b]);
        assert!(lock(&a.door).peer(&ib).is_none());
        assert!(lock(&b.door).peer(&ia).is_none(), "left: {leave}");
    }
}

#[test]
fn when_only_one_side_saved_the_other_it_hears_so_and_pairing_again_works() {
    for the_asker_forgot in [true, false] {
        let air = Air::new();
        let (mut a, mut b) = (Pretend::new(&air, "laptop"), Pretend::new(&air, "phone"));
        let (ia, ib) = (a.id(), b.id());
        if the_asker_forgot {
            b.trust(&ia, Rights::CAREFUL);
            b.connect(&ia).unwrap();
        } else {
            a.trust(&ib, Rights::CAREFUL);
            a.connect(&ib).unwrap();
        }
        settle(&mut [&mut a, &mut b]);
        let knows = if the_asker_forgot { &b } else { &a };
        assert!(knows.did.contains(&Kind::NotPaired), "it was silent");

        b.open_pairing(2);
        a.connect(&ib).unwrap();
        a.ask_to_pair(&ib, 1);
        settle(&mut [&mut a, &mut b]);
        a.answer_pairing(&ib, Some(Rights::MINE));
        b.answer_pairing(&ia, Some(Rights::MINE));
        settle(&mut [&mut a, &mut b]);
        assert!(
            a.is_ready(&ib) && b.is_ready(&ia),
            "the asker forgot: {the_asker_forgot}"
        );
    }
}

// ---- two connections ----

#[test]
fn of_two_connections_one_stays_and_the_file_arrives() {
    let air = Air::new();
    let (mut a, mut b) = (Pretend::new(&air, "laptop"), Pretend::new(&air, "phone"));
    let (ia, ib) = (a.id(), b.id());
    a.trust(&ib, Rights::MINE);
    b.trust(&ia, Rights::MINE);
    let bytes = vec![7; 3_000_000];
    a.send_file(&ib, Name::new("x").unwrap(), bytes.clone());
    a.connect(&ib).unwrap();
    b.connect(&ia).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!((a.connections(&ib), b.connections(&ia)), (1, 1));
    assert!(b.received[&path("x")] == bytes);
    assert_eq!(a.waiting(), 0);
    a.tell(&ib, &key(4, true)).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(b.held.len(), 1);
}

// ---- files ----

const X: Id = Id([0x55; 16]);

fn offer(items: u32) -> Message {
    FileOffer {
        req: X,
        name: Name::new("Trip").unwrap(),
        items,
        bytes: 1,
    }
    .into()
}

fn start(item: u32, at: &str, size: u64) -> Message {
    FileStart {
        req: X,
        item,
        path: path(at),
        folder: false,
        size,
        changed_ms: 1,
    }
    .into()
}

fn whys(m: &[Message]) -> Vec<Fail> {
    let why = |m: &Message| match m {
        Message::Failed(f) => Some(f.why),
        _ => None,
    };
    m.iter().filter_map(why).collect()
}

#[test]
fn a_file_outside_its_offered_folder_or_beyond_the_count_is_not_taken() {
    for (item, at) in [(0, "Other/a"), (0, "trip/a"), (2, "Trip/a"), (9, "Trip/a")] {
        let air = Air::new();
        let mut b = Pretend::new(&air, "phone");
        let (mut raw, _) = raw(&air, &mut b);
        raw.say(&offer(2)).say(&start(item, at, 0));
        let hash = digest(&[]);
        raw.say(&FileEnd { req: X, item, hash }.into());
        settle(&mut [&mut b]);
        assert!(b.received.is_empty(), "{item} {at}");
        assert_eq!(whys(&told(&raw)), [Fail::Changed], "{item} {at}");
    }
}

#[test]
fn sixteen_items_ahead_are_fine_and_one_more_is_not() {
    for (many, fails) in [(AHEAD, vec![]), (AHEAD + 1, vec![Fail::Busy])] {
        let air = Air::new();
        let mut b = Pretend::new(&air, "phone");
        let (mut raw, _) = raw(&air, &mut b);
        raw.say(&offer(100));
        for n in 0..many as u32 {
            raw.say(&start(n, &format!("Trip/{n}"), 5));
        }
        settle(&mut [&mut b]);
        assert_eq!(whys(&told(&raw)), fails);
    }
}

#[test]
fn a_file_that_never_stays_still_fails_after_three_more_tries() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let (mut raw, _) = raw(&air, &mut b);
    raw.say(&offer(1));
    for round in 0..=AGAIN_MAX {
        raw.say(&start(0, "Trip", 1));
        let bytes = Bytes::new(*b"a").unwrap();
        let (item, at, hash) = (0, 0, [0; 32]);
        raw.say(
            &FileData {
                req: X,
                item,
                at,
                bytes,
            }
            .into(),
        );
        raw.say(&FileEnd { req: X, item, hash }.into());
        settle(&mut [&mut b]);
        let got = told(&raw);
        if round < AGAIN_MAX {
            assert_eq!(kinds(&got), [Kind::FileFrom, Kind::FileKept], "{round}");
        } else {
            assert_eq!(whys(&got), [Fail::Changed]);
        }
    }
}

#[test]
fn a_receiver_that_claims_more_than_there_is_does_not_hang_the_sender() {
    let air = Air::new();
    let mut a = Pretend::new(&air, "laptop");
    let (mut raw, them) = raw(&air, &mut a);
    let req = a.send_file(&them, Name::new("x").unwrap(), b"hello".to_vec());
    settle(&mut [&mut a]);
    let have = u64::MAX;
    raw.say(&FileFrom { req, item: 0, have }.into());
    settle(&mut [&mut a]);
    assert!(kinds(&told(&raw)).ends_with(&[Kind::FileEnd]));
    assert_eq!(a.file_bytes_sent, 0);
}

#[test]
fn a_refused_part_ends_the_transfer_on_both_sides() {
    let air = Air::new();
    let mut a = Pretend::new(&air, "laptop");
    let (mut raw, them) = raw(&air, &mut a);
    let req = a.send_file(&them, Name::new("x").unwrap(), b"hello".to_vec());
    settle(&mut [&mut a]);
    // The offer was the first message on the files lane, the start the second.
    raw.say(
        &Refused {
            kind: Kind::FileStart as u16,
            number: 2,
            why: Refusal::Malformed,
        }
        .into(),
    );
    settle(&mut [&mut a]);
    assert_eq!(a.failed, [req]);
    assert_eq!(a.waiting(), 0);
    assert!(kinds(&told(&raw)).contains(&Kind::Cancel));
}

#[test]
fn a_transfer_stopped_while_the_other_was_away_is_stopped_there_too() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let ib = b.id();
    let req = a.send_file(&ib, Name::new("x").unwrap(), vec![1; 9_000_000]);
    for _ in 0..12 {
        a.step();
        b.step();
    }
    b.node.sleep();
    settle(&mut [&mut a, &mut b]);
    a.stop_file(req);
    b.node.wake();
    a.connect(&ib).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert!(b.did.contains(&Kind::Cancel) && b.received.is_empty());
}

// ---- copied files ----

#[test]
fn copied_files_are_read_only_inside_them_and_only_while_they_are_on_offer() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let ib = b.id();
    let clip = Id([7; 16]);
    let mut files = std::collections::BTreeMap::new();
    files.insert(path("a.txt"), b"hi".to_vec());
    for n in 0..200 {
        files.insert(path(&format!("Trip/{n:03}")), vec![1]);
    }
    b.copied = Some((clip, files));
    let shared = b.shared.entry(1).or_default();
    shared.insert(path("secret.txt"), b"no".to_vec());

    let ask = |a: &mut Pretend, b: &mut Pretend, clip, at: &str, skip| {
        a.heard.clear();
        let (req, path) = (a.fresh_id(), path(at));
        let m = ClipFolder {
            req,
            clip,
            path,
            skip,
        };
        a.tell(&ib, &m.into()).unwrap();
        settle(&mut [a, b]);
        match a.heard[0].message() {
            Message::Folder(f) => Some((f.entries.as_slice().len(), f.more)),
            _ => None,
        }
    };
    assert_eq!(ask(&mut a, &mut b, clip, "", 0), Some((2, false)));
    assert_eq!(ask(&mut a, &mut b, clip, "Trip", 0), Some((128, true)));
    assert_eq!(ask(&mut a, &mut b, clip, "Trip", 128), Some((72, false)));
    assert_eq!(ask(&mut a, &mut b, clip, "Other", 0), None);
    assert_eq!(ask(&mut a, &mut b, X, "", 0), None, "another clip");

    let read = |a: &mut Pretend, b: &mut Pretend, at: &str| {
        a.heard.clear();
        let (req, path) = (a.fresh_id(), path(at));
        let m = ClipWant {
            req,
            clip,
            path,
            from: 0,
            seen: None,
        };
        a.tell(&ib, &m.into()).unwrap();
        settle(&mut [a, b]);
        matches!(a.heard[0].message(), Message::Piece(_))
    };
    assert!(read(&mut a, &mut b, "a.txt"));
    assert!(!read(&mut a, &mut b, "secret.txt"), "not part of the clip");
    b.copied = Some((X, Default::default()));
    assert!(!read(&mut a, &mut b, "a.txt"), "something newer was copied");
    assert_eq!(ask(&mut a, &mut b, clip, "", 0), None);
}

#[test]
fn a_folder_is_kept_at_once_and_alone_it_completes_a_transfer() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let (mut raw, _) = raw(&air, &mut b);
    let folder = FileStart {
        req: X,
        item: 0,
        path: path("Trip"),
        folder: true,
        size: 0,
        changed_ms: 1,
    };
    raw.say(&offer(1)).say(&folder.into());
    settle(&mut [&mut b]);
    assert_eq!(kinds(&told(&raw)), [Kind::FileKept, Kind::FileDone]);
    assert!(b.folders.contains(&path("Trip")));
}

// ---- what belongs to one connection ----

#[test]
fn what_is_held_belongs_to_the_connection_it_came_over() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let (mut one, id) = raw(&air, &mut b);
    one.say(&key(4, true)).say(&key(6, true));
    settle(&mut [&mut b]);
    let (mut two, _) = raw(&air, &mut b);
    two.say(&key(4, true)).say(&key(5, true));
    settle(&mut [&mut b]);
    let down = |b: &Pretend| -> Vec<u16> {
        let k = |n: &u16| b.held.contains(&(id, Held::Key(*n)));
        (4..7).filter(k).collect()
    };
    assert_eq!((down(&b), b.connections(&id)), (vec![4, 5, 6], 2));
    one.link.close();
    settle(&mut [&mut b]);
    assert_eq!(down(&b), [4, 5], "4 is held over the other one too");
    let (three, _) = raw(&air, &mut b);
    three.link.close();
    settle(&mut [&mut b]);
    assert_eq!(down(&b), [4, 5]);
    two.link.close();
    settle(&mut [&mut b]);
    assert!(b.held.is_empty());
}

#[test]
fn a_pen_stream_ends_with_its_connection_and_the_sender_begins_a_new_one() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let ib = b.id();
    a.pen.begin();
    a.draw(&ib, vec![touch(1, 0)]).unwrap();
    settle(&mut [&mut a, &mut b]);
    let old = a.pen.gone().stream;
    a.now_ms += SILENT_MS;
    settle(&mut [&mut a]);
    settle(&mut [&mut a, &mut b]);
    assert!(b.held.is_empty() && a.connections(&ib) == 0);
    assert!(a.pen.gone().stream != old);
    a.connect(&ib).unwrap();
    settle(&mut [&mut a, &mut b]);
    a.draw(&ib, vec![touch(2, 0)]).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!((b.drawn.len(), b.held.len()), (2, 1));
}

#[test]
fn only_the_device_with_the_smaller_key_closes_a_spare() {
    let air = Air::new();
    let (one, two) = (air.join("one"), air.join("two"));
    let names = if one.me() < two.me() {
        ["one", "two"]
    } else {
        ["two", "one"]
    };
    for (me, other, stay) in [(names[0], names[1], 1), (names[1], names[0], 2)] {
        let air = Air::new();
        let (mut me, other) = (Pretend::new(&air, me), air.join(other));
        me.trust(&other.me(), Rights::MINE);
        let mut raws = [(); 2].map(|()| Raw::connect(&other, &me.id()).unwrap());
        for r in &mut raws {
            r.greet();
        }
        settle(&mut [&mut me]);
        assert_eq!(me.connections(&other.me()), stay);
    }
}
// ---- things that would hang ----

fn button(down: bool) -> Message {
    let button = Button::Left;
    PointerButton { button, down }.into()
}

fn pen(stream: u32, first: u64, points: Vec<Point>) -> Message {
    let points = List::new(points).unwrap();
    Pen {
        stream,
        first,
        screen: 0,
        points,
    }
    .into()
}

fn let_go_of(m: &[Message]) -> Vec<Option<u32>> {
    let stream = |m: &Message| match m {
        Message::HaveLetGo(h) => Some(h.stream),
        _ => None,
    };
    m.iter().filter_map(stream).collect()
}

#[test]
fn a_hole_is_told_once_and_lets_go_of_everything() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let (mut raw, _) = raw(&air, &mut b);
    raw.say(&key(4, true)).say(&pen(7, 0, vec![touch(1, 0)]));
    raw.say(&pen(7, 2, vec![touch(1, 2)]));
    settle(&mut [&mut b]);
    assert!(b.held.is_empty());
    assert_eq!(let_go_of(&told(&raw)), [Some(7)]);
    raw.say(&pen(7, 3, vec![touch(1, 3)]));
    settle(&mut [&mut b]);
    assert!(let_go_of(&told(&raw)).is_empty(), "said already");
    raw.say(&pen(8, 0, vec![touch(1, 0)]));
    settle(&mut [&mut b]);
    assert_eq!((b.held.len(), b.drawn.len()), (1, 2));
}

#[test]
fn losing_control_lets_go_of_buttons_and_the_sender_stops_hurrying() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    a.tell(&b.id(), &button(true)).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(b.held.len(), 1);
    lock(&b.door).allow(&a.id(), Rights::MINE.with(Right::Control, false));
    settle(&mut [&mut a, &mut b]);
    assert!(b.held.is_empty());
    let before = b.did.len();
    for _ in 0..60 {
        a.now_ms += 1000;
        b.now_ms += 1000;
        settle(&mut [&mut a, &mut b]);
    }
    let pings = b.did[before..].iter().filter(|k| **k == Kind::Ping).count();
    assert!(pings <= 14, "{pings} pings in a minute, nothing is held");
}

#[test]
fn a_late_end_of_an_old_stream_does_not_hide_that_the_new_pen_is_down() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let (mut raw, _) = raw(&air, &mut b);
    raw.say(&pen(1, 0, vec![touch(1, 0)]));
    raw.say(&pen(2, 0, vec![touch(1, 0)]));
    let (stream, points) = (1, 1);
    raw.say(&PenGone { stream, points }.into());
    settle(&mut [&mut b]);
    assert_eq!(b.held.len(), 1);
    b.now_ms += HOLD_MS;
    settle(&mut [&mut b]);
    assert!(b.held.is_empty(), "silence must lift it");
    assert_eq!(let_go_of(&told(&raw)), [Some(2)]);
}

#[test]
fn whether_the_pen_is_down_is_said_by_the_last_point() {
    let up = |at_us| Point {
        at_us,
        ..Point::default()
    };
    let cases = [(vec![up(0), touch(1, 1)], 1), (vec![touch(1, 0), up(1)], 0)];
    for (points, down) in cases {
        let air = Air::new();
        let mut b = Pretend::new(&air, "phone");
        let (mut raw, _) = raw(&air, &mut b);
        raw.say(&pen(1, 0, points));
        settle(&mut [&mut b]);
        assert_eq!(b.held.len(), down);
        b.now_ms += HOLD_MS;
        settle(&mut [&mut b]);
        assert!(b.held.is_empty());
        assert_eq!(let_go_of(&told(&raw)).len(), down);
    }
}

/// A link that does something of ours at the moment when something is sent.
struct Hooked {
    came: Mutex<VecDeque<(Lane, Vec<u8>)>>,
    on_send: Box<dyn Fn(u8) + Send + Sync>,
}

impl Link for Hooked {
    fn peer(&self) -> DeviceId {
        DeviceId([9; 32])
    }
    fn send(&self, _: Lane, bytes: &[u8]) -> Result<(), LinkError> {
        (self.on_send)(bytes[1]);
        Ok(())
    }
    fn room(&self, _: Lane) -> usize {
        1 << 20
    }
    fn recv(&self, _: Duration) -> Result<Option<(Lane, Vec<u8>)>, LinkError> {
        Ok(lock(&self.came).pop_front())
    }
    fn route(&self) -> Route {
        Route::Direct
    }
    fn close(&self) {}
}

#[test]
fn a_press_that_slipped_in_between_two_looks_is_let_go_too() {
    let them = DeviceId([9; 32]);
    let door = Arc::new(Mutex::new(Door::new(DeviceId([1; 32]))));
    let peer = Peer {
        name: Line::tidy("x"),
        device: DeviceKind::Other,
        rights: Rights::NONE,
    };
    lock(&door).restore(them, peer);
    let frames = |m: &[(Message, u64)]| m.iter().flat_map(|(m, n)| m.frame(*n).unwrap()).collect();
    let hello = Conn::hello(DeviceKind::Other, Line::tidy("x")).into();
    let (major, minor, you_may) = (1, 0, Rights::MINE);
    let back = HelloBack {
        major,
        minor,
        you_may,
    };
    let greeting: Vec<u8> = frames(&[(hello, 1), (back.into(), 2)]);
    let press: Vec<u8> = frames(&[(Ping { token: 1 }.into(), 3), (key(4, true), 4)]);
    let d = door.clone();
    let link = Arc::new(Hooked {
        came: Mutex::new([greeting, press].map(|b| (Lane::Input, b)).into()),
        // The owner switches Control on just while the ping is being answered.
        on_send: Box::new(move |kind| {
            if kind == Kind::Pong as u8 {
                lock(&d).allow(&them, Rights::NONE.with(Right::Control, true));
            }
        }),
    });
    let card = Card {
        device: DeviceKind::Other,
        name: Line::tidy("me"),
    };
    let talk = Talk::new(link.clone(), door.clone(), card);
    talk.listen(Duration::ZERO, 0);
    let heard = talk.listen(Duration::ZERO, 1);
    let pressed = |h: &Heard| matches!(h, Heard::Do(ok) if ok.message().kind() == Kind::Key);
    assert!(heard.iter().any(pressed), "the press was not allowed");
    // And off again before anybody looked.
    lock(&door).allow(&them, Rights::NONE);
    let heard = talk.tick(2);
    let up = |h: &Heard| matches!(h, Heard::LetGo(g) if g.keys.contains(&4));
    assert!(heard.iter().any(up), "the key stays down");

    // When a connection ends, what was held over it is named, before the end itself.
    lock(&door).allow(&them, Rights::MINE);
    let press = frames(&[(key(5, true), 5)]);
    lock(&link.came).push_back((Lane::Input, press));
    talk.listen(Duration::ZERO, 3);
    let heard = talk.listen(Duration::ZERO, 3 + SILENT_MS);
    let last = &heard[heard.len() - 2..];
    assert!(matches!(last, [Heard::LetGo(g), Heard::Closed(None)] if g.keys.contains(&5)));
}

// ---- ends ----

#[test]
fn going_ends_the_connection_and_a_removed_device_hears_that_it_was_removed() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let (mut raw_a, id) = raw(&air, &mut b);
    raw_a.say(&Going { why: Bye::Sleeping }.into());
    settle(&mut [&mut b]);
    assert_eq!(b.connections(&id), 0);
    assert_eq!(b.ended, [(id, None)]);

    let (raw_b, id) = raw(&air, &mut b);
    lock(&b.door).remove(&id);
    settle(&mut [&mut b]);
    let got = told(&raw_b);
    assert!(matches!(&got[..], [Message::Going(g)] if g.why == Bye::Removed));
}

#[test]
fn a_lost_connection_that_did_not_run_the_pairing_does_not_end_it() {
    let air = Air::new();
    let (mut a, mut b) = (Pretend::new(&air, "laptop"), Pretend::new(&air, "phone"));
    let (ia, ib) = (a.id(), b.id());
    let (other, _) = raw(&air, &mut b);
    b.open_pairing(2);
    a.connect(&ib).unwrap();
    a.ask_to_pair(&ib, 1);
    settle(&mut [&mut a, &mut b]);
    let same = Raw::connect(&a.node, &ib).unwrap();
    settle(&mut [&mut b]);
    assert_eq!(b.connections(&ia), 2);
    same.link.close();
    other.link.close();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(b.connections(&ia), 1);
    a.answer_pairing(&ib, Some(Rights::MINE));
    b.answer_pairing(&ia, Some(Rights::MINE));
    settle(&mut [&mut a, &mut b]);
    assert!(a.is_ready(&ib) && b.is_ready(&ia));
}

// ---- forgetting ----

#[test]
fn a_clip_forgotten_while_a_device_slept_is_forgotten_when_it_is_back() {
    let offer = |of: &Pretend| {
        let mut all = samples::said_by(of.id()).into_iter();
        all.find(|m| m.kind() == Kind::ClipOffer).unwrap()
    };
    // The one that sleeps is the one that copied it, or a third one that only saw it.
    for the_origin_sleeps in [true, false] {
        let air = Air::new();
        let (mut a, mut b) = pair(&air);
        let mut c = Pretend::new(&air, "tablet");
        for x in [&mut a, &mut b] {
            x.trust(&c.id(), Rights::MINE);
            c.trust(&x.id(), Rights::MINE);
            x.connect(&c.id()).unwrap();
        }
        settle(&mut [&mut a, &mut b, &mut c]);
        let clip = samples::REQ;
        a.copied = Some((clip, Default::default()));
        a.tell(&b.id(), &offer(&a)).unwrap();
        a.tell(&c.id(), &offer(&a)).unwrap();
        settle(&mut [&mut a, &mut b, &mut c]);
        assert_eq!((b.clips.len(), c.clips.len()), (1, 1));

        let sleeper = if the_origin_sleeps { &a } else { &c };
        sleeper.node.sleep();
        settle(&mut [&mut a, &mut b, &mut c]);
        b.forget_clip(clip);
        settle(&mut [&mut a, &mut b, &mut c]);
        let still = [a.copied.is_some(), c.clips.len() == 1];
        assert_eq!(still, [the_origin_sleeps, !the_origin_sleeps]);

        let sleeper = if the_origin_sleeps { &a } else { &c };
        sleeper.node.wake();
        b.connect(&sleeper.id()).unwrap();
        settle(&mut [&mut a, &mut b, &mut c]);
        assert!(a.copied.is_none() && c.clips.is_empty());
        // An offer that was still under way does not bring it back.
        a.connect(&c.id()).unwrap();
        settle(&mut [&mut a, &mut b, &mut c]);
        a.tell(&c.id(), &offer(&a)).unwrap();
        settle(&mut [&mut a, &mut b, &mut c]);
        assert!(c.clips.is_empty());
    }
}

#[test]
fn a_lost_pen_right_lets_go_of_everything_because_that_is_what_the_word_says() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let (mut raw, id) = raw(&air, &mut b);
    raw.say(&key(4, true)).say(&button(true));
    raw.say(&pen(3, 0, vec![touch(1, 0)]));
    settle(&mut [&mut b]);
    assert_eq!(b.held.len(), 3);
    lock(&b.door).allow(&id, Rights::MINE.with(Right::Pen, false));
    settle(&mut [&mut b]);
    assert!(b.held.is_empty());
    assert_eq!(let_go_of(&told(&raw)), [Some(3)]);
}

#[test]
fn what_still_comes_over_the_old_connection_does_not_spoil_a_transfer_that_moved() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let data = |at, bytes: &[u8]| {
        let bytes = Bytes::new(bytes).unwrap();
        let (req, item) = (X, 0);
        Message::from(FileData {
            req,
            item,
            at,
            bytes,
        })
    };
    let (mut one, _) = raw(&air, &mut b);
    // A held key keeps the old connection open.
    one.say(&key(4, true)).say(&offer(1));
    one.say(&start(0, "Trip", 3)).say(&data(0, b"a"));
    settle(&mut [&mut b]);
    let (mut two, _) = raw(&air, &mut b);
    two.say(&offer(1)).say(&start(0, "Trip", 3));
    settle(&mut [&mut b]);
    one.say(&data(1, b"x"));
    settle(&mut [&mut b]);
    let hash = digest(&[b"abc"]);
    let (req, item) = (X, 0);
    two.say(&data(1, b"bc"))
        .say(&FileEnd { req, item, hash }.into());
    settle(&mut [&mut b]);
    assert_eq!(b.received[&path("Trip")], b"abc");
}

#[test]
fn a_clip_cannot_be_replaced_by_another_device_that_uses_its_id() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let (mut raw, them) = raw(&air, &mut b);
    let offer = |of| {
        let mut all = samples::said_by(of).into_iter();
        all.find(|m| m.kind() == Kind::ClipOffer).unwrap()
    };
    a.tell(&b.id(), &offer(a.id())).unwrap();
    settle(&mut [&mut a, &mut b]);
    let clip = samples::REQ;
    let before = b.clips[&clip].clone();
    let held_by = List::new(vec![them]).unwrap();
    raw.say(&offer(them))
        .say(&ClipHeld { clip, held_by }.into());
    settle(&mut [&mut a, &mut b]);
    assert!(b.clips[&clip] == before);
}
