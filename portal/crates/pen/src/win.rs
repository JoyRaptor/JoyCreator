//! Every Windows call of the pen, and all the unsafe code of this crate.

use std::ptr::{null, null_mut};
use std::sync::Mutex;
use std::sync::atomic::{AtomicIsize, Ordering};
use std::time::{Duration, Instant};

use windows_sys::Win32::Foundation::*;
use windows_sys::Win32::Graphics::Gdi::*;
use windows_sys::Win32::System::LibraryLoader::GetModuleHandleW;
use windows_sys::Win32::System::Performance::*;
use windows_sys::Win32::System::StationsAndDesktops::*;
use windows_sys::Win32::System::SystemInformation::GetTickCount;
use windows_sys::Win32::UI::Controls::*;
use windows_sys::Win32::UI::HiDpi::*;
use windows_sys::Win32::UI::Input::KeyboardAndMouse::{GetLastInputInfo, LASTINPUTINFO};
use windows_sys::Win32::UI::Input::Pointer::*;
use windows_sys::Win32::UI::WindowsAndMessaging::*;
use windows_sys::core::{BOOL, w};

use crate::drive::Glass;
use crate::read::Raw;
use crate::sum::{Frame, Phase, Screen};

/// The high-precision clock in microseconds.
pub fn now_us() -> u64 {
    let mut t = 0;
    unsafe { QueryPerformanceCounter(&mut t) };
    to_us(t as u64)
}

fn to_us(ticks: u64) -> u64 {
    let mut f = 0;
    unsafe { QueryPerformanceFrequency(&mut f) };
    (u128::from(ticks) * 1_000_000 / (f.max(1) as u128)) as u64
}

/// This thread works in real pixels on every screen, whatever the scaling. The window of a [`crate::Reader`] should
/// be made on such a thread.
pub fn real_pixels_on_this_thread() {
    unsafe { SetThreadDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2) };
}

/// All screens in real pixels. Number 0 is the main one; the others follow from left to right, then top to bottom.
/// These are the numbers to tell the other device.
pub fn screens() -> Vec<Screen> {
    unsafe extern "system" fn add(_: HMONITOR, _: HDC, r: *mut RECT, list: LPARAM) -> BOOL {
        let (r, list) = unsafe { (*r, &mut *(list as *mut Vec<Screen>)) };
        list.push(Screen {
            left: r.left,
            top: r.top,
            width: (r.right - r.left).max(1) as u32,
            height: (r.bottom - r.top).max(1) as u32,
        });
        1
    }
    let mut list: Vec<Screen> = Vec::new();
    unsafe {
        let before = SetThreadDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
        EnumDisplayMonitors(null_mut(), null(), Some(add), &mut list as *mut _ as LPARAM);
        SetThreadDpiAwarenessContext(before);
    }
    list.sort_by_key(|s| ((s.left, s.top) != (0, 0), s.left, s.top));
    list
}

/// The injected pen of Windows 10 (1809) and later. Needs no driver and no administrator.
pub struct Ink {
    device: HSYNTHETICPOINTERDEVICE,
}

impl Ink {
    /// Asks Windows for a pen; `Err` is the Windows error number.
    pub fn new() -> Result<Ink, u32> {
        let mut ink = Ink { device: null_mut() };
        ink.make()?;
        Ok(ink)
    }

    fn make(&mut self) -> Result<(), u32> {
        let device = unsafe { CreateSyntheticPointerDevice(PT_PEN, 1, POINTER_FEEDBACK_NONE) };
        if device.is_null() {
            return Err(unsafe { GetLastError() });
        }
        self.device = device;
        Ok(())
    }
}

