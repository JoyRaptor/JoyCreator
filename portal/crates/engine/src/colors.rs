//! Each of the owner's devices has its own gradient, the one nearest the main colour of its wallpaper. The engine
//! decides, from nothing but which devices there are and what each wishes, so that all devices agree.

use std::{collections::HashMap, fs, path::Path};

use joyportal_contract::DeviceId;
use joyportal_link::lock;
use serde_json::{Value, json};

use crate::core::{Inner, hex, unhex};

/// Name and main hue (OKLCH degrees), around the circle.
const WHEEL: [(&str, u16); 10] = [
    ("Rose", 15),
    ("Tangerine", 51),
    ("Amber", 87),
    ("Lime", 123),
    ("Mint", 159),
    ("Lagoon", 195),
    ("Sky", 231),
    ("Iris", 267),
    ("Violet", 303),
    ("Orchid", 339),
];
/// The lightness of every stop: even, and bright enough for text on #0b0a12.
const LIGHT: f64 = 0.78;
/// How far the outer stops lie from the main hue.
const SPREAD: f64 = 20.0;

/// OKLCH to sRGB without clipping: each part 0 to 1 when the colour can be shown.
fn srgb(l: f64, c: f64, h: f64) -> [f64; 3] {
    let (a, b) = (c * h.to_radians().cos(), c * h.to_radians().sin());
    let x = (l + 0.396_337_777_4 * a + 0.215_803_757_3 * b).powi(3);
    let y = (l - 0.105_561_345_8 * a - 0.063_854_172_8 * b).powi(3);
    let z = (l - 0.089_484_177_5 * a - 1.291_485_548 * b).powi(3);
    let linear = [
        4.076_741_662_1 * x - 3.307_711_591_3 * y + 0.230_969_929_2 * z,
        -1.268_438_004_6 * x + 2.609_757_401_1 * y - 0.341_319_396_5 * z,
        -0.004_196_086_3 * x - 0.703_418_614_7 * y + 1.707_614_701 * z,
    ];
    linear.map(|v| {
        if v <= 0.003_130_8 {
            12.92 * v
        } else {
            1.055 * v.powf(1.0 / 2.4) - 0.055
        }
    })
}

/// sRGB parts 0 to 1, to OKLab.
fn oklab(rgb: [f64; 3]) -> [f64; 3] {
    let [r, g, b] = rgb.map(|v| {
        if v <= 0.040_45 {
            v / 12.92
        } else {
            ((v + 0.055) / 1.055).powf(2.4)
        }
    });
    let l = (0.412_221_470_8 * r + 0.536_332_536_3 * g + 0.051_445_992_9 * b).cbrt();
    let m = (0.211_900_319_3 * r + 0.680_699_545_1 * g + 0.107_396_956_6 * b).cbrt();
    let s = (0.088_302_461_9 * r + 0.281_637_570_1 * g + 0.629_978_700_5 * b).cbrt();
    [
        0.210_454_255_3 * l + 0.793_617_785 * m - 0.004_072_046_8 * s,
        1.977_998_495_1 * l - 2.428_592_205 * m + 0.450_593_709_9 * s,
        0.025_904_037_1 * l + 0.782_771_766_2 * m - 0.808_675_766 * s,
    ]
}

/// The most chroma that can be shown at this lightness and hue, up to a calm limit.
fn chroma_at(h: f64) -> f64 {
    let (mut lo, mut hi) = (0.0, 0.19);
    for _ in 0..30 {
        let mid = (lo + hi) / 2.0;
        if srgb(LIGHT, mid, h).iter().all(|v| (0.0..=1.0).contains(v)) {
            lo = mid;
        } else {
            hi = mid;
        }
    }
    // A little inside, for the hues between two stops.
    if srgb(LIGHT, hi, h).iter().all(|v| (0.0..=1.0).contains(v)) {
        hi
    } else {
        lo
    }
}

