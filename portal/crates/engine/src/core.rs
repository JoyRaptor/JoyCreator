//! The running engine: connections, the threads that serve them, and the list of devices.

use std::{
    collections::{BTreeSet, HashMap, HashSet, VecDeque},
    fmt::Write as _,
    fs,
    path::PathBuf,
    sync::{
        Arc, Mutex, MutexGuard, Weak,
        atomic::{AtomicBool, AtomicUsize, Ordering},
        mpsc,
    },
    thread,
    time::{Duration, Instant, SystemTime},
};

use joyportal_contract::{
    Allowed, DeviceId, Door, Message, Right, Rights,
    door::Peer,
    engine::Route,
    messages::{Button, Bye, DeviceKind, Going},
    pairing::Card,
    wire::Line,
};
use joyportal_link::{Heard, Link, Network, Talk, lock, may_there, pick, spares};
use joyportal_trust::{Place, Trouble, Trust};
use portal_net::{Courier, IrohNetwork, NetOptions, Options, RelayChoice};
use serde_json::{Value, json};
use sha2::{Digest, Sha256};

use crate::{
    Config, EventFn, Host, Kind, Relay, clips::Clips, jobs::Jobs, pair::Pairing, remote::Remote,
};

/// The first pause after a failed call, and the longest.
const PAUSE: Duration = Duration::from_millis(500);
const PAUSE_MAX: Duration = Duration::from_secs(30);
/// The longest pause while files wait for that device.
const PAUSE_WAITING: Duration = Duration::from_secs(5);
/// While resting, the longest pause between two calls, and the longest the keeper sleeps.
const PAUSE_RESTING: Duration = Duration::from_secs(15 * 60);
/// How often a resting conversation that still owes pings (an old version at the other end) is looked at.
const DOZE: Duration = Duration::from_secs(1);
/// The keeper comes by every tenth of a second; this much later, the device was asleep.
const SLEPT: Duration = Duration::from_secs(5);

struct NoHost;
impl Host for NoHost {}

/// How the reason begins when the engine cannot start because this device's key is gone.
pub const LOST: &str = "This device's key is lost";

fn place(data_dir: &std::path::Path) -> Place {
    let folder = data_dir.to_string_lossy().to_lowercase();
    Place {
        folder: data_dir.join("trust"),
        name: format!("Joy Portal {}", hex(&Sha256::digest(folder.as_bytes())[..4])),
    }
}

/// The owner said to start again after his key was lost: a new key, and the old list put aside. Refused while the key
/// is there. The engine can be started after it.
pub fn start_over(data_dir: &std::path::Path, vault: Box<dyn joyportal_trust::Vault>) -> Result<(), String> {
    use joyportal_trust::NotOpen;
    match Trust::start_as_new_device(&place(data_dir), vault) {
        Ok(_) => Ok(()),
        Err(NotOpen::KeyIsThere) => Err("Nothing is lost here: the devices are still in the list.".into()),
        Err(NotOpen::AlreadyRunning) => Err("Joy Portal is already running.".into()),
        Err(e) => Err(format!("Joy Portal could not start again: {e:?}")),
    }
}

/// Everything that changes while running. Never held while calling out to the shell.
#[derive(Default)]
pub(crate) struct State {
    /// Conversations, oldest first.
    pub talks: Vec<Arc<Talk>>,
    /// Devices that said they were going to sleep.
    asleep: HashSet<DeviceId>,
    /// When to call again, and the pause after that.
    pub calls: HashMap<DeviceId, (Instant, Duration)>,
    calling: HashSet<DeviceId>,
    pub pairing: Pairing,
    pub clips: Clips,
    pub remote: Remote,
    /// What each may be asked to do there.
    pub you_may: HashMap<DeviceId, Rights>,
    listed: String,
}

/// The keys and buttons one conversation holds down here.
pub(crate) type Held = (BTreeSet<u16>, BTreeSet<Button>);

