//! What this computer lets paired devices do, built on `win-host`.
//!
//! In a dry run (`JOYPORTAL_DRY=1`, for tests) nothing real is touched: no pointer,
//! keys, volume or clipboard. What would have happened is written to `effects.log`.

use crate::smooth::Pointer;
use joyportal_engine::{Button, FieldKind, Grab, Hold, Host, Input, Installed, Item, MediaAction, NowPlaying, OpenWindow, OpenWindows};
use serde_json::{json, Value};
use std::io::Write;
use std::path::{Component, Path, PathBuf};
use std::sync::{Arc, Mutex, MutexGuard, OnceLock};
use win_host::browse::{Browser, Entry, Format};

/// Files still arriving live here; nobody else should see them.
const PART: &str = ".portal-part";

fn lock<T>(m: &Mutex<T>) -> MutexGuard<'_, T> {
    m.lock().unwrap_or_else(|e| e.into_inner())
}

fn said(e: win_host::Error) -> String {
    e.to_string()
}

fn note(log: &Path, what: &str) {
    if let Ok(mut f) = std::fs::OpenOptions::new()
        .create(true)
        .append(true)
        .open(log)
    {
        let _ = writeln!(f, "{what}");
    }
}

/// The drives and the system's folders, as they were at the last look. A share of a computer that is off can take many
/// seconds to answer, so nobody waits for a look longer than a moment.
#[derive(Default)]
struct Drives {
    now: Mutex<(joyportal_engine::Around, Option<std::time::Instant>)>,
    looking: std::sync::atomic::AtomicBool,
}

impl Drives {
    /// How long a look is good for.
    const FRESH: std::time::Duration = std::time::Duration::from_secs(5);
    /// How long the first one is waited for.
    const FIRST: std::time::Duration = std::time::Duration::from_millis(400);

    fn around(self: &Arc<Self>) -> joyportal_engine::Around {
        use std::sync::atomic::Ordering::SeqCst;
        let (known, at) = lock(&self.now).clone();
        if at.is_some_and(|at| at.elapsed() < Self::FRESH) {
            return known;
        }
        let (done, wait) = std::sync::mpsc::channel();
        if !self.looking.swap(true, SeqCst) {
            let me = self.clone();
            std::thread::spawn(move || {
                let drives = win_host::drives::drives();
                let around = joyportal_engine::Around {
                    shut: win_host::drives::shut(&drives),
                    fixed: win_host::drives::fixed(),
                    drives: drives
                        .into_iter()
                        .map(|(name, path)| joyportal_engine::Place { id: String::new(), name, path })
                        .collect(),
                };
                *lock(&me.now) = (around, Some(std::time::Instant::now()));
                me.looking.store(false, SeqCst);
                let _ = done.send(());
            });
        }
        if at.is_none() {
            let _ = wait.recv_timeout(Self::FIRST);
        }
        lock(&self.now).0.clone()
    }
}

pub struct WinHost {
    /// Where received files land. Always shared.
    receive: Mutex<PathBuf>,
    /// Folders the owner added.
    added: Mutex<Vec<PathBuf>>,
    file: PathBuf,
    input: Arc<Mutex<win_host::input::Input>>,
    pointer: OnceLock<Pointer>,
    dry: Option<PathBuf>,
    /// The drives, looked at now and then on a thread of their own.
    drives: Arc<Drives>,
    /// Where shared folders go that this computer takes by itself. Not said: none does.
    landing: OnceLock<PathBuf>,
    /// Dry run only: stands in for the clipboard watcher, to show nothing echoes.
    pub echo: OnceLock<std::sync::mpsc::Sender<win_host::clipboard::Content>>,
}

