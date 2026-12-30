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
use windows_sys::Win32::UI::Input::KeyboardAndMouse::{GetAsyncKeyState, VK_LBUTTON, VK_RBUTTON};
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

/// Whether a mouse button is down now: a drag may be under way. One look at the buttons, no hook.
pub fn mouse_held() -> bool {
    // SAFETY: plain reads of two keys' state.
    [VK_LBUTTON, VK_RBUTTON]
        .iter()
        .any(|k| unsafe { GetAsyncKeyState(i32::from(*k)) } < 0)
}

/// Whether the pointer is within this window's rectangle.
pub fn pointer_over(window: isize) -> bool {
    use windows_sys::Win32::Foundation::{POINT, RECT};
    use windows_sys::Win32::UI::WindowsAndMessaging::{GetCursorPos, GetWindowRect};
    let (mut at, mut r) = (POINT { x: 0, y: 0 }, RECT { left: 0, top: 0, right: 0, bottom: 0 });
    // SAFETY: plain reads into locals.
    let read = unsafe { GetCursorPos(&mut at) != 0 && GetWindowRect(window as RawHwnd, &mut r) != 0 };
    read && (r.left..r.right).contains(&at.x)
        && (r.top..r.bottom).contains(&at.y)
}

/// Whether a click or a drop on this window may give it the keyboard.
pub fn may_activate(window: isize, yes: bool) {
    // SAFETY: our own window.
    unsafe {
        let hwnd = window as RawHwnd;
        let style = GetWindowLongPtrW(hwnd, GWL_EXSTYLE) as u32;
        let style = if yes {
            style & !WS_EX_NOACTIVATE
        } else {
            style | WS_EX_NOACTIVATE
        };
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

/// The window in front, to give it back later.
pub fn in_front() -> isize {
    // SAFETY: a plain read.
    unsafe { GetForegroundWindow() as isize }
}

/// Bring `before` to the front again, if `ours` still is: who went elsewhere meanwhile stays there.
pub fn give_back(ours: isize, before: isize) {
    // SAFETY: plain calls on window numbers; one that is gone is refused.
    unsafe {
        if GetForegroundWindow() as isize == ours && before != 0 {
            SetForegroundWindow(before as _);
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

/// Starts dragging real files and folders out of our window, as Explorer would. Returns when the drag ends.
/// They can only be copied: a move is never offered, and whatever the other program says it did changes nothing here.
/// Must run on the window's own thread while the mouse button is still down.
pub fn drag_files(window: isize, paths: &[std::path::PathBuf]) -> windows::core::Result<()> {
    // SAFETY: the item lists are freed once the shell has copied them.
    unsafe {
        let mut lists: Vec<*const ITEMIDLIST> = Vec::new();
        for path in paths {
            // The shell does not know the long form that starts with `\\?\`.
            let text = path.to_string_lossy();
            let text = text
                .strip_prefix(r"\\?\UNC\")
                .map(|share| format!(r"\\{share}"))
                .unwrap_or_else(|| text.strip_prefix(r"\\?\").unwrap_or(&text).to_owned());
            let wide: Vec<u16> = text.encode_utf16().chain([0]).collect();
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
