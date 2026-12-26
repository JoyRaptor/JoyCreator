//! Real engines on loopback with the relay off, driven by JSON alone.

#![allow(dead_code, missing_docs)]

use std::{
    collections::HashMap,
    fs,
    path::{Path, PathBuf},
    sync::{Arc, Mutex},
    thread,
    time::{Duration, Instant},
};

use joyportal_engine::*;
use serde_json::{Value, json};

pub const LIMIT: Duration = Duration::from_secs(60);

/// Secrets in memory; it outlives the engines that use it.
#[derive(Clone, Default)]
pub struct Memory(Arc<Mutex<HashMap<String, Vec<u8>>>>);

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
    pub inputs: Mutex<Vec<(Input, Instant)>>,
    pub clipboard: Mutex<Vec<String>>,
    pub share: PathBuf,
    pub field: Mutex<Option<(FieldKind, u64)>>,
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

impl Host for Shell {
    fn input(&self, event: &Input) -> Result<(), String> {
        self.inputs
            .lock()
            .unwrap()
            .push((event.clone(), Instant::now()));
        Ok(())
    }
    fn field(&self) -> Result<(FieldKind, u64), String> {
        self.field.lock().unwrap().ok_or_else(|| NOT_HERE.into())
    }
    fn release_all(&self) -> Result<(), String> {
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

impl Device {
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
        let events = Arc::new(Mutex::new(Vec::new()));
        let sink = events.clone();
        let config = Config {
            data_dir: self.dir.path().join("data"),
            receive_dir: self.inbox(),
            name: self.name.into(),
            kind: Kind::Computer,
            vault: Box::new(self.vault.clone()),
            relay: Relay::Off,
            host: Some(self.shell.clone()),
        };
        let engine = Engine::start_local(
            config,
            Arc::new(move |e| sink.lock().unwrap().push(serde_json::from_str(&e).unwrap())),
        )
        .unwrap();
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
