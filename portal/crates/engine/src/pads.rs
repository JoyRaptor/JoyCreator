//! Control pads: small files of buttons, kept by the engine and shared between own devices (contract 1.11; the format
//! is in CONTRACT.md, "Pads"). A pad from outside is data: nothing in it runs by arriving, and what types, opens,
//! closes, deletes or sends waits for the owner's word on each device.

use std::{
    collections::{HashMap, HashSet},
    fs,
    path::Path,
    sync::Arc,
};

use joyportal_contract::{
    DeviceId, Id, Message,
    messages::{PadIs, PadWhole},
    wire::Private,
};
use joyportal_link::{Talk, lock};
use serde_json::{Map, Value, json};
use sha2::{Digest, Sha256};

use crate::core::{Inner, hex, random, unhex};

/// 2: the second actions, rings, shift, turning and louder and quieter. 3: a second place for each part, longer lists and
/// what only the page reads (contract 1.25). A pad without them stays as low as it can, for older apps.
const FORMAT: u64 = 3;
/// Steps of each action beside `steps`.
const MORE_STEPS: usize = 4;
const ITEMS_MAX: usize = 6;
/// Places of one list since format 3, and the steps of each.
const LONG_MAX: usize = 32;
const LONG_STEPS: usize = 8;
/// What the page keeps for itself, on a part and on the pad.
const OWN_MAX: usize = 20;
const PAD_OWN_MAX: usize = 80;
/// Lists chosen by a switch or a condition.
const CASES_MAX: usize = 4;
const TABS_MAX: usize = 8;
const PADS_MAX: usize = 200;
/// A record as it travels, and the largest one `PadIs` carries.
const RECORD_MAX: usize = 60_000;
const RECORD_SMALL: usize = 16_000;
const PARTS_MAX: usize = 48;
/// Since format 3.
const PARTS_LONG: usize = 160;
const STEPS_MAX: usize = 16;
const LINEAGE: usize = 32;
const KINDS: [&str; 9] = ["key", "hold", "stick", "slider", "label", "ring", "shift", "turn", "handle"];
/// The lists of steps a part may have beside `steps`.
const ACTIONS: [&str; 6] = ["onHold", "onDouble", "up", "down", "left", "right"];
const MEDIA: [&str; 6] = ["play", "next", "prev", "mute", "louder", "quieter"];
const GONE: &str = "That pad is not there any more.";

#[derive(Clone, Default)]
struct Record {
    version: u64,
    /// The name of the device that made this version.
    by: String,
    deleted: bool,
    /// Fingerprints of the versions this one came from, newest first.
    lineage: Vec<String>,
    pad: Value,
    /// The one before, to go back to. Not shared.
    earlier: Value,
}

impl Record {
    fn hash(&self) -> String {
        let text = format!("{} {}", self.deleted, self.pad);
        hex(&Sha256::digest(text.as_bytes())[..8])
    }

    fn travels(&self) -> Value {
        json!({"version": self.version, "by": self.by, "deleted": self.deleted, "lineage": self.lineage,
               "pad": self.pad})
    }

    /// From a file or from a device. `None`: not a pad.
    fn read(v: &Value) -> Option<Record> {
        let lineage = v["lineage"].as_array()?.iter().take(LINEAGE);
        Some(Record {
            version: v["version"].as_u64()?.min(u64::from(u32::MAX)),
            by: line(v["by"].as_str()?, 64)?,
            deleted: v["deleted"].as_bool()?,
            lineage: lineage.filter_map(|h| h.as_str().filter(|h| h.len() == 16).map(str::to_owned)).collect(),
            pad: clean(&v["pad"]).ok()?,
            earlier: clean(&v["earlier"]).unwrap_or_default(),
        })
    }

    fn descends(&self, other: &str) -> Vec<String> {
        let mut lineage = vec![other.to_owned()];
        lineage.extend(self.lineage.iter().filter(|h| *h != other).cloned());
        lineage.truncate(LINEAGE);
        lineage
    }
}

/// The pads on this device, by id, and what its owner has tried and allowed.
#[derive(Default)]
pub(crate) struct Pads {
    all: HashMap<String, Record>,
    /// By pad and steps, so that changed steps have to be allowed again. `(tried, allowed)`.
    marks: HashMap<String, (bool, bool)>,
    /// The conversations that have heard all of it.
    told: Vec<Arc<Talk>>,
}

fn line(s: &str, max: usize) -> Option<String> {
    (s.len() <= max && !s.chars().any(char::is_control)).then(|| s.to_owned())
}

fn words(v: &Value, many: usize, long: usize) -> Result<Vec<String>, String> {
    let list = v.as_array().map(Vec::as_slice).unwrap_or_default();
    if list.len() > many {
        return Err("The pad follows too many things.".into());
    }
    list.iter()
        .map(|w| w.as_str().and_then(|w| line(w, long)).ok_or_else(|| "A name in the pad is not one.".into()))
        .collect()
}

pub(crate) fn chord(keys: &str) -> Option<Vec<u16>> {
    let codes: Vec<u16> = keys.split('+').map(crate::keys::key_usage).collect::<Option<_>>()?;
    (1..=4).contains(&codes.len()).then_some(codes)
}

