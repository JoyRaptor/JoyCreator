//! The real sealed way, with the guard behind it and a carrier in the middle that is not trusted.

use joyportal_contract::wire::DeviceId;
use joyportal_lockscreen::guard::{Desktop, Event, Guard, Handshake, Log, Refused, Showing};
use joyportal_lockscreen::noise::{Knock, PLAIN_MAX, Secret, Service, Way};
use joyportal_lockscreen::press::{Ask, Press};
use joyportal_lockscreen::ticked::{Device, Ticked};
use std::cell::RefCell;
use std::rc::Rc;

#[derive(Clone, Default)]
struct Made {
    pressed: Rc<RefCell<Vec<Press>>>,
    sign: Rc<RefCell<Option<String>>>,
}

impl Desktop for Made {
    fn showing(&self) -> Showing {
        Showing::Lock
    }
    fn press(&self, press: &Press) -> bool {
        self.pressed.borrow_mut().push(*press);
        true
    }
    fn sign(&self, device: Option<&str>) -> bool {
        *self.sign.borrow_mut() = device.map(str::to_owned);
        true
    }
}

struct Quiet;
impl Log for Quiet {
    fn note(&self, _: Event) {}
}

struct World {
    guard: Guard<Made>,
    made: Made,
    phone: Secret,
    phone_key: DeviceId,
    service_key: DeviceId,
}

fn world() -> World {
    let (service, service_key) = Secret::fresh().unwrap();
    let (phone, phone_key) = Secret::fresh().unwrap();
    let mut ticked = Ticked::default();
    assert!(ticked.tick(Device {
        key: phone_key,
        name: "The phone".into()
    }));
    let made = Made::default();
    let guard = Guard::new(
        made.clone(),
        ticked,
        Box::new(Service::new(service)),
        Box::new(Quiet),
    );
    World {
        guard,
        made,
        phone,
        phone_key,
        service_key,
    }
}

/// The phone sits down, the honest way.
fn sit(w: &mut World, now: u64) -> Way {
    let number = w.guard.knock(now).unwrap();
    let (knock, first) = Knock::first(&w.phone, &w.service_key, &number).unwrap();
    let reply = w.guard.begin(&w.phone_key, &first, now).unwrap();
    knock.answered(&reply).unwrap()
}

fn key(code: u16) -> Vec<u8> {
    Ask::Press(Press::Key { code, down: true }).to_bytes()
}

#[test]
fn a_ticked_phone_types_through_the_real_sealed_way() {
    let mut w = world();
    let mut way = sit(&mut w, 0);
    assert_eq!(w.made.sign.borrow().as_deref(), Some("The phone"));
    for (n, code) in [0x31u16, 0x39, 0x38, 0x34].into_iter().enumerate() {
        let sealed = way.seal(&key(code)).unwrap();
        // Sixteen bytes of seal and nothing else added: no key in the clear beside it.
        assert_eq!(sealed.len(), key(code).len() + 16);
        w.guard.take(&sealed, n as u64).unwrap();
    }
    assert_eq!(w.made.pressed.borrow().len(), 4);
    assert_eq!(
        w.made.pressed.borrow()[1],
        Press::Key {
            code: 0x39,
            down: true
        }
    );
    // And the other way: what the service seals, the phone opens.
    let back = w.guard.seal(b"a piece of the picture", 5).unwrap();
    assert_eq!(way.open(&back).unwrap(), b"a piece of the picture");
    // The two keys of a fresh pair are not the same thing, and no two pairs are alike.
    let (a, a_pub) = Secret::fresh().unwrap();
    let (b, b_pub) = Secret::fresh().unwrap();
    assert!(a.bytes() != b.bytes() && a_pub != b_pub && *a.bytes() != a_pub.0);
    assert_eq!(format!("{a:?}"), "a secret key");
}

