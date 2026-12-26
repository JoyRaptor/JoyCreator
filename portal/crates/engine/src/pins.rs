//! Pinned clips on disk, and the owner's limits. Only what is pinned on this device is written, each clip in a file of
//! its own, sealed (AES-256-GCM) with a key that lies where the device's key lies.

use std::{
    collections::HashMap,
    fs,
    io::Write,
    path::{Path, PathBuf},
    time::{Duration, Instant},
};

use ring::aead::{AES_256_GCM, Aad, LessSafeKey, NONCE_LEN, Nonce, UnboundKey};
use serde_json::{Value, json};
use zeroize::Zeroizing;

use crate::core::random;

pub(crate) const FULL: &str = "Pins are full. Unpin something, or allow more room in Joybot's settings.";
const DAY_MS: u64 = 24 * 60 * 60 * 1000;
/// How often the running engine looks for pins whose time is over.
pub(crate) const LAPSE_LOOK: Duration = Duration::from_secs(10 * 60);

/// What the owner allows the omniclip to keep on this device.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub(crate) struct Limits {
    pub pins: u64,
    pub megabytes: u64,
    /// 0: until unpinned.
    pub days: u64,
    /// How many unpinned clips are kept while the app runs.
    pub list: u64,
    /// When `days` was last chosen: no pin lapses sooner than that many days after, so choosing takes nothing away.
    pub days_since_ms: u64,
}

impl Default for Limits {
    fn default() -> Self {
        Self { pins: 50, megabytes: 200, days: 0, list: 100, days_since_ms: 0 }
    }
}

impl Limits {
    /// The new limits, or why not. Nothing changes unless all of it is good.
    pub fn changed(mut self, args: &Value, now_ms: u64) -> Result<Limits, String> {
        let none = serde_json::Map::new();
        for (name, value) in args.as_object().unwrap_or(&none) {
            let number = value.as_u64();
            let good = |ok: fn(u64) -> bool| number.filter(|n| ok(*n)).ok_or(format!("\"{name}\" cannot be that."));
            match name.as_str() {
                "pins" => self.pins = good(|n| (20..=500).contains(&n))?,
                "megabytes" => self.megabytes = good(|n| (50..=2000).contains(&n))?,
                "days" => {
                    let days = good(|n| [0, 30, 90, 365].contains(&n))?;
                    if days != self.days {
                        (self.days, self.days_since_ms) = (days, now_ms);
                    }
                }
                "list" => self.list = good(|n| (25..=500).contains(&n))?,
                _ => return Err(format!("There is no limit called \"{name}\".")),
            }
        }
        Ok(self)
    }

    /// Whether a pin last pinned or used then is over.
    pub fn lapsed(&self, used_ms: u64, now_ms: u64) -> bool {
        self.days > 0 && now_ms.saturating_sub(used_ms.max(self.days_since_ms)) >= self.days * DAY_MS
    }

    fn json(&self) -> Value {
        json!({"pins": self.pins, "megabytes": self.megabytes, "days": self.days, "list": self.list,
               "days_since_ms": self.days_since_ms})
    }

    pub fn load(data_dir: &Path) -> Limits {
        let saved: Value = fs::read(data_dir.join("clip_limits.json"))
            .ok()
            .and_then(|b| serde_json::from_slice(&b).ok())
            .unwrap_or_default();
        let mut limits = Limits::default();
        // One at a time: a bad value costs only itself.
        for name in ["pins", "megabytes", "days", "list"] {
            if !saved[name].is_null() {
                limits = limits.changed(&json!({ name: saved[name] }), 0).unwrap_or(limits);
            }
        }
        limits.days_since_ms = saved["days_since_ms"].as_u64().unwrap_or(0);
        limits
    }

    pub fn save(&self, data_dir: &Path) -> std::io::Result<()> {
        fs::write(data_dir.join("clip_limits.json"), self.json().to_string())
    }
}

/// The folder of sealed files. A file is named after its clip, and opens only under that name.
pub(crate) struct Store {
    folder: PathBuf,
    key: Option<LessSafeKey>,
    /// What each file on disk was written from.
    written: HashMap<String, String>,
    pub looked: Instant,
}

impl Store {
    /// Without a key nothing is read or written.
    pub fn new(data_dir: &Path, key: Option<&Zeroizing<[u8; 32]>>) -> Store {
        let key = key.and_then(|k| UnboundKey::new(&AES_256_GCM, k.as_slice()).ok());
        Store {
            folder: data_dir.join("pins"),
            key: key.map(LessSafeKey::new),
            written: HashMap::new(),
            looked: Instant::now(),
        }
    }

    pub fn works(&self) -> bool {
        self.key.is_some()
    }

    fn path(&self, name: &str) -> PathBuf {
        self.folder.join(format!("{name}.pin"))
    }

