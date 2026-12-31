//! The device's end: its own key for the lock screen, the computer's service key held to after the first
//! swap, and one sitting: the handshake, presses sealed, the picture opened.
//!
//! The person is asked nothing. The key is made the first time it is needed and its public half goes to
//! each of the person's computers over the encrypted connection the paired devices already have.

use crate::carry::{LAST, MORE, NO, OK, WHY_NOTHING_NEW, why_byte};
use crate::frame;
use crate::guard::Refused;
use crate::noise::{Knock, Secret, Way};
use crate::press::{Ask, Press};
use crate::store::{self, Vault};
use joyportal_contract::wire::DeviceId;
use joyportal_screen::Frame;

/// Where the device keeps its own key for the lock screen.
pub const MINE: &str = "LockKey";
/// The most a picture may be before it is given up: no picture is that big.
pub const PICTURE_MAX: usize = 4 * frame::FRAME_MAX;

/// The device's own key for the lock screen: the one kept, or a new one made and kept. Not the key of its
/// encrypted connection, and used for nothing else.
pub fn mine(vault: &dyn Vault) -> Option<(Secret, DeviceId)> {
    store::key_at(vault, MINE)
}

/// Where the service key of one computer is kept.
pub fn pin_name(computer: &DeviceId) -> String {
    let hex: String = computer.0.iter().map(|b| format!("{b:02x}")).collect();
    format!("LockPin-{hex}")
}

/// What holding to a computer's service key found.
#[derive(Debug, PartialEq, Eq, Clone, Copy)]
pub enum Pin {
    /// The first one from this computer: kept from now on.
    First,
    /// The one kept.
    Same,
    /// Another one than the one kept. It is not taken: someone may stand between.
    Changed,
}

/// Holds to the service key a computer gave. Nothing when it could not be kept or looked at: then the key
/// is not used either.
pub fn pin(vault: &dyn Vault, computer: &DeviceId, service: &DeviceId) -> Option<Pin> {
    let name = pin_name(computer);
    match vault.read(&name).ok()? {
        Some(kept) if !kept.is_empty() => Some(if kept == service.0 {
            Pin::Same
        } else {
            Pin::Changed
        }),
        _ => (vault.write(&name, &service.0) && vault.read(&name) == Ok(Some(service.0.to_vec())))
            .then_some(Pin::First),
    }
}

/// The service key kept for a computer.
pub fn pinned(vault: &dyn Vault, computer: &DeviceId) -> Option<DeviceId> {
    Some(DeviceId(
        vault.read(&pin_name(computer)).ok()??.try_into().ok()?,
    ))
}

/// The computer was removed from this device: its service key is let go, so that pairing it again starts
/// afresh. `false` when that could not be done.
pub fn forget(vault: &dyn Vault, computer: &DeviceId) -> bool {
    let name = pin_name(computer);
    match vault.read(&name) {
        Ok(None) => true,
        Ok(Some(kept)) if kept.is_empty() => true,
        _ => vault.write(&name, &[]),
    }
}

/// What the keys under the picture mean at the lock screen: one character, or "backspace" or "enter".
/// Nothing for anything else. The answer is never to be logged.
pub fn key(name: &str) -> Option<Vec<Ask>> {
    let tap = |code| {
        vec![
            Ask::Press(Press::Key { code, down: true }),
            Ask::Press(Press::Key { code, down: false }),
        ]
    };
    match name {
        "backspace" => Some(tap(0x08)),
        "enter" => Some(tap(0x0D)),
        _ => {
            let mut chars = name.chars();
            match (chars.next(), chars.next()) {
                (Some(c), None) if !c.is_control() => Some(vec![Ask::Press(Press::Text(c))]),
                _ => None,
            }
        }
    }
}

