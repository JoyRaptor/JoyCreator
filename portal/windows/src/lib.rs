//! The parts of the Windows app that need no window: the engine bridge, this
//! computer's abilities and the embedded page.

pub mod engine;
#[cfg(windows)]
pub mod host;
pub mod page;
#[cfg(windows)]
pub mod real;
