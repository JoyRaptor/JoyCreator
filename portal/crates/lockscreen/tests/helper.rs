//! The service and its helper talking over real pipes, with a made-up desktop on the helper's side.

use joyportal_lockscreen::guard::{Desktop, Showing};
use joyportal_lockscreen::helper::{Remote, WhileLocked, run};
use joyportal_lockscreen::press::Press;
use std::io::{PipeReader, PipeWriter, Read, Write};
use std::sync::{Arc, Mutex};
use std::thread::JoinHandle;

#[derive(Clone)]
struct Made {
    showing: Arc<Mutex<Showing>>,
    pressed: Arc<Mutex<Vec<Press>>>,
    sign: Arc<Mutex<Option<String>>>,
    can_sign: Arc<Mutex<bool>>,
    picture: Arc<Mutex<Option<Vec<u8>>>>,
}

impl Made {
    fn new() -> Made {
        Made {
            showing: Arc::new(Mutex::new(Showing::Lock)),
            pressed: Arc::default(),
            sign: Arc::default(),
            can_sign: Arc::new(Mutex::new(true)),
            picture: Arc::default(),
        }
    }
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
        if device.is_some() && !*self.can_sign.lock().unwrap() {
            return false;
        }
        *self.sign.lock().unwrap() = device.map(str::to_owned);
        true
    }
    fn picture(&self) -> Option<Vec<u8>> {
        self.picture.lock().unwrap().take()
    }
    fn probe(&self) -> u8 {
        0b1_1111
    }
}

/// A helper on its own thread, and the service's end of it.
fn pair(made: &Made) -> (Remote<PipeReader, PipeWriter>, PipeWriter, JoinHandle<()>) {
    let (helper_in, service_out) = std::io::pipe().unwrap();
    let (service_in, helper_out) = std::io::pipe().unwrap();
    let desk = made.clone();
    let helper = std::thread::spawn(move || run(&desk, helper_in, helper_out).unwrap());
    let raw = service_out.try_clone().unwrap();
    (Remote::new(service_in, service_out), raw, helper)
}

const KEY: Press = Press::Key {
    code: 0x31,
    down: true,
};

#[test]
fn the_service_sees_and_presses_through_the_helper() {
    let made = Made::new();
    let (remote, raw, helper) = pair(&made);
    assert_eq!(remote.showing(), Showing::Lock);
    assert!(remote.press(&KEY));
    assert!(remote.press(&Press::Text('é')));
    assert_eq!(*made.pressed.lock().unwrap(), [KEY, Press::Text('é')]);
    assert!(remote.sign(Some("The phone")));
    assert_eq!(made.sign.lock().unwrap().as_deref(), Some("The phone"));
    assert_eq!(remote.picture(), None);
    let big: Vec<u8> = (0..300_000).map(|i| (i % 253) as u8).collect();
    *made.picture.lock().unwrap() = Some(big.clone());
    assert_eq!(remote.picture(), Some(big));
    assert!(remote.sign(None));
    assert_eq!(*made.sign.lock().unwrap(), None);
    // The picture question is answered at the lock screen, and nowhere else.
    assert_eq!(remote.probe(), 0b1_1111);
    for showing in [Showing::PermissionBox, Showing::Person, Showing::Unknown] {
        *made.showing.lock().unwrap() = showing;
        assert_eq!(remote.showing(), showing);
        assert_eq!(remote.probe(), 0);
    }
    drop((remote, raw));
    helper.join().unwrap();
}

