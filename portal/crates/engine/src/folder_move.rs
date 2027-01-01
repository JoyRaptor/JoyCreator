//! A shared folder gets another place on this device (`folder_move`).
//!
//! On the same drive it is one step. To another drive everything is copied beside its new place under a name of its own,
//! each file is read again and compared, and only then does the new one take over. The old folder stays; it only stops
//! being the shared one. What was begun stands on the disk first, so a stop at any moment is made good at the next look:
//! either all of it is at the new place, or nothing has changed.

use std::{
    collections::BTreeMap,
    fs::{self, File, FileTimes},
    io::{self, Read, Write},
    path::{Path, PathBuf},
    sync::Arc,
    thread,
    time::{Duration, Instant, SystemTime},
};

use joyportal_sync::{
    disk::{RealDisk, SIDE},
    hub::{Fid, Hub, Now},
};
use serde_json::{Value, json};
use sha2::{Digest, Sha256};

use crate::{
    core::{Inner, hex},
    folder_map::{self, Moving, clean},
    folders::{hub_of, why_not},
};

/// What says whose folder it is. Without it, it is a folder like any other.
const MARK: &str = "folder";
/// How long the service may take to let go of what it has open.
const LET_GO: Duration = Duration::from_secs(60);
/// So often is looked whether something changed while it was copied.
const ROUNDS: usize = 20;
/// So much stays free there.
const ROOM: u64 = 200_000_000;

const CHANGING: &str = "The files in it keep changing. Close the programs that work in it, then try again.";

fn could_not(e: &io::Error) -> String {
    // Windows' own number for a file that another program holds.
    if cfg!(windows) && e.raw_os_error() == Some(32) {
        return could_not(&io::ErrorKind::ResourceBusy.into());
    }
    match e.kind() {
        io::ErrorKind::PermissionDenied | io::ErrorKind::ResourceBusy => {
            "Something in it is still open in a program, or this place does not allow it. Close it, then try again.".into()
        }
        io::ErrorKind::StorageFull | io::ErrorKind::QuotaExceeded => "There is not enough room there.".into(),
        _ => format!("The disk did not work: {e}"),
    }
}

fn empty(path: &Path) -> bool {
    fs::read_dir(path).is_ok_and(|mut d| d.next().is_none())
}

fn there(path: &Path) -> bool {
    fs::symlink_metadata(path).is_ok()
}

/// The place he picked is taken itself if there is nothing in it. Else the folder goes inside, under its own name.
fn target(picked: &Path, name: &str) -> Result<PathBuf, String> {
    if picked.parent().is_some() && (!there(picked) || empty(picked)) {
        return Ok(picked.to_owned());
    }
    if !picked.is_dir() {
        return Err("That is not a folder.".into());
    }
    let inside = picked.join(clean(name));
    if there(&inside) && !empty(&inside) {
        return Err(format!("There is already something in {}.", inside.display()));
    }
    Ok(inside)
}