#[test]
fn a_handshake_with_a_wrong_key_on_either_side_fails() {
    let mut w = world();
    let (other, other_key) = Secret::fresh().unwrap();

    // Someone without the phone's secret key says it is the phone.
    let number = w.guard.knock(0).unwrap();
    let (_, first) = Knock::first(&other, &w.service_key, &number).unwrap();
    assert_eq!(
        w.guard.begin(&w.phone_key, &first, 0),
        Err(Refused::Handshake)
    );
    // The same someone under its own key: not ticked.
    let number = w.guard.knock(0).unwrap();
    let (_, first) = Knock::first(&other, &w.service_key, &number).unwrap();
    assert_eq!(
        w.guard.begin(&other_key, &first, 0),
        Err(Refused::NotTicked)
    );
    // The phone itself, but holding another computer's service key.
    let number = w.guard.knock(0).unwrap();
    let (_, first) = Knock::first(&w.phone, &other_key, &number).unwrap();
    assert_eq!(
        w.guard.begin(&w.phone_key, &first, 0),
        Err(Refused::Handshake)
    );
    // Anything that is not a handshake at all.
    for junk in [&b""[..], &[0u8; 48], &[7u8; 2000], &vec![1u8; 70_000]] {
        w.guard.knock(0).unwrap();
        assert_eq!(
            w.guard.begin(&w.phone_key, junk, 0),
            Err(Refused::Handshake)
        );
    }
    assert_eq!(w.guard.sitting(), None);
    assert_eq!(*w.made.sign.borrow(), None);

    // The other way round: something poses as the service. It cannot read the phone's first message,
    // and whatever it answers, the phone does not take it.
    let poser = Service::new(other);
    let number = poser.fresh().unwrap();
    let (knock, first) = Knock::first(&w.phone, &w.service_key, &number).unwrap();
    assert!(poser.answer(&w.phone_key, &number, &first).is_none());
    assert!(knock.answered(&[0u8; 48]).is_none());
    // Not even the real service's answer to another sitting fits this one.
    let number = w.guard.knock(0).unwrap();
    let (_, earlier) = Knock::first(&w.phone, &w.service_key, &number).unwrap();
    let old_reply = w.guard.begin(&w.phone_key, &earlier, 0).unwrap();
    let number = w.guard.knock(0).unwrap();
    let (knock, _) = Knock::first(&w.phone, &w.service_key, &number).unwrap();
    assert!(knock.answered(&old_reply).is_none());
}

#[test]
fn a_press_brought_twice_or_out_of_order_fails() {
    // Twice.
    let mut w = world();
    let mut way = sit(&mut w, 0);
    let one = way.seal(&key(0x31)).unwrap();
    w.guard.take(&one, 1).unwrap();
    assert_eq!(w.guard.take(&one, 2), Err(Refused::Sealed));
    assert_eq!(w.guard.sitting(), None);
    assert_eq!(w.made.pressed.borrow().len(), 1);

    // Out of order: the second before the first.
    let mut w = world();
    let mut way = sit(&mut w, 0);
    let (first, second) = (way.seal(&key(0x31)).unwrap(), way.seal(&key(0x32)).unwrap());
    assert_eq!(w.guard.take(&second, 1), Err(Refused::Sealed));
    assert_eq!(w.guard.take(&first, 2), Err(Refused::Nobody));
    assert!(w.made.pressed.borrow().is_empty());

    // One left out by the carrier: the next does not fit either.
    let mut w = world();
    let mut way = sit(&mut w, 0);
    let _dropped = way.seal(&key(0x31)).unwrap();
    let next = way.seal(&key(0x32)).unwrap();
    assert_eq!(w.guard.take(&next, 1), Err(Refused::Sealed));

    // Kept from an earlier sitting and brought into a new one.
    let mut w = world();
    let mut way = sit(&mut w, 0);
    let old = way.seal(&key(0x31)).unwrap();
    let _again = sit(&mut w, 1);
    assert_eq!(w.guard.take(&old, 2), Err(Refused::Sealed));
    assert!(w.made.pressed.borrow().is_empty());
}

#[test]
fn the_phones_first_message_brought_again_fits_nothing_and_shows_no_sign() {
    let mut w = world();
    let number = w.guard.knock(0).unwrap();
    let (knock, first) = Knock::first(&w.phone, &w.service_key, &number).unwrap();
    let reply = w.guard.begin(&w.phone_key, &first, 0).unwrap();
    let mut way = knock.answered(&reply).unwrap();
    w.guard
        .take(&way.seal(&Ask::End.to_bytes()).unwrap(), 1)
        .unwrap();
    assert_eq!(*w.made.sign.borrow(), None);

    // Brought again without asking for a number: the old number is spent.
    assert_eq!(
        w.guard.begin(&w.phone_key, &first, 2),
        Err(Refused::NoNumber)
    );
    // Brought again after asking for a number, as often as it likes: it was made for another number.
    for at in 3..40 {
        let fresh = w.guard.knock(at).unwrap();
        assert_ne!(fresh, number);
        assert_eq!(
            w.guard.begin(&w.phone_key, &first, at),
            Err(Refused::Handshake)
        );
        assert_eq!(*w.made.sign.borrow(), None, "the sign showed for a repeat");
        assert_eq!(w.guard.sitting(), None);
    }
    // And it does not push out a phone that is really there.
    let mut real = sit(&mut w, 50);
    w.guard.knock(51).unwrap();
    assert_eq!(
        w.guard.begin(&w.phone_key, &first, 51),
        Err(Refused::Handshake)
    );
    assert_eq!(w.made.sign.borrow().as_deref(), Some("The phone"));
    w.guard.take(&real.seal(&key(0x31)).unwrap(), 52).unwrap();
    assert_eq!(w.made.pressed.borrow().len(), 1);
}

