//! The pretend device, good and bad, over a pretend network. In every test of a bad device a good one is connected
//! too and must still work afterwards.

use joyportal_contract::door::{Refusal, Right, Rights};
use joyportal_contract::messages::*;
use joyportal_contract::names::{Name, RelPath};
use joyportal_contract::pen::{Point, TOUCHING};
use joyportal_contract::wire::{Bytes, Id, List};
use joyportal_contract::{Class, DeviceId, Kind, Lane, Message, digest, samples};
use joyportal_link::{Link, LinkError, Network, SendError, lock};
use joyportal_pretend::device::Held;
use joyportal_pretend::{Air, Mischief, Node, Pretend, Raw, settle};
use std::sync::Arc;
use std::time::Duration;

fn key(usage: u16, down: bool) -> Message {
    Key { usage, down }.into()
}

fn sample(k: Kind) -> Message {
    samples::all().into_iter().find(|m| m.kind() == k).unwrap()
}

/// A clip as this device offers it.
fn clip(origin: DeviceId) -> Message {
    let mut all = samples::said_by(origin).into_iter();
    all.find(|m| m.kind() == Kind::ClipOffer).unwrap()
}

/// Two paired devices, connected and greeted.
fn pair(air: &Arc<Air>) -> (Pretend, Pretend) {
    let (mut a, mut b) = (Pretend::new(air, "laptop"), Pretend::new(air, "phone"));
    a.trust(&b.id(), Rights::MINE);
    b.trust(&a.id(), Rights::MINE);
    a.connect(&b.id()).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert!(a.is_ready(&b.id()) && b.is_ready(&a.id()));
    (a, b)
}

/// The good device can still do something, and it is done once.
fn still_works(a: &mut Pretend, b: &mut Pretend) {
    let before = b.did.len();
    a.tell(
        &b.id(),
        &Media {
            key: MediaKey::Next,
        }
        .into(),
    )
    .unwrap();
    settle(&mut [a, b]);
    assert_eq!(
        b.did[before..],
        [Kind::Media],
        "the good connection stopped working"
    );
}

/// A bad device that `b` has paired with, with every right: the worst case.
fn trouble(air: &Arc<Air>, b: &mut Pretend) -> (Node, DeviceId) {
    let n = air.join("trouble");
    let id = n.me();
    // `MINE` leaves out asking its AI, which the owner turns on by itself.
    b.trust(&id, Rights::MINE.with(Right::Think, true));
    (n, id)
}

#[test]
fn two_devices_pair_and_then_work() {
    let air = Air::new();
    let (mut a, mut b) = (Pretend::new(&air, "laptop"), Pretend::new(&air, "phone"));
    b.open_pairing(2);
    a.connect(&b.id()).unwrap();
    let (ia, ib) = (a.id(), b.id());
    a.ask_to_pair(&ib, 1);
    settle(&mut [&mut a, &mut b]);
    assert!(a.number().is_some());
    assert_eq!(a.number(), b.number());
    assert!(!a.is_ready(&ib));
    a.answer_pairing(&ib, Some(Rights::MINE));
    settle(&mut [&mut a, &mut b]);
    assert!(!a.is_ready(&ib), "one yes is not enough");
    b.answer_pairing(&ia, Some(Rights::MINE));
    settle(&mut [&mut a, &mut b]);
    assert!(a.is_ready(&ib) && b.is_ready(&ia));
    still_works(&mut a, &mut b);
}

#[test]
fn an_unpaired_device_gets_nothing_for_every_single_message() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let before = b.did.len();
    let stranger = air.join("stranger");
    for m in samples::all() {
        for greet in [false, true] {
            let mut raw = Raw::connect(&stranger, &b.id()).unwrap();
            if greet {
                raw.greet();
            }
            raw.say(&m);
            settle(&mut [&mut b]);
            // Only whoever says Hello hears anything: that it is not paired, in an empty message.
            let mut heard = Vec::new();
            while let Ok(Some((_, bytes))) = raw.link.recv(Duration::ZERO) {
                heard.extend(bytes);
            }
            let not_paired = Message::from(NotPaired {}).frame(1).unwrap();
            let hello = greet || m.kind() == Kind::Hello;
            assert!(
                heard.is_empty() || hello && heard == not_paired,
                "{m:?}: a stranger was told more"
            );
            assert_eq!(raw.link.recv(Duration::ZERO), Err(LinkError::Closed));
        }
    }
    assert_eq!(b.did.len(), before, "something was done for a stranger");
    still_works(&mut a, &mut b);
}

