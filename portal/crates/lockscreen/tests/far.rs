//! The whole way with nothing real: a device's end, Portal's end, the carrier and the guard, a made-up
//! desktop and made-up places to keep things. No pipe, no service, no Windows.

use joyportal_contract::wire::DeviceId;
use joyportal_lockscreen::carry::{self, Carry};
use joyportal_lockscreen::frame;
use joyportal_lockscreen::guard::{Desktop, Event, Guard, Log, Refused, Showing};
use joyportal_lockscreen::noise::Service;
use joyportal_lockscreen::phone::{self, Piece, Pin, Sitting};
use joyportal_lockscreen::portal::{self, BEGIN, Carrier, KEY, KNOCK, Link, STATE, TAKE, Tidied};
use joyportal_lockscreen::press::{Ask, Press};
use joyportal_lockscreen::store::{self, Unreadable, Vault};
use joyportal_lockscreen::ticked::{Device, Ticked};
use joyportal_screen::Frame;
use std::cell::{Cell, RefCell};
use std::collections::HashMap;
use std::rc::Rc;

#[derive(Default)]
struct Shelf(RefCell<HashMap<String, Vec<u8>>>, Cell<bool>);
impl Vault for Shelf {
    fn read(&self, name: &str) -> Result<Option<Vec<u8>>, Unreadable> {
        Ok(self.0.borrow().get(name).cloned())
    }
    fn write(&self, name: &str, bytes: &[u8]) -> bool {
        if self.1.get() {
            return false;
        }
        self.0.borrow_mut().insert(name.to_owned(), bytes.to_vec());
        true
    }
}
struct Shared(Rc<Shelf>);
impl Vault for Shared {
    fn read(&self, name: &str) -> Result<Option<Vec<u8>>, Unreadable> {
        self.0.read(name)
    }
    fn write(&self, name: &str, bytes: &[u8]) -> bool {
        self.0.write(name, bytes)
    }
}

#[derive(Clone)]
struct Made {
    showing: Rc<Cell<Showing>>,
    pressed: Rc<RefCell<Vec<Press>>>,
    sign: Rc<RefCell<Option<String>>>,
    picture: Rc<RefCell<Option<Vec<u8>>>>,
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
        self.picture.borrow_mut().take()
    }
}
struct Quiet;
impl Log for Quiet {
    fn note(&self, _: Event) {}
}

/// The computer: a service with an empty list behind a way that counts what goes over it.
struct Computer {
    carry: RefCell<Carry<Made>>,
    made: Made,
    now: Cell<u64>,
    /// With this off, there is no service: every ask comes back with nothing.
    there: Cell<bool>,
    /// The first byte of everything that was asked.
    asked: RefCell<Vec<u8>>,
}
impl Link for Computer {
    fn ask(&self, message: &[u8]) -> Option<Vec<u8>> {
        if !self.there.get() {
            return None;
        }
        self.asked.borrow_mut().push(message[0]);
        Some(self.carry.borrow_mut().handle(message, self.now.get()))
    }
}
fn computer() -> Computer {
    let shelf = Rc::new(Shelf::default());
    let (service, public) = store::service_key(shelf.as_ref()).unwrap();
    let made = Made {
        showing: Rc::new(Cell::new(Showing::Person)),
        pressed: Rc::default(),
        sign: Rc::default(),
        picture: Rc::default(),
    };
    let guard = Guard::new(
        made.clone(),
        Ticked::default(),
        Box::new(Service::new(service)),
        Box::new(Quiet),
    );
    Computer {
        carry: RefCell::new(Carry::new(guard, Box::new(Shared(shelf)), public)),
        made,
        now: Cell::new(0),
        there: Cell::new(true),
        asked: RefCell::default(),
    }
}
impl Computer {
    fn listed(&self) -> Vec<String> {
        let list = self.carry.borrow_mut().guard().ticked().clone();
        list.devices().iter().map(|d| d.name.clone()).collect()
    }
}

