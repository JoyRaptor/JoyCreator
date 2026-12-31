//! The Windows lock screen from one of the owner's own devices. See `portal/LOCKSCREEN.md`.
//!
//! The lock is the device's key, not the program that carries its messages: Portal runs as the person,
//! so anything of his could pose as it. What is here:
//!
//! - [`press`]: the few things a device may ask for, and nothing that names a file or a command.
//! - [`ticked`]: the devices the owner ticked "Also at the lock screen" for on this computer.
//! - [`guard`]: the rules. Only a ticked device, only while Windows says the session is locked, never at
//!   a permission box, one device at a time, at a human pace, and the computer shows that someone is there.
//! - [`noise`]: the sealed way between a device and the service, by an established library.
//! - [`carry`]: the few things the carrier may say to the service, one message in and one out.
//! - [`frame`]: the picture as bytes: the live screen's own encoded frames, one after the other.
//! - [`portal`]: Portal's end on the computer: sets the service's list right from its own, and carries.
//! - [`phone`]: the device's end: its key, the service key it holds to, one sitting.
//! - [`helper`]: the talk between the service and the helper it starts on the lock screen.
//! - [`probe`]: whether a picture can be taken at the lock screen, as a few yes-or-no answers.
//! - [`store`]: the service's own key, made at its first start, and the list it reads.
//! - [`service`] (Windows): the service itself. Building it installs nothing; only Windows can start it.
//! - [`win`] (Windows): what is showing by Windows' own word, and a press as Windows' input.
//! - [`pipe`] (Windows): the local channel and who may open it. A thin fence, said plainly.
//!
//! Building or testing this crate installs nothing, registers nothing and presses nothing real.

#![deny(unsafe_code)]

pub mod carry;
pub mod frame;
pub mod guard;
pub mod helper;
pub mod noise;
pub mod phone;
#[cfg(windows)]
#[allow(unsafe_code)]
pub mod pipe;
pub mod portal;
pub mod press;
pub mod probe;
#[cfg(windows)]
#[allow(unsafe_code)]
pub mod service;
pub mod store;
pub mod ticked;
#[cfg(windows)]
#[allow(unsafe_code)]
pub mod win;
