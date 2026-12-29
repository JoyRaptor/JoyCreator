//! This phone's screen for a device that watches it, and the hands that device has here. Java does the work (`PortalShow`);
//! nothing in this file knows about Java, so it is tested on a PC.

use std::{
    collections::VecDeque,
    sync::{
        Arc, Condvar, Mutex, MutexGuard, PoisonError,
        atomic::{AtomicU32, Ordering},
    },
    time::{Duration, Instant},
};

use joyportal_engine::{Button, Input};
use joyportal_screen::{Frame, LiveSource, ScreenInfo, ScreenSource, SourceStep};

/// Pictures that may be in the making at once: one being encoded, one waiting for the screen to change.
const OWED_MAX: u32 = 2;
/// So long after the last wish without a picture, one more is wished for.
const ASK_AGAIN: Duration = Duration::from_millis(500);
/// A phone that makes more than this without being asked is not listened to.
const WAITING_MAX: usize = 8;

/// What Java does for a watch. Every method but `begin` returns at once.
pub trait Phone: Send + Sync {
    /// The screen as it is held now: width and height in pixels, 0 when not known.
    fn size(&self) -> (u32, u32);
    /// Ask the owner, then capture for this watch. Waits for the answer. A newer watch takes over from an older one.
    fn begin(&self, watch: u32, max_width: u32, fps: u32, bitrate: u32) -> bool;
    /// One more picture may be made, as soon as the screen changes; `key`: now, and a decoder can start from it.
    fn want(&self, watch: u32, key: bool);
    /// Bits a second to aim at.
    fn bitrate(&self, watch: u32, bps: u32);
    /// Nobody looks through this watch any more.
    fn end(&self, watch: u32);
    /// One touch, key or text, of the kinds in [`hand`]. `false`: the owner has not allowed it, or nobody is watching.
    fn hand(&self, kind: i32, a: i32, b: i32, text: &str) -> bool;
}

/// The kinds of [`Phone::hand`].
pub mod hand {
    /// To this pixel.
    pub const TO: i32 = 0;
    /// By this many pixels.
    pub const MOVE: i32 = 1;
    /// Button 1 left, 2 right, 3 middle, 4 back, 5 forward; then 1 for down.
    pub const BUTTON: i32 = 2;
    /// The wheel: sideways, up.
    pub const SCROLL: i32 = 3;
    /// A key by its USB number; then 1 for down.
    pub const KEY: i32 = 4;
    /// Text.
    pub const TEXT: i32 = 5;
    /// Let go of everything.
    pub const LET_GO: i32 = 6;
}

/// Hands one input event on.
pub fn touch(phone: &dyn Phone, event: &Input) -> Result<(), String> {
    let (kind, a, b, text) = match event {
        Input::Move { dx, dy } => (hand::MOVE, *dx, *dy, ""),
        Input::Button { button, down } => {
            let n = match button {
                Button::Left => 1,
                Button::Right => 2,
                Button::Middle => 3,
                Button::Back => 4,
                Button::Forward => 5,
            };
            (hand::BUTTON, n, i32::from(*down), "")
        }
        Input::Scroll { dx, dy } => (hand::SCROLL, *dx, *dy, ""),
        Input::Key { usage, down } => (hand::KEY, i32::from(*usage), i32::from(*down), ""),
        Input::Text(text) => (hand::TEXT, 0, 0, text.as_str()),
    };
    told(phone.hand(kind, a, b, text))
}

/// The answer of [`Phone::hand`] as the engine wants it.
pub fn told(did: bool) -> Result<(), String> {
    did.then_some(()).ok_or_else(|| "The owner has not allowed that here.".to_owned())
}

/// One picture from Java.
pub struct Made {
    /// The watch it was made for.
    pub watch: u32,
    /// A decoder may start here; it then carries its parameter sets.
    pub key: bool,
    /// Microseconds on this phone's clock.
    pub time_us: u64,
    /// Its size.
    pub size: (u32, u32),
    /// The parameter sets.
    pub headers: Vec<u8>,
    /// One access unit, Annex B.
    pub data: Vec<u8>,
}

#[derive(Default)]
struct Belt {
    /// The watch whose pictures are taken; 0: none.
    watch: u32,
    /// It ended on the phone.
    over: bool,
    made: VecDeque<Made>,
}

/// Where Java puts pictures and the watch's thread takes them.
#[derive(Default)]
pub struct Shelf(Mutex<Belt>, Condvar);

impl Shelf {
    /// Empty.
    pub const fn new() -> Shelf {
        Shelf(
            Mutex::new(Belt { watch: 0, over: false, made: VecDeque::new() }),
            Condvar::new(),
        )
    }