impl Glass for Ink {
    fn put(&mut self, f: &Frame) -> Result<(), u32> {
        if self.device.is_null() {
            self.make()?;
        }
        // Windows counts injected places from the top left of the whole desktop, not from the main screen.
        let at = unsafe {
            POINT {
                x: f.x - GetSystemMetrics(SM_XVIRTUALSCREEN),
                y: f.y - GetSystemMetrics(SM_YVIRTUALSCREEN),
            }
        };
        let mut pen = POINTER_PEN_INFO::default();
        pen.pointerInfo.pointerType = PT_PEN;
        pen.pointerInfo.ptPixelLocation = at;
        pen.pointerInfo.ptPixelLocationRaw = at;
        let touching = matches!(f.phase, Phase::Down | Phase::Move);
        pen.pointerInfo.pointerFlags = match f.phase {
            Phase::Hover => POINTER_FLAG_INRANGE | POINTER_FLAG_UPDATE,
            Phase::Down => POINTER_FLAG_INRANGE | POINTER_FLAG_INCONTACT | POINTER_FLAG_DOWN,
            Phase::Move => POINTER_FLAG_INRANGE | POINTER_FLAG_INCONTACT | POINTER_FLAG_UPDATE,
            Phase::Up => POINTER_FLAG_INRANGE | POINTER_FLAG_UP,
            Phase::Leave => POINTER_FLAG_UPDATE,
        };
        if f.button {
            pen.penFlags |= PEN_FLAG_BARREL;
        }
        if f.eraser {
            pen.penFlags |= PEN_FLAG_INVERTED | if touching { PEN_FLAG_ERASER } else { 0 };
        }
        pen.penMask = PEN_MASK_PRESSURE;
        pen.pressure = f.pressure;
        if let Some((x, y)) = f.tilt {
            pen.penMask |= PEN_MASK_TILT_X | PEN_MASK_TILT_Y;
            (pen.tiltX, pen.tiltY) = (x, y);
        }
        if let Some(t) = f.twist {
            pen.penMask |= PEN_MASK_ROTATION;
            pen.rotation = t;
        }
        let info = POINTER_TYPE_INFO {
            r#type: PT_PEN,
            Anonymous: POINTER_TYPE_INFO_0 { penInfo: pen },
        };
        // A pen takes one movement per call, and no two within 0.1 ms: then offer the same one again.
        for _ in 0..200 {
            if unsafe { InjectSyntheticPointerInput(self.device, &info, 1) } != 0 {
                return Ok(());
            }
            let e = unsafe { GetLastError() };
            if e != ERROR_NOT_READY {
                return Err(e);
            }
            let until = Instant::now() + Duration::from_micros(50);
            while Instant::now() < until {
                std::hint::spin_loop();
            }
        }
        Err(ERROR_NOT_READY)
    }

    fn reset(&mut self) {
        if !self.device.is_null() {
            unsafe { DestroySyntheticPointerDevice(self.device) };
            self.device = null_mut();
        }
    }
}

impl Drop for Ink {
    fn drop(&mut self) {
        self.reset();
    }
}

/// What one window message says about a pen.
#[derive(Debug)]
pub enum Heard {
    /// Reports, oldest first, the in-between ones Windows gathered too: give them to [`crate::Reader::take`].
    Reports(Vec<Raw>),
    /// The pen left the window: call [`crate::Reader::leave`].
    Left,
}

/// Call in the window procedure of one of our own windows, with its message and `wParam`. `None` when the message
/// is not about a pen. When it is, answer the message with 0, so that Windows does not also make mouse clicks of it.
pub fn read(message: u32, wparam: usize) -> Option<Heard> {
    if !matches!(
        message,
        WM_POINTERDOWN
            | WM_POINTERUPDATE
            | WM_POINTERUP
            | WM_POINTERENTER
            | WM_POINTERLEAVE
            | WM_POINTERCAPTURECHANGED
    ) {
        return None;
    }
    let id = wparam as u32 & 0xffff;
    let mut kind = 0;
    if unsafe { GetPointerType(id, &mut kind) } == 0 || kind != PT_PEN {
        return None;
    }
    if matches!(message, WM_POINTERLEAVE | WM_POINTERCAPTURECHANGED) {
        return Some(Heard::Left);
    }
    let mut one = POINTER_PEN_INFO::default();
    if unsafe { GetPointerPenInfo(id, &mut one) } == 0 {
        return Some(Heard::Reports(Vec::new()));
    }
    let mut count = one.pointerInfo.historyCount;
    if count > 1 {
        let mut all = vec![POINTER_PEN_INFO::default(); count as usize];
        if unsafe { GetPointerPenInfoHistory(id, &mut count, all.as_mut_ptr()) } != 0 {
            all.truncate(count as usize);
            return Some(Heard::Reports(all.iter().rev().map(raw).collect())); // Newest comes first.
        }
    }
    Some(Heard::Reports(vec![raw(&one)]))
}

