//! The program itself, as far as it can be tried without installing anything: run by hand it does
//! nothing; its helper, run here as an ordinary program on a desktop in use, refuses everything; the
//! registry calls keep and give back bytes in a made-up place that is taken away again.
#![cfg(windows)]

use joyportal_contract::wire::DeviceId;
use joyportal_lockscreen::guard::{Desktop, Showing};
use joyportal_lockscreen::helper::Remote;
use joyportal_lockscreen::press::Press;
use joyportal_lockscreen::store::{self, KEY, TICKED, Vault};
use joyportal_lockscreen::ticked::{Device, Ticked};
use joyportal_lockscreen::win::Registry;
use std::process::{Command, Stdio};
use std::time::{Duration, Instant};

const PROGRAM: &str = env!("CARGO_BIN_EXE_joyportal-lock");

#[test]
fn run_by_hand_it_does_nothing_and_says_so() {
    for words in [&[][..], &["install"], &["helper", "more"], &["/?"]] {
        let out = Command::new(PROGRAM)
            .args(words)
            .stdin(Stdio::null())
            .output()
            .unwrap();
        assert_eq!(out.status.code(), Some(2), "{words:?}");
        assert!(out.stdout.is_empty());
        assert!(String::from_utf8_lossy(&out.stderr).contains("Nothing was done"));
    }
}

#[test]
fn watching_where_no_service_is_says_so_at_once() {
    let began = Instant::now();
    let out = Command::new(PROGRAM)
        .arg("watch")
        .stdin(Stdio::null())
        .output()
        .unwrap();
    assert_eq!(out.status.code(), Some(3));
    assert!(out.stdout.is_empty());
    assert!(String::from_utf8_lossy(&out.stderr).contains("not on this computer"));
    assert!(began.elapsed() < Duration::from_secs(5));
}

#[test]
fn the_real_helper_on_a_desktop_in_use_refuses_everything() {
    let mut child = Command::new(PROGRAM)
        .arg("helper")
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .spawn()
        .unwrap();
    let remote = Remote::new(child.stdout.take().unwrap(), child.stdin.take().unwrap());
    // An ordinary program is never on the lock screen: his own desktop, or no answer at all.
    let showing = remote.showing();
    println!("the helper says: {showing:?}");
    assert!(matches!(showing, Showing::Person | Showing::Unknown));
    // A key coming up that no keyboard has (F24): harmless even if it were let through. It is not.
    assert!(!remote.press(&Press::Key {
        code: 0x87,
        down: false
    }));
    assert!(!remote.sign(Some("A test")));
    assert_eq!(remote.picture(), None);
    assert!(remote.sign(None));
    assert!(remote.alive());
    // Hung up on, it ends by itself.
    drop(remote);
    let began = Instant::now();
    loop {
        if let Some(status) = child.try_wait().unwrap() {
            assert!(status.success());
            break;
        }
        assert!(
            began.elapsed() < Duration::from_secs(5),
            "the helper did not end"
        );
        std::thread::sleep(Duration::from_millis(20));
    }
}

/// A made-up place that is taken away again, also when the test fails.
struct Scratch(Registry);
impl Drop for Scratch {
    fn drop(&mut self) {
        self.0.remove();
    }
}

#[test]
fn the_registry_keeps_and_gives_back_exactly_what_was_put() {
    let scratch = Scratch(Registry::scratch(&format!("t{}", std::process::id())).unwrap());
    let place = &scratch.0;
    assert_eq!(place.read(KEY), Ok(None));
    // The service's own two uses, through the real calls.
    let key = *store::service_key(place).unwrap().bytes();
    assert_eq!(*store::service_key(place).unwrap().bytes(), key);
    assert_eq!(place.read(KEY), Ok(Some(key.to_vec())));
    assert_eq!(store::ticked(place), Ticked::default());
    let mut list = Ticked::default();
    assert!(list.tick(Device {
        key: DeviceId([9; 32]),
        name: "The phone".into()
    }));
    assert!(place.write(TICKED, &list.to_bytes()));
    assert_eq!(store::ticked(place), list);
    assert!(place.write("Empty", &[]));
    assert_eq!(place.read("Empty"), Ok(Some(vec![])));
    assert_eq!(place.read("Never"), Ok(None));
    // Names that are not plain make no place at all.
    for bad in ["", r"a\b", "..", "a b", r"..\..\Run"] {
        assert!(Registry::scratch(bad).is_none(), "{bad:?}");
    }
    // A place that is only read, as the list is: nothing is written or taken away through it, also
    // where Windows would allow it.
    let only_read = Registry::scratch(&format!("t{}", std::process::id()))
        .unwrap()
        .read_only();
    assert_eq!(only_read.read(KEY), Ok(Some(key.to_vec())));
    assert!(!only_read.write(KEY, &[1; 32]));
    assert!(!only_read.write("New", &[1]));
    assert!(!only_read.remove());
    assert_eq!(place.read(KEY), Ok(Some(key.to_vec())));
    assert_eq!(place.read("New"), Ok(None));
    // The real places, which Windows also keeps from an ordinary program.
    assert!(!Registry::list().write(TICKED, &list.to_bytes()));
    assert!(!Registry::key().write(KEY, &key));
    assert!(!Registry::list().remove() && !Registry::key().remove());
    assert_eq!(store::ticked(&Registry::list()), Ticked::default());
    assert!(scratch.0.remove());
    assert_eq!(scratch.0.read(KEY), Ok(None));
}

