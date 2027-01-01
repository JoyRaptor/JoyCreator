//! Real engines on loopback with the relay off, driven by JSON alone.

#![allow(dead_code, missing_docs)]

use std::{
    collections::HashMap,
    fs,
    path::{Path, PathBuf},
    sync::{
        Arc, Mutex,
        atomic::{AtomicBool, AtomicUsize, Ordering},
    },
    thread,
    time::{Duration, Instant},
};

use joyportal_engine::*;
use serde_json::{Value, json};

pub const LIMIT: Duration = Duration::from_secs(60);

/// Secrets in memory; it outlives the engines that use it.
#[derive(Clone, Default)]
pub struct Memory(Arc<Mutex<HashMap<String, Vec<u8>>>>);

impl Memory {
    pub fn lose_everything(&self) {
        self.0.lock().unwrap().clear();
    }
}

impl Vault for Memory {
    fn read(&self, name: &str) -> Result<Option<zeroize::Zeroizing<Vec<u8>>>, VaultError> {
        Ok(self.0.lock().unwrap().get(name).cloned().map(Into::into))
    }
    fn write(&self, name: &str, secret: &[u8]) -> Result<(), VaultError> {
        self.0.lock().unwrap().insert(name.into(), secret.into());
        Ok(())
    }
    fn delete(&self, name: &str) -> Result<(), VaultError> {
        self.0.lock().unwrap().remove(name);
        Ok(())
    }
}

/// A shell that only writes down what it is asked. It shares one folder, called `Share`.
#[derive(Default)]
pub struct Shell {
    pub own_front: std::sync::atomic::AtomicBool,
    /// Pretend controllers.
    pub pads: Mutex<Vec<joyportal_engine::Controller>>,
    pub inputs: Mutex<Vec<(Input, Instant)>>,
    pub clipboard: Mutex<Vec<String>>,
    /// Pictures put on the clipboard.
    pub pictures: Mutex<Vec<Vec<u8>>>,
    pub files: Mutex<Vec<Vec<std::path::PathBuf>>>,
    /// Like a phone: no picture clipboard of its own, so the engine sends `paste_picture`.
    pub playing: AtomicBool,
    pub played_asks: std::sync::atomic::AtomicUsize,
    pub like_a_phone: AtomicBool,
    pub share: PathBuf,
    /// Where folders go that this device takes by itself; `None`: it takes none.
    pub landing: Mutex<Option<PathBuf>>,
    pub field: Mutex<Option<(FieldKind, u64)>>,
    pub screens: Mutex<Option<Arc<FakeScreens>>>,
    pub pointed: Mutex<Vec<(i32, i32)>>,
    /// Where the made-up pointer is; `None`: this device cannot say.
    pub at: Mutex<Option<(i32, i32)>>,
    /// The folder "under" the right half of the main screen; elsewhere it is not certain.
    pub folder: Mutex<Option<PathBuf>>,
    /// What the pens here were told; `None`: this device cannot draw.
    pub pen: Mutex<Option<Arc<Mutex<Vec<String>>>>>,
    /// The made-up windows; `None`: this device cannot say.
    pub open: Mutex<Option<OpenWindows>>,
    pub looks: AtomicUsize,
    /// What is installed; `None`: it cannot say.
    pub installed: Mutex<Option<Vec<(String, joyportal_engine::Installed)>>>,
    /// The brush in use; `None`: ZBrush is not open.
    pub brush: Mutex<Option<String>>,
    /// Keys, and what the key bar asked, in the order it came.
    pub did: Mutex<Vec<String>>,
    /// The made-up bin; `None`: this device has none, and its file pages only show.
    pub bin: Mutex<Option<PathBuf>>,
    /// Which app on which machine it says it is; `None`: it cannot say.
    pub machine: Mutex<Option<Machine>>,
    /// A made-up lock screen service; `None`: this device has none, as every device has until the person puts one in.
    #[allow(clippy::type_complexity)]
    pub lock_service: Mutex<Option<Box<dyn Fn(&[u8]) -> Option<Vec<u8>> + Send>>>,
    /// Whether this device's screen is locked; `None`: it cannot say.
    pub locked: Mutex<Option<bool>>,
    /// The pretend Kodi here; `None`: this device has none.
    pub kodi: Mutex<Option<joyportal_engine::Kodi>>,
    /// A pretend share sheet; `None`: this device has none, as on Windows.
    pub sheet: Mutex<Option<Arc<Sheet>>>,
}

