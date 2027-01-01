//! Files for another app, by the system's own share sheet; and the folders of the program's own where things of another
//! device arrive for that. Such a folder is none of his places: it is lent to one job, and nothing else gets into it.

use std::{
    path::{Path, PathBuf},
    time::{Duration, SystemTime},
};

use crate::{
    Explore, Inner,
    disk::{Disk, RealDisk},
    list,
    places::Fault,
    put, read,
};

/// How long what was fetched for sharing stays: the other app may still be reading it.
const KEPT: Duration = Duration::from_secs(24 * 60 * 60);

impl Inner {
    /// The folder things of another device may arrive in: one of his, or one lent to a job. `true`: lent.
    pub(crate) fn landing(&self, path: &str) -> Result<(PathBuf, bool), Fault> {
        let asked = PathBuf::from(path);
        if self
            .lent
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .contains(&asked)
        {
            return Ok((asked, true));
        }
        Ok((read(&self.places).resolve(&*self.disk, path)?.0, false))
    }

    fn give_back(&self, dir: &Path) {
        self.lent
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .remove(dir);
    }
}

impl Explore {
    /// Whether the system here has a share sheet the host can open.
    pub fn shares(&self) -> bool {
        read(&self.inner.work)
            .and_then(|w| w.shell.clone())
            .is_some_and(|s| s.shares())
    }

    /// The real paths of files here that may be handed to another app. One that may not, and none may.
    pub fn shareable(&self, paths: &[String]) -> Result<Vec<PathBuf>, Fault> {
        let places = read(&self.inner.places);
        let mut all = Vec::new();
        for path in paths {
            let (real, _) = self.inner.changeable(&places, path)?;
            let seen = self
                .inner
                .disk
                .seen(&real)
                .map_err(|_| "That is no longer there")?;
            if seen.dir {
                return Err("Only files can be shared, not folders".into());
            }
            if seen.link {
                return Err("A link is left where it is".into());
            }
            if !all.contains(&real) {
                all.push(real);
            }
        }
        Ok(all)
    }

    /// Opens the system's share sheet with these. `false`: he is not looking at the app, so nothing was opened.
    pub fn share(&self, files: &[PathBuf]) -> Result<bool, Fault> {
        let shell = self
            .inner
            .work()?
            .shell
            .clone()
            .filter(|s| s.shares() && !files.is_empty());
        shell
            .ok_or("Files cannot be shared from here")?
            .share(files)
            .map_err(|_| "That could not be shared".into())
    }

    /// A new folder in `root`, which is the program's own, for one job that fetches for sharing.
    pub fn lend(&self, root: &Path) -> Result<PathBuf, Fault> {
        if self.inner.in_places(root) {
            return Err("There is no place to fetch that to".into());
        }
        let dir = root.join(put::fresh_id());
        let real = std::fs::create_dir_all(&dir)
            .and_then(|()| RealDisk.real(&dir))
            .map_err(|_| "There is no place to fetch that to")?;
        self.inner
            .lent
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .insert(real.clone());
        Ok(real)
    }

    /// What arrived in a lent folder, which nothing gets into any more. Not as many files as there should be, or
    /// anything but files: nothing of it may go on.
    pub fn arrived(&self, dir: &Path, count: u64) -> Result<Vec<PathBuf>, Fault> {
        self.inner.give_back(dir);
        let bad = || "Not everything arrived".to_string();
        let mut all = Vec::new();
        for one in std::fs::read_dir(dir).map_err(|_| bad())? {
            let one = one.map_err(|_| bad())?;
            if !one.file_type().is_ok_and(|t| t.is_file()) || all.len() >= list::PAGE {
                return Err(bad());
            }
            all.push(one.path());
        }
        all.sort();
        if all.is_empty() || all.len() as u64 != count {
            Err(bad())
        } else {
            Ok(all)
        }
    }

    /// Nothing of a lent folder is needed.
    pub fn discard(&self, dir: &Path) {
        self.inner.give_back(dir);
        if is_lent_name(dir) {
            let _ = std::fs::remove_dir_all(dir);
        }
    }

    /// Lets go of what was fetched for sharing more than a day before `now`. Only folders named by [`Explore::lend`].
    pub fn sweep_shared(&self, root: &Path, now: SystemTime) {
        for one in std::fs::read_dir(root).into_iter().flatten().flatten() {
            let dir = one.path();
            let lent = RealDisk.real(&dir).is_ok_and(|real| {
                self.inner
                    .lent
                    .lock()
                    .unwrap_or_else(|e| e.into_inner())
                    .contains(&real)
            });
            // A clock that was set back must not keep it for ever.
            let old = one
                .metadata()
                .and_then(|m| m.modified())
                .is_ok_and(|at| now.duration_since(at).unwrap_or_else(|e| e.duration()) > KEPT);
            if old && !lent && is_lent_name(&dir) && one.file_type().is_ok_and(|t| t.is_dir()) {
                let _ = std::fs::remove_dir_all(&dir);
            }
        }
    }
}

fn is_lent_name(dir: &Path) -> bool {
    dir.file_name()
        .and_then(|n| n.to_str())
        .is_some_and(put::is_id)
}
