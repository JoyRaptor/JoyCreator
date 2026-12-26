//! Windows' own H.264 decoder, on the graphics chip. Only to check the pictures and time them: the real
//! far side is Android's MediaCodec.

use std::mem::ManuallyDrop;

use windows::Win32::Foundation::E_FAIL;
use windows::Win32::Graphics::Direct3D11::*;
use windows::Win32::Graphics::Dxgi::Common::DXGI_FORMAT_NV12;
use windows::Win32::Media::MediaFoundation::*;
use windows::Win32::System::Com::{CLSCTX_INPROC_SERVER, CoCreateInstance};
use windows_core::{Error, Interface, Result};

use super::encoder::{device_manager, pair};
use super::{Chip, texture};

/// A decoded picture, still on the graphics chip.
pub struct Decoded {
    texture: ID3D11Texture2D,
    index: u32,
    /// The capture time that went in with the frame.
    pub capture_us: u64,
}

/// The decoder.
pub struct Decoder {
    transform: IMFTransform,
    context: ID3D11DeviceContext,
    probe: ID3D11Texture2D,
    _manager: IMFDXGIDeviceManager,
}

impl Decoder {
    /// For a stream of this size.
    pub fn new(chip: &Chip, size: (u32, u32)) -> Result<Self> {
        unsafe {
            let transform: IMFTransform =
                CoCreateInstance(&CLSID_MSH264DecoderMFT, None, CLSCTX_INPROC_SERVER)?;
            transform.GetAttributes()?.SetUINT32(&MF_LOW_LATENCY, 1)?;
            let manager = device_manager(&chip.device)?;
            transform.ProcessMessage(MFT_MESSAGE_SET_D3D_MANAGER, manager.as_raw() as usize)?;
            let kind = MFCreateMediaType()?;
            kind.SetGUID(&MF_MT_MAJOR_TYPE, &MFMediaType_Video)?;
            kind.SetGUID(&MF_MT_SUBTYPE, &MFVideoFormat_H264)?;
            kind.SetUINT64(&MF_MT_FRAME_SIZE, pair(size.0, size.1))?;
            transform.SetInputType(0, &kind, 0)?;
            choose_nv12(&transform)?;
            let probe = texture(&chip.device, (16, 16), DXGI_FORMAT_NV12, 0, true)?;
            Ok(Self {
                transform,
                context: chip.context.clone(),
                probe,
                _manager: manager,
            })
        }
    }

    /// Takes one access unit and returns the pictures that are ready.
    pub fn decode(&mut self, data: &[u8], capture_us: u64) -> Result<Vec<Decoded>> {
        unsafe {
            let buffer = MFCreateMemoryBuffer(data.len() as u32)?;
            let mut ptr = std::ptr::null_mut();
            buffer.Lock(&mut ptr, None, None)?;
            std::ptr::copy_nonoverlapping(data.as_ptr(), ptr, data.len());
            buffer.Unlock()?;
            buffer.SetCurrentLength(data.len() as u32)?;
            let sample = MFCreateSample()?;
            sample.AddBuffer(&buffer)?;
            sample.SetSampleTime(capture_us as i64 * 10)?;
            self.transform.ProcessInput(0, &sample, 0)?;

            let mut out = Vec::new();
            loop {
                let mut buffers = [MFT_OUTPUT_DATA_BUFFER::default()];
                let mut status = 0;
                let result = self.transform.ProcessOutput(0, &mut buffers, &mut status);
                let sample = ManuallyDrop::take(&mut buffers[0].pSample);
                drop(ManuallyDrop::take(&mut buffers[0].pEvents));
                match result {
                    Ok(()) => {
                        let sample = sample
                            .ok_or_else(|| Error::new(E_FAIL, "the decoder gave no sample"))?;
                        let surface: IMFDXGIBuffer = sample.GetBufferByIndex(0)?.cast()?;
                        let mut raw = std::ptr::null_mut();
                        surface.GetResource(&ID3D11Texture2D::IID, &mut raw)?;
                        out.push(Decoded {
                            texture: ID3D11Texture2D::from_raw(raw),
                            index: surface.GetSubresourceIndex()?,
                            capture_us: sample.GetSampleTime()? as u64 / 10,
                        });
                    }
                    Err(e) if e.code() == MF_E_TRANSFORM_NEED_MORE_INPUT => return Ok(out),
                    Err(e) if e.code() == MF_E_TRANSFORM_STREAM_CHANGE => {
                        choose_nv12(&self.transform)?
                    }
                    Err(e) => return Err(e),
                }
            }
        }
    }

    /// The colour (Y, U, V) at a point, read back from the graphics chip.
    pub fn pixel(&self, d: &Decoded, x: u32, y: u32) -> Result<[u8; 3]> {
        unsafe {
            let (x, y) = (x & !15, y & !15);
            let area = D3D11_BOX {
                left: x,
                top: y,
                front: 0,
                right: x + 16,
                bottom: y + 16,
                back: 1,
            };
            self.context.CopySubresourceRegion(
                &self.probe,
                0,
                0,
                0,
                0,
                &d.texture,
                d.index,
                Some(&area),
            );
            let mut m = D3D11_MAPPED_SUBRESOURCE::default();
            self.context
                .Map(&self.probe, 0, D3D11_MAP_READ, 0, Some(&mut m))?;
            let base = m.pData.cast::<u8>();
            let pitch = m.RowPitch as usize;
            let luma = *base.add(pitch * 8 + 8);
            let uv = base.add(pitch * 16 + pitch * 4 + 8);
            let out = [luma, *uv, *uv.add(1)];
            self.context.Unmap(&self.probe, 0);
            Ok(out)
        }
    }
}

fn choose_nv12(t: &IMFTransform) -> Result<()> {
    unsafe {
        for i in 0.. {
            let kind = t.GetOutputAvailableType(0, i)?;
            if kind.GetGUID(&MF_MT_SUBTYPE)? == MFVideoFormat_NV12 {
                return t.SetOutputType(0, &kind, 0);
            }
        }
        unreachable!()
    }
}
