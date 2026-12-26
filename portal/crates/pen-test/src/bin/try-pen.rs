//! The pad: draw here with a real pen, and it comes out in the art program at a chosen place, by way of the contract's
//! messages. It can also draw a known picture without a pen. Closing it, or Esc, lifts the pen at once.
#![windows_subsystem = "windows"]

use std::io::Write;
use std::ptr::{null, null_mut};
use std::sync::atomic::{AtomicBool, AtomicIsize, Ordering::SeqCst};
use std::sync::mpsc::{Receiver, Sender as Pipe, channel};
use std::sync::{Mutex, MutexGuard};
use std::time::Duration;

use joyportal_contract::pen::{BUTTON, ERASER, Point, TILT_KNOWN, TOUCHING, TWIST_KNOWN};
use joyportal_pen_test::picture;
use joyportal_pen_test::play::{End, Timed, play};
use joyportal_pen_test::sender::{Screen, Sender, Why, from_pixel, from_windows_pressure};
use joyportal_pen_test::trip::{self, Packer};
use joyportal_pen_test::win::{self, Ink, Report};
use windows_sys::Win32::Foundation::*;
use windows_sys::Win32::Graphics::Gdi::*;
use windows_sys::Win32::System::LibraryLoader::GetModuleHandleW;
use windows_sys::Win32::UI::Input::KeyboardAndMouse::{GetAsyncKeyState, VK_ESCAPE};
use windows_sys::Win32::UI::WindowsAndMessaging::*;
use windows_sys::core::w;

/// Where the strokes go.
#[derive(Clone)]
struct Place {
    window: isize,
    name: String,
    number: u8,
    screen: Screen,
    left: i32,
    top: i32,
}

/// Work for the thread that holds the injected pen.
enum Job {
    /// Bytes from the pad, and when the real pen's report came.
    Live(Vec<u8>, i64),
    /// The pad is still there: stands in for the contract's Ping.
    Alive,
    /// Messages with their timing.
    Play(Vec<Timed>),
}

/// What a countdown is for.
#[derive(Clone, Copy, PartialEq)]
enum For {
    Drawing,
    Picture,
}

/// What was seen of one stay of the real pen, for the notes.
struct Tally {
    points: u32,
    touching: u32,
    low: u32,
    high: u32,
    lean: i32,
    button: bool,
    eraser: bool,
}

const NOTHING: Tally = Tally {
    points: 0,
    touching: 0,
    low: 1024,
    high: 0,
    lean: 0,
    button: false,
    eraser: false,
};

/// The pad's own side: what the other device would do.
struct Pad {
    pipe: Option<Pipe<Job>>,
    worker: Option<std::thread::JoinHandle<()>>,
    pack: Packer,
    record: Vec<Timed>,
    first_at: Option<i64>,
    last_us: u32,
    down: bool,
    seen: Tally,
    last: Option<(i32, i32)>,
    lines: Vec<[i32; 5]>,
    count: Option<(i32, For)>,
}

/// Used by the window's thread alone, which can be called again while it is busy: so only `try_lock`.
static PAD: Mutex<Option<Pad>> = Mutex::new(None);
static PLACE: Mutex<Option<Place>> = Mutex::new(None);
static STATUS: Mutex<String> = Mutex::new(String::new());
static WINDOW: AtomicIsize = AtomicIsize::new(0);
static STOP: AtomicBool = AtomicBool::new(false);
static QUIT: AtomicBool = AtomicBool::new(false);
static LIVE: AtomicBool = AtomicBool::new(true);

const BUTTONS: i32 = 4;

fn lock<T>(m: &Mutex<T>) -> MutexGuard<'_, T> {
    m.lock().unwrap_or_else(|e| e.into_inner())
}

/// Sizes for this screen's scaling: the bar, the text line, and the drawing area's side lengths.
fn sizes() -> (i32, i32, i32, i32) {
    let k = win::scale();
    let s = |v: f64| (v * k) as i32;
    (s(40.0), s(66.0), s(600.0), s(480.0))
}

fn say(text: impl Into<String>) {
    *lock(&STATUS) = text.into();
    unsafe { InvalidateRect(WINDOW.load(SeqCst) as HWND, null(), 0) };
}