/// The word the device's page is told (`lock {to, state}`).
///
/// `showing`: what the computer says shows, nothing when it has no service. `sat`: how the last try to sit
/// down went, nothing when none was made since the screen locked. `rested`: the sitting was let go after
/// a long quiet while and the next key opens it again.
pub fn word(showing: Option<u8>, sat: Option<Result<(), u8>>, rested: bool) -> &'static str {
    match (showing, sat) {
        // Locked, and no service there: the page can say how to turn it on.
        (Some(crate::portal::LOCKED_NO_SERVICE), _) => "off",
        (Some(2), _) => "asking",
        (Some(1), Some(Ok(()))) => "open",
        (Some(1), Some(Err(why))) if why == why_byte(Refused::Busy) => "taken",
        // Not on that computer's list yet: it was made his own while the computer was locked, and is
        // brought when the screen is next unlocked there.
        (Some(1), Some(Err(why))) if why == why_byte(Refused::NotTicked) => "later",
        (Some(1), Some(Err(why))) if why == why_byte(Refused::PermissionBox) => "asking",
        (Some(1), Some(Err(why))) if why == why_byte(Refused::NotLocked) => "none",
        (Some(1), Some(Err(_))) => "lost",
        (Some(1), None) if rested => "quiet",
        _ => "none",
    }
}

/// What came with a piece of the picture.
#[derive(Debug, PartialEq, Eq)]
pub enum Piece {
    /// A whole picture: how wide and high it is, and its frames for the decoder, in order.
    Frames((u16, u16), Vec<Frame>),
    /// A piece of one; ask for the next at once.
    More,
    /// Nothing new on the screen; ask again in a moment.
    Nothing,
    /// The sitting is over.
    Over,
}

/// One sitting at one computer's lock screen.
pub struct Sitting {
    secret: Secret,
    service: DeviceId,
    knock: Option<Knock>,
    way: Option<Way>,
    part: Vec<u8>,
}

impl Sitting {
    /// With the device's own key and the service key held for that computer.
    pub fn new(secret: Secret, service: DeviceId) -> Sitting {
        Sitting {
            secret,
            service,
            knock: None,
            way: None,
            part: Vec::new(),
        }
    }

    /// The computer's fresh number came: the first handshake message to send. Nothing when it is no number.
    pub fn number(&mut self, number: &[u8]) -> Option<Vec<u8>> {
        let number: [u8; 32] = number.try_into().ok()?;
        let (knock, first) = Knock::first(&self.secret, &self.service, &number)?;
        self.knock = Some(knock);
        self.way = None;
        self.part.clear();
        Some(first)
    }

    /// The answer to the handshake. `Err`: why not, as the service says it; 0 when the answer is none or
    /// does not fit this device's key and the service key it holds.
    pub fn begun(&mut self, answer: &[u8]) -> Result<(), u8> {
        let knock = self.knock.take().ok_or(0)?;
        match answer {
            [OK, reply @ ..] => {
                self.way = Some(knock.answered(reply).ok_or(0)?);
                Ok(())
            }
            [NO, why] => Err(*why),
            _ => Err(0),
        }
    }

    /// Whether it sits.
    pub fn open(&self) -> bool {
        self.way.is_some()
    }

    /// One thing to say, sealed. Nothing when it does not sit.
    pub fn say(&mut self, ask: &Ask) -> Option<Vec<u8>> {
        self.way.as_mut()?.seal(&ask.to_bytes())
    }

    /// The computer's answer to the ask for the next piece of the picture.
    pub fn piece(&mut self, answer: &[u8]) -> Piece {
        let over = |s: &mut Sitting| {
            s.way = None;
            s.part.clear();
            Piece::Over
        };
        match answer {
            [NO, WHY_NOTHING_NEW] if self.way.is_some() => Piece::Nothing,
            [OK, sealed @ ..] => {
                let Some(plain) = self.way.as_mut().and_then(|way| way.open(sealed)) else {
                    return over(self);
                };
                let Some((&mark, data)) = plain.split_first() else {
                    return over(self);
                };
                if self.part.len() + data.len() > PICTURE_MAX || (mark != MORE && mark != LAST) {
                    return over(self);
                }
                self.part.extend_from_slice(data);
                if mark == MORE {
                    return Piece::More;
                }
                match frame::unpack(&std::mem::take(&mut self.part)) {
                    Some((size, frames)) => Piece::Frames(size, frames),
                    None => over(self),
                }
            }
            _ => over(self),
        }
    }
}
