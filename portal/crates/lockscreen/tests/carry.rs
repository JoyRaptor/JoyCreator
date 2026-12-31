//! The carrier's few messages, with the real sealed way behind them and a made-up desktop; and where the
//! service keeps its key and reads its list, with a made-up place.

use joyportal_contract::wire::DeviceId;
use joyportal_lockscreen::carry::{
    BEGIN, Carry, KNOCK, LAST, MORE, NEXT, NO, OK, SHOWING, TAKE, WHY_NOTHING_NEW, WHY_UNKNOWN,
    why_byte,
};
use joyportal_lockscreen::guard::{Desktop, Event, Guard, Log, QUIET_MS, Refused, Showing};
use joyportal_lockscreen::noise::{Knock, PLAIN_MAX, Secret, Service, Way};
use joyportal_lockscreen::press::{Ask, Press};
use joyportal_lockscreen::store::{self, KEY, TICKED, Unreadable, Vault};
use joyportal_lockscreen::ticked::{Device, Ticked};
use std::cell::{Cell, RefCell};
use std::collections::HashMap;
use std::rc::Rc;

#[derive(Clone)]
struct Made {
    showing: Rc<Cell<Showing>>,
    pressed: Rc<RefCell<Vec<Press>>>,
    sign: Rc<RefCell<Option<String>>>,
    /// The picture to give next, once.
    picture: Rc<RefCell<Option<Vec<u8>>>>,
    /// What the screen turns into the moment its picture is taken.
    turns: Rc<Cell<Option<Showing>>>,
}

impl Desktop for Made {
    fn showing(&self) -> Showing {
        self.showing.get()
    }
    fn press(&self, press: &Press) -> bool {
        self.pressed.borrow_mut().push(*press);
        true
    }
    fn sign(&self, device: Option<&str>) -> bool {
        *self.sign.borrow_mut() = device.map(str::to_owned);
        true
    }
    fn picture(&self) -> Option<Vec<u8>> {
        let picture = self.picture.borrow_mut().take();
        if let Some(to) = self.turns.take() {
            self.showing.set(to);
        }
        picture
    }
}

struct Quiet;
impl Log for Quiet {
    fn note(&self, _: Event) {}
}

struct World {
    carry: Carry<Made>,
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
    let made = Made {
        showing: Rc::new(Cell::new(Showing::Lock)),
        pressed: Rc::default(),
        sign: Rc::default(),
        picture: Rc::default(),
        turns: Rc::default(),
    };
    let guard = Guard::new(
        made.clone(),
        ticked,
        Box::new(Service::new(service)),
        Box::new(Quiet),
    );
    World {
        carry: Carry::new(guard),
        made,
        phone,
        phone_key,
        service_key,
    }
}

/// The phone sits down through the carrier's messages alone.
fn sit(w: &mut World, now: u64) -> Way {
    let number: [u8; 32] = w.carry.handle(&[KNOCK], now).try_into().unwrap();
    let (knock, first) = Knock::first(&w.phone, &w.service_key, &number).unwrap();
    let reply = w
        .carry
        .handle(&[&[BEGIN][..], &w.phone_key.0, &first].concat(), now);
    assert_eq!(reply[0], OK);
    knock.answered(&reply[1..]).unwrap()
}

fn take(w: &mut World, way: &mut Way, ask: Ask, now: u64) -> Vec<u8> {
    let sealed = way.seal(&ask.to_bytes()).unwrap();
    w.carry.handle(&[&[TAKE][..], &sealed].concat(), now)
}

#[test]
fn a_phone_sits_down_types_and_gets_the_picture_through_the_carrier() {
    let mut w = world();
    assert_eq!(w.carry.handle(&[SHOWING], 0), [1]);
    let mut way = sit(&mut w, 0);
    assert_eq!(w.made.sign.borrow().as_deref(), Some("The phone"));
    let key = Ask::Press(Press::Key {
        code: 0x31,
        down: true,
    });
    assert_eq!(take(&mut w, &mut way, key, 1), [OK]);
    assert_eq!(w.made.pressed.borrow().len(), 1);

    // No picture yet.
    assert_eq!(w.carry.handle(&[NEXT], 2), [NO, WHY_NOTHING_NEW]);
    // A picture of two and a bit pieces comes whole and in order, each piece sealed.
    let picture: Vec<u8> = (0..PLAIN_MAX * 2 + 500).map(|i| (i % 251) as u8).collect();
    *w.made.picture.borrow_mut() = Some(picture.clone());
    let mut got: Vec<u8> = Vec::new();
    let mut marks = Vec::new();
    loop {
        let answer = w.carry.handle(&[NEXT], 3);
        assert_eq!(answer[0], OK);
        assert!(answer.len() <= 1 + 65535);
        let piece = way.open(&answer[1..]).unwrap();
        marks.push(piece[0]);
        got.extend(&piece[1..]);
        if piece[0] == LAST {
            break;
        }
    }
    assert_eq!(got, picture);
    assert_eq!(marks, [MORE, MORE, LAST]);
    assert_eq!(w.carry.handle(&[NEXT], 4), [NO, WHY_NOTHING_NEW]);
}

