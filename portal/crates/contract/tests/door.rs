//! The door: who gets in, for what, and what one connection remembers.

use joyportal_contract::conn::{OPEN_MAX, RECENT_MAX, REFUSALS_MAX};
use joyportal_contract::door::{Peer, REMOVED_MAX, Refusal, Right, Rights};
use joyportal_contract::messages::*;
use joyportal_contract::names::Name;
use joyportal_contract::pairing::{SEEN_MAX, Word};
use joyportal_contract::wire::{Bytes, Id, Line, List};
use joyportal_contract::{Class, Conn, DeviceId, Door, Event, Kind, Lane, Message, samples};

const ME: DeviceId = DeviceId([1; 32]);
const THEM: DeviceId = DeviceId([2; 32]);

fn door(rights: Rights) -> Door {
    let mut d = Door::new(ME);
    d.restore(
        THEM,
        Peer {
            name: Line::tidy("them"),
            device: DeviceKind::Other,
            rights,
        },
    );
    d
}

/// Everything some bytes mean.
fn receive(c: &mut Conn, d: &Door, lane: Lane, mut bytes: &[u8]) -> Vec<Event> {
    std::iter::from_fn(|| c.next(d, lane, &mut bytes)).collect()
}
/// Their side, which sends whatever it is told to.
struct Them {
    conn: Conn,
    sent: [u64; 4],
}

impl Them {
    fn new() -> Them {
        Them {
            conn: Conn::new(THEM),
            sent: [0; 4],
        }
    }
    fn greeted(d: &Door) -> Them {
        let mut t = Them::new();
        t.say(
            d,
            &Conn::hello(DeviceKind::Other, Line::tidy("them")).into(),
        );
        t.say(
            d,
            &HelloBack {
                major: 1,
                minor: 0,
                you_may: Rights::MINE,
            }
            .into(),
        );
        assert!(t.conn.is_ready());
        t
    }
    fn say(&mut self, d: &Door, m: &Message) -> Vec<Event> {
        let lane = m.kind().lane();
        self.sent[lane as usize] += 1;
        receive(
            &mut self.conn,
            d,
            lane,
            &m.frame(self.sent[lane as usize]).unwrap(),
        )
    }
}

fn did(e: &[Event]) -> bool {
    e.iter().any(|e| matches!(e, Event::Do(_)))
}

fn why(e: &[Event]) -> Option<Refusal> {
    e.iter().find_map(|e| match e {
        Event::Refused { why, .. } | Event::Close(why) => Some(*why),
        _ => None,
    })
}

#[test]
fn a_stranger_gets_nothing_for_every_single_message() {
    let d = Door::new(ME);
    for m in samples::all() {
        let mut t = Them::new();
        let e = t.say(&d, &m);
        assert!(!did(&e), "{m:?} was allowed");
        assert!(
            matches!(e[..], [Event::Close(w)] if !w.is_told()),
            "{m:?}: a stranger is closed out, and not told why"
        );
        // And after a greeting it is no better.
        let mut t = Them::new();
        t.say(&d, &Conn::hello(DeviceKind::Other, Line::tidy("x")).into());
        assert!(!did(&t.say(&d, &m)), "{m:?} was allowed after a greeting");
    }
}

#[test]
fn while_pairing_is_open_a_stranger_still_gets_only_pairing() {
    for m in samples::all() {
        let mut d = Door::new(ME);
        let _ = d.desk.open(Word([5; 32]), 0);
        let e = Them::new().say(&d, &m);
        assert_eq!(did(&e), m.kind().class() == Class::Pairing, "{m:?}");
    }
}

