//! Pointer and keyboard. An [`Input`] remembers what it holds down so that
//! [`Input::release_all`] (also run on drop) can let go of it.
//!
//! Windows silently ignores injected input aimed at a program running as
//! administrator unless this process is elevated too.

use crate::{Error, Result};
use windows::Win32::UI::HiDpi::{
    SetThreadDpiAwarenessContext, DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2,
};
use windows::Win32::UI::Input::KeyboardAndMouse::*;
use windows::Win32::UI::WindowsAndMessaging::{
    GetForegroundWindow, GetSystemMetrics, GetWindowThreadProcessId, SM_CXVIRTUALSCREEN, SM_CYVIRTUALSCREEN, SM_XVIRTUALSCREEN, SM_YVIRTUALSCREEN,
};

/// A mouse button.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub enum Button {
    Left,
    Right,
    Middle,
    Back,
    Forward,
}

impl Button {
    /// `left`, `right`, `middle`, `back` or `forward`.
    pub fn from_name(name: &str) -> Option<Self> {
        Some(match name.to_ascii_lowercase().as_str() {
            "left" => Button::Left,
            "right" => Button::Right,
            "middle" => Button::Middle,
            "back" => Button::Back,
            "forward" => Button::Forward,
            _ => return None,
        })
    }
}

/// A key: its virtual key code and whether it is an "extended" key.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub struct Key {
    pub vk: u16,
    pub extended: bool,
}

/// Looks a key up by name, ignoring case.
///
/// Letters `a`-`z`, digits `0`-`9`, `f1`-`f24`, `numpad0`-`numpad9`,
/// `ctrl shift alt win` (each also with `left`/`right` in front),
/// `up down left right home end pageup pagedown insert delete`,
/// `enter escape tab space backspace capslock printscreen pause menu numlock
/// scrolllock`, `minus equals comma period slash backslash semicolon quote
/// backquote leftbracket rightbracket`, `multiply add subtract decimal divide`,
/// `playpause nexttrack prevtrack stop volumeup volumedown mute`.
pub fn key_from_name(name: &str) -> Option<Key> {
    let n = name.to_ascii_lowercase();
    let plain = |vk: VIRTUAL_KEY| {
        Some(Key {
            vk: vk.0,
            extended: false,
        })
    };
    let ext = |vk: VIRTUAL_KEY| {
        Some(Key {
            vk: vk.0,
            extended: true,
        })
    };
    if let [c] = n.as_bytes() {
        if c.is_ascii_alphanumeric() {
            return Some(Key {
                vk: u16::from(c.to_ascii_uppercase()),
                extended: false,
            });
        }
    }
    if let Some(num) = n.strip_prefix('f').and_then(|s| s.parse::<u16>().ok()) {
        return (1..=24).contains(&num).then(|| Key {
            vk: VK_F1.0 + num - 1,
            extended: false,
        });
    }
    if let Some(num) = n.strip_prefix("numpad").and_then(|s| s.parse::<u16>().ok()) {
        return (num <= 9).then(|| Key {
            vk: VK_NUMPAD0.0 + num,
            extended: false,
        });
    }
    match n.as_str() {
        "ctrl" | "control" | "leftctrl" => plain(VK_LCONTROL),
        "rightctrl" => ext(VK_RCONTROL),
        "shift" | "leftshift" => plain(VK_LSHIFT),
        "rightshift" => plain(VK_RSHIFT),
        "alt" | "leftalt" => plain(VK_LMENU),
        "rightalt" => ext(VK_RMENU),
        "win" | "meta" | "leftwin" => ext(VK_LWIN),
        "rightwin" => ext(VK_RWIN),
        "up" => ext(VK_UP),
        "down" => ext(VK_DOWN),
        "left" => ext(VK_LEFT),
        "right" => ext(VK_RIGHT),
        "home" => ext(VK_HOME),
        "end" => ext(VK_END),
        "pageup" => ext(VK_PRIOR),
        "pagedown" => ext(VK_NEXT),
        "insert" => ext(VK_INSERT),
        "delete" => ext(VK_DELETE),
        "enter" => plain(VK_RETURN),
        "escape" | "esc" => plain(VK_ESCAPE),
        "tab" => plain(VK_TAB),
        "space" => plain(VK_SPACE),
        "backspace" => plain(VK_BACK),
        "capslock" => plain(VK_CAPITAL),
        "printscreen" => ext(VK_SNAPSHOT),
        "pause" => plain(VK_PAUSE),
        "menu" => ext(VK_APPS),
        "numlock" => plain(VK_NUMLOCK),
        "scrolllock" => plain(VK_SCROLL),
        "minus" => plain(VK_OEM_MINUS),
        "equals" => plain(VK_OEM_PLUS),
        "comma" => plain(VK_OEM_COMMA),
        "period" => plain(VK_OEM_PERIOD),
        "slash" => plain(VK_OEM_2),
        "backslash" => plain(VK_OEM_5),
        "semicolon" => plain(VK_OEM_1),
        "quote" => plain(VK_OEM_7),
        "backquote" => plain(VK_OEM_3),
        "leftbracket" => plain(VK_OEM_4),
        "rightbracket" => plain(VK_OEM_6),
        "multiply" => plain(VK_MULTIPLY),
        "add" => plain(VK_ADD),
        "subtract" => plain(VK_SUBTRACT),
        "decimal" => plain(VK_DECIMAL),
        "divide" => ext(VK_DIVIDE),
        "playpause" => ext(VK_MEDIA_PLAY_PAUSE),
        "nexttrack" => ext(VK_MEDIA_NEXT_TRACK),
        "prevtrack" => ext(VK_MEDIA_PREV_TRACK),
        "stop" => ext(VK_MEDIA_STOP),
        "volumeup" => ext(VK_VOLUME_UP),
        "volumedown" => ext(VK_VOLUME_DOWN),
        "mute" => ext(VK_VOLUME_MUTE),
        _ => None,
    }
}

