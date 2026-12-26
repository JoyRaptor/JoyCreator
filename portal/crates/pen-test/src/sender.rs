//! Contract pen messages in, pen movements out. It never leaves the pen down: it lifts when the stream ends, has a hole,
//! falls silent, is refused, reaches a place it may not draw, or when the sender is dropped.

use std::time::{Duration, Instant};

use joyportal_contract::Message;
use joyportal_contract::pen::{
    BUTTON, BUTTON_2, ERASER, Point, TILT_KNOWN, TOUCHING, TWIST_KNOWN, Take, Track,
};

/// Windows cancels an injected pen that is not repeated for a while, so a still pen is repeated this often.
pub const REPEAT: Duration = Duration::from_millis(50);
/// The contract's limit: nothing heard for this long while the pen is held, and it is let go.
pub const SILENT: Duration = Duration::from_secs(3);

/// One screen in real pixels.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Screen {
    /// Left edge.
    pub left: i32,
    /// Top edge.
    pub top: i32,
    /// Width.
    pub width: u32,
    /// Height.
    pub height: u32,
}

/// From 0..=u32::MAX to a pixel 0..size. The whole range is shared out evenly, so MAX is the last pixel.
pub fn to_pixel(v: u32, size: u32) -> i32 {
    ((v as u64 * size as u64) >> 32) as i32
}

/// The middle of a pixel, as the contract writes it.
pub fn from_pixel(p: i32, size: u32) -> u32 {
    let p = p.clamp(0, size as i32 - 1) as u64;
    (((2 * p + 1) << 32) / (2 * size as u64)) as u32
}

/// Windows has 1,024 steps, the contract 65,535.
pub fn to_windows_pressure(p: u16) -> u32 {
    (p as u32 * 1024 + 32767) / 65535
}

/// And back.
pub fn from_windows_pressure(p: u32) -> u16 {
    ((p.min(1024) * 65535 + 512) / 1024) as u16
}

/// What the pen does.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Phase {
    /// Above the glass.
    Hover,
    /// Touches.
    Down,
    /// Moves on the glass.
    Move,
    /// Lifts, still near.
    Up,
    /// Out of range.
    Leave,
}

/// One movement, in the units of Windows.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Frame {
    /// What it does.
    pub phase: Phase,
    /// Pixel across, over all screens.
    pub x: i32,
    /// Pixel down.
    pub y: i32,
    /// 0 to 1024.
    pub pressure: u32,
    /// Whole degrees, if known.
    pub tilt: Option<(i32, i32)>,
    /// Whole degrees, if known.
    pub twist: Option<u32>,
    /// A side button.
    pub button: bool,
    /// The eraser end.
    pub eraser: bool,
}

/// Where the movements go: Windows, or a stand-in for tests.
pub trait Glass {
    /// Makes the movement, or says the error number.
    fn put(&mut self, f: &Frame) -> Result<(), u32>;
    /// Drops the pen altogether, when lifting it failed.
    fn reset(&mut self);
    /// Whether drawing is allowed at this pixel right now.
    fn clear(&mut self, x: i32, y: i32) -> bool;
}

/// Why the pen was lifted early.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Why {
    /// Points were missing.
    Hole,
    /// The wanted window is not in front, or not under the point.
    NotClear,
    /// Windows refused, with its error number.
    Refused(u32),
    /// There is no such screen.
    NoScreen,
    /// Nothing was heard for too long.
    Silent,
}

/// Takes the contract's pen messages and moves the pen.
pub struct Sender<G: Glass> {
    glass: G,
    screens: Vec<Screen>,
    track: Track,
    stream: Option<u32>,
    dead: Option<Why>,
    now: Option<Frame>,
    down: bool,
    heard: Instant,
    put_at: Instant,
}

impl<G: Glass> Sender<G> {
    /// `screens` in the order of the contract's screen numbers.
    pub fn new(glass: G, screens: Vec<Screen>) -> Self {
        let t = Instant::now();
        Sender {
            glass,
            screens,
            track: Track::default(),
            stream: None,
            dead: None,
            now: None,
            down: false,
            heard: t,
            put_at: t,
        }
    }

