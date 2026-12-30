//! What only Windows' own file service can do for the file explorer: the Recycle Bin, and shortcuts.
//!
//! **Nothing is ever removed for good here.** Where a drive has no bin (many USB sticks, network drives, a file too
//! big for it) Windows would delete at once and say nothing. Windows is asked for each thing right before, and
//! where it would not go into the bin it stays.

use std::sync::{Arc, Mutex};
use std::io;
use std::path::{Path, PathBuf};

use windows::core::{implement, Interface, Ref, HRESULT, HSTRING, PCWSTR};
use windows::Win32::Foundation::{ERROR_CANCELLED, ERROR_NO_ASSOCIATION, E_ABORT};
use windows::Win32::UI::WindowsAndMessaging::SW_SHOWNORMAL;
use windows::Win32::Storage::FileSystem::{MoveFileExW, MOVE_FILE_FLAGS};
use windows::Win32::System::Com::{
    CoCreateInstance, CoInitializeEx, CoTaskMemFree, CoUninitialize, IPersistFile, CLSCTX_ALL, CLSCTX_INPROC_SERVER,
    COINIT_APARTMENTTHREADED, COINIT_DISABLE_OLE1DDE,
};
use windows::Win32::UI::Shell::{
    AssocIsDangerous, ShellExecuteExW, SEE_MASK_FLAG_NO_UI, SEE_MASK_NOASYNC, SHELLEXECUTEINFOW, FileOperation, IFileOperation, IFileOperationProgressSink, IFileOperationProgressSink_Impl,
    IShellItem, IShellLinkW, SHCreateItemFromParsingName, ShellLink, FOFX_EARLYFAILURE, FOFX_RECYCLEONDELETE,
    FOF_ALLOWUNDO, FOF_NO_UI, SIGDN_FILESYSPATH, TSF_DELETE_RECYCLE_IF_POSSIBLE,
};

