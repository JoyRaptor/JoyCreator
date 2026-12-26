//! Which folder is under a place on the desktop: an open folder window, a folder's icon, or the desktop itself.
//! Only looks. When it is not certain it says `None`, and nothing should be put anywhere.

use std::path::{Path, PathBuf};

use windows::core::{Interface, Result as WinResult};
use windows::Win32::Foundation::{HWND, POINT};
use windows::Win32::System::Com::{
    CoCreateInstance, CoTaskMemFree, IServiceProvider, CLSCTX_ALL, CLSCTX_INPROC_SERVER,
};
use windows::Win32::System::Variant::VARIANT;
use windows::Win32::UI::Accessibility::{
    CUIAutomation, IUIAutomation, UIA_ListItemControlTypeId,
};
use windows::Win32::UI::HiDpi::{
    SetThreadDpiAwarenessContext, DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2,
};
use windows::Win32::UI::Shell::{
    FOLDERID_Desktop, FOLDERID_PublicDesktop, IFolderView, IPersistFolder2, IShellBrowser,
    IShellWindows, IWebBrowserApp, SHGetKnownFolderPath, SHGetPathFromIDListW, ShellWindows,
    SID_STopLevelBrowser, KF_FLAG_DEFAULT,
};
use windows::Win32::UI::WindowsAndMessaging::{
    FindWindowExW, GetAncestor, GetClassNameW, WindowFromPoint, GA_ROOT,
};

use crate::Result;

/// The folder a thing dropped at this pixel of the desktop (real pixels) would be meant for.
pub fn folder_at(x: i32, y: i32) -> Result<Option<PathBuf>> {
    crate::com_init();
    // SAFETY: reads only; the thread's awareness is put back.
    unsafe {
        let before = SetThreadDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
        let found = look(x, y);
        SetThreadDpiAwarenessContext(before);
        Ok(found?)
    }
}

unsafe fn class_of(w: HWND) -> String {
    let mut name = [0u16; 64];
    let n = unsafe { GetClassNameW(w, &mut name) };
    String::from_utf16_lossy(&name[..n.max(0) as usize])
}

unsafe fn known(id: &windows::core::GUID) -> Option<PathBuf> {
    unsafe {
        let p = SHGetKnownFolderPath(id, KF_FLAG_DEFAULT, None).ok()?;
        let path = p.to_string().ok();
        CoTaskMemFree(Some(p.0.cast_const().cast()));
        path.map(PathBuf::from)
    }
}

unsafe fn look(x: i32, y: i32) -> WinResult<Option<PathBuf>> {
    unsafe {
        let point = POINT { x, y };
        let top = GetAncestor(WindowFromPoint(point), GA_ROOT);
        match class_of(top).as_str() {
            "CabinetWClass" => {
                let Some(folder) = shown_in(top)? else {
                    return Ok(None);
                };
                Ok(under(point, std::slice::from_ref(&folder))?.map(|f| f.unwrap_or(folder)))
            }
            "Progman" | "WorkerW" => {
                let Some(mine) = known(&FOLDERID_Desktop) else {
                    return Ok(None);
                };
                let mut both = vec![mine.clone()];
                both.extend(known(&FOLDERID_PublicDesktop));
                Ok(under(point, &both)?.map(|f| f.unwrap_or(mine)))
            }
            _ => Ok(None),
        }
    }
}

/// What the point rests on, in a view of `folders`: `Some(Some(folder))` a folder icon, `Some(None)` nothing that
/// takes things itself, `None` not certain.
unsafe fn under(point: POINT, folders: &[PathBuf]) -> WinResult<Option<Option<PathBuf>>> {
    unsafe {
        let automation: IUIAutomation =
            CoCreateInstance(&CUIAutomation, None, CLSCTX_INPROC_SERVER)?;
        let mut element = automation.ElementFromPoint(point)?;
        let walker = automation.ControlViewWalker()?;
        // The point may be on the icon or the words inside an item.
        for _ in 0..4 {
            if element.CurrentControlType()? == UIA_ListItemControlTypeId {
                let Ok(name) = String::try_from(element.CurrentName()?) else {
                    return Ok(None);
                };
                return Ok(item(folders, &name));
            }
            let Ok(parent) = walker.GetParentElement(&element) else {
                break;
            };
            element = parent;
        }
        Ok(Some(None))
    }
}

