//! Halo opens when a dragged thing pauses. Nothing watches the mouse: Windows tells us that its drag picture window
//! (class `SysDragImage`) has appeared, and only while it is there do we look at the pointer, about 15 times a second.
//! No hook, and the drag itself is never touched.
//!
//! What a drag holds cannot be told from outside without touching it, so a dragged piece of text with a drag picture
//! opens Halo too.

use std::cell::RefCell;
use std::sync::mpsc;
use std::thread::JoinHandle;
use std::time::{Duration, Instant};
use windows_sys::Win32::Foundation::{HWND, POINT};
use windows_sys::Win32::System::Threading::GetCurrentThreadId;
use windows_sys::Win32::UI::Accessibility::{SetWinEventHook, UnhookWinEvent, HWINEVENTHOOK};
use windows_sys::Win32::UI::WindowsAndMessaging::{
    GetClassNameW, GetCursorPos, GetMessageW, IsWindowVisible, KillTimer, PostThreadMessageW, SetTimer,
    EVENT_OBJECT_HIDE, EVENT_OBJECT_SHOW, MSG, OBJID_WINDOW, WINEVENT_OUTOFCONTEXT, WM_QUIT, WM_TIMER,
};

/// How often the pointer is looked at while something is dragged.
const LOOK_MS: u32 = 66;
/// Held this still, this long, is a pause.
const STILL: Duration = Duration::from_millis(400);
const NEAR: i32 = 6;

/// What a drag did.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Drag {
    /// It stopped moving for a moment. Told once a drag.
    Paused,
    /// A drag that had paused is over.
    Over,
}

/// One drag, from the moment its picture appears.
struct Pause {
    at: (i32, i32),
    since: Instant,
    told: bool,
}

impl Pause {
    fn new(at: (i32, i32), now: Instant) -> Self {
        Self { at, since: now, told: false }
    }

    /// True the one time the drag has been still long enough.
    fn step(&mut self, at: (i32, i32), now: Instant) -> bool {
        if (at.0 - self.at.0).abs() > NEAR || (at.1 - self.at.1).abs() > NEAR {
            (self.at, self.since) = (at, now);
        } else if !self.told && now.duration_since(self.since) >= STILL {
            self.told = true;
            return true;
        }
        false
    }
}

/// Whether a button is held, and where the pointer is.
type Look = fn() -> (bool, (i32, i32));

fn look() -> (bool, (i32, i32)) {
    let mut at = POINT { x: 0, y: 0 };
    // SAFETY: a plain read of where the pointer is.
    unsafe { GetCursorPos(&mut at) };
    (crate::shell::mouse_held(), (at.x, at.y))
}

struct Watching {
    look: Look,
    tell: Box<dyn FnMut(Drag)>,
    /// The picture window, its timer and the drag's state.
    drag: Option<(HWND, usize, Pause)>,
}

thread_local!(static WATCHING: RefCell<Option<Watching>> = const { RefCell::new(None) });

impl Watching {
    fn end(&mut self) {
        let Some((_, timer, pause)) = self.drag.take() else { return };
        // SAFETY: our own thread's timer.
        unsafe { KillTimer(std::ptr::null_mut(), timer) };
        if pause.told {
            (self.tell)(Drag::Over);
        }
    }
}

fn is_drag_picture(window: HWND) -> bool {
    let mut name = [0u16; 32];
    // SAFETY: a buffer of the length given; a window that is gone only gives 0.
    let n = unsafe { GetClassNameW(window, name.as_mut_ptr(), name.len() as i32) };
    String::from_utf16_lossy(&name[..n.max(0) as usize]) == "SysDragImage"
}

unsafe extern "system" fn told(
    _: HWINEVENTHOOK,
    event: u32,
    window: HWND,
    object: i32,
    child: i32,
    _: u32,
    _: u32,
) {
    if object != OBJID_WINDOW || child != 0 || window.is_null() || !is_drag_picture(window) {
        return;
    }
    WATCHING.with_borrow_mut(|w| {
        let Some(w) = w else { return };
        if event == EVENT_OBJECT_SHOW {
            let (held, at) = (w.look)();
            if held && w.drag.is_none() {
                // SAFETY: a timer of this thread's queue.
                let timer = unsafe { SetTimer(std::ptr::null_mut(), 0, LOOK_MS, None) };
                w.drag = Some((window, timer, Pause::new(at, Instant::now())));
            }
        } else if w.drag.as_ref().is_some_and(|d| d.0 == window) {
            w.end();
        }
    });
}

fn tick() {
    WATCHING.with_borrow_mut(|w| {
        let Some(w) = w else { return };
        let (held, at) = (w.look)();
        let Some((window, _, pause)) = &mut w.drag else { return };
        // SAFETY: a plain read; a window that is gone is not visible.
        if !held || unsafe { IsWindowVisible(*window) } == 0 {
            w.end();
        } else if pause.step(at, Instant::now()) {
            (w.tell)(Drag::Paused);
        }
    });
}

/// Held while Halo is the chosen way of opening; dropping it stops the watching.
pub struct DragPause {
    thread: u32,
    running: Option<JoinHandle<()>>,
}

impl DragPause {
    pub fn start(tell: impl FnMut(Drag) + Send + 'static) -> Option<Self> {
        Self::with(look, tell)
    }

