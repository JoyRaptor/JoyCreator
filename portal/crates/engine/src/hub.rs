//! Real controllers plugged into this computer: what is there, what is pressed, and a map from its buttons to pad
//! controls that goes with it. A mapped control's keys are down while the button is; everything comes up when the
//! controller goes, its map or a pad changes, another program comes to the front, or the app closes.

use std::{
    collections::{HashMap, HashSet},
    fs,
    sync::{Arc, atomic::Ordering},
    thread::JoinHandle,
    time::{Duration, Instant},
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
/// Held this long, a button with `hold` does that instead.
const HOLD: Duration = Duration::from_millis(380);
/// A second press within this is a double.
const DOUBLE: Duration = Duration::from_millis(260);
/// A stick at rest may sit this far off the middle.
const DEAD: f32 = 0.2;
const STICKS: [&str; 2] = ["left", "right"];
/// The four ways of a stick, and the axis and sign of each.
const WAYS: [(&str, usize, f32); 4] = [("up", 1, 1.0), ("down", 1, -1.0), ("left", 0, -1.0), ("right", 0, 1.0)];
/// `held` numbers of the stick ways, after the buttons.
const WAY_BITS: u32 = 100;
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
    /// Buttons with `hold` or `double` whose meaning is not decided yet: when, and whether let go since.
    waiting: HashMap<(String, u32), (Instant, bool)>,
    /// Stick ways that are pushed. Kept through a release: the stick goes back to the middle before it counts again.
    tilted: HashSet<(String, u32)>,
    /// What mouse and wheel still owe of a whole step.
    rest: HashMap<(String, usize), (f32, f32)>,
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
    let held: Vec<Vec<u16>> = {
        let mut hub = lock(&inner.hub);
        hub.waiting.clear();
        hub.held.drain().map(|(_, k)| k).collect()
    };
    up(inner, held);
}

fn up(inner: &Inner, held: Vec<Vec<u16>>) {
    for keys in held {
        for usage in keys.into_iter().rev() {
            key(inner, usage, false);
        }
    }
}

fn target(inner: &Inner, who: &str, name: &str) -> Value {
    lock(&inner.hub).maps.get(who).map(|m| m[name].clone()).unwrap_or_default()
}

