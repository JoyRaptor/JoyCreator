//! Random and altered bytes: no crash, and never more memory than one message may need.
//! Alone in its file because it counts every reservation of the whole program.
#![allow(unsafe_code)] // Only to count what the system's own allocator is asked for.

use joyportal_contract::door::{Peer, Rights};
use joyportal_contract::messages::{BODY_MAX, DeviceKind, HEAD};
use joyportal_contract::wire::Line;
use joyportal_contract::{Conn, DeviceId, Door, Event, Kind, Lane, Message, samples};
use std::alloc::{GlobalAlloc, Layout, System};
use std::sync::atomic::{AtomicUsize, Ordering::Relaxed};

struct Counting;
static LARGEST: AtomicUsize = AtomicUsize::new(0);

unsafe impl GlobalAlloc for Counting {
    unsafe fn alloc(&self, l: Layout) -> *mut u8 {
        LARGEST.fetch_max(l.size(), Relaxed);
        unsafe { System.alloc(l) }
    }
    unsafe fn dealloc(&self, p: *mut u8, l: Layout) {
        unsafe { System.dealloc(p, l) }
    }
    unsafe fn realloc(&self, p: *mut u8, l: Layout, n: usize) -> *mut u8 {
        LARGEST.fetch_max(n, Relaxed);
        unsafe { System.realloc(p, l, n) }
    }
}

#[global_allocator]
static COUNTING: Counting = Counting;

/// The largest single reservation while `f` runs.
fn largest(f: impl FnOnce()) -> usize {
    LARGEST.store(0, Relaxed);
    f();
    LARGEST.load(Relaxed)
}

/// Small repeatable random numbers (xorshift), so a failure can be run again.
struct Dice(u64);
impl Dice {
    fn roll(&mut self) -> u64 {
        self.0 ^= self.0 << 13;
        self.0 ^= self.0 >> 7;
        self.0 ^= self.0 << 17;
        self.0
    }
    fn below(&mut self, n: usize) -> usize {
        (self.roll() % n.max(1) as u64) as usize
    }
    fn bytes(&mut self, n: usize) -> Vec<u8> {
        (0..n).map(|_| self.roll() as u8).collect()
    }
}

const THEM: DeviceId = DeviceId([9; 32]);

fn door(paired: bool) -> Door {
    let mut d = Door::new(DeviceId([1; 32]));
    if paired {
        d.restore(
            THEM,
            Peer {
                name: Line::tidy("them"),
                device: DeviceKind::Other,
                rights: Rights::MINE,
            },
        );
    }
    d
}

/// Everything some bytes mean.
fn receive(c: &mut Conn, d: &Door, lane: Lane, mut bytes: &[u8]) -> Vec<Event> {
    std::iter::from_fn(|| c.next(d, lane, &mut bytes)).collect()
}
/// A decoded list may need more room than its bytes, but never much more.
const FAIR: usize = 2 * BODY_MAX;

// One test, so that nothing else runs and reserves memory at the same time.
#[test]
fn hostile_bytes() {
    let mut dice = Dice(0x1234_5678_9abc_def1);
    let mut accepted = 0;

    let most = largest(|| {
        for round in 0..200_000 {
            let kind = Kind::ALL[dice.below(Kind::ALL.len())];
            let n = if round % 100 == 0 {
                dice.below(BODY_MAX)
            } else {
                dice.below(200)
            };
            let _ = Message::decode(kind, &dice.bytes(n));
        }
    });
    assert!(
        most <= FAIR,
        "random bytes made us reserve {most} bytes at once"
    );

    let samples: Vec<(Kind, Vec<u8>)> = samples::all()
        .iter()
        .map(|m| (m.kind(), m.encode().unwrap()))
        .collect();
    let most = largest(|| {
        for _ in 0..200_000 {
            let (kind, good) = &samples[dice.below(samples.len())];
            let mut b = good.clone();
            for _ in 0..=dice.below(3) {
                match dice.below(3) {
                    0 if !b.is_empty() => {
                        let at = dice.below(b.len());
                        b[at] = dice.roll() as u8;
                    }
                    1 => b.truncate(dice.below(b.len() + 1)),
                    _ => b.insert(dice.below(b.len() + 1), dice.roll() as u8),
                }
            }
            // What is still accepted must mean exactly those bytes: there is one way to write each message.
            if let Ok(m) = Message::decode(*kind, &b) {
                accepted += 1;
                // Except where a later version may know more: unknown rights and device kinds are read as less.
                let grows = matches!(
                    kind,
                    Kind::Hello | Kind::HelloBack | Kind::YouMay | Kind::PairAsk | Kind::PairWord | Kind::Introduce | Kind::Vouch
                );
                let again = m.encode().unwrap();
                assert!(
                    again == b || grows && Message::decode(*kind, &again) == Ok(m.clone()),
                    "{m:?} was read from bytes it would not write"
                );
            }
        }
    });
    assert!(
        most <= FAIR,
        "altered bytes made us reserve {most} bytes at once"
    );
    assert!(
        accepted > 1000,
        "the altered bytes were all refused, so this tested little: {accepted}"
    );

    // The same against a whole connection, from a paired device.
    let door_open = door(true);
    let most = largest(|| {
        for _ in 0..5_000 {
            let mut c = Conn::new(THEM);
            for _ in 0..4 {
                let lane = Lane::ALL[dice.below(4)];
                let mut b = dice.bytes(64);
                b[0] = 0;
                b[1] = dice.below(24) as u8;
                if dice.below(2) == 0 {
                    b[2..5].fill(0);
                    b[6..14].copy_from_slice(&1u64.to_be_bytes());
                }
                receive(&mut c, &door_open, lane, &b);
            }
        }
    });
    assert!(
        most <= FAIR,
        "a paired device made us reserve {most} bytes at once"
    );

    // Every kind with a length one above its limit, and with the largest number there is: only the head is needed.
    for kind in Kind::ALL {
        for len in [kind.max_body() as u32 + 1, u32::MAX] {
            let mut head = (*kind as u16).to_be_bytes().to_vec();
            head.extend(len.to_be_bytes());
            head.extend(1u64.to_be_bytes());
            assert_eq!(head.len(), HEAD);
            let mut c = Conn::new(THEM);
            let most = largest(|| {
                let e = receive(&mut c, &door_open, kind.lane(), &head);
                assert!(
                    matches!(e[..], [Event::Close(_)]),
                    "{kind:?} with length {len} was not refused"
                );
            });
            assert!(
                most < 1024,
                "{kind:?}: {most} bytes reserved for a promise of {len}"
            );
        }
    }

    // A list that promises its full 128 entries and brings none.
    let promise = [&samples::REQ.0[..], &128u16.to_be_bytes()].concat();
    let most = largest(|| assert!(Message::decode(Kind::Folder, &promise).is_err()));
    assert!(
        most < 256,
        "{most} bytes reserved for entries that never came"
    );

    // A stranger gets no memory at all for a body, even an honest one.
    let shut = door(false);
    for m in samples::all() {
        let f = m.frame(1).unwrap();
        let mut c = Conn::new(THEM);
        let most = largest(|| {
            let e = receive(&mut c, &shut, m.kind().lane(), &f[..HEAD]);
            assert!(matches!(e[..], [Event::Close(_)]), "{m:?}");
        });
        assert!(
            most < 1024,
            "{m:?}: a stranger made us reserve {most} bytes"
        );
    }
}
