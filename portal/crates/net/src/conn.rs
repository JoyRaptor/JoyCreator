//! One live connection per peer, and the two message lanes.

use std::{
    sync::Arc,
    time::{Duration, Instant},
};

use iroh::{
    EndpointAddr,
    endpoint::{Connection, RecvStream, Side},
};
use iroh_mdns_address_lookup::{DiscoveryEvent, MdnsAddressLookup};
use iroh_tickets::endpoint::EndpointTicket;
use n0_future::StreamExt;
use tokio::sync::{Notify, mpsc, watch};

use crate::{
    ALPN, Access, Error, Event, Inner, Lane, Message, PeerId, State, files,
    frame::{self, code},
    lock, store,
};

pub(crate) const KIND_INPUT: u8 = 1;
pub(crate) const KIND_CONTROL: u8 = 2;
pub(crate) const KIND_FILES: u8 = 3;

/// Two connections made this close together were dialled by both ends at once.
const SIMULTANEOUS: Duration = Duration::from_secs(3);

#[derive(Clone)]
pub(crate) struct Live {
    pub(crate) conn: Connection,
    since: Instant,
    input: mpsc::Sender<Vec<u8>>,
    control: mpsc::Sender<Vec<u8>>,
}

pub(crate) struct Peer {
    addr: EndpointAddr,
    /// `add_peer` was called, so the address is written to disk.
    remembered: bool,
    pub(crate) live: watch::Sender<Option<Live>>,
    state: State,
    wake: Arc<Notify>,
    dialer: Option<tokio_util::sync::CancellationToken>,
}

impl Peer {
    fn new(id: PeerId) -> Self {
        Self {
            addr: EndpointAddr::new(id),
            remembered: false,
            live: watch::Sender::new(None),
            state: State::Offline,
            wake: Arc::new(Notify::new()),
            dialer: None,
        }
    }
}

fn peers_file(inner: &Inner) -> std::path::PathBuf {
    inner.options.state_dir.join("peers.json")
}

fn save_peers(inner: &Inner) -> std::io::Result<()> {
    let tickets: Vec<String> = lock(&inner.peers)
        .values()
        .filter(|p| p.remembered)
        .map(|p| EndpointTicket::new(p.addr.clone()).to_string())
        .collect();
    store::save(&peers_file(inner), &tickets)
}

pub(crate) fn restore_peers(inner: &Arc<Inner>) {
    let tickets: Vec<String> = store::load(&peers_file(inner)).unwrap_or_default();
    for t in tickets {
        if let Ok(t) = t.parse::<EndpointTicket>() {
            let addr = t.endpoint_addr().clone();
            let id = addr.id;
            {
                let mut peers = lock(&inner.peers);
                let p = peers.entry(id).or_insert_with(|| Peer::new(id));
                p.addr = addr;
                p.remembered = true;
            }
            dial(inner, id);
        }
    }
}

pub(crate) fn add_address(inner: &Arc<Inner>, addr: EndpointAddr) -> Result<(), Error> {
    let id = addr.id;
    {
        let mut peers = lock(&inner.peers);
        let p = peers.entry(id).or_insert_with(|| Peer::new(id));
        p.addr = addr;
        p.remembered = true;
        p.wake.notify_one();
    }
    save_peers(inner)?;
    dial(inner, id);
    Ok(())
}

pub(crate) fn forget(inner: &Arc<Inner>, id: PeerId) -> std::io::Result<()> {
    let gone = lock(&inner.peers).remove(&id);
    if let Some(p) = gone {
        if let Some(d) = p.dialer {
            d.cancel();
        }
        if let Some(live) = p.live.borrow().as_ref() {
            live.conn.close(code(frame::BYE), b"forgotten");
        }
    }
    save_peers(inner)
}

pub(crate) fn state(inner: &Inner, id: PeerId) -> State {
    lock(&inner.peers)
        .get(&id)
        .map_or(State::Offline, |p| p.state)
}