/// One thing to be injected, before it becomes a Win32 structure.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Raw {
    Move(i32, i32),
    /// An absolute place, as Windows counts it over the whole desktop: 0 to 65535 each way.
    To(i32, i32),
    Button(Button, bool),
    /// Vertical wheel units; positive is away from the user.
    Wheel(i32),
    /// Horizontal wheel units; positive is right.
    HWheel(i32),
    Key(Key, bool),
    /// One UTF-16 unit, down or up.
    Unit(u16, bool),
    /// A key of the layout in use in the program in front: virtual key and scan code.
    Typed(u16, u16, bool),
}

/// A key nothing listens to. Tapped before Alt or Win comes up alone, it keeps the menu or Start closed.
const MASK: Key = Key { vk: 0xE8, extended: false };

/// How a layout makes a character: the key, and with which of Shift (1), Ctrl (2) and Alt (4).
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
struct Way {
    vk: u16,
    scan: u16,
    with: u8,
}

fn is_one(k: &Key, of: [VIRTUAL_KEY; 2]) -> bool {
    of.iter().any(|vk| vk.0 == k.vk)
}

/// Each character as the key that makes it. What is held stays held; what the character needs beyond it goes down
/// for that character alone. `find` is asked with whether Caps Lock matters: with Ctrl, Alt or Win it does not.
fn char_events(text: &str, held: &[Key], find: impl Fn(char, bool) -> Option<Way>) -> Vec<Raw> {
    let holds = |of| held.iter().any(|k| is_one(k, of));
    let (ctrl, alt) = (holds([VK_LCONTROL, VK_RCONTROL]), holds([VK_LMENU, VK_RMENU]));
    let shortcut = ctrl || alt || holds([VK_LWIN, VK_RWIN]);
    let shift = holds([VK_LSHIFT, VK_RSHIFT]);
    let mut out = Vec::new();
    let text = text.replace("\r\n", "\n");
    for c in text.chars() {
        let way = if c.is_control() { None } else { find(c, !shortcut) };
        let Some(way) = way else {
            out.extend(text_events(c.encode_utf8(&mut [0; 4])));
            continue;
        };
        let add: Vec<Key> = [("leftshift", 1, shift), ("leftctrl", 2, ctrl), ("rightalt", 4, alt)]
            .into_iter()
            .filter(|(_, bit, down)| way.with & bit != 0 && !down)
            .filter_map(|(name, ..)| key_from_name(name))
            .collect();
        out.extend(add.iter().map(|k| Raw::Key(*k, true)));
        out.extend([Raw::Typed(way.vk, way.scan, true), Raw::Typed(way.vk, way.scan, false)]);
        out.extend(add.iter().rev().map(|k| Raw::Key(*k, false)));
    }
    out
}

