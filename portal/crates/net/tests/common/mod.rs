//! A small engine for the tests: dial, accept, one thread per `Talk`, files to the courier.
//! Relay off, no discovery, loopback only.

#![allow(dead_code)]

use std::{
    collections::HashMap,
    fs,
    io::{Read, Write},
    path::{Path, PathBuf},
    sync::{
        Arc, Mutex,
        atomic::{AtomicBool, Ordering},
        mpsc,
    },
    thread,
    time::{Duration, Instant},
};

use joyportal_contract::{
    DeviceId, Door, Message, Peer, Rights,
    messages::DeviceKind,
    pairing::{Card, Step},
    wire::Line,
};
use joyportal_link::{Heard, Link, Network, Talk, lock, spares};
use portal_net::*;
use sha2::{Digest, Sha256};

pub const LIMIT: Duration = Duration::from_secs(240);
pub const MB: u64 = 1024 * 1024;

pub fn now_ms() -> u64 {
    static START: std::sync::OnceLock<Instant> = std::sync::OnceLock::new();
    START.get_or_init(Instant::now).elapsed().as_millis() as u64 + 1
}

pub fn card(name: &str) -> Card {
    Card {
        device: DeviceKind::Windows,
        name: Line::tidy(name),
    }
}

/// A device: its key and folders outlive any one running station.
pub struct Device {
    pub secret: [u8; 32],
    pub dir: tempfile::TempDir,
    pub door: Arc<Mutex<Door>>,
}

impl Device {
    pub fn new() -> Self {
        let key = iroh::SecretKey::generate();
        let id = DeviceId(*key.public().as_bytes());
        Self {
            secret: key.to_bytes(),
            dir: tempfile::tempdir().unwrap(),
            door: Arc::new(Mutex::new(Door::new(id))),
        }
    }
    pub fn id(&self) -> DeviceId {
        lock(&self.door).me()
    }
    pub fn allow(&self, other: &Device) {
        lock(&self.door).restore(
            other.id(),
            Peer {
                name: Line::tidy("other"),
                device: DeviceKind::Windows,
                rights: Rights::CAREFUL,
            },
        );
    }
    pub fn inbox(&self) -> PathBuf {
        self.dir.path().join("in")
    }
    pub fn start(&self) -> Station {
        Station::start(self, true)
    }
}

#[derive(Clone)]
struct Shared {
    net: Arc<IrohNetwork>,
    door: Arc<Mutex<Door>>,
    courier: Option<Arc<Courier>>,
    talks: Arc<Mutex<Vec<Arc<Talk>>>>,
    stop: Arc<AtomicBool>,
    heard: mpsc::Sender<(DeviceId, Heard)>,
    threads: Arc<Mutex<Vec<thread::JoinHandle<()>>>>,
}

impl Shared {
    fn talk(&self, link: Arc<dyn Link>) -> Arc<Talk> {
        let talk = Arc::new(Talk::new(link, self.door.clone(), card("test")));
        lock(&self.talks).push(talk.clone());
        let (me, t) = (self.clone(), talk.clone());
        lock(&self.threads).push(thread::spawn(move || me.listen(&t)));
        talk
    }

    fn listen(&self, talk: &Arc<Talk>) {
        loop {
            if self.stop.load(Ordering::SeqCst) {
                talk.link().close();
                return;
            }
            let mut over = false;
            for heard in talk.listen(Duration::from_millis(50), now_ms()) {
                let pass = match (heard, &self.courier) {
                    (Heard::Ready, Some(c)) => {
                        c.ready(talk);
                        Some(Heard::Ready)
                    }
                    (Heard::Do(a), Some(c)) => c.heard(talk, a).map(Heard::Do),
                    (Heard::Lost(r), Some(c)) => {
                        c.lost(talk, r);
                        None
                    }
                    (Heard::Closed(why), c) => {
                        if let Some(c) = c {
                            c.closed(talk);
                        }
                        over = true;
                        Some(Heard::Closed(why))
                    }
                    (other, _) => Some(other),
                };
                if let Some(h) = pass {
                    let _ = self.heard.send((talk.peer(), h));
                }
            }
            if over {
                lock(&self.talks).retain(|t| !Arc::ptr_eq(t, talk));
                return;
            }
            let all = lock(&self.talks).clone();
            let same: Vec<_> = all.iter().filter(|t| t.peer() == talk.peer()).collect();
            for spare in spares(&self.net.me(), same.into_iter()) {
                spare.link().close();
            }
        }
    }
}

