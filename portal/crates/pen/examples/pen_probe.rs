//! Opens its own window, draws one stroke into it with the injected pen, reads it back, and prints what arrived and
//! how late. It draws only while its own window is on top and uncovered at that very point, and stops otherwise.

#[cfg(not(windows))]
fn main() {
    println!("The pen probe needs Windows.");
}

#[cfg(windows)]
fn main() {
    if let Err(why) = probe::run() {
        println!("STOPPED: {why}");
        std::process::exit(1);
    }
}

#[cfg(windows)]
mod probe {
    use std::sync::{Arc, Mutex};
    use std::time::{Duration, Instant};

    use joyportal_contract::pen::{BUTTON, ERASER, Point, TILT_KNOWN, TOUCHING, TWIST_KNOWN};
    use joyportal_pen::read::flag;
    use joyportal_pen::win::{self, Heard, Ink, ProbeWindow};
    use joyportal_pen::{Frame, Glass, PenHost, Phase, Raw, Reader, Screen, Sent, View, sum};

    type Log = Arc<Mutex<Vec<(Frame, u64)>>>;

    /// The real pen, allowed only on our window, writing down what it was given and when.
    struct Guarded {
        ink: Ink,
        window: isize,
        log: Log,
    }

    impl Glass for Guarded {
        fn put(&mut self, f: &Frame) -> Result<(), u32> {
            let at = win::now_us();
            self.ink.put(f)?;
            self.log.lock().unwrap().push((*f, at));
            Ok(())
        }
        fn reset(&mut self) {
            self.ink.reset();
        }
        fn clear(&mut self, x: i32, y: i32) -> bool {
            let ok = win::covers(self.window, x, y);
            if !ok {
                let after = self.log.lock().unwrap().len();
                println!("Guard stopped after {after} movements: {}", win::who(x, y));
            }
            ok
        }
    }

    fn spread(mut v: Vec<f64>) -> String {
        if v.is_empty() {
            return "nothing measured".into();
        }
        v.sort_by(f64::total_cmp);
        let at = |q: f64| v[((v.len() - 1) as f64 * q).round() as usize];
        format!(
            "n={} min {:.2}  10% {:.2}  median {:.2}  90% {:.2}  99% {:.2}  max {:.2}",
            v.len(),
            at(0.0),
            at(0.1),
            at(0.5),
            at(0.9),
            at(0.99),
            at(1.0)
        )
    }