#[test]
fn each_action_needs_exactly_its_own_right() {
    let mut actions = 0;
    for m in samples::said_by(THEM) {
        let rights = match m.kind().class() {
            Class::Does(right) => vec![right],
            Class::Either(a, b) => vec![a, b],
            _ => continue,
        };
        actions += 1;
        let others = rights
            .iter()
            .fold(Rights::MINE, |all, r| all.with(*r, false));
        let one = rights.iter().map(|r| (true, Rights::NONE.with(*r, true)));
        for (has, given) in one.chain([(false, others)]) {
            let d = door(given);
            let mut t = Them::greeted(&d);
            if matches!(m.kind(), Kind::FileStart | Kind::FileData | Kind::FileEnd) {
                let offer = FileOffer {
                    req: samples::REQ,
                    name: Name::new("a").unwrap(),
                    items: 1,
                    bytes: 1,
                };
                t.say(&d, &offer.into());
            }
            if matches!(m.kind(), Kind::PictureGot | Kind::KeyAsk | Kind::WatchWishes) {
                let watch = samples::all()
                    .into_iter()
                    .find(|q| q.kind() == Kind::WatchAsk)
                    .unwrap();
                t.say(&d, &watch);
            }
            if m.kind() == Kind::ClipHeld {
                t.say(&d, &clip(THEM));
            }
            let e = t.say(&d, &m);
            assert_eq!(did(&e), has, "{m:?} with its right {has}");
            if !has {
                assert_eq!(why(&e), Some(Refusal::NotAllowed), "{m:?}");
            }
        }
    }
    assert_eq!(
        actions, 64,
        "an action was added: is its right the right one?"
    );
}

#[test]
fn what_is_for_own_devices_alone_passes_only_between_them() {
    let mut kinds = 0;
    for m in samples::all() {
        if m.kind().class() != Class::Own {
            continue;
        }
        kinds += 1;
        // One right less than all is a guest, whichever right it is.
        let less = Right::ALL.iter().filter(|r| **r != Right::Think).map(|r| Rights::MINE.with(*r, false));
        for rights in less.chain([Rights::NONE, Rights::CAREFUL]) {
            let mut d = door(rights);
            let mut t = Them::greeted(&d);
            assert_eq!(why(&t.say(&d, &m)), Some(Refusal::NotAllowed), "{m:?} with {rights:?}");
            assert_eq!(t.conn.send(&d, &m).err(), Some(Refusal::NotAllowed), "{m:?} told to {rights:?}");
            // The very next one after the owner says "mine", and none after that is taken back.
            d.allow(&THEM, Rights::MINE);
            assert!(did(&t.say(&d, &m)) && t.conn.send(&d, &m).is_ok());
            d.allow(&THEM, rights);
            assert!(!did(&t.say(&d, &m)) && t.conn.send(&d, &m).is_err());
        }
    }
    // The folder service's two, the two of who keeps what, the lock screen's two, the three of the file
    // explorer, and four about who is his own.
    assert_eq!(kinds, 14);
}

#[test]
fn a_new_device_may_only_send_files() {
    let on: Vec<Right> = Right::ALL
        .iter()
        .copied()
        .filter(|r| Rights::CAREFUL.has(*r))
        .collect();
    assert_eq!(on, [Right::SendFiles]);
    // Asking the AI is apart: neither a new device nor an own one has it.
    assert!(Right::ALL.iter().all(|r| Rights::MINE.has(*r) == (*r != Right::Think)));
}

#[test]
fn a_removed_device_gets_nothing_on_a_connection_that_is_open() {
    for m in samples::all() {
        let mut d = door(Rights::MINE);
        let mut t = Them::greeted(&d);
        assert!(did(&t.say(&d, &Ping { token: 1 }.into())));
        d.remove(&THEM);
        let e = t.say(&d, &m);
        assert!(
            !did(&e) && matches!(e[..], [Event::Close(_)]),
            "{m:?} was allowed after removal"
        );
        assert!(t.say(&d, &m).is_empty(), "a closed connection stays closed");
        assert!(
            t.conn.send(&d, &Ping { token: 1 }.into()).is_err(),
            "and nothing is told to it either"
        );
    }
}

#[test]
fn nothing_before_the_greeting() {
    let d = door(Rights::MINE);
    for m in samples::all() {
        if matches!(m.kind().class(), Class::Greeting | Class::Pairing) {
            continue;
        }
        assert_eq!(
            why(&Them::new().say(&d, &m)),
            Some(Refusal::GreetFirst),
            "{m:?}"
        );
    }
}

