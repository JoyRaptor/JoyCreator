//! The sender against a stand-in for Windows: the pen never stays down and strokes are never crooked.

use std::sync::{Arc, Mutex};
use std::time::Duration;

use joyportal_contract::pen::{BUTTON, BUTTON_2, ERASER, Point, TILT_KNOWN, TOUCHING};
use joyportal_pen_test::play::{End, play};
use joyportal_pen_test::sender::Phase::*;
use joyportal_pen_test::sender::*;
use joyportal_pen_test::trip::{self, Packer};
use joyportal_pen_test::{picture, sender};

#[derive(Default)]
struct Seen {
    frames: Vec<Frame>,
    resets: usize,
    refuse: Option<Phase>,
}

struct Fake(Arc<Mutex<Seen>>);

impl Glass for Fake {
    fn put(&mut self, f: &Frame) -> Result<(), u32> {
        let mut s = self.0.lock().unwrap_or_else(|e| e.into_inner());
        if s.refuse == Some(f.phase) {
            return Err(5);
        }
        s.frames.push(*f);
        Ok(())
    }
    fn reset(&mut self) {
        self.0.lock().unwrap().resets += 1;
    }
    /// The wanted window ends at pixel 1000.
    fn clear(&mut self, x: i32, _: i32) -> bool {
        x < 1000
    }
}

const SCREEN: Screen = Screen {
    left: 0,
    top: 0,
    width: 4500,
    height: 3000,
};

fn new() -> (Sender<Fake>, Arc<Mutex<Seen>>, Packer) {
    let seen = Arc::new(Mutex::new(Seen::default()));
    (
        Sender::new(Fake(seen.clone()), vec![SCREEN]),
        seen,
        Packer::default(),
    )
}

fn at(x: i32, flags: u8) -> Point {
    let pressure = if flags & TOUCHING != 0 { 30000 } else { 0 };
    Point {
        x: from_pixel(x, 4500),
        y: from_pixel(50, 3000),
        pressure,
        flags,
        ..Default::default()
    }
}

fn give(s: &mut Sender<Fake>, k: &mut Packer, p: &[Point]) -> Result<(), Why> {
    k.points(0, p)
        .unwrap()
        .iter()
        .try_for_each(|f| s.take(&trip::open(f).unwrap()))
}

fn phases(seen: &Arc<Mutex<Seen>>) -> Vec<Phase> {
    seen.lock()
        .unwrap()
        .frames
        .iter()
        .map(|f| f.phase)
        .collect()
}

#[test]
fn every_pixel_pressure_and_degree_survives_the_way() {
    for size in [1, 2, 1080, 3000, 4500, 7680] {
        assert!(
            (0..size as i32).all(|p| to_pixel(from_pixel(p, size), size) == p),
            "{size}"
        );
        assert_eq!(
            (to_pixel(0, size), to_pixel(u32::MAX, size)),
            (0, size as i32 - 1)
        );
    }
    assert!((0..=1024).all(|p| to_windows_pressure(from_windows_pressure(p)) == p));
    assert_eq!(to_windows_pressure(u16::MAX), 1024);
    for a in -90..=90i16 {
        let (mut s, seen, mut k) = new();
        let p = Point {
            tilt_x: a * 100,
            tilt_y: -a * 100,
            ..at(10, TOUCHING | TILT_KNOWN)
        };
        give(&mut s, &mut k, &[p]).unwrap();
        assert_eq!(
            seen.lock().unwrap().frames.last().unwrap().tilt,
            Some((a as i32, -a as i32))
        );
    }
}

#[test]
fn a_stroke_comes_near_touches_lifts_where_it_was_and_leaves() {
    let (mut s, seen, mut k) = new();
    give(
        &mut s,
        &mut k,
        &[at(10, 0), at(11, TOUCHING), at(12, TOUCHING), at(20, 0)],
    )
    .unwrap();
    s.take(&trip::open(&k.gone().unwrap()).unwrap()).unwrap();
    assert_eq!(phases(&seen), [Hover, Down, Move, Up, Hover, Leave]);
    let f = &seen.lock().unwrap().frames;
    assert_eq!((f[3].x, f[3].pressure, f[4].x), (12, 0, 20));
}

#[test]
fn a_stroke_that_starts_touching_comes_near_first() {
    let (mut s, seen, mut k) = new();
    give(&mut s, &mut k, &[at(10, TOUCHING)]).unwrap();
    assert_eq!(phases(&seen), [Hover, Down]);
}

#[test]
fn buttons_and_eraser_pass() {
    for (flag, button, eraser) in [
        (BUTTON, true, false),
        (BUTTON_2, true, false),
        (ERASER, false, true),
        (0, false, false),
    ] {
        let (mut s, seen, mut k) = new();
        give(&mut s, &mut k, &[at(10, flag), at(11, flag | TOUCHING)]).unwrap();
        assert!(
            seen.lock()
                .unwrap()
                .frames
                .iter()
                .all(|f| (f.button, f.eraser) == (button, eraser))
        );
    }
    // The pen is turned round: it leaves and comes back.
    let (mut s, seen, mut k) = new();
    give(
        &mut s,
        &mut k,
        &[at(10, TOUCHING), at(11, TOUCHING | ERASER)],
    )
    .unwrap();
    assert_eq!(phases(&seen), [Hover, Down, Up, Leave, Hover, Down]);
}

