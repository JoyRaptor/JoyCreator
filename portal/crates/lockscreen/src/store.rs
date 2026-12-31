//! The two things the service keeps: its own secret key and the list of ticked devices.
//!
//! The key is made by the service itself at its first start and lies where only the system account can
//! read it. It never passes through the administrator window and there is no copy anywhere. If it is
//! ever lost, a new one is made, no device's kept half fits it any more, and every tick has to be made
//! anew. The list is written by the administrator step and only ever read here.

use crate::noise::Secret;
use crate::ticked::Ticked;

/// The name the key is kept under.
pub const KEY: &str = "Key";
/// The name the list is kept under.
pub const TICKED: &str = "Ticked";

/// The place could not be looked at.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub struct Unreadable;

/// Where the two are kept. Windows' registry is one (see `win`); tests make their own.
pub trait Vault {
    /// What is kept under `name`. `Ok(None)` when nothing is; `Err` when it could not be looked at.
    fn read(&self, name: &str) -> Result<Option<Vec<u8>>, Unreadable>;
    /// Keeps `bytes` under `name`. `false` when that failed.
    fn write(&self, name: &str, bytes: &[u8]) -> bool;
}

/// The service's secret key: the one that is kept, or a new one made and kept when there is none.
///
/// Nothing when the place could not be read, when what lies there is not a key (something is wrong, and
/// writing over it would hide that), or when a new key could not be kept and read back: a key that is
/// not kept would be another one at the next start.
pub fn service_key(vault: &dyn Vault) -> Option<Secret> {
    match vault.read(KEY).ok()? {
        Some(kept) => Some(Secret::from_bytes(kept.as_slice().try_into().ok()?)),
        None => {
            let (secret, _) = Secret::fresh()?;
            if !vault.write(KEY, secret.bytes()) {
                return None;
            }
            let back = vault.read(KEY).ok()??;
            (back.as_slice() == secret.bytes()).then_some(secret)
        }
    }
}

/// The ticked devices. Whatever is wrong with the list (missing, unreadable, not exactly a list), the
/// answer is the empty list: then nobody may sit down.
pub fn ticked(vault: &dyn Vault) -> Ticked {
    vault
        .read(TICKED)
        .ok()
        .flatten()
        .and_then(|bytes| Ticked::from_bytes(&bytes))
        .unwrap_or_default()
}