#[test]
fn an_answer_needs_a_question_that_is_still_open() {
    let d = door(Rights::MINE);
    let mut answers = 0;
    for m in samples::all()
        .iter()
        .filter(|m| m.kind().class() == Class::Answer)
    {
        let mut t = Them::greeted(&d);
        assert_eq!(
            why(&t.say(&d, m)),
            Some(Refusal::NotAsked),
            "{m:?} came unasked"
        );
        for q in samples::all()
            .iter()
            .filter(|q| !q.kind().answers().is_empty())
        {
            let mut t = Them::greeted(&d);
            t.conn.send(&d, q).unwrap();
            let fits = q.kind().answers().contains(&m.kind());
            assert_eq!(did(&t.say(&d, m)), fits, "{m:?} as the answer to {q:?}");
            answers += usize::from(fits);
            if fits && m.is_last() {
                assert!(
                    t.say(&d, m).is_empty(),
                    "a late second end is dropped without a word"
                );
            }
        }
    }
    assert_eq!(answers, 66);
}

#[test]
fn we_answer_only_what_was_asked_and_is_still_allowed() {
    let mut d = door(Rights::MINE);
    let mut t = Them::greeted(&d);
    let now = samples::all()
        .into_iter()
        .find(|m| m.kind() == Kind::FocusNow)
        .unwrap();
    assert_eq!(
        t.conn.send(&d, &now),
        Err(Refusal::NotAsked),
        "nobody asked"
    );
    t.say(&d, &FocusWatch { req: samples::REQ }.into());
    assert!(t.conn.send(&d, &now).is_ok());
    d.allow(&THEM, Rights::MINE.with(Right::Focus, false));
    assert_eq!(
        t.conn.send(&d, &now),
        Err(Refusal::NotAllowed),
        "the owner took the right back while it watched"
    );
    d.allow(&THEM, Rights::MINE);
    t.say(&d, &Cancel { req: samples::REQ }.into());
    assert_eq!(
        t.conn.send(&d, &now),
        Err(Refusal::NotAsked),
        "it stopped watching"
    );
}

#[test]
fn clips_are_not_offered_to_a_device_that_may_not_see_them() {
    let d = door(Rights::MINE.with(Right::ClipTake, false));
    let mut t = Them::greeted(&d);
    for m in samples::all() {
        if matches!(
            m.kind(),
            Kind::ClipOffer | Kind::ClipHeld | Kind::ClipForget
        ) {
            assert_eq!(t.conn.send(&d, &m), Err(Refusal::NotAllowed), "{m:?}");
        }
    }
}

#[test]
fn a_repeated_message_acts_once() {
    let d = door(Rights::MINE);
    let mut t = Them::greeted(&d);
    let key = Message::from(Key {
        usage: 4,
        down: true,
    });
    let f = key.frame(3).unwrap();
    assert!(did(&receive(&mut t.conn, &d, Lane::Input, &f)));
    assert_eq!(
        why(&receive(&mut t.conn, &d, Lane::Input, &f)),
        Some(Refusal::Repeated)
    );
    assert!(
        did(&receive(
            &mut t.conn,
            &d,
            Lane::Input,
            &key.frame(4).unwrap()
        )),
        "the next one is fine"
    );
    assert_eq!(
        why(&receive(
            &mut t.conn,
            &d,
            Lane::Input,
            &key.frame(6).unwrap()
        )),
        Some(Refusal::Hole)
    );
}

#[test]
fn any_cut_between_the_bytes_gives_the_same_result() {
    let d = door(Rights::MINE);
    let three = [
        Message::from(Ping { token: 1 }),
        LetGo {}.into(),
        Key {
            usage: 5,
            down: true,
        }
        .into(),
    ];
    let mut all = Vec::new();
    for (i, m) in three.iter().enumerate() {
        all.extend(m.frame(i as u64 + 3).unwrap());
    }
    let whole = receive(&mut Them::greeted(&d).conn, &d, Lane::Input, &all);
    assert_eq!(whole.len(), 3);
    for cut in 0..=all.len() {
        let mut t = Them::greeted(&d);
        let mut e = receive(&mut t.conn, &d, Lane::Input, &all[..cut]);
        e.extend(receive(&mut t.conn, &d, Lane::Input, &all[cut..]));
        assert_eq!(e, whole, "cut at {cut}");
    }
}

