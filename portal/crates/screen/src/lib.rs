//! The live screen (contract lane 3).
//!
//! The pure pieces ([`annexb`], [`chunk`], [`queue`], [`rate`]) build everywhere and are tested.
//! Everything that touches Windows is in [`win`], the only place with `unsafe`.

pub mod annexb;
pub mod chunk;
pub mod pace;
pub mod pointer;
pub mod queue;
pub mod rate;
pub mod source;
pub mod stats;
#[cfg(windows)]
pub mod win;

pub use source::{LiveSource, PointerImage, PointerLook, PointerNews, SAID_NO, ScreenInfo, ScreenSource, SourceStep};

/// One encoded picture: an Annex B access unit.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Frame {
    /// Counts up by one for every encoded frame.
    pub id: u32,
    /// True when decoding can start here (it then carries its parameter sets).
    pub key: bool,
    /// When the picture was captured, microseconds on the sender's clock.
    pub capture_us: u64,
    /// The bytes, with start codes.
    pub data: Vec<u8>,
}
