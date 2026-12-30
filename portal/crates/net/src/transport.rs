//! `Link` and `Network` over iroh: `CONTRACT.md` chapter 3.
//!
//! `Talk` is not async, so each link keeps small queues that tokio tasks fill and empty.

use crate::pace::{Busy, Pace, SIP};
use std::{
    collections::{HashMap, VecDeque},
    net::SocketAddr,
    path::PathBuf,
    str::FromStr,
    sync::{
        Arc, Condvar, Mutex,
        atomic::{AtomicBool, AtomicUsize, Ordering},
        mpsc,
    },
    time::{Duration, Instant},
};

use iroh::{
    Endpoint, EndpointAddr, EndpointId, RelayConfig, RelayMode, RelayUrl, SecretKey, TransportAddr,
    endpoint::{
        Connection, IdleTimeout, QuicTransportConfig, RecvStream, SendStream, VarInt, presets,
    },
};
use iroh_mdns_address_lookup::MdnsAddressLookup;
use iroh_tickets::endpoint::EndpointTicket;
use joyportal_contract::{Class, DeviceId, Kind, Lane, engine::Route};
use joyportal_link::{CHUNK_MAX, Link, LinkError, Network, lock};
use tokio::{runtime::Runtime, sync::Notify};

/// How long a side that gives a connection up waits for the other to do the same.
const CLOSE_WAIT: Duration = Duration::from_secs(3);

use crate::{steady::SteadyConfig, store};

/// The protocol name. It stays the same across Portal versions.
pub const ALPN: &[u8] = b"joyportal/1";

const LANES: [Lane; 4] = [Lane::Input, Lane::Talk, Lane::Files, Lane::Screen];
/// Higher goes first.
const PRIORITY: [i32; 4] = [2, 1, 0, 0];
/// Bytes each lane may hold waiting to go out.
const OUT_MAX: [usize; 4] = [INPUT_ROOM, 512 << 10, FILES_ROOM, 1 << 20];
/// The same for the files lane.
pub const FILES_ROOM: usize = 1 << 20;
/// What `Link::room` says of the input lane when nothing waits in it.
pub const INPUT_ROOM: usize = 256 << 10;
/// No answer for this long (or three round trips) to what we sent: the input lane waits, so that movement adds up
/// behind it and not in QUIC's buffer, where it could not be merged any more.
const STALLED: Duration = Duration::from_millis(300);
/// Bytes each lane holds that `recv` has not taken yet. Then the sender is held back.
const IN_MAX: usize = 256 << 10;
const UNPAIRED_MAX: usize = 8;
/// How often a held files lane is looked at again.
const GATE_LOOK: Duration = Duration::from_millis(1);

/// The reasons to hold back the files lane: it waits while any of them is true.
type Gates = Arc<Mutex<Vec<Arc<AtomicBool>>>>;

const UNPAIRED_PATIENCE: Duration = Duration::from_secs(10);
const SETUP: Duration = Duration::from_secs(10);

/// The most direct addresses of one device we tell or keep.
pub const ADDRS_MAX: usize = 12;

/// Where a device can be reached now.
#[derive(Clone, Default, PartialEq, Eq)]
pub struct Whereabouts {
    /// Its present relay.
    pub relay: Option<String>,
    /// Its direct addresses.
    pub addrs: Vec<SocketAddr>,
}

impl std::fmt::Debug for Whereabouts {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        // Addresses stay out of logs.
        f.write_str("Whereabouts")
    }
}

/// Which relay carries traffic when a direct path cannot be made.
#[derive(Clone, PartialEq, Eq)]
pub enum RelayChoice {
    /// The free relays of the iroh project.
    Default,
    /// Your own relay.
    Custom {
        /// Its `https://` address.
        url: String,
        /// The access key, if it wants one. Kept like a password.
        key: Option<String>,
    },
    /// Several of your own, without keys.
    Several(Vec<String>),
    /// No relay: direct connections only.
    Off,
}

impl std::fmt::Debug for RelayChoice {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            Self::Default => f.write_str("Default"),
            // The address and key stay out of logs.
            Self::Custom { .. } => f.write_str("Custom"),
            Self::Several(_) => f.write_str("Several"),
            Self::Off => f.write_str("Off"),
        }
    }
}

fn relay_mode(choice: &RelayChoice) -> Result<RelayMode, NetError> {
    Ok(match choice {
        RelayChoice::Default => RelayMode::Default,
        RelayChoice::Custom { url, key } => {
            let url = RelayUrl::from_str(url).map_err(|_| NetError::BadRelay)?;
            let mut relay = RelayConfig::from(url);
            if let Some(key) = key {
                relay = relay.with_auth_token(key.clone());
            }
            RelayMode::Custom(relay.into())
        }
        RelayChoice::Several(urls) => {
            let urls: Result<Vec<RelayUrl>, _> = urls.iter().map(|u| RelayUrl::from_str(u)).collect();
            RelayMode::custom(urls.map_err(|_| NetError::BadRelay)?)
        }
        RelayChoice::Off => RelayMode::Disabled,
    })
}

