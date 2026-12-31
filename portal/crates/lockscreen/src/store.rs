//! The two things the service keeps: its own secret key and the list of ticked devices.
//!
//! Both lie where only the system account can read or write. The key is made by the service itself at
//! its first start; it never passes through the administrator window and there is no copy anywhere. If
//! it is ever lost, a new one is made and no device's kept half fits it any more; Portal then brings the
//! devices anew by itself. The list is written by the service alone, from what the signed-in person's
//! Portal brings (see `carry`).

use crate::noise::Secret;
use crate::ticked::Ticked;
use joyportal_contract::wire::DeviceId;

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
///
/// With it comes its public half, which devices are given. The two are kept as one piece of 64 bytes,
/// so that one cannot be there without the other.
pub fn service_key(vault: &dyn Vault) -> Option<(Secret, DeviceId)> {
    key_at(vault, KEY)
}

/// The same for a key kept under another name: a device's own key for the lock screen is kept so too.
pub fn key_at(vault: &dyn Vault, name: &str) -> Option<(Secret, DeviceId)> {
    let split = |kept: &[u8]| {
        let (secret, public) = kept.split_first_chunk::<32>()?;
        Some((
            Secret::from_bytes(*secret),
            DeviceId(public.try_into().ok()?),
        ))
    };
    match vault.read(name).ok()? {
        Some(kept) => split(&kept),
        None => {
            let (secret, public) = Secret::fresh()?;
            let both = zeroize::Zeroizing::new([&secret.bytes()[..], &public.0].concat());
            if !vault.write(name, &both) {
                return None;
            }
            let back = zeroize::Zeroizing::new(vault.read(name).ok()??);
            (*back == *both).then_some((secret, public))
        }
    }
}

/// Keeps the list. `false` when it could not be kept and read back exactly.
pub fn keep(vault: &dyn Vault, list: &Ticked) -> bool {
    let bytes = list.to_bytes();
    vault.write(TICKED, &bytes) && vault.read(TICKED) == Ok(Some(bytes))
}

/// The devices on the list. Whatever is wrong with the list (missing, unreadable, not exactly a list), the
/// answer is the empty list: then nobody may sit down.
pub fn ticked(vault: &dyn Vault) -> Ticked {
    vault
        .read(TICKED)
        .ok()
        .flatten()
        .and_then(|bytes| Ticked::from_bytes(&bytes))
        .unwrap_or_default()
}
