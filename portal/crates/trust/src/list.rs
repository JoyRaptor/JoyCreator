//! The list of paired devices as bytes: mark, format, number, content, seal.

use hmac::{Hmac, KeyInit, Mac};
use joyportal_contract::door::{Peer, Rights};
use joyportal_contract::messages::DeviceKind;
use joyportal_contract::wire::{Bad, Field, Line, Reader};
use joyportal_contract::{DeviceId, Door};
use sha2::Sha256;

const MARK: &[u8; 8] = b"JOYPAIRS";
const FORMAT: u16 = 1;
const SEAL: usize = 32;
/// The largest list: room for about ten thousand devices.
pub(crate) const FILE_MAX: usize = 1 << 20;

/// Everything about pairing that outlives the program.
#[derive(Default)]
pub(crate) struct Saved {
    pub(crate) answer_unknown: bool,
    pub(crate) peers: Vec<(DeviceId, Peer)>,
    pub(crate) removed: Vec<DeviceId>,
}

impl Saved {
    pub(crate) fn of(door: &Door) -> Saved {
        Saved {
            answer_unknown: door.answer_unknown,
            peers: door.peers().map(|(id, p)| (*id, p.clone())).collect(),
            removed: door.removed().copied().collect(),
        }
    }

    pub(crate) fn give_to(self, door: &mut Door) {
        door.answer_unknown = self.answer_unknown;
        for (id, p) in self.peers {
            door.restore(id, p);
        }
        for id in self.removed {
            door.remember_removed(id);
        }
    }

    pub(crate) fn content(&self) -> Vec<u8> {
        let mut b = Vec::new();
        self.answer_unknown.put(&mut b);
        (self.peers.len() as u32).put(&mut b);
        for (id, p) in &self.peers {
            id.put(&mut b);
            p.name.put(&mut b);
            p.device.put(&mut b);
            p.rights.put(&mut b);
        }
        (self.removed.len() as u32).put(&mut b);
        for id in &self.removed {
            id.put(&mut b);
        }
        b
    }

    fn read(b: &[u8]) -> Result<Saved, Bad> {
        let mut r = Reader::new(b);
        let mut s = Saved {
            answer_unknown: bool::take(&mut r)?,
            ..Saved::default()
        };
        for _ in 0..u32::take(&mut r)? {
            let id = DeviceId::take(&mut r)?;
            let name = Line::take(&mut r)?;
            let device = DeviceKind::take(&mut r)?;
            let rights = Rights::take(&mut r)?;
            let peer = Peer {
                name,
                device,
                rights,
            };
            s.peers.push((id, peer));
        }
        for _ in 0..u32::take(&mut r)? {
            s.removed.push(DeviceId::take(&mut r)?);
        }
        r.end()?;
        Ok(s)
    }
}

fn sealer(key: &[u8; 32]) -> Hmac<Sha256> {
    Hmac::new_from_slice(key).unwrap_or_else(|_| unreachable!("any length will do"))
}

/// The whole file.
pub(crate) fn sealed(content: &[u8], number: u64, key: &[u8; 32]) -> Vec<u8> {
    let mut b = MARK.to_vec();
    FORMAT.put(&mut b);
    number.put(&mut b);
    b.extend_from_slice(content);
    stamped(b, key)
}

/// With the seal at the end.
pub(crate) fn stamped(mut b: Vec<u8>, key: &[u8; 32]) -> Vec<u8> {
    let mut seal = sealer(key);
    seal.update(&b);
    b.extend_from_slice(&seal.finalize().into_bytes());
    b
}

/// Why a file was not taken.
#[derive(PartialEq, Eq, Debug)]
pub(crate) enum NotRead {
    /// Cut, changed, or not ours.
    Damaged,
    /// Ours and whole, but written by a later Portal.
    Newer,
}

/// Nothing inside is looked at before the seal is right.
pub(crate) fn opened(file: &[u8], key: &[u8; 32]) -> Result<(u64, Saved), NotRead> {
    if file.len() > FILE_MAX || file.len() < SEAL {
        return Err(NotRead::Damaged);
    }
    let (b, seal) = file.split_at(file.len() - SEAL);
    let mut s = sealer(key);
    s.update(b);
    s.verify_slice(seal).map_err(|_| NotRead::Damaged)?;
    let mut r = Reader::new(b);
    let head = |r: &mut Reader| {
        let mark = <[u8; 8]>::take(r)?;
        Ok::<_, Bad>((mark == *MARK, u16::take(r)?))
    };
    match head(&mut r) {
        Ok((true, FORMAT)) => {}
        Ok((true, f)) if f > FORMAT => return Err(NotRead::Newer),
        _ => return Err(NotRead::Damaged),
    }
    let number = u64::take(&mut r).map_err(|_| NotRead::Damaged)?;
    let saved = Saved::read(&b[b.len() - r.left()..]).map_err(|_| NotRead::Damaged)?;
    Ok((number, saved))
}
