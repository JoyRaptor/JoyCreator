//! Reads the state of the Syncthing already installed on this computer,
//! through its own local interface. GET only, loopback only. See the README.

use std::fmt;
use std::path::{Path, PathBuf};
use std::time::Duration;

use serde_json::Value;

mod config;
mod http;

pub use config::config_dirs;

/// What a folder is doing.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum State {
    /// Nothing left to fetch.
    UpToDate,
    /// Looking for changes.
    Scanning,
    /// Fetching now.
    Syncing,
    /// Files are waiting, but nothing is being fetched.
    Waiting,
    /// Paused by the owner.
    Paused,
    /// Something is wrong: see the folder's errors.
    Error,
    /// Syncthing did not say, or said something new.
    Unknown,
}

/// One shared folder.
#[derive(Clone, Debug)]
pub struct Folder {
    /// Syncthing's id for it.
    pub id: String,
    /// The owner's name for it (the id if none).
    pub label: String,
    /// What it is doing.
    pub state: State,
    /// 0 to 100; `None` when unknown or paused. 100 only with nothing left.
    pub percent: Option<u8>,
    /// Files, folders and deletions still to do.
    pub items_left: u64,
    /// Up to 20 problems, "file: reason".
    pub errors: Vec<String>,
}

/// Another device that Syncthing knows.
#[derive(Clone, Debug)]
pub struct Device {
    /// The owner's name for it (may be empty).
    pub name: String,
    /// Connected right now.
    pub connected: bool,
    /// Paused by the owner.
    pub paused: bool,
}

/// Everything read in one go.
#[derive(Clone, Debug)]
pub struct Snapshot {
    /// The folders.
    pub folders: Vec<Folder>,
    /// The other devices (not this one).
    pub devices: Vec<Device>,
    /// Up to 20 of Syncthing's recent errors.
    pub errors: Vec<String>,
}

/// Why nothing could be read. Never carries the key or a server's words.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Problem {
    /// No Syncthing settings were found.
    NotInstalled,
    /// Nothing answers where Syncthing should be.
    NotRunning,
    /// Syncthing did not accept the key.
    Refused,
    /// Its settings put it on an address that is not this computer only.
    NotLocal,
    /// It accepts only HTTPS, which this reader does not speak.
    NeedsHttps,
    /// It was too slow.
    TimedOut,
    /// Its settings or its answer could not be understood.
    Unreadable,
}

impl fmt::Display for Problem {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(match self {
            Problem::NotInstalled => "Syncthing was not found on this computer.",
            Problem::NotRunning => "Syncthing is installed but not running.",
            Problem::Refused => "Syncthing refused to answer.",
            Problem::NotLocal => {
                "Syncthing listens on a network address; Portal only talks to it on this computer."
            }
            Problem::NeedsHttps => "Syncthing is set to HTTPS only, which Portal cannot read yet.",
            Problem::TimedOut => "Syncthing took too long to answer.",
            Problem::Unreadable => "Syncthing's answer could not be understood.",
        })
    }
}

impl std::error::Error for Problem {}

/// The longest one question may take.
const TIMEOUT: Duration = Duration::from_secs(5);
const MOST_ERRORS: usize = 20;

/// Reads from the first of [`config_dirs`] that holds Syncthing's settings.
/// Call only after the owner has agreed to Portal reading its key.
pub fn read() -> Result<Snapshot, Problem> {
    let dir = config_dirs()
        .into_iter()
        .find(|d| d.join("config.xml").is_file())
        .ok_or(Problem::NotInstalled)?;
    read_from(&dir)
}

/// Reads with the settings folder given. Blocks; call it off the main thread.
pub fn read_from(config_dir: &Path) -> Result<Snapshot, Problem> {
    let path: PathBuf = config_dir.join("config.xml");
    let api = config::load(&path)?;
    let mut snapshot = snapshot(&api)?;
    // In case Syncthing ever echoes the key in a name or an error.
    let clean = |s: &mut String| *s = s.replace(api.key.as_str(), "[key]");
    for f in &mut snapshot.folders {
        clean(&mut f.id);
        clean(&mut f.label);
        f.errors.iter_mut().for_each(clean);
    }
    snapshot.devices.iter_mut().for_each(|d| clean(&mut d.name));
    snapshot.errors.iter_mut().for_each(clean);
    Ok(snapshot)
}

