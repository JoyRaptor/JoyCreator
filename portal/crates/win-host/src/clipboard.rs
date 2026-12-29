//! Read, write and watch the clipboard.
//!
//! Anything its owner marked as private (password managers do this) is treated
//! as if the clipboard were empty. Writes made here carry a marker so the
//! [`Watcher`] does not report them back.

use crate::{image, Error, Result};
use std::path::PathBuf;
use std::sync::mpsc;
use std::thread::JoinHandle;
use windows::core::{w, PCWSTR};
use windows::Win32::Foundation::{GlobalFree, HANDLE, HGLOBAL, HWND, LPARAM, WPARAM};
use windows::Win32::System::DataExchange::*;
use windows::Win32::System::Memory::{
    GlobalAlloc, GlobalLock, GlobalSize, GlobalUnlock, GMEM_MOVEABLE,
};
use windows::Win32::System::Threading::GetCurrentThreadId;
use windows::Win32::UI::Shell::{DragQueryFileW, HDROP};
use windows::Win32::UI::WindowsAndMessaging::*;

const CF_DIB: u32 = 8;
const CF_UNICODETEXT: u32 = 13;
const CF_HDROP: u32 = 15;
/// Largest single item read.
const MAX_BYTES: usize = 256 * 1024 * 1024;

/// What a change brought.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Content {
    /// Copied files and folders.
    Files(Vec<PathBuf>),
    /// A picture, as PNG.
    Image(Vec<u8>),
    Text(String),
}

fn register(name: PCWSTR) -> u32 {
    unsafe { RegisterClipboardFormatW(name) }
}

fn png_format() -> u32 {
    register(w!("PNG"))
}

fn own_format() -> u32 {
    register(w!("JoyPortalOwnWrite"))
}

/// The privacy rule. `exclude` is whether
/// `ExcludeClipboardContentFromMonitorProcessing` is present; the other two are
/// the values of `CanIncludeInClipboardHistory` and
/// `CanUploadToCloudClipboard`: `None` when absent, `Some(None)` when present
/// but unreadable (treated as private).
fn is_private(exclude: bool, history: Option<Option<u32>>, cloud: Option<Option<u32>>) -> bool {
    let forbids = |v: Option<Option<u32>>| matches!(v, Some(None) | Some(Some(0)));
    exclude || forbids(history) || forbids(cloud)
}

/// Holds the clipboard open; closes it on drop.
struct Open;

impl Open {
    fn new(owner: Option<HWND>) -> Result<Self> {
        // Other programs hold it briefly, so try for about half a second.
        let mut last = None;
        for _ in 0..20 {
            match unsafe { OpenClipboard(owner) } {
                Ok(()) => return Ok(Open),
                Err(e) => last = Some(e),
            }
            std::thread::sleep(std::time::Duration::from_millis(25));
        }
        Err(last.map_or(Error::Invalid("clipboard busy".into()), Error::Windows))
    }

    fn has(&self, format: u32) -> bool {
        unsafe { IsClipboardFormatAvailable(format) }.is_ok()
    }

    fn bytes(&self, format: u32) -> Option<Vec<u8>> {
        if !self.has(format) {
            return None;
        }
        unsafe {
            let global = HGLOBAL(GetClipboardData(format).ok()?.0);
            let size = GlobalSize(global);
            if size == 0 || size > MAX_BYTES {
                return None;
            }
            let p = GlobalLock(global);
            if p.is_null() {
                return None;
            }
            let out = std::slice::from_raw_parts(p.cast::<u8>(), size).to_vec();
            let _ = GlobalUnlock(global);
            Some(out)
        }
    }

    fn private(&self) -> bool {
        let value = |name| {
            let f = register(name);
            self.has(f).then(|| {
                self.bytes(f)
                    .and_then(|b| Some(u32::from_le_bytes(b.get(..4)?.try_into().ok()?)))
            })
        };
        is_private(
            self.has(register(w!("ExcludeClipboardContentFromMonitorProcessing"))),
            value(w!("CanIncludeInClipboardHistory")),
            value(w!("CanUploadToCloudClipboard")),
        )
    }

    fn text(&self) -> Option<String> {
        let units: Vec<u16> = self
            .bytes(CF_UNICODETEXT)?
            .as_chunks::<2>()
            .0
            .iter()
            .map(|&c| u16::from_le_bytes(c))
            .take_while(|&u| u != 0)
            .collect();
        Some(String::from_utf16_lossy(&units))
    }

    fn image_png(&self) -> Option<Vec<u8>> {
        if let Some(png) = self.bytes(png_format()) {
            return Some(png);
        }
        image::to_png(&image::dib_to_bmp(&self.bytes(CF_DIB)?)?).ok()
    }