#[test]
fn the_carrier_can_say_only_the_few_things_there_are() {
    let mut w = world();
    for junk in [
        &[][..],
        &[0],
        &[6],
        &[255, 1, 2, 3],
        // The asking kinds take nothing after them.
        &[SHOWING, 0],
        &[KNOCK, 1],
        &[NEXT, 0],
        // A handshake needs a whole key before it.
        &[BEGIN],
        &[BEGIN, 1, 2, 3],
    ] {
        assert_eq!(w.carry.handle(junk, 0), [NO, WHY_UNKNOWN], "{junk:?}");
    }
    // Without a sitting: no presses, no picture, whatever is sent.
    *w.made.picture.borrow_mut() = Some(vec![1, 2, 3]);
    assert_eq!(
        w.carry.handle(&[TAKE, 1, 0, 0x31, 1], 0),
        [NO, why_byte(Refused::Nobody)]
    );
    assert_eq!(w.carry.handle(&[NEXT], 0), [NO, why_byte(Refused::Nobody)]);
    assert!(
        w.made.picture.borrow().is_some(),
        "a picture was taken for nobody"
    );
    // A handshake without a number, and with a number but for a device that is not ticked.
    let (stranger, stranger_key) = Secret::fresh().unwrap();
    let begin = |first: &[u8]| [&[BEGIN][..], &stranger_key.0, first].concat();
    assert_eq!(
        w.carry.handle(&begin(b"anything"), 0),
        [NO, why_byte(Refused::NoNumber)]
    );
    let number: [u8; 32] = w.carry.handle(&[KNOCK], 0).try_into().unwrap();
    let (_, first) = Knock::first(&stranger, &w.service_key, &number).unwrap();
    assert_eq!(
        w.carry.handle(&begin(&first), 0),
        [NO, why_byte(Refused::NotTicked)]
    );
    assert_eq!(*w.made.sign.borrow(), None);
    assert!(w.made.pressed.borrow().is_empty());
}

#[test]
fn no_piece_of_the_picture_leaves_once_the_lock_screen_is_gone() {
    for gone in [Showing::PermissionBox, Showing::Person, Showing::Unknown] {
        // Between two pieces of one picture.
        let mut w = world();
        let mut way = sit(&mut w, 0);
        *w.made.picture.borrow_mut() = Some(vec![7; PLAIN_MAX * 3]);
        let first = w.carry.handle(&[NEXT], 1);
        assert_eq!(first[0], OK);
        assert!(way.open(&first[1..]).is_some());
        w.made.showing.set(gone);
        assert_eq!(w.carry.handle(&[NEXT], 2), [NO, why_byte(Refused::Nobody)]);
        assert_eq!(*w.made.sign.borrow(), None);
        // The lock screen coming back does not bring the rest of that picture, nor any other.
        w.made.showing.set(Showing::Lock);
        assert_eq!(w.carry.handle(&[NEXT], 3), [NO, why_byte(Refused::Nobody)]);
        // Not to the same phone sitting down anew either: what was left is dropped.
        let mut again = sit(&mut w, 4);
        assert_eq!(w.carry.handle(&[NEXT], 5), [NO, WHY_NOTHING_NEW]);
        let _ = &mut again;

        // While the picture is being taken: a picture of what came up instead is not sent.
        let mut w = world();
        let _way = sit(&mut w, 0);
        *w.made.picture.borrow_mut() = Some(b"what the permission box looks like".to_vec());
        w.made.turns.set(Some(gone));
        let answer = w.carry.handle(&[NEXT], 1);
        assert_eq!(answer[0], NO, "{gone:?}");

        // Before anything is asked: the carrier is told, and nothing is taken.
        let mut w = world();
        w.made.showing.set(gone);
        assert_ne!(w.carry.handle(&[SHOWING], 0), [1]);
        *w.made.picture.borrow_mut() = Some(vec![1]);
        assert_eq!(w.carry.handle(&[NEXT], 0), [NO, why_byte(Refused::Nobody)]);
        assert!(w.made.picture.borrow().is_some());
    }
}