#[test]
fn endless_nonsense_ends_the_connection_but_a_few_mistakes_do_not() {
    let d = door(Rights::NONE);
    let mut t = Them::greeted(&d);
    let key = Message::from(Key {
        usage: 4,
        down: true,
    });
    for _ in 0..REFUSALS_MAX - 1 {
        assert_eq!(why(&t.say(&d, &key)), Some(Refusal::NotAllowed));
    }
    assert!(
        did(&t.say(&d, &Ping { token: 1 }.into())),
        "still listening"
    );
    t.say(&d, &key);
    let e = t.say(&d, &key);
    assert_eq!(e.last(), Some(&Event::Close(Refusal::TooMany)));
}

#[test]
fn open_requests_are_limited() {
    let d = door(Rights::MINE);
    let mut t = Them::greeted(&d);
    let ask = |n: u16| {
        Message::from(FocusWatch {
            req: Id(std::array::from_fn(|i| n.to_be_bytes()[i % 2])),
        })
    };
    for n in 0..256 {
        assert!(did(&t.say(&d, &ask(n))));
    }
    assert_eq!(why(&t.say(&d, &ask(256))), Some(Refusal::Busy));
}

/// A different id for each number.
fn id(n: u16) -> Id {
    Id(std::array::from_fn(|i| n.to_be_bytes()[i % 2]))
}

fn focus(n: u16) -> Message {
    FocusWatch { req: id(n) }.into()
}

fn about(e: &[Event]) -> Option<Id> {
    let [Event::Do(ok)] = e else { panic!("{e:?}") };
    ok.about()
}

#[test]
fn we_send_nothing_before_the_other_side_has_greeted_back() {
    let d = door(Rights::MINE);
    let mut t = Them::new();
    t.say(
        &d,
        &Conn::hello(DeviceKind::Other, Line::tidy("them")).into(),
    );
    for m in samples::all() {
        if !matches!(m.kind().class(), Class::Greeting | Class::Pairing) {
            assert_eq!(t.conn.send(&d, &m), Err(Refusal::GreetFirst), "{m:?}");
        }
    }
}

#[test]
fn another_major_version_in_the_answer_ends_it_too() {
    let d = door(Rights::MINE);
    let mut t = Them::new();
    let back = HelloBack {
        major: 2,
        minor: 0,
        you_may: Rights::MINE,
    };
    assert_eq!(why(&t.say(&d, &back.into())), Some(Refusal::Version));
}

#[test]
fn our_own_key_is_never_a_paired_device() {
    let mut d = Door::new(ME);
    d.restore(
        ME,
        Peer {
            name: Line::tidy("me"),
            device: DeviceKind::Other,
            rights: Rights::MINE,
        },
    );
    assert!(d.peers().next().is_none());
}

#[test]
fn our_own_open_requests_are_limited_and_each_id_is_used_once() {
    let d = door(Rights::MINE);
    let mut t = Them::greeted(&d);
    for n in 0..OPEN_MAX as u16 {
        assert!(t.conn.send(&d, &focus(n)).is_ok());
        assert_eq!(t.conn.send(&d, &focus(n)), Err(Refusal::InUse));
    }
    assert_eq!(t.conn.send(&d, &focus(999)), Err(Refusal::Busy));
}

#[test]
fn endless_unknown_kinds_end_the_connection_too() {
    let d = door(Rights::MINE);
    let mut t = Them::greeted(&d);
    let mut last = Vec::new();
    for n in 1..=u64::from(REFUSALS_MAX) {
        assert!(!last.contains(&Event::Close(Refusal::TooMany)), "too early");
        let mut f = vec![0x77, 0x77, 0, 0, 0, 0];
        f.extend(n.to_be_bytes());
        last = receive(&mut t.conn, &d, Lane::Talk, &f);
    }
    assert!(last.contains(&Event::Close(Refusal::TooMany)));
}

