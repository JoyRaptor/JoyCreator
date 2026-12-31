//! Portal's end, on the computer: it sets the service's list right from its own, and carries between a
//! device and the service. It can read nothing that is typed or shown, and it never speaks for a device:
//! the key a handshake goes under is the one Portal holds for the device on that connection, never one
//! the device names.
//!
//! Everything here answers "nothing" when no service is there, so that nothing shows or runs on a
//! computer where it was never put in.

use crate::carry;
use crate::ticked::{Device, NAME_MAX, Ticked, good_name};
use joyportal_contract::wire::DeviceId;

/// The way to the service: one message, one answer. Nothing when no service is there.
pub trait Link {
    /// One message and its answer.
    fn ask(&self, message: &[u8]) -> Option<Vec<u8>>;
}

/// Added to a step's number when the computer answers it, so that two computers that are each other's
/// devices never take an answer for a question.
pub const ANSWER: u8 = 0x80;

/// A step between a device and the computer (`LockTalk.what`): the device's key for the lock screen, 32
/// bytes; answered with the service's key, or with no bytes where there is no service.
pub const KEY: u8 = 1;
/// What shows: asked with no bytes; answered, and told unasked when it changes, with one byte as
/// [`carry::showing_byte`] says it, or with no bytes where there is no service.
pub const STATE: u8 = 2;
/// In an answer to [`STATE`]: this computer is locked, but it has no lock screen service, so nothing can be done
/// there from afar. Said by Portal itself; a service never says it.
pub const LOCKED_NO_SERVICE: u8 = 4;
/// A fresh number: asked with no bytes; answered with its 32 bytes, or none.
pub const KNOCK: u8 = 3;
/// The device's first handshake message; answered as the service answers [`carry::BEGIN`].
pub const BEGIN: u8 = 4;
/// One sealed message; answered as the service answers [`carry::TAKE`].
pub const TAKE: u8 = 5;

/// A name the service will take for a device: without anything that steers a screen, not too long, and
/// never empty.
pub fn name_for(name: &str) -> String {
    let clean: String = name.chars().filter(|c| !c.is_control()).collect();
    let cut: String = clean.trim().chars().take(NAME_MAX).collect();
    let cut = cut.trim().to_owned();
    if good_name(&cut) {
        cut
    } else {
        "A device".to_owned()
    }
}

/// The service's public key, for a device to keep. Nothing when no service is there.
pub fn who(link: &dyn Link) -> Option<DeviceId> {
    Some(DeviceId(link.ask(&[carry::WHO])?.try_into().ok()?))
}

/// What shows, as one byte. Nothing when no service is there.
pub fn showing(link: &dyn Link) -> Option<u8> {
    match *link.ask(&[carry::SHOWING])? {
        [byte @ 0..=3] => Some(byte),
        _ => None,
    }
}

/// What setting the list right found.
#[derive(Debug, PartialEq, Eq, Default)]
pub struct Tidied {
    /// Names that were on the service's list and that Portal has never known: taken off, and worth one
    /// quiet line on the computer.
    pub strangers: Vec<String>,
    /// Some device could not be brought because the screen is not unlocked: try again when it is.
    pub waiting: bool,
}

/// Sets the service's list right. `own`: the devices that are the person's own and may control this
/// computer, by their lock-screen keys. `known`: every lock-screen key Portal remembers, whoever of.
/// What is on the list and not in `own` is taken off, at any time; what is in `own` and not on the list is
/// brought, which the service does only while the screen is unlocked. Nothing when no service is there.
pub fn tidy(link: &dyn Link, own: &[Device], known: &[DeviceId]) -> Option<Tidied> {
    let answer = link.ask(&[carry::LIST])?;
    let (&carry::OK, list) = answer.split_first()? else {
        return None;
    };
    let listed = Ticked::from_bytes(list)?;
    let mut found = Tidied::default();
    for device in listed.devices() {
        if own.iter().any(|d| d.key == device.key) {
            continue;
        }
        remove(link, &device.key);
        if !known.contains(&device.key) {
            found.strangers.push(device.name.clone());
        }
    }
    for device in own {
        if listed.find(&device.key) == Some(device) {
            continue;
        }
        let message = [&[carry::ENROL][..], &device.key.0, device.name.as_bytes()].concat();
        if link.ask(&message)? != [carry::OK] {
            found.waiting = true;
        }
    }
    Some(found)
}

/// Takes one device off the service's list, at any time. `true` when the service says it is off.
pub fn remove(link: &dyn Link, key: &DeviceId) -> bool {
    link.ask(&[&[carry::REMOVE][..], &key.0].concat()) == Some(vec![carry::OK])
}

/// Carries between devices and the service, and remembers which device sat down last: only that one's
/// sealed messages are passed on and only it is given pieces of the picture, so that another device
/// cannot take them away from it.
#[derive(Default)]
pub struct Carrier {
    sitter: Option<DeviceId>,
}

impl Carrier {
    /// Nobody sits.
    pub fn new() -> Carrier {
        Carrier::default()
    }

    /// One step from a device, and the bytes to answer it with under the same step. `key`: the lock-screen
    /// key Portal holds for that device if it is the person's own and may control this computer; without
    /// one, and for anything that is not one of the few steps, the answer is no bytes.
    pub fn step(
        &mut self,
        link: &dyn Link,
        key: Option<&DeviceId>,
        what: u8,
        bytes: &[u8],
    ) -> Vec<u8> {
        let Some(key) = key else {
            return Vec::new();
        };
        let answer = match (what, bytes) {
            (STATE, []) => showing(link).map(|byte| vec![byte]),
            (KNOCK, []) => link.ask(&[carry::KNOCK]).filter(|n| n.len() == 32),
            (BEGIN, first) if !first.is_empty() => {
                let answer = link.ask(&[&[carry::BEGIN][..], &key.0, first].concat());
                if answer.as_ref().and_then(|a| a.first()) == Some(&carry::OK) {
                    self.sitter = Some(*key);
                }
                answer
            }
            (TAKE, sealed) if !sealed.is_empty() && self.sitter == Some(*key) => {
                link.ask(&[&[carry::TAKE][..], sealed].concat())
            }
            _ => None,
        };
        answer.unwrap_or_default()
    }

    /// The next sealed piece of the picture for the device that sits, as the service answers
    /// [`carry::NEXT`]; no bytes for any other device and where no service is.
    pub fn piece(&mut self, link: &dyn Link, key: Option<&DeviceId>) -> Vec<u8> {
        if key.is_none() || self.sitter.as_ref() != key {
            return Vec::new();
        }
        link.ask(&[carry::NEXT]).unwrap_or_default()
    }

    /// A device is gone or may no longer: if it was the one sitting, nobody sits.
    pub fn left(&mut self, key: &DeviceId) {
        if self.sitter == Some(*key) {
            self.sitter = None;
        }
    }
}