/// What the pretend share sheet was opened with.
#[derive(Default)]
pub struct Sheet {
    /// He looks at something else.
    pub away: AtomicBool,
    pub opened: Mutex<Vec<Vec<PathBuf>>>,
}

struct Bin(PathBuf, Option<Arc<Sheet>>);

impl joyportal_engine::FileShell for Bin {
    fn bin(&self, path: &std::path::Path) -> std::io::Result<Option<String>> {
        let name = path.file_name().unwrap();
        // A bin of this name gives back what it took.
        let token = self.0.ends_with("gives-back").then(|| name.to_string_lossy().into_owned());
        std::fs::rename(path, self.0.join(name)).map(|()| token)
    }
    fn unbin(&self, token: &str, was: &std::path::Path) -> std::io::Result<()> {
        if was.exists() {
            return Err(std::io::ErrorKind::AlreadyExists.into());
        }
        std::fs::rename(self.0.join(token), was)
    }
    fn shares(&self) -> bool {
        self.1.is_some()
    }
    fn share(&self, paths: &[PathBuf]) -> std::io::Result<bool> {
        let sheet = self.1.as_ref().unwrap();
        if sheet.away.load(Ordering::SeqCst) {
            return Ok(false);
        }
        sheet.opened.lock().unwrap().push(paths.to_vec());
        Ok(true)
    }
    fn shortcut(&self, target: &std::path::Path, dir: &std::path::Path) -> std::io::Result<PathBuf> {
        let at = dir.join(format!("{} - Shortcut.lnk", target.file_name().unwrap().to_string_lossy()));
        std::fs::File::create_new(&at).map(|_| at)
    }
}

/// Two made-up screens: a scaled laptop as the main one and a second left of it. Its pictures are numbered bytes.
#[derive(Default)]
pub struct FakeScreens {
    /// The length of each made-up picture.
    pub picture_len: AtomicUsize,
    pub made: AtomicUsize,
    pub keys: AtomicUsize,
    pub locked: AtomicUsize,
    pub closed: AtomicUsize,
    pub hidden: AtomicBool,
    pub take_back: AtomicBool,
    /// No picture can be had, as of a locked screen.
    pub dark: AtomicBool,
}

pub fn made_up(n: usize, len: usize) -> Vec<u8> {
    (0..len).map(|i| (i * 7 + n) as u8).collect()
}

struct FakeLive {
    of: Arc<FakeScreens>,
    size: (u32, u32),
    key: bool,
    first: bool,
}

struct Fakes(Arc<FakeScreens>);

impl ScreenSource for Fakes {
    fn screens(&self) -> Vec<ScreenInfo> {
        let screen = |screen, x, width, height| ScreenInfo {
            screen,
            x,
            y: 0,
            width,
            height,
        };
        vec![screen(0, 0, 2880, 1800), screen(1, -1920, 1920, 1080)]
    }
    fn open(
        &self,
        screen: u8,
        max_width: u32,
        _fps: u32,
        _bitrate: u32,
    ) -> Result<Box<dyn LiveSource>, String> {
        if self.0.dark.load(Ordering::SeqCst) {
            return Err("Windows gives no picture now.".into());
        }
        let info = self.screens().into_iter().find(|s| s.screen == screen);
        let info = info.ok_or("There is no screen with that number.")?;
        let width = max_width.min(info.width);
        Ok(Box::new(FakeLive {
            of: self.0.clone(),
            size: (width, width * info.height / info.width),
            key: true,
            first: true,
        }))
    }
    fn lock(&self) {
        self.0.locked.fetch_add(1, Ordering::SeqCst);
    }
}