/// How to start the network.
pub struct NetOptions {
    /// The relay to use.
    pub relay: RelayChoice,
    /// Listen on this address only. `None` listens on every interface.
    pub bind: Option<SocketAddr>,
    /// Find and be found on the local network (mDNS).
    pub local_discovery: bool,
    /// Where addresses of known devices are kept.
    pub state_dir: PathBuf,
    /// Whether this device is paired. Unpaired callers get very little (8 at once, 10 seconds each).
    pub paired: Arc<dyn Fn(&DeviceId) -> bool + Send + Sync>,
}

/// What can go wrong when starting or adding an address.
#[derive(Debug, thiserror::Error)]
pub enum NetError {
    /// The endpoint could not start.
    #[error("could not start: {0}")]
    Start(String),
    /// The relay address is not a URL.
    #[error("bad relay address")]
    BadRelay,
    /// The ticket could not be read.
    #[error("bad ticket")]
    BadTicket,
    /// A file problem.
    #[error(transparent)]
    Io(#[from] std::io::Error),
}

struct Shared {
    busy: Arc<crate::pace::Busy>,
    endpoint: Endpoint,
    paired: Arc<dyn Fn(&DeviceId) -> bool + Send + Sync>,
    addresses: Mutex<HashMap<DeviceId, EndpointAddr>>,
    book: PathBuf,
    /// Every relay we are set to use: a device away from us is at one of them.
    relays: Vec<RelayUrl>,
    /// Told when our own address or relay changes.
    moved: Mutex<Option<Arc<dyn Fn() + Send + Sync>>>,
    unpaired: AtomicUsize,
    handshakes: AtomicUsize,
    gates: Gates,
    /// Open connections, to say how good each link is.
    watched: Mutex<HashMap<DeviceId, Vec<Watched>>>,
}

/// From this round trip on a link is called slow.
const SLOW_RTT: Duration = Duration::from_millis(250);
/// A link that carries less than this a second, with files waiting all the while, is slow.
const SLOW_RATE: u64 = 150_000;
/// The stretch a speed is taken over.
const SLOW_LOOK: Duration = Duration::from_secs(3);

struct Watched {
    conn: Connection,
    queues: Arc<Queues>,
    /// Since when files have been waiting without a break, and the bytes sent then.
    since: Option<(Instant, u64)>,
    /// What the last whole stretch said.
    crawls: bool,
}

impl Watched {
    fn slow(&mut self) -> bool {
        let busy = lock(&self.queues.state).queued[Lane::Files as usize] > 0;
        let sent = self.conn.stats().udp_tx.bytes;
        match self.since {
            _ if !busy => self.since = None,
            None => self.since = Some((Instant::now(), sent)),
            Some((then, before)) if then.elapsed() >= SLOW_LOOK => {
                let rate = (sent.saturating_sub(before)) as f64 / then.elapsed().as_secs_f64();
                self.crawls = rate < SLOW_RATE as f64;
                self.since = Some((Instant::now(), sent));
            }
            Some(_) => {}
        }
        let paths = self.conn.paths();
        let far = paths
            .iter()
            .find(|p| p.is_selected())
            .is_some_and(|p| p.rtt() >= SLOW_RTT);
        far || self.crawls
    }
}

fn watch(shared: &Shared, peer: DeviceId, conn: Connection, queues: Arc<Queues>) {
    let mut watched = lock(&shared.watched);
    let list = watched.entry(peer).or_default();
    list.retain(|w| w.conn.close_reason().is_none());
    list.push(Watched {
        conn,
        queues,
        since: None,
        crawls: false,
    });
}

/// This device on the network. Do not use or drop it from inside an async runtime.
pub struct IrohNetwork {
    runtime: Option<Runtime>,
    shared: Arc<Shared>,
    incoming: Mutex<mpsc::Receiver<Option<Arc<dyn Link>>>>,
    wake: mpsc::SyncSender<Option<Arc<dyn Link>>>,
}

impl IrohNetwork {
    /// Starts listening. The key is used and never written or logged.
    pub fn start(secret: &[u8; 32], options: NetOptions) -> Result<Self, NetError> {
        std::fs::create_dir_all(&options.state_dir)?;
        let runtime = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .thread_name("portal-net")
            .enable_all()
            .build()?;
        let endpoint = runtime.block_on(bind(SecretKey::from_bytes(secret), &options))?;
        let book = options.state_dir.join("peers.json");
        let addresses = store::load::<Vec<String>>(&book)
            .unwrap_or_default()
            .iter()
            .filter_map(|t| EndpointTicket::from_str(t).ok())
            .map(|t| {
                let addr = t.endpoint_addr().clone();
                (DeviceId(*addr.id.as_bytes()), addr)
            })
            .collect();
        let relays = relay_mode(&options.relay)?.relay_map().urls();
        let shared = Arc::new(Shared {
            endpoint,
            relays,
            moved: Mutex::default(),
            paired: options.paired,
            addresses: Mutex::new(addresses),
            book,
            unpaired: AtomicUsize::new(0),
            handshakes: AtomicUsize::new(0),
            gates: Gates::default(),
            watched: Mutex::default(),
            busy: Arc::default(),
        });
        let (tx, incoming) = mpsc::sync_channel(16);
        let wake = tx.clone();
        runtime.spawn(listen(shared.clone(), tx));
        runtime.spawn(watch_moves(shared.clone()));
        Ok(Self {
            runtime: Some(runtime),
            shared,
            incoming: Mutex::new(incoming),
            wake,
        })
    }

