//! The few things the standard library cannot do safely enough. The only place with unsafe calls, all of them to the system.
#![allow(unsafe_code)]
use crate::core::Stat;
use std::ffi::OsString;
use std::io;
use std::path::Path;

/// What lies at a path.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Kind {
    /// A plain file.
    File,
    /// A plain folder.
    Dir,
    /// A link, a file that is only in somebody's cloud, a device: never followed, never opened.
    Other,
}

/// The file is just in use, or we may not touch it: try again later.
pub fn busy(e: &io::Error) -> bool {
    #[cfg(windows)]
    { matches!(e.raw_os_error(), Some(5 | 32 | 33 | 170 | 303 | 1224)) }
    #[cfg(not(windows))]
    { matches!(e.raw_os_error(), Some(libc::EACCES | libc::EPERM | libc::EBUSY | libc::ETXTBSY)) }
}
/// Nothing lies there.
pub fn absent(e: &io::Error) -> bool { matches!(e.kind(), io::ErrorKind::NotFound | io::ErrorKind::NotADirectory) || cfg!(windows) && matches!(e.raw_os_error(), Some(2 | 3 | 267)) }

#[cfg(windows)]
mod os {
    use super::*;
    use std::os::windows::ffi::{OsStrExt, OsStringExt};
    use std::os::windows::fs::OpenOptionsExt;
    use std::os::windows::io::AsRawHandle;
    use windows_sys::Win32::Foundation::HANDLE;
    use windows_sys::Win32::Storage::FileSystem::*;
    use windows_sys::Win32::System::IO::*;
    use windows_sys::Win32::System::WindowsProgramming::DRIVE_FIXED;
    use std::sync::atomic::{AtomicBool, Ordering::Relaxed};

