//! What the shell's own computer or phone can do. The engine never touches the system itself.
//!
//! Every method has a default that says "not on this device", so a shell writes only what it has.
//! Methods are called from engine threads; `input` and `release_all` must return quickly.

use std::{path::PathBuf, sync::Arc};

use joyportal_screen::ScreenSource;

/// What a device that lacks an ability answers.
pub const NOT_HERE: &str = "not on this device";

fn not_here<T>() -> Result<T, String> {
    Err(NOT_HERE.to_owned())
}

/// What a press at a place would take hold of, see [`Host::feel`].
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Grab {
    /// What.
    pub what: crate::Hold,
    /// Where a press really does it, in real pixels of the desktop.
    pub at: (i32, i32),
    /// Whether that window fills the screen.
    pub full: bool,
}

/// What has the keyboard here.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum FieldKind {
    /// Not a place to type.
    None,
    /// A place to type.
    Text,
    /// A place to type a secret.
    Password,
}

/// A pointer button.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Button {
    /// Left.
    Left,
    /// Right.
    Right,
    /// Middle.
    Middle,
    /// Back.
    Back,
    /// Forward.
    Forward,
}

/// One thing another device asks this computer to do.
#[derive(Clone, PartialEq, Eq)]
pub enum Input {
    /// Move the pointer by whole pixels.
    Move {
        /// To the right.
        dx: i32,
        /// Down.
        dy: i32,
    },
    /// Press or let go of a button.
    Button {
        /// Which.
        button: Button,
        /// Down or up.
        down: bool,
    },
    /// Turn the wheel; 120 is one notch.
    Scroll {
        /// Sideways, above 0 is right.
        dx: i32,
        /// Above 0 is away from the person.
        dy: i32,
    },
    /// Press or let go of a key, by USB usage number. See [`crate::key_name`].
    Key {
        /// USB HID usage page 7.
        usage: u16,
        /// Down or up.
        down: bool,
    },
    /// Type this text. Never log it.
    Text(String),
}

/// Volume and playing.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum MediaAction {
    /// Play or pause.
    Play,
    /// Next.
    Next,
    /// Previous.
    Previous,
    /// Stop.
    Stop,
    /// A step louder.
    Louder,
    /// A step quieter.
    Quieter,
    /// Sound off or on.
    Mute,
}

/// What is playing.
#[derive(Clone, Default, PartialEq, Eq)]
pub struct NowPlaying {
    /// Title, or empty.
    pub title: String,
    /// Artist, or empty.
    pub artist: String,
    /// Whether it plays.
    pub playing: bool,
    /// 0 to 100.
    pub volume: u8,
}

/// A program with a window open.
#[derive(Clone, Default, PartialEq, Eq)]
pub struct Program {
    /// Stable and nothing personal: the program file's name without its ending.
    pub id: String,
    /// As the program calls itself.
    pub name: String,
    /// Its version, or empty.
    pub version: String,
    /// A small PNG, or empty.
    pub icon: Vec<u8>,
    /// The one in front.
    pub front: bool,
    /// For a browser: the name of a known site it shows, or empty. Never a title or address.
    pub site: String,
}

/// A window that is open here, for the key bar. Its title and path are private: never logged.
#[derive(Clone, Default, PartialEq, Eq)]
pub struct OpenWindow {
    /// The system's own number for it. Never told to another device.
    pub id: u64,
    /// As [`Program::id`].
    pub app: String,
    /// As the program calls itself.
    pub name: String,
    /// The program's file. Never told to another device.
    pub path: String,
    /// The window's class.
    pub class: String,
    /// The window's title.
    pub title: String,
    /// When its program was started, in any unit that goes up.
    pub started: u64,
    /// A terminal in which Claude Code (`claude.exe`) runs, and nothing else.
    pub claude: bool,
}

/// What is open here.
#[derive(Clone, Default, PartialEq, Eq)]
pub struct OpenWindows {
    /// The one in front, which may be the desktop or the task bar. `None`: no program, such as the window switcher.
    pub front: Option<OpenWindow>,
    /// Those a person would see on the task bar, the topmost first.
    pub open: Vec<OpenWindow>,
}

/// A program that is installed here. Its file is never told to another device.
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct Installed {
    /// As the program calls itself.
    pub name: String,
    /// Its file.
    pub path: String,
    /// The name the system starts it by when it is an app of its store; else empty.
    pub store: String,
}

/// A file or folder in an allowed place.
#[derive(Clone, PartialEq, Eq)]
pub struct Item {
    /// Its name.
    pub name: String,
    /// Its place as the shell understands it: allowed folder's name, then names, joined with `/`.
    pub path: String,
    /// A folder.
    pub dir: bool,
    /// Bytes; 0 for a folder.
    pub size: u64,
    /// Last change, milliseconds since 1970.
    pub at_ms: u64,
}