/// The path as Windows' shell takes it: it does not know the long form that starts with `\\?\`.
fn plain(path: &Path) -> HSTRING {
    let text = path.to_string_lossy();
    if let Some(share) = text.strip_prefix(r"\\?\UNC\") {
        HSTRING::from(format!(r"\\{share}"))
    } else {
        HSTRING::from(text.strip_prefix(r"\\?\").unwrap_or(&text))
    }
}

fn failed(e: windows::core::Error) -> io::Error {
    io::Error::other(e)
}

/// The shell's file service wants a thread of its own kind; the caller's is whatever it is.
fn on_shell_thread<T: Send + 'static>(work: impl FnOnce() -> io::Result<T> + Send + 'static) -> io::Result<T> {
    std::thread::Builder::new()
        .name("files".into())
        .spawn(move || {
            // SAFETY: a fresh thread; closed below on the same one, after everything made in `work` is gone.
            unsafe { CoInitializeEx(None, COINIT_APARTMENTTHREADED | COINIT_DISABLE_OLE1DDE) }
                .ok()
                .map_err(failed)?;
            let done = work();
            unsafe { CoUninitialize() };
            done
        })?
        .join()
        .unwrap_or_else(|_| Err(io::Error::other("the file service stopped")))
}

/// Windows' own word on whether opening a file of this kind would run it.
pub fn runs(path: &Path) -> bool {
    let Some(ending) = path.extension() else { return false };
    let ending = HSTRING::from(format!(".{}", ending.to_string_lossy()));
    // SAFETY: only reads the text.
    unsafe { AssocIsDangerous(&ending) }.as_bool()
}

/// Open a file as a double click in Windows would. Asked to run something it refuses, whoever asks.
pub fn open(path: &Path) -> io::Result<()> {
    if runs(path) || !path.is_file() {
        return Err(io::ErrorKind::PermissionDenied.into());
    }
    let (file, folder) = (plain(path), plain(path.parent().unwrap_or(Path::new(""))));
    on_shell_thread(move || {
        let mut what = SHELLEXECUTEINFOW {
            cbSize: size_of::<SHELLEXECUTEINFOW>() as u32,
            // The thread ends right after, so nothing may be left for later.
            fMask: SEE_MASK_FLAG_NO_UI | SEE_MASK_NOASYNC,
            lpFile: PCWSTR(file.as_ptr()),
            lpDirectory: PCWSTR(folder.as_ptr()),
            nShow: SW_SHOWNORMAL.0,
            ..Default::default()
        };
        // SAFETY: both texts live until the call is over.
        unsafe { ShellExecuteExW(&mut what) }.map_err(|e| {
            if e.code() == ERROR_NO_ASSOCIATION.to_hresult() { io::ErrorKind::NotFound.into() } else { failed(e) }
        })
    })
}

/// Windows says of each thing how it would go, and what became of it.
#[implement(IFileOperationProgressSink)]
struct OnlyTheBin {
    binned: Arc<Mutex<Option<PathBuf>>>,
}

/// Whether Windows says this deletion goes into the bin.
fn goes_into_the_bin(flags: u32) -> bool {
    flags & TSF_DELETE_RECYCLE_IF_POSSIBLE.0 as u32 != 0
}

#[allow(non_snake_case)]
impl IFileOperationProgressSink_Impl for OnlyTheBin_Impl {
    fn StartOperations(&self) -> windows::core::Result<()> {
        Ok(())
    }
    fn FinishOperations(&self, _: HRESULT) -> windows::core::Result<()> {
        Ok(())
    }
    fn PreRenameItem(&self, _: u32, _: Ref<IShellItem>, _: &PCWSTR) -> windows::core::Result<()> {
        Err(E_ABORT.into())
    }
    fn PostRenameItem(&self, _: u32, _: Ref<IShellItem>, _: &PCWSTR, _: HRESULT, _: Ref<IShellItem>) -> windows::core::Result<()> {
        Ok(())
    }
    fn PreMoveItem(&self, _: u32, _: Ref<IShellItem>, _: Ref<IShellItem>, _: &PCWSTR) -> windows::core::Result<()> {
        Err(E_ABORT.into())
    }
    fn PostMoveItem(&self, _: u32, _: Ref<IShellItem>, _: Ref<IShellItem>, _: &PCWSTR, _: HRESULT, _: Ref<IShellItem>) -> windows::core::Result<()> {
        Ok(())
    }
    fn PreCopyItem(&self, _: u32, _: Ref<IShellItem>, _: Ref<IShellItem>, _: &PCWSTR) -> windows::core::Result<()> {
        Err(E_ABORT.into())
    }
    fn PostCopyItem(&self, _: u32, _: Ref<IShellItem>, _: Ref<IShellItem>, _: &PCWSTR, _: HRESULT, _: Ref<IShellItem>) -> windows::core::Result<()> {
        Ok(())
    }
    fn PreDeleteItem(&self, flags: u32, _: Ref<IShellItem>) -> windows::core::Result<()> {
        if goes_into_the_bin(flags) { Ok(()) } else { Err(E_ABORT.into()) }
    }
    fn PostDeleteItem(&self, _: u32, _: Ref<IShellItem>, how: HRESULT, new: Ref<IShellItem>) -> windows::core::Result<()> {
        // What lies in the bin is a new item; what was removed for good has none.
        if let Some(new) = new.as_ref().filter(|_| how.is_ok()) {
            // SAFETY: a plain question to the item; the text is ours to free.
            let at = unsafe {
                new.GetDisplayName(SIGDN_FILESYSPATH).map(|name| {
                    let text = name.to_string().unwrap_or_default();
                    CoTaskMemFree(Some(name.0.cast()));
                    text
                })
            };
            *self.binned.lock().unwrap_or_else(|e| e.into_inner()) = Some(at.unwrap_or_default().into());
        }
        Ok(())
    }
    fn PreNewItem(&self, _: u32, _: Ref<IShellItem>, _: &PCWSTR) -> windows::core::Result<()> {
        Err(E_ABORT.into())
    }
    fn PostNewItem(&self, _: u32, _: Ref<IShellItem>, _: &PCWSTR, _: &PCWSTR, _: u32, _: HRESULT, _: Ref<IShellItem>) -> windows::core::Result<()> {
        Ok(())
    }
    fn UpdateProgress(&self, _: u32, _: u32) -> windows::core::Result<()> {
        Ok(())
    }
    fn ResetTimer(&self) -> windows::core::Result<()> {
        Ok(())
    }
    fn PauseTimer(&self) -> windows::core::Result<()> {
        Ok(())
    }
    fn ResumeTimer(&self) -> windows::core::Result<()> {
        Ok(())
    }
}

/// Puts a file or folder into the Recycle Bin, from where he can bring it back himself, and says where it lies
/// there, for [`unbin`]. An error, and it stays, when it would not go there.
pub fn bin(path: &Path) -> io::Result<PathBuf> {
    let path = path.to_owned();
    on_shell_thread(move || {
        let binned = Arc::new(Mutex::new(None));
        // SAFETY: calls into the shell, on a thread made ready for it.
        unsafe {
            let item: IShellItem = SHCreateItemFromParsingName(&plain(&path), None).map_err(failed)?;
            let work: IFileOperation = CoCreateInstance(&FileOperation, None, CLSCTX_ALL).map_err(failed)?;
            work.SetOperationFlags(FOF_NO_UI | FOF_ALLOWUNDO | FOFX_RECYCLEONDELETE | FOFX_EARLYFAILURE).map_err(failed)?;
            let sink: IFileOperationProgressSink = OnlyTheBin { binned: binned.clone() }.into();
            work.DeleteItem(&item, &sink).map_err(failed)?;
            work.PerformOperations().map_err(failed)?;
            if work.GetAnyOperationsAborted().map_err(failed)?.as_bool() {
                return Err(io::Error::from_raw_os_error(ERROR_CANCELLED.0 as i32));
            }
        }
        let at = binned.lock().unwrap_or_else(|e| e.into_inner()).take();
        at.ok_or_else(|| io::Error::other("it did not go into the bin"))
    })
}

/// Where Windows' own note about a binned thing lies: `$R…` is the thing, `$I…` beside it the note.
fn note_of(at: &Path) -> Option<PathBuf> {
    let bin = at.parent()?.parent()?.file_name()?.to_str()?;
    let rest = at.file_name()?.to_str()?.strip_prefix("$R")?;
    bin.eq_ignore_ascii_case("$Recycle.Bin").then(|| at.with_file_name(format!("$I{rest}")))
}

/// The path a note says the thing had. Its form: a version (2), the size and the time, 8 bytes each, the length of
/// the path in 4, then the path.
fn was_at(note: &[u8]) -> Option<String> {
    let number = |at: usize| Some(u32::from_le_bytes(note.get(at..at + 4)?.try_into().ok()?));
    if number(0)? != 2 {
        return None;
    }
    let wide: Vec<u16> = note.get(28..)?.chunks_exact(2).map(|b| u16::from_le_bytes([b[0], b[1]])).collect();
    let wide = wide.get(..number(24)? as usize)?;
    String::from_utf16(wide).ok().map(|t| t.trim_end_matches('\0').to_owned())
}

/// Takes what [`bin`] put there back to where it was. An error when it is no longer in the bin, when that is not the
/// thing which was at `was`, or when something is there now: nothing is ever replaced.
pub fn unbin(at: &Path, was: &Path) -> io::Result<()> {
    let gone = || io::Error::from(io::ErrorKind::NotFound);
    let note = note_of(at).ok_or_else(gone)?;
    let said = was_at(&std::fs::read(&note)?).ok_or_else(gone)?;
    // The same folder can be written in more than one way (`JOYRAP~1`), so the folders are compared as they really are.
    let same = |a: &Path, b: &Path| -> io::Result<bool> {
        let name = |p: &Path| p.file_name().map(|n| n.to_string_lossy().to_lowercase());
        let up = |p: &Path| std::fs::canonicalize(p.parent().unwrap_or(p));
        Ok(name(a) == name(b) && up(a)? == up(b)?)
    };
    if !same(Path::new(&said), was)? {
        return Err(gone());
    }
    let wide = |p: &Path| HSTRING::from(p.as_os_str());
    // SAFETY: two paths. With no flags Windows does not replace what is there.
    unsafe { MoveFileExW(&wide(at), &wide(was), MOVE_FILE_FLAGS(0)) }.map_err(failed)?;
    // The note is of no use without the thing.
    let _ = std::fs::remove_file(note);
    Ok(())
}

/// Makes a shortcut to `target` in the folder `dir`, under a name nothing has yet, and says where it is.
pub fn shortcut(target: &Path, dir: &Path) -> io::Result<PathBuf> {
    let (target, dir) = (target.to_owned(), dir.to_owned());
    on_shell_thread(move || {
        let name = target.file_name().map_or_else(|| "Drive".into(), |n| n.to_string_lossy().into_owned());
        // The name is taken with an empty file first, which only works where nothing is.
        let at = (1..1000)
            .find_map(|n| {
                let at = dir.join(if n == 1 { format!("{name} - Shortcut.lnk") } else { format!("{name} - Shortcut ({n}).lnk") });
                match std::fs::File::create_new(&at) {
                    Ok(_) => Some(Ok(at)),
                    Err(e) if e.kind() == io::ErrorKind::AlreadyExists => None,
                    Err(e) => Some(Err(e)),
                }
            })
            .unwrap_or_else(|| Err(io::ErrorKind::AlreadyExists.into()))?;
        // SAFETY: as above.
        let made = unsafe {
            (|| {
                let link: IShellLinkW = CoCreateInstance(&ShellLink, None, CLSCTX_INPROC_SERVER)?;
                link.SetPath(&plain(&target))?;
                if let Some(up) = target.parent().filter(|_| !target.is_dir()) {
                    link.SetWorkingDirectory(&plain(up))?;
                }
                link.cast::<IPersistFile>()?.Save(&plain(&at), true)
            })()
        };
        if let Err(e) = made {
            // Only the empty file that was made above.
            let _ = std::fs::remove_file(&at);
            return Err(failed(e));
        }
        Ok(at)
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn what_runs_is_known_and_never_opened() {
        for name in ["a.exe", "a.BAT", "a.ps1", "a.lnk", "a.vbs", "a.msi", "a.reg"] {
            assert!(runs(Path::new(name)), "{name}");
        }
        for name in ["a.png", "a.txt", "a.mp4", "a.pdf", "a"] {
            assert!(!runs(Path::new(name)), "{name}");
        }
        assert!(open(Path::new("C:\\no such folder\\a.exe")).is_err());
        assert!(open(Path::new("C:\\no such folder\\a.txt")).is_err());
        assert!(open(&std::env::temp_dir()).is_err(), "a folder");
    }
    use std::fs;

    /// A made-up name nothing else has, so that only what a test made is ever found in the bin.
    fn own(what: &str) -> (PathBuf, String) {
        let t = std::time::SystemTime::UNIX_EPOCH.elapsed().unwrap().as_nanos();
        let dir = std::env::temp_dir().join(format!("joyportal-files-{what}-{t}"));
        fs::create_dir_all(&dir).unwrap();
        (dir, format!("made up {what} {t}"))
    }

    /// Takes what a test put into the bin out again, for good. Says how many there were.
    fn clear(name: &str) -> usize {
        let wide: Vec<u8> = name.encode_utf16().flat_map(u16::to_le_bytes).collect();
        let mut n = 0;
        for user in fs::read_dir(r"C:\$Recycle.Bin").unwrap().flatten() {
            for note in fs::read_dir(user.path()).into_iter().flatten().flatten() {
                let file = note.file_name().to_string_lossy().into_owned();
                let Some(rest) = file.strip_prefix("$I") else { continue };
                if fs::read(note.path()).is_ok_and(|b| b.windows(wide.len()).any(|w| w == wide)) {
                    let thing = user.path().join(format!("$R{rest}"));
                    let _ = if thing.is_dir() { fs::remove_dir_all(&thing) } else { fs::remove_file(&thing) };
                    fs::remove_file(note.path()).unwrap();
                    n += 1;
                }
            }
        }
        n
    }

    #[test]
    fn a_file_and_a_full_folder_go_into_the_bin() {
        let (dir, name) = own("bin");
        let file = dir.join(format!("{name}.txt"));
        fs::write(&file, b"made up").unwrap();
        let folder = dir.join(format!("{name} folder"));
        fs::create_dir(&folder).unwrap();
        fs::write(folder.join("inside.txt"), b"made up").unwrap();
        // As the explorer names it, in the long form.
        bin(&fs::canonicalize(&file).unwrap()).unwrap();
        bin(&folder).unwrap();
        assert!(!file.exists() && !folder.exists());
        assert!(bin(&file).is_err(), "what is not there cannot go");
        assert_eq!(clear(&name), 2, "both lay in the bin");
        fs::remove_dir(&dir).unwrap();
    }

    #[test]
    fn what_was_binned_comes_back_and_replaces_nothing() {
        let (dir, name) = own("back");
        let (file, folder) = (dir.join(format!("{name} ä.txt")), dir.join(format!("{name} folder")));
        fs::write(&file, b"first").unwrap();
        let first = bin(&file).unwrap();
        fs::write(&file, b"second").unwrap();
        let second = bin(&file).unwrap();
        assert_ne!(first, second);
        assert!(unbin(&first, &folder).is_err(), "it was not there");
        assert!(unbin(&dir.join("$R1.txt"), &file).is_err(), "not in the bin");
        // The very one, not the newest of that name; and never over another.
        unbin(&first, &fs::canonicalize(&dir).unwrap().join(file.file_name().unwrap())).unwrap();
        assert_eq!(fs::read(&file).unwrap(), b"first");
        assert!(unbin(&second, &file).is_err(), "the name is taken");
        assert_eq!(fs::read(&file).unwrap(), b"first");
        assert!(unbin(&first, &file).is_err(), "only once");
        fs::remove_file(&file).unwrap();
        unbin(&second, &file).unwrap();
        assert_eq!(fs::read(&file).unwrap(), b"second");

        fs::create_dir(&folder).unwrap();
        fs::write(folder.join("inside.txt"), b"in").unwrap();
        let at = bin(&folder).unwrap();
        unbin(&at, &folder).unwrap();
        assert_eq!(fs::read(folder.join("inside.txt")).unwrap(), b"in");
        assert_eq!(clear(&name), 0, "nothing stays in the bin");
        fs::remove_dir_all(&dir).unwrap();
    }

    #[test]
    fn a_file_in_use_stays() {
        use std::os::windows::fs::OpenOptionsExt;
        let (dir, name) = own("used");
        let file = dir.join(&name);
        fs::write(&file, b"made up").unwrap();
        let held = fs::File::options().read(true).share_mode(1).open(&file).unwrap();
        assert!(bin(&file).is_err());
        assert!(file.exists());
        drop(held);
        fs::remove_file(&file).unwrap();
        fs::remove_dir(&dir).unwrap();
    }

    #[test]
    fn what_would_be_removed_for_good_is_refused() {
        assert!(goes_into_the_bin(TSF_DELETE_RECYCLE_IF_POSSIBLE.0 as u32 | 1));
        assert!(!goes_into_the_bin(1));
    }

    #[test]
    fn a_shortcut_never_takes_the_place_of_a_file() {
        let (dir, name) = own("link");
        let file = dir.join(&name);
        fs::write(&file, b"made up").unwrap();
        let first = shortcut(&fs::canonicalize(&file).unwrap(), &dir).unwrap();
        let bytes = fs::read(&first).unwrap();
        assert!(bytes.len() > 100 && bytes[0] == 0x4c, "a real shortcut");
        let second = shortcut(&file, &dir).unwrap();
        assert_ne!(first, second);
        assert_eq!(fs::read(&first).unwrap(), bytes);
        assert!(shortcut(&file, &dir.join("not there")).is_err());
        fs::remove_dir_all(&dir).unwrap();
    }
}
