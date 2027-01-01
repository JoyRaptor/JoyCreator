//! The program in front. Dialogs, pop-ups, tool windows and owned windows are
//! passed over, so the last real program stays current.

use crate::{Error, Result};
use std::sync::mpsc;
use std::thread::JoinHandle;
use windows::core::{BOOL, PWSTR};
use windows::Win32::Foundation::{CloseHandle, HWND, LPARAM, RECT};
use windows::Win32::Graphics::Dwm::{DwmGetWindowAttribute, DWMWA_CLOAKED};
use windows::Win32::Graphics::Gdi::{
    GetMonitorInfoW, MonitorFromWindow, MONITORINFO, MONITOR_DEFAULTTONEAREST,
};
use windows::Win32::System::Threading::{
    GetCurrentThreadId,
    OpenProcess, QueryFullProcessImageNameW, PROCESS_NAME_WIN32, PROCESS_QUERY_LIMITED_INFORMATION,
};
use windows::Win32::UI::Accessibility::{SetWinEventHook, UnhookWinEvent, HWINEVENTHOOK};
use windows::Win32::UI::WindowsAndMessaging::*;

/// A program and its window title.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Focus {
    /// File name of the program, such as `krita.exe`. Empty if Windows will not
    /// say (some protected programs).
    pub exe: String,
    pub title: String,
    /// The window covers its whole screen.
    pub full: bool,
}

/// The facts that decide whether a window counts.
#[derive(Clone, Copy, Default)]
struct Facts<'a> {
    class: &'a str,
    style: u32,
    ex_style: u32,
    owned: bool,
    fills_monitor: bool,
}

fn counts(f: Facts) -> bool {
    const SHELL: [&str; 6] = [
        "#32770", // dialogs
        "Progman",
        "WorkerW",
        "Shell_TrayWnd",
        "Shell_SecondaryTrayWnd",
        "XamlExplorerHostIslandWindow", // Alt+Tab
    ];
    let app = f.ex_style & WS_EX_APPWINDOW.0 != 0;
    if SHELL.contains(&f.class) || f.ex_style & WS_EX_TOOLWINDOW.0 != 0 || (f.owned && !app) {
        return false;
    }
    // Borderless games and full-screen programs are pop-ups too; keep those.
    let bare_popup = f.style & WS_POPUP.0 != 0 && f.style & WS_CAPTION.0 != WS_CAPTION.0;
    !bare_popup || app || f.fills_monitor || f.style & WS_MINIMIZEBOX.0 != 0
}

fn window_pid(hwnd: HWND) -> u32 {
    let mut pid = 0;
    unsafe { GetWindowThreadProcessId(hwnd, Some(&mut pid)) };
    pid
}

pub(crate) fn exe_path(pid: u32) -> Option<String> {
    unsafe {
        let process = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid).ok()?;
        let mut buf = [0u16; 1024];
        let mut len = buf.len() as u32;
        let r = QueryFullProcessImageNameW(
            process,
            PROCESS_NAME_WIN32,
            PWSTR(buf.as_mut_ptr()),
            &mut len,
        );
        let _ = CloseHandle(process);
        r.ok()?;
        Some(String::from_utf16_lossy(&buf[..len as usize]))
    }
}

/// Store apps are framed by `ApplicationFrameHost.exe`; the real program owns a
/// child window.
fn framed_pid(frame: HWND) -> Option<u32> {
    unsafe extern "system" fn each(child: HWND, data: LPARAM) -> BOOL {
        // SAFETY: `data` points at the pair below, alive during the call.
        let (host, found) = unsafe { &mut *(data.0 as *mut (u32, u32)) };
        let pid = window_pid(child);
        if pid != *host {
            *found = pid;
            return false.into();
        }
        true.into()
    }
    let mut state = (window_pid(frame), 0u32);
    let data = LPARAM(&mut state as *mut _ as isize);
    let _ = unsafe { EnumChildWindows(Some(frame), Some(each), data) };
    (state.1 != 0).then_some(state.1)
}