pub(crate) struct Inner {
    pub me: DeviceId,
    pub card: Card,
    pub door: Arc<Mutex<Door>>,
    pub net: Arc<IrohNetwork>,
    pub courier: Courier,
    pub host: Arc<dyn Host>,
    pub data_dir: PathBuf,
    pub receive_dir: Mutex<PathBuf>,
    pub explorer: Mutex<crate::explore::Explorer>,
    events: EventFn,
    /// Where watched pictures go.
    pub sink: Mutex<Option<Arc<dyn crate::VideoSink>>>,
    /// Where we are has changed and own devices are to hear it.
    moved: Arc<AtomicBool>,
    pub told: Mutex<crate::whereabouts::Told>,
    pub stop: AtomicBool,
    /// `background {on}`: sleep until something happens.
    pub resting: AtomicBool,
    bell: Arc<crate::bell::Bell>,
    pub state: Mutex<State>,
    /// Screens watched, both ways. Never held together with `state`.
    pub watch: Mutex<crate::watch::Watches>,
    pub pens: crate::pen::Pens,
    pub media: Mutex<crate::media::Media>,
    pub walls: Mutex<crate::walls::Walls>,
    pub power: Mutex<crate::power::Powers>,
    pub colors: Mutex<crate::colors::Colors>,
    pub pins: Mutex<crate::pins::Store>,
    pub pads: Mutex<crate::pads::Pads>,
    pub hub: Mutex<crate::hub::Hub>,
    pub bars: Mutex<crate::bar::Bars>,
    pub far: Mutex<crate::filesfar::Far>,
    pub brushes: Mutex<crate::brushes::Brushes>,
    pub searches: Mutex<crate::websearch::Searches>,
    pub films: Mutex<crate::films::Films>,
    pub bar_bell: crate::bell::Bell,
    pub intro: Mutex<crate::intro::Intro>,
    /// Signs what this device says of another, so that others can pass it on.
    pub signer: joyportal_trust::Signer,
    /// Which app on which machine this is. Never logged and never sent as it is.
    pub machine: Option<crate::Machine>,
    pub plays: Mutex<crate::plays::Plays>,
    pub hops: Mutex<crate::hop::Hops>,
    pub texts: Mutex<crate::texts::Texts>,
    pub drops: Mutex<crate::dropping::Drops>,
    pub feels: Mutex<crate::feel::Feels>,
    pub lockfar: Mutex<crate::lockfar::Far>,
    /// Taken last: nothing else is locked while it is held but the door.
    pub folders: Mutex<crate::folders::Folders>,
    /// Which device keeps which folder, and what he wishes. Its own locks; none is held while another is taken.
    pub folder_map: crate::folder_map::Map,
    pub jobs: Mutex<Jobs>,
    /// Never held while anything else is locked.
    pub joybot: Mutex<crate::joybot::Joybot>,
    /// Never held while anything else is locked but the door and a conversation.
    pub think: Mutex<crate::think::Think>,
    /// For tests only: an older minor version.
    speaks: Option<u16>,
    /// Held back input of each conversation, to let go of exactly that.
    pub held: Mutex<HashMap<usize, Held>>,
    /// Input of ours that waits for a link that is behind. Taken before `state`, never while holding it.
    pub pending: Mutex<HashMap<DeviceId, VecDeque<Message>>>,
    pub fetcher: mpsc::Sender<crate::remote::Fetching>,
    pub fetch_full: Arc<AtomicBool>,
    /// Pieces handed to the fetch writer and not yet written.
    pub fetch_waiting: AtomicUsize,
    threads: Mutex<Vec<thread::JoinHandle<()>>>,
    start: Instant,
}

pub(crate) fn hex(b: &[u8]) -> String {
    b.iter().fold(String::new(), |mut s, x| {
        let _ = write!(s, "{x:02x}");
        s
    })
}

pub(crate) fn unhex<const N: usize>(s: &str) -> Option<[u8; N]> {
    let s = s.as_bytes();
    if s.len() != N * 2 || !s.iter().all(u8::is_ascii_hexdigit) {
        return None;
    }
    let mut out = [0; N];
    for (byte, pair) in out.iter_mut().zip(s.chunks(2)) {
        *byte = u8::from_str_radix(std::str::from_utf8(pair).ok()?, 16).ok()?;
    }
    Some(out)
}

pub(crate) fn random<const N: usize>() -> [u8; N] {
    let mut out = [0; N];
    // Only ids come from here; keys and pairing words come from `trust`.
    if getrandom::getrandom(&mut out).is_err() {
        let n = std::time::SystemTime::UNIX_EPOCH
            .elapsed()
            .unwrap_or_default();
        for (o, b) in out
            .iter_mut()
            .zip(n.as_nanos().to_le_bytes().iter().cycle())
        {
            *o = *b;
        }
    }
    out
}

