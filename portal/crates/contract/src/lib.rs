//! Joy Portal's contract in code. `CONTRACT.md` says the same in words.
//!
//! Nothing here opens a connection, reads a disk or draws. Bytes go in, decisions come out.

pub mod clip;
pub mod conn;
pub mod door;
pub mod engine;
pub mod messages;
pub mod names;
pub mod pairing;
pub mod pen;
#[cfg(feature = "samples")]
pub mod samples;
pub mod wire;

pub use conn::{Conn, Event};
pub use door::{Allowed, Door, Peer, Refusal, Right, Rights};
pub use messages::{Class, Kind, Lane, Message};
pub use wire::{Bad, DeviceId, Id};

/// The version this code speaks. A different major cannot talk; the lower minor of the two is used.
pub const VERSION: Version = Version { major: 1, minor: 12 };

/// A contract version.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub struct Version {
    /// Goes up when old and new cannot understand each other.
    pub major: u16,
    /// Goes up when message kinds are added.
    pub minor: u16,
}

impl Version {
    /// What two devices speak together, or `None` when they cannot.
    pub fn agree(self, other: Version) -> Option<Version> {
        (self.major == other.major).then(|| Version {
            major: self.major,
            minor: self.minor.min(other.minor),
        })
    }
}

/// SHA-256 over several parts, in order. The callers fix each part's length or put the variable one last.
pub fn digest(parts: &[&[u8]]) -> [u8; 32] {
    use sha2::Digest;
    let mut h = sha2::Sha256::new();
    for p in parts {
        h.update(p);
    }
    h.finalize().into()
}
