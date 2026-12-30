//! The bridge from the spec. `make_engine` gives the real engine; with
//! `JOYPORTAL_STUB=1` a stand-in that only fills the page, for looking at it.

use serde_json::{json, Value};
use std::sync::{Arc, Mutex};
use std::time::Duration;

/// Receives one event as JSON text: `{"name":"job","data":{…}}`.
pub type EventFn = Arc<dyn Fn(String) + Send + Sync>;

pub trait Engine: Send + Sync {
    /// Takes `{"cmd":…,"args":{…}}`, returns `{"ok":true,"data":…}` or
    /// `{"ok":false,"error":"plain words"}`.
    fn command(&self, json: &str) -> String;
    /// Who gets the pictures of screens we watch.
    #[cfg(windows)]
    fn set_video_sink(&self, _sink: Arc<dyn joyportal_engine::VideoSink>) {}
    /// A ticket for files dropped onto the window, see `joyportal_engine::Engine::drop_ticket`.
    fn drop_ticket(&self, _paths: Vec<std::path::PathBuf>) -> Option<String> {
        None
    }
    /// This computer's wallpaper, small.
    fn set_wallpaper(&self, _jpeg: Vec<u8>) {}
    /// Whether this computer is on mains power, and its battery from 0 to 100 (`None`: it has none, or unknown).
    fn set_power(&self, _plugged: bool, _charge: Option<u8>) {}
    /// The computer is about to sleep.
    fn sleeping(&self) {}
    /// The app is closing.
    fn shut_down(&self) {}
}

/// The engine could not start: the window stays, and says why. When the key is lost, `start_over` begins again, and
/// from then on this passes everything to the engine that runs.
#[cfg(windows)]
struct Failed {
    why: String,
    events: EventFn,
    runs: std::sync::OnceLock<Arc<dyn Engine>>,
    starting: Mutex<()>,
    /// What the window told before there was an engine.
    told: Mutex<Told>,
}

#[cfg(windows)]
#[derive(Default)]
struct Told {
    sink: Option<Arc<dyn joyportal_engine::VideoSink>>,
    wallpaper: Vec<u8>,
    power: Option<(bool, Option<u8>)>,
}

#[cfg(windows)]
impl Failed {
    fn lost(&self) -> bool {
        self.why.starts_with(joyportal_engine::LOST)
    }

    fn told(&self) -> std::sync::MutexGuard<'_, Told> {
        self.told.lock().unwrap_or_else(|e| e.into_inner())
    }

    fn start_over(&self) -> Result<(), String> {
        let _one = self.starting.lock().unwrap_or_else(|e| e.into_inner());
        if self.runs.get().is_some() {
            return Ok(());
        }
        if !self.lost() {
            return Err(self.why.clone());
        }
        let engine: Arc<dyn Engine> = crate::real::Real::start_over(crate::real::Setup::from_env(), self.events.clone())?;
        let told = self.told();
        if let Some(sink) = &told.sink {
            engine.set_video_sink(sink.clone());
        }
        engine.set_wallpaper(told.wallpaper.clone());
        if let Some((plugged, charge)) = told.power {
            engine.set_power(plugged, charge);
        }
        let _ = self.runs.set(engine);
        Ok(())
    }
}

#[cfg(windows)]
impl Engine for Failed {
    fn command(&self, json: &str) -> String {
        if let Some(engine) = self.runs.get() {
            return engine.command(json);
        }
        let request: Value = serde_json::from_str(json).unwrap_or_default();
        match request["cmd"].as_str() {
            Some("status") => json!({"ok": true, "data": {"failed": self.why, "lost": self.lost(), "errors": []}}),
            Some("start_over") => match self.start_over() {
                Ok(()) => json!({"ok": true, "data": {}}),
                Err(why) => json!({"ok": false, "error": why}),
            },
            _ => json!({"ok": false, "error": self.why}),
        }
        .to_string()
    }

    fn set_video_sink(&self, sink: Arc<dyn joyportal_engine::VideoSink>) {
        let mut told = self.told();
        match self.runs.get() {
            Some(engine) => engine.set_video_sink(sink),
            None => told.sink = Some(sink),
        }
    }

