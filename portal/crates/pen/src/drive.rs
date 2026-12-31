//! The order and lift rules of the contract, from points to movements. Pure: Windows is behind [`Glass`].
//!
//! It never leaves the pen down: it lifts when the stream ends, has a hole, falls silent, is refused, reaches a place
//! it may not draw, is let go, or when the driver is dropped. After an early lift the rest of that stream is not drawn.

use std::time::{Duration, Instant};

use joyportal_contract::messages::Pen;
use joyportal_contract::pen::{
    BUTTON, ERASER, Point, TILT_KNOWN, TOUCHING, TWIST_KNOWN, Take, Track,
};
use joyportal_contract::wire::List;

use crate::PenError;
use crate::sum::{self, Frame, Phase, Screen};

/// Windows drops an injected pen that is not repeated for a while, so a still pen is repeated this often.
pub const REPEAT: Duration = Duration::from_millis(50);
/// The contract's limit: nothing heard for this long while the pen is held (hovering too), and it is let go.
pub const SILENT: Duration = Duration::from_secs(3);
/// Points in one contract message.
const MOST: usize = 64;

/// Where the movements go: Windows, or a stand-in for tests.
pub trait Glass {
    /// Makes one movement, or says the Windows error number.
    fn put(&mut self, f: &Frame) -> Result<(), u32>;
    /// Drops the pen altogether, when lifting it failed.
    fn reset(&mut self) {}
    /// Whether drawing is allowed at this pixel now. The product allows everywhere; the probe only its own window.
    fn clear(&mut self, x: i32, y: i32) -> bool {
        let _ = (x, y);
        true
    }
}

/// One device's pen on this computer.
pub struct Driver<G: Glass> {
    glass: G,
    screens: Vec<Screen>,
    track: Track,
    stream: Option<u32>,
    screen: u8,
    dead: Option<PenError>,
    now: Option<Frame>,
    down: bool,
    heard: Instant,
    put_at: Instant,
}

impl<G: Glass> Driver<G> {
    /// A pen over these screens. Screen number n is `screens[n]`.
    pub fn new(glass: G, screens: Vec<Screen>) -> Self {
        let t = Instant::now();
        Driver {
            glass,
            screens,
            track: Track::default(),
            stream: None,
            screen: 0,
            dead: None,
            now: None,
            down: false,
            heard: t,
            put_at: t,
        }
    }

    /// The screens have changed.
    pub fn set_screens(&mut self, screens: Vec<Screen>) {
        self.screens = screens;
    }

    /// A stream is coming, or the present one moved to another screen. A new stream lifts the old pen first.
    pub fn begin(&mut self, stream: u32, screen: u8) -> Result<(), PenError> {
        self.heard = Instant::now();
        if usize::from(screen) >= self.screens.len() {
            self.lift();
            return Err(PenError::NoScreen(screen));
        }
        if self.stream != Some(stream) {
            self.lift();
            self.track.end();
            self.stream = Some(stream);
            self.dead = None;
        }
        self.screen = screen;
        Ok(())
    }

    /// The next points of the stream; `first` is the number of the first one, counted from 0. Each is drawn once, in
    /// order, however late. A repeat is left out; a gap ends the stream.
    pub fn points(&mut self, stream: u32, first: u64, points: &[Point]) -> Result<(), PenError> {
        if self.stream != Some(stream) {
            return Err(PenError::NotBegun);
        }
        self.heard = Instant::now();
        if let Some(why) = self.dead {
            return Err(why);
        }
        let screen = match self.screens.get(usize::from(self.screen)) {
            Some(s) => *s,
            None => return self.stop(PenError::NoScreen(self.screen)),
        };
        for (n, some) in points.chunks(MOST).enumerate() {
            let (Some(first), Ok(list)) = (
                first.checked_add((n * MOST) as u64),
                List::new(some.to_vec()),
            ) else {
                return self.stop(PenError::Hole);
            };
            let message = Pen {
                stream,
                first,
                screen: self.screen,
                points: list,
            };
            // The track is taken out while drawing, so that `self` is free for it.
            let mut track = std::mem::take(&mut self.track);
            let done = match track.take(&message) {
                Take::Draw(new) => new.iter().try_for_each(|p| self.step(p, screen)),
                Take::Hole => Err(PenError::Hole),
            };
            self.track = track;
            if let Err(why) = done {
                return self.stop(why);
            }
        }
        Ok(())
    }