impl WinHost {
    pub fn new(data: &Path, receive: PathBuf, dry: bool) -> Self {
        let file = data.join("shared.json");
        let added = std::fs::read(&file)
            .ok()
            .and_then(|b| serde_json::from_slice::<Vec<String>>(&b).ok())
            .unwrap_or_default()
            .into_iter()
            .map(PathBuf::from)
            .collect();
        Self {
            receive: Mutex::new(receive),
            added: Mutex::new(added),
            file,
            input: Arc::default(),
            pointer: OnceLock::new(),
            dry: dry.then(|| data.join("effects.log")),
            drives: Arc::default(),
            landing: OnceLock::new(),
            echo: OnceLock::new(),
        }
    }

    /// Said once, at the start.
    pub fn lands_in(&self, path: PathBuf) {
        let _ = self.landing.set(path);
    }

    fn would(&self, what: &str) -> bool {
        let Some(log) = &self.dry else { return false };
        note(log, what);
        true
    }

    /// The keyboard, once the pointer is where it must be by now.
    fn keys(&self) -> MutexGuard<'_, win_host::input::Input> {
        if let Some(pointer) = self.pointer.get() {
            pointer.flush();
        }
        lock(&self.input)
    }

    pub fn set_receive(&self, path: PathBuf) {
        *lock(&self.receive) = path;
    }

    pub fn receive(&self) -> PathBuf {
        lock(&self.receive).clone()
    }

    /// The owner's list, for the settings page. The receive folder comes first.
    pub fn shared(&self) -> Value {
        let receive = self.receive();
        let mut list = vec![json!({"path": receive.to_string_lossy(), "fixed": true})];
        list.extend(
            lock(&self.added)
                .iter()
                .map(|p| json!({"path": p.to_string_lossy(), "fixed": false})),
        );
        Value::Array(list)
    }

    fn save(&self, added: &[PathBuf]) -> Result<(), String> {
        let text: Vec<String> = added
            .iter()
            .map(|p| p.to_string_lossy().into_owned())
            .collect();
        std::fs::write(&self.file, json!(text).to_string())
            .map_err(|e| format!("The choice could not be saved: {e}"))
    }

    pub fn share(&self, path: PathBuf) -> Result<(), String> {
        if !path.is_absolute() || !path.is_dir() {
            return Err("That folder cannot be found.".into());
        }
        let mut added = lock(&self.added);
        if path != self.receive() && !added.contains(&path) {
            added.push(path);
            self.save(&added)?;
        }
        Ok(())
    }

    pub fn unshare(&self, path: &str) -> Result<(), String> {
        let mut added = lock(&self.added);
        added.retain(|p| p.to_string_lossy() != path);
        self.save(&added)
    }

    /// The allowed folders that exist, each under a name of its own.
    fn roots(&self) -> Vec<(String, PathBuf)> {
        let mut all = vec![self.receive()];
        all.extend(lock(&self.added).iter().cloned());
        let mut named: Vec<(String, PathBuf)> = Vec::new();
        for path in all.into_iter().filter(|p| p.is_dir()) {
            // A whole drive has no name of its own: "D:\" is shown as "D".
            let base = path.file_name().map_or_else(
                || {
                    path.to_string_lossy()
                        .trim_end_matches(['\\', ':'])
                        .to_string()
                },
                |n| n.to_string_lossy().into_owned(),
            );
            let mut name = base.clone();
            let mut n = 2;
            while named.iter().any(|(o, _)| o.eq_ignore_ascii_case(&name)) {
                name = format!("{base} ({n})");
                n += 1;
            }
            named.push((name, path));
        }
        named
    }

    /// The browser and the full path behind `Name/a/b`.
    fn place(&self, path: &str) -> Result<(Browser, PathBuf), String> {
        let (top, rest) = path.split_once('/').unwrap_or((path, ""));
        let (_, root) = self
            .roots()
            .into_iter()
            .find(|(name, _)| name == top)
            .ok_or("that folder is not shared")?;
        let rest = Path::new(rest);
        if !rest.components().all(|c| matches!(c, Component::Normal(_)))
            || rest.components().any(|c| c.as_os_str() == PART)
        {
            return Err("that folder is not shared".into());
        }
        let browser = Browser::new(&[&root]).map_err(said)?;
        let full = root.join(rest);
        Ok((browser, full))
    }
}

