//! Real controllers plugged into this computer: what is there, what is pressed, and a map from its buttons to pad
//! controls that goes with it. A mapped control's keys are down while the button is; everything comes up when the
//! controller goes, its map or a pad changes, another program comes to the front, or the app closes.

use std::{
    collections::HashMap,
    fs,
    sync::{Arc, atomic::Ordering},
    thread::JoinHandle,
    time::Duration,
};

use joyportal_link::lock;
use serde_json::{Map, Value, json};

use crate::{
    core::{Inner, unhex},
    host::Input,
};

/// The buttons by name, in XInput's bit order; `lt` and `rt` are the triggers past half way.
const BUTTONS: [(&str, u32); 16] = [
    ("up", 0),
    ("down", 1),
    ("left", 2),
    ("right", 3),
    ("start", 4),
    ("back", 5),
    ("ls", 6),
    ("rs", 7),
    ("lb", 8),
    ("rb", 9),
    ("a", 12),
    ("b", 13),
    ("x", 14),
    ("y", 15),
    ("lt", 16),
    ("rt", 17),
];
const CONTROLLERS_MAX: usize = 16;
const FILE: &str = "controller_maps.json";

/// A controller as the shell sees it now.
#[derive(Clone, Default, Debug)]
pub struct Controller {
    /// The same for the same controller again, as far as the system can tell.
    pub key: String,
    /// What to call it.
    pub name: String,
    /// Bits as XInput has them.
    pub buttons: u16,
    /// Sticks (left x, y, right x, y) -1 to 1, then the triggers 0 to 1.
    pub axes: [f32; 6],
}

#[derive(Default)]
pub(crate) struct Hub {
    /// Last seen, with the buttons as bits (triggers at 16 and 17).
    seen: HashMap<String, (Controller, u32)>,
    /// By controller: button name to `{pad, part}`.
    maps: Map<String, Value>,
    /// Keys held for a button of a controller.
    held: HashMap<(String, u32), Vec<u16>>,
    work: Option<JoinHandle<()>>,
}

fn bits(c: &Controller) -> u32 {
    let trigger = |i: usize| u32::from(c.axes[i] > 0.5);
    u32::from(c.buttons) | trigger(4) << 16 | trigger(5) << 17
}

fn key(inner: &Inner, usage: u16, down: bool) {
    let _ = inner.host.input(&Input::Key { usage, down });
}

/// Let go of all that controllers hold down here.
pub(crate) fn release(inner: &Inner) {
    let held: Vec<Vec<u16>> = lock(&inner.hub).held.drain().map(|(_, k)| k).collect();
    for keys in held {
        for usage in keys.into_iter().rev() {
            key(inner, usage, false);
        }
    }
}

/// A mapped button went down. What types, deletes or sends still waits for `pad_allow`.
fn press(inner: &Inner, who: &str, bit: u32, name: &str) {
    let target = lock(&inner.hub).maps.get(who).map(|m| m[name].clone()).unwrap_or_default();
    let (Some(pad), Some(part)) = (target["pad"].as_str(), target["part"].as_u64()) else {
        return;
    };
    let Ok(runs) = crate::pads::run(inner, pad, part, "steps", None) else {
        inner.emit("controller", json!({"key": who, "refused": name}));
        return;
    };
    let events: Vec<&Value> = runs.iter().flat_map(|r| &r.0).collect();
    let usage = |e: &Value| e["k"].as_u64().and_then(|k| u16::try_from(k).ok());
    // One chord stays down with the button: everything it presses is let go only at its end.
    let downs = events.iter().take_while(|e| e["t"] == "key" && e["down"] == true).count();
    let one_chord = downs > 0 && events.len() == 2 * downs && events[downs..].iter().all(|e| e["down"] == false);
    if one_chord {
        let keys: Vec<u16> = events[..downs].iter().filter_map(|e| usage(e)).collect();
        for k in &keys {
            key(inner, *k, true);
        }
        lock(&inner.hub).held.insert((who.to_owned(), bit), keys);
        return;
    }
    // Longer runs are done at once; their pauses are left out, so that nothing here waits.
    for e in events {
        match e["t"].as_str() {
            Some("key") => {
                if let Some(k) = usage(e) {
                    key(inner, k, e["down"] == true);
                }
            }
            Some("text") => {
                let _ = inner.host.input(&Input::Text(e["s"].as_str().unwrap_or_default().to_owned()));
            }
            Some("scroll") => {
                let dy = e["dy"].as_i64().unwrap_or_default() as i32;
                let _ = inner.host.input(&Input::Scroll { dx: 0, dy });
            }
            _ => {}
        }
    }
}