/// An item's shown name, looked up in the folders it may be in.
fn item(folders: &[PathBuf], name: &str) -> Option<Option<PathBuf>> {
    if name.is_empty() || name.contains(['\\', '/']) || name == ".." || name == "." {
        return None;
    }
    if let Some(dir) = folders.iter().map(|f| f.join(name)).find(|p| p.is_dir()) {
        return Some(Some(dir));
    }
    // A file (its ending may be hidden) is no place of its own; the folder it lies in is meant.
    let file = folders.iter().any(|f| has_file(f, name));
    // Anything else (This PC, a shortcut, a library) is not certain.
    file.then_some(None)
}

fn has_file(folder: &Path, shown: &str) -> bool {
    std::fs::read_dir(folder).is_ok_and(|entries| {
        entries.flatten().any(|e| {
            let p = e.path();
            let named = |n: Option<&std::ffi::OsStr>| {
                n.is_some_and(|n| n.to_string_lossy().eq_ignore_ascii_case(shown))
            };
            (named(p.file_name()) || named(p.file_stem()))
                && p.is_file()
                && !p.extension().is_some_and(|x| x.eq_ignore_ascii_case("lnk"))
        })
    })
}

/// The folder an Explorer window shows now, in its present tab.
unsafe fn shown_in(window: HWND) -> WinResult<Option<PathBuf>> {
    unsafe {
        // Windows 11 keeps a window of each tab; the present one is the first.
        let tab = FindWindowExW(
            Some(window),
            None,
            windows::core::w!("ShellTabWindowClass"),
            None,
        )
        .ok();
        let all: IShellWindows = CoCreateInstance(&ShellWindows, None, CLSCTX_ALL)?;
        let mut found = Vec::new();
        for i in 0..all.Count()? {
            let Ok(one) = all.Item(&VARIANT::from(i)) else {
                continue;
            };
            let Ok(app) = one.cast::<IWebBrowserApp>() else {
                continue;
            };
            if app.HWND().map(|h| h.0 as isize) != Ok(window.0 as isize) {
                continue;
            }
            let browser: IShellBrowser = app
                .cast::<IServiceProvider>()?
                .QueryService(&SID_STopLevelBrowser)?;
            if tab.is_some_and(|t| browser.GetWindow().map(|w| w != t).unwrap_or(true)) {
                continue;
            }
            let view: IFolderView = browser.QueryActiveShellView()?.cast()?;
            let folder: IPersistFolder2 = view.GetFolder()?;
            let list = folder.GetCurFolder()?;
            let mut path = [0u16; 260];
            let ok = SHGetPathFromIDListW(list, &mut path).as_bool();
            CoTaskMemFree(Some(list.cast_const().cast()));
            let end = path.iter().position(|&c| c == 0).unwrap_or(0);
            if ok && end > 0 {
                found.push(PathBuf::from(String::from_utf16_lossy(&path[..end])));
            }
        }
        // Two answers, or a place that is no folder (This PC, a phone): not certain.
        Ok((found.len() == 1).then(|| found.remove(0)))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_shown_name_is_a_folder_a_file_or_not_certain() {
        let dir = std::env::temp_dir().join(format!("jp-drop-{}", std::process::id()));
        std::fs::create_dir_all(dir.join("Photos")).unwrap();
        std::fs::write(dir.join("notes.txt"), b"x").unwrap();
        std::fs::write(dir.join("Program.lnk"), b"x").unwrap();
        let in_dir = std::slice::from_ref(&dir);
        assert_eq!(item(in_dir, "Photos"), Some(Some(dir.join("Photos"))));
        assert_eq!(item(in_dir, "notes"), Some(None));
        assert_eq!(item(in_dir, "notes.txt"), Some(None));
        for unsure in ["Program", "This PC", "..", "a\\b", ""] {
            assert_eq!(item(in_dir, unsure), None, "{unsure}");
        }
        std::fs::remove_dir_all(dir).unwrap();
    }

    /// Looks at what is on this computer's screen now and prints only what kind of answer each place gets.
    #[test]
    #[ignore = "looks at the real screen"]
    fn places_on_the_real_screen() {
        for x in [50, 500, 1000, 1500, 2000, 2800] {
            for y in [50, 500, 1000, 1500] {
                let found = folder_at(x, y).map(|f| f.map(|p| p.is_dir()));
                println!("{x} {y}: {found:?}");
            }
        }
    }
}