fn step(v: &Value) -> Result<Value, String> {
    let bad = || "A step of the pad cannot be done.".to_owned();
    let (name, value) = v.as_object().filter(|o| o.len() == 1).and_then(|o| o.iter().next()).ok_or_else(bad)?;
    let good = match name.as_str() {
        "keys" | "hold" => value.as_str().is_some_and(|k| chord(k).is_some()),
        "text" => value.as_str().is_some_and(|t| !t.is_empty() && t.len() <= 200 && !t.contains('\0')),
        "wheel" => value.as_i64().is_some_and(|n| n != 0 && (-20..=20).contains(&n)),
        "media" => value.as_str().is_some_and(|m| MEDIA.contains(&m)),
        "pause" => value.as_u64().is_some_and(|n| n <= 5000),
        _ => false,
    };
    good.then(|| json!({ name.as_str(): value })).ok_or_else(bad)
}

/// One list of steps, within `max`.
fn steps_of(v: &Value, max: usize) -> Result<Vec<Value>, String> {
    let list = v.as_array().map(Vec::as_slice).unwrap_or_default();
    if list.len() > max {
        return Err("This is not a pad: too many steps.".into());
    }
    list.iter().map(step).collect()
}

/// The names a theme gives a look. Unknown ones are the theme's to ignore.
/// `corner`, the shape of a key beside a round thing, only on a pad of format 3 (`long`).
fn look(v: &Value, long: bool) -> Result<Value, String> {
    let mut out = Map::new();
    for key in ["color", "shape", "style", "corner"].into_iter().take(if long { 4 } else { 3 }) {
        if let Some(s) = v[key].as_str() {
            let s = line(s, 24).ok_or("This is not a pad: a name is too long.")?;
            out.insert(key.into(), s.into());
        }
    }
    Ok(out.into())
}

/// Names, numbers and yes or no that only the page reads. Nothing in it runs or is asked about.
fn page_own(v: &Value, many: usize) -> Result<Value, String> {
    let no = || "This is not a pad: what the page keeps is too much.".to_owned();
    let given = v.as_object().filter(|o| o.len() <= many).ok_or_else(no)?;
    let mut out = Map::new();
    for (key, v) in given {
        let good = match v {
            Value::String(s) => line(s, 48).is_some(),
            Value::Bool(_) | Value::Number(_) => true,
            _ => false,
        };
        if !good || line(key, 32).is_none() {
            return Err(no());
        }
        out.insert(key.clone(), v.clone());
    }
    Ok(out.into())
}

fn spot(p: &Value) -> Result<Vec<(&'static str, f64)>, String> {
    ["x", "y", "w", "h"]
        .into_iter()
        .map(|k| p[k].as_f64().filter(|n| (0.0..=1.0).contains(n)).map(|n| (k, n)))
        .collect::<Option<_>>()
        .ok_or_else(|| "This is not a pad: a place is off it.".into())
}

/// What else a part has since format 3.
fn newest(p: &Value, part: &mut Map<String, Value>) -> Result<(), String> {
    let no = |what: &str| format!("This is not a pad: {what}.");
    if p["wide"].is_object() {
        let wide: Map<String, Value> = spot(&p["wide"])?.into_iter().map(|(k, n)| (k.to_owned(), n.into())).collect();
        part.insert("wide".into(), wide.into());
    }
    if let Some(s) = p["only"].as_str() {
        let s = ["wide", "tall"].into_iter().find(|a| *a == s).ok_or_else(|| no("an unknown layout"))?;
        part.insert("only".into(), s.into());
    }
    for key in ["form", "job"] {
        if let Some(s) = p[key].as_str() {
            part.insert(key.into(), line(s, 24).ok_or_else(|| no("a name is too long"))?.into());
        }
    }
    if !p["own"].is_null() {
        part.insert("own".into(), page_own(&p["own"], OWN_MAX)?);
    }
    Ok(())
}

