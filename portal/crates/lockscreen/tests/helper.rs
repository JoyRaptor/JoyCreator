//! The service and its helper talking over real pipes, with a made-up desktop on the helper's side.

use joyportal_lockscreen::guard::{Desktop, Showing};
use joyportal_lockscreen::helper::{Remote, run};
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
    for showing in [Showing::PermissionBox, Showing::Person, Showing::Unknown] {
        *made.showing.lock().unwrap() = showing;
        assert_eq!(remote.showing(), showing);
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
