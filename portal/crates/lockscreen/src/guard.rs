//! The rules of the lock screen from afar, kept in one place and free of Windows so they can be tried
//! on a made-up desktop.
//!
//! - Only a device on the ticked list, proved by its key in the handshake. Who carried the bytes does
//!   not matter and is not asked.
//! - Only while Windows says the session is locked. A permission box is refused, and so is anything
//!   that is not plainly the lock screen. This is asked again before every single press.
//! - One device at a time, at a human pace. It ends within seconds when the device or whatever carries
//!   its messages is gone, and after a while when nothing is pressed.
//! - The picture is under the same rules as the presses: none without a sitting, none unless locked.
//! - While a device is there the computer's own screen says so.
//! - Nothing typed is kept or written down: the log's events cannot hold a key.

use crate::press::{Ask, Press};
use crate::ticked::Ticked;
use joyportal_contract::wire::DeviceId;

/// What the computer's screen is showing, by Windows' own word.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Showing {
    /// The lock screen of a session that is locked.
    Lock,
    /// A permission box (User Account Control). A different risk; not in this version.
    PermissionBox,
    /// The person's own desktop. Portal itself serves that; this service keeps out.
    Person,
    /// Windows did not say. Treated as not locked.
    Unknown,
}

/// The computer, as far as these rules need it. Windows is one; tests make their own.
pub trait Desktop {
    /// What is showing right now.
    fn showing(&self) -> Showing;
    /// Does one thing at the lock screen. `false` when Windows did not take it.
    fn press(&self, press: &Press) -> bool;
    /// Shows on the computer's own screen that this device is at the lock screen, or takes the sign away.
    /// `false` when the sign could not be shown: then nobody sits down.
    fn sign(&self, device: Option<&str>) -> bool;
    /// The screen's picture, if it changed since it was last asked for. The guard asks only for a
    /// device that is sitting, and only while the lock screen is what shows.
    fn picture(&self) -> Option<Vec<u8>> {
        None
    }
    /// Whether a picture can be taken here at all, as a few yes-or-no answers and no picture (see
    /// [`crate::probe`]). Asked only while the lock screen is what shows.
    fn probe(&self) -> u8 {
        0
    }
}

/// The sealed way between one device and this service, after the handshake. The real one is an
/// established two-way handshake with both known keys; none is written by hand here.
pub trait Channel {
    /// Opens what the device sealed. Nothing when it was changed, made by someone else, or came twice.
    fn open(&mut self, sealed: &[u8]) -> Option<Vec<u8>>;
    /// Seals something for the device. Nothing when it is too large for one message.
    fn seal(&mut self, plain: &[u8]) -> Option<Vec<u8>>;
}

/// The handshake's answering side: the service's secret key against one ticked device's public key.
pub trait Handshake {
    /// 32 fresh random bytes from the system, or nothing when the system gave none.
    fn fresh(&self) -> Option<[u8; 32]>;
    /// Answers a device's first message. Gives the bytes to send back and the sealed way, or nothing when
    /// the message was not made with that device's key, for this service, and for this very `number`.
    fn answer(
        &self,
        device: &DeviceId,
        number: &[u8; 32],
        first: &[u8],
    ) -> Option<(Vec<u8>, Box<dyn Channel>)>;
}

/// Why something was not done.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Refused {
    /// The device is not ticked for the lock screen on this computer.
    NotTicked,
    /// The session is not locked.
    NotLocked,
    /// A permission box is showing. Not from afar in this version.
    PermissionBox,
    /// Another device is at the lock screen.
    Busy,
    /// The handshake did not fit the device's key.
    Handshake,
    /// No number was asked for first, or it was used already, or it is too old.
    NoNumber,
    /// A message was changed, made by someone else, or came twice. The sitting is over.
    Sealed,
    /// The message was none of the few that exist. The sitting is over.
    Unknown,
    /// Too many presses at once. This one is dropped.
    TooFast,
    /// No device is at the lock screen.
    Nobody,
    /// The computer could not show on its own screen that a device is there. Without that, nobody sits down.
    NoSign,
    /// Windows did not take the press.
    NotTaken,
}

/// What may be written down. None of these can hold a key, a character or a place on the screen.
#[derive(Clone, PartialEq, Eq, Debug)]
pub enum Event {
    /// A device sat down at the lock screen.
    Began(String),
    /// It left, or was sent away.
    Ended,
    /// Something was pressed.
    Pressed,
    /// Something was refused.
    Refused(Refused),
}

