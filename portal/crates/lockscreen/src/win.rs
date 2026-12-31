//! Windows' own answers and calls, for the helper that runs on the lock screen.
//!
//! What can be tried without installing anything is tried in `tests/win.rs`: reading what desktop takes
//! input and whether a session is locked (reading only), and making, not sending, the input for a press.
//! [`send`] is never called by a test: it would press on the real desktop.

use crate::guard::Showing;
use crate::press::Press;
use std::ffi::c_void;
use std::ptr::null_mut;
use windows_sys::Win32::System::RemoteDesktop::{
    ProcessIdToSessionId, WTSFreeMemory, WTSINFOEXW, WTSQuerySessionInformationW, WTSSessionInfoEx,
};
use windows_sys::Win32::System::StationsAndDesktops::{
    CloseDesktop, DESKTOP_READOBJECTS, GetUserObjectInformationW, OpenInputDesktop, UOI_NAME,
};
use windows_sys::Win32::System::Threading::GetCurrentProcessId;
use windows_sys::Win32::UI::Input::KeyboardAndMouse::{
    INPUT, INPUT_0, INPUT_KEYBOARD, INPUT_MOUSE, KEYBDINPUT, KEYEVENTF_KEYUP, KEYEVENTF_UNICODE,
    MOUSEEVENTF_ABSOLUTE, MOUSEEVENTF_LEFTDOWN, MOUSEEVENTF_LEFTUP, MOUSEEVENTF_MOVE,
    MOUSEEVENTF_WHEEL, MOUSEINPUT, SendInput,
};

/// The desktop Windows shows the lock screen and the permission box on.
const SECURE: &str = "Winlogon";
/// The person's own desktop.
const OWN: &str = "Default";

/// What is showing, from two of Windows' own answers: the name of the desktop that takes input, and
/// whether the session is locked. Both must be known and must agree, or the answer is "Windows did not
/// say", which the guard treats as not locked.
///
/// The secure desktop while the session is locked is the lock screen. The secure desktop while it is
/// not locked is a permission box. The person's own desktop is his, whatever the lock says.
pub fn showing(desktop: Option<&str>, locked: Option<bool>) -> Showing {
    match (desktop, locked) {
        (Some(SECURE), Some(true)) => Showing::Lock,
        (Some(SECURE), Some(false)) => Showing::PermissionBox,
        (Some(OWN), Some(_)) => Showing::Person,
        _ => Showing::Unknown,
    }
}

/// The name of the desktop that takes input right now. Nothing when this program may not open it, which
/// is so for an ordinary program while the lock screen or a permission box shows.
pub fn input_desktop() -> Option<String> {
    unsafe {
        let desk = OpenInputDesktop(0, 0, DESKTOP_READOBJECTS);
        if desk.is_null() {
            return None;
        }
        let mut name = [0u16; 128];
        let mut used = 0u32;
        let got = GetUserObjectInformationW(
            desk,
            UOI_NAME,
            name.as_mut_ptr().cast::<c_void>(),
            std::mem::size_of_val(&name) as u32,
            &mut used,
        );
        CloseDesktop(desk);
        if got == 0 {
            return None;
        }
        let len = name.iter().position(|&c| c == 0)?;
        Some(String::from_utf16_lossy(&name[..len]))
    }
}

/// The session this program runs in.
pub fn own_session() -> Option<u32> {
    let mut session = 0u32;
    (unsafe { ProcessIdToSessionId(GetCurrentProcessId(), &mut session) } != 0).then_some(session)
}

/// Whether Windows says this session is locked. Nothing when it does not say.
pub fn session_locked(session: u32) -> Option<bool> {
    // Windows' two answers; anything else is "unknown".
    const LOCKED: i32 = 0;
    const UNLOCKED: i32 = 1;
    unsafe {
        let mut info: *mut u16 = null_mut();
        let mut bytes = 0u32;
        if WTSQuerySessionInformationW(null_mut(), session, WTSSessionInfoEx, &mut info, &mut bytes)
            == 0
            || info.is_null()
        {
            return None;
        }
        let answer = if bytes as usize >= std::mem::size_of::<WTSINFOEXW>() {
            let info = &*info.cast::<WTSINFOEXW>();
            match (info.Level, info.Data.WTSInfoExLevel1.SessionFlags) {
                (1, LOCKED) => Some(true),
                (1, UNLOCKED) => Some(false),
                _ => None,
            }
        } else {
            None
        };
        WTSFreeMemory(info.cast::<c_void>());
        answer
    }
}

fn key(code: u16, scan: u16, flags: u32) -> INPUT {
    INPUT {
        r#type: INPUT_KEYBOARD,
        Anonymous: INPUT_0 {
            ki: KEYBDINPUT {
                wVk: code,
                wScan: scan,
                dwFlags: flags,
                time: 0,
                dwExtraInfo: 0,
            },
        },
    }
}

fn mouse(dx: i32, dy: i32, data: i32, flags: u32) -> INPUT {
    INPUT {
        r#type: INPUT_MOUSE,
        Anonymous: INPUT_0 {
            mi: MOUSEINPUT {
                dx,
                dy,
                mouseData: data as _,
                dwFlags: flags,
                time: 0,
                dwExtraInfo: 0,
            },
        },
    }
}

/// One press as Windows' own input records. Nothing is sent by this.
///
/// A place on the screen is on the main screen, where Windows shows the lock screen's sign-in box.
pub fn to_input(press: &Press) -> Vec<INPUT> {
    match *press {
        Press::Key { code, down } => vec![key(code, 0, if down { 0 } else { KEYEVENTF_KEYUP })],
        Press::Text(c) => {
            let mut units = [0u16; 2];
            let mut out = Vec::new();
            for &unit in c.encode_utf16(&mut units).iter() {
                out.push(key(0, unit, KEYEVENTF_UNICODE));
                out.push(key(0, unit, KEYEVENTF_UNICODE | KEYEVENTF_KEYUP));
            }
            out
        }
        Press::Point { x, y } => vec![mouse(
            i32::from(x),
            i32::from(y),
            0,
            MOUSEEVENTF_MOVE | MOUSEEVENTF_ABSOLUTE,
        )],
        Press::Button { down } => vec![mouse(
            0,
            0,
            0,
            if down {
                MOUSEEVENTF_LEFTDOWN
            } else {
                MOUSEEVENTF_LEFTUP
            },
        )],
        Press::Wheel(by) => vec![mouse(0, 0, i32::from(by), MOUSEEVENTF_WHEEL)],
    }
}

/// Puts input into the desktop this thread is on. `false` when Windows took none or only part of it;
/// Windows does not say why, also not when it blocked it.
///
/// Only the helper calls this, and only on the lock screen's desktop.
pub fn send(input: &[INPUT]) -> bool {
    if input.is_empty() {
        return true;
    }
    let sent = unsafe {
        SendInput(
            input.len() as u32,
            input.as_ptr(),
            std::mem::size_of::<INPUT>() as i32,
        )
    };
    sent as usize == input.len()
}