fn item(path: String, e: Entry) -> Item {
    Item {
        name: e.name,
        path,
        dir: e.dir,
        size: e.size,
        at_ms: u64::try_from(e.modified).unwrap_or(0),
    }
}

/// Windows' own bin and shortcuts, for the file pages.
struct Bin {
    /// A dry run writes down what it would open.
    dry: Option<PathBuf>,
}

impl joyportal_engine::FileShell for Bin {
    fn bin(&self, path: &Path) -> std::io::Result<Option<String>> {
        // Where it lies could not be told: he brings it back himself.
        win_host::files::bin(path).map(|at| at.to_str().filter(|at| !at.is_empty()).map(str::to_owned))
    }

    fn unbin(&self, token: &str, was: &Path) -> std::io::Result<()> {
        win_host::files::unbin(Path::new(token), was)
    }

    fn shortcut(&self, target: &Path, dir: &Path) -> std::io::Result<PathBuf> {
        win_host::files::shortcut(target, dir)
    }

    fn opens(&self) -> bool {
        true
    }

    fn open(&self, path: &Path) -> std::io::Result<()> {
        if let Some(log) = &self.dry {
            note(log, "open");
            return Ok(());
        }
        win_host::files::open(path)
    }

    fn runs(&self, path: &Path) -> bool {
        win_host::files::runs(path)
    }
}

/// Windows' own number for this installation. It outlives Joy Portal; only a hash of it is ever told. Reads only.
fn machine_guid() -> Option<String> {
    use winreg::enums::{HKEY_LOCAL_MACHINE, KEY_READ, KEY_WOW64_64KEY};
    let key = winreg::RegKey::predef(HKEY_LOCAL_MACHINE)
        .open_subkey_with_flags(r"SOFTWARE\Microsoft\Cryptography", KEY_READ | KEY_WOW64_64KEY)
        .ok()?;
    key.get_value("MachineGuid").ok()
}

impl Host for WinHost {
    fn input(&self, event: &Input) -> Result<(), String> {
        // Never the text or the key: only that something came.
        // A test that asks for it (`JOYPORTAL_DRY_DETAIL=1`, dry run only) may see made-up input in full.
        let detail = self.dry.is_some() && std::env::var_os("JOYPORTAL_DRY_DETAIL").is_some();
        let seen = match event {
            Input::Text(text) if detail => format!("text {text:?}"),
            Input::Move { dx, dy } if detail => format!("move {dx} {dy}"),
            Input::Button { down, .. } if detail => format!("button down={down}"),
            Input::Scroll { dx, dy } if detail => format!("scroll {dx} {dy}"),
            Input::Key { usage, down } if detail => format!("key {usage} down={down}"),
            _ => "input".to_owned(),
        };
        if self.would(&seen) {
            return Ok(());
        }
        let pointer = self.pointer.get_or_init(|| {
            let input = self.input.clone();
            Pointer::new(move |x, y| {
                let _ = lock(&input).move_by(x, y);
            })
        });
        if let Input::Move { dx, dy } = event {
            pointer.moved(*dx, *dy);
            return Ok(());
        }
        // Everything else happens where the pointer must be by now.
        pointer.flush();
        let mut input = lock(&self.input);
        match event {
            Input::Move { .. } => Ok(()),
            Input::Button { button, down } => {
                use win_host::input::Button as B;
                let b = match button {
                    Button::Left => B::Left,
                    Button::Right => B::Right,
                    Button::Middle => B::Middle,
                    Button::Back => B::Back,
                    Button::Forward => B::Forward,
                };
                input.button(b, *down)
            }
            Input::Scroll { dx, dy } => input.scroll(*dx, *dy),
            Input::Key { usage, down } => match joyportal_engine::key_name(*usage) {
                Some(name) => input.key(&name, *down),
                None => return Err("that key is not known here".into()),
            },
            Input::Text(text) => input.type_text(text),
        }
        .map_err(said)
    }