fn snapshot(api: &config::Api) -> Result<Snapshot, Problem> {
    let get = |path: &str| http::get(api, path, TIMEOUT);
    let me = text(&get("/rest/system/status")?, "myID");
    let folder_list = get("/rest/config/folders")?;
    let device_list = get("/rest/config/devices")?;
    let connections = get("/rest/system/connections")?;
    let system_errors = get("/rest/system/error")?;

    let mut folders = Vec::new();
    for f in list(&folder_list)? {
        let id = text(f, "id");
        let label = Some(text(f, "label"))
            .filter(|l| !l.is_empty())
            .unwrap_or_else(|| id.clone());
        let mut folder = Folder {
            id,
            label,
            state: State::Paused,
            percent: None,
            items_left: 0,
            errors: Vec::new(),
        };
        if f["paused"].as_bool() != Some(true) {
            let query = encode(&folder.id);
            // One folder that will not answer must not hide the others.
            match get(&format!("/rest/db/status?folder={query}")) {
                Ok(status) => fill(&mut folder, &status),
                Err(Problem::Unreadable) => folder.state = State::Unknown,
                Err(other) => return Err(other),
            }
            if folder.state == State::Error
                && let Ok(found) = get(&format!(
                    "/rest/folder/errors?folder={query}&page=1&perpage={MOST_ERRORS}"
                ))
            {
                folder.errors.extend(
                    found["errors"]
                        .as_array()
                        .into_iter()
                        .flatten()
                        .take(MOST_ERRORS)
                        .map(|e| format!("{}: {}", text(e, "path"), text(e, "error"))),
                );
            }
        }
        folders.push(folder);
    }

    let devices = list(&device_list)?
        .iter()
        .filter(|d| text(d, "deviceID") != me)
        .map(|d| Device {
            name: text(d, "name"),
            connected: connections["connections"][text(d, "deviceID")]["connected"].as_bool()
                == Some(true),
            paused: d["paused"].as_bool() == Some(true),
        })
        .collect();

    // Oldest first, and `null` when there are none.
    let mut errors: Vec<String> = system_errors["errors"]
        .as_array()
        .into_iter()
        .flatten()
        .rev()
        .take(MOST_ERRORS)
        .map(|e| text(e, "message"))
        .collect();
    errors.reverse();

    Ok(Snapshot {
        folders,
        devices,
        errors,
    })
}

fn fill(folder: &mut Folder, status: &Value) {
    let number = |key: &str| status[key].as_u64().unwrap_or(0);
    let word = text(status, "state");
    folder.items_left = number("needTotalItems");
    let reason = text(status, "error");
    folder.state = if word == "error" || number("pullErrors") > 0 || !reason.is_empty() {
        State::Error
    } else {
        match word.as_str() {
            "idle" if folder.items_left == 0 => State::UpToDate,
            "idle" | "sync-waiting" | "scan-waiting" | "clean-waiting" => State::Waiting,
            "scanning" | "cleaning" => State::Scanning,
            "syncing" | "sync-preparing" => State::Syncing,
            _ => State::Unknown,
        }
    };
    if !reason.is_empty() {
        folder.errors.push(reason);
    }
    if let (Some(all), Some(have)) = (
        status["globalBytes"].as_u64(),
        status["inSyncBytes"].as_u64(),
    ) {
        let done = if all == 0 {
            100
        } else {
            (u128::from(have.min(all)) * 100 / u128::from(all)) as u8
        };
        // Never "100 %" while something is still left, such as a deletion.
        folder.percent = Some(if folder.items_left > 0 {
            done.min(99)
        } else {
            done
        });
    }
}

fn list(value: &Value) -> Result<&Vec<Value>, Problem> {
    value.as_array().ok_or(Problem::Unreadable)
}

fn text(value: &Value, key: &str) -> String {
    value[key].as_str().unwrap_or_default().to_owned()
}

fn encode(s: &str) -> String {
    s.bytes()
        .map(|b| {
            if b.is_ascii_alphanumeric() || b"-_.~".contains(&b) {
                char::from(b).to_string()
            } else {
                format!("%{b:02X}")
            }
        })
        .collect()
}
