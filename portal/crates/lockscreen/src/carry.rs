//! What the carrier (Portal, or anything of the person's that opens the pipe) may say to the service, and
//! what it hears back. One message in, one message out.
//!
//! The carrier is not trusted with what is typed or shown: it can ask what is showing, ask for a number,
//! pass on a device's handshake, pass on sealed messages, and fetch sealed pieces of the picture, and the
//! guard behind it decides.
//!
//! One thing it IS trusted with, by the owner's ruling that he is asked nothing per device: which devices
//! work at the lock screen. It brings a device ([`ENROL`]) and takes one away ([`REMOVE`]). A device is
//! taken only while Windows says the screen is unlocked, never while it is locked or Windows does not say;
//! taking one away is always done. The price is said plainly in `LOCKSCREEN.md`: a bad program already
//! running as the signed-in person can bring a key of its own.

use crate::guard::{Desktop, Guard, Refused, Showing};
use crate::noise::PLAIN_MAX;
use crate::store::{self, Vault};
use crate::ticked::{Device, Ticked};
use joyportal_contract::wire::DeviceId;
use std::collections::VecDeque;

/// Asks what is showing. Answer: one byte, see [`showing_byte`].
pub const SHOWING: u8 = 1;
/// Asks for a fresh number. Answer: its 32 bytes, or nothing.
pub const KNOCK: u8 = 2;
/// A device's key (32 bytes) and its first handshake message. Answer: [`OK`] and the reply, or [`NO`] and why.
pub const BEGIN: u8 = 3;
/// One sealed message from the device. Answer: [`OK`], or [`NO`] and why.
pub const TAKE: u8 = 4;
/// Asks for the next sealed piece of the picture. Answer: [`OK`] and the piece, or [`NO`] and why.
pub const NEXT: u8 = 5;

/// Asks for the service's public key, for a device to keep. Answer: its 32 bytes.
pub const WHO: u8 = 6;
/// Brings a device: its lock-screen key (32 bytes) and its name. Only while the screen is unlocked.
/// Answer: [`OK`], or [`NO`] and why.
pub const ENROL: u8 = 7;
/// Takes a device away: its key (32 bytes). At any time; one that is sitting is sent away at once.
/// Answer: [`OK`], also when it was not on the list, or [`NO`] and why.
pub const REMOVE: u8 = 8;

/// Asks whether a picture can be taken at the lock screen. Answer: [`OK`] and one byte of yes-or-no
/// answers (see [`crate::probe`]), or [`NO`] when the lock screen is not what shows. No device is needed:
/// nothing of the screen is in the answer.
pub const PROBE: u8 = 9;

/// Asks which devices are on the list, for Portal to set it right. Answer: [`OK`] and the list as
/// [`Ticked::to_bytes`] writes it: names and public keys, nothing secret.
pub const LIST: u8 = 10;

/// First byte of an answer: done.
pub const OK: u8 = 0;
/// First byte of an answer: not done; the second byte says why.
pub const NO: u8 = 1;

/// Not one of the few messages there are.
pub const WHY_UNKNOWN: u8 = 100;
/// There is no new picture to send right now.
pub const WHY_NOTHING_NEW: u8 = 101;
/// A device is taken only while the screen is unlocked.
pub const WHY_NOT_UNLOCKED: u8 = 102;
/// The list could not be kept, so nothing was changed.
pub const WHY_NOT_KEPT: u8 = 103;
/// The list is full, or the name is no name.
pub const WHY_NO_ROOM: u8 = 104;

/// One byte for what is showing: 1 the lock screen, 2 a permission box, 3 his own desktop, 0 not said.
pub fn showing_byte(showing: Showing) -> u8 {
    match showing {
        Showing::Unknown => 0,
        Showing::Lock => 1,
        Showing::PermissionBox => 2,
        Showing::Person => 3,
    }
}

/// One byte for a refusal.
pub fn why_byte(why: Refused) -> u8 {
    match why {
        Refused::NotTicked => 1,
        Refused::NotLocked => 2,
        Refused::PermissionBox => 3,
        Refused::Busy => 4,
        Refused::Handshake => 5,
        Refused::NoNumber => 6,
        Refused::Sealed => 7,
        Refused::Unknown => 8,
        Refused::TooFast => 9,
        Refused::Nobody => 10,
        Refused::NotTaken => 11,
        Refused::NoSign => 12,
    }
}

/// Inside a sealed piece of the picture, the first byte: more pieces of this picture follow.
pub const MORE: u8 = 1;
/// Inside a sealed piece of the picture, the first byte: this is the picture's last piece.
pub const LAST: u8 = 0;

/// The service's side of the talk with one carrier.
pub struct Carry<D: Desktop> {
    guard: Guard<D>,
    /// Where the list is kept.
    vault: Box<dyn Vault>,
    /// The service's public key.
    service: DeviceId,
    /// What is left of the picture being sent, not yet sealed.
    pieces: VecDeque<Vec<u8>>,
}

