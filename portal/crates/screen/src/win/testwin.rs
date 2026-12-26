//! Windows of our own, the only thing the tests and probes look at.

use std::sync::mpsc::channel;
use std::thread::JoinHandle;

use windows::Win32::Foundation::{COLORREF, HWND, LPARAM, LRESULT, POINT, RECT, WPARAM};
use windows::Win32::Graphics::Gdi::*;
use windows::Win32::System::LibraryLoader::GetModuleHandleW;
use windows::Win32::UI::WindowsAndMessaging::*;
use windows_core::{Result, w};

/// How the window behaves.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum WindowKind {
    /// On top, never takes the keyboard.
    Plain,
    /// As `Plain`, and clicks go through it: a cover over the screen.
    Cover,
}

/// A borderless window of one colour.
pub struct TestWindow {
    hwnd: isize,
    thread: Option<JoinHandle<()>>,
    /// Left, top, width, height in screen pixels.
    pub area: (i32, i32, i32, i32),
}

impl TestWindow {
    /// Shows a window without taking focus. `colour` is 0x00BBGGRR.
    pub fn new(
        x: i32,
        y: i32,
        width: i32,
        height: i32,
        colour: u32,
        kind: WindowKind,
    ) -> Result<Self> {
        let (tx, rx) = channel();
        let thread = std::thread::spawn(move || unsafe {
            let made = create(x, y, width, height, colour, kind);
            let ok = made.is_ok();
            let _ = tx.send(made.map(|h| h.0 as isize));
            if ok {
                let mut m = MSG::default();
                while GetMessageW(&mut m, None, 0, 0).as_bool() {
                    DispatchMessageW(&m);
                }
            }
        });
        let hwnd = rx.recv().expect("window thread")?;
        Ok(Self {
            hwnd,
            thread: Some(thread),
            area: (x, y, width, height),
        })
    }

    fn handle(&self) -> HWND {
        HWND(self.hwnd as *mut _)
    }

    /// Changes the colour now.
    pub fn paint(&self, colour: u32) {
        self.paint_bars(colour, 0, 0);
    }

    /// Fills with `colour` and draws black bars from `offset`, every `step` pixels (none when 0).
    pub fn paint_bars(&self, colour: u32, offset: i32, step: i32) {
        unsafe {
            SetWindowLongPtrW(self.handle(), GWLP_USERDATA, colour as isize);
            let dc = GetDC(Some(self.handle()));
            fill(
                dc,
                RECT {
                    left: 0,
                    top: 0,
                    right: self.area.2,
                    bottom: self.area.3,
                },
                colour,
            );
            let mut x = offset;
            while step > 0 && x < self.area.2 {
                fill(
                    dc,
                    RECT {
                        left: x,
                        top: 0,
                        right: x + step / 2,
                        bottom: self.area.3,
                    },
                    0,
                );
                x += step;
            }
            let _ = GdiFlush();
            ReleaseDC(Some(self.handle()), dc);
        }
    }

    /// Ask Windows that no capture shall see this window (the screen itself still shows it).
    pub fn hide_from_capture(&self) -> Result<()> {
        unsafe { SetWindowDisplayAffinity(self.handle(), WDA_EXCLUDEFROMCAPTURE) }
    }

    /// The kind of window a click at this window's middle would reach.
    pub fn clicked_class(&self) -> String {
        let p = POINT {
            x: self.area.0 + self.area.2 / 2,
            y: self.area.1 + self.area.3 / 2,
        };
        let mut name = [0u16; 128];
        let n = unsafe { GetClassNameW(WindowFromPoint(p), &mut name) };
        String::from_utf16_lossy(&name[..n.max(0) as usize])
    }

    /// Would a click at the window's middle reach this window?
    pub fn takes_clicks(&self) -> bool {
        let p = POINT {
            x: self.area.0 + self.area.2 / 2,
            y: self.area.1 + self.area.3 / 2,
        };
        unsafe { WindowFromPoint(p) == self.handle() }
    }
}

impl Drop for TestWindow {
    fn drop(&mut self) {
        unsafe {
            let _ = PostMessageW(Some(self.handle()), WM_CLOSE, WPARAM(0), LPARAM(0));
        }
        if let Some(t) = self.thread.take() {
            let _ = t.join();
        }
    }
}

unsafe fn fill(dc: HDC, r: RECT, colour: u32) {
    unsafe {
        let brush = CreateSolidBrush(COLORREF(colour));
        FillRect(dc, &r, brush);
        let _ = DeleteObject(brush.into());
    }
}

unsafe fn create(x: i32, y: i32, w: i32, h: i32, colour: u32, kind: WindowKind) -> Result<HWND> {
    unsafe {
        let instance = GetModuleHandleW(None)?;
        let class = w!("JoyPortalScreenTest");
        let wc = WNDCLASSW {
            lpfnWndProc: Some(proc),
            hInstance: instance.into(),
            lpszClassName: class,
            ..Default::default()
        };
        RegisterClassW(&wc); // a second window finds it registered
        let mut ex = WS_EX_TOPMOST | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE;
        if kind == WindowKind::Cover {
            ex |= WS_EX_LAYERED | WS_EX_TRANSPARENT;
        }
        let hwnd = CreateWindowExW(
            ex,
            class,
            w!(""),
            WS_POPUP,
            x,
            y,
            w,
            h,
            None,
            None,
            Some(instance.into()),
            None,
        )?;
        if kind == WindowKind::Cover {
            SetLayeredWindowAttributes(hwnd, COLORREF(0), 255, LWA_ALPHA)?;
        }
        SetWindowLongPtrW(hwnd, GWLP_USERDATA, colour as isize);
        let _ = ShowWindow(hwnd, SW_SHOWNOACTIVATE);
        let _ = UpdateWindow(hwnd);
        Ok(hwnd)
    }
}

unsafe extern "system" fn proc(hwnd: HWND, message: u32, w: WPARAM, l: LPARAM) -> LRESULT {
    unsafe {
        match message {
            WM_PAINT => {
                let mut ps = PAINTSTRUCT::default();
                let dc = BeginPaint(hwnd, &mut ps);
                fill(
                    dc,
                    ps.rcPaint,
                    GetWindowLongPtrW(hwnd, GWLP_USERDATA) as u32,
                );
                let _ = EndPaint(hwnd, &ps);
                LRESULT(0)
            }
            WM_DESTROY => {
                PostQuitMessage(0);
                LRESULT(0)
            }
            _ => DefWindowProcW(hwnd, message, w, l),
        }
    }
}