impl LiveSource for FakeLive {
    fn size(&self) -> (u32, u32) {
        self.size
    }
    fn headers(&self) -> Vec<u8> {
        vec![0, 0, 0, 1, 0x67, 9]
    }
    fn step(&mut self, wait_ms: u32, picture: bool) -> Result<SourceStep, String> {
        thread::sleep(Duration::from_millis(wait_ms.into()));
        let mut step = SourceStep::default();
        if std::mem::take(&mut self.first) {
            step.pointer = Some(PointerNews {
                x: 1 << 31,
                y: 1 << 30,
                visible: true,
                look: PointerLook::EastWest,
                image: Some(PointerImage {
                    width: 1,
                    height: 1,
                    hot_x: 0,
                    hot_y: 0,
                    rgba: vec![1, 2, 3, 4],
                }),
            });
        }
        if picture {
            let n = self.of.made.fetch_add(1, Ordering::SeqCst);
            step.frames.push(Frame {
                id: n as u32,
                key: std::mem::take(&mut self.key),
                capture_us: n as u64 * 1000,
                data: made_up(n, self.of.picture_len.load(Ordering::SeqCst)),
            });
        }
        Ok(step)
    }
    fn set_bitrate(&mut self, _bps: u32) {}
    fn request_key(&mut self) {
        self.key = true;
        self.of.keys.fetch_add(1, Ordering::SeqCst);
    }
    fn hide(&mut self, on: bool) -> Result<(), String> {
        self.of.hidden.store(on, Ordering::SeqCst);
        Ok(())
    }
    fn taken_back(&self) -> bool {
        self.of.take_back.load(Ordering::SeqCst)
    }
}

impl Drop for FakeLive {
    fn drop(&mut self) {
        self.of.closed.fetch_add(1, Ordering::SeqCst);
    }
}

impl Shell {
    fn real(&self, path: &str) -> Result<PathBuf, String> {
        let rest = path.strip_prefix("Share").ok_or("outside")?;
        let rest = rest.trim_start_matches('/');
        if rest.split('/').any(|p| p == "..") {
            return Err("outside".into());
        }
        Ok(self.share.join(rest))
    }
}

impl Shell {
    fn note(&self, word: String) -> Result<(), String> {
        self.did.lock().unwrap().push(word);
        Ok(())
    }
}

