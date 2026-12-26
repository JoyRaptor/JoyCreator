//! Test only (feature `lab`): a bad network between two devices in one process. Packets never touch a socket:
//! iroh is given this in place of its own transports, so QUIC, its congestion control and its timers are all real.

#![allow(missing_docs)]

use std::{
    cmp::Reverse,
    collections::{BinaryHeap, HashMap},
    io,
    path::{Path, PathBuf},
    sync::{Arc, LazyLock, Mutex, Weak},
    task::{Context, Poll},
    thread,
    time::{Duration, Instant},
};

use iroh::endpoint::{
    Builder,
    transports::{CustomEndpoint, CustomSender, CustomTransport, RecvInfo, Transmit},
};
use iroh::{
    EndpointId, RelayMode, RelayUrl,
    tls::CaTlsConfig,
    address_lookup::{AddressLookup, EndpointData, EndpointInfo, Item},
};
use iroh_base::{CustomAddr, TransportAddr};
use joyportal_link::lock;
use tokio::sync::mpsc;

const TRANSPORT: u64 = 0x4A50;
/// IP and UDP headers, counted against the link's speed.
const HEADERS: usize = 28;

/// One direction of a link.
#[derive(Clone, Copy, Debug)]
pub struct Path1 {
    /// One way.
    pub delay: Duration,
    /// Up to this much more, at random.
    pub jitter: Duration,
    /// Bytes a second.
    pub rate: f64,
    /// How long the queue in front of the link may get before it drops.
    pub queue: Duration,
    /// Share lost at random, 0 to 1.
    pub loss: f64,
    /// Chance per packet that a burst starts.
    pub burst_start: f64,
    /// Chance per packet that it ends.
    pub burst_end: f64,
    /// Share lost inside a burst.
    pub burst_loss: f64,
    /// Share held back so that later packets overtake it.
    pub reorder: f64,
}

struct Due {
    at: Instant,
    seq: u64,
    to: usize,
    from: CustomAddr,
    data: Vec<u8>,
}

impl PartialEq for Due {
    fn eq(&self, o: &Self) -> bool {
        (self.at, self.seq) == (o.at, o.seq)
    }
}
impl Eq for Due {}
impl PartialOrd for Due {
    fn partial_cmp(&self, o: &Self) -> Option<std::cmp::Ordering> {
        Some(self.cmp(o))
    }
}
impl Ord for Due {
    fn cmp(&self, o: &Self) -> std::cmp::Ordering {
        (self.at, self.seq).cmp(&(o.at, o.seq))
    }
}

struct Node {
    key: [u8; 32],
    /// Which address it has now.
    home: u8,
    tx: mpsc::UnboundedSender<(CustomAddr, Vec<u8>)>,
    addrs: n0_watcher::Watchable<Vec<CustomAddr>>,
}

struct State {
    nodes: [Option<Node>; 2],
    /// Index by sender.
    paths: [Path1; 2],
    busy_until: [Instant; 2],
    last_due: [Instant; 2],
    in_burst: [bool; 2],
    down_until: Option<Instant>,
    heap: BinaryHeap<Reverse<Due>>,
    seq: u64,
    rng: u64,
    /// Packets offered, and dropped, per sender.
    sent: [u64; 2],
    lost: [u64; 2],
}

impl State {
    fn random(&mut self) -> f64 {
        self.rng ^= self.rng << 13;
        self.rng ^= self.rng >> 7;
        self.rng ^= self.rng << 17;
        (self.rng >> 11) as f64 / (1u64 << 53) as f64
    }

    fn address(&self, node: usize) -> Option<CustomAddr> {
        let n = self.nodes[node].as_ref()?;
        let mut data = n.key.to_vec();
        data.push(n.home);
        Some(CustomAddr::from_parts(TRANSPORT, &data))
    }

