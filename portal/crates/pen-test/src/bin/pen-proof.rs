//! Proves by program what the pen test can prove in its own window. Say `pen-proof raw` to see every message as well.
//! It draws only in its own window, and stops when another window comes in front.

use std::io::Write;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use joyportal_contract::pen::{BUTTON, ERASER, Point, TILT_KNOWN, TOUCHING};
use joyportal_pen_test::paper::{self, Got, Paper, Scaling};
use joyportal_pen_test::picture;
use joyportal_pen_test::sender::{Glass, Phase, Screen, Sender, from_pixel, from_windows_pressure};
use joyportal_pen_test::trip::{self, Packer};
use joyportal_pen_test::win::{self, Ink, Report, Sent};

const IN_RANGE: u32 = 2;
const IN_CONTACT: u32 = 4;
const PRIMARY: u32 = 0x2000;
const CANCELED: u32 = 0x8000;
const DOWN: u32 = 0x246;
const UP: u32 = 0x247;
const UPDATE: u32 = 0x245;
const CAPTURE_LOST: u32 = 0x24C;

type Res<T> = Result<T, String>;

/// Writes to the screen and to a file.
struct Out(std::fs::File, u32, u32);

impl Out {
    fn say(&mut self, s: impl AsRef<str>) {
        println!("{}", s.as_ref());
        let _ = writeln!(self.0, "{}", s.as_ref());
    }
    fn check(&mut self, ok: bool, what: impl AsRef<str>) {
        if ok {
            self.1 += 1
        } else {
            self.2 += 1
        }
        self.say(format!(
            "{} {}",
            if ok { "PASS" } else { "FAIL" },
            what.as_ref()
        ));
    }
}

fn main() {
    win::real_pixels();
    let args: Vec<String> = std::env::args().collect();
    if args.get(1).is_some_and(|a| a == "hold") {
        return hold(&args);
    }
    let raw = args.get(1).is_some_and(|a| a == "raw");
    let place = std::env::current_exe()
        .unwrap()
        .with_file_name("pen-proof-result.txt");
    let mut out = Out(std::fs::File::create(&place).expect("result file"), 0, 0);
    if let Err(why) = all(&mut out, raw) {
        out.say(format!("STOPPED: {why}"));
        out.2 += 1;
    }
    let (good, bad) = (out.1, out.2);
    out.say(format!(
        "{good} passed, {bad} failed or stopped. Saved in {}",
        place.display()
    ));
    std::process::exit((bad > 0) as i32);
}

fn ink(window: isize) -> Res<Ink> {
    Ink::new(Box::new(move |x, y| {
        win::front() == window && win::root_at(x, y) == window
    }))
    .map_err(|e| format!("Windows gives no pen to inject with: error {e}"))
}

/// Our window over the whole main screen, a sender that may draw only there, and what was sent.
struct Bench {
    paper: Paper,
    screen: Screen,
    sender: Sender<Ink>,
    log: Arc<Mutex<Vec<Sent>>>,
    pack: Packer,
}

impl Bench {
    fn new(scaling: Scaling) -> Res<Bench> {
        let screens = win::screens();
        let screen = *screens.first().ok_or("no screen")?;
        let k = if scaling == Scaling::Unaware {
            win::scale()
        } else {
            1.0
        };
        let size = |v: u32| (v as f64 / k).round() as u32;
        let paper = Paper::open(
            Screen {
                left: 0,
                top: 0,
                width: size(screen.width),
                height: size(screen.height),
            },
            scaling,
        );
        if !paper.in_front() {
            return Err(format!(
                "the test window does not come in front (desktop with input: {:?}, window in front: {}). \
                 Is the computer locked? Nothing was injected",
                win::input_desktop(),
                win::front()
            ));
        }
        let mut ink = ink(paper.window)?;
        let log = Arc::new(Mutex::new(Vec::new()));
        ink.log = Some(log.clone());
        Ok(Bench {
            paper,
            screen,
            sender: Sender::new(ink, screens),
            log,
            pack: Packer::default(),
        })
    }

    fn at(&self, x: i32, y: i32, pressure: u32, flags: u8) -> Point {
        Point {
            x: from_pixel(x, self.screen.width),
            y: from_pixel(y, self.screen.height),
            pressure: if flags & TOUCHING != 0 {
                from_windows_pressure(pressure)
            } else {
                0
            },
            flags,
            ..Default::default()
        }
    }

