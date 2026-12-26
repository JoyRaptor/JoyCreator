//! Connections inside one program.

use joyportal_contract::engine::Route;
use joyportal_contract::{DeviceId, Lane, digest};
use joyportal_link::{CHUNK_MAX, Link, LinkError, Network, lock};
use std::collections::{BTreeMap, VecDeque};
use std::sync::{Arc, Condvar, Mutex};
use std::time::Duration;

/// How much waits on one lane before it says it is full.
pub const LANE_ROOM: usize = 1 << 20;

/// The room in which all pretend devices of one test live.
#[derive(Default)]
pub struct Air {
    nodes: Mutex<BTreeMap<DeviceId, Place>>,
    bell: Condvar,
}

#[derive(Default)]
struct Place {
    awake: bool,
    /// Who really answers at this address, when it is somebody else.
    impostor: Option<DeviceId>,
    waiting: VecDeque<Arc<MemoryLink>>,
    wires: Vec<Arc<Wire>>,
}

impl Air {
    /// An empty room.
    pub fn new() -> Arc<Air> {
        Arc::default()
    }

    /// A device with this secret key. The same secret is the same device.
    pub fn join(self: &Arc<Air>, secret: &str) -> Node {
        let me = DeviceId(digest(&[b"pretend key", secret.as_bytes()]));
        lock(&self.nodes).entry(me).or_default().awake = true;
        Node {
            air: self.clone(),
            me,
        }
    }

    /// From now on `other` answers when somebody looks for `at`, as a thief on the same Wi-Fi might.
    pub fn impostor(&self, at: DeviceId, other: DeviceId) {
        lock(&self.nodes).entry(at).or_default().impostor = Some(other);
    }
}

/// One device's place in the room.
#[derive(Clone)]
pub struct Node {
    air: Arc<Air>,
    me: DeviceId,
}

impl Node {
    /// Fall asleep: every connection breaks at once and nobody can connect.
    pub fn sleep(&self) {
        if let Some(p) = lock(&self.air.nodes).get_mut(&self.me) {
            p.awake = false;
            p.waiting.clear();
            for w in p.wires.drain(..) {
                w.break_now();
            }
        }
    }

    /// Wake up.
    pub fn wake(&self) {
        if let Some(p) = lock(&self.air.nodes).get_mut(&self.me) {
            p.awake = true;
        }
    }

    /// Like `connect`, with the pretend link's extra handles.
    pub fn dial(&self, to: &DeviceId) -> Result<Arc<MemoryLink>, LinkError> {
        let mut nodes = lock(&self.air.nodes);
        if !nodes.get(&self.me).is_some_and(|p| p.awake) {
            return Err(LinkError::NoAnswer);
        }
        let place = nodes.get_mut(to).ok_or(LinkError::NoAnswer)?;
        // The real transport finds this out from the other side's key; here the list says who answers.
        if place.impostor.is_some_and(|i| i != *to) {
            return Err(LinkError::WrongKey);
        }
        if !place.awake {
            return Err(LinkError::NoAnswer);
        }
        let wire = Arc::new(Wire {
            state: Mutex::new(WireState::new()),
            bell: Condvar::new(),
        });
        let mine = Arc::new(MemoryLink {
            wire: wire.clone(),
            side: 0,
            peer: *to,
        });
        place.waiting.push_back(Arc::new(MemoryLink {
            wire: wire.clone(),
            side: 1,
            peer: self.me,
        }));
        place.wires.push(wire.clone());
        if let Some(p) = nodes.get_mut(&self.me) {
            p.wires.push(wire);
        }
        self.air.bell.notify_all();
        Ok(mine)
    }
}

impl Network for Node {
    fn me(&self) -> DeviceId {
        self.me
    }
    fn connect(&self, to: &DeviceId) -> Result<Arc<dyn Link>, LinkError> {
        Ok(self.dial(to)?)
    }
    fn accept(&self, wait: Duration) -> Result<Option<Arc<dyn Link>>, LinkError> {
        let mine = |n: &mut BTreeMap<DeviceId, Place>| {
            n.get_mut(&self.me).and_then(|p| p.waiting.pop_front())
        };
        let mut nodes = lock(&self.air.nodes);
        let mut got = mine(&mut nodes);
        if got.is_none() && !wait.is_zero() {
            nodes = self
                .air
                .bell
                .wait_timeout(nodes, wait)
                .unwrap_or_else(|e| e.into_inner())
                .0;
            got = mine(&mut nodes);
        }
        Ok(got.map(|l| l as Arc<dyn Link>))
    }
}

struct Wire {
    state: Mutex<WireState>,
    bell: Condvar,
}

struct WireState {
    /// What is on its way to side 0 and to side 1, lane by lane.
    to: [[VecDeque<u8>; 4]; 2],
    open: bool,
    /// The connection breaks after this many more bytes from that side.
    cut: [Option<usize>; 2],
}

impl WireState {
    fn new() -> WireState {
        WireState {
            to: Default::default(),
            open: true,
            cut: [None; 2],
        }
    }
}

impl Wire {
    fn break_now(&self) {
        let mut s = lock(&self.state);
        s.open = false;
        s.to = Default::default();
        self.bell.notify_all();
    }
}

/// One end of a pretend connection.
pub struct MemoryLink {
    wire: Arc<Wire>,
    side: usize,
    peer: DeviceId,
}

impl MemoryLink {
    /// Break the connection after this many more bytes from this end, in the middle of whatever it is saying.
    pub fn cut_after(&self, bytes: usize) {
        lock(&self.wire.state).cut[self.side] = Some(bytes);
    }
}

impl Link for MemoryLink {
    fn peer(&self) -> DeviceId {
        self.peer
    }

    fn send(&self, lane: Lane, bytes: &[u8]) -> Result<(), LinkError> {
        let mut s = lock(&self.wire.state);
        if !s.open {
            return Err(LinkError::Closed);
        }
        let (side, mut n) = (self.side, bytes.len());
        if s.to[1 - side][lane as usize].len() + n > LANE_ROOM {
            return Err(LinkError::Full);
        }
        if let Some(left) = s.cut[side] {
            n = n.min(left);
            s.cut[side] = Some(left - n);
            s.open = left > n;
        }
        s.to[1 - side][lane as usize].extend(&bytes[..n]);
        self.wire.bell.notify_all();
        Ok(())
    }

    fn room(&self, lane: Lane) -> usize {
        LANE_ROOM - lock(&self.wire.state).to[1 - self.side][lane as usize].len()
    }

    fn recv(&self, wait: Duration) -> Result<Option<(Lane, Vec<u8>)>, LinkError> {
        let mut s = lock(&self.wire.state);
        for again in [true, false] {
            for lane in Lane::ALL {
                let q = &mut s.to[self.side][*lane as usize];
                if !q.is_empty() {
                    let n = q.len().min(CHUNK_MAX);
                    return Ok(Some((*lane, q.drain(..n).collect())));
                }
            }
            if !s.open {
                return Err(LinkError::Closed);
            }
            if !again || wait.is_zero() {
                break;
            }
            s = self
                .wire
                .bell
                .wait_timeout(s, wait)
                .unwrap_or_else(|e| e.into_inner())
                .0;
        }
        Ok(None)
    }

    fn route(&self) -> Route {
        Route::Direct
    }

    fn close(&self) {
        lock(&self.wire.state).open = false;
        self.wire.bell.notify_all();
    }
}
