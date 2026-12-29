//! The file explorer's pages, answered for this device: `files_home`, `files_list`, `files_kinds` and the event
//! `files_recent` (`tasks/jobs/FILES-1_file_explorer.md`). What it may show: the receive folder and the folders the
//! owner chose here ([`crate::Host::folders`]). Other devices still look in through `browse`.
//!
//! The first answer ever walks the folders, so a shell asks for `files_*` on a thread of its own.

use std::{path::PathBuf, sync::Arc};

use joyportal_explore::{Explore, disk::RealDisk, places::Place};
use joyportal_link::lock;
use serde_json::Value;
use sha2::{Digest, Sha256};

use crate::core::{Inner, hex};

/// An index older than this is made anew behind the answer.
const FRESH_MS: i64 = 60_000;

/// The explorer, and the folders it was told.
#[derive(Default)]
pub(crate) struct Explorer(Option<(Vec<(String, PathBuf)>, Arc<Explore>)>);

/// The folders of now: the receive folder first, none twice.
fn folders(inner: &Inner) -> Vec<(String, PathBuf)> {
    let receive = lock(&inner.receive_dir).clone();
    let name = receive.file_name().map_or_else(|| "Joy Portal".into(), |n| n.to_string_lossy().into_owned());
    let mut all = vec![(name, receive)];
    for (name, path) in inner.host.folders() {
        if !all.iter().any(|(_, p)| *p == path) {
            all.push((name, path));
        }
    }
    all
}

fn place((name, path): &(String, PathBuf)) -> Place {
    // The same folder keeps its id, whatever else is chosen or taken away.
    let id = hex(&Sha256::digest(path.to_string_lossy().as_bytes())[..8]);
    Place { id, name: name.clone(), path: path.clone() }
}

fn explorer(inner: &Arc<Inner>) -> Arc<Explore> {
    let now = folders(inner);
    let mut slot = lock(&inner.explorer);
    if let Some((told, explore)) = &mut slot.0 {
        if *told != now {
            explore.set_places(now.iter().map(place).collect());
            *told = now;
        }
        return explore.clone();
    }
    // Weak: a walk that outlives the engine tells nobody.
    let me = Arc::downgrade(inner);
    let explore = Explore::new(Arc::new(RealDisk), hex(&inner.me.0), now.iter().map(place).collect())
        .remember(inner.data_dir.join("files-index"))
        .listen(Arc::new(move |name, data| {
            if let Some(inner) = me.upgrade().filter(|i| !i.stopping()) {
                inner.emit(name, data);
            }
        }))
        .behind(FRESH_MS);
    let explore = Arc::new(explore);
    slot.0 = Some((now, explore.clone()));
    explore
}

/// `None`: not a command of the explorer's.
pub(crate) fn command(inner: &Arc<Inner>, cmd: &str, args: &Value) -> Option<Result<Value, String>> {
    if !cmd.starts_with("files_") {
        return None;
    }
    let answer = explorer(inner).command(cmd, args)?;
    // A call of a newer page: the same words as for every other command that is not here.
    Some(answer.map_err(|e| if e == format!("no {cmd}") { "This version of Joy Portal cannot do that.".into() } else { e }))
}