/// The shell's abilities.
pub trait Host: Send + Sync {
    /// Which app on which machine this is: asked once, at the start. Own devices are told only a hash of it, each
    /// another one, so that they know this app again when it is installed anew. `None`: this device cannot say.
    fn machine(&self) -> Option<crate::Machine> {
        None
    }
    /// Whether this app's own window is in front. Controllers then only show what they press.
    fn own_in_front(&self) -> bool {
        false
    }
    /// The game controllers plugged in here, as they are now. `None`: this device reads none.
    fn controllers(&self) -> Option<Vec<crate::Controller>> {
        None
    }
    /// The speakers, to be muted while somebody listens. `None`: they cannot be.
    fn speaker(&self) -> Option<Box<dyn crate::Speaker>> {
        None
    }
    /// What this device plays, from now on.
    fn sound(&self) -> Result<Box<dyn crate::Sound>, String> {
        Err("This device cannot send its sound.".into())
    }

    /// Do one input event.
    fn input(&self, event: &Input) -> Result<(), String> {
        let _ = event;
        not_here()
    }
    /// Let go of every key and button that [`Host::input`] holds down.
    fn release_all(&self) -> Result<(), String> {
        not_here()
    }
    /// The screens, to be watched and pointed at. `None`: this device's screen cannot be seen.
    fn screens(&self) -> Option<Arc<dyn ScreenSource>> {
        None
    }
    /// Put the pointer at this place of the desktop, in real pixels (a screen left of the main one is below 0).
    /// Must return quickly, and keep its order with [`Host::input`].
    fn pointer_to(&self, x: i32, y: i32) -> Result<(), String> {
        let _ = (x, y);
        not_here()
    }
    /// Where the pointer is, in the same pixels. `None`: not known, and then no pointer may visit.
    fn pointer_at(&self) -> Option<(i32, i32)> {
        None
    }
    /// A pen for one other device to draw here with. `None`: this device cannot.
    fn pen(&self) -> Option<Box<dyn crate::PenOut>> {
        None
    }
    /// The folder a file dropped at this pixel of the desktop is meant for. `None`: not certain, and then nothing
    /// is put anywhere. May take a moment; never called on a conversation's thread.
    fn folder_at(&self, x: i32, y: i32) -> Option<PathBuf> {
        let _ = (x, y);
        None
    }
    /// What a press at this pixel of the desktop would take hold of, for a finger that reaches this many pixels to each
    /// side. Only looks. Within about a tenth of a second; never called on a conversation's thread. `None`: this device
    /// cannot say.
    fn feel(&self, at: (i32, i32), reach: (i32, i32)) -> Option<Grab> {
        let _ = (at, reach);
        None
    }
    /// One message to this computer's lock screen service and its answer (`portal/LOCKSCREEN.md`). `None`: no such
    /// service is here, which is so on every device but a Windows computer where the person had it put in. Then
    /// nothing of the lock screen from afar shows or runs. One connection is kept: hanging up ends a sitting.
    fn lock_service(&self, message: &[u8]) -> Option<Vec<u8>> {
        let _ = message;
        None
    }
    /// Whether this computer's screen is locked. `None`: this device cannot say. Quick; asked a few times a second
    /// while a device of the person's own is connected.
    fn screen_locked(&self) -> Option<bool> {
        None
    }
    /// What has the keyboard, and a number the shell raises at every move of the focus and every click or key the
    /// person at this computer makes (not the ones [`Host::input`] makes). Never what is in the field. Asked about ten
    /// times a second while a device watches: answer from what is at hand.
    fn field(&self) -> Result<(FieldKind, u64), String> {
        not_here()
    }
    /// Press a media key.
    fn media(&self, action: MediaAction) -> Result<(), String> {
        let _ = action;
        not_here()
    }
    /// The programs with a window open.
    fn programs(&self) -> Result<Vec<Program>, String> {
        not_here()
    }
    /// The windows open here. Asked four times a second while a key bar watches.
    fn windows(&self) -> Result<OpenWindows, String> {
        not_here()
    }
    /// A small PNG of the program in this file; empty when it has none.
    fn icon(&self, path: &str) -> Result<Vec<u8>, String> {
        let _ = path;
        not_here()
    }
    /// Bring this window ([`OpenWindow::id`]) to the front, out of minimized too. An error when it did not come.
    /// Must return quickly, and keep its order with [`Host::input`].
    fn bring_front(&self, window: u64) -> Result<(), String> {
        let _ = window;
        not_here()
    }
    /// The name the system starts this window's program by when it is an app of its store; empty for all others.
    fn store_id(&self, window: u64) -> Result<String, String> {
        let _ = window;
        not_here()
    }
    /// Which of these programs (named as [`Program::id`]) are installed, in the same order. May take seconds.
    fn installed(&self, apps: &[String]) -> Result<Vec<Option<Installed>>, String> {
        let _ = apps;
        not_here()
    }
    /// The brushes of the ZBrush that runs here, as `(id, name)`. An id says nothing of where things lie here.
    fn brushes(&self) -> Result<Vec<(String, String)>, String> {
        not_here()
    }
    /// The PNG in this brush; an error when it has none.
    fn brush_picture(&self, id: &str) -> Result<Vec<u8>, String> {
        let _ = id;
        not_here()
    }
    /// The brush in use. May take seconds.
    fn brush_now(&self) -> Result<Option<String>, String> {
        not_here()
    }
    /// Take this brush, and say which is in use then. May take seconds.
    fn brush_pick(&self, id: &str) -> Result<Option<String>, String> {
        let _ = id;
        not_here()
    }
    /// The Kodi of this computer, whether it is open or not; `None`: this device has none to ask. It is spoken to only on
    /// this computer itself.
    fn kodi(&self) -> Option<crate::Kodi> {
        None
    }
    /// Look for these words on a site, in the window that shows it (true) or in a new one (false). May take seconds.
    fn web_search(&self, site: &str, words: &str) -> Result<bool, String> {
        let _ = (site, words);
        not_here()
    }
    /// Start a program: by its store name when there is one, else by its file. May take long.
    fn start_program(&self, path: &str, store: &str) -> Result<(), String> {
        let _ = (path, store);
        not_here()
    }
    /// One tap of a key nothing listens to, so that a lone Alt or Win let go after it opens no menu. In order with
    /// [`Host::input`].
    fn mask_key(&self) -> Result<(), String> {
        not_here()
    }
    /// Type each character as the key press that makes it on the keyboard layout in use, on top of what is held.
    /// Never log it. In order with [`Host::input`].
    fn chars(&self, text: &str) -> Result<(), String> {
        let _ = text;
        not_here()
    }
    /// Lock this computer.
    fn lock_computer(&self) -> Result<(), String> {
        not_here()
    }
    /// What plays now.
    fn now_playing(&self) -> Result<NowPlaying, String> {
        not_here()
    }
    /// Where in the track, and how long it is, in milliseconds. Asked only while another device listens.
    fn media_position(&self) -> Option<(u32, u32)> {
        None
    }
    /// Set the volume, 0 to 100.
    fn volume(&self, level: u8) -> Result<(), String> {
        let _ = level;
        not_here()
    }
    /// Put text on the clipboard.
    fn set_clipboard(&self, text: &str) -> Result<(), String> {
        let _ = text;
        not_here()
    }
    /// Put a picture, given as PNG, on the clipboard. A shell that leaves this out (Android) gets the event
    /// `paste_picture {path}` instead.
    fn set_clipboard_picture(&self, png: &[u8]) -> Result<(), String> {
        let _ = png;
        not_here()
    }
    /// Put files on the clipboard. A device without such a clipboard does nothing: they lie in the receive folder.
    fn set_clipboard_files(&self, paths: &[std::path::PathBuf]) -> Result<(), String> {
        let _ = paths;
        Ok(())
    }
    /// List a folder. An empty path lists the allowed folders. Refuse everything outside them.
    fn browse(&self, path: &str) -> Result<Vec<Item>, String> {
        let _ = path;
        not_here()
    }
    /// Where folders go that this device takes by itself, each into its own folder there. It need not exist yet.
    /// `None`: nothing lands by itself here, he is asked for the place.
    fn landing(&self) -> Option<PathBuf> {
        None
    }
    /// The folders the owner chose on this device, by name and real path, for this device's own file pages.
    fn folders(&self) -> Vec<(String, PathBuf)> {
        Vec::new()
    }
    /// Whole drives beside those folders, the system's folders in them that stay shut, and folders that stay where
    /// they are. The ids of the drives are given by the engine. Asked often: it must answer at once.
    fn around(&self) -> crate::Around {
        crate::Around::default()
    }
    /// Whether the receive folder is one he looks into. On a phone it only holds what arrives for a moment.
    fn shows_received(&self) -> bool {
        true
    }
    /// The system's own bin and shortcuts. `None`: this device's own file pages only show, and change nothing.
    fn file_shell(&self) -> Option<Arc<dyn crate::FileShell>> {
        None
    }
    /// The newest files in the allowed folders, newest first.
    fn just_now(&self) -> Result<Vec<Item>, String> {
        not_here()
    }
    /// The real file behind a path from [`Host::browse`], to be read. Refuse everything outside the allowed folders.
    fn file(&self, path: &str) -> Result<PathBuf, String> {
        let _ = path;
        not_here()
    }
    /// A small JPEG of a file of the owner's own folders, by its full path, for what the engine cannot open itself.
    fn thumbnail(&self, path: &std::path::Path, side: u16) -> Result<Vec<u8>, String> {
        let _ = (path, side);
        not_here()
    }
    /// A small JPEG of a file, no larger than `side` pixels a side.
    fn preview(&self, path: &str, side: u16) -> Result<Vec<u8>, String> {
        let _ = (path, side);
        not_here()
    }
}