impl Host for Shell {
    fn machine(&self) -> Option<Machine> {
        self.machine.lock().unwrap().clone()
    }
    fn landing(&self) -> Option<PathBuf> {
        self.landing.lock().unwrap().clone()
    }
    fn screen_locked(&self) -> Option<bool> {
        *self.locked.lock().unwrap()
    }
    fn lock_service(&self, message: &[u8]) -> Option<Vec<u8>> {
        self.lock_service.lock().unwrap().as_ref()?(message)
    }
    fn windows(&self) -> Result<OpenWindows, String> {
        self.looks.fetch_add(1, Ordering::SeqCst);
        self.open.lock().unwrap().clone().ok_or_else(|| NOT_HERE.into())
    }
    fn icon(&self, path: &str) -> Result<Vec<u8>, String> {
        Ok(path.as_bytes().to_vec())
    }
    fn bring_front(&self, window: u64) -> Result<(), String> {
        if window == 666 {
            return Err("Windows did not let that window come to the front.".into());
        }
        self.note(format!("front {window}"))
    }
    fn kodi(&self) -> Option<joyportal_engine::Kodi> {
        self.kodi.lock().unwrap().clone()
    }
    fn web_search(&self, site: &str, words: &str) -> Result<bool, String> {
        if site != "youtube" {
            return Err("That site cannot be searched from here.".into());
        }
        self.note(format!("search {words}"))?;
        Ok(words != "new")
    }
    fn store_id(&self, window: u64) -> Result<String, String> {
        Ok(if window == 7 { "Shop.App!Main".into() } else { String::new() })
    }
    fn installed(&self, apps: &[String]) -> Result<Vec<Option<joyportal_engine::Installed>>, String> {
        let all = self.installed.lock().unwrap().clone().ok_or(NOT_HERE)?;
        Ok(apps.iter().map(|a| all.iter().find(|(app, _)| app == a).map(|(_, i)| i.clone())).collect())
    }
    fn brushes(&self) -> Result<Vec<(String, String)>, String> {
        let now = self.brush.lock().unwrap().clone().ok_or("ZBrush is not open.")?;
        Ok(["Clay", "Move", now.as_str()].iter().map(|b| (format!("Set\\{b}.ZBP"), (*b).to_owned())).collect())
    }
    fn brush_picture(&self, id: &str) -> Result<Vec<u8>, String> {
        self.note(format!("picture {id}"))?;
        if id.contains("Move") { Err("none".into()) } else { Ok([b"\x89PNG", id.as_bytes()].concat()) }
    }
    fn brush_now(&self) -> Result<Option<String>, String> {
        Ok(self.brush.lock().unwrap().clone())
    }
    fn brush_pick(&self, id: &str) -> Result<Option<String>, String> {
        self.note(format!("brush {id}"))?;
        if id.contains("Move") { Err("In ZBrush, put a 3D tool in Edit mode first.".into()) } else { Ok(Some(id.to_owned())) }
    }
    fn start_program(&self, path: &str, store: &str) -> Result<(), String> {
        self.note(format!("start {path}{store}"))
    }
    fn mask_key(&self) -> Result<(), String> {
        self.note("mask".into())
    }
    fn chars(&self, text: &str) -> Result<(), String> {
        self.note(format!("chars {text}"))
    }
    fn lock_computer(&self) -> Result<(), String> {
        self.note("lock".into())
    }
    fn thumbnail(&self, path: &std::path::Path, side: u16) -> Result<Vec<u8>, String> {
        Ok(format!("{side} {}", path.file_name().unwrap().to_string_lossy()).into_bytes())
    }
    fn file_shell(&self) -> Option<Arc<dyn joyportal_engine::FileShell>> {
        let sheet = self.sheet.lock().unwrap().clone();
        self.bin.lock().unwrap().clone().map(|dir| Arc::new(Bin(dir, sheet)) as _)
    }
    fn folders(&self) -> Vec<(String, PathBuf)> {
        vec![("Share".into(), self.share.clone())]
    }
    fn input(&self, event: &Input) -> Result<(), String> {
        match event {
            Input::Key { usage, down } => self.note(format!("{usage:x} {}", if *down { "down" } else { "up" }))?,
            _ => {}
        }
        self.inputs
            .lock()
            .unwrap()
            .push((event.clone(), Instant::now()));
        Ok(())
    }
    fn screens(&self) -> Option<Arc<dyn ScreenSource>> {
        let fake = self.screens.lock().unwrap().clone()?;
        Some(Arc::new(Fakes(fake)))
    }
    fn pen(&self) -> Option<Box<dyn PenOut>> {
        let said = self.pen.lock().unwrap().clone()?;
        Some(Box::new(FakePen(said)))
    }
    fn folder_at(&self, x: i32, _: i32) -> Option<PathBuf> {
        self.folder.lock().unwrap().clone().filter(|_| x >= 1440)
    }
    fn feel(&self, at: (i32, i32), reach: (i32, i32)) -> Option<Grab> {
        assert_eq!(reach, (57, 21), "in this screen's pixels");
        let (what, to) = if at.0 < -1000 { (Hold::Left, (at.0 - 40, at.1)) } else { (Hold::None, at) };
        Some(Grab { what, at: to, full: false })
    }
    fn pointer_to(&self, x: i32, y: i32) -> Result<(), String> {
        self.pointed.lock().unwrap().push((x, y));
        *self.at.lock().unwrap() = Some((x, y));
        Ok(())
    }
    fn pointer_at(&self) -> Option<(i32, i32)> {
        *self.at.lock().unwrap()
    }
    fn field(&self) -> Result<(FieldKind, u64), String> {
        self.field.lock().unwrap().ok_or_else(|| NOT_HERE.into())
    }
    fn release_all(&self) -> Result<(), String> {
        Ok(())
    }
    /// Made sound: a rising count, 10 ms at a time.
    fn sound(&self) -> Result<Box<dyn joyportal_engine::Sound>, String> {
        struct Made(u8, std::time::Instant);
        impl joyportal_engine::Sound for Made {
            fn read(&mut self, out: &mut Vec<u8>) -> Result<(), String> {
                if self.1.elapsed() >= std::time::Duration::from_millis(10) {
                    self.1 = std::time::Instant::now();
                    for _ in 0..2 {
                        out.extend(std::iter::repeat_n(self.0, 960));
                        self.0 = self.0.wrapping_add(1);
                    }
                }
                Ok(())
            }
        }
        Ok(Box::new(Made(0, std::time::Instant::now())))
    }

