//! What the engine needs of a computer whose screen is watched. Windows is in [`crate::win`]; tests make their own.

use crate::Frame;

/// One screen, in the computer's own pixels.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct ScreenInfo {
    /// Its number: 0 is the main one, the others follow from left to right, then top to bottom.
    pub screen: u8,
    /// Left edge on the desktop.
    pub x: i32,
    /// Top edge.
    pub y: i32,
    /// Width.
    pub width: u32,
    /// Height.
    pub height: u32,
}

/// What the pointer looks like.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PointerImage {
    /// Pixels.
    pub width: u16,
    /// Pixels.
    pub height: u16,
    /// The point that does the pointing.
    pub hot_x: u16,
    /// The point that does the pointing.
    pub hot_y: u16,
    /// Red, green, blue, solidness; `width` x `height` x 4 bytes.
    pub rgba: Vec<u8>,
}

/// Which of the system's own pointers it is.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub enum PointerLook {
    /// A program draws its own.
    #[default]
    Own,
    /// The arrow.
    Arrow,
    /// The bar for text.
    Text,
    /// The hand.
    Link,
    /// Waiting.
    Busy,
    /// All four ways.
    Move,
    /// Left and right.
    EastWest,
    /// Up and down.
    NorthSouth,
    /// Upper left to lower right.
    Falling,
    /// Lower left to upper right.
    Rising,
    /// The cross.
    Cross,
    /// Not here.
    No,
}

/// News of the pointer on the watched screen.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PointerNews {
    /// The pointing place across the screen: 0 is the left edge, the largest number the right (the contract's
    /// "Position").
    pub x: u32,
    /// The same, down.
    pub y: u32,
    /// Whether it shows on this screen.
    pub visible: bool,
    /// Only when it changed.
    pub image: Option<PointerImage>,
    /// Which one `image` is. Means nothing without it.
    pub look: PointerLook,
}

/// What one look produced.
#[derive(Debug, Default)]
pub struct SourceStep {
    /// Encoded pictures, normally none or one.
    pub frames: Vec<Frame>,
    /// The pointer, when it moved or changed.
    pub pointer: Option<PointerNews>,
}

/// What [`ScreenSource::open`] answers when the person there was asked and did not say yes.
pub const SAID_NO: &str = "The person there did not say yes.";

/// A computer's screens.
pub trait ScreenSource: Send + Sync {
    /// The arrangement now.
    fn screens(&self) -> Vec<ScreenInfo>;
    /// Start capturing one. Called on the thread that will use the result. Errors are plain words.
    fn open(
        &self,
        screen: u8,
        max_width: u32,
        fps: u32,
        bitrate: u32,
    ) -> Result<Box<dyn LiveSource>, String>;
    /// Lock this computer.
    fn lock(&self);
}

/// One screen being captured, used by one thread.
pub trait LiveSource {
    /// The size of the pictures.
    fn size(&self) -> (u32, u32);
    /// H.264 parameter sets, empty until known.
    fn headers(&self) -> Vec<u8>;
    /// Waits up to `wait_ms` for a change. With `picture` false nothing is encoded; the change is in a later picture.
    fn step(&mut self, wait_ms: u32, picture: bool) -> Result<SourceStep, String>;
    /// Bits a second to aim at.
    fn set_bitrate(&mut self, bps: u32);
    /// The next picture must be one a decoder can start from, even if nothing changed.
    fn request_key(&mut self);
    /// Cover the screen from a person there, or uncover it.
    fn hide(&mut self, on: bool) -> Result<(), String>;
    /// Someone at this computer used the way out: end the watch.
    fn taken_back(&self) -> bool;
}

/// The picture size for a screen of this size, no wider than asked: the screen's shape, even numbers.
pub fn fit_size(screen: (u32, u32), max_width: u32) -> (u32, u32) {
    let (sw, sh) = (screen.0.max(1), screen.1.max(1));
    let w = max_width.clamp(64, sw.max(64)) & !1;
    let h = ((u64::from(sh) * u64::from(w) + u64::from(sw) / 2) / u64::from(sw)) as u32;
    (w, h.max(2) & !1)
}

/// Where pixel `p` of `size` is, as the contract says it: its middle.
pub fn fraction(p: i32, size: u32) -> u32 {
    let size = u64::from(size.max(1));
    let p = u64::from(p.max(0) as u32).min(size - 1);
    u32::try_from((2 * p + 1) * (1 << 31) / size).unwrap_or(u32::MAX)
}

/// The pixel a fraction names, counted from the screen's left or top edge.
pub fn pixel(at: u32, size: u32) -> u32 {
    ((u64::from(at) * u64::from(size)) >> 32) as u32
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_pixel_survives_the_way_there_and_back() {
        for size in [1, 640, 1366, 1800, 2880, 7680] {
            for p in [0, 1, size / 3, size - 1] {
                let p = p.min(size - 1);
                assert_eq!(pixel(fraction(p as i32, size), size), p, "{p} of {size}");
            }
        }
    }

    #[test]
    fn pictures_keep_the_screens_shape() {
        assert_eq!(fit_size((2880, 1800), 1920), (1920, 1200));
        assert_eq!(fit_size((2880, 1800), 100_000), (2880, 1800));
        assert_eq!(fit_size((1366, 768), 1001), (1000, 562));
    }
}