    fn drop_ticket(&self, paths: Vec<std::path::PathBuf>) -> Option<String> {
        self.runs.get()?.drop_ticket(paths)
    }

    fn set_wallpaper(&self, jpeg: Vec<u8>) {
        let mut told = self.told();
        match self.runs.get() {
            Some(engine) => engine.set_wallpaper(jpeg),
            None => told.wallpaper = jpeg,
        }
    }

    fn set_power(&self, plugged: bool, charge: Option<u8>) {
        let mut told = self.told();
        match self.runs.get() {
            Some(engine) => engine.set_power(plugged, charge),
            None => told.power = Some((plugged, charge)),
        }
    }

    fn sleeping(&self) {
        if let Some(engine) = self.runs.get() {
            engine.sleeping();
        }
    }

    fn shut_down(&self) {
        if let Some(engine) = self.runs.get() {
            engine.shut_down();
        }
    }
}

#[cfg(windows)]
pub fn make_engine(events: EventFn) -> Arc<dyn Engine> {
    if std::env::var_os("JOYPORTAL_STUB").is_some() {
        return stub(events);
    }
    match crate::real::Real::start(crate::real::Setup::from_env(), events.clone()) {
        Ok(engine) => engine,
        Err(why) => Arc::new(Failed {
            why,
            events,
            runs: Default::default(),
            starting: Default::default(),
            told: Default::default(),
        }),
    }
}

#[cfg(not(windows))]
pub fn make_engine(events: EventFn) -> Arc<dyn Engine> {
    stub(events)
}

fn stub(events: EventFn) -> Arc<dyn Engine> {
    let stub = Arc::new(StubEngine::new(events));
    let ticker = Arc::downgrade(&stub);
    std::thread::spawn(move || {
        while let Some(engine) = ticker.upgrade() {
            engine.tick();
            drop(engine);
            std::thread::sleep(Duration::from_millis(350));
        }
    });
    stub
}

/// Pretend size of every transfer, and how much moves per tick.
const TOTAL: u64 = 48_000_000;
const STEP: u64 = 4_000_000;

struct Job {
    id: u64,
    to: String,
    name: String,
    done: u64,
}

#[derive(Default)]
struct State {
    jobs: Vec<Job>,
    next_job: u64,
    folder: String,
    /// Ticks left before the pretend other side shows its pairing number.
    pair_in: Option<u32>,
    pair_shown: bool,
    paired: bool,
}

pub struct StubEngine {
    state: Mutex<State>,
    events: EventFn,
}

impl StubEngine {
    pub fn new(events: EventFn) -> Self {
        let home = std::env::var("USERPROFILE").unwrap_or_default();
        let state = State {
            folder: format!("{home}\\Downloads\\Joy Portal"),
            ..State::default()
        };
        Self {
            state: Mutex::new(state),
            events,
        }
    }

    fn emit(&self, name: &str, data: Value) {
        (self.events)(json!({"name": name, "data": data}).to_string());
    }

    fn job_event(&self, job: &Job, state: &str) {
        self.emit(
            "job",
            json!({"job": job.id, "name": job.name, "done": job.done, "total": TOTAL,
                   "state": state, "dir": "out"}),
        );
    }

    /// Moves pretend work on by one step.
    pub fn tick(&self) {
        let mut moved = Vec::new();
        let mut number = false;
        {
            let mut s = self.state.lock().unwrap_or_else(|e| e.into_inner());
            // One transfer at a time per device; a sleeping device's wait.
            let mut busy: Vec<String> = Vec::new();
            for job in &mut s.jobs {
                if job.to == "pretend-laptop" || busy.contains(&job.to) {
                    continue;
                }
                busy.push(job.to.clone());
                job.done = (job.done + STEP).min(TOTAL);
                moved.push(Job {
                    id: job.id,
                    to: job.to.clone(),
                    name: job.name.clone(),
                    done: job.done,
                });
            }
            s.jobs.retain(|j| j.done < TOTAL);
            if let Some(left) = s.pair_in {
                s.pair_in = left.checked_sub(1);
                if left == 0 {
                    s.pair_shown = true;
                    number = true;
                }
            }
        }
        for job in &moved {
            self.job_event(job, if job.done < TOTAL { "moving" } else { "done" });
        }
        if number {
            self.emit(
                "pair_number",
                json!({"number": "482 913", "name": "Pretend tablet"}),
            );
        }
    }

