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

#[test]
fn the_services_place_is_made_by_the_keys_first_write_and_by_nothing_else() {
    let _turn = ONE_AT_A_TIME
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    let name = format!("s{}", std::process::id());
    let scratch = Scratch(Registry::scratch(&name).unwrap().strictly());
    let place = &scratch.0;
    let loose = Registry::scratch(&name).unwrap();
    // No place yet: the list does not make one.
    assert!(!place.write(TICKED, &[1]));
    assert_eq!(loose.read(TICKED), Ok(None));
    assert!(!store::keep(place, &Ticked::default()));
    // A place something else made, with no key in it: the key is not put there, and the service has none.
    assert!(loose.write("Other", &[1]));
    assert!(!place.write(KEY, &[7; 64]));
    assert!(store::service_key(place).is_none());
    assert_eq!(loose.read(KEY), Ok(None));
    assert!(loose.remove());
    // The key's own first write makes it; after that the list goes in, and the key is not written again.
    let (secret, _) = store::service_key(place).unwrap();
    assert_eq!(
        *store::service_key(place).unwrap().0.bytes(),
        *secret.bytes()
    );
    assert!(!place.write(KEY, &[7; 64]));
    assert!(store::keep(place, &Ticked::default()));
}

#[test]
fn the_picture_question_can_be_asked_of_this_computer() {
    // On this desktop, as an ordinary program: the screen crate's own way and the plain copy. What is
    // captured is dropped inside the probe; only the answers come out. This says nothing yet about the
    // lock screen, where only the helper can ask.
    let answers = joyportal_lockscreen::win::probe();
    let words = joyportal_lockscreen::probe::words(answers);
    println!("the picture here: {answers:#07b}: {words}");
    assert_ne!(words, "an answer that is not one");
}

#[test]
fn the_picture_comes_as_frames_a_decoder_can_start_at() {
    use joyportal_lockscreen::frame::{pack, unpack};
    use joyportal_lockscreen::win::Picture;
    // On this desktop, as an ordinary program, as in the test above. The frames are looked at for
    // their shape only and dropped; nothing is written anywhere.
    let mut picture = Picture::new();
    let first = (0..40).find_map(|_| picture.next(false));
    let Some(first) = first else {
        println!("no picture can be taken on this computer; nothing to look at");
        return;
    };
    let (size, frames) = unpack(&first).expect("not frames");
    assert!(size.0 >= 64 && size.0 <= 1280 && size.1 >= 2, "{size:?}");
    assert!(
        frames[0].key,
        "the first picture is not one decoding can start at"
    );
    assert!(
        joyportal_screen::annexb::has(&frames[0].data, 7),
        "no parameter set in it"
    );
    assert_eq!(pack(size, &frames), first);
    // A device that sits down later gets one it can start at, also when nothing on the screen changed.
    let again = (0..40)
        .find_map(|_| picture.next(true))
        .expect("no key frame on asking");
    assert!(unpack(&again).unwrap().1.iter().any(|f| f.key));
    println!(
        "the picture here: {} by {}, first {} bytes, a key frame on asking {} bytes",
        size.0,
        size.1,
        first.len(),
        again.len()
    );
}

/// The made-up places share one folder, which goes when the last of them does. Two tests making and
/// taking away at the same moment would trip over that, so they take turns.
static ONE_AT_A_TIME: std::sync::Mutex<()> = std::sync::Mutex::new(());

/// A made-up place that is taken away again, also when the test fails.
struct Scratch(Registry);
impl Drop for Scratch {
    fn drop(&mut self) {
        self.0.remove();
    }
}