/// One line for whoever helps the owner. Numbers and the program's name only.
fn note(line: String) {
    let place = std::env::args_os()
        .nth(1)
        .map(std::path::PathBuf::from)
        .unwrap_or_else(std::env::temp_dir);
    if let Ok(mut f) = std::fs::OpenOptions::new()
        .create(true)
        .append(true)
        .open(place.join("last-try.txt"))
    {
        let _ = writeln!(f, "{line}");
    }
}

fn main() {
    win::real_pixels();
    let (bar, text, w, h) = sizes();
    note("--- the pad was opened".into());
    unsafe {
        let module = GetModuleHandleW(null());
        let class = WNDCLASSW {
            lpfnWndProc: Some(told),
            hInstance: module,
            hbrBackground: GetStockObject(WHITE_BRUSH),
            hCursor: LoadCursorW(null_mut(), IDC_CROSS),
            lpszClassName: w!("JoyPortalPad"),
            ..Default::default()
        };
        RegisterClassW(&class);
        let style = WS_CAPTION | WS_SYSMENU;
        let mut r = RECT {
            left: 0,
            top: 0,
            right: w,
            bottom: bar + text + h,
        };
        AdjustWindowRect(&mut r, style, 0);
        let screen = win::screens()[0];
        let (cx, cy) = (r.right - r.left, r.bottom - r.top);
        // It stays on top but never takes the front place from the art program.
        let window = CreateWindowExW(
            WS_EX_TOPMOST | WS_EX_NOACTIVATE | WS_EX_APPWINDOW,
            class.lpszClassName,
            w!("Joy Portal pad"),
            style,
            screen.left + 40,
            (screen.top + screen.height as i32 - cy - 120).max(screen.top),
            cx,
            cy,
            null_mut(),
            null_mut(),
            module,
            null(),
        );
        if window.is_null() {
            return;
        }
        WINDOW.store(window as isize, SeqCst);
        let (pipe, jobs) = channel();
        *lock(&PAD) = Some(Pad {
            pipe: Some(pipe),
            worker: Some(std::thread::spawn(move || work(jobs))),
            pack: Packer::default(),
            record: Vec::new(),
            first_at: None,
            last_us: 0,
            down: false,
            seen: NOTHING,
            last: None,
            lines: Vec::new(),
            count: None,
        });
        say("Open your art program and a blank picture. Then press 1 or 2 above.");
        ShowWindow(window, SW_SHOWNOACTIVATE);
        SetTimer(window, 2, 100, None);
        let mut m = MSG::default();
        while GetMessageW(&mut m, null_mut(), 0, 0) > 0 {
            TranslateMessage(&m);
            DispatchMessageW(&m);
        }
    }
    QUIT.store(true, SeqCst);
    let worker = lock(&PAD).take().and_then(|p| p.worker);
    if let Some(t) = worker {
        let _ = t.join(); // Lifts the pen.
    }
}

fn esc() -> bool {
    unsafe { GetAsyncKeyState(VK_ESCAPE as i32) < 0 }
}

/// Only the chosen window, and only while it is in front and not covered at that very point.
fn allowed(x: i32, y: i32) -> bool {
    let want = lock(&PLACE).as_ref().map(|p| p.window);
    !QUIT.load(SeqCst)
        && !STOP.load(SeqCst)
        && want.is_some_and(|w| win::front() == w && win::root_at(x, y) == w)
}