    /// A string another device can use to reach this one.
    pub fn ticket(&self) -> String {
        let endpoint = &self.shared.endpoint;
        let local = endpoint.bound_sockets();
        let loopback = local.iter().all(|a| a.ip().is_loopback());
        if !loopback && let Some(rt) = &self.runtime {
            // Gives the relay a moment to be chosen; without one this just times out.
            rt.block_on(async {
                let _ = tokio::time::timeout(Duration::from_secs(3), endpoint.online()).await;
            });
        }
        let mut addr = endpoint.addr();
        if loopback {
            addr.addrs.extend(local.into_iter().map(TransportAddr::Ip));
        }
        EndpointTicket::new(addr).to_string()
    }

    /// As [`IrohNetwork::ticket`], but never waits: without a relay address if none is chosen yet.
    pub fn ticket_now(&self) -> String {
        let endpoint = &self.shared.endpoint;
        let local = endpoint.bound_sockets();
        let mut addr = endpoint.addr();
        if local.iter().all(|a| a.ip().is_loopback()) {
            addr.addrs.extend(local.into_iter().map(TransportAddr::Ip));
        }
        EndpointTicket::new(addr).to_string()
    }

    /// Where this device can be reached now, to tell its own devices.
    pub fn whereabouts(&self) -> Whereabouts {
        here(&self.shared.endpoint)
    }

    /// Call `f` whenever [`IrohNetwork::whereabouts`] may have changed. It runs on a network thread: only flag or wake.
    pub fn on_move(&self, f: Arc<dyn Fn() + Send + Sync>) {
        *lock(&self.shared.moved) = Some(f);
    }

    /// A paired device said where it is: this replaces what was kept for it. A relay we are not set to use is left
    /// out, so no message can send us to somebody else's server. Nothing usable changes nothing.
    pub fn learn(&self, id: &DeviceId, told: &Whereabouts) -> Result<(), NetError> {
        let Ok(key) = EndpointId::from_bytes(&id.0) else {
            return Ok(());
        };
        let mut addr = EndpointAddr::new(key);
        if let Some(url) = told.relay.as_deref().and_then(|u| RelayUrl::from_str(u).ok())
            && self.shared.relays.contains(&url)
        {
            addr = addr.with_relay_url(url);
        }
        for a in told.addrs.iter().take(ADDRS_MAX) {
            if a.port() != 0 && !a.ip().is_unspecified() && !a.ip().is_multicast() {
                addr = addr.with_ip_addr(*a);
            }
        }
        if addr.addrs.is_empty() || lock(&self.shared.addresses).get(id) == Some(&addr) {
            return Ok(());
        }
        lock(&self.shared.addresses).insert(*id, addr);
        self.save_book()
    }

    /// What is kept for a device.
    pub fn known(&self, id: &DeviceId) -> Whereabouts {
        lock(&self.shared.addresses)
            .get(id)
            .map(where_of)
            .unwrap_or_default()
    }

    /// While `full` is true, `recv` on every link hands out nothing of the files lane, so the sender is held back
    /// and the other lanes go on. For whoever writes files away on a thread of its own.
    pub fn add_gate(&self, full: Arc<AtomicBool>) {
        lock(&self.shared.gates).push(full);
    }

    /// Make a waiting `accept` come back with nothing, to end the thread that waits.
    pub fn wake_accept(&self) {
        // Full means that `accept` has something to come back with anyway.
        let _ = self.wake.try_send(None);
    }

    /// Remembers how to reach a device. Connecting is up to the caller.
    pub fn add_peer(&self, ticket: &str) -> Result<DeviceId, NetError> {
        let ticket = EndpointTicket::from_str(ticket.trim()).map_err(|_| NetError::BadTicket)?;
        let addr = ticket.endpoint_addr().clone();
        let id = DeviceId(*addr.id.as_bytes());
        lock(&self.shared.addresses).insert(id, addr);
        self.save_book()?;
        Ok(id)
    }

    /// Whether the link to this device is poor just now: a long round trip, or files crawling. Call it now and
    /// then while connected; the speed is judged over the stretch between calls.
    pub fn slow(&self, id: &DeviceId) -> bool {
        lock(&self.shared.watched)
            .get_mut(id)
            .and_then(|l| l.iter_mut().rev().find(|w| w.conn.close_reason().is_none()))
            .is_some_and(Watched::slow)
    }

    /// Say that the network under us changed (Wi-Fi to mobile, woke from sleep). Never waits. Needed on
    /// Android, where the library cannot see it for itself.
    pub fn network_changed(&self) {
        if let Some(runtime) = &self.runtime {
            let endpoint = self.shared.endpoint.clone();
            runtime.spawn(async move { endpoint.network_change().await });
        }
    }