/// Watches the connection slot of a peer, creating the peer if new.
pub(crate) fn watch_live(inner: &Arc<Inner>, id: PeerId) -> watch::Receiver<Option<Live>> {
    let rx = lock(&inner.peers)
        .entry(id)
        .or_insert_with(|| Peer::new(id))
        .live
        .subscribe();
    dial(inner, id);
    rx
}

pub(crate) fn close_all(inner: &Inner) {
    for p in lock(&inner.peers).values() {
        if let Some(live) = p.live.borrow().as_ref() {
            live.conn.close(code(frame::BYE), b"bye");
        }
    }
}

pub(crate) fn watch_discovery(inner: &Arc<Inner>, mdns: MdnsAddressLookup) {
    let me = inner.clone();
    inner.tasks.spawn(async move {
        let mut found = tokio::select! {
            s = mdns.subscribe() => s,
            () = me.stop.cancelled() => return,
        };
        loop {
            let event = tokio::select! {
                e = found.next() => e,
                () = me.stop.cancelled() => return,
            };
            match event {
                Some(DiscoveryEvent::Discovered { endpoint_info, .. }) => {
                    // A known peer is back on the network: try it now.
                    if let Some(p) = lock(&me.peers).get(&endpoint_info.endpoint_id) {
                        p.wake.notify_one();
                    }
                }
                Some(_) => {}
                None => return,
            }
        }
    });
}

/// Keeps a connection to a peer, trying again with growing pauses.
fn dial(inner: &Arc<Inner>, id: PeerId) {
    if id == inner.endpoint.id() || inner.stop.is_cancelled() {
        return;
    }
    let (stop, wake, mut live) = {
        let mut peers = lock(&inner.peers);
        let Some(p) = peers.get_mut(&id) else { return };
        if p.dialer.is_some() {
            return;
        }
        let stop = inner.stop.child_token();
        p.dialer = Some(stop.clone());
        (stop, p.wake.clone(), p.live.subscribe())
    };
    let me = inner.clone();
    inner.tasks.spawn(async move {
        let mut pause = Duration::from_millis(250);
        let work = async {
            let mut up_since: Option<Instant> = None;
            loop {
                if live.borrow_and_update().is_some() {
                    up_since.get_or_insert_with(Instant::now);
                    if live.changed().await.is_err() {
                        return;
                    }
                    continue;
                }
                // A connection that lasted starts the pauses again; one closed
                // at once (a refusal) must not be retried in a tight loop.
                if let Some(since) = up_since.take() {
                    if since.elapsed() > Duration::from_secs(5) {
                        pause = Duration::from_millis(250);
                    } else {
                        tokio::time::sleep(pause).await;
                        pause = (pause * 2).min(Duration::from_secs(15));
                        continue;
                    }
                }
                let Some(addr) = lock(&me.peers).get(&id).map(|p| p.addr.clone()) else {
                    return;
                };
                if me.access(id) != Access::Refuse {
                    let attempt = tokio::time::timeout(
                        Duration::from_secs(10),
                        me.endpoint.connect(addr, ALPN),
                    );
                    tokio::select! {
                        r = attempt => if let Ok(Ok(conn)) = r {
                            adopt(&me, conn);
                            continue;
                        },
                        // They reached us first.
                        _ = live.changed() => continue,
                    }
                }
                tokio::select! {
                    () = tokio::time::sleep(pause) => pause = (pause * 2).min(Duration::from_secs(15)),
                    () = wake.notified() => pause = Duration::from_millis(250),
                    _ = live.changed() => {}
                }
            }
        };
        tokio::select! {
            () = work => {}
            () = stop.cancelled() => {}
        }
    });
}

