//! What the engine offers to a screen, and what it tells one. The engine never draws.
//!
//! These are the shapes only. Each Part 1 piece makes its own ones work.

use crate::door::Rights;
use crate::messages::{Bye, Fail, PairEnd};
use crate::names::Name;
use crate::wire::{DeviceId, Id, Line, Private};
use std::path::PathBuf;

/// How a device is reached right now.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Route {
    /// Straight, device to device.
    Direct,
    /// Through a relay, which cannot read it.
    Relayed,
    /// Not known yet.
    Unknown,
}

/// A server on the internet that helps two devices to meet. None can read what they say.
#[derive(Clone, PartialEq, Eq)]
pub enum Server {
    /// Do not use any.
    Off,
    /// The free one of the iroh project. For development and hobby use; see `LICENCES.md`.
    Free,
    /// One of the owner's own, or a paid one.
    Own {
        /// Where it is, beginning with `https://`.
        address: Line<255>,
        /// The key it wants, if any. Never logged.
        key: Option<Private<1024>>,
    },
}

/// The servers used away from home.
#[derive(Clone, PartialEq, Eq)]
pub struct Far {
    /// Passes on encrypted bytes when no straight way is found.
    pub relay: Server,
    /// Says where a device can be reached now.
    pub look_up: Server,
}

/// What a screen can ask of the engine.
pub enum Ask {
    /// Let the next device that asks be heard, for two minutes.
    OpenPairing,
    /// Stop that.
    ShutPairing,
    /// Ask this device to pair.
    PairWith(DeviceId),
    /// The owner compared the numbers. The first is the `attempt` that came with the number; `Some` holds what that
    /// device may do here.
    PairAnswer([u8; 32], Option<Rights>),
    /// Whether a device that greets us but is not in our list is told so. On at first.
    AnswerUnknown(bool),
    /// Forget a device at once.
    Remove(DeviceId),
    /// How devices reach each other when they are not at home.
    Far(Far),
    /// Change what a device may do here.
    Allow(DeviceId, Rights),
    /// Send files or folders. They wait if the device is asleep.
    Send(DeviceId, Vec<PathBuf>),
    /// Stop a transfer, waiting or running.
    StopSending(Id),
    /// Where received files land.
    ReceiveFolder(PathBuf),
    /// Which folders may be browsed.
    BrowseFolders(Vec<PathBuf>),
    /// Any message to a device: input, browsing, clips, focus. It passes the door like all others.
    Tell(DeviceId, Box<crate::Message>),
    /// Edge hopping on or off.
    Hopping(bool),
}

/// Whether a device can be reached.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Presence {
    /// Connected and greeted.
    Here(Route),
    /// Being looked for.
    Looking,
    /// Said it was going to sleep, or stopped answering.
    Asleep,
    /// Reachable, but its version cannot talk to ours. `true` when ours is the older one.
    WrongVersion {
        /// Whether this device is the one to update.
        update_me: bool,
    },
    /// It said `NotPaired`: it does not have us in its list. Say so, and offer to pair again.
    NotPairedThere,
}

/// What the engine tells a screen.
pub enum News {
    /// An unpaired device is nearby. It has no name yet: names travel only encrypted.
    Nearby(DeviceId),
    /// Show this number and ask whether the other device shows the same.
    PairNumber {
        /// The device.
        device: DeviceId,
        /// What it calls itself.
        name: Line<64>,
        /// Six figures.
        number: String,
        /// Give this back in [Ask::PairAnswer].
        attempt: [u8; 32],
    },
    /// Paired.
    Paired(DeviceId),
    /// Not paired, and why.
    PairEnded(PairEnd),
    /// A device we saved a moment ago said No to the same numbers: the No crossed our Yes. It is still saved. Show it,
    /// and offer [Ask::Remove]. Never remove it unasked.
    PairTakenBack(DeviceId, PairEnd),
    /// A device came, went, or changed route.
    Presence(DeviceId, Presence),
    /// A device said goodbye.
    Going(DeviceId, Bye),
    /// What we may do on that device changed.
    WeMay(DeviceId, Rights),
    /// A transfer waits for a device that is asleep.
    Waiting(Id, DeviceId),
    /// A transfer moved on.
    Progress {
        /// The transfer.
        transfer: Id,
        /// Bytes safely there.
        done: u64,
        /// All bytes.
        of: u64,
    },
    /// Something arrived in the receive folder.
    Arrived(DeviceId, Name, PathBuf),
    /// All of a transfer is there.
    Sent(Id),
    /// A transfer or request ended without a result.
    Failed(Id, Fail),
    /// The omniclip changed.
    ClipsChanged,
    /// Another device's answer or news, already through the door.
    Heard(crate::Allowed),
}
