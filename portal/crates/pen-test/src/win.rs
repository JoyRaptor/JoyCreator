//! The few Windows calls the test needs.

use std::ptr::{null, null_mut};
use std::sync::{Arc, Mutex};

use windows_sys::Win32::Foundation::*;
use windows_sys::Win32::Graphics::Gdi::*;
use windows_sys::Win32::Storage::FileSystem::*;
use windows_sys::Win32::System::Performance::*;
use windows_sys::Win32::System::StationsAndDesktops::*;
use windows_sys::Win32::System::Threading::*;
use windows_sys::Win32::UI::Controls::*;
use windows_sys::Win32::UI::HiDpi::*;
use windows_sys::Win32::UI::Input::Pointer::*;
use windows_sys::Win32::UI::WindowsAndMessaging::*;
use windows_sys::core::BOOL;

use crate::sender::{Frame, Glass, Phase, Screen};

/// The high-precision clock, in ticks.
pub fn ticks() -> i64 {
    let mut t = 0;
    unsafe { QueryPerformanceCounter(&mut t) };
    t
}

/// Ticks in a second.
pub fn ticks_per_second() -> i64 {
    let mut t = 0;
    unsafe { QueryPerformanceFrequency(&mut t) };
    t
}

/// Real pixels everywhere, whatever the screen scaling.
pub fn real_pixels() {
    unsafe { SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2) };
}

/// All screens, the main one first.
pub fn screens() -> Vec<Screen> {
    unsafe extern "system" fn add(_: HMONITOR, _: HDC, r: *mut RECT, list: LPARAM) -> BOOL {
        let (r, list) = unsafe { (*r, &mut *(list as *mut Vec<Screen>)) };
        list.push(Screen {
            left: r.left,
            top: r.top,
            width: (r.right - r.left) as u32,
            height: (r.bottom - r.top) as u32,
        });
        1
    }
    let mut list: Vec<Screen> = Vec::new();
    unsafe { EnumDisplayMonitors(null_mut(), null(), Some(add), &mut list as *mut _ as LPARAM) };
    list.sort_by_key(|s| (s.left, s.top) != (0, 0));
    list
}

/// The main screen's scaling: 2.0 is 200 %.
pub fn scale() -> f64 {
    unsafe { GetDpiForSystem() as f64 / 96.0 }
}

/// The name of the desktop that gets input now: "Default" is the ordinary one. `None` means Windows will not say,
/// as when a permission box or the lock screen has it.
pub fn input_desktop() -> Option<String> {
    unsafe {
        let d = OpenInputDesktop(0, 0, DESKTOP_READOBJECTS);
        if d.is_null() {
            return None;
        }
        let mut b = [0u16; 64];
        let ok = GetUserObjectInformationW(d, UOI_NAME, b.as_mut_ptr().cast(), 128, null_mut());
        CloseDesktop(d);
        (ok != 0).then(|| {
            String::from_utf16_lossy(&b)
                .trim_end_matches('\0')
                .to_string()
        })
    }
}

/// The outermost window at a pixel.
pub fn root_at(x: i32, y: i32) -> isize {
    unsafe { GetAncestor(WindowFromPoint(POINT { x, y }), GA_ROOT) as isize }
}

/// The program a window belongs to.
pub fn program_of(w: isize) -> u32 {
    let mut p = 0;
    unsafe { GetWindowThreadProcessId(w as HWND, &mut p) };
    p
}

/// The file name and version of a window's program, such as `krita.exe 4.1.7.0`.
pub fn program_name(w: isize) -> String {
    unsafe {
        let p = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, program_of(w));
        if p.is_null() {
            return "unknown program".into();
        }
        let mut path = [0u16; 1024];
        let mut n = 1023;
        let ok = QueryFullProcessImageNameW(p, 0, path.as_mut_ptr(), &mut n);
        CloseHandle(p);
        if ok == 0 {
            return "unknown program".into();
        }
        let full = String::from_utf16_lossy(&path[..n as usize]);
        let name = full.rsplit('\\').next().unwrap_or_default().to_string();
        let size = GetFileVersionInfoSizeW(path.as_ptr(), null_mut());
        let mut data = vec![0u8; size as usize];
        let (mut found, mut len) = (null_mut(), 0);
        if size == 0
            || GetFileVersionInfoW(path.as_ptr(), 0, size, data.as_mut_ptr().cast()) == 0
            || VerQueryValueW(
                data.as_ptr().cast(),
                windows_sys::core::w!("\\"),
                &mut found,
                &mut len,
            ) == 0
            || (len as usize) < size_of::<VS_FIXEDFILEINFO>()
        {
            return format!("{name} (version unknown)");
        }
        let v: VS_FIXEDFILEINFO = std::ptr::read_unaligned(found.cast());
        let (a, b) = (v.dwFileVersionMS, v.dwFileVersionLS);
        format!(
            "{name} {}.{}.{}.{}",
            a >> 16,
            a & 0xffff,
            b >> 16,
            b & 0xffff
        )
    }
}

/// The window in front.
pub fn front() -> isize {
    unsafe { GetForegroundWindow() as isize }
}

/// One movement given to Windows, and when.
#[derive(Clone, Copy)]
pub struct Sent {
    /// The movement.
    pub frame: Frame,
    /// Just before it was given.
    pub at: i64,
}