fn stops(hue: u16) -> [String; 3] {
    [-SPREAD, 0.0, SPREAD].map(|off| {
        let h = (f64::from(hue) + off).rem_euclid(360.0);
        let [r, g, b] = srgb(LIGHT, chroma_at(h) * 0.96, h).map(|v| (v.clamp(0.0, 1.0) * 255.0).round() as u8);
        format!("#{r:02x}{g:02x}{b:02x}")
    })
}

/// `{name, stops}` of one of the ten.
fn gradient(n: usize) -> Value {
    let (name, hue) = WHEEL[n % WHEEL.len()];
    json!({"name": name, "stops": stops(hue)})
}

fn apart(a: u16, b: u16) -> u32 {
    let d = u32::from(a.abs_diff(b)) % 360;
    d.min(360 - d)
}

/// How far apart, in hue degrees, two devices' gradients are to lie where that can be had.
const APART: u32 = 70;

/// The gradient for one more device, given those already taken (not all ten). Of those at least [`APART`] from each,
/// the nearest to its wish; if none is that far, the one farthest from them.
fn next(wish: Option<u16>, taken: &[usize]) -> usize {
    let far = |n: usize| taken.iter().map(|t| apart(WHEEL[n].1, WHEEL[*t].1)).min().unwrap_or(360);
    let miss = |n: usize| wish.map_or(0, |w| apart(w, WHEEL[n].1));
    let free = || (0..WHEEL.len()).filter(|n| !taken.contains(n));
    free()
        .filter(|n| far(*n) >= APART)
        .min_by_key(|n| (miss(*n), *n))
        .or_else(|| free().min_by_key(|n| (360 - far(*n), miss(*n), *n)))
        .unwrap_or_default()
}

/// Which gradient each device gets: none twice (up to ten), far enough apart to tell them from each other, and as
/// near its wallpaper's hue as that leaves. Devices are served by id, those without a wish after the others. The
/// order given does not matter.
pub(crate) fn assign(devices: &[(DeviceId, Option<u16>)]) -> HashMap<DeviceId, usize> {
    let mut sorted = devices.to_vec();
    sorted.sort_by_key(|(id, _)| id.0);
    sorted.dedup_by_key(|(id, _)| id.0);
    let mut out = HashMap::new();
    for ten in sorted.chunks(WHEEL.len()) {
        let mut taken = Vec::new();
        let wishing = ten.iter().filter(|(_, h)| h.is_some());
        for (id, wish) in wishing.chain(ten.iter().filter(|(_, h)| h.is_none())) {
            let n = next(*wish, &taken);
            taken.push(n);
            out.insert(*id, n);
        }
    }
    out
}

/// The main colourful hue of a picture, in OKLCH degrees. `None`: it is mostly gray, black or white.
pub(crate) fn wish_of(jpeg: &[u8]) -> Option<u16> {
    let small = image::load_from_memory(jpeg).ok()?.thumbnail(64, 64).to_rgb8();
    let mut bins = [0.0f64; 36];
    let mut colorful = Vec::new();
    for p in small.pixels() {
        let [l, a, b] = oklab(p.0.map(|v| f64::from(v) / 255.0));
        let c = a.hypot(b);
        if c < 0.05 || !(0.2..=0.95).contains(&l) {
            continue;
        }
        let h = b.atan2(a).to_degrees().rem_euclid(360.0);
        bins[(h / 10.0) as usize % 36] += c;
        colorful.push((h, c));
    }
    if colorful.len() * 50 < (small.width() * small.height()) as usize {
        return None;
    }
    let near = |n: usize| bins[(n + 35) % 36] + bins[n] + bins[(n + 1) % 36];
    let top = (0..36).max_by(|a, b| near(*a).total_cmp(&near(*b)))?;
    let centre = top as f64 * 10.0 + 5.0;
    let (mut sum, mut weight) = (0.0, 0.0);
    for (h, c) in colorful {
        let off = (h - centre + 540.0).rem_euclid(360.0) - 180.0;
        if off.abs() <= 20.0 {
            (sum, weight) = (sum + off * c, weight + c);
        }
    }
    (weight > 0.0).then(|| (centre + sum / weight).round().rem_euclid(360.0) as u16)
}

