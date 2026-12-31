//! Getting onto the list: the number both sides show, with someone in the middle who is not trusted.

use joyportal_contract::pairing::commit;
use joyportal_contract::wire::DeviceId;
use joyportal_lockscreen::tick::{Ask, Asker, No, Window};
use joyportal_lockscreen::ticked::{Device, MAX, Ticked};

const SERVICE: DeviceId = DeviceId([1; 32]);
const PHONE: DeviceId = DeviceId([2; 32]);
const POSER: DeviceId = DeviceId([3; 32]);

#[test]
fn both_show_the_same_number_when_nobody_is_between() {
    let mut window = Window::open(SERVICE, [10; 32]);
    let (asker, ask) = Asker::ask(PHONE, "The phone", [20; 32], window.service());
    let computer_word = window.asked(ask).unwrap();
    let (phone_word, on_phone) = asker.answered(&computer_word);
    let (device, on_computer) = window.shown(&phone_word).unwrap();
    assert_eq!(on_phone, on_computer);
    assert_eq!(on_phone.len(), 6);
    assert!(on_phone.bytes().all(|b| b.is_ascii_digit()));
    assert_eq!(
        device,
        Device {
            key: PHONE,
            name: "The phone".into()
        }
    );
    // Other words, another number: it is not made from the keys alone.
    let mut again = Window::open(SERVICE, [11; 32]);
    let (asker, ask) = Asker::ask(PHONE, "The phone", [21; 32], SERVICE);
    let word = again.asked(ask).unwrap();
    assert_ne!(asker.answered(&word).1, on_phone);
}

#[test]
fn a_poser_in_the_middle_with_its_own_key_shows_another_number() {
    // The phone asks honestly. The poser, which carries the messages, puts its own key in place of the
    // phone's, with a word of its own, because it does not know the phone's word yet.
    let mut window = Window::open(SERVICE, [10; 32]);
    let (asker, honest) = Asker::ask(PHONE, "The phone", [20; 32], SERVICE);
    let poser_word = [66; 32];
    let forged = Ask {
        key: POSER,
        name: honest.name.clone(),
        commit: commit(&POSER, &SERVICE, &poser_word),
    };
    let computer_word = window.asked(forged).unwrap();
    let (_, on_phone) = asker.answered(&computer_word);
    let (device, on_computer) = window.shown(&poser_word).unwrap();
    assert_eq!(device.key, POSER);
    assert_ne!(
        on_phone, on_computer,
        "the owner would have said yes to the poser's key"
    );

    // Having seen both words now, the poser would like another word that makes the numbers agree.
    // The window holds it to the fingerprint it sent first.
    assert_eq!(window.shown(&[67; 32]), Err(No::Word));
    // And the window takes no second ask to try again with.
    let retry = Ask {
        key: POSER,
        name: "The phone".into(),
        commit: commit(&POSER, &SERVICE, &[68; 32]),
    };
    assert_eq!(window.asked(retry), Err(No::Once));
}

#[test]
fn the_window_takes_one_ask_and_only_a_proper_one() {
    let mut window = Window::open(SERVICE, [10; 32]);
    assert_eq!(window.shown(&[0; 32]), Err(No::Early));
    for name in ["", " padded ", "a\u{1b}[2Jb", &"x".repeat(41)] {
        let mut window = Window::open(SERVICE, [10; 32]);
        let (_, ask) = Asker::ask(PHONE, name, [20; 32], SERVICE);
        assert_eq!(window.asked(ask), Err(No::Name), "{name:?}");
        // A bad ask spends the window too.
        let (_, good) = Asker::ask(PHONE, "The phone", [20; 32], SERVICE);
        assert_eq!(window.asked(good), Err(No::Once));
    }
    // A fingerprint made for another computer's service does not fit here.
    let (asker, ask) = Asker::ask(PHONE, "The phone", [20; 32], DeviceId([99; 32]));
    let word = window.asked(ask).unwrap();
    assert_eq!(window.shown(&asker.answered(&word).0), Err(No::Word));
}

#[test]
fn the_list_is_read_whole_or_not_at_all() {
    let mut list = Ticked::default();
    assert!(list.tick(Device {
        key: PHONE,
        name: "The phone".into()
    }));
    assert!(list.tick(Device {
        key: POSER,
        name: "Tablet é".into()
    }));
    // The same key again only renames.
    assert!(list.tick(Device {
        key: PHONE,
        name: "Phone".into()
    }));
    assert_eq!(list.devices().len(), 2);
    assert_eq!(list.find(&PHONE).unwrap().name, "Phone");
    let bytes = list.to_bytes();
    assert_eq!(Ticked::from_bytes(&bytes), Some(list.clone()));
    assert_eq!(
        Ticked::from_bytes(&Ticked::default().to_bytes()),
        Some(Ticked::default())
    );

    // Cut anywhere, with a byte more, or with any one byte changed to make it wrong: no list.
    for cut in 0..bytes.len() {
        assert_eq!(Ticked::from_bytes(&bytes[..cut]), None, "cut at {cut}");
    }
    assert_eq!(Ticked::from_bytes(&[&bytes[..], &[0]].concat()), None);
    let mut twice = bytes.clone();
    let second = 6 + 32 + 1 + "Phone".len();
    twice.copy_within(6..6 + 32, second);
    assert_eq!(Ticked::from_bytes(&twice), None, "the same key twice");
    let mut steering = bytes.clone();
    steering[6 + 32 + 1] = 0x1b;
    assert_eq!(Ticked::from_bytes(&steering), None);
    let mut other_mark = bytes.clone();
    other_mark[4] = b'2';
    assert_eq!(Ticked::from_bytes(&other_mark), None);

    // Full is full, and taking one off makes room.
    let mut full = Ticked::default();
    for n in 0..MAX as u8 {
        assert!(full.tick(Device {
            key: DeviceId([n; 32]),
            name: format!("Device {n}")
        }));
    }
    let one_more = Device {
        key: DeviceId([200; 32]),
        name: "One more".into(),
    };
    assert!(!full.tick(one_more.clone()));
    assert!(full.untick(&DeviceId([0; 32])) && !full.untick(&DeviceId([0; 32])));
    assert!(full.tick(one_more));
    assert_eq!(Ticked::from_bytes(&full.to_bytes()), Some(full));
}
