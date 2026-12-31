//! The rules on a made-up desktop. Nothing here is Windows, nothing is pressed for real.
//!
//! The sealed way in these tests is a toy that stands in for the real handshake: a shared secret and a
//! counter. It is only good enough to show what the guard does when a message is wrong.

use joyportal_contract::wire::DeviceId;
use joyportal_lockscreen::guard::{
    Channel, Desktop, Event, Guard, Handshake, IDLE_MS, Log, PACE, QUIET_MS, Refused, Showing,
};
use joyportal_lockscreen::press::{Ask, Press};
use joyportal_lockscreen::ticked::{Device, Ticked};
use std::cell::{Cell, RefCell};
use std::rc::Rc;

const PHONE: DeviceId = DeviceId([7; 32]);
const TABLET: DeviceId = DeviceId([8; 32]);
const STRANGER: DeviceId = DeviceId([9; 32]);

#[derive(Clone)]
struct Made {
    showing: Rc<Cell<Showing>>,
    pressed: Rc<RefCell<Vec<Press>>>,
    sign: Rc<RefCell<Option<String>>>,
    takes: Rc<Cell<bool>>,
}

impl Desktop for Made {
    fn showing(&self) -> Showing {
        self.showing.get()
    }
    fn press(&self, press: &Press) -> bool {
        if self.takes.get() {
            self.pressed.borrow_mut().push(*press);
        }
        self.takes.get()
    }
    fn sign(&self, device: Option<&str>) -> bool {
        *self.sign.borrow_mut() = device.map(str::to_owned);
        true
    }
}

/// The toy: what a device seals is its secret, a counter and the message. Wrong secret, a counter that
/// is not the next one, or anything cut short does not open.
struct Toy {
    secret: [u8; 32],
    next: u64,
}

fn seal(secret: &[u8; 32], counter: u64, plain: &[u8]) -> Vec<u8> {
    [&secret[..], &counter.to_be_bytes(), plain].concat()
}

impl Channel for Toy {
    fn open(&mut self, sealed: &[u8]) -> Option<Vec<u8>> {
        let rest = sealed.strip_prefix(&self.secret[..])?;
        let (counter, plain) = rest.split_first_chunk::<8>()?;
        if u64::from_be_bytes(*counter) != self.next {
            return None;
        }
        self.next += 1;
        Some(plain.to_vec())
    }
    fn seal(&mut self, plain: &[u8]) -> Option<Vec<u8>> {
        Some(plain.to_vec())
    }
}

/// The toy handshake: the first message must be the device's key backwards.
struct ToyShake;

fn first(device: &DeviceId) -> Vec<u8> {
    device.0.iter().rev().copied().collect()
}

impl Handshake for ToyShake {
    fn fresh(&self) -> Option<[u8; 32]> {
        Some([42; 32])
    }
    fn answer(
        &self,
        device: &DeviceId,
        _: &[u8; 32],
        message: &[u8],
    ) -> Option<(Vec<u8>, Box<dyn Channel>)> {
        (message == first(device)).then(|| {
            let channel: Box<dyn Channel> = Box::new(Toy {
                secret: device.0,
                next: 0,
            });
            (b"welcome".to_vec(), channel)
        })
    }
}

#[derive(Clone, Default)]
struct Notes(Rc<RefCell<Vec<Event>>>);

impl Log for Notes {
    fn note(&self, event: Event) {
        self.0.borrow_mut().push(event);
    }
}

fn guard() -> (Guard<Made>, Made, Notes) {
    let made = Made {
        showing: Rc::new(Cell::new(Showing::Lock)),
        pressed: Rc::default(),
        sign: Rc::default(),
        takes: Rc::new(Cell::new(true)),
    };
    let mut ticked = Ticked::default();
    for (key, name) in [(PHONE, "The phone"), (TABLET, "The tablet")] {
        assert!(ticked.tick(Device {
            key,
            name: name.into()
        }));
    }
    let notes = Notes::default();
    let guard = Guard::new(
        made.clone(),
        ticked,
        Box::new(ToyShake),
        Box::new(notes.clone()),
    );
    (guard, made, notes)
}

