//! Joy Portal's engine: one library for both apps. It draws nothing and never touches the system itself.

mod bar;
mod bell;
mod brushes;
mod websearch;
mod films;
mod kodi;
mod clips;
mod colors;
mod listen;
mod machine;
mod pads;
mod pictures;
mod pins;
mod profiles;
mod hub;
mod intro;
mod plays;
mod quiet;
mod sound;
mod power;
mod commands;
mod core;
mod hop;
mod host;
mod jobs;
mod joybot;
mod keys;
mod pair;
mod remote;
mod dropping;
mod explore;
mod filesfar;
mod sharing;
mod feel;
mod lockfar;
mod facts;
mod folder_map;
mod folder_move;
mod folder_record;
mod folders;
mod media;
mod pen;
mod pens;
mod texts;
mod think;
mod video;
mod walls;
mod watch;
mod whereabouts;

use std::path::PathBuf;
use std::sync::Arc;

pub use core::{LOST, start_over};
pub use explore::{disk_room, preview};
pub use joyportal_explore::{
    bin::{Deleted, OwnBin},
    hands::Shell as FileShell,
    places::{Around, Place},
};
pub use power::Power;
pub use joyportal_contract::messages::Hold;
pub use kodi::{Kodi, PORT as KODI_PORT};
pub use host::{Button, FieldKind, Grab, Host, Input, Item, MediaAction, NOT_HERE, NowPlaying, OpenWindow, OpenWindows, Program, Installed};
pub use joyportal_trust::{Vault, VaultError};
pub use joyportal_screen::{
    Frame, LiveSource, PointerImage, PointerLook, PointerNews, ScreenInfo, ScreenSource, SourceStep,
};
pub use joyportal_contract::pen::Point as PenPoint;
pub use keys::key_name;
pub use machine::Machine;
pub use pen::PenOut;
pub use hub::Controller;
pub use quiet::Speaker;
pub use sound::Sound;
pub use video::{VideoFormat, VideoPicture, VideoSink};

/// The screens of this Windows computer, for [`Host::screens`].
#[cfg(windows)]
pub fn windows_screens() -> Arc<dyn ScreenSource> {
    Arc::new(joyportal_screen::win::WindowsScreens)
}

/// A pen on this Windows computer, for [`Host::pen`]; one is asked for each device that draws.
#[cfg(windows)]
pub fn windows_pen() -> Option<Box<dyn PenOut>> {
    pen::windows::pen()
}

/// What this device is.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Kind {
    /// A phone or tablet.
    Phone,
    /// A computer.
    Computer,
}

/// Which relay helps when no straight way is found.
#[derive(Clone, PartialEq, Eq)]
pub enum Relay {
    /// The free relays of the iroh project.
    Default,
    /// The owner's own, an `https://` address.
    Custom(String),
    /// None.
    Off,
}

/// How to start.
pub struct Config {
    /// Where the engine keeps its things. One folder for one vault.
    pub data_dir: PathBuf,
    /// Where received files land, until the owner chooses another place.
    pub receive_dir: PathBuf,
    /// What the owner calls this device.
    pub name: String,
    /// What it is.
    pub kind: Kind,
    /// Where the device's key is kept.
    pub vault: Box<dyn Vault>,
    /// Which relay.
    pub relay: Relay,
    /// What this computer or phone can do.
    pub host: Option<Arc<dyn Host>>,
    /// Where to write down what the shared folders took away or renamed here, for another program that keeps copies of their files. Only on
    /// the phone, for Joy Creator (`tasks/specs/FOLDER_DELETE.md`).
    pub folder_record: Option<PathBuf>,
}

/// Receives each event as `{"name":…,"data":…}`.
pub type EventFn = Arc<dyn Fn(String) + Send + Sync>;

/// The running engine.
pub struct Engine {
    inner: Arc<core::Inner>,
}

impl Engine {
    /// Start. Events arrive on engine threads.
    pub fn start(config: Config, on_event: EventFn) -> Result<Engine, String> {
        core::start(config, on_event, false, None).map(|inner| Engine { inner })
    }

    /// For tests: this computer only, nothing announced on the network.
    #[doc(hidden)]
    pub fn start_local(config: Config, on_event: EventFn) -> Result<Engine, String> {
        core::start(config, on_event, true, None).map(|inner| Engine { inner })
    }

