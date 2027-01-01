//! The door between the Android app and the engine: `cc.joycreator.portal.PortalNative`.
//! No panic crosses it, and it may be called from any thread.

pub mod engine;
pub mod files;
pub mod show;

mod door;
