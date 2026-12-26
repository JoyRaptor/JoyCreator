//! The ruler: change a window of our own at a known instant and time the change through the pipeline.
//!
//! `ruler latency [native|1080p] [delay_ms]`: fails (exit 1) when the 95th of change to decoded is over the limit.
//! `ruler load [native|1080p] [seconds]`: 60 changes a second from another process; processor use of this one.
//! `ruler still [native|1080p] [seconds]`: count what is sent while we change nothing.
//! Only numbers are reported. No picture is kept.

use std::collections::HashMap;
use std::time::{Duration, Instant};

#[cfg(windows)]
fn main() {
    use joyportal_screen::stats::spread;
    use joyportal_screen::win::*;

    const LIMIT_MS: f64 = 60.0;
    let args: Vec<String> = std::env::args().skip(1).collect();
    let arg = |n: usize, d: &str| args.get(n).cloned().unwrap_or_else(|| d.into());
    let mode = arg(0, "latency");
    start().expect("start");

    if mode == "paint" {
        let seconds: u64 = arg(1, "10").parse().expect("seconds");
        let w = TestWindow::new(80, 80, 1280, 800, 0x00ffffff, WindowKind::Plain).expect("window");
        let begun = Instant::now();
        let mut n = 0u64;
        while begun.elapsed() < Duration::from_secs(seconds) {
            w.paint_bars(0x00ffffff, (n * 7 % 160) as i32, 160);
            n += 1;
            let due = Duration::from_micros(n * 16_667);
            std::thread::sleep(due.saturating_sub(begun.elapsed()));
        }
        return;
    }

    let target = if arg(1, "native") == "native" {
        Target::Native
    } else {
        Target::Size(1920, 1080)
    };
    let mut live = LiveScreen::new(0, target, 60, 20_000_000).expect("live screen");
    println!(
        "pid {}\nchip (captures and encodes): {}\nencoder: {} (refused: {:?})\nscreen {:?}, picture {:?}",
        std::process::id(),
        live.chip.name,
        live.encoder.name,
        live.encoder.refused,
        live.chip.size,
        live.size
    );
    let show = |name: &str, v: &[f64]| match spread(v) {
        Some(s) => println!(
            "{name}: median {:.1} p95 {:.1} worst {:.1} ms (n={})",
            s.median, s.p95, s.worst, s.n
        ),
        None => println!("{name}: no samples"),
    };

    match mode.as_str() {
        "latency" => {
            live.test_delay = Duration::from_millis(arg(2, "0").parse().expect("delay"));
            let (x, y) = (live.chip.origin.0 + 100, live.chip.origin.1 + 100);
            let window = TestWindow::new(x, y, 320, 240, 0, WindowKind::Plain).expect("window");
            let centre = live.place(x + 160, y + 120);
            let mut decoder = Decoder::new(&live.chip, live.size).expect("decoder");
            let (mut presented, mut encoded, mut decoded) = (Vec::new(), Vec::new(), Vec::new());
            // capture time (when Windows presented the picture) -> encoded at
            let mut frames: HashMap<u64, u64> = HashMap::new();
            // What white and black read as here: a dimmed or HDR screen changes them.
            let mut level = |colour: u32| {
                window.paint(colour);
                std::thread::sleep(Duration::from_millis(500));
                let mut luma = 0;
                for _ in 0..5 {
                    live.request_key();
                    for f in live.step(50).expect("step").frames {
                        for d in decoder.decode(&f.data, f.capture_us).expect("decode") {
                            luma = decoder.pixel(&d, centre.0, centre.1).expect("pixel")[0];
                        }
                    }
                }
                i32::from(luma)
            };
            let (high, low) = (level(0x00ffffff), level(0));
            println!("white reads {high}, black reads {low}");
            assert!(high - low > 60, "the window cannot be seen");
            let quarter = (high - low) / 4;
            let (mut white, mut pending, mut missed, mut done) = (false, None::<u64>, 0, 0);
            let mut next = now_us() + 1_000_000;
            let mut seed = now_us() | 1;
            let mut waiting = false;
            while done < 200 {
                if pending.is_none() && now_us() >= next {
                    white = !white;
                    pending = Some(now_us());
                    window.paint(if white { 0x00ffffff } else { 0 });
                }
                waiting |= pending.is_some();
                let step = live
                    .step(if pending.is_some() { 20 } else { 5 })
                    .expect("step");
                let at = now_us();
                for f in &step.frames {
                    frames.insert(f.capture_us, at);
                    for d in decoder.decode(&f.data, f.capture_us).expect("decode") {
                        let decoded_at = now_us();
                        let Some(enc_at) = frames.remove(&d.capture_us) else {
                            continue;
                        };
                        let luma = decoder.pixel(&d, centre.0, centre.1).expect("pixel")[0];
                        let Some(t0) = pending else { continue };
                        let luma = i32::from(luma);
                        if if white {
                            luma > high - quarter
                        } else {
                            luma < low + quarter
                        } {
                            let ms = |t: u64| t.saturating_sub(t0) as f64 / 1000.0;
                            presented.push(ms(d.capture_us));
                            encoded.push(ms(enc_at));
                            decoded.push(ms(decoded_at));
                            pending = None;
                            done += 1;
                        }
                    }
                }
                if pending.is_some_and(|t| now_us() - t > 1_000_000) {
                    pending = None;
                    missed += 1;
                    done += 1;
                }
                if pending.is_none() && std::mem::take(&mut waiting) {
                    seed ^= seed << 13;
                    seed ^= seed >> 7;
                    seed ^= seed << 17;
                    next = now_us() + 100_000 + seed % 100_000; // never in step with the screen
                }
            }
            show("change -> presented by Windows", &presented);
            show("change -> encoded", &encoded);
            show("change -> decoded", &decoded);
            println!("missed: {missed}");
            let p95 = spread(&decoded).map_or(f64::INFINITY, |s| s.p95);
            let pass = p95 <= LIMIT_MS && missed == 0;
            println!(
                "{} (limit: p95 {LIMIT_MS} ms, none missed)",
                if pass { "PASS" } else { "FAIL" }
            );
            if !pass {
                drop(window);
                std::process::exit(1);
            }
        }
        "load" | "still" => {
            let seconds: u64 = arg(2, "20").parse().expect("seconds");
            let painter = (mode == "load").then(|| {
                let me = std::env::current_exe().expect("exe");
                let child = std::process::Command::new(me)
                    .args(["paint", &(seconds + 2).to_string()])
                    .spawn();
                child.expect("painter")
            });
            // Let the first picture and the painter's window pass.
            let warm = Instant::now();
            while warm.elapsed() < Duration::from_secs(1) {
                live.step(16).expect("step");
            }
            let (begun, cpu) = (Instant::now(), cpu_time_us());
            let (mut n, mut bytes, mut keys, mut cursor, mut ours) = (0, 0, 0, 0, Vec::new());
            while begun.elapsed() < Duration::from_secs(seconds) {
                let step = live.step(100).expect("step");
                cursor += u32::from(step.cursor.is_some());
                for f in &step.frames {
                    n += 1;
                    bytes += f.data.len();
                    keys += u32::from(f.key);
                }
                for f in &step.frames {
                    ours.push(now_us().saturating_sub(f.capture_us) as f64 / 1000.0);
                }
            }
            let wall = begun.elapsed().as_secs_f64();
            let cpu = (cpu_time_us() - cpu) as f64 / 1e6;
            println!(
                "{n} frames in {wall:.1} s = {:.1} a second, {keys} key, {cursor} pointer updates",
                n as f64 / wall
            );
            println!("{:.2} Mbit/s", bytes as f64 * 8.0 / wall / 1e6);
            let cores = std::thread::available_parallelism().map_or(1, |c| c.get());
            println!(
                "processor: {:.1}% of one core, {:.2}% of the machine",
                cpu / wall * 100.0,
                cpu / wall * 100.0 / cores as f64
            );
            show("presented -> encoded", &ours);
            if let Some(mut p) = painter {
                let _ = p.wait();
            }
        }
        other => println!("unknown mode {other}"),
    }
}

#[cfg(not(windows))]
fn main() {}
