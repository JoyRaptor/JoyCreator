//! The lock screen from afar between two real engines, with a made-up service and a made-up desktop behind it:
//! nothing of this computer is locked, pressed, pictured or registered.

mod common;

use std::{
    sync::{Arc, Mutex, mpsc},
    time::{Duration, Instant},
};

use common::*;
use joyportal_contract::wire::DeviceId;
use joyportal_engine::{VideoFormat, VideoPicture, VideoSink};
use joyportal_lockscreen::{
    carry::{self, Carry},
    frame,
    guard::{Desktop, Event, Guard, Log, Showing},
    noise::Service,
    press::Press,
    store::{self, Unreadable, Vault},
    ticked::Ticked,
};
use joyportal_screen::Frame;
use serde_json::{Value, json};

#[derive(Default)]
struct Sink {
    formats: Mutex<Vec<(u32, u32)>>,
    pictures: Mutex<Vec<(u32, bool, usize)>>,
}

impl VideoSink for Sink {
    fn started(&self, _: &str, f: &VideoFormat<'_>) {
        self.formats.lock().unwrap().push((f.width, f.height));
    }
    fn picture(&self, _: &str, p: &VideoPicture<'_>) {
        self.pictures.lock().unwrap().push((p.seq, p.key, p.data.len()));
    }
    fn ended(&self, _: &str) {}
}

/// The made-up desktop, for the test to set and to look at.
#[derive(Clone)]
struct Made {
    showing: Arc<Mutex<Showing>>,
    pressed: Arc<Mutex<Vec<Press>>>,
    sign: Arc<Mutex<Option<String>>>,
    picture: Arc<Mutex<Option<Vec<u8>>>>,
}

impl Desktop for Made {
    fn showing(&self) -> Showing {
        *self.showing.lock().unwrap()
    }
    fn press(&self, press: &Press) -> bool {
        self.pressed.lock().unwrap().push(*press);
        true
    }
    fn sign(&self, device: Option<&str>) -> bool {
        *self.sign.lock().unwrap() = device.map(str::to_owned);
        true
    }
    fn picture(&self) -> Option<Vec<u8>> {
        self.picture.lock().unwrap().take()
    }
}

struct Quiet;
impl Log for Quiet {
    fn note(&self, _: Event) {}
}

#[derive(Default)]
struct Shelf(Mutex<std::collections::HashMap<String, Vec<u8>>>);
impl Vault for Shelf {
    fn read(&self, name: &str) -> Result<Option<Vec<u8>>, Unreadable> {
        Ok(self.0.lock().unwrap().get(name).cloned())
    }
    fn write(&self, name: &str, bytes: &[u8]) -> bool {
        self.0.lock().unwrap().insert(name.to_owned(), bytes.to_vec());
        true
    }
}

type Asked = (Vec<u8>, mpsc::Sender<Vec<u8>>);

/// A made-up service: the real carrier and guard on a thread of their own, with a key of their own.
struct Service_ {
    made: Made,
    ask: mpsc::Sender<Asked>,
}

impl Service_ {
    /// Puts one "in" at that device: its shell answers from it.
    fn at(device: &Device) -> Service_ {
        let made = Made {
            showing: Arc::new(Mutex::new(Showing::Person)),
            pressed: Arc::default(),
            sign: Arc::default(),
            picture: Arc::default(),
        };
        let (ask, asked) = mpsc::channel::<Asked>();
        let desk = made.clone();
        std::thread::spawn(move || {
            let shelf = Shelf::default();
            let (secret, public) = store::service_key(&shelf).unwrap();
            let guard = Guard::new(desk, Ticked::default(), Box::new(Service::new(secret)), Box::new(Quiet));
            let mut carry = Carry::new(guard, Box::new(shelf), public);
            let began = Instant::now();
            while let Ok((message, answer)) = asked.recv() {
                let now = began.elapsed().as_millis() as u64;
                let _ = answer.send(carry.handle(&message, now));
            }
        });
        let through = Mutex::new(ask.clone());
        *device.shell.lock_service.lock().unwrap() = Some(Box::new(move |message: &[u8]| {
            let (answer, got) = mpsc::channel();
            through.lock().unwrap().send((message.to_vec(), answer)).ok()?;
            got.recv_timeout(Duration::from_secs(5)).ok()
        }));
        Service_ { made, ask }
    }

    /// The names on its list.
    fn listed(&self) -> Vec<String> {
        let (answer, got) = mpsc::channel();
        self.ask.send((vec![carry::LIST], answer)).unwrap();
        let list = got.recv().unwrap();
        let list = Ticked::from_bytes(&list[1..]).unwrap();
        list.devices().iter().map(|d| d.name.clone()).collect()
    }