pub struct Station {
    shared: Shared,
    pub net: Arc<IrohNetwork>,
    pub courier: Option<Arc<Courier>>,
    pub news: mpsc::Receiver<JobUpdate>,
    pub heard: mpsc::Receiver<(DeviceId, Heard)>,
}

impl Station {
    /// `files: false` gives a station whose file messages come to the test instead.
    pub fn start(device: &Device, files: bool) -> Station {
        let door = device.door.clone();
        let paired = door.clone();
        let net = Arc::new(
            IrohNetwork::start(
                &device.secret,
                NetOptions {
                    relay: RelayChoice::Off,
                    bind: Some("127.0.0.1:0".parse().unwrap()),
                    local_discovery: false,
                    state_dir: device.dir.path().join("net"),
                    paired: Arc::new(move |id| lock(&paired).peer(id).is_some()),
                },
            )
            .unwrap(),
        );
        let (courier, news) = if files {
            let options = Options::new(device.dir.path().join("state"), device.inbox());
            let (c, n) = Courier::start(options).unwrap();
            (Some(Arc::new(c)), n)
        } else {
            (None, mpsc::channel().1)
        };
        let (tx, heard) = mpsc::channel();
        let shared = Shared {
            net: net.clone(),
            door,
            courier: courier.clone(),
            talks: Arc::default(),
            stop: Arc::default(),
            heard: tx,
            threads: Arc::default(),
        };
        let me = shared.clone();
        let accept = thread::spawn(move || {
            while !me.stop.load(Ordering::SeqCst) {
                match me.net.accept(Duration::from_millis(50)) {
                    Ok(Some(link)) => {
                        me.talk(link);
                    }
                    Ok(None) => {}
                    Err(_) => return,
                }
            }
        });
        // Dials every paired device there is no connection with.
        let me = shared.clone();
        let dial = thread::spawn(move || {
            let mut tried: HashMap<DeviceId, Instant> = HashMap::new();
            while !me.stop.load(Ordering::SeqCst) {
                let peers: Vec<DeviceId> = lock(&me.door).peers().map(|(id, _)| *id).collect();
                for peer in peers {
                    let have = lock(&me.talks).iter().any(|t| t.peer() == peer);
                    let soon = tried
                        .get(&peer)
                        .is_some_and(|t| t.elapsed() < Duration::from_millis(500));
                    if have || soon {
                        continue;
                    }
                    tried.insert(peer, Instant::now());
                    if let Ok(link) = me.net.connect(&peer) {
                        me.talk(link);
                    }
                }
                thread::sleep(Duration::from_millis(50));
            }
        });
        lock(&shared.threads).extend([accept, dial]);
        Station {
            shared,
            net,
            courier,
            news,
            heard,
        }
    }

    pub fn courier(&self) -> &Courier {
        self.courier.as_ref().unwrap()
    }

    /// A conversation started by the test itself.
    pub fn connect(&self, to: &DeviceId) -> Arc<Talk> {
        let link = self.net.connect(to).expect("connect");
        self.shared.talk(link)
    }

    pub fn talk(&self, peer: DeviceId) -> Arc<Talk> {
        let end = Instant::now() + LIMIT;
        loop {
            let found = lock(&self.shared.talks)
                .iter()
                .rev()
                .find(|t| t.peer() == peer)
                .cloned();
            if let Some(t) = found {
                return t;
            }
            assert!(Instant::now() < end, "no conversation");
            thread::sleep(Duration::from_millis(10));
        }
    }

    pub fn ready(&self, peer: DeviceId) -> Arc<Talk> {
        let end = Instant::now() + LIMIT;
        loop {
            let t = self.talk(peer);
            if t.is_ready() {
                return t;
            }
            assert!(Instant::now() < end, "never greeted");
            thread::sleep(Duration::from_millis(10));
        }
    }

