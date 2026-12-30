//! The Windows things: one copy only, the start-with-Windows switch, and sleep.

use std::ffi::c_void;
use std::ptr::{null, null_mut};
use windows_sys::Win32::Foundation::{GetLastError, ERROR_ALREADY_EXISTS, HANDLE};
use windows_sys::Win32::System::Power::{
    PowerRegisterSuspendResumeNotification, DEVICE_NOTIFY_SUBSCRIBE_PARAMETERS,
};
use windows_sys::Win32::System::Threading::{
    CreateEventW, SetEvent, WaitForSingleObject, INFINITE,
};
use windows_sys::Win32::UI::WindowsAndMessaging::{DEVICE_NOTIFY_CALLBACK, PBT_APMSUSPEND};
use winreg::{enums::HKEY_CURRENT_USER, RegKey};

const NAME: &str = "Local\\JoyPortal.Open";
const RUN: &str = r"Software\Microsoft\Windows\CurrentVersion\Run";
const VALUE: &str = "Joy Portal";

/// Returns None, after asking the running copy to open, if there is one.
/// Otherwise calls `open` each time a later copy asks. The handle lives as long
/// as the program.
pub fn single_instance(other: &str, open: impl Fn() + Send + 'static) -> Option<()> {
    // A test's own data folder (`other`) must not be answered by the owner's copy.
    let name = format!("{NAME}{other}");
    let name: Vec<u16> = name.encode_utf16().chain([0]).collect();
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

/// Calls `sleeping` just before the computer sleeps.
pub fn on_sleep(sleeping: impl Fn() + Send + Sync + 'static) {
    type Call = Box<dyn Fn() + Send + Sync>;
    unsafe extern "system" fn told(context: *const c_void, what: u32, _: *const c_void) -> u32 {
        if what == PBT_APMSUSPEND {
            // SAFETY: `context` is the box leaked below, which lives as long as the program.
            let call = unsafe { &*(context as *const Call) };
            call();
            // Give the goodbye a moment to leave.
            std::thread::sleep(std::time::Duration::from_millis(300));
        }
        0
    }
    let call: &'static mut Call = Box::leak(Box::new(Box::new(sleeping)));
    // Leaked too: Windows keeps the pointer.
    let ask = Box::leak(Box::new(DEVICE_NOTIFY_SUBSCRIBE_PARAMETERS {
        Callback: Some(told),
        Context: (call as *mut Call).cast(),
    }));
    let mut handle = null_mut();
    // SAFETY: both pointers stay valid for the life of the program.
    unsafe {
        PowerRegisterSuspendResumeNotification(
            DEVICE_NOTIFY_CALLBACK,
            (ask as *mut DEVICE_NOTIFY_SUBSCRIBE_PARAMETERS).cast(),
            &mut handle,
        );
    }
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

const FIREWALL: &str =
    r"SYSTEM\CurrentControlSet\Services\SharedAccess\Parameters\FirewallPolicy\FirewallRules";

/// Whether Windows already holds a rule for this program, allowing or blocking. Reads only.
pub fn firewall_rule_for(exe: &std::path::Path) -> bool {
    let Ok(rules) = RegKey::predef(winreg::enums::HKEY_LOCAL_MACHINE).open_subkey(FIREWALL) else {
        return false;
    };
    let wanted = exe.to_string_lossy();
    rules
        .enum_values()
        .filter_map(Result::ok)
        .any(|(_, v)| rule_names(&v.to_string(), &wanted))
}

fn rule_names(rule: &str, exe: &str) -> bool {
    let exe = exe.to_lowercase();
    rule.split('|')
        .filter_map(|part| part.strip_prefix("App="))
        .any(|app| app.to_lowercase() == exe)
}

#[cfg(test)]
mod tests {
    #[test]
    fn a_rule_is_found_by_its_whole_path() {
        let rule = r"v2.31|Action=Allow|Dir=In|App=C:\A\Joy-Portal.exe|Name=x|";
        assert!(super::rule_names(rule, r"c:\a\joy-portal.exe"));
        assert!(!super::rule_names(rule, r"c:\b\joy-portal.exe"));
    }

    #[test]
    fn this_test_program_has_no_rule() {
        assert!(!super::firewall_rule_for(std::path::Path::new(r"C:\nowhere\x.exe")));
    }
}

/// Windows Hello: the owner's face, finger or PIN, asked in front of `window`. A computer where none is set up has only the
/// page's own question, so that counts as yes; every other answer than a plain yes is no.
pub fn surely_him(window: *mut c_void, why: &str) -> bool {
    use windows::core::{factory, HSTRING};
    use windows::Security::Credentials::UI::{
        UserConsentVerificationResult as Said, UserConsentVerifier, UserConsentVerifierAvailability as Has,
    };
    use windows::Win32::System::WinRT::IUserConsentVerifierInterop;
    let has = UserConsentVerifier::CheckAvailabilityAsync().and_then(|a| a.join());
    if matches!(has, Ok(Has::DeviceNotPresent | Has::NotConfiguredForUser | Has::DisabledByPolicy)) {
        return true;
    }
    let said = factory::<UserConsentVerifier, IUserConsentVerifierInterop>().and_then(|asks| {
        // SAFETY: `window` is this program's main window, which lives as long as the program.
        let asked: windows_future::IAsyncOperation<Said> = unsafe {
            asks.RequestVerificationForWindowAsync(windows::Win32::Foundation::HWND(window), &HSTRING::from(why))
        }?;
        asked.join()
    });
    matches!(said, Ok(Said::Verified))
}
