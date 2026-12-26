//! A black cover over every screen that capture does not see, with a way out for whoever sits there.
//!
//! It is a curtain, not a lock: see the README for what can still appear above it. The way out is Ctrl+Alt+Shift+Q on
//! the computer's own keyboard. Keys injected by a program (ours too) do not count. Without the keyboard watch that
//! hears it, or on a Windows that cannot keep the cover out of the picture, nothing is covered.

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::channel;
use std::thread::JoinHandle;

use windows::Win32::Foundation::{COLORREF, HWND, LPARAM, LRESULT, RECT, WPARAM};
use windows::Win32::Graphics::Gdi::*;
use windows::Win32::System::LibraryLoader::GetModuleHandleW;
use windows::Win32::System::Threading::GetCurrentThreadId;
use windows::Win32::UI::WindowsAndMessaging::*;
use windows_core::w;

/// Set when the way out was used.
static TAKEN_BACK: AtomicBool = AtomicBool::new(false);
/// Ctrl, Alt, Shift held on the real keyboard.
static HELD: std::sync::Mutex<Held> = std::sync::Mutex::new(Held {
    ctrl: false,
    alt: false,
    shift: false,
});

const WORDS: windows_core::PCWSTR = w!(
    "Joy Portal is showing this screen on another of your devices.\n\nPress Ctrl + Alt + Shift + Q here to take it back."
);

#[derive(Default)]
struct Held {
    ctrl: bool,
    alt: bool,
    shift: bool,
}

impl Held {
    /// Follow one key of the real keyboard; true when it completes the way out.
    fn key(&mut self, vk: u32, down: bool, injected: bool) -> bool {
        if injected {
            return false;
        }
        match vk {
            0x11 | 0xA2 | 0xA3 => self.ctrl = down,
            0x12 | 0xA4 | 0xA5 => self.alt = down,
            0x10 | 0xA0 | 0xA1 => self.shift = down,
            0x51 => return down && self.ctrl && self.alt && self.shift,
            _ => {}
        }
        false
    }
}

/// The cover, while it lives.
pub struct Curtain {
    thread: Option<(u32, JoinHandle<()>)>,
}

impl Curtain {
    /// Cover these areas (left, top, width, height, in real pixels).
    pub fn show(areas: &[(i32, i32, i32, i32)]) -> Result<Curtain, String> {
        TAKEN_BACK.store(false, Ordering::SeqCst);
        *HELD.lock().unwrap_or_else(|e| e.into_inner()) = Held::default();
        let areas = areas.to_vec();
        let (tx, rx) = channel();
        let thread = std::thread::spawn(move || {
            // SAFETY: windows and the hook are made and destroyed on this one thread, which runs their messages.
            unsafe {
                let _ = windows::Win32::UI::HiDpi::SetThreadDpiAwarenessContext(
                    windows::Win32::UI::HiDpi::DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2,
                );
                let hook = SetWindowsHookExW(WH_KEYBOARD_LL, Some(keys), None, 0);
                let mut windows = Vec::new();
                let made = match &hook {
                    Ok(_) => areas.iter().try_for_each(|a| {
                        windows.push(cover(*a)?);
                        Ok::<(), windows_core::Error>(())
                    }),
                    Err(e) => Err(e.clone()),
                };
                let ok = made.is_ok() && !windows.is_empty();
                if !ok {
                    windows.drain(..).for_each(|w| {
                        let _ = DestroyWindow(w);
                    });
                }
                let _ = tx.send((ok, GetCurrentThreadId()));
                if ok {
                    let mut m = MSG::default();
                    while GetMessageW(&mut m, None, 0, 0).as_bool() {
                        DispatchMessageW(&m);
                        if TAKEN_BACK.load(Ordering::SeqCst) {
                            break;
                        }
                    }
                }
                windows.into_iter().for_each(|w| {
                    let _ = DestroyWindow(w);
                });
                if let Ok(h) = hook {
                    let _ = UnhookWindowsHookEx(h);
                }
            }
        });
        let refused = "This computer cannot hide its screen.".to_owned();
        match rx.recv() {
            Ok((true, id)) => Ok(Curtain {
                thread: Some((id, thread)),
            }),
            _ => {
                let _ = thread.join();
                Err(refused)
            }
        }
    }

    /// Whether someone there used the way out. The cover is gone then.
    pub fn taken_back(&self) -> bool {
        TAKEN_BACK.load(Ordering::SeqCst)
    }
}