    pub fn job(&self, what: &str, want: impl Fn(&JobUpdate) -> bool) -> JobUpdate {
        let end = Instant::now() + LIMIT;
        loop {
            let left = end
                .checked_duration_since(Instant::now())
                .unwrap_or_else(|| panic!("timed out waiting for {what}"));
            let u = self
                .news
                .recv_timeout(left)
                .unwrap_or_else(|e| panic!("waiting for {what}: {e}"));
            if want(&u) {
                return u;
            }
            assert!(
                !matches!(u.state, JobState::Failed(_)),
                "job failed while waiting for {what}: {:?}",
                u.state
            );
        }
    }

    pub fn hear(&self, what: &str, want: impl Fn(&Heard) -> bool) -> Heard {
        let end = Instant::now() + LIMIT;
        loop {
            let left = end
                .checked_duration_since(Instant::now())
                .unwrap_or_else(|| panic!("timed out waiting for {what}"));
            let (_, h) = self
                .heard
                .recv_timeout(left)
                .unwrap_or_else(|e| panic!("waiting for {what}: {e}"));
            if want(&h) {
                return h;
            }
        }
    }

    pub fn message(&self, what: &str, want: impl Fn(&Message) -> bool) -> Message {
        match self.hear(what, |h| matches!(h, Heard::Do(a) if want(a.message()))) {
            Heard::Do(a) => a.into_message(),
            _ => unreachable!(),
        }
    }

    pub fn number(&self) -> (String, [u8; 32]) {
        match self.hear("the number", |h| {
            matches!(h, Heard::Pairing(Step::Show { .. }))
        }) {
            Heard::Pairing(Step::Show {
                number, attempt, ..
            }) => (number, attempt),
            _ => unreachable!(),
        }
    }
}

impl Drop for Station {
    fn drop(&mut self) {
        self.shared.stop.store(true, Ordering::SeqCst);
        loop {
            let Some(t) = lock(&self.shared.threads).pop() else {
                break;
            };
            let _ = t.join();
        }
        lock(&self.shared.talks).clear();
        if let Some(c) = &self.courier {
            c.stop();
        }
    }
}

/// Tells `from` how to reach `to`.
pub fn introduce(from: &Station, to: &Station) {
    from.net.add_peer(&to.net.ticket()).unwrap();
}

/// Two devices that are paired, running and told about each other.
pub fn pair(a: &Device, b: &Device) -> (Station, Station) {
    a.allow(b);
    b.allow(a);
    let (ra, rb) = (a.start(), b.start());
    introduce(&ra, &rb);
    introduce(&rb, &ra);
    (ra, rb)
}

/// Writes pseudo-random bytes and returns their SHA-256.
pub fn make_file(path: &Path, size: u64, seed: u64) -> [u8; 32] {
    let mut out = fs::File::create(path).unwrap();
    let mut check = Sha256::new();
    let mut buf = vec![0u8; MB as usize];
    let mut x = seed.wrapping_mul(0x9E37_79B9_7F4A_7C15) | 1;
    let mut left = size;
    while left > 0 {
        for word in buf.chunks_mut(8) {
            x ^= x << 13;
            x ^= x >> 7;
            x ^= x << 17;
            word.copy_from_slice(&x.to_le_bytes()[..word.len()]);
        }
        let n = left.min(MB) as usize;
        out.write_all(&buf[..n]).unwrap();
        check.update(&buf[..n]);
        left -= n as u64;
    }
    check.finalize().into()
}

pub fn hash_of(path: &Path) -> [u8; 32] {
    let mut file = fs::File::open(path).unwrap();
    let mut hasher = Sha256::new();
    let mut buf = vec![0u8; MB as usize];
    loop {
        let n = file.read(&mut buf).unwrap();
        if n == 0 {
            return hasher.finalize().into();
        }
        hasher.update(&buf[..n]);
    }
}

pub fn entries(dir: &Path) -> Vec<String> {
    let mut names: Vec<String> = fs::read_dir(dir)
        .map(|d| {
            d.map(|e| e.unwrap().file_name().to_string_lossy().into_owned())
                .collect()
        })
        .unwrap_or_default();
    names.sort();
    names
}

pub fn moving(u: &JobUpdate) -> bool {
    u.state == JobState::Moving
}