#[test]
fn every_action_is_done_when_it_is_allowed() {
    // Guards the test above: "nothing was done" must not be true just because nothing ever is.
    let air = Air::new();
    let trouble_id = air.join("trouble").me();
    for m in samples::said_by(trouble_id)
        .iter()
        .filter(|m| matches!(m.kind().class(), Class::Does(_)))
    {
        let mut b = Pretend::new(&air, "phone");
        let (bad, _) = trouble(&air, &mut b);
        let mut raw = Raw::connect(&bad, &b.id()).unwrap();
        raw.greet();
        if matches!(m.kind(), Kind::FileStart | Kind::FileData | Kind::FileEnd) {
            raw.offer(samples::REQ);
        }
        if matches!(m.kind(), Kind::PictureGot | Kind::KeyAsk | Kind::WatchWishes) {
            let watch = samples::all().into_iter().find(|q| q.kind() == Kind::WatchAsk);
            raw.say(&watch.unwrap());
            // Its lane is slower than that of what follows.
            settle(&mut [&mut b]);
        }
        if m.kind() == Kind::ClipHeld {
            raw.say(&clip(trouble_id));
        }
        raw.say(m);
        settle(&mut [&mut b]);
        assert!(b.did.contains(&m.kind()), "{m:?} was not done");
    }
}

#[test]
fn a_removed_device_gets_nothing() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    a.tell(&b.id(), &key(4, true)).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(b.held.len(), 1);
    lock(&b.door).remove(&a.id());
    let before = b.did.len();
    a.tell(&b.id(), &key(5, true)).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(b.did.len(), before);
    assert!(b.held.is_empty(), "and what it held is let go");
    a.connect(&b.id()).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert!(!a.is_ready(&b.id()), "connecting again does not help");
    for m in samples::all() {
        let mut raw = Raw::connect(&a.node, &b.id()).unwrap();
        raw.greet().say(&m);
        settle(&mut [&mut b]);
    }
    assert_eq!(b.did.len(), before);
}

#[test]
fn rights_changed_while_connected_count_at_once() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    lock(&b.door).allow(&a.id(), Rights::MINE.with(Right::Control, false));
    let before = b.did.len();
    a.tell(&b.id(), &key(4, true)).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(b.did.len(), before);
    assert_eq!(b.refused, [Refusal::NotAllowed]);
    assert!(a.did.contains(&Kind::Refused), "a paired device is told");
    assert!(a.did.contains(&Kind::YouMay));
    still_works(&mut a, &mut b);
}

#[test]
fn the_wrong_key_is_never_talked_to() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let thief = air.join("thief");
    // Somebody else answers at the phone's address.
    air.impostor(b.id(), thief.me());
    assert_eq!(a.connect(&b.id()), Err(LinkError::WrongKey));
    air.impostor(b.id(), b.id());
    // And a thief that connects and talks like the laptop is still not the laptop.
    let before = b.did.len();
    let mut raw = Raw::connect(&thief, &b.id()).unwrap();
    raw.greet().say(&key(4, true));
    settle(&mut [&mut b]);
    assert_eq!(b.did.len(), before);
    still_works(&mut a, &mut b);
}