pub(crate) fn listen(inner: &Arc<Inner>) {
    let me = inner.clone();
    inner.tasks.spawn(async move {
        loop {
            let incoming = tokio::select! {
                i = me.endpoint.accept() => i,
                () = me.stop.cancelled() => return,
            };
            let Some(incoming) = incoming else { return };
            let me2 = me.clone();
            me.tasks.spawn(async move {
                let handshake = tokio::time::timeout(Duration::from_secs(10), async {
                    incoming.accept().ok()?.await.ok()
                });
                let conn = tokio::select! {
                    c = handshake => c,
                    () = me2.stop.cancelled() => return,
                };
                if let Ok(Some(conn)) = conn {
                    adopt(&me2, conn);
                }
            });
        }
    });
}

/// Makes a fresh connection the peer's one connection, or closes it.
fn adopt(inner: &Arc<Inner>, conn: Connection) {
    let id = conn.remote_id();
    // Strangers are closed here, before any stream is accepted or byte read.
    if inner.access(id) == Access::Refuse {
        conn.close(code(frame::REFUSED), b"not allowed");
        return;
    }
    let (input, input_rx) = mpsc::channel(64);
    let (control, control_rx) = mpsc::channel(64);
    let live = Live {
        conn: conn.clone(),
        since: Instant::now(),
        input,
        control,
    };
    {
        let mut peers = lock(&inner.peers);
        if inner.stop.is_cancelled() {
            conn.close(code(frame::BYE), b"bye");
            return;
        }
        let p = peers.entry(id).or_insert_with(|| Peer::new(id));
        let old = p.live.borrow().clone();
        if let Some(old) = old
            && old.conn.close_reason().is_none()
        {
            // Both ends apply the same rule, so both keep the same one: the
            // connection dialled by the smaller id. Otherwise the newest wins.
            let outbound = conn.side() == Side::Client;
            if old.conn.side() != conn.side()
                && old.since.elapsed() < SIMULTANEOUS
                && outbound != (inner.endpoint.id().as_bytes() < id.as_bytes())
            {
                conn.close(code(frame::DUPLICATE), b"duplicate");
                return;
            }
            old.conn.close(code(frame::DUPLICATE), b"replaced");
        }
        p.live.send_replace(Some(live));
    }
    writer(inner, conn.clone(), input_rx, KIND_INPUT, 100);
    writer(inner, conn.clone(), control_rx, KIND_CONTROL, 50);
    accept_streams(inner, conn.clone());
    follow(inner, conn);
    dial(inner, id);
}

/// Reports direct, relay and offline for one connection.
fn follow(inner: &Arc<Inner>, conn: Connection) {
    let me = inner.clone();
    inner.tasks.spawn(async move {
        let id = conn.remote_id();
        let current = |p: &Peer| {
            p.live
                .borrow()
                .as_ref()
                .is_some_and(|l| l.conn.stable_id() == conn.stable_id())
        };
        let report = async |new: State| {
            let changed = {
                let mut peers = lock(&me.peers);
                match peers.get_mut(&id) {
                    Some(p) if current(p) && p.state != new => {
                        p.state = new;
                        true
                    }
                    _ => false,
                }
            };
            if changed {
                me.emit(Event::Peer {
                    peer: id,
                    state: new,
                })
                .await;
            }
        };
        let paths = async {
            let mut stream = conn.paths_stream();
            while let Some(list) = stream.next().await {
                let relayed = list.iter().any(|p| p.is_selected() && p.is_relay());
                report(if relayed { State::Relay } else { State::Direct }).await;
            }
            std::future::pending::<()>().await;
        };
        tokio::select! {
            _ = conn.closed() => {}
            () = paths => {}
            () = me.stop.cancelled() => return,
        }
        let was_current = {
            let mut peers = lock(&me.peers);
            match peers.get_mut(&id) {
                Some(p) if current(p) => {
                    p.live.send_replace(None);
                    std::mem::replace(&mut p.state, State::Offline) != State::Offline
                }
                _ => false,
            }
        };
        if was_current {
            me.emit(Event::Peer {
                peer: id,
                state: State::Offline,
            })
            .await;
        }
    });
}