/// How `layout` makes `c`, if one press does. An accent that waits for a letter does not count.
fn way_of(c: char, layout: HKL, caps: Option<bool>) -> Option<Way> {
    let mut units = [0u16; 2];
    let [unit] = *c.encode_utf16(&mut units) else { return None };
    // SAFETY: these only ask, with buffers of the sizes given.
    unsafe {
        let found = VkKeyScanExW(unit, layout);
        let (vk, with) = (found as u16 & 0xFF, (found >> 8) as u8);
        if found == -1 || with & !7 != 0 {
            return None;
        }
        let scan = MapVirtualKeyExW(u32::from(vk), MAPVK_VK_TO_VSC, Some(layout));
        let makes = |with: u8, caps: bool| {
            let mut keys = [0u8; 256];
            for (bit, vk) in [(1, VK_SHIFT), (2, VK_CONTROL), (4, VK_MENU)] {
                keys[vk.0 as usize] = if with & bit != 0 { 0x80 } else { 0 };
            }
            keys[VK_CAPITAL.0 as usize] = u8::from(caps);
            let mut made = [0u16; 8];
            // 4: leave the keyboard's own state alone, as an accent waiting for its letter.
            ToUnicodeEx(u32::from(vk), scan, &keys, &mut made, 4, Some(layout)) == 1 && made[0] == unit
        };
        let way = |with| Way { vk, scan: scan as u16, with };
        match caps {
            // A shortcut goes by the key, not by what it writes.
            None => makes(with, false).then(|| way(with)),
            // Caps Lock turns Shift around for some keys; the layout knows which.
            Some(caps) => [with, with ^ 1].into_iter().find(|w| makes(*w, caps)).map(way),
        }
    }
}

/// The layout of the program in front, which is the one that reads the keys.
fn layout_in_front() -> HKL {
    // SAFETY: only asks. Thread 0 is this one, for when nothing is in front.
    unsafe { GetKeyboardLayout(GetWindowThreadProcessId(GetForegroundWindow(), None)) }
}

/// Turns text into events. Line breaks become Enter and tabs become Tab, since
/// many programs ignore them as characters; other control codes are dropped.
fn text_events(text: &str) -> Vec<Raw> {
    let mut out = Vec::new();
    let text = text.replace("\r\n", "\n");
    for c in text.chars() {
        let named = match c {
            '\n' | '\r' => key_from_name("enter"),
            '\t' => key_from_name("tab"),
            '\u{8}' => key_from_name("backspace"),
            _ => None,
        };
        if let Some(k) = named {
            out.extend([Raw::Key(k, true), Raw::Key(k, false)]);
        } else if !c.is_control() {
            let mut buf = [0u16; 2];
            for &u in c.encode_utf16(&mut buf).iter() {
                out.extend([Raw::Unit(u, true), Raw::Unit(u, false)]);
            }
        }
    }
    out
}

/// What is down, in the order it was pressed.
#[derive(Default)]
struct Held {
    buttons: Vec<Button>,
    keys: Vec<Key>,
}