fn raw(p: &POINTER_PEN_INFO) -> Raw {
    let i = &p.pointerInfo;
    let px = i.ptPixelLocationRaw;
    let (mut x, mut y) = (f64::from(px.x) + 0.5, f64::from(px.y) + 0.5);
    let (mut d, mut s) = (RECT::default(), RECT::default());
    if unsafe { GetPointerDeviceRects(i.sourceDevice, &mut d, &mut s) } != 0
        && d.right > d.left
        && d.bottom > d.top
    {
        // The pen's own, finer place. Used only when it agrees with the pixel.
        let h = i.ptHimetricLocationRaw;
        let fx = f64::from(s.left)
            + f64::from(h.x - d.left) * f64::from(s.right - s.left) / f64::from(d.right - d.left);
        let fy = f64::from(s.top)
            + f64::from(h.y - d.top) * f64::from(s.bottom - s.top) / f64::from(d.bottom - d.top);
        if (fx - x).abs() <= 1.5 && (fy - y).abs() <= 1.5 {
            (x, y) = (fx, fy);
        }
    }
    Raw {
        flags: i.pointerFlags,
        pen_flags: p.penFlags,
        mask: p.penMask,
        pressure: p.pressure,
        tilt: (p.tiltX, p.tiltY),
        twist: p.rotation,
        x,
        y,
        at_us: if i.PerformanceCount != 0 {
            to_us(i.PerformanceCount)
        } else {
            now_us()
        },
    }
}

// ---- The probe's own window ----

/// How long ago the person (or a program) last moved or typed.
pub fn idle() -> Duration {
    let mut last = LASTINPUTINFO {
        cbSize: size_of::<LASTINPUTINFO>() as u32,
        dwTime: 0,
    };
    unsafe {
        if GetLastInputInfo(&mut last) == 0 {
            return Duration::ZERO;
        }
        Duration::from_millis(u64::from(GetTickCount().wrapping_sub(last.dwTime)))
    }
}

/// Whether the ordinary desktop has the input: not the lock screen or a permission box.
pub fn ordinary_desktop() -> bool {
    unsafe {
        let d = OpenInputDesktop(0, 0, DESKTOP_READOBJECTS);
        if d.is_null() {
            return false;
        }
        let mut b = [0u16; 64];
        let ok = GetUserObjectInformationW(d, UOI_NAME, b.as_mut_ptr().cast(), 128, null_mut());
        CloseDesktop(d);
        ok != 0 && String::from_utf16_lossy(&b).trim_end_matches('\0') == "Default"
    }
}

/// Whether this window is kept on top of all others and is the one a pen at this pixel would touch. It need not have
/// the keyboard: Windows often does not give that to a program started from another, and a pen goes to the window under
/// it either way.
pub fn covers(window: isize, x: i32, y: i32) -> bool {
    ordinary_desktop()
        && unsafe {
            let before = SetThreadDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
            let at = GetAncestor(WindowFromPoint(POINT { x, y }), GA_ROOT) as isize;
            let on_top = GetWindowLongW(window as HWND, GWL_EXSTYLE) as u32 & WS_EX_TOPMOST != 0;
            SetThreadDpiAwarenessContext(before);
            at == window && on_top
        }
}