pub(crate) fn fills_monitor(hwnd: HWND) -> bool {
    let mut win = RECT::default();
    let mut info = MONITORINFO {
        cbSize: std::mem::size_of::<MONITORINFO>() as u32,
        ..Default::default()
    };
    unsafe {
        if GetWindowRect(hwnd, &mut win).is_err() {
            return false;
        }
        let monitor = MonitorFromWindow(hwnd, MONITOR_DEFAULTTONEAREST);
        if !GetMonitorInfoW(monitor, &mut info).as_bool() {
            return false;
        }
    }
    let m = info.rcMonitor;
    win.left <= m.left && win.top <= m.top && win.right >= m.right && win.bottom >= m.bottom
}

/// The program's file and window title, for a window that counts.
pub(crate) fn program_of(hwnd: HWND) -> Option<(String, String)> {
    unsafe {
        if hwnd.is_invalid() || !IsWindowVisible(hwnd).as_bool() {
            return None;
        }
        // Windows that exist but are not shown, such as Store apps that sleep.
        let mut cloaked = 0u32;
        let _ = DwmGetWindowAttribute(hwnd, DWMWA_CLOAKED, (&mut cloaked as *mut u32).cast(), 4);
        if cloaked != 0 {
            return None;
        }
        let mut title = [0u16; 512];
        let n = GetWindowTextW(hwnd, &mut title).max(0) as usize;
        let title = String::from_utf16_lossy(&title[..n]);
        let (path, _) = read(hwnd)?;
        (!title.is_empty()).then_some((path, title))
    }
}

pub(crate) fn class_of(hwnd: HWND) -> String {
    let mut class = [0u16; 256];
    let n = unsafe { GetClassNameW(hwnd, &mut class) }.max(0) as usize;
    String::from_utf16_lossy(&class[..n])
}

/// The process of the program itself, also in a Store app's frame.
pub(crate) fn pid_of(hwnd: HWND, class: &str) -> u32 {
    let framed = (class == "ApplicationFrameWindow").then(|| framed_pid(hwnd)).flatten();
    framed.unwrap_or_else(|| window_pid(hwnd))
}

pub(crate) fn foreground() -> HWND {
    unsafe { GetForegroundWindow() }
}

/// The program's file and whether the window covers its screen; `None` if the window does not count.
fn read(hwnd: HWND) -> Option<(String, bool)> {
    unsafe {
        let class = class_of(hwnd);
        let facts = Facts {
            class: &class,
            style: GetWindowLongW(hwnd, GWL_STYLE) as u32,
            ex_style: GetWindowLongW(hwnd, GWL_EXSTYLE) as u32,
            owned: GetWindow(hwnd, GW_OWNER).is_ok_and(|o| !o.is_invalid()),
            fills_monitor: fills_monitor(hwnd),
        };
        if !counts(facts) {
            return None;
        }
        let pid = pid_of(hwnd, &class);
        Some((exe_path(pid).unwrap_or_default(), facts.fills_monitor))
    }
}

/// The program in front now, or `None` if what is in front does not count.
pub fn front() -> Option<Focus> {
    let hwnd = foreground();
    if hwnd.is_invalid() {
        return None;
    }
    let (path, full) = read(hwnd)?;
    let mut title = [0u16; 512];
    let n = unsafe { GetWindowTextW(hwnd, &mut title) }.max(0) as usize;
    Some(Focus {
        exe: path.rsplit('\\').next().unwrap_or_default().to_owned(),
        title: String::from_utf16_lossy(&title[..n]),
        full,
    })
}

type Told = Box<dyn FnMut(Focus)>;

thread_local!(static WATCH: std::cell::RefCell<Option<(Told, Option<Focus>)>> = const { std::cell::RefCell::new(None) });