mod through_the_pipe {
    use joyportal_lockscreen::carry::{BEGIN, Carry, KNOCK, OK, SHOWING, TAKE};
    use joyportal_lockscreen::guard::{Desktop, Event, Guard, Log, QUIET_MS, Showing};
    use joyportal_lockscreen::noise::{Knock, Secret, Service};
    use joyportal_lockscreen::pipe::{CLIENT_RIGHTS, Server, own_account, path};
    use joyportal_lockscreen::press::{Ask, Press};
    use joyportal_lockscreen::service::talk;
    use joyportal_lockscreen::ticked::{Device, Ticked};
    use std::fs::{File, OpenOptions};
    use std::io::{Read, Write};
    use std::os::windows::fs::OpenOptionsExt;
    use std::sync::{Arc, Mutex};
    use std::time::{Duration, Instant};

    #[derive(Clone, Default)]
    struct Made {
        pressed: Arc<Mutex<Vec<Press>>>,
        sign: Arc<Mutex<Option<String>>>,
    }
    impl Desktop for Made {
        fn showing(&self) -> Showing {
            Showing::Lock
        }
        fn press(&self, press: &Press) -> bool {
            self.pressed.lock().unwrap().push(*press);
            true
        }
        fn sign(&self, device: Option<&str>) -> bool {
            *self.sign.lock().unwrap() = device.map(str::to_owned);
            true
        }
    }
    struct Quiet;
    impl Log for Quiet {
        fn note(&self, _: Event) {}
    }

    fn ask(pipe: &mut File, message: &[u8]) -> Vec<u8> {
        pipe.write_all(message).unwrap();
        let mut answer = vec![0u8; 70_000];
        let got = pipe.read(&mut answer).unwrap();
        answer.truncate(got);
        answer
    }

    /// The service's own loop on a real pipe, the real sealed way, and a made-up desktop: a phone sits
    /// down and types through it; when it falls silent the loop ends the sitting without being asked;
    /// when the carrier hangs up the loop ends.
    #[test]
    fn the_services_loop_serves_a_phone_and_ends_the_sitting_by_itself() {
        let name = format!("joyportal-lock-test-loop-{}", std::process::id());
        let made = Made::default();
        let (service, service_key) = Secret::fresh().unwrap();
        let (phone, phone_key) = Secret::fresh().unwrap();
        let server = Server::make(&name, &own_account().unwrap()).unwrap();
        let desk = made.clone();
        let rounds = std::thread::spawn(move || {
            let mut ticked = Ticked::default();
            assert!(ticked.tick(Device {
                key: phone_key,
                name: "The phone".into()
            }));
            let guard = Guard::new(
                desk,
                ticked,
                Box::new(Service::new(service)),
                Box::new(Quiet),
            );
            let mut carry = Carry::new(guard);
            let began = Instant::now();
            let now = || began.elapsed().as_millis() as u64;
            // Carriers one after the other, as in the service: the first phone, the watcher's
            // asks (one each second, each a new carrier), the second phone.
            for _ in 0..4 {
                server.wait().unwrap();
                talk(&server, &mut carry, &now, |_| true);
                carry.gone();
                server.hang_up();
            }
        });
        // Told "busy" until the loop waits again; a carrier comes again, as here.
        let open = || loop {
            match OpenOptions::new()
                .access_mode(CLIENT_RIGHTS)
                .open(path(&name))
            {
                Ok(pipe) => break pipe,
                Err(_) => std::thread::sleep(Duration::from_millis(5)),
            }
        };
        let sit = |pipe: &mut File| {
            assert_eq!(ask(pipe, &[SHOWING]), [1]);
            let number: [u8; 32] = ask(pipe, &[KNOCK]).try_into().unwrap();
            let (knock, first) = Knock::first(&phone, &service_key, &number).unwrap();
            let reply = ask(pipe, &[&[BEGIN][..], &phone_key.0, &first].concat());
            assert_eq!(reply[0], OK);
            knock.answered(&reply[1..]).unwrap()
        };
        let key = Press::Key {
            code: 0x31,
            down: true,
        };

        // First carrier: sits, types, then says nothing more.
        let mut pipe = open();
        let mut way = sit(&mut pipe);
        assert_eq!(made.sign.lock().unwrap().as_deref(), Some("The phone"));
        let sealed = way.seal(&Ask::Press(key).to_bytes()).unwrap();
        assert_eq!(ask(&mut pipe, &[&[TAKE][..], &sealed].concat()), [OK]);
        assert_eq!(*made.pressed.lock().unwrap(), [key]);
        let began = Instant::now();
        while made.sign.lock().unwrap().is_some() {
            assert!(
                began.elapsed() < Duration::from_millis(QUIET_MS + 2_000),
                "the sitting did not end by itself"
            );
            std::thread::sleep(Duration::from_millis(50));
        }
        assert!(began.elapsed() >= Duration::from_millis(QUIET_MS - 1_000));
        drop(pipe);

        // The first-try watcher in between: it hears what is showing, writes each change once, and
        // leaves no sitting behind.
        let mut written = Vec::new();
        assert!(joyportal_lockscreen::service::watch(&name, 2, &mut written).unwrap());
        assert_eq!(
            String::from_utf8(written).unwrap(),
            "  0 s: the lock screen\n"
        );
        assert_eq!(*made.sign.lock().unwrap(), None);

        // Second carrier: sits and hangs up; the sign goes with it.
        let mut pipe = open();
        let _way = sit(&mut pipe);
        assert!(made.sign.lock().unwrap().is_some());
        drop(pipe);
        rounds.join().unwrap();
        assert_eq!(*made.sign.lock().unwrap(), None);
        assert_eq!(made.pressed.lock().unwrap().len(), 1);
    }
}
