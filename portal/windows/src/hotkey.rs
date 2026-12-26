//! Halo's one keyboard shortcut, through `RegisterHotKey`: Windows tells us of this shortcut and of nothing else.
//! No hook watches the keyboard or the mouse.

use std::sync::mpsc;
use std::thread::JoinHandle;
use windows_sys::Win32::System::Threading::GetCurrentThreadId;
use windows_sys::Win32::UI::Input::KeyboardAndMouse::{
    RegisterHotKey, UnregisterHotKey, MOD_ALT, MOD_CONTROL, MOD_NOREPEAT,
};
use windows_sys::Win32::UI::WindowsAndMessaging::{
    GetMessageW, PostThreadMessageW, MSG, WM_HOTKEY, WM_QUIT,
};

/// Ctrl+Alt+J. The pages name it in words.
const KEY: u32 = b'J' as u32;

/// Held while the shortcut is ours; dropping it gives it back.
pub struct Hotkey {
    thread: u32,
    running: Option<JoinHandle<()>>,
}

impl Hotkey {
    /// `None` when another program already has the shortcut.
    pub fn register(mut pressed: impl FnMut() + Send + 'static) -> Option<Self> {
        let (ready, started) = mpsc::channel();
        let running = std::thread::spawn(move || {
            // SAFETY: a thread's own hot key and its own message queue; the message is a plain local.
            unsafe {
                let mine =
                    RegisterHotKey(std::ptr::null_mut(), 1, MOD_CONTROL | MOD_ALT | MOD_NOREPEAT, KEY) != 0;
                let _ = ready.send(mine.then(|| GetCurrentThreadId()));
                if !mine {
                    return;
                }
                let mut message: MSG = std::mem::zeroed();
                while GetMessageW(&mut message, std::ptr::null_mut(), 0, 0) > 0 {
                    if message.message == WM_HOTKEY {
                        pressed();
                    }
                }
                UnregisterHotKey(std::ptr::null_mut(), 1);
            }
        });
        let thread = started.recv().ok().flatten()?;
        Some(Self {
            thread,
            running: Some(running),
        })
    }
}

impl Drop for Hotkey {
    fn drop(&mut self) {
        // SAFETY: the thread has a message queue, since it registered a hot key on it.
        unsafe { PostThreadMessageW(self.thread, WM_QUIT, 0, 0) };
        if let Some(running) = self.running.take() {
            let _ = running.join();
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_shortcut_in_use_is_said_and_it_is_given_back() {
        // Some other program may hold it on this PC: then there is nothing to check.
        let Some(first) = Hotkey::register(|| {}) else {
            return;
        };
        assert!(Hotkey::register(|| {}).is_none(), "taken twice");
        drop(first);
        assert!(Hotkey::register(|| {}).is_some(), "not given back");
    }
}