    fn controllers(&self) -> Option<Vec<joyportal_engine::Controller>> {
        Some(self.pads.lock().unwrap().clone())
    }

    fn own_in_front(&self) -> bool {
        self.own_front.load(std::sync::atomic::Ordering::SeqCst)
    }

    fn programs(&self) -> Result<Vec<joyportal_engine::Program>, String> {
        Ok(vec![joyportal_engine::Program {
            id: "krita".into(),
            name: "Krita".into(),
            icon: vec![7; 90_000],
            front: true,
            ..Default::default()
        }])
    }

    fn media(&self, key: joyportal_engine::MediaAction) -> Result<(), String> {
        self.note(format!("{key:?}"))
    }
    fn now_playing(&self) -> Result<NowPlaying, String> {
        self.played_asks.fetch_add(1, Ordering::SeqCst);
        Ok(NowPlaying {
            title: "Song".into(),
            artist: "Band".into(),
            playing: self.playing.load(Ordering::SeqCst),
            volume: 40,
        })
    }
    fn media_position(&self) -> Option<(u32, u32)> {
        Some((5_000, 200_000))
    }
    fn set_clipboard_files(&self, paths: &[std::path::PathBuf]) -> Result<(), String> {
        self.files.lock().unwrap().push(paths.to_vec());
        Ok(())
    }
    fn set_clipboard_picture(&self, png: &[u8]) -> Result<(), String> {
        if self.like_a_phone.load(Ordering::SeqCst) {
            return Err(NOT_HERE.into());
        }
        self.pictures.lock().unwrap().push(png.to_vec());
        Ok(())
    }
    fn set_clipboard(&self, text: &str) -> Result<(), String> {
        self.clipboard.lock().unwrap().push(text.into());
        Ok(())
    }
    fn browse(&self, path: &str) -> Result<Vec<Item>, String> {
        let item = |name: &str, path: String, dir, size| Item {
            name: name.into(),
            path,
            dir,
            size,
            at_ms: 1,
        };
        if path.is_empty() {
            return Ok(vec![item("Share", "Share".into(), true, 0)]);
        }
        let dir = fs::read_dir(self.real(path)?).map_err(|e| e.to_string())?;
        Ok(dir
            .flatten()
            .map(|e| {
                let name = e.file_name().to_string_lossy().into_owned();
                let meta = e.metadata().unwrap();
                item(&name, format!("{path}/{name}"), meta.is_dir(), meta.len())
            })
            .collect())
    }
    fn file(&self, path: &str) -> Result<PathBuf, String> {
        self.real(path)
    }
}

/// A device: its folders and secrets outlive any one running engine.
pub struct Device {
    pub name: &'static str,
    pub dir: tempfile::TempDir,
    pub vault: Memory,
    pub shell: Arc<Shell>,
}

/// With `JOYPORTAL_SHOW_LOG`, a test that fails says what the folder service of each device wrote down.
impl Drop for Device {
    fn drop(&mut self) {
        if !std::thread::panicking() || std::env::var_os("JOYPORTAL_SHOW_LOG").is_none() {
            return;
        }
        let mut dirs = vec![self.data()];
        while let Some(d) = dirs.pop() {
            for f in fs::read_dir(d).into_iter().flatten().flatten() {
                if f.path().is_dir() {
                    dirs.push(f.path());
                } else if f.path().extension().is_some_and(|x| x == "log") {
                    let text = fs::read_to_string(f.path()).unwrap_or_default();
                    eprintln!("--- {} {}\n{text}", self.name, f.path().display());
                }
            }
        }
    }
}