    /// For tests: the same, behaving as an older minor version of the contract.
    #[doc(hidden)]
    pub fn start_local_speaking(config: Config, on_event: EventFn, minor: u16) -> Result<Engine, String> {
        core::start(config, on_event, true, Some(minor)).map(|inner| Engine { inner })
    }

    /// For tests only: say a message as it is to a paired device, as a device that lies would. The doors on both
    /// sides still judge it.
    #[doc(hidden)]
    pub fn send_as_is(&self, to: [u8; 32], m: &joyportal_contract::Message) -> bool {
        let talk = self.inner.talk_for(joyportal_contract::DeviceId(to), m);
        talk.is_some_and(|t| t.send(m).is_ok())
    }

    /// For tests only: every connection breaks off, as when the Wi-Fi goes. New ones are made by themselves.
    #[doc(hidden)]
    pub fn cut_lines(&self) {
        let talks = self.inner.state().talks.clone();
        talks.iter().for_each(|t| t.link().close());
    }

    /// For tests only: one more connection with a device, as when both call at once. False when it did not answer.
    #[doc(hidden)]
    pub fn call_again(&self, to: [u8; 32]) -> bool {
        use joyportal_link::Network;
        let link = self.inner.net.connect(&joyportal_contract::DeviceId(to));
        link.is_ok_and(|l| self.inner.converse(l).is_some())
    }

    /// For tests only: as `send_as_is`, over the newest or the oldest connection. Nothing to say: that one breaks off.
    #[doc(hidden)]
    pub fn over_one(&self, to: [u8; 32], newest: bool, m: Option<&joyportal_contract::Message>) -> bool {
        let talks = self.inner.talks(joyportal_contract::DeviceId(to));
        let Some(talk) = (if newest { talks.last() } else { talks.first() }) else { return false };
        match m {
            Some(m) => talk.send(m).is_ok(),
            None => {
                talk.link().close();
                true
            }
        }
    }

    /// For tests only: how many connections there are with a device.
    #[doc(hidden)]
    pub fn lines(&self, to: [u8; 32]) -> usize {
        self.inner.talks(joyportal_contract::DeviceId(to)).len()
    }

    /// For tests only: a statement signed by this device, whatever it says.
    #[doc(hidden)]
    pub fn vouch_as_is(
        &self,
        who: [u8; 32],
        name: &str,
        at_ms: u64,
        through: &[[u8; 32]],
    ) -> Option<joyportal_contract::messages::Vouch> {
        let id = joyportal_contract::DeviceId;
        let through: Vec<_> = through.iter().map(|t| id(*t)).collect();
        intro::as_is(&self.inner, id(who), name, at_ms, &through)
    }

    /// The shell calls this when he chose or took away a shared folder: nothing kept of it stays.
    pub fn folders_changed(&self) {
        explore::changed(&self.inner);
    }

    /// Files dropped onto the window from outside: a ticket for the page, good for one `files_put` soon after.
    /// `None` while no file page was opened. A page can name nothing outside his folders without one.
    pub fn drop_ticket(&self, paths: Vec<std::path::PathBuf>) -> Option<String> {
        explore::ticket(&self.inner, paths)
    }

    /// One bridge command, `{"cmd":…,"args":{…}}`. Never waits for the network. Any thread.
    pub fn command(&self, json: &str) -> String {
        commands::command(&self.inner, json)
    }

    /// Who gets the pictures of screens we watch. They never go through JSON.
    pub fn set_video_sink(&self, sink: Option<Arc<dyn VideoSink>>) {
        *joyportal_link::lock(&self.inner.sink) = sink;
    }

    /// How this device is powered, now and at each change. Only own devices that ask are told.
    pub fn set_power(&self, power: Power) {
        power::set(&self.inner, power);
        self.inner.stir_if_resting();
    }

    /// This computer's wallpaper or home screen, small (a JPEG of at most 64 KiB); empty takes it away.
    /// Only own devices that ask are told, and again when it changes.
    pub fn set_wallpaper(&self, jpeg: Vec<u8>) {
        walls::set(&self.inner, jpeg);
        self.inner.stir_if_resting();
    }

    /// Say goodbye and stop.
    pub fn stop(self) {}
}

impl Drop for Engine {
    fn drop(&mut self) {
        self.inner.shut_down();
    }
}