pub(crate) fn start(
    config: Config,
    on_event: EventFn,
    local: bool,
    speaks: Option<u16>,
) -> Result<Arc<Inner>, String> {
    fs::create_dir_all(&config.data_dir).map_err(|e| format!("cannot use the data folder: {e}"))?;
    // Two data folders must never share entries in one vault.
    let place = place(&config.data_dir);
    let mut trust = Trust::open(&place, config.vault).map_err(|e| {
        use joyportal_trust::NotOpen;
        match e {
            NotOpen::AlreadyRunning => "Joy Portal is already running.".to_owned(),
            NotOpen::KeyGone | NotOpen::KeyDamaged => {
                format!("{LOST}. Delete Portal's data folder and pair again.")
            }
            other => format!("Cannot open the list of devices: {other:?}"),
        }
    })?;
    let door = trust.shared_door();
    let me = trust.key().id();
    // "Mine" gained the right to see the screen in 1.2: a saved list still holds what it was before.
    {
        let mut door = lock(&door);
        let before = Rights::MINE.with(Right::Screen, false);
        let mine: Vec<DeviceId> = door
            .peers()
            .filter(|(_, p)| p.rights == before)
            .map(|(id, _)| *id)
            .collect();
        for id in mine {
            door.allow(&id, Rights::MINE);
        }
    }

    let paired = door.clone();
    let options = NetOptions {
        relay: match config.relay {
            Relay::Default => RelayChoice::Default,
            Relay::Custom(url) => RelayChoice::Custom { url, key: None },
            Relay::Off => RelayChoice::Off,
        },
        bind: local.then(|| local_address(&config.data_dir)),
        local_discovery: !local,
        state_dir: config.data_dir.join("net"),
        paired: Arc::new(move |id| lock(&paired).peer(id).is_some()),
    };
    let net = IrohNetwork::start(trust.key().secret(), options)
        .map_err(|e| format!("The network did not start: {e}"))?;

    let receive_dir = fs::read(config.data_dir.join("settings.json"))
        .ok()
        .and_then(|b| serde_json::from_slice::<Value>(&b).ok())
        .and_then(|v| v["receive_dir"].as_str().map(PathBuf::from))
        .filter(|p| fs::create_dir_all(p).is_ok())
        .unwrap_or(config.receive_dir);

    let files_full = Arc::new(AtomicBool::new(false));
    let fetch_full = Arc::new(AtomicBool::new(false));
    net.add_gate(files_full.clone());
    net.add_gate(fetch_full.clone());
    let mut files = Options::new(config.data_dir.join("files"), receive_dir.clone());
    files.full = Some(files_full);
    let (courier, news) =
        Courier::start(files).map_err(|e| format!("Cannot use the receive folder: {e}"))?;

    let kind = match config.kind {
        Kind::Phone => DeviceKind::Android,
        Kind::Computer if cfg!(target_os = "macos") => DeviceKind::Mac,
        Kind::Computer => DeviceKind::Windows,
    };
    let (fetcher, fetching) = mpsc::channel();
    let colors = crate::colors::Colors::load(&config.data_dir);
    // Without the key pins are not kept, and the person is told when pinning.
    let key = trust.side_key("clips").ok();
    let lockfar = crate::lockfar::Far::new(&config.data_dir, crate::lockfar::own_key(&trust));
    let mut pins = crate::pins::Store::new(&config.data_dir, key.as_ref());
    let mut clips = crate::clips::load(&mut pins, crate::pins::Limits::load(&config.data_dir));
    crate::clips::mine_too(&mut clips, me);
    let pads = crate::pads::load(&config.data_dir);
    let intro = crate::intro::load(&config.data_dir);
    let plays = crate::plays::load(&config.data_dir);
    let bars = crate::bar::load(&config.data_dir);
    let think = crate::think::Think::load(&config.data_dir);
    let host = config.host.unwrap_or_else(|| Arc::new(NoHost));
    let folder_map = crate::folder_map::Map::load(&config.data_dir);
    let inner = Arc::new(Inner {
        me,
        speaks,
        card: Card {
            device: kind,
            name: Line::tidy(&config.name),
        },
        door,
        net: Arc::new(net),
        courier,
        signer: trust.key().signer(),
        machine: host.machine(),
        host,
        jobs: Mutex::new(Jobs::load(&config.data_dir)),
        data_dir: config.data_dir,
        receive_dir: Mutex::new(receive_dir),
        explorer: Mutex::default(),
        events: on_event,
        sink: Mutex::default(),
        moved: Arc::default(),
        told: Mutex::default(),
        stop: AtomicBool::new(false),
        resting: AtomicBool::new(false),
        bell: Arc::default(),
        state: Mutex::new(State {
            clips,
            ..State::default()
        }),
        pins: Mutex::new(pins),
        pads: Mutex::new(pads),
        hub: Mutex::default(),
        bars: Mutex::new(bars),
        far: Mutex::default(),
        brushes: Mutex::default(),
        searches: Mutex::default(),
        films: Mutex::default(),
        bar_bell: Default::default(),
        intro: Mutex::new(intro),
        plays: Mutex::new(plays),
        watch: Mutex::default(),
        pens: Default::default(),
        media: Mutex::default(),
        walls: Mutex::default(),
        power: Mutex::default(),
        colors: Mutex::new(colors),
        hops: Mutex::default(),
        texts: Mutex::default(),
        drops: Mutex::default(),
        feels: Mutex::default(),
        lockfar: Mutex::new(lockfar),
        folders: Mutex::default(),
        folder_map,
        joybot: Mutex::default(),
        think: Mutex::new(think),
        held: Mutex::default(),
        pending: Mutex::default(),
        fetcher,
        fetch_full,
        fetch_waiting: AtomicUsize::new(0),
        threads: Mutex::default(),
        start: Instant::now(),
    });
    crate::hub::start(&inner);
    // Muted by us when we were killed: given back now.
    if let Some(speaker) = inner.host.speaker() {
        crate::quiet::give_back(&*speaker, &inner.data_dir);
    }

    let (moved, bell) = (inner.moved.clone(), inner.bell.clone());
    inner.net.on_move(Arc::new(move || {
        moved.store(true, Ordering::SeqCst);
        bell.ring();
    }));

    if let Some(trouble) = trust.trouble() {
        let text = match trouble {
            Trouble::Missing => "The list of paired devices is gone.",
            _ => "The list of paired devices could not be trusted.",
        };
        inner.error(&format!("{text} Pair your devices again."));
    }

    // Before anybody is answered: finish a removal that a stop interrupted.
    for id in crate::intro::sweep(&inner) {
        crate::commands::cleanup(&inner, id);
    }
    crate::folders::start(&inner, trust.trouble().is_none(), config.folder_record);
    crate::lockfar::start(&inner);
    let me = inner.clone();
    inner.spawn("portal-accept", move || me.accept());
    let me = inner.clone();
    inner.spawn("portal-keeper", move || me.keep(&mut trust));
    let me = inner.clone();
    inner.spawn("portal-bin", move || crate::explore::mind_bin(&me));
    let me = inner.clone();
    inner.spawn("portal-news", move || crate::jobs::follow(&me, &news));
    let me = inner.clone();
    inner.spawn("portal-fetch", move || {
        crate::remote::write_fetched(&me, &fetching)
    });
    Ok(inner)
}