impl Device {
    /// Where the app keeps its own. `JOYPORTAL_TEST_DATA`: elsewhere than the folders, as on a phone, whose shared storage
    /// has no locks for files.
    pub fn data(&self) -> PathBuf {
        match std::env::var_os("JOYPORTAL_TEST_DATA") {
            Some(d) => PathBuf::from(d).join(self.dir.path().file_name().unwrap()),
            None => self.dir.path().join("data"),
        }
    }

    pub fn new(name: &'static str) -> Device {
        let dir = tempfile::tempdir().unwrap();
        fs::create_dir_all(dir.path().join("share")).unwrap();
        let shell = Arc::new(Shell {
            share: dir.path().join("share"),
            ..Shell::default()
        });
        Device {
            name,
            dir,
            vault: Memory::default(),
            shell,
        }
    }

    pub fn inbox(&self) -> PathBuf {
        self.dir.path().join("in")
    }

    pub fn start(&self) -> Node {
        self.start_as(Kind::Computer, None)
    }

    /// As a phone or a computer, and perhaps speaking an older minor version.
    pub fn start_as(&self, kind: Kind, speaks: Option<u16>) -> Node {
        let events = Arc::new(Mutex::new(Vec::new()));
        let sink = events.clone();
        // A restart wants its old loopback port, which a call of the engine just stopped may hold for ten seconds more. Windows
        // would silently give it another one, and nothing on loopback could find it again.
        if let Some(port) = fs::read_to_string(self.data().join("local-port")).ok().and_then(|p| p.parse::<u16>().ok()) {
            let end = Instant::now() + Duration::from_secs(15);
            while std::net::UdpSocket::bind(("127.0.0.1", port)).is_err() && Instant::now() < end {
                std::thread::sleep(Duration::from_millis(50));
            }
        }
        let mut tries = 0;
        let engine = loop {
            let config = Config {
                data_dir: self.data(),
                receive_dir: self.inbox(),
                name: self.name.into(),
                kind,
                vault: Box::new(self.vault.clone()),
                relay: Relay::Off,
                host: Some(self.shell.clone()),
                folder_record: Some(self.dir.path().join("joyportal")),
            };
            let sink = sink.clone();
            let said: joyportal_engine::EventFn =
                Arc::new(move |e| sink.lock().unwrap().push(serde_json::from_str(&e).unwrap()));
            let started = match speaks {
                Some(minor) => Engine::start_local_speaking(config, said, minor),
                None => Engine::start_local(config, said),
            };
            match started {
                Ok(engine) => break engine,
                Err(why) if tries < 100 && why.to_string().contains("bind") => {
                    tries += 1;
                    // Another test took the port while this one was away: a new one, and it finds the others itself.
                    if tries == 30 {
                        let _ = fs::remove_file(self.data().join("local-port"));
                    }
                }
                Err(why) => panic!("{why}"),
            }
            std::thread::sleep(std::time::Duration::from_millis(100));
        };
        Node { engine, events }
    }
}

pub struct Node {
    pub engine: Engine,
    pub events: Arc<Mutex<Vec<Value>>>,
}

pub fn until<T>(what: &str, mut f: impl FnMut() -> Option<T>) -> T {
    let end = Instant::now() + LIMIT;
    loop {
        if let Some(v) = f() {
            return v;
        }
        assert!(Instant::now() < end, "timed out waiting for {what}");
        thread::sleep(Duration::from_millis(10));
    }
}

impl Node {
    pub fn ask(&self, cmd: &str, args: Value) -> Value {
        let request = json!({"cmd": cmd, "args": args}).to_string();
        serde_json::from_str(&self.engine.command(&request)).unwrap()
    }

