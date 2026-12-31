//! The hardware H.264 encoder, through Media Foundation, set for low delay: no B frames, one picture
//! in flight, bitrate and key frames changeable while it runs.

use std::mem::ManuallyDrop;
use std::sync::mpsc::{Receiver, RecvTimeoutError, channel};
use std::thread::JoinHandle;
use std::time::Duration;

use windows::Win32::Foundation::E_FAIL;
use windows::Win32::Graphics::Direct3D11::{ID3D11Device, ID3D11Texture2D};
use windows::Win32::Media::MediaFoundation::*;
use windows::Win32::System::Com::CoTaskMemFree;
use windows::Win32::System::Variant::{
    VARIANT, VARIANT_0, VARIANT_0_0, VARIANT_0_0_0, VT_BOOL, VT_UI4,
};
use windows_core::{Error, GUID, Interface, PWSTR, Result};

use super::Chip;
use crate::{Frame, annexb};

/// What to ask of the encoder.
#[derive(Debug, Clone, Copy)]
pub struct EncodeSettings {
    /// Picture size.
    pub size: (u32, u32),
    /// Frames per second at most.
    pub fps: u32,
    /// Starting bitrate, bits per second.
    pub bitrate: u32,
}

/// The running encoder.
pub struct Encoder {
    transform: IMFTransform,
    codec: ICodecAPI,
    events: Receiver<u32>,
    waiter: Option<JoinHandle<()>>,
    headers: Vec<u8>,
    wants: u32,
    in_flight: u32,
    ready: Vec<Frame>,
    fps: u32,
    next_id: u32,
    /// Name of the encoder Windows chose.
    pub name: String,
    /// Settings the driver refused, by name.
    pub refused: Vec<&'static str>,
    _manager: IMFDXGIDeviceManager,
}

struct Events(IMFMediaEventGenerator);
// SAFETY: the event generator of an asynchronous transform is free threaded, and is used in the
// multithreaded apartment.
unsafe impl Send for Events {}

fn variant(vt: windows::Win32::System::Variant::VARENUM, value: VARIANT_0_0_0) -> VARIANT {
    VARIANT {
        Anonymous: VARIANT_0 {
            Anonymous: ManuallyDrop::new(VARIANT_0_0 {
                vt,
                Anonymous: value,
                ..Default::default()
            }),
        },
    }
}

fn fail(what: &str) -> Error {
    Error::new(E_FAIL, what)
}

/// The most the encoder may spend over a short while.
fn peak(bps: u32) -> u32 {
    bps.saturating_add(bps / 4)
}

pub(crate) fn pair(a: u32, b: u32) -> u64 {
    (u64::from(a) << 32) | u64::from(b)
}

