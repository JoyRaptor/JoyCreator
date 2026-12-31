//! The one engine of this process. Nothing here knows about Java, so it is tested on a PC.

use std::{
    path::{Path, PathBuf},
    sync::{Arc, Mutex, MutexGuard, PoisonError},
    thread,
    time::{Duration, Instant},
};

use joyportal_engine::{Config, Engine, EventFn, Host, Input, Kind, Machine, Power, Relay, Vault, VideoSink};
use joyportal_screen::ScreenSource;
use serde_json::json;

use crate::show::{self, Screens, Shelf, hand};

/// What [`Slot::start`] answers when the key that guards the paired devices is gone.
pub const LOST: &str = "LOST";

/// How the engine's own words for a lost key begin.
const LOST_WORDS: &str = "This device's key is lost";

/// The largest picture of this phone that is passed on.
pub const WALL_MAX: usize = 64 * 1024;

/// The pictures of this phone's own screen, on their way to who watches it.
pub static SHELF: Shelf = Shelf::new();

/// What the phone's engine can do here: put text on the clipboard (it goes to the app as an event that the app keeps to
/// itself, never shown to the page, never logged), and, where Java offers it, show its screen and be touched.
/// The last is the folder for shared folders that it takes by itself.
struct Phone(EventFn, Option<Arc<dyn show::Phone>>, Option<Machine>, Option<PathBuf>);

/// `Joy Portal` where he sees his own files, in the same user's part as the folder the app was given for received ones.
fn landing(receive: &Path) -> Option<PathBuf> {
    let rest = receive.strip_prefix("/storage/emulated").ok()?;
    let user = rest.components().next()?.as_os_str().to_str()?;
    user.parse::<u32>().ok()?;
    Some(Path::new("/storage/emulated").join(user).join("Joy Portal"))
}

impl Host for Phone {
    fn machine(&self) -> Option<Machine> {
        self.2.clone()
    }

    fn landing(&self) -> Option<PathBuf> {
        self.3.clone()
    }

    fn set_clipboard(&self, text: &str) -> Result<(), String> {
        (self.0)(json!({"name": "app_clipboard", "data": {"text": text}}).to_string());
        Ok(())
    }

    fn screens(&self) -> Option<Arc<dyn ScreenSource>> {
        let phone = self.1.clone()?;
        Some(Arc::new(Screens { phone, shelf: &SHELF }))
    }

    fn input(&self, event: &Input) -> Result<(), String> {
        show::told(self.1.is_some())?;
        self.1.as_deref().map_or(Ok(()), |p| show::touch(p, event))
    }

    fn pointer_to(&self, x: i32, y: i32) -> Result<(), String> {
        show::told(self.1.as_deref().is_some_and(|p| p.hand(hand::TO, x, y, "")))
    }

    fn release_all(&self) -> Result<(), String> {
        show::told(self.1.as_deref().is_some_and(|p| p.hand(hand::LET_GO, 0, 0, "")))
    }
}

/// Where the running engine is kept, who gets the pictures of a watched screen, who shows this phone's own, and which
/// app on which phone this is.
pub struct Slot(
    Mutex<Option<Arc<Engine>>>,
    Mutex<Option<Arc<dyn VideoSink>>>,
    Mutex<Option<Arc<dyn show::Phone>>>,
    Mutex<Option<Machine>>,
);

impl Slot {
    /// Empty.
    pub const fn new() -> Slot {
        Slot(Mutex::new(None), Mutex::new(None), Mutex::new(None), Mutex::new(None))
    }

    /// Who shows this phone's screen, from the next start on.
    pub fn set_phone(&self, phone: Arc<dyn show::Phone>) {
        *self.2.lock().unwrap_or_else(PoisonError::into_inner) = Some(phone);
    }

    /// Which app on which phone this is, from the next start on.
    pub fn set_machine(&self, id: String, install: String) {
        *self.3.lock().unwrap_or_else(PoisonError::into_inner) = Some(Machine { id, install });
    }