/// Asks for a number first, as every honest device does; the toy handshake does not look at it.
fn begin(
    guard: &mut Guard<Made>,
    device: &DeviceId,
    first: &[u8],
    now: u64,
) -> Result<Vec<u8>, Refused> {
    guard.knock(now).unwrap();
    guard.begin(device, first, now)
}

fn key(code: u16) -> Vec<u8> {
    Ask::Press(Press::Key { code, down: true }).to_bytes()
}

#[test]
fn a_ticked_device_types_at_the_lock_screen_and_the_computer_shows_it() {
    let (mut guard, made, _) = guard();
    assert_eq!(
        begin(&mut guard, &PHONE, &first(&PHONE), 0).unwrap(),
        b"welcome"
    );
    assert_eq!(made.sign.borrow().as_deref(), Some("The phone"));
    assert_eq!(guard.sitting(), Some(PHONE));

    for (n, code) in [0x31u16, 0x32, 0x33, 0x34].into_iter().enumerate() {
        guard
            .take(&seal(&PHONE.0, n as u64, &key(code)), 10 * n as u64)
            .unwrap();
    }
    let text = Ask::Press(Press::Text('é')).to_bytes();
    guard.take(&seal(&PHONE.0, 4, &text), 50).unwrap();
    assert_eq!(made.pressed.borrow().len(), 5);
    assert_eq!(made.pressed.borrow()[4], Press::Text('é'));

    // The device says it is done: the sign goes, and nothing more is taken.
    guard
        .take(&seal(&PHONE.0, 5, &Ask::End.to_bytes()), 60)
        .unwrap();
    assert_eq!(*made.sign.borrow(), None);
    assert_eq!(
        guard.take(&seal(&PHONE.0, 6, &key(0x35)), 70),
        Err(Refused::Nobody)
    );
    assert_eq!(made.pressed.borrow().len(), 5);
}

#[test]
fn nobody_gets_in_who_is_not_ticked_or_does_not_hold_the_key() {
    let (mut guard, made, _) = guard();
    // Not on the list, though its handshake would fit its own key.
    assert_eq!(
        begin(&mut guard, &STRANGER, &first(&STRANGER), 0),
        Err(Refused::NotTicked)
    );
    // Names a ticked device but cannot do that device's handshake.
    assert_eq!(
        begin(&mut guard, &PHONE, &first(&STRANGER), 0),
        Err(Refused::Handshake)
    );
    assert_eq!(begin(&mut guard, &PHONE, b"", 0), Err(Refused::Handshake));
    // Presses without a sitting.
    assert_eq!(
        guard.take(&seal(&PHONE.0, 0, &key(0x31)), 0),
        Err(Refused::Nobody)
    );
    assert_eq!(guard.sitting(), None);
    assert_eq!(*made.sign.borrow(), None);
    assert!(made.pressed.borrow().is_empty());
}

#[test]
fn a_message_that_was_changed_replayed_or_made_up_ends_the_sitting() {
    let wrong: [Vec<u8>; 5] = [
        // Came twice.
        seal(&PHONE.0, 0, &key(0x31)),
        // Skips ahead.
        seal(&PHONE.0, 5, &key(0x31)),
        // Sealed by someone who is not the phone.
        seal(&STRANGER.0, 1, &key(0x31)),
        // Cut short.
        PHONE.0[..20].to_vec(),
        // Properly sealed, but none of the few messages that exist.
        seal(&PHONE.0, 1, b"run this"),
    ];
    for bad in wrong {
        let (mut guard, made, _) = guard();
        begin(&mut guard, &PHONE, &first(&PHONE), 0).unwrap();
        guard.take(&seal(&PHONE.0, 0, &key(0x31)), 1).unwrap();
        let why = guard.take(&bad, 2).unwrap_err();
        assert!(matches!(why, Refused::Sealed | Refused::Unknown), "{why:?}");
        assert_eq!(guard.sitting(), None, "the sitting went on after {why:?}");
        assert_eq!(*made.sign.borrow(), None);
        // Not even a right message is taken after that.
        assert_eq!(
            guard.take(&seal(&PHONE.0, 1, &key(0x32)), 3),
            Err(Refused::Nobody)
        );
        assert_eq!(made.pressed.borrow().len(), 1);
    }
}

