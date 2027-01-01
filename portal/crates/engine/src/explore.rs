//! The file explorer's pages, answered for this device: `files_home`, `files_list`, `files_kinds` and the event
//! `files_recent` (`tasks/jobs/FILES-1_file_explorer.md`). What it may show: the receive folder and the folders the
//! owner chose here ([`crate::Host::folders`]). Other devices still look in through `browse`.
//!
//! The first answer ever walks the folders, so a shell asks for `files_*` on a thread of its own.

use std::{
    path::{Path, PathBuf},
    sync::Arc,
};

use joyportal_explore::{
    Explore,
    disk::RealDisk,
    hands::RealHands,
    places::{Around, Place},
    preview::{Made, Maker, Want},
};
use joyportal_link::lock;
use joyportal_sync::hub::Mode;
use serde_json::Value;
use sha2::{Digest, Sha256};

use crate::core::{Inner, hex};

/// An index older than this is made anew behind the answer.
const FRESH_MS: i64 = 60_000;
/// Where small pictures of his files are kept, in the engine's own folder, and the most they may take.
const PREVIEWS: &str = "previews";
const PREVIEWS_MAX: u64 = 200 << 20;

/// Stills come from the device's own system, as in the omniclip.
struct System(Arc<dyn crate::Host>);

impl Maker for System {
    fn make(&self, want: &Want) -> Result<Made, String> {
        if want.moving {
            return Err("There is no moving picture of that yet.".into());
        }
        let side = u16::try_from(want.side).unwrap_or(u16::MAX);
        let bytes = self.0.thumbnail(&want.file, side)?;
        // The system may give a far larger one than was asked for. What cannot be made smaller is kept as it came.
        let bytes = crate::pictures::small_jpeg(&bytes, want.side).unwrap_or(bytes);
        Ok(Made { form: "picture".into(), ext: "jpg".into(), bytes, more: Value::Null })
    }
}

/// The diaries of copying and moving, by which a cut job is tidied at the next start.
const JOBS: &str = "files-jobs";

/// Which folders the kept pictures and the index are of.
const OF: &str = "files-of";

fn is_preview(name: &str) -> bool {
    name.split_once('.').is_some_and(|(stem, _)| stem.len() == 32 && stem.bytes().all(|b| matches!(b, b'0'..=b'9' | b'a'..=b'f')))
}

/// Nothing stays of a folder he no longer shows, also when that changed while no explorer was open.
fn settle(dir: &Path, now: &[(String, PathBuf)]) {
    let all: Vec<_> = now.iter().map(|(_, p)| p.to_string_lossy()).collect();
    let of = hex(&Sha256::digest(all.join("\0").as_bytes()));
    if std::fs::read_to_string(dir.join(OF)).is_ok_and(|was| was == of) {
        return;
    }
    let _ = std::fs::remove_file(dir.join("files-index"));
    for item in std::fs::read_dir(dir.join(PREVIEWS)).into_iter().flatten().flatten() {
        if item.file_name().to_str().is_some_and(is_preview) {
            let _ = std::fs::remove_file(item.path());
        }
    }
    let _ = std::fs::create_dir_all(dir).and_then(|()| std::fs::write(dir.join(OF), of));
}

/// A kept small picture by the short name `files_preview` gave, and its type. Nothing but such a name is looked for.
pub fn preview(data_dir: &Path, name: &str) -> Option<(Vec<u8>, &'static str)> {
    let ending = name.split_once('.').filter(|_| is_preview(name))?.1;
    let kind = match ending {
        "jpg" => "image/jpeg",
        "png" => "image/png",
        "webp" => "image/webp",
        _ => return None,
    };
    Some((std::fs::read(data_dir.join(PREVIEWS).join(name)).ok()?, kind))
}

/// The explorer, and the folders it was told.
#[derive(Default)]
pub(crate) struct Explorer(Option<(Vec<(String, PathBuf)>, Around, Arc<Explore>)>);