#[test]
fn every_misbehaviour_is_refused_and_the_good_connection_goes_on() {
    use Mischief::*;
    let hello = [Kind::Hello, Kind::HelloBack];
    let with = |k: Kind| vec![Kind::Hello, Kind::HelloBack, k];
    let bad_path = |p| {
        (
            BadPath(p),
            with(Kind::FileOffer),
            Some(Refusal::Malformed),
            false,
        )
    };
    // What is done anyway, what is said about it, and whether the bad connection itself ends.
    let cases = [
        (Repeat, with(Kind::Key), Some(Refusal::Repeated), false),
        (Reorder, hello.to_vec(), Some(Refusal::Hole), true),
        (AbsurdSize, hello.to_vec(), Some(Refusal::TooLarge), true),
        (UnknownKind, hello.to_vec(), None, false),
        (OlderVersion, vec![], Some(Refusal::Version), true),
        (NewerVersion, vec![], Some(Refusal::Version), true),
        (NewerMinor, vec![Kind::Hello], None, false),
        (NoGreeting, vec![], Some(Refusal::GreetFirst), true),
        (WrongLane, hello.to_vec(), Some(Refusal::WrongLane), true),
        (Garbage, hello.to_vec(), Some(Refusal::TooLarge), true),
        (
            UnaskedAnswer,
            hello.to_vec(),
            Some(Refusal::NotAsked),
            false,
        ),
        (
            UnofferedFile,
            hello.to_vec(),
            Some(Refusal::NotAsked),
            false,
        ),
        bad_path(".."),
        bad_path("..\\..\\x"),
        bad_path("../../x"),
        bad_path("C:\\Windows\\x"),
        bad_path("CON"),
        bad_path("nul.txt"),
        bad_path("notes.txt:hidden"),
    ];
    for (mischief, mut does, why, ends) in cases {
        let air = Air::new();
        let (mut a, mut b) = pair(&air);
        let (bad, bad_id) = trouble(&air, &mut b);
        let before = b.did.len();
        let mut raw = Raw::connect(&bad, &b.id()).unwrap();
        raw.play(mischief);
        settle(&mut [&mut a, &mut b]);
        // The four lanes are not in step with each other, so compare without order.
        let mut did = b.did[before..].to_vec();
        did.sort();
        does.sort();
        assert_eq!(did, does, "{mischief:?}");
        assert!(b.received.is_empty(), "{mischief:?}");
        if ends {
            assert_eq!(b.ended, [(bad_id, why)], "{mischief:?}");
        } else {
            assert_eq!(b.refused.first().copied(), why, "{mischief:?}");
            assert!(b.ended.is_empty(), "{mischief:?} cost the connection");
        }
        assert_eq!(b.unknown.is_empty(), mischief != UnknownKind);
        still_works(&mut a, &mut b);
    }
}

#[test]
fn a_device_that_goes_on_properly_after_a_mistake_is_heard() {
    let air = Air::new();
    let (_a, mut b) = pair(&air);
    let (bad, bad_id) = trouble(&air, &mut b);
    let mut raw = Raw::connect(&bad, &b.id()).unwrap();
    raw.play(Mischief::UnknownKind).say(&key(7, true));
    settle(&mut [&mut b]);
    assert!(b.held.contains(&(bad_id, Held::Key(7))));
}

#[test]
fn falling_asleep_in_the_middle_lets_go_of_everything() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let touch = Point {
        flags: TOUCHING,
        pressure: 900,
        ..Point::default()
    };
    a.tell(&b.id(), &key(4, true)).unwrap();
    a.tell(
        &b.id(),
        &PointerButton {
            button: Button::Left,
            down: true,
        }
        .into(),
    )
    .unwrap();
    a.tell(
        &b.id(),
        &Pen {
            stream: 1,
            first: 0,
            screen: 0,
            points: List::new(vec![touch]).unwrap(),
        }
        .into(),
    )
    .unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(b.held.len(), 3);
    a.node.sleep();
    settle(&mut [&mut a, &mut b]);
    assert!(
        b.held.is_empty(),
        "a sleeping phone still holds {:?}",
        b.held
    );
    assert_eq!(b.connect(&a.id()), Err(LinkError::NoAnswer));
    a.node.wake();
    b.connect(&a.id()).unwrap();
    settle(&mut [&mut a, &mut b]);
    still_works(&mut a, &mut b);
}

fn big() -> Vec<u8> {
    (0..5_000_000u32).map(|n| (n * 31 % 251) as u8).collect()
}

#[test]
fn a_cut_transfer_carries_on_where_it_was() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let bytes = big();
    a.send_file(&b.id(), Name::new("film.mp4").unwrap(), bytes.clone());
    let (mut cuts, mut rounds) = (0, 0);
    while a.waiting() > 0 {
        rounds += 1;
        assert!(rounds < 1000, "the transfer never ends");
        for _ in 0..12 {
            a.step();
            b.step();
        }
        if a.waiting() > 0 && cuts < 4 {
            cuts += 1;
            b.node.sleep();
            settle(&mut [&mut a, &mut b]);
            b.node.wake();
            a.connect(&b.id()).unwrap();
        }
    }
    assert_eq!(cuts, 4, "it was done before it was cut");
    assert!(
        b.received[&RelPath::parse("film.mp4").unwrap()] == bytes,
        "the file arrived damaged"
    );
    // Each cut loses at most what was on its way: one full lane.
    let again = a.file_bytes_sent - bytes.len();
    println!(
        "{again} bytes were sent twice over {cuts} cuts of a {} byte file",
        bytes.len()
    );
    assert!(
        again <= cuts * (joyportal_pretend::memory::LANE_ROOM + PIECE_MAX),
        "{again} bytes were sent twice"
    );
}