    fn windows(&self) -> Result<OpenWindows, String> {
        let window = |w: win_host::taskbar::Window| OpenWindow {
            id: w.id,
            app: w.app,
            name: w.name,
            path: w.path,
            class: w.class,
            title: w.title,
            started: w.started,
            claude: w.claude,
        };
        let now = win_host::taskbar::list();
        Ok(OpenWindows { front: now.front.map(window), open: now.open.into_iter().map(window).collect() })
    }

    fn icon(&self, path: &str) -> Result<Vec<u8>, String> {
        Ok(win_host::taskbar::icon(path))
    }

    fn bring_front(&self, window: u64) -> Result<(), String> {
        if self.would("bring_front") {
            return Ok(());
        }
        let mut input = self.keys();
        let nudge = |strong| {
            let _ = input.nudge(strong);
        };
        win_host::taskbar::bring_front(window, nudge).map_err(said)
    }

    fn store_id(&self, window: u64) -> Result<String, String> {
        win_host::taskbar::store_id(window).map_err(said)
    }

    fn installed(&self, apps: &[String]) -> Result<Vec<Option<Installed>>, String> {
        let found = win_host::installed::find(apps).into_iter();
        Ok(found.map(|f| f.map(|f| Installed { name: f.name, path: f.path, store: f.store })).collect())
    }

    fn brushes(&self) -> Result<Vec<(String, String)>, String> {
        Ok(win_host::zbrush::list().map_err(said)?.into_iter().map(|b| (b.id, b.name)).collect())
    }

    fn brush_picture(&self, id: &str) -> Result<Vec<u8>, String> {
        win_host::zbrush::picture(id).map_err(said)
    }

    fn brush_now(&self) -> Result<Option<String>, String> {
        if self.would("brush_now") {
            return Ok(None);
        }
        win_host::zbrush::now().map_err(said)
    }

    fn brush_pick(&self, id: &str) -> Result<Option<String>, String> {
        if self.would("brush_pick") {
            return Ok(Some(id.to_owned()));
        }
        win_host::zbrush::pick(id).map_err(said)
    }

    fn web_search(&self, site: &str, words: &str) -> Result<bool, String> {
        // Only that something came, never what.
        if self.would("web_search") {
            return Ok(true);
        }
        win_host::websearch::search(site, words, &mut self.keys()).map_err(said)
    }

    fn kodi(&self) -> Option<joyportal_engine::Kodi> {
        if self.would("kodi") {
            return None;
        }
        Some(joyportal_engine::Kodi { port: joyportal_engine::KODI_PORT, pictures: win_host::kodi::pictures() })
    }

    fn start_program(&self, path: &str, store: &str) -> Result<(), String> {
        if self.would("start_program") {
            return Ok(());
        }
        win_host::taskbar::start(path, store).map_err(said)
    }

    fn mask_key(&self) -> Result<(), String> {
        if self.would("mask_key") {
            return Ok(());
        }
        self.keys().mask().map_err(said)
    }

    fn chars(&self, text: &str) -> Result<(), String> {
        // Only that something came, never what.
        if self.would("chars") {
            return Ok(());
        }
        self.keys().chars(text).map_err(said)
    }

    fn lock_service(&self, message: &[u8]) -> Option<Vec<u8>> {
        // A dry run reaches nothing of this computer. Where no service is put in, the pipe is not there: nothing.
        if self.dry.is_some() {
            return None;
        }
        static PIPE: Mutex<joyportal_lockscreen::pipe::Client> = Mutex::new(joyportal_lockscreen::pipe::Client::new());
        PIPE.lock().ok()?.ask(joyportal_lockscreen::service::PIPE, message)
    }

