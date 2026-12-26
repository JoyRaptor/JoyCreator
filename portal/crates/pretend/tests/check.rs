//! Written by the independent checker, not by the author. See `crates/contract/tests/check.rs`.

use joyportal_contract::door::{Right, Rights};
use joyportal_contract::messages::*;
use joyportal_contract::names::{Name, RelPath};
use joyportal_contract::pen::{Point, TOUCHING};
use joyportal_contract::wire::{Bytes, Id, List};
use joyportal_contract::{DeviceId, Kind, Message, digest};
use joyportal_link::lock;
use joyportal_pretend::{Air, Pretend, Raw, settle};
use std::sync::Arc;

const X: Id = Id([0x55; 16]);

fn pair(air: &Arc<Air>) -> (Pretend, Pretend) {
    let (mut a, mut b) = (Pretend::new(air, "laptop"), Pretend::new(air, "phone"));
    a.trust(&b.id(), Rights::MINE);
    b.trust(&a.id(), Rights::MINE);
    a.connect(&b.id()).unwrap();
    settle(&mut [&mut a, &mut b]);
    (a, b)
}

fn key(down: bool) -> Message {
    Key { usage: 4, down }.into()
}

#[test]
fn taking_the_right_away_lets_go_of_what_is_held() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    a.tell(&b.id(), &key(true)).unwrap();
    settle(&mut [&mut a, &mut b]);
    lock(&b.door).allow(&a.id(), Rights::MINE.with(Right::Control, false));
    // The honest phone lets go. The door refuses that too.
    a.tell(&b.id(), &key(false)).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert!(b.held.is_empty(), "still down: {:?}", b.held);
}

#[test]
fn removing_a_silent_device_lets_go_at_once() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    a.tell(&b.id(), &key(true)).unwrap();
    settle(&mut [&mut a, &mut b]);
    lock(&b.door).remove(&a.id());
    settle(&mut [&mut a, &mut b]);
    assert!(b.held.is_empty(), "still down: {:?}", b.held);
}

#[test]
fn a_phone_that_goes_silent_without_a_word_lets_go_after_three_seconds() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    a.tell(&b.id(), &key(true)).unwrap();
    settle(&mut [&mut a, &mut b]);
    // The phone leaves the Wi-Fi: no goodbye, the connection does not know yet.
    b.now_ms += 60_000;
    settle(&mut [&mut b]);
    assert!(b.held.is_empty(), "still down after a minute");
}

/// A sender with every byte chosen, paired with `b`.
fn sender(air: &Arc<Air>, b: &mut Pretend) -> (Raw, DeviceId) {
    let n = air.join("sender");
    use joyportal_link::Network;
    b.trust(&n.me(), Rights::MINE);
    let mut raw = Raw::connect(&n, &b.id()).unwrap();
    raw.greet();
    (raw, n.me())
}

fn start(item: u32, path: &str, folder: bool, size: u64) -> Message {
    FileStart {
        req: X,
        item,
        path: RelPath::parse(path).unwrap(),
        folder,
        size,
        changed_ms: 1,
    }
    .into()
}
fn data(item: u32, b: &[u8]) -> Message {
    FileData {
        req: X,
        item,
        at: 0,
        bytes: Bytes::new(b).unwrap(),
    }
    .into()
}
fn end(item: u32, b: &[u8]) -> Message {
    FileEnd {
        req: X,
        item,
        hash: digest(&[b]),
    }
    .into()
}
fn offer(items: u32) -> Message {
    FileOffer {
        req: X,
        name: Name::new("Trip").unwrap(),
        items,
        bytes: 2,
    }
    .into()
}

#[test]
fn a_folder_can_be_received() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let (mut raw, _) = sender(&air, &mut b);
    raw.say(&offer(2)).say(&start(0, "Trip", true, 0));
    raw.say(&start(1, "Trip/a", false, 1))
        .say(&data(1, b"a"))
        .say(&end(1, b"a"));
    settle(&mut [&mut b]);
    assert_eq!(b.received.len(), 1);
    // Done only shows on the wire: offer again and see whether it is known as finished.
    let before = b.did.len();
    raw.say(&offer(2));
    settle(&mut [&mut b]);
    assert_eq!(b.did[before..], [Kind::FileOffer]);
    let mut told = Vec::new();
    use joyportal_link::Link;
    while let Ok(Some((_, bytes))) = raw.link.recv(std::time::Duration::ZERO) {
        told.extend(bytes);
    }
    let done = [&(Kind::FileDone as u16).to_be_bytes()[..], &[0, 0, 0, 16]].concat();
    assert!(told.windows(6).any(|w| w == done), "never FileDone");
}