/// Moves it and answers when it is done, which takes as long as copying takes. `apart`: as if it were another drive.
pub(crate) fn go(inner: &Arc<Inner>, hub: &Hub, id: Fid, picked: &Path, apart: bool) -> Result<Value, String> {
    let (from, to, m) = {
        let _alone = inner.folder_map.alone();
        if folder_map::is_moving(inner, &id) {
            return Err("It is being moved already.".into());
        }
        let f = hub.folders().into_iter().find(|f| f.id == id).ok_or("That folder is not shared here.")?;
        if RealDisk::whose(&f.path) != Some(id) {
            return Err("The folder is not where it was. Show where it lies now first.".into());
        }
        let here = |p: &Path| fs::canonicalize(p).ok();
        if here(picked).is_some_and(|p| Some(p) == here(&f.path)) {
            return Err("It lies there already.".into());
        }
        // Also when he picks the folder it lies in, where it would go to its own place.
        let inside = picked.join(clean(&f.name));
        if here(&inside).is_some_and(|p| Some(p) == here(&f.path)) {
            return Err("It lies there already.".into());
        }
        let to = target(picked, &f.name)?;
        // Not in a shared folder, not in what another program keeps the same, not in the system's own.
        let new = !there(&to);
        fs::create_dir_all(&to).map_err(|e| could_not(&e))?;
        let fits = hub.check(&to).map_err(why_not);
        if new || fits.is_ok() {
            let _ = fs::remove_dir(&to);
        }
        fits?;
        let m = Moving { from: f.path.clone(), to: to.clone(), half: None, paused: f.paused };
        folder_map::moving(inner, id, Some(m.clone()), true).map_err(|e| format!("This could not be saved: {e}"))?;
        (f.path, to, m)
    };
    // The page says so from now on, also after a start in between.
    inner.emit("folder", json!({"id": hex(&id)}));
    let done = carry(inner, hub, id, &m, apart);
    let late = matches!(done, Ok(Some(false)));
    if inner.stopping() {
        // The next start makes it good.
        return Err("Joy Portal is closing. The folder is still where it was.".into());
    }
    let _alone = inner.folder_map.alone();
    let copied = match done {
        Ok(copied) => copied.is_some(),
        Err(why) => {
            again_one(inner, hub, id);
            return Err(why);
        }
    };
    let there = finish(inner, hub, id, &m);
    inner.emit("folder", json!({"id": hex(&id)}));
    folder_map::stir(inner);
    if there.is_err() {
        // It is done at the next look.
        folder_map::rests(inner, &id);
    }
    there?;
    if late {
        return Err(format!("It is at its new place now. But something that was saved in the old folder meanwhile could not be brought along. Look into {}.", from.display()));
    }
    let mut out = json!({"path": to.to_string_lossy()});
    if copied {
        out["old"] = from.to_string_lossy().into();
    }
    Ok(out)
}

/// All of it is at its new place after this, and the old one is no longer the shared one. If it was copied, the old one
/// still lies there; false: something that was saved there last could not be brought along.
fn carry(inner: &Arc<Inner>, hub: &Hub, id: Fid, m: &Moving, apart: bool) -> Result<Option<bool>, String> {
    let not_saved = |e: io::Error| format!("This could not be saved: {e}");
    hub.pause(&id, true).map_err(not_saved)?;
    // It says so itself, and holds its lock no longer. A phone's shared storage has no locks: there only its word counts,
    // and it must stand for a moment, so that it is not one from before.
    let quiet = || !RealDisk::in_use(&m.from) && hub.state(&id).is_some_and(|s| s.now == Now::Paused);
    let (began, mut looks) = (Instant::now(), 0);
    while looks < 4 {
        if began.elapsed() > LET_GO || inner.stopping() {
            return Err("It is busy at the moment. Try again in a minute.".into());
        }
        thread::sleep(Duration::from_millis(50));
        looks = if quiet() { looks + 1 } else { 0 };
    }
    let one_step = if apart { Err(io::ErrorKind::CrossesDevices.into()) } else { fs::rename(&m.from, &m.to) };
    match one_step {
        Ok(()) => {
            firm(&m.to.join(SIDE).join(MARK), &m.to);
            return Ok(None);
        }
        Err(e) if e.kind() == io::ErrorKind::CrossesDevices => {}
        Err(e) => return Err(could_not(&e)),
    }
    let name = m.to.file_name().ok_or("Choose a whole folder path.")?.to_string_lossy();
    let half = (1..1000)
        .map(|n| m.to.with_file_name(format!("{name} (coming {n})")))
        .find(|p| !there(p))
        .ok_or("Choose another place.")?;
    let known = Moving { half: Some(half.clone()), ..m.clone() };
    folder_map::moving(inner, id, Some(known), true).map_err(not_saved)?;
    let done = copy(inner, &m.from, &half)?;
    // From here on the new one is whole. Whichever of the two carries the mark is the folder.
    let marks = (half.join(SIDE).join(MARK), m.from.join(SIDE).join(MARK));
    copy_one(&marks.1, &marks.0, None).map_err(|e| could_not(&e))?;
    fs::rename(&half, &m.to).map_err(|e| could_not(&e))?;
    firm(&m.to.join(SIDE).join(MARK), &m.to);
    fs::rename(&marks.1, marks.1.with_extension("moved")).map_err(|e| could_not(&e))?;
    firm(&marks.1.with_extension("moved"), &m.from);
    Ok(Some(bring_late(&m.from, &m.to, Some(&done)).is_ok()))
}