#[test]
fn a_number_is_good_once_and_for_a_few_seconds() {
    use joyportal_lockscreen::guard::NUMBER_MS;
    let mut w = world();
    // Used once: a second handshake made with the same number is not even looked at.
    let number = w.guard.knock(0).unwrap();
    let (_, one) = Knock::first(&w.phone, &w.service_key, &number).unwrap();
    let (_, two) = Knock::first(&w.phone, &w.service_key, &number).unwrap();
    w.guard.begin(&w.phone_key, &one, 1).unwrap();
    assert_eq!(w.guard.begin(&w.phone_key, &two, 2), Err(Refused::NoNumber));
    // Spent by a failed try as well.
    w.guard.knock(3).unwrap();
    assert_eq!(
        w.guard.begin(&w.phone_key, b"junk", 3),
        Err(Refused::Handshake)
    );
    assert_eq!(w.guard.begin(&w.phone_key, &two, 3), Err(Refused::NoNumber));
    // Too old.
    let number = w.guard.knock(100).unwrap();
    let (_, late) = Knock::first(&w.phone, &w.service_key, &number).unwrap();
    assert_eq!(
        w.guard.begin(&w.phone_key, &late, 100 + NUMBER_MS),
        Err(Refused::NoNumber)
    );
    // A new number replaces the one before.
    let old = w.guard.knock(200).unwrap();
    w.guard.knock(201).unwrap();
    let (_, with_old) = Knock::first(&w.phone, &w.service_key, &old).unwrap();
    assert_eq!(
        w.guard.begin(&w.phone_key, &with_old, 202),
        Err(Refused::Handshake)
    );
}

#[test]
fn a_press_changed_anywhere_fails() {
    let plain = key(0x31);
    for at in 0..plain.len() + 16 {
        let mut w = world();
        let mut way = sit(&mut w, 0);
        let mut sealed = way.seal(&plain).unwrap();
        sealed[at] ^= 1;
        assert_eq!(w.guard.take(&sealed, 1), Err(Refused::Sealed), "byte {at}");
        assert_eq!(w.guard.sitting(), None);
        assert!(w.made.pressed.borrow().is_empty());
    }
    // Cut short, or with more on the end.
    for change in [-1i32, 1] {
        let mut w = world();
        let mut way = sit(&mut w, 0);
        let mut sealed = way.seal(&plain).unwrap();
        if change < 0 {
            sealed.pop();
        } else {
            sealed.push(0);
        }
        assert_eq!(w.guard.take(&sealed, 1), Err(Refused::Sealed));
    }
    // The same for what the service sends the phone.
    let mut w = world();
    let mut way = sit(&mut w, 0);
    let mut back = w.guard.seal(b"picture", 1).unwrap();
    back[3] ^= 1;
    assert!(way.open(&back).is_none());
}

#[test]
fn whoever_carries_it_can_read_nothing_and_make_nothing() {
    let mut w = world();
    let mut way = sit(&mut w, 0);
    // A PIN as text, long enough to be found if it were there.
    let pin = "4815162342";
    let mut carried = Vec::new();
    for c in pin.chars() {
        let sealed = way.seal(&Ask::Press(Press::Text(c)).to_bytes()).unwrap();
        carried.extend(sealed);
    }
    for c in pin.bytes() {
        // The same character sealed twice does not look the same twice.
        let again = way.seal(&[2, 0, 0, 0, c]).unwrap();
        assert!(!carried.windows(again.len()).any(|w| w == again));
    }
    assert!(!carried.windows(4).any(|w| w == [2, 0, 0, 0]));

    // The carrier has seen the whole handshake and every message, and has a key of its own. It can
    // neither open one nor seal one that the service takes.
    let (own, _) = Secret::fresh().unwrap();
    let number = w.guard.knock(1).unwrap();
    let (_, own_first) = Knock::first(&own, &w.service_key, &number).unwrap();
    assert_eq!(
        w.guard.begin(&w.phone_key, &own_first, 1),
        Err(Refused::Handshake)
    );
    let mut w2 = world();
    let mut honest = sit(&mut w2, 0);
    let sealed = honest.seal(&key(0x31)).unwrap();
    // A sealed message from one phone and service means nothing to another pair.
    assert_eq!(w.guard.take(&sealed, 2), Err(Refused::Sealed));
    assert!(w.made.pressed.borrow().is_empty());
}

#[test]
fn a_piece_too_large_is_not_sealed() {
    let mut w = world();
    let mut way = sit(&mut w, 0);
    let most = vec![9u8; PLAIN_MAX];
    let back = w.guard.seal(&most, 1).unwrap();
    assert_eq!(back.len(), 65535);
    assert_eq!(way.open(&back).unwrap(), most);
    assert_eq!(w.guard.seal(&vec![9u8; PLAIN_MAX + 1], 2), None);
    assert!(way.seal(&vec![9u8; PLAIN_MAX + 1]).is_none());
    // The sitting goes on after that.
    w.guard.take(&way.seal(&key(0x31)).unwrap(), 3).unwrap();
}