    /// Sends the points as another device would, `batch` to a message, `gap` between points. Gives what was sent and
    /// what came.
    fn run(&mut self, pts: &[Point], gap: Duration, batch: usize) -> Res<(Vec<Sent>, Vec<Got>)> {
        paper::take();
        self.log.lock().unwrap().clear();
        let start = Instant::now();
        for (n, some) in pts.chunks(batch).enumerate() {
            let due = gap * (n * batch) as u32;
            while start.elapsed() < due {
                if due - start.elapsed() > Duration::from_micros(1500) {
                    std::thread::sleep(Duration::from_micros(500));
                }
            }
            for f in self.pack.points(0, some).map_err(|e| format!("{e:?}"))? {
                self.give(&f)?;
            }
        }
        let f = self.pack.gone().map_err(|e| format!("{e:?}"))?;
        self.give(&f)?;
        std::thread::sleep(Duration::from_millis(150));
        Ok((std::mem::take(&mut self.log.lock().unwrap()), paper::take()))
    }

    fn give(&mut self, frame: &[u8]) -> Res<()> {
        let m = trip::open(frame).map_err(|e| format!("{e:?}"))?;
        self.sender
            .take(&m)
            .map_err(|why| format!("the pen was lifted: {why:?}"))
    }
}

/// Everything that came while the pen was near, with the time it came.
fn flat(got: &[Got]) -> Vec<(u32, i64, Report)> {
    got.iter()
        .filter(|g| matches!(g.message, DOWN | UP | UPDATE))
        .flat_map(|g| g.reports.iter().map(move |r| (g.message, g.at, *r)))
        .filter(|(m, _, r)| r.flags & IN_RANGE != 0 || *m == UP)
        .collect()
}

/// Compares one by one. Gives what differs, in words.
fn compare(sent: &[Sent], got: &[Got]) -> (bool, String) {
    let sent: Vec<&Sent> = sent
        .iter()
        .filter(|s| s.frame.phase != Phase::Leave)
        .collect();
    let got = flat(got);
    let (mut off, mut pressure, mut tilt, mut touch) = (0, 0, 0, 0);
    let mut first = None;
    for (n, (s, (_, _, r))) in sent.iter().zip(&got).enumerate() {
        let f = &s.frame;
        let far = (f.x - r.x).abs().max((f.y - r.y).abs());
        off = off.max(far);
        let wrong = (
            f.pressure != r.pressure,
            f.tilt.is_some_and(|t| t != r.tilt),
            matches!(f.phase, Phase::Down | Phase::Move) != (r.flags & IN_CONTACT != 0),
        );
        pressure += wrong.0 as u32;
        tilt += wrong.1 as u32;
        touch += wrong.2 as u32;
        if first.is_none() && (far > 0 || wrong.0 || wrong.1 || wrong.2) {
            first = Some(format!(
                " First difference, number {n}: sent {f:?}, came {r:?}"
            ));
        }
    }
    let ok =
        !sent.is_empty() && sent.len() == got.len() && off == 0 && pressure + tilt + touch == 0;
    let words = format!(
        "sent {}, came {}; furthest from its place {off} px; wrong pressure {pressure}, wrong tilt {tilt}, wrong touch {touch}.{}",
        sent.len(),
        got.len(),
        first.unwrap_or_default()
    );
    (ok, words)
}

fn percent(v: &mut [f64], p: f64) -> f64 {
    v.sort_by(f64::total_cmp);
    v.get(((v.len() as f64 * p) as usize).min(v.len().saturating_sub(1)))
        .copied()
        .unwrap_or(f64::NAN)
}

/// Milliseconds from just before injecting to arrival.
fn delays(sent: &[Sent], got: &[Got]) -> Vec<f64> {
    let k = 1000.0 / win::ticks_per_second() as f64;
    let sent = sent.iter().filter(|s| s.frame.phase != Phase::Leave);
    sent.zip(flat(got))
        .map(|(s, (_, at, _))| (at - s.at) as f64 * k)
        .collect()
}