    /// Forgets a device's address.
    pub fn forget(&self, id: &DeviceId) -> Result<(), NetError> {
        lock(&self.shared.addresses).remove(id);
        self.save_book()
    }

    fn save_book(&self) -> Result<(), NetError> {
        let addresses = lock(&self.shared.addresses);
        let tickets: Vec<String> = addresses
            .values()
            .map(|a| EndpointTicket::new(a.clone()).to_string())
            .collect();
        Ok(store::save(&self.shared.book, &tickets)?)
    }
}

impl Network for IrohNetwork {
    fn me(&self) -> DeviceId {
        DeviceId(*self.shared.endpoint.id().as_bytes())
    }

    fn connect(&self, to: &DeviceId) -> Result<Arc<dyn Link>, LinkError> {
        let runtime = self.runtime.as_ref().ok_or(LinkError::Closed)?;
        let id = EndpointId::from_bytes(&to.0).map_err(|_| LinkError::NoAnswer)?;
        let mut addr = lock(&self.shared.addresses)
            .get(to)
            .cloned()
            .unwrap_or_else(|| EndpointAddr::new(id));
        // The last known addresses, and every relay it could be at by now. Home discovery adds its own.
        for url in &self.shared.relays {
            addr = addr.with_relay_url(url.clone());
        }
        runtime.block_on(async {
            tokio::time::timeout(SETUP, async {
                let conn = self
                    .shared
                    .endpoint
                    .connect(addr, ALPN)
                    .await
                    .map_err(|e| why(&format!("{e:?}")))?;
                if conn.remote_id() != id {
                    return Err(LinkError::WrongKey);
                }
                let mut lanes = Vec::with_capacity(4);
                for lane in LANES {
                    let (mut send, recv) = conn.open_bi().await.map_err(|_| LinkError::Closed)?;
                    send.write_all(&[lane as u8])
                        .await
                        .map_err(|_| LinkError::Closed)?;
                    lanes.push((send, recv));
                }
                let link = IrohLink::start(conn.clone(), lanes, self.shared.gates.clone(), self.shared.busy.clone());
                watch(&self.shared, *to, conn, link.shared.clone());
                Ok(link as Arc<dyn Link>)
            })
            .await
            .unwrap_or(Err(LinkError::NoAnswer))
        })
    }

