//! Previews: who makes them, and the store that keeps them under a limit.
//!
//! The pictures themselves are made by the host (Windows on the PC, Android
//! on the phone) behind [`Maker`]. What is made is kept in a folder of the
//! program's own, named by the file's path, size and time of change, so a
//! file that changed gets a new preview and the old one ages out. Nothing is
//! ever written beside the file that is previewed.

use crate::places::Fault;
use serde_json::{Value, json};
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::io;
use std::path::{Path, PathBuf};
use std::sync::Mutex;

/// What a preview is asked of.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Want {
    /// The file. It is only ever read.
    pub file: PathBuf,
    /// Its kind, as in the table of kinds.
    pub kind: &'static str,
    /// The longest side wanted, in pixels.
    pub side: u32,
    /// A strip of frames is wanted, not one still.
    pub moving: bool,
    /// How long it plays, where the file's head told.
    pub length_ms: Option<u64>,
}

/// A preview as it was made.
#[derive(Clone, Debug, PartialEq)]
pub struct Made {
    /// Its form: `picture`, `strip`, `words` and so on.
    pub form: String,
    /// The ending of the picture's file: `jpg`, `webp`, `png`. Letters and digits only.
    pub ext: String,
    /// The picture. Empty where everything is in `more`.
    pub bytes: Vec<u8>,
    /// What goes with it, as the page gets it: `{cols, rows, n}` of a strip, the words, the colours.
    pub more: Value,
}

/// Makes previews. It must only read the file it is given.
pub trait Maker: Send + Sync {
    /// Makes one preview, or says in plain words why not.
    fn make(&self, want: &Want) -> Result<Made, Fault>;
}

/// The sides previews are made in. What is asked is rounded up to one of
/// these, so that a few pixels more or less do not make a new picture.
pub const SIDES: [u32; 7] = [64, 240, 320, 480, 720, 1600, 2048];

/// The side a preview is made in when `asked` is wanted. `None`: not between 16 and 2048.
pub fn side_of(asked: u64) -> Option<u32> {
    if !(16..=2048).contains(&asked) {
        return None;
    }
    SIDES.iter().copied().find(|s| u64::from(*s) >= asked)
}

/// The name a preview is kept under: 32 letters that stand for this file as
/// it is now, this side, and still or strip.
pub fn key(path: &Path, size: u64, at: i64, side: u32, moving: bool) -> String {
    let mut hash = Sha256::new();
    hash.update(path.to_string_lossy().as_bytes());
    hash.update([0]);
    hash.update(size.to_le_bytes());
    hash.update(at.to_le_bytes());
    hash.update(side.to_le_bytes());
    hash.update([u8::from(moving)]);
    hash.finalize()
        .iter()
        .take(16)
        .map(|b| format!("{b:02x}"))
        .collect()
}

fn is_key(name: &str) -> bool {
    name.len() == 32
        && name
            .bytes()
            .all(|b| b.is_ascii_digit() || (b'a'..=b'f').contains(&b))
}

struct Entry {
    bytes: u64,
    used: u64,
    ext: String,
}

#[derive(Default)]
struct State {
    entries: HashMap<String, Entry>,
    total: u64,
    clock: u64,
}

/// The store of previews: one folder, never more than `cap` bytes in it.
pub struct Cache {
    dir: PathBuf,
    cap: u64,
    state: Mutex<State>,
}

impl Cache {
    /// Opens the store in `dir`, making the folder if need be, and takes
    /// stock of what is there. Only files this store named itself are
    /// counted, and only those are ever removed.
    pub fn open(dir: impl Into<PathBuf>, cap: u64) -> io::Result<Cache> {
        let dir = dir.into();
        std::fs::create_dir_all(&dir)?;
        // What is there, by key: the note's size and time, and the picture's ending and size.
        let mut notes: HashMap<String, (u64, std::time::SystemTime)> = HashMap::new();
        let mut pictures: HashMap<String, (String, u64)> = HashMap::new();
        for item in std::fs::read_dir(&dir)? {
            let Ok(item) = item else { continue };
            let Ok(name) = item.file_name().into_string() else {
                continue;
            };
            let Some((stem, ext)) = name.split_once('.') else {
                continue;
            };
            if !is_key(stem) {
                continue;
            }
            let Ok(meta) = item.metadata() else { continue };
            if ext.ends_with(".new") || ext == "new" {
                // Half written when the program stopped.
                let _ = std::fs::remove_file(item.path());
            } else if ext == "json" {
                notes.insert(
                    stem.into(),
                    (meta.len(), meta.modified().unwrap_or(std::time::UNIX_EPOCH)),
                );
            } else {
                pictures.insert(stem.into(), (ext.into(), meta.len()));
            }
        }
        // Oldest first, so that what was made last counts as used last.
        let mut by_age: Vec<(String, u64, std::time::SystemTime)> =
            notes.into_iter().map(|(k, (n, t))| (k, n, t)).collect();
        by_age.sort_by(|a, b| a.2.cmp(&b.2).then_with(|| a.0.cmp(&b.0)));
        let mut state = State::default();
        for (stem, note, _) in by_age {
            let (ext, bytes) = pictures.remove(&stem).unwrap_or_default();
            state.clock += 1;
            state.total += note + bytes;
            state.entries.insert(
                stem,
                Entry {
                    bytes: note + bytes,
                    used: state.clock,
                    ext,
                },
            );
        }
        // A picture without its note is of no use.
        for (stem, (ext, _)) in pictures {
            let _ = std::fs::remove_file(dir.join(format!("{stem}.{ext}")));
        }
        let cache = Cache {
            dir,
            cap,
            state: Mutex::new(state),
        };
        cache.trim(None);
        Ok(cache)
    }

