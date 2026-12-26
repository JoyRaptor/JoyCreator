//! Key names, as `win-host` spells them, and their USB usage numbers.

const NAMED: &[(u16, &str)] = &[
    (0x28, "enter"),
    (0x29, "escape"),
    (0x2A, "backspace"),
    (0x2B, "tab"),
    (0x2C, "space"),
    (0x2D, "minus"),
    (0x2E, "equals"),
    (0x2F, "leftbracket"),
    (0x30, "rightbracket"),
    (0x31, "backslash"),
    (0x33, "semicolon"),
    (0x34, "quote"),
    (0x35, "backquote"),
    (0x36, "comma"),
    (0x37, "period"),
    (0x38, "slash"),
    (0x39, "capslock"),
    (0x46, "printscreen"),
    (0x47, "scrolllock"),
    (0x48, "pause"),
    (0x49, "insert"),
    (0x4A, "home"),
    (0x4B, "pageup"),
    (0x4C, "delete"),
    (0x4D, "end"),
    (0x4E, "pagedown"),
    (0x4F, "right"),
    (0x50, "left"),
    (0x51, "down"),
    (0x52, "up"),
    (0x53, "numlock"),
    (0x54, "divide"),
    (0x55, "multiply"),
    (0x56, "subtract"),
    (0x57, "add"),
    (0x63, "decimal"),
    (0x65, "menu"),
    (0xE0, "ctrl"),
    (0xE1, "shift"),
    (0xE2, "alt"),
    (0xE3, "win"),
    (0xE4, "rightctrl"),
    (0xE5, "rightshift"),
    (0xE6, "rightalt"),
    (0xE7, "rightwin"),
];

/// The name of a key, or `None` for a key without one.
pub fn key_name(usage: u16) -> Option<String> {
    let run = |first: u16, n: u16| (usage >= first && usage < first + n).then(|| usage - first);
    if let Some(i) = run(0x04, 26) {
        return Some(char::from(b'a' + i as u8).to_string());
    }
    if let Some(i) = run(0x1E, 10) {
        return Some(((i + 1) % 10).to_string());
    }
    if let Some(i) = run(0x3A, 12) {
        return Some(format!("f{}", i + 1));
    }
    if let Some(i) = run(0x68, 12) {
        return Some(format!("f{}", i + 13));
    }
    if let Some(i) = run(0x59, 10) {
        return Some(format!("numpad{}", (i + 1) % 10));
    }
    NAMED
        .iter()
        .find(|(u, _)| *u == usage)
        .map(|(_, n)| (*n).to_owned())
}

/// The usage number of a named key.
pub(crate) fn key_usage(name: &str) -> Option<u16> {
    let name = name.to_ascii_lowercase();
    // The short names the pad page writes.
    let name = match name.as_str() {
        "rctrl" => "rightctrl",
        "rshift" => "rightshift",
        "ralt" => "rightalt",
        "rwin" => "rightwin",
        "print" => "printscreen",
        _ => &name,
    };
    (0x04..=0xE7).find(|u| key_name(*u).as_deref() == Some(name))
}