/// What each device last wished, kept so that a device that is away keeps its colour.
#[derive(Default)]
pub(crate) struct Colors {
    wishes: HashMap<DeviceId, u16>,
}

impl Colors {
    pub fn load(data_dir: &Path) -> Self {
        let saved: HashMap<String, u16> = fs::read(data_dir.join("colors.json"))
            .ok()
            .and_then(|b| serde_json::from_slice::<Value>(&b).ok())
            .and_then(|v| {
                let object = v.as_object()?;
                Some(object.iter().filter_map(|(k, v)| Some((k.clone(), u16::try_from(v.as_u64()?).ok()?))).collect())
            })
            .unwrap_or_default();
        Self {
            wishes: saved
                .into_iter()
                .filter_map(|(id, h)| Some((DeviceId(unhex::<32>(&id)?), h)))
                .collect(),
        }
    }
}

/// A device's wallpaper has come: remember its wish, and say so if a colour changed. An empty or gray picture
/// wishes nothing.
pub(crate) fn wallpaper(inner: &Inner, device: DeviceId, jpeg: &[u8]) {
    let wish = wish_of(jpeg);
    {
        let mut colors = lock(&inner.colors);
        let changed = match wish {
            Some(h) => colors.wishes.insert(device, h) != Some(h),
            None => colors.wishes.remove(&device).is_some(),
        };
        if !changed {
            return;
        }
        let saved: serde_json::Map<String, Value> =
            colors.wishes.iter().map(|(id, h)| (hex(&id.0), json!(h))).collect();
        let _ = fs::write(inner.data_dir.join("colors.json"), Value::Object(saved).to_string());
    }
    inner.list_changed();
}

/// `new` is the app that `old` was, installed again: the same wish until its wallpaper comes. Saved with the next change.
pub(crate) fn carry(inner: &Inner, old: DeviceId, new: DeviceId) {
    let mut colors = lock(&inner.colors);
    if let Some(h) = colors.wishes.remove(&old) {
        colors.wishes.entry(new).or_insert(h);
    }
}

/// The colour of every device known here. The owner's own devices are placed among themselves, so that each of
/// them works out the same; others get what is left.
pub(crate) fn all(inner: &Inner, own: &[DeviceId], others: &[DeviceId]) -> HashMap<DeviceId, usize> {
    let colors = lock(&inner.colors);
    let mine: Vec<(DeviceId, Option<u16>)> = own.iter().map(|d| (*d, colors.wishes.get(d).copied())).collect();
    let mut out = assign(&mine);
    let mut others = others.to_vec();
    others.sort_by_key(|d| d.0);
    for d in others {
        let taken: Vec<usize> = out.values().copied().collect();
        let free = (0..WHEEL.len()).find(|n| !taken.contains(n)).unwrap_or(0);
        out.insert(d, free);
    }
    out
}