    fn wide(p: &Path) -> Vec<u16> { p.as_os_str().encode_wide().chain([0]).collect() }
    fn ok(r: i32) -> io::Result<()> { if r == 0 { Err(io::Error::last_os_error()) } else { Ok(()) } }
    fn ns(t: i64) -> i64 { t.saturating_sub(116_444_736_000_000_000).saturating_mul(100) }
    /// Links, junctions and files that would first have to be fetched from a cloud.
    fn kind(attr: u32) -> Kind {
        const RECALL: u32 = FILE_ATTRIBUTE_RECALL_ON_DATA_ACCESS | FILE_ATTRIBUTE_RECALL_ON_OPEN | FILE_ATTRIBUTE_OFFLINE;
        if attr & (RECALL | FILE_ATTRIBUTE_REPARSE_POINT | FILE_ATTRIBUTE_DEVICE) != 0 { Kind::Other } else if attr & FILE_ATTRIBUTE_DIRECTORY != 0 { Kind::Dir } else { Kind::File }
    }
    fn handle_info(h: HANDLE) -> io::Result<(Kind, Stat)> {
        let mut i: BY_HANDLE_FILE_INFORMATION = unsafe { std::mem::zeroed() };
        ok(unsafe { GetFileInformationByHandle(h, &mut i) })?;
        let two = |a: u32, b: u32| (a as u64) << 32 | b as u64;
        let mut b: FILE_BASIC_INFO = unsafe { std::mem::zeroed() };
        let r = unsafe { GetFileInformationByHandleEx(h, FileBasicInfo, std::ptr::addr_of_mut!(b).cast(), std::mem::size_of::<FILE_BASIC_INFO>() as u32) };
        Ok((kind(i.dwFileAttributes), Stat { changed: if r == 0 { 0 } else { b.ChangeTime }, ino: two(i.nFileIndexHigh, i.nFileIndexLow), size: two(i.nFileSizeHigh, i.nFileSizeLow), mtime: ns(two(i.ftLastWriteTime.dwHighDateTime, i.ftLastWriteTime.dwLowDateTime) as i64) }))
    }
    /// For writing, while nobody else writes to it.
    pub fn open_alone(p: &Path) -> io::Result<std::fs::File> { std::fs::File::options().write(true).share_mode(FILE_SHARE_READ | FILE_SHARE_DELETE).open(p) }
    pub fn doubtful(_: &Path) -> bool { false }
    pub fn stat_open(f: &std::fs::File) -> io::Result<Stat> { handle_info(f.as_raw_handle() as HANDLE).map(|i| i.1) }
    pub fn stat(p: &Path) -> io::Result<Option<(Kind, Stat)>> {
        // asks only for the attributes, so that it works even while a program has the file locked
        let f = std::fs::File::options().access_mode(FILE_READ_ATTRIBUTES).custom_flags(FILE_FLAG_BACKUP_SEMANTICS | FILE_FLAG_OPEN_REPARSE_POINT).open(p);
        match f { Ok(f) => handle_info(f.as_raw_handle() as HANDLE).map(Some), Err(e) if absent(&e) => Ok(None), Err(e) => Err(e) }
    }
    pub fn list(dir: &Path) -> io::Result<Vec<(OsString, Kind, Stat)>> {
        let f = std::fs::File::options().access_mode(FILE_LIST_DIRECTORY).custom_flags(FILE_FLAG_BACKUP_SEMANTICS | FILE_FLAG_OPEN_REPARSE_POINT).open(dir)?;
        let mut out = vec![];
        let mut buf = vec![0u64; 16 * 1024]; // u64, because the system wants it aligned to 8
        loop {
            let r = unsafe { GetFileInformationByHandleEx(f.as_raw_handle() as HANDLE, FileIdBothDirectoryInfo, buf.as_mut_ptr().cast(), (buf.len() * 8) as u32) };
            if r == 0 {
                let e = io::Error::last_os_error();
                return if e.raw_os_error() == Some(18) { Ok(out) } else { Err(e) }; // 18: no more files
            }
            let mut at = 0usize;
            loop {
                // SAFETY: the system filled the buffer with a chain of these records, each at a multiple of 8
                let (e, name) = unsafe {
                    let e = &*(buf.as_ptr().cast::<u8>().add(at).cast::<FILE_ID_BOTH_DIR_INFO>());
                    (e, std::slice::from_raw_parts(std::ptr::addr_of!(e.FileName).cast::<u16>(), e.FileNameLength as usize / 2))
                };
                if name != [46] && name != [46, 46] { out.push((OsString::from_wide(name), kind(e.FileAttributes), Stat { changed: e.ChangeTime, ino: e.FileId as u64, size: e.EndOfFile as u64, mtime: ns(e.LastWriteTime) })); }
                if e.NextEntryOffset == 0 { break; }
                at += e.NextEntryOffset as usize;
            }
        }
    }
    pub fn rename_new(from: &Path, to: &Path) -> io::Result<bool> {
        match ok(unsafe { MoveFileExW(wide(from).as_ptr(), wide(to).as_ptr(), 0) }) { Err(e) if matches!(e.raw_os_error(), Some(80 | 183)) => Ok(false), r => r.map(|_| true) }
    }
    pub fn rename_over(from: &Path, to: &Path) -> io::Result<()> { ok(unsafe { MoveFileExW(wide(from).as_ptr(), wide(to).as_ptr(), MOVEFILE_WRITE_THROUGH | MOVEFILE_REPLACE_EXISTING) }) }
    /// True if a program has the file open for writing at this moment.
    ///
    /// The only way to find out is to open the file so that nobody may write to it, and whoever wants to save in that moment would hear that the
    /// file is in use. So the system is first told to let such a program wait until we are done, instead of refusing it (a "filter oplock").
    pub fn being_written(p: &Path) -> bool {
        const FSCTL_REQUEST_FILTER_OPLOCK: u32 = 0x9005C;
        let mut o: OVERLAPPED = unsafe { std::mem::zeroed() };
        let (mut n, mut tries) = (0, 0);
        // The virus scanner looks at a changed file as soon as it is opened, and holds up whoever opens it, for up to a second. That may happen
        // here, where nobody is in the way of anybody.
        drop(std::fs::File::open(p));
        let (_first, polite) = loop {
            let Ok(f) = std::fs::File::options().access_mode(FILE_READ_ATTRIBUTES).custom_flags(FILE_FLAG_OVERLAPPED | FILE_FLAG_OPEN_REPARSE_POINT).open(p) else { break (None, None) };
            let h = f.as_raw_handle() as HANDLE;
            let e = if unsafe { DeviceIoControl(h, FSCTL_REQUEST_FILTER_OPLOCK, std::ptr::null(), 0, std::ptr::null_mut(), 0, std::ptr::null_mut(), &mut o) } != 0 { None } else { io::Error::last_os_error().raw_os_error() };
            // It is granted only while nobody else has the file open. If somebody has, it is asked for again a moment later; and if the file was
            // changed only just now, it counts as still being written. Where somebody goes on reading an older one, or on a network drive, it is
            // done without.
            match e {
                Some(997) => break (Some(f), Some(h)),
                Some(300) if tries < 20 => { tries += 1; drop(f); std::thread::sleep(std::time::Duration::from_millis(2)); }
                Some(300) if stat_open(&f).is_ok_and(|s| std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).is_ok_and(|t| (t.as_nanos() as i64).saturating_sub(s.mtime).abs() < 3_000_000_000)) => return true,
                _ => break (Some(f), None),
            }
        };
        let alone = std::fs::File::options().read(true).share_mode(FILE_SHARE_READ | FILE_SHARE_DELETE).open(p);
        let r = alone.as_ref().is_err_and(|e| matches!(e.raw_os_error(), Some(32 | 33)));
        drop(alone); // before those who wait are let in
        // the system writes into `o` until it says that it has finished
        if let Some(h) = polite { unsafe { CancelIoEx(h, &o); GetOverlappedResult(h, &o, &mut n, 1); } }
        r
    }
    pub fn flush_dir(_: &Path) -> io::Result<()> { Ok(()) } // see `settle`: the journal of the file system keeps everything in order
    pub fn free(p: &Path) -> io::Result<(u64, u64)> {
        let (mut n, mut all) = (0u64, 0u64);
        ok(unsafe { GetDiskFreeSpaceExW(wide(p).as_ptr(), &mut n, &mut all, std::ptr::null_mut()) })?;
        Ok((n, all))
    }
    pub fn hide(p: &Path) { unsafe { SetFileAttributesW(wide(p).as_ptr(), FILE_ATTRIBUTE_HIDDEN); } }
    /// Whether this disk gives every file a number that stays with it.
    pub fn numbers(p: &Path) -> bool {
        let Ok(f) = std::fs::File::options().access_mode(FILE_READ_ATTRIBUTES).custom_flags(FILE_FLAG_BACKUP_SEMANTICS).open(p) else { return false };
        let mut n = [0u16; 32];
        let r = unsafe { GetVolumeInformationByHandleW(f.as_raw_handle() as HANDLE, std::ptr::null_mut(), 0, std::ptr::null_mut(), std::ptr::null_mut(), std::ptr::null_mut(), n.as_mut_ptr(), 32) };
        r != 0 && matches!(String::from_utf16_lossy(&n).trim_end_matches('\0'), "NTFS" | "ReFS")
    }

    /// Tells what changes below a folder.
    pub struct Watcher(std::fs::File, std::path::PathBuf);
    impl Watcher {
        pub fn new(root: &Path) -> io::Result<Watcher> {
            // a stick that is watched could not be taken out: it would be "in use"
            let full = std::path::absolute(root)?;
            let disk = full.ancestors().last().unwrap_or(&full);
            if unsafe { GetDriveTypeW(wide(disk).as_ptr()) } != DRIVE_FIXED { return Err(io::ErrorKind::Unsupported.into()); }
            Ok(Watcher(std::fs::File::options().access_mode(FILE_LIST_DIRECTORY).share_mode(FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE).custom_flags(FILE_FLAG_BACKUP_SEMANTICS | FILE_FLAG_OVERLAPPED).open(root)?, full))
        }
        /// Waits for the next changes. `None` if there were too many to tell.
        pub fn next(&self, stop: &AtomicBool, ready: &mut dyn FnMut()) -> io::Result<Option<Vec<String>>> {
            let h = self.0.as_raw_handle() as HANDLE;
            let mut b = vec![0u64; 8192]; // 64 KB; a network drive takes no more
            let mut o: OVERLAPPED = unsafe { std::mem::zeroed() };
            let mut n = 0;
            let what = FILE_NOTIFY_CHANGE_FILE_NAME | FILE_NOTIFY_CHANGE_DIR_NAME | FILE_NOTIFY_CHANGE_SIZE | FILE_NOTIFY_CHANGE_LAST_WRITE | FILE_NOTIFY_CHANGE_CREATION;
            ok(unsafe { ReadDirectoryChangesW(h, b.as_mut_ptr().cast(), 65536, 1, what, std::ptr::null_mut(), &mut o, None) })?;
            ready(); // Windows remembers what happens only from the first request on
            // from here on the system writes into `b` and `o`: both stay until it says that it has finished
            loop {
                if ok(unsafe { GetOverlappedResultEx(h, &o, &mut n, 1000, 0) }).is_ok() { break; }
                let e = io::Error::last_os_error();
                if e.raw_os_error() == Some(1022) { return Ok(None); } // more than it could keep
                if !matches!(e.raw_os_error(), Some(258 | 996)) { return Err(e); } // not just "nothing yet"
                if stop.load(Relaxed) { unsafe { CancelIoEx(h, &o); GetOverlappedResult(h, &o, &mut n, 1); } return Err(io::ErrorKind::Interrupted.into()); }
            }
            if n == 0 { return Ok(None); }
            let raw = unsafe { std::slice::from_raw_parts(b.as_ptr().cast::<u8>(), n as usize) };
            let four = |i: usize| raw.get(i..i + 4).map_or(0, |x| u32::from_le_bytes([x[0], x[1], x[2], x[3]]) as usize);
            let (mut at, mut out) = (0, vec![]);
            loop {
                let name: Vec<u16> = raw.get(at + 12..at + 12 + four(at + 8)).unwrap_or_default().chunks_exact(2).map(|c| u16::from_le_bytes([c[0], c[1]])).collect();
                match String::from_utf16(&name) { Ok(p) => {
                        let p = p.replace('\\', "/");
                        // a folder "changes" whenever something in it does, and that is told by itself
                        if !out.contains(&p) && !(four(at + 4) == FILE_ACTION_MODIFIED as usize && self.1.join(&p).is_dir()) { out.push(p); }
                    } Err(_) => return Ok(None) }
                match four(at) { 0 => return Ok(Some(out)), x => at += x }
            }
        }
        pub fn wake(&self) { unsafe { CancelIoEx(self.0.as_raw_handle() as HANDLE, std::ptr::null()); } }
    }
}

