//! BGRA to NV12 and scaling, on the graphics chip's video processor.

use std::mem::ManuallyDrop;

use windows::Win32::Foundation::RECT;
use windows::Win32::Graphics::Direct3D11::*;
use windows::Win32::Graphics::Dxgi::Common::*;
use windows_core::{Interface, Result};

use super::{Chip, texture};

/// Encoder input textures in turn, so one still held by the encoder is not written over.
const RING: usize = 4;

pub(crate) struct Converter {
    context: ID3D11VideoContext,
    processor: ID3D11VideoProcessor,
    input: ID3D11VideoProcessorInputView,
    ring: Vec<(ID3D11Texture2D, ID3D11VideoProcessorOutputView)>,
    next: usize,
}

/// Where the screen lands inside the output: as large as fits, centred, even numbers.
pub(crate) fn fit(screen: (u32, u32), out: (u32, u32)) -> (u32, u32, u32, u32) {
    let (sw, sh, ow, oh) = (screen.0 as u64, screen.1 as u64, out.0 as u64, out.1 as u64);
    let (w, h) = if sw * oh >= sh * ow {
        (ow, sh * ow / sw)
    } else {
        (sw * oh / sh, oh)
    };
    let (w, h) = (w as u32 & !1, h as u32 & !1);
    (((out.0 - w) / 2) & !1, ((out.1 - h) / 2) & !1, w, h)
}

impl Converter {
    pub(crate) fn new(chip: &Chip, source: &ID3D11Texture2D, out: (u32, u32)) -> Result<Self> {
        unsafe {
            let device: ID3D11VideoDevice = chip.device.cast()?;
            let context: ID3D11VideoContext = chip.context.cast()?;
            let content = D3D11_VIDEO_PROCESSOR_CONTENT_DESC {
                InputFrameFormat: D3D11_VIDEO_FRAME_FORMAT_PROGRESSIVE,
                InputWidth: chip.size.0,
                InputHeight: chip.size.1,
                OutputWidth: out.0,
                OutputHeight: out.1,
                Usage: D3D11_VIDEO_USAGE_OPTIMAL_SPEED,
                ..Default::default()
            };
            let en = device.CreateVideoProcessorEnumerator(&content)?;
            let processor = device.CreateVideoProcessor(&en, 0)?;
            let idesc = D3D11_VIDEO_PROCESSOR_INPUT_VIEW_DESC {
                ViewDimension: D3D11_VPIV_DIMENSION_TEXTURE2D,
                ..Default::default()
            };
            let mut input = None;
            device.CreateVideoProcessorInputView(source, &en, &idesc, Some(&mut input))?;
            let odesc = D3D11_VIDEO_PROCESSOR_OUTPUT_VIEW_DESC {
                ViewDimension: D3D11_VPOV_DIMENSION_TEXTURE2D,
                ..Default::default()
            };
            let mut ring = Vec::new();
            for _ in 0..RING {
                let t = texture(
                    &chip.device,
                    out,
                    DXGI_FORMAT_NV12,
                    D3D11_BIND_RENDER_TARGET.0 as u32,
                    false,
                )?;
                let mut v = None;
                device.CreateVideoProcessorOutputView(&t, &en, &odesc, Some(&mut v))?;
                ring.push((t, v.expect("view")));
            }
            let (x, y, w, h) = fit(chip.size, out);
            let dest = RECT {
                left: x as i32,
                top: y as i32,
                right: (x + w) as i32,
                bottom: (y + h) as i32,
            };
            context.VideoProcessorSetStreamDestRect(&processor, 0, true, Some(&dest));
            // In: full range RGB. Out: BT.709, 16 to 235 (bit 2: 709; bits 4-5: nominal range 1).
            let rgb = D3D11_VIDEO_PROCESSOR_COLOR_SPACE { _bitfield: 0 };
            let yuv = D3D11_VIDEO_PROCESSOR_COLOR_SPACE {
                _bitfield: (1 << 2) | (1 << 4),
            };
            context.VideoProcessorSetStreamColorSpace(&processor, 0, &rgb);
            context.VideoProcessorSetOutputColorSpace(&processor, &yuv);
            context.VideoProcessorSetStreamAutoProcessingMode(&processor, 0, false);
            Ok(Self {
                context,
                processor,
                input: input.expect("view"),
                ring,
                next: 0,
            })
        }
    }

    /// Converts the current screen copy and returns the NV12 texture.
    pub(crate) fn run(&mut self) -> Result<ID3D11Texture2D> {
        let (t, view) = &self.ring[self.next];
        self.next = (self.next + 1) % RING;
        let mut stream = D3D11_VIDEO_PROCESSOR_STREAM {
            Enable: true.into(),
            pInputSurface: ManuallyDrop::new(Some(self.input.clone())),
            ..Default::default()
        };
        let r = unsafe {
            self.context
                .VideoProcessorBlt(&self.processor, view, 0, std::slice::from_ref(&stream))
        };
        unsafe { ManuallyDrop::drop(&mut stream.pInputSurface) };
        r.map(|()| t.clone())
    }

    /// The newest converted picture, for a key frame when nothing changes.
    pub(crate) fn last(&self) -> ID3D11Texture2D {
        self.ring[(self.next + RING - 1) % RING].0.clone()
    }
}