    fn screen_locked(&self) -> Option<bool> {
        if self.dry.is_some() {
            return None;
        }
        joyportal_lockscreen::win::session_locked(joyportal_lockscreen::win::own_session()?)
    }

    fn lock_computer(&self) -> Result<(), String> {
        if self.would("lock_computer") {
            return Ok(());
        }
        win_host::taskbar::lock().map_err(said)
    }

    fn release_all(&self) -> Result<(), String> {
        if self.would("release_all") {
            return Ok(());
        }
        if let Some(pointer) = self.pointer.get() {
            pointer.flush();
        }
        lock(&self.input).release_all().map_err(said)
    }

    fn screens(&self) -> Option<std::sync::Arc<dyn joyportal_screen::ScreenSource>> {
        let real = joyportal_engine::windows_screens();
        let Some(file) = self.dry.clone() else {
            return Some(real);
        };
        let log: crate::screens::Log = std::sync::Arc::new(move |what: &str| note(&file, what));
        Some(std::sync::Arc::new(crate::screens::DryScreens { real, log }))
    }

    fn landing(&self) -> Option<PathBuf> {
        self.landing.get().cloned()
    }

    fn folder_at(&self, x: i32, y: i32) -> Option<PathBuf> {
        // A dry run never puts a file into one of this computer's own folders.
        if self.dry.is_some() {
            return None;
        }
        win_host::dropzone::folder_at(x, y).ok().flatten()
    }

    fn feel(&self, at: (i32, i32), reach: (i32, i32)) -> Option<Grab> {
        if self.dry.is_some() {
            return None;
        }
        let found = win_host::grab::at(at, reach);
        let what = match found.what {
            win_host::grab::Hold::None => Hold::None,
            win_host::grab::Hold::Move => Hold::Move,
            win_host::grab::Hold::Size(-1, -1) => Hold::TopLeft,
            win_host::grab::Hold::Size(1, -1) => Hold::TopRight,
            win_host::grab::Hold::Size(-1, 1) => Hold::BottomLeft,
            win_host::grab::Hold::Size(1, 1) => Hold::BottomRight,
            win_host::grab::Hold::Size(-1, _) => Hold::Left,
            win_host::grab::Hold::Size(1, _) => Hold::Right,
            win_host::grab::Hold::Size(_, -1) => Hold::Top,
            win_host::grab::Hold::Size(..) => Hold::Bottom,
        };
        Some(Grab { what, at: found.at, full: found.full })
    }

    fn media_position(&self) -> Option<(u32, u32)> {
        if self.dry.is_some() {
            return None;
        }
        win_host::media::position().ok().flatten()
    }

    fn pen(&self) -> Option<Box<dyn joyportal_engine::PenOut>> {
        // A dry run has no pen: the other side is told so, and nothing is drawn.
        if self.dry.is_some() {
            return None;
        }
        joyportal_engine::windows_pen()
    }

    /// A dry run moves no pointer, so it takes no visitor.
    fn pointer_at(&self) -> Option<(i32, i32)> {
        let mut at = windows_sys::Win32::Foundation::POINT { x: 0, y: 0 };
        // SAFETY: only reads where the pointer is.
        let known = self.dry.is_none()
            && unsafe { windows_sys::Win32::UI::WindowsAndMessaging::GetCursorPos(&mut at) } != 0;
        known.then_some((at.x, at.y))
    }

    fn pointer_to(&self, x: i32, y: i32) -> Result<(), String> {
        let detail = self.dry.is_some() && std::env::var_os("JOYPORTAL_DRY_DETAIL").is_some();
        let seen = if detail {
            format!("pointer_to {x} {y}")
        } else {
            "pointer_to".to_owned()
        };
        // Anything still gliding goes first, so the pointer ends exactly here.
        if let Some(pointer) = self.pointer.get() {
            pointer.flush();
        }
        if self.would(&seen) {
            return Ok(());
        }
        lock(&self.input).move_to(x, y).map_err(said)
    }

