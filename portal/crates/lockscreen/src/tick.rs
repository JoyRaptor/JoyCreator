//! How a device gets onto the list: the computer's administrator window and the device show one number,
//! and the owner compares them, as in pairing.
//!
//! Whatever carries the messages between the two is not trusted. A program posing as Portal could hand
//! the window its own key in place of the phone's. A number made from the keys alone would not stop
//! it: with only a million numbers it could try keys until one fits. So this is pairing's own way
//! ([`joyportal_contract::pairing`]), with its own two functions: the device first sends the
//! fingerprint of a fresh random word, the computer answers with its own random word, and only then does
//! the device show its word. Neither side can steer the number after seeing the other's word, so a third
//! in the middle gets one guess in a million for each time the owner opens the window, and the window
//! takes one ask and no more.

use crate::ticked::{Device, good_name};
use joyportal_contract::pairing::{commit, number};
use joyportal_contract::wire::DeviceId;

/// What the device sends first.
#[derive(Clone, PartialEq, Eq, Debug)]
pub struct Ask {
    /// The public half of the key it made for the lock screen.
    pub key: DeviceId,
    /// What the owner calls it.
    pub name: String,
    /// The fingerprint of its word.
    pub commit: [u8; 32],
}

/// Why the window did not go on.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum No {
    /// It has taken its one ask already. Close it and open it again.
    Once,
    /// That is no name for a device.
    Name,
    /// The word does not fit the fingerprint that came first.
    Word,
    /// Nothing was asked yet.
    Early,
}

/// The computer's side: the window that runs with administrator rights.
pub struct Window {
    service: DeviceId,
    word: [u8; 32],
    ask: Option<Ask>,
    spent: bool,
}

impl Window {
    /// `service` is the public half of the service's own key; `word` 32 fresh random bytes from the system.
    pub fn open(service: DeviceId, word: [u8; 32]) -> Window {
        Window {
            service,
            word,
            ask: None,
            spent: false,
        }
    }

    /// The service's key, which the device needs before it can ask.
    pub fn service(&self) -> DeviceId {
        self.service
    }

    /// Takes the one ask and answers with the computer's word.
    pub fn asked(&mut self, ask: Ask) -> Result<[u8; 32], No> {
        if self.spent {
            return Err(No::Once);
        }
        self.spent = true;
        if !good_name(&ask.name) {
            return Err(No::Name);
        }
        self.ask = Some(ask);
        Ok(self.word)
    }

    /// Takes the device's word. Gives what the window shows: the device as it would be kept, and the
    /// number. Nothing is kept by this; that is the owner's Yes, after he compared.
    pub fn shown(&self, device_word: &[u8; 32]) -> Result<(Device, String), No> {
        let ask = self.ask.as_ref().ok_or(No::Early)?;
        if commit(&ask.key, &self.service, device_word) != ask.commit {
            return Err(No::Word);
        }
        let device = Device {
            key: ask.key,
            name: ask.name.clone(),
        };
        Ok((
            device,
            number(&ask.key, &self.service, device_word, &self.word),
        ))
    }
}

/// The device's side.
pub struct Asker {
    key: DeviceId,
    word: [u8; 32],
    service: DeviceId,
}

impl Asker {
    /// `key` is the public half of the device's lock-screen key, `word` 32 fresh random bytes, `service`
    /// what the computer said its service's key is. Gives what to send.
    pub fn ask(key: DeviceId, name: &str, word: [u8; 32], service: DeviceId) -> (Asker, Ask) {
        let ask = Ask {
            key,
            name: name.to_owned(),
            commit: commit(&key, &service, &word),
        };
        (Asker { key, word, service }, ask)
    }

    /// The computer's word came. Gives the device's word to send back, and the number to show. The device
    /// keeps `service` as this computer's key only when the owner says the numbers are the same.
    pub fn answered(&self, computer_word: &[u8; 32]) -> ([u8; 32], String) {
        (
            self.word,
            number(&self.key, &self.service, &self.word, computer_word),
        )
    }
}