#[test]
fn the_helper_looks_for_itself_before_it_presses_shows_or_gives_a_picture() {
    for showing in [Showing::PermissionBox, Showing::Person, Showing::Unknown] {
        let made = Made::new();
        let (remote, raw, helper) = pair(&made);
        *made.showing.lock().unwrap() = showing;
        *made.picture.lock().unwrap() = Some(vec![1, 2, 3]);
        // The service is mistaken, or something else holds its end: the helper still does not.
        assert!(!remote.press(&KEY), "{showing:?}");
        assert!(!remote.sign(Some("The phone")));
        assert_eq!(remote.picture(), None);
        assert!(made.pressed.lock().unwrap().is_empty());
        assert_eq!(*made.sign.lock().unwrap(), None);
        assert!(made.picture.lock().unwrap().is_some());
        // Taking the sign away is always done.
        assert!(remote.sign(None));
        drop((remote, raw));
        helper.join().unwrap();
    }
    // A sign that cannot be shown is said, not passed over.
    let made = Made::new();
    let (remote, raw, helper) = pair(&made);
    *made.can_sign.lock().unwrap() = false;
    assert!(!remote.sign(Some("The phone")));
    drop((remote, raw));
    helper.join().unwrap();
}

#[test]
fn the_helper_does_nothing_it_was_not_asked_in_the_few_words_there_are() {
    let made = Made::new();
    let (helper_in, mut service_out) = std::io::pipe().unwrap();
    let (mut service_in, helper_out) = std::io::pipe().unwrap();
    let desk = made.clone();
    let helper = std::thread::spawn(move || run(&desk, helper_in, helper_out).unwrap());
    let mut ask = |message: &[u8]| {
        service_out
            .write_all(&(message.len() as u32).to_be_bytes())
            .unwrap();
        service_out.write_all(message).unwrap();
        let mut len = [0u8; 4];
        service_in.read_exact(&mut len).unwrap();
        let mut answer = vec![0; u32::from_be_bytes(len) as usize];
        service_in.read_exact(&mut answer).unwrap();
        answer
    };
    for junk in [
        &[][..],
        &[0],
        &[9, 1, 2],
        // What is showing and the picture take nothing after them.
        &[1, 1],
        &[4, 0],
        // A press that is not exactly a press, or is one of the other kinds of message a device sends.
        &[2],
        &[2, 1, 0, 0x31],
        &[2, 0],
        &[2, 6],
        // A name that is not text.
        &[3, 0xff, 0xfe],
    ] {
        let answer = ask(junk);
        assert!(answer.is_empty() || answer == [0], "{junk:?} -> {answer:?}");
    }
    assert!(made.pressed.lock().unwrap().is_empty());
    assert_eq!(*made.sign.lock().unwrap(), None);
    // It still answers properly after all that.
    assert_eq!(ask(&[1]), [1]);
    drop(ask);
    drop(service_out);
    helper.join().unwrap();
}

#[test]
fn a_helper_that_is_gone_reads_as_not_said_and_its_sign_goes_when_the_service_does() {
    // The helper dies: the service's end says "not said" from then on and does not hang.
    let made = Made::new();
    let (helper_in, service_out) = std::io::pipe().unwrap();
    let (service_in, helper_out) = std::io::pipe().unwrap();
    let remote = Remote::new(service_in, service_out);
    drop((helper_in, helper_out));
    assert_eq!(remote.showing(), Showing::Unknown);
    assert!(!remote.alive());
    assert!(!remote.press(&KEY) && !remote.sign(Some("x")) && remote.picture().is_none());

    // The service dies with the sign up: the helper takes it down and ends.
    let (remote, raw, helper) = pair(&made);
    assert!(remote.sign(Some("The phone")));
    drop((remote, raw));
    helper.join().unwrap();
    assert_eq!(*made.sign.lock().unwrap(), None);

    // A helper that answers nonsense: not said, not locked, not pressed.
    let (mut helper_in, service_out) = std::io::pipe().unwrap();
    let (service_in, mut helper_out) = std::io::pipe().unwrap();
    let liar = std::thread::spawn(move || {
        let mut buf = [0u8; 5];
        helper_in.read_exact(&mut buf).unwrap();
        helper_out.write_all(&[0, 0, 0, 2, 1, 1]).unwrap();
        helper_in.read_exact(&mut buf[..4]).unwrap();
        helper_out.write_all(&[0xff, 0xff, 0xff, 0xff]).unwrap();
    });
    let remote = Remote::new(service_in, service_out);
    assert_eq!(remote.showing(), Showing::Unknown);
    assert_eq!(remote.showing(), Showing::Unknown);
    assert!(!remote.alive());
    liar.join().unwrap();
}