    /// The folder the previews are kept in.
    pub fn dir(&self) -> &Path {
        &self.dir
    }

    /// How many bytes are kept now.
    pub fn total(&self) -> u64 {
        self.state.lock().unwrap_or_else(|e| e.into_inner()).total
    }

    /// How many previews are kept now.
    pub fn len(&self) -> usize {
        self.state
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .entries
            .len()
    }

    /// Whether nothing is kept.
    pub fn is_empty(&self) -> bool {
        self.len() == 0
    }

    fn note(&self, key: &str) -> PathBuf {
        self.dir.join(format!("{key}.json"))
    }

    /// The preview kept under `key`, as the page gets it: `{form, file?, …}`.
    /// `file` is the picture's short name in the store's folder, never a path.
    /// Asking counts as use: what is asked for is thrown out last.
    pub fn get(&self, key: &str) -> Option<Value> {
        let ext = {
            let mut state = self.state.lock().unwrap_or_else(|e| e.into_inner());
            state.clock += 1;
            let clock = state.clock;
            let entry = state.entries.get_mut(key)?;
            entry.used = clock;
            entry.ext.clone()
        };
        let found = std::fs::read(self.note(key))
            .ok()
            .and_then(|bytes| serde_json::from_slice::<Value>(&bytes).ok());
        let picture = self.dir.join(format!("{key}.{ext}"));
        match found {
            Some(mut note) if note.is_object() && (ext.is_empty() || picture.is_file()) => {
                if !ext.is_empty() {
                    note["file"] = format!("{key}.{ext}").into();
                }
                Some(note)
            }
            _ => {
                // Someone took it away, or it is damaged: it is made anew.
                self.forget(key);
                None
            }
        }
    }

    /// Keeps a preview under `key` and gives it as the page gets it. Older
    /// ones go until the store is under its limit again.
    pub fn put(&self, key: &str, made: &Made) -> io::Result<Value> {
        let bad = |why: &str| io::Error::new(io::ErrorKind::InvalidInput, why.to_string());
        if !is_key(key) {
            return Err(bad("not a key"));
        }
        let ext = if made.bytes.is_empty() {
            ""
        } else {
            made.ext.as_str()
        };
        if !made.bytes.is_empty()
            && (ext.is_empty()
                || ext == "json"
                || ext == "new"
                || !ext.bytes().all(|b| b.is_ascii_alphanumeric()))
        {
            return Err(bad("not an ending for a picture"));
        }
        let mut note = match &made.more {
            Value::Object(_) => made.more.clone(),
            Value::Null => json!({}),
            _ => {
                return Err(bad(
                    "what goes with a preview is a list of names and values",
                ));
            }
        };
        note["form"] = made.form.clone().into();
        let text = serde_json::to_vec(&note)?;
        let bytes = text.len() as u64 + made.bytes.len() as u64;
        if bytes > self.cap {
            return Err(bad("larger than all the previews may be together"));
        }
        self.forget(key);
        let write = |name: String, bytes: &[u8]| -> io::Result<PathBuf> {
            let end = self.dir.join(&name);
            let half = self.dir.join(format!("{name}.new"));
            std::fs::write(&half, bytes)
                .and_then(|()| std::fs::rename(&half, &end))
                .inspect_err(|_| {
                    let _ = std::fs::remove_file(&half);
                })?;
            Ok(end)
        };
        // The picture first: a note without its picture would be answered from.
        if !ext.is_empty() {
            write(format!("{key}.{ext}"), &made.bytes)?;
            note["file"] = format!("{key}.{ext}").into();
        }
        if let Err(e) = write(format!("{key}.json"), &text) {
            if !ext.is_empty() {
                let _ = std::fs::remove_file(self.dir.join(format!("{key}.{ext}")));
            }
            return Err(e);
        }
        {
            let mut state = self.state.lock().unwrap_or_else(|e| e.into_inner());
            state.clock += 1;
            let used = state.clock;
            state.total += bytes;
            state.entries.insert(
                key.into(),
                Entry {
                    bytes,
                    used,
                    ext: ext.into(),
                },
            );
        }
        self.trim(Some(key));
        Ok(note)
    }

    /// Throws out what was used longest ago until the store is under its limit.
    fn trim(&self, keep: Option<&str>) {
        loop {
            let oldest = {
                let state = self.state.lock().unwrap_or_else(|e| e.into_inner());
                if state.total <= self.cap {
                    return;
                }
                state
                    .entries
                    .iter()
                    .filter(|(k, _)| Some(k.as_str()) != keep)
                    .min_by_key(|(_, e)| e.used)
                    .map(|(k, _)| k.clone())
            };
            let Some(oldest) = oldest else { return };
            self.forget(&oldest);
        }
    }

    /// Takes one preview out of the store.
    pub fn forget(&self, key: &str) {
        let entry = {
            let mut state = self.state.lock().unwrap_or_else(|e| e.into_inner());
            let Some(entry) = state.entries.remove(key) else {
                return;
            };
            state.total = state.total.saturating_sub(entry.bytes);
            entry
        };
        let _ = std::fs::remove_file(self.note(key));
        if !entry.ext.is_empty() {
            let _ = std::fs::remove_file(self.dir.join(format!("{key}.{}", entry.ext)));
        }
    }

    /// Empties the store. Files in the folder that are not the store's own stay.
    pub fn clear(&self) {
        let keys: Vec<String> = self
            .state
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .entries
            .keys()
            .cloned()
            .collect();
        for key in keys {
            self.forget(&key);
        }
    }
}