    /// This Windows and this data folder: another copy with a folder of its own is another device.
    fn machine(&self) -> Option<joyportal_engine::Machine> {
        let folder = std::path::absolute(self.file.parent()?).ok()?;
        Some(joyportal_engine::Machine {
            id: machine_guid()?,
            install: folder.to_string_lossy().into_owned(),
        })
    }

    fn field(&self) -> Result<(FieldKind, u64), String> {
        // A dry run watches nothing of the real keyboard.
        if self.dry.is_some() {
            return Err("not on this device".into());
        }
        let (kind, seq) = crate::presence::field();
        let kind = match kind {
            1 => FieldKind::Text,
            2 => FieldKind::Password,
            _ => FieldKind::None,
        };
        Ok((kind, seq))
    }

    fn media(&self, action: MediaAction) -> Result<(), String> {
        if self.would("media") {
            return Ok(());
        }
        use win_host::{audio, media};
        let step = |by: f32| audio::get().and_then(|v| audio::set_level(v.level + by));
        let key = |name: &str| {
            let mut input = lock(&self.input);
            input.key(name, true)?;
            input.key(name, false)
        };
        match action {
            MediaAction::Play => match media::play_pause() {
                Ok(true) => Ok(()),
                _ => key("playpause"),
            },
            MediaAction::Next => match media::next() {
                Ok(true) => Ok(()),
                _ => key("nexttrack"),
            },
            MediaAction::Previous => match media::previous() {
                Ok(true) => Ok(()),
                _ => key("prevtrack"),
            },
            MediaAction::Stop => key("stop"),
            MediaAction::Louder => step(0.05),
            MediaAction::Quieter => step(-0.05),
            MediaAction::Mute => audio::get().and_then(|v| audio::set_muted(!v.muted)),
        }
        .map_err(said)
    }

    fn speaker(&self) -> Option<Box<dyn joyportal_engine::Speaker>> {
        struct Speakers;
        impl joyportal_engine::Speaker for Speakers {
            fn get(&self) -> Option<(f32, bool)> {
                win_host::audio::get().ok().map(|v| (v.level, v.muted))
            }
            fn set_muted(&self, muted: bool) -> bool {
                win_host::audio::set_muted(muted).is_ok()
            }
        }
        Some(Box::new(Speakers))
    }

    fn sound(&self) -> Result<Box<dyn joyportal_engine::Sound>, String> {
        struct Heard(win_host::loopback::Loopback);
        impl joyportal_engine::Sound for Heard {
            fn read(&mut self, out: &mut Vec<u8>) -> Result<(), String> {
                self.0.read(out).map_err(|e| e.to_string())
            }
        }
        let heard = win_host::loopback::Loopback::start().map_err(|e| e.to_string())?;
        Ok(Box::new(Heard(heard)))
    }

    fn own_in_front(&self) -> bool {
        win_host::gamepad::own_in_front()
    }

    fn controllers(&self) -> Option<Vec<joyportal_engine::Controller>> {
        // An empty place is slow to ask: once a second is enough to find a new one.
        static LOOKED: Mutex<(u8, Option<std::time::Instant>)> = Mutex::new((0, None));
        let mut looked = LOOKED.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
        let all = looked.1.is_none_or(|t| t.elapsed() >= std::time::Duration::from_secs(1));
        if all {
            looked.1 = Some(std::time::Instant::now());
        }
        let mut found = Vec::new();
        for slot in 0..4 {
            if !all && looked.0 & (1 << slot) == 0 {
                continue;
            }
            let Some(pad) = win_host::gamepad::read(slot) else {
                looked.0 &= !(1 << slot);
                continue;
            };
            looked.0 |= 1 << slot;
            found.push(joyportal_engine::Controller {
                key: format!("xinput:{}:{}", pad.kind, pad.slot),
                name: format!("Controller {}", pad.slot + 1),
                buttons: pad.buttons,
                axes: pad.axes,
            });
        }
        Some(found)
    }