/// For tests: the same port again after a restart, since nothing on loopback can look a device up.
fn local_address(data_dir: &std::path::Path) -> std::net::SocketAddr {
    let file = data_dir.join("local-port");
    let saved = fs::read_to_string(&file).ok().and_then(|p| p.parse().ok());
    let port = saved.unwrap_or_else(|| {
        let free = std::net::UdpSocket::bind("127.0.0.1:0").and_then(|s| s.local_addr());
        let port = free.map_or(0, |a| a.port());
        let _ = fs::write(&file, port.to_string());
        port
    });
    std::net::SocketAddr::from(([127, 0, 0, 1], port))
}

impl Inner {
    pub(crate) fn now_ms(&self) -> u64 {
        u64::try_from(self.start.elapsed().as_millis()).unwrap_or(u64::MAX - 1_000_000) + 1
    }

    pub(crate) fn state(&self) -> MutexGuard<'_, State> {
        lock(&self.state)
    }

    pub(crate) fn pins_work(&self) -> bool {
        lock(&self.pins).works()
    }

    pub(crate) fn stopping(&self) -> bool {
        self.stop.load(Ordering::SeqCst)
    }

    /// Tell the shell. Call it with no lock held.
    pub(crate) fn emit(&self, name: &str, data: Value) {
        if name == "job" {
            crate::joybot::job(self, &data);
        }
        (self.events)(json!({"name": name, "data": data}).to_string());
    }

    pub(crate) fn error(&self, text: &str) {
        self.emit("error", json!({ "text": text }));
    }

    pub(crate) fn spawn(&self, name: &str, work: impl FnOnce() + Send + 'static) -> bool {
        let Ok(handle) = thread::Builder::new().name(name.into()).spawn(work) else {
            return false;
        };
        let mut threads = lock(&self.threads);
        threads.retain(|t| !t.is_finished());
        threads.push(handle);
        true
    }

    pub(crate) fn peer(&self, id: &DeviceId) -> Option<Peer> {
        lock(&self.door).peer(id).cloned()
    }

    pub(crate) fn talks(&self, peer: DeviceId) -> Vec<Arc<Talk>> {
        let state = self.state();
        state
            .talks
            .iter()
            .filter(|t| t.peer() == peer)
            .cloned()
            .collect()
    }

    /// The conversation a message to this device goes over, once greeted.
    pub(crate) fn talk_for(&self, peer: DeviceId, m: &Message) -> Option<Arc<Talk>> {
        let talks = self.talks(peer);
        pick(talks.iter(), m).filter(|t| t.is_ready()).cloned()
    }

    /// Send, if there is a way. False when it did not go.
    pub(crate) fn tell(&self, peer: DeviceId, m: impl Into<Message>) -> bool {
        let m = m.into();
        self.talk_for(peer, &m).is_some_and(|t| t.send(&m).is_ok())
    }

    /// Which colour each device has, this one too.
    pub(crate) fn colors_now(&self) -> HashMap<DeviceId, usize> {
        let (mut own, mut others) = (vec![self.me], Vec::new());
        for (id, p) in lock(&self.door).peers() {
            if p.rights.is_mine() {
                own.push(*id);
            } else {
                others.push(*id);
            }
        }
        crate::colors::all(self, &own, &others)
    }

    pub(crate) fn devices(&self) -> Value {
        let peers: Vec<(DeviceId, Peer)> = lock(&self.door)
            .peers()
            .map(|(id, p)| (*id, p.clone()))
            .collect();
        let colors = self.colors_now();
        let strangers = crate::joybot::who_forgot_us(self);
        let state = self.state();
        let now = self.now_ms();
        let list = peers.into_iter().map(|(id, p)| {
            let talk = state
                .talks
                .iter()
                .rev()
                .find(|t| t.peer() == id && t.is_ready());
            // In use and owing an answer: said to be away, with how long, while the connection still stands.
            let quiet_ms = talk.and_then(|t| t.silent_ms(now));
            let talk = talk.filter(|_| quiet_ms.is_none());
            let slow = talk.is_some() && self.net.slow(&id);
            let (presence, path) = match talk {
                Some(t) => (
                    "online",
                    match t.link().route() {
                        Route::Direct => "direct",
                        Route::Relayed => "relay",
                        Route::Unknown => "none",
                    },
                ),
                None if state.asleep.contains(&id) => ("asleep", "none"),
                None => ("offline", "none"),
            };
            let kind = match p.device {
                DeviceKind::Android => "phone",
                _ => "computer",
            };
            // Never an old number: only a device that is here, and our own, shows its power.
            let power = (presence == "online" && p.rights.is_mine())
                .then(|| crate::power::of(self, id))
                .flatten();
            json!({"id": hex(&id.0), "name": p.name.as_str(), "kind": kind,
                   "power": crate::power::value(power),
                   "quiet_ms": quiet_ms,
                   "state": presence, "path": path, "slow": slow, "mine": p.rights.is_mine(),
                   "think": p.rights.has(Right::Think),
                   "stranger": strangers.contains(&id),
                   "mark": crate::intro::mark(&id),
                   "added_by": crate::intro::by(self, &id).and_then(|b| self.peer(&b)).map(|p| p.name.as_str().to_owned()),
                   "color": crate::colors::value(colors.get(&id))})
        });
        Value::Array(list.collect())
    }

    /// Say `devices` when the list is not what was said last.
    pub(crate) fn list_changed(&self) {
        let list = self.devices();
        let mine = self.colors_now().get(&self.me).copied();
        let text = format!("{mine:?}{:?}{list}", crate::power::mine(self));
        let changed = {
            let mut state = self.state();
            let changed = state.listed != text && !(state.listed.is_empty() && text == "NoneNone[]");
            state.listed = text;
            changed
        };
        if changed {
            self.emit("devices", list);
            // Clips wear their device's colour.
            crate::clips::changed(self);
            crate::joybot::refresh(self);
        }
    }

    fn accept(self: &Arc<Self>) {
        while !self.stopping() {
            // A call wakes this at once, and so does the end.
            match self.net.accept(Duration::from_secs(3600)) {
                Ok(Some(link)) => {
                    self.converse(link);
                }
                Ok(None) => {}
                Err(_) => return,
            }
        }
    }

    /// Start a conversation over a new link, with a thread that listens to it.
    pub(crate) fn converse(self: &Arc<Self>, link: Arc<dyn Link>) -> Option<Arc<Talk>> {
        if self.stopping() {
            link.close();
            return None;
        }
        let talk = Arc::new(Talk::speaking(link, self.door.clone(), self.card.clone(), self.speaks));
        self.state().talks.push(talk.clone());
        let (me, t) = (self.clone(), talk.clone());
        if !self.spawn("portal-talk", move || me.listen(&t)) {
            talk.link().close();
            self.state().talks.retain(|x| !Arc::ptr_eq(x, &talk));
            return None;
        }
        Some(talk)
    }

    fn listen(self: &Arc<Self>, talk: &Arc<Talk>) {
        let mut silent = false;
        loop {
            if self.stopping() {
                let _ = talk.send(&Going { why: Bye::Closing }.into());
                talk.link().close();
                crate::remote::release(self, talk);
                return;
            }
            let wait = self.patience(talk);
            for heard in talk.listen(wait, self.now_ms()) {
                let over = self.heard(talk, heard);
                if self.resting.load(Ordering::SeqCst) {
                    self.bell.ring();
                }
                if over {
                    return;
                }
            }
            if silent != talk.silent_ms(self.now_ms()).is_some() {
                silent = !silent;
                if silent {
                    // Waits in line behind what is already on its way, and lets all of it go there.
                    let _ = talk.send(&joyportal_contract::messages::LetGo {}.into());
                }
                self.list_changed();
            }
            crate::remote::flush(self, talk.peer());
            for spare in spares(&self.me, self.talks(talk.peer()).iter()) {
                if !self.courier.carries(spare) && !crate::pair::joins(self, talk.peer()) {
                    spare.link().close();
                }
            }
        }
    }

    /// How long a conversation's thread may wait for bytes.
    fn patience(&self, talk: &Arc<Talk>) -> Duration {
        let soon = Duration::from_millis(50);
        if !self.resting.load(Ordering::SeqCst)
            || lock(&self.pending).get(&talk.peer()).is_some_and(|q| !q.is_empty())
            || lock(&self.door).desk.with().is_some()
        {
            soon
        } else if talk.is_quiet() {
            PAUSE_RESTING
        } else {
            DOZE
        }
    }

    /// Something changed outside the conversations: every waiting thread looks again.
    pub(crate) fn stir(&self) {
        let talks = self.state().talks.clone();
        for talk in talks {
            talk.link().wake();
        }
        self.bell.ring();
    }

    pub(crate) fn stir_if_resting(&self) {
        if self.resting.load(Ordering::SeqCst) {
            self.stir();
        }
    }

    /// `background {on}`.
    pub(crate) fn rest(&self, on: bool) {
        if self.resting.swap(on, Ordering::SeqCst) != on {
            crate::explore::rest(self, on);
            let talks = self.state().talks.clone();
            for talk in talks {
                talk.rest(on);
            }
            if !on {
                self.state().calls.clear();
            }
            self.stir();
        }
    }

    /// True when the conversation is over.
    pub(crate) fn heard(self: &Arc<Self>, talk: &Arc<Talk>, heard: Heard) -> bool {
        let peer = talk.peer();
        match heard {
            Heard::Ready => {
                if self.resting.load(Ordering::SeqCst) {
                    talk.rest(true);
                }
                self.courier.ready(talk);
                {
                    let mut state = self.state();
                    state.asleep.remove(&peer);
                    state.calls.remove(&peer);
                }
                crate::clips::offer_all(self, talk);
                // Its wallpaper gives it its colour. Refused unless each calls the other its own.
                crate::walls::listen(self, peer);
                crate::power::listen(self, peer);
                crate::whereabouts::pass(self);
                crate::pads::pass(self);
                crate::bar::again(self, peer);
                crate::films::again(self, peer);
                crate::folders::ready(self, peer);
                crate::lockfar::meet(self, peer);
                crate::joybot::met(self, peer);
                crate::think::listen(self, peer);
                self.list_changed();
            }
            Heard::Do(allowed) => {
                self.pens.alive(peer);
                if let Some(a) = self.courier.heard(talk, allowed) {
                    self.act(talk, a);
                }
            }
            Heard::Pairing(step) => crate::pair::step(self, step),
            Heard::LetGo(grip) => {
                if grip.pen.is_some() {
                    self.pens.release(peer);
                }
                crate::remote::release_grip(self, talk, &grip);
            }
            Heard::Lost(rights) => {
                self.courier.lost(talk, rights);
                crate::folders::closed(self, talk);
                crate::texts::lost(self, peer, rights);
                if rights.has(Right::Think) {
                    crate::think::revoked(self, peer);
                }
                if rights.has(Right::Screen) {
                    crate::watch::lost(self, peer);
                    crate::walls::lost(self, peer);
                    crate::power::lost(self, peer);
                }
                if rights.has(Right::Media) {
                    crate::media::lost(self, peer);
                }
                if rights.has(Right::Focus) {
                    self.state().remote.watchers.retain(|(p, _)| *p != peer);
                }
                if rights.has(Right::Control) {
                    crate::hop::closed(self, talk);
                    crate::bar::lost(self, peer);
                    crate::films::lost(self, peer);
                    crate::remote::release(self, talk);
                }
            }
            Heard::Closed(_) => {
                self.courier.closed(talk);
                crate::joybot::gone(self, peer);
                crate::think::closed(self, talk);
                crate::remote::release(self, talk);
                self.state().talks.retain(|t| !Arc::ptr_eq(t, talk));
                // Input is never kept for a later connection.
                if self.talks(peer).is_empty() {
                    lock(&self.pending).remove(&peer);
                    crate::bar::let_go(self, peer);
                }
                crate::remote::closed(self, talk);
                self.may_again(peer);
                crate::watch::closed(self, talk);
                self.pens.closed(peer);
                crate::media::closed(self, talk);
                crate::walls::closed(self, talk);
                crate::power::closed(self, talk);
                crate::texts::closed(self, talk);
                crate::bar::closed(self, talk);
                crate::films::closed(self, talk);
                crate::hop::closed(self, talk);
                crate::pair::closed(self, peer);
                crate::folders::closed(self, talk);
                crate::lockfar::closed(self, talk);
                self.list_changed();
                return true;
            }
            // With no other connection the end of this one says it.
            Heard::LetGoThere(_) if self.talks(peer).len() > 1 => crate::bar::let_go(self, peer),
            Heard::LetGoThere(_) | Heard::Refused(_) | Heard::Unknown(_) => {}
        }
        false
    }

    fn act(self: &Arc<Self>, talk: &Arc<Talk>, a: Allowed) {
        let peer = talk.peer();
        let may = match a.message() {
            Message::HelloBack(m) => Some(m.you_may),
            Message::YouMay(m) => Some(m.rights),
            _ => None,
        };
        if let Some(rights) = may {
            match self.may_now(peer) {
                Some((other, news)) if !Arc::ptr_eq(&other, talk) => {
                    if !rights.is_mine() {
                        // Another connection decides; what ran over this one is refused there all the same.
                        crate::folders::closed(self, talk);
                    }
                    if news && let Some(rights) = other.may() {
                        self.told_may(&other, rights, true);
                    }
                }
                _ => self.told_may(talk, rights, matches!(a.message(), Message::YouMay(_))),
            }
            return;
        }
        self.act_on(talk, a);
    }

    /// Keep what this device lets us do there. Gives the connection that says it, and whether it was news.
    fn may_now(&self, peer: DeviceId) -> Option<(Arc<Talk>, bool)> {
        let mut state = self.state();
        let (talk, rights) = {
            let (t, r) = may_there(state.talks.iter().filter(|t| t.peer() == peer))?;
            (t.clone(), r)
        };
        let news = state.you_may.insert(peer, rights) != Some(rights);
        Some((talk, news))
    }

    /// A connection ended, perhaps the one that decided: what another one last said counts now.
    fn may_again(self: &Arc<Self>, peer: DeviceId) {
        if let Some((talk, true)) = self.may_now(peer)
            && let Some(rights) = talk.may()
        {
            self.told_may(&talk, rights, true);
        }
    }

    /// Act on what a device lets us do there. `changed`: it is not its greeting.
    fn told_may(self: &Arc<Self>, talk: &Arc<Talk>, rights: Rights, changed: bool) {
        let peer = talk.peer();
        crate::joybot::knows_us(self, peer);
        crate::think::told(self, peer, rights);
        crate::remote::watch_focus(self, talk, rights);
        if rights.is_mine() {
            crate::folders::meet(self, peer);
            crate::lockfar::meet(self, peer);
        } else {
            crate::folders::closed(self, talk);
        }
        if changed {
            if !rights.has(Right::Control) {
                crate::bar::let_go(self, peer);
            }
            crate::bar::again(self, peer);
            crate::films::again(self, peer);
            crate::walls::told(self, peer);
            crate::power::told(self, peer);
            crate::whereabouts::pass(self);
            crate::pads::pass(self);
            crate::clips::offer_all(self, talk);
        }
    }

    fn act_on(self: &Arc<Self>, talk: &Arc<Talk>, a: Allowed) {
        let peer = talk.peer();
        match a.message() {
            Message::Going(g) => {
                let name = self.peer(&peer).map(|p| p.name.as_str().to_owned());
                match g.why {
                    Bye::Sleeping => {
                        self.state().asleep.insert(peer);
                    }
                    Bye::Removed => {
                        crate::joybot::forgot_us(self, peer);
                        self.list_changed();
                        let name = name.unwrap_or_default();
                        self.error(&format!(
                            "{name} has removed this device. Forget it here, or pair again."
                        ));
                    }
                    Bye::Closing => {}
                }
            }
            // One we were only just told of may not have been told of us yet.
            Message::NotPaired(_) if crate::intro::by(self, &peer).is_some() => {}
            Message::NotPaired(_) => {
                crate::joybot::forgot_us(self, peer);
                self.list_changed();
                self.error(
                    "A device says it is not paired with this one. Forget it and pair again.",
                );
            }
            _ => crate::remote::act(self, talk, a),
        }
    }

    /// The one thread that saves the list, keeps the clock and calls absent devices.
    fn keep(self: &Arc<Self>, trust: &mut Trust) {
        let mut complained = false;
        let mut last = SystemTime::now();
        while !self.stopping() {
            // A long gap means this device slept: what it knew about who answers is old.
            // Resting threads are late as a matter of course; the shell says when the network changes.
            if !self.resting.load(Ordering::SeqCst) && last.elapsed().is_ok_and(|gap| gap > SLEPT) {
                self.network_changed();
            }
            last = SystemTime::now();
            let steps = lock(&self.door).desk.tick(self.now_ms());
            crate::pair::steps(self, steps);
            match trust.save() {
                Ok(_) => complained = false,
                Err(e) if !complained => {
                    complained = true;
                    self.error(&format!(
                        "The list of devices could not be saved: {}",
                        e.why
                    ));
                }
                Err(_) => {}
            }
            self.call_absent();
            crate::intro::pass(self);
            crate::commands::take_place(self);
            crate::plays::pass(self, self.resting.load(Ordering::SeqCst));
            crate::remote::look_at_field(self);
            crate::power::pass(self);
            crate::folders::pass(self);
            crate::joybot::pass(self);
            let look = {
                let mut pins = lock(&self.pins);
                let due = pins.looked.elapsed() >= crate::pins::LAPSE_LOOK;
                if due {
                    pins.looked = Instant::now();
                }
                due
            };
            if look {
                crate::clips::lapse(self);
            }
            if self.moved.swap(false, Ordering::SeqCst) {
                crate::whereabouts::pass(self);
                crate::pads::pass(self);
            }
            self.list_changed();
            if self.resting.load(Ordering::SeqCst) {
                let due = self.next_due();
                self.bell.wait(due);
                last = SystemTime::now();
            } else {
                thread::sleep(Duration::from_millis(100));
            }
        }
        let _ = trust.save();
    }

    /// How long the resting keeper has nothing to do: until the next call is due.
    fn next_due(&self) -> Duration {
        let short = Duration::from_millis(100);
        if lock(&self.door).desk.with().is_some() {
            return short;
        }
        let peers: Vec<DeviceId> = lock(&self.door).peers().map(|(id, _)| *id).collect();
        let now = Instant::now();
        let joybot = crate::joybot::due(self).unwrap_or(PAUSE_RESTING);
        let state = self.state();
        // Somebody watches where our keyboard is: a device that can say is looked at as ever.
        if !state.remote.watchers.is_empty() && self.host.field().is_ok() {
            return short;
        }
        peers
            .iter()
            .filter(|p| !state.calling.contains(p) && !state.talks.iter().any(|t| t.peer() == **p))
            .map(|p| {
                state.calls.get(p).map_or(Duration::ZERO, |(at, _)| at.saturating_duration_since(now))
            })
            .min()
            .unwrap_or(PAUSE_RESTING)
            .min(joybot)
            .clamp(short, PAUSE_RESTING)
    }

    /// Call everybody again at once, after the network changed or the device woke.
    pub(crate) fn network_changed(&self) {
        self.net.network_changed();
        self.state().calls.clear();
    }

    /// The owner wants this device now: forget a long pause. Not more often than about once a second.
    pub(crate) fn nudge(&self, peer: DeviceId) {
        if let Some(call) = self.state().calls.get_mut(&peer)
            && call.1 > PAUSE * 2
        {
            *call = (Instant::now(), PAUSE);
        }
    }

    fn call_absent(self: &Arc<Self>) {
        let peers: Vec<DeviceId> = lock(&self.door).peers().map(|(id, _)| *id).collect();
        let waiting = self.courier.waiting_for();
        let now = Instant::now();
        for peer in peers {
            {
                let mut state = self.state();
                if state.talks.iter().any(|t| t.peer() == peer) || state.calling.contains(&peer) {
                    continue;
                }
                if state.calls.get(&peer).is_some_and(|(at, _)| now < *at) {
                    continue;
                }
                state.calling.insert(peer);
            }
            let longest = if self.resting.load(Ordering::SeqCst) {
                PAUSE_RESTING
            } else if waiting.contains(&peer) {
                PAUSE_WAITING
            } else {
                PAUSE_MAX
            };
            let (net, me) = (self.net.clone(), Arc::downgrade(self));
            // Not joined at the end: a call to an absent device can take ten seconds.
            let call = move || call(&net, &me, peer, longest);
            if thread::Builder::new()
                .name("portal-call".into())
                .spawn(call)
                .is_err()
            {
                self.state().calling.remove(&peer);
            }
        }
    }

    pub(crate) fn shut_down(&self) {
        if self.stop.swap(true, Ordering::SeqCst) {
            return;
        }
        // Awake threads see this within 50 ms by themselves, after what was just asked of them has gone out.
        self.stir_if_resting();
        self.net.wake_accept();
        let _ = self.fetcher.send(crate::remote::Fetching::Stop);
        // Before anything that can take long: our speakers are given back.
        crate::sound::shut_down(self);
        crate::hub::shut_down(self);
        crate::folders::shut_down(self);
        let here = thread::current().id();
        let mut news = None;
        // Threads may start a few more while ending.
        loop {
            let next = lock(&self.threads).pop();
            let Some(t) = next else { break };
            if t.thread().id() == here {
                continue;
            }
            if t.thread().name() == Some("portal-news") {
                news = Some(t);
                continue;
            }
            let _ = t.join();
        }
        // Ends the news thread too: its sender goes with the courier's thread.
        self.courier.stop();
        if let Some(t) = news {
            let _ = t.join();
        }
        self.state().talks.clear();
    }
}

fn call(net: &IrohNetwork, me: &Weak<Inner>, peer: DeviceId, longest: Duration) {
    let link = net.connect(&peer);
    let Some(me) = me.upgrade() else { return };
    let ok = link.is_ok();
    if let Ok(link) = link {
        me.converse(link);
    }
    let mut state = me.state();
    state.calling.remove(&peer);
    let pause = state
        .calls
        .get(&peer)
        .map_or(PAUSE, |(_, p)| *p)
        .min(longest);
    // A call that got through still waits a little before the next, in case the other side hangs up at once.
    let (wait, next) = if ok {
        (PAUSE, PAUSE)
    } else {
        (pause, pause * 2)
    };
    state.calls.insert(peer, (Instant::now() + wait, next));
    drop(state);
    me.bell.ring();
}