#[cfg(unix)]
mod os {
    use super::*;
    use std::ffi::CString;
    use std::os::unix::ffi::OsStrExt;
    use std::os::unix::fs::MetadataExt;

    fn c(p: &Path) -> io::Result<CString> { CString::new(p.as_os_str().as_bytes()).map_err(|_| io::ErrorKind::InvalidInput.into()) }
    fn ok(r: i64) -> io::Result<()> { if r < 0 { Err(io::Error::last_os_error()) } else { Ok(()) } }
    fn of(m: &std::fs::Metadata) -> (Kind, Stat) {
        let t = m.file_type();
        (if t.is_file() { Kind::File } else if t.is_dir() { Kind::Dir } else { Kind::Other }, Stat { changed: m.ctime().wrapping_mul(1_000_000_000).wrapping_add(m.ctime_nsec()), ino: m.ino(), size: m.len(), mtime: m.mtime().saturating_mul(1_000_000_000).saturating_add(m.mtime_nsec()) })
    }
    pub fn open_alone(p: &Path) -> io::Result<std::fs::File> { std::fs::File::options().write(true).open(p) }
    /// Since Android 11 the shared storage remembers what it knows of a file for each spelling of its name by itself, as soon as there is a
    /// letter in it like Ä or ä. Whoever writes to `ä.md` changes `Ä.md`, but there the old date and length are still told, for hours, and
    /// nothing makes it ask again. Of such a name only the contents can be believed.
    #[cfg(target_os = "android")]
    pub fn doubtful(p: &Path) -> bool {
        static NEW: std::sync::OnceLock<bool> = std::sync::OnceLock::new();
        let new = *NEW.get_or_init(|| { let mut b = [0u8; 128]; let n = unsafe { libc::__system_property_get(c"ro.build.version.sdk".as_ptr(), b.as_mut_ptr().cast()) }; n > 0 && std::str::from_utf8(&b[..(n as usize).min(127)]).ok().and_then(|s| s.trim().parse::<u32>().ok()).is_some_and(|v| v >= 30) });
        new && p.to_str().is_some_and(|s| !s.is_ascii() && s.chars().any(|c| !c.is_ascii() && (c.is_lowercase() || c.is_uppercase())))
    }
    #[cfg(not(target_os = "android"))]
    pub fn doubtful(_: &Path) -> bool { false }
    pub fn stat_open(f: &std::fs::File) -> io::Result<Stat> { f.metadata().map(|m| of(&m).1) }
    pub fn stat(p: &Path) -> io::Result<Option<(Kind, Stat)>> {
        let s = match std::fs::symlink_metadata(p) { Ok(m) => of(&m), Err(e) if absent(&e) => return Ok(None), Err(e) => return Err(e) };
        // under such a name even a file that is gone seems to be there still; who opens it learns the truth
        if doubtful(p) { use std::os::unix::fs::OpenOptionsExt; if let Err(e) = std::fs::File::options().read(true).custom_flags(libc::O_NONBLOCK).open(p) { if absent(&e) { return Ok(None); } } }
        Ok(Some(s))
    }
    /// Whether two names in the same folder that differ only in their capitals mean one file there.
    fn one_file(from: &Path, to: &Path) -> bool {
        let (Some(d), Some(x), Some(y)) = (from.parent(), from.file_name(), to.file_name()) else { return false };
        if x == y || to.parent() != Some(d) || crate::core::key(&x.to_string_lossy()) != crate::core::key(&y.to_string_lossy()) { return false; }
        let Ok(all) = std::fs::read_dir(d) else { return false };
        let (mut a, mut b) = (false, false);
        for e in all.flatten() { let n = e.file_name(); a |= n == x; b |= n == y; }
        a != b
    }
    pub fn list(dir: &Path) -> io::Result<Vec<(OsString, Kind, Stat)>> {
        let mut out = vec![];
        for e in std::fs::read_dir(dir)? { let e = e?; match std::fs::symlink_metadata(e.path()) { Ok(m) => { let (k, s) = of(&m); out.push((e.file_name(), k, s)); } Err(x) if absent(&x) => {} Err(x) => return Err(x) } }
        Ok(out)
    }
    pub fn rename_new(from: &Path, to: &Path) -> io::Result<bool> {
        #[cfg(any(target_os = "linux", target_os = "android"))]
        {
            const NOREPLACE: u32 = 1;
            let r = unsafe { libc::syscall(libc::SYS_renameat2, libc::AT_FDCWD, c(from)?.as_ptr(), libc::AT_FDCWD, c(to)?.as_ptr(), NOREPLACE) };
            match ok(r as i64) { Ok(()) => return Ok(true), Err(e) => match e.raw_os_error() { Some(libc::EEXIST) if !one_file(from, to) => return Ok(false), Some(libc::EEXIST | libc::EINVAL | libc::ENOSYS | libc::EOPNOTSUPP) => {} _ => return Err(e) } }
        }
        // the shared storage of phones cannot do that in one step: a look first, then at once the rename
        if stat(to)?.is_some_and(|t| stat(from).ok().flatten().is_none_or(|f| f.1.ino != t.1.ino)) && !one_file(from, to) { return Ok(false); }
        std::fs::rename(from, to)?;
        Ok(true)
    }
    pub fn rename_over(from: &Path, to: &Path) -> io::Result<()> { std::fs::rename(from, to) }
    pub fn being_written(_: &Path) -> bool { false } // nobody can tell on these systems; the times have to do
    pub fn flush_dir(p: &Path) -> io::Result<()> {
        let f = std::fs::File::open(p)?;
        match f.sync_all() { Err(e) if e.raw_os_error() == Some(libc::EINVAL) => { unsafe { libc::sync() }; Ok(()) } r => r }
    }
    pub fn free(p: &Path) -> io::Result<(u64, u64)> {
        let mut s: libc::statvfs = unsafe { std::mem::zeroed() };
        ok(unsafe { libc::statvfs(c(p)?.as_ptr(), &mut s) } as i64)?;
        #[allow(clippy::unnecessary_cast)]
        Ok((s.f_bavail as u64 * s.f_frsize as u64, s.f_blocks as u64 * s.f_frsize as u64))
    }
    pub fn hide(_: &Path) {}
    pub fn numbers(p: &Path) -> bool {
        #[cfg(any(target_os = "linux", target_os = "android"))]
        {
            let mut s: libc::statfs = unsafe { std::mem::zeroed() };
            let Ok(p) = c(p) else { return false };
            #[allow(clippy::unnecessary_cast)]
            { unsafe { libc::statfs(p.as_ptr(), &mut s) == 0 && !matches!(s.f_type as u64 & 0xffff_ffff, 0x4d44 | 0x2011_bab0 | 0x6573_5546) } } // FAT, exFAT, FUSE
        }
        #[cfg(not(any(target_os = "linux", target_os = "android")))]
        { let _ = p; true }
    }

