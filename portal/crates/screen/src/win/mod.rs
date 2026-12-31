//! Everything that touches Windows. The only place in this crate with `unsafe`.
#![allow(unsafe_code)]

mod capture;
mod convert;
mod curtain;
mod decoder;
mod encoder;
mod lock;
mod pipeline;
mod serve;
mod testwin;

pub use capture::{Cursor, CursorShape};
pub use decoder::{Decoded, Decoder};
pub use encoder::{EncodeSettings, Encoder};
pub use curtain::Curtain;
pub use lock::lock;
pub use pipeline::{LiveScreen, Step, Target};
pub use serve::WindowsScreens;
pub use testwin::{TestWindow, WindowKind};

use windows::Win32::Foundation::HMODULE;
use windows::Win32::Graphics::Direct3D::D3D_DRIVER_TYPE_UNKNOWN;
use windows::Win32::Graphics::Direct3D11::*;
use windows::Win32::Graphics::Dxgi::*;
use windows::Win32::Media::MediaFoundation::{MF_VERSION, MFSTARTUP_FULL, MFStartup};
use windows::Win32::System::Com::{COINIT_MULTITHREADED, CoInitializeEx};
use windows::Win32::System::Performance::{QueryPerformanceCounter, QueryPerformanceFrequency};
use windows::Win32::UI::HiDpi::{
    DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2, SetProcessDpiAwarenessContext,
};
use windows_core::{Interface, Result};

/// Call once on each thread that uses this module.
pub fn start() -> Result<()> {
    unsafe {
        // Fails if already set, which is fine.
        let _ = SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
        // Windows otherwise wakes waiting threads only every 15.6 ms. Released when the process ends.
        windows::Win32::Media::timeBeginPeriod(1);
        CoInitializeEx(None, COINIT_MULTITHREADED).ok()?;
        MFStartup(MF_VERSION, MFSTARTUP_FULL)
    }
}

fn ticks_to_us(t: i64) -> u64 {
    let mut f = 0;
    unsafe {
        let _ = QueryPerformanceFrequency(&mut f);
    }
    (t as u128 * 1_000_000 / f.max(1) as u128) as u64
}

/// The performance counter in microseconds: the clock of every time in this module.
pub fn now_us() -> u64 {
    let mut t = 0;
    unsafe {
        let _ = QueryPerformanceCounter(&mut t);
    }
    ticks_to_us(t)
}

/// One screen and the graphics chip that draws it. A clone is the same chip.
#[derive(Clone)]
pub struct Chip {
    pub(crate) device: ID3D11Device,
    pub(crate) context: ID3D11DeviceContext,
    pub(crate) output: IDXGIOutput1,
    pub(crate) adapter_luid: [u8; 8],
    /// The graphics chip's name.
    pub name: String,
    /// The screen's size in its own pixels.
    pub size: (u32, u32),
    /// The screen's left top corner on the desktop.
    pub origin: (i32, i32),
}

/// Whether this screen can be duplicated from the calling thread's desktop. It goes through the one duplication all
/// watchers of that screen share and opens no second one; it keeps no picture.
pub fn can_duplicate(screen: u32) -> bool {
    capture::Shared::of(screen).and_then(|shared| capture::Capture::new(&shared)).is_ok()
}

/// Opens screen number `screen`, counting over all graphics chips, with a device on the chip that owns it.
pub fn open_screen(screen: u32) -> Result<Chip> {
    unsafe {
        let factory: IDXGIFactory1 = CreateDXGIFactory1()?;
        let mut seen = 0;
        for a in 0.. {
            let adapter = factory.EnumAdapters1(a)?; // ends the search with an error
            let mut o = 0;
            while let Ok(output) = adapter.EnumOutputs(o) {
                o += 1;
                if seen != screen {
                    seen += 1;
                    continue;
                }
                let od = output.GetDesc()?;
                let ad = adapter.GetDesc1()?;
                let (mut device, mut context) = (None, None);
                D3D11CreateDevice(
                    &adapter,
                    D3D_DRIVER_TYPE_UNKNOWN,
                    HMODULE::default(),
                    D3D11_CREATE_DEVICE_BGRA_SUPPORT | D3D11_CREATE_DEVICE_VIDEO_SUPPORT,
                    None,
                    D3D11_SDK_VERSION,
                    Some(&mut device),
                    None,
                    Some(&mut context),
                )?;
                let device: ID3D11Device = device.expect("device");
                // Media Foundation uses the device from its own threads.
                let _ = device
                    .cast::<ID3D11Multithread>()?
                    .SetMultithreadProtected(true);
                let r = od.DesktopCoordinates;
                let end = ad
                    .Description
                    .iter()
                    .position(|&c| c == 0)
                    .unwrap_or(ad.Description.len());
                let mut luid = [0; 8];
                luid[..4].copy_from_slice(&ad.AdapterLuid.LowPart.to_le_bytes());
                luid[4..].copy_from_slice(&ad.AdapterLuid.HighPart.to_le_bytes());
                return Ok(Chip {
                    device,
                    context: context.expect("context"),
                    output: output.cast()?,
                    adapter_luid: luid,
                    name: String::from_utf16_lossy(&ad.Description[..end]),
                    size: ((r.right - r.left) as u32, (r.bottom - r.top) as u32),
                    origin: (r.left, r.top),
                });
            }
        }
        unreachable!()
    }
}

pub(crate) fn texture(
    device: &ID3D11Device,
    size: (u32, u32),
    format: windows::Win32::Graphics::Dxgi::Common::DXGI_FORMAT,
    bind: u32,
    staging: bool,
) -> Result<ID3D11Texture2D> {
    let d = D3D11_TEXTURE2D_DESC {
        Width: size.0,
        Height: size.1,
        MipLevels: 1,
        ArraySize: 1,
        Format: format,
        SampleDesc: windows::Win32::Graphics::Dxgi::Common::DXGI_SAMPLE_DESC {
            Count: 1,
            Quality: 0,
        },
        Usage: if staging {
            D3D11_USAGE_STAGING
        } else {
            D3D11_USAGE_DEFAULT
        },
        BindFlags: bind,
        CPUAccessFlags: if staging {
            D3D11_CPU_ACCESS_READ.0 as u32
        } else {
            0
        },
        MiscFlags: 0,
    };
    let mut t = None;
    unsafe { device.CreateTexture2D(&d, None, Some(&mut t))? };
    Ok(t.expect("texture"))
}

/// Processor time this process has used, kernel and user, microseconds.
pub fn cpu_time_us() -> u64 {
    use windows::Win32::Foundation::FILETIME;
    use windows::Win32::System::Threading::{GetCurrentProcess, GetProcessTimes};
    let mut t = [FILETIME::default(); 4];
    let [a, b, k, u] = &mut t;
    unsafe {
        let _ = GetProcessTimes(GetCurrentProcess(), a, b, k, u);
    }
    let us = |f: &FILETIME| ((u64::from(f.dwHighDateTime) << 32) | u64::from(f.dwLowDateTime)) / 10;
    us(k) + us(u)
}

#[cfg(test)]
mod tests;