impl Encoder {
    /// Opens a hardware encoder on the same graphics chip as `chip`.
    pub fn new(chip: &Chip, s: EncodeSettings) -> Result<Self> {
        unsafe {
            let input = MFT_REGISTER_TYPE_INFO {
                guidMajorType: MFMediaType_Video,
                guidSubtype: MFVideoFormat_NV12,
            };
            let output = MFT_REGISTER_TYPE_INFO {
                guidMajorType: MFMediaType_Video,
                guidSubtype: MFVideoFormat_H264,
            };
            let mut wish = None;
            MFCreateAttributes(&mut wish, 1)?;
            let wish = wish.expect("attributes");
            wish.SetBlob(&MFT_ENUM_ADAPTER_LUID, &chip.adapter_luid)?;
            let (mut list, mut n) = (std::ptr::null_mut::<Option<IMFActivate>>(), 0);
            MFTEnum2(
                MFT_CATEGORY_VIDEO_ENCODER,
                MFT_ENUM_FLAG_HARDWARE | MFT_ENUM_FLAG_SORTANDFILTER,
                Some(&input),
                Some(&output),
                &wish,
                &mut list,
                &mut n,
            )?;
            let found: Vec<IMFActivate> =
                (0..n as usize).filter_map(|i| list.add(i).read()).collect();
            CoTaskMemFree(Some(list.cast_const().cast()));
            let activate = found
                .first()
                .ok_or_else(|| fail("no hardware H.264 encoder on this graphics chip"))?;
            let mut text = PWSTR::null();
            let mut len = 0;
            let name = match activate.GetAllocatedString(
                &MFT_FRIENDLY_NAME_Attribute,
                &mut text,
                &mut len,
            ) {
                Ok(()) => {
                    let name = text.to_string().unwrap_or_default();
                    CoTaskMemFree(Some(text.0.cast_const().cast()));
                    name
                }
                Err(_) => "unnamed".into(),
            };

            let transform: IMFTransform = activate.ActivateObject()?;
            transform
                .GetAttributes()?
                .SetUINT32(&MF_TRANSFORM_ASYNC_UNLOCK, 1)?;
            let manager = device_manager(&chip.device)?;
            transform.ProcessMessage(MFT_MESSAGE_SET_D3D_MANAGER, manager.as_raw() as usize)?;
            let codec: ICodecAPI = transform.cast()?;

            let mut refused = Vec::new();
            let mut set = |what: &'static str, key: &GUID, v: VARIANT| {
                if codec.SetValue(key, &v).is_err() {
                    refused.push(what);
                }
            };
            let num = |v: u32| variant(VT_UI4, VARIANT_0_0_0 { ulVal: v });
            let yes = variant(
                VT_BOOL,
                VARIANT_0_0_0 {
                    boolVal: true.into(),
                },
            );
            set("low latency", &CODECAPI_AVLowLatencyMode, yes);
            // Not constant bitrate: on this driver it pads even a still picture to the full rate, and a
            // change of bitrate while running does nothing. Peak constrained does neither.
            set(
                "rate control",
                &CODECAPI_AVEncCommonRateControlMode,
                num(eAVEncCommonRateControlMode_PeakConstrainedVBR.0 as u32),
            );
            set(
                "peak bitrate",
                &CODECAPI_AVEncCommonMaxBitRate,
                num(peak(s.bitrate)),
            );
            set("bitrate", &CODECAPI_AVEncCommonMeanBitRate, num(s.bitrate));
            set(
                "no B frames",
                &CODECAPI_AVEncMPVDefaultBPictureCount,
                num(0),
            );
            // Key frames come on request; this is only the safety net.
            set(
                "key frame spacing",
                &CODECAPI_AVEncMPVGOPSize,
                num(s.fps * 10),
            );

            let kind = MFCreateMediaType()?;
            kind.SetGUID(&MF_MT_MAJOR_TYPE, &MFMediaType_Video)?;
            kind.SetGUID(&MF_MT_SUBTYPE, &MFVideoFormat_H264)?;
            kind.SetUINT32(&MF_MT_AVG_BITRATE, s.bitrate)?;
            kind.SetUINT64(&MF_MT_FRAME_SIZE, pair(s.size.0, s.size.1))?;
            kind.SetUINT64(&MF_MT_FRAME_RATE, pair(s.fps, 1))?;
            kind.SetUINT32(&MF_MT_INTERLACE_MODE, MFVideoInterlace_Progressive.0 as u32)?;
            kind.SetUINT32(&MF_MT_MPEG2_PROFILE, eAVEncH264VProfile_High.0 as u32)?;
            describe_colour(&kind)?;
            transform.SetOutputType(0, &kind, 0)?;

            let raw = MFCreateMediaType()?;
            raw.SetGUID(&MF_MT_MAJOR_TYPE, &MFMediaType_Video)?;
            raw.SetGUID(&MF_MT_SUBTYPE, &MFVideoFormat_NV12)?;
            raw.SetUINT64(&MF_MT_FRAME_SIZE, pair(s.size.0, s.size.1))?;
            raw.SetUINT64(&MF_MT_FRAME_RATE, pair(s.fps, 1))?;
            raw.SetUINT32(&MF_MT_INTERLACE_MODE, MFVideoInterlace_Progressive.0 as u32)?;
            describe_colour(&raw)?;
            transform.SetInputType(0, &raw, 0)?;

            transform.ProcessMessage(MFT_MESSAGE_NOTIFY_BEGIN_STREAMING, 0)?;
            transform.ProcessMessage(MFT_MESSAGE_NOTIFY_START_OF_STREAM, 0)?;

            let source = Events(transform.cast()?);
            let (tx, events) = channel();
            let waiter = std::thread::spawn(move || {
                let source = source;
                // Ends with an error when the transform is shut down.
                while let Ok(e) = source.0.GetEvent(MEDIA_EVENT_GENERATOR_GET_EVENT_FLAGS(0)) {
                    if tx.send(e.GetType().unwrap_or(0)).is_err() {
                        break;
                    }
                }
            });

            Ok(Self {
                transform,
                codec,
                events,
                waiter: Some(waiter),
                headers: Vec::new(),
                wants: 0,
                in_flight: 0,
                ready: Vec::new(),
                fps: s.fps,
                next_id: 0,
                name,
                refused,
                _manager: manager,
            })
        }
    }

    /// The parameter sets, once a picture has been made.
    pub fn headers(&self) -> &[u8] {
        &self.headers
    }

    /// Changes the bitrate of the running stream. On Intel the next frame is then a key frame (seen in the
    /// test), so call it for real changes only; see [`super::LiveScreen::set_bitrate`].
    pub fn set_bitrate(&self, bps: u32) -> Result<()> {
        let mean = variant(VT_UI4, VARIANT_0_0_0 { ulVal: bps });
        let most = variant(VT_UI4, VARIANT_0_0_0 { ulVal: peak(bps) });
        unsafe {
            self.codec
                .SetValue(&CODECAPI_AVEncCommonMaxBitRate, &most)?;
            self.codec.SetValue(&CODECAPI_AVEncCommonMeanBitRate, &mean)
        }
    }

    /// The next frame given to the encoder becomes a key frame.
    pub fn request_key(&self) -> Result<()> {
        let v = variant(VT_UI4, VARIANT_0_0_0 { ulVal: 1 });
        unsafe { self.codec.SetValue(&CODECAPI_AVEncVideoForceKeyFrame, &v) }
    }

    /// Encodes one NV12 texture and waits for it. A driver that holds a picture until the next one
    /// gives it out with a later call.
    pub fn encode(&mut self, picture: &ID3D11Texture2D, capture_us: u64) -> Result<Vec<Frame>> {
        self.submit(picture, capture_us)?;
        self.collect(Duration::from_millis(100))
    }

    /// Pictures that were not finished in the time [`Encoder::encode`] waits. Does not wait.
    pub fn late(&mut self) -> Result<Vec<Frame>> {
        self.collect(Duration::ZERO)
    }

    fn submit(&mut self, picture: &ID3D11Texture2D, capture_us: u64) -> Result<()> {
        let mut early = Vec::new();
        while self.wants == 0 {
            if !self.pump(Duration::from_secs(1), &mut early)? {
                return Err(fail("the encoder stopped asking for pictures"));
            }
        }
        unsafe {
            let buffer = MFCreateDXGISurfaceBuffer(&ID3D11Texture2D::IID, picture, 0, false)?;
            let sample = MFCreateSample()?;
            sample.AddBuffer(&buffer)?;
            sample.SetSampleTime(capture_us as i64 * 10)?;
            sample.SetSampleDuration(10_000_000 / i64::from(self.fps))?;
            self.transform.ProcessInput(0, &sample, 0)?;
        }
        self.wants -= 1;
        self.in_flight += 1;
        self.ready.append(&mut early);
        Ok(())
    }

    /// The finished frames. Waits up to `wait` for the first when none is ready.
    fn collect(&mut self, wait: Duration) -> Result<Vec<Frame>> {
        let mut out = std::mem::take(&mut self.ready);
        while out.is_empty() && self.in_flight > 0 {
            if !self.pump(wait, &mut out)? {
                break;
            }
        }
        Ok(out)
    }

    fn pump(&mut self, wait: Duration, out: &mut Vec<Frame>) -> Result<bool> {
        let event = match self.events.recv_timeout(wait) {
            Ok(e) => e,
            Err(RecvTimeoutError::Timeout) => return Ok(false),
            Err(RecvTimeoutError::Disconnected) => return Err(fail("the encoder's events ended")),
        };
        if event == METransformNeedInput.0 as u32 {
            self.wants += 1;
        } else if event == METransformHaveOutput.0 as u32 {
            self.take(out)?;
        }
        Ok(true)
    }

    fn take(&mut self, out: &mut Vec<Frame>) -> Result<()> {
        unsafe {
            let mut buffers = [MFT_OUTPUT_DATA_BUFFER::default()];
            let mut status = 0;
            let result = self.transform.ProcessOutput(0, &mut buffers, &mut status);
            let sample = ManuallyDrop::take(&mut buffers[0].pSample);
            drop(ManuallyDrop::take(&mut buffers[0].pEvents));
            if let Err(e) = result {
                if e.code() == MF_E_TRANSFORM_STREAM_CHANGE {
                    let kind = self.transform.GetOutputAvailableType(0, 0)?;
                    return self.transform.SetOutputType(0, &kind, 0);
                }
                return Err(e);
            }
            let sample = sample.ok_or_else(|| fail("no sample from the encoder"))?;
            let buffer = sample.ConvertToContiguousBuffer()?;
            let (mut ptr, mut len) = (std::ptr::null_mut(), 0);
            buffer.Lock(&mut ptr, None, Some(&mut len))?;
            let mut data = std::slice::from_raw_parts(ptr, len as usize).to_vec();
            buffer.Unlock()?;
            if self.headers.is_empty() || annexb::has(&data, annexb::SPS) {
                self.read_headers(&data);
            }
            let key = annexb::complete(&mut data, &self.headers);
            let capture_us = sample.GetSampleTime()? as u64 / 10;
            self.in_flight = self.in_flight.saturating_sub(1);
            out.push(Frame {
                id: self.next_id,
                key,
                capture_us,
                data,
            });
            self.next_id = self.next_id.wrapping_add(1);
            Ok(())
        }
    }

    /// Parameter sets: from the stream when it carries them, else from the output type.
    fn read_headers(&mut self, data: &[u8]) {
        let mut h = Vec::new();
        for u in annexb::units(data) {
            if matches!(annexb::kind(u), annexb::SPS | annexb::PPS) {
                h.extend_from_slice(&[0, 0, 0, 1]);
                h.extend_from_slice(u);
            }
        }
        if h.is_empty() {
            unsafe {
                if let Ok(kind) = self.transform.GetOutputCurrentType(0) {
                    let mut blob = [0u8; 256];
                    let mut n = 0;
                    if kind
                        .GetBlob(&MF_MT_MPEG_SEQUENCE_HEADER, &mut blob, Some(&mut n))
                        .is_ok()
                    {
                        h = blob[..n as usize].to_vec();
                    }
                }
            }
        }
        self.headers = h;
    }
}

