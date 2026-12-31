//! The sealed way between a device and the service: Noise KK, by the `snow` library and nothing of
//! our own. Both ends know the other's public key from the ticking, so a handshake only fits between
//! exactly these two. Whatever carries the bytes between them can read nothing, change nothing, and
//! bring nothing a second time or out of order.
//!
//! Only the library's own handshake and transport calls are used. The keys here are for the lock screen
//! and nothing else: not a device's connection key.
//!
//! The service hands out a fresh random number before every handshake, and both ends mix it in. So a
//! device's first message fits one number only: brought again later, it fits nothing.

use crate::guard::{Channel, Handshake};
use joyportal_contract::wire::DeviceId;
use snow::{Builder, HandshakeState, TransportState};
use zeroize::Zeroize;

/// What both ends speak. A change here is a change on the phone too.
const PATTERN: &str = "Noise_KK_25519_AESGCM_SHA256";
/// Mixed into every handshake, so that one made for anything else never fits here.
const PROLOGUE: &[u8; 24] = b"joy portal lock screen 1";
const MESSAGE_MAX: usize = 65535;
const SEAL: usize = 16;
/// The most that goes into one sealed message. A picture is sent in pieces no larger than this.
pub const PLAIN_MAX: usize = MESSAGE_MAX - SEAL;

/// The secret half of a lock-screen key. Wiped when dropped; never printed.
pub struct Secret([u8; 32]);

impl Secret {
    /// A fresh pair from the system's randomness: the secret half and the public half.
    pub fn fresh() -> Option<(Secret, DeviceId)> {
        let mut pair = Builder::new(PATTERN.parse().ok()?)
            .generate_keypair()
            .ok()?;
        let secret = pair.private.as_slice().try_into().ok().map(Secret);
        let public = pair.public.as_slice().try_into().ok().map(DeviceId);
        pair.private.zeroize();
        secret.zip(public)
    }

    /// From where it is kept.
    pub fn from_bytes(bytes: [u8; 32]) -> Secret {
        Secret(bytes)
    }

    /// For keeping it: in the system's own safe place, never in a file of ours or a log.
    pub fn bytes(&self) -> &[u8; 32] {
        &self.0
    }
}

impl Drop for Secret {
    fn drop(&mut self) {
        self.0.zeroize();
    }
}

impl std::fmt::Debug for Secret {
    fn fmt(&self, f: &mut std::fmt::Formatter) -> std::fmt::Result {
        f.write_str("a secret key")
    }
}

/// What both ends mix into the handshake: our own mark, then the service's number for this one time.
fn prologue(number: &[u8; 32]) -> [u8; 56] {
    let mut out = [0u8; 56];
    out[..24].copy_from_slice(PROLOGUE);
    out[24..].copy_from_slice(number);
    out
}

fn builder<'a>(
    mine: &'a Secret,
    theirs: &'a DeviceId,
    prologue: &'a [u8; 56],
) -> Option<Builder<'a>> {
    Builder::new(PATTERN.parse().ok()?)
        .prologue(prologue)
        .ok()?
        .local_private_key(&mine.0)
        .ok()?
        .remote_public_key(&theirs.0)
        .ok()
}

fn seal(way: &mut TransportState, plain: &[u8]) -> Option<Vec<u8>> {
    if plain.len() > PLAIN_MAX {
        return None;
    }
    let mut out = vec![0; plain.len() + SEAL];
    let n = way.write_message(plain, &mut out).ok()?;
    out.truncate(n);
    Some(out)
}

fn open(way: &mut TransportState, sealed: &[u8]) -> Option<Vec<u8>> {
    if sealed.len() > MESSAGE_MAX {
        return None;
    }
    let mut out = vec![0; sealed.len()];
    let n = way.read_message(sealed, &mut out).ok()?;
    out.truncate(n);
    Some(out)
}

/// The service's side of the handshake: its own secret key against one ticked device's public key.
pub struct Service(Secret);

impl Service {
    /// With the service's own secret key.
    pub fn new(secret: Secret) -> Service {
        Service(secret)
    }
}

struct Sealed(TransportState);

impl Channel for Sealed {
    fn open(&mut self, sealed: &[u8]) -> Option<Vec<u8>> {
        open(&mut self.0, sealed)
    }
    fn seal(&mut self, plain: &[u8]) -> Option<Vec<u8>> {
        seal(&mut self.0, plain)
    }
}

impl Handshake for Service {
    fn fresh(&self) -> Option<[u8; 32]> {
        let mut number = [0u8; 32];
        getrandom::fill(&mut number).ok()?;
        Some(number)
    }

    fn answer(
        &self,
        device: &DeviceId,
        number: &[u8; 32],
        first: &[u8],
    ) -> Option<(Vec<u8>, Box<dyn Channel>)> {
        let prologue = prologue(number);
        let mut state = builder(&self.0, device, &prologue)?
            .build_responder()
            .ok()?;
        let mut none = [0u8; MESSAGE_MAX];
        // The handshake carries nothing of its own; one that does is not ours.
        if first.len() > MESSAGE_MAX || state.read_message(first, &mut none).ok()? != 0 {
            return None;
        }
        let mut reply = vec![0u8; 128];
        let n = state.write_message(&[], &mut reply).ok()?;
        reply.truncate(n);
        let way = state.into_transport_mode().ok()?;
        Some((reply, Box::new(Sealed(way))))
    }
}

/// The device's side, between its first message and the service's answer.
pub struct Knock(HandshakeState);

impl Knock {
    /// Begins: the device's secret key, the service's public key as kept from the ticking, and the
    /// number the service just gave. Gives the first message to send.
    pub fn first(mine: &Secret, service: &DeviceId, number: &[u8; 32]) -> Option<(Knock, Vec<u8>)> {
        let prologue = prologue(number);
        let mut state = builder(mine, service, &prologue)?.build_initiator().ok()?;
        let mut first = vec![0u8; 128];
        let n = state.write_message(&[], &mut first).ok()?;
        first.truncate(n);
        Some((Knock(state), first))
    }

    /// The service's answer came. Nothing when it was not made by the service whose key the device kept.
    pub fn answered(mut self, reply: &[u8]) -> Option<Way> {
        let mut none = [0u8; MESSAGE_MAX];
        if reply.len() > MESSAGE_MAX || self.0.read_message(reply, &mut none).ok()? != 0 {
            return None;
        }
        self.0.into_transport_mode().ok().map(Way)
    }
}

/// The device's end of the sealed way.
pub struct Way(TransportState);

impl Way {
    /// Seals one message for the service. Each is good once, and only in the order they were sealed.
    pub fn seal(&mut self, plain: &[u8]) -> Option<Vec<u8>> {
        seal(&mut self.0, plain)
    }

    /// Opens what the service sealed. After one that does not open, end the sitting.
    pub fn open(&mut self, sealed: &[u8]) -> Option<Vec<u8>> {
        open(&mut self.0, sealed)
    }
}