#[test]
fn only_the_last_requests_that_ended_are_remembered() {
    let d = door(Rights::MINE);
    let mut t = Them::greeted(&d);
    let failed = |n| {
        Message::from(Failed {
            req: id(n),
            why: Fail::Busy,
        })
    };
    let many = RECENT_MAX as u16 + 1;
    for n in 0..many {
        t.conn.send(&d, &focus(n)).unwrap();
        assert!(did(&t.say(&d, &failed(n))));
    }
    assert!(t.say(&d, &failed(many - 1)).is_empty(), "dropped quietly");
    assert_eq!(why(&t.say(&d, &failed(0))), Some(Refusal::NotAsked));
    assert!(t.say(&d, &failed(1)).is_empty(), "256, not one");

    // The same for requests of theirs that were cancelled before they came.
    for n in 0..many {
        t.say(&d, &Cancel { req: id(n) }.into());
    }
    let offer = |n| {
        Message::from(FileOffer {
            req: id(n),
            name: Name::new("a").unwrap(),
            items: 1,
            bytes: 1,
        })
    };
    assert_eq!(why(&t.say(&d, &offer(many - 1))), Some(Refusal::Cancelled));
    assert!(did(&t.say(&d, &offer(0))));
}

#[test]
fn a_refusal_says_which_request_has_ended() {
    let d = door(Rights::MINE);
    let mut t = Them::greeted(&d);
    let refused = |kind: Kind, number| {
        Message::from(Refused {
            kind: kind as u16,
            number,
            why: Refusal::NotAllowed,
        })
    };
    // Two questions: the second one is refused, the first goes on.
    t.conn.send(&d, &focus(1)).unwrap();
    t.conn.send(&d, &focus(2)).unwrap();
    let no = refused(Kind::FocusWatch, 2);
    assert_eq!(about(&t.say(&d, &no)), Some(id(2)));
    assert_eq!(about(&t.say(&d, &no)), None, "only once");
    let kind = Kind::FocusWatch as u16;
    let unknown = NotUnderstood { kind, number: 1 };
    assert_eq!(about(&t.say(&d, &unknown.into())), Some(id(1)));
    // Two transfers whose parts follow each other: the refused part names its own.
    for n in [3, 4] {
        let offer = FileOffer {
            req: id(n),
            name: Name::new("a").unwrap(),
            items: 1,
            bytes: 9,
        };
        t.conn.send(&d, &offer.into()).unwrap();
    }
    for (n, at) in [(3, 0), (3, 1), (4, 0), (3, 2)] {
        let part = FileData {
            req: id(n),
            item: 0,
            at,
            bytes: Bytes::new(*b"a").unwrap(),
        };
        t.conn.send(&d, &part.into()).unwrap();
    }
    assert_eq!(about(&t.say(&d, &refused(Kind::FileData, 5))), Some(id(4)));
    assert_eq!(about(&t.say(&d, &refused(Kind::FileData, 4))), Some(id(3)));
}

#[test]
fn an_open_request_cannot_be_opened_again_except_the_same_transfer() {
    let d = door(Rights::MINE.with(Right::Think, true));
    let asks: Vec<Message> = samples::all()
        .into_iter()
        .filter(|m| !m.kind().answers().is_empty())
        .collect();
    assert_eq!(asks.len(), 27);
    for first in &asks {
        for second in &asks {
            let mut t = Them::greeted(&d);
            assert!(did(&t.say(&d, first)));
            let e = t.say(&d, second);
            if (first.kind(), second.kind()) == (Kind::FileOffer, Kind::FileOffer) {
                assert!(did(&e));
            } else {
                assert_eq!(why(&e), Some(Refusal::InUse), "{first:?}, {second:?}");
            }
        }
    }
}

#[test]
fn when_a_right_goes_its_open_requests_can_still_be_ended() {
    let mut d = door(Rights::MINE);
    let mut t = Them::greeted(&d);
    t.say(&d, &focus(1));
    t.say(&d, &RootsAsk { req: id(2) }.into());
    assert!(t.conn.no_longer_allowed(&d).is_empty());
    d.allow(&THEM, Rights::MINE.with(Right::Focus, false));
    assert_eq!(t.conn.no_longer_allowed(&d), [id(1)]);
    let (req, why) = (id(1), Fail::NotAllowed);
    assert!(t.conn.send(&d, &Failed { req, why }.into()).is_ok());
    assert!(t.conn.no_longer_allowed(&d).is_empty());
}

#[test]
fn not_paired_is_never_said_to_a_paired_device() {
    let mut d = door(Rights::MINE);
    let mut t = Them::greeted(&d);
    assert!(t.conn.send(&d, &NotPaired {}.into()).is_err());
    assert!(t.conn.last_word(&mut d, 0).is_none());
    assert!(t.conn.is_ready());
}