    /// A command that must work; gives its data.
    pub fn ok(&self, cmd: &str, args: Value) -> Value {
        let reply = self.ask(cmd, args);
        assert_eq!(reply["ok"], true, "{cmd}: {reply}");
        reply["data"].clone()
    }

    pub fn refused(&self, cmd: &str, args: Value) {
        let reply = self.ask(cmd, args);
        assert_eq!(reply["ok"], false, "{cmd}: {reply}");
    }

    /// The data of the first event of this name that fits.
    pub fn event(&self, name: &str, want: impl Fn(&Value) -> bool) -> Value {
        until(name, || {
            let events = self.events.lock().unwrap();
            let found = events
                .iter()
                .find(|e| e["name"] == name && want(&e["data"]));
            found.map(|e| e["data"].clone())
        })
    }

    pub fn devices(&self) -> Vec<Value> {
        self.ok("devices", json!({})).as_array().unwrap().clone()
    }

    /// The only paired device's id, once it is online.
    pub fn other(&self) -> String {
        until("the other device", || {
            let list = self.devices();
            let found = list.iter().find(|d| d["state"] == "online");
            found.map(|d| d["id"].as_str().unwrap().to_owned())
        })
    }
}

/// Ask `b` to join `a` and wait until both show a number.
pub fn numbers(a: &Node, b: &Node) -> (Value, Value) {
    let open = a.ok("pair_open", json!({}));
    assert!(open["qr"].as_str().unwrap().contains("<svg"));
    b.ok("pair_join", json!({"ticket": open["ticket"]}));
    (
        a.event("pair_number", |_| true),
        b.event("pair_number", |_| true),
    )
}

pub fn pair(a: &Node, b: &Node) {
    let (x, y) = numbers(a, b);
    assert_eq!(x["number"], y["number"]);
    a.ok("pair_answer", json!({"yes": true}));
    b.ok("pair_answer", json!({"yes": true}));
    a.event("paired", |_| true);
    b.event("paired", |_| true);
    a.other();
    b.other();
}

/// Each marks the other as its own, and both wait until they were told.
pub fn mine(a: &Node, b: &Node) {
    let (at_b, at_a) = (a.other(), b.other());
    a.ok("set_mine", json!({"id": at_b, "mine": true}));
    b.ok("set_mine", json!({"id": at_a, "mine": true}));
    until("the rights", || {
        let may = |n: &Node, to: &str| n.ask("input", json!({"to": to, "ev": []}))["ok"] == true;
        (may(a, &at_b) && may(b, &at_a)).then_some(())
    });
}

pub fn write_random(path: &Path, size: usize) -> Vec<u8> {
    let mut x = 0x9E37_79B9_7F4A_7C15u64;
    let mut data = vec![0; size];
    for word in data.chunks_mut(8) {
        x ^= x << 13;
        x ^= x >> 7;
        x ^= x << 17;
        word.copy_from_slice(&x.to_le_bytes()[..word.len()]);
    }
    fs::write(path, &data).unwrap();
    data
}

/// A pen that writes down what it is told.
pub struct FakePen(pub Arc<Mutex<Vec<String>>>);

impl FakePen {
    fn say(&self, word: String) {
        self.0.lock().unwrap().push(word);
    }
}

impl PenOut for FakePen {
    fn begin(&self, _: u32, _: u8) -> Result<(), String> {
        Ok(())
    }
    fn points(&self, stream: u32, first: u64, points: &[PenPoint]) -> Result<(), String> {
        for (i, p) in points.iter().enumerate() {
            self.say(format!(
                "{stream}.{} {} {} {} {} {} {}",
                first + i as u64,
                p.at_us,
                p.x >> 16,
                p.pressure,
                p.tilt_x,
                p.twist,
                p.flags
            ));
        }
        Ok(())
    }
    fn end(&self, stream: u32) {
        self.say(format!("end {stream}"));
    }
    fn release_all(&self) {
        self.say("release".into());
    }
    fn alive(&self) {}
}

impl Drop for FakePen {
    fn drop(&mut self) {
        self.say("dropped".into());
    }
}
