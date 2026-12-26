//! Desktop duplication.
//!
//! Chosen over Windows.Graphics.Capture because it gives a picture only when something changed, says
//! where the pointer is and what it looks like separately from the picture, draws no yellow border and
//! asks nothing of the person. It costs: no lock screen or UAC screen (nor does the other, for a program
//! like ours), and it must be opened again after a change of mode, lock or full screen switch.

use windows::Win32::Graphics::Direct3D11::*;
use windows::Win32::Graphics::Dxgi::*;
use windows_core::{Interface, Result};

use super::{Chip, texture, ticks_to_us};

/// The pointer, which travels apart from the picture.
#[derive(Debug, Clone, Default)]
pub struct Cursor {
    /// Shown or not.
    pub visible: bool,
    /// Left of the shape, in screen pixels.
    pub x: i32,
    /// Top of the shape.
    pub y: i32,
    /// Only when it changed.
    pub shape: Option<CursorShape>,
}

/// A new pointer picture, as Windows hands it over.
#[derive(Debug, Clone)]
pub struct CursorShape {
    /// 1 monochrome (two masks, height doubled), 2 colour BGRA, 4 masked colour.
    pub kind: u32,
    /// Width in pixels.
    pub width: u32,
    /// Height in rows.
    pub height: u32,
    /// Bytes per row.
    pub pitch: u32,
    /// The point that does the pointing.
    pub hot: (i32, i32),
    /// The rows.
    pub bytes: Vec<u8>,
}

pub(crate) struct Capture {
    duplication: IDXGIOutputDuplication,
    /// Our own copy of the screen; stays on the graphics chip.
    pub(crate) screen: ID3D11Texture2D,
    first: bool,
}

pub(crate) struct Got {
    /// When Windows presented the new picture, microseconds; `None` when the picture did not change.
    pub(crate) presented_us: Option<u64>,
    pub(crate) cursor: Option<Cursor>,
}

impl Capture {
    pub(crate) fn new(chip: &Chip) -> Result<Self> {
        unsafe {
            let duplication = chip.output.DuplicateOutput(&chip.device)?;
            let d = duplication.GetDesc();
            // A turned screen would arrive sideways; not handled yet.
            if d.Rotation.0 > 1 {
                return Err(windows_core::Error::new(
                    windows::Win32::Foundation::E_NOTIMPL,
                    "turned screen",
                ));
            }
            let screen = texture(
                &chip.device,
                (d.ModeDesc.Width, d.ModeDesc.Height),
                d.ModeDesc.Format,
                D3D11_BIND_RENDER_TARGET.0 as u32,
                false,
            )?;
            Ok(Self {
                duplication,
                screen,
                first: true,
            })
        }
    }

    /// Waits up to `ms` for a change. `Ok(None)`: nothing happened.
    /// `DXGI_ERROR_ACCESS_LOST`: open again.
    pub(crate) fn next(&mut self, context: &ID3D11DeviceContext, ms: u32) -> Result<Option<Got>> {
        unsafe {
            let (mut info, mut resource) = (DXGI_OUTDUPL_FRAME_INFO::default(), None);
            if let Err(e) = self
                .duplication
                .AcquireNextFrame(ms, &mut info, &mut resource)
            {
                return if e.code() == DXGI_ERROR_WAIT_TIMEOUT {
                    Ok(None)
                } else {
                    Err(e)
                };
            }
            let got = self.read(context, &info, resource);
            self.duplication.ReleaseFrame()?;
            got.map(Some)
        }
    }

    unsafe fn read(
        &mut self,
        context: &ID3D11DeviceContext,
        info: &DXGI_OUTDUPL_FRAME_INFO,
        resource: Option<IDXGIResource>,
    ) -> Result<Got> {
        unsafe {
            let mut presented_us = None;
            if info.LastPresentTime != 0 || self.first {
                let desktop: ID3D11Texture2D = resource.expect("resource").cast()?;
                context.CopyResource(&self.screen, &desktop);
                presented_us = Some(if info.LastPresentTime != 0 {
                    ticks_to_us(info.LastPresentTime)
                } else {
                    super::now_us()
                });
                self.first = false;
            }
            let mut cursor = None;
            if info.LastMouseUpdateTime != 0 {
                let p = info.PointerPosition;
                let mut c = Cursor {
                    visible: p.Visible.as_bool(),
                    x: p.Position.x,
                    y: p.Position.y,
                    shape: None,
                };
                if info.PointerShapeBufferSize > 0 {
                    let mut bytes = vec![0u8; info.PointerShapeBufferSize as usize];
                    let (mut used, mut s) = (0, DXGI_OUTDUPL_POINTER_SHAPE_INFO::default());
                    self.duplication.GetFramePointerShape(
                        bytes.len() as u32,
                        bytes.as_mut_ptr().cast(),
                        &mut used,
                        &mut s,
                    )?;
                    bytes.truncate(used as usize);
                    c.shape = Some(CursorShape {
                        kind: s.Type,
                        width: s.Width,
                        height: s.Height,
                        pitch: s.Pitch,
                        hot: (s.HotSpot.x, s.HotSpot.y),
                        bytes,
                    });
                }
                cursor = Some(c);
            }
            Ok(Got {
                presented_us,
                cursor,
            })
        }
    }
}