fn writer(
    inner: &Arc<Inner>,
    conn: Connection,
    mut queue: mpsc::Receiver<Vec<u8>>,
    kind: u8,
    priority: i32,
) {
    let stop = inner.stop.clone();
    inner.tasks.spawn(async move {
        let work = async {
            let mut stream = None;
            while let Some(data) = queue.recv().await {
                if stream.is_none() {
                    let Ok(mut s) = conn.open_uni().await else {
                        return;
                    };
                    let _ = s.set_priority(priority);
                    if s.write_all(&[kind]).await.is_err() {
                        continue;
                    }
                    stream = Some(s);
                }
                if let Some(s) = stream.as_mut()
                    && frame::write_frame(s, &data).await.is_err()
                {
                    // The other side closed this stream; the next message opens a new one.
                    stream = None;
                }
            }
        };
        tokio::select! {
            () = work => {}
            _ = conn.closed() => {}
            () = stop.cancelled() => {}
        }
    });
}

fn accept_streams(inner: &Arc<Inner>, conn: Connection) {
    let me = inner.clone();
    let c = conn.clone();
    inner.tasks.spawn(async move {
        loop {
            let stream = tokio::select! {
                s = c.accept_uni() => s,
                () = me.stop.cancelled() => return,
            };
            let Ok(recv) = stream else { return };
            read_lane(&me, c.remote_id(), recv);
        }
    });
    let me = inner.clone();
    inner.tasks.spawn(async move {
        loop {
            let stream = tokio::select! {
                s = conn.accept_bi() => s,
                () = me.stop.cancelled() => return,
            };
            let Ok((send, recv)) = stream else { return };
            files::incoming(&me, conn.remote_id(), send, recv);
        }
    });
}

fn read_lane(inner: &Arc<Inner>, peer: PeerId, mut recv: RecvStream) {
    let me = inner.clone();
    inner.tasks.spawn(async move {
        let work = async {
            if me.access(peer) == Access::Refuse {
                let _ = recv.stop(code(frame::REFUSED));
                return;
            }
            let mut kind = [0u8; 1];
            if recv.read_exact(&mut kind).await.is_err() {
                return;
            }
            let (lane, to) = match kind[0] {
                KIND_INPUT => (Lane::Input, &me.input_tx),
                KIND_CONTROL => (Lane::Control, &me.control_tx),
                _ => {
                    let _ = recv.stop(code(frame::BAD));
                    return;
                }
            };
            loop {
                // Asked again for every message, so taking trust away works at once.
                let allowed = match me.access(peer) {
                    Access::Trusted => true,
                    Access::PairingOnly => lane == Lane::Control,
                    Access::Refuse => false,
                };
                if !allowed {
                    let _ = recv.stop(code(frame::REFUSED));
                    return;
                }
                let Ok(Some(data)) = frame::read_frame(&mut recv, lane.max()).await else {
                    return;
                };
                // Trust may have changed while the message was on its way.
                let still = match me.access(peer) {
                    Access::Trusted => true,
                    Access::PairingOnly => lane == Lane::Control,
                    Access::Refuse => false,
                };
                if !still || to.send(Message { peer, data }).await.is_err() {
                    let _ = recv.stop(code(frame::REFUSED));
                    return;
                }
            }
        };
        tokio::select! {
            () = work => {}
            () = me.stop.cancelled() => {}
        }
    });
}

pub(crate) async fn send(
    inner: &Arc<Inner>,
    peer: PeerId,
    lane: Lane,
    data: Vec<u8>,
) -> Result<(), Error> {
    let live = lock(&inner.peers)
        .get(&peer)
        .and_then(|p| p.live.borrow().clone())
        .ok_or(Error::NotConnected)?;
    let queue = match lane {
        Lane::Input => live.input,
        Lane::Control => live.control,
    };
    queue.send(data).await.map_err(|_| Error::NotConnected)
}
