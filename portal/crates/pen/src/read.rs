//! The sending side: what a real pen does on our own window, into contract messages. Pure; the Windows messages are
//! read by [`crate::win::read`].

use joyportal_contract::messages::{Pen, PenGone};
use joyportal_contract::pen::{BUTTON, ERASER, Point, Source, TILT_KNOWN, TOUCHING, TWIST_KNOWN};
use joyportal_contract::wire::List;

use crate::sum;

/// Windows' pointer and pen flags used here.
pub mod flag {
    /// Near the glass.
    pub const IN_RANGE: u32 = 0x2;
    /// On the glass.
    pub const IN_CONTACT: u32 = 0x4;
    /// The pointer was cancelled.
    pub const CANCELED: u32 = 0x8000;
    /// Lifting.
    pub const UP: u32 = 0x40000;
    /// Pen: side button.
    pub const BARREL: u32 = 1;
    /// Pen: turned upside down.
    pub const INVERTED: u32 = 2;
    /// Pen: the eraser touches.
    pub const ERASER: u32 = 4;
    /// Mask: pressure is real.
    pub const MASK_PRESSURE: u32 = 1;
    /// Mask: turn is real.
    pub const MASK_ROTATION: u32 = 2;
    /// Mask: lean across is real.
    pub const MASK_TILT_X: u32 = 4;
    /// Mask: lean down is real.
    pub const MASK_TILT_Y: u32 = 8;
}

/// One report of a pen, in Windows' units.
#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct Raw {
    /// `POINTER_FLAG_` bits.
    pub flags: u32,
    /// `PEN_FLAG_` bits.
    pub pen_flags: u32,
    /// `PEN_MASK_` bits.
    pub mask: u32,
    /// 0 to 1024.
    pub pressure: u32,
    /// Degrees.
    pub tilt: (i32, i32),
    /// Degrees.
    pub twist: u32,
    /// Desktop pixel across, with a fraction where the pen is finer than the screen.
    pub x: f64,
    /// Desktop pixel down.
    pub y: f64,
    /// Windows' time for it, in microseconds.
    pub at_us: u64,
}

/// Where on our window the far screen is shown, in desktop pixels, and which far screen it is.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct View {
    /// Left edge.
    pub left: f64,
    /// Top edge.
    pub top: f64,
    /// Width.
    pub width: f64,
    /// Height.
    pub height: f64,
    /// The far screen's number.
    pub screen: u8,
}

/// What to send, in this order.
#[derive(PartialEq)]
pub enum Sent {
    /// Points.
    Pen(Pen),
    /// The stream ended.
    Gone(PenGone),
}

/// Begin a new stream, at a moment without touch, before the 32-bit time runs out (about 71 minutes).
const RENEW_US: u64 = 60 * 60 * 1_000_000;

/// Turns reports into messages. Every report becomes a point; none is dropped to catch up.
#[derive(Default)]
pub struct Reader {
    source: Source,
    /// The time of the present stream's start, the last point's time, and the far screen.
    open: Option<(u64, u32, u8)>,
    waiting: Vec<Point>,
    /// Whether the last point handed out was touching.
    was_down: bool,
    /// The pen came down outside the view: ignore it until it lifts.
    not_ours: bool,
}

impl Reader {
    /// The reports of one Windows message, oldest first.
    pub fn take(&mut self, reports: &[Raw], view: View) -> Vec<Sent> {
        let mut out = Vec::new();
        for r in reports {
            self.one(r, view, &mut out);
        }
        self.flush(&mut out);
        out
    }

    /// The pen is gone: it left the window, the window lost it, or the window is closing.
    pub fn leave(&mut self) -> Vec<Sent> {
        let mut out = Vec::new();
        self.close(&mut out);
        self.not_ours = false;
        out
    }

    /// The other side let go of this stream (`HaveLetGo`): the next report begins a new one.
    pub fn restart(&mut self) {
        self.waiting.clear();
        self.open = None;
    }