#[test]
fn a_file_that_changed_after_the_cut_starts_again() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let id = a.send_file(&b.id(), Name::new("x").unwrap(), big());
    for _ in 0..12 {
        a.step();
        b.step();
    }
    b.node.sleep();
    settle(&mut [&mut a, &mut b]);
    let other: Vec<u8> = big().iter().map(|b| b ^ 1).collect();
    a.change_file(&id, other.clone());
    b.node.wake();
    a.connect(&b.id()).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert!(
        b.received[&RelPath::parse("x").unwrap()] == other,
        "old and new were mixed"
    );
    let again = a
        .heard
        .iter()
        .any(|h| matches!(h.message(), Message::FileKept(k) if !k.ok));
    assert!(!again, "the change was only noticed at the very end");
}

#[test]
fn a_file_waits_for_a_sleeping_device() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    b.node.sleep();
    settle(&mut [&mut a, &mut b]);
    a.send_file(&b.id(), Name::new("x").unwrap(), b"hello".to_vec());
    settle(&mut [&mut a, &mut b]);
    assert_eq!((a.waiting(), b.received.len()), (1, 0));
    b.node.wake();
    a.connect(&b.id()).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!((a.waiting(), b.received.len()), (0, 1));
}

#[test]
fn a_file_cut_off_for_ever_is_never_shown_as_received() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let (bad, _) = trouble(&air, &mut b);
    let req = Id([3; 16]);
    let mut raw = Raw::connect(&bad, &b.id()).unwrap();
    raw.greet().offer(req);
    let path = RelPath::parse("ok").unwrap();
    raw.say(
        &FileStart {
            req,
            item: 0,
            path,
            folder: false,
            size: 100,
            changed_ms: 0,
        }
        .into(),
    );
    raw.link.cut_after(50);
    raw.say(
        &FileData {
            req,
            item: 0,
            at: 0,
            bytes: Bytes::new(vec![7; 100]).unwrap(),
        }
        .into(),
    );
    settle(&mut [&mut a, &mut b]);
    assert!(b.did.contains(&Kind::FileStart) && b.received.is_empty());
    still_works(&mut a, &mut b);
}

#[test]
fn file_bytes_must_fit_the_file_that_was_promised() {
    let air = Air::new();
    let (_a, mut b) = pair(&air);
    let (bad, _) = trouble(&air, &mut b);
    let req = Id([3; 16]);
    // The last one is honest: it shows that the others were refused for their fault.
    for (n, (at, len, honest_hash, kept)) in [
        (1, 4, true, 0),
        (0, 5, true, 0),
        (0, 4, false, 0),
        (0, 4, true, 1),
    ]
    .into_iter()
    .enumerate()
    {
        let mut raw = Raw::connect(&bad, &b.id()).unwrap();
        let bytes = vec![7u8; len];
        let hash = if honest_hash {
            digest(&[&bytes])
        } else {
            [0; 32]
        };
        let path = RelPath::parse("ok").unwrap();
        raw.greet().offer(req);
        raw.say(
            &FileStart {
                req,
                item: 0,
                path,
                folder: false,
                size: 4,
                changed_ms: n as u64,
            }
            .into(),
        );
        raw.say(
            &FileData {
                req,
                item: 0,
                at,
                bytes: Bytes::new(bytes).unwrap(),
            }
            .into(),
        );
        raw.say(&FileEnd { req, item: 0, hash }.into());
        settle(&mut [&mut b]);
        assert_eq!(
            b.received.len(),
            kept,
            "bytes at {at}, {len} long, right fingerprint: {honest_hash}"
        );
    }
}

#[test]
fn a_key_press_does_not_wait_behind_a_big_file() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    a.send_file(&b.id(), Name::new("film.mp4").unwrap(), big());
    for _ in 0..4 {
        a.step();
        b.step();
    }
    a.step();
    // The files lane is full now. The key goes in after all of it and comes out first.
    assert_eq!(
        a.tell(&b.id(), &sample(Kind::FileData)),
        Err(SendError::Link(LinkError::Full))
    );
    let before = b.did.len();
    a.tell(&b.id(), &key(4, true)).unwrap();
    b.step();
    assert_eq!(b.did[before], Kind::Key);
}

