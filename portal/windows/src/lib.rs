//! The parts of the Windows app that need no window: the engine bridge, this
//! computer's abilities and the embedded page.

pub mod engine;
#[cfg(windows)]
pub mod host;
#[cfg(windows)]
pub mod presence;
pub mod smooth;
pub mod strip;
pub mod page;
#[cfg(windows)]
pub mod real;