    fn show(&self, showing: Showing) {
        *self.made.showing.lock().unwrap() = showing;
    }
}

fn lock_events(n: &Node) -> Vec<Value> {
    let events = n.events.lock().unwrap();
    let ours = events.iter().filter(|e| e["name"] == "lock" || e["name"] == "lockscreen");
    ours.cloned().collect()
}

/// Waits until the newest word about a lock screen is this one.
fn lock_state(n: &Node, state: &str) {
    until(state, || {
        let said = lock_events(n);
        let last = said.iter().rev().find(|e| e["name"] == "lock")?;
        (last["data"]["state"] == state).then_some(())
    });
}

struct Set {
    computer: Device,
    phone: Device,
    screens: Arc<FakeScreens>,
}

fn set() -> Set {
    let (computer, phone) = (Device::new("Desk"), Device::new("Phone"));
    let screens = Arc::new(FakeScreens::default());
    screens.picture_len.store(1000, std::sync::atomic::Ordering::SeqCst);
    *computer.shell.screens.lock().unwrap() = Some(screens.clone());
    Set { computer, phone, screens }
}

#[test]
fn a_paired_phone_types_at_its_computers_lock_screen_and_is_asked_nothing() {
    let s = set();
    let service = Service_::at(&s.computer);
    let (desk, phone) = (s.computer.start(), s.phone.start());
    pair(&desk, &phone);
    let to = phone.other();
    // Paired, but not his own: nothing of it.
    std::thread::sleep(Duration::from_millis(600));
    assert!(service.listed().is_empty());
    mine(&desk, &phone);
    // The keys are swapped by themselves and the device is on the list. Nobody was asked anything.
    until("the phone on the list", || (service.listed() == ["Phone"]).then_some(()));
    assert_eq!(desk.ok("lockscreen", json!({}))["state"], "on");
    let sink = Arc::new(Sink::default());
    phone.engine.set_video_sink(Some(sink.clone()));
    let watch = phone.ok("watch", json!({"to": to, "screen": 0, "width": 1440, "fps": 30}))["watch"].clone();
    phone.event("watch", |d| d["watch"] == watch && d["state"] == "started");
    // His own desktop: no keys under the picture, and none can be pressed.
    phone.refused("lock_key", json!({"to": to, "key": "1"}));
    assert!(service.made.sign.lock().unwrap().is_none());

    // The computer locks.
    service.show(Showing::Lock);
    lock_state(&phone, "open");
    assert_eq!(service.made.sign.lock().unwrap().as_deref(), Some("Phone"));
    for key in ["4", "7", "backspace", "1", "enter"] {
        phone.ok("lock_key", json!({"to": to, "key": key}));
    }
    phone.refused("lock_key", json!({"to": to, "key": "other"}));
    phone.refused("lock_key", json!({"to": to, "key": "47"}));
    until("the keys", || (service.made.pressed.lock().unwrap().len() >= 7).then_some(()));
    let key = |code, down| Press::Key { code, down };
    assert_eq!(
        *service.made.pressed.lock().unwrap(),
        [Press::Text('4'), Press::Text('7'), key(8, true), key(8, false), Press::Text('1'), key(13, true), key(13, false)]
    );
    // A tap on the picture goes to the lock screen and not to the desktop behind it.
    let before = s.computer.shell.pointed.lock().unwrap().len();
    let tap = json!([{"t": "to", "screen": 0, "x": 0.5, "y": 0.25}, {"t": "button", "b": "left", "down": true}]);
    phone.ok("input", json!({"to": to, "ev": tap}));
    until("the tap", || (service.made.pressed.lock().unwrap().len() >= 9).then_some(()));
    let pressed = service.made.pressed.lock().unwrap()[7..].to_vec();
    assert_eq!(pressed, [Press::Point { x: 32768, y: 16384 }, Press::Button { down: true }]);
    assert_eq!(s.computer.shell.pointed.lock().unwrap().len(), before);

    // The picture of the lock screen comes to the same decoder, said with its own size.
    let frames = [
        Frame { id: 1, key: true, capture_us: 5, data: vec![7; 150_000] },
        Frame { id: 2, key: false, capture_us: 6, data: vec![1, 2, 3] },
    ];
    *service.made.picture.lock().unwrap() = Some(frame::pack((1280, 800), &frames));
    until("the lock screen's picture", || {
        let pictures = sink.pictures.lock().unwrap();
        pictures.ends_with(&[(1, true, 150_000), (2, false, 3)]).then_some(())
    });
    assert_eq!(sink.formats.lock().unwrap().last(), Some(&(1280, 800)));

    // He is in. The keys go, the sign goes, and the decoder gets the watch's own picture again, from a picture it
    // can start at.
    let keys = s.screens.keys.load(std::sync::atomic::Ordering::SeqCst);
    service.show(Showing::Person);
    lock_state(&phone, "none");
    until("the sign gone", || service.made.sign.lock().unwrap().is_none().then_some(()));
    until("the watch's own size", || {
        (sink.formats.lock().unwrap().last() == Some(&(1440, 900))).then_some(())
    });
    until("a picture to start at", || {
        (s.screens.keys.load(std::sync::atomic::Ordering::SeqCst) > keys).then_some(())
    });
    until("the watch's own picture", || {
        (sink.pictures.lock().unwrap().last().is_some_and(|p| p.2 == 1000)).then_some(())
    });
    phone.refused("lock_key", json!({"to": to, "key": "1"}));
}