    fn files(&self) -> Option<Vec<PathBuf>> {
        use std::os::windows::ffi::OsStringExt;
        if !self.has(CF_HDROP) {
            return None;
        }
        unsafe {
            let drop = HDROP(GetClipboardData(CF_HDROP).ok()?.0);
            let count = DragQueryFileW(drop, u32::MAX, None);
            let files: Vec<PathBuf> = (0..count)
                .map(|i| {
                    let mut buf = vec![0u16; DragQueryFileW(drop, i, None) as usize + 1];
                    let n = DragQueryFileW(drop, i, Some(&mut buf)) as usize;
                    std::ffi::OsString::from_wide(&buf[..n]).into()
                })
                .collect();
            (!files.is_empty()).then_some(files)
        }
    }

    fn content(&self) -> Option<Content> {
        // Text before pictures: a spreadsheet copy offers both, and means the text.
        self.files()
            .map(Content::Files)
            .or_else(|| self.text().filter(|t| !t.is_empty()).map(Content::Text))
            .or_else(|| self.image_png().map(Content::Image))
    }

    fn put(&self, format: u32, bytes: &[u8]) -> Result<()> {
        unsafe {
            let global = GlobalAlloc(GMEM_MOVEABLE, bytes.len().max(1))?;
            let p = GlobalLock(global);
            if p.is_null() {
                let _ = GlobalFree(Some(global));
                return Err(windows::core::Error::from_thread().into());
            }
            std::ptr::copy_nonoverlapping(bytes.as_ptr(), p.cast::<u8>(), bytes.len());
            let _ = GlobalUnlock(global);
            // On success the clipboard owns the memory.
            if let Err(e) = SetClipboardData(format, Some(HANDLE(global.0))) {
                let _ = GlobalFree(Some(global));
                return Err(e.into());
            }
        }
        Ok(())
    }
}

impl Drop for Open {
    fn drop(&mut self) {
        let _ = unsafe { CloseClipboard() };
    }
}

fn read<T>(f: impl FnOnce(&Open) -> Option<T>) -> Result<Option<T>> {
    let c = Open::new(None)?;
    Ok(if c.private() { None } else { f(&c) })
}

/// Text on the clipboard.
pub fn read_text() -> Result<Option<String>> {
    read(Open::text)
}

/// A picture on the clipboard, as PNG.
pub fn read_image_png() -> Result<Option<Vec<u8>>> {
    read(Open::image_png)
}

/// Files copied in Explorer.
pub fn read_files() -> Result<Option<Vec<PathBuf>>> {
    read(Open::files)
}

/// A window of our own: without an owner, emptying then setting data fails.
struct Window(HWND);

impl Window {
    fn new() -> Result<Self> {
        let hwnd = unsafe {
            CreateWindowExW(
                WINDOW_EX_STYLE(0),
                w!("STATIC"),
                w!("JoyPortalClipboard"),
                WINDOW_STYLE(0),
                0,
                0,
                0,
                0,
                Some(HWND_MESSAGE),
                None,
                None,
                None,
            )?
        };
        Ok(Window(hwnd))
    }
}

impl Drop for Window {
    fn drop(&mut self) {
        let _ = unsafe { DestroyWindow(self.0) };
    }
}

fn write(formats: &[(u32, &[u8])]) -> Result<()> {
    let window = Window::new()?;
    let c = Open::new(Some(window.0))?;
    unsafe { EmptyClipboard()? };
    // The marker goes first so it is there whenever anything else is.
    c.put(own_format(), &std::process::id().to_le_bytes())?;
    for &(format, bytes) in formats {
        c.put(format, bytes)?;
    }
    Ok(())
}

/// Text as the clipboard wants it: UTF-16, CRLF line ends, ending in zero.
fn text_bytes(text: &str) -> Vec<u8> {
    text.replace("\r\n", "\n")
        .replace('\n', "\r\n")
        .encode_utf16()
        .chain(Some(0))
        .flat_map(u16::to_le_bytes)
        .collect()
}

/// Replaces the clipboard with text.
pub fn write_text(text: &str) -> Result<()> {
    write(&[(CF_UNICODETEXT, &text_bytes(text))])
}

/// Replaces the clipboard with a picture, given as PNG (or anything Windows can
/// decode).
pub fn write_image(picture: &[u8]) -> Result<()> {
    let (w, h, pixels) = image::decode_bgra(picture)?;
    let dib = image::bgra_to_dib(w, h, &pixels);
    let png = image::to_png(picture)?;
    write(&[(png_format(), &png), (CF_DIB, &dib)])
}

/// What `CF_HDROP` holds: a head of 20 bytes that says "wide letters, from byte 20 on", then each path ending in zero
/// and one more zero.
fn drop_bytes(paths: &[PathBuf]) -> Vec<u8> {
    use std::os::windows::ffi::OsStrExt;
    let mut out = Vec::new();
    for n in [20u32, 0, 0, 0, 1] {
        out.extend(n.to_le_bytes());
    }
    for path in paths {
        out.extend(path.as_os_str().encode_wide().chain(Some(0)).flat_map(u16::to_le_bytes));
    }
    out.extend([0, 0]);
    out
}

