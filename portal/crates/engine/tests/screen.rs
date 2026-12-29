//! Watching a screen between two real engines, with made-up screens: nothing of this computer is captured, covered,
//! locked or pointed at.

mod common;

use std::sync::{Arc, Mutex, atomic::Ordering};

use common::*;
use joyportal_engine::{VideoFormat, VideoPicture, VideoSink};
use serde_json::{Value, json};

#[derive(Default)]
struct Sink {
    formats: Mutex<Vec<(u32, u32, Vec<u8>)>>,
    pictures: Mutex<Vec<(u32, u64, bool, Vec<u8>)>>,
    ended: Mutex<Vec<String>>,
}

impl VideoSink for Sink {
    fn started(&self, _: &str, f: &VideoFormat<'_>) {
        let format = (f.width, f.height, f.config.to_vec());
        self.formats.lock().unwrap().push(format);
    }
    fn picture(&self, _: &str, p: &VideoPicture<'_>) {
        let picture = (p.seq, p.time_us, p.key, p.data.to_vec());
        self.pictures.lock().unwrap().push(picture);
    }
    fn ended(&self, watch: &str) {
        self.ended.lock().unwrap().push(watch.to_owned());
    }
}

struct Set {
    computer: Device,
    phone: Device,
    screens: Arc<FakeScreens>,
}

fn set() -> Set {
    let (computer, phone) = (Device::new("Desk"), Device::new("Phone"));
    let screens = Arc::new(FakeScreens::default());
    screens.picture_len.store(100_000, Ordering::SeqCst);
    *computer.shell.screens.lock().unwrap() = Some(screens.clone());
    Set {
        computer,
        phone,
        screens,
    }
}

fn state(n: &Node, watch: &Value, state: &str) -> Value {
    n.event("watch", |d| &d["watch"] == watch && d["state"] == state)
}

#[test]
fn a_screen_is_watched_pointed_at_hidden_and_locked_after() {
    let s = set();
    let (desk, phone) = (s.computer.start(), s.phone.start());
    pair(&desk, &phone);
    let to = phone.other();
    phone.refused("watch", json!({"to": to}));
    mine(&desk, &phone);
    let sink = Arc::new(Sink::default());
    phone.engine.set_video_sink(Some(sink.clone()));

    phone.ok("screens", json!({"to": to}));
    let list = phone.event("screens", |_| true);
    assert_eq!(list["screens"][1]["x"], -1920);

    let args = json!({"to": to, "screen": 0, "width": 1440, "fps": 60, "lock": true});
    let watch = phone.ok("watch", args)["watch"].clone();
    let started = state(&phone, &watch, "started");
    assert_eq!((&started["width"], &started["height"]), (&json!(1440), &json!(900)));
    until("twenty pictures", || {
        (sink.pictures.lock().unwrap().len() >= 20).then_some(())
    });
    {
        let pictures = sink.pictures.lock().unwrap();
        assert!(pictures[0].2, "the first may start a decoder");
        for (i, (seq, time, _, data)) in pictures.iter().enumerate() {
            assert_eq!(*seq as usize, i + 1, "none missing, none twice");
            assert_eq!(*data, made_up(*time as usize / 1000, 100_000));
        }
        assert_eq!(sink.formats.lock().unwrap()[0].2, [0, 0, 0, 1, 0x67, 9]);
    }
    let cursor = phone.event("cursor", |_| true);
    assert_eq!((&cursor["x"], &cursor["y"]), (&json!(0.5), &json!(0.25)));
    assert_eq!(phone.event("cursor_shape", |_| true)["rgba"], "AQIDBA==");
    desk.event("watched", |d| d["on"] == true);

    // Tap where you see: the second screen lies left of the main one.
    for (screen, x, y) in [(0, 0.5, 0.5), (1, 0.25, 1.0), (1, 0.0, 0.0)] {
        phone.ok("input", json!({"to": to, "ev": [{"t": "to", "screen": screen, "x": x, "y": y}]}));
    }
    until("the pointer", || {
        let at = s.computer.shell.pointed.lock().unwrap().clone();
        (at.last() == Some(&(-1920, 0))).then_some(at)
    });
    let at = s.computer.shell.pointed.lock().unwrap().clone();
    assert!(at.contains(&(-1440, 1079)), "{at:?}");

    let before = s.screens.keys.load(Ordering::SeqCst);
    phone.ok("watch_key", json!({"watch": watch}));
    until("a key picture", || {
        (s.screens.keys.load(Ordering::SeqCst) > before).then_some(())
    });
    phone.ok("watch_wishes", json!({"watch": watch, "hide": true, "lock": true}));
    desk.event("watched", |d| d["hidden"] == true);
    assert!(s.screens.hidden.load(Ordering::SeqCst));

    phone.ok("watch_stop", json!({"watch": watch}));
    state(&phone, &watch, "ended");
    until("the lock", || {
        (s.screens.locked.load(Ordering::SeqCst) == 1).then_some(())
    });
    assert!(!s.screens.hidden.load(Ordering::SeqCst), "uncovered first");
    assert_eq!(s.screens.closed.load(Ordering::SeqCst), 1);
    assert_eq!(sink.ended.lock().unwrap().len(), 1);
}