    /// Tells what changes below a folder.
    #[cfg(any(target_os = "linux", target_os = "android"))]
    pub struct Watcher { fd: std::os::fd::OwnedFd, end: std::os::fd::OwnedFd, root: std::path::PathBuf, dirs: std::sync::Mutex<std::collections::HashMap<i32, String>> }
    #[cfg(any(target_os = "linux", target_os = "android"))]
    impl Watcher {
        pub fn new(root: &Path) -> io::Result<Watcher> {
            use std::os::fd::FromRawFd;
            let fd = unsafe { libc::inotify_init1(libc::IN_NONBLOCK | libc::IN_CLOEXEC) };
            ok(fd as i64)?;
            let fd = unsafe { std::os::fd::OwnedFd::from_raw_fd(fd) };
            let end = unsafe { libc::eventfd(0, libc::EFD_NONBLOCK | libc::EFD_CLOEXEC) };
            ok(end as i64)?;
            let w = Watcher { fd, end: unsafe { std::os::fd::OwnedFd::from_raw_fd(end) }, root: root.into(), dirs: Default::default() };
            w.add("")?;
            Ok(w)
        }
        /// This folder and all below it.
        fn add(&self, at: &str) -> io::Result<()> {
            use std::os::fd::AsRawFd;
            let mut todo = vec![at.to_string()];
            while let Some(d) = todo.pop() {
                let p = if d.is_empty() { self.root.clone() } else { self.root.join(&d) };
                let what = libc::IN_CLOSE_WRITE | libc::IN_MOVED_FROM | libc::IN_MOVED_TO | libc::IN_CREATE | libc::IN_DELETE | libc::IN_ATTRIB | libc::IN_ONLYDIR | libc::IN_DONT_FOLLOW;
                let n = unsafe { libc::inotify_add_watch(self.fd.as_raw_fd(), c(&p)?.as_ptr(), what) };
                if n < 0 { let e = io::Error::last_os_error(); if absent(&e) || busy(&e) { continue; } return Err(e); } // too many folders: then not at all
                self.dirs.lock().unwrap_or_else(|e| e.into_inner()).insert(n, d.clone());
                for (name, k, _) in list(&p).unwrap_or_default() { if let (Kind::Dir, Some(n)) = (k, name.to_str()) { if crate::disk::whose(&d, n) == crate::disk::Whose::Person { todo.push(if d.is_empty() { n.into() } else { format!("{d}/{n}") }); } } }
            }
            Ok(())
        }
        /// Waits for the next changes. `None` if there were too many to tell.
        pub fn next(&self, stop: &std::sync::atomic::AtomicBool, ready: &mut dyn FnMut()) -> io::Result<Option<Vec<String>>> {
            ready(); // here it listens from `new` on
            use std::os::fd::AsRawFd;
            let mut b = [0u8; 65536];
            let n = loop {
                if stop.load(std::sync::atomic::Ordering::Relaxed) { return Err(io::ErrorKind::Interrupted.into()); }
                let mut p = [&self.fd, &self.end].map(|f| libc::pollfd { fd: f.as_raw_fd(), events: libc::POLLIN, revents: 0 });
                if unsafe { libc::poll(p.as_mut_ptr(), 2, 60_000) } <= 0 { continue; } // seldom, to let the phone sleep
                if p[1].revents != 0 { return Err(io::ErrorKind::Interrupted.into()); }
                let n = unsafe { libc::read(self.fd.as_raw_fd(), b.as_mut_ptr().cast(), b.len()) };
                if n > 0 { break n as usize; }
                let e = io::Error::last_os_error();
                if !matches!(e.kind(), io::ErrorKind::WouldBlock | io::ErrorKind::Interrupted) { return Err(e); }
            };
            let four = |i: usize| b.get(i..i + 4).map_or(0, |x| i32::from_ne_bytes([x[0], x[1], x[2], x[3]]));
            let (mut at, mut out, mut new) = (0, vec![], vec![]);
            while at + 16 <= n {
                let (wd, what, len) = (four(at), four(at + 4) as u32, four(at + 12) as usize);
                let name = b.get(at + 16..at + 16 + len).unwrap_or_default();
                at += 16 + len;
                if what & libc::IN_Q_OVERFLOW != 0 { return Ok(None); }
                let mut dirs = self.dirs.lock().unwrap_or_else(|e| e.into_inner());
                if what & libc::IN_IGNORED != 0 { dirs.remove(&wd); continue; }
                let Some(d) = dirs.get(&wd).cloned() else { continue };
                let Ok(name) = std::str::from_utf8(name.split(|x| *x == 0).next().unwrap_or_default()) else { return Ok(None) };
                if name.is_empty() || crate::disk::whose(&d, name) == crate::disk::Whose::Nobody { continue; }
                let p = if d.is_empty() { name.to_string() } else { format!("{d}/{name}") };
                if what & libc::IN_ISDIR != 0 {
                    // a folder that moved keeps its watches, under a name that is not true any more
                    if what & (libc::IN_MOVED_FROM | libc::IN_DELETE) != 0 { let below = format!("{p}/"); dirs.retain(|w, x| { let away = *x == p || x.starts_with(&below); if away { unsafe { libc::inotify_rm_watch(self.fd.as_raw_fd(), *w as _); } } !away }); }
                    if what & (libc::IN_MOVED_TO | libc::IN_CREATE) != 0 { new.push(p.clone()); }
                }
                if !out.contains(&p) { out.push(p); }
            }
            for p in new { self.add(&p)?; }
            Ok(Some(out))
        }
        /// Ends the waiting at once: a phone allows only 128 of these at a time.
        pub fn wake(&self) {
            use std::os::fd::AsRawFd;
            unsafe { libc::write(self.end.as_raw_fd(), 1u64.to_ne_bytes().as_ptr().cast(), 8) };
        }
    }
    #[cfg(not(any(target_os = "linux", target_os = "android")))]
    pub struct Watcher;
    #[cfg(not(any(target_os = "linux", target_os = "android")))]
    impl Watcher {
        pub fn new(_: &Path) -> io::Result<Watcher> { Err(io::ErrorKind::Unsupported.into()) }
        pub fn next(&self, _: &std::sync::atomic::AtomicBool, _: &mut dyn FnMut()) -> io::Result<Option<Vec<String>>> { Err(io::ErrorKind::Unsupported.into()) }
        pub fn wake(&self) {}
    }
}
pub use os::{free as really_free, *};