    /// The stream left range. The end of any other stream means nothing.
    pub fn end(&mut self, stream: u32) {
        if self.stream == Some(stream) {
            self.lift();
            self.track.end();
            self.stream = None;
            self.dead = None;
        }
    }

    /// Lifts the pen and draws no more of the present stream.
    pub fn release_all(&mut self) {
        self.lift();
        if self.stream.is_some() {
            self.dead = Some(PenError::Released);
        }
    }

    /// The other device is still there though no points come: the contract's `Ping`.
    pub fn alive(&mut self) {
        self.heard = Instant::now();
    }

    /// Call every 10 to 20 ms: repeats a still pen, and lifts one whose device fell silent.
    pub fn tick(&mut self) -> Result<(), PenError> {
        let Some(mut f) = self.now else { return Ok(()) };
        if self.heard.elapsed() >= SILENT {
            return self.stop(PenError::Silent);
        }
        if self.put_at.elapsed() >= REPEAT {
            if !self.glass.clear(f.x, f.y) {
                return self.stop(PenError::NotClear);
            }
            f.phase = if self.down { Phase::Move } else { Phase::Hover };
            if let Err(why) = self.put(f) {
                return self.stop(why);
            }
        }
        Ok(())
    }

    /// Whether the pen is on the glass.
    pub fn is_down(&self) -> bool {
        self.down
    }

    /// Where the movements go.
    pub fn glass(&mut self) -> &mut G {
        &mut self.glass
    }

    /// Lifts the pen where it is and takes it out of range.
    fn lift(&mut self) {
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

    fn stop(&mut self, why: PenError) -> Result<(), PenError> {
        self.lift();
        self.dead = Some(why);
        Err(why)
    }

    fn step(&mut self, q: &Point, s: Screen) -> Result<(), PenError> {
        let touching = q.flags & TOUCHING != 0;
        let has = |flag: u8| q.flags & flag != 0;
        let f = Frame {
            phase: Phase::Hover,
            x: sum::to_desktop(q.x, s.left, s.width),
            y: sum::to_desktop(q.y, s.top, s.height),
            pressure: 0,
            tilt: has(TILT_KNOWN).then(|| {
                let old = self.now.and_then(|n| n.tilt);
                (
                    sum::lean(old.map(|t| t.0), q.tilt_x),
                    sum::lean(old.map(|t| t.1), q.tilt_y),
                )
            }),
            twist: has(TWIST_KNOWN).then(|| sum::twist_to_windows(q.twist)),
            // Windows' pen has one button. A second one is not that one: what it does is made of it before it is sent
            // (the engine's `pens.rs`), so here it draws as if it were up.
            button: has(BUTTON),
            eraser: has(ERASER),
        };
        if !self.glass.clear(f.x, f.y) {
            if touching || self.down {
                return Err(PenError::NotClear);
            }
            self.lift(); // Only passing over.
            return Ok(());
        }
        // A real pen leaves range before it comes back with its other end.
        if self.now.is_some_and(|n| n.eraser != f.eraser) {
            self.lift();
        }
        if self.down && !touching {
            // Lift where it was, so no last bit of line is drawn on the way to the hover point.
            let old = self.now.unwrap_or(f);
            self.down = false;
            self.put(Frame {
                phase: Phase::Up,
                pressure: 0,
                ..old
            })?;
        }
        if !touching || self.now.is_none() {
            self.put(f)?; // A pen comes into range hovering, also when its first point touches.
        }
        if touching {
            let phase = if self.down { Phase::Move } else { Phase::Down };
            self.down = true;
            self.put(Frame {
                phase,
                pressure: sum::pressure_to_windows(q.pressure, true),
                ..f
            })?;
        }
        Ok(())
    }

    fn put(&mut self, f: Frame) -> Result<(), PenError> {
        self.now = Some(f);
        self.put_at = Instant::now();
        self.glass.put(&f).map_err(PenError::Refused)
    }
}

impl<G: Glass> Drop for Driver<G> {
    fn drop(&mut self) {
        self.lift();
    }
}

#[cfg(test)]
mod tests {
    use std::sync::{Arc, Mutex};

    use joyportal_contract::pen::BUTTON_2;

    use super::*;

