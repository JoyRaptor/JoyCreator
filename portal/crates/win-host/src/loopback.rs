//! What the speakers play, by WASAPI loopback: no driver and nothing installed. 48 kHz, two channels, 16 bit.

use crate::{Result, audio};
use windows::Win32::Media::Audio::{
    AUDCLNT_BUFFERFLAGS_SILENT, AUDCLNT_SHAREMODE_SHARED, AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM,
    AUDCLNT_STREAMFLAGS_LOOPBACK, AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY, IAudioCaptureClient, IAudioClient,
    IMMDeviceEnumerator, MMDeviceEnumerator, WAVEFORMATEX, eMultimedia, eRender,
};
use windows::Win32::System::Com::{CLSCTX_ALL, CoCreateInstance};

/// Bytes of one frame: two channels of 16 bits.
const FRAME: usize = 4;

/// The default playback device, listened to. Use it on the thread that made it.
pub struct Loopback {
    client: IAudioClient,
    capture: IAudioCaptureClient,
    /// The speakers were made silent by us, and are given back when this goes.
    muted: bool,
}

impl Loopback {
    /// Start listening. `quiet` mutes the speakers meanwhile, unless they are muted already.
    pub fn start(quiet: bool) -> Result<Loopback> {
        crate::com_init();
        let format = WAVEFORMATEX {
            wFormatTag: 1,
            nChannels: 2,
            nSamplesPerSec: 48_000,
            nAvgBytesPerSec: 48_000 * FRAME as u32,
            nBlockAlign: FRAME as u16,
            wBitsPerSample: 16,
            cbSize: 0,
        };
        let flags = AUDCLNT_STREAMFLAGS_LOOPBACK
            | AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM
            | AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY;
        // SAFETY: plain COM calls; `format` lives through `Initialize`.
        let (client, capture) = unsafe {
            let devices: IMMDeviceEnumerator = CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL)?;
            let device = devices.GetDefaultAudioEndpoint(eRender, eMultimedia)?;
            let client: IAudioClient = device.Activate(CLSCTX_ALL, None)?;
            client.Initialize(AUDCLNT_SHAREMODE_SHARED, flags, 2_000_000, 0, &format, None)?;
            let capture: IAudioCaptureClient = client.GetService()?;
            client.Start()?;
            (client, capture)
        };
        let muted = quiet && audio::get().is_ok_and(|v| !v.muted) && audio::set_muted(true).is_ok();
        Ok(Loopback { client, capture, muted })
    }

    /// Add what has played since the last call. Nothing while nothing plays.
    pub fn read(&mut self, out: &mut Vec<u8>) -> Result<()> {
        // SAFETY: the buffer is valid for `frames` frames until it is released.
        unsafe {
            while self.capture.GetNextPacketSize()? > 0 {
                let (mut data, mut frames, mut flags) = (std::ptr::null_mut(), 0, 0);
                self.capture.GetBuffer(&mut data, &mut frames, &mut flags, None, None)?;
                let n = frames as usize * FRAME;
                if flags & AUDCLNT_BUFFERFLAGS_SILENT.0 as u32 != 0 || data.is_null() {
                    out.resize(out.len() + n, 0);
                } else {
                    out.extend_from_slice(std::slice::from_raw_parts(data, n));
                }
                self.capture.ReleaseBuffer(frames)?;
            }
        }
        Ok(())
    }
}

impl Drop for Loopback {
    fn drop(&mut self) {
        // SAFETY: stopping a started client.
        let _ = unsafe { self.client.Stop() };
        if self.muted {
            let _ = audio::set_muted(false);
        }
    }
}