#[test]
fn only_while_locked_and_never_at_a_permission_box() {
    for (showing, why) in [
        (Showing::Person, Refused::NotLocked),
        (Showing::Unknown, Refused::NotLocked),
        (Showing::PermissionBox, Refused::PermissionBox),
    ] {
        // Not to begin with.
        let (mut guard, made, _) = guard();
        made.showing.set(showing);
        assert_eq!(begin(&mut guard, &PHONE, &first(&PHONE), 0), Err(why));
        assert_eq!(*made.sign.borrow(), None);

        // And when it changes under a sitting, the very next press is not done and the sitting is over.
        made.showing.set(Showing::Lock);
        begin(&mut guard, &PHONE, &first(&PHONE), 0).unwrap();
        guard.take(&seal(&PHONE.0, 0, &key(0x31)), 1).unwrap();
        made.showing.set(showing);
        assert_eq!(
            guard.take(&seal(&PHONE.0, 1, &key(0x0d)), 2),
            Err(Refused::Nobody)
        );
        assert_eq!(made.pressed.borrow().len(), 1, "{showing:?}");
        assert_eq!(*made.sign.borrow(), None);
        // Locked again: the old sitting does not come back to life.
        made.showing.set(Showing::Lock);
        assert_eq!(
            guard.take(&seal(&PHONE.0, 1, &key(0x0d)), 3),
            Err(Refused::Nobody)
        );
    }
    // Windows saying so is enough, without any press arriving.
    let (mut guard, made, _) = guard();
    begin(&mut guard, &PHONE, &first(&PHONE), 0).unwrap();
    made.showing.set(Showing::Person);
    guard.look(1);
    assert_eq!(guard.sitting(), None);
    assert_eq!(*made.sign.borrow(), None);
}

#[test]
fn one_device_at_a_time_and_it_ends_when_nothing_comes() {
    let (mut guard, made, _) = guard();
    begin(&mut guard, &PHONE, &first(&PHONE), 0).unwrap();
    assert_eq!(
        begin(&mut guard, &TABLET, &first(&TABLET), 1),
        Err(Refused::Busy)
    );
    assert_eq!(made.sign.borrow().as_deref(), Some("The phone"));
    // The same device may come again after a break; its old counter is gone with the old way.
    begin(&mut guard, &PHONE, &first(&PHONE), 2).unwrap();
    guard.take(&seal(&PHONE.0, 0, &key(0x31)), 3).unwrap();

    // It says it is there every second but presses nothing: over after the idle time, not before.
    let here = Ask::Here.to_bytes();
    let mut n = 1u64;
    let mut at = 3;
    while at + 1000 < 3 + IDLE_MS {
        at += 1000;
        guard.take(&seal(&PHONE.0, n, &here), at).unwrap();
        n += 1;
    }
    assert_eq!(guard.sitting(), Some(PHONE));
    assert_eq!(
        guard.take(&seal(&PHONE.0, n, &key(0x32)), 3 + IDLE_MS),
        Err(Refused::Nobody)
    );
    assert_eq!(*made.sign.borrow(), None);
    // And then the tablet may.
    begin(&mut guard, &TABLET, &first(&TABLET), 4 + IDLE_MS).unwrap();
    assert_eq!(made.sign.borrow().as_deref(), Some("The tablet"));
}

#[test]
fn it_is_over_within_seconds_when_the_phone_or_portal_is_gone() {
    // The phone falls silent: nothing heard for a few seconds, and the sign is off the screen.
    let (mut guard, made, _) = guard();
    begin(&mut guard, &PHONE, &first(&PHONE), 0).unwrap();
    guard.take(&seal(&PHONE.0, 0, &key(0x31)), 1000).unwrap();
    guard.look(1000 + QUIET_MS - 1);
    assert_eq!(guard.sitting(), Some(PHONE));
    guard.look(1000 + QUIET_MS);
    assert_eq!(guard.sitting(), None);
    assert_eq!(*made.sign.borrow(), None);
    const { assert!(QUIET_MS <= 5_000) };
    // Noise that is not the phone's does not count as a sign of life: it ends the sitting at once.
    begin(&mut guard, &PHONE, &first(&PHONE), 20_000).unwrap();
    assert_eq!(
        guard.take(b"still here, honest", 21_000),
        Err(Refused::Sealed)
    );
    assert_eq!(guard.sitting(), None);

    // Portal hangs up: over at once, without waiting for anything.
    begin(&mut guard, &PHONE, &first(&PHONE), 30_000).unwrap();
    assert_eq!(made.sign.borrow().as_deref(), Some("The phone"));
    guard.gone();
    assert_eq!(guard.sitting(), None);
    assert_eq!(*made.sign.borrow(), None);
    guard.gone();
}