    fn one(&mut self, r: &Raw, v: View, out: &mut Vec<Sent>) {
        let near = r.flags & (flag::IN_RANGE | flag::UP) != 0;
        if !near || r.flags & flag::CANCELED != 0 {
            self.close(out);
            self.not_ours = false;
            return;
        }
        let touching = r.flags & flag::IN_CONTACT != 0;
        let (dx, dy) = (r.x - v.left, r.y - v.top);
        let inside = dx >= 0.0 && dy >= 0.0 && dx < v.width && dy < v.height;
        let held = self.waiting.last().map(|p| p.flags & TOUCHING != 0);
        let was_down = held.unwrap_or(self.was_down);
        if !touching {
            self.not_ours = false;
        }
        if self.not_ours {
            return;
        }
        if !inside && !was_down {
            // A line that starts outside is not drawn; a hover that leaves ends the stream.
            self.not_ours = touching;
            self.close(out);
            return;
        }
        if let Some((start, _, screen)) = self.open
            && (screen != v.screen
                || (!touching && !was_down && r.at_us.saturating_sub(start) > RENEW_US))
        {
            self.close(out);
        }
        let (start, last, _) = *self.open.get_or_insert_with(|| {
            self.source.begin();
            (r.at_us, 0, v.screen)
        });
        let at_us = r.at_us.saturating_sub(start).min(u64::from(u32::MAX)) as u32;
        let at_us = at_us.max(last); // Never backwards.
        self.open = Some((start, at_us, v.screen));

        let mut flags = 0;
        let mut p = Point {
            at_us,
            x: sum::to_contract(dx, v.width),
            y: sum::to_contract(dy, v.height),
            ..Default::default()
        };
        if touching {
            flags |= TOUCHING;
            // A pen that cannot feel pressure draws at half strength.
            p.pressure = if r.mask & flag::MASK_PRESSURE != 0 {
                sum::pressure_from_windows(r.pressure)
            } else {
                32768
            };
        }
        if r.pen_flags & flag::BARREL != 0 {
            flags |= BUTTON;
        }
        if r.pen_flags & (flag::INVERTED | flag::ERASER) != 0 {
            flags |= ERASER;
        }
        if r.mask & (flag::MASK_TILT_X | flag::MASK_TILT_Y) != 0 {
            flags |= TILT_KNOWN;
            p.tilt_x = sum::tilt_from_windows(r.tilt.0);
            p.tilt_y = sum::tilt_from_windows(r.tilt.1);
        }
        if r.mask & flag::MASK_ROTATION != 0 {
            flags |= TWIST_KNOWN;
            p.twist = sum::twist_from_windows(r.twist);
        }
        p.flags = flags;
        self.waiting.push(p);
        if self.waiting.len() == 64 {
            self.flush(out);
        }
    }

    fn flush(&mut self, out: &mut Vec<Sent>) {
        let Some(last) = self.waiting.last() else {
            return;
        };
        self.was_down = last.flags & TOUCHING != 0;
        let screen = self.open.map_or(0, |o| o.2);
        if let Ok(list) = List::new(std::mem::take(&mut self.waiting)) {
            out.push(Sent::Pen(self.source.points(screen, list)));
        }
    }

