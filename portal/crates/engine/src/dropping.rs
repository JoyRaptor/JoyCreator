//! A file dragged onto a place of another computer's screen: that computer says which folder is there, the file is
//! sent as any other, and on arrival is moved into it. Not certain: nothing is sent. Nothing is ever written over.

use std::{
    collections::{HashMap, VecDeque},
    fs, io,
    path::{Path, PathBuf},
    sync::Arc,
    time::{Duration, Instant},
};

use joyportal_contract::{
    DeviceId, Id, Message, Right,
    messages::{DropAsk, DropAt, DropInto},
    wire::Line,
};
use joyportal_link::{Talk, lock};
use joyportal_screen::source::pixel;
use serde_json::{Value, json};

use crate::core::{Inner, hex, random};

/// How long a folder stays chosen, for the file to arrive.
const KEPT: Duration = Duration::from_secs(3600);
const MANY: usize = 64;

#[derive(Default)]
pub(crate) struct Drops {
    /// Folders chosen here: for whom, which, since when.
    chosen: HashMap<[u8; 16], (DeviceId, PathBuf, Instant)>,
    /// Transfers that belong in one.
    into: HashMap<String, (DeviceId, [u8; 16])>,
    /// Transfers that arrived lately, should the word of where they belong come after them.
    landed: VecDeque<(String, DeviceId, Vec<PathBuf>)>,
    /// Ours that wait for an answer: to whom, over what, the files.
    asked: HashMap<[u8; 16], (DeviceId, Arc<Talk>, Vec<PathBuf>)>,
}

/// They ask what is at a place of our screen. Looking takes a moment, so not on the conversation's thread.
pub(crate) fn asked(inner: &Arc<Inner>, talk: &Arc<Talk>, m: &DropAsk) {
    let (me, t, m) = (inner.clone(), talk.clone(), m.clone());
    let look = move || {
        let folder = me.host.screens().and_then(|s| {
            let screen = s.screens().into_iter().find(|s| s.screen == m.screen)?;
            let x = screen.x + pixel(m.x, screen.width) as i32;
            let y = screen.y + pixel(m.y, screen.height) as i32;
            me.host.folder_at(x, y)
        });
        let name = folder
            .as_deref()
            .and_then(Path::file_name)
            .map(|n| n.to_string_lossy().into_owned())
            .unwrap_or_default();
        let answer = DropAt {
            req: m.req,
            sure: folder.is_some(),
            name: Line::tidy(&name),
        };
        if let Some(folder) = folder {
            let mut drops = lock(&me.drops);
            drops.chosen.retain(|_, c| c.2.elapsed() < KEPT);
            if drops.chosen.len() < MANY {
                let chosen = (t.peer(), folder, Instant::now());
                drops.chosen.insert(m.req.0, chosen);
            }
        }
        let _ = t.send(&answer.into());
    };
    inner.spawn("portal-drop", look);
}

/// Move what arrived into the chosen folder, under a name nothing has.
fn move_into(folder: &Path, from: &Path) -> io::Result<()> {
    let name = from
        .file_name()
        .map(|n| n.to_string_lossy().into_owned())
        .ok_or_else(|| io::Error::other("no name"))?;
    if from.is_dir() {
        let (stem, ext) = (name.as_str(), "");
        for n in 1..1000 {
            let to = folder.join(numbered(stem, ext, n));
            // A folder cannot be moved over anything that is there.
            if !to.exists() {
                return fs::rename(from, to);
            }
        }
        return Err(io::Error::other("no free name"));
    }
    let (stem, ext) = match name.rfind('.') {
        Some(i) if i > 0 => name.split_at(i),
        _ => (name.as_str(), ""),
    };
    for n in 1..1000 {
        let to = folder.join(numbered(stem, ext, n));
        match fs::File::create_new(&to) {
            // This replaces only the empty file just made. Across drives it is copied instead.
            Ok(mut made) => {
                if fs::rename(from, &to).is_ok() {
                    return Ok(());
                }
                let copied = fs::File::open(from).and_then(|mut f| io::copy(&mut f, &mut made));
                return match copied.and_then(|_| made.sync_all()) {
                    Ok(()) => fs::remove_file(from),
                    Err(e) => {
                        let _ = fs::remove_file(&to);
                        Err(e)
                    }
                };
            }
            Err(_) if to.exists() => {}
            Err(e) => return Err(e),
        }
    }
    Err(io::Error::other("no free name"))
}

fn numbered(stem: &str, ext: &str, n: u32) -> String {
    if n == 1 {
        format!("{stem}{ext}")
    } else {
        format!("{stem} ({n}){ext}")
    }
}