#[test]
fn the_way_out_there_ends_the_watch_without_locking() {
    let s = set();
    let (desk, phone) = (s.computer.start(), s.phone.start());
    pair(&desk, &phone);
    mine(&desk, &phone);
    let to = phone.other();
    let args = json!({"to": to, "screen": 1, "width": 640, "hide": true, "lock": true});
    let watch = phone.ok("watch", args)["watch"].clone();
    state(&phone, &watch, "started");
    until("the cover", || {
        s.screens.hidden.load(Ordering::SeqCst).then_some(())
    });
    s.screens.take_back.store(true, Ordering::SeqCst);
    assert_eq!(state(&phone, &watch, "ended")["why"], "stopped there");
    desk.event("watched", |d| d["on"] == false);
    assert_eq!(s.screens.locked.load(Ordering::SeqCst), 0);
    assert!(!s.screens.hidden.load(Ordering::SeqCst));
}

#[test]
fn a_right_taken_back_or_a_lost_watcher_ends_it() {
    let s = set();
    let (desk, phone) = (s.computer.start(), s.phone.start());
    pair(&desk, &phone);
    mine(&desk, &phone);
    let to = phone.other();
    let watch = phone.ok("watch", json!({"to": to, "width": 640}))["watch"].clone();
    state(&phone, &watch, "started");
    desk.ok("set_mine", json!({"id": desk.other(), "mine": false}));
    assert_eq!(state(&phone, &watch, "ended")["why"], "not allowed");
    desk.event("watched", |d| d["on"] == false);

    desk.ok("set_mine", json!({"id": desk.other(), "mine": true}));
    let again = until("the right", || {
        let reply = phone.ask("watch", json!({"to": to, "width": 640, "lock": true}));
        (reply["ok"] == true).then(|| reply["data"]["watch"].clone())
    });
    // Lost before it began, there is nothing to lock.
    state(&phone, &again, "started");
    until("pictures", || (s.screens.closed.load(Ordering::SeqCst) == 1).then_some(()));
    phone.engine.stop();
    until("the lock", || {
        (s.screens.locked.load(Ordering::SeqCst) == 1).then_some(())
    });
}

#[test]
fn a_computer_that_cannot_show_its_screen_says_so() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let watch = nb.ok("watch", json!({"to": nb.other()}))["watch"].clone();
    let end = state(&nb, &watch, "ended");
    assert_eq!(end["why"], "that computer cannot show its screen");
}