#[test]
fn the_picture_is_held_back_wherever_presses_are() {
    let (mut guard, made, _) = guard();
    // Nobody is sitting: no picture, and nothing can be sealed for anyone.
    assert!(!guard.may_show(0));
    assert_eq!(guard.seal(b"a piece of the picture", 0), None);

    begin(&mut guard, &PHONE, &first(&PHONE), 0).unwrap();
    assert!(guard.may_show(1));
    assert!(guard.seal(b"a piece of the picture", 1).is_some());

    for showing in [Showing::PermissionBox, Showing::Person, Showing::Unknown] {
        made.showing.set(Showing::Lock);
        begin(&mut guard, &PHONE, &first(&PHONE), 10).unwrap();
        made.showing.set(showing);
        // Asked or not asked: nothing is sealed for the device, and the sitting is over.
        assert_eq!(
            guard.seal(b"a piece of the picture", 11),
            None,
            "{showing:?}"
        );
        assert!(!guard.may_show(11), "{showing:?}");
        assert_eq!(*made.sign.borrow(), None);
        // The lock screen coming back does not bring the picture back by itself.
        made.showing.set(Showing::Lock);
        assert!(!guard.may_show(12));
    }
    // Silence stops the picture as it stops the presses.
    begin(&mut guard, &PHONE, &first(&PHONE), 100).unwrap();
    assert!(guard.may_show(100 + QUIET_MS - 1));
    assert!(!guard.may_show(100 + QUIET_MS));
}

#[test]
fn nobody_sits_down_when_the_computer_cannot_show_it() {
    struct NoSign(Made);
    impl Desktop for NoSign {
        fn showing(&self) -> Showing {
            self.0.showing()
        }
        fn press(&self, press: &Press) -> bool {
            self.0.press(press)
        }
        fn sign(&self, device: Option<&str>) -> bool {
            device.is_none()
        }
    }
    let (_, made, _) = guard();
    let mut ticked = Ticked::default();
    assert!(ticked.tick(Device {
        key: PHONE,
        name: "The phone".into()
    }));
    let mut guard = Guard::new(
        NoSign(made.clone()),
        ticked,
        Box::new(ToyShake),
        Box::new(Notes::default()),
    );
    guard.knock(0).unwrap();
    assert_eq!(guard.begin(&PHONE, &first(&PHONE), 0), Err(Refused::NoSign));
    assert_eq!(guard.sitting(), None);
    assert_eq!(
        guard.take(&seal(&PHONE.0, 0, &key(0x31)), 1),
        Err(Refused::Nobody)
    );
    assert!(made.pressed.borrow().is_empty());
}

#[test]
fn a_device_taken_off_the_list_is_sent_away_at_once() {
    let (mut guard, made, _) = guard();
    begin(&mut guard, &PHONE, &first(&PHONE), 0).unwrap();
    // The list read again with the device still on it: nothing changes.
    let mut still = Ticked::default();
    assert!(still.tick(Device {
        key: PHONE,
        name: "The phone".into()
    }));
    guard.relist(still);
    assert_eq!(guard.sitting(), Some(PHONE));
    assert!(made.sign.borrow().is_some());
    // Unticked while it sits: away, sign off, and it does not get back in.
    guard.relist(Ticked::default());
    assert_eq!(guard.sitting(), None);
    assert_eq!(*made.sign.borrow(), None);
    assert_eq!(
        guard.take(&seal(&PHONE.0, 0, &key(0x31)), 1),
        Err(Refused::Nobody)
    );
    assert_eq!(
        begin(&mut guard, &PHONE, &first(&PHONE), 2).unwrap_err(),
        Refused::NotTicked
    );
    assert!(made.pressed.borrow().is_empty());
}

