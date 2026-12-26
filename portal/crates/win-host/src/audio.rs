//! Master volume and mute of the default playback device.

use crate::Result;
use windows::Win32::Media::Audio::Endpoints::IAudioEndpointVolume;
use windows::Win32::Media::Audio::{eMultimedia, eRender, IMMDeviceEnumerator, MMDeviceEnumerator};
use windows::Win32::System::Com::{CoCreateInstance, CLSCTX_ALL};

/// Volume from 0.0 to 1.0 and whether it is muted.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Volume {
    pub level: f32,
    pub muted: bool,
}

// Asked for afresh each time, so a changed default device is picked up.
fn endpoint() -> Result<IAudioEndpointVolume> {
    crate::com_init();
    unsafe {
        let devices: IMMDeviceEnumerator = CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL)?;
        let device = devices.GetDefaultAudioEndpoint(eRender, eMultimedia)?;
        Ok(device.Activate(CLSCTX_ALL, None)?)
    }
}

/// Clamps to 0..=1; not-a-number becomes 0.
fn clamp_level(level: f32) -> f32 {
    if level.is_nan() {
        0.0
    } else {
        level.clamp(0.0, 1.0)
    }
}

/// Reads volume and mute.
pub fn get() -> Result<Volume> {
    let e = endpoint()?;
    unsafe {
        Ok(Volume {
            level: e.GetMasterVolumeLevelScalar()?,
            muted: e.GetMute()?.as_bool(),
        })
    }
}

/// Sets the volume (clamped to 0..=1). Mute is left alone.
pub fn set_level(level: f32) -> Result<()> {
    let e = endpoint()?;
    unsafe { e.SetMasterVolumeLevelScalar(clamp_level(level), std::ptr::null())? };
    Ok(())
}

/// Mutes or unmutes.
pub fn set_muted(muted: bool) -> Result<()> {
    let e = endpoint()?;
    unsafe { e.SetMute(muted, std::ptr::null())? };
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn clamping() {
        assert_eq!(clamp_level(2.0), 1.0);
        assert_eq!(clamp_level(-1.0), 0.0);
        assert_eq!(clamp_level(f32::NAN), 0.0);
    }

    #[test]
    fn real_read() {
        let v = get().unwrap();
        assert!((0.0..=1.0).contains(&v.level));
    }

    #[test]
    #[ignore = "changes the real volume, then puts it back"]
    fn real_set() {
        let before = get().unwrap();
        set_muted(!before.muted).unwrap();
        set_level(before.level / 2.0).unwrap();
        set_level(before.level).unwrap();
        set_muted(before.muted).unwrap();
    }
}