    fn with(look: Look, tell: impl FnMut(Drag) + Send + 'static) -> Option<Self> {
        let (ready, started) = mpsc::channel();
        let running = std::thread::spawn(move || {
            WATCHING.set(Some(Watching { look, tell: Box::new(tell), drag: None }));
            // SAFETY: out of context, so nothing of ours is put into another program; events come to this thread's
            // own message loop, and the message is a plain local.
            unsafe {
                let hook = SetWinEventHook(
                    EVENT_OBJECT_SHOW,
                    EVENT_OBJECT_HIDE,
                    std::ptr::null_mut(),
                    Some(told),
                    0,
                    0,
                    WINEVENT_OUTOFCONTEXT,
                );
                let _ = ready.send((!hook.is_null()).then(|| GetCurrentThreadId()));
                if hook.is_null() {
                    return;
                }
                let mut message: MSG = std::mem::zeroed();
                while GetMessageW(&mut message, std::ptr::null_mut(), 0, 0) > 0 {
                    if message.message == WM_TIMER {
                        tick();
                    }
                }
                UnhookWinEvent(hook);
            }
            WATCHING.set(None);
        });
        let thread = started.recv().ok().flatten()?;
        Some(Self { thread, running: Some(running) })
    }
}

impl Drop for DragPause {
    fn drop(&mut self) {
        // SAFETY: the thread has a message queue: it set a hook that posts to it.
        unsafe { PostThreadMessageW(self.thread, WM_QUIT, 0, 0) };
        if let Some(running) = self.running.take() {
            let _ = running.join();
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::atomic::{AtomicBool, Ordering};
    use windows_sys::Win32::UI::WindowsAndMessaging::{
        CreateWindowExW, DefWindowProcW, DestroyWindow, DispatchMessageW, PeekMessageW, RegisterClassW,
        ShowWindow, PM_REMOVE, SW_HIDE, SW_SHOWNOACTIVATE, WNDCLASSW, WS_EX_NOACTIVATE, WS_EX_TOOLWINDOW,
        WS_POPUP,
    };

    #[test]
    fn a_pause_is_told_once_and_moving_starts_the_wait_again() {
        let start = Instant::now();
        let ms = |n| start + Duration::from_millis(n);
        let mut p = Pause::new((100, 100), start);
        assert!(!p.step((104, 97), ms(300)), "not long enough");
        assert!(!p.step((200, 100), ms(390)), "moved");
        assert!(!p.step((201, 101), ms(700)));
        assert!(p.step((203, 100), ms(800)));
        assert!(!p.step((203, 100), ms(5000)), "once");
        assert!(!p.step((900, 100), ms(5100)) && !p.step((900, 100), ms(6000)), "once a drag");
    }

    static HELD: AtomicBool = AtomicBool::new(true);

    fn made_up() -> (bool, (i32, i32)) {
        (HELD.load(Ordering::SeqCst), (50, 50))
    }

    fn pump(for_ms: u64) {
        let end = Instant::now() + Duration::from_millis(for_ms);
        while Instant::now() < end {
            // SAFETY: this thread's own messages.
            unsafe {
                let mut m: MSG = std::mem::zeroed();
                while PeekMessageW(&mut m, std::ptr::null_mut(), 0, 0, PM_REMOVE) != 0 {
                    DispatchMessageW(&m);
                }
            }
            std::thread::sleep(Duration::from_millis(10));
        }
    }

    /// Windows really sends the events for a window of that class. The window is ours, off every screen, and no
    /// button or pointer is used. That Explorer's own drag picture is of this class is NOT shown by this.
    #[test]
    fn windows_tells_when_a_drag_picture_appears_and_goes() {
        let class: Vec<u16> = "SysDragImage\0".encode_utf16().collect();
        // SAFETY: a plain window of a class of our own, made and destroyed on this thread.
        let window = unsafe {
            let mut c: WNDCLASSW = std::mem::zeroed();
            c.lpfnWndProc = Some(DefWindowProcW);
            c.lpszClassName = class.as_ptr();
            RegisterClassW(&c);
            CreateWindowExW(
                WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW,
                class.as_ptr(),
                class.as_ptr(),
                WS_POPUP,
                -32000,
                -32000,
                1,
                1,
                std::ptr::null_mut(),
                std::ptr::null_mut(),
                std::ptr::null_mut(),
                std::ptr::null(),
            )
        };
        assert!(!window.is_null() && is_drag_picture(window));
        let (tell, told) = mpsc::channel();
        let watch = DragPause::with(made_up, move |d| {
            let _ = tell.send(d);
        })
        .expect("a hook");
        // SAFETY: our own window.
        unsafe { ShowWindow(window, SW_SHOWNOACTIVATE) };
        pump(1000);
        assert_eq!(told.try_recv(), Ok(Drag::Paused));
        // SAFETY: our own window.
        unsafe { ShowWindow(window, SW_HIDE) };
        pump(300);
        assert_eq!(told.try_recv(), Ok(Drag::Over));
        // No button held: nothing is watched.
        HELD.store(false, Ordering::SeqCst);
        unsafe { ShowWindow(window, SW_SHOWNOACTIVATE) };
        pump(700);
        assert!(told.try_recv().is_err());
        drop(watch);
        // SAFETY: our own window.
        unsafe { DestroyWindow(window) };
    }
}