/// One look: tell what changed and do what is mapped. False when nothing is plugged in.
fn look(inner: &Inner) -> bool {
    let now = inner.host.controllers().unwrap_or_default();
    // His own window is where controllers are set up: nothing runs for them there.
    let own = !now.is_empty() && inner.host.own_in_front();
    if own {
        release(inner);
    }
    let mut events = Vec::new();
    let mut pressed = Vec::new();
    let mut let_go = Vec::new();
    {
        let mut hub = lock(&inner.hub);
        let gone: Vec<String> = hub.seen.keys().filter(|k| !now.iter().any(|c| c.key == **k)).cloned().collect();
        for who in gone {
            hub.seen.remove(&who);
            let held: Vec<(String, u32)> = hub.held.keys().filter(|h| h.0 == who).cloned().collect();
            let_go.extend(held.iter().filter_map(|h| hub.held.remove(h)));
            events.push(json!({"key": who, "on": false}));
        }
        for c in &now {
            let new = bits(c);
            let (old, old_bits) = match hub.seen.get(&c.key) {
                Some(s) => s.clone(),
                None => {
                    events.push(json!({"key": c.key, "name": c.name, "on": true}));
                    // What is down as it arrives does nothing.
                    hub.seen.insert(c.key.clone(), (c.clone(), new));
                    continue;
                }
            };
            for (name, bit) in BUTTONS {
                let (was, is) = (old_bits >> bit & 1, new >> bit & 1);
                if was == is {
                    continue;
                }
                events.push(json!({"key": c.key, "button": name, "down": is == 1}));
                if is == 1 {
                    pressed.push((c.key.clone(), bit, name));
                } else {
                    let_go.extend(hub.held.remove(&(c.key.clone(), bit)));
                }
            }
            let moved = old.axes.iter().zip(c.axes).any(|(a, b)| (a - b).abs() > 0.05);
            if moved {
                events.push(json!({"key": c.key, "axes": c.axes}));
            }
            let mut keep = c.clone();
            if !moved {
                keep.axes = old.axes;
            }
            hub.seen.insert(c.key.clone(), (keep, new));
        }
    }
    for keys in let_go {
        for usage in keys.into_iter().rev() {
            key(inner, usage, false);
        }
    }
    for (who, bit, name) in pressed.into_iter().filter(|_| !own) {
        press(inner, &who, bit, name);
    }
    for e in events {
        inner.emit("controller", e);
    }
    !now.is_empty()
}

/// Read the maps and, on a device that has controllers, watch them.
pub(crate) fn start(inner: &Arc<Inner>) {
    let maps = fs::read(inner.data_dir.join(FILE)).ok().and_then(|b| serde_json::from_slice(&b).ok());
    lock(&inner.hub).maps = maps.unwrap_or_default();
    if inner.host.controllers().is_none() {
        return;
    }
    let weak = inner.clone();
    let work = std::thread::spawn(move || {
        while !weak.stop.load(Ordering::SeqCst) {
            let any = look(&weak);
            std::thread::sleep(Duration::from_millis(if any { 8 } else { 500 }));
        }
        release(&weak);
    });
    lock(&inner.hub).work = Some(work);
}

pub(crate) fn shut_down(inner: &Inner) {
    let work = lock(&inner.hub).work.take();
    if let Some(work) = work {
        let _ = work.join();
    }
}

/// What is plugged in, and the maps.
pub(crate) fn list(inner: &Inner) -> Value {
    let hub = lock(&inner.hub);
    let there: Vec<Value> = hub.seen.values().map(|(c, _)| json!({"key": c.key, "name": c.name})).collect();
    json!({"controllers": there, "maps": hub.maps})
}

/// Set the map of one controller; an empty one takes it away.
pub(crate) fn map(inner: &Inner, who: &str, map: &Value) -> Result<Value, String> {
    let bad = || "That is not a map for a controller.".to_owned();
    let given = map.as_object().filter(|m| m.len() <= BUTTONS.len() && who.len() <= 64).ok_or_else(bad)?;
    let mut clean = Map::new();
    for (button, to) in given {
        let pad = to["pad"].as_str().filter(|p| unhex::<16>(p).is_some());
        let part = to["part"].as_u64().filter(|p| *p < 48);
        let (true, Some(pad), Some(part)) = (BUTTONS.iter().any(|b| b.0 == button), pad, part) else {
            return Err(bad());
        };
        clean.insert(button.clone(), json!({"pad": pad, "part": part}));
    }
    release(inner);
    let mut hub = lock(&inner.hub);
    if clean.is_empty() {
        hub.maps.remove(who);
    } else if hub.maps.len() < CONTROLLERS_MAX || hub.maps.contains_key(who) {
        hub.maps.insert(who.to_owned(), clean.into());
    } else {
        return Err("There is no room for more controllers.".into());
    }
    fs::write(inner.data_dir.join(FILE), json!(hub.maps).to_string()).map_err(|_| "The map could not be saved.")?;
    Ok(json!({}))
}
