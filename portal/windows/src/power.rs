//! Mains and battery. Windows calls us when the plug changes or the charge moves; nothing is polled.

use std::ffi::c_void;
use std::sync::mpsc::{self, Sender};
use std::sync::Weak;

use windows_sys::Win32::System::Power::{
    GetSystemPowerStatus, PowerSettingRegisterNotification, DEVICE_NOTIFY_SUBSCRIBE_PARAMETERS,
    SYSTEM_POWER_STATUS,
};
use windows_sys::Win32::System::SystemServices::{
    GUID_ACDC_POWER_SOURCE, GUID_BATTERY_PERCENTAGE_REMAINING,
};
use windows_sys::Win32::UI::WindowsAndMessaging::DEVICE_NOTIFY_CALLBACK;

use joy_portal::engine::Engine;

/// What Windows reports, as the engine wants it. `None`: it does not say whether there is mains power.
fn read(status: &SYSTEM_POWER_STATUS) -> Option<(bool, Option<u8>)> {
    let plugged = match status.ACLineStatus {
        0 => false,
        1 => true,
        _ => return None,
    };
    // 128: no battery at all. 255: not known.
    let none = status.BatteryFlag != 255 && status.BatteryFlag & 128 != 0;
    let charge = (!none && status.BatteryLifePercent <= 100).then_some(status.BatteryLifePercent);
    Some((plugged, charge))
}

unsafe extern "system" fn changed(context: *const c_void, _: u32, _: *const c_void) -> u32 {
    // SAFETY: the context is a sender that is never freed.
    let _ = unsafe { &*(context as *const Sender<()>) }.send(());
    0
}

/// Tells the engine now and at each change, until the engine is gone.
pub fn follow(engine: Weak<dyn Engine>) {
    let (tell, told) = mpsc::channel::<()>();
    // Both live as long as the program: Windows keeps the pointers.
    let tell = Box::into_raw(Box::new(tell));
    let how = Box::into_raw(Box::new(DEVICE_NOTIFY_SUBSCRIBE_PARAMETERS {
        Callback: Some(changed),
        Context: tell.cast(),
    }));
    for setting in [&GUID_ACDC_POWER_SOURCE, &GUID_BATTERY_PERCENTAGE_REMAINING] {
        let mut handle = std::ptr::null_mut();
        // SAFETY: the parameters and the sender are never freed. Windows calls once at once, then at changes.
        unsafe { PowerSettingRegisterNotification(setting, DEVICE_NOTIFY_CALLBACK, how.cast(), &mut handle) };
    }
    std::thread::spawn(move || {
        while told.recv().is_ok() {
            let Some(engine) = engine.upgrade() else {
                return;
            };
            // SAFETY: an out-structure of the right type.
            let mut status: SYSTEM_POWER_STATUS = unsafe { std::mem::zeroed() };
            if unsafe { GetSystemPowerStatus(&mut status) } != 0 {
                if let Some((plugged, charge)) = read(&status) {
                    engine.set_power(plugged, charge);
                }
            }
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_desktop_has_no_charge_and_an_unknown_plug_says_nothing() {
        let status = |line, flag, percent| {
            // SAFETY: plain numbers.
            let mut s: SYSTEM_POWER_STATUS = unsafe { std::mem::zeroed() };
            (s.ACLineStatus, s.BatteryFlag, s.BatteryLifePercent) = (line, flag, percent);
            read(&s)
        };
        assert_eq!(status(1, 128, 255), Some((true, None)));
        assert_eq!(status(0, 1, 76), Some((false, Some(76))));
        assert_eq!(status(255, 1, 76), None);
    }
}