/// Tests only: folders on a pretend drive, and how many bytes still fit on it.
static TIGHT: std::sync::Mutex<Vec<([std::path::PathBuf; 2], u64)>> = std::sync::Mutex::new(vec![]);
static ANY: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);
/// Tests only: from now on so many bytes fit below this folder; nothing given: as many as really do.
pub fn tight(root: &Path, left: Option<u64>) {
    let mut t = TIGHT.lock().unwrap_or_else(|e| e.into_inner());
    t.retain(|x| x.0[0] != root);
    if let Some(n) = left { t.push(([root.into(), root.canonicalize().unwrap_or_else(|_| root.into())], n)); }
    ANY.store(!t.is_empty(), std::sync::atomic::Ordering::Relaxed);
}
/// Of so many bytes that are to be written there, how many fit; they count as written.
fn fits(at: &Path, n: usize) -> usize {
    if !ANY.load(std::sync::atomic::Ordering::Relaxed) { return n; }
    let mut t = TIGHT.lock().unwrap_or_else(|e| e.into_inner());
    let Some(x) = t.iter_mut().find(|x| x.0.iter().any(|r| at.starts_with(r))) else { return n };
    let k = n.min(x.1 as usize);
    x.1 -= k as u64;
    k
}
/// What stays free on the drive of this path when a file of this size is fetched. A drive filled to the brim hinders every other
/// program, so large files leave a hundredth of it, at most five gigabytes. Notes go on for longer.
pub fn spare(at: &Path, size: u64) -> u64 {
    if size <= 1 << 20 { 32 << 20 } else { (really_free(at).map_or(0, |x| x.1) / 100).clamp(64 << 20, 5 << 30) }
}
/// Whether the drive of this path is there, even if the path itself is not. False if that is not known.
pub fn drive_there(p: &Path) -> bool {
    let parts: Vec<_> = p.components().collect();
    let root: std::path::PathBuf = if cfg!(windows) { parts.iter().take_while(|c| matches!(c, std::path::Component::Prefix(_) | std::path::Component::RootDir)).collect() }
        else if p.starts_with("/sdcard") { "/sdcard".into() }
        else if p.starts_with("/storage/emulated") { parts.iter().take(4).collect() }
        else if p.starts_with("/storage") || p.starts_with("/Volumes") || p.starts_with("/mnt") { parts.iter().take(3).collect() }
        else if p.starts_with("/media") || p.starts_with("/run/media") { return false }
        else { return p.is_absolute() }; // the drive the system itself is on
    !root.as_os_str().is_empty() && std::fs::read_dir(root).is_ok_and(|mut d| d.next().is_some())
}
/// Free room on the drive of this path.
pub fn free(at: &Path) -> io::Result<u64> {
    let n = really_free(at)?.0;
    if !ANY.load(std::sync::atomic::Ordering::Relaxed) { return Ok(n); }
    Ok(TIGHT.lock().unwrap_or_else(|e| e.into_inner()).iter().find(|x| x.0.iter().any(|r| at.starts_with(r))).map_or(n, |x| x.1.min(n)))
}
/// Writes all of it into the open file that lies at this path. On a full drive a part of it may be written before it fails.
pub fn put(f: &mut std::fs::File, at: &Path, b: &[u8]) -> io::Result<()> {
    use std::io::Write;
    let k = fits(at, b.len());
    f.write_all(&b[..k])?;
    if k < b.len() { return Err(io::ErrorKind::StorageFull.into()); }
    Ok(())
}
/// Writes a whole file.
pub fn put_whole(at: &Path, b: &[u8]) -> io::Result<()> { put_whole_at(at, b, None) }
/// The same, with the time it gets. Where that cannot be set, it stays as it is: whoever needs it looks again.
pub fn put_whole_at(at: &Path, b: &[u8], time: Option<std::time::SystemTime>) -> io::Result<()> {
    let mut f = std::fs::File::create(at)?;
    put(&mut f, at, b)?;
    if let Some(t) = time { let _ = f.set_modified(t); }
    Ok(())
}
