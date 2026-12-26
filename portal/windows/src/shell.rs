//! Window facts and moves that the window library does not offer.

use joy_portal::strip::Rect;
use windows::core::PCWSTR;
use windows::Win32::Foundation::HWND;
use windows::Win32::System::Com::IDataObject;
use windows::Win32::System::Ole::{IDropSource, DROPEFFECT_COPY};
use windows::Win32::UI::Shell::Common::ITEMIDLIST;
use windows::Win32::UI::Shell::{
    BHID_DataObject, ILFree, SHCreateShellItemArrayFromIDLists, SHDoDragDrop, SHParseDisplayName,
};
use windows_sys::Win32::Foundation::{HWND as RawHwnd, RECT};
use windows_sys::Win32::Graphics::Gdi::{
    GetMonitorInfoW, MonitorFromWindow, MONITORINFO, MONITOR_DEFAULTTONEAREST,
};
use windows_sys::Win32::UI::WindowsAndMessaging::*;

fn monitor_info(monitor: isize) -> Option<MONITORINFO> {
    // SAFETY: an out-structure of the right size.
    unsafe {
        let mut info: MONITORINFO = std::mem::zeroed();
        info.cbSize = std::mem::size_of::<MONITORINFO>() as u32;
        (GetMonitorInfoW(monitor as _, &mut info) != 0).then_some(info)
    }
}

/// The screen without its taskbar.
pub fn work_area(monitor: isize) -> Option<Rect> {
    let r = monitor_info(monitor)?.rcWork;
    Some(Rect {
        x: r.left,
        y: r.top,
        w: r.right - r.left,
        h: r.bottom - r.top,
    })
}

/// Never takes the keyboard, never in the taskbar or Alt+Tab.
pub fn never_focus(window: isize) {
    // SAFETY: our own window.
    unsafe {
        let hwnd = window as RawHwnd;
        let style = GetWindowLongPtrW(hwnd, GWL_EXSTYLE) as u32;
        let style = (style | WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW | WS_EX_TOPMOST) & !WS_EX_APPWINDOW;
        SetWindowLongPtrW(hwnd, GWL_EXSTYLE, style as isize);
    }
}

/// Moves and shows without taking the keyboard, or hides.
pub fn place(window: isize, rect: Option<Rect>) {
    // SAFETY: our own window.
    unsafe {
        let hwnd = window as RawHwnd;
        match rect {
            Some(r) => {
                SetWindowPos(hwnd, HWND_TOPMOST, r.x, r.y, r.w, r.h, SWP_NOACTIVATE | SWP_SHOWWINDOW);
            }
            None => {
                ShowWindow(hwnd, SW_HIDE);
            }
        }
    }
}

/// Whether the program in front covers all of this screen (a game, a film, a slide show).
pub fn covered(monitor: isize) -> bool {
    // SAFETY: plain reads about other windows.
    unsafe {
        let front = GetForegroundWindow();
        if front.is_null() || front == GetShellWindow() || front == GetDesktopWindow() {
            return false;
        }
        let mut class = [0u16; 32];
        let n = GetClassNameW(front, class.as_mut_ptr(), 32).max(0) as usize;
        let class = String::from_utf16_lossy(&class[..n]);
        if class == "WorkerW" || class == "Progman" {
            return false;
        }
        let mut pid = 0;
        GetWindowThreadProcessId(front, &mut pid);
        if pid == std::process::id() || MonitorFromWindow(front, MONITOR_DEFAULTTONEAREST) as isize != monitor {
            return false;
        }
        let (Some(m), mut r) = (monitor_info(monitor), std::mem::zeroed::<RECT>()) else {
            return false;
        };
        GetWindowRect(front, &mut r) != 0
            && r.left <= m.rcMonitor.left
            && r.top <= m.rcMonitor.top
            && r.right >= m.rcMonitor.right
            && r.bottom >= m.rcMonitor.bottom
    }
}

/// The picture behind this desktop, if it is a file.
pub fn wallpaper() -> Option<std::path::PathBuf> {
    let mut buf = [0u16; 1024];
    // SAFETY: the buffer and its length match.
    let ok = unsafe { SystemParametersInfoW(SPI_GETDESKWALLPAPER, 1024, buf.as_mut_ptr().cast(), 0) };
    let n = buf.iter().position(|&c| c == 0).unwrap_or(0);
    let path = std::path::PathBuf::from(String::from_utf16_lossy(&buf[..n]));
    (ok != 0 && n > 0 && path.is_file()).then_some(path)
}

/// Starts dragging real files out of our window, as Explorer would. Returns when the drag ends.
/// Must run on the window's own thread while the mouse button is still down.
pub fn drag_files(window: isize, paths: &[std::path::PathBuf]) -> windows::core::Result<()> {
    // SAFETY: the item lists are freed once the shell has copied them.
    unsafe {
        let mut lists: Vec<*const ITEMIDLIST> = Vec::new();
        for path in paths {
            let wide: Vec<u16> = path.as_os_str().to_string_lossy().encode_utf16().chain([0]).collect();
            let mut list = std::ptr::null_mut();
            SHParseDisplayName(PCWSTR(wide.as_ptr()), None, &mut list, 0, None)?;
            lists.push(list);
        }
        let data: windows::core::Result<IDataObject> = SHCreateShellItemArrayFromIDLists(&lists)
            .and_then(|items| items.BindToHandler(None, &BHID_DataObject));
        for list in lists {
            ILFree(Some(list));
        }
        SHDoDragDrop(Some(HWND(window as _)), &data?, None::<&IDropSource>, DROPEFFECT_COPY)?;
    }
    Ok(())
}
