//! This device's own key, and the list of paired devices, safely kept on this computer.
//!
//! # What protects the key, and from whom
//!
//! The key lies in Windows' Credential Manager. Windows locks it with the owner's Windows sign-in.
//!
//! - **It protects against** another person with an account of their own on this computer, and against somebody who
//!   takes the disk out or copies the files, as long as they do not have the owner's Windows password.
//! - **It does not protect against** a program that runs as the same Windows user: it can ask Windows for the key just as
//!   Portal does. Nor against somebody who sits at the unlocked computer, or an administrator who means harm.
//!
//! The list of paired devices is a file. It is not secret from the same user (it holds names, public keys and rights), but
//! it carries a seal made with a second secret from the same place, so a changed, cut or foreign list is not believed.
//!
//! # Going back to an older list
//!
//! Every saved list has a number, one higher each time, and Windows' store holds the last number. An older file is
//! refused, so a removed device does not come back with it. **What remains:** whoever puts back the file AND Windows' store
//! together, as a restored image of the whole disk does, brings back that whole day, and Portal cannot see it. After such a
//! restore, look through the list of devices. A program of the same user could do it too.
//!
//! # How to use it
//!
//! [`Trust::open`] once, give [`Trust::shared_door`] to every connection, and call [`Trust::save`] after every round of listening:
//! it writes only when something changed.

mod disk;
mod key;
mod list;
mod trust;
mod vault;

#[cfg(test)]
mod tests;

pub use disk::Place;
pub use key::{DeviceKey, Signer, signed};
pub use trust::{
    Answer, NEW_DEVICE_MAY, NoRandom, NotOpen, NotSaved, Outcome, Trouble, Trust, fresh_word,
    outcome,
};
#[cfg(windows)]
pub use vault::WindowsVault;
pub use vault::{Vault, VaultError};