/// What else a part has since format 2. `long`: the pad says it is format 3.
fn more(p: &Value, long: bool, part: &mut Map<String, Value>) -> Result<(), String> {
    let no = |what: &str| format!("This is not a pad: {what}.");
    for key in ACTIONS {
        if !p[key].is_null() {
            part.insert(key.into(), steps_of(&p[key], MORE_STEPS)?.into());
        }
    }
    let labelled = |v: &Value| -> Result<Value, String> {
        let mut out = json!({"steps": steps_of(&v["steps"], MORE_STEPS)?});
        if let Some(s) = v["label"].as_str() {
            out["label"] = line(s, 24).ok_or_else(|| no("a label is too long"))?.into();
        }
        Ok(out)
    };
    if p["shifted"].is_object() {
        part.insert("shifted".into(), labelled(&p["shifted"])?);
    }
    let text = |v: &Value, max: usize| v.as_str().and_then(|s| line(s, max)).ok_or_else(|| no("a name is not one"));
    // What it does while a switch is on (`by`), or if something is so (`is`, `value`).
    for (key, names) in [("shifted", ["by", ""]), ("when", ["is", "value"])] {
        if let Some(cases) = p[key].as_array() {
            if cases.len() > CASES_MAX {
                return Err(no("too many cases"));
            }
            let case = |v: &Value| -> Result<Value, String> {
                let mut out = labelled(v)?;
                for name in names.into_iter().filter(|n| !n.is_empty()) {
                    out[name] = text(&v[name], 64)?.into();
                }
                if key == "when" && !["switch", "tab", "program", "mode"].into_iter().any(|k| out["is"] == k) {
                    return Err(no("an unknown condition"));
                }
                Ok(out)
            };
            part.insert(key.into(), cases.iter().map(case).collect::<Result<Vec<_>, _>>()?.into());
        }
    }
    if let Some(turns) = p["turns"].as_array() {
        if turns.len() > ITEMS_MAX {
            return Err(no("too many turns"));
        }
        part.insert("turns".into(), turns.iter().map(labelled).collect::<Result<Vec<_>, _>>()?.into());
    }
    if !p["id"].is_null() {
        part.insert("id".into(), text(&p["id"], 16)?.into());
    }
    if p["look"].is_object() {
        part.insert("look".into(), look(&p["look"], long)?);
    }
    // A sequence that runs more than once: the page counts and stops, so that it ends when the page does.
    let number = |key: &str, least: u64, most: u64| match &p[key] {
        Value::Null => Ok(None),
        v => v.as_u64().filter(|n| (least..=most).contains(n)).map(Some).ok_or_else(|| no("a number is off its limits")),
    };
    let (times, every) = (number("times", 1, 50)?, number("every", 10, 5000)?);
    if times.unwrap_or(1) * every.unwrap_or(0) > 60_000 {
        return Err(no("it would run for more than a minute"));
    }
    for (key, n) in [("times", times), ("every", every)] {
        if let Some(n) = n {
            part.insert(key.into(), n.into());
        }
    }
    if let Some(items) = p["items"].as_array() {
        if items.len() > if long { LONG_MAX } else { ITEMS_MAX } {
            return Err(no("too many places in a ring"));
        }
        let place = |i: &Value| -> Result<Value, String> {
            if i.is_null() || !long {
                return if i.is_null() { Ok(Value::Null) } else { labelled(i) };
            }
            let mut out = json!({"steps": steps_of(&i["steps"], LONG_STEPS)?});
            for (key, max) in [("label", 24), ("icon", 32)] {
                if let Some(s) = i[key].as_str() {
                    out[key] = line(s, max).ok_or_else(|| no("a label is too long"))?.into();
                }
            }
            if !i["own"].is_null() {
                out["own"] = page_own(&i["own"], 4)?;
            }
            Ok(out)
        };
        let items = items.iter().map(place);
        part.insert("items".into(), items.collect::<Result<Vec<_>, _>>()?.into());
    }
    if !p["repeat"].is_null() {
        let n = p["repeat"].as_u64().filter(|n| (2..=20).contains(n)).ok_or_else(|| no("it repeats too fast"))?;
        part.insert("repeat".into(), n.into());
    }
    for key in ["stays", "mouse", "guess", "turnsBack"] {
        if p[key] == true {
            part.insert(key.into(), true.into());
        }
    }
    for (key, among) in [("look", ["tall", "wide", "dial"]), ("button", ["left", "middle", "right"])] {
        if let Some(s) = p[key].as_str() {
            let s = among.into_iter().find(|a| *a == s).ok_or_else(|| no("an unknown look or button"))?;
            part.insert(key.into(), s.into());
        }
    }
    // Held while turning, by the page itself and so without asking: modifiers and Space only.
    if let Some(keys) = p["keys"].as_str() {
        let harmless = |k: &str| ["ctrl", "shift", "alt", "space"].contains(&k);
        if !keys.split('+').all(harmless) || chord(keys).is_none() {
            return Err(no("only Ctrl, Shift, Alt and Space are held while turning"));
        }
        part.insert("keys".into(), keys.into());
    }
    let has = |k: &str| part.contains_key(k);
    let (hold, repeat, stays) = (has("onHold"), has("repeat"), has("stays"));
    if u8::from(hold) + u8::from(repeat) + u8::from(stays) > 1 || (repeat || stays) && has("onDouble") {
        return Err(no("a control cannot do all of that at once"));
    }
    Ok(())
}

/// The lists of steps of a part: `steps` first, then the others by name. A place in a ring is `item0` to `item5`.
fn actions(part: &Value) -> Vec<(String, &Vec<Value>)> {
    let named = ["steps"].into_iter().chain(ACTIONS).map(|n| (n.to_owned(), &part[n]));
    // `get` by name on a list is nothing, and by number on an object too: the two forms of `shifted` do not mix.
    let shifted = std::iter::once(("shifted".to_owned(), &part["shifted"]["steps"]));
    let numbered = |key: &'static str, name: &'static str, n: usize| {
        (0..n).map(move |i| (format!("{name}{i}"), &part[key][i]["steps"]))
    };
    let all = named
        .chain(shifted)
        .chain(numbered("items", "item", LONG_MAX))
        .chain(numbered("turns", "turn", ITEMS_MAX))
        .chain(numbered("shifted", "shifted", CASES_MAX))
        .chain(numbered("when", "when", CASES_MAX));
    all.filter_map(|(n, v)| v.as_array().filter(|l| !l.is_empty()).map(|l| (n, l))).collect()
}

