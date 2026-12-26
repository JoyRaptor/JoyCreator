//! Game controllers that Windows knows by itself (XInput: Xbox pads and those that pass as one). No driver.

use windows::Win32::UI::WindowsAndMessaging::{GetForegroundWindow, GetWindowThreadProcessId};
use windows::Win32::UI::Input::XboxController::{
    XINPUT_CAPABILITIES, XINPUT_FLAG_GAMEPAD, XINPUT_STATE, XInputGetCapabilities, XInputGetState,
};

/// One controller, as it is now.
pub struct Gamepad {
    /// Which of the four places.
    pub slot: u32,
    /// What kind it says it is.
    pub kind: u8,
    /// XInput's button bits.
    pub buttons: u16,
    /// Left stick across and up, right stick across and up, -1 to 1; left and right trigger, 0 to 1.
    pub axes: [f32; 6],
}

/// The controller in a place, if one is plugged in. Asking an empty place is slow: not too often.
pub fn read(slot: u32) -> Option<Gamepad> {
    let mut state = XINPUT_STATE::default();
    let mut caps = XINPUT_CAPABILITIES::default();
    // SAFETY: plain reads into our own structures; 0 is success.
    unsafe {
        if XInputGetState(slot, &mut state) != 0 {
            return None;
        }
        let _ = XInputGetCapabilities(slot, XINPUT_FLAG_GAMEPAD, &mut caps);
    }
    let pad = state.Gamepad;
    let stick = |v: i16| (f32::from(v) / 32767.0).max(-1.0);
    let trigger = |v: u8| f32::from(v) / 255.0;
    Some(Gamepad {
        slot,
        kind: caps.SubType.0,
        buttons: pad.wButtons.0,
        axes: [
            stick(pad.sThumbLX),
            stick(pad.sThumbLY),
            stick(pad.sThumbRX),
            stick(pad.sThumbRY),
            trigger(pad.bLeftTrigger),
            trigger(pad.bRightTrigger),
        ],
    })
}

/// Whether a window of this program is in front, where nothing runs for a controller.
pub fn own_in_front() -> bool {
    let mut pid = 0;
    // SAFETY: plain reads.
    unsafe { GetWindowThreadProcessId(GetForegroundWindow(), Some(&mut pid)) };
    pid == std::process::id()
}