/// A made-up helper that says when it is ended.
struct Counted {
    made: Made,
    ended: Arc<Mutex<u32>>,
}
impl Desktop for Counted {
    fn showing(&self) -> Showing {
        self.made.showing()
    }
    fn press(&self, press: &Press) -> bool {
        self.made.press(press)
    }
    fn sign(&self, device: Option<&str>) -> bool {
        self.made.sign(device)
    }
}
impl Drop for Counted {
    fn drop(&mut self) {
        *self.ended.lock().unwrap() += 1;
    }
}

#[test]
fn the_helper_is_there_only_while_the_screen_is_locked() {
    let made = Made::new();
    let locked = Arc::new(Mutex::new(Some(false)));
    let (started, ended) = (Arc::new(Mutex::new(0u32)), Arc::new(Mutex::new(0u32)));
    let can_start = Arc::new(Mutex::new(true));
    let desk = {
        let (locked, made, started, ended, can_start) = (
            locked.clone(),
            made.clone(),
            started.clone(),
            ended.clone(),
            can_start.clone(),
        );
        WhileLocked::new(
            Box::new(move || *locked.lock().unwrap()),
            Box::new(move || {
                *started.lock().unwrap() += 1;
                can_start.lock().unwrap().then(|| Counted {
                    made: made.clone(),
                    ended: ended.clone(),
                })
            }),
            std::time::Duration::from_millis(150),
        )
    };
    let counts = || (*started.lock().unwrap(), *ended.lock().unwrap());

    // He is working: no helper, however often it is asked, and nothing can be pressed or shown.
    for _ in 0..5 {
        assert_eq!(desk.showing(), Showing::Person);
    }
    assert!(!desk.press(&KEY) && !desk.sign(Some("The phone")) && desk.sign(None));
    assert_eq!(counts(), (0, 0));
    assert!(!desk.running());

    // Locked: one helper, started by the first ask and kept.
    *locked.lock().unwrap() = Some(true);
    for _ in 0..5 {
        assert_eq!(desk.showing(), Showing::Lock);
    }
    assert_eq!(counts(), (1, 0));
    assert!(desk.press(&KEY) && desk.sign(Some("The phone")));

    // Unlocked, or Windows does not say: the helper is ended by the very next ask.
    for (word, reads) in [(Some(false), Showing::Person), (None, Showing::Unknown)] {
        *locked.lock().unwrap() = word;
        assert_eq!(desk.showing(), reads);
        assert!(!desk.running());
        assert!(!desk.press(&KEY) && !desk.sign(Some("The phone")));
        *locked.lock().unwrap() = Some(true);
        assert_eq!(desk.showing(), Showing::Lock);
    }
    assert_eq!(counts(), (3, 2));
    assert_eq!(made.pressed.lock().unwrap().len(), 1);

    // A helper that does not know where it is is not kept, and one that will not start is not
    // started over and over.
    *made.showing.lock().unwrap() = Showing::Unknown;
    assert_eq!(desk.showing(), Showing::Unknown);
    assert_eq!(counts(), (3, 3));
    *can_start.lock().unwrap() = false;
    for _ in 0..20 {
        assert_eq!(desk.showing(), Showing::Unknown);
    }
    assert_eq!(counts(), (3, 3));
    std::thread::sleep(std::time::Duration::from_millis(200));
    for _ in 0..20 {
        assert_eq!(desk.showing(), Showing::Unknown);
    }
    assert_eq!(counts(), (4, 3));
}