/// Whether any action of the part needs the owner's word.
fn part_asks(part: &Value) -> bool {
    // Run often enough, one letter is typing too.
    let often = part["times"].as_u64().is_some_and(|n| n > 3);
    let typing = |s: &Value| {
        ["keys", "hold"].iter().any(|k| s[*k].as_str().and_then(chord).is_some_and(|c| types(&c)))
    };
    actions(part).iter().any(|(_, list)| asks(list) || often && list.iter().any(typing))
}

/// A pad with only what a pad has, within the limits. Whatever else a file says about itself is left out.
fn clean(v: &Value) -> Result<Value, String> {
    let no = |what: &str| format!("This is not a pad: {what}.");
    if !v["format"].as_u64().is_some_and(|f| (1..=FORMAT).contains(&f)) {
        return Err(no("its format is not one this version knows"));
    }
    let name = v["name"].as_str().and_then(|n| line(n, 40)).filter(|n| !n.is_empty()).ok_or_else(|| no("no name"))?;
    let long = v["format"] == 3;
    let most = if long { PARTS_LONG } else { PARTS_MAX };
    let parts = v["parts"].as_array().filter(|p| p.len() <= most).ok_or_else(|| no("too many parts"))?;
    let mut out = Vec::new();
    for p in parts {
        let kind = p["kind"].as_str().filter(|k| KINDS.contains(k)).ok_or_else(|| no("an unknown part"))?;
        let mut part = Map::new();
        part.insert("kind".into(), kind.into());
        for (key, max) in [("label", 24), ("icon", 32)] {
            if let Some(s) = p[key].as_str() {
                part.insert(key.into(), line(s, max).ok_or_else(|| no("a label is too long"))?.into());
            }
        }
        part.extend(spot(p)?.into_iter().map(|(k, n)| (k.to_owned(), n.into())));
        let steps = p["steps"].as_array().map(Vec::as_slice).unwrap_or_default();
        if steps.len() > STEPS_MAX {
            return Err(no("too many steps"));
        }
        part.insert("steps".into(), steps.iter().map(step).collect::<Result<Vec<_>, _>>()?.into());
        more(p, long, &mut part)?;
        if long {
            newest(p, &mut part)?;
        }
        out.push(Value::Object(part));
    }
    let tabs = words(&v["tabs"], TABS_MAX, 24).map_err(|_| no("too many tabs, or a long name"))?;
    for (p, part) in parts.iter().zip(&mut out) {
        if !p["tab"].is_null() {
            let tab = p["tab"].as_u64().filter(|t| (*t as usize) < tabs.len()).ok_or_else(|| no("a tab is not there"))?;
            part["tab"] = tab.into();
        }
    }
    let switch = |id: &Value| out.iter().any(|p| p["kind"] == "shift" && p["id"] == *id);
    if out.iter().flat_map(|p| p["shifted"].as_array().into_iter().flatten()).any(|c| !switch(&c["by"])) {
        return Err(no("a switch is not there"));
    }
    let follows = &v["for"];
    let newer = |p: &Value| {
        let long = |i: &Value| {
            i["icon"].is_string() || i["own"].is_object() || i["steps"].as_array().is_some_and(|s| s.len() > MORE_STEPS)
        };
        ["wide", "only", "form", "job", "own"].iter().any(|k| !p[*k].is_null())
            || p["look"]["corner"].is_string()
            || p["items"].as_array().is_some_and(|l| l.len() > ITEMS_MAX || l.iter().any(long))
    };
    // Format 2 only when something needs it, so that an older app still reads a plain pad.
    let new = |p: &Value| {
        let kind = p["kind"].as_str().unwrap_or_default();
        let plain = ["kind", "label", "icon", "x", "y", "w", "h", "steps"];
        !KINDS[..5].contains(&kind)
            || p.as_object().is_some_and(|o| o.keys().any(|k| !plain.contains(&k.as_str())))
            || p["steps"].as_array().into_iter().flatten().any(|s| s["media"] == "louder" || s["media"] == "quieter")
    };
    let format = if long && (out.len() > PARTS_MAX || out.iter().any(newer) || v["own"].is_object() || v["look"]["corner"].is_string()) {
        3
    } else if out.iter().any(new) || !tabs.is_empty() || v["look"].is_object() { 2 } else { 1 };
    let mut pad = json!({"format": format, "name": name, "parts": out,
        "for": {"programs": words(&follows["programs"], 8, 64)?, "sites": words(&follows["sites"], 8, 40)?,
                "title": words(&follows["title"], 8, 40)?}});
    if !tabs.is_empty() {
        pad["tabs"] = tabs.into();
    }
    if v["look"].is_object() {
        pad["look"] = look(&v["look"], long)?;
    }
    if long && v["own"].is_object() {
        pad["own"] = page_own(&v["own"], PAD_OWN_MAX)?;
    }
    Ok(pad)
}

