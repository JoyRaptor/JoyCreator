//! One engine per process, for trying two computers by hand.
//!
//! **Test only.** It keeps the device's secret key in a plain file in the data folder. Never use it for devices
//! that matter.
//!
//! ```text
//! cargo run -p joyportal-engine --example two_ends -- <folder> <name>
//! pair_open                                  (on the first)
//! pair_join {"ticket":"…"}                   (on the second)
//! pair_answer {"yes":true}                   (on both, when the numbers match)
//! devices
//! send_files {"to":"<id>","paths":["…"]}
//! set_mine {"id":"<id>","mine":true}
//! quit
//! ```
//! A whole command as JSON works too. No relay; devices on one network find each other.
//! With JOYPORTAL_FAR set, the free public relays are used, so the two may be in different homes.

use std::{fs, io::BufRead, path::PathBuf, sync::Arc};

use joyportal_engine::{Config, Engine, Kind, Relay, Vault, VaultError};
use serde_json::{Value, json};

/// TEST ONLY: secrets in plain files.
struct FileVault(PathBuf);

impl FileVault {
    fn file(&self, name: &str) -> PathBuf {
        let safe: String = name
            .chars()
            .map(|c| if c.is_ascii_alphanumeric() { c } else { '_' })
            .collect();
        self.0.join(format!("TEST-ONLY-{safe}"))
    }
}

fn said(e: std::io::Error) -> VaultError {
    VaultError(e.to_string())
}

impl Vault for FileVault {
    fn read(&self, name: &str) -> Result<Option<zeroize::Zeroizing<Vec<u8>>>, VaultError> {
        match fs::read(self.file(name)) {
            Ok(bytes) => Ok(Some(bytes.into())),
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(None),
            Err(e) => Err(said(e)),
        }
    }
    fn write(&self, name: &str, secret: &[u8]) -> Result<(), VaultError> {
        fs::create_dir_all(&self.0).map_err(said)?;
        fs::write(self.file(name), secret).map_err(said)
    }
    fn delete(&self, name: &str) -> Result<(), VaultError> {
        match fs::remove_file(self.file(name)) {
            Err(e) if e.kind() != std::io::ErrorKind::NotFound => Err(said(e)),
            _ => Ok(()),
        }
    }
}

fn main() {
    let mut args = std::env::args().skip(1);
    let (Some(folder), Some(name)) = (args.next(), args.next()) else {
        eprintln!("usage: two_ends <folder> <name>");
        return;
    };
    // For two homes: the free public relays help the two sides meet. What passes is encrypted end to end.
    let far = std::env::var_os("JOYPORTAL_FAR").is_some();
    let folder = std::path::absolute(folder).expect("a folder path");
    let config = Config {
        data_dir: folder.join("data"),
        receive_dir: folder.join("received"),
        name,
        kind: Kind::Computer,
        vault: Box::new(FileVault(folder.join("vault"))),
        relay: if far { Relay::Default } else { Relay::Off },
        host: None,
        folder_record: None,
    };
    let print = Arc::new(|event: String| {
        // The picture of the code is long and of no use in a terminal.
        println!("< {event}");
    });
    // This computer only, for a test that must not show itself on the network.
    let start = if std::env::var_os("JOYPORTAL_LOOPBACK").is_some() {
        Engine::start_local(config, print)
    } else {
        Engine::start(config, print)
    };
    let engine = match start {
        Ok(engine) => engine,
        Err(why) => return eprintln!("{why}"),
    };
    println!("Running. TEST ONLY: the key is in a plain file.");
    for line in std::io::stdin().lock().lines().map_while(Result::ok) {
        let line = line.trim();
        if line == "quit" {
            break;
        }
        if line.is_empty() {
            continue;
        }
        let command = if line.starts_with('{') {
            line.to_owned()
        } else {
            let (cmd, rest) = line.split_once(' ').unwrap_or((line, "{}"));
            let args: Value = serde_json::from_str(rest).unwrap_or_else(|_| json!({}));
            json!({"cmd": cmd, "args": args}).to_string()
        };
        let mut reply: Value = serde_json::from_str(&engine.command(&command)).unwrap_or_default();
        if let Some(qr) = reply.pointer_mut("/data/qr") {
            *qr = json!("(svg)");
        }
        println!("{reply}");
    }
    engine.stop();
}
