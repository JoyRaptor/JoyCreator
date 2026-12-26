//! Needs a real graphics chip, so ignored by default. Uses a made-up picture, never the screen.
//! `JOYPORTAL_STREAM=path` also writes the stream there, for another program to check.

use windows::Win32::Graphics::Dxgi::Common::DXGI_FORMAT_B8G8R8A8_UNORM;

use super::convert::{Converter, fit};
use super::*;
use crate::annexb;

fn draw(chip: &Chip, t: &ID3D11Texture2D, step: u32, bgra: [u8; 4]) {
    let (w, h) = chip.size;
    let mut pixels = vec![0u8; (w * h * 4) as usize];
    for (i, p) in pixels.as_chunks_mut::<4>().0.iter_mut().enumerate() {
        let x = i as u32 % w;
        // Noise in the top half, new for every step: the rate control has to work. One flat colour below.
        let cell = (x / 4) ^ (i as u32 / w / 4).wrapping_mul(7919) ^ step.wrapping_mul(104_729);
        let noise = i as u32 / w < h / 2;
        let grey = 96 + (cell.wrapping_mul(2_654_435_761) >> 26) as u8;
        p.copy_from_slice(&if noise { [grey, grey, grey, 255] } else { bgra });
    }
    unsafe {
        chip.context
            .UpdateSubresource(t, 0, None, pixels.as_ptr().cast(), w * 4, 0)
    };
}

#[test]
fn fits_inside() {
    assert_eq!(fit((2880, 1800), (1920, 1080)), (96, 0, 1728, 1080));
    assert_eq!(fit((1920, 1080), (1920, 1080)), (0, 0, 1920, 1080));
}

#[test]
#[ignore = "needs a graphics chip with a hardware encoder"]
fn stream_is_plain_and_controllable() {
    start().unwrap();
    let mut chip = open_screen(0).unwrap();
    chip.size = (1280, 720); // the picture we make, not the screen
    let source = texture(
        &chip.device,
        chip.size,
        DXGI_FORMAT_B8G8R8A8_UNORM,
        D3D11_BIND_RENDER_TARGET.0 as u32,
        false,
    )
    .unwrap();
    let mut convert = Converter::new(&chip, &source, chip.size).unwrap();
    let settings = EncodeSettings {
        size: chip.size,
        fps: 60,
        bitrate: 8_000_000,
    };
    let mut enc = Encoder::new(&chip, settings).unwrap();
    let mut dec = Decoder::new(&chip, chip.size).unwrap();
    let mut stream = Vec::new();
    let (mut sizes, mut keys, mut decoded) = (Vec::new(), Vec::new(), 0);
    for i in 0..240u32 {
        draw(&chip, &source, i.min(180), [0, 0, 255, 255]); // red; still from 180 on
        if i == 60 {
            enc.request_key().unwrap();
        }
        if i == 90 {
            enc.set_bitrate(1_000_000).unwrap();
        }
        let frames = enc
            .encode(&convert.run().unwrap(), u64::from(i) * 16_667)
            .unwrap();
        assert_eq!(frames.len(), 1, "one in, one out, at frame {i}");
        let f = &frames[0];
        if f.key {
            assert!(annexb::has(&f.data, annexb::SPS) && annexb::has(&f.data, annexb::PPS));
            keys.push(i);
        }
        sizes.push(f.data.len());
        stream.extend_from_slice(&f.data);
        for d in dec.decode(&f.data, f.capture_us).unwrap() {
            decoded += 1;
            let [y, u, v] = dec.pixel(&d, 640, 600).unwrap();
            // BT.709 limited red is 63, 102, 240.
            assert!(
                y.abs_diff(63) < 6 && u.abs_diff(102) < 6 && v.abs_diff(240) < 6,
                "{y} {u} {v}"
            );
        }
    }
    let mean = |r: std::ops::Range<usize>| sizes[r.clone()].iter().sum::<usize>() / r.len();
    println!(
        "encoder {} refused {:?}\nkeys at {keys:?}, decoded {decoded} of 240\nbytes a frame: at 8 Mbit {}, at 1 Mbit {}, still picture {}",
        enc.name,
        enc.refused,
        mean(30..90),
        mean(130..180),
        mean(200..240)
    );
    assert!(keys.first() == Some(&0) && keys.iter().any(|&k| (60..63).contains(&k)));
    assert!(
        mean(130..180) * 2 < mean(30..90),
        "bitrate did not come down"
    );
    assert!(
        mean(200..240) < 4_000,
        "a still picture should cost little, not be padded out"
    );
    assert_eq!(decoded, 240);
    if let Ok(path) = std::env::var("JOYPORTAL_STREAM") {
        std::fs::write(path, stream).unwrap();
    }
}

/// Captures and encodes the real main screen for three seconds, decodes it again and prints counts and times. No
/// picture is kept or written anywhere.
#[test]
#[ignore = "looks at the real screen"]
fn the_real_screen_is_served() {
    use crate::ScreenSource;
    let screens = WindowsScreens.screens();
    println!("{screens:?}");
    let mut live = WindowsScreens.open(0, 1920, 60, 8_000_000).unwrap();
    let size = live.size();
    let chip = open_screen(0).unwrap();
    let mut decoder = Decoder::new(&chip, size).unwrap();
    let (mut ages, mut bytes, mut pictures, mut decoded, mut pointer) = (Vec::new(), 0, 0, 0, 0);
    let start = std::time::Instant::now();
    let mut asked = start;
    live.request_key();
    while start.elapsed().as_secs() < 3 {
        // A still screen gives nothing by itself.
        if asked.elapsed().as_millis() > 100 {
            live.request_key();
            asked = std::time::Instant::now();
        }
        let step = live.step(8, true).unwrap();
        pointer += usize::from(step.pointer.is_some());
        for f in step.frames {
            ages.push(now_us().saturating_sub(f.capture_us) as f64 / 1000.0);
            bytes += f.data.len();
            pictures += 1;
            decoded += decoder.decode(&f.data, f.capture_us).unwrap().len();
        }
    }
    println!(
        "{size:?}: {pictures} pictures, {decoded} decoded, {} bytes each, pointer news {pointer}, age ms {:?}",
        bytes / pictures.max(1),
        crate::stats::spread(&ages)
    );
    assert!(!live.headers().is_empty());
    assert!(pictures > 0 && decoded > 0);
}