/// Keys that open, close, cut, paste, print, delete or send, or reach Windows itself.
fn weighty(codes: &[u16]) -> bool {
    let has = |c: &str| crate::keys::key_usage(c).is_some_and(|u| codes.contains(&u));
    let ctrl = has("ctrl") || has("rightctrl");
    let alt = has("alt") || has("rightalt");
    let shift = has("shift") || has("rightshift");
    has("win") || has("rightwin") || has("delete") || has("backspace") || has("enter")
        || alt && (has("f4") || has("space"))
        || shift && has("insert")
        || ctrl && shift && has("escape")
        || ctrl && ["w", "q", "o", "t", "n", "f4", "x", "v", "p"].into_iter().any(has)
}

/// A letter or digit, alone or with Shift.
fn types(codes: &[u16]) -> bool {
    let shift = |c: &u16| *c == 0xE1 || *c == 0xE5;
    let mut rest = codes.iter().filter(|c| !shift(c));
    rest.next().is_some_and(|c| (0x04..=0x27).contains(c)) && rest.next().is_none()
}

/// Whether these steps need the owner's word. Decided here from the steps themselves, never taken from the file.
fn asks(steps: &[Value]) -> bool {
    let mut typed = 0;
    // What earlier steps still hold counts with each later one: hold Ctrl, then W, is Ctrl+W.
    let mut held: Vec<u16> = Vec::new();
    steps.iter().any(|s| {
        ["keys", "hold"].iter().any(|k| {
            let Some(c) = s[*k].as_str().and_then(chord) else {
                return false;
            };
            typed += usize::from(types(&c));
            let together: Vec<u16> = held.iter().chain(&c).copied().collect();
            if *k == "hold" {
                held.extend(&c);
            }
            // Letter by letter is typing too.
            weighty(&together) || typed > 3
        }) || s.get("text").is_some()
    })
}

fn said(steps: &[Value]) -> Vec<String> {
    let title = |k: &str| {
        let up = |w: &str| w[..1].to_uppercase() + &w[1..];
        k.split('+').map(up).collect::<Vec<_>>().join("+")
    };
    steps
        .iter()
        .map(|s| {
            if let Some(k) = s["keys"].as_str() {
                format!("Press {}", title(k))
            } else if let Some(k) = s["hold"].as_str() {
                format!("Hold {}", title(k))
            } else if let Some(t) = s["text"].as_str() {
                format!("Type \u{201c}{t}\u{201d}")
            } else if let Some(n) = s["wheel"].as_i64() {
                format!("Turn the wheel {} {}", if n > 0 { "up" } else { "down" }, n.abs())
            } else if let Some(m) = s["media"].as_str() {
                format!("Media: {m}")
            } else {
                format!("Wait {} ms", s["pause"])
            }
        })
        .collect()
}

/// What was tried or allowed is the actions as they are: change one and it asks again.
fn mark_key(id: &str, part: &Value) -> String {
    let lists = actions(part);
    let text = match lists.as_slice() {
        // As before there were other actions, so that what was allowed stays allowed.
        [(n, l)] if n == "steps" => json!(l).to_string(),
        [] => json!([]).to_string(),
        _ => json!(lists).to_string(),
    };
    format!("{id} {}", hex(&Sha256::digest(text.as_bytes())[..8]))
}

fn view(pads: &Pads, id: &str, r: &Record) -> Value {
    let mut pad = r.pad.clone();
    for part in pad["parts"].as_array_mut().into_iter().flatten() {
        let (tried, allowed) = pads.marks.get(&mark_key(id, part)).copied().unwrap_or_default();
        let mut say = Vec::new();
        for (name, list) in actions(part) {
            let of = if name == "steps" { String::new() } else { format!("{name}: ") };
            say.extend(said(list).into_iter().map(|w| format!("{of}{w}")));
        }
        part["ask"] = part_asks(part).into();
        part["say"] = say.into();
        part["tried"] = tried.into();
        part["allowed"] = allowed.into();
    }
    (pad["id"], pad["version"], pad["by"]) = (id.into(), r.version.into(), r.by.clone().into());
    pad["earlier"] = (!r.earlier.is_null()).into();
    pad
}

/// The programs his pads are for.
pub(crate) fn programs(inner: &Inner) -> Vec<String> {
    let pads = lock(&inner.pads);
    let of = |r: &Record| r.pad["for"]["programs"].as_array().cloned().unwrap_or_default();
    let all = pads.all.values().filter(|r| !r.deleted).flat_map(of);
    all.filter_map(|p| p.as_str().map(str::to_owned)).collect()
}

pub(crate) fn list(inner: &Inner) -> Value {
    let pads = lock(&inner.pads);
    let mut ids: Vec<&String> = pads.all.iter().filter(|(_, r)| !r.deleted).map(|(id, _)| id).collect();
    ids.sort_by_key(|id| (pads.all[*id].pad["name"].as_str().unwrap_or_default().to_lowercase(), *id));
    ids.into_iter().map(|id| view(&pads, id, &pads.all[id])).collect()
}

// ---------------------------------------------------------------- disk

fn file(dir: &Path, id: &str) -> std::path::PathBuf {
    dir.join("pads").join(format!("{id}.json"))
}

fn write(path: &Path, v: &Value) -> Result<(), String> {
    let next = path.with_extension("new");
    let done = path.parent().map_or(Ok(()), fs::create_dir_all);
    done.and_then(|()| fs::write(&next, v.to_string()))
        .and_then(|()| fs::rename(&next, path))
        .map_err(|_| "The pad could not be saved.".to_owned())
}

