//! The encrypted connection and resumable file sending under Joy Portal.
//!
//! See `README.md` for the API and how resume works. This crate does not pair
//! devices and does not know what messages mean.

mod conn;
mod files;
mod frame;
mod paths;
mod store;

use std::{
    collections::HashMap,
    net::SocketAddr,
    path::PathBuf,
    str::FromStr,
    sync::{Arc, Mutex, MutexGuard, atomic::AtomicU64},
};

use iroh::{
    Endpoint, EndpointAddr, RelayMode, RelayUrl, TransportAddr,
    endpoint::{IdleTimeout, QuicTransportConfig, VarInt, presets},
};
use iroh_mdns_address_lookup::MdnsAddressLookup;
use iroh_tickets::endpoint::EndpointTicket;
use tokio::sync::mpsc;
use tokio_util::{sync::CancellationToken, task::TaskTracker};

pub use files::{Direction, JobState, JobUpdate, Offer, OfferedFile};
pub use iroh::{EndpointId as PeerId, SecretKey};

/// The protocol name both ends must speak.
pub const ALPN: &[u8] = b"joycreator/portal/1";
/// Largest message on the input lane.
pub const INPUT_MAX: usize = 16 * 1024;
/// Largest message on the control lane.
pub const CONTROL_MAX: usize = 1024 * 1024;

/// What a peer may do, as decided by the caller.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Access {
    /// Nothing. The connection is closed before any application byte is read.
    Refuse,
    /// The control lane only.
    PairingOnly,
    /// Every lane, and files.
    Trusted,
}

/// Which relay carries traffic when a direct path cannot be made.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum RelayChoice {
    /// The public relays run by the makers of iroh.
    Default,
    /// Your own relay.
    Custom(String),
    /// No relay: direct connections only, and nothing leaves the local network.
    Off,
}

/// The message lanes. Files have their own lane, used by [`Node::send_files`].
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Lane {
    /// Highest priority: pointer, keys, pen.
    Input,
    /// Everything else that is small.
    Control,
}

impl Lane {
    fn max(self) -> usize {
        match self {
            Lane::Input => INPUT_MAX,
            Lane::Control => CONTROL_MAX,
        }
    }
}

/// Whether and how a peer is reachable.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum State {
    /// Connected straight to the device.
    Direct,
    /// Connected through a relay.
    Relay,
    /// Not connected.
    Offline,
}

/// Bytes received on a lane.
#[derive(Debug)]
pub struct Message {
    /// Who sent it.
    pub peer: PeerId,
    /// The opaque bytes.
    pub data: Vec<u8>,
}

/// Connection changes and job progress.
#[derive(Debug, Clone)]
pub enum Event {
    /// A peer came, went, or changed path.
    Peer {
        /// Which peer.
        peer: PeerId,
        /// Its state now.
        state: State,
    },
    /// A file job moved on.
    Job(JobUpdate),
}

/// What arrives. Each lane has its own queue so a full one cannot hold up another.
/// All three must be read.
#[derive(Debug)]
pub struct Inbox {
    /// Input lane messages.
    pub input: mpsc::Receiver<Message>,
    /// Control lane messages.
    pub control: mpsc::Receiver<Message>,
    /// Peer states and job progress.
    pub events: mpsc::Receiver<Event>,
}

/// Asked whenever a peer connects or opens a lane. Must be quick.
pub type Authorise = Arc<dyn Fn(PeerId) -> Access + Send + Sync>;
/// Asked before files from a trusted peer are taken. Must be quick.
pub type Accept = Arc<dyn Fn(&Offer) -> bool + Send + Sync>;

/// Everything besides the key, the relay and the authorise callback.
#[derive(Clone)]
pub struct Options {
    /// Where the job queue, resume records and peer addresses are kept.
    pub state_dir: PathBuf,
    /// Where received files land.
    pub receive_dir: PathBuf,
    /// Says whether to take an offer. By default every offer from a trusted peer.
    pub accept: Accept,
    /// Listen on this address only. `None` listens on every interface.
    pub bind: Option<SocketAddr>,
    /// Find and be found by devices on the local network (mDNS).
    pub local_discovery: bool,
}

impl Options {
    /// Defaults for the given folders.
    pub fn new(state_dir: impl Into<PathBuf>, receive_dir: impl Into<PathBuf>) -> Self {
        Self {
            state_dir: state_dir.into(),
            receive_dir: receive_dir.into(),
            accept: Arc::new(|_| true),
            bind: None,
            local_discovery: true,
        }
    }
}

