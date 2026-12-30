//! The iroh transport for Joy Portal and the disk side of sending files.
//!
//! [`IrohNetwork`] implements [`joyportal_link::Network`], so `Talk` runs over it unchanged.
//! [`Courier`] moves files with the contract's file messages: queue, `.part`, resume, safe names.
//! Pairing, rights and message meanings belong to the contract. See `README.md`.

mod courier;
#[cfg(feature = "lab")]
pub mod lab;
mod paths;
mod pace;
mod steady;
mod store;
mod transport;

pub use courier::{Courier, CourierStats, Direction, JobState, JobUpdate, Offer, Options};
pub use transport::{
    ADDRS_MAX, ALPN, FILES_ROOM, INPUT_ROOM, IrohNetwork, NetError, NetOptions, RelayChoice, Whereabouts,
};
