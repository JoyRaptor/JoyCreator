//! This computer's screens, as the engine watches them. In a dry run the picture is real (a test needs one),
//! but the screen is never covered or locked: that is only written down.

use joyportal_screen::{LiveSource, ScreenInfo, ScreenSource, SourceStep};
use std::sync::Arc;

pub type Log = Arc<dyn Fn(&str) + Send + Sync>;

pub struct DryScreens {
    pub real: Arc<dyn ScreenSource>,
    pub log: Log,
}

struct DryLive {
    real: Box<dyn LiveSource>,
    log: Log,
}

impl ScreenSource for DryScreens {
    fn screens(&self) -> Vec<ScreenInfo> {
        self.real.screens()
    }
    fn open(
        &self,
        screen: u8,
        max_width: u32,
        fps: u32,
        bitrate: u32,
    ) -> Result<Box<dyn LiveSource>, String> {
        Ok(Box::new(DryLive {
            real: self.real.open(screen, max_width, fps, bitrate)?,
            log: self.log.clone(),
        }))
    }
    fn lock(&self) {
        (self.log)("lock");
    }
}

impl LiveSource for DryLive {
    fn size(&self) -> (u32, u32) {
        self.real.size()
    }
    fn headers(&self) -> Vec<u8> {
        self.real.headers()
    }
    fn step(&mut self, wait_ms: u32, picture: bool) -> Result<SourceStep, String> {
        self.real.step(wait_ms, picture)
    }
    fn set_bitrate(&mut self, bps: u32) {
        self.real.set_bitrate(bps);
    }
    fn request_key(&mut self) {
        self.real.request_key();
    }
    fn hide(&mut self, on: bool) -> Result<(), String> {
        (self.log)(if on { "hide" } else { "unhide" });
        Ok(())
    }
    fn taken_back(&self) -> bool {
        self.real.taken_back()
    }
}
