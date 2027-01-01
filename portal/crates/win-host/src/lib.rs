//! Windows abilities for Joy Portal: input, volume, media, clipboard, the
//! program in front, and read-only browsing of allowed folders.
//!
//! All coordinates, sizes and times are plain Rust types. Nothing here draws.
//! COM is started (multi-threaded) on whichever thread calls in.
#![cfg(windows)]

pub mod audio;
pub mod browse;
pub mod clipboard;
pub mod drives;
pub mod dropzone;
pub mod field;
pub mod files;
pub mod focus;
pub mod gamepad;
pub mod grab;
mod image;
pub mod installed;
pub mod input;
pub mod kodi;
pub mod loopback;
pub mod media;
pub mod programs;
pub mod taskbar;
pub mod wallpaper;
pub mod websearch;
pub mod zbrush;

/// What can go wrong.
#[derive(Debug)]
pub enum Error {
    /// Windows said no.
    Windows(windows::core::Error),
    /// A file system call failed.
    Io(std::io::Error),
    /// The path is outside the allowed folders.
    Refused,
    /// The request itself makes no sense (unknown key name, bad image).
    Invalid(String),
}

/// Result of every call in this crate.
pub type Result<T> = std::result::Result<T, Error>;

impl std::fmt::Display for Error {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            Error::Windows(e) => write!(f, "Windows: {}", e.message()),
            Error::Io(e) => write!(f, "file: {e}"),
            Error::Refused => f.write_str("that folder is not shared"),
            Error::Invalid(s) => f.write_str(s),
        }
    }
}

impl std::error::Error for Error {}

impl From<windows::core::Error> for Error {
    fn from(e: windows::core::Error) -> Self {
        Error::Windows(e)
    }
}

impl From<std::io::Error> for Error {
    fn from(e: std::io::Error) -> Self {
        Error::Io(e)
    }
}

/// Starts COM on this thread. Safe to call repeatedly; a thread already in
/// the other COM mode is left as it is.
fn com_init() {
    use windows::Win32::System::Com::{CoInitializeEx, COINIT_MULTITHREADED};
    thread_local! {
        static STARTED: () = {
            // Never uninitialised: the apartment lives as long as the thread.
            let _ = unsafe { CoInitializeEx(None, COINIT_MULTITHREADED) };
        };
    }
    STARTED.with(|_| ());
}