/// What was named anew is so on the disk itself, before anybody relies on it. A drive that cannot do that is no worse
/// off than before.
fn firm(file: &Path, folder: &Path) {
    let _ = File::options().write(true).open(file).and_then(|f| f.sync_all());
    #[cfg(unix)]
    for dir in [file.parent(), folder.parent()].into_iter().flatten() {
        let _ = File::open(dir).and_then(|f| f.sync_all());
    }
    let _ = folder;
}

/// A program may have saved something in the old place after it was looked at for the last time. Nothing is deleted at
/// the new one. `done`: what was copied; without it, after a stop, the later one of the two counts.
fn bring_late(from: &Path, to: &Path, done: Option<&Things>) -> io::Result<()> {
    // Some drives keep time in steps of two seconds.
    const STEP: Duration = Duration::from_secs(2);
    let (old, new) = (things(from)?, things(to)?);
    let half = to.join(SIDE).join("in").join("late");
    for (p, is) in old.iter().filter(|(p, _)| !p.starts_with(SIDE)) {
        let Some((size, time)) = *is else {
            if !new.contains_key(p) && done.is_none_or(|d| !d.contains_key(p)) {
                fs::create_dir_all(to.join(p))?;
            }
            continue;
        };
        let late = match (done, new.get(p)) {
            (Some(done), _) => done.get(p) != Some(is),
            (None, None) => true,
            (None, Some(None)) => false,
            (None, Some(Some((s, t)))) => time > *t + STEP || *s != size && time > *t,
        };
        if late {
            fs::create_dir_all(half.parent().unwrap_or(to))?;
            let made = copy_one(&from.join(p), &half, Some(time))
                .and_then(|()| fs::create_dir_all(to.join(p).parent().unwrap_or(to)))
                .and_then(|()| fs::rename(&half, to.join(p)));
            if made.is_err() {
                let _ = fs::remove_file(&half);
            }
            made?;
        }
    }
    Ok(())
}

/// One word for all that lies in a folder: every name, size and time. Nothing if it cannot be read.
pub(crate) fn seal(top: &Path) -> Option<String> {
    let mut hash = Sha256::new();
    for (p, is) in things(top).ok()?.into_iter().filter(|(p, _)| !p.starts_with(SIDE)) {
        let time = |t: SystemTime| t.duration_since(SystemTime::UNIX_EPOCH).map_or(0, |d| d.as_nanos());
        hash.update(json!([p.to_string_lossy(), is.map(|f| (f.0, time(f.1).to_string()))]).to_string());
    }
    Some(hex(&<[u8; 32]>::from(hash.finalize())))
}

/// He showed where it lies now, while a move of it could not be made good.
pub(crate) fn shown(inner: &Arc<Inner>, hub: &Hub, id: Fid, path: &Path) {
    let Some(m) = folder_map::the_move(inner, &id) else { return };
    for old in [&m.from, &m.to].into_iter().filter(|p| *p != path) {
        folder_map::old_place(inner, id, old.clone());
    }
    if !m.paused {
        let _ = hub.pause(&id, false);
    }
    let _ = folder_map::moving(inner, id, None, false);
}

/// Old places on drives that were away stop being the shared one as soon as they are there again.
pub(crate) fn unmark(inner: &Arc<Inner>, hub: &Hub) {
    let old = folder_map::old_places(inner);
    if old.is_empty() {
        return;
    }
    let kept = hub.folders();
    for (id, path) in old {
        // On its way somewhere again, perhaps to there.
        if folder_map::is_moving(inner, &id) {
            continue;
        }
        // He has moved it back there.
        if kept.iter().any(|f| f.id == id && f.path == path) {
            folder_map::told_old(inner, &path);
        } else if RealDisk::whose(&path) == Some(id) {
            let mark = path.join(SIDE).join(MARK);
            if fs::rename(&mark, mark.with_extension("moved")).is_ok() {
                folder_map::told_old(inner, &path);
            }
        } else if path.join(SIDE).is_dir() {
            folder_map::told_old(inner, &path);
        }
    }
}