type Allowed = Box<dyn Fn(i32, i32) -> bool + Send>;

/// The injected pen of Windows 10.
pub struct Ink {
    device: isize,
    allowed: Allowed,
    /// What was sent, when a test wants to know.
    pub log: Option<Arc<Mutex<Vec<Sent>>>>,
}

impl Ink {
    /// A pen that may draw only where `allowed` says so, asked again for every point.
    pub fn new(allowed: Allowed) -> Result<Ink, u32> {
        let mut ink = Ink {
            device: 0,
            allowed,
            log: None,
        };
        ink.make()?;
        Ok(ink)
    }

    fn make(&mut self) -> Result<(), u32> {
        let d = unsafe { CreateSyntheticPointerDevice(PT_PEN, 1, POINTER_FEEDBACK_NONE) };
        if d.is_null() {
            return Err(unsafe { GetLastError() });
        }
        self.device = d as isize;
        Ok(())
    }
}

impl Glass for Ink {
    fn put(&mut self, f: &Frame) -> Result<(), u32> {
        if self.device == 0 {
            self.make()?;
        }
        let at = POINT { x: f.x, y: f.y };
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
        for _ in 0..100 {
            let t = ticks();
            if unsafe { InjectSyntheticPointerInput(self.device as _, &info, 1) } != 0 {
                if let Some(log) = &self.log {
                    log.lock().unwrap().push(Sent { frame: *f, at: t });
                }
                return Ok(());
            }
            let e = unsafe { GetLastError() };
            if e != ERROR_NOT_READY {
                return Err(e);
            }
            // Documented: no two movements within 0.1 ms. Offer the same one again.
            let wait = ticks() + ticks_per_second() / 20_000;
            while ticks() < wait {
                std::hint::spin_loop();
            }
        }
        Err(ERROR_NOT_READY)
    }

    fn reset(&mut self) {
        if self.device != 0 {
            unsafe { DestroySyntheticPointerDevice(self.device as _) };
            self.device = 0;
        }
    }

    fn clear(&mut self, x: i32, y: i32) -> bool {
        (self.allowed)(x, y)
    }
}

impl Drop for Ink {
    fn drop(&mut self) {
        self.reset();
    }
}

/// One pen report as Windows gives it.
#[derive(Clone, Copy, Debug, Default)]
pub struct Report {
    /// Which pen.
    pub id: u32,
    /// Its device.
    pub device: isize,
    /// POINTER_FLAG_ bits.
    pub flags: u32,
    /// Which button changed.
    pub change: i32,
    /// Pixel.
    pub x: i32,
    /// Pixel.
    pub y: i32,
    /// The finer position some programs use (Krita 4.1.7 does), worked out in pixels as Krita does it.
    pub fine: Option<(f64, f64)>,
    /// PEN_FLAG_ bits.
    pub pen: u32,
    /// PEN_MASK_ bits.
    pub mask: u32,
    /// 0 to 1024.
    pub pressure: u32,
    /// Degrees.
    pub tilt: (i32, i32),
    /// Degrees.
    pub twist: u32,
    /// Windows' own time for it, in ticks.
    pub at: i64,
}

fn report(p: &POINTER_PEN_INFO) -> Report {
    let i = &p.pointerInfo;
    let (mut d, mut s) = (RECT::default(), RECT::default());
    let ok = unsafe { GetPointerDeviceRects(i.sourceDevice, &mut d, &mut s) } != 0
        && d.right > d.left
        && d.bottom > d.top;
    let fine = ok.then(|| {
        let kx = (s.right - s.left) as f64 / (d.right - d.left) as f64;
        let ky = (s.bottom - s.top) as f64 / (d.bottom - d.top) as f64;
        let h = i.ptHimetricLocationRaw;
        (
            s.left as f64 + kx * (h.x - d.left) as f64,
            s.top as f64 + ky * (h.y - d.top) as f64,
        )
    });
    Report {
        id: i.pointerId,
        device: i.sourceDevice as isize,
        flags: i.pointerFlags,
        change: i.ButtonChangeType,
        x: i.ptPixelLocation.x,
        y: i.ptPixelLocation.y,
        fine,
        pen: p.penFlags,
        mask: p.penMask,
        pressure: p.pressure,
        tilt: (p.tiltX, p.tiltY),
        twist: p.rotation,
        at: i.PerformanceCount as i64,
    }
}

/// Whether a WM_POINTER message is from a pen.
pub fn is_pen(wp: WPARAM) -> bool {
    let mut t = 0;
    unsafe { GetPointerType(wp as u32 & 0xffff, &mut t) != 0 && t == PT_PEN }
}

/// Every report in a WM_POINTER message, oldest first. Windows may put several in one message.
pub fn reports(wp: WPARAM) -> Vec<Report> {
    let id = wp as u32 & 0xffff;
    unsafe {
        let mut one = POINTER_PEN_INFO::default();
        if GetPointerPenInfo(id, &mut one) == 0 {
            return Vec::new();
        }
        let mut n = one.pointerInfo.historyCount;
        if n <= 1 {
            return vec![report(&one)];
        }
        let mut all = vec![POINTER_PEN_INFO::default(); n as usize];
        if GetPointerPenInfoHistory(id, &mut n, all.as_mut_ptr()) == 0 {
            return vec![report(&one)];
        }
        all.truncate(n as usize);
        all.iter().rev().map(report).collect()
    }
}