/// Replaces the clipboard with files, as if they had been copied in Explorer.
pub fn write_files(paths: &[PathBuf]) -> Result<()> {
    const COPY: u32 = 1;
    let effect = register(w!("Preferred DropEffect"));
    write(&[(CF_HDROP, &drop_bytes(paths)), (effect, &COPY.to_le_bytes())])
}

/// Reports clipboard changes made by other programs. Dropping it stops it.
pub struct Watcher {
    thread_id: u32,
    thread: Option<JoinHandle<()>>,
}

impl Watcher {
    /// Starts watching. `on_change` runs on the watcher's own thread; what is
    /// already on the clipboard is not reported.
    pub fn start(mut on_change: impl FnMut(Content) + Send + 'static) -> Result<Self> {
        let (ready, started) = mpsc::channel();
        let thread = std::thread::spawn(move || {
            crate::com_init();
            let setup = Window::new().and_then(|w| {
                unsafe { AddClipboardFormatListener(w.0)? };
                Ok(w)
            });
            let window = match setup {
                Ok(w) => w,
                Err(e) => {
                    let _ = ready.send(Err(e));
                    return;
                }
            };
            let _ = ready.send(Ok(unsafe { GetCurrentThreadId() }));
            let mut seen = unsafe { GetClipboardSequenceNumber() };
            let mut msg = MSG::default();
            while unsafe { GetMessageW(&mut msg, None, 0, 0) }.0 > 0 {
                if msg.message != WM_CLIPBOARDUPDATE {
                    unsafe { DispatchMessageW(&msg) };
                    continue;
                }
                let now = unsafe { GetClipboardSequenceNumber() };
                if now == seen {
                    continue;
                }
                seen = now;
                // The clipboard is closed again before the callback runs.
                let content = Open::new(Some(window.0)).ok().and_then(|c| {
                    let ours = c
                        .bytes(own_format())
                        .is_some_and(|b| b.get(..4) == Some(&std::process::id().to_le_bytes()[..]));
                    if ours || c.private() {
                        None
                    } else {
                        c.content()
                    }
                });
                if let Some(content) = content {
                    on_change(content);
                }
            }
            let _ = unsafe { RemoveClipboardFormatListener(window.0) };
        });
        let thread_id = started
            .recv()
            .map_err(|_| Error::Invalid("watcher died".into()))??;
        Ok(Watcher {
            thread_id,
            thread: Some(thread),
        })
    }
}

impl Drop for Watcher {
    fn drop(&mut self) {
        let _ = unsafe { PostThreadMessageW(self.thread_id, WM_QUIT, WPARAM(0), LPARAM(0)) };
        if let Some(t) = self.thread.take() {
            // Dropped from inside the callback: it cannot join itself.
            if t.thread().id() != std::thread::current().id() {
                let _ = t.join();
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn privacy_rule() {
        assert!(!is_private(false, None, None));
        assert!(!is_private(false, Some(Some(1)), Some(Some(1))));
        assert!(is_private(true, None, None));
        assert!(is_private(false, Some(Some(0)), None));
        assert!(is_private(false, None, Some(Some(0))));
        assert!(is_private(false, Some(None), None));
    }

    #[test]
    fn text_gets_crlf_and_a_terminator() {
        assert_eq!(text_bytes("a\n"), [b'a', 0, 13, 0, 10, 0, 0, 0]);
    }

    #[test]
    fn copied_files_are_laid_out_as_windows_wants_them() {
        let b = drop_bytes(&[PathBuf::from("a"), PathBuf::from("b")]);
        assert_eq!(b[..4], [20, 0, 0, 0]);
        assert_eq!(b[16..20], [1, 0, 0, 0]);
        assert_eq!(b[20..], [b'a', 0, 0, 0, b'b', 0, 0, 0, 0, 0]);
    }

    // Reads only; the contents are never printed.
    #[test]
    fn real_read() {
        read_text().unwrap();
        read_files().unwrap();
        read_image_png().unwrap();
    }

    #[test]
    fn watcher_starts_and_stops() {
        drop(Watcher::start(|_| {}).unwrap());
    }

    #[test]
    #[ignore = "replaces the real clipboard"]
    fn real_write_is_not_reported_back() {
        let (tx, rx) = mpsc::channel();
        let _w = Watcher::start(move |c| tx.send(c).unwrap()).unwrap();
        write_text("Joy Portal test").unwrap();
        assert_eq!(read_text().unwrap().as_deref(), Some("Joy Portal test"));
        let px = image::bgra_to_dib(1, 1, &[1, 2, 3, 255]);
        write_image(&image::dib_to_bmp(&px).unwrap()).unwrap();
        assert!(read_image_png().unwrap().is_some());
        assert!(rx.recv_timeout(std::time::Duration::from_secs(1)).is_err());
    }

    #[test]
    #[ignore = "needs a person to copy something within 20 seconds"]
    fn real_watch() {
        let (tx, rx) = mpsc::channel();
        let _w = Watcher::start(move |c| tx.send(c).unwrap()).unwrap();
        rx.recv_timeout(std::time::Duration::from_secs(20)).unwrap();
    }
}