#[test]
fn presses_come_at_a_human_pace() {
    let (mut guard, made, _) = guard();
    begin(&mut guard, &PHONE, &first(&PHONE), 0).unwrap();
    let mut n = 0u64;
    let mut send = |guard: &mut Guard<Made>, at: u64| {
        let sent = guard.take(&seal(&PHONE.0, n, &key(0x41)), at);
        n += 1;
        sent
    };
    // One burst is let through, the rest of a flood at the same moment is dropped, one by one.
    let flood: Vec<_> = (0..PACE * 3).map(|_| send(&mut guard, 0)).collect();
    assert_eq!(flood.iter().filter(|r| r.is_ok()).count() as u64, PACE);
    assert!(
        flood[PACE as usize..]
            .iter()
            .all(|r| *r == Err(Refused::TooFast))
    );
    // The sitting goes on, and a second later a second's worth is allowed again.
    assert_eq!(guard.sitting(), Some(PHONE));
    let later: Vec<_> = (0..PACE * 2).map(|_| send(&mut guard, 1000)).collect();
    assert_eq!(later.iter().filter(|r| r.is_ok()).count() as u64, PACE);
    assert_eq!(made.pressed.borrow().len() as u64, PACE * 2);

    // Windows not taking a press is said, and nothing is counted as pressed.
    made.takes.set(false);
    assert_eq!(send(&mut guard, 5000), Err(Refused::NotTaken));
}

#[test]
fn nothing_that_was_typed_can_be_read_in_what_is_written_down() {
    let (mut guard, _, notes) = guard();
    begin(&mut guard, &PHONE, &first(&PHONE), 0).unwrap();
    // A PIN of rare keys and characters, and a place on the screen, each with a number that would stand out.
    let typed = [
        Ask::Press(Press::Key {
            code: 0x7b6d,
            down: true,
        }),
        Ask::Press(Press::Text('\u{2603}')),
        Ask::Press(Press::Point { x: 31337, y: 27182 }),
        Ask::Press(Press::Wheel(-12345)),
        Ask::Press(Press::Button { down: true }),
    ];
    for (n, ask) in typed.iter().enumerate() {
        guard
            .take(&seal(&PHONE.0, n as u64, &ask.to_bytes()), n as u64)
            .unwrap();
        // The press itself says only what kind it is, should anyone print it.
        let Ask::Press(press) = ask else {
            unreachable!()
        };
        let said = format!("{press:?} {ask:?}");
        assert!(
            !said.chars().any(|c| c.is_ascii_digit() || c == '\u{2603}'),
            "{said}"
        );
    }
    guard.take(b"not sealed at all", 9).unwrap_err();
    let written = format!("{:?}", notes.0.borrow());
    for secret in [
        "31597", "7b6d", "2603", "\u{2603}", "31337", "27182", "12345",
    ] {
        assert!(!written.contains(secret), "{secret} is in: {written}");
    }
    assert_eq!(
        notes.0.borrow()[..3],
        [
            Event::Began("The phone".into()),
            Event::Pressed,
            Event::Pressed
        ]
    );
}

#[test]
fn messages_are_exactly_the_few_that_exist() {
    let all = [
        Ask::End,
        Ask::Press(Press::Key {
            code: 0x0d,
            down: false,
        }),
        Ask::Press(Press::Text('a')),
        Ask::Press(Press::Point { x: 0, y: 65535 }),
        Ask::Press(Press::Button { down: false }),
        Ask::Press(Press::Wheel(-120)),
    ];
    assert_eq!(Ask::from_bytes(&Ask::Here.to_bytes()), Some(Ask::Here));
    for ask in all {
        let bytes = ask.to_bytes();
        assert_eq!(Ask::from_bytes(&bytes), Some(ask));
        // One byte more or less is nothing.
        assert_eq!(Ask::from_bytes(&[&bytes[..], &[0]].concat()), None);
        assert_eq!(Ask::from_bytes(&bytes[..bytes.len() - 1]), None);
    }
    for bad in [
        &[][..],
        &[7],
        &[6, 0],
        &[255, 0, 0],
        // Yes and no are 1 and 0 and nothing else.
        &[1, 0, 13, 2],
        &[4, 7],
        // No characters that steer a screen, and none that are not characters.
        &[2, 0, 0, 0, 0x1b],
        &[2, 0, 0, 0, 0x0a],
        &[2, 0, 0, 0xd8, 0],
        &[2, 0xff, 0xff, 0xff, 0xff],
    ] {
        assert_eq!(Ask::from_bytes(bad), None, "{bad:?}");
    }
}