/// A mapped button went down. What types, deletes or sends still waits for `pad_allow`.
fn press(inner: &Inner, who: &str, bit: u32, name: &str, target: &Value, act: &str) {
    let (Some(pad), Some(part)) = (target["pad"].as_str(), target["part"].as_u64()) else {
        return;
    };
    let Ok(runs) = crate::pads::run(inner, pad, part, act, None) else {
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

/// Press and let go at once.
fn tap(inner: &Inner, who: &str, bit: u32, name: &str, target: &Value) {
    press(inner, who, bit, name, target, "steps");
    let held = lock(&inner.hub).held.remove(&(who.to_owned(), bit));
    up(inner, held.into_iter().collect());
}

/// A button with `hold` or `double` went down or up, or time passed (`edge` none).
fn wait(inner: &Inner, who: &str, bit: u32, name: &str, edge: Option<bool>) {
    let t = target(inner, who, name);
    let id = (who.to_owned(), bit);
    let waiting = lock(&inner.hub).waiting.get(&id).copied();
    let forget = || lock(&inner.hub).waiting.remove(&id);
    match (waiting, edge) {
        (None, Some(true)) => {
            lock(&inner.hub).waiting.insert(id.clone(), (Instant::now(), false));
        }
        (Some((_, true)), Some(true)) => {
            forget();
            press(inner, who, bit, name, &t["double"], "steps");
        }
        (Some((_, false)), Some(false)) => {
            if t["double"].is_null() {
                forget();
                tap(inner, who, bit, name, &t);
            } else {
                lock(&inner.hub).waiting.insert(id.clone(), (Instant::now(), true));
            }
        }
        (Some((since, false)), None) if !t["hold"].is_null() && since.elapsed() >= HOLD => {
            forget();
            press(inner, who, bit, name, &t["hold"], "steps");
        }
        (Some((since, true)), None) if since.elapsed() >= DOUBLE => {
            forget();
            tap(inner, who, bit, name, &t);
        }
        _ => {}
    }
}

/// One stick, as it stands now.
fn stick(inner: &Inner, c: &Controller, n: usize) {
    let t = target(inner, &c.key, "sticks")[STICKS[n]].clone();
    let at = [c.axes[n * 2], c.axes[n * 2 + 1]];
    let speed = |usual: f64| t["speed"].as_f64().unwrap_or(usual) as f32;
    match t["as"].as_str() {
        Some("keys") => {
            for (i, (act, axis, sign)) in WAYS.into_iter().enumerate() {
                let bit = WAY_BITS + (n * 4 + i) as u32;
                let id = (c.key.clone(), bit);
                let tilt = at[axis] * sign;
                let was = lock(&inner.hub).tilted.contains(&id);
                if !was && tilt > 0.5 {
                    lock(&inner.hub).tilted.insert(id);
                    press(inner, &c.key, bit, act, &t, act);
                } else if was && tilt < 0.4 {
                    let held = {
                        let mut hub = lock(&inner.hub);
                        hub.tilted.remove(&id);
                        hub.held.remove(&id)
                    };
                    up(inner, held.into_iter().collect());
                }
            }
        }
        Some(kind @ ("mouse" | "wheel")) => {
            let far = at[0].hypot(at[1]);
            if far <= DEAD {
                return;
            }
            let push = ((far - DEAD) / (1.0 - DEAD)).min(1.0);
            let step = push * push * speed(if kind == "mouse" { 12.0 } else { 8.0 }) / far;
            let (dx, dy) = {
                let mut hub = lock(&inner.hub);
                let owed = hub.rest.entry((c.key.clone(), n)).or_default();
                (owed.0, owed.1) = (owed.0 + at[0] * step, owed.1 + at[1] * step);
                let whole = (owed.0.trunc(), owed.1.trunc());
                (owed.0, owed.1) = (owed.0 - whole.0, owed.1 - whole.1);
                (whole.0 as i32, whole.1 as i32)
            };
            if dx != 0 || dy != 0 {
                // The stick's up is above 0; the pointer's is below, the wheel's "away" above.
                let _ = inner.host.input(&match kind {
                    "mouse" => Input::Move { dx, dy: -dy },
                    _ => Input::Scroll { dx, dy },
                });
            }
        }
        _ => {}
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
    let mut released = Vec::new();
    {
        let mut hub = lock(&inner.hub);
        let gone: Vec<String> = hub.seen.keys().filter(|k| !now.iter().any(|c| c.key == **k)).cloned().collect();
        for who in gone {
            hub.seen.remove(&who);
            hub.waiting.retain(|w, _| w.0 != who);
            hub.tilted.retain(|w| w.0 != who);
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
                let slow = hub.maps.get(&c.key).is_some_and(|m| !m[name]["hold"].is_null() || !m[name]["double"].is_null());
                if is == 1 {
                    pressed.push((c.key.clone(), bit, name, slow));
                } else {
                    let_go.extend(hub.held.remove(&(c.key.clone(), bit)));
                    if slow {
                        released.push((c.key.clone(), bit, name));
                    }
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
    up(inner, let_go);
    for (who, bit, name, slow) in pressed.into_iter().filter(|_| !own) {
        if slow {
            wait(inner, &who, bit, name, Some(true));
        } else {
            press(inner, &who, bit, name, &target(inner, &who, name), "steps");
        }
    }
    for (who, bit, name) in released.into_iter().filter(|_| !own) {
        wait(inner, &who, bit, name, Some(false));
    }
    if !own {
        let due: Vec<(String, u32)> = lock(&inner.hub).waiting.keys().cloned().collect();
        for (who, bit) in due {
            if let Some((name, _)) = BUTTONS.iter().find(|b| b.1 == bit) {
                wait(inner, &who, bit, name, None);
            }
        }
        for c in &now {
            stick(inner, c, 0);
            stick(inner, c, 1);
        }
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
    let given = map.as_object().filter(|m| m.len() <= BUTTONS.len() + 1 && who.len() <= 64).ok_or_else(bad)?;
    let part = |to: &Value| -> Option<Value> {
        let pad = to["pad"].as_str().filter(|p| unhex::<16>(p).is_some())?;
        let part = to["part"].as_u64().filter(|p| *p < 48)?;
        Some(json!({"pad": pad, "part": part}))
    };
    let mut clean = Map::new();
    for (button, to) in given {
        if button == "sticks" {
            let mut sticks = Map::new();
            for (side, to) in to.as_object().ok_or_else(bad)? {
                let kind = to["as"].as_str().filter(|_| STICKS.contains(&side.as_str())).ok_or_else(bad)?;
                let out = match kind {
                    "keys" => {
                        let mut out = part(to).ok_or_else(bad)?;
                        out["as"] = "keys".into();
                        out
                    }
                    "mouse" | "wheel" => {
                        let most = if kind == "mouse" { 50.0 } else { 120.0 };
                        match to["speed"].as_f64() {
                            Some(v) if (1.0..=most).contains(&v) => json!({"as": kind, "speed": v}),
                            None if to["speed"].is_null() => json!({"as": kind}),
                            _ => return Err(bad()),
                        }
                    }
                    _ => return Err(bad()),
                };
                sticks.insert(side.clone(), out);
            }
            clean.insert(button.clone(), sticks.into());
            continue;
        }
        if !BUTTONS.iter().any(|b| b.0 == button) {
            return Err(bad());
        }
        let mut entry = match (to["pad"].is_null(), part(to)) {
            (false, Some(plain)) => plain,
            (false, None) => return Err(bad()),
            (true, _) => json!({}),
        };
        for more in ["hold", "double"] {
            if !to[more].is_null() {
                entry[more] = part(&to[more]).ok_or_else(bad)?;
            }
        }
        if entry.as_object().is_none_or(Map::is_empty) {
            return Err(bad());
        }
        clean.insert(button.clone(), entry);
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
