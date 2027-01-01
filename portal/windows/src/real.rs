//! The real engine, and what the window does around it: the clipboard watcher,
//! the program in front, going to sleep, and the folders the owner shares.

use crate::engine::{Engine, EventFn};
use crate::host::WinHost;
use joyportal_engine::{Config, Kind, Relay};
use joyportal_trust::WindowsVault;
use serde_json::{json, Value};
use win_host::clipboard::Content;
use std::path::PathBuf;
use std::sync::{Arc, Mutex, RwLock, Weak};

/// How to start: the usual places, or a test's own.
pub struct Setup {
    /// Everything this copy keeps. Another folder is another device, with its own key.
    pub data: PathBuf,
    pub receive: PathBuf,
    pub name: String,
    pub relay: Relay,
    /// Where shared folders of his other devices go: `Joy Portal` in his own folder. Not among his documents, which
    /// another program often keeps in a cloud.
    pub landing: PathBuf,
    /// This computer only, nothing announced. For tests.
    pub loopback: bool,
    /// Touch no pointer, keys, volume or clipboard. For tests.
    pub dry: bool,
}

impl Setup {
    /// From the environment. With nothing set: the owner's real folders.
    pub fn from_env() -> Self {
        let var = |n: &str| std::env::var(n).ok().filter(|v| !v.is_empty());
        let flag = |n: &str| var(n).is_some_and(|v| v != "0");
        let test = var("JOYPORTAL_DATA").map(PathBuf::from);
        let home = PathBuf::from(var("USERPROFILE").unwrap_or_default());
        let data = test.clone().unwrap_or_else(|| {
            PathBuf::from(var("LOCALAPPDATA").unwrap_or_default()).join("JoyPortal")
        });
        Self {
            receive: match &test {
                Some(t) => t.join("received"),
                None => home.join("Downloads").join("Joy Portal"),
            },
            landing: test.as_ref().unwrap_or(&home).join("Joy Portal"),
            data,
            name: var("JOYPORTAL_NAME")
                .or_else(|| var("COMPUTERNAME"))
                .unwrap_or_else(|| "My computer".into()),
            relay: match var("JOYPORTAL_RELAY").as_deref() {
                Some("off") => Relay::Off,
                Some(url) => Relay::Custom(url.to_owned()),
                None => Relay::Default,
            },
            loopback: flag("JOYPORTAL_LOOPBACK"),
            dry: flag("JOYPORTAL_DRY"),
        }
    }
}

/// Tell the engine what was copied. A picture goes as a file, deleted as soon as the engine has read it.
fn copy(data: &std::path::Path, content: Content, tell: impl FnOnce(Value)) {
    match content {
        Content::Text(text) => tell(json!({"text": text, "private": false})),
        Content::Image(png) => {
            let file = data.join("copied.png");
            if std::fs::write(&file, png).is_ok() {
                tell(json!({"picture": file.to_string_lossy(), "private": false}));
                let _ = std::fs::remove_file(&file);
            }
        }
        Content::Files(files) => {
            let files: Vec<_> = files.iter().map(|f| f.to_string_lossy()).collect();
            tell(json!({"files": files, "private": false}));
        }
    }
}

pub struct Real {
    /// Empty once the app is closing.
    engine: RwLock<Option<joyportal_engine::Engine>>,
    host: Arc<WinHost>,
    data: PathBuf,
    /// Errors said before the page was there to show them.
    early: Arc<Mutex<Option<Vec<String>>>>,
    clipboard: Mutex<Option<win_host::clipboard::Watcher>>,
    front: Mutex<Option<win_host::focus::Watcher>>,
}