    fn offer(&mut self, from: usize, to: &CustomAddr, data: &[u8]) {
        let other = 1 - from;
        if self.address(other).as_ref() != Some(to) {
            return;
        }
        self.sent[from] += 1;
        let now = Instant::now();
        let p = self.paths[from];
        let burst = if self.in_burst[from] {
            self.random() >= p.burst_end
        } else {
            self.random() < p.burst_start
        };
        self.in_burst[from] = burst;
        let loss = if burst { p.burst_loss } else { p.loss };
        let start = self.busy_until[from].max(now);
        if self.down_until.is_some_and(|t| now < t)
            || self.random() < loss
            || start - now > p.queue
        {
            self.lost[from] += 1;
            return;
        }
        let out = start + Duration::from_secs_f64((data.len() + HEADERS) as f64 / p.rate);
        self.busy_until[from] = out;
        let mut at = out + p.delay + p.jitter.mul_f64(self.random());
        if self.random() < p.reorder {
            at += p.delay / 2 + Duration::from_millis(5);
        } else {
            // Jitter alone does not reorder.
            at = at.max(self.last_due[from]);
            self.last_due[from] = at;
        }
        let Some(source) = self.address(from) else {
            return;
        };
        self.seq += 1;
        self.heap.push(Reverse(Due {
            at,
            seq: self.seq,
            to: other,
            from: source,
            data: data.to_vec(),
        }));
    }
}

/// A link between two devices. The one plugged in first is node 0.
#[derive(Clone)]
pub struct Net(Arc<Mutex<State>>);

static PLUGGED: LazyLock<Mutex<HashMap<PathBuf, (Net, usize)>>> = LazyLock::new(Mutex::default);

impl Net {
    pub fn new(from_first: Path1, to_first: Path1) -> Net {
        let now = Instant::now();
        let state = Arc::new(Mutex::new(State {
            nodes: [None, None],
            paths: [from_first, to_first],
            busy_until: [now; 2],
            last_due: [now; 2],
            in_burst: [false; 2],
            down_until: None,
            heap: BinaryHeap::new(),
            seq: 0,
            rng: 0x2545_F491_4F6C_DD1D,
            sent: [0; 2],
            lost: [0; 2],
        }));
        let weak = Arc::downgrade(&state);
        let _ = thread::Builder::new()
            .name("lab-net".into())
            .spawn(move || deliver(&weak));
        Net(state)
    }

    /// The device whose network state is kept in `state_dir` uses this link from its next start.
    pub fn plug(&self, state_dir: &Path, node: usize) {
        lock(&PLUGGED).insert(state_dir.to_path_buf(), (self.clone(), node));
    }

    /// Nothing gets through for this long.
    pub fn cut(&self, time: Duration) {
        let mut s = lock(&self.0);
        s.down_until = Some(Instant::now() + time);
        s.heap.clear();
    }

    /// The device gets a new address; what was on the way to the old one is lost.
    pub fn move_node(&self, node: usize) {
        let mut s = lock(&self.0);
        let Some(n) = s.nodes[node].as_mut() else {
            return;
        };
        n.home += 1;
        let at = s.address(node);
        if let (Some(at), Some(n)) = (at, s.nodes[node].as_ref()) {
            let _ = n.addrs.set(vec![at]);
        }
    }

    /// Packets offered and dropped, for each sender.
    pub fn counts(&self) -> ([u64; 2], [u64; 2]) {
        let s = lock(&self.0);
        (s.sent, s.lost)
    }
}

fn deliver(state: &Weak<Mutex<State>>) {
    while let Some(state) = state.upgrade() {
        {
            let mut s = lock(&state);
            let now = Instant::now();
            while s.heap.peek().is_some_and(|d| d.0.at <= now) {
                let Some(Reverse(d)) = s.heap.pop() else { break };
                // To an address left behind meanwhile: gone.
                if let Some(n) = &s.nodes[d.to] {
                    let _ = n.tx.send((d.from, d.data));
                }
            }
        }
        drop(state);
        thread::sleep(Duration::from_micros(500));
    }
}

static RELAY_ONLY: LazyLock<Mutex<HashMap<PathBuf, Vec<RelayUrl>>>> = LazyLock::new(Mutex::default);

/// From its next start the device whose network state is kept in `state_dir` has no direct way at all, takes the test
/// relays' own certificates, and is at home on one of `home` only, whatever it is set to use for calling others.
pub fn relay_only(state_dir: &Path, home: &[RelayUrl]) {
    lock(&RELAY_ONLY).insert(state_dir.to_path_buf(), home.to_vec());
}

/// Put the lab in place of the real transports, when this device was plugged in.
pub(crate) fn apply(builder: Builder, state_dir: &Path, key: EndpointId) -> Builder {
    if let Some(home) = lock(&RELAY_ONLY).get(state_dir).cloned() {
        return builder
            .clear_ip_transports()
            .relay_mode(RelayMode::custom(home))
            .ca_tls_config(CaTlsConfig::insecure_skip_verify());
    }
    let Some((net, node)) = lock(&PLUGGED).get(state_dir).cloned() else {
        return builder;
    };
    builder
        .clear_ip_transports()
        .clear_relay_transports()
        .address_lookup(Find(net.clone()))
        .add_custom_transport(Arc::new(Port {
            net,
            node,
            key: *key.as_bytes(),
        }))
}