#[test]
fn hanging_up_or_falling_silent_ends_it_and_drops_the_rest_of_the_picture() {
    let mut w = world();
    let mut way = sit(&mut w, 0);
    *w.made.picture.borrow_mut() = Some(vec![7; PLAIN_MAX * 3]);
    assert_eq!(w.carry.handle(&[NEXT], 1)[0], OK);
    w.carry.gone();
    assert_eq!(*w.made.sign.borrow(), None);
    assert_eq!(w.carry.handle(&[NEXT], 2), [NO, why_byte(Refused::Nobody)]);
    let key = Ask::Press(Press::Button { down: true });
    assert_eq!(
        take(&mut w, &mut way, key, 3),
        [NO, why_byte(Refused::Nobody)]
    );

    // Fetching the picture is the carrier's doing, not the phone's: it does not keep a sitting alive.
    let mut w = world();
    let _way = sit(&mut w, 0);
    for at in (500..QUIET_MS).step_by(500) {
        *w.made.picture.borrow_mut() = Some(vec![1, 2, 3]);
        assert_eq!(w.carry.handle(&[NEXT], at)[0], OK);
    }
    *w.made.picture.borrow_mut() = Some(vec![1, 2, 3]);
    assert_eq!(
        w.carry.handle(&[NEXT], QUIET_MS),
        [NO, why_byte(Refused::Nobody)]
    );
    assert_eq!(*w.made.sign.borrow(), None);
}

#[derive(Default)]
struct Shelf {
    kept: RefCell<HashMap<String, Vec<u8>>>,
    unreadable: Cell<bool>,
    read_only: Cell<bool>,
    forgets: Cell<bool>,
}

impl Vault for Shelf {
    fn read(&self, name: &str) -> Result<Option<Vec<u8>>, Unreadable> {
        if self.unreadable.get() {
            return Err(Unreadable);
        }
        Ok(self.kept.borrow().get(name).cloned())
    }
    fn write(&self, name: &str, bytes: &[u8]) -> bool {
        if self.read_only.get() {
            return false;
        }
        if !self.forgets.get() {
            self.kept.borrow_mut().insert(name.into(), bytes.to_vec());
        }
        true
    }
}

#[test]
fn the_service_makes_its_key_once_and_keeps_it() {
    let shelf = Shelf::default();
    let first = *store::service_key(&shelf).unwrap().bytes();
    assert_eq!(shelf.kept.borrow()[KEY], first);
    // Every later start reads the same one.
    for _ in 0..3 {
        assert_eq!(*store::service_key(&shelf).unwrap().bytes(), first);
    }
    // Lost: a new one, another one. No device's kept half fits it, so every tick is off.
    shelf.kept.borrow_mut().remove(KEY);
    assert_ne!(*store::service_key(&shelf).unwrap().bytes(), first);

    // Something that is not a key lies there: no key, and it is not written over.
    for wrong in [vec![], vec![1; 31], vec![1; 33]] {
        let shelf = Shelf::default();
        shelf.kept.borrow_mut().insert(KEY.into(), wrong.clone());
        assert!(store::service_key(&shelf).is_none());
        assert_eq!(shelf.kept.borrow()[KEY], wrong);
    }
    // The place cannot be read, cannot be written, or does not hold what was written: no key at all,
    // rather than one that would be another at the next start.
    let shelf = Shelf::default();
    shelf.unreadable.set(true);
    assert!(store::service_key(&shelf).is_none());
    let shelf = Shelf::default();
    shelf.read_only.set(true);
    assert!(store::service_key(&shelf).is_none());
    let shelf = Shelf::default();
    shelf.forgets.set(true);
    assert!(store::service_key(&shelf).is_none());
}

#[test]
fn a_list_that_is_missing_or_wrong_means_nobody_is_ticked() {
    let shelf = Shelf::default();
    assert_eq!(store::ticked(&shelf), Ticked::default());
    let mut list = Ticked::default();
    assert!(list.tick(Device {
        key: DeviceId([5; 32]),
        name: "The phone".into()
    }));
    shelf
        .kept
        .borrow_mut()
        .insert(TICKED.into(), list.to_bytes());
    assert_eq!(store::ticked(&shelf), list);
    // One byte off, cut short, or unreadable: empty, never half.
    let mut bad = list.to_bytes();
    bad.push(0);
    shelf.kept.borrow_mut().insert(TICKED.into(), bad);
    assert_eq!(store::ticked(&shelf), Ticked::default());
    shelf
        .kept
        .borrow_mut()
        .insert(TICKED.into(), list.to_bytes()[..20].to_vec());
    assert_eq!(store::ticked(&shelf), Ticked::default());
    shelf
        .kept
        .borrow_mut()
        .insert(TICKED.into(), list.to_bytes());
    shelf.unreadable.set(true);
    assert_eq!(store::ticked(&shelf), Ticked::default());
}