    fn accept(&self, wait: Duration) -> Result<Option<Arc<dyn Link>>, LinkError> {
        match lock(&self.incoming).recv_timeout(wait) {
            Ok(link) => Ok(link),
            Err(mpsc::RecvTimeoutError::Timeout) => Ok(None),
            Err(mpsc::RecvTimeoutError::Disconnected) => Err(LinkError::Closed),
        }
    }
}

impl Drop for IrohNetwork {
    fn drop(&mut self) {
        if let Some(runtime) = self.runtime.take() {
            let endpoint = self.shared.endpoint.clone();
            runtime.block_on(async {
                let _ = tokio::time::timeout(Duration::from_secs(2), endpoint.close()).await;
            });
            runtime.shutdown_timeout(Duration::from_secs(1));
        }
    }
}

fn where_of(addr: &EndpointAddr) -> Whereabouts {
    let mut addrs: Vec<SocketAddr> = addr.ip_addrs().copied().collect();
    // Home networks are reached by the short ones; keep those when there are too many.
    addrs.sort_by_key(|a| (a.is_ipv6(), *a));
    addrs.truncate(ADDRS_MAX);
    Whereabouts {
        relay: addr.relay_urls().next().map(ToString::to_string),
        addrs,
    }
}

fn here(endpoint: &Endpoint) -> Whereabouts {
    let mut addr = endpoint.addr();
    let local = endpoint.bound_sockets();
    if local.iter().all(|a| a.ip().is_loopback()) {
        addr.addrs.extend(local.into_iter().map(TransportAddr::Ip));
    }
    where_of(&addr)
}

async fn watch_moves(shared: Arc<Shared>) {
    use iroh::Watcher as _;
    let mut watcher = shared.endpoint.watch_addr();
    while watcher.updated().await.is_ok() {
        let tell = lock(&shared.moved).clone();
        if let Some(tell) = tell {
            tell();
        }
    }
}

/// A failed handshake: did somebody answer with another key, or nobody at all?
fn why(error: &str) -> LinkError {
    let lower = error.to_ascii_lowercase();
    if lower.contains("certificate") || lower.contains("badsignature") || lower.contains("crypto") {
        LinkError::WrongKey
    } else {
        LinkError::NoAnswer
    }
}

async fn bind(key: SecretKey, options: &NetOptions) -> Result<Endpoint, NetError> {
    let relay = relay_mode(&options.relay)?;
    #[cfg(feature = "lab")]
    let key_id = key.public();
    let start = |e: String| NetError::Start(e);
    // Keep-alive is left at iroh's 5 s. It pings every path that often and allows no more time between, so a longer
    // one for the whole connection would save nothing, and a shorter one only wakes more.
    let idle = IdleTimeout::try_from(Duration::from_secs(15)).map_err(|e| start(e.to_string()))?;
    // Four lanes of 2 MiB each fit inside the connection window, so a slow files lane
    // can never use up the room the input lane needs.
    let transport = QuicTransportConfig::builder()
        .max_concurrent_bidi_streams(VarInt::from_u32(4))
        .max_concurrent_uni_streams(VarInt::from_u32(0))
        .stream_receive_window(VarInt::from_u32(2 << 20))
        .receive_window(VarInt::from_u32(16 << 20))
        .datagram_receive_buffer_size(Some(16 << 10))
        // Two pieces of sound or some movements wait to go: when the link is behind, the old ones are dropped.
        .datagram_send_buffer_size(2048)
        // Not the default Cubic, which halves at lost packets: see `steady`.
        .congestion_controller_factory(Arc::new(SteadyConfig))
        .max_idle_timeout(Some(idle))
        .build();
    // `Minimal` uses no server of anybody's: no look-up, and only the relay chosen above.
    let mut builder = Endpoint::builder(presets::Minimal)
        .secret_key(key)
        .alpns(vec![ALPN.to_vec()])
        .relay_mode(relay)
        .transport_config(transport);
    if let Some(addr) = options.bind {
        builder = builder
            .clear_ip_transports()
            .bind_addr(addr)
            .map_err(|e| start(e.to_string()))?;
    }
    #[cfg(feature = "lab")]
    let builder = crate::lab::apply(builder, &options.state_dir, key_id);
    let endpoint = builder.bind().await.map_err(|e| start(e.to_string()))?;
    if options.local_discovery
        // A network without multicast is not a reason to fail: tickets still work.
        && let Ok(mdns) = MdnsAddressLookup::builder().build(endpoint.id())
        && let Ok(lookups) = endpoint.address_lookup()
    {
        lookups.add(mdns);
    }
    Ok(endpoint)
}

/// One of the eight places for callers we do not know.
struct Unpaired(Arc<Shared>);

impl Drop for Unpaired {
    fn drop(&mut self) {
        self.0.unpaired.fetch_sub(1, Ordering::SeqCst);
    }
}

async fn listen(shared: Arc<Shared>, ready: mpsc::SyncSender<Option<Arc<dyn Link>>>) {
    while let Some(incoming) = shared.endpoint.accept().await {
        if shared.handshakes.load(Ordering::SeqCst) >= 32 {
            incoming.refuse();
            continue;
        }
        shared.handshakes.fetch_add(1, Ordering::SeqCst);
        let (shared, ready) = (shared.clone(), ready.clone());
        tokio::spawn(async move {
            welcome(&shared, incoming, ready).await;
            shared.handshakes.fetch_sub(1, Ordering::SeqCst);
        });
    }
}

async fn welcome(
    shared: &Arc<Shared>,
    incoming: iroh::endpoint::Incoming,
    ready: mpsc::SyncSender<Option<Arc<dyn Link>>>,
) {
    let handshake = async { incoming.accept().ok()?.await.ok() };
    let Ok(Some(conn)) = tokio::time::timeout(SETUP, handshake).await else {
        return;
    };
    let peer = DeviceId(*conn.remote_id().as_bytes());
    let place = if (shared.paired)(&peer) {
        None
    } else {
        if shared.unpaired.fetch_add(1, Ordering::SeqCst) >= UNPAIRED_MAX {
            shared.unpaired.fetch_sub(1, Ordering::SeqCst);
            conn.close(VarInt::from_u32(1), b"busy");
            return;
        }
        Some(Unpaired(shared.clone()))
    };
    // The caller opens one stream per lane and names it with its first byte.
    let lanes = tokio::time::timeout(SETUP, async {
        let mut lanes: [Option<(SendStream, RecvStream)>; 4] = Default::default();
        for _ in 0..4 {
            let (send, mut recv) = conn.accept_bi().await.ok()?;
            let mut number = [0u8; 1];
            recv.read_exact(&mut number).await.ok()?;
            let slot = lanes.get_mut(usize::from(number[0]))?;
            if slot.replace((send, recv)).is_some() {
                return None;
            }
        }
        lanes.into_iter().collect::<Option<Vec<_>>>()
    })
    .await;
    let Ok(Some(lanes)) = lanes else {
        conn.close(VarInt::from_u32(2), b"bad lanes");
        return;
    };
    let link = IrohLink::start(conn.clone(), lanes, shared.gates.clone(), shared.busy.clone());
    watch(shared, peer, conn.clone(), link.shared.clone());
    if let Some(place) = place {
        tokio::spawn(patience(place, peer, conn.clone(), link.shared.clone()));
    }
    if ready.try_send(Some(link)).is_err() {
        conn.close(VarInt::from_u32(1), b"busy");
    }
}

/// Closes an unpaired connection that says nothing about pairing in time.
async fn patience(place: Unpaired, peer: DeviceId, conn: Connection, link: Arc<Queues>) {
    let since = Instant::now();
    while !(place.0.paired)(&peer) {
        if since.elapsed() >= UNPAIRED_PATIENCE && !lock(&link.state).pairing {
            conn.close(VarInt::from_u32(3), b"not paired");
            return;
        }
        tokio::select! {
            _ = conn.closed() => return,
            () = tokio::time::sleep(Duration::from_millis(250)) => {}
        }
    }
}

/// Datagrams held for the engine; past this the oldest goes.
const LOOSE_MAX: usize = 64;

#[derive(Default)]
struct State {
    out: [VecDeque<Vec<u8>>; 4],
    /// Bytes queued or being written, per lane.
    queued: [usize; 4],
    came: [VecDeque<Vec<u8>>; 4],
    held: [usize; 4],
    /// Lanes the other side has finished.
    finished: usize,
    /// We closed: nothing more may be queued.
    closing: bool,
    /// Nothing more will arrive.
    dead: bool,
    /// `recv` is to come back once although nothing came.
    woken: bool,
    /// Datagrams not yet taken.
    loose: VecDeque<Vec<u8>>,
    /// The first message on some lane was a pairing message.
    pairing: bool,
}

#[derive(Default)]
struct Queues {
    /// When input was last used on this device.
    busy: Arc<Busy>,
    state: Mutex<State>,
    arrived: Condvar,
    to_write: [Notify; 4],
    space: [Notify; 4],
    written: AtomicUsize,
    all_written: Notify,
    /// The other side has finished all its lanes: all it ever sent is here.
    peer_done: Notify,
}

impl Queues {
    fn die(&self) {
        lock(&self.state).dead = true;
        self.arrived.notify_all();
    }
}

struct IrohLink {
    conn: Connection,
    shared: Arc<Queues>,
    runtime: tokio::runtime::Handle,
    gates: Gates,
    /// The kind of path last seen.
    direct: AtomicBool,
}

impl IrohLink {
    fn start(
        conn: Connection,
        lanes: Vec<(SendStream, RecvStream)>,
        gates: Gates,
        busy: Arc<Busy>,
    ) -> Arc<IrohLink> {
        let shared = Arc::new(Queues {
            busy,
            ..Queues::default()
        });
        for (lane, (send, recv)) in lanes.into_iter().enumerate() {
            // The lower the lane number, the sooner it goes; files and pictures take turns (CONTRACT.md chapter 2).
            let _ = send.set_priority(PRIORITY[lane]);
            let watch = (lane == Lane::Input as usize).then(|| conn.clone());
            tokio::spawn(write_lane(shared.clone(), send, lane, watch, conn.clone()));
            tokio::spawn(read_lane(shared.clone(), recv, lane));
        }
        let (queues, from) = (shared.clone(), conn.clone());
        tokio::spawn(async move {
            while let Ok(datagram) = from.read_datagram().await {
                let mut s = lock(&queues.state);
                if s.loose.len() >= LOOSE_MAX {
                    s.loose.pop_front();
                }
                queues.busy.heard(&datagram);
                s.loose.push_back(datagram.to_vec());
                s.woken = true;
                drop(s);
                queues.arrived.notify_all();
            }
        });
        let (queues, watched) = (shared.clone(), conn.clone());
        tokio::spawn(async move {
            watched.closed().await;
            queues.die();
        });
        Arc::new(IrohLink {
            conn,
            shared,
            runtime: tokio::runtime::Handle::current(),
            gates,
            direct: AtomicBool::new(false),
        })
    }
}

/// Whether what we last sent over this connection has gone unanswered for a while.
struct Answer {
    conn: Connection,
    heard: u64,
    unanswered: Option<Instant>,
}

impl Answer {
    async fn wait(&mut self) {
        loop {
            let heard = self.conn.stats().udp_rx.datagrams;
            if heard != self.heard {
                (self.heard, self.unanswered) = (heard, None);
            }
            let rtt = self.conn.paths().iter().find(|p| p.is_selected()).map(|p| p.rtt());
            let long = STALLED.max(rtt.unwrap_or_default() * 3);
            match self.unanswered {
                Some(since) if since.elapsed() > long && self.conn.close_reason().is_none() => {
                    tokio::time::sleep(Duration::from_millis(10)).await;
                }
                _ => break,
            }
        }
        self.unanswered.get_or_insert_with(Instant::now);
    }
}

async fn write_lane(
    q: Arc<Queues>,
    mut send: SendStream,
    lane: usize,
    watch: Option<Connection>,
    from: Connection,
) {
    let mut answer = watch.map(|conn| Answer {
        conn,
        heard: 0,
        unanswered: None,
    });
    let mut pace = Pace::default();
    loop {
        if let Some(answer) = &mut answer
            && !lock(&q.state).closing
            && !lock(&q.state).out[lane].is_empty()
        {
            answer.wait().await;
        }
        let (next, closing) = {
            let mut s = lock(&q.state);
            (s.out[lane].pop_front(), s.closing)
        };
        match next {
            Some(bytes) => {
                let sent = if lane == Lane::Files as usize {
                    paced(&q.busy, &mut pace, &from, &mut send, &bytes).await
                } else {
                    send.write_all(&bytes).await.is_ok()
                };
                if !sent {
                    q.die();
                    break;
                }
                lock(&q.state).queued[lane] -= bytes.len();
            }
            None if closing => {
                let _ = send.finish();
                break;
            }
            None => q.to_write[lane].notified().await,
        }
    }
    if q.written.fetch_add(1, Ordering::SeqCst) == 3 {
        q.all_written.notify_one();
    }
}

/// Write a file's bytes, at the pace input leaves them.
async fn paced(busy: &Busy, pace: &mut Pace, conn: &Connection, send: &mut SendStream, bytes: &[u8]) -> bool {
    for sip in bytes.chunks(SIP) {
        let wait = pace.wait(busy, sip.len(), Instant::now());
        if wait > Duration::from_millis(1) {
            tokio::time::sleep(wait).await;
        }
        if send.write_all(sip).await.is_err() {
            return false;
        }
        pace.wrote(busy, || conn.stats().udp_tx.bytes, Instant::now());
    }
    true
}

async fn read_lane(q: Arc<Queues>, mut recv: RecvStream, lane: usize) {
    let mut buf = vec![0u8; CHUNK_MAX];
    let mut first = true;
    loop {
        while lock(&q.state).held[lane] >= IN_MAX {
            q.space[lane].notified().await;
        }
        match recv.read(&mut buf).await {
            Ok(Some(n)) => {
                let mut s = lock(&q.state);
                if std::mem::take(&mut first) && n >= 2 {
                    let kind = Kind::from_number(u16::from_be_bytes([buf[0], buf[1]]));
                    s.pairing |= kind.is_some_and(|k| k.class() == Class::Pairing);
                }
                s.held[lane] += n;
                s.came[lane].push_back(buf[..n].to_vec());
                drop(s);
                q.arrived.notify_all();
            }
            Ok(None) => {
                let mut s = lock(&q.state);
                s.finished += 1;
                if s.finished == 4 {
                    q.peer_done.notify_one();
                }
                drop(s);
                q.arrived.notify_all();
                return;
            }
            Err(_) => return q.die(),
        }
    }
}

impl Link for IrohLink {
    fn peer(&self) -> DeviceId {
        DeviceId(*self.conn.remote_id().as_bytes())
    }

