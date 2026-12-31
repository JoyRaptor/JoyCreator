//! What a press at a place of the desktop would take hold of: a window's bar, an edge, a corner, or nothing. Only
//! looks: the pointer stays where it is, nothing is pressed, and no title or program name is read.

use std::time::{Duration, Instant};

use windows::Win32::Foundation::{HWND, LPARAM, POINT, RECT, WPARAM};
use windows::Win32::Graphics::Dwm::{
    DwmGetWindowAttribute, DWMWA_CLOAKED, DWMWA_EXTENDED_FRAME_BOUNDS,
};
use windows::Win32::UI::HiDpi::{
    GetDpiForWindow, PhysicalToLogicalPointForPerMonitorDPI, SetThreadDpiAwarenessContext,
    DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2,
};
use windows::Win32::UI::WindowsAndMessaging::*;

/// What it is.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Hold {
    /// Nothing that moves or changes a window's size.
    None,
    /// The bar: the window moves.
    Move,
    /// An edge or a corner, by the sides it changes: left -1, right 1; top -1, bottom 1.
    Size(i32, i32),
}

/// What was found.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Found {
    /// What.
    pub what: Hold,
    /// Where a press really does it, in real pixels.
    pub at: (i32, i32),
    /// Whether that window fills the screen.
    pub full: bool,
}

/// How far inside a window its edge is still meant, at 100 % scaling. More would take the content's place.
const INSIDE: i32 = 12;
/// One window's answer, and all of them.
const ONE: u32 = 30;
const ALL: Duration = Duration::from_millis(110);

/// What a press at this pixel takes hold of, for a finger that reaches `reach` pixels to each side.
pub fn at(p: (i32, i32), reach: (i32, i32)) -> Found {
    // SAFETY: reads only; the thread's awareness is put back.
    unsafe {
        let before = SetThreadDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
        let found = look(p, reach);
        SetThreadDpiAwarenessContext(before);
        found
    }
}

enum Hit {
    /// A bar, an edge or a corner.
    Holds(Hold),
    /// A button, a menu, a scroll bar: the finger means that.
    Taken,
    /// Content, or no answer.
    Plain,
}

fn read(code: isize) -> Hit {
    let size = |x, y| Hit::Holds(Hold::Size(x, y));
    match code as i32 as u32 {
        HTCAPTION => Hit::Holds(Hold::Move),
        HTLEFT => size(-1, 0),
        HTRIGHT => size(1, 0),
        HTTOP => size(0, -1),
        HTBOTTOM => size(0, 1),
        HTTOPLEFT => size(-1, -1),
        HTTOPRIGHT => size(1, -1),
        HTBOTTOMLEFT => size(-1, 1),
        HTBOTTOMRIGHT | HTSIZE => size(1, 1),
        HTSYSMENU | HTMENU | HTHSCROLL | HTVSCROLL | HTMINBUTTON | HTMAXBUTTON | HTCLOSE | HTHELP | HTOBJECT => {
            Hit::Taken
        }
        _ => Hit::Plain,
    }
}

/// Asks the window under the point, as a press would, and says which top window that is.
unsafe fn ask(p: (i32, i32)) -> (HWND, Hit) {
    unsafe {
        let point = POINT { x: p.0, y: p.1 };
        let mut w = WindowFromPoint(point);
        let root = GetAncestor(w, GA_ROOT);
        while !w.is_invalid() {
            // A program that knows nothing of scaling counts in its own pixels.
            let mut its = point;
            let _ = PhysicalToLogicalPointForPerMonitorDPI(Some(w), &mut its);
            let place = LPARAM((((its.y as u16 as u32) << 16) | its.x as u16 as u32) as isize);
            let mut code = 0usize;
            let flags = SMTO_ABORTIFHUNG | SMTO_BLOCK;
            let ok = SendMessageTimeoutW(w, WM_NCHITTEST, WPARAM(0), place, flags, ONE, Some(&mut code));
            if ok.0 == 0 {
                return (root, Hit::Plain);
            }
            if code as i32 == HTTRANSPARENT && w != root {
                w = GetAncestor(w, GA_PARENT);
                continue;
            }
            return (root, read(code as isize));
        }
        (root, Hit::Plain)
    }
}

/// How a window's outline lies to the finger: how far, and which sides it means. `None` when out of reach.
fn near(r: &RECT, p: (i32, i32), reach: (i32, i32), inside: i32) -> Option<(i32, i32, i32)> {
    // For each direction: which side is meant, and how far off it is. Below 0: outside.
    let side = |p: i32, low: i32, high: i32, reach: i32| {
        let (from_low, from_high) = (p - low, high - 1 - p);
        let (which, off) = if from_low <= from_high { (-1, from_low) } else { (1, from_high) };
        let within = off <= inside.min((high - low) / 4);
        (off >= -reach).then_some((if within { which } else { 0 }, off))
    };
    let (x, dx) = side(p.0, r.left, r.right, reach.0)?;
    let (y, dy) = side(p.1, r.top, r.bottom, reach.1)?;
    if (x, y) == (0, 0) {
        return None;
    }
    let far = [(x, dx), (y, dy)].into_iter().filter(|s| s.0 != 0).map(|s| s.1.abs()).max()?;
    Some((far, x, y))
}

/// Where to press for these sides: just outside the outline first, where Windows keeps its grip, then on it.
fn tries(r: &RECT, p: (i32, i32), (x, y): (i32, i32), scale: i32) -> [(i32, i32); 4] {
    [4 * scale / 96, 1, 0, -2 * scale / 96].map(|out| {
        let place = |which: i32, p: i32, low: i32, high: i32| match which {
            -1 => low - out,
            1 => high - 1 + out,
            _ => p.clamp(low, high - 1),
        };
        (place(x, p.0, r.left, r.right), place(y, p.1, r.top, r.bottom))
    })
}

