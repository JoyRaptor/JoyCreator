//! A device that breaks the rules on request.

use crate::memory::{MemoryLink, Node};
use joyportal_contract::conn::Conn;
use joyportal_contract::door::Rights;
use joyportal_contract::messages::*;
use joyportal_contract::names::Name;
use joyportal_contract::wire::{Field, Id, Line};
use joyportal_contract::{DeviceId, Kind, Lane, Message};
use joyportal_link::{Link, LinkError};
use std::sync::Arc;

/// One way to misbehave. Falling asleep is [`Node::sleep`], a stolen address [`crate::Air::impostor`], and a cut in
/// the middle [`MemoryLink::cut_after`].
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Mischief {
    /// The same key press twice, with the same number.
    Repeat,
    /// The second message before the first.
    Reorder,
    /// A head that promises four gigabytes.
    AbsurdSize,
    /// A kind nobody has defined.
    UnknownKind,
    /// Speaks major version 0.
    OlderVersion,
    /// Speaks major version 2.
    NewerVersion,
    /// Speaks minor version 9 of our major: allowed.
    NewerMinor,
    /// Asks before greeting.
    NoGreeting,
    /// A key press on the files lane.
    WrongLane,
    /// Bytes that mean nothing.
    Garbage,
    /// An answer nobody asked for.
    UnaskedAnswer,
    /// File bytes without an offer.
    UnofferedFile,
    /// A file whose path holds this.
    BadPath(&'static str),
}

/// A connection where every byte can be chosen.
pub struct Raw {
    /// The link itself.
    pub link: Arc<MemoryLink>,
    sent: [u64; 4],
}

impl Raw {
    /// Connect without saying anything.
    pub fn connect(node: &Node, to: &DeviceId) -> Result<Raw, LinkError> {
        Ok(Raw {
            link: node.dial(to)?,
            sent: [0; 4],
        })
    }

    /// Greet properly, both halves.
    pub fn greet(&mut self) -> &mut Raw {
        self.say(&Conn::hello(DeviceKind::Other, Line::tidy("Trouble")).into());
        self.say(
            &HelloBack {
                major: 1,
                minor: 0,
                you_may: Rights::NONE,
            }
            .into(),
        )
    }

    /// A valid message with its right number, whether or not it is allowed.
    pub fn say(&mut self, m: &Message) -> &mut Raw {
        let lane = m.kind().lane();
        self.sent[lane as usize] += 1;
        self.numbered(m, self.sent[lane as usize])
    }

    /// A valid message with any number.
    pub fn numbered(&mut self, m: &Message, number: u64) -> &mut Raw {
        if let Ok(f) = m.frame(number) {
            self.bytes(m.kind().lane(), &f);
        }
        self
    }

    /// Any head and body, with the right number.
    pub fn made_up(&mut self, lane: Lane, kind: u16, len: u32, body: &[u8]) -> &mut Raw {
        self.sent[lane as usize] += 1;
        let mut f = Vec::new();
        kind.put(&mut f);
        len.put(&mut f);
        self.sent[lane as usize].put(&mut f);
        f.extend_from_slice(body);
        self.bytes(lane, &f)
    }

    /// Any bytes.
    pub fn bytes(&mut self, lane: Lane, b: &[u8]) -> &mut Raw {
        let _ = self.link.send(lane, b);
        self
    }

    /// Greet if that is part of it, then misbehave.
    pub fn play(&mut self, m: Mischief) -> &mut Raw {
        let key = |down| Message::from(Key { usage: 4, down });
        let req = Id([0x66; 16]);
        let hello = |major, minor| {
            let mut h = Conn::hello(DeviceKind::Other, Line::tidy("Trouble"));
            (h.major, h.minor) = (major, minor);
            Message::from(h)
        };
        match m {
            Mischief::OlderVersion => return self.say(&hello(0, 3)),
            Mischief::NewerVersion => return self.say(&hello(2, 0)),
            Mischief::NewerMinor => return self.say(&hello(1, 9)),
            Mischief::NoGreeting => return self.say(&key(true)),
            _ => self.greet(),
        };
        let next = self.sent[0] + 1;
        match m {
            Mischief::Repeat => self.say(&key(true)).numbered(&key(true), next),
            Mischief::Reorder => self
                .numbered(&key(false), next + 1)
                .numbered(&key(true), next),
            Mischief::AbsurdSize => self.made_up(Lane::Files, Kind::FileData as u16, u32::MAX, &[]),
            Mischief::UnknownKind => self.made_up(Lane::Talk, 0x7777, 5, b"hello"),
            Mischief::WrongLane => self.made_up(Lane::Files, Kind::Key as u16, 3, &[0, 4, 1]),
            Mischief::Garbage => self.bytes(Lane::Input, &[0xFF; 300]),
            Mischief::UnaskedAnswer => self.say(
                &Roots {
                    req,
                    roots: empty(),
                }
                .into(),
            ),
            Mischief::UnofferedFile => self.say(
                &FileEnd {
                    req,
                    item: 0,
                    hash: [0; 32],
                }
                .into(),
            ),
            Mischief::BadPath(p) => self.offer(req).bad_start(req, &["ok", p]),
            _ => self,
        }
    }

    /// A proper offer named "ok".
    pub fn offer(&mut self, req: Id) -> &mut Raw {
        if let Ok(name) = Name::new("ok") {
            self.say(
                &FileOffer {
                    req,
                    name,
                    items: 1,
                    bytes: 1,
                }
                .into(),
            );
        }
        self
    }

    /// A `FileStart` with names that `RelPath` would never have made.
    pub fn bad_start(&mut self, req: Id, names: &[&str]) -> &mut Raw {
        let mut b = Vec::new();
        req.put(&mut b);
        0u32.put(&mut b);
        b.push(names.len() as u8);
        for n in names {
            (n.len() as u16).put(&mut b);
            b.extend_from_slice(n.as_bytes());
        }
        false.put(&mut b);
        1u64.put(&mut b);
        1u64.put(&mut b);
        self.made_up(Lane::Files, Kind::FileStart as u16, b.len() as u32, &b)
    }
}

fn empty<T: Clone, const N: usize>() -> joyportal_contract::wire::List<T, N> {
    joyportal_contract::wire::List::new(Vec::new())
        .unwrap_or_else(|_| unreachable!("empty always fits"))
}