/// The other end: takes messages and holds the injected pen.
fn work(jobs: Receiver<Job>) {
    let ink = match Ink::new(Box::new(allowed)) {
        Ok(i) => i,
        Err(e) => {
            note(format!("no pen to inject with: error {e}"));
            return say(format!("Windows gives no pen to draw with (number {e})."));
        }
    };
    let mut sender = Sender::new(ink, win::screens());
    let mut late: Vec<f64> = Vec::new();
    let k = 1000.0 / win::ticks_per_second() as f64;
    let halt = |sender: &mut Sender<Ink>| {
        sender.gone();
        while jobs.try_recv().is_ok() {}
        if lock(&PLACE).take().is_some() {
            say("Stopped, the pen is lifted. Press 1 or 2 to begin again.");
            note("stopped by hand".into());
        }
        STOP.store(false, SeqCst);
    };
    while !QUIT.load(SeqCst) {
        if STOP.load(SeqCst) || esc() {
            halt(&mut sender);
        }
        match jobs.recv_timeout(Duration::from_millis(10)) {
            Ok(Job::Live(bytes, came)) => {
                let Ok(m) = trip::open(&bytes) else {
                    sender.gone();
                    continue;
                };
                let was = sender.is_down();
                let done = sender.take(&m);
                if sender.is_down() {
                    late.push((win::ticks() - came) as f64 * k);
                }
                if let Err(why) = done {
                    tell(why);
                }
                if was && !sender.is_down() && !late.is_empty() {
                    late.sort_by(f64::total_cmp);
                    note(format!(
                        "  live: from pad to injected, median {:.2} ms, worst {:.2} ms, {} messages",
                        late[late.len() / 2],
                        late[late.len() - 1],
                        late.len()
                    ));
                    late.clear();
                }
            }
            Ok(Job::Alive) => sender.alive(),
            Ok(Job::Play(frames)) => {
                say("Drawing. Keep your hands off. Esc stops it.");
                match play(&mut sender, &frames, || {
                    QUIT.load(SeqCst) || STOP.load(SeqCst) || esc()
                }) {
                    End::Done => {
                        note(format!("  played {} messages", frames.len()));
                        say("Done. Look in your art program. You can go again.");
                    }
                    End::Stopped => halt(&mut sender),
                    End::Lifted(why) => tell(why),
                }
            }
            Err(std::sync::mpsc::RecvTimeoutError::Disconnected) => break,
            Err(_) => {}
        }
        if let Err(why) = sender.tick() {
            tell(why);
        }
    }
}

/// Says once why the pen was lifted.
fn tell(why: Why) {
    let text = match why {
        Why::NotClear => {
            "Lifted: the art program was not in front, or something covered the spot. Click its top bar, move this pad aside, try again.".to_string()
        }
        Why::Refused(n) => format!("Lifted: Windows refused the pen (number {n}). Tell me this number."),
        Why::Silent => "Lifted: nothing came from the pen for 3 seconds.".to_string(),
        Why::Hole | Why::NoScreen => format!("Lifted: {why:?}. Tell me this word."),
    };
    if matches!(why, Why::Refused(_)) && LIVE.swap(false, SeqCst) {
        note("switched from live to after each stroke".into());
    }
    let new = *lock(&STATUS) != text;
    if new {
        note(format!("  lifted early: {why:?}"));
        say(text);
    }
}

/// The window under the pointer, and a place in it as large as the pad.
fn choose() -> Result<Place, &'static str> {
    let (_, _, w, h) = sizes();
    let mut at = POINT::default();
    let mut r = RECT::default();
    let mut class = [0u16; 64];
    let window = unsafe {
        GetCursorPos(&mut at);
        let window = win::root_at(at.x, at.y);
        GetWindowRect(window as HWND, &mut r);
        let n = GetClassNameW(window as HWND, class.as_mut_ptr(), 64);
        let class = String::from_utf16_lossy(&class[..n.max(0) as usize]);
        if window == 0
            || [
                "Progman",
                "WorkerW",
                "Shell_TrayWnd",
                "LockScreenBackstopFrame",
            ]
            .contains(&class.as_str())
        {
            return Err("That was not a program. Press again and point at your canvas.");
        }
        window
    };
    if win::program_of(window) == std::process::id() {
        return Err("That was this pad. Press again and point at your canvas.");
    }
    let (number, screen) = win::screens()
        .into_iter()
        .enumerate()
        .find(|(_, s)| {
            (s.left..s.left + s.width as i32).contains(&at.x)
                && (s.top..s.top + s.height as i32).contains(&at.y)
        })
        .ok_or("That was outside the screen. Press again.")?;
    let fit =
        |middle: i32, size: i32, from: i32, to: i32| (middle - size / 2).min(to - size).max(from);
    let left = fit(
        at.x,
        w,
        r.left.max(screen.left),
        r.right.min(screen.left + screen.width as i32),
    );
    let top = fit(
        at.y,
        h,
        r.top.max(screen.top),
        r.bottom.min(screen.top + screen.height as i32),
    );
    Ok(Place {
        window,
        name: win::program_name(window),
        number: number as u8,
        screen,
        left,
        top,
    })
}

impl Pad {
    fn send(&self, job: Job) {
        if let Some(p) = &self.pipe {
            let _ = p.send(job);
        }
    }

