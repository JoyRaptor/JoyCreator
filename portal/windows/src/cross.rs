//! Crossing to another computer: deciding what the local mouse and keyboard mean. No system calls here; the hooks
//! that feed it are in `hooks.rs`.

use std::collections::HashSet;
use std::path::Path;

use serde_json::{json, Value};

/// The keys that always bring the mouse back.
pub const BACK: &str = "Ctrl + Alt + Home";

#[derive(Clone, Default, PartialEq, Eq, Debug)]
pub struct Config {
    pub on: bool,
    /// The other computer, and on which side of this one its screen sits.
    pub to: String,
    pub side: String,
}

impl Config {
    /// Off until switched on.
    pub fn load(data: &Path) -> Self {
        let saved = std::fs::read_to_string(data.join("cross.json")).unwrap_or_default();
        let mut c = Self::default();
        c.change(&serde_json::from_str(&saved).unwrap_or(Value::Null));
        c
    }

    pub fn change(&mut self, v: &Value) {
        if let Some(to) = v["to"].as_str() {
            self.to = to.to_owned();
        }
        if let Some(side @ ("left" | "right" | "top" | "bottom")) = v["side"].as_str() {
            self.side = side.to_owned();
        }
        if let Some(on) = v["on"].as_bool() {
            self.on = on;
        }
        self.on &= !self.to.is_empty() && !self.side.is_empty();
    }

    pub fn save(&self, data: &Path) {
        let _ = std::fs::write(data.join("cross.json"), self.json().to_string());
    }

    pub fn json(&self) -> Value {
        json!({"on": self.on, "to": self.to, "side": self.side, "back": BACK})
    }
}

/// The whole desktop, in real pixels.
#[derive(Clone, Copy, Default)]
pub struct Desk {
    pub x: i32,
    pub y: i32,
    pub w: i32,
    pub h: i32,
}

impl Desk {
    /// Where the pointer is put back: just inside `side`, `along` it.
    pub fn inside(&self, side: &str, along: f64) -> (i32, i32) {
        let at = |from: i32, len: i32| from + (along.clamp(0.0, 1.0) * f64::from(len - 1)) as i32;
        match side {
            "left" => (self.x + 3, at(self.y, self.h)),
            "right" => (self.x + self.w - 4, at(self.y, self.h)),
            "top" => (at(self.x, self.w), self.y + 3),
            _ => (at(self.x, self.w), self.y + self.h - 4),
        }
    }

    /// How far along `side` the pointer left, if it is being pushed past it.
    fn past(&self, side: &str, x: i32, y: i32) -> Option<f64> {
        let out = match side {
            "left" => x < self.x,
            "right" => x >= self.x + self.w,
            "top" => y < self.y,
            "bottom" => y >= self.y + self.h,
            _ => false,
        };
        let along = if matches!(side, "left" | "right") {
            f64::from(y - self.y) / f64::from(self.h.max(1))
        } else {
            f64::from(x - self.x) / f64::from(self.w.max(1))
        };
        out.then_some(along.clamp(0.0, 1.0))
    }
}

#[derive(Debug, PartialEq)]
pub enum Act {
    /// Go over: `hop {to, edge, along}`.
    Cross(f64),
    /// One `input` event for the far side.
    Send(Value),
    /// The owner's key: come home now.
    Back,
}

pub enum Mouse {
    Move(i32, i32),
    Button(&'static str, bool),
    /// dx, dy; 120 a notch.
    Wheel(i32, i32),
}

#[derive(Default)]
pub struct Catch {
    pub config: Config,
    pub desk: Desk,
    /// The other computer is connected: only then does the edge lead anywhere.
    pub ready: bool,
    /// The mouse and keys are going there.
    pub away: bool,
    /// Where the frozen local pointer is, once it has been put there.
    pub anchor: Option<(i32, i32)>,
    /// Keys and buttons that went down here: their release belongs here.
    keys_here: HashSet<u16>,
    buttons_here: HashSet<&'static str>,
}

impl Catch {
    pub fn home(&mut self) {
        self.away = false;
        self.anchor = None;
    }