#[test]
fn where_no_service_is_nothing_shows_and_nothing_runs() {
    let s = set();
    let (desk, phone) = (s.computer.start(), s.phone.start());
    pair(&desk, &phone);
    mine(&desk, &phone);
    let to = phone.other();
    let watch = phone.ok("watch", json!({"to": to, "screen": 0, "width": 1440, "fps": 30}))["watch"].clone();
    phone.event("watch", |d| d["watch"] == watch && d["state"] == "started");
    std::thread::sleep(Duration::from_millis(1500));
    // Not one word about a lock screen on either, and no key can be pressed.
    assert_eq!(lock_events(&phone), Vec::<Value>::new());
    assert_eq!(lock_events(&desk), Vec::<Value>::new());
    phone.refused("lock_key", json!({"to": to, "key": "1"}));
    let state = desk.ok("lockscreen", json!({}))["state"].clone();
    assert_eq!(state, if cfg!(windows) { "off" } else { "none" });
    // Turning it on is not done from here: nothing is put into a computer by a command.
    desk.refused("lockscreen", json!({"on": true}));
    // Neither keeps anything about it on disk.
    for device in [&s.computer, &s.phone] {
        assert!(!device.dir.path().join("data").join("lock").exists());
    }
}

#[test]
fn a_locked_computer_without_the_service_says_off_and_takes_no_key() {
    let s = set();
    *s.computer.shell.locked.lock().unwrap() = Some(false);
    let (desk, phone) = (s.computer.start(), s.phone.start());
    pair(&desk, &phone);
    mine(&desk, &phone);
    let to = phone.other();
    std::thread::sleep(Duration::from_millis(1200));
    // Not locked: not one word.
    assert_eq!(lock_events(&phone), Vec::<Value>::new());
    // He locks it. The phone hears "off": locked, and this is not turned on there.
    *s.computer.shell.locked.lock().unwrap() = Some(true);
    lock_state(&phone, "off");
    phone.refused("lock_key", json!({"to": to, "key": "1"}));
    // A live screen that starts hears it again, though nothing changed.
    let before = lock_events(&phone).len();
    let sink = Arc::new(Sink::default());
    phone.engine.set_video_sink(Some(sink.clone()));
    let watch = phone.ok("watch", json!({"to": to, "screen": 0, "width": 1440, "fps": 30}))["watch"].clone();
    phone.event("watch", |d| d["watch"] == watch && d["state"] == "started");
    until("said again", || (lock_events(&phone).len() > before).then_some(()));
    lock_state(&phone, "off");
    // The watch's own picture goes on: nothing sits there.
    let seen = sink.pictures.lock().unwrap().len();
    until("the watch's picture", || (sink.pictures.lock().unwrap().len() > seen).then_some(()));
    // Unlocked again.
    *s.computer.shell.locked.lock().unwrap() = Some(false);
    lock_state(&phone, "none");
    assert_eq!(lock_events(&desk), Vec::<Value>::new());
    assert!(!s.computer.dir.path().join("data").join("lock").exists());
}