    /// One second of a countdown.
    fn count_down(&mut self, window: HWND) {
        let Some((left, what)) = self.count else {
            return;
        };
        if left > 1 {
            self.count = Some((left - 1, what));
            return say(format!(
                "{}: rest the mouse on the middle of your canvas.",
                left - 1
            ));
        }
        self.count = None;
        unsafe { KillTimer(window, 1) };
        let place = match choose() {
            Ok(p) => p,
            Err(text) => return say(text),
        };
        note(format!("chosen: {}", place.name));
        bring(place.window);
        *lock(&PLACE) = Some(place.clone());
        if what == For::Drawing {
            return say(format!(
                "Will draw in {}. Now draw in the white box below with your pen.",
                place.name
            ));
        }
        let (_, _, w, h) = sizes();
        let mut all: Vec<Timed> = Vec::new();
        let mut from = 300_000;
        for s in picture::strokes() {
            let points = picture::points(&s, place.screen, place.left, place.top, w.min(h));
            for p in &points {
                for f in self.pack.points(place.number, &[*p]).unwrap_or_default() {
                    all.push((from + p.at_us as u64, f));
                }
            }
            from += points.last().map_or(0, |p| p.at_us as u64) + 100_000;
            all.extend(self.pack.gone().ok().map(|f| (from - 90_000, f)));
        }
        note("the known picture".into());
        self.send(Job::Play(all));
    }

    fn press(&mut self, window: HWND, n: i32) {
        match n {
            0 | 1 => {
                STOP.store(true, SeqCst);
                self.count = Some((5, if n == 0 { For::Drawing } else { For::Picture }));
                unsafe { SetTimer(window, 1, 1000, None) };
                // Said after the worker's own "stopped".
                std::thread::sleep(Duration::from_millis(30));
                say("5: rest the mouse on the middle of your canvas.");
            }
            2 => {
                let live = !LIVE.fetch_xor(true, SeqCst);
                note(format!(
                    "mode by hand: {}",
                    if live { "live" } else { "after each stroke" }
                ));
                say(if live {
                    "Now it draws while you draw."
                } else {
                    "Now it draws after you take the pen away."
                });
            }
            _ => {
                STOP.store(true, SeqCst);
                self.count = None;
                self.lines.clear();
                std::thread::sleep(Duration::from_millis(30));
                say("Stopped, the pen is lifted. Press 1 or 2 to begin again.");
                unsafe { InvalidateRect(window, null(), 1) };
            }
        }
    }

    /// Reports of the real pen over the drawing area.
    fn pen(&mut self, window: HWND, reports: &[Report], came: i64) {
        let (bar, text, _, _) = sizes();
        let Some(place) = lock(&PLACE).clone() else {
            return self.forget();
        };
        let mut corner = POINT {
            x: 0,
            y: bar + text,
        };
        unsafe { ClientToScreen(window, &mut corner) };
        let mut points = Vec::new();
        for r in reports {
            let touching = r.flags & 4 != 0;
            let (x, y) = (r.x - corner.x, r.y - corner.y);
            if r.flags & 0x8000 != 0 && self.down {
                return self.cut();
            }
            if r.flags & 2 == 0 || (y < 0 && !self.down) {
                continue;
            }
            if self.first_at.is_none() || (touching && !self.down) {
                bring(place.window);
            }
            self.down = touching;
            let at = if r.at > 0 { r.at } else { came };
            let first = *self.first_at.get_or_insert(at);
            let us =
                ((at - first).max(0) as i128 * 1_000_000 / win::ticks_per_second() as i128) as u32;
            self.last_us = self.last_us.max(us);
            let mut flags = if touching { TOUCHING } else { 0 };
            flags |= if r.pen & 1 != 0 { BUTTON } else { 0 };
            flags |= if r.pen & 6 != 0 { ERASER } else { 0 };
            flags |= if r.mask & 12 != 0 { TILT_KNOWN } else { 0 };
            flags |= if r.mask & 2 != 0 { TWIST_KNOWN } else { 0 };
            let lean = |v: i32| {
                if r.mask & 12 != 0 {
                    v.clamp(-90, 90) as i16 * 100
                } else {
                    0
                }
            };
            points.push(Point {
                at_us: self.last_us,
                x: from_pixel(place.left + x - place.screen.left, place.screen.width),
                y: from_pixel(place.top + y - place.screen.top, place.screen.height),
                pressure: if touching {
                    from_windows_pressure(r.pressure)
                } else {
                    0
                },
                tilt_x: lean(r.tilt.0),
                tilt_y: lean(r.tilt.1),
                twist: if r.mask & 2 != 0 {
                    (r.twist % 360) as u16 * 100
                } else {
                    0
                },
                flags,
            });
            let s = &mut self.seen;
            s.points += 1;
            if touching {
                s.touching += 1;
                s.low = s.low.min(r.pressure);
                s.high = s.high.max(r.pressure);
                s.lean = s.lean.max(r.tilt.0.abs()).max(r.tilt.1.abs());
            }
            s.button |= r.pen & 1 != 0;
            s.eraser |= r.pen & 6 != 0;
            self.ink(window, (x, y + bar + text), touching, r.pressure);
        }
        if LIVE.load(SeqCst) {
            for f in self.pack.points(place.number, &points).unwrap_or_default() {
                self.send(Job::Live(f, came));
            }
        } else {
            for p in &points {
                for f in self.pack.points(place.number, &[*p]).unwrap_or_default() {
                    self.record.push((p.at_us as u64, f));
                }
            }
        }
    }