    #[derive(Clone, Default)]
    struct Fake {
        got: Arc<Mutex<Vec<Frame>>>,
        refuse: Arc<Mutex<Option<u32>>>,
        only_left_of: Option<i32>,
    }

    impl Glass for Fake {
        fn put(&mut self, f: &Frame) -> Result<(), u32> {
            if let Some(e) = *self.refuse.lock().unwrap() {
                return Err(e);
            }
            self.got.lock().unwrap().push(*f);
            Ok(())
        }
        fn clear(&mut self, x: i32, _: i32) -> bool {
            self.only_left_of.is_none_or(|edge| x < edge)
        }
    }

    const SCREENS: [Screen; 2] = [
        Screen {
            left: 0,
            top: 0,
            width: 1000,
            height: 500,
        },
        Screen {
            left: -800,
            top: -600,
            width: 800,
            height: 600,
        },
    ];

    fn point(at_us: u32, px: u32, flags: u8) -> Point {
        Point {
            at_us,
            x: sum::to_contract(f64::from(px) + 0.5, 1000.0),
            y: 0,
            pressure: if flags & TOUCHING != 0 { 30000 } else { 0 },
            flags,
            ..Default::default()
        }
    }

    fn line(from: u32, n: u32) -> Vec<Point> {
        (from..from + n).map(|i| point(i, i, TOUCHING)).collect()
    }

    fn start() -> (Driver<Fake>, Fake) {
        let fake = Fake::default();
        let mut d = Driver::new(fake.clone(), SCREENS.to_vec());
        d.begin(1, 0).unwrap();
        (d, fake)
    }

    fn phases(f: &Fake) -> Vec<Phase> {
        f.got.lock().unwrap().iter().map(|f| f.phase).collect()
    }

    fn drawn(f: &Fake) -> Vec<i32> {
        let got = f.got.lock().unwrap();
        got.iter()
            .filter(|f| matches!(f.phase, Phase::Down | Phase::Move))
            .map(|f| f.x)
            .collect()
    }

    #[test]
    fn a_stroke_is_hover_down_move_up_leave_and_lifts_where_it_was() {
        let (mut d, f) = start();
        d.points(
            1,
            0,
            &[point(0, 5, TOUCHING), point(1, 6, TOUCHING), point(2, 9, 0)],
        )
        .unwrap();
        d.end(1);
        use Phase::*;
        assert_eq!(phases(&f), [Hover, Down, Move, Up, Hover, Leave]);
        assert_eq!(f.got.lock().unwrap()[3].x, 6);
    }

    #[test]
    fn late_and_repeated_points_are_drawn_once_in_order() {
        let (mut d, f) = start();
        let all = line(0, 200);
        d.points(1, 0, &all[..100]).unwrap();
        d.points(1, 50, &all[50..]).unwrap();
        d.points(1, 0, &all[..10]).unwrap();
        assert_eq!(drawn(&f), (0..200).collect::<Vec<_>>());
    }

    #[test]
    fn a_gap_lifts_and_draws_no_more_of_that_stream() {
        let (mut d, f) = start();
        d.points(1, 0, &line(0, 3)).unwrap();
        assert_eq!(d.points(1, 4, &line(4, 2)), Err(PenError::Hole));
        assert!(!d.is_down());
        assert_eq!(d.points(1, 3, &line(3, 1)), Err(PenError::Hole));
        assert_eq!(drawn(&f), [0, 1, 2]);
        assert_eq!(phases(&f).last(), Some(&Phase::Leave));
        d.begin(2, 0).unwrap();
        d.points(2, 0, &line(7, 1)).unwrap();
        assert_eq!(drawn(&f), [0, 1, 2, 7]);
    }

    #[test]
    fn time_backwards_lifts() {
        let (mut d, _) = start();
        d.points(1, 0, &[point(10, 1, TOUCHING)]).unwrap();
        assert_eq!(
            d.points(1, 1, &[point(9, 2, TOUCHING)]),
            Err(PenError::Hole)
        );
        assert!(!d.is_down());
    }

    #[test]
    fn silence_lifts_after_three_seconds_and_a_still_pen_is_repeated() {
        let (mut d, f) = start();
        d.points(1, 0, &line(0, 1)).unwrap();
        d.put_at = Instant::now() - REPEAT;
        d.tick().unwrap();
        assert_eq!(drawn(&f), [0, 0]);
        d.heard = Instant::now() - SILENT;
        assert_eq!(d.tick(), Err(PenError::Silent));
        assert!(!d.is_down());
        assert_eq!(d.points(1, 1, &line(1, 1)), Err(PenError::Silent));
    }