/// What is on disk. A damaged file is passed over.
pub(crate) fn load(data_dir: &Path) -> Pads {
    let mut pads = Pads::default();
    let read = |p: &Path| fs::read(p).ok().and_then(|b| serde_json::from_slice::<Value>(&b).ok());
    for entry in fs::read_dir(data_dir.join("pads")).into_iter().flatten().flatten() {
        let path = entry.path();
        let id = path.file_stem().and_then(|n| n.to_str()).filter(|n| unhex::<16>(n).is_some());
        if let Some(id) = id.filter(|_| path.extension().is_some_and(|e| e == "json"))
            && let Some(record) = read(&path).as_ref().and_then(Record::read)
            && pads.all.len() < PADS_MAX
        {
            pads.all.insert(id.to_owned(), record);
        }
    }
    let marks = read(&data_dir.join("pad_marks.json")).unwrap_or_default();
    for (key, v) in marks.as_object().into_iter().flatten() {
        let flag = |i: usize| v[i].as_bool().unwrap_or(false);
        pads.marks.insert(key.clone(), (flag(0), flag(1)));
    }
    pads
}

fn keep(inner: &Inner, pads: &mut Pads, id: &str, record: Record) -> Result<(), String> {
    if !pads.all.contains_key(id) && pads.all.len() >= PADS_MAX {
        return Err("There is no room for more pads.".into());
    }
    let mut whole = record.travels();
    if whole.to_string().len() > RECORD_MAX {
        return Err("This pad is too large.".into());
    }
    whole["earlier"] = record.earlier.clone();
    write(&file(&inner.data_dir, id), &whole)?;
    pads.all.insert(id.to_owned(), record);
    Ok(())
}

// ---------------------------------------------------------------- commands

fn own(inner: &Inner, id: DeviceId) -> bool {
    inner.peer(&id).is_some_and(|p| p.rights.is_mine())
}

fn message(id: &str, r: &Record) -> Option<Message> {
    let pad = Id(unhex::<16>(id)?);
    let record = r.travels().to_string();
    Some(if record.len() > RECORD_SMALL {
        PadWhole { pad, record: Private::new(record).ok()? }.into()
    } else {
        PadIs { pad, record: Private::new(record).ok()? }.into()
    })
}

/// A device of before 1.25 keeps the version it has of a pad that is too large for it.
fn takes(talk: &Talk, m: &Message) -> bool {
    !matches!(m, Message::PadWhole(_)) || talk.knows(m.kind())
}

/// These changed: say so to the shell and to the other own devices.
fn changed(inner: &Inner, ids: &[String]) {
    let talks = inner.state().talks.clone();
    let messages: Vec<_> = {
        let pads = lock(&inner.pads);
        ids.iter().filter_map(|id| pads.all.get(id).and_then(|r| message(id, r))).collect()
    };
    for talk in talks.iter().filter(|t| t.is_ready() && own(inner, t.peer())) {
        for m in messages.iter().filter(|m| takes(talk, m)) {
            let _ = talk.send(m);
        }
    }
    told(inner);
}

/// A pad is new, changed or gone: whatever is held was meant for the pads as they were.
fn told(inner: &Inner) {
    crate::remote::drop_holds(inner, &Default::default());
    inner.emit("pads", list(inner));
}

/// Say all of them to each own device that has not heard them over this conversation.
pub(crate) fn pass(inner: &Inner) {
    let talks = inner.state().talks.clone();
    for talk in talks.iter().filter(|t| t.is_ready() && own(inner, t.peer())) {
        let messages: Vec<_> = {
            let mut pads = lock(&inner.pads);
            pads.told.retain(|t| talks.iter().any(|x| Arc::ptr_eq(t, x)));
            if pads.told.iter().any(|t| Arc::ptr_eq(t, talk)) {
                continue;
            }
            pads.told.push(talk.clone());
            pads.all.iter().filter_map(|(id, r)| message(id, r)).collect()
        };
        for m in messages.iter().filter(|m| takes(talk, m)) {
            if talk.send(m).is_err() {
                // Not yet allowed or not yet able: try at the next chance.
                lock(&inner.pads).told.retain(|t| !Arc::ptr_eq(t, talk));
                break;
            }
        }
    }
}

pub(crate) fn get(inner: &Inner, id: &str) -> Result<Value, String> {
    let pads = lock(&inner.pads);
    let r = pads.all.get(id).filter(|r| !r.deleted).ok_or(GONE)?;
    Ok(view(&pads, id, r))
}