fn look() {
    WATCH.with_borrow_mut(|w| {
        if let Some((tell, last)) = w {
            if let Some(now) = front() {
                if last.as_ref() != Some(&now) {
                    *last = Some(now.clone());
                    tell(now);
                }
            }
        }
    });
}

unsafe extern "system" fn happened(
    _: HWINEVENTHOOK,
    event: u32,
    window: HWND,
    object: i32,
    child: i32,
    _: u32,
    _: u32,
) {
    // Every title and size in the system comes this way; only the window in front matters.
    if event == EVENT_SYSTEM_FOREGROUND || (object == OBJID_WINDOW.0 && child == 0 && window == foreground()) {
        look();
    }
}

/// Reports changes of program or title. Dropping it stops it.
pub struct Watcher {
    thread_id: u32,
    thread: Option<JoinHandle<()>>,
}

impl Watcher {
    /// Asks nothing over and over: Windows says when another window comes to the front, and when the front one changes
    /// its title or size. The first call reports what is in front now. `on_change` runs on the watcher's thread.
    pub fn start(on_change: impl FnMut(Focus) + Send + 'static) -> Result<Self> {
        let (ready, started) = mpsc::channel();
        let thread = std::thread::Builder::new()
            .name("focus".into())
            .spawn(move || unsafe {
                WATCH.set(Some((Box::new(on_change), None)));
                let hook = |from, to| {
                    SetWinEventHook(from, to, None, Some(happened), 0, 0, WINEVENT_OUTOFCONTEXT)
                };
                let hooks = [
                    hook(EVENT_SYSTEM_FOREGROUND, EVENT_SYSTEM_FOREGROUND),
                    hook(EVENT_OBJECT_LOCATIONCHANGE, EVENT_OBJECT_NAMECHANGE),
                ];
                let _ = ready.send(GetCurrentThreadId());
                look();
                let mut message = MSG::default();
                while GetMessageW(&mut message, None, 0, 0).0 > 0 {
                    DispatchMessageW(&message);
                }
                for h in hooks {
                    let _ = UnhookWinEvent(h);
                }
                WATCH.set(None);
            })
            .map_err(Error::Io)?;
        let thread_id = started.recv().unwrap_or_default();
        Ok(Watcher {
            thread_id,
            thread: Some(thread),
        })
    }
}

impl Drop for Watcher {
    fn drop(&mut self) {
        // The thread made its queue when it set its hooks.
        let _ = unsafe { PostThreadMessageW(self.thread_id, WM_QUIT, Default::default(), Default::default()) };
        if let Some(t) = self.thread.take() {
            if t.thread().id() != std::thread::current().id() {
                let _ = t.join();
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::Duration;

    #[test]
    fn what_counts() {
        let normal = Facts {
            class: "App",
            style: WS_OVERLAPPEDWINDOW.0,
            ..Default::default()
        };
        assert!(counts(normal));
        assert!(!counts(Facts {
            class: "#32770",
            ..normal
        }));
        assert!(!counts(Facts {
            owned: true,
            ..normal
        }));
        assert!(counts(Facts {
            owned: true,
            ex_style: WS_EX_APPWINDOW.0,
            ..normal
        }));
        assert!(!counts(Facts {
            ex_style: WS_EX_TOOLWINDOW.0,
            ..normal
        }));
        let popup = Facts {
            style: WS_POPUP.0,
            ..normal
        };
        assert!(!counts(popup));
        assert!(counts(Facts {
            fills_monitor: true,
            ..popup
        }));
    }

    #[test]
    fn real_read() {
        front();
        drop(Watcher::start(|_| {}).unwrap());
    }

    #[test]
    #[ignore = "needs a person to switch programs for 10 seconds"]
    fn real_watch() {
        let _w = Watcher::start(|f| println!("{}", f.exe)).unwrap();
        std::thread::sleep(Duration::from_secs(10));
    }
}