    fn send(&self, lane: Lane, bytes: &[u8]) -> Result<(), LinkError> {
        let lane = lane as usize;
        {
            let mut s = lock(&self.shared.state);
            if s.closing || s.dead {
                return Err(LinkError::Closed);
            }
            if s.queued[lane] + bytes.len() > OUT_MAX[lane] {
                return Err(LinkError::Full);
            }
            s.queued[lane] += bytes.len();
            s.out[lane].push_back(bytes.to_vec());
        }
        if lane == Lane::Input as usize {
            self.shared.busy.heard(bytes);
        }
        self.shared.to_write[lane].notify_one();
        Ok(())
    }

    fn room(&self, lane: Lane) -> usize {
        OUT_MAX[lane as usize].saturating_sub(lock(&self.shared.state).queued[lane as usize])
    }

    fn recv(&self, wait: Duration) -> Result<Option<(Lane, Vec<u8>)>, LinkError> {
        let until = Instant::now() + wait;
        let mut s = lock(&self.shared.state);
        loop {
            let held_back = lock(&self.gates).iter().any(|g| g.load(Ordering::SeqCst));
            for (i, lane) in LANES.into_iter().enumerate() {
                if held_back && lane == Lane::Files {
                    continue;
                }
                if let Some(bytes) = s.came[i].pop_front() {
                    s.held[i] -= bytes.len();
                    drop(s);
                    self.shared.space[i].notify_one();
                    return Ok(Some((lane, bytes)));
                }
            }
            // Our own closing does not end it: what the other side sent before it heard of that is still coming.
            if s.dead || (s.finished == 4 && s.came.iter().all(VecDeque::is_empty)) {
                return Err(LinkError::Closed);
            }
            if std::mem::take(&mut s.woken) {
                return Ok(None);
            }
            let Some(left) = until.checked_duration_since(Instant::now()) else {
                return Ok(None);
            };
            // Nobody says when a gate opens, so look again soon.
            let left = if held_back { left.min(GATE_LOOK) } else { left };
            s = self
                .shared
                .arrived
                .wait_timeout(s, left)
                .unwrap_or_else(std::sync::PoisonError::into_inner)
                .0;
        }
    }

