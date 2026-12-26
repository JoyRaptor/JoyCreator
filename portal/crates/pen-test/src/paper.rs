//! A bare window that writes down every pen message it gets.

use std::ptr::{null, null_mut};
use std::sync::Mutex;
use std::sync::atomic::{AtomicIsize, Ordering};
use std::time::{Duration, Instant};

use windows_sys::Win32::Foundation::*;
use windows_sys::Win32::Graphics::Gdi::*;
use windows_sys::Win32::System::LibraryLoader::GetModuleHandleW;
use windows_sys::Win32::UI::HiDpi::*;
use windows_sys::Win32::UI::WindowsAndMessaging::*;
use windows_sys::core::w;

use crate::sender::Screen;
use crate::win::{self, Report};

/// One pen message that came.
#[derive(Clone, Debug)]
pub struct Got {
    /// The window it came to.
    pub window: isize,
    /// The WM_POINTER number.
    pub message: u32,
    /// When it came, in ticks.
    pub at: i64,
    /// What it held, oldest first.
    pub reports: Vec<Report>,
}

static GOT: Mutex<Vec<Got>> = Mutex::new(Vec::new());

/// Takes everything written down so far.
pub fn take() -> Vec<Got> {
    std::mem::take(&mut GOT.lock().unwrap())
}

/// A window on its own thread. Closed when dropped.
pub struct Paper {
    /// Its number.
    pub window: isize,
    thread: Option<std::thread::JoinHandle<()>>,
}

/// Whether the window's program knows about screen scaling.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Scaling {
    /// Works in real pixels, on every screen.
    Knows,
    /// Knows the main screen's scaling only, as many older programs.
    KnowsMain,
    /// Knows nothing: Windows stretches it.
    Unaware,
}

impl Paper {
    /// Opens at this place, in the pixels its scaling sees.
    pub fn open(at: Screen, scaling: Scaling) -> Paper {
        static MADE: AtomicIsize = AtomicIsize::new(0);
        MADE.store(0, Ordering::SeqCst);
        let thread = std::thread::spawn(move || unsafe {
            SetThreadDpiAwarenessContext(match scaling {
                Scaling::Knows => DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2,
                Scaling::KnowsMain => DPI_AWARENESS_CONTEXT_SYSTEM_AWARE,
                Scaling::Unaware => DPI_AWARENESS_CONTEXT_UNAWARE,
            });
            let module = GetModuleHandleW(null());
            let class = WNDCLASSW {
                lpfnWndProc: Some(told),
                hInstance: module,
                hbrBackground: GetStockObject(WHITE_BRUSH),
                hCursor: LoadCursorW(null_mut(), IDC_ARROW),
                lpszClassName: w!("JoyPortalPaper"),
                ..Default::default()
            };
            RegisterClassW(&class);
            let h = CreateWindowExW(
                0,
                class.lpszClassName,
                w!("Joy Portal pen test"),
                WS_POPUP | WS_VISIBLE,
                at.left,
                at.top,
                at.width as i32,
                at.height as i32,
                null_mut(),
                null_mut(),
                module,
                null(),
            );
            SetForegroundWindow(h);
            MADE.store(if h.is_null() { -1 } else { h as isize }, Ordering::SeqCst);
            let mut m = MSG::default();
            while GetMessageW(&mut m, null_mut(), 0, 0) > 0 {
                TranslateMessage(&m);
                DispatchMessageW(&m);
            }
        });
        let mut window = 0;
        while window == 0 {
            std::thread::sleep(Duration::from_millis(5));
            window = MADE.load(Ordering::SeqCst);
        }
        Paper {
            window,
            thread: Some(thread),
        }
    }

    /// Waits a little for the window to be in front.
    pub fn in_front(&self) -> bool {
        let t = Instant::now();
        while t.elapsed() < Duration::from_secs(2) {
            if win::front() == self.window {
                std::thread::sleep(Duration::from_millis(150));
                return win::front() == self.window;
            }
            std::thread::sleep(Duration::from_millis(20));
        }
        false
    }
}

impl Drop for Paper {
    fn drop(&mut self) {
        unsafe { PostMessageW(self.window as HWND, WM_CLOSE, 0, 0) };
        if let Some(t) = self.thread.take() {
            let _ = t.join();
        }
    }
}

unsafe extern "system" fn told(h: HWND, m: u32, wp: WPARAM, lp: LPARAM) -> LRESULT {
    match m {
        WM_POINTERUPDATE
        | WM_POINTERDOWN
        | WM_POINTERUP
        | WM_POINTERENTER
        | WM_POINTERLEAVE
        | WM_POINTERCAPTURECHANGED => {
            let at = win::ticks();
            if m == WM_POINTERCAPTURECHANGED || win::is_pen(wp) {
                let reports = win::reports(wp);
                GOT.lock().unwrap().push(Got {
                    window: h as isize,
                    message: m,
                    at,
                    reports,
                });
                return 0;
            }
        }
        WM_KEYDOWN if wp == 0x1B => {
            unsafe { DestroyWindow(h) };
            return 0;
        }
        WM_DESTROY => {
            unsafe { PostQuitMessage(0) };
            return 0;
        }
        _ => {}
    }
    unsafe { DefWindowProcW(h, m, wp, lp) }
}