/// A device: its place to keep things, and what it calls the computer.
struct Phone {
    shelf: Shelf,
    key: DeviceId,
    name: &'static str,
}
const COMPUTER: DeviceId = DeviceId([9; 32]);
fn a_phone(name: &'static str) -> Phone {
    let shelf = Shelf::default();
    let (_, key) = phone::mine(&shelf).unwrap();
    Phone { shelf, key, name }
}
impl Phone {
    fn device(&self) -> Device {
        Device {
            key: self.key,
            name: portal::name_for(self.name),
        }
    }
    /// Everything a device does to sit down, through Portal's end alone.
    fn sit(&self, pc: &Computer, carrier: &mut Carrier) -> (Sitting, Result<(), u8>) {
        let service = phone::pinned(&self.shelf, &COMPUTER).unwrap();
        let (secret, _) = phone::mine(&self.shelf).unwrap();
        let mut sitting = Sitting::new(secret, service);
        let number = carrier.step(pc, Some(&self.key), KNOCK, &[]);
        let first = sitting.number(&number).unwrap();
        let answer = carrier.step(pc, Some(&self.key), BEGIN, &first);
        let how = sitting.begun(&answer);
        (sitting, how)
    }
}

#[test]
fn a_paired_device_types_at_the_lock_screen_and_was_asked_nothing() {
    let pc = computer();
    let mut carrier = Carrier::new();
    let phone = a_phone("The phone");
    // The key swap, on his own unlocked desktop, by itself: the device's key goes, the service's comes
    // and is held to.
    assert_eq!(
        portal::tidy(&pc, &[phone.device()], &[phone.key]),
        Some(Tidied::default())
    );
    let service = portal::who(&pc).unwrap();
    assert_eq!(
        phone::pin(&phone.shelf, &COMPUTER, &service),
        Some(Pin::First)
    );
    assert_eq!(pc.listed(), ["The phone"]);
    // Nobody may sit while it is his own desktop.
    assert_eq!(carrier.step(&pc, Some(&phone.key), STATE, &[]), [3]);
    let (_, how) = phone.sit(&pc, &mut carrier);
    assert_eq!(how, Err(carry::why_byte(Refused::NotLocked)));
    assert_eq!(phone::word(Some(3), Some(how), false), "none");
    // It locks.
    pc.made.showing.set(Showing::Lock);
    assert_eq!(carrier.step(&pc, Some(&phone.key), STATE, &[]), [1]);
    let (mut sitting, how) = phone.sit(&pc, &mut carrier);
    assert_eq!(how, Ok(()));
    assert_eq!(phone::word(Some(1), Some(how), false), "open");
    assert_eq!(pc.made.sign.borrow().as_deref(), Some("The phone"));
    // The keys under the picture.
    for name in ["4", "7", "backspace", "1", "enter"] {
        for ask in phone::key(name).unwrap() {
            pc.now.set(pc.now.get() + 200);
            let sealed = sitting.say(&ask).unwrap();
            assert_eq!(
                carrier.step(&pc, Some(&phone.key), TAKE, &sealed),
                [carry::OK]
            );
        }
    }
    let key = |code, down| Press::Key { code, down };
    assert_eq!(
        *pc.made.pressed.borrow(),
        [
            Press::Text('4'),
            Press::Text('7'),
            key(8, true),
            key(8, false),
            Press::Text('1'),
            key(13, true),
            key(13, false)
        ]
    );
    // The picture: frames in, the same frames out, in pieces.
    let frames = vec![
        Frame {
            id: 1,
            key: true,
            capture_us: 5,
            data: vec![7; 150_000],
        },
        Frame {
            id: 2,
            key: false,
            capture_us: 6,
            data: vec![1, 2, 3],
        },
    ];
    *pc.made.picture.borrow_mut() = Some(frame::pack((1280, 720), &frames));
    let mut pieces = 0;
    let got = loop {
        pieces += 1;
        match sitting.piece(&carrier.piece(&pc, Some(&phone.key))) {
            Piece::More => {}
            other => break other,
        }
    };
    assert_eq!(got, Piece::Frames((1280, 720), frames));
    assert!(pieces > 2);
    assert_eq!(
        sitting.piece(&carrier.piece(&pc, Some(&phone.key))),
        Piece::Nothing
    );
    // He is in: the sitting is over by itself, and the device is told.
    pc.made.showing.set(Showing::Person);
    pc.now.set(pc.now.get() + 300);
    assert_eq!(
        sitting.piece(&carrier.piece(&pc, Some(&phone.key))),
        Piece::Over
    );
    assert!(!sitting.open());
    assert_eq!(*pc.made.sign.borrow(), None);
}