    /// Whether this computer is to be kept from seeing it, and what to do.
    pub fn mouse(&mut self, m: Mouse) -> (bool, Option<Act>) {
        if !self.away {
            match m {
                Mouse::Button(b, true) => {
                    self.buttons_here.insert(b);
                }
                Mouse::Button(b, false) => {
                    self.buttons_here.remove(b);
                }
                // Not while something is dragged.
                Mouse::Move(x, y) if self.config.on && self.ready && self.buttons_here.is_empty() => {
                    if let Some(along) = self.desk.past(&self.config.side, x, y) {
                        self.away = true;
                        return (true, Some(Act::Cross(along)));
                    }
                }
                _ => {}
            }
            return (false, None);
        }
        let act = match m {
            Mouse::Move(x, y) => self.anchor.and_then(|(ax, ay)| {
                let (dx, dy) = (x - ax, y - ay);
                (dx != 0 || dy != 0).then(|| json!({"t": "move", "dx": dx, "dy": dy}))
            }),
            Mouse::Button(b, down) => Some(json!({"t": "button", "b": b, "down": down})),
            Mouse::Wheel(dx, dy) => Some(json!({"t": "scroll", "dx": dx, "dy": dy})),
        };
        (true, act.map(Act::Send))
    }

    /// A key by its virtual code and its scan code.
    pub fn key(&mut self, vk: u16, scan: u16, extended: bool, down: bool) -> (bool, Option<Act>) {
        if !self.away {
            if down {
                self.keys_here.insert(vk);
            } else {
                self.keys_here.remove(&vk);
            }
            return (false, None);
        }
        // Held since before crossing: this computer must see it let go.
        if !down && self.keys_here.remove(&vk) {
            return (false, None);
        }
        const HOME: u16 = 0x24;
        const CTRL: [u16; 2] = [0xA2, 0xA3];
        const ALT: [u16; 2] = [0xA4, 0xA5];
        let held = |keys: &HashSet<u16>, which: [u16; 2]| which.iter().any(|k| keys.contains(k));
        if down && (CTRL.contains(&vk) || ALT.contains(&vk)) {
            self.keys_here.insert(vk | AWAY);
        } else if !down {
            self.keys_here.remove(&(vk | AWAY));
        }
        let mods = |which: [u16; 2]| {
            held(&self.keys_here, which) || held(&self.keys_here, which.map(|k| k | AWAY))
        };
        if down && vk == HOME && mods(CTRL) && mods(ALT) {
            self.keys_here.retain(|k| k & AWAY == 0);
            self.home();
            return (true, Some(Act::Back));
        }
        let act = usage(scan, extended).map(|k| Act::Send(json!({"t": "key", "k": k, "down": down})));
        (true, act)
    }
}

/// Marks a modifier that went down while away, among the virtual codes (all below 256).
const AWAY: u16 = 0x100;

/// The USB keyboard number of a key, from its scan code.
pub fn usage(scan: u16, extended: bool) -> Option<u16> {
    if extended {
        return Some(match scan {
            0x1C => 0x58,
            0x1D => 0xE4,
            0x35 => 0x54,
            0x36 => 0xE5,
            0x37 => 0x46,
            0x38 => 0xE6,
            0x45 => 0x53,
            0x47 => 0x4A,
            0x48 => 0x52,
            0x49 => 0x4B,
            0x4B => 0x50,
            0x4D => 0x4F,
            0x4F => 0x4D,
            0x50 => 0x51,
            0x51 => 0x4E,
            0x52 => 0x49,
            0x53 => 0x4C,
            0x5B => 0xE3,
            0x5C => 0xE7,
            0x5D => 0x65,
            _ => return None,
        });
    }
    // Scan codes 1 to 0x58 in order; 0 where there is no key.
    const PLAIN: [u8; 0x58] = [
        0x29, 0x1E, 0x1F, 0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27, 0x2D, 0x2E, 0x2A, 0x2B, // 01-0F
        0x14, 0x1A, 0x08, 0x15, 0x17, 0x1C, 0x18, 0x0C, 0x12, 0x13, 0x2F, 0x30, 0x28, 0xE0, 0x04, 0x16, // 10-1F
        0x07, 0x09, 0x0A, 0x0B, 0x0D, 0x0E, 0x0F, 0x33, 0x34, 0x35, 0xE1, 0x31, 0x1D, 0x1B, 0x06, 0x19, // 20-2F
        0x05, 0x11, 0x10, 0x36, 0x37, 0x38, 0xE5, 0x55, 0xE2, 0x2C, 0x39, 0x3A, 0x3B, 0x3C, 0x3D, 0x3E, // 30-3F
        0x3F, 0x40, 0x41, 0x42, 0x43, 0x53, 0x47, 0x5F, 0x60, 0x61, 0x56, 0x5C, 0x5D, 0x5E, 0x57, 0x59, // 40-4F
        0x5A, 0x5B, 0x62, 0x63, 0, 0, 0x64, 0x44, 0x45, // 50-58
    ];
    let at = usize::from(scan).checked_sub(1)?;
    PLAIN.get(at).filter(|u| **u != 0).map(|u| u16::from(*u))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn set() -> Catch {
        let mut c = Catch {
            desk: Desk { x: -1920, y: 0, w: 3840, h: 1080 },
            ready: true,
            ..Catch::default()
        };
        c.config.change(&json!({"on": true, "to": "ab", "side": "right"}));
        c
    }

    #[test]
    fn it_is_off_until_switched_on_and_needs_somewhere_to_go() {
        assert!(!Config::default().on);
        let mut c = Config::default();
        c.change(&json!({"on": true}));
        assert!(!c.on);
        let mut off = set();
        off.config.on = false;
        assert_eq!(off.mouse(Mouse::Move(1920, 5)), (false, None));
    }

    #[test]
    fn pushing_past_the_edge_crosses_but_not_while_dragging() {
        let mut c = set();
        assert_eq!(c.mouse(Mouse::Move(1919, 540)), (false, None));
        c.mouse(Mouse::Button("left", true));
        assert_eq!(c.mouse(Mouse::Move(1925, 540)), (false, None));
        c.mouse(Mouse::Button("left", false));
        assert_eq!(c.mouse(Mouse::Move(1925, 540)), (true, Some(Act::Cross(0.5))));
        // Nothing is sent until the pointer has been put in its place.
        assert_eq!(c.mouse(Mouse::Move(1930, 540)), (true, None));
        c.anchor = Some((100, 100));
        let (kept, act) = c.mouse(Mouse::Move(107, 98));
        assert!(kept);
        assert_eq!(act, Some(Act::Send(json!({"t": "move", "dx": 7, "dy": -2}))));
    }

    #[test]
    fn keys_go_over_and_one_combination_always_brings_everything_back() {
        let mut c = set();
        // Shift was down before crossing: its release stays here.
        c.key(0xA0, 0x2A, false, true);
        c.mouse(Mouse::Move(1921, 0));
        assert_eq!(c.key(0xA0, 0x2A, false, false), (false, None));
        let (kept, act) = c.key(0x41, 0x1E, false, true);
        assert!(kept);
        assert_eq!(act, Some(Act::Send(json!({"t": "key", "k": 4, "down": true}))));
        c.key(0xA2, 0x1D, false, true);
        c.key(0xA4, 0x38, false, true);
        assert_eq!(c.key(0x24, 0x47, true, true), (true, Some(Act::Back)));
        assert!(!c.away);
        assert_eq!(c.key(0x41, 0x1E, false, true), (false, None));
    }

    #[test]
    fn it_comes_back_just_inside_the_edge() {
        let desk = set().desk;
        assert_eq!(desk.inside("right", 0.5), (1916, 539));
        assert_eq!(desk.past("right", 1916, 539), None);
        assert_eq!(desk.inside("left", 0.0), (-1917, 0));
    }

    #[test]
    fn scan_codes_become_the_usb_numbers() {
        for (scan, ext, want) in [(0x1E, false, 0x04), (0x2C, false, 0x1D), (0x39, false, 0x2C), (0x3A, false, 0x39), (0x58, false, 0x45), (0x48, true, 0x52), (0x5B, true, 0xE3), (0x0B, false, 0x27), (0x52, false, 0x62)] {
            assert_eq!(usage(scan, ext), Some(want), "{scan:x} {ext}");
        }
        assert_eq!(usage(0, false), None);
    }
}