    fn lock(&self) -> MutexGuard<'_, Belt> {
        self.0.lock().unwrap_or_else(PoisonError::into_inner)
    }

    /// A picture, from any thread. Those of an older watch are dropped.
    pub fn put(&self, made: Made) {
        let mut belt = self.lock();
        if belt.watch == made.watch && belt.made.len() < WAITING_MAX {
            belt.made.push_back(made);
            self.1.notify_all();
        }
    }

    /// The phone stopped showing: its owner did, or the system.
    pub fn stopped(&self, watch: u32) {
        let mut belt = self.lock();
        if belt.watch == watch {
            belt.over = true;
            self.1.notify_all();
        }
    }
}

/// The phone's screen, as the engine wants it.
pub struct Screens {
    /// Java.
    pub phone: Arc<dyn Phone>,
    /// Its pictures.
    pub shelf: &'static Shelf,
}

impl ScreenSource for Screens {
    fn screens(&self) -> Vec<ScreenInfo> {
        let (width, height) = self.phone.size();
        if width == 0 || height == 0 {
            return Vec::new();
        }
        vec![ScreenInfo { screen: 0, x: 0, y: 0, width, height }]
    }

    fn open(&self, screen: u8, max_width: u32, fps: u32, bitrate: u32) -> Result<Box<dyn LiveSource>, String> {
        static NEXT: AtomicU32 = AtomicU32::new(1);
        if screen != 0 {
            return Err("There is no such screen.".into());
        }
        let watch = NEXT.fetch_add(1, Ordering::Relaxed) & 0x3fff_ffff;
        {
            let mut belt = self.shelf.lock();
            *belt = Belt { watch, ..Belt::default() };
        }
        if !self.phone.begin(watch, max_width, fps, bitrate) {
            return Err(joyportal_screen::SAID_NO.into());
        }
        Ok(Box::new(Showing {
            phone: self.phone.clone(),
            shelf: self.shelf,
            watch,
            size: self.phone.size(),
            headers: Vec::new(),
            owed: 0,
            asked: Instant::now(),
            key: false,
            bps: bitrate,
            count: 0,
        }))
    }

    /// An app cannot lock a phone.
    fn lock(&self) {}
}

struct Showing {
    phone: Arc<dyn Phone>,
    shelf: &'static Shelf,
    watch: u32,
    size: (u32, u32),
    headers: Vec<u8>,
    owed: u32,
    asked: Instant,
    key: bool,
    bps: u32,
    count: u32,
}

impl LiveSource for Showing {
    fn size(&self) -> (u32, u32) {
        self.size
    }

    fn headers(&self) -> Vec<u8> {
        self.headers.clone()
    }

    fn step(&mut self, wait_ms: u32, picture: bool) -> Result<SourceStep, String> {
        let key = std::mem::take(&mut self.key);
        // An encoder may swallow a picture: after a while it is asked again. Java never owes more than two.
        if key || picture && (self.owed < OWED_MAX || self.asked.elapsed() > ASK_AGAIN) {
            self.asked = Instant::now();
            self.phone.want(self.watch, key);
            self.owed = (self.owed + 1).min(OWED_MAX);
        }
        let mut belt = self.shelf.lock();
        if belt.watch == self.watch && belt.made.is_empty() && !belt.over && wait_ms > 0 {
            belt = self
                .shelf
                .1
                .wait_timeout(belt, Duration::from_millis(u64::from(wait_ms)))
                .unwrap_or_else(PoisonError::into_inner)
                .0;
        }
        // One at a time: each may have a new size, and the engine asks for that after every step.
        let made = if belt.watch == self.watch { belt.made.pop_front() } else { None };
        drop(belt);
        let Some(made) = made else {
            return Ok(SourceStep::default());
        };
        self.owed = self.owed.saturating_sub(1);
        self.size = made.size;
        if !made.headers.is_empty() {
            self.headers = made.headers;
        }
        self.count = self.count.wrapping_add(1);
        let frame = Frame { id: self.count, key: made.key, capture_us: made.time_us, data: made.data };
        Ok(SourceStep { frames: vec![frame], pointer: None })
    }

    fn set_bitrate(&mut self, bps: u32) {
        // Told only when it matters: this is called some hundred times a second.
        if bps.abs_diff(self.bps) > self.bps / 10 {
            self.bps = bps;
            self.phone.bitrate(self.watch, bps);
        }
    }

    fn request_key(&mut self) {
        self.key = true;
    }

    fn hide(&mut self, on: bool) -> Result<(), String> {
        if on { Err("A phone cannot hide its screen.".into()) } else { Ok(()) }
    }