#[test]
fn the_registry_keeps_and_gives_back_exactly_what_was_put() {
    let _turn = ONE_AT_A_TIME
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    let scratch = Scratch(Registry::scratch(&format!("t{}", std::process::id())).unwrap());
    let place = &scratch.0;
    assert_eq!(place.read(KEY), Ok(None));
    // The service's own two uses, through the real calls.
    let key = |place: &Registry| {
        let (secret, public) = store::service_key(place).unwrap();
        [&secret.bytes()[..], &public.0].concat()
    };
    let first = key(place);
    assert_eq!(key(place), first);
    assert_eq!(place.read(KEY), Ok(Some(first.clone())));
    assert_eq!(store::ticked(place), Ticked::default());
    let mut list = Ticked::default();
    assert!(list.tick(Device {
        key: DeviceId([9; 32]),
        name: "The phone".into()
    }));
    assert!(store::keep(place, &list));
    assert_eq!(store::ticked(place), list);
    assert!(place.write("Empty", &[]));
    assert_eq!(place.read("Empty"), Ok(Some(vec![])));
    assert_eq!(place.read("Never"), Ok(None));
    // Names that are not plain make no place at all.
    for bad in ["", r"a\b", "..", "a b", r"..\..\Run"] {
        assert!(Registry::scratch(bad).is_none(), "{bad:?}");
    }
    // The real place, which Windows keeps from an ordinary program, and which is never taken away.
    assert!(!Registry::key().write(KEY, &first));
    assert!(!Registry::key().remove());
    assert_eq!(store::ticked(&Registry::key()), Ticked::default());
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
    /// The list is not changed in this test.
    struct Nowhere;
    impl joyportal_lockscreen::store::Vault for Nowhere {
        fn read(
            &self,
            _: &str,
        ) -> Result<Option<Vec<u8>>, joyportal_lockscreen::store::Unreadable> {
            Ok(None)
        }
        fn write(&self, _: &str, _: &[u8]) -> bool {
            false
        }
    }

    fn ask(pipe: &mut File, message: &[u8]) -> Vec<u8> {
        pipe.write_all(message).unwrap();
        let mut answer = vec![0u8; 70_000];
        let got = pipe.read(&mut answer).unwrap();
        answer.truncate(got);
        answer
    }

    /// Portal's way to the service keeps one connection (hanging up would end a sitting), comes again by
    /// itself when the service hung up, and answers nothing where no service is.
    #[test]
    fn portals_client_keeps_one_connection_and_comes_again_when_it_broke() {
        use joyportal_lockscreen::pipe::Client;
        let name = format!("joyportal-lock-test-client-{}", std::process::id());
        let server = Server::make(&name, &own_account().unwrap()).unwrap();
        let served = std::thread::spawn(move || {
            // Two connections: on the first, two messages are answered and the third is hung up on.
            let mut connections = 0;
            for (messages, then_one_unanswered) in [(2, true), (1, false)] {
                server.wait().unwrap();
                connections += 1;
                for _ in 0..messages {
                    let mut message = server.read().unwrap();
                    message.reverse();
                    server.write(&message).unwrap();
                }
                if then_one_unanswered {
                    server.read().unwrap();
                    server.hang_up();
                }
            }
            connections
        });
        let mut client = Client::new();
        assert_eq!(client.ask(&name, &[1, 2, 3]), Some(vec![3, 2, 1]));
        assert_eq!(client.ask(&name, &[4, 5]), Some(vec![5, 4]));
        // The service hangs up on this one: it goes again over a new connection, unasked.
        assert_eq!(client.ask(&name, &[6, 7]), Some(vec![7, 6]));
        assert_eq!(served.join().unwrap(), 2);
        // No service: nothing, at once, and again nothing.
        let began = Instant::now();
        let mut nowhere = Client::new();
        let none = format!("joyportal-lock-test-none-{}", std::process::id());
        assert_eq!(nowhere.ask(&none, &[1]), None);
        assert_eq!(nowhere.ask(&none, &[1]), None);
        assert!(began.elapsed() < Duration::from_secs(2));
    }

    /// A service that hangs does not hang Portal: the ask gives up within its limit, lets the connection
    /// go, and the next ask reaches the service again.
    #[test]
    fn a_service_that_hangs_costs_portal_two_seconds_and_no_more() {
        use joyportal_lockscreen::pipe::Client;
        let name = format!("joyportal-lock-test-hung-{}", std::process::id());
        let server = Server::make(&name, &own_account().unwrap()).unwrap();
        let served = std::thread::spawn(move || {
            // Reads the first message and says nothing for longer than the limit.
            server.wait().unwrap();
            server.read().unwrap();
            std::thread::sleep(Client::LIMIT + Duration::from_secs(2));
            server.hang_up();
            server.wait().unwrap();
            let mut message = server.read().unwrap();
            message.reverse();
            server.write(&message).unwrap();
        });
        let mut client = Client::new();
        let began = Instant::now();
        assert_eq!(client.ask(&name, &[1, 2]), None);
        let took = began.elapsed();
        assert!(took >= Client::LIMIT, "{took:?}");
        assert!(took < Client::LIMIT + Duration::from_secs(1), "{took:?}");
        // While it still hangs, another ask comes back at once with nothing.
        let began = Instant::now();
        assert_eq!(client.ask(&name, &[1, 2]), None);
        assert!(began.elapsed() < Duration::from_secs(1));
        // When it is itself again, the same client reaches it.
        let began = Instant::now();
        let answer = loop {
            match client.ask(&name, &[3, 4]) {
                Some(answer) => break answer,
                None => assert!(began.elapsed() < Duration::from_secs(8), "never came back"),
            }
            std::thread::sleep(Duration::from_millis(50));
        };
        assert_eq!(answer, [4, 3]);
        served.join().unwrap();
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
            let mut carry = Carry::new(guard, Box::new(Nowhere), service_key);
            let began = Instant::now();
            let now = || began.elapsed().as_millis() as u64;
            // Carriers one after the other, as in the service: the first phone, the watcher's
            // asks (one each second, each a new carrier) and its one question about the picture,
            // the second phone.
            for _ in 0..5 {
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
            "  0 s: the lock screen\n  0 s: picture: neither: no picture can be taken here\n"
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