impl Held {
    fn note(&mut self, ev: Raw) {
        fn set<T: PartialEq>(v: &mut Vec<T>, item: T, down: bool) {
            v.retain(|x| *x != item);
            if down {
                v.push(item);
            }
        }
        match ev {
            Raw::Button(b, down) => set(&mut self.buttons, b, down),
            Raw::Key(k, down) => set(&mut self.keys, k, down),
            Raw::Typed(vk, _, down) => set(&mut self.keys, Key { vk, extended: false }, down),
            _ => {}
        }
    }

    /// Releases for everything held, newest first. Nobody let go here, so no menu and no Start may open.
    fn releases(&self) -> Vec<Raw> {
        let buttons = self.buttons.iter().rev().map(|&b| Raw::Button(b, false));
        let keys = self.keys.iter().rev().map(|&k| Raw::Key(k, false));
        let menu = |k: &Key| is_one(k, [VK_LMENU, VK_RMENU]) || is_one(k, [VK_LWIN, VK_RWIN]);
        let mask = if self.keys.iter().any(menu) { vec![Raw::Key(MASK, true), Raw::Key(MASK, false)] } else { vec![] };
        buttons.chain(mask).chain(keys).collect()
    }
}

fn mouse(dx: i32, dy: i32, data: i32, flags: MOUSE_EVENT_FLAGS) -> INPUT {
    INPUT {
        r#type: INPUT_MOUSE,
        Anonymous: INPUT_0 {
            mi: MOUSEINPUT {
                dx,
                dy,
                mouseData: data as u32,
                dwFlags: flags,
                time: 0,
                dwExtraInfo: 0,
            },
        },
    }
}

fn keyboard(vk: u16, scan: u16, flags: KEYBD_EVENT_FLAGS) -> INPUT {
    INPUT {
        r#type: INPUT_KEYBOARD,
        Anonymous: INPUT_0 {
            ki: KEYBDINPUT {
                wVk: VIRTUAL_KEY(vk),
                wScan: scan,
                dwFlags: flags,
                time: 0,
                dwExtraInfo: 0,
            },
        },
    }
}

fn to_input(ev: Raw) -> INPUT {
    let up = |down: bool| {
        if down {
            KEYBD_EVENT_FLAGS(0)
        } else {
            KEYEVENTF_KEYUP
        }
    };
    match ev {
        Raw::Move(dx, dy) => mouse(dx, dy, 0, MOUSEEVENTF_MOVE),
        Raw::To(x, y) => mouse(
            x,
            y,
            0,
            MOUSEEVENTF_MOVE | MOUSEEVENTF_ABSOLUTE | MOUSEEVENTF_VIRTUALDESK,
        ),
        Raw::Wheel(n) => mouse(0, 0, n, MOUSEEVENTF_WHEEL),
        Raw::HWheel(n) => mouse(0, 0, n, MOUSEEVENTF_HWHEEL),
        Raw::Button(b, down) => {
            let (d, u, data) = match b {
                Button::Left => (MOUSEEVENTF_LEFTDOWN, MOUSEEVENTF_LEFTUP, 0),
                Button::Right => (MOUSEEVENTF_RIGHTDOWN, MOUSEEVENTF_RIGHTUP, 0),
                Button::Middle => (MOUSEEVENTF_MIDDLEDOWN, MOUSEEVENTF_MIDDLEUP, 0),
                // XBUTTON1 and XBUTTON2.
                Button::Back => (MOUSEEVENTF_XDOWN, MOUSEEVENTF_XUP, 1),
                Button::Forward => (MOUSEEVENTF_XDOWN, MOUSEEVENTF_XUP, 2),
            };
            mouse(0, 0, data, if down { d } else { u })
        }
        Raw::Key(k, down) => {
            let scan = unsafe { MapVirtualKeyW(u32::from(k.vk), MAPVK_VK_TO_VSC) } as u16;
            let ext = if k.extended {
                KEYEVENTF_EXTENDEDKEY
            } else {
                KEYBD_EVENT_FLAGS(0)
            };
            keyboard(k.vk, scan, up(down) | ext)
        }
        Raw::Typed(vk, scan, down) => keyboard(vk, scan, up(down)),
        Raw::Unit(u, down) => keyboard(0, u, up(down) | KEYEVENTF_UNICODE),
    }
}

