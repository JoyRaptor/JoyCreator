//! The carrier's few messages, with the real sealed way behind them and a made-up desktop; and where the
//! service keeps its key and reads its list, with a made-up place.

use joyportal_contract::wire::DeviceId;
use joyportal_lockscreen::carry::{
    BEGIN, Carry, ENROL, KNOCK, LAST, LIST, MORE, NEXT, NO, OK, PROBE, REMOVE, SHOWING, TAKE, WHO,
    WHY_NO_ROOM, WHY_NOT_KEPT, WHY_NOT_UNLOCKED, WHY_NOTHING_NEW, WHY_UNKNOWN, why_byte,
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
    fn probe(&self) -> u8 {
        joyportal_lockscreen::probe::PLAIN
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
    shelf: Rc<Shelf>,
}

/// The same shelf, for the carrier's side and for the test to look at.
struct Shared(Rc<Shelf>);
impl Vault for Shared {
    fn read(&self, name: &str) -> Result<Option<Vec<u8>>, Unreadable> {
        self.0.read(name)
    }
    fn write(&self, name: &str, bytes: &[u8]) -> bool {
        self.0.write(name, bytes)
    }
}

fn world() -> World {
    let shelf = Rc::new(Shelf::default());
    // The key as the service gets it at its first start: the public half must be the one that fits.
    let (service, service_key) = store::service_key(shelf.as_ref()).unwrap();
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
        carry: Carry::new(guard, Box::new(Shared(shelf.clone())), service_key),
        made,
        phone,
        phone_key,
        service_key,
        shelf,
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
        // The number after the last message there is, and ones far off.
        &[LIST + 1],
        &[LIST, 0],
        &[200],
        &[255, 1, 2, 3],
        // The asking kinds take nothing after them.
        &[SHOWING, 0],
        &[KNOCK, 1],
        &[NEXT, 0],
        // A handshake needs a whole key before it.
        &[BEGIN],
        &[BEGIN, 1, 2, 3],
        &[WHO, 0],
        &[PROBE, 0],
        // Bringing a device needs a whole key and a name that is text; taking one away a whole key
        // and nothing more.
        &[ENROL],
        &[ENROL, 1, 2, 3],
        &[REMOVE],
        &[REMOVE, 1, 2, 3],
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

fn enrol(key: &DeviceId, name: &str) -> Vec<u8> {
    [&[ENROL][..], &key.0, name.as_bytes()].concat()
}

fn remove(key: &DeviceId) -> Vec<u8> {
    [&[REMOVE][..], &key.0].concat()
}

#[test]
fn a_device_is_taken_only_while_the_screen_is_unlocked_and_then_it_works() {
    let mut w = world();
    assert_eq!(w.carry.handle(&[WHO], 0), w.service_key.0);
    let (tablet, tablet_key) = Secret::fresh().unwrap();
    let before = store::ticked(w.shelf.as_ref());

    // At the lock screen, at a permission box, or when Windows does not say: never, and nothing is kept.
    for showing in [Showing::Lock, Showing::PermissionBox, Showing::Unknown] {
        w.made.showing.set(showing);
        assert_eq!(
            w.carry.handle(&enrol(&tablet_key, "The tablet"), 0),
            [NO, WHY_NOT_UNLOCKED],
            "{showing:?}"
        );
        assert_eq!(store::ticked(w.shelf.as_ref()), before);
    }
    // So it cannot sit down.
    w.made.showing.set(Showing::Lock);
    let try_tablet = |w: &mut World, now: u64| {
        let number: [u8; 32] = w.carry.handle(&[KNOCK], now).try_into().unwrap();
        let (knock, first) = Knock::first(&tablet, &w.service_key, &number).unwrap();
        let reply = w
            .carry
            .handle(&[&[BEGIN][..], &tablet_key.0, &first].concat(), now);
        (reply[0] == OK).then(|| knock.answered(&reply[1..]).unwrap())
    };
    assert!(try_tablet(&mut w, 1).is_none());

    // While he works: taken, kept, and from then on it works at the lock screen. Nobody was asked.
    w.made.showing.set(Showing::Person);
    assert_eq!(w.carry.handle(&enrol(&tablet_key, "The tablet"), 2), [OK]);
    let kept = store::ticked(w.shelf.as_ref());
    assert_eq!(kept.find(&tablet_key).unwrap().name, "The tablet");
    assert!(kept.find(&w.phone_key).is_some());
    // Brought again, as Portal does at every start: the same, once.
    assert_eq!(w.carry.handle(&enrol(&tablet_key, "The tablet"), 3), [OK]);
    assert_eq!(store::ticked(w.shelf.as_ref()).devices().len(), 2);
    w.made.showing.set(Showing::Lock);
    let mut way = try_tablet(&mut w, 4).unwrap();
    assert_eq!(w.made.sign.borrow().as_deref(), Some("The tablet"));
    let key = Ask::Press(Press::Key {
        code: 0x31,
        down: true,
    });
    assert_eq!(take(&mut w, &mut way, key, 5), [OK]);

    // A service started anew reads the same list from where it is kept.
    assert_eq!(store::ticked(w.shelf.as_ref()), kept);
}

#[test]
fn a_device_taken_away_stops_at_once_also_while_locked() {
    let mut w = world();
    let mut way = sit(&mut w, 0);
    assert!(w.made.sign.borrow().is_some());
    // Locked, and the device is sitting: taking away is still done, and at once.
    let gone = remove(&w.phone_key);
    assert_eq!(w.carry.handle(&gone, 1), [OK]);
    assert_eq!(*w.made.sign.borrow(), None);
    assert!(store::ticked(w.shelf.as_ref()).devices().is_empty());
    let key = Ask::Press(Press::Button { down: true });
    assert_eq!(
        take(&mut w, &mut way, key, 2),
        [NO, why_byte(Refused::Nobody)]
    );
    assert!(w.made.pressed.borrow().is_empty());
    // It does not get back in, and it cannot be brought back while the screen is locked.
    let number: [u8; 32] = w.carry.handle(&[KNOCK], 3).try_into().unwrap();
    let (_, first) = Knock::first(&w.phone, &w.service_key, &number).unwrap();
    assert_eq!(
        w.carry
            .handle(&[&[BEGIN][..], &w.phone_key.0, &first].concat(), 3),
        [NO, why_byte(Refused::NotTicked)]
    );
    assert_eq!(
        w.carry.handle(&enrol(&w.phone_key, "The phone"), 4),
        [NO, WHY_NOT_UNLOCKED]
    );
    // Taking away one that is not there is done too, and changes nothing.
    assert_eq!(w.carry.handle(&gone, 5), [OK]);
}

#[test]
fn a_list_that_cannot_be_kept_is_not_used_and_only_so_many_names_fit() {
    let mut w = world();
    w.made.showing.set(Showing::Person);
    let (_, other) = Secret::fresh().unwrap();
    // No name, a name that steers a screen, one that is too long, one that is not text.
    for name in ["", " x", "a\nb", &"x".repeat(41)] {
        assert_eq!(
            w.carry.handle(&enrol(&other, name), 0),
            [NO, WHY_NO_ROOM],
            "{name:?}"
        );
    }
    assert_eq!(
        w.carry
            .handle(&[&[ENROL][..], &other.0, &[0xff, 0xfe]].concat(), 0),
        [NO, WHY_UNKNOWN]
    );
    // The place does not hold what is written: nothing changes, neither bringing nor taking away.
    for broken in [&w.shelf.read_only, &w.shelf.forgets] {
        broken.set(true);
        assert_eq!(
            w.carry.handle(&enrol(&other, "Another"), 0),
            [NO, WHY_NOT_KEPT]
        );
        assert_eq!(w.carry.handle(&remove(&w.phone_key), 0), [NO, WHY_NOT_KEPT]);
        broken.set(false);
    }
    w.made.showing.set(Showing::Lock);
    let _still = sit(&mut w, 1);
    w.carry.gone();
    // Sixteen at most: a bad program cannot fill the service without end.
    w.made.showing.set(Showing::Person);
    for n in 0..15u8 {
        assert_eq!(
            w.carry.handle(&enrol(&DeviceId([n; 32]), "One more"), 2),
            [OK]
        );
    }
    assert_eq!(
        w.carry.handle(&enrol(&other, "One too many"), 2),
        [NO, WHY_NO_ROOM]
    );
    assert_eq!(store::ticked(w.shelf.as_ref()).devices().len(), 16);
}

#[test]
fn the_picture_question_is_answered_only_at_the_lock_screen_and_in_words_that_fit() {
    use joyportal_lockscreen::probe::{CHIP, DUPLICATION, ENCODER, PICTURE, PLAIN, words};
    let mut w = world();
    // No device sits, none is needed: the answer holds nothing of the screen.
    assert_eq!(w.carry.handle(&[PROBE], 0), [OK, PLAIN]);
    for showing in [Showing::PermissionBox, Showing::Person, Showing::Unknown] {
        w.made.showing.set(showing);
        assert_eq!(w.carry.handle(&[PROBE], 0)[0], NO, "{showing:?}");
    }
    let all = CHIP | ENCODER | DUPLICATION | PICTURE | PLAIN;
    assert!(words(all).starts_with("the picture works"));
    assert!(words(CHIP | ENCODER | DUPLICATION | PICTURE).starts_with("the picture works"));
    assert!(words(CHIP | ENCODER | PLAIN).starts_with("duplication does not open"));
    assert!(words(CHIP | PLAIN).starts_with("duplication does not open"));
    assert!(
        words(CHIP | DUPLICATION | PLAIN).starts_with(
            "duplication opens but the hardware encoder does not start here; the plain"
        )
    );
    assert!(words(CHIP | DUPLICATION).ends_with("does not start here; no plain copy either"));
    assert!(
        words(CHIP | ENCODER | DUPLICATION | PLAIN)
            .contains("gave no picture; the plain copy works")
    );
    assert!(words(CHIP | ENCODER | DUPLICATION).contains("no plain copy either"));
    // Without any picture it never reads as one.
    for none in [0, CHIP, CHIP | ENCODER] {
        assert!(words(none).starts_with("neither"), "{none}");
    }
    for junk in [32u8, 64, 128, 255] {
        assert_eq!(words(junk), "an answer that is not one");
    }
}

#[test]
fn frames_come_back_exactly_or_not_at_all() {
    use joyportal_lockscreen::frame::{pack, unpack};
    use joyportal_screen::Frame;
    let frames = vec![
        Frame {
            id: 7,
            key: true,
            capture_us: u64::MAX - 3,
            data: vec![0, 0, 0, 1, 0x67, 9, 9],
        },
        Frame {
            id: 8,
            key: false,
            capture_us: 12,
            data: vec![5; 70_000],
        },
    ];
    let size = (1280, 720);
    let bytes = pack(size, &frames);
    assert_eq!(unpack(&bytes), Some((size, frames.clone())));
    assert_eq!(
        unpack(&pack(size, &frames[..1])),
        Some((size, frames[..1].to_vec()))
    );
    // A picture of no width or no height is none.
    assert_eq!(unpack(&pack((0, 720), &frames)), None);
    assert_eq!(unpack(&pack((1280, 0), &frames)), None);
    // Nothing, cut short anywhere, one byte too many, a key mark that is none, an empty frame: no frames.
    assert_eq!(unpack(&[]), None);
    for cut in [1, 3, 4, 8, 9, 17, 21, 24, bytes.len() - 1] {
        assert_eq!(unpack(&bytes[..cut]), None, "{cut}");
    }
    assert_eq!(unpack(&[&bytes[..], &[0]].concat()), None);
    let mut marked = bytes.clone();
    marked[8] = 2;
    assert_eq!(unpack(&marked), None);
    let empty = pack(
        size,
        &[Frame {
            id: 1,
            key: true,
            capture_us: 0,
            data: vec![],
        }],
    );
    assert_eq!(unpack(&empty), None);
    // Through the carrier whole: packed, cut into sealed pieces, put together, unpacked.
    let mut w = world();
    let mut way = sit(&mut w, 0);
    *w.made.picture.borrow_mut() = Some(bytes.clone());
    let mut got: Vec<u8> = Vec::new();
    loop {
        let answer = w.carry.handle(&[NEXT], 1);
        let piece = way.open(&answer[1..]).unwrap();
        got.extend(&piece[1..]);
        if piece[0] == LAST {
            break;
        }
    }
    assert_eq!(unpack(&got), Some((size, frames)));
}

#[test]
fn the_service_makes_its_key_once_and_keeps_it() {
    let shelf = Shelf::default();
    let key = |shelf: &Shelf| {
        let (secret, public) = store::service_key(shelf).unwrap();
        (*secret.bytes(), public)
    };
    let first = key(&shelf);
    // Both halves as one piece, so that one cannot be there without the other.
    assert_eq!(
        shelf.kept.borrow()[KEY],
        [&first.0[..], &first.1.0].concat()
    );
    // Every later start reads the same one.
    for _ in 0..3 {
        assert_eq!(key(&shelf), first);
    }
    // Lost: a new one, another one. No device's kept half fits it any more.
    shelf.kept.borrow_mut().remove(KEY);
    assert_ne!(key(&shelf), first);

    // Something that is not a key lies there: no key, and it is not written over.
    for wrong in [vec![], vec![1; 32], vec![1; 63], vec![1; 65]] {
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
    // Kept means written and read back the same.
    let mut one = Ticked::default();
    assert!(one.tick(Device {
        key: DeviceId([4; 32]),
        name: "A device".into()
    }));
    assert!(store::keep(&shelf, &one));
    assert_eq!(store::ticked(&shelf), one);
    shelf.forgets.set(true);
    assert!(!store::keep(&shelf, &Ticked::default()));
    shelf.forgets.set(false);
    shelf.kept.borrow_mut().clear();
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
