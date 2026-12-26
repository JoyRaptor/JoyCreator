//! Control pads: small files of buttons, kept by the engine and shared between own devices (contract 1.11; the format
//! is in CONTRACT.md, "Pads"). A pad from outside is data: nothing in it runs by arriving, and what types, opens,
//! closes, deletes or sends waits for the owner's word on each device.

use std::{
    collections::{HashMap, HashSet},
    fs,
    path::Path,
    sync::Arc,
};

use joyportal_contract::{DeviceId, Id, Rights, messages::PadIs, wire::Private};
use joyportal_link::{Talk, lock};
use serde_json::{Map, Value, json};
use sha2::{Digest, Sha256};

use crate::core::{Inner, hex, random, unhex};

const FORMAT: u64 = 1;
const PADS_MAX: usize = 200;
/// A record as it travels.
const RECORD_MAX: usize = 16_000;
const PARTS_MAX: usize = 48;
const STEPS_MAX: usize = 16;
const LINEAGE: usize = 32;
const KINDS: [&str; 5] = ["key", "hold", "stick", "slider", "label"];
const MEDIA: [&str; 4] = ["play", "next", "prev", "mute"];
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

fn chord(keys: &str) -> Option<Vec<u16>> {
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

/// A pad with only what a pad has, within the limits. Whatever else a file says about itself is left out.
fn clean(v: &Value) -> Result<Value, String> {
    let no = |what: &str| format!("This is not a pad: {what}.");
    if v["format"] != FORMAT {
        return Err(no("its format is not one this version knows"));
    }
    let name = v["name"].as_str().and_then(|n| line(n, 40)).filter(|n| !n.is_empty()).ok_or_else(|| no("no name"))?;
    let parts = v["parts"].as_array().filter(|p| p.len() <= PARTS_MAX).ok_or_else(|| no("too many parts"))?;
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
        for key in ["x", "y", "w", "h"] {
            let n = p[key].as_f64().filter(|n| (0.0..=1.0).contains(n)).ok_or_else(|| no("a place is off it"))?;
            part.insert(key.into(), n.into());
        }
        let steps = p["steps"].as_array().map(Vec::as_slice).unwrap_or_default();
        if steps.len() > STEPS_MAX {
            return Err(no("too many steps"));
        }
        part.insert("steps".into(), steps.iter().map(step).collect::<Result<Vec<_>, _>>()?.into());
        out.push(Value::Object(part));
    }
    let follows = &v["for"];
    Ok(json!({"format": FORMAT, "name": name, "parts": out,
        "for": {"programs": words(&follows["programs"], 8, 64)?, "sites": words(&follows["sites"], 8, 40)?,
                "title": words(&follows["title"], 8, 40)?}}))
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
    steps.iter().any(|s| {
        let chords = ["keys", "hold"].iter().filter_map(|k| s[*k].as_str().and_then(chord));
        s.get("text").is_some()
            || chords.into_iter().any(|c| {
                typed += usize::from(types(&c));
                // Letter by letter is typing too.
                weighty(&c) || typed > 3
            })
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

fn mark_key(id: &str, steps: &Value) -> String {
    let hash = Sha256::digest(steps.to_string().as_bytes());
    format!("{id} {}", hex(&hash[..8]))
}

fn view(pads: &Pads, id: &str, r: &Record) -> Value {
    let mut pad = r.pad.clone();
    for part in pad["parts"].as_array_mut().into_iter().flatten() {
        let steps = part["steps"].as_array().cloned().unwrap_or_default();
        let (tried, allowed) = pads.marks.get(&mark_key(id, &part["steps"])).copied().unwrap_or_default();
        part["say"] = said(&steps).into();
        part["ask"] = asks(&steps).into();
        part["tried"] = tried.into();
        part["allowed"] = allowed.into();
    }
    (pad["id"], pad["version"], pad["by"]) = (id.into(), r.version.into(), r.by.clone().into());
    pad["earlier"] = (!r.earlier.is_null()).into();
    pad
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
    inner.peer(&id).is_some_and(|p| p.rights == Rights::MINE)
}

fn message(id: &str, r: &Record) -> Option<joyportal_contract::Message> {
    let pad = Id(unhex::<16>(id)?);
    Some(PadIs { pad, record: Private::new(r.travels().to_string()).ok()? }.into())
}

/// These changed: say so to the shell and to the other own devices.
fn changed(inner: &Inner, ids: &[String]) {
    let talks = inner.state().talks.clone();
    let messages: Vec<_> = {
        let pads = lock(&inner.pads);
        ids.iter().filter_map(|id| pads.all.get(id).and_then(|r| message(id, r))).collect()
    };
    for talk in talks.iter().filter(|t| t.is_ready() && own(inner, t.peer())) {
        for m in &messages {
            let _ = talk.send(m);
        }
    }
    told(inner);
}

/// A pad is new, changed or gone: whatever is held was meant for the pads as they were.
fn told(inner: &Inner) {
    crate::remote::drop_holds(inner);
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
        for m in &messages {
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
    Ok(part.ok_or("That control is not on the pad.")?["steps"].clone())
}

fn mark(inner: &Inner, id: &str, steps: &Value, allowed: bool) {
    let mut pads = lock(&inner.pads);
    let entry = pads.marks.entry(mark_key(id, steps)).or_default();
    let new = (entry.0 || !allowed, entry.1 || allowed);
    if *entry != new {
        *entry = new;
        let all: Map<String, Value> = pads.marks.iter().map(|(k, v)| (k.clone(), json!([v.0, v.1]))).collect();
        let _ = write(&inner.data_dir.join("pad_marks.json"), &all.into());
    }
}

/// The owner allows this control, as its steps are now.
pub(crate) fn allow(inner: &Inner, id: &str, part: u64) -> Result<Value, String> {
    let steps = part_of(&lock(&inner.pads), id, part)?;
    mark(inner, id, &steps, true);
    inner.emit("pads", list(inner));
    Ok(json!({}))
}

/// The events of `input` for a control, with the pauses between them. Refused while it waits to be allowed.
pub(crate) fn run(inner: &Inner, id: &str, part: u64) -> Result<Vec<(Vec<Value>, u64)>, String> {
    let steps = part_of(&lock(&inner.pads), id, part)?;
    let list = steps.as_array().map(Vec::as_slice).unwrap_or_default();
    {
        let pads = lock(&inner.pads);
        if asks(list) && !pads.marks.get(&mark_key(id, &steps)).is_some_and(|m| m.1) {
            return Err("Allow this control first: it types, opens, closes, deletes or sends.".into());
        }
    }
    let key = |k: u16, down: bool| json!({"t": "key", "k": k, "down": down});
    let mut held = Vec::new();
    let mut runs = vec![(Vec::new(), 0)];
    for s in list {
        let last = runs.len() - 1;
        let events: &mut Vec<Value> = &mut runs[last].0;
        if let Some(codes) = s["keys"].as_str().and_then(chord) {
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
    mark(inner, id, &steps, false);
    Ok(runs)
}

// ---------------------------------------------------------------- from another device

/// An own device says how a pad is there. Nothing is run. Two changes made apart are both kept.
pub(crate) fn came(inner: &Inner, peer: DeviceId, m: &PadIs) {
    if !own(inner, peer) {
        return;
    }
    let Some(mut theirs) = serde_json::from_str(m.record.reveal()).ok().as_ref().and_then(Record::read) else {
        return;
    };
    theirs.earlier = Value::Null;
    let id = hex(&m.pad.0);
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