#[test]
fn portals_list_is_the_source() {
    let pc = computer();
    let (phone, tablet, old) = (
        a_phone("The phone"),
        a_phone("The tablet"),
        a_phone("Old phone"),
    );
    let known = [phone.key, tablet.key, old.key];
    let all = [phone.device(), tablet.device(), old.device()];
    assert_eq!(portal::tidy(&pc, &all, &known), Some(Tidied::default()));
    assert_eq!(pc.listed(), ["The phone", "The tablet", "Old phone"]);
    // Nothing to do: nothing is asked of the service but the list.
    pc.asked.borrow_mut().clear();
    assert_eq!(portal::tidy(&pc, &all, &known), Some(Tidied::default()));
    assert_eq!(*pc.asked.borrow(), [carry::LIST]);
    // He takes control away from one and renames another, at the lock screen: the one goes at once,
    // the new name waits until it is unlocked.
    pc.made.showing.set(Showing::Lock);
    let renamed = Device {
        key: tablet.key,
        name: "Drawing tablet".into(),
    };
    let found = portal::tidy(&pc, &[phone.device(), renamed.clone()], &known).unwrap();
    assert_eq!(
        found,
        Tidied {
            strangers: vec![],
            waiting: true
        }
    );
    assert_eq!(pc.listed(), ["The phone", "The tablet"]);
    pc.made.showing.set(Showing::Person);
    let found = portal::tidy(&pc, &[phone.device(), renamed], &known).unwrap();
    assert_eq!(found, Tidied::default());
    assert_eq!(pc.listed(), ["The phone", "Drawing tablet"]);
    // Something Portal never knew is on the list (another program of his put it there): off, and said.
    let stranger = a_phone("Somebody");
    let message = [&[carry::ENROL][..], &stranger.key.0, b"Somebody"].concat();
    assert_eq!(pc.ask(&message), Some(vec![carry::OK]));
    let found = portal::tidy(&pc, &[phone.device()], &known).unwrap();
    assert_eq!(
        found,
        Tidied {
            strangers: vec!["Somebody".into()],
            waiting: false
        }
    );
    assert_eq!(pc.listed(), ["The phone"]);
    // A device removed while it sits is sent away at once.
    pc.made.showing.set(Showing::Lock);
    let service = portal::who(&pc).unwrap();
    assert_eq!(
        phone::pin(&phone.shelf, &COMPUTER, &service),
        Some(Pin::First)
    );
    let mut carrier = Carrier::new();
    let (mut sitting, how) = phone.sit(&pc, &mut carrier);
    assert_eq!(how, Ok(()));
    assert!(portal::remove(&pc, &phone.key));
    carrier.left(&phone.key);
    let sealed = sitting.say(&Ask::Here).unwrap();
    assert_ne!(
        carrier.step(&pc, Some(&phone.key), TAKE, &sealed),
        [carry::OK]
    );
    assert_eq!(*pc.made.sign.borrow(), None);
    assert!(pc.listed().is_empty());
}

#[test]
fn names_are_made_fit_for_the_sign() {
    assert_eq!(portal::name_for("  The phone \u{7}\n"), "The phone");
    assert_eq!(portal::name_for(""), "A device");
    assert_eq!(portal::name_for("\u{1b}[2J"), "[2J");
    let long = portal::name_for(&"n".repeat(300));
    assert_eq!(long.chars().count(), 40);
    for name in ["  The phone \u{7}\n", "", &"é ".repeat(90), "\t"] {
        let mut list = Ticked::default();
        assert!(list.tick(Device {
            key: DeviceId([1; 32]),
            name: portal::name_for(name)
        }));
    }
}

