//! Capture, convert, encode. Nothing is encoded and nothing sent while nothing changes.

use windows::Win32::Graphics::Dxgi::DXGI_ERROR_ACCESS_LOST;
use windows_core::Result;

use super::capture::Capture;
use super::convert::{Converter, fit};
use super::{Chip, Cursor, EncodeSettings, Encoder, now_us, open_screen};
use crate::Frame;

/// The picture size wanted.
#[derive(Debug, Clone, Copy)]
pub enum Target {
    /// The screen's own size.
    Native,
    /// This size, the screen fitted inside it.
    Size(u32, u32),
}

/// What one step produced.
#[derive(Default)]
pub struct Step {
    /// Encoded frames, normally none or one.
    pub frames: Vec<Frame>,
    /// The pointer, when it moved or changed.
    pub cursor: Option<Cursor>,
}

/// One live screen.
pub struct LiveScreen {
    /// The graphics chip that captures, converts and encodes.
    pub chip: Chip,
    capture: Option<Capture>,
    converter: Option<Converter>,
    /// The encoder.
    pub encoder: Encoder,
    /// Picture size being encoded.
    pub size: (u32, u32),
    bitrate: u32,
    key_wanted: bool,
    /// The screen changed and the change is not encoded yet.
    dirty: bool,
    /// Wait this long before encoding. Only for proving that the ruler sees a delay.
    pub test_delay: std::time::Duration,
}

impl LiveScreen {
    /// Opens screen number `screen`.
    pub fn new(screen: u32, target: Target, fps: u32, bitrate: u32) -> Result<Self> {
        let chip = open_screen(screen)?;
        let size = match target {
            Target::Native => (chip.size.0 & !1, chip.size.1 & !1),
            Target::Size(w, h) => (w, h),
        };
        let encoder = Encoder::new(&chip, EncodeSettings { size, fps, bitrate })?;
        let mut s = Self {
            chip,
            capture: None,
            converter: None,
            encoder,
            size,
            bitrate,
            key_wanted: false,
            dirty: false,
            test_delay: Default::default(),
        };
        s.open()?;
        Ok(s)
    }

    fn open(&mut self) -> Result<()> {
        let capture = Capture::new(&self.chip)?;
        self.converter = Some(Converter::new(&self.chip, &capture.screen, self.size)?);
        self.capture = Some(capture);
        Ok(())
    }

    /// Follows the link ([`crate::rate`]). Changes under a sixth are not passed to the encoder, because
    /// each change costs a key frame.
    pub fn set_bitrate(&mut self, bps: u32) -> Result<()> {
        if bps.abs_diff(self.bitrate) >= self.bitrate / 6 {
            self.encoder.set_bitrate(bps)?;
            self.bitrate = bps;
        }
        Ok(())
    }

    /// Where a screen point lands in the encoded picture.
    pub fn place(&self, x: i32, y: i32) -> (u32, u32) {
        let (ox, oy, w, h) = fit(self.chip.size, self.size);
        let (x, y) = (
            (x - self.chip.origin.0).max(0) as u32,
            (y - self.chip.origin.1).max(0) as u32,
        );
        (ox + x * w / self.chip.size.0, oy + y * h / self.chip.size.1)
    }

    /// The far side needs to start again: the next step sends a key frame, even if nothing changed.
    pub fn request_key(&mut self) {
        self.key_wanted = true;
    }

    /// Waits up to `ms` for a change. An error is worth a later retry: after a lock or a mode change the
    /// capture is opened again by the next call.
    pub fn step(&mut self, ms: u32) -> Result<Step> {
        self.step_when(ms, true)
    }

    /// As [`LiveScreen::step`]; with `picture` false the pointer is read and changes are remembered, but nothing is
    /// encoded: for when the link cannot take another picture yet. What changed meanwhile is in the next one.
    pub fn step_when(&mut self, ms: u32, picture: bool) -> Result<Step> {
        if self.capture.is_none() {
            self.open()?;
            self.key_wanted = true;
        }
        let mut step = Step::default();
        let ms = if picture && (self.key_wanted || self.dirty) {
            0
        } else {
            ms
        };
        let got = match self
            .capture
            .as_mut()
            .expect("open")
            .next(&self.chip.context, ms)
        {
            Ok(g) => g,
            Err(e) => {
                self.capture = None;
                self.converter = None;
                return if e.code() == DXGI_ERROR_ACCESS_LOST {
                    Ok(step)
                } else {
                    Err(e)
                };
            }
        };
        let mut presented = None;
        if let Some(g) = got {
            step.cursor = g.cursor;
            presented = g.presented_us;
        }
        if !picture {
            self.dirty |= presented.is_some();
            return Ok(step);
        }
        let changed = std::mem::take(&mut self.dirty).then(now_us);
        let converter = self.converter.as_mut().expect("open");
        let (picture, at) = match presented.or(changed) {
            Some(t) => (converter.run()?, t),
            None if self.key_wanted => (converter.last(), now_us()),
            None => return Ok(step),
        };
        if self.key_wanted {
            self.encoder.request_key()?;
            self.key_wanted = false;
        }
        std::thread::sleep(self.test_delay);
        step.frames = self.encoder.encode(&picture, at)?;
        Ok(step)
    }
}