    fn loose(&self) -> bool {
        self.conn.max_datagram_size().is_some()
    }

    fn send_loose(&self, bytes: &[u8]) {
        self.shared.busy.heard(bytes);
        let _ = self.conn.send_datagram(bytes.to_vec().into());
    }

    fn take_loose(&self) -> Option<Vec<u8>> {
        lock(&self.shared.state).loose.pop_front()
    }

    fn wake(&self) {
        lock(&self.shared.state).woken = true;
        self.shared.arrived.notify_all();
    }

    fn route(&self) -> Route {
        let paths = self.conn.paths();
        let now = paths.iter().find(|p| p.is_selected()).map(|p| !p.is_relay());
        // While one path takes over from another none is chosen: say what it was, and at first "relayed", the
        // weaker claim. A connection always has a way.
        let direct = match now {
            Some(direct) => {
                self.direct.store(direct, Ordering::Relaxed);
                direct
            }
            None => self.direct.load(Ordering::Relaxed),
        };
        if direct { Route::Direct } else { Route::Relayed }
    }

    fn close(&self) {
        let they_closed = {
            let mut s = lock(&self.shared.state);
            if std::mem::replace(&mut s.closing, true) {
                return;
            }
            s.finished == 4
        };
        self.shared.arrived.notify_all();
        for n in &self.shared.to_write {
            n.notify_one();
        }
        let (conn, q) = (self.conn.clone(), self.shared.clone());
        self.runtime.spawn(async move {
            // What was queued goes first, and an end to each lane. Then the side that closed first waits until the
            // other has ended its lanes too, so that all it sent is here; it only does that after reading all of
            // ours, and then waits for us to close.
            let _ = tokio::time::timeout(CLOSE_WAIT, async {
                q.all_written.notified().await;
                if they_closed {
                    conn.closed().await;
                } else {
                    tokio::select! {
                        () = q.peer_done.notified() => {}
                        _ = conn.closed() => {}
                    }
                }
            })
            .await;
            conn.close(VarInt::from_u32(0), b"bye");
            q.die();
        });
    }