#[test]
fn a_hole_lifts_and_the_rest_is_not_drawn() {
    let (mut s, seen, mut k) = new();
    give(&mut s, &mut k, &[at(10, TOUCHING)]).unwrap();
    k.points(0, &[at(11, TOUCHING)]).unwrap(); // lost on the way
    assert_eq!(give(&mut s, &mut k, &[at(12, TOUCHING)]), Err(Why::Hole));
    assert_eq!(give(&mut s, &mut k, &[at(13, TOUCHING)]), Err(Why::Hole));
    assert_eq!(phases(&seen), [Hover, Down, Up, Leave]);
    k.gone().unwrap();
    give(&mut s, &mut k, &[at(14, TOUCHING)]).unwrap();
    assert_eq!(phases(&seen).len(), 6);
}

#[test]
fn the_same_message_twice_draws_once() {
    let (mut s, seen, mut k) = new();
    let f = k
        .points(0, &[at(10, TOUCHING), at(11, TOUCHING)])
        .unwrap()
        .remove(0);
    s.take(&trip::open(&f).unwrap()).unwrap();
    s.take(&trip::open(&f).unwrap()).unwrap();
    assert_eq!(phases(&seen), [Hover, Down, Move]);
}

#[test]
fn it_stops_at_the_edge_of_the_wanted_window() {
    let (mut s, seen, mut k) = new();
    assert_eq!(
        give(&mut s, &mut k, &[at(990, TOUCHING), at(1000, TOUCHING)]),
        Err(Why::NotClear)
    );
    assert_eq!(
        give(&mut s, &mut k, &[at(980, TOUCHING)]),
        Err(Why::NotClear),
        "not again in the same stroke"
    );
    assert_eq!(phases(&seen), [Hover, Down, Up, Leave]);
    // Only hovering past is no reason to end the stream.
    let (mut s, seen, mut k) = new();
    give(&mut s, &mut k, &[at(990, 0), at(1010, 0), at(980, 0)]).unwrap();
    assert_eq!(phases(&seen), [Hover, Leave, Hover]);
}

#[test]
fn silence_lifts_and_a_still_pen_is_repeated() {
    let (mut s, seen, mut k) = new();
    give(&mut s, &mut k, &[at(10, TOUCHING)]).unwrap();
    std::thread::sleep(sender::REPEAT);
    s.tick().unwrap();
    assert_eq!(phases(&seen), [Hover, Down, Move]);
    std::thread::sleep(sender::SILENT);
    assert_eq!(s.tick(), Err(Why::Silent));
    assert_eq!(phases(&seen), [Hover, Down, Move, Up, Leave]);
    assert_eq!(
        give(&mut s, &mut k, &[at(11, TOUCHING)]),
        Err(Why::Silent),
        "two strokes are never joined"
    );
}

#[test]
fn it_lifts_when_dropped_and_when_the_program_panics() {
    let (mut s, seen, mut k) = new();
    give(&mut s, &mut k, &[at(10, TOUCHING)]).unwrap();
    drop(s);
    assert_eq!(phases(&seen), [Hover, Down, Up, Leave]);

    let (mut s, seen, mut k) = new();
    let fell = std::thread::spawn(move || {
        give(&mut s, &mut k, &[at(10, TOUCHING)]).unwrap();
        panic!("on purpose");
    });
    assert!(fell.join().is_err());
    assert_eq!(phases(&seen), [Hover, Down, Up, Leave]);
}

#[test]
fn when_windows_refuses_the_lift_the_whole_pen_is_dropped() {
    let (mut s, seen, mut k) = new();
    give(&mut s, &mut k, &[at(10, TOUCHING)]).unwrap();
    seen.lock().unwrap().refuse = Some(Up);
    s.gone();
    assert_eq!(seen.lock().unwrap().resets, 1);
    let (mut s, seen, mut k) = new();
    seen.lock().unwrap().refuse = Some(Move);
    assert_eq!(
        give(&mut s, &mut k, &[at(10, TOUCHING), at(11, TOUCHING)]),
        Err(Why::Refused(5))
    );
    assert_eq!(phases(&seen), [Hover, Down, Up, Leave]);
}

#[test]
fn a_screen_that_is_not_there_draws_nothing() {
    let (mut s, seen, mut k) = new();
    let f = k.points(3, &[at(10, TOUCHING)]).unwrap().remove(0);
    assert_eq!(s.take(&trip::open(&f).unwrap()), Err(Why::NoScreen));
    assert!(phases(&seen).is_empty());
}

#[test]
fn playing_keeps_the_timing_and_stops_at_once() {
    let points: Vec<Point> = (0..100)
        .map(|i| Point {
            at_us: i * 5000,
            ..at(10 + i as i32, TOUCHING)
        })
        .collect();
    let frames = |k: &mut Packer| -> Vec<_> {
        points
            .iter()
            .map(|p| (p.at_us as u64, k.points(0, &[*p]).unwrap().remove(0)))
            .collect()
    };
    let (mut s, seen, mut k) = new();
    let t = std::time::Instant::now();
    assert_eq!(play(&mut s, &frames(&mut k), || false), End::Done);
    assert!(
        (495..900).contains(&t.elapsed().as_millis()),
        "{:?}",
        t.elapsed()
    );
    assert_eq!(phases(&seen).len(), 101);

    let (mut s, seen, mut k) = new();
    let t = std::time::Instant::now();
    assert_eq!(
        play(&mut s, &frames(&mut k), || t.elapsed()
            > Duration::from_millis(100)),
        End::Stopped
    );
    assert!(t.elapsed().as_millis() < 300);
    assert_eq!(phases(&seen).last(), Some(&Leave));
    assert!(!s.is_down());
}

#[test]
fn the_known_picture_obeys_the_contract() {
    for stroke in picture::strokes() {
        let p = picture::points(&stroke, SCREEN, 100, 100, 840);
        let mut k = Packer::default();
        k.points(0, &p)
            .unwrap()
            .iter()
            .for_each(|f| drop(trip::open(f).unwrap()));
        assert!(p.iter().any(|p| p.is(TOUCHING)));
    }
}
