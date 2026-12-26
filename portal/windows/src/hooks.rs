//! The system-wide mouse and keyboard hooks. They exist only while crossing is switched on, and never in a dry run.
//! Nothing they see is kept or logged; while the mouse is here they pass everything on untouched.

use std::sync::atomic::{AtomicU32, Ordering};
use std::sync::mpsc::Sender;
use std::sync::Mutex;

use joy_portal::cross::{Act, Catch, Desk, Mouse};
use windows_sys::Win32::Foundation::{LPARAM, LRESULT, POINT, WPARAM};
use windows_sys::Win32::System::Threading::GetCurrentThreadId;
use windows_sys::Win32::UI::HiDpi::{SetThreadDpiAwarenessContext, DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2};
use windows_sys::Win32::UI::WindowsAndMessaging::*;

static CATCH: Mutex<Option<(Catch, Sender<Act>)>> = Mutex::new(None);
static THREAD: AtomicU32 = AtomicU32::new(0);

/// Look at or change what the hooks act on.
pub fn with<R>(f: impl FnOnce(&mut Catch) -> R) -> Option<R> {
    let mut held = CATCH.lock().unwrap_or_else(|e| e.into_inner());
    held.as_mut().map(|(c, _)| f(c))
}

pub fn desk() -> Desk {
    // SAFETY: plain reads of the system's measures.
    unsafe {
        Desk {
            x: GetSystemMetrics(SM_XVIRTUALSCREEN),
            y: GetSystemMetrics(SM_YVIRTUALSCREEN),
            w: GetSystemMetrics(SM_CXVIRTUALSCREEN),
            h: GetSystemMetrics(SM_CYVIRTUALSCREEN),
        }
    }
}

pub fn put_pointer(x: i32, y: i32) {
    // SAFETY: moves the pointer; called only while crossing is switched on.
    unsafe { SetCursorPos(x, y) };
}

/// Freeze the pointer in the middle of the main screen, so that each movement can be read from there.
pub fn park() {
    let mut at = POINT { x: 0, y: 0 };
    // SAFETY: `at` outlives the calls.
    unsafe {
        SetCursorPos(GetSystemMetrics(SM_CXSCREEN) / 2, GetSystemMetrics(SM_CYSCREEN) / 2);
        GetCursorPos(&mut at);
    }
    with(|c| c.anchor = c.away.then_some((at.x, at.y)));
}

fn decide(f: impl FnOnce(&mut Catch) -> (bool, Option<Act>)) -> bool {
    // Never wait here: Windows holds all input until a hook answers.
    let Ok(mut held) = CATCH.try_lock() else {
        return false;
    };
    let Some((catch, to)) = held.as_mut() else {
        return false;
    };
    let (keep, act) = f(catch);
    if let Some(act) = act {
        let _ = to.send(act);
    }
    keep
}

unsafe extern "system" fn mouse(code: i32, w: WPARAM, l: LPARAM) -> LRESULT {
    if code == HC_ACTION as i32 {
        // SAFETY: for this hook `l` points at the event's record.
        let m = unsafe { &*(l as *const MSLLHOOKSTRUCT) };
        let high = (m.mouseData >> 16) as u16;
        let side = if high == 2 { "forward" } else { "back" };
        let what = match w as u32 {
            WM_MOUSEMOVE => Some(Mouse::Move(m.pt.x, m.pt.y)),
            WM_LBUTTONDOWN => Some(Mouse::Button("left", true)),
            WM_LBUTTONUP => Some(Mouse::Button("left", false)),
            WM_RBUTTONDOWN => Some(Mouse::Button("right", true)),
            WM_RBUTTONUP => Some(Mouse::Button("right", false)),
            WM_MBUTTONDOWN => Some(Mouse::Button("middle", true)),
            WM_MBUTTONUP => Some(Mouse::Button("middle", false)),
            WM_XBUTTONDOWN => Some(Mouse::Button(side, true)),
            WM_XBUTTONUP => Some(Mouse::Button(side, false)),
            WM_MOUSEWHEEL => Some(Mouse::Wheel(0, i32::from(high as i16))),
            WM_MOUSEHWHEEL => Some(Mouse::Wheel(i32::from(high as i16), 0)),
            _ => None,
        };
        if what.is_some_and(|what| decide(|c| c.mouse(what))) {
            return 1;
        }
    }
    // SAFETY: passes the event on unchanged.
    unsafe { CallNextHookEx(std::ptr::null_mut(), code, w, l) }
}

unsafe extern "system" fn keyboard(code: i32, w: WPARAM, l: LPARAM) -> LRESULT {
    if code == HC_ACTION as i32 {
        // SAFETY: for this hook `l` points at the event's record.
        let k = unsafe { &*(l as *const KBDLLHOOKSTRUCT) };
        let down = k.flags & LLKHF_UP == 0;
        let extended = k.flags & LLKHF_EXTENDED != 0;
        let (vk, scan) = (k.vkCode as u16, k.scanCode as u16);
        if decide(|c| c.key(vk, scan, extended, down)) {
            return 1;
        }
    }
    // SAFETY: passes the event on unchanged.
    unsafe { CallNextHookEx(std::ptr::null_mut(), code, w, l) }
}

/// Start catching, on a thread of its own.
pub fn start(catch: Catch, to: Sender<Act>) {
    stop();
    *CATCH.lock().unwrap_or_else(|e| e.into_inner()) = Some((catch, to));
    let (ready, started) = std::sync::mpsc::channel();
    std::thread::spawn(move || {
        // SAFETY: hooks are set and removed on this thread, which pumps messages for them.
        unsafe {
            SetThreadDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
            let mut msg: MSG = std::mem::zeroed();
            PeekMessageW(&mut msg, std::ptr::null_mut(), 0, 0, PM_NOREMOVE);
            let m = SetWindowsHookExW(WH_MOUSE_LL, Some(mouse), std::ptr::null_mut(), 0);
            let k = SetWindowsHookExW(WH_KEYBOARD_LL, Some(keyboard), std::ptr::null_mut(), 0);
            let _ = ready.send(GetCurrentThreadId());
            // Both or neither: the way back is a key.
            if !m.is_null() && !k.is_null() {
                while GetMessageW(&mut msg, std::ptr::null_mut(), 0, 0) > 0 {}
            }
            for hook in [m, k] {
                if !hook.is_null() {
                    UnhookWindowsHookEx(hook);
                }
            }
        }
    });
    THREAD.store(started.recv().unwrap_or(0), Ordering::SeqCst);
}

pub fn stop() {
    let thread = THREAD.swap(0, Ordering::SeqCst);
    if thread != 0 {
        // SAFETY: asks our own thread to leave its message loop.
        unsafe { PostThreadMessageW(thread, WM_QUIT, 0, 0) };
    }
    *CATCH.lock().unwrap_or_else(|e| e.into_inner()) = None;
}
