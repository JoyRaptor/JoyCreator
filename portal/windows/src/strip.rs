//! Where the edge strip sits, and what it remembers. All sizes are the screen's own pixels; the widths
//! below are given at 100 percent scaling.

use serde_json::{json, Value};
use std::path::{Path, PathBuf};

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Rect {
    pub x: i32,
    pub y: i32,
    pub w: i32,
    pub h: i32,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default)]
pub enum Mode {
    /// A thin line.
    #[default]
    Rest,
    /// Shown for the first few times, so that it can be found.
    Hint,
    /// The strip of devices.
    Strip,
    /// A file is over it: wider, so it is easy to hit.
    Drag,
    /// The strip and one drawer beside it.
    Drawer,
}

impl Mode {
    pub fn named(name: &str) -> Option<Mode> {
        Some(match name {
            "rest" => Mode::Rest,
            "hint" => Mode::Hint,
            "strip" => Mode::Strip,
            "drag" => Mode::Drag,
            "drawer" => Mode::Drawer,
            _ => return None,
        })
    }

    pub fn name(self) -> &'static str {
        match self {
            Mode::Rest => "rest",
            Mode::Hint => "hint",
            Mode::Strip => "strip",
            Mode::Drag => "drag",
            Mode::Drawer => "drawer",
        }
    }

    fn width(self) -> i32 {
        match self {
            Mode::Rest => 8,
            Mode::Hint => 300,
            Mode::Strip => 96,
            Mode::Drag => 176,
            Mode::Drawer => 456,
        }
    }
}

/// The strip's rectangle inside `work`, the screen without its taskbar.
pub fn rect(work: Rect, scale: f64, left: bool, mode: Mode) -> Rect {
    let px = |v: i32| (f64::from(v) * scale).round() as i32;
    let w = px(mode.width()).min(work.w);
    let h = match mode {
        // The line takes the middle half, so that corners and scroll bar ends stay free.
        Mode::Rest => work.h / 2,
        Mode::Hint => px(190).min(work.h),
        _ => work.h,
    };
    Rect {
        x: if left { work.x } else { work.x + work.w - w },
        y: work.y + (work.h - h) / 2,
        w,
        h,
    }
}

/// The owner's choices about the strip.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Config {
    pub on: bool,
    /// Halo, opened by its shortcut, instead of the strip. Never both.
    pub halo: bool,
    pub left: bool,
    /// The screen's name; empty means the main one.
    pub screen: String,
    /// How often the strip has shown itself to be found.
    pub hinted: u32,
}

impl Default for Config {
    fn default() -> Self {
        Self {
            on: false,
            halo: false,
            left: false,
            screen: String::new(),
            hinted: 0,
        }
    }
}

impl Config {
    fn file(data: &Path) -> PathBuf {
        data.join("strip.json")
    }

    pub fn load(data: &Path) -> Self {
        let v: Value = std::fs::read(Self::file(data))
            .ok()
            .and_then(|b| serde_json::from_slice(&b).ok())
            .unwrap_or_default();
        let mut c = Self::default();
        c.change(&v);
        c.hinted = v["hinted"].as_u64().unwrap_or(0) as u32;
        c
    }

    pub fn change(&mut self, v: &Value) {
        if let Some(on) = v["on"].as_bool() {
            self.on = on;
            self.halo &= !on;
        }
        if let Some(halo) = v["halo"].as_bool() {
            self.halo = halo;
            self.on &= !halo;
        }
        if let Some(side) = v["side"].as_str() {
            self.left = side == "left";
        }
        if let Some(screen) = v["screen"].as_str() {
            self.screen = screen.to_owned();
        }
    }

    pub fn json(&self) -> Value {
        json!({"on": self.on, "halo": self.halo, "side": if self.left { "left" } else { "right" },
               "screen": self.screen, "hinted": self.hinted})
    }

    pub fn save(&self, data: &Path) {
        let _ = std::fs::write(Self::file(data), self.json().to_string());
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn it_stays_on_its_side_at_any_scaling_and_on_screens_left_of_the_main_one() {
        for scale in [1.0, 1.5, 2.0] {
            for work in [
                Rect { x: 0, y: 0, w: 2560, h: 1400 },
                Rect { x: -1920, y: -200, w: 1920, h: 1040 },
            ] {
                for mode in [Mode::Rest, Mode::Hint, Mode::Strip, Mode::Drag, Mode::Drawer] {
                    let r = rect(work, scale, false, mode);
                    assert_eq!(r.x + r.w, work.x + work.w, "right edge");
                    assert!(r.y >= work.y && r.y + r.h <= work.y + work.h);
                    assert!(r.x >= work.x);
                    assert_eq!(rect(work, scale, true, mode).x, work.x, "left edge");
                }
                assert_eq!(rect(work, scale, false, Mode::Rest).w, (8.0 * scale) as i32);
            }
        }
    }

    #[test]
    fn choices_are_kept() {
        let dir = std::env::temp_dir().join(format!("portal-strip-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        let mut c = Config::load(&dir);
        assert_eq!(c, Config::default());
        assert!(!c.on, "Shelf is the default; Edge is chosen");
        c.change(&json!({"side": "left", "on": true, "screen": "B"}));
        c.hinted = 2;
        c.save(&dir);
        assert_eq!(Config::load(&dir), c);
        c.change(&json!({"halo": true}));
        assert!(c.halo && !c.on, "one way of opening at a time");
        c.save(&dir);
        assert_eq!(Config::load(&dir), c);
        let _ = std::fs::remove_dir_all(dir);
    }
}