#[test]
fn a_log_never_holds_a_whole_key() {
    let key = DeviceId(std::array::from_fn(|i| i as u8));
    assert_eq!(format!("{key:?}"), "device 00010203");
}

/// A clip as this device offers it.
fn clip(origin: DeviceId) -> Message {
    let mut all = samples::said_by(origin).into_iter();
    all.find(|m| m.kind() == Kind::ClipOffer).unwrap()
}

#[test]
fn a_clip_is_offered_only_by_its_origin_and_only_the_origin_names_the_holders() {
    let d = door(Rights::MINE);
    let mut t = Them::greeted(&d);
    let held = Message::from(ClipHeld {
        clip: samples::REQ,
        held_by: List::new(vec![THEM]).unwrap(),
    });
    let third = DeviceId([3; 32]);
    for m in [clip(third), clip(ME), held.clone()] {
        assert_eq!(why(&t.say(&d, &m)), Some(Refusal::NotAllowed), "{m:?}");
    }
    assert!(did(&t.say(&d, &clip(THEM))));
    assert!(did(&t.say(&d, &held)));
    // The same on the way out.
    assert!(t.conn.send(&d, &clip(THEM)).is_err());
    assert!(t.conn.send(&d, &clip(ME)).is_ok());
}

#[test]
fn a_closed_connection_is_not_ready() {
    let d = door(Rights::MINE);
    let mut t = Them::greeted(&d);
    let e = receive(&mut t.conn, &d, Lane::Files, &[0, 3, 0, 0, 0, 8]);
    assert!(e.is_empty() && t.conn.is_ready());
    let ping = Message::from(Ping { token: 1 }).frame(1).unwrap();
    let e = receive(&mut t.conn, &d, Lane::Talk, &ping);
    assert!(matches!(e[..], [Event::Close(Refusal::WrongLane)]), "{e:?}");
    assert!(!t.conn.is_ready());
}

#[test]
fn removed_devices_are_remembered_up_to_a_number_and_strangers_cannot_push_them_out() {
    let mut d = Door::new(ME);
    let id = |n: usize| DeviceId([n as u8 + 10; 32]);
    let peer = || Peer {
        name: Line::tidy("x"),
        device: DeviceKind::Other,
        rights: Rights::MINE,
    };
    for n in 0..=REMOVED_MAX {
        d.restore(id(n), peer());
        d.remove(&id(n));
    }
    assert_eq!(d.removed().count(), REMOVED_MAX);
    assert!(!d.known_before(&id(0)) && d.known_before(&id(1)));
    // Devices at the desk have a short list of their own.
    let me = joyportal_contract::pairing::Card {
        device: DeviceKind::Other,
        name: Line::tidy("me"),
    };
    let caller = |n: usize| DeviceId([n as u8 + 100; 32]);
    for n in 0..=SEEN_MAX {
        let _ = d.desk.ask(caller(n), &me, Word([1; 32]), 0);
    }
    assert!(!d.known_before(&caller(0)) && d.known_before(&caller(1)));
    assert!(d.known_before(&id(1)));
    // After a restart.
    let mut again = Door::new(ME);
    d.removed().for_each(|r| again.remember_removed(*r));
    assert!(again.known_before(&id(1)));
}

#[test]
fn a_1_0_device_is_never_sent_what_1_1_added() {
    let d = door(Rights::MINE);
    let mut t = Them::new();
    let mut hello = Conn::hello(DeviceKind::Other, Line::tidy("old"));
    hello.minor = 0;
    t.say(&d, &hello.into());
    let back = HelloBack {
        major: 1,
        minor: 0,
        you_may: Rights::MINE,
    };
    t.say(&d, &back.into());
    t.say(&d, &FocusWatch { req: samples::REQ }.into());
    let of = |kind| {
        samples::all()
            .into_iter()
            .find(|m| m.kind() == kind)
            .unwrap()
    };
    assert!(t.conn.send(&d, &of(Kind::FocusNow)).is_ok());
    assert_eq!(t.conn.send(&d, &of(Kind::FieldNow)), Err(Refusal::Version));
}