pub(crate) fn value(found: Option<&usize>) -> Value {
    found.map_or(Value::Null, |n| gradient(*n))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn id(n: u8) -> DeviceId {
        DeviceId([n; 32])
    }

    fn picture(rgb: [u8; 3]) -> Vec<u8> {
        let mut jpeg = Vec::new();
        image::RgbImage::from_pixel(40, 30, image::Rgb(rgb))
            .write_to(&mut std::io::Cursor::new(&mut jpeg), image::ImageFormat::Jpeg)
            .unwrap();
        jpeg
    }

    #[test]
    fn a_wallpaper_wishes_its_hue_and_gray_wishes_nothing() {
        let blue = wish_of(&picture([30, 90, 230])).unwrap();
        assert!((250..280).contains(&blue), "{blue}");
        for gray in [[128, 128, 128], [0, 0, 0], [255, 255, 255]] {
            assert_eq!(wish_of(&picture(gray)), None);
        }
    }

    fn closest(of: &HashMap<DeviceId, usize>) -> u32 {
        let hues: Vec<u16> = of.values().map(|n| WHEEL[*n].1).collect();
        let pairs = (0..hues.len()).flat_map(|i| (i + 1..hues.len()).map(move |j| (i, j)));
        pairs.map(|(i, j)| apart(hues[i], hues[j])).min().unwrap()
    }

    #[test]
    fn no_two_alike_the_same_in_any_order_and_gray_is_served_last() {
        let devices = [(id(1), Some(260)), (id(2), Some(260)), (id(3), None), (id(4), Some(15))];
        let got = assign(&devices);
        let mut back = devices;
        back.reverse();
        assert_eq!(got, assign(&back));
        // Blue, the next blue that can be told from it, rose itself, and gray what is farthest from those three.
        assert_eq!((got[&id(1)], got[&id(2)], got[&id(4)]), (7, 5, 0));
        assert!(closest(&got) >= APART, "{}", closest(&got));
        for count in [10, 23] {
            let many: Vec<_> = (0..count).map(|n| (id(n), Some(100))).collect();
            let got = assign(&many);
            assert_eq!(got.len(), usize::from(count));
            let first: std::collections::HashSet<_> = (0..10).map(|n| got[&id(n)]).collect();
            assert_eq!(first.len(), 10, "no colour twice among ten");
        }
    }

    #[test]
    fn a_few_devices_with_one_wallpaper_can_be_told_apart() {
        for wish in 0..360 {
            let least = |count: u8| closest(&assign(&(0..count).map(|n| (id(n), Some(wish))).collect::<Vec<_>>()));
            for count in 2..=5 {
                assert!(least(count) >= APART, "{count} devices, hue {wish}: {}", least(count));
            }
        }
        for count in 2..=5 {
            let same: Vec<_> = (0..count).map(|n| (id(n), Some(265))).collect();
            let worst = (0..360u16)
                .map(|w| closest(&assign(&(0..count).map(|n| (id(n), Some(w))).collect::<Vec<_>>())))
                .min()
                .unwrap();
            println!("{count} blue devices: {} degrees apart at least; any one hue: {worst}", closest(&assign(&same)));
        }
    }

    fn lch(hex: &str) -> (f64, f64, f64) {
        let part = |i: usize| f64::from(u8::from_str_radix(&hex[i..i + 2], 16).unwrap()) / 255.0;
        let [l, a, b] = oklab([part(1), part(3), part(5)]);
        (l, a.hypot(b), b.atan2(a).to_degrees())
    }

    /// As a screen blends them: in OKLCH by the shorter hue, then kept within what can be shown.
    #[test]
    fn every_gradient_stays_bright_and_colourful_along_its_length_and_can_be_read() {
        let lum = |rgb: [f64; 3]| {
            let [r, g, b] = rgb.map(|v| if v <= 0.040_45 { v / 12.92 } else { ((v + 0.055) / 1.055).powf(2.4) });
            0.2126 * r + 0.7152 * g + 0.0722 * b
        };
        let ground = lum([11.0, 10.0, 18.0].map(|v| v / 255.0));
        for (name, hue) in WHEEL {
            let s = stops(hue);
            for pair in s.windows(2) {
                let (a, b) = (lch(&pair[0]), lch(&pair[1]));
                let turn = (b.2 - a.2 + 540.0).rem_euclid(360.0) - 180.0;
                for i in 0..=50 {
                    let t = f64::from(i) / 50.0;
                    let (l, c, h) = (a.0 + (b.0 - a.0) * t, a.1 + (b.1 - a.1) * t, a.2 + turn * t);
                    // Out of what a screen shows: chroma is given up.
                    let mut shown = c;
                    while !srgb(l, shown, h).iter().all(|v| (-0.002..=1.002).contains(v)) {
                        shown -= 0.001;
                    }
                    assert!(shown >= 0.8 * a.1.min(b.1), "{name} grays at {t}: {shown} of {}", a.1.min(b.1));
                    assert!(l >= a.0.min(b.0) - 0.005, "{name} dips at {t}");
                    let ratio = (lum(srgb(l, shown, h).map(|v| v.clamp(0.0, 1.0))) + 0.05) / (ground + 0.05);
                    assert!(ratio >= 4.5, "{name} at {t}: contrast {ratio}");
                }
            }
        }
    }
}