    /// Our own copy of the line, in the pad.
    fn ink(&mut self, window: HWND, at: (i32, i32), touching: bool, pressure: u32) {
        if let (Some(from), true) = (self.last, touching) {
            let line = [from.0, from.1, at.0, at.1, 1 + pressure as i32 * 20 / 1024];
            self.lines.push(line);
            unsafe {
                let dc = GetDC(window);
                stroke(dc, &line);
                ReleaseDC(window, dc);
            }
        }
        self.last = touching.then_some(at);
    }

    /// The real pen left the pad.
    fn left(&mut self) {
        if lock(&PLACE).is_none() {
            return self.forget();
        }
        if self.first_at.is_none() {
            return;
        }
        if self.down { self.cut() } else { self.end() }
    }

    /// Windows took the real pen away while it touched.
    fn cut(&mut self) {
        if lock(&PLACE).is_none() {
            return self.forget();
        }
        note("  the real pen was cut off while it touched the pad".into());
        self.end();
        if LIVE.swap(false, SeqCst) {
            note("switched from live to after each stroke".into());
            say(
                "Two pens at once did not work here. Now it draws after you take the pen away. Please draw again.",
            );
        }
    }

    /// After a stop: what was begun is not drawn.
    fn forget(&mut self) {
        if self.first_at.is_some() {
            let _ = self.pack.gone();
            self.record.clear();
            self.clean();
        }
    }

    fn clean(&mut self) {
        (self.first_at, self.last_us, self.down, self.last, self.seen) =
            (None, 0, false, None, NOTHING);
    }

    fn end(&mut self) {
        let gone = self.pack.gone();
        let mut record = std::mem::take(&mut self.record);
        let s = &self.seen;
        if s.touching > 0 {
            note(format!(
                "stroke ({}): {} points, {} touching, pressure {} to {} of 1024, lean up to {}, button {}, eraser {}",
                if record.is_empty() { "live" } else { "after" },
                s.points,
                s.touching,
                s.low,
                s.high,
                s.lean,
                s.button,
                s.eraser
            ));
        }
        if let Ok(f) = gone {
            if record.is_empty() {
                self.send(Job::Live(f, win::ticks()));
            } else if s.touching > 0 {
                record.push((self.last_us as u64, f));
                if let Some(p) = lock(&PLACE).as_ref() {
                    bring(p.window);
                }
                self.send(Job::Play(record));
            }
        }
        self.clean();
    }
}

/// Asks Windows to put the art program in front. Windows may say no; then nothing is drawn.
fn bring(window: isize) {
    if win::front() != window {
        unsafe { SetForegroundWindow(window as HWND) };
    }
}

unsafe fn stroke(dc: HDC, l: &[i32; 5]) {
    unsafe {
        let pen = CreatePen(PS_SOLID, l[4], 0x404040);
        let old = SelectObject(dc, pen);
        MoveToEx(dc, l[0], l[1], null_mut());
        LineTo(dc, l[2], l[3]);
        SelectObject(dc, old);
        DeleteObject(pen);
    }
}