/// One pen message the probe window got.
#[derive(Debug)]
pub struct Got {
    /// When it came, in [`now_us`] time.
    pub at_us: u64,
    /// What it said.
    pub heard: Heard,
}

static GOT: Mutex<Vec<Got>> = Mutex::new(Vec::new());

/// A plain window of our own, on top, on its own thread, that writes down its pen messages. For the probe.
pub struct ProbeWindow {
    /// Its number.
    pub window: isize,
    thread: Option<std::thread::JoinHandle<()>>,
}

impl ProbeWindow {
    /// Opens at this place in real pixels. `None` if Windows will not.
    pub fn open(at: Screen) -> Option<ProbeWindow> {
        static MADE: AtomicIsize = AtomicIsize::new(0);
        MADE.store(0, Ordering::SeqCst);
        let thread = std::thread::spawn(move || unsafe {
            real_pixels_on_this_thread();
            let module = GetModuleHandleW(null());
            let class = WNDCLASSW {
                lpfnWndProc: Some(told),
                hInstance: module,
                hbrBackground: GetStockObject(WHITE_BRUSH),
                hCursor: LoadCursorW(null_mut(), IDC_ARROW),
                lpszClassName: w!("JoyPortalPenProbe"),
                ..Default::default()
            };
            RegisterClassW(&class);
            let h = CreateWindowExW(
                WS_EX_TOPMOST,
                class.lpszClassName,
                w!("Joy Portal pen probe"),
                WS_POPUP | WS_VISIBLE,
                at.left,
                at.top,
                at.width as i32,
                at.height as i32,
                null_mut(),
                null_mut(),
                module,
                null(),
            );
            SetForegroundWindow(h);
            MADE.store(if h.is_null() { -1 } else { h as isize }, Ordering::SeqCst);
            if h.is_null() {
                return;
            }
            let mut m = MSG::default();
            while GetMessageW(&mut m, null_mut(), 0, 0) > 0 {
                TranslateMessage(&m);
                DispatchMessageW(&m);
            }
        });
        let mut window = 0;
        while window == 0 {
            std::thread::sleep(Duration::from_millis(5));
            window = MADE.load(Ordering::SeqCst);
        }
        (window > 0).then_some(ProbeWindow {
            window,
            thread: Some(thread),
        })
    }

    /// Takes the messages written down so far.
    pub fn take(&self) -> Vec<Got> {
        std::mem::take(&mut GOT.lock().unwrap())
    }
}

impl Drop for ProbeWindow {
    fn drop(&mut self) {
        unsafe { PostMessageW(self.window as HWND, WM_CLOSE, 0, 0) };
        if let Some(t) = self.thread.take() {
            let _ = t.join();
        }
    }
}

unsafe extern "system" fn told(h: HWND, m: u32, wp: WPARAM, lp: LPARAM) -> LRESULT {
    let at_us = now_us();
    if let Some(heard) = read(m, wp) {
        GOT.lock().unwrap().push(Got { at_us, heard });
        return 0;
    }
    if m == WM_DESTROY {
        unsafe { PostQuitMessage(0) };
        return 0;
    }
    unsafe { DefWindowProcW(h, m, wp, lp) }
}

/// What is in front and under this pixel, as window class names. For saying why the probe stopped.
pub fn who(x: i32, y: i32) -> String {
    fn class(h: HWND) -> String {
        let mut b = [0u16; 128];
        let n = unsafe { GetClassNameW(h, b.as_mut_ptr(), 128) };
        match n {
            0 => "none".into(),
            n => String::from_utf16_lossy(&b[..n as usize]),
        }
    }
    unsafe {
        let before = SetThreadDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
        let at = GetAncestor(WindowFromPoint(POINT { x, y }), GA_ROOT);
        let text = format!(
            "in front: {}; under ({x}, {y}): {}; ordinary desktop: {}",
            class(GetForegroundWindow()),
            class(at),
            ordinary_desktop()
        );
        SetThreadDpiAwarenessContext(before);
        text
    }
}