    fn retiring(&self) -> bool {
        let s = lock(&self.shared.state);
        s.closing || s.finished > 0
    }
}

impl Drop for IrohLink {
    fn drop(&mut self) {
        self.close();
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// `CONTRACT.md` chapter 9: with the relay off or our own, nothing may reach the iroh
    /// project's servers. Shown from what the endpoint is given: no look-up service at all,
    /// and no relay but ours.
    #[test]
    fn nothing_points_at_the_iroh_project() {
        let own = "https://relay.example.invalid/";
        let choices = [
            (RelayChoice::Off, vec![]),
            (
                RelayChoice::Custom {
                    url: own.into(),
                    key: Some("secret".into()),
                },
                vec![own.to_string()],
            ),
        ];
        let runtime = tokio::runtime::Runtime::new().unwrap();
        for (relay, expected) in choices {
            assert!(!format!("{relay:?}").contains("secret"));
            let urls: Vec<String> = relay_mode(&relay)
                .unwrap()
                .relay_map()
                .urls::<Vec<RelayUrl>>()
                .iter()
                .map(ToString::to_string)
                .collect();
            assert_eq!(urls, expected);
            let options = NetOptions {
                relay,
                bind: Some("127.0.0.1:0".parse().unwrap()),
                local_discovery: false,
                state_dir: PathBuf::new(),
                paired: Arc::new(|_| false),
            };
            runtime.block_on(async {
                let endpoint = bind(SecretKey::generate(), &options).await.unwrap();
                assert!(endpoint.address_lookup().unwrap().is_empty());
                endpoint.close().await;
            });
        }
    }

    /// What a connection with nothing to say sends in 20 s, with and without relays. To look at, so not run by itself:
    /// `cargo test -p portal-net --lib quiet_line -- --ignored --nocapture`.
    #[test]
    #[ignore = "a measurement; uses the relays and takes a minute"]
    fn what_a_quiet_line_costs() {
        let runtime = tokio::runtime::Runtime::new().unwrap();
        for relay in [RelayChoice::Off, RelayChoice::Default] {
            let name = format!("{relay:?}");
            let options = NetOptions {
                relay,
                bind: None,
                local_discovery: false,
                state_dir: PathBuf::new(),
                paired: Arc::new(|_| false),
            };
            runtime.block_on(async {
                let (a, b) = (
                    bind(SecretKey::generate(), &options).await.unwrap(),
                    bind(SecretKey::generate(), &options).await.unwrap(),
                );
                if name != "Off" {
                    a.online().await;
                    b.online().await;
                }
                let to = b.addr();
                let answer = tokio::spawn({
                    let b = b.clone();
                    async move { b.accept().await.unwrap().await.unwrap() }
                });
                let conn = a.connect(to, ALPN).await.unwrap();
                let far = answer.await.unwrap();
                tokio::time::sleep(Duration::from_secs(12)).await;
                let before = conn.stats();
                tokio::time::sleep(Duration::from_secs(20)).await;
                let after = conn.stats();
                println!(
                    "relay {name}: {} paths, sent {}, came {} in 20 s",
                    conn.paths().iter().count(),
                    after.udp_tx.datagrams - before.udp_tx.datagrams,
                    after.udp_rx.datagrams - before.udp_rx.datagrams,
                );
                println!("  frames sent before {:?}\n  after {:?}", before.frame_tx, after.frame_tx);
                for p in conn.paths().iter() {
                    println!("  relayed {} selected {}", p.is_relay(), p.is_selected());
                }
                far.close(VarInt::from_u32(0), b"");
                a.close().await;
                b.close().await;
            });
        }
    }
}
