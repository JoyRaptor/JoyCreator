// Joy Portal's sign. `build.rs` reads this file too, for the icon in the program's own file.

/// A round gradient ring, pink to violet to blue, as RGBA.
pub(crate) fn ring(size: u32) -> Vec<u8> {
    let stops = [[255.0, 79.0, 154.0], [177.0, 77.0, 255.0], [56.0, 200.0, 255.0]];
    let half = size as f32 / 2.0;
    let mut out = Vec::with_capacity((size * size * 4) as usize);
    for y in 0..size {
        for x in 0..size {
            let (dx, dy) = (x as f32 + 0.5 - half, y as f32 + 0.5 - half);
            let far = (dx * dx + dy * dy).sqrt();
            let t = (x + y) as f32 / (2.0 * size as f32) * 2.0;
            let (a, b) = (stops[t as usize % 2], stops[t as usize % 2 + 1]);
            for i in 0..3 {
                out.push((a[i] + (b[i] - a[i]) * t.fract()) as u8);
            }
            // Both edges fade over one pixel.
            let inside = (far - half * 0.5 + 0.5).min(half * 0.96 - far + 0.5).clamp(0.0, 1.0);
            out.push((inside * 255.0) as u8);
        }
    }
    out
}