/// `Err` holds the reason and, when the pad was changed elsewhere, the newer one.
pub(crate) fn save(inner: &Inner, given: &Value) -> Result<Value, (String, Option<Value>)> {
    let pad = clean(given).map_err(|e| (e, None))?;
    let id = match given["id"].as_str() {
        Some(id) => unhex::<16>(id).map(|_| id.to_owned()).ok_or((GONE.to_owned(), None))?,
        None => hex(&random::<16>()),
    };
    let answer = {
        let mut pads = lock(&inner.pads);
        let old = pads.all.get(&id).cloned();
        let mut record = Record { version: 1, by: inner.card.name.as_str().to_owned(), pad, ..Record::default() };
        if let Some(old) = old {
            if old.pad == record.pad && !old.deleted {
                return Ok(view(&pads, &id, &old));
            }
            if given["version"].as_u64() != Some(old.version) {
                let why = format!("This pad was changed on {}.", old.by);
                return Err((why, (!old.deleted).then(|| view(&pads, &id, &old))));
            }
            record.version = old.version + 1;
            record.lineage = old.descends(&old.hash());
            record.earlier = old.pad;
        }
        keep(inner, &mut pads, &id, record).map_err(|e| (e, None))?;
        view(&pads, &id, &pads.all[&id])
    };
    changed(inner, &[id]);
    Ok(answer)
}

/// Delete (`bring` false) or go back to the earlier copy (`bring` true).
pub(crate) fn turn(inner: &Inner, id: &str, bring: bool) -> Result<Value, String> {
    {
        let mut pads = lock(&inner.pads);
        let old = pads.all.get(id).filter(|r| bring || !r.deleted).cloned().ok_or(GONE)?;
        let mut record = old.clone();
        record.version += 1;
        record.by = inner.card.name.as_str().to_owned();
        record.lineage = old.descends(&old.hash());
        record.earlier = old.pad.clone();
        record.deleted = !bring;
        // After a deletion the pad itself is what comes back; else the one before it.
        if bring && !old.deleted {
            if old.earlier.is_null() {
                return Err("There is no earlier copy of this pad.".into());
            }
            record.pad = old.earlier;
        }
        keep(inner, &mut pads, id, record)?;
    }
    changed(inner, &[id.to_owned()]);
    Ok(json!({}))
}

fn part_of(pads: &Pads, id: &str, part: u64) -> Result<Value, String> {
    let r = pads.all.get(id).filter(|r| !r.deleted).ok_or(GONE)?;
    let part = usize::try_from(part).ok().and_then(|i| r.pad["parts"].get(i));
    Ok(part.ok_or("That control is not on the pad.")?.clone())
}

fn mark(inner: &Inner, id: &str, part: &Value, allowed: bool) {
    let mut pads = lock(&inner.pads);
    let entry = pads.marks.entry(mark_key(id, part)).or_default();
    let new = (entry.0 || !allowed, entry.1 || allowed);
    if *entry != new {
        *entry = new;
        let all: Map<String, Value> = pads.marks.iter().map(|(k, v)| (k.clone(), json!([v.0, v.1]))).collect();
        let _ = write(&inner.data_dir.join("pad_marks.json"), &all.into());
    }
}

/// The owner allows this control, as its actions are now.
pub(crate) fn allow(inner: &Inner, id: &str, part: u64) -> Result<Value, String> {
    let part = part_of(&lock(&inner.pads), id, part)?;
    mark(inner, id, &part, true);
    inner.emit("pads", list(inner));
    Ok(json!({}))
}

/// The events of `input` for one action of a control, with the pauses between them. Refused while the control waits
/// to be allowed. `down`: for a control that stays down, `Some(true)` presses and `Some(false)` lets go.
pub(crate) fn run(
    inner: &Inner,
    id: &str,
    part: u64,
    act: &str,
    down: Option<bool>,
) -> Result<Vec<(Vec<Value>, u64)>, String> {
    let part = part_of(&lock(&inner.pads), id, part)?;
    let list = actions(&part).into_iter().find(|(n, _)| n == act).map(|(_, l)| l.clone()).unwrap_or_default();
    let stays = part["stays"] == true && down.is_some();
    // Only letting go of what stays down needs no permission.
    if !(stays && down == Some(false)) {
        let pads = lock(&inner.pads);
        if part_asks(&part) && !pads.marks.get(&mark_key(id, &part)).is_some_and(|m| m.1) {
            return Err("Allow this control first: it types, opens, closes, deletes or sends.".into());
        }
    }
    let key = |k: u16, down: bool| json!({"t": "key", "k": k, "down": down});
    let mut held = Vec::new();
    let mut runs = vec![(Vec::new(), 0)];
    for s in &list {
        let last = runs.len() - 1;
        let events: &mut Vec<Value> = &mut runs[last].0;
        if stays {
            // Only keys can stay down. Letting go needs no permission.
            if let Some(codes) = s["keys"].as_str().or(s["hold"].as_str()).and_then(chord) {
                let down = down == Some(true);
                events.extend(codes.iter().map(|c| key(*c, down)));
            }
        } else if let Some(codes) = s["keys"].as_str().and_then(chord) {
            events.extend(codes.iter().map(|c| key(*c, true)));
            events.extend(codes.iter().rev().map(|c| key(*c, false)));
        } else if let Some(codes) = s["hold"].as_str().and_then(chord) {
            events.extend(codes.iter().map(|c| key(*c, true)));
            held.extend(codes);
        } else if let Some(t) = s["text"].as_str() {
            events.push(json!({"t": "text", "s": t}));
        } else if let Some(n) = s["wheel"].as_i64() {
            events.push(json!({"t": "scroll", "dx": 0, "dy": n * 120}));
        } else if let Some(m) = s["media"].as_str() {
            events.push(json!({"t": "media", "do": m}));
        } else if let Some(ms) = s["pause"].as_u64() {
            runs[last].1 = ms;
            runs.push((Vec::new(), 0));
        }
    }
    let last = runs.len() - 1;
    runs[last].0.extend(held.into_iter().rev().map(|c| key(c, false)));
    mark(inner, id, &part, false);
    Ok(runs)
}

