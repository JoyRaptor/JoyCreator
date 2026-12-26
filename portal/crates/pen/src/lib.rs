//! Joy Portal's pen on Windows.
//!
//! - Receiving: [`PenHost`] turns contract pen points into Windows Ink pen input: `begin`, `points`, `end`,
//!   `release_all`.
//! - Sending: [`Reader`] turns what a real pen does on one of our own windows into contract pen messages.
//! - [`sum`] and [`drive`] are the pure part: positions, ranges, order and when to lift. They never touch Windows.
//!
//! All unsafe code is in `win.rs`. See the README for what was tried and what was not.

pub mod drive;
pub mod host;
pub mod read;
pub mod sum;

#[cfg(windows)]
#[allow(unsafe_code)]
pub mod win;

pub use drive::{Driver, Glass};
pub use host::PenHost;
pub use read::{Raw, Reader, Sent, View};
pub use sum::{Frame, Phase, Screen};

/// Why the pen could not draw, or was lifted early. `Display` gives plain words for the owner.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum PenError {
    /// Windows will not make a pen (error number).
    NoPen(u32),
    /// Windows would not take a pen movement (error number).
    Refused(u32),
    /// There is no screen with this number.
    NoScreen(u8),
    /// Points were missing or time ran backwards.
    Hole,
    /// Nothing was heard for three seconds.
    Silent,
    /// The place may not be drawn on (only used with a guard, as in the probe).
    NotClear,
    /// Everything was let go.
    Released,
    /// Points came for a stream that was not begun, or has ended.
    NotBegun,
    /// The pen's own thread has stopped.
    Gone,
}

impl std::fmt::Display for PenError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            PenError::NoPen(e) => write!(
                f,
                "This computer will not make a pen (Windows error {e}). It needs Windows 10 version 1809 or newer."
            ),
            PenError::Refused(5) => write!(
                f,
                "Windows refused the pen (access denied). The computer may be locked, or the program under the pen \
                 may be running as administrator."
            ),
            PenError::Refused(e) => write!(f, "Windows refused the pen (error {e})."),
            PenError::NoScreen(n) => write!(f, "This computer has no screen number {n}."),
            PenError::Hole => f.write_str(
                "Some pen points went missing, so the line was ended. Lift and draw again.",
            ),
            PenError::Silent => {
                f.write_str("The pen was lifted: nothing came from the other device for 3 seconds.")
            }
            PenError::NotClear => {
                f.write_str("The pen was lifted: that place may not be drawn on now.")
            }
            PenError::Released => f.write_str("The pen was let go."),
            PenError::NotBegun => f.write_str("No pen line is open for these points."),
            PenError::Gone => f.write_str("The pen has stopped working. Restart Joy Portal."),
        }
    }
}

impl std::error::Error for PenError {}