/// Where events go.
pub trait Log {
    /// Writes one down.
    fn note(&self, event: Event);
}

/// A number from [`Guard::knock`] is good for one handshake, begun within this long.
pub const NUMBER_MS: u64 = 10_000;
/// A sitting ends when nothing was pressed for this long.
pub const IDLE_MS: u64 = 120_000;
/// A sitting ends when nothing at all was heard from the device for this long: the phone or Portal is
/// gone. A device says [`Ask::Here`] every second or so.
pub const QUIET_MS: u64 = 5_000;
/// How many presses may come in one burst, and again each second. A pointer on the move sends many.
pub const PACE: u64 = 120;

struct Sitting {
    device: DeviceId,
    channel: Box<dyn Channel>,
    /// Presses still allowed right now, in thousandths.
    left: u64,
    /// When the pace was last reckoned.
    last_ms: u64,
    /// When a proper message last came, of any kind.
    heard_ms: u64,
    /// When something was last pressed, or the sitting began.
    pressed_ms: u64,
}

/// Keeps the rules.
pub struct Guard<D: Desktop> {
    desktop: D,
    ticked: Ticked,
    handshake: Box<dyn Handshake>,
    log: Box<dyn Log>,
    sitting: Option<Sitting>,
    /// The number handed out last, and when. Good once.
    number: Option<([u8; 32], u64)>,
}

impl<D: Desktop> Guard<D> {
    /// With the list as it is now; [`Guard::relist`] brings a newer one.
    pub fn new(
        desktop: D,
        ticked: Ticked,
        handshake: Box<dyn Handshake>,
        log: Box<dyn Log>,
    ) -> Guard<D> {
        Guard {
            desktop,
            ticked,
            handshake,
            log,
            sitting: None,
            number: None,
        }
    }

    /// The devices that may sit down.
    pub fn ticked(&self) -> &Ticked {
        &self.ticked
    }

    /// The list as it is now. A device that sits and is no longer on it is sent away at once.
    pub fn relist(&mut self, ticked: Ticked) {
        if self
            .sitting()
            .is_some_and(|device| ticked.find(&device).is_none())
        {
            self.end();
        }
        self.ticked = ticked;
    }

    /// The device that is at the lock screen, if one is.
    pub fn sitting(&self) -> Option<DeviceId> {
        self.sitting.as_ref().map(|s| s.device)
    }

    fn refuse(&self, why: Refused) -> Refused {
        self.log.note(Event::Refused(why));
        why
    }

    fn locked(&self) -> Result<(), Refused> {
        match self.desktop.showing() {
            Showing::Lock => Ok(()),
            Showing::PermissionBox => Err(Refused::PermissionBox),
            Showing::Person | Showing::Unknown => Err(Refused::NotLocked),
        }
    }

    /// The first step, before any handshake: a fresh random number for the device to make its
    /// handshake with. It is good once and for a few seconds, so a first message kept from earlier fits
    /// nothing later. A new number replaces the one before.
    pub fn knock(&mut self, now_ms: u64) -> Option<[u8; 32]> {
        let number = self.handshake.fresh()?;
        self.number = Some((number, now_ms));
        Some(number)
    }

    /// A device asks to sit down: `device` is the key it says it has, `first` its handshake message,
    /// made with the number from [`Guard::knock`]. Gives the handshake's answer to send back.
    pub fn begin(
        &mut self,
        device: &DeviceId,
        first: &[u8],
        now_ms: u64,
    ) -> Result<Vec<u8>, Refused> {
        self.look(now_ms);
        // Spent here, whatever comes of it.
        let number = match self.number.take() {
            Some((number, at)) if now_ms.saturating_sub(at) < NUMBER_MS => number,
            _ => return Err(self.refuse(Refused::NoNumber)),
        };
        let Some(known) = self.ticked.find(device) else {
            return Err(self.refuse(Refused::NotTicked));
        };
        let name = known.name.clone();
        if let Err(why) = self.locked() {
            return Err(self.refuse(why));
        }
        // The same device may come again, after a break in its connection; another must wait.
        if self.sitting.as_ref().is_some_and(|s| s.device != *device) {
            return Err(self.refuse(Refused::Busy));
        }
        let Some((answer, channel)) = self.handshake.answer(device, &number, first) else {
            return Err(self.refuse(Refused::Handshake));
        };
        self.sitting = Some(Sitting {
            device: *device,
            channel,
            left: PACE * 1000,
            last_ms: now_ms,
            heard_ms: now_ms,
            pressed_ms: now_ms,
        });
        // Shown on the computer's own screen first, or not at all.
        if !self.desktop.sign(Some(&name)) {
            self.sitting = None;
            self.desktop.sign(None);
            return Err(self.refuse(Refused::NoSign));
        }
        self.log.note(Event::Began(name));
        Ok(answer)
    }

