//! The key bar of a phone: the windows of the computer it controls, and what it asks there.

mod common;

use std::{sync::atomic::Ordering, thread, time::Duration};

use common::*;
use joyportal_engine::{Input, OpenWindow, OpenWindows};
use serde_json::{Value, json};

fn window(id: u64, app: &str, title: &str, started: u64) -> OpenWindow {
    OpenWindow {
        id,
        app: app.into(),
        name: app.to_uppercase(),
        path: format!("C:\\Programs\\{app}.exe"),
        class: "Window".into(),
        title: title.into(),
        started,
        claude: false,
    }
}

/// Paint in front, two notes and a window that will not come forward behind it.
fn some() -> OpenWindows {
    let open = vec![
        window(30, "photoshop", "secret plan", 300),
        window(10, "notes", "first", 100),
        window(20, "notes", "second", 200),
        window(666, "admin", "", 400),
    ];
    OpenWindows { front: Some(open[0].clone()), open }
}

struct Two {
    desk: Device,
    _phone: Device,
    na: Node,
    nb: Node,
    to: String,
}

fn two() -> Two {
    let (desk, phone) = (Device::new("Desk"), Device::new("Phone"));
    *desk.shell.open.lock().unwrap() = Some(some());
    let (na, nb) = (desk.start(), phone.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let to = nb.other();
    Two { desk, _phone: phone, na, nb, to }
}

impl Two {
    fn watch(&self, on: bool) {
        self.nb.ok("bar_watch", json!({"to": self.to, "on": on}));
    }
    fn bar(&self) -> Value {
        self.nb.event("bar", |_| true)
    }
    fn input(&self, ev: Value) {
        self.nb.ok("input", json!({"to": self.to, "ev": ev}));
    }
    /// Wait until the computer did all of this, in this order and nothing else.
    fn did(&self, want: &[&str]) {
        let did = || self.desk.shell.did.lock().unwrap().clone();
        until(&format!("{want:?}"), || (did().len() >= want.len()).then_some(()));
        assert_eq!(did(), want);
    }
    fn said(&self, act: &str) -> String {
        let v = self.nb.event("bar_said", |v| v["do"] == act);
        self.nb.events.lock().unwrap().retain(|e| e["name"] != "bar_said");
        v["error"].as_str().unwrap().to_owned()
    }
    fn count(&self, name: &str) -> usize {
        self.nb.events.lock().unwrap().iter().filter(|e| e["name"] == name).count()
    }
}

fn id_of(bar: &Value, app: &str) -> Value {
    let list = bar["windows"].as_array().unwrap();
    list.iter().find(|w| w["app"] == app).unwrap()["window"].clone()
}

fn settle() {
    thread::sleep(Duration::from_millis(700));
}

#[test]
fn it_hears_of_the_windows_while_it_watches_and_only_when_something_changed() {
    let t = two();
    settle();
    assert_eq!(t.desk.shell.looks.load(Ordering::SeqCst), 0, "nobody watches");
    t.watch(true);
    let bar = t.bar();
    assert_eq!(bar["to"], t.to);
    let apps: Vec<&str> = bar["windows"].as_array().unwrap().iter().map(|w| w["app"].as_str().unwrap()).collect();
    assert_eq!(apps, ["notes", "notes", "photoshop", "admin"], "by the start of their programs");
    assert_eq!(bar["front"]["app"], "photoshop");
    assert_eq!(bar["front"]["profile"], "photoshop");
    assert_eq!(bar["front"]["terminal_claude"], false);
    assert_eq!(bar["front"]["window"], id_of(&bar, "photoshop"));
    assert_eq!(bar["windows"][1]["title"], "second");
    let all = bar.to_string();
    assert!(!all.contains("secret plan") && !all.contains("Programs"), "no title without need, and no path");
    let icon = t.nb.event("bar_icon", |v| v["app"] == "photoshop");
    assert!(!icon["png"].as_str().unwrap().is_empty());
    settle();
    assert_eq!((t.count("bar"), t.count("bar_icon")), (1, 3), "said once, and one picture for each program");

    // Another window comes to the front: told, and nobody changes places.
    t.desk.shell.open.lock().unwrap().as_mut().unwrap().front = Some(window(10, "notes", "first", 100));
    t.desk.shell.open.lock().unwrap().as_mut().unwrap().open.reverse();
    let next = t.nb.event("bar", |v| v["front"]["app"] == "notes");
    assert_eq!(next["windows"], bar["windows"]);

    t.watch(false);
    settle();
    let looks = t.desk.shell.looks.load(Ordering::SeqCst);
    settle();
    assert_eq!(t.desk.shell.looks.load(Ordering::SeqCst), looks, "it stopped looking");
    // A page that opens anew hears everything again.
    t.nb.events.lock().unwrap().clear();
    t.watch(true);
    until("all pictures", || (t.count("bar_icon") == 3).then_some(()));
    t.watch(true);
    until("everything twice", || (t.count("bar") == 2 && t.count("bar_icon") == 6).then_some(()));
}

#[test]
fn a_screen_that_closes_does_not_end_it_for_another() {
    let t = two();
    t.watch(true);
    t.bar();
    t.nb.ok("bar_watch", json!({"to": t.to, "on": true, "by": "pads"}));
    until("told twice", || (t.count("bar") >= 2).then_some(()));
    let front = |id, app| t.desk.shell.open.lock().unwrap().as_mut().unwrap().front = Some(window(id, app, "", 100));
    t.watch(false);
    settle();
    t.nb.events.lock().unwrap().clear();
    front(10, "notes");
    t.nb.event("bar", |v| v["front"]["app"] == "notes");
    t.nb.ok("bar_watch", json!({"to": t.to, "on": false, "by": "pads"}));
    settle();
    t.nb.events.lock().unwrap().clear();
    front(666, "admin");
    settle();
    assert_eq!(t.count("bar"), 0);
}

#[test]
fn only_an_own_device_hears_and_it_ends_with_that() {
    let t = two();
    t.watch(true);
    t.bar();
    let phone = t.na.other();
    t.na.ok("set_mine", json!({"id": phone, "mine": false}));
    t.said("watch");
    settle();
    let looks = t.desk.shell.looks.load(Ordering::SeqCst);
    settle();
    assert_eq!(t.desk.shell.looks.load(Ordering::SeqCst), looks);
}

#[test]
fn what_the_bar_asks_comes_in_its_place_among_the_keys() {
    let t = two();
    t.input(json!([
        {"t": "key", "k": "alt", "down": true},
        {"t": "bar", "do": "chars", "s": "é1"},
        {"t": "bar", "do": "mask"},
        {"t": "key", "k": "alt", "down": false},
        {"t": "bar", "do": "media", "key": "up"},
        {"t": "bar", "do": "media", "key": "play"},
        {"t": "bar", "do": "lock"},
        {"t": "key", "k": "a", "down": true},
        {"t": "key", "k": "a", "down": false},
    ]));
    t.did(&["e2 down", "chars é1", "mask", "e2 up", "Louder", "Play", "lock", "4 down", "4 up"]);
    let reply = t.nb.ask("input", json!({"to": t.to, "ev": [{"t": "bar", "do": "dance"}]}));
    assert_eq!(reply["ok"], false);
}

#[test]
fn it_switches_only_to_a_window_it_was_told_of() {
    let t = two();
    t.watch(true);
    let bar = t.bar();
    let switch = |window: &Value| t.input(json!([{"t": "bar", "do": "switch", "window": window}]));
    switch(&id_of(&bar, "photoshop"));
    t.did(&["front 30"]);
    // The system's own number means nothing.
    switch(&json!("30"));
    assert!(t.said("switch").contains("not open any more"));
    switch(&id_of(&bar, "admin"));
    assert_eq!(t.said("switch"), "Windows did not let that window come to the front.");
    // Closed since: told so.
    let closed = id_of(&bar, "photoshop");
    t.desk.shell.open.lock().unwrap().as_mut().unwrap().open.remove(0);
    t.nb.event("bar", |v| v["windows"].as_array().unwrap().len() == 3);
    switch(&closed);
    t.said("switch");
    t.did(&["front 30"]);
    t.input(json!([{"t": "bar", "do": "obs", "ask": "ToggleRecord"}]));
    assert_eq!(t.said("obs"), "OBS is not connected to Joy Portal yet.");
}

#[test]
fn it_starts_only_what_was_pinned() {
    let t = two();
    t.desk.shell.open.lock().unwrap().as_mut().unwrap().open.push(window(7, "shop", "", 500));
    t.watch(true);
    t.bar();
    let ask = |act: &str, app: &str| t.input(json!([{"t": "bar", "do": act, "app": app}]));
    ask("launch", "photoshop");
    t.said("launch");
    ask("pin", "calc");
    t.said("pin");
    ["photoshop", "shop", "notes"].iter().for_each(|app| ask("pin", app));
    // Open: its topmost window comes.
    ask("launch", "notes");
    t.did(&["front 10"]);
    // Closed: started, by its own name when it is from the Store.
    *t.desk.shell.open.lock().unwrap() = Some(OpenWindows::default());
    ask("launch", "photoshop");
    t.did(&["front 10", "start C:\\Programs\\photoshop.exe"]);
    ask("launch", "shop");
    t.did(&["front 10", "start C:\\Programs\\photoshop.exe", "start C:\\Programs\\shop.exeShop.App!Main"]);
}

#[test]
fn a_held_key_stays_down_through_another_program_only_for_a_device_that_watches_the_bar() {
    let t = two();
    t.na.ok("front", json!({"app": "krita.exe", "title": ""}));
    t.watch(true);
    t.bar();
    t.input(json!([{"t": "key", "k": "alt", "down": true}]));
    t.did(&["e2 down"]);
    t.na.ok("front", json!({"app": "blender.exe", "title": ""}));
    settle();
    t.did(&["e2 down"]);
    assert_eq!(t.count("bar_let_go"), 0);
    // It no longer watches: as for every other device. The menu key is hidden first.
    t.watch(false);
    settle();
    t.na.ok("front", json!({"app": "krita.exe", "title": ""}));
    t.did(&["e2 down", "mask", "e2 up"]);
}

#[test]
fn what_the_computer_lets_go_of_is_told_and_opens_no_menu() {
    let t = two();
    t.input(json!([{"t": "key", "k": "win", "down": true}, {"t": "letgo"}]));
    t.did(&["e3 down", "mask", "e3 up"]);
    // Its own release stays as it is: a real keyboard there wants its menu.
    t.input(json!([{"t": "key", "k": "alt", "down": true}, {"t": "key", "k": "alt", "down": false}]));
    t.did(&["e3 down", "mask", "e3 up", "e2 down", "e2 up"]);
    // Ctrl opens nothing, so nothing is hidden.
    t.input(json!([{"t": "key", "k": "ctrl", "down": true}]));
    let held = Input::Key { usage: 0xE0, down: true };
    until("ctrl", || t.desk.shell.inputs.lock().unwrap().iter().any(|(i, _)| *i == held).then_some(()));
    drop(t.na);
    t.nb.event("bar_let_go", |v| v["to"] == t.to);
    let did = t.desk.shell.did.lock().unwrap().clone();
    assert_eq!(did[5..], ["e0 down", "e0 up"]);
}

#[test]
fn a_connection_that_is_killed_leaves_no_key_down_and_the_bar_goes_on_after_it() {
    let t = two();
    t.watch(true);
    t.bar();
    t.input(json!([{"t": "key", "k": "ctrl", "down": true}]));
    t.did(&["e0 down"]);
    drop(t.na);
    until("the release", || (*t.desk.shell.did.lock().unwrap() == ["e0 down", "e0 up"]).then_some(()));
    t.nb.event("bar_let_go", |v| v["to"] == t.to);
    t.nb.events.lock().unwrap().clear();
    // The computer's app is back: the phone need not ask again.
    let _na = t.desk.start();
    t.nb.event("bar", |v| v["front"]["app"] == "photoshop");
}

#[test]
fn a_kept_program_that_is_closed_shows_its_picture_too() {
    let t = two();
    t.watch(true);
    until("all pictures", || (t.count("bar_icon") == 3).then_some(()));
    t.input(json!([{"t": "bar", "do": "pin", "app": "photoshop"}]));
    settle();
    {
        let mut now = t.desk.shell.open.lock().unwrap();
        let now = now.as_mut().unwrap();
        now.open.retain(|w| w.app != "photoshop");
        now.front = None;
    }
    t.nb.events.lock().unwrap().clear();
    t.watch(true);
    t.nb.event("bar_icon", |v| v["app"] == "photoshop");
}

#[test]
fn programs_of_pads_are_told_shown_once_and_started_by_name() {
    let t = two();
    let place = |name: &str, path: &str, store: &str| joyportal_engine::Installed {
        name: name.into(),
        path: path.into(),
        store: store.into(),
    };
    *t.desk.shell.installed.lock().unwrap() = Some(vec![
        ("krita".into(), place("Krita", "C:\\K\\krita.exe", "")),
        ("blender".into(), place("Blender 5", "C:\\B\\blender.exe", "B.Blender!B")),
        ("media center".into(), place("Media Center 32", "C:\\M\\Media Center 32.exe", "")),
        ("diary".into(), place("Diary", "C:\\D\\diary.exe", "")),
    ]);
    t.watch(true);
    let bar = t.nb.event("bar", |v| v["programs"].is_array());
    let name = |app: &str| {
        let all = bar["programs"].as_array().unwrap();
        all.iter().find(|p| p["app"] == app).map(|p| p["name"].as_str().unwrap().to_owned())
    };
    assert_eq!(name("krita").unwrap(), "Krita");
    assert_eq!(name("vlc").unwrap(), "", "not installed is said");
    assert_eq!(name("diary"), None, "nobody hears of what no pad is for");
    assert!(!bar.to_string().contains("C:"));
    let icon = |app: &'static str| t.nb.event("bar_icon", move |v| v["app"] == app);
    ["krita", "blender", "media center"].into_iter().for_each(|a| drop(icon(a)));
    settle();
    let ask = |app: &str| t.input(json!([{"t": "bar", "do": "launch", "app": app}]));
    // Each starts on its own, so that a slow one holds up nobody: one after the other here.
    ask("krita");
    t.did(&["start C:\\K\\krita.exe"]);
    ask("blender");
    t.did(&["start C:\\K\\krita.exe", "start C:\\B\\blender.exeB.Blender!B"]);
    ask("vlc");
    assert!(t.said("launch").contains("not installed"));
    ask("diary");
    assert!(t.said("launch").contains("not kept here"));

    // Another look: the pictures come from what the phone has, each once.
    let pictures = t.count("bar_icon");
    t.nb.events.lock().unwrap().clear();
    t.watch(true);
    until("all again", || (t.count("bar_icon") == pictures).then_some(()));
    settle();
    assert_eq!(t.count("bar_icon"), pictures);

    // A newer version of it is the same program: its window comes.
    *t.desk.shell.open.lock().unwrap() =
        Some(OpenWindows { front: None, open: vec![window(50, "media center 32", "", 1)] });
    t.nb.event("bar", |v| v["windows"][0]["app"] == "media center 32");
    ask("media center");
    let did = || t.desk.shell.did.lock().unwrap().last().cloned();
    until("its window", || (did().as_deref() == Some("front 50")).then_some(()));
}

#[test]
fn a_pad_gets_the_brushes_and_keeps_their_pictures() {
    let t = two();
    let ask = |cmd: &str, more: Value| {
        let mut a = json!({"to": t.to});
        a.as_object_mut().unwrap().extend(more.as_object().unwrap().clone());
        t.nb.ok(cmd, a);
    };
    let clear = || t.nb.events.lock().unwrap().clear();
    ask("brushes", json!({}));
    let none = t.nb.event("brushes", |_| true);
    assert_eq!((none["all"].as_array().unwrap().len(), none["error"].as_str().unwrap()), (0, "ZBrush is not open."));
    clear();
    *t.desk.shell.brush.lock().unwrap() = Some("Clay".into());
    ask("brushes", json!({}));
    assert_eq!(t.nb.event("brushes", |_| true)["all"][1], json!({"id": "Set\\Move.ZBP", "name": "Move"}));
    assert_eq!(t.nb.event("brush_now", |_| true)["now"], "Clay");

    let (clay, mv) = ("Set\\Clay.ZBP", "Set\\Move.ZBP");
    ask("brush_pics", json!({"ids": [clay, mv]}));
    assert!(t.nb.event("brush_pic", |v| v["id"] == clay)["png"].is_string());
    assert!(t.nb.event("brush_pic", |v| v["id"] == mv)["png"].is_null());
    clear();
    ask("brush_pics", json!({"ids": [clay]}));
    t.nb.event("brush_pic", |v| v["id"] == clay);
    settle();
    t.did(&["picture Set\\Clay.ZBP", "picture Set\\Move.ZBP"]);

    clear();
    ask("brush_pick", json!({"id": clay}));
    assert_eq!(t.nb.event("brush_now", |_| true)["now"], clay);
    clear();
    ask("brush_pick", json!({"id": mv}));
    assert!(t.nb.event("brush_now", |_| true)["error"].as_str().unwrap().contains("Edit"));

    // Only an own device may ask, and a list that is not one is refused here already.
    let no = |cmd: &str, args: Value| {
        let r = t.nb.ask(cmd, args);
        assert_eq!(r["ok"], false, "{r}");
        r.to_string()
    };
    assert!(no("brush_pics", json!({"to": t.to, "ids": "all"})).contains("not right"));
    assert!(no("brush_pick", json!({"to": t.to})).contains("not a brush"));
}

#[test]
fn a_search_reaches_the_computer_and_its_answer_comes_back() {
    let t = two();
    let ask = |site: &str, words: &str| {
        t.nb.events.lock().unwrap().clear();
        t.nb.ok("web_search", json!({"to": t.to, "site": site, "words": words}));
    };
    let answer = || t.nb.event("web_search", |_| true);
    ask("youtube", " Garfield & friends ");
    assert_eq!(answer()["how"], "here");
    t.did(&["search Garfield & friends"]);
    ask("youtube", "new");
    assert_eq!(answer()["how"], "opened");
    ask("elsewhere", "x");
    assert_eq!(answer()["error"], "That site cannot be searched from here.");
    for words in ["  ".to_owned(), "x".repeat(401)] {
        let no = t.nb.ask("web_search", json!({"to": t.to, "site": "youtube", "words": words}));
        assert!(no["ok"] == false && no.to_string().contains("few words"), "{no}");
    }
    *t.desk.shell.locked.lock().unwrap() = Some(true);
    ask("youtube", "Garfield");
    assert_eq!(answer()["error"], "That computer is locked.");
}