impl Drop for Encoder {
    fn drop(&mut self) {
        unsafe {
            if let Ok(s) = self.transform.cast::<IMFShutdown>() {
                let _ = s.Shutdown();
            }
        }
        if let Some(w) = self.waiter.take() {
            let _ = w.join();
        }
    }
}

/// Says in the stream what the converter made: BT.709, 16 to 235. Without it a decoder has to guess.
fn describe_colour(kind: &IMFMediaType) -> Result<()> {
    unsafe {
        kind.SetUINT32(&MF_MT_YUV_MATRIX, MFVideoTransferMatrix_BT709.0 as u32)?;
        kind.SetUINT32(&MF_MT_VIDEO_PRIMARIES, MFVideoPrimaries_BT709.0 as u32)?;
        kind.SetUINT32(&MF_MT_TRANSFER_FUNCTION, MFVideoTransFunc_709.0 as u32)?;
        kind.SetUINT32(&MF_MT_VIDEO_NOMINAL_RANGE, MFNominalRange_16_235.0 as u32)
    }
}

pub(crate) fn device_manager(device: &ID3D11Device) -> Result<IMFDXGIDeviceManager> {
    unsafe {
        let (mut token, mut manager) = (0, None);
        MFCreateDXGIDeviceManager(&mut token, &mut manager)?;
        let manager = manager.expect("manager");
        manager.ResetDevice(device, token)?;
        Ok(manager)
    }
}