/// The service knows the new place, and goes on as before.
fn finish(inner: &Arc<Inner>, hub: &Hub, id: Fid, m: &Moving) -> Result<(), String> {
    hub.moved(&id, &m.to).map_err(why_not)?;
    if !m.paused {
        hub.pause(&id, false).map_err(|e| format!("This could not be saved: {e}"))?;
    }
    folder_map::moving(inner, id, None, false).map_err(|e| format!("This could not be saved: {e}"))
}

/// Makes good what a stop cut short, of all but those that run just now. Hold [`folder_map::Map::alone`].
pub(crate) fn again(inner: &Arc<Inner>) {
    let Ok(hub) = hub_of(inner) else { return };
    for id in folder_map::cut_short(inner) {
        again_one(inner, &hub, id);
    }
}

fn again_one(inner: &Arc<Inner>, hub: &Hub, id: Fid) {
    let Some(m) = folder_map::the_move(inner, &id) else { return };
    let told = || inner.emit("folder", json!({"id": hex(&id)}));
    let kept = hub.folders().into_iter().find(|f| f.id == id);
    let Some(kept) = kept else {
        // Let go of meanwhile. The half copy is ours alone. But where the old one is not to be seen, it may be all there is.
        if let Some(half) = m.half.as_ref().filter(|_| m.from.join(SIDE).is_dir()) {
            remove_half(half, &m);
        }
        let _ = folder_map::moving(inner, id, None, false);
        return;
    };
    let mine = |p: &Path| RealDisk::whose(p) == Some(id);
    // A power cut can keep the last step and lose the one before it. The mark is copied last, so this one is whole.
    if let Some(half) = m.half.as_ref().filter(|h| mine(h) && !mine(&m.from) && !there(&m.to) && h.parent() == m.to.parent()) {
        // Only where the old one is seen to be there without its mark, not where its drive is away.
        if m.from.join(SIDE).is_dir() {
            let _ = fs::rename(half, &m.to);
        }
    }
    if mine(&m.from) {
        // Not taken over yet: all is as it was. A whole copy that came as far as its name stays, as a folder like any other.
        if mine(&m.to) {
            let mark = m.to.join(SIDE).join(MARK);
            if fs::rename(&mark, mark.with_extension("moved")).is_err() {
                return folder_map::rests(inner, &id);
            }
        }
        if let Some(half) = &m.half {
            remove_half(half, &m);
        }
        if !m.paused && hub.pause(&id, false).is_err() {
            return folder_map::rests(inner, &id);
        }
        let _ = folder_map::moving(inner, id, None, false);
        told();
    } else if mine(&m.to) {
        if m.half.is_some() && kept.path != m.to {
            if m.from.join(SIDE).is_dir() {
                if bring_late(&m.from, &m.to, None).is_err() {
                    inner.error(&format!("{} is at its new place now. But something that was saved in the old folder last could not be brought along. Look into {}.", kept.name, m.from.display()));
                }
            } else {
                // Its drive is away. When it is back, it must not be taken for the shared one.
                folder_map::old_place(inner, id, m.from.clone());
            }
        }
        let done = if kept.path == m.to {
            let on = if m.paused { Ok(()) } else { hub.pause(&id, false) };
            on.and_then(|()| folder_map::moving(inner, id, None, false)).map_err(|e| e.to_string())
        } else {
            finish(inner, hub, id, &m)
        };
        if done.is_err() {
            return folder_map::rests(inner, &id);
        }
        told();
    } else {
        // A drive is away. It stays paused until it is there again.
        folder_map::rests(inner, &id);
    }
}

/// Only what this module made itself: a name it chose, beside the new place, written down before it was made.
fn remove_half(half: &Path, m: &Moving) {
    let ours = half.parent() == m.to.parent()
        && half.file_name().is_some_and(|n| n.to_string_lossy().ends_with(')') && n.to_string_lossy().contains(" (coming "));
    if ours && half.is_dir() {
        let _ = fs::remove_dir_all(half);
    }
}

// ---------------------------------------------------------------- copying

/// A folder or a file, with its size and its time.
type Things = BTreeMap<PathBuf, Option<(u64, SystemTime)>>;