/// What can go wrong when asking the node to do something.
#[derive(Debug, thiserror::Error)]
pub enum Error {
    /// The endpoint could not start.
    #[error("could not start: {0}")]
    Start(String),
    /// The relay address is not a URL.
    #[error("bad relay address")]
    BadRelay,
    /// The ticket could not be read.
    #[error("bad ticket")]
    BadTicket,
    /// The peer is not connected.
    #[error("not connected")]
    NotConnected,
    /// The message is over the lane's limit.
    #[error("message too big for this lane")]
    TooBig,
    /// The peer is not allowed to do that.
    #[error("not allowed for this peer")]
    NotAllowed,
    /// A file problem.
    #[error(transparent)]
    Io(#[from] std::io::Error),
}

pub(crate) struct Inner {
    pub(crate) endpoint: Endpoint,
    pub(crate) authorise: Authorise,
    pub(crate) options: Options,
    pub(crate) receive_dir: Mutex<PathBuf>,
    pub(crate) peers: Mutex<HashMap<PeerId, conn::Peer>>,
    pub(crate) files: files::Files,
    pub(crate) input_tx: mpsc::Sender<Message>,
    pub(crate) control_tx: mpsc::Sender<Message>,
    pub(crate) events: mpsc::Sender<Event>,
    pub(crate) stop: CancellationToken,
    pub(crate) tasks: TaskTracker,
    pub(crate) file_bytes_in: AtomicU64,
    pub(crate) file_bytes_out: AtomicU64,
}

/// A lock that stays usable if some holder panicked.
pub(crate) fn lock<T>(m: &Mutex<T>) -> MutexGuard<'_, T> {
    m.lock().unwrap_or_else(std::sync::PoisonError::into_inner)
}

impl Inner {
    pub(crate) async fn emit(&self, event: Event) {
        tokio::select! {
            _ = self.events.send(event) => {}
            () = self.stop.cancelled() => {}
        }
    }

    pub(crate) fn access(&self, peer: PeerId) -> Access {
        (self.authorise)(peer)
    }
}

/// File bytes moved since this node started.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub struct Stats {
    /// File content received.
    pub file_bytes_in: u64,
    /// File content sent.
    pub file_bytes_out: u64,
}

/// One device on the portal. Dropping it closes every connection.
pub struct Node {
    inner: Arc<Inner>,
}

impl Node {
    /// Starts listening. The key is used and never written or logged.
    pub async fn start(
        secret_key: SecretKey,
        relay: RelayChoice,
        authorise: impl Fn(PeerId) -> Access + Send + Sync + 'static,
        options: Options,
    ) -> Result<(Node, Inbox), Error> {
        std::fs::create_dir_all(&options.receive_dir)?;
        let relay_mode = match &relay {
            RelayChoice::Default => RelayMode::Default,
            RelayChoice::Custom(url) => {
                RelayMode::custom([RelayUrl::from_str(url).map_err(|_| Error::BadRelay)?])
            }
            RelayChoice::Off => RelayMode::Disabled,
        };
        let idle = IdleTimeout::try_from(std::time::Duration::from_secs(10))
            .map_err(|e| Error::Start(e.to_string()))?;
        // Twelve streams of 4 MiB stay under the connection window, so a slow
        // files lane can never use up the room the input lane needs.
        let transport = QuicTransportConfig::builder()
            .max_concurrent_uni_streams(VarInt::from_u32(8))
            .max_concurrent_bidi_streams(VarInt::from_u32(4))
            .stream_receive_window(VarInt::from_u32(4 << 20))
            .receive_window(VarInt::from_u32(64 << 20))
            .datagram_receive_buffer_size(None)
            .keep_alive_interval(std::time::Duration::from_secs(2))
            .max_idle_timeout(Some(idle))
            .build();
        let mut builder = Endpoint::builder(presets::Minimal)
            .secret_key(secret_key)
            .alpns(vec![ALPN.to_vec()])
            .relay_mode(relay_mode)
            .transport_config(transport);
        if let Some(addr) = options.bind {
            builder = builder
                .clear_ip_transports()
                .bind_addr(addr)
                .map_err(|e| Error::Start(e.to_string()))?;
        }
        let endpoint = builder
            .bind()
            .await
            .map_err(|e| Error::Start(e.to_string()))?;

        let (input_tx, input) = mpsc::channel(256);
        let (control_tx, control) = mpsc::channel(64);
        let (events_tx, events) = mpsc::channel(1024);
        let files = files::Files::load(&options.state_dir)?;
        let inner = Arc::new(Inner {
            receive_dir: Mutex::new(options.receive_dir.clone()),
            endpoint,
            authorise: Arc::new(authorise),
            options,
            peers: Mutex::new(HashMap::new()),
            files,
            input_tx,
            control_tx,
            events: events_tx,
            stop: CancellationToken::new(),
            tasks: TaskTracker::new(),
            file_bytes_in: AtomicU64::new(0),
            file_bytes_out: AtomicU64::new(0),
        });

        if inner.options.local_discovery {
            // A network without multicast is not a reason to fail: tickets still work.
            if let Ok(mdns) = MdnsAddressLookup::builder().build(inner.endpoint.id())
                && let Ok(lookups) = inner.endpoint.address_lookup()
            {
                lookups.add(mdns.clone());
                conn::watch_discovery(&inner, mdns);
            }
        }
        conn::listen(&inner);
        conn::restore_peers(&inner);
        files::restore(&inner);
        Ok((
            Node { inner },
            Inbox {
                input,
                control,
                events,
            },
        ))
    }