/// Windows' 0 to 65535 for pixel `p` counted from the desktop's left or top edge, `size` pixels long. It names the
/// pixel's middle, so Windows' rounding lands on it.
fn normalized(p: i32, size: i32) -> i32 {
    let size = i64::from(size.max(1));
    let p = i64::from(p).clamp(0, size - 1);
    ((p * 65536 + 32768) / size) as i32
}

/// Left, top, width and height of the whole desktop in real pixels, whatever the scaling.
fn desktop() -> (i32, i32, i32, i32) {
    // SAFETY: reads only; the thread's awareness is put back.
    unsafe {
        let before = SetThreadDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
        let at = (
            GetSystemMetrics(SM_XVIRTUALSCREEN),
            GetSystemMetrics(SM_YVIRTUALSCREEN),
            GetSystemMetrics(SM_CXVIRTUALSCREEN),
            GetSystemMetrics(SM_CYVIRTUALSCREEN),
        );
        SetThreadDpiAwarenessContext(before);
        at
    }
}

/// The virtual pointer and keyboard.
#[derive(Default)]
pub struct Input {
    held: Held,
}

impl Input {
    pub fn new() -> Self {
        Self::default()
    }

    /// Moves the pointer by this many mickeys (Windows' own speed and
    /// acceleration settings apply).
    pub fn move_by(&mut self, dx: i32, dy: i32) -> Result<()> {
        self.send(&[Raw::Move(dx, dy)])
    }

    /// Puts the pointer at this pixel of the desktop, in real pixels (below 0 left of or above the main screen).
    pub fn move_to(&mut self, x: i32, y: i32) -> Result<()> {
        let (left, top, width, height) = desktop();
        self.send(&[Raw::To(
            normalized(x - left, width),
            normalized(y - top, height),
        )])
    }

    /// Presses or releases a mouse button.
    pub fn button(&mut self, button: Button, down: bool) -> Result<()> {
        self.send(&[Raw::Button(button, down)])
    }

    /// Scrolls. 120 units is one wheel notch; positive `dx` is right and
    /// positive `dy` is up (away from the user).
    pub fn scroll(&mut self, dx: i32, dy: i32) -> Result<()> {
        let mut ev = Vec::new();
        if dy != 0 {
            ev.push(Raw::Wheel(dy));
        }
        if dx != 0 {
            ev.push(Raw::HWheel(dx));
        }
        self.send(&ev)
    }

    /// Presses or releases a key named as in [`key_from_name`].
    pub fn key(&mut self, name: &str, down: bool) -> Result<()> {
        let k =
            key_from_name(name).ok_or_else(|| Error::Invalid(format!("unknown key: {name}")))?;
        self.send(&[Raw::Key(k, down)])
    }

    /// Types any Unicode text, independent of the keyboard layout.
    pub fn type_text(&mut self, text: &str) -> Result<()> {
        self.send(&text_events(text))
    }

    /// Types each character as a key press of the layout in use in front, on top of what is held, so that programs see
    /// keys and shortcuts work. Only what that layout cannot make comes as [`Input::type_text`] does it.
    pub fn chars(&mut self, text: &str) -> Result<()> {
        let layout = layout_in_front();
        // SAFETY: only asks.
        let caps = unsafe { GetKeyState(i32::from(VK_CAPITAL.0)) } & 1 != 0;
        let events = char_events(text, &self.held.keys, |c, matters| way_of(c, layout, matters.then_some(caps)));
        self.send(&events)
    }

    /// One tap of a key nothing listens to.
    pub fn mask(&mut self) -> Result<()> {
        self.send(&[Raw::Key(MASK, true), Raw::Key(MASK, false)])
    }