    fn taken_back(&self) -> bool {
        let belt = self.shelf.lock();
        belt.over || belt.watch != self.watch
    }
}

impl Drop for Showing {
    fn drop(&mut self) {
        self.phone.end(self.watch);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[derive(Default)]
    struct Pretend {
        no: bool,
        said: Mutex<Vec<String>>,
    }

    impl Pretend {
        fn say(&self, s: String) {
            self.said.lock().unwrap().push(s);
        }
        fn heard(&self) -> Vec<String> {
            std::mem::take(&mut *self.said.lock().unwrap())
        }
    }

    impl Phone for Pretend {
        fn size(&self) -> (u32, u32) {
            (1440, 2960)
        }
        fn begin(&self, _: u32, max_width: u32, fps: u32, _: u32) -> bool {
            self.say(format!("begin {max_width} {fps}"));
            !self.no
        }
        fn want(&self, _: u32, key: bool) {
            self.say(format!("want {key}"));
        }
        fn bitrate(&self, _: u32, bps: u32) {
            self.say(format!("bits {bps}"));
        }
        fn end(&self, _: u32) {
            self.say("end".into());
        }
        fn hand(&self, kind: i32, a: i32, b: i32, text: &str) -> bool {
            self.say(format!("hand {kind} {a} {b} {text}"));
            !self.no
        }
    }

    fn made(watch: u32, key: bool, size: (u32, u32)) -> Made {
        let headers = if key { vec![7, 8] } else { Vec::new() };
        Made { watch, key, time_us: 5, size, headers, data: vec![1, 2, 3] }
    }

    fn set(no: bool) -> (Arc<Pretend>, Screens) {
        let phone = Arc::new(Pretend { no, ..Pretend::default() });
        let shelf: &'static Shelf = Box::leak(Box::default());
        (phone.clone(), Screens { phone, shelf })
    }

    #[test]
    fn a_picture_is_wanted_made_and_taken() {
        let (phone, screens) = set(false);
        assert_eq!(screens.screens()[0].height, 2960);
        assert!(screens.open(1, 700, 60, 1000).is_err(), "a phone has one screen");
        let mut live = screens.open(0, 700, 60, 1000).unwrap();
        let watch = screens.shelf.lock().watch;
        live.request_key();
        assert!(live.step(1, true).unwrap().frames.is_empty());
        assert_eq!(phone.heard(), ["begin 700 60", "want true"]);
        assert!(live.step(0, false).unwrap().frames.is_empty());
        for _ in 0..4 {
            live.step(0, true).unwrap();
        }
        assert_eq!(phone.heard(), ["want false"], "no more than two are owed");
        screens.shelf.put(made(watch + 1, true, (1, 1)));
        assert!(live.step(0, true).unwrap().frames.is_empty(), "not of another watch");
        screens.shelf.put(made(watch, true, (700, 1438)));
        screens.shelf.put(made(watch, false, (1438, 700)));
        assert!(live.step(0, true).unwrap().frames[0].key);
        assert_eq!((live.size(), live.headers()), ((700, 1438), vec![7, 8]));
        assert_eq!(live.step(0, true).unwrap().frames.len(), 1);
        assert_eq!((live.size(), live.headers()), ((1438, 700), vec![7, 8]), "turned");
        phone.heard();
        live.set_bitrate(1050);
        live.set_bitrate(2000);
        assert_eq!(phone.heard(), ["bits 2000"]);
        drop(live);
        assert_eq!(phone.heard(), ["end"]);
    }

    #[test]
    fn the_owner_stops_it_or_says_no() {
        let (phone, screens) = set(false);
        let first = screens.open(0, 700, 60, 1000).unwrap();
        let watch = screens.shelf.lock().watch;
        assert!(!first.taken_back());
        screens.shelf.stopped(watch + 9);
        assert!(!first.taken_back());
        let second = screens.open(0, 700, 60, 1000).unwrap();
        assert!(first.taken_back(), "a newer one took over");
        // Tests beside this one take numbers too.
        let watch = screens.shelf.lock().watch;
        screens.shelf.stopped(watch);
        assert!(second.taken_back());
        assert_eq!(touch(phone.as_ref(), &Input::Text("ab".into())), Ok(()));
        assert!(phone.heard().contains(&"hand 5 0 0 ab".to_owned()));
        let (phone, screens) = set(true);
        assert!(screens.open(0, 700, 60, 1000).is_err());
        assert!(touch(phone.as_ref(), &Input::Button { button: Button::Left, down: true }).is_err());
    }
}