/// Where the other one is, as discovery would say it.
#[derive(Debug)]
struct Find(Net);

impl AddressLookup for Find {
    fn publish(&self, _data: &EndpointData) {}

    fn resolve(
        &self,
        id: EndpointId,
    ) -> Option<n0_future::stream::Boxed<Result<Item, iroh::address_lookup::Error>>> {
        let at = {
            let s = lock(&self.0.0);
            let node = (0..2).find(|n| {
                s.nodes[*n]
                    .as_ref()
                    .is_some_and(|x| x.key == *id.as_bytes())
            })?;
            s.address(node)?
        };
        let info = EndpointInfo {
            endpoint_id: id,
            data: EndpointData::from_iter([TransportAddr::Custom(at)]),
        };
        Some(Box::pin(n0_future::stream::once(Ok(Item::new(
            info, "lab", None,
        )))))
    }
}

#[derive(Debug)]
struct Port {
    net: Net,
    node: usize,
    key: [u8; 32],
}

impl std::fmt::Debug for Net {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.write_str("lab::Net")
    }
}

impl CustomTransport for Port {
    fn bind(&self) -> io::Result<Box<dyn CustomEndpoint>> {
        let (tx, rx) = mpsc::unbounded_channel();
        let addrs = n0_watcher::Watchable::new(Vec::new());
        let mut s = lock(&self.net.0);
        let home = s.nodes[self.node].as_ref().map_or(0, |n| n.home);
        s.nodes[self.node] = Some(Node {
            key: self.key,
            home,
            tx,
            addrs: addrs.clone(),
        });
        if let Some(a) = s.address(self.node) {
            let _ = addrs.set(vec![a]);
        }
        Ok(Box::new(End {
            net: self.net.clone(),
            node: self.node,
            rx,
            addrs,
        }))
    }
}

#[derive(Debug)]
struct End {
    net: Net,
    node: usize,
    rx: mpsc::UnboundedReceiver<(CustomAddr, Vec<u8>)>,
    addrs: n0_watcher::Watchable<Vec<CustomAddr>>,
}

impl CustomEndpoint for End {
    fn watch_local_addrs(&self) -> n0_watcher::Direct<Vec<CustomAddr>> {
        self.addrs.watch()
    }

    fn create_sender(&self) -> Arc<dyn CustomSender> {
        Arc::new(Sender {
            net: self.net.clone(),
            node: self.node,
        })
    }

    fn poll_recv(
        &mut self,
        cx: &mut Context,
        bufs: &mut [io::IoSliceMut<'_>],
        metas: &mut [noq_udp::RecvMeta],
        recv_infos: &mut [RecvInfo],
    ) -> Poll<io::Result<usize>> {
        let mut n = 0;
        while n < bufs.len() {
            match self.rx.poll_recv(cx) {
                Poll::Ready(Some((from, data))) => {
                    if data.len() > bufs[n].len() {
                        continue;
                    }
                    bufs[n][..data.len()].copy_from_slice(&data);
                    metas[n].len = data.len();
                    metas[n].stride = data.len();
                    recv_infos[n] = RecvInfo::new(from, None);
                    n += 1;
                }
                Poll::Ready(None) => {
                    return Poll::Ready(Err(io::Error::other("lab closed")));
                }
                Poll::Pending => break,
            }
        }
        if n == 0 {
            Poll::Pending
        } else {
            Poll::Ready(Ok(n))
        }
    }
}

#[derive(Debug)]
struct Sender {
    net: Net,
    node: usize,
}

impl CustomSender for Sender {
    fn is_valid_send_addr(&self, addr: &CustomAddr) -> bool {
        addr.id() == TRANSPORT
    }

    fn poll_send(
        &self,
        _cx: &mut Context,
        dst: &CustomAddr,
        _src: Option<&CustomAddr>,
        transmit: &Transmit<'_>,
    ) -> Poll<io::Result<()>> {
        let size = transmit.segment_size.unwrap_or(transmit.contents.len()).max(1);
        let mut s = lock(&self.net.0);
        for datagram in transmit.contents.chunks(size) {
            s.offer(self.node, dst, datagram);
        }
        Poll::Ready(Ok(()))
    }
}