#[test]
fn it_answers_every_request_of_part_1() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let path = |s| RelPath::parse(s).unwrap();
    let folder = b.shared.entry(1).or_default();
    folder.insert(path("Pictures/a.png"), vec![1; 200_000]);
    folder.insert(path("notes.txt"), b"hi".to_vec());
    a.tell(&b.id(), &clip(a.id())).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(b.clips.len(), 1);

    let ask = |a: &mut Pretend, b: &mut Pretend, m: Message| -> Vec<Message> {
        a.heard.clear();
        a.tell(&b.id(), &m).unwrap();
        settle(&mut [a, b]);
        a.heard.iter().map(|h| h.message().clone()).collect()
    };
    let req = a.fresh_id();
    let got = ask(
        &mut a,
        &mut b,
        FolderAsk {
            req,
            root: 1,
            path: path(""),
            skip: 0,
        }
        .into(),
    );
    let [Message::Folder(f)] = &got[..] else {
        panic!("no folder list")
    };
    let names: Vec<_> = f
        .entries
        .as_slice()
        .iter()
        .map(|e| (e.name.as_str(), e.folder, e.size))
        .collect();
    assert_eq!(names, [("Pictures", true, 0), ("notes.txt", false, 2)]);

    let req = a.fresh_id();
    let got = ask(
        &mut a,
        &mut b,
        FolderAsk {
            req,
            root: 1,
            path: path("Pictures"),
            skip: 0,
        }
        .into(),
    );
    let [Message::Folder(f)] = &got[..] else {
        panic!("no folder list")
    };
    let [e] = f.entries.as_slice() else {
        panic!("not one entry")
    };
    let (size, changed_ms) = (e.size, e.changed_ms);
    let seen = Seen { size, changed_ms };
    let req = a.fresh_id();
    let got = ask(
        &mut a,
        &mut b,
        ReadFile {
            req,
            root: 1,
            path: path("Pictures/a.png"),
            from: 1,
            seen: Some(seen),
        }
        .into(),
    );
    let size = |m: &Message| {
        if let Message::Piece(p) = m {
            p.bytes.as_slice().len()
        } else {
            0
        }
    };
    assert_eq!(
        got.iter().map(size).collect::<Vec<_>>(),
        [65536, 65536, 65536, 3391]
    );

    let req = a.fresh_id();
    let got = ask(
        &mut a,
        &mut b,
        ReadFile {
            req,
            root: 2,
            path: path("notes.txt"),
            from: 0,
            seen: None,
        }
        .into(),
    );
    assert!(
        matches!(&got[..], [Message::Failed(f)] if f.why == Fail::NotFound),
        "a folder that is not allowed"
    );

    for k in [
        Kind::RootsAsk,
        Kind::FreshAsk,
        Kind::ScreensAsk,
        Kind::FocusWatch,
        Kind::ClipWant,
        Kind::ClipFolder,
        Kind::SmallPicture,
    ] {
        let got = ask(&mut a, &mut b, sample(k));
        assert!(!got.is_empty(), "{k:?} got no answer");
        assert!(got.iter().all(|m| k.answers().contains(&m.kind())), "{k:?}");
        // The samples all use the same id, which must be free again.
        let req = samples::REQ;
        a.tell(&b.id(), &Cancel { req }.into()).unwrap();
        settle(&mut [&mut a, &mut b]);
    }
    assert!(ask(&mut a, &mut b, sample(Kind::HopIn)).is_empty());
    b.pointer_leaves(&a.id(), Edge::Left);
    settle(&mut [&mut a, &mut b]);
    assert!(matches!(&a.heard[..], [h] if h.message().kind() == Kind::HopOut));
}

#[test]
fn a_waiting_listener_wakes_when_something_comes() {
    let air = Air::new();
    let (x, y) = (air.join("x"), air.join("y"));
    let l = x.connect(&y.me()).unwrap();
    let there = y.accept(Duration::ZERO).unwrap().unwrap();
    let t = std::thread::spawn(move || there.recv(Duration::from_secs(20)));
    l.send(Lane::Talk, b"hi").unwrap();
    assert_eq!(t.join().unwrap(), Ok(Some((Lane::Talk, b"hi".to_vec()))));
}