fn all(out: &mut Out, raw: bool) -> Res<()> {
    let ms = Duration::from_millis;
    let mut b = Bench::new(Scaling::Knows)?;
    let (w, h) = (b.screen.width as i32, b.screen.height as i32);
    out.say(format!(
        "Main screen {w} x {h} real pixels, scaling {:.0} %",
        win::scale() * 100.0
    ));

    // A small stroke first: what does a message look like at all?
    let pts: Vec<Point> = (0..6)
        .map(|i| {
            b.at(
                700 + 20 * i,
                600,
                300 + 10 * i as u32,
                if (2..5).contains(&i) { TOUCHING } else { 0 },
            )
        })
        .collect();
    let (sent, got) = b.run(&pts, ms(5), 1)?;
    if raw {
        got.iter()
            .for_each(|g| out.say(format!("  {:#x} {:x?}", g.message, g.reports)));
    }
    let r = flat(&got);
    let (ok, words) = compare(&sent, &got);
    out.check(ok, format!("a small stroke: {words}"));
    out.check(
        r.iter().any(|x| x.0 == DOWN && x.2.change == 1)
            && r.iter().any(|x| x.0 == UP && x.2.change == 2),
        "touch and lift are marked as the pen's first button (Krita 4.1.7 looks at this)",
    );
    out.check(
        !r.is_empty() && r.iter().all(|x| x.2.flags & PRIMARY != 0),
        "the pen counts as the main pointer (Krita 4.1.7 ignores others)",
    );

    let mut pts = vec![b.at(200, 200, 0, 0)];
    pts.extend((1..=1024).map(|p| b.at(200 + p as i32, 200 + p as i32 / 8, p, TOUCHING)));
    let (sent, got) = b.run(&pts, ms(3), 1)?;
    let mut seen: Vec<u32> = flat(&got)
        .iter()
        .filter(|x| x.2.flags & IN_CONTACT != 0)
        .map(|x| x.2.pressure)
        .collect();
    seen.sort();
    seen.dedup();
    let (ok, words) = compare(&sent, &got);
    out.check(
        ok && seen.len() == 1024,
        format!("pressure: {} different steps came. {words}", seen.len()),
    );

    let lean: Vec<(i16, i16)> = (-90..=90)
        .map(|a| (a, 0))
        .chain((-90..=90).map(|a| (0, a)))
        .chain([(30, -45), (-60, 60)])
        .collect();
    let pts: Vec<Point> = lean
        .iter()
        .enumerate()
        .map(|(i, &(x, y))| Point {
            tilt_x: x * 100,
            tilt_y: y * 100,
            ..b.at(300 + 3 * i as i32, 500, 500, TOUCHING | TILT_KNOWN)
        })
        .collect();
    let (sent, got) = b.run(&pts, ms(3), 1)?;
    let (ok, words) = compare(&sent, &got);
    out.check(ok, format!("tilt, -90 to 90 degrees both ways: {words}"));

    let pts: Vec<Point> = (0..200).map(|i| b.at(300 + 4 * i, 700, 0, 0)).collect();
    let (sent, got) = b.run(&pts, ms(5), 1)?;
    let (ok, words) = compare(&sent, &got);
    out.check(
        ok && !got.iter().any(|g| g.message == DOWN),
        format!("hover without touching: {words}"),
    );

    for (name, flag, near, touch) in [("side button", BUTTON, 1, 1), ("eraser", ERASER, 2, 4)] {
        let pts: Vec<Point> = (0..60)
            .map(|i| {
                b.at(
                    300 + 5 * i,
                    900,
                    400,
                    flag | if (20..40).contains(&i) { TOUCHING } else { 0 },
                )
            })
            .collect();
        let (sent, got) = b.run(&pts, ms(5), 1)?;
        let r = flat(&got);
        let want = |contact: bool, bit: u32| {
            let mut all = r
                .iter()
                .filter(|x| (x.2.flags & IN_CONTACT != 0) == contact && x.0 != UP)
                .peekable();
            all.peek().is_some() && all.all(|x| x.2.pen & bit != 0)
        };
        let (ok, words) = compare(&sent, &got);
        out.check(
            ok && want(false, near) && want(true, touch),
            format!("{name}, hovering and touching: {words}"),
        );
        if let Some(d) = r.iter().find(|x| x.0 == DOWN) {
            out.say(format!(
                "     when it touches: pen bits {:#x}, pointer bits {:#x}, button change {}",
                d.2.pen, d.2.flags, d.2.change
            ));
        }
    }

    // 1,000 points a second is several times faster than a real pen.
    let curve = |b: &Bench, n: usize| -> Vec<Point> {
        (0..n)
            .map(|i| {
                let a = i as f64 / 60.0;
                let (x, y) = (
                    w as f64 * (0.5 + 0.42 * (a * 1.3).sin()),
                    h as f64 * (0.5 + 0.42 * a.cos()),
                );
                b.at(x as i32, y as i32, 1 + (i as u32 * 7) % 1024, TOUCHING)
            })
            .collect()
    };
    let pts = curve(&b, 3000);
    let (sent, got) = b.run(&pts, ms(1), 1)?;
    let (ok, words) = compare(&sent, &got);
    out.check(ok, format!("fast stroke, 1,000 points a second: {words}"));
    let (sent, got) = b.run(&pts, ms(1), 64)?;
    let (ok, words) = compare(&sent, &got);
    out.check(ok, format!("late stroke, 64 points at once: {words}"));

    let mut pts = Vec::new();
    for i in 0..=200 {
        pts.push(b.at(i * (w - 1) / 200, 0, 500, TOUCHING));
    }
    for i in 0..=200 {
        pts.push(b.at(w - 1, i * (h - 1) / 200, 500, TOUCHING));
    }
    for i in 0..=200 {
        pts.push(b.at(w - 1 - i * (w - 1) / 200, h - 1, 500, TOUCHING));
    }
    for i in 0..=200 {
        pts.push(b.at(0, h - 1 - i * (h - 1) / 200, 500, TOUCHING));
    }
    let (sent, got) = b.run(&pts, ms(3), 1)?;
    let (ok, words) = compare(&sent, &got);
    out.check(ok, format!("all four edges and corners: {words}"));

    let pts = curve(&b, 2000);
    let (sent, got) = b.run(&pts, ms(5), 1)?;
    let (ok, words) = compare(&sent, &got);
    let mut d = delays(&sent, &got);
    out.check(ok, format!("steady stroke, 200 points a second: {words}"));
    let (mid, high) = (percent(&mut d, 0.5), percent(&mut d, 0.95));
    out.say(format!("     delay, injected to arrived, {} points: median {mid:.2} ms, 95th percentile {high:.2} ms, worst {:.2} ms", d.len(), percent(&mut d, 1.0)));
    let fine: Vec<f64> = sent
        .iter()
        .filter(|s| s.frame.phase != Phase::Leave)
        .zip(flat(&got))
        .filter_map(|(s, (_, _, r))| {
            r.fine.map(|(x, y)| {
                (x - s.frame.x as f64)
                    .abs()
                    .max((y - s.frame.y as f64).abs())
            })
        })
        .collect();
    let worst = fine.iter().copied().fold(0.0, f64::max);
    out.check(
        !fine.is_empty() && worst < 2.0,
        format!(
            "the finer position Krita uses: known for {} points, furthest off {worst:.2} px",
            fine.len()
        ),
    );

    two_pens(out, &mut b)?;
    known_picture(out, &mut b)?;
    let_go(out, &mut b)?;
    drop(b);

    for scaling in [Scaling::KnowsMain, Scaling::Unaware] {
        let mut b = Bench::new(scaling)?;
        let pts = curve(&b, 400);
        let (sent, got) = b.run(&pts, ms(5), 1)?;
        let r = flat(&got);
        let k = if scaling == Scaling::Unaware {
            win::scale()
        } else {
            1.0
        };
        let sent: Vec<&Sent> = sent
            .iter()
            .filter(|s| s.frame.phase != Phase::Leave)
            .collect();
        let far = sent
            .iter()
            .zip(&r)
            .map(|(s, (_, _, r))| {
                (s.frame.x as f64 / k - r.x as f64)
                    .abs()
                    .max((s.frame.y as f64 / k - r.y as f64).abs())
            })
            .fold(0.0, f64::max);
        out.check(
            sent.len() == r.len() && far <= 1.0,
            format!("a program that {scaling:?} about scaling: sent {}, came {}, furthest off {far:.1} of its own pixels", sent.len(), r.len()),
        );
    }
    Ok(())
}