    pub fn run() -> Result<(), String> {
        if !win::ordinary_desktop() {
            return Err(
                "the computer is locked or a permission box is open. Nothing was injected.".into(),
            );
        }
        if win::idle() < Duration::from_secs(5) {
            return Err(
                "someone is using the computer (input in the last 5 s). Nothing was injected."
                    .into(),
            );
        }
        let screens = win::screens();
        println!("Screens: {screens:?}");
        let main = *screens.first().ok_or("no screen")?;
        let (w, h) = (900u32.min(main.width), 500u32.min(main.height));
        let at = Screen {
            left: main.left + (main.width - w) as i32 / 2,
            top: main.top + (main.height - h) as i32 / 2,
            width: w,
            height: h,
        };
        let window = ProbeWindow::open(at).ok_or("no window")?;
        std::thread::sleep(Duration::from_millis(700));
        // Every place of the strokes below, checked before anything is injected.
        for y in (at.top + 20..at.top + h as i32 - 20).step_by(20) {
            for x in (at.left + 20..at.left + w as i32 - 20).step_by(20) {
                if !win::covers(window.window, x, y) {
                    return Err(format!(
                        "our window is not on top and uncovered; nothing was injected. {}",
                        win::who(x, y)
                    ));
                }
            }
        }

        let log: Log = Arc::default();
        let (id, l) = (window.window, log.clone());
        let pen = PenHost::with(
            move || {
                win::real_pixels_on_this_thread();
                let ink = Ink::new().map_err(joyportal_pen::PenError::NoPen)?;
                Ok(Guarded {
                    ink,
                    window: id,
                    log: l,
                })
            },
            win::screens,
        )
        .map_err(|e| e.to_string())?;

        // A contract point at a window pixel.
        let point =
            |ms: u32, x: u32, y: u32, pressure: u32, flags: u8, tilt: i32, twist: u32| Point {
                at_us: ms * 1000,
                x: sum::to_contract(
                    f64::from(at.left - main.left) + f64::from(x) + 0.5,
                    f64::from(main.width),
                ),
                y: sum::to_contract(
                    f64::from(at.top - main.top) + f64::from(y) + 0.5,
                    f64::from(main.height),
                ),
                pressure: if flags & TOUCHING != 0 {
                    sum::pressure_from_windows(pressure)
                } else {
                    0
                },
                tilt_x: sum::tilt_from_windows(tilt),
                tilt_y: sum::tilt_from_windows(-tilt / 2),
                twist: sum::twist_from_windows(twist),
                flags: flags | TILT_KNOWN | TWIST_KNOWN,
            };
        let down = TOUCHING;

        // Stroke 1: hover, 200 points at 200 a second with rising pressure, sweeping lean and turn; button half way.
        let mut one = vec![point(0, 50, 100, 0, 0, -60, 0)];
        for i in 0..200u32 {
            let flags = if i >= 150 { down | BUTTON } else { down };
            let pressure = 1 + i * 1023 / 199;
            one.push(point(
                5 + i * 5,
                50 + i * 4,
                100,
                pressure,
                flags,
                -60 + (i * 120 / 199) as i32,
                i * 359 / 199,
            ));
        }
        one.push(point(1010, 846, 100, 0, 0, 60, 359));
        window.take();
        pen.begin(1, 0).map_err(|e| e.to_string())?;
        let start = Instant::now();
        for (n, p) in one.iter().enumerate() {
            while start.elapsed() < Duration::from_micros(u64::from(p.at_us)) {
                std::thread::sleep(Duration::from_micros(500));
            }
            pen.points(1, n as u64, &[*p]).map_err(|e| e.to_string())?;
        }
        pen.end(1).map_err(|e| e.to_string())?;
        std::thread::sleep(Duration::from_millis(200));
        report("Stroke 1 (200 a second)", &log, &window, &one, at);

        // Stroke 2: the eraser end.
        let two: Vec<Point> = (0..20)
            .map(|i| point(i * 5, 100 + i * 10, 200, 300, down | ERASER, 0, 0))
            .collect();
        pen.begin(2, 0).map_err(|e| e.to_string())?;
        for (n, p) in two.iter().enumerate() {
            pen.points(2, n as u64, &[*p]).map_err(|e| e.to_string())?;
            std::thread::sleep(Duration::from_millis(5));
        }
        pen.end(2).map_err(|e| e.to_string())?;
        std::thread::sleep(Duration::from_millis(200));
        report("Stroke 2 (eraser)", &log, &window, &two, at);

        // Stroke 3: 256 points that were held up and arrive at once.
        let three: Vec<Point> = (0..256)
            .map(|i| point(i, 50 + i * 3, 300, 1 + i * 4, down, 10, 90))
            .collect();
        pen.begin(3, 0).map_err(|e| e.to_string())?;
        let t = Instant::now();
        pen.points(3, 0, &three).map_err(|e| e.to_string())?;
        println!(
            "\nGiving 256 late points to Windows took {:.1} ms",
            t.elapsed().as_secs_f64() * 1000.0
        );
        pen.end(3).map_err(|e| e.to_string())?;
        std::thread::sleep(Duration::from_millis(400));
        report("Stroke 3 (late bunch of 256)", &log, &window, &three, at);

        // Stroke 4: the points stop while the pen is down.
        pen.begin(4, 0).map_err(|e| e.to_string())?;
        pen.points(4, 0, &[point(0, 400, 400, 500, down, 0, 0)])
            .map_err(|e| e.to_string())?;
        let since = win::now_us();
        std::thread::sleep(Duration::from_millis(3600));
        let ups: Vec<f64> = log
            .lock()
            .unwrap()
            .iter()
            .filter(|(f, t)| f.phase == Phase::Up && *t >= since)
            .map(|(_, t)| (*t - since) as f64 / 1000.0)
            .collect();
        let got = window.take();
        let lifted_there = got.iter().any(|g| match &g.heard {
            Heard::Reports(r) => r.iter().any(|r| r.flags & flag::UP != 0),
            Heard::Left => false,
        });
        println!(
            "\nStroke 4 (points stop): lifted after {ups:.0?} ms; the window saw the lift: {lifted_there}"
        );
        let after = pen.points(4, 1, &[point(1, 410, 400, 500, down, 0, 0)]);
        println!("A late point after that is refused: {after:?}");
        Ok(())
    }