    /// Input that does nothing, so that this process is the one that sent the last: a move by nothing, or a mask tap.
    pub fn nudge(&mut self, strong: bool) -> Result<()> {
        if strong { self.mask() } else { self.send(&[Raw::Move(0, 0)]) }
    }

    /// True when no button or key is held.
    pub fn is_idle(&self) -> bool {
        self.held.buttons.is_empty() && self.held.keys.is_empty()
    }

    /// Lets go of everything still held.
    pub fn release_all(&mut self) -> Result<()> {
        let ev = self.held.releases();
        self.send(&ev)
    }

    fn send(&mut self, events: &[Raw]) -> Result<()> {
        if events.is_empty() {
            return Ok(());
        }
        let inputs: Vec<INPUT> = events.iter().map(|&e| to_input(e)).collect();
        let sent = unsafe { SendInput(&inputs, std::mem::size_of::<INPUT>() as i32) } as usize;
        // Remember exactly what got through, so a partial send can be undone.
        for &e in events.iter().take(sent) {
            self.held.note(e);
        }
        if sent < inputs.len() {
            return Err(windows::core::Error::from_thread().into());
        }
        Ok(())
    }
}

impl Drop for Input {
    fn drop(&mut self) {
        let _ = self.release_all();
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn key_names() {
        assert_eq!(
            key_from_name("A"),
            Some(Key {
                vk: 0x41,
                extended: false
            })
        );
        assert_eq!(key_from_name("7").map(|k| k.vk), Some(0x37));
        assert_eq!(key_from_name("f").map(|k| k.vk), Some(0x46));
        assert_eq!(key_from_name("F12").map(|k| k.vk), Some(VK_F12.0));
        assert!(key_from_name("left").is_some_and(|k| k.extended));
        assert!(key_from_name("playpause").is_some());
        for bad in ["f0", "f25", "numpad10", "", "é", "banana"] {
            assert_eq!(key_from_name(bad), None, "{bad}");
        }
    }

    #[test]
    fn text_uses_surrogates_and_enter() {
        assert_eq!(text_events("😀").len(), 4);
        let enter = key_from_name("enter").unwrap();
        assert_eq!(
            text_events("\r\n"),
            vec![Raw::Key(enter, true), Raw::Key(enter, false)]
        );
        assert!(text_events("\u{1}").is_empty());
    }

    #[test]
    fn held_is_tracked_and_released_newest_first() {
        let ctrl = key_from_name("ctrl").unwrap();
        let c = key_from_name("c").unwrap();
        let mut h = Held::default();
        for e in [
            Raw::Key(ctrl, true),
            Raw::Key(c, true),
            Raw::Key(c, true),
            Raw::Button(Button::Left, true),
        ] {
            h.note(e);
        }
        assert_eq!(
            h.releases(),
            vec![
                Raw::Button(Button::Left, false),
                Raw::Key(c, false),
                Raw::Key(ctrl, false)
            ]
        );
        for e in h.releases() {
            h.note(e);
        }
        assert!(h.releases().is_empty());
    }

    /// A layout made up for the tests: small letters plain, capitals and "!" with Shift, "@" with AltGr.
    fn made_up(c: char, caps: bool) -> Option<Way> {
        let way = |c: char, with| Some(Way { vk: c.to_ascii_uppercase() as u16, scan: 1, with });
        match c {
            'a'..='z' => way(c, 0),
            'A'..='Z' => way(c, if caps { 1 } else { 0 }),
            '!' => way('1', 1),
            '@' => way('Q', 6),
            _ => None,
        }
    }

    fn names(events: &[Raw]) -> String {
        let mark = |down| if down { '+' } else { '-' };
        let word = |e: &Raw| match e {
            Raw::Key(k, down) => format!("{}{:x}", mark(*down), k.vk),
            Raw::Typed(vk, _, down) => format!("{}{}", mark(*down), *vk as u8 as char),
            Raw::Unit(u, down) => format!("{}u{u:x}", mark(*down)),
            _ => "?".into(),
        };
        events.iter().map(word).collect::<Vec<_>>().join(" ")
    }

    #[test]
    fn a_character_is_the_key_that_makes_it() {
        let ev = |text, held: &[&str]| {
            let held: Vec<Key> = held.iter().map(|n| key_from_name(n).unwrap()).collect();
            names(&char_events(text, &held, made_up))
        };
        assert_eq!(ev("a!b", &[]), "+A -A +a0 +1 -1 -a0 +B -B");
        assert_eq!(ev("@", &[]), "+a2 +a5 +Q -Q -a5 -a2");
        // Held keys are never let go of, and never pressed again.
        assert_eq!(ev("v", &["ctrl"]), "+V -V");
        assert_eq!(ev("!", &["rightshift"]), "+1 -1");
        assert_eq!(ev("@", &["ctrl"]), "+a5 +Q -Q -a5");
        // With Ctrl held Caps Lock is not asked for.
        assert_eq!((ev("B", &["ctrl"]), ev("B", &[])), ("+B -B".into(), "+a0 +B -B -a0".into()));
        // Not on this layout: as text. A line break is Enter.
        assert_eq!(ev("é\r\n", &[]), "+ue9 -ue9 +d -d");
        assert_eq!(ev("\u{1F600}", &[]).matches("+u").count(), 2);
    }

    #[test]
    fn what_a_real_layout_says_makes_the_character_again() {
        // SAFETY: only asks which layout this thread has.
        let layout = unsafe { GetKeyboardLayout(0) };
        for caps in [None, Some(false), Some(true)] {
            let (space, digit) = (way_of(' ', layout, caps), way_of('1', layout, caps));
            assert_eq!(space.map(|w| w.vk), Some(VK_SPACE.0));
            assert!(digit.is_some());
        }
        assert_eq!(way_of('\u{1F600}', layout, None), None);
        assert_eq!(way_of('\u{4E2D}', layout, None), None);
        if let (Some(on), Some(off)) = (way_of('e', layout, Some(true)), way_of('e', layout, Some(false))) {
            assert_eq!((on.vk, on.with), (off.vk, off.with ^ 1), "Caps Lock turns Shift around");
        }
    }

    #[test]
    fn a_held_alt_or_win_is_masked_when_nobody_let_go() {
        for name in ["alt", "rightalt", "win", "rightwin"] {
            let mut h = Held::default();
            let k = key_from_name(name).unwrap();
            h.note(Raw::Key(k, true));
            assert_eq!(h.releases(), [Raw::Key(MASK, true), Raw::Key(MASK, false), Raw::Key(k, false)]);
        }
    }

    #[test]
    fn num_lock_is_what_windows_says() {
        // Microsoft's pages disagree on whether it is an extended key; this table is what its own keyboards use.
        // SAFETY: only asks.
        let scan = unsafe { MapVirtualKeyW(u32::from(VK_NUMLOCK.0), MAPVK_VK_TO_VSC_EX) };
        assert_eq!(key_from_name("numlock").unwrap().extended, scan >> 8 != 0, "{scan:x}");
    }

    #[test]
    fn every_pixel_is_named_exactly() {
        for size in [1366, 2880, 4800] {
            for p in 0..size {
                // Windows turns the number back like this.
                assert_eq!(normalized(p, size) * size / 65536, p, "{p} of {size}");
            }
        }
    }

    #[test]
    #[ignore = "moves the real pointer and presses Shift"]
    fn real_input() {
        let mut i = Input::new();
        i.move_by(10, 0).unwrap();
        i.move_by(-10, 0).unwrap();
        i.key("shift", true).unwrap();
        i.release_all().unwrap();
        assert!(i.is_idle());
    }

    #[test]
    #[ignore = "types into whatever is in front"]
    fn real_typing() {
        let mut i = Input::new();
        i.type_text("Joy Portal é 😀").unwrap();
        i.scroll(0, -120).unwrap();
        i.scroll(0, 120).unwrap();
    }
}