/// Two injected pens at once: the nearest we can come, without a hand, to a real pen on the pad and an injected one.
fn two_pens(out: &mut Out, b: &mut Bench) -> Res<()> {
    let mut other = Sender::new(ink(b.paper.window)?, win::screens());
    let mut pack = Packer::default();
    paper::take();
    let mut refused = [None, None];
    for i in 0..100 {
        let flags = if (10..90).contains(&i) { TOUCHING } else { 0 };
        let first = b.at(400 + 4 * i, 1200, 300, flags);
        let second = b.at(2400 + 4 * i, 1200, 700, flags);
        for f in b.pack.points(0, &[first]).unwrap() {
            if let Err(e) = b.give(&f) {
                refused[0].get_or_insert(format!("at {i}: {e}"));
            }
        }
        for f in pack.points(0, &[second]).unwrap() {
            if let Err(e) = other.take(&trip::open(&f).unwrap()) {
                refused[1].get_or_insert(format!("at {i}: {e:?}"));
            }
        }
        std::thread::sleep(Duration::from_millis(5));
    }
    let last = b.pack.gone().unwrap();
    b.give(&last)?;
    drop(other);
    std::thread::sleep(Duration::from_millis(150));
    let got = paper::take();
    let r = flat(&got);
    let count = |left: bool| {
        r.iter()
            .filter(|x| (x.2.x < 1600) == left && x.2.flags & IN_CONTACT != 0)
            .count()
    };
    let main = |left: bool| {
        r.iter()
            .filter(|x| (x.2.x < 1600) == left)
            .all(|x| x.2.flags & PRIMARY != 0)
    };
    let cut = got
        .iter()
        .filter(|g| g.message == CAPTURE_LOST || g.reports.iter().any(|r| r.flags & CANCELED != 0))
        .count();
    let ok = refused == [None, None] && count(true) == 80 && count(false) == 80 && cut == 0;
    // Either answer is an answer: this is a finding, not a test to pass.
    out.say(format!(
        "FOUND two injected pens at once: {}. First pen {} of 80 touching points came (main pointer: {}), second {} of 80 \
         (main pointer: {}); cut off {cut} times; refused: {refused:?}",
        if ok { "both draw" } else { "they get in each other's way" },
        count(true),
        main(true),
        count(false),
        main(false)
    ));
    Ok(())
}

