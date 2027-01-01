//! The one engine of this process. Nothing here knows about Java, so it is tested on a PC.

use std::{
    path::{Path, PathBuf},
    sync::{Arc, Mutex, MutexGuard, PoisonError},
    thread,
    time::{Duration, Instant},
};

use joyportal_engine::{
    Around, Config, Engine, EventFn, FileShell, Host, Input, Kind, Machine, Power, Relay, Vault, VideoSink,
};
use joyportal_screen::ScreenSource;
use serde_json::json;

use crate::files::{self, Files};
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
/// Then the folder for shared folders that it takes by itself, and who reaches its own files.
struct Phone(EventFn, Option<Arc<dyn show::Phone>>, Option<Machine>, Option<PathBuf>, Option<Arc<dyn Files>>);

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

    fn folders(&self) -> Vec<(String, PathBuf)> {
        self.4.as_ref().map(|f| f.volumes()).unwrap_or_default()
    }

    fn around(&self) -> Around {
        files::around(&self.folders())
    }

    // What arrived is moved on to Downloads at once.
    fn shows_received(&self) -> bool {
        false
    }

    fn file_shell(&self) -> Option<Arc<dyn FileShell>> {
        self.4.clone().map(|f| Arc::new(files::Shell::new(f)) as _)
    }

    fn thumbnail(&self, path: &Path, side: u16) -> Result<Vec<u8>, String> {
        self.4.as_ref().and_then(|f| f.picture(path, side)).ok_or_else(|| "There is no picture of that.".into())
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
    Mutex<Option<Arc<dyn Files>>>,
);

impl Slot {
    /// Empty.
    pub const fn new() -> Slot {
        Slot(Mutex::new(None), Mutex::new(None), Mutex::new(None), Mutex::new(None), Mutex::new(None))
    }

    /// Who shows this phone's screen, from the next start on.
    pub fn set_phone(&self, phone: Arc<dyn show::Phone>) {
        *self.2.lock().unwrap_or_else(PoisonError::into_inner) = Some(phone);
    }

    /// Who reaches this phone's own files, from the next start on.
    pub fn set_files(&self, files: Arc<dyn Files>) {
        *self.4.lock().unwrap_or_else(PoisonError::into_inner) = Some(files);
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
                self.4.lock().unwrap_or_else(PoisonError::into_inner).clone(),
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
    use std::{
        collections::HashMap,
        path::Path,
        sync::atomic::{AtomicBool, Ordering},
    };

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
        let phone = Phone(Arc::new(move |json| keep.lock().unwrap().push(json)), None, None, None, None);
        assert!(phone.screens().is_none() && phone.pointer_to(1, 1).is_err());
        assert_eq!(phone.set_clipboard("say \"hi\"\n"), Ok(()));
        let sent: serde_json::Value = serde_json::from_str(&seen.lock().unwrap()[0]).unwrap();
        assert_eq!(sent["name"], "app_clipboard");
        assert_eq!(sent["data"]["text"], "say \"hi\"\n");
    }

    /// A phone with one storage, which is a folder of the test's.
    struct Storage {
        top: PathBuf,
        allowed: AtomicBool,
        changed: Mutex<Vec<PathBuf>>,
        shared: Mutex<Vec<PathBuf>>,
    }

    impl Files for Storage {
        fn volumes(&self) -> Vec<(String, PathBuf)> {
            self.allowed.load(Ordering::SeqCst).then(|| ("Internal storage".into(), self.top.clone())).into_iter().collect()
        }
        fn picture(&self, _: &Path, _: u16) -> Option<Vec<u8>> {
            Some(vec![0xff, 0xd8, 0xff, 1])
        }
        fn open(&self, path: &Path) -> bool {
            path.extension().is_some_and(|e| e == "txt")
        }
        fn share(&self, paths: &[PathBuf]) -> Option<bool> {
            self.shared.lock().unwrap().extend_from_slice(paths);
            Some(true)
        }
        fn changed(&self, paths: &[PathBuf]) {
            self.changed.lock().unwrap().extend_from_slice(paths);
        }
    }