unsafe fn outline(w: HWND) -> Option<RECT> {
    unsafe {
        let mut r = RECT::default();
        let size = size_of::<RECT>() as u32;
        DwmGetWindowAttribute(w, DWMWA_EXTENDED_FRAME_BOUNDS, (&raw mut r).cast(), size).ok()?;
        (r.right > r.left && r.bottom > r.top).then_some(r)
    }
}

unsafe fn can_be_sized(w: HWND) -> bool {
    unsafe {
        let mut hidden = 0u32;
        let _ = DwmGetWindowAttribute(w, DWMWA_CLOAKED, (&raw mut hidden).cast(), 4);
        hidden == 0
            && IsWindowVisible(w).as_bool()
            && !IsIconic(w).as_bool()
            && !IsZoomed(w).as_bool()
            && GetWindowLongPtrW(w, GWL_STYLE) as u32 & WS_THICKFRAME.0 != 0
    }
}

unsafe extern "system" fn collect(w: HWND, list: LPARAM) -> windows::core::BOOL {
    // SAFETY: `list` is the vector `look` keeps alive during the call.
    unsafe {
        if can_be_sized(w) {
            (*(list.0 as *mut Vec<HWND>)).push(w);
        }
    }
    true.into()
}

unsafe fn look(p: (i32, i32), reach: (i32, i32)) -> Found {
    unsafe {
        let start = Instant::now();
        let (under, hit) = ask(p);
        let full = IsZoomed(under).as_bool();
        match hit {
            Hit::Holds(what) => return Found { what, at: p, full },
            Hit::Taken => return Found { what: Hold::None, at: p, full },
            Hit::Plain => {}
        }
        let mut windows: Vec<HWND> = Vec::new();
        let _ = EnumWindows(Some(collect), LPARAM(&raw mut windows as isize));
        let mut close: Vec<_> = windows
            .into_iter()
            .filter_map(|w| {
                let r = outline(w)?;
                let scale = GetDpiForWindow(w).max(96) as i32;
                let inside = if w == under { INSIDE * scale / 96 } else { 0 };
                let (far, x, y) = near(&r, p, reach, inside)?;
                Some((far, w, r, (x, y), scale))
            })
            .collect();
        // The nearest first; of two as near, the one in front.
        close.sort_by_key(|c| c.0);
        for (_, w, r, sides, scale) in close {
            for at in tries(&r, p, sides, scale) {
                if start.elapsed() > ALL {
                    return Found { what: Hold::None, at: p, full };
                }
                // Covered by another window, or no edge there after all: a press would not take hold.
                match ask(at) {
                    (root, Hit::Holds(what @ Hold::Size(..))) if root == w => {
                        return Found { what, at, full: false };
                    }
                    _ => {}
                }
            }
        }
        Found { what: Hold::None, at: p, full }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const R: RECT = RECT { left: 100, top: 100, right: 500, bottom: 400 };

    fn sides(p: (i32, i32), inside: i32) -> Option<(i32, i32)> {
        near(&R, p, (30, 20), inside).map(|n| (n.1, n.2))
    }

    #[test]
    fn a_finger_beside_an_edge_means_that_edge() {
        assert_eq!(sides((80, 250), 0), Some((-1, 0)));
        assert_eq!(sides((525, 250), 0), Some((1, 0)));
        assert_eq!(sides((300, 85), 0), Some((0, -1)));
        assert_eq!(sides((300, 415), 0), Some((0, 1)));
        assert_eq!(sides((515, 410), 0), Some((1, 1)));
        assert_eq!(sides((60, 250), 0), None, "out of reach");
        assert_eq!(sides((300, 425), 0), None, "out of reach");
    }

    #[test]
    fn the_content_stays_the_contents() {
        assert_eq!(sides((108, 250), 12), Some((-1, 0)));
        assert_eq!(sides((495, 395), 12), Some((1, 1)));
        assert_eq!(sides((120, 250), 12), None);
        assert_eq!(sides((300, 250), 12), None);
    }

    #[test]
    fn a_small_window_is_not_all_edge() {
        let r = RECT { left: 0, top: 0, right: 40, bottom: 40 };
        assert_eq!(near(&r, (20, 20), (9, 9), 12), None);
    }

    #[test]
    fn the_first_try_is_outside_and_beside_the_finger() {
        assert_eq!(tries(&R, (90, 250), (-1, 0), 96)[0], (96, 250));
        assert_eq!(tries(&R, (510, 410), (1, 1), 192)[0], (507, 407));
    }

    /// Looks at the real desktop round one point grid and says only how many of each it found and how long it took.
    #[test]
    #[ignore = "looks at the real desktop"]
    fn the_real_desktop() {
        let mut count = std::collections::BTreeMap::<String, usize>::new();
        let (mut slowest, mut sum, mut n) = (Duration::ZERO, Duration::ZERO, 0);
        for y in (4..1080).step_by(24) {
            for x in (4..1920).step_by(24) {
                let t = Instant::now();
                let f = at((x, y), (30, 30));
                let took = t.elapsed();
                slowest = slowest.max(took);
                sum += took;
                n += 1;
                *count.entry(format!("{:?} moved={} full={}", f.what, f.at != (x, y), f.full)).or_default() += 1;
            }
        }
        println!("{count:#?} slowest {slowest:?} mean {:?}", sum / n);
    }
}