    fn close(&mut self, out: &mut Vec<Sent>) {
        self.flush(out);
        self.was_down = false;
        if self.open.take().is_some() {
            out.push(Sent::Gone(self.source.gone()));
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const VIEW: View = View {
        left: -500.0,
        top: 100.0,
        width: 1000.0,
        height: 500.0,
        screen: 2,
    };

    fn raw(x: f64, flags: u32, at_us: u64) -> Raw {
        Raw {
            flags,
            mask: flag::MASK_PRESSURE | flag::MASK_TILT_X | flag::MASK_TILT_Y,
            pressure: 512,
            tilt: (-30, 45),
            x,
            y: 350.0,
            at_us,
            ..Default::default()
        }
    }
    const HOVER: u32 = flag::IN_RANGE;
    const DOWN: u32 = flag::IN_RANGE | flag::IN_CONTACT;

    fn points(out: &[Sent]) -> Vec<Point> {
        out.iter()
            .filter_map(|s| match s {
                Sent::Pen(p) => Some(p.points.as_slice().to_vec()),
                Sent::Gone(_) => None,
            })
            .flatten()
            .collect()
    }

    #[test]
    fn units_become_the_contracts() {
        let mut r = Reader::default();
        let out = r.take(&[raw(0.0, DOWN, 7_000)], VIEW);
        let p = points(&out)[0];
        assert_eq!((p.x, p.y), (1 << 31, 1 << 31));
        assert_eq!(p.pressure, sum::pressure_from_windows(512));
        assert_eq!((p.tilt_x, p.tilt_y, p.at_us), (-3000, 4500, 0));
        assert_eq!(p.flags, TOUCHING | TILT_KNOWN);
        assert!(matches!(&out[0], Sent::Pen(m) if m.screen == 2 && m.first == 0));
    }

    #[test]
    fn a_long_history_is_cut_in_64s_and_numbered_without_gaps() {
        let mut r = Reader::default();
        let many: Vec<Raw> = (0..150)
            .map(|i| raw(f64::from(i), DOWN, i as u64 * 100))
            .collect();
        let out = r.take(&many, VIEW);
        let firsts: Vec<(u64, usize)> = out
            .iter()
            .map(|s| match s {
                Sent::Pen(p) => (p.first, p.points.as_slice().len()),
                Sent::Gone(_) => panic!("ended"),
            })
            .collect();
        assert_eq!(firsts, [(0, 64), (64, 64), (128, 22)]);
        assert!(points(&out).windows(2).all(|w| w[0].at_us <= w[1].at_us));
    }

    #[test]
    fn leaving_range_ends_the_stream_and_the_next_one_is_new() {
        let mut r = Reader::default();
        r.take(&[raw(0.0, HOVER, 0)], VIEW);
        let out = r.take(&[raw(0.0, 0, 10)], VIEW);
        assert!(matches!(
            out[..],
            [Sent::Gone(PenGone {
                stream: 1,
                points: 1
            })]
        ));
        let out = r.take(&[raw(0.0, HOVER, 20)], VIEW);
        assert!(matches!(&out[0], Sent::Pen(p) if p.stream == 2 && p.first == 0));
        assert!(r.leave().len() == 1 && r.leave().is_empty());
    }

    #[test]
    fn a_line_stays_at_the_edge_but_one_begun_outside_is_not_ours() {
        let mut r = Reader::default();
        r.take(&[raw(0.0, DOWN, 0)], VIEW);
        let out = r.take(&[raw(900.0, DOWN, 1)], VIEW);
        assert_eq!(points(&out)[0].x, u32::MAX);
        r.leave();
        assert!(r.take(&[raw(900.0, DOWN, 2)], VIEW).is_empty());
        assert!(r.take(&[raw(0.0, DOWN, 3)], VIEW).is_empty());
        assert_eq!(points(&r.take(&[raw(0.0, HOVER, 4)], VIEW)).len(), 1);
    }

    #[test]
    fn eraser_button_and_unknown_lean() {
        let mut r = Reader::default();
        let mut a = raw(0.0, HOVER, 0);
        a.mask = 0;
        a.pen_flags = flag::BARREL | flag::INVERTED;
        let p = points(&r.take(&[a], VIEW))[0];
        assert_eq!(p.flags, BUTTON | ERASER);
        assert_eq!((p.pressure, p.tilt_x, p.tilt_y), (0, 0, 0));
    }

    #[test]
    fn a_long_session_renews_the_stream_only_while_not_touching() {
        let mut r = Reader::default();
        r.take(&[raw(0.0, DOWN, 0)], VIEW);
        let out = r.take(&[raw(0.0, DOWN, RENEW_US + 1)], VIEW);
        assert_eq!(out.len(), 1);
        r.take(&[raw(0.0, HOVER, RENEW_US + 2)], VIEW);
        let out = r.take(&[raw(0.0, HOVER, RENEW_US + 3)], VIEW);
        assert!(matches!(out[0], Sent::Gone(_)));
        assert!(matches!(&out[1], Sent::Pen(p) if p.first == 0));
    }
}
