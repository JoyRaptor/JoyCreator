//! Windows' three kinds of pointer picture, made into one: red, green, blue, solidness.

use crate::PointerImage;

/// The largest side sent; a larger pointer is halved until it fits.
const SIDE_MAX: u32 = 128;

/// `kind` 1 is two one-bit masks (`height` counts both), 2 is BGRA, 4 is BGRA whose fourth byte says "copy" (0) or
/// "invert what is under" (255). Inverting cannot be said in RGBA: it becomes black with a white edge left to luck,
/// that is, solid black, and the device that watches gives a dark pointer its light. `None` when the bytes do not fit the size.
pub fn to_rgba(
    kind: u32,
    width: u32,
    height: u32,
    pitch: u32,
    hot: (i32, i32),
    bytes: &[u8],
) -> Option<PointerImage> {
    let (w, p) = (width as usize, pitch as usize);
    let h = if kind == 1 { height / 2 } else { height } as usize;
    if w == 0 || h == 0 || w > 1024 || h > 1024 || bytes.len() < p * height as usize {
        return None;
    }
    let mut out = vec![0u8; w * h * 4];
    for y in 0..h {
        for x in 0..w {
            let px = if kind == 1 {
                let bit = |row: usize| {
                    bytes
                        .get(row * p + x / 8)
                        .is_some_and(|b| b & (0x80 >> (x % 8)) != 0)
                };
                match (bit(y), bit(y + h)) {
                    (false, false) => [0, 0, 0, 255],
                    (false, true) => [255, 255, 255, 255],
                    (true, false) => [0, 0, 0, 0],
                    (true, true) => [0, 0, 0, 255],
                }
            } else {
                let s = bytes.get(y * p + x * 4..y * p + x * 4 + 4)?;
                match kind {
                    4 if s[3] == 0 => [s[2], s[1], s[0], 255],
                    4 if s[..3] == [0, 0, 0] => [0, 0, 0, 0],
                    4 => [0, 0, 0, 255],
                    _ => [s[2], s[1], s[0], s[3]],
                }
            };
            out[(y * w + x) * 4..][..4].copy_from_slice(&px);
        }
    }
    let (mut w, mut h) = (w as u32, h as u32);
    let (mut hx, mut hy) = (hot.0.max(0) as u32, hot.1.max(0) as u32);
    while w > SIDE_MAX || h > SIDE_MAX {
        let (nw, nh) = ((w / 2).max(1), (h / 2).max(1));
        let mut small = Vec::with_capacity((nw * nh * 4) as usize);
        for y in 0..nh {
            for x in 0..nw {
                let at = ((y * 2 * w + x * 2) * 4) as usize;
                small.extend_from_slice(&out[at..at + 4]);
            }
        }
        (out, w, h, hx, hy) = (small, nw, nh, hx / 2, hy / 2);
    }
    Some(PointerImage {
        width: w as u16,
        height: h as u16,
        hot_x: hx.min(w - 1) as u16,
        hot_y: hy.min(h - 1) as u16,
        rgba: out,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn each_kind() {
        let c = to_rgba(2, 1, 1, 4, (0, 0), &[1, 2, 3, 4]).unwrap();
        assert_eq!(c.rgba, [3, 2, 1, 4]);
        // Two pixels: see-through, then white.
        let m = to_rgba(1, 2, 2, 1, (1, 0), &[0b1000_0000, 0b0100_0000]).unwrap();
        assert_eq!(m.rgba, [0, 0, 0, 0, 255, 255, 255, 255]);
        assert_eq!((m.height, m.hot_x), (1, 1));
        let big = to_rgba(2, 256, 256, 1024, (100, 60), &vec![9; 256 * 1024]).unwrap();
        assert_eq!((big.width, big.hot_x, big.hot_y, big.rgba.len()), (128, 50, 30, 65536));
        assert_eq!(to_rgba(2, 4, 4, 16, (0, 0), &[0; 8]), None);
    }
}