    #[test]
    fn the_phones_own_files_are_shown_changed_and_brought_back() {
        let (slot, dir, vault) = (Slot::new(), tempfile::tempdir().unwrap(), Memory::default());
        // Without the `\\?\` that Windows puts in front, as the explorer tells paths.
        let real = std::fs::canonicalize(dir.path()).unwrap();
        let top = PathBuf::from(real.to_str().unwrap().trim_start_matches(r"\\?\")).join("storage");
        for name in ["DCIM/Camera", "Download", "Android/data/other.app", "Android/media/other.app"] {
            std::fs::create_dir_all(top.join(name)).unwrap();
        }
        let (photo, note) = (top.join("DCIM/Camera/a.jpg"), top.join("Download/note.txt"));
        std::fs::write(&photo, "photo").unwrap();
        std::fs::write(&note, "note").unwrap();
        std::fs::write(top.join("Android/data/other.app/secret.txt"), "no").unwrap();
        let storage = Arc::new(Storage { top: top.clone(), allowed: AtomicBool::new(false), changed: Mutex::default(), shared: Mutex::default() });
        slot.set_files(storage.clone());
        assert_eq!(start(&slot, dir.path(), &vault), "");
        let ask = |cmd: &str, args: serde_json::Value| -> serde_json::Value {
            serde_json::from_str(&slot.command(&json!({"cmd": cmd, "args": args}).to_string())).unwrap()
        };
        let names = |list: &serde_json::Value| -> Vec<String> {
            list.as_array().unwrap().iter().map(|i| i["name"].as_str().unwrap().to_owned()).collect()
        };
        // Not allowed yet: nothing is shown, not even the folder where things arrive for a moment.
        let none = ask("files_home", json!({}))["data"].clone();
        assert!(names(&none["folders"]).is_empty() && names(&none["recent"]).is_empty(), "{none}");
        assert_eq!(ask("files_list", json!({"path": top}))["ok"], false);

        // Allowed, at once and without a new start. Other apps' folders stay shut.
        storage.allowed.store(true, Ordering::SeqCst);
        let home = ask("files_home", json!({}))["data"].clone();
        let mut recent = names(&home["recent"]);
        recent.sort();
        assert_eq!((names(&home["folders"]), recent), (vec!["Internal storage".into()], vec!["a.jpg".into(), "note.txt".into()]));
        let can: Vec<&str> = home["can"].as_array().unwrap().iter().filter_map(|c| c.as_str()).collect();
        assert_eq!(can, ["move", "copy", "rename", "new_folder", "undo", "fetch", "bin", "deleted", "open", "share"]);
        let android = top.join("Android");
        assert_eq!(names(&ask("files_list", json!({"path": android}))["data"]["folders"]), ["media"]);
        assert_eq!(ask("files_list", json!({"path": android.join("data")}))["ok"], false);

        // The folders of the phone stay; what is in them goes to the bin and comes back.
        for stays in [&top, &android, &top.join("DCIM"), &top.join("DCIM/Camera")] {
            assert_eq!(ask("files_bin", json!({"items": [stays]}))["ok"], false, "{stays:?}");
        }
        let gone = ask("files_bin", json!({"items": [photo]}))["data"].clone();
        assert_eq!((&gone["count"], photo.exists()), (&json!(1), false), "{gone}");
        assert_eq!(names(&ask("files_deleted", json!({}))["data"]["items"]), ["a.jpg"]);
        assert_eq!(ask("files_undo", json!({"undo": gone["undo"]}))["data"]["back"], 1);
        assert_eq!(std::fs::read_to_string(&photo).unwrap(), "photo");
        assert_eq!(*storage.changed.lock().unwrap(), [photo.clone(), photo.clone()], "the gallery heard of both");

        assert_eq!(ask("files_open", json!({"path": note}))["ok"], true);
        assert_eq!(ask("files_open", json!({"path": photo}))["error"], "No program is set up to open that");

        // Shared from where it lies; other apps' folders and the engine's own never.
        let secret = top.join("Android/data/other.app/secret.txt");
        for no in [&secret, &dir.path().join("data/local-port"), &android] {
            assert_eq!(ask("app_share_files", json!({"files": [note, no]}))["ok"], false, "{no:?}");
        }
        assert!(storage.shared.lock().unwrap().is_empty());
        assert_eq!(ask("app_share_files", json!({"files": [note, photo]}))["data"]["shared"], true);
        assert_eq!(*storage.shared.lock().unwrap(), [note.clone(), photo.clone()]);

        // For good, when he says so: only that one, and only out of the bin.
        ask("files_bin", json!({"items": [photo]}));
        let id = ask("files_deleted", json!({"sort": "size"}))["data"]["items"][0]["id"].clone();
        assert_eq!(ask("files_empty", json!({"items": [id]}))["data"]["gone"], 1);
        assert_eq!(ask("files_deleted", json!({}))["data"]["count"], 0);
        assert!(note.exists() && !photo.exists());

        // Taken back in Android's settings: nothing is shown any more.
        storage.allowed.store(false, Ordering::SeqCst);
        assert_eq!(ask("files_list", json!({"path": top}))["ok"], false);
        slot.stop();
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
