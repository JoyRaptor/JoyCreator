//! This device's own key.

use crate::trust::NoRandom;
use ed25519_dalek::SigningKey;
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

    /// The secret half, 32 bytes (Ed25519), for the encrypted connection and nothing else. Never write or log it.
    pub fn secret(&self) -> &[u8; 32] {
        &self.secret
    }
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