    #[test]
    fn release_all_and_drop_lift() {
        let (mut d, f) = start();
        d.points(1, 0, &line(0, 1)).unwrap();
        d.release_all();
        assert_eq!(d.points(1, 1, &line(1, 1)), Err(PenError::Released));
        // Sent again from the start, it is still not drawn.
        d.begin(1, 0).unwrap();
        assert_eq!(d.points(1, 0, &line(0, 1)), Err(PenError::Released));
        assert_eq!(drawn(&f), [0]);
        d.begin(2, 0).unwrap();
        d.points(2, 0, &line(0, 1)).unwrap();
        drop(d);
        assert_eq!(phases(&f).last(), Some(&Phase::Leave));
        assert_eq!(phases(&f).iter().filter(|p| **p == Phase::Up).count(), 2);
    }

    #[test]
    fn ends_and_points_of_other_streams_change_nothing() {
        let (mut d, _) = start();
        d.points(1, 0, &line(0, 1)).unwrap();
        d.end(9);
        assert_eq!(d.points(9, 0, &line(0, 1)), Err(PenError::NotBegun));
        assert!(d.is_down());
        d.begin(2, 0).unwrap();
        assert!(!d.is_down(), "a new stream lifts the old pen");
    }

    #[test]
    fn a_screen_left_and_above_the_main_one_gives_negative_places() {
        let (mut d, f) = start();
        d.begin(2, 1).unwrap();
        d.points(2, 0, &[point(0, 0, TOUCHING)]).unwrap();
        let at = f.got.lock().unwrap()[0];
        assert_eq!((at.x, at.y), (-800, -600));
        assert_eq!(d.begin(3, 2), Err(PenError::NoScreen(2)));
        assert!(!d.is_down());
    }

    #[test]
    fn refusal_is_reported_and_the_pen_does_not_stay_down() {
        let (mut d, f) = start();
        d.points(1, 0, &line(0, 1)).unwrap();
        *f.refuse.lock().unwrap() = Some(5);
        assert_eq!(d.points(1, 1, &line(1, 1)), Err(PenError::Refused(5)));
        assert!(!d.is_down());
    }

    #[test]
    fn a_place_that_may_not_be_drawn_on_lifts_before_it() {
        let fake = Fake {
            only_left_of: Some(2),
            ..Default::default()
        };
        let mut d = Driver::new(fake.clone(), SCREENS.to_vec());
        d.begin(1, 0).unwrap();
        assert_eq!(d.points(1, 0, &line(0, 5)), Err(PenError::NotClear));
        assert_eq!(drawn(&fake), [0, 1]);
        assert!(fake.got.lock().unwrap().iter().all(|f| f.x < 2));
    }

    #[test]
    fn the_second_button_is_not_the_first() {
        let (mut d, f) = start();
        d.points(1, 0, &[point(0, 1, BUTTON_2), point(1, 1, BUTTON)]).unwrap();
        let got: Vec<bool> = f.got.lock().unwrap().iter().map(|f| f.button).collect();
        assert_eq!(got, [false, true]);
    }

    #[test]
    fn a_lean_that_shivers_between_two_degrees_stays_on_one() {
        let (mut d, f) = start();
        let lean = |at, tilt_x| Point { tilt_x, ..point(at, 1, TOUCHING | TILT_KNOWN) };
        let all: Vec<Point> = [3040, 3055, 3045, 3060, 3040, 3090, 4000].iter().zip(0..).map(|(t, i)| lean(i, *t)).collect();
        d.points(1, 0, &all).unwrap();
        let got: Vec<i32> = f.got.lock().unwrap().iter().filter(|f| f.phase != Phase::Hover).map(|f| f.tilt.unwrap().0).collect();
        assert_eq!(got, [30, 30, 30, 30, 30, 31, 40]);
    }

    #[test]
    fn the_eraser_end_comes_only_after_the_tip_has_left() {
        let (mut d, f) = start();
        d.points(1, 0, &[point(0, 1, 0), point(1, 1, ERASER)])
            .unwrap();
        assert_eq!(phases(&f), [Phase::Hover, Phase::Leave, Phase::Hover]);
    }
}