/// Draws the picture, and saves what came as a picture file.
fn known_picture(out: &mut Out, b: &mut Bench) -> Res<()> {
    let size = 1400;
    let (left, top) = (300, 300);
    let mut dots = Vec::new();
    let (mut ok, mut words) = (true, Vec::new());
    for s in picture::strokes() {
        let (sent, got) = b.run(
            &picture::points(&s, b.screen, left, top, size),
            Duration::from_micros(2500),
            1,
        )?;
        let (good, w) = compare(&sent, &got);
        if !good {
            words.push(w);
        }
        ok &= good;
        dots.push(
            flat(&got)
                .into_iter()
                .filter(|x| x.2.flags & IN_CONTACT != 0)
                .map(|x| x.2)
                .collect::<Vec<_>>(),
        );
    }
    out.check(
        ok,
        format!(
            "the known picture, {} strokes. {}",
            dots.len(),
            words.join(" / ")
        ),
    );
    let mut px = vec![255u8; (size * size) as usize];
    for stroke in &dots {
        for pair in stroke.windows(2) {
            for t in 0..12 {
                let t = t as f64 / 12.0;
                let mix = |a: i32, b: i32| a as f64 + (b - a) as f64 * t;
                let (x, y) = (
                    mix(pair[0].x, pair[1].x) - left as f64,
                    mix(pair[0].y, pair[1].y) - top as f64,
                );
                let r = 1.0 + 14.0 * pair[1].pressure as f64 / 1024.0;
                let lean = pair[1].tilt.0.abs().max(pair[1].tilt.1.abs()) as f64;
                for j in (y - r) as i32..=(y + r) as i32 {
                    for i in (x - r) as i32..=(x + r) as i32 {
                        if (0..size).contains(&i)
                            && (0..size).contains(&j)
                            && (i as f64 - x).hypot(j as f64 - y) <= r
                        {
                            px[(j * size + i) as usize] = (lean * 3.0) as u8;
                        }
                    }
                }
            }
        }
    }
    let place = std::env::current_exe()
        .unwrap()
        .with_file_name("pen-proof-picture.bmp");
    std::fs::write(&place, bmp(&px, size as u32)).map_err(|e| e.to_string())?;
    out.say(format!("     saved as {}", place.display()));
    Ok(())
}