#[test]
fn a_file_dropped_on_the_far_screen_lands_in_the_folder_there_and_over_nothing() {
    let s = set();
    let target = s.computer.dir.path().join("Target");
    std::fs::create_dir_all(&target).unwrap();
    std::fs::write(target.join("note.txt"), b"already here").unwrap();
    *s.computer.shell.folder.lock().unwrap() = Some(target.clone());
    let mine_file = s.phone.dir.path().join("note.txt");
    std::fs::write(&mine_file, b"dragged").unwrap();
    let (desk, phone) = (s.computer.start(), s.phone.start());
    pair(&desk, &phone);
    mine(&desk, &phone);
    let to = phone.other();
    let drop = |x: f64| {
        let args = json!({"to": to, "screen": 0, "x": x, "y": 0.5, "paths": [mine_file]});
        let id = phone.ok("drop", args)["drop"].clone();
        phone.event("drop", |d| d["drop"] == id)
    };
    // Not certain there: nothing is sent.
    assert_eq!(drop(0.1)["sure"], false);
    let sure = drop(0.9);
    assert_eq!((&sure["sure"], &sure["name"]), (&json!(true), &json!("Target")));
    desk.event("dropped", |d| d["ok"] == true);
    assert_eq!(std::fs::read(target.join("note.txt")).unwrap(), b"already here");
    assert_eq!(std::fs::read(target.join("note (2).txt")).unwrap(), b"dragged");
    assert!(!s.computer.inbox().join("note.txt").exists());
}

#[test]
fn the_watched_computer_ends_one_watch_and_stays_paired() {
    let s = set();
    let (desk, phone) = (s.computer.start(), s.phone.start());
    pair(&desk, &phone);
    mine(&desk, &phone);
    let to = phone.other();
    let args = json!({"to": to, "width": 640, "hide": true, "lock": true});
    let watch = phone.ok("watch", args)["watch"].clone();
    state(&phone, &watch, "started");
    desk.ok("watch_end", json!({"from": desk.other()}));
    assert_eq!(state(&phone, &watch, "ended")["why"], "stopped there");
    desk.event("watched", |d| d["on"] == false);
    assert_eq!(s.screens.locked.load(Ordering::SeqCst), 0, "they are sitting there");
    assert!(!s.screens.hidden.load(Ordering::SeqCst));
    // Still theirs: it may watch again at once.
    let again = phone.ok("watch", json!({"to": to, "width": 640}))["watch"].clone();
    state(&phone, &again, "started");
}

#[test]
fn a_wallpaper_goes_only_to_an_own_device_and_again_when_it_changes() {
    let s = set();
    let (desk, phone) = (s.computer.start(), s.phone.start());
    pair(&desk, &phone);
    let to = phone.other();
    desk.engine.set_wallpaper(vec![1, 2, 3, 4]);
    // Paired but not its own: nothing is said.
    assert_eq!(phone.ok("wallpaper", json!({"to": to}))["jpeg"], Value::Null);
    mine(&desk, &phone);
    until("the picture", || {
        let now = phone.ask("wallpaper", json!({"to": to}));
        (now["data"]["jpeg"] == "AQIDBA==").then_some(())
    });
    desk.engine.set_wallpaper(vec![5, 6, 7]);
    phone.event("wallpaper", |d| d["jpeg"] == "BQYH");
    assert_eq!(desk.ok("wallpaper", json!({}))["jpeg"], "BQYH");
}

#[test]
fn a_message_reaches_only_an_own_computer_and_its_answer_comes_back() {
    let s = set();
    let (desk, phone) = (s.computer.start(), s.phone.start());
    pair(&desk, &phone);
    let to = desk.other();
    let notice = |text: &str| {
        let args = json!({"id": 7, "app": "Messages", "who": "Sam", "text": text, "reply": true});
        phone.ok("text_notice", args);
    };
    // Paired but not its own: asking is refused, and nothing is said.
    desk.ok("texts", json!({"to": to}));
    notice("secret");
    mine(&desk, &phone);
    until("the message", || {
        desk.ok("texts", json!({"to": to}));
        notice("lunch?");
        let seen = desk.events.lock().unwrap().iter().any(|e| e["name"] == "text");
        seen.then_some(())
    });
    let got = desk.event("text", |_| true);
    assert_eq!((&got["who"], &got["text"]), (&json!("Sam"), &json!("lunch?")));
    desk.ok("text_reply", json!({"to": to, "id": 7, "text": "yes"}));
    let asked = phone.event("app_text_reply", |_| true);
    assert_eq!((&asked["id"], &asked["text"]), (&json!(7), &json!("yes")));
    phone.ok("text_replied", json!({"req": asked["req"], "ok": true}));
    assert_eq!(desk.event("text_replied", |_| true)["ok"], true);
}
