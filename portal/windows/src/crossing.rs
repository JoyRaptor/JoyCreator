//! What the app does with crossing: the switch, the hooks, the calls to the engine and the notice on screen.

use std::path::PathBuf;
use std::sync::mpsc::{channel, Receiver};
use std::sync::Arc;
use std::time::{Duration, Instant};

use joy_portal::cross::{Act, Catch, Config, BACK};
use joy_portal::engine::Engine;
use joy_portal::real::Setup;
use joy_portal::strip::Rect;
use serde_json::{json, Value};
use tao::window::Window;
use wry::WebView;

use crate::app::{call, reply_of};
use crate::{hooks, shell};
use tao::platform::windows::WindowExtWindows;

/// The notice's size, in real pixels.
const NOTICE: (i32, i32) = (380, 76);

pub struct Crossing {
    pub config: Config,
    data: PathBuf,
    /// The other computer's name.
    name: String,
    colors: std::collections::HashMap<String, String>,
    hooked: bool,
    /// The notice window, made when first needed.
    pub notice: Option<(WebView, Window)>,
    /// When to take the notice away; `None`: it stays.
    pub hide_at: Option<Instant>,
    /// The notice on screen stays until it is taken away.
    stays: bool,
}

fn ask(engine: &dyn Engine, cmd: &str, args: Value) -> bool {
    reply_of(engine, cmd, args)["ok"] == true
}

/// Bring everything home, from whichever thread.
fn come_home(engine: &dyn Engine, to: &str) {
    hooks::with(Catch::home);
    ask(engine, "input", json!({"to": to, "ev": [{"t": "letgo"}]}));
    ask(engine, "hop_end", json!({}));
}

/// Carries what the hooks see to the engine, off the hooks' thread.
fn carry(acts: Receiver<Act>, engine: Arc<dyn Engine>, to: String, side: String) {
    std::thread::spawn(move || {
        let mut held = None;
        while let Some(act) = held.take().or_else(|| acts.recv().ok()) {
            match act {
                Act::Cross(along) => {
                    let args = json!({"to": to, "edge": side, "along": along});
                    if ask(&*engine, "hop", args) {
                        hooks::park();
                    } else {
                        hooks::with(Catch::home);
                    }
                }
                Act::Send(first) => {
                    let mut ev = vec![first];
                    while ev.len() < 256 {
                        match acts.try_recv() {
                            Ok(Act::Send(next)) => ev.push(next),
                            Ok(other) => {
                                held = Some(other);
                                break;
                            }
                            Err(_) => break,
                        }
                    }
                    // Nowhere to send it: the mouse must not stay caught.
                    if !ask(&*engine, "input", json!({"to": to, "ev": ev})) {
                        come_home(&*engine, &to);
                    }
                }
                // The engine's `crossing` event then puts the pointer back and takes the notice away.
                Act::Back => come_home(&*engine, &to),
            }
        }
    });
}

impl Crossing {
    pub fn new(data: PathBuf) -> Self {
        Self {
            config: Config::load(&data),
            data,
            name: "the other computer".into(),
            colors: Default::default(),
            hooked: false,
            notice: None,
            hide_at: None,
            stays: false,
        }
    }

    /// Hooks exist only while the switch is on, and never in a dry run.
    pub fn apply(&mut self, engine: &Arc<dyn Engine>) {
        if self.hooked {
            if let Some(true) = hooks::with(|c| c.away) {
                come_home(&**engine, &self.config.to);
            }
            hooks::stop();
            self.hooked = false;
        }
        if self.config.on && !Setup::from_env().dry {
            let (to, acts) = channel();
            let mut catch = Catch::default();
            catch.config = self.config.clone();
            catch.desk = hooks::desk();
            hooks::start(catch, to);
            carry(acts, engine.clone(), self.config.to.clone(), self.config.side.clone());
            self.hooked = true;
            let devices = reply_of(&**engine, "devices", json!({}));
            self.devices(&devices["data"]);
        }
    }

    pub fn change(&mut self, args: &Value, engine: &Arc<dyn Engine>) -> Value {
        let was = self.config.clone();
        self.config.change(args);
        if self.config != was {
            self.config.save(&self.data);
            self.apply(engine);
        }
        self.config.json()
    }

    pub fn devices(&mut self, list: &Value) {
        // Each computer's own color, for the notice.
        self.colors = list
            .as_array()
            .into_iter()
            .flatten()
            .filter_map(|d| Some((d["id"].as_str()?.to_owned(), d["color"]["stops"][1].as_str()?.to_owned())))
            .collect();
        let found = list
            .as_array()
            .into_iter()
            .flatten()
            .find(|d| d["id"] == self.config.to.as_str());
        if let Some(name) = found.and_then(|d| d["name"].as_str()) {
            self.name = name.to_owned();
        }
        let ready = found.is_some_and(|d| d["state"] == "online" && d["mine"] == true);
        hooks::with(|c| {
            c.ready = ready;
            c.desk = hooks::desk();
        });
    }

    /// The text of the notice while our mouse is over there.
    pub fn there(&self) -> String {
        format!("Your mouse is on {}. {BACK} brings it back.", self.name)
    }

    /// The pointer is home again, having left the far side `along` our edge (or lost the way).
    pub fn home(&mut self, along: f64) {
        if self.hooked {
            hooks::with(Catch::home);
            let (x, y) = hooks::desk().inside(&self.config.side, along);
            hooks::put_pointer(x, y);
        }
    }

    /// Where the notice goes: at `side` of the desktop, `along` it.
    /// `mode`: our mouse went `there`, came `home`, or another's is on a `visit`; `of` is whose color, when not the
    /// computer we cross to.
    pub fn show(&mut self, side: &str, along: f64, text: &str, mode: &str, of: Option<&str>, hide_at: Option<Instant>) {
        let Some((view, window)) = &self.notice else {
            return;
        };
        let desk = hooks::desk();
        let (x, y) = desk.inside(side, along);
        let (w, h) = NOTICE;
        let rect = Rect {
            x: (x - w / 2).clamp(desk.x, desk.x + (desk.w - w).max(0)),
            y: (y - h / 2).clamp(desk.y, desk.y + (desk.h - h).max(0)),
            w,
            h,
        };
        let color = self.colors.get(of.unwrap_or(&self.config.to));
        let script = call("__cross", &json!({"side": side, "text": text, "mode": mode, "color": color}));
        let _ = view.evaluate_script(&script);
        shell::place(window.hwnd(), Some(rect));
        self.hide_at = hide_at;
        self.stays = hide_at.is_none();
    }

    /// A line for a few seconds, unless one that has to stay is there.
    pub fn mention(&mut self, text: &str, of: &str) {
        if !self.stays {
            self.show("top", 0.5, text, "seen", Some(of), Some(Instant::now() + Duration::from_secs(4)));
        }
    }

    pub fn hide(&mut self) {
        self.stays = false;
        if let Some((_, window)) = &self.notice {
            shell::place(window.hwnd(), None);
        }
        self.hide_at = None;
    }
}

impl Drop for Crossing {
    fn drop(&mut self) {
        if self.hooked {
            hooks::stop();
        }
    }
}