    /// Whether the file of this name already holds what `mark` describes.
    pub fn has(&self, name: &str, mark: &str) -> bool {
        self.written.get(name).is_some_and(|m| m == mark)
    }

    pub fn write(&mut self, name: &str, mark: String, head: &Value, body: &[u8]) -> std::io::Result<()> {
        let Some(key) = &self.key else { return Ok(()) };
        let head = head.to_string();
        let mut sealed = Vec::with_capacity(4 + head.len() + body.len() + 16);
        sealed.extend_from_slice(&u32::try_from(head.len()).unwrap_or(0).to_be_bytes());
        sealed.extend_from_slice(head.as_bytes());
        sealed.extend_from_slice(body);
        let nonce = random::<NONCE_LEN>();
        key.seal_in_place_append_tag(Nonce::assume_unique_for_key(nonce), Aad::from(name.as_bytes()), &mut sealed)
            .map_err(|_| std::io::Error::other("not sealed"))?;
        fs::create_dir_all(&self.folder)?;
        let next = self.folder.join(format!("{name}.new"));
        let mut file = fs::File::create(&next)?;
        file.write_all(&nonce)?;
        file.write_all(&sealed)?;
        file.sync_all()?;
        drop(file);
        fs::rename(&next, self.path(name))?;
        self.written.insert(name.to_owned(), mark);
        Ok(())
    }

    /// Every file that was written or read here and is not in `keep` goes.
    pub fn keep_only(&mut self, keep: &dyn Fn(&str) -> bool) {
        let gone: Vec<String> = self.written.keys().filter(|n| !keep(n)).cloned().collect();
        for name in gone {
            let done = fs::remove_file(self.path(&name));
            if done.is_ok() || !self.path(&name).exists() {
                self.written.remove(&name);
            }
        }
    }

    /// What can be opened, as (name, head, body). Damaged and foreign files are passed over; half-written ones are
    /// removed.
    pub fn read(&mut self) -> Vec<(String, Value, Vec<u8>)> {
        let Some(key) = &self.key else { return Vec::new() };
        let mut found = Vec::new();
        for entry in fs::read_dir(&self.folder).into_iter().flatten().flatten() {
            let path = entry.path();
            if path.extension().is_some_and(|e| e == "new") {
                let _ = fs::remove_file(&path);
                continue;
            }
            let name = path.file_stem().and_then(|n| n.to_str()).map(str::to_owned);
            let Some(name) = name.filter(|_| path.extension().is_some_and(|e| e == "pin")) else {
                continue;
            };
            let Ok(mut bytes) = fs::read(&path) else { continue };
            if bytes.len() < NONCE_LEN {
                continue;
            }
            let mut sealed = bytes.split_off(NONCE_LEN);
            let Ok(nonce) = Nonce::try_assume_unique_for_key(&bytes) else { continue };
            let Ok(open) = key.open_in_place(nonce, Aad::from(name.as_bytes()), &mut sealed) else {
                continue;
            };
            let Some(length) = open.get(..4).and_then(|n| n.try_into().ok()).map(u32::from_be_bytes) else {
                continue;
            };
            let Some(end) = (length as usize).checked_add(4).filter(|e| *e <= open.len()) else {
                continue;
            };
            let Ok(head) = serde_json::from_slice(&open[4..end]) else { continue };
            self.written.insert(name.clone(), String::new());
            found.push((name, head, open[end..].to_vec()));
        }
        found
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn time_passing_lapses_a_pin_and_choosing_a_time_takes_nothing_away_at_once() {
        let day = |n: u64| n * DAY_MS;
        let forever = Limits::default();
        assert!(!forever.lapsed(0, day(10_000)));
        let month = forever.changed(&json!({"days": 30}), day(100)).unwrap();
        assert!(!month.lapsed(day(1), day(100)), "not the moment it is chosen");
        assert!(!month.lapsed(day(1), day(130) - 1) && month.lapsed(day(1), day(130)));
        assert!(!month.lapsed(day(120), day(149)) && month.lapsed(day(120), day(150)), "since last used");
    }

    #[test]
    fn limits_out_of_range_or_unknown_are_refused_whole() {
        let start = Limits::default();
        for bad in [
            json!({"pins": 19}), json!({"pins": 501}), json!({"megabytes": 49}), json!({"megabytes": 2001}),
            json!({"days": 7}), json!({"list": 24}), json!({"list": 501}), json!({"pins": "50"}),
            json!({"size": 1}), json!({"pins": 60, "days": 7}),
        ] {
            assert!(start.changed(&bad, 0).is_err(), "{bad}");
        }
        let got = start.changed(&json!({"pins": 500, "megabytes": 50, "days": 365, "list": 25}), 7).unwrap();
        let dir = tempfile::tempdir().unwrap();
        got.save(dir.path()).unwrap();
        assert_eq!(Limits::load(dir.path()), got);
    }
}
