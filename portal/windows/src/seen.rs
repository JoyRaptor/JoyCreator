//! When to say that another device sees this screen or hears this sound. Its owner's own devices get a line that goes away by itself and
//! never takes the keyboard; the big window coming up at every reconnect was in his way. Anybody else still brings the window up.

use serde_json::Value;
use std::collections::HashMap;
use std::time::{Duration, Instant};

/// The same device coming back within this long is not news.
const QUIET: Duration = Duration::from_secs(300);

#[derive(Debug, PartialEq)]
pub enum Tell {
    /// A line for a moment, and whose color it has.
    Line(String, String),
    /// Not one of the owner's devices: the window itself.
    Window,
}

/// Who was last here, and for what: (device, whether it listened).
#[derive(Default)]
pub struct Seen(HashMap<(String, bool), Instant>);

impl Seen {
    /// Takes the engine's `watched` and `listened`; `None` when there is nothing to say.
    pub fn take(&mut self, event: &Value, now: Instant) -> Option<Tell> {
        let sound = match event["name"].as_str() {
            Some("watched") => false,
            Some("listened") => true,
            _ => return None,
        };
        let data = &event["data"];
        let id = data[if sound { "id" } else { "from" }].as_str().unwrap_or_default().to_owned();
        let last = self.0.insert((id.clone(), sound), now);
        if data["on"] != true || last.is_some_and(|t| now.duration_since(t) < QUIET) {
            return None;
        }
        if data["own"] != true {
            return Some(Tell::Window);
        }
        let who = data["name"].as_str().filter(|n| !n.is_empty()).unwrap_or("Another device");
        let what = if sound { "plays the sound of this PC." } else { "sees this screen." };
        Some(Tell::Line(format!("{who} {what}"), id))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn watched(on: bool, own: bool) -> Value {
        json!({"name": "watched", "data": {"from": "aa", "name": "Note", "on": on, "own": own}})
    }

    #[test]
    fn own_device_gets_one_line_however_often_it_reconnects() {
        let (mut seen, start) = (Seen::default(), Instant::now());
        let at = |s| start + Duration::from_secs(s);
        assert_eq!(seen.take(&watched(true, true), at(0)), Some(Tell::Line("Note sees this screen.".into(), "aa".into())));
        // An hour of watching with short breaks says nothing more: the end counts, not only the start.
        for s in [600, 1200, 3600] {
            assert_eq!(seen.take(&watched(false, true), at(s)), None);
            assert_eq!(seen.take(&watched(true, true), at(s + 2)), None);
        }
        assert_eq!(seen.take(&watched(false, true), at(3700)), None);
        assert!(matches!(seen.take(&watched(true, true), at(4100)), Some(Tell::Line(..))));
        // The sound is its own news.
        let sound = json!({"name": "listened", "data": {"id": "aa", "name": "Note", "on": true, "own": true}});
        assert_eq!(seen.take(&sound, at(4101)), Some(Tell::Line("Note plays the sound of this PC.".into(), "aa".into())));
    }

    #[test]
    fn anyone_else_brings_the_window_up() {
        let mut seen = Seen::default();
        assert_eq!(seen.take(&watched(true, false), Instant::now()), Some(Tell::Window));
        // An engine that does not say whose it is counts as a stranger.
        let unknown = json!({"name": "listened", "data": {"id": "bb", "on": true}});
        assert_eq!(seen.take(&unknown, Instant::now()), Some(Tell::Window));
        assert_eq!(seen.take(&json!({"name": "devices", "data": []}), Instant::now()), None);
    }
}