    fn programs(&self) -> Result<Vec<joyportal_engine::Program>, String> {
        let list = win_host::programs::list();
        Ok(list
            .into_iter()
            .map(|p| joyportal_engine::Program {
                id: p.id,
                name: p.name,
                version: p.version,
                icon: p.icon,
                front: p.front,
                site: p.site,
            })
            .collect())
    }

    fn now_playing(&self) -> Result<NowPlaying, String> {
        if self.dry.is_some() {
            return Ok(NowPlaying::default());
        }
        let volume = win_host::audio::get().map_err(said)?;
        let now = win_host::media::now_playing().ok().flatten();
        let level = (volume.level * 100.0).round() as u8;
        let mut out = NowPlaying {
            volume: if volume.muted { 0 } else { level },
            ..NowPlaying::default()
        };
        if let Some(n) = now {
            (out.title, out.artist, out.playing) = (n.title, n.artist, n.playing);
        }
        Ok(out)
    }

    fn volume(&self, level: u8) -> Result<(), String> {
        if self.would("volume") {
            return Ok(());
        }
        win_host::audio::set_level(f32::from(level) / 100.0).map_err(said)
    }

    fn set_clipboard(&self, text: &str) -> Result<(), String> {
        if self.would("set_clipboard") {
            if let Some(echo) = self.echo.get() {
                let _ = echo.send(win_host::clipboard::Content::Text(text.to_owned()));
            }
            return Ok(());
        }
        win_host::clipboard::write_text(text).map_err(said)
    }

    fn set_clipboard_files(&self, paths: &[PathBuf]) -> Result<(), String> {
        if self.would("set_clipboard_files") {
            return Ok(());
        }
        win_host::clipboard::write_files(paths).map_err(said)
    }

    fn set_clipboard_picture(&self, png: &[u8]) -> Result<(), String> {
        if self.would("set_clipboard_picture") {
            if let Some(echo) = self.echo.get() {
                let _ = echo.send(win_host::clipboard::Content::Image(png.to_vec()));
            }
            return Ok(());
        }
        win_host::clipboard::write_image(png).map_err(said)
    }

    fn folders(&self) -> Vec<(String, PathBuf)> {
        self.roots()
    }

    // A dry run has only its own folders: a test must never meet his real ones.
    fn around(&self) -> joyportal_engine::Around {
        if self.dry.is_some() {
            return joyportal_engine::Around::default();
        }
        self.drives.around()
    }

    // A dry run changes no files, unless a test asks for it (`JOYPORTAL_DRY_FILES=1`) and has a data folder of its own.
    fn file_shell(&self) -> Option<Arc<dyn joyportal_engine::FileShell>> {
        let asked = |n: &str| std::env::var_os(n).is_some_and(|v| !v.is_empty());
        (self.dry.is_none() || (asked("JOYPORTAL_DRY_FILES") && asked("JOYPORTAL_DATA")))
            .then(|| Arc::new(Bin { dry: self.dry.clone() }) as _)
    }

    fn browse(&self, path: &str) -> Result<Vec<Item>, String> {
        if path.is_empty() {
            return Ok(self
                .roots()
                .into_iter()
                .map(|(name, _)| Item {
                    path: name.clone(),
                    name,
                    dir: true,
                    size: 0,
                    at_ms: 0,
                })
                .collect());
        }
        let (browser, full) = self.place(path)?;
        Ok(browser
            .list(full)
            .map_err(said)?
            .into_iter()
            .filter(|e| e.name != PART)
            .map(|e| item(format!("{path}/{}", e.name), e))
            .collect())
    }

