//! The talk between the service and its helper.
//!
//! The service cannot see or press on anyone's screen; the helper, which it starts on the lock screen,
//! can. They talk over the helper's own input and output, which nobody else holds. The helper decides
//! nothing: it answers what is showing, presses what it is told, shows the sign and gives the picture.
//! [`Remote`] is the service's end and is a [`Desktop`] for the guard; [`run`] is the helper's end around
//! the real desktop. When the helper is gone or says anything unexpected, the answer is "not said", which
//! the guard refuses.

use crate::carry::showing_byte;
use crate::guard::{Desktop, Showing};
use crate::press::{Ask, Press};
use std::cell::RefCell;
use std::io::{self, Read, Write};

const SHOWING: u8 = 1;
const PRESS: u8 = 2;
const SIGN: u8 = 3;
const PICTURE: u8 = 4;
/// The most one message may hold: a whole picture.
pub const MESSAGE_MAX: usize = 64 * 1024 * 1024;

fn write(to: &mut impl Write, message: &[u8]) -> io::Result<()> {
    to.write_all(&(message.len() as u32).to_be_bytes())?;
    to.write_all(message)?;
    to.flush()
}

fn read(from: &mut impl Read) -> io::Result<Vec<u8>> {
    let mut len = [0u8; 4];
    from.read_exact(&mut len)?;
    let len = u32::from_be_bytes(len) as usize;
    if len > MESSAGE_MAX {
        return Err(io::ErrorKind::InvalidData.into());
    }
    let mut message = vec![0; len];
    from.read_exact(&mut message)?;
    Ok(message)
}

/// The service's end: the helper's desktop, as far as the guard needs it.
pub struct Remote<R: Read, W: Write> {
    ends: RefCell<Option<(R, W)>>,
}

impl<R: Read, W: Write> Remote<R, W> {
    /// Around the helper's output (read here) and input (written here).
    pub fn new(from: R, to: W) -> Remote<R, W> {
        Remote {
            ends: RefCell::new(Some((from, to))),
        }
    }

    /// Whether the helper still answers. Once it failed to, it is not asked again.
    pub fn alive(&self) -> bool {
        self.ends.borrow().is_some()
    }

    fn ask(&self, message: &[u8]) -> Option<Vec<u8>> {
        let mut ends = self.ends.borrow_mut();
        let (from, to) = ends.as_mut()?;
        let answer = write(to, message).and_then(|()| read(from));
        if answer.is_err() {
            *ends = None;
        }
        answer.ok()
    }
}

impl<R: Read, W: Write> Desktop for Remote<R, W> {
    fn showing(&self) -> Showing {
        match self.ask(&[SHOWING]).as_deref() {
            Some([1]) => Showing::Lock,
            Some([2]) => Showing::PermissionBox,
            Some([3]) => Showing::Person,
            _ => Showing::Unknown,
        }
    }

    fn press(&self, press: &Press) -> bool {
        let message = [&[PRESS][..], &Ask::Press(*press).to_bytes()].concat();
        self.ask(&message).as_deref() == Some(&[1])
    }

    fn sign(&self, device: Option<&str>) -> bool {
        let message = [&[SIGN][..], device.unwrap_or_default().as_bytes()].concat();
        self.ask(&message).as_deref() == Some(&[1])
    }

    fn picture(&self) -> Option<Vec<u8>> {
        self.ask(&[PICTURE]).filter(|picture| !picture.is_empty())
    }
}

/// The helper's end: answers the service from the real desktop until the service hangs up.
///
/// The helper looks for itself before it presses: it presses only while its own desktop is the lock
/// screen, whatever it is told. So a mistake in the service cannot press on his desktop.
pub fn run(desk: &impl Desktop, mut from: impl Read, mut to: impl Write) -> io::Result<()> {
    loop {
        let message = match read(&mut from) {
            Ok(message) => message,
            // The service hung up: the sign goes with it.
            Err(_) => {
                desk.sign(None);
                return Ok(());
            }
        };
        let locked = desk.showing() == Showing::Lock;
        let answer = match message.split_first() {
            Some((&SHOWING, [])) => vec![showing_byte(desk.showing())],
            Some((&PRESS, press)) => match Ask::from_bytes(press) {
                Some(Ask::Press(press)) if locked => vec![u8::from(desk.press(&press))],
                _ => vec![0],
            },
            Some((&SIGN, [])) => vec![u8::from(desk.sign(None))],
            Some((&SIGN, name)) => match std::str::from_utf8(name) {
                Ok(name) if locked => vec![u8::from(desk.sign(Some(name)))],
                _ => vec![0],
            },
            Some((&PICTURE, [])) if locked => desk.picture().unwrap_or_default(),
            _ => Vec::new(),
        };
        write(&mut to, &answer)?;
    }
}