impl Real {
    pub fn start(setup: Setup, events: EventFn) -> Result<Arc<Self>, String> {
        std::fs::create_dir_all(&setup.data)
            .map_err(|e| format!("Joy Portal cannot use its folder: {e}"))?;
        // Only a default: the engine remembers the owner's own choice.
        let _ = std::fs::create_dir_all(&setup.receive);
        let host = Arc::new(WinHost::new(&setup.data, setup.receive.clone(), setup.dry));
        if setup.landing.is_absolute() {
            host.lands_in(setup.landing);
        }
        let early = Arc::new(Mutex::new(Some(Vec::new())));
        let keep = early.clone();
        let on_event: EventFn = Arc::new(move |event: String| {
            if let Some(list) = keep.lock().unwrap_or_else(|e| e.into_inner()).as_mut() {
                if let Ok(v) = serde_json::from_str::<Value>(&event) {
                    if v["name"] == "error" {
                        list.push(v["data"]["text"].as_str().unwrap_or_default().to_owned());
                    }
                }
            }
            events(event);
        });
        let config = Config {
            data_dir: setup.data.join("engine"),
            receive_dir: setup.receive,
            name: setup.name,
            kind: Kind::Computer,
            vault: Box::new(WindowsVault),
            relay: setup.relay,
            host: Some(host.clone()),
            folder_record: None,
        };
        let engine = if setup.loopback {
            joyportal_engine::Engine::start_local(config, on_event)?
        } else {
            joyportal_engine::Engine::start(config, on_event)?
        };
        let real = Arc::new(Self {
            engine: RwLock::new(Some(engine)),
            host: host.clone(),
            data: setup.data.clone(),
            early,
            clipboard: Mutex::default(),
            front: Mutex::default(),
        });
        if let Some(path) = real.ask("receive_folder", json!({}))["data"]["path"].as_str() {
            host.set_receive(PathBuf::from(path));
        }
        if setup.dry {
            real.echo();
        } else {
            real.watch();
        }
        Ok(real)
    }

    /// After a lost key, once the owner said so: a new key, the old list put aside, and the engine started.
    pub fn start_over(setup: Setup, events: EventFn) -> Result<Arc<Self>, String> {
        joyportal_engine::start_over(&setup.data.join("engine"), Box::new(WindowsVault))?;
        Self::start(setup, events)
    }

    fn raw(&self, json: &str) -> String {
        match &*self.engine.read().unwrap_or_else(|e| e.into_inner()) {
            Some(engine) => engine.command(json),
            None => json!({"ok": false, "error": "Joy Portal is closing."}).to_string(),
        }
    }

    fn ask(&self, cmd: &str, args: Value) -> Value {
        serde_json::from_str(&self.raw(&json!({"cmd": cmd, "args": args}).to_string()))
            .unwrap_or_default()
    }

    /// What is copied here goes to the omniclip. Private items never leave
    /// `win-host`, and our own writes are not reported back.
    fn watch(self: &Arc<Self>) {
        let weak: Weak<Self> = Arc::downgrade(self);
        let data = self.data.clone();
        let clips = win_host::clipboard::Watcher::start(move |content| {
            if let Some(me) = weak.upgrade() {
                copy(&data, content, |args| {
                    me.ask("copied", args);
                });
            }
        });
        let weak: Weak<Self> = Arc::downgrade(self);
        let front = win_host::focus::Watcher::start(move |f| {
            if let Some(me) = weak.upgrade() {
                me.ask(
                    "front",
                    json!({"app": f.exe, "title": f.title, "full": f.full}),
                );
            }
        });
        match clips {
            Ok(w) => *self.clipboard.lock().unwrap_or_else(|e| e.into_inner()) = Some(w),
            Err(e) => self.note(format!("Copying cannot be shared: {e}")),
        }
        match front {
            Ok(w) => *self.front.lock().unwrap_or_else(|e| e.into_inner()) = Some(w),
            Err(e) => self.note(format!("Controls cannot follow programs: {e}")),
        }
    }

    /// Dry run: what is put on the "clipboard" comes back as a copy, as a watcher would see it.
    fn echo(self: &Arc<Self>) {
        let (tx, rx) = std::sync::mpsc::channel::<Content>();
        let _ = self.host.echo.set(tx);
        let weak = Arc::downgrade(self);
        std::thread::spawn(move || {
            for content in rx {
                let Some(me) = weak.upgrade() else { break };
                copy(&me.data, content, |args| {
                    me.ask("copied", args);
                });
            }
        });
    }

    fn note(&self, text: String) {
        if let Some(list) = self
            .early
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .as_mut()
        {
            list.push(text);
        }
    }

    /// The computer is about to sleep.
    pub fn sleeping(&self) {
        self.ask("sleeping", json!({}));
        let _ = joyportal_engine::Host::release_all(&*self.host);
    }

    /// Say goodbye and let go of everything held.
    pub fn shut_down(&self) {
        self.clipboard
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .take();
        self.front.lock().unwrap_or_else(|e| e.into_inner()).take();
        let engine = self
            .engine
            .write()
            .unwrap_or_else(|e| e.into_inner())
            .take();
        if let Some(engine) = engine {
            engine.stop();
        }
        let _ = joyportal_engine::Host::release_all(&*self.host);
    }