    fn just_now(&self) -> Result<Vec<Item>, String> {
        let roots = self.roots();
        let folders: Vec<&PathBuf> = roots.iter().map(|(_, p)| p).collect();
        let browser = Browser::new(&folders).map_err(said)?;
        let real: Vec<PathBuf> = browser.roots().map(Path::to_path_buf).collect();
        Ok(browser
            .just_now(64)
            .into_iter()
            .filter_map(|e| {
                let (i, rest) = real
                    .iter()
                    .enumerate()
                    .find_map(|(i, r)| Some((i, e.path.strip_prefix(r).ok()?.to_path_buf())))?;
                if rest.components().any(|c| c.as_os_str() == PART) {
                    return None;
                }
                let rest = rest.to_string_lossy().replace('\\', "/");
                Some(item(format!("{}/{rest}", roots[i].0), e))
            })
            .collect())
    }

    fn file(&self, path: &str) -> Result<PathBuf, String> {
        let (browser, full) = self.place(path)?;
        browser.resolve(full).map_err(said)
    }

    fn thumbnail(&self, path: &Path, side: u16) -> Result<Vec<u8>, String> {
        let folder = path.parent().ok_or("no picture for that")?;
        Browser::new(&[folder])
            .map_err(said)?
            .preview(path, u32::from(side), Format::Jpeg)
            .map_err(said)?
            .ok_or_else(|| "no picture for that".into())
    }

    fn preview(&self, path: &str, side: u16) -> Result<Vec<u8>, String> {
        let (browser, full) = self.place(path)?;
        browser
            .preview(full, u32::from(side), Format::Jpeg)
            .map_err(said)?
            .ok_or_else(|| "no picture for that".into())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn this_windows_has_a_number_and_each_data_folder_is_another_device() {
        let top = std::env::temp_dir().join(format!("portal-machine-{}", std::process::id()));
        let of = |name: &str| WinHost::new(&top.join(name), top.clone(), true).machine().unwrap();
        let (a, again, b) = (of("a"), of("a"), of("b"));
        assert!(a.id.len() >= 32);
        assert!(a.id == again.id && a.install == again.install);
        assert!(a.id == b.id && a.install != b.install);
    }

    #[test]
    fn only_allowed_folders_and_a_dry_run_touches_nothing() {
        let top = std::env::temp_dir().join(format!("portal-host-{}", std::process::id()));
        let receive = top.join("received");
        std::fs::create_dir_all(receive.join(PART)).unwrap();
        std::fs::create_dir_all(top.join("secret")).unwrap();
        std::fs::write(receive.join("a.txt"), "a").unwrap();
        std::fs::write(receive.join(PART).join("half"), "h").unwrap();
        let host = WinHost::new(&top, receive.clone(), true);
        let roots = host.browse("").unwrap();
        assert_eq!(roots.len(), 1);
        let inside: Vec<_> = host
            .browse("received")
            .unwrap()
            .into_iter()
            .map(|i| i.path)
            .collect();
        assert_eq!(inside, ["received/a.txt"]);
        let new: Vec<_> = host
            .just_now()
            .unwrap()
            .into_iter()
            .map(|i| i.path)
            .collect();
        assert_eq!(new, ["received/a.txt"]);
        for bad in [
            "secret",
            "received/../secret",
            "received/.portal-part/half",
            "received/C:/x",
        ] {
            assert!(host.file(bad).is_err(), "{bad}");
        }
        host.share(top.join("secret")).unwrap();
        assert_eq!(host.browse("").unwrap().len(), 2);
        host.unshare(&top.join("secret").to_string_lossy()).unwrap();
        assert!(host.browse("secret").is_err());
        host.set_clipboard("x").unwrap();
        host.volume(1).unwrap();
        // The key bar: only written down, and never what was typed.
        host.mask_key().unwrap();
        host.chars("a secret").unwrap();
        host.bring_front(1).unwrap();
        host.start_program("C:\\x.exe", "").unwrap();
        host.lock_computer().unwrap();
        let log = std::fs::read_to_string(top.join("effects.log")).unwrap();
        assert!(log.contains("chars\nbring_front\nstart_program\nlock_computer") && !log.contains("secret"));
        let _ = std::fs::remove_dir_all(top);
    }
}
