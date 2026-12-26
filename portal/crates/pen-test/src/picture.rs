//! Known pictures, to judge pressure and lean by eye. Places are in a square from 0 to 1.

use joyportal_contract::pen::{Point, TILT_KNOWN, TOUCHING};

use crate::sender::{Screen, from_pixel};

/// Points per second, close to a real pen.
pub const RATE: u32 = 200;

/// One moment of a stroke: across, down, pressure 0 to 1, lean in degrees.
type Dot = (f64, f64, f64, (f64, f64));

/// The strokes of the picture: three lines from thin to thick, a spiral that swells and thins, and a fan of leans.
pub fn strokes() -> Vec<Vec<Dot>> {
    let mut all = Vec::new();
    for n in 0..3 {
        let y = 0.06 + 0.07 * n as f64;
        all.push(
            (0..=300)
                .map(|i| {
                    (
                        0.05 + 0.9 * i as f64 / 300.0,
                        y,
                        0.003 + 0.997 * i as f64 / 300.0,
                        (0.0, 0.0),
                    )
                })
                .collect(),
        );
    }
    all.push(
        (0..=900)
            .map(|i| {
                let t = i as f64 / 900.0;
                let a = t * 5.0 * std::f64::consts::TAU;
                let r = 0.02 + 0.2 * t;
                (
                    0.27 + r * a.cos(),
                    0.6 + r * a.sin(),
                    0.5 - 0.45 * (a * 0.5).cos(),
                    (0.0, 0.0),
                )
            })
            .collect(),
    );
    for n in 0..9 {
        // Each ray leans the way it points, upright near the middle and flat at the tip.
        let a = std::f64::consts::PI * (1.0 + n as f64 / 8.0);
        all.push(
            (0..=160)
                .map(|i| {
                    let t = i as f64 / 160.0;
                    let r = 0.05 + 0.17 * t;
                    (
                        0.75 + r * a.cos(),
                        0.72 + r * a.sin(),
                        0.5,
                        (60.0 * t * a.cos(), 60.0 * t * a.sin()),
                    )
                })
                .collect(),
        );
    }
    all
}

/// A stroke as contract points: comes near, touches, draws, lifts. `left`, `top` and `size` are pixels on the screen.
pub fn points(stroke: &[Dot], screen: Screen, left: i32, top: i32, size: i32) -> Vec<Point> {
    let step = 1_000_000 / RATE;
    let place = |d: &Dot| {
        let px = |v: f64, from: i32, edge: i32, all: u32| {
            from_pixel(from - edge + (v * size as f64).round() as i32, all)
        };
        let deg = |v: f64| (v * 100.0).round() as i16;
        Point {
            x: px(d.0, left, screen.left, screen.width),
            y: px(d.1, top, screen.top, screen.height),
            tilt_x: deg(d.3.0),
            tilt_y: deg(d.3.1),
            flags: TILT_KNOWN,
            ..Default::default()
        }
    };
    let mut out: Vec<Point> = Vec::new();
    let (Some(first), Some(last)) = (stroke.first(), stroke.last()) else {
        return out;
    };
    out.extend((0..10).map(|_| place(first)));
    out.extend(stroke.iter().map(|d| {
        let mut p = place(d);
        p.flags |= TOUCHING;
        p.pressure = (d.2 * 65535.0).round() as u16;
        p
    }));
    out.extend((0..5).map(|_| place(last)));
    for (i, p) in out.iter_mut().enumerate() {
        p.at_us = i as u32 * step;
    }
    out
}