#[test]
fn a_device_that_is_no_longer_his_own_is_off_the_list_at_once_also_while_locked() {
    let s = set();
    let service = Service_::at(&s.computer);
    let (desk, phone) = (s.computer.start(), s.phone.start());
    pair(&desk, &phone);
    mine(&desk, &phone);
    let (to, id) = (phone.other(), desk.other());
    until("the phone on the list", || (service.listed() == ["Phone"]).then_some(()));
    let watch = phone.ok("watch", json!({"to": to, "screen": 0, "width": 1440, "fps": 30}))["watch"].clone();
    phone.event("watch", |d| d["watch"] == watch && d["state"] == "started");
    service.show(Showing::Lock);
    lock_state(&phone, "open");
    // He takes "mine" away on the computer while the phone sits at its lock screen.
    desk.ok("set_mine", json!({"id": id, "mine": false}));
    until("off the list", || service.listed().is_empty().then_some(()));
    until("the sign gone", || service.made.sign.lock().unwrap().is_none().then_some(()));
    let pressed = service.made.pressed.lock().unwrap().len();
    let _ = phone.ask("lock_key", json!({"to": to, "key": "1"}));
    std::thread::sleep(Duration::from_millis(500));
    assert_eq!(service.made.pressed.lock().unwrap().len(), pressed);
    // Given back at the lock screen, it is not brought: only when the screen is unlocked.
    desk.ok("set_mine", json!({"id": id, "mine": true}));
    // The live screen ended with "mine"; he opens it again. The phone hears "later": unlock it there once,
    // then it works from here. No key lands.
    let again = || {
        until("the live screen again", || {
            let watch = phone.ask("watch", json!({"to": to, "screen": 0, "width": 1440, "fps": 30}));
            (watch["ok"] == true).then_some(())
        });
    };
    again();
    lock_state(&phone, "later");
    let _ = phone.ask("lock_key", json!({"to": to, "key": "1"}));
    std::thread::sleep(Duration::from_millis(1200));
    lock_state(&phone, "later");
    assert!(service.listed().is_empty());
    assert_eq!(service.made.pressed.lock().unwrap().len(), pressed);
    service.show(Showing::Person);
    until("on the list again", || (service.listed() == ["Phone"]).then_some(()));
    lock_state(&phone, "none");
    // Locked again, it works from the phone with nothing done on it.
    service.show(Showing::Lock);
    lock_state(&phone, "open");
}

#[test]
fn a_stranger_on_the_list_is_taken_off_and_said_in_one_quiet_line() {
    let s = set();
    let service = Service_::at(&s.computer);
    // Something of his put a key on the list that Portal never knew.
    let (answer, got) = mpsc::channel();
    let stranger = [&[carry::ENROL][..], &DeviceId([3; 32]).0, b"Somebody"].concat();
    service.ask.send((stranger, answer)).unwrap();
    assert_eq!(got.recv().unwrap(), [carry::OK]);
    assert_eq!(service.listed(), ["Somebody"]);
    // Portal starts: the list is set right before any device is there.
    let desk = s.computer.start();
    until("off the list", || service.listed().is_empty().then_some(()));
    let said = desk.event("lockscreen", |d| d["unknown"].is_array());
    assert_eq!(said["unknown"], json!(["Somebody"]));
}

#[test]
fn one_that_is_not_his_any_more_is_off_the_list_at_once_whoever_said_so() {
    let (pc, phone, tablet) = (Device::new("Desk"), Device::new("Phone"), Device::new("Tablet"));
    let service = Service_::at(&pc);
    let (desk, np, nt) = (pc.start(), phone.start(), tablet.start());
    let id = |n: &Node, name: &str| {
        until(name, || n.devices().into_iter().find(|d| d["name"] == name && d["state"] == "online"))["id"].clone()
    };
    let join = |a: &Node, a_name: &str, b: &Node, b_name: &str| {
        for n in [a, b] {
            n.events.lock().unwrap().clear();
        }
        pair(a, b);
        let (at_b, at_a) = (id(a, b_name), id(b, a_name));
        a.ok("set_mine", json!({"id": at_b, "mine": true}));
        b.ok("set_mine", json!({"id": at_a, "mine": true}));
    };
    let listed = |names: &[&str]| {
        until("the list", || {
            let mut now = service.listed();
            now.sort();
            (now == names).then_some(())
        });
    };
    join(&desk, "Desk", &np, "Phone");
    listed(&["Phone"]);
    // Brought by the phone, and on the list by itself.
    join(&np, "Phone", &nt, "Tablet");
    listed(&["Phone", "Tablet"]);
    // The phone says that the tablet is a guest: the desk hears it.
    let at_phone = id(&np, "Tablet");
    np.ok("demote", json!({"id": at_phone}));
    listed(&["Phone"]);
    np.ok("set_mine", json!({"id": at_phone, "mine": true}));
    listed(&["Phone", "Tablet"]);
    // Removed everywhere on the phone.
    np.ok("forget", json!({"id": at_phone, "everywhere": true}));
    listed(&["Phone"]);
    // A guest from now on, said here, of one that stays paired.
    desk.ok("demote", json!({"id": id(&desk, "Phone")}));
    listed(&[]);
    // And his own again.
    desk.ok("set_mine", json!({"id": id(&desk, "Phone"), "mine": true}));
    listed(&["Phone"]);
}