    /// The explorer hears of it at once: nothing it kept of a folder taken away stays.
    fn reshared(&self) -> Value {
        if let Some(engine) = &*self.engine.read().unwrap_or_else(|e| e.into_inner()) {
            engine.folders_changed();
        }
        self.host.shared()
    }

    fn engine_status(&self) -> Value {
        self.ask("status", json!({}))
    }

    /// The window's own commands. `None` for the engine's.
    fn own(&self, cmd: &str, args: &Value) -> Option<Result<Value, String>> {
        let text = |k: &str| args[k].as_str().unwrap_or_default();
        Some(match cmd {
            "status" => {
                let early = self.early.lock().unwrap_or_else(|e| e.into_inner()).take();
                let data = self.engine_status()["data"].clone();
                Ok(json!({"failed": null, "errors": early.unwrap_or_default(), "far": true,
                          "color": data["color"], "power": data["power"]}))
            }
            "shared" => Ok(self.host.shared()),
            "share_add" => self
                .host
                .share(PathBuf::from(text("path")))
                .map(|()| self.reshared()),
            "share_remove" => self.host.unshare(text("path")).map(|()| self.reshared()),
            "open_folder" => Ok(json!({"open": self.arrived(text("name"))})),
            _ => return None,
        })
    }

    /// Where a received thing is: the file itself if found, else the receive folder.
    fn arrived(&self, name: &str) -> Value {
        let folder = self.host.receive();
        // A name only, never a way elsewhere.
        let item = std::path::Path::new(name)
            .file_name()
            .map(|n| folder.join(n))
            .filter(|p| !name.is_empty() && p.exists());
        json!({"folder": folder.to_string_lossy(),
               "file": item.map(|p| p.to_string_lossy().into_owned())})
    }
}

impl Engine for Real {
    fn command(&self, json: &str) -> String {
        let request: Value = serde_json::from_str(json).unwrap_or_default();
        let cmd = request["cmd"].as_str().unwrap_or_default();
        if let Some(result) = self.own(cmd, &request["args"]) {
            return match result {
                Ok(data) => json!({"ok": true, "data": data}),
                Err(error) => json!({"ok": false, "error": error}),
            }
            .to_string();
        }
        let reply = self.raw(json);
        if cmd == "receive_folder" {
            if let Ok(r) = serde_json::from_str::<Value>(&reply) {
                if let Some(path) = r["data"]["path"].as_str() {
                    self.host.set_receive(PathBuf::from(path));
                }
            }
        }
        reply
    }

    fn set_video_sink(&self, sink: Arc<dyn joyportal_engine::VideoSink>) {
        if let Some(engine) = &*self.engine.read().unwrap_or_else(|e| e.into_inner()) {
            engine.set_video_sink(Some(sink));
        }
    }

    fn set_power(&self, plugged: bool, charge: Option<u8>) {
        if let Some(engine) = &*self.engine.read().unwrap_or_else(|e| e.into_inner()) {
            engine.set_power(joyportal_engine::Power { plugged, charge });
        }
    }

    fn drop_ticket(&self, paths: Vec<PathBuf>) -> Option<String> {
        self.engine.read().unwrap_or_else(|e| e.into_inner()).as_ref()?.drop_ticket(paths)
    }

    fn set_wallpaper(&self, jpeg: Vec<u8>) {
        if let Some(engine) = &*self.engine.read().unwrap_or_else(|e| e.into_inner()) {
            engine.set_wallpaper(jpeg);
        }
    }

    fn sleeping(&self) {
        Real::sleeping(self);
    }

    fn shut_down(&self) {
        Real::shut_down(self);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A screenshot puts only a picture on the clipboard: it must reach the engine.
    #[test]
    fn a_copied_picture_goes_to_the_engine_and_leaves_no_file() {
        let data = std::env::temp_dir().join(format!("joyportal-copy-{}", std::process::id()));
        std::fs::create_dir_all(&data).unwrap();
        let mut told = None;
        copy(&data, Content::Image(vec![1, 2, 3]), |args| {
            let file = args["picture"].as_str().unwrap().to_owned();
            told = Some((file.clone(), std::fs::read(file).unwrap()));
        });
        let (file, bytes) = told.expect("the picture was dropped");
        assert_eq!(bytes, [1, 2, 3]);
        assert!(!std::path::Path::new(&file).exists());
        let _ = std::fs::remove_dir(&data);
    }
}
