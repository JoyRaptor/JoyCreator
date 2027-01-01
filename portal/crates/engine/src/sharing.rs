//! `app_share_files`: files for another app, by the system's own share sheet (`CONTRACT.md`, section 9). Files of this
//! device are handed over where they lie; those of another own device are fetched first, by the same way as into a folder
//! here, into a folder of the engine's own that is emptied after a day. Nothing leaves before he taps in the sheet.

use std::{
    collections::HashMap,
    path::{Path, PathBuf},
    sync::Arc,
    time::SystemTime,
};

use joyportal_explore::{Explore, far::Wanted, list::PAGE};
use joyportal_link::lock;
use serde_json::{Value, json};

use crate::{
    core::{Inner, hex},
    explore::explorer,
    filesfar::{bring, named, reachable},
};

/// Where files of another device wait to be shared, in the engine's own folder.
const SHARED: &str = "files-share";

/// What is to be shared once it is all here.
pub(crate) struct Share {
    /// Files of this device, as the page named them.
    here: Vec<String>,
    /// `None`: still under way.
    fetched: Option<Vec<PathBuf>>,
}

/// By the job that fetches.
pub(crate) type Shares = HashMap<String, Share>;

pub(crate) fn command(inner: &Arc<Inner>, args: &Value) -> Result<Value, String> {
    let explore = explorer(inner);
    if !explore.shares() {
        return Err("Files cannot be shared from here".into());
    }
    if let Some(job) = args["job"].as_str() {
        return if ready(inner, &explore, job)? { Ok(json!({"shared": true})) } else { Err("That could not be shared".into()) };
    }
    let files = args["files"].as_array().filter(|f| !f.is_empty() && f.len() <= PAGE);
    let (mut here, mut there, mut of) = (Vec::new(), Vec::new(), None);
    for file in files.ok_or("That is too many at once, or none")? {
        let path = file.as_str().or_else(|| file["path"].as_str()).unwrap_or_default().to_owned();
        let side = match named(inner, file) {
            None => &mut here,
            Some(id) => {
                let id = id?;
                if of.is_some_and(|of| of != id) {
                    return Err("Things of two devices cannot be brought at once".into());
                }
                of = Some(id);
                &mut there
            }
        };
        if !side.contains(&path) {
            side.push(path);
        }
    }
    // Looked at before anything is fetched, and again when it goes.
    let local = explore.shareable(&here)?;
    let Some(of) = of else {
        return if explore.share(&local)? { Ok(json!({"shared": true})) } else { Err("That could not be shared".into()) };
    };
    reachable(inner, of)?;
    let dir = explore.lend(&inner.data_dir.join(SHARED))?;
    let to = json!({"how": "copy", "to": {"path": dir.to_string_lossy()}});
    let begun = explore.wanted(&to, &hex(&of.0), &there).and_then(|wanted| {
        let job = wanted.id.clone();
        lock(&inner.far).shares.insert(job.clone(), Share { here, fetched: None });
        bring(inner, of, wanted, &there, None).inspect_err(|_| {
            lock(&inner.far).shares.remove(&job);
        })
    });
    match begun {
        Ok(begun) => Ok(json!({"job": begun["job"]})),
        Err(why) => {
            explore.discard(&dir);
            Err(why)
        }
    }
}

/// Opens the sheet with what a job fetched, and what was chosen here along with it. `false`: he looks at something else.
fn ready(inner: &Inner, explore: &Explore, job: &str) -> Result<bool, String> {
    let (here, fetched) = {
        let far = lock(&inner.far);
        let share = far.shares.get(job).ok_or("That is no longer here. Choose the files again")?;
        (share.here.clone(), share.fetched.clone().ok_or("That is still under way")?)
    };
    let mut all = explore.shareable(&here)?;
    if !fetched.iter().all(|f| f.is_file()) {
        return Err("That is no longer here. Choose the files again".into());
    }
    all.extend(fetched);
    explore.share(&all)
}

/// What is told of a job that fetches for sharing, and what comes of it at its end. The folder it fetches to is nothing
/// for a page, and there is nothing to take back: what he has is as it was.
pub(crate) fn told(inner: &Arc<Inner>, wanted: &Wanted, now: &mut Value) {
    now["what"] = "share".into();
    now["to"] = json!({"device": "here", "path": ""});
    for key in ["undo", "again", "kept_both"] {
        if let Some(now) = now.as_object_mut() {
            now.remove(key);
        }
    }
    for one in now["failed"].as_array_mut().into_iter().flatten() {
        if one["path"] == wanted.to.as_str() {
            one["path"] = "".into();
        }
    }
    if now["state"] == "moving" {
        return;
    }
    let (explore, dir) = (explorer(inner), Path::new(&wanted.to));
    let whole = now["state"] == "done" && now["failed"].as_array().is_none_or(Vec::is_empty);
    let end = if whole && !wanted.stopped() {
        explore.arrived(dir, now["count"].as_u64().unwrap_or(0)).and_then(|files| {
            if let Some(share) = lock(&inner.far).shares.get_mut(&wanted.id) {
                share.fetched = Some(files);
            }
            ready(inner, &explore, &wanted.id)
        })
    } else {
        Err("Not everything arrived, so nothing was shared".into())
    };
    match end {
        Ok(shared) => now["shared"] = shared.into(),
        Err(why) => {
            lock(&inner.far).shares.remove(&wanted.id);
            explore.discard(dir);
            if wanted.stopped() {
                now["state"] = "stopped".into();
            } else {
                now["state"] = "failed".into();
                if now["failed"].as_array().is_none_or(Vec::is_empty) {
                    now["failed"] = json!([{"path": "", "why": why}]);
                }
            }
        }
    }
}

/// Lets go of what was fetched for sharing more than a day ago.
pub(crate) fn sweep(inner: &Arc<Inner>, now: SystemTime) {
    explorer(inner).sweep_shared(&inner.data_dir.join(SHARED), now);
    lock(&inner.far).shares.retain(|_, share| share.fetched.as_ref().is_none_or(|all| all.iter().all(|f| f.is_file())));
}
