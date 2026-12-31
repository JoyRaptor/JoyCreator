//! This device's own key.

use crate::trust::NoRandom;
use ed25519_dalek::{Signature, Signer as _, SigningKey, VerifyingKey};
use joyportal_contract::DeviceId;
use zeroize::Zeroizing;

const MARK: &[u8; 4] = b"JPK1";
const LEN: usize = 4 + 32 * 3;

/// The key that IS this device. It cannot be printed or copied, and is wiped from memory at the end.
pub struct DeviceKey {
    secret: Zeroizing<[u8; 32]>,
    id: DeviceId,
}

impl DeviceKey {
    fn from_secret(secret: Zeroizing<[u8; 32]>) -> DeviceKey {
        let id = DeviceId(SigningKey::from_bytes(&secret).verifying_key().to_bytes());
        DeviceKey { secret, id }
    }

    /// The public half: how other devices know this one.
    pub fn id(&self) -> DeviceId {
        self.id
    }

    /// The secret half, 32 bytes (Ed25519), for the encrypted connection. Never write or log it.
    pub fn secret(&self) -> &[u8; 32] {
        &self.secret
    }

    /// What signs in this device's name. Its texts begin with `SAID`, which nothing the connection signs does.
    pub fn signer(&self) -> Signer {
        Signer(SigningKey::from_bytes(&self.secret))
    }
}

const SAID: &[u8] = b"Joy Portal, said by a device: ";

/// Signs in this device's name; see [`DeviceKey::signer`].
pub struct Signer(SigningKey);

impl Signer {
    /// The signature of `words`.
    pub fn sign(&self, words: &[u8]) -> [u8; 64] {
        self.0.sign(&[SAID, words].concat()).to_bytes()
    }
}

/// Whether the device `by` signed `words`.
pub fn signed(by: &DeviceId, words: &[u8], signature: &[u8; 64]) -> bool {
    let signature = Signature::from_bytes(signature);
    VerifyingKey::from_bytes(&by.0).is_ok_and(|k| k.verify_strict(&[SAID, words].concat(), &signature).is_ok())
}

pub(crate) fn random() -> Result<Zeroizing<[u8; 32]>, NoRandom> {
    let mut b = Zeroizing::new([0; 32]);
    getrandom::getrandom(&mut *b).map_err(|_| NoRandom)?;
    Ok(b)
}

/// What lies in the store: the device's key, and the secret that seals the list.
pub(crate) struct Secrets {
    pub(crate) device: DeviceKey,
    pub(crate) seal: Zeroizing<[u8; 32]>,
}

impl Secrets {
    pub(crate) fn fresh() -> Result<Secrets, NoRandom> {
        Ok(Secrets {
            device: DeviceKey::from_secret(random()?),
            seal: random()?,
        })
    }

    pub(crate) fn to_bytes(&self) -> Zeroizing<Vec<u8>> {
        let mut b = Zeroizing::new(Vec::with_capacity(LEN));
        b.extend_from_slice(MARK);
        b.extend_from_slice(&*self.device.secret);
        b.extend_from_slice(&self.device.id.0);
        b.extend_from_slice(&*self.seal);
        b
    }

    /// `None` when these bytes are not what we wrote.
    pub(crate) fn from_bytes(b: &[u8]) -> Option<Secrets> {
        if b.len() != LEN || !b.starts_with(MARK) {
            return None;
        }
        let part = |n: usize| {
            let mut p = Zeroizing::new([0; 32]);
            p.copy_from_slice(&b[4 + 32 * n..4 + 32 * (n + 1)]);
            p
        };
        let device = DeviceKey::from_secret(part(0));
        (device.id.0 == *part(1)).then(|| Secrets {
            device,
            seal: part(2),
        })
    }
}