unsafe fn paint(window: HWND) {
    let (bar, text, w, h) = sizes();
    unsafe {
        let mut p = PAINTSTRUCT::default();
        let dc = BeginPaint(window, &mut p);
        let font = CreateFontW(
            -(win::scale() * 14.0) as i32,
            0,
            0,
            0,
            400,
            0,
            0,
            0,
            1,
            0,
            0,
            5,
            0,
            w!("Segoe UI"),
        );
        let old = SelectObject(dc, font);
        let mode = if LIVE.load(SeqCst) {
            "Mode: while I draw"
        } else {
            "Mode: after I draw"
        };
        for (n, name) in ["1 Draw with pen", "2 Draw a picture", mode, "Stop (Esc)"]
            .iter()
            .enumerate()
        {
            let n = n as i32;
            let mut r = RECT {
                left: n * w / BUTTONS,
                top: 0,
                right: (n + 1) * w / BUTTONS,
                bottom: bar,
            };
            DrawFrameControl(dc, &mut r, DFC_BUTTON, DFCS_BUTTONPUSH);
            SetBkMode(dc, TRANSPARENT as _);
            write(dc, name, &mut r, DT_CENTER | DT_VCENTER | DT_SINGLELINE);
        }
        let mut r = RECT {
            left: 0,
            top: bar,
            right: w,
            bottom: bar + text,
        };
        FillRect(dc, &r, GetStockObject(LTGRAY_BRUSH));
        r = RECT {
            left: 12,
            top: bar + 6,
            right: w - 12,
            bottom: bar + text,
        };
        let status = lock(&STATUS).clone();
        write(dc, &status, &mut r, DT_WORDBREAK);
        IntersectClipRect(dc, 0, bar + text, w, bar + text + h);
        if let Ok(pad) = PAD.try_lock()
            && let Some(pad) = pad.as_ref()
        {
            pad.lines.iter().for_each(|l| stroke(dc, l));
        }
        SelectObject(dc, old);
        DeleteObject(font);
        EndPaint(window, &p);
    }
}

unsafe fn write(dc: HDC, text: &str, r: &mut RECT, how: DRAW_TEXT_FORMAT) {
    let t: Vec<u16> = text.encode_utf16().collect();
    unsafe { DrawTextW(dc, t.as_ptr(), t.len() as i32, r, how) };
}

unsafe extern "system" fn told(window: HWND, m: u32, wp: WPARAM, lp: LPARAM) -> LRESULT {
    let (bar, _, w, _) = sizes();
    let with = |f: &mut dyn FnMut(&mut Pad)| {
        if let Ok(mut p) = PAD.try_lock()
            && let Some(p) = p.as_mut()
        {
            f(p)
        }
    };
    let button =
        |x: i32, y: i32| ((0..bar).contains(&y) && (0..w).contains(&x)).then_some(x * BUTTONS / w);
    match m {
        // The art program keeps the front place, even while the pad is drawn on.
        WM_MOUSEACTIVATE => return MA_NOACTIVATE as LRESULT,
        WM_POINTERACTIVATE => return PA_NOACTIVATE as LRESULT,
        WM_POINTERDOWN | WM_POINTERUPDATE | WM_POINTERUP | WM_POINTERLEAVE | WM_POINTERENTER
            if win::is_pen(wp) =>
        {
            let came = win::ticks();
            let reports = win::reports(wp);
            if m == WM_POINTERDOWN
                && let Some(r) = reports.last()
            {
                let mut p = POINT { x: r.x, y: r.y };
                unsafe { ScreenToClient(window, &mut p) };
                if let Some(n) = button(p.x, p.y) {
                    with(&mut |pad| pad.press(window, n));
                    return 0;
                }
            }
            with(&mut |pad| match m {
                WM_POINTERLEAVE => pad.left(),
                WM_POINTERENTER => {}
                _ => pad.pen(window, &reports, came),
            });
            return 0;
        }
        WM_POINTERCAPTURECHANGED => {
            with(&mut |pad| {
                if pad.down {
                    pad.cut()
                }
            });
            return 0;
        }
        WM_LBUTTONDOWN => {
            if let Some(n) = button((lp & 0xffff) as i16 as i32, (lp >> 16) as i16 as i32) {
                with(&mut |pad| pad.press(window, n));
            }
            return 0;
        }
        WM_TIMER => {
            with(&mut |pad| {
                if wp == 1 {
                    pad.count_down(window)
                } else if pad.first_at.is_some() {
                    pad.send(Job::Alive)
                }
            });
            return 0;
        }
        WM_PAINT => {
            unsafe { paint(window) };
            return 0;
        }
        WM_CLOSE => {
            QUIT.store(true, SeqCst); // Stops the pen before the window goes.
            unsafe { DestroyWindow(window) };
            return 0;
        }
        WM_DESTROY => {
            unsafe { PostQuitMessage(0) };
            return 0;
        }
        _ => {}
    }
    unsafe { DefWindowProcW(window, m, wp, lp) }
}
