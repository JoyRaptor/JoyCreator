//! Positions and ranges: the contract's numbers and Windows' numbers, both ways. Pure.

/// One screen in real (physical) pixels of the desktop. Left and top are below 0 for a screen left of or above the
/// main one.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Screen {
    /// Left edge.
    pub left: i32,
    /// Top edge.
    pub top: i32,
    /// Width, at least 1.
    pub width: u32,
    /// Height, at least 1.
    pub height: u32,
}

/// What one movement does.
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

/// One movement in Windows' units, in desktop pixels.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Frame {
    /// What it does.
    pub phase: Phase,
    /// Desktop pixel across.
    pub x: i32,
    /// Desktop pixel down.
    pub y: i32,
    /// 0 to 1024.
    pub pressure: u32,
    /// Whole degrees, -90 to 90, if known.
    pub tilt: Option<(i32, i32)>,
    /// Whole degrees, 0 to 359, if known.
    pub twist: Option<u32>,
    /// The side button (Windows has one).
    pub button: bool,
    /// The eraser end.
    pub eraser: bool,
}

/// The desktop pixel of a contract position on one screen, across or down.
pub fn to_desktop(at: u32, start: i32, size: u32) -> i32 {
    start.saturating_add(joyportal_contract::pen::pixel(at, size) as i32)
}

/// A position inside a view, as the contract writes it: 0 is the near edge, `u32::MAX` the far one. `offset` is in
/// pixels from the near edge, and may have a fraction. Outside is held at the edge.
pub fn to_contract(offset: f64, size: f64) -> u32 {
    if size <= 0.0 {
        return 0;
    }
    let v = (offset / size * 4_294_967_296.0).floor();
    v.clamp(0.0, u32::MAX as f64) as u32
}

/// Contract pressure (0 to 65,535) to Windows' (0 to 1,024). A touching pen never becomes 0, because some programs
/// read 0 as "no pressure known" and draw at full strength.
pub fn pressure_to_windows(p: u16, touching: bool) -> u32 {
    if !touching {
        return 0;
    }
    ((u32::from(p) * 1024 + 32767) / 65535).max(1)
}

/// And back.
pub fn pressure_from_windows(p: u32) -> u16 {
    ((p.min(1024) * 65535 + 512) / 1024) as u16
}

/// Hundredths of a degree to Windows' whole degrees of lean.
pub fn tilt_to_windows(h: i16) -> i32 {
    ((f64::from(h) / 100.0).round() as i32).clamp(-90, 90)
}

/// The same for the next moment of a pen that leaned `old`: a hand that is on the border of two degrees does not flip
/// between them. The degree before stays until the pen is three quarters of one away.
pub fn lean(old: Option<i32>, h: i16) -> i32 {
    match old {
        Some(d) if (i32::from(h) - d * 100).abs() < 75 => d,
        _ => tilt_to_windows(h),
    }
}

/// Windows' degrees of lean to hundredths.
pub fn tilt_from_windows(d: i32) -> i16 {
    (d.clamp(-90, 90) * 100) as i16
}

/// Hundredths of a degree of turn to Windows' 0 to 359.
pub fn twist_to_windows(h: u16) -> u32 {
    (u32::from(h) + 50) / 100 % 360
}

/// Windows' turn to hundredths.
pub fn twist_from_windows(d: u32) -> u16 {
    (d % 360 * 100) as u16
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn every_pixel_survives_also_left_of_and_above_the_main_screen() {
        for (start, size) in [
            (0, 1920u32),
            (-2560, 2560),
            (-1440, 1440),
            (1920, 3840),
            (-7, 1),
        ] {
            for p in 0..size {
                let v = to_contract(f64::from(p) + 0.5, f64::from(size));
                assert_eq!(to_desktop(v, start, size), start + p as i32);
            }
            assert_eq!(to_desktop(0, start, size), start);
            assert_eq!(to_desktop(u32::MAX, start, size), start + size as i32 - 1);
        }
    }

    #[test]
    fn outside_a_view_is_held_at_the_edge() {
        assert_eq!(to_contract(-5.0, 100.0), 0);
        assert_eq!(to_contract(500.0, 100.0), u32::MAX);
        assert_eq!(to_contract(1.0, 0.0), 0);
    }

    #[test]
    fn every_windows_pressure_step_survives() {
        for p in 1..=1024 {
            assert_eq!(pressure_to_windows(pressure_from_windows(p), true), p);
        }
        assert_eq!(pressure_to_windows(0, true), 1);
        assert_eq!(pressure_to_windows(u16::MAX, true), 1024);
        assert_eq!(pressure_to_windows(u16::MAX, false), 0);
    }

    #[test]
    fn every_degree_of_lean_and_turn_survives() {
        for d in -90..=90 {
            assert_eq!(tilt_to_windows(tilt_from_windows(d)), d);
        }
        for d in 0..360 {
            assert_eq!(twist_to_windows(twist_from_windows(d)), d);
        }
        assert_eq!(twist_to_windows(35999), 0);
        assert_eq!(tilt_to_windows(9000), 90);
        assert_eq!(tilt_to_windows(-4550), -46);
    }
}