    fn devices(paired: bool) -> Value {
        let mut list = vec![
            json!({"id": "pretend-phone", "name": "Pretend phone", "kind": "phone",
                   "state": "online", "path": "direct", "mine": true}),
            json!({"id": "pretend-laptop", "name": "Pretend laptop", "kind": "computer",
                   "state": "asleep", "path": "none", "mine": true}),
        ];
        if paired {
            list.push(
                json!({"id": "pretend-tablet", "name": "Pretend tablet", "kind": "phone",
                              "state": "offline", "path": "none", "mine": false}),
            );
        }
        Value::Array(list)
    }

    fn run(&self, cmd: &str, args: &Value) -> Result<Value, String> {
        let text = |key: &str| args.get(key).and_then(Value::as_str);
        let mut s = self.state.lock().unwrap_or_else(|e| e.into_inner());
        match cmd {
            "devices" => Ok(Self::devices(s.paired)),
            "pair_open" => {
                s.pair_in = Some(8);
                Ok(json!({"ticket": "PRETEND-TICKET-NOT-REAL", "qr": ""}))
            }
            "pair_join" => {
                text("ticket")
                    .filter(|t| !t.trim().is_empty())
                    .ok_or("Paste the other device's ticket first.")?;
                s.pair_in = Some(2);
                Ok(json!({}))
            }
            "pair_answer" => {
                if !std::mem::take(&mut s.pair_shown) {
                    return Err("Nothing is waiting to pair.".into());
                }
                if args.get("yes").and_then(Value::as_bool) == Some(true) {
                    s.paired = true;
                    drop(s);
                    self.emit("paired", json!({"id": "pretend-tablet"}));
                    self.emit("devices", Self::devices(true));
                }
                Ok(json!({}))
            }
            "send_files" => {
                let to = text("to").unwrap_or_default();
                if to != "pretend-phone" && to != "pretend-laptop" {
                    return Err("That device cannot be reached right now.".into());
                }
                let paths: Vec<&str> = args
                    .get("paths")
                    .and_then(Value::as_array)
                    .map(|a| a.iter().filter_map(Value::as_str).collect())
                    .unwrap_or_default();
                let first = paths.first().ok_or("There is nothing to send.")?;
                let base = first
                    .trim_end_matches(['\\', '/'])
                    .rsplit(['\\', '/'])
                    .next()
                    .unwrap_or(first);
                let name = match paths.len() {
                    1 => base.to_string(),
                    n => format!("{base} and {} more", n - 1),
                };
                s.next_job += 1;
                let job = Job {
                    id: s.next_job,
                    to: to.to_string(),
                    name,
                    done: 0,
                };
                let id = job.id;
                self.job_event(&job, "waiting");
                s.jobs.push(job);
                Ok(json!({"job": id}))
            }
            "cancel" => {
                let id = args.get("job").and_then(Value::as_u64);
                let at = s
                    .jobs
                    .iter()
                    .position(|j| Some(j.id) == id)
                    .ok_or("That transfer has already ended.")?;
                let job = s.jobs.remove(at);
                drop(s);
                self.job_event(&job, "failed");
                Ok(json!({}))
            }
            "receive_folder" => {
                if let Some(path) = text("path") {
                    s.folder = path.to_string();
                }
                Ok(json!({"path": s.folder}))
            }
            "clips" => Ok(json!([
                {"id": "c1", "kind": "text", "preview": "A pretend note copied on the phone",
                 "at": "just now", "on": ["Pretend phone"]},
                {"id": "c2", "kind": "picture", "preview": "Pretend screenshot",
                 "at": "5 min ago", "on": ["This computer", "Pretend laptop"]}
            ])),
            // The pretend engine never touches the real clipboard.
            "clip_use" => Ok(json!({})),
            "forget" => Err("The pretend devices cannot be forgotten.".into()),
            "status" => Ok(json!({"failed": null, "errors": []})),
            "shared" => Ok(json!([])),
            _ => Err(format!("This app cannot do \"{cmd}\" yet.")),
        }
    }
}