#[test]
fn where_no_service_is_nothing_happens_at_all() {
    let pc = computer();
    pc.there.set(false);
    let phone = a_phone("The phone");
    assert_eq!(portal::who(&pc), None);
    assert_eq!(portal::showing(&pc), None);
    assert_eq!(portal::tidy(&pc, &[phone.device()], &[phone.key]), None);
    assert!(!portal::remove(&pc, &phone.key));
    let mut carrier = Carrier::new();
    for what in [KEY, STATE, KNOCK, BEGIN, TAKE, 0, 200] {
        assert!(
            carrier
                .step(&pc, Some(&phone.key), what, &[1, 2, 3])
                .is_empty()
        );
        assert!(carrier.step(&pc, Some(&phone.key), what, &[]).is_empty());
    }
    assert!(carrier.piece(&pc, Some(&phone.key)).is_empty());
    assert_eq!(phone::word(None, None, false), "none");
    assert_eq!(phone::word(None, Some(Ok(())), true), "none");
}

#[test]
fn a_device_can_ask_portal_for_nothing_but_its_own_few_steps() {
    let pc = computer();
    let (phone, other) = (a_phone("The phone"), a_phone("The tablet"));
    portal::tidy(
        &pc,
        &[phone.device(), other.device()],
        &[phone.key, other.key],
    )
    .unwrap();
    let service = portal::who(&pc).unwrap();
    for p in [&phone, &other] {
        assert_eq!(phone::pin(&p.shelf, &COMPUTER, &service), Some(Pin::First));
    }
    pc.made.showing.set(Showing::Lock);
    let mut carrier = Carrier::new();
    // A device Portal holds no key for (a guest, one without control) gets nothing and reaches nothing.
    pc.asked.borrow_mut().clear();
    for what in 0..=255 {
        assert!(carrier.step(&pc, None, what, &[1; 40]).is_empty());
        assert!(carrier.step(&pc, None, what, &[]).is_empty());
    }
    assert!(carrier.piece(&pc, None).is_empty());
    assert!(pc.asked.borrow().is_empty());
    // An own device reaches only: what shows, a number, a handshake, a sealed message, a piece. Never
    // the list, a key, a removal or the picture question, whatever it sends.
    for what in 0..=255 {
        carrier.step(&pc, Some(&phone.key), what, &[]);
        carrier.step(
            &pc,
            Some(&phone.key),
            what,
            &[&[what][..], &other.key.0, b"Mine now"].concat(),
        );
    }
    carrier.piece(&pc, Some(&phone.key));
    let reached: std::collections::BTreeSet<u8> = pc.asked.borrow().iter().copied().collect();
    assert_eq!(
        reached.into_iter().collect::<Vec<_>>(),
        [carry::SHOWING, carry::KNOCK, carry::BEGIN]
    );
    assert_eq!(pc.listed(), ["The phone", "The tablet"]);
    // It cannot sit down as another device: the handshake goes under the key Portal holds for it.
    let (secret, _) = phone::mine(&other.shelf).unwrap();
    let mut as_other = Sitting::new(secret, service);
    let number = carrier.step(&pc, Some(&phone.key), KNOCK, &[]);
    let first = as_other.number(&number).unwrap();
    let answer = carrier.step(&pc, Some(&phone.key), BEGIN, &first);
    assert_eq!(
        as_other.begun(&answer),
        Err(carry::why_byte(Refused::Handshake))
    );
    // While one sits, another gets none of its picture and none of its sealed messages are passed on.
    let (mut sitting, how) = phone.sit(&pc, &mut carrier);
    assert_eq!(how, Ok(()));
    *pc.made.picture.borrow_mut() = Some(frame::pack(
        (64, 64),
        &[Frame {
            id: 1,
            key: true,
            capture_us: 0,
            data: vec![1],
        }],
    ));
    assert!(carrier.piece(&pc, Some(&other.key)).is_empty());
    let sealed = sitting.say(&Ask::Here).unwrap();
    assert!(
        carrier
            .step(&pc, Some(&other.key), TAKE, &sealed)
            .is_empty()
    );
    assert_eq!(
        carrier.step(&pc, Some(&phone.key), TAKE, &sealed),
        [carry::OK]
    );
    assert!(matches!(
        sitting.piece(&carrier.piece(&pc, Some(&phone.key))),
        Piece::Frames(..)
    ));
    // The other one trying to sit is told that someone does.
    let (_, how) = other.sit(&pc, &mut carrier);
    assert_eq!(phone::word(Some(1), Some(how), false), "taken");
}

