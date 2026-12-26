//! For `Host::field`: the kind of thing that has the keyboard here, and a number that rises at every move
//! of the focus and every click or key by the person at this computer. Never what was typed or what is in a
//! field: of a key or click only the fact that it happened is read.
//!
//! Windows raw input tells the two apart: input put in by a program (ours, or anyone's) has no device behind it.

use std::mem::size_of;
use std::sync::atomic::{AtomicU64, AtomicU8, Ordering};
use std::sync::OnceLock;
use windows_sys::Win32::Foundation::{HWND, LPARAM, LRESULT, WPARAM};
use windows_sys::Win32::System::LibraryLoader::GetModuleHandleW;
use windows_sys::Win32::UI::Input::{
    GetRawInputData, RegisterRawInputDevices, HRAWINPUT, RAWINPUT, RAWINPUTDEVICE, RAWINPUTHEADER,
    RIDEV_INPUTSINK, RID_INPUT, RIM_TYPEKEYBOARD, RIM_TYPEMOUSE,
};
use windows_sys::Win32::UI::WindowsAndMessaging::*;

static SEQ: AtomicU64 = AtomicU64::new(1);
/// 0 nothing to type in, 1 text, 2 password.
static KIND: AtomicU8 = AtomicU8::new(0);

/// Whether an event counts: a press, by a real device.
fn counts(from_a_device: bool, press: bool) -> bool {
    from_a_device && press
}

/// Left, right, middle and the two side buttons going down.
const MOUSE_DOWNS: u16 = 0x0001 | 0x0004 | 0x0010 | 0x0040 | 0x0100;
const KEY_UP: u16 = 1;

unsafe extern "system" fn told(window: HWND, msg: u32, w: WPARAM, l: LPARAM) -> LRESULT {
    if msg == WM_INPUT {
        let mut raw: RAWINPUT = std::mem::zeroed();
        let mut size = size_of::<RAWINPUT>() as u32;
        let got = GetRawInputData(
            l as HRAWINPUT,
            RID_INPUT,
            (&mut raw as *mut RAWINPUT).cast(),
            &mut size,
            size_of::<RAWINPUTHEADER>() as u32,
        );
        if got != u32::MAX {
            let real = !raw.header.hDevice.is_null();
            let press = match raw.header.dwType {
                t if t == RIM_TYPEMOUSE => {
                    raw.data.mouse.Anonymous.Anonymous.usButtonFlags & MOUSE_DOWNS != 0
                }
                t if t == RIM_TYPEKEYBOARD => raw.data.keyboard.Flags & KEY_UP == 0,
                _ => false,
            };
            if counts(real, press) {
                SEQ.fetch_add(1, Ordering::Relaxed);
            }
        }
    }
    DefWindowProcW(window, msg, w, l)
}

fn listen() {
    std::thread::spawn(|| unsafe {
        let class: Vec<u16> = "JoyPortal.Presence\0".encode_utf16().collect();
        let instance = GetModuleHandleW(std::ptr::null());
        let mut wc: WNDCLASSW = std::mem::zeroed();
        wc.lpfnWndProc = Some(told);
        wc.hInstance = instance;
        wc.lpszClassName = class.as_ptr();
        RegisterClassW(&wc);
        let window = CreateWindowExW(
            0,
            class.as_ptr(),
            std::ptr::null(),
            0,
            0,
            0,
            0,
            0,
            HWND_MESSAGE,
            std::ptr::null_mut(),
            instance,
            std::ptr::null(),
        );
        if window.is_null() {
            return;
        }
        let device = |usage| RAWINPUTDEVICE {
            usUsagePage: 1,
            usUsage: usage,
            dwFlags: RIDEV_INPUTSINK,
            hwndTarget: window,
        };
        let devices = [device(2), device(6)];
        if RegisterRawInputDevices(devices.as_ptr(), 2, size_of::<RAWINPUTDEVICE>() as u32) == 0 {
            return;
        }
        let mut msg: MSG = std::mem::zeroed();
        while GetMessageW(&mut msg, std::ptr::null_mut(), 0, 0) > 0 {
            DispatchMessageW(&msg);
        }
    });
}

/// (kind, number). Starts watching at the first call, which only happens while a device watches.
pub fn field() -> (u8, u64) {
    static STARTED: OnceLock<Option<win_host::field::Watcher>> = OnceLock::new();
    STARTED.get_or_init(|| {
        listen();
        win_host::field::Watcher::start(|f| {
            use win_host::field::Field;
            KIND.store(
                match f {
                    Field::None => 0,
                    Field::Text => 1,
                    Field::Password => 2,
                },
                Ordering::Relaxed,
            );
            SEQ.fetch_add(1, Ordering::Relaxed);
        })
        .ok()
    });
    (KIND.load(Ordering::Relaxed), SEQ.load(Ordering::Relaxed))
}

#[cfg(test)]
mod tests {
    #[test]
    fn only_presses_by_a_real_device_count() {
        assert!(super::counts(true, true));
        assert!(!super::counts(false, true), "injected");
        assert!(!super::counts(true, false), "release or movement");
    }
}