/// Everything in it but what belongs to this one place: half files of the service, its lock, and the mark. Links are
/// not followed and not taken along; they are never shared either.
fn things(top: &Path) -> io::Result<Things> {
    let (mut all, mut look) = (Things::new(), vec![PathBuf::new()]);
    while let Some(dir) = look.pop() {
        for e in fs::read_dir(top.join(&dir))? {
            let e = e?;
            let (at, kind) = (dir.join(e.file_name()), e.file_type()?);
            let side = at.strip_prefix(SIDE).ok().map(Path::to_owned);
            if side.is_some_and(|s| s.starts_with("in") || s == Path::new("in-use") || s.starts_with(MARK)) {
                continue;
            }
            if kind.is_dir() {
                all.insert(at.clone(), None);
                look.push(at);
            } else if kind.is_file() {
                let m = e.metadata()?;
                all.insert(at, Some((m.len(), m.modified()?)));
            }
        }
    }
    Ok(all)
}

/// Copies one file, and reads both again: only what is the same counts.
fn copy_one(from: &Path, to: &Path, time: Option<SystemTime>) -> io::Result<()> {
    let sum = |f: &mut dyn Read, mut also: Option<&mut File>| -> io::Result<[u8; 32]> {
        let (mut hash, mut buf) = (Sha256::new(), vec![0; 1 << 20]);
        loop {
            let n = match f.read(&mut buf) {
                Ok(0) => return Ok(hash.finalize().into()),
                Ok(n) => n,
                Err(e) if e.kind() == io::ErrorKind::Interrupted => continue,
                Err(e) => return Err(e),
            };
            hash.update(&buf[..n]);
            if let Some(out) = also.as_deref_mut() {
                out.write_all(&buf[..n])?;
            }
        }
    };
    let mut out = File::create(to)?;
    let was = sum(&mut File::open(from)?, Some(&mut out))?;
    out.sync_all()?;
    if let Some(t) = time {
        // Where a system does not allow it, the file only looks newer than it is.
        let _ = out.set_times(FileTimes::new().set_modified(t));
    }
    drop(out);
    if sum(&mut File::open(to)?, None)? != was {
        return Err(io::Error::other("a file was not written as it is"));
    }
    Ok(())
}

/// The service hid it in the old place. Only for the looks of it, so nobody waits to see whether it worked.
fn hide(path: &Path) {
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        const NO_WINDOW: u32 = 0x0800_0000;
        let tool = Path::new(&std::env::var_os("SystemRoot").unwrap_or_default()).join("System32").join("attrib.exe");
        let _ = std::process::Command::new(tool).arg("+h").arg(path).creation_flags(NO_WINDOW).status();
    }
    let _ = path;
}