fn settle(inner: &Inner, peer: DeviceId, folder: &Path, files: &[PathBuf]) {
    let ok = files.iter().all(|f| move_into(folder, f).is_ok());
    let name = folder.file_name().map(|n| n.to_string_lossy().into_owned());
    inner.emit(
        "dropped",
        json!({"from": hex(&peer.0), "folder": name, "ok": ok}),
    );
    if !ok {
        inner.error("A dropped file could not be put in that folder. It is in the receive folder.");
    }
}

/// Their word that a transfer belongs in a folder we named.
pub(crate) fn into(inner: &Inner, peer: DeviceId, m: &DropInto) {
    let job = hex(&m.job.0);
    let ready = {
        let mut drops = lock(&inner.drops);
        let Some((_, folder, _)) = drops.chosen.get(&m.drop.0).filter(|c| c.0 == peer) else {
            return;
        };
        let folder = folder.clone();
        match drops.landed.iter().position(|l| l.0 == job && l.1 == peer) {
            Some(i) => drops.landed.remove(i).map(|l| (folder, l.2)),
            None => {
                if drops.into.len() < MANY * 4 {
                    drops.into.insert(job, (peer, m.drop.0));
                }
                None
            }
        }
    };
    if let Some((folder, files)) = ready {
        settle(inner, peer, &folder, &files);
    }
}

/// A transfer arrived whole.
pub(crate) fn landed(inner: &Inner, job: &str, peer: DeviceId, files: &[PathBuf]) {
    let folder = {
        let mut drops = lock(&inner.drops);
        match drops.into.remove(job) {
            Some((from, drop)) if from == peer => {
                drops.chosen.get(&drop).map(|c| c.1.clone())
            }
            _ => {
                drops
                    .landed
                    .push_back((job.to_owned(), peer, files.to_vec()));
                if drops.landed.len() > MANY {
                    drops.landed.pop_front();
                }
                None
            }
        }
    };
    if let Some(folder) = folder {
        settle(inner, peer, &folder, files);
    }
}

/// Ask what is there; the files go when the answer is sure.
pub(crate) fn command(
    inner: &Inner,
    to: DeviceId,
    args: &Value,
    paths: Vec<PathBuf>,
) -> Result<Value, String> {
    let may = inner
        .state()
        .you_may
        .get(&to)
        .is_some_and(|r| r.has(Right::SendFiles));
    if !may {
        return Err("That device does not take files from this one.".into());
    }
    let at = |key: &str| {
        args[key]
            .as_f64()
            .map(crate::watch::position)
            .ok_or_else(|| format!("\"{key}\" is missing."))
    };
    let req = Id(random());
    let ask = Message::from(DropAsk {
        req,
        screen: u8::try_from(args["screen"].as_u64().unwrap_or(0))
            .map_err(|_| "No such screen.")?,
        x: at("x")?,
        y: at("y")?,
    });
    let gone = || "That device cannot be reached right now.".to_owned();
    let talk = inner.talk_for(to, &ask).ok_or_else(gone)?;
    {
        let mut drops = lock(&inner.drops);
        if drops.asked.len() >= MANY {
            drops.asked.clear();
        }
        drops.asked.insert(req.0, (to, talk.clone(), paths));
    }
    if talk.send(&ask).is_err() {
        lock(&inner.drops).asked.remove(&req.0);
        return Err("Joy Portal on that device needs an update for this.".into());
    }
    Ok(json!({ "drop": hex(&req.0) }))
}

pub(crate) fn answered(inner: &Arc<Inner>, talk: &Arc<Talk>, m: &DropAt) {
    let Some((to, over, paths)) = lock(&inner.drops).asked.remove(&m.req.0) else {
        return;
    };
    if !Arc::ptr_eq(&over, talk) {
        return;
    }
    let drop = hex(&m.req.0);
    let mut event = json!({"drop": drop, "to": hex(&to.0), "sure": m.sure});
    if m.sure {
        event["name"] = json!(m.name.as_str());
        match crate::jobs::send(inner, to, paths) {
            Ok(job) => {
                let parts = lock(&inner.jobs).parts(&job).unwrap_or_default();
                for part in parts {
                    if let Some(id) = crate::commands::id_of(&part) {
                        let _ = talk.send(&DropInto { drop: m.req, job: id }.into());
                    }
                }
                event["job"] = json!(job);
            }
            Err(why) => {
                inner.error(&why);
                event["sure"] = json!(false);
            }
        }
    }
    inner.emit("drop", event);
}

/// `Failed` for our question. True when it was about a drop.
pub(crate) fn ended(inner: &Inner, req: Id) -> bool {
    let Some((to, ..)) = lock(&inner.drops).asked.remove(&req.0) else {
        return false;
    };
    inner.emit(
        "drop",
        json!({"drop": hex(&req.0), "to": hex(&to.0), "sure": false}),
    );
    true
}