    fn report(name: &str, log: &Log, window: &ProbeWindow, asked: &[Point], at: Screen) {
        let sent: Vec<(Frame, u64)> = std::mem::take(&mut *log.lock().unwrap());
        let got = window.take();
        // Every report in the window, with the time its message came.
        let mut came: Vec<(Raw, u64)> = Vec::new();
        let (mut messages, mut most) = (0, 0);
        let mut reader = Reader::default();
        let view = View {
            left: f64::from(at.left),
            top: f64::from(at.top),
            width: f64::from(at.width),
            height: f64::from(at.height),
            screen: 0,
        };
        let mut read_back: Vec<Point> = Vec::new();
        let mut streams = 0;
        let mut keep = |out: Vec<Sent>| {
            for s in out {
                match s {
                    Sent::Pen(p) => read_back.extend_from_slice(p.points.as_slice()),
                    Sent::Gone(_) => streams += 1,
                }
            }
        };
        for g in &got {
            match &g.heard {
                Heard::Reports(r) => {
                    messages += 1;
                    most = most.max(r.len());
                    came.extend(r.iter().map(|r| (*r, g.at_us)));
                    keep(reader.take(r, view));
                }
                Heard::Left => keep(reader.leave()),
            }
        }
        keep(reader.leave());

        let contact: Vec<&(Frame, u64)> = sent
            .iter()
            .filter(|(f, _)| matches!(f.phase, Phase::Down | Phase::Move))
            .collect();
        let felt: Vec<&(Raw, u64)> = came
            .iter()
            .filter(|(r, _)| r.flags & flag::IN_CONTACT != 0)
            .collect();
        println!("\n{name}");
        println!(
            "  movements sent {}, reports received {}, messages {messages}, most reports in one {most}",
            sent.len(),
            came.len()
        );
        println!(
            "  touching: sent {}, received {}",
            contact.len(),
            felt.len()
        );
        // In order, one for one. A repeat of a still pen would add one; none is expected while points flow.
        let pairs = contact.iter().zip(&felt);
        let off = |worst: f64, v: f64| worst.max(v);
        let (mut place, mut pressure, mut tilt, mut twist) = (0.0f64, 0.0f64, 0.0f64, 0.0f64);
        let (mut button, mut eraser) = (0, 0);
        let mut delay = Vec::new();
        for ((f, t), (r, seen)) in pairs {
            place = off(
                place,
                (r.x - 0.5 - f64::from(f.x))
                    .abs()
                    .max((r.y - 0.5 - f64::from(f.y)).abs()),
            );
            pressure = off(
                pressure,
                (f64::from(r.pressure) - f64::from(f.pressure)).abs(),
            );
            if let Some(a) = f.tilt {
                tilt = off(
                    tilt,
                    f64::from((r.tilt.0 - a.0).abs().max((r.tilt.1 - a.1).abs())),
                );
            }
            if let Some(a) = f.twist {
                twist = off(twist, f64::from(r.twist.abs_diff(a)));
            }
            button += u32::from(f.button != (r.pen_flags & flag::BARREL != 0));
            eraser += u32::from(f.eraser != (r.pen_flags & (flag::ERASER | flag::INVERTED) != 0));
            delay.push((*seen as f64 - *t as f64) / 1000.0);
        }
        println!(
            "  worst difference: place {place:.2} px, pressure {pressure} of 1024, lean {tilt} deg, turn {twist} deg"
        );
        println!("  wrong side button {button}, wrong eraser {eraser}");
        println!("  delay, ms, injection to window: {}", spread(delay));
        let p: Vec<u32> = felt.iter().map(|(r, _)| r.pressure).collect();
        let t: Vec<i32> = felt.iter().map(|(r, _)| r.tilt.0).collect();
        println!(
            "  pressure seen {:?}..{:?}, lean across seen {:?}..{:?}",
            p.iter().min(),
            p.iter().max(),
            t.iter().min(),
            t.iter().max()
        );
        let wanted = asked.iter().filter(|p| p.flags & TOUCHING != 0).count();
        let back = read_back.iter().filter(|p| p.flags & TOUCHING != 0).count();
        println!("  read back as contract points: {back} touching of {wanted}, streams {streams}");
    }
}
