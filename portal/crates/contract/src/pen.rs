//! The pen: numbered points, so a stroke can arrive late but never crooked or with a hole in it.

use crate::messages::{HaveLetGo, Pen, PenGone};
use crate::record;
use crate::wire::List;

/// The pen is on the glass. Without it the pen hovers.
pub const TOUCHING: u8 = 1;
/// The side button is down.
pub const BUTTON: u8 = 2;
/// A second side button is down.
pub const BUTTON_2: u8 = 4;
/// The eraser end is used.
pub const ERASER: u8 = 8;
/// The pen reports its lean at this moment. Some report none while hovering: then this is off and tilt is 0.
pub const TILT_KNOWN: u8 = 16;
/// The pen reports how it is turned about its own length.
pub const TWIST_KNOWN: u8 = 32;
const ALL: u8 = 63;

record! {
    /// One moment of the pen.
    #[derive(Copy, Default)]
    Point {
        /// Microseconds since this stream began.
        at_us: u32,
        /// Across the target screen: 0 is the left edge, `u32::MAX` the right. See [`pixel`].
        x: u32,
        /// Down the target screen: 0 is the top edge, `u32::MAX` the bottom.
        y: u32,
        /// 0 to 65535. Always 0 when not touching.
        pressure: u16,
        /// Lean to the left (below 0) or the right (above 0), hundredths of a degree, -9000 to 9000.
        tilt_x: i16,
        /// Lean away from the person (below 0) or towards them (above 0), hundredths of a degree, -9000 to 9000.
        tilt_y: i16,
        /// Turn about its own length, clockwise seen from above, hundredths of a degree, 0 to 35999.
        twist: u16,
        /// The flags above, added together.
        flags: u8,
    }
}

/// The pixel, counted from the screen's left or top edge, that a position falls in.
pub fn pixel(at: u32, size: u32) -> u32 {
    ((u64::from(at) * u64::from(size)) >> 32) as u32
}
impl Point {
    /// Whether the flag is set.
    pub fn is(&self, flag: u8) -> bool {
        self.flags & flag != 0
    }

    fn ok(&self) -> bool {
        self.flags & !ALL == 0
            && (self.is(TOUCHING) || self.pressure == 0)
            && (-9000..=9000).contains(&self.tilt_x)
            && (-9000..=9000).contains(&self.tilt_y)
            && (self.is(TILT_KNOWN) || (self.tilt_x == 0 && self.tilt_y == 0))
            && self.twist < 36000
            && (self.is(TWIST_KNOWN) || self.twist == 0)
    }
}

pub(crate) fn points_ok(m: &Pen) -> bool {
    let p = m.points.as_slice();
    !p.is_empty()
        && p.iter().all(Point::ok)
        && p.windows(2).all(|w| w[0].at_us <= w[1].at_us)
        && m.first.checked_add(p.len() as u64).is_some()
}

/// The receiver's count of one device's pen. Feed it every [`Pen`]; draw only what it gives back.
#[derive(Default)]
pub struct Track {
    now: Option<Now>,
}

struct Now {
    stream: u32,
    /// The number of the point that must come next.
    next: u64,
    at_us: u32,
}

/// What to do with a pen message.
pub enum Take<'a> {
    /// Draw these; they follow on exactly.
    Draw(&'a [Point]),
    /// Points are missing, or time ran backwards: lift the pen where it was, draw nothing, and wait for a new stream.
    Hole,
}

impl Track {
    /// A new stream starts at point 0. Points already drawn are left out, and a hole ends the stream.
    pub fn take<'a>(&mut self, m: &'a Pen) -> Take<'a> {
        let (next, at_us) = match &self.now {
            Some(n) if n.stream == m.stream => (n.next, n.at_us),
            _ => (0, 0),
        };
        let p = m.points.as_slice();
        // What we have already, and what is new. u64::MAX means that this stream has ended.
        let known = next.saturating_sub(m.first).min(p.len() as u64) as usize;
        let new = &p[known..];
        let back = new.first().is_some_and(|p| p.at_us < at_us);
        if m.first > next || next == u64::MAX || back {
            self.now = Some(Now {
                stream: m.stream,
                next: u64::MAX,
                at_us,
            });
            return Take::Hole;
        }
        self.now = Some(Now {
            stream: m.stream,
            next: next + new.len() as u64,
            at_us: new.last().map_or(at_us, |p| p.at_us),
        });
        Take::Draw(new)
    }

    /// The pen left. True when that was the present stream: then lift the pen. The end of an older one means nothing.
    pub fn gone(&mut self, m: &PenGone) -> bool {
        let present = self.now.as_ref().is_some_and(|n| n.stream == m.stream);
        if present {
            self.end();
        }
        present
    }

    /// We let go of the pen: after silence, a lost right or a lost connection. Later points of the stream are holes.
    pub fn end(&mut self) {
        self.now = None;
    }
}

/// The sender's count of its own pen.
#[derive(Clone, Default)]
pub struct Source {
    stream: u32,
    next: u64,
}

impl Source {
    /// The pen comes into range, or a new stream is needed for another reason. Times begin at 0 again.
    pub fn begin(&mut self) {
        self.stream = self.stream.wrapping_add(1);
        self.next = 0;
    }

    /// The next points of this stream.
    pub fn points(&mut self, screen: u8, points: List<Point, 64>) -> Pen {
        let first = self.next;
        self.next += points.as_slice().len() as u64;
        Pen {
            stream: self.stream,
            first,
            screen,
            points,
        }
    }

    /// The pen left.
    pub fn gone(&self) -> PenGone {
        PenGone {
            stream: self.stream,
            points: self.next,
        }
    }

    /// The receiver let go. True when it ended the present stream: then a new one has begun here. News about a stream
    /// that was replaced long ago changes nothing.
    pub fn let_go(&mut self, m: &HaveLetGo) -> bool {
        let present = m.stream == Some(self.stream);
        if present {
            self.begin();
        }
        present
    }
}
