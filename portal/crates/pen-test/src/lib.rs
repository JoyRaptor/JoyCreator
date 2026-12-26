//! The pen test (Part 2, item 1): contract pen messages into Windows Ink, a window that writes down what arrives,
//! and a pad to try by hand. A test, not the product.

pub mod picture;
pub mod play;
pub mod sender;
pub mod trip;

#[cfg(windows)]
pub mod paper;
#[cfg(windows)]
pub mod win;