    /// This device's public identity.
    pub fn id(&self) -> PeerId {
        self.inner.endpoint.id()
    }

    /// A string another device can use to reach this one.
    pub async fn ticket(&self) -> String {
        let ep = &self.inner.endpoint;
        if self.inner.options.bind.is_none() {
            // Gives the relay a moment to be chosen; without one this just times out.
            let _ = tokio::time::timeout(std::time::Duration::from_secs(3), ep.online()).await;
        }
        let mut addr: EndpointAddr = ep.addr();
        if self.inner.options.bind.is_some() {
            addr.addrs
                .extend(ep.bound_sockets().into_iter().map(TransportAddr::Ip));
        }
        EndpointTicket::new(addr).to_string()
    }

    /// Remembers how to reach a peer and keeps a connection to it.
    pub fn add_peer(&self, ticket: &str) -> Result<PeerId, Error> {
        let ticket = EndpointTicket::from_str(ticket.trim()).map_err(|_| Error::BadTicket)?;
        let addr = ticket.endpoint_addr().clone();
        let id = addr.id;
        conn::add_address(&self.inner, addr)?;
        Ok(id)
    }

    /// Closes the connection to a peer, stops reconnecting and forgets its address.
    /// Queued jobs for it are cancelled.
    pub async fn forget(&self, peer: PeerId) -> Result<(), Error> {
        files::cancel_peer(&self.inner, peer).await;
        conn::forget(&self.inner, peer)?;
        Ok(())
    }

    /// Whether a peer is connected, and how.
    pub fn peer_state(&self, peer: PeerId) -> State {
        conn::state(&self.inner, peer)
    }

    /// Sends bytes on a lane. They are queued in order; a cut can lose them.
    pub async fn send(&self, peer: PeerId, lane: Lane, data: Vec<u8>) -> Result<(), Error> {
        if data.len() > lane.max() {
            return Err(Error::TooBig);
        }
        match (self.inner.access(peer), lane) {
            (Access::Refuse, _) | (Access::PairingOnly, Lane::Input) => {
                return Err(Error::NotAllowed);
            }
            _ => {}
        }
        conn::send(&self.inner, peer, lane, data).await
    }

    /// Queues files and folders for a trusted peer. Returns the job id at once;
    /// the job waits while the peer is away and survives a restart.
    pub async fn send_files(&self, peer: PeerId, paths: Vec<PathBuf>) -> Result<String, Error> {
        if self.inner.access(peer) != Access::Trusted {
            return Err(Error::NotAllowed);
        }
        files::queue(&self.inner, peer, paths).await
    }

    /// Cancels a job, incoming or outgoing.
    pub async fn cancel(&self, job: &str) {
        files::cancel(&self.inner, job).await;
    }

    /// Changes where files from later jobs land.
    pub fn set_receive_dir(&self, dir: PathBuf) -> Result<(), Error> {
        std::fs::create_dir_all(&dir)?;
        *lock(&self.inner.receive_dir) = dir;
        Ok(())
    }

    /// File bytes moved so far.
    pub fn stats(&self) -> Stats {
        use std::sync::atomic::Ordering::Relaxed;
        Stats {
            file_bytes_in: self.inner.file_bytes_in.load(Relaxed),
            file_bytes_out: self.inner.file_bytes_out.load(Relaxed),
        }
    }

    /// Closes everything and waits for the last disk writes.
    pub async fn shutdown(self) {
        self.inner.stop.cancel();
        conn::close_all(&self.inner);
        self.inner.endpoint.close().await;
        self.inner.tasks.close();
        self.inner.tasks.wait().await;
    }
}

impl Drop for Node {
    fn drop(&mut self) {
        if self.inner.stop.is_cancelled() {
            return;
        }
        self.inner.stop.cancel();
        conn::close_all(&self.inner);
        if let Ok(rt) = tokio::runtime::Handle::try_current() {
            let endpoint = self.inner.endpoint.clone();
            rt.spawn(async move { endpoint.close().await });
        }
    }
}