fn copy(inner: &Inner, from: &Path, to: &Path) -> Result<Things, String> {
    let e = |e: io::Error| could_not(&e);
    let mut done = Things::new();
    fs::create_dir(to).map_err(e)?;
    let room = fs4::available_space(to).map_err(e)?;
    for round in 0..ROUNDS {
        let all = things(from).map_err(e)?;
        if round == 0 {
            let bytes: u64 = all.values().flatten().map(|f| f.0).sum();
            if room < bytes.saturating_add(ROOM) {
                return Err("There is not enough room there.".into());
            }
        }
        let new: Vec<_> = all.iter().filter(|(p, is)| done.get(*p) != Some(is)).collect();
        // What was deleted, renamed or replaced meanwhile. The deepest first.
        let gone: Vec<PathBuf> =
            done.iter().filter(|(p, is)| all.get(*p).is_none_or(|n| n.is_some() != is.is_some())).map(|d| d.0.clone()).collect();
        if new.is_empty() && gone.is_empty() {
            return Ok(done);
        }
        for p in gone.iter().rev() {
            let (at, dir) = (to.join(p), done.remove(p).is_some_and(|d| d.is_none()));
            let _ = if dir { fs::remove_dir(&at) } else { fs::remove_file(&at) };
        }
        for (p, is) in new {
            if inner.stopping() {
                return Err("Joy Portal is closing.".into());
            }
            let at = to.join(p);
            let made = match is {
                None => fs::create_dir_all(&at).map(|()| if p == Path::new(SIDE) { hide(&at) }),
                Some((_, time)) => copy_one(&from.join(p), &at, Some(*time)),
            };
            match made {
                Ok(()) => {
                    done.insert(p.clone(), *is);
                }
                // It went while we were at it: the next look sees that.
                Err(e) if e.kind() == io::ErrorKind::NotFound && !there(&from.join(p)) => {}
                Err(e) => return Err(could_not(&e)),
            }
        }
        if round > 2 {
            thread::sleep(Duration::from_millis(500));
        }
    }
    Err(CHANGING.into())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_place_is_taken_itself_only_when_it_is_empty() {
        let t = tempfile::tempdir().unwrap();
        let at = |p: &str| t.path().join(p);
        fs::create_dir_all(at("empty")).unwrap();
        fs::create_dir_all(at("full/Art")).unwrap();
        fs::write(at("full/x"), "x").unwrap();
        assert_eq!(target(&at("empty"), "Art").unwrap(), at("empty"));
        assert_eq!(target(&at("new"), "Art").unwrap(), at("new"));
        assert_eq!(target(&at("full"), "Art").unwrap(), at("full/Art"));
        assert_eq!(target(&at("full"), "../b").unwrap(), at("full/b"));
        fs::write(at("full/Art/y"), "y").unwrap();
        assert!(target(&at("full"), "Art").is_err());
        assert!(target(&at("full/x"), "Art").is_err());
    }

    #[test]
    fn what_is_saved_in_the_old_place_at_the_last_moment_comes_along() {
        for known in [true, false] {
            let t = tempfile::tempdir().unwrap();
            let (from, to) = (t.path().join("from"), t.path().join("to"));
            let long_ago = SystemTime::now() - Duration::from_secs(1000);
            for top in [&from, &to] {
                fs::create_dir_all(top.join("deep")).unwrap();
                fs::create_dir_all(top.join(SIDE).join("in")).unwrap();
                for name in ["same.md", "deep/saved.md", "newer there.md"] {
                    fs::write(top.join(name), "one").unwrap();
                    File::options().write(true).open(top.join(name)).unwrap().set_modified(long_ago).unwrap();
                }
            }
            fs::write(from.join(SIDE).join("other"), "its own").unwrap();
            let done = things(&from).unwrap();
            fs::write(from.join("deep/saved.md"), "two!").unwrap();
            fs::create_dir_all(from.join("new/er")).unwrap();
            fs::write(from.join("new/er/made.md"), "three").unwrap();
            if !known {
                fs::write(to.join("newer there.md"), "he was here").unwrap();
            }
            bring_late(&from, &to, known.then_some(&done)).unwrap();
            let is = |name: &str| fs::read_to_string(to.join(name)).unwrap();
            assert_eq!((is("same.md"), is("deep/saved.md"), is("new/er/made.md")), ("one".into(), "two!".into(), "three".into()));
            assert_eq!(is("newer there.md"), if known { "one" } else { "he was here" });
            assert!(!to.join(SIDE).join("other").exists() && !to.join(SIDE).join("in/late").exists());
        }
    }

    #[test]
    fn a_seal_breaks_with_whatever_is_put_there_changed_or_taken_away() {
        let t = tempfile::tempdir().unwrap();
        let at = |p: &str| t.path().join(p);
        fs::create_dir_all(at("deep")).unwrap();
        fs::create_dir_all(at(SIDE)).unwrap();
        fs::write(at("deep/a.md"), "a").unwrap();
        let is = seal(t.path());
        assert!(is.is_some() && seal(t.path()) == is);
        fs::write(at(SIDE).join("portal.json"), "{}").unwrap();
        assert_eq!(seal(t.path()), is, "what belongs to the service does not count");
        fs::write(at("deep/b.md"), "").unwrap();
        assert_ne!(seal(t.path()), is);
        fs::remove_file(at("deep/b.md")).unwrap();
        assert_eq!(seal(t.path()), is);
        fs::write(at("deep/a.md"), "ab").unwrap();
        assert_ne!(seal(t.path()), is);
        fs::remove_file(at("deep/a.md")).unwrap();
        assert_ne!(seal(t.path()), is);
        assert_eq!(seal(&at("not there")), None);
    }
}