    /// One message. After an early lift, the rest of that stream is not drawn.
    pub fn take(&mut self, m: &Message) -> Result<(), Why> {
        match m {
            Message::Pen(p) => {
                self.heard = Instant::now();
                if self.stream != Some(p.stream) {
                    self.gone();
                    self.stream = Some(p.stream);
                    self.dead = None;
                }
                let points = match self.track.take(p) {
                    Take::Draw(d) => d,
                    Take::Hole => return self.stop(Why::Hole),
                };
                if let Some(why) = self.dead {
                    return Err(why);
                }
                let Some(&screen) = self.screens.get(p.screen as usize) else {
                    return self.stop(Why::NoScreen);
                };
                for q in points {
                    if let Err(why) = self.step(q, screen) {
                        return self.stop(why);
                    }
                }
            }
            Message::PenGone(_) => {
                self.gone();
                self.track.end();
                self.stream = None;
            }
            _ => {}
        }
        Ok(())
    }

    /// Call at least every 20 ms: repeats a still pen, and lifts one whose device fell silent.
    pub fn tick(&mut self) -> Result<(), Why> {
        let Some(mut f) = self.now else { return Ok(()) };
        if self.heard.elapsed() > SILENT {
            return self.stop(Why::Silent);
        }
        if self.put_at.elapsed() >= REPEAT {
            if !self.glass.clear(f.x, f.y) {
                return self.stop(Why::NotClear);
            }
            f.phase = if self.down { Phase::Move } else { Phase::Hover };
            if let Err(why) = self.put(f) {
                return self.stop(why);
            }
        }
        Ok(())
    }

    /// The other device is still there, though its pen is still: the contract's `Ping`.
    pub fn alive(&mut self) {
        self.heard = Instant::now();
    }

    /// Where the movements go.
    pub fn glass(&mut self) -> &mut G {
        &mut self.glass
    }

    /// Whether the pen is on the glass.
    pub fn is_down(&self) -> bool {
        self.down
    }

    /// Lifts the pen and takes it away.
    pub fn gone(&mut self) {
        let Some(mut f) = self.now.take() else { return };
        f.pressure = 0;
        let mut ok = true;
        if std::mem::take(&mut self.down) {
            f.phase = Phase::Up;
            ok = self.glass.put(&f).is_ok();
        }
        f.phase = Phase::Leave;
        ok &= self.glass.put(&f).is_ok();
        if !ok {
            self.glass.reset();
        }
    }

    fn stop(&mut self, why: Why) -> Result<(), Why> {
        self.gone();
        self.dead = Some(why);
        Err(why)
    }

    fn step(&mut self, q: &Point, s: Screen) -> Result<(), Why> {
        let touching = q.is(TOUCHING);
        let degrees = |h: i16| (h as f32 / 100.0).round() as i32;
        let f = Frame {
            phase: Phase::Hover,
            x: s.left + to_pixel(q.x, s.width),
            y: s.top + to_pixel(q.y, s.height),
            pressure: 0,
            tilt: q
                .is(TILT_KNOWN)
                .then(|| (degrees(q.tilt_x), degrees(q.tilt_y))),
            twist: q.is(TWIST_KNOWN).then(|| (q.twist as u32 + 50) / 100 % 360),
            button: q.is(BUTTON) || q.is(BUTTON_2),
            eraser: q.is(ERASER),
        };
        if !self.glass.clear(f.x, f.y) {
            if touching || self.down {
                return Err(Why::NotClear);
            }
            self.gone(); // Only passing over: come back when it is over the right window again.
            return Ok(());
        }
        // A real pen must leave before it can come back with its other end.
        if self.now.is_some_and(|n| n.eraser != f.eraser) {
            self.gone();
        }
        if self.down && !touching {
            // Lift where it was, so that no last bit of line is drawn on the way to the hover point.
            let old = self.now.unwrap_or(f);
            self.down = false;
            self.put(Frame {
                phase: Phase::Up,
                pressure: 0,
                ..old
            })?;
        }
        if !touching || self.now.is_none() {
            self.put(f)?;
        }
        if touching {
            let phase = if self.down { Phase::Move } else { Phase::Down };
            self.down = true;
            self.put(Frame {
                phase,
                pressure: to_windows_pressure(q.pressure),
                ..f
            })?;
        }
        Ok(())
    }

    fn put(&mut self, f: Frame) -> Result<(), Why> {
        self.now = Some(f);
        self.put_at = Instant::now();
        self.glass.put(&f).map_err(Why::Refused)
    }
}

impl<G: Glass> Drop for Sender<G> {
    fn drop(&mut self) {
        self.gone();
    }
}