impl<D: Desktop> Carry<D> {
    /// Around a guard, with the place the list is kept in and the service's public key.
    pub fn new(guard: Guard<D>, vault: Box<dyn Vault>, service: DeviceId) -> Carry<D> {
        Carry {
            guard,
            vault,
            service,
            pieces: VecDeque::new(),
        }
    }

    /// The guard, for the service's own looking and for hanging up.
    pub fn guard(&mut self) -> &mut Guard<D> {
        &mut self.guard
    }

    /// The carrier hung up: the sitting is over and what was left of a picture is dropped.
    pub fn gone(&mut self) {
        self.pieces.clear();
        self.guard.gone();
    }

    fn no(why: u8) -> Vec<u8> {
        vec![NO, why]
    }

    /// Answers one message.
    pub fn handle(&mut self, message: &[u8], now_ms: u64) -> Vec<u8> {
        let Some((&kind, rest)) = message.split_first() else {
            return Self::no(WHY_UNKNOWN);
        };
        match (kind, rest) {
            (SHOWING, []) => vec![showing_byte(self.guard.showing())],
            (KNOCK, []) => self
                .guard
                .knock(now_ms)
                .map(|n| n.to_vec())
                .unwrap_or_default(),
            (BEGIN, rest) => {
                let Some((key, first)) = rest.split_first_chunk::<32>() else {
                    return Self::no(WHY_UNKNOWN);
                };
                self.pieces.clear();
                match self.guard.begin(&DeviceId(*key), first, now_ms) {
                    Ok(reply) => [&[OK][..], &reply].concat(),
                    Err(why) => Self::no(why_byte(why)),
                }
            }
            (TAKE, sealed) => match self.guard.take(sealed, now_ms) {
                Ok(()) => vec![OK],
                Err(why) => Self::no(why_byte(why)),
            },
            (NEXT, []) => self.next(now_ms),
            (WHO, []) => self.service.0.to_vec(),
            (LIST, []) => [&[OK][..], &self.guard.ticked().to_bytes()].concat(),
            (PROBE, []) => match self.guard.probe() {
                Some(answers) => vec![OK, answers],
                None => Self::no(why_byte(Refused::NotLocked)),
            },
            (ENROL, rest) => {
                let Some((key, name)) = rest.split_first_chunk::<32>() else {
                    return Self::no(WHY_UNKNOWN);
                };
                let Ok(name) = std::str::from_utf8(name) else {
                    return Self::no(WHY_UNKNOWN);
                };
                // Only on Windows' plain word that the screen is unlocked: not at the lock screen, not
                // at a permission box, not when Windows does not say.
                if self.guard.showing() != Showing::Person {
                    return Self::no(WHY_NOT_UNLOCKED);
                }
                let mut list = self.guard.ticked().clone();
                let device = Device {
                    key: DeviceId(*key),
                    name: name.to_owned(),
                };
                if !list.tick(device) {
                    return Self::no(WHY_NO_ROOM);
                }
                self.relist(list)
            }
            (REMOVE, rest) => {
                let Ok(key) = <[u8; 32]>::try_from(rest) else {
                    return Self::no(WHY_UNKNOWN);
                };
                let mut list = self.guard.ticked().clone();
                if !list.untick(&DeviceId(key)) {
                    return vec![OK];
                }
                self.relist(list)
            }
            _ => Self::no(WHY_UNKNOWN),
        }
    }

    /// Kept first, used after: a list that could not be kept changes nothing.
    fn relist(&mut self, list: Ticked) -> Vec<u8> {
        if !store::keep(self.vault.as_ref(), &list) {
            return Self::no(WHY_NOT_KEPT);
        }
        self.guard.relist(list);
        vec![OK]
    }

    fn next(&mut self, now_ms: u64) -> Vec<u8> {
        // Asked before a picture is even taken, and again inside `seal` before every piece.
        if !self.guard.may_show(now_ms) {
            self.pieces.clear();
            return Self::no(why_byte(Refused::Nobody));
        }
        if self.pieces.is_empty() {
            let Some(picture) = self.guard.picture() else {
                return Self::no(WHY_NOTHING_NEW);
            };
            self.pieces = picture.chunks(PLAIN_MAX - 1).map(<[u8]>::to_vec).collect();
        }
        let Some(piece) = self.pieces.pop_front() else {
            return Self::no(WHY_NOTHING_NEW);
        };
        let mark = if self.pieces.is_empty() { LAST } else { MORE };
        match self.guard.seal(&[&[mark][..], &piece].concat(), now_ms) {
            Some(sealed) => [&[OK][..], &sealed].concat(),
            None => {
                self.pieces.clear();
                Self::no(why_byte(Refused::Nobody))
            }
        }
    }
}