/// A square grey picture as a BMP file.
fn bmp(px: &[u8], size: u32) -> Vec<u8> {
    let mut f = b"BM".to_vec();
    let start = 54 + 1024;
    for v in [
        start + size * size,
        0,
        start,
        40,
        size,
        size.wrapping_neg(),
        1 | 8 << 16,
        0,
        size * size,
        0,
        0,
        256,
        0,
    ] {
        f.extend(v.to_le_bytes());
    }
    f.extend((0..=255u8).flat_map(|g| [g, g, g, 0]));
    f.extend(px); // The width divides by 4, so rows need no filling.
    f
}

/// The pen never stays down: when the stream falls silent, when the program dies, and when it hangs.
fn let_go(out: &mut Out, b: &mut Bench) -> Res<()> {
    let k = 1000.0 / win::ticks_per_second() as f64;
    let lifted = |got: &[Got], since: i64| {
        got.iter()
            .find(|g| {
                g.at > since && (g.message == UP || g.message == CAPTURE_LOST || g.message == 0x24A)
            })
            .map(|g| (g.at - since) as f64 * k)
    };
    paper::take();
    let p = b.at(1000, 1500, 500, TOUCHING);
    for f in b.pack.points(0, &[p]).unwrap() {
        b.give(&f)?;
    }
    let began = win::ticks();
    let t = Instant::now();
    while t.elapsed() < Duration::from_millis(3500) {
        let _ = b.sender.tick();
        std::thread::sleep(Duration::from_millis(10));
    }
    let got = paper::take();
    let after = lifted(&got, began);
    out.check(
        after.is_some_and(|ms| (2900.0..3300.0).contains(&ms)),
        format!("the other device falls silent: held, then lifted after {after:.0?} ms (the contract says 3,000)"),
    );
    b.pack.gone().unwrap();
    b.sender.glass().reset();

    for how in ["die", "hang"] {
        paper::take();
        let me = std::env::current_exe().map_err(|e| e.to_string())?;
        let mut child = std::process::Command::new(me)
            .args(["hold", how, &b.paper.window.to_string()])
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .spawn()
            .map_err(|e| e.to_string())?;
        std::thread::sleep(Duration::from_millis(if how == "die" {
            1500
        } else {
            6000
        }));
        let _ = child.kill();
        let _ = child.wait();
        std::thread::sleep(Duration::from_millis(200));
        let got = paper::take();
        // From the last sign of the pen on the glass to the lift.
        let last = got.iter().rfind(|g| {
            g.reports.iter().any(|r| r.flags & IN_CONTACT != 0) && g.message != CAPTURE_LOST
        });
        let after = last.and_then(|g| lifted(&got, g.at));
        let what = if how == "die" {
            "the program dies with the pen down"
        } else {
            "the program hangs with the pen down"
        };
        out.check(
            after.is_some(),
            format!("{what}: Windows itself lifts it, {after:.0?} ms after the last movement"),
        );
    }
    Ok(())
}

/// The part of a second program that dies or hangs while it holds the pen down in the test window.
fn hold(args: &[String]) {
    let window: isize = args[3].parse().unwrap();
    let s = win::screens();
    let mut sender = Sender::new(ink(window).unwrap(), s.clone());
    let mut pack = Packer::default();
    for i in 0..60 {
        let p = Point {
            x: from_pixel(1000 + i, s[0].width),
            y: from_pixel(1700, s[0].height),
            pressure: 30000,
            flags: TOUCHING,
            ..Default::default()
        };
        for f in pack.points(0, &[p]).unwrap() {
            if sender.take(&trip::open(&f).unwrap()).is_err() {
                return;
            }
        }
        std::thread::sleep(Duration::from_millis(5));
    }
    if args[2] == "die" {
        std::process::abort();
    }
    std::thread::sleep(Duration::from_secs(20));
}
