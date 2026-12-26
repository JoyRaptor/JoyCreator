//! FOR TESTS ONLY. A network that exists inside one program, and a pretend device that speaks the contract.
//!
//! The network encrypts nothing and proves keys by looking them up in a list. It is kept out of real use three ways:
//! a release build of this crate does not compile; it has no address, port, file or socket, so two programs cannot
//! meet over it; and it is only ever a dev-dependency (`tests/kept_out.rs` checks that).

#[cfg(not(debug_assertions))]
compile_error!(
    "joyportal-pretend has no encryption and is for tests only. It must never be in a release build."
);

pub mod device;
pub mod memory;
pub mod mischief;

pub use device::{Pretend, settle};
pub use memory::{Air, Node};
pub use mischief::{Mischief, Raw};