    /// Give the pictures to `sink`, now and after every new start.
    pub fn set_video_sink(&self, sink: Arc<dyn VideoSink>) {
        *self.1.lock().unwrap_or_else(PoisonError::into_inner) = Some(sink.clone());
        if let Some(e) = self.lock().as_ref() {
            e.set_video_sink(Some(sink));
        }
    }

    fn lock(&self) -> MutexGuard<'_, Option<Arc<Engine>>> {
        self.0.lock().unwrap_or_else(PoisonError::into_inner)
    }

    /// Start, unless it runs. Empty on success, [`LOST`], or plain words.
    pub fn start(
        &self,
        data_dir: PathBuf,
        receive_dir: PathBuf,
        name: String,
        vault: Box<dyn Vault>,
        events: EventFn,
        folder_record: Option<PathBuf>,
    ) -> String {
        self.start_with(data_dir, receive_dir, name, vault, events, folder_record, false)
    }

    fn start_with(
        &self,
        data_dir: PathBuf,
        receive_dir: PathBuf,
        name: String,
        vault: Box<dyn Vault>,
        events: EventFn,
        folder_record: Option<PathBuf>,
        local: bool,
    ) -> String {
        let mut slot = self.lock();
        if slot.is_some() {
            return String::new();
        }
        let lands = landing(&receive_dir);
        let config = Config {
            data_dir,
            receive_dir,
            name,
            kind: Kind::Phone,
            vault,
            relay: if local { Relay::Off } else { Relay::Default },
            host: Some(Arc::new(Phone(
                events.clone(),
                self.2.lock().unwrap_or_else(PoisonError::into_inner).clone(),
                self.3.lock().unwrap_or_else(PoisonError::into_inner).clone(),
                lands,
            ))),
            folder_record,
        };
        let started = if local {
            Engine::start_local(config, events)
        } else {
            Engine::start(config, events)
        };
        match started {
            Ok(engine) => {
                engine.set_video_sink(self.1.lock().unwrap_or_else(PoisonError::into_inner).clone());
                *slot = Some(Arc::new(engine));
                String::new()
            }
            Err(e) if e.starts_with(LOST_WORDS) => LOST.to_owned(),
            Err(e) => e,
        }
    }

    /// One bridge command. The engine never waits for the network, so this is quick.
    pub fn command(&self, json: &str) -> String {
        let engine = self.lock().clone();
        match engine {
            Some(e) => e.command(json),
            None => r#"{"ok":false,"error":"Joy Portal is not running."}"#.to_owned(),
        }
    }

    /// This phone's own small picture: a JPEG, or empty to take it away. Anything else is refused
    /// (`false`), and so is one that comes while the engine is not running.
    pub fn wallpaper(&self, jpeg: Vec<u8>) -> bool {
        if jpeg.len() > WALL_MAX || !(jpeg.is_empty() || jpeg.starts_with(&[0xff, 0xd8, 0xff])) {
            return false;
        }
        let engine = self.lock().clone();
        engine.map(|e| e.set_wallpaper(jpeg)).is_some()
    }

    /// How the phone is powered. A charge outside 0 to 100 means it is not known.
    pub fn power(&self, plugged: bool, charge: i32) {
        let engine = self.lock().clone();
        if let Some(e) = engine {
            let charge = u8::try_from(charge).ok().filter(|c| *c <= 100);
            e.set_power(Power { plugged, charge });
        }
    }

    /// Stop and wait until the engine has let go of its files, so that it can start again.
    pub fn stop(&self) {
        // The slot stays locked: a start waits until the old engine is gone.
        let mut slot = self.lock();
        let Some(mut engine) = slot.take() else {
            return;
        };
        let until = Instant::now() + Duration::from_secs(5);
        loop {
            match Arc::try_unwrap(engine) {
                Ok(e) => return e.stop(),
                Err(held) if Instant::now() < until => engine = held,
                Err(_) => return,
            }
            thread::sleep(Duration::from_millis(5));
        }
    }
}

impl Default for Slot {
    fn default() -> Slot {
        Slot::new()
    }
}

#[cfg(test)]
mod tests {
    use std::{collections::HashMap, path::Path};

    use joyportal_engine::VaultError;
    use zeroize::Zeroizing;

    use super::*;

    type Entries = Arc<Mutex<HashMap<String, Vec<u8>>>>;