#[test]
fn a_sender_may_be_ahead_with_file_start() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let (mut raw, _) = sender(&air, &mut b);
    raw.say(&offer(2))
        .say(&start(0, "Trip/a", false, 1))
        .say(&start(1, "Trip/b", false, 1));
    raw.say(&data(0, b"a")).say(&end(0, b"a"));
    raw.say(&data(1, b"b")).say(&end(1, b"b"));
    settle(&mut [&mut b]);
    assert_eq!(b.received.len(), 2);
}

#[test]
fn reading_on_after_a_cut_notices_that_the_file_changed() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let path = RelPath::parse("notes").unwrap();
    // The bytes that came, and the file as it was then. Nothing when the answer was "changed".
    let read = |a: &mut Pretend, b: &mut Pretend, from: u64, seen: Option<Seen>| {
        a.heard.clear();
        let (req, path) = (a.fresh_id(), RelPath::parse("notes").unwrap());
        let m = ReadFile {
            req,
            root: 1,
            path,
            from,
            seen,
        };
        a.tell(&b.id(), &m.into()).unwrap();
        settle(&mut [a, b]);
        match a.heard[0].message() {
            Message::Piece(p) => {
                let (size, changed_ms) = (p.size, p.changed_ms);
                Some((p.bytes.as_slice().to_vec(), Seen { size, changed_ms }))
            }
            Message::Failed(f) if f.why == Fail::Changed => None,
            m => panic!("{m:?}"),
        }
    };
    let old = vec![b'o'; 1000];
    let files = b.shared.entry(1).or_default();
    files.insert(path.clone(), old.clone());
    // The first half arrived before the cut.
    let (got, seen) = read(&mut a, &mut b, 0, None).unwrap();
    assert!(got == old);
    // Unchanged: the second half fits on.
    let (rest, _) = read(&mut a, &mut b, 500, Some(seen.clone())).unwrap();
    assert!(rest == old[500..]);
    let new = vec![b'n'; 1000];
    b.shared.entry(1).or_default().insert(path, new.clone());
    assert!(
        read(&mut a, &mut b, 500, Some(seen)).is_none(),
        "half old, half new"
    );
    assert!(read(&mut a, &mut b, 0, None).unwrap().0 == new);
}
#[test]
fn the_end_of_an_old_stream_does_not_lift_the_pen() {
    let air = Air::new();
    let (mut a, mut b) = pair(&air);
    let touch = Point {
        flags: TOUCHING,
        ..Point::default()
    };
    let pen = Pen {
        stream: 2,
        first: 0,
        screen: 0,
        points: List::new(vec![touch]).unwrap(),
    };
    a.tell(&b.id(), &pen.into()).unwrap();
    let gone = PenGone {
        stream: 1,
        points: 9,
    };
    a.tell(&b.id(), &gone.into()).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(b.held.len(), 1);
}

#[test]
fn the_same_size_and_time_but_other_content_is_caught_at_the_end() {
    let air = Air::new();
    let mut b = Pretend::new(&air, "phone");
    let (mut raw, _) = sender(&air, &mut b);
    raw.say(&offer(1)).say(&start(0, "Trip", false, 2));
    raw.say(&data(0, b"o"));
    settle(&mut [&mut b]);
    // Same size, same time, other content: the receiver goes on from byte 1 and must notice.
    raw.say(&offer(1)).say(&start(0, "Trip", false, 2));
    let rest = FileData {
        req: X,
        item: 0,
        at: 1,
        bytes: Bytes::new(*b"n").unwrap(),
    };
    raw.say(&rest.into()).say(&end(0, b"nn"));
    settle(&mut [&mut b]);
    assert!(b.received.is_empty(), "a mixture was kept");
}

#[test]
fn a_lost_connection_ends_the_pairing() {
    let air = Air::new();
    let (mut a, mut b) = (Pretend::new(&air, "laptop"), Pretend::new(&air, "phone"));
    let (ia, ib) = (a.id(), b.id());
    b.open_pairing(2);
    a.connect(&ib).unwrap();
    a.ask_to_pair(&ib, 1);
    settle(&mut [&mut a, &mut b]);
    a.answer_pairing(&ib, Some(Rights::CAREFUL));
    settle(&mut [&mut a, &mut b]);
    a.node.sleep();
    settle(&mut [&mut a, &mut b]);
    assert_eq!(b.ended.len(), 1, "b knows that a is gone");
    b.answer_pairing(&ia, Some(Rights::CAREFUL));
    assert!(
        lock(&b.door).peer(&ia).is_none(),
        "stored a device that left"
    );
    assert!(lock(&a.door).peer(&ib).is_none());
}