// ---------------------------------------------------------------- from another device

/// An own device says how a pad is there. Nothing is run. Two changes made apart are both kept.
pub(crate) fn came(inner: &Inner, peer: DeviceId, pad: Id, record: &str) {
    if !own(inner, peer) {
        return;
    }
    let Some(mut theirs) = serde_json::from_str(record).ok().as_ref().and_then(Record::read) else {
        return;
    };
    theirs.earlier = Value::Null;
    let id = hex(&pad.0);
    let mut tell = HashSet::new();
    let mut back = None;
    {
        let mut pads = lock(&inner.pads);
        let Some(mine) = pads.all.get(&id).cloned() else {
            if keep(inner, &mut pads, &id, theirs).is_ok() {
                drop(pads);
                told(inner);
            }
            return;
        };
        let (h_mine, h_theirs) = (mine.hash(), theirs.hash());
        if h_mine == h_theirs {
            return;
        }
        if theirs.lineage.contains(&h_mine) {
            theirs.earlier = mine.pad;
            if keep(inner, &mut pads, &id, theirs).is_ok() {
                drop(pads);
                told(inner);
            }
            return;
        }
        if mine.lineage.contains(&h_theirs) {
            back = message(&id, &mine);
        } else {
            // Made apart. A living pad beats a deletion; else both sides pick the same winner by itself.
            let mine_wins = match (mine.deleted, theirs.deleted) {
                (false, true) => true,
                (true, false) => false,
                _ => (mine.version, &h_mine) > (theirs.version, &h_theirs),
            };
            let (winner, loser) = if mine_wins { (&mine, &theirs) } else { (&theirs, &mine) };
            let mut record = winner.clone();
            record.version = mine.version.max(theirs.version) + 1;
            record.lineage = winner.descends(&loser.hash());
            record.earlier = mine.earlier.clone();
            if !loser.deleted && !winner.deleted {
                let digest = Sha256::digest(format!("{id} {}", loser.hash()).as_bytes());
                let copy = hex(&digest[..16]);
                let mut second = loser.clone();
                let mut name = loser.pad["name"].as_str().unwrap_or_default().to_owned();
                let from = format!(" (from {})", loser.by);
                while name.len() + from.len() > 40 && name.pop().is_some() {}
                name += &from;
                second.pad["name"] = line(&name, 40).unwrap_or_else(|| "Pad".into()).into();
                (second.version, second.lineage, second.earlier) = (1, Vec::new(), Value::Null);
                if !pads.all.contains_key(&copy) && keep(inner, &mut pads, &copy, second).is_ok() {
                    tell.insert(copy);
                }
            }
            if keep(inner, &mut pads, &id, record).is_ok() {
                tell.insert(id.clone());
            }
        }
    }
    if let Some(back) = back
        && let Some(talk) = inner.talk_for(peer, &back)
    {
        let _ = talk.send(&back);
    }
    if !tell.is_empty() {
        changed(inner, &tell.into_iter().collect::<Vec<_>>());
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn keys(list: &[&str]) -> Vec<Value> {
        list.iter().map(|k| json!({ "keys": k })).collect()
    }

    #[test]
    fn what_asks() {
        for one in ["ctrl+x", "ctrl+v", "shift+insert", "ctrl+p", "ctrl+shift+escape", "alt+space", "win+r", "delete"] {
            assert!(asks(&keys(&[one])), "{one}");
            assert!(asks(&[json!({ "hold": one })]), "held {one}");
        }
        for one in ["ctrl+c", "ctrl+z", "ctrl+s", "escape", "space", "insert", "b"] {
            assert!(!asks(&keys(&[one])), "{one}");
        }
        assert!(!asks(&keys(&["r", "m", "shift+4"])));
        assert!(asks(&keys(&["r", "m", "shift+4", "d"])), "typing");
        assert!(!asks(&keys(&["ctrl+a", "ctrl+b", "ctrl+d", "ctrl+e", "f5", "f6"])));
    }
}

#[cfg(test)]
mod ask_tests {
    use super::asks;
    use serde_json::json;

    #[test]
    fn a_held_key_counts_with_the_steps_after_it() {
        let a = |v: serde_json::Value| asks(v.as_array().unwrap());
        assert!(a(json!([{"hold": "ctrl"}, {"keys": "w"}])));
        assert!(a(json!([{"hold": "alt"}, {"pause": 10}, {"keys": "f4"}])));
        assert!(a(json!([{"hold": "ctrl"}, {"hold": "shift"}, {"keys": "escape"}])));
        assert!(a(json!([{"hold": "shift"}, {"hold": "ctrl"}, {"hold": "v"}])));
        assert!(!a(json!([{"keys": "w"}, {"hold": "ctrl"}])));
        assert!(!a(json!([{"hold": "ctrl"}, {"keys": "z"}])));
        assert!(!a(json!([{"hold": "shift"}, {"keys": "b"}])));
    }
}