    /// One sealed message from the device that is sitting.
    pub fn take(&mut self, sealed: &[u8], now_ms: u64) -> Result<(), Refused> {
        self.look(now_ms);
        let Some(sitting) = self.sitting.as_mut() else {
            return Err(self.refuse(Refused::Nobody));
        };
        let Some(plain) = sitting.channel.open(sealed) else {
            self.end();
            return Err(self.refuse(Refused::Sealed));
        };
        sitting.heard_ms = now_ms;
        let press = match Ask::from_bytes(&plain) {
            Some(Ask::Press(press)) => press,
            Some(Ask::Here) => return Ok(()),
            Some(Ask::End) => {
                self.end();
                return Ok(());
            }
            None => {
                self.end();
                return Err(self.refuse(Refused::Unknown));
            }
        };
        sitting.pressed_ms = now_ms;
        let since = now_ms.saturating_sub(sitting.last_ms);
        sitting.left = (sitting.left + since.saturating_mul(PACE)).min(PACE * 1000);
        sitting.last_ms = now_ms;
        if sitting.left < 1000 {
            return Err(self.refuse(Refused::TooFast));
        }
        sitting.left -= 1000;
        if !self.desktop.press(&press) {
            return Err(self.refuse(Refused::NotTaken));
        }
        self.log.note(Event::Pressed);
        Ok(())
    }

    /// Looks whether the sitting may go on: call it whenever Windows says something changed, and now
    /// and then. Ends the sitting the moment the lock screen is not what is showing, or nothing came.
    pub fn look(&mut self, now_ms: u64) {
        let Some(sitting) = &self.sitting else {
            return;
        };
        let idle = now_ms.saturating_sub(sitting.pressed_ms) >= IDLE_MS;
        let quiet = now_ms.saturating_sub(sitting.heard_ms) >= QUIET_MS;
        if idle || quiet || self.locked().is_err() {
            self.end();
        }
    }

    /// Whether a picture of the screen may go out right now. Ask before every single picture: only to a
    /// device that is sitting, and only while the lock screen is what is showing. At a permission box,
    /// on the person's own desktop or when Windows does not say, nothing is shown, and the sitting is over.
    pub fn may_show(&mut self, now_ms: u64) -> bool {
        self.look(now_ms);
        self.sitting.is_some()
    }

    /// What is showing right now, for a carrier that asks before any device sits down.
    pub fn showing(&self) -> Showing {
        self.desktop.showing()
    }

    /// Whether a picture can be taken at the lock screen: yes-or-no answers, no picture, so it needs no
    /// device. Nothing when the lock screen is not what shows.
    pub fn probe(&self) -> Option<u8> {
        self.locked().ok()?;
        Some(self.desktop.probe())
    }

    /// The screen's picture, if there is a new one and it may go out. Sealed piece by piece with
    /// [`Guard::seal`], which looks again each time.
    pub fn picture(&mut self) -> Option<Vec<u8>> {
        // Looked at before and after: a picture taken while the screen changed is not the lock screen's.
        self.locked().ok()?;
        self.sitting.as_ref()?;
        let picture = self.desktop.picture()?;
        self.locked().ok()?;
        Some(picture)
    }

    /// Whatever carried the device's messages hung up: the sitting is over at once.
    pub fn gone(&mut self) {
        self.end();
    }

    /// Sends the device away and takes the sign off the screen.
    pub fn end(&mut self) {
        if self.sitting.take().is_some() {
            self.desktop.sign(None);
            self.log.note(Event::Ended);
        }
    }

    /// Seals something for the device that is sitting: an answer, or a piece of the picture. Nothing
    /// when nobody is sitting or the lock screen is not what is showing, so a picture cannot be sealed
    /// by forgetting to ask [`Guard::may_show`].
    pub fn seal(&mut self, plain: &[u8], now_ms: u64) -> Option<Vec<u8>> {
        self.look(now_ms);
        self.sitting.as_mut().and_then(|s| s.channel.seal(plain))
    }
}