/// The folders of now: the receive folder first, none twice.
fn folders(inner: &Inner) -> Vec<(String, PathBuf)> {
    let receive = lock(&inner.receive_dir).clone();
    let name = receive.file_name().map_or_else(|| "Joy Portal".into(), |n| n.to_string_lossy().into_owned());
    let mut all = if inner.host.shows_received() { vec![(name, receive)] } else { Vec::new() };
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

/// The drives of now. The engine's own folder is never one to look into, wherever it lies.
fn around(inner: &Inner) -> Around {
    let mut around = inner.host.around();
    for drive in &mut around.drives {
        drive.id = place(&(String::new(), drive.path.clone())).id;
    }
    around.shut.push(inner.data_dir.clone());
    around
}

pub(crate) fn explorer(inner: &Arc<Inner>) -> Arc<Explore> {
    let (now, about) = (folders(inner), around(inner));
    let mut slot = lock(&inner.explorer);
    if let Some((told, was, explore)) = &mut slot.0 {
        if *was != about {
            explore.set_around(about.clone());
            *was = about;
        }
        if *told != now {
            explore.set_places(now.iter().map(place).collect());
            settle(&inner.data_dir, &now);
            *told = now;
        }
        return explore.clone();
    }
    settle(&inner.data_dir, &now);
    // Weak: a walk that outlives the engine tells nobody.
    let me = Arc::downgrade(inner);
    let explore = Explore::new(Arc::new(RealDisk), hex(&inner.me.0), now.iter().map(place).collect())
        .around(about.clone())
        .remember(inner.data_dir.join("files-index"))
        .listen(Arc::new(move |name, data| {
            if let Some(inner) = me.upgrade().filter(|i| !i.stopping()) {
                inner.emit(name, data);
            }
        }))
        .behind(FRESH_MS)
        .previews(inner.data_dir.join(PREVIEWS), PREVIEWS_MAX, Arc::new(System(inner.host.clone())));
    // Only where the system can take things back: without its bin nothing of his is changed here.
    let explore = Arc::new(match inner.host.file_shell() {
        Some(shell) => explore.writes(inner.data_dir.join(JOBS), Arc::new(RealHands), Some(shell)),
        None => explore,
    });
    slot.0 = Some((now, about, explore.clone()));
    explore
}

/// How many bytes the volume of `path` has free, and how many in all.
pub fn disk_room(path: &Path) -> Option<(u64, u64)> {
    // The bin's folder may not be there yet: the volume is that of the folder above it.
    let there = path.ancestors().find(|p| p.is_dir())?;
    fs4::statvfs(there).ok().map(|d| (d.available_space(), d.total_space()))
}

/// Where the bin is the engine's own: lets go of what was in it for long enough, or what is in the way when room is
/// short, also while nobody looks at the files.
pub(crate) fn mind_bin(inner: &Arc<Inner>) {
    let mut wait = 30;
    loop {
        for _ in 0..wait * 2 {
            if inner.stopping() {
                return;
            }
            std::thread::sleep(std::time::Duration::from_millis(500));
        }
        crate::sharing::sweep(inner, std::time::SystemTime::now());
        if !inner.host.file_shell().is_some_and(|s| s.own_bin().is_some()) {
            return;
        }
        let now = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_or(0, |d| d.as_millis() as i64);
        explorer(inner).sweep_bin(now);
        wait = 600;
    }
}

pub(crate) fn ticket(inner: &Inner, paths: Vec<PathBuf>) -> Option<String> {
    lock(&inner.explorer).0.as_ref().map(|(_, _, explore)| explore.ticket(paths))
}

/// A device was removed: nothing of its pictures stays here.
pub(crate) fn forget_pictures(inner: &Inner) {
    match &lock(&inner.explorer).0 {
        Some((_, _, explore)) => explore.forget_pictures(),
        // Not looked at since the start: then they are still in the folder.
        None => {
            let _ = std::fs::remove_file(inner.data_dir.join(OF));
        }
    }
}

/// He chose or took away a folder.
pub(crate) fn changed(inner: &Arc<Inner>) {
    explorer(inner);
}

/// Nobody looks at the pages, or somebody does again.
pub(crate) fn rest(inner: &Inner, on: bool) {
    if let Some((_, _, explore)) = &lock(&inner.explorer).0 {
        explore.rest(on);
    }
}

/// Which of his other devices these things would leave as well: `files_bin_ask` only knows that they lie in a folder
/// that is kept the same, the folder service knows with whom.
fn reaches(inner: &Inner, args: &Value, answer: &mut Value) {
    if answer["in_kept"] != true {
        return;
    }
    let Ok(hub) = crate::folders::hub_of(inner) else { return };
    let real = |p: &Path| std::fs::canonicalize(p).ok();
    let items: Vec<PathBuf> = args["items"]
        .as_array()
        .into_iter()
        .flatten()
        .filter_map(|i| real(Path::new(i.as_str().or_else(|| i["path"].as_str())?)))
        .collect();
    let (mut found, mut with) = (false, std::collections::BTreeSet::new());
    for folder in hub.folders() {
        if real(&folder.path).is_some_and(|top| items.iter().any(|i| i.starts_with(&top))) {
            found = true;
            // What is done in a folder that only receives, or is a safe copy of another's, goes to nobody.
            if !folder.receives && folder.mode != Mode::Keep {
                with.extend(folder.with);
            }
        }
    }
    if !found {
        return;
    }
    let (mut ids, mut names) = (vec![hex(&inner.me.0)], Vec::new());
    for (id, p) in lock(&inner.door).peers().filter(|(id, _)| with.contains(&crate::folders::number(id))) {
        ids.push(hex(&id.0));
        names.push(p.name.as_str().to_owned());
    }
    answer["in_kept"] = (!with.is_empty()).into();
    answer["reaches"] = ids.into();
    answer["others"] = names.into();
}

/// `None`: not a command of the explorer's.
pub(crate) fn command(inner: &Arc<Inner>, cmd: &str, args: &Value) -> Option<Result<Value, String>> {
    if cmd == "app_share_files" {
        return Some(crate::sharing::command(inner, args));
    }
    if !cmd.starts_with("files_") {
        return None;
    }
    if let Some(answer) = crate::filesfar::command(inner, cmd, args) {
        return Some(answer);
    }
    let mut answer = explorer(inner).command(cmd, args)?;
    if let ("files_home" | "files_unfinished", Ok(answer)) = (cmd, &mut answer)
        && answer.get("unfinished").is_some()
    {
        crate::filesfar::mark_again(inner, &mut answer["unfinished"]);
    }
    if let (true, Ok(answer)) = (cmd.starts_with("files_bin"), &mut answer) {
        reaches(inner, args, answer);
    }
    // A call of a newer page: the same words as for every other command that is not here.
    Some(answer.map_err(|e| if e == format!("no {cmd}") { "This version of Joy Portal cannot do that.".into() } else { e }))
}
