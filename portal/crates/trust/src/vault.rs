//! Where secrets lie.

use zeroize::Zeroizing;

/// The store could not be read or written. The text comes from the system and holds no secret.
#[derive(Clone, PartialEq, Eq, Debug)]
pub struct VaultError(pub String);

/// A place for a few small secrets, each under a name.
pub trait Vault: Send {
    /// `None` when there is no such entry. Anything else that goes wrong is an error, never `None`.
    fn read(&self, name: &str) -> Result<Option<Zeroizing<Vec<u8>>>, VaultError>;
    /// Write it, over an older one.
    fn write(&self, name: &str, secret: &[u8]) -> Result<(), VaultError>;
    /// Take it away. It is fine when there was none.
    fn delete(&self, name: &str) -> Result<(), VaultError>;
}

/// Windows' Credential Manager, for the signed-in user. It touches only the names it is given, and never lists.
#[cfg(windows)]
pub struct WindowsVault;

#[cfg(windows)]
fn entry(name: &str) -> Result<keyring::Entry, VaultError> {
    keyring::Entry::new_with_target(name, "Joy Portal", "Joy Portal").map_err(plain)
}

#[cfg(windows)]
#[allow(clippy::needless_pass_by_value)]
fn plain(e: keyring::Error) -> VaultError {
    VaultError(e.to_string())
}

#[cfg(windows)]
impl Vault for WindowsVault {
    fn read(&self, name: &str) -> Result<Option<Zeroizing<Vec<u8>>>, VaultError> {
        match entry(name)?.get_secret() {
            Ok(s) => Ok(Some(Zeroizing::new(s))),
            Err(keyring::Error::NoEntry) => Ok(None),
            Err(e) => Err(plain(e)),
        }
    }
    fn write(&self, name: &str, secret: &[u8]) -> Result<(), VaultError> {
        entry(name)?.set_secret(secret).map_err(plain)
    }
    fn delete(&self, name: &str) -> Result<(), VaultError> {
        match entry(name)?.delete_credential() {
            Ok(()) | Err(keyring::Error::NoEntry) => Ok(()),
            Err(e) => Err(plain(e)),
        }
    }
}