impl Drop for Curtain {
    fn drop(&mut self) {
        if let Some((id, thread)) = self.thread.take() {
            // SAFETY: a message to our own thread; if it has ended already this fails harmlessly.
            unsafe {
                let _ = PostThreadMessageW(id, WM_QUIT, WPARAM(0), LPARAM(0));
            }
            let _ = thread.join();
        }
    }
}

unsafe extern "system" fn keys(code: i32, w: WPARAM, l: LPARAM) -> LRESULT {
    // SAFETY: for a low-level keyboard hook `l` points to the key's record.
    unsafe {
        if code >= 0 {
            let k = &*(l.0 as *const KBDLLHOOKSTRUCT);
            let down = matches!(w.0 as u32, WM_KEYDOWN | WM_SYSKEYDOWN);
            let injected = k.flags.0 & LLKHF_INJECTED.0 != 0;
            let out = HELD
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .key(k.vkCode, down, injected);
            if out {
                TAKEN_BACK.store(true, Ordering::SeqCst);
                let _ = PostThreadMessageW(GetCurrentThreadId(), WM_NULL, WPARAM(0), LPARAM(0));
            }
        }
        CallNextHookEx(None, code, w, l)
    }
}

unsafe fn cover((x, y, width, height): (i32, i32, i32, i32)) -> windows_core::Result<HWND> {
    unsafe {
        let instance = GetModuleHandleW(None)?;
        let class = w!("JoyPortalCurtain");
        let wc = WNDCLASSW {
            lpfnWndProc: Some(proc),
            hInstance: instance.into(),
            lpszClassName: class,
            ..Default::default()
        };
        RegisterClassW(&wc); // the next cover finds it registered
        let hwnd = CreateWindowExW(
            WS_EX_TOPMOST | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE | WS_EX_LAYERED | WS_EX_TRANSPARENT,
            class,
            w!("Joy Portal"),
            WS_POPUP,
            x,
            y,
            width,
            height,
            None,
            None,
            Some(instance.into()),
            None,
        )?;
        let ready = SetLayeredWindowAttributes(hwnd, COLORREF(0), 255, LWA_ALPHA)
            // Without this the far side would see only black too.
            .and_then(|()| SetWindowDisplayAffinity(hwnd, WDA_EXCLUDEFROMCAPTURE));
        if let Err(e) = ready {
            let _ = DestroyWindow(hwnd);
            return Err(e);
        }
        let _ = ShowWindow(hwnd, SW_SHOWNOACTIVATE);
        let _ = UpdateWindow(hwnd);
        Ok(hwnd)
    }
}

unsafe extern "system" fn proc(hwnd: HWND, message: u32, w: WPARAM, l: LPARAM) -> LRESULT {
    unsafe {
        if message != WM_PAINT {
            return DefWindowProcW(hwnd, message, w, l);
        }
        let mut ps = PAINTSTRUCT::default();
        let dc = BeginPaint(hwnd, &mut ps);
        let mut r = RECT::default();
        let _ = GetClientRect(hwnd, &mut r);
        FillRect(dc, &r, HBRUSH(GetStockObject(BLACK_BRUSH).0));
        SetBkMode(dc, TRANSPARENT);
        SetTextColor(dc, COLORREF(0x00a0_a0a0));
        let mut words = WORDS.as_wide().to_vec();
        r.top = r.bottom * 2 / 5;
        DrawTextW(dc, &mut words, &mut r, DT_CENTER | DT_WORDBREAK);
        let _ = EndPaint(hwnd, &ps);
        LRESULT(0)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_the_real_keyboard_takes_the_screen_back() {
        let mut h = Held::default();
        assert!(!h.key(0x51, true, false));
        for vk in [0xA2, 0xA4, 0xA0] {
            assert!(!h.key(vk, true, false));
        }
        assert!(!h.key(0x51, true, true), "injected");
        assert!(h.key(0x51, true, false));
        assert!(!h.key(0xA2, false, false));
        assert!(!h.key(0x51, true, false), "ctrl was let go");
        let mut h = Held::default();
        for vk in [0xA2, 0xA4, 0xA0] {
            assert!(!h.key(vk, true, true));
        }
        assert!(!h.key(0x51, true, false), "injected modifiers do not count");
    }

    /// Covers the whole main screen for ten seconds, for a person to look at and take back. Never run it unattended.
    #[test]
    #[ignore = "covers the screen: for a person"]
    fn a_person_sees_the_curtain() {
        let c = Curtain::show(&[(0, 0, 1920, 1080)]).unwrap();
        for _ in 0..100 {
            std::thread::sleep(std::time::Duration::from_millis(100));
            if c.taken_back() {
                println!("taken back");
                break;
            }
        }
    }
}