#[test]
fn the_device_holds_to_the_first_service_key() {
    let phone = a_phone("The phone");
    let (first, second) = (DeviceId([4; 32]), DeviceId([5; 32]));
    assert_eq!(phone::pinned(&phone.shelf, &COMPUTER), None);
    assert_eq!(
        phone::pin(&phone.shelf, &COMPUTER, &first),
        Some(Pin::First)
    );
    assert_eq!(phone::pin(&phone.shelf, &COMPUTER, &first), Some(Pin::Same));
    // Another key from the same computer is not taken, and the first one stays.
    assert_eq!(
        phone::pin(&phone.shelf, &COMPUTER, &second),
        Some(Pin::Changed)
    );
    assert_eq!(phone::pinned(&phone.shelf, &COMPUTER), Some(first));
    // Another computer is another matter.
    assert_eq!(
        phone::pin(&phone.shelf, &DeviceId([8; 32]), &second),
        Some(Pin::First)
    );
    // Removing the computer lets its key go; pairing again starts afresh.
    assert!(phone::forget(&phone.shelf, &COMPUTER));
    assert_eq!(phone::pinned(&phone.shelf, &COMPUTER), None);
    assert_eq!(
        phone::pin(&phone.shelf, &COMPUTER, &second),
        Some(Pin::First)
    );
    // A key that cannot be kept is not used.
    let cannot = a_phone("The tablet");
    cannot.shelf.1.set(true);
    assert_eq!(phone::pin(&cannot.shelf, &COMPUTER, &first), None);
    assert_eq!(phone::pinned(&cannot.shelf, &COMPUTER), None);
    // The device's own key is made once and is the same ever after.
    let (_, again) = phone::mine(&phone.shelf).unwrap();
    assert_eq!(again, phone.key);
    // A sitting against a service key that is not the service's own never opens.
    let pc = computer();
    portal::tidy(&pc, &[phone.device()], &[phone.key]).unwrap();
    pc.made.showing.set(Showing::Lock);
    let mut carrier = Carrier::new();
    let (secret, _) = phone::mine(&phone.shelf).unwrap();
    let mut sitting = Sitting::new(secret, second);
    let number = carrier.step(&pc, Some(&phone.key), KNOCK, &[]);
    let first = sitting.number(&number).unwrap();
    assert!(
        sitting
            .begun(&carrier.step(&pc, Some(&phone.key), BEGIN, &first))
            .is_err()
    );
    assert!(!sitting.open());
    assert_eq!(*pc.made.sign.borrow(), None);
}

#[test]
fn the_keys_and_the_words() {
    assert_eq!(phone::key("7"), Some(vec![Ask::Press(Press::Text('7'))]));
    assert_eq!(phone::key("é"), Some(vec![Ask::Press(Press::Text('é'))]));
    assert_eq!(phone::key("enter").unwrap().len(), 2);
    for none in ["", "12", "other", "Enter", "\n", "\u{8}", "delete"] {
        assert_eq!(phone::key(none), None, "{none:?}");
    }
    let why = |r| Some(Err(carry::why_byte(r)));
    assert_eq!(phone::word(Some(1), Some(Ok(())), false), "open");
    assert_eq!(phone::word(Some(1), why(Refused::Busy), false), "taken");
    assert_eq!(
        phone::word(Some(1), why(Refused::NotTicked), false),
        "later"
    );
    assert_eq!(phone::word(Some(1), why(Refused::NoSign), false), "lost");
    assert_eq!(phone::word(Some(1), Some(Err(0)), false), "lost");
    assert_eq!(phone::word(Some(1), None, true), "quiet");
    // Locked where no service is: "off", whatever else.
    assert_eq!(
        phone::word(Some(portal::LOCKED_NO_SERVICE), Some(Ok(())), true),
        "off"
    );
    assert_eq!(
        phone::word(Some(portal::LOCKED_NO_SERVICE), None, false),
        "off"
    );
    assert_eq!(phone::word(Some(1), None, false), "none");
    assert_eq!(phone::word(Some(2), Some(Ok(())), false), "asking");
    // Unlocked, or Windows does not say: nothing to show, whatever went before.
    for showing in [Some(0), Some(3), None] {
        assert_eq!(phone::word(showing, Some(Ok(())), true), "none");
    }
}