    /// In memory: for tests only.
    #[derive(Clone, Default)]
    struct Memory(Entries);

    impl Vault for Memory {
        fn read(&self, name: &str) -> Result<Option<Zeroizing<Vec<u8>>>, VaultError> {
            Ok(self.0.lock().unwrap().get(name).cloned().map(Zeroizing::new))
        }
        fn write(&self, name: &str, secret: &[u8]) -> Result<(), VaultError> {
            self.0.lock().unwrap().insert(name.into(), secret.into());
            Ok(())
        }
        fn delete(&self, name: &str) -> Result<(), VaultError> {
            self.0.lock().unwrap().remove(name);
            Ok(())
        }
    }

    fn start(slot: &Slot, dir: &Path, vault: &Memory) -> String {
        slot.start_with(
            dir.join("data"),
            dir.join("in"),
            "Test".into(),
            Box::new(vault.clone()),
            Arc::new(|_| {}),
            None,
            true,
        )
    }

    #[test]
    fn starts_answers_stops_and_starts_again() {
        let (slot, dir, vault) = (
            Slot::new(),
            tempfile::tempdir().unwrap(),
            Memory::default(),
        );
        assert!(slot.command(r#"{"cmd":"devices"}"#).contains("not running"));
        assert_eq!(start(&slot, dir.path(), &vault), "");
        assert_eq!(start(&slot, dir.path(), &vault), "");
        let here = thread::scope(|s| {
            s.spawn(|| slot.command(r#"{"cmd":"devices","args":{}}"#))
                .join()
                .unwrap()
        });
        assert_eq!(here, r#"{"data":[],"ok":true}"#);
        assert!(slot.command("not json").contains(r#""ok":false"#));
        slot.stop();
        slot.stop();
        assert_eq!(start(&slot, dir.path(), &vault), "");
        slot.stop();
    }

    #[test]
    fn only_a_small_jpeg_is_taken_as_the_picture() {
        let (slot, dir, vault) = (Slot::new(), tempfile::tempdir().unwrap(), Memory::default());
        let mut jpeg = vec![0xff, 0xd8, 0xff, 0xe0, 1, 2, 3];
        assert!(!slot.wallpaper(jpeg.clone()), "not running");
        assert_eq!(start(&slot, dir.path(), &vault), "");
        assert!(slot.wallpaper(jpeg.clone()));
        assert!(slot.wallpaper(Vec::new()), "empty takes it away");
        assert!(!slot.wallpaper(b"\x89PNG\r\n".to_vec()));
        jpeg.resize(WALL_MAX + 1, 0);
        assert!(!slot.wallpaper(jpeg));
        slot.stop();
    }

    #[test]
    fn the_clipboard_goes_to_the_app_as_an_event() {
        let seen = Arc::new(Mutex::new(Vec::new()));
        let keep = seen.clone();
        let phone = Phone(Arc::new(move |json| keep.lock().unwrap().push(json)), None, None, None);
        assert!(phone.screens().is_none() && phone.pointer_to(1, 1).is_err());
        assert_eq!(phone.set_clipboard("say \"hi\"\n"), Ok(()));
        let sent: serde_json::Value = serde_json::from_str(&seen.lock().unwrap()[0]).unwrap();
        assert_eq!(sent["name"], "app_clipboard");
        assert_eq!(sent["data"]["text"], "say \"hi\"\n");
    }

    #[test]
    fn a_lost_key_is_said_and_starting_over_works() {
        let (slot, dir, vault) = (
            Slot::new(),
            tempfile::tempdir().unwrap(),
            Memory::default(),
        );
        assert_eq!(start(&slot, dir.path(), &vault), "");
        // The list is written by the keeper's first look.
        thread::sleep(Duration::from_millis(500));
        slot.stop();
        vault.0.lock().unwrap().clear();
        assert_eq!(start(&slot, dir.path(), &vault), LOST);
        std::fs::remove_dir_all(dir.path().join("data")).unwrap();
        vault.0.lock().unwrap().clear();
        assert_eq!(start(&slot, dir.path(), &vault), "");
        slot.stop();
    }
}
