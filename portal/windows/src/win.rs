//! The two Windows things: one copy only, and the start-with-Windows switch.

use std::ptr::null;
use windows_sys::Win32::Foundation::{GetLastError, ERROR_ALREADY_EXISTS, HANDLE};
use windows_sys::Win32::System::Threading::{
    CreateEventW, SetEvent, WaitForSingleObject, INFINITE,
};
use winreg::{enums::HKEY_CURRENT_USER, RegKey};

const NAME: &str = "Local\\JoyPortal.Open";
const RUN: &str = r"Software\Microsoft\Windows\CurrentVersion\Run";
const VALUE: &str = "Joy Portal";

/// Returns None, after asking the running copy to open, if there is one.
/// Otherwise calls `open` each time a later copy asks. The handle lives as long
/// as the program.
pub fn single_instance(open: impl Fn() + Send + 'static) -> Option<()> {
    let name: Vec<u16> = NAME.encode_utf16().chain([0]).collect();
    // SAFETY: `name` is zero-terminated and outlives the call.
    let event: HANDLE = unsafe { CreateEventW(null(), 0, 0, name.as_ptr()) };
    if event.is_null() {
        return Some(());
    }
    // SAFETY: reads the calling thread's last error, set by the call above.
    if unsafe { GetLastError() } == ERROR_ALREADY_EXISTS {
        // SAFETY: `event` is a valid event handle.
        unsafe { SetEvent(event) };
        return None;
    }
    let event = event as usize;
    std::thread::spawn(move || loop {
        // SAFETY: the handle is never closed while the program runs.
        if unsafe { WaitForSingleObject(event as HANDLE, INFINITE) } != 0 {
            break;
        }
        open();
    });
    Some(())
}

fn command_line() -> std::io::Result<String> {
    let exe = std::env::current_exe()?;
    Ok(format!("\"{}\" --hidden", exe.display()))
}

pub fn starts_with_windows() -> bool {
    RegKey::predef(HKEY_CURRENT_USER)
        .open_subkey(RUN)
        .and_then(|k| k.get_value::<String, _>(VALUE))
        .is_ok()
}

/// Only ever called from the switch in the window.
pub fn set_starts_with_windows(on: bool) -> std::io::Result<()> {
    let (key, _) = RegKey::predef(HKEY_CURRENT_USER).create_subkey(RUN)?;
    if on {
        key.set_value(VALUE, &command_line()?)
    } else if starts_with_windows() {
        key.delete_value(VALUE)
    } else {
        Ok(())
    }
}