impl Engine for StubEngine {
    fn command(&self, json: &str) -> String {
        let request: Value = serde_json::from_str(json).unwrap_or(Value::Null);
        let result = match request.get("cmd").and_then(Value::as_str) {
            Some(cmd) => self.run(cmd, request.get("args").unwrap_or(&Value::Null)),
            None => Err("The app sent a request that could not be read.".into()),
        };
        match result {
            Ok(data) => json!({"ok": true, "data": data}),
            Err(error) => json!({"ok": false, "error": error}),
        }
        .to_string()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn stub() -> (StubEngine, Arc<Mutex<Vec<Value>>>) {
        let seen = Arc::new(Mutex::new(Vec::new()));
        let sink = seen.clone();
        let events: EventFn = Arc::new(move |e| {
            sink.lock().unwrap().push(serde_json::from_str(&e).unwrap());
        });
        (StubEngine::new(events), seen)
    }

    fn ask(e: &StubEngine, cmd: &str, args: Value) -> Value {
        serde_json::from_str(&e.command(&json!({"cmd": cmd, "args": args}).to_string())).unwrap()
    }

    fn states(seen: &Mutex<Vec<Value>>) -> Vec<String> {
        let seen = seen.lock().unwrap();
        seen.iter()
            .filter(|e| e["name"] == "job")
            .map(|e| e["data"]["state"].as_str().unwrap().to_string())
            .collect()
    }

    #[test]
    fn two_devices() {
        let (e, _) = stub();
        assert_eq!(
            ask(&e, "devices", json!({}))["data"]
                .as_array()
                .unwrap()
                .len(),
            2
        );
    }

    #[test]
    fn a_send_waits_moves_and_finishes() {
        let (e, seen) = stub();
        let r = ask(
            &e,
            "send_files",
            json!({"to": "pretend-phone", "paths": ["C:\\a\\b.txt"]}),
        );
        assert_eq!(r["data"]["job"], 1);
        (0..20).for_each(|_| e.tick());
        let s = states(&seen);
        assert_eq!(s.first().unwrap(), "waiting");
        assert!(s.contains(&"moving".to_string()));
        assert_eq!(s.last().unwrap(), "done");
    }

    #[test]
    fn a_sleeping_device_waits_and_cancel_fails_the_job() {
        let (e, seen) = stub();
        ask(
            &e,
            "send_files",
            json!({"to": "pretend-laptop", "paths": ["x"]}),
        );
        e.tick();
        assert_eq!(states(&seen), ["waiting"]);
        assert_eq!(ask(&e, "cancel", json!({"job": 1}))["ok"], true);
        assert_eq!(states(&seen), ["waiting", "failed"]);
        assert_eq!(ask(&e, "cancel", json!({"job": 1}))["ok"], false);
    }

    #[test]
    fn pairing_needs_a_number_before_an_answer() {
        let (e, _) = stub();
        assert_eq!(ask(&e, "pair_answer", json!({"yes": true}))["ok"], false);
        ask(&e, "pair_open", json!({}));
        (0..10).for_each(|_| e.tick());
        assert_eq!(ask(&e, "pair_answer", json!({"yes": true}))["ok"], true);
        assert_eq!(
            ask(&e, "devices", json!({}))["data"]
                .as_array()
                .unwrap()
                .len(),
            3
        );
    }

    #[test]
    fn errors_are_plain() {
        let (e, _) = stub();
        assert_eq!(
            ask(&e, "send_files", json!({"to": "nobody", "paths": ["x"]}))["ok"],
            false
        );
        assert!(e.command("junk").contains("\"ok\":false"));
    }
}
