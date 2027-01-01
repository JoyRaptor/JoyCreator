//! The home theater on a pad, with a pretend Kodi: a small server that speaks as Kodi's own does. No real one is asked.

mod common;

use std::{
    fs,
    io::{Cursor, Read, Write},
    net::{TcpListener, TcpStream},
    sync::{Arc, Mutex},
    thread,
    time::Duration,
};

use common::*;
use joyportal_engine::{Kind, Kodi};
use serde_json::{Value, json};

/// Kodi's own names for the pictures of its library.
const WIDE: &str = "image://D%3a%5cMade%20up%5cfanart.jpg/";
const LOGO: &str = "image://https%3a%2f%2fart.invalid%2flogo.png/";
const POSTER: &str = "image://D%3a%5cMade%20up%5cposter.jpg/";
/// On the web, and Kodi has no copy of it yet.
const AFAR: &str = "image://https%3a%2f%2fart.invalid%2fkites.jpg/";
const LOST: &str = "image://D%3a%5cMade%20up%5clost.jpg/";

#[derive(Default)]
struct Stage {
    /// The film that runs: what it is, where it is in seconds, and its speed.
    film: Option<(Value, u64, i64)>,
    asked: Vec<(String, Value)>,
    open: Vec<TcpStream>,
    /// How many are connected now, and were ever.
    here: usize,
    ever: usize,
    /// Answers as something that is not Kodi.
    stranger: bool,
}

struct Theater {
    stage: Arc<Mutex<Stage>>,
    kodi: Kodi,
    _dir: tempfile::TempDir,
}

fn time(s: u64) -> Value {
    json!({"hours": s / 3600, "minutes": s / 60 % 60, "seconds": s % 60, "milliseconds": 0})
}

fn texture(art: &str) -> Value {
    let (url, file) = match art {
        WIDE => (WIDE, "1/1000000a.jpg"),
        LOGO => (LOGO, "2/2000000b.png"),
        POSTER => (POSTER, "3/3000000c.jpg"),
        // One that points out of the folder.
        LOST => (LOST, "../secret.jpg"),
        _ => return json!({"textures": []}),
    };
    // Kodi's "is" may bring others along.
    json!({"textures": [{"url": "image://other/", "cachedurl": "f/ffffffff.jpg"}, {"url": url, "cachedurl": file}]})
}

fn answer(s: &mut Stage, method: &str, p: &Value) -> Result<Value, ()> {
    if s.stranger {
        return Ok(json!("hello"));
    }
    s.asked.push((method.into(), p.clone()));
    Ok(match method {
        "JSONRPC.Ping" => json!("pong"),
        "Player.GetActivePlayers" if s.film.is_none() => json!([{"playerid": 0, "type": "audio"}]),
        "Player.GetActivePlayers" => json!([{"playerid": 0, "type": "audio"}, {"playerid": 1, "type": "video"}]),
        "Player.GetProperties" => {
            let (_, at, speed) = s.film.as_ref().ok_or(())?;
            json!({"time": time(*at), "totaltime": time(5400), "speed": speed})
        }
        "Player.GetItem" => json!({"item": s.film.as_ref().ok_or(())?.0}),
        "Player.Seek" => {
            let t = &p["value"]["time"];
            let n = |k: &str| t[k].as_u64().unwrap();
            s.film.as_mut().ok_or(())?.1 = n("hours") * 3600 + n("minutes") * 60 + n("seconds");
            json!({})
        }
        "Player.Open" => json!("OK"),
        "VideoLibrary.GetMovies" => json!({"movies": [
            {"movieid": 7, "label": "The Kite", "title": "The Kite", "year": 1951, "dateadded": "2026-01-01 10:00:00", "art": {"poster": POSTER}},
            {"movieid": 8, "label": "Kite Two", "title": "Kite Two", "year": 0, "dateadded": "2026-03-01 10:00:00", "art": {"poster": LOST}},
        ]}),
        "VideoLibrary.GetTVShows" => json!({"tvshows": [
            {"tvshowid": 3, "label": "Kites", "title": "Kites", "year": 1999, "dateadded": "2026-02-01 10:00:00", "art": {"poster": AFAR}},
        ]}),
        "VideoLibrary.GetEpisodes" => json!({"episodes": [
            {"episodeid": 30, "season": 0, "episode": 1, "playcount": 0},
            {"episodeid": 31, "season": 1, "episode": 1, "playcount": 2},
            {"episodeid": 33, "season": 1, "episode": 3, "playcount": 0},
            {"episodeid": 32, "season": 1, "episode": 2, "playcount": 0},
        ]}),
        "Textures.GetTextures" => texture(p["filter"]["value"].as_str().unwrap()),
        _ => return Err(()),
    })
}

fn serve(stage: &Mutex<Stage>, mut stream: TcpStream) {
    let mut buf = Vec::new();
    let mut piece = [0; 4096];
    while let Ok(n @ 1..) = stream.read(&mut piece) {
        buf.extend_from_slice(&piece[..n]);
        let Ok(ask) = serde_json::from_slice::<Value>(&buf) else { continue };
        buf.clear();
        let mut s = stage.lock().unwrap();
        let said = match answer(&mut s, ask["method"].as_str().unwrap(), &ask["params"]) {
            Ok(r) => json!({"id": ask["id"], "jsonrpc": "2.0", "result": r}),
            Err(()) => json!({"id": ask["id"], "jsonrpc": "2.0", "error": {"code": -32100, "message": "Failed"}}),
        };
        // News of something else comes in between, and the answer in two halves.
        let whole = format!("{}{said}", json!({"jsonrpc": "2.0", "method": "GUI.OnScreensaverActivated", "params": {}}));
        let (a, b) = whole.as_bytes().split_at(whole.len() / 2);
        if stream.write_all(a).and_then(|()| stream.write_all(b)).is_err() {
            break;
        }
    }
    stage.lock().unwrap().here -= 1;
}

fn picture(w: u32, h: u32, format: image::ImageFormat) -> Vec<u8> {
    let mut out = Vec::new();
    let mut seed = 1u32;
    let mut p = image::RgbaImage::from_fn(w, h, |_, _| {
        seed = seed.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
        image::Rgba([(seed >> 24) as u8, 90, 200, 255])
    });
    if format == image::ImageFormat::Png {
        p.put_pixel(0, 0, image::Rgba([0, 0, 0, 0]));
        p.write_to(&mut Cursor::new(&mut out), format).unwrap();
    } else {
        image::DynamicImage::ImageRgba8(p).to_rgb8().write_to(&mut Cursor::new(&mut out), format).unwrap();
    }
    out
}

impl Theater {
    fn new() -> Theater {
        let dir = tempfile::tempdir().unwrap();
        let kept = dir.path().join("Thumbnails");
        for d in ["1", "2", "3", "f"] {
            fs::create_dir_all(kept.join(d)).unwrap();
        }
        fs::write(kept.join("1/1000000a.jpg"), picture(1920, 1080, image::ImageFormat::Jpeg)).unwrap();
        fs::write(kept.join("2/2000000b.png"), picture(800, 310, image::ImageFormat::Png)).unwrap();
        fs::write(kept.join("3/3000000c.jpg"), picture(720, 1080, image::ImageFormat::Jpeg)).unwrap();
        fs::write(dir.path().join("secret.jpg"), picture(50, 50, image::ImageFormat::Jpeg)).unwrap();
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let stage = Arc::new(Mutex::new(Stage::default()));
        let shared = stage.clone();
        thread::spawn(move || {
            for stream in listener.incoming().flatten() {
                let mut s = shared.lock().unwrap();
                s.here += 1;
                s.ever += 1;
                s.open.push(stream.try_clone().unwrap());
                drop(s);
                let shared = shared.clone();
                thread::spawn(move || serve(&shared, stream));
            }
        });
        Theater { stage, kodi: Kodi { port, pictures: vec![dir.path().join("none"), kept] }, _dir: dir }
    }
    fn run(&self, film: Value, at: u64, speed: i64) {
        self.stage.lock().unwrap().film = Some((film, at, speed));
    }
    /// Kodi says that something happened to its player.
    fn news(&self) {
        let said = json!({"jsonrpc": "2.0", "method": "Player.OnPlay", "params": {"sender": "xbmc", "data": {}}}).to_string();
        for s in &mut self.stage.lock().unwrap().open {
            let _ = s.write_all(said.as_bytes());
        }
    }
    fn last(&self, method: &str) -> Value {
        until(method, || self.stage.lock().unwrap().asked.iter().rev().find(|(m, _)| m == method).map(|(_, p)| p.clone()))
    }
    fn here(&self) -> usize {
        self.stage.lock().unwrap().here
    }
}

fn kite() -> Value {
    json!({"type": "movie", "label": "The Kite", "title": "The Kite", "showtitle": "", "season": -1, "episode": -1, "year": 1951,
        "art": {"fanart": WIDE, "clearlogo": LOGO, "poster": POSTER}})
}

struct Two {
    desk: Device,
    phone: Device,
    na: Node,
    nb: Node,
    to: String,
    theater: Theater,
}

fn two() -> Two {
    let (desk, phone, theater) = (Device::new("Desk"), Device::new("Phone"), Theater::new());
    *desk.shell.kodi.lock().unwrap() = Some(theater.kodi.clone());
    let (na, nb) = (desk.start(), phone.start_as(Kind::Phone, None));
    pair(&na, &nb);
    mine(&na, &nb);
    let to = nb.other();
    Two { desk, phone, na, nb, to, theater }
}

impl Two {
    fn film(&self, mut args: Value) {
        args["to"] = self.to.clone().into();
        self.nb.ok("film", args);
    }
    fn hears(&self, want: impl Fn(&Value) -> bool) -> Value {
        self.nb.event("film", want)
    }
    fn forget(&self) {
        self.nb.events.lock().unwrap().clear();
    }
    fn count(&self, name: &str) -> usize {
        self.nb.events.lock().unwrap().iter().filter(|e| e["name"] == name).count()
    }
    fn size(&self, name: &Value) -> (u32, u32, &'static str) {
        let (bytes, kind) = joyportal_engine::preview(&self.phone.data(), name.as_str().unwrap()).expect("kept on the phone");
        let p = image::load_from_memory(&bytes).unwrap();
        if kind == "image/png" {
            assert_eq!(p.to_rgba8().get_pixel(p.width() - 1, p.height() - 1).0[3], 255);
            assert!(p.to_rgba8().get_pixel(0, 0).0[3] < 255, "see-through");
        }
        (p.width(), p.height(), kind)
    }
}

fn is(v: &Value, title: &str) -> bool {
    v["title"] == title
}

#[test]
fn what_runs_is_told_with_its_pictures_and_only_when_something_changed() {
    let t = two();
    t.theater.run(kite(), 600, 0);
    thread::sleep(Duration::from_millis(1500));
    assert_eq!(t.theater.stage.lock().unwrap().ever, 0, "nobody watches");
    t.film(json!({"watch": true}));
    let v = t.hears(|v| is(v, "The Kite") && v["wide"] != "" && v["logo"] != "");
    assert_eq!((&v["to"], &v["sub"], &v["at"], &v["length"], &v["playing"]), (&json!(t.to), &json!("1951"), &json!(600_000), &json!(5_400_000), &json!(false)));
    assert_eq!(t.size(&v["wide"]), (1080, 608, "image/jpeg"));
    let logo = t.size(&v["logo"]);
    assert_eq!((logo.0, logo.2), (640, "image/png"));
    // Nothing changes: nothing is told.
    thread::sleep(Duration::from_millis(500));
    t.forget();
    thread::sleep(Duration::from_millis(2500));
    assert_eq!(t.count("film"), 0);
    // It runs, and its place goes on by itself; a jump is told.
    t.theater.stage.lock().unwrap().film.as_mut().unwrap().2 = 1;
    assert!(t.hears(|v| v["playing"] == true)["wide"] != "", "the pictures are here already");
    t.forget();
    t.theater.stage.lock().unwrap().film.as_mut().unwrap().1 = 1200;
    t.hears(|v| v["at"].as_u64().unwrap() / 10_000 == 120);
    // Another one of the same length, which Kodi says itself.
    let show = json!({"type": "episode", "label": "Wind", "title": "Wind", "showtitle": "Kites", "season": 2, "episode": 5,
        "year": 1999, "art": {"tvshow.fanart": WIDE}});
    t.theater.run(show, 5, 1);
    t.theater.news();
    let v = t.hears(|v| is(v, "Kites"));
    assert_eq!((&v["sub"], &v["logo"]), (&json!("S2 E5 · Wind"), &json!("")));
    assert_ne!(v["wide"], "");
    // It ends, music plays on: that is no film.
    t.forget();
    t.theater.stage.lock().unwrap().film = None;
    assert_eq!(t.hears(|_| true), json!({"to": t.to}));
    // Nobody watches: the connection is given up.
    assert_eq!(t.theater.here(), 1);
    t.film(json!({"watch": false}));
    until("no connection", || (t.theater.here() == 0).then_some(()));
    let _ = &t.na;
}

#[test]
fn films_are_found_with_their_posters_and_played() {
    let t = two();
    let find = |words: &str| {
        t.forget();
        t.nb.ok("film_find", json!({"to": t.to, "words": words}));
        t.nb.event("film_find", |v| v["items"].as_array().unwrap().iter().any(|i| i["art"] != ""))
    };
    let v = find(" kite ");
    assert_eq!((&v["to"], &v["words"]), (&json!(t.to), &json!(" kite ")));
    let items = v["items"].as_array().unwrap();
    let names: Vec<_> = items.iter().map(|i| (i["id"].as_str().unwrap(), i["name"].as_str().unwrap(), i["sub"].as_str().unwrap())).collect();
    assert_eq!(names, [("m8", "Kite Two", ""), ("s3", "Kites", "Show · 1999"), ("m7", "The Kite", "1951")]);
    assert_eq!(t.size(&items[2]["art"]), (360, 540, "image/jpeg"));
    assert_eq!((&items[0]["art"], &items[1]["art"]), (&json!(""), &json!("")), "nothing out of Kodi's folder");
    assert_eq!(t.theater.last("VideoLibrary.GetMovies")["filter"]["value"], "kite");
    // Without words: what was added last.
    let v = find("");
    let ids: Vec<_> = v["items"].as_array().unwrap().iter().map(|i| i["id"].as_str().unwrap()).collect();
    assert_eq!(ids, ["m8", "s3", "m7"]);
    let asked = t.theater.last("VideoLibrary.GetMovies");
    assert!(asked["filter"].is_null() && asked["sort"]["order"] == "descending" && asked["limits"]["end"] == 60);
    // No other connection is kept.
    until("no connection", || (t.theater.here() == 0).then_some(()));

    t.film(json!({"do": "play", "id": "m7"}));
    assert_eq!(t.theater.last("Player.Open")["item"], json!({"movieid": 7}));
    t.theater.stage.lock().unwrap().asked.clear();
    t.film(json!({"do": "play", "id": "s3"}));
    assert_eq!(t.theater.last("Player.Open")["item"], json!({"episodeid": 32}), "the first one not seen");

    // No film runs: that cannot be wound.
    t.film(json!({"do": "seek", "at": 5}));
    let no = t.nb.event("film_failed", |_| true);
    assert_eq!((&no["do"], &no["error"]), (&json!("seek"), &json!("No film runs there.")));
    t.theater.run(kite(), 0, 1);
    t.film(json!({"do": "seek", "at": 3_725_250}));
    let to = t.theater.last("Player.Seek");
    assert_eq!(to, json!({"playerid": 1, "value": {"time": {"hours": 1, "minutes": 2, "seconds": 5, "milliseconds": 250}}}));
}

#[test]
fn what_is_not_asked_rightly_goes_nowhere() {
    let t = two();
    for args in [json!({"do": "play", "id": "C:\\x.mkv"}), json!({"do": "play"}), json!({"do": "seek", "at": -1}), json!({"do": "quit"}), json!({})] {
        let mut args = args;
        args["to"] = t.to.clone().into();
        t.nb.refused("film", args);
    }
    t.nb.refused("film_find", json!({"to": t.to, "words": "x".repeat(401)}));
    // One that may not control the computer is not told a thing.
    let phone = t.na.other();
    t.na.ok("set_mine", json!({"id": phone, "mine": false}));
    until("the right is gone", || (t.nb.ask("film", json!({"to": t.to, "watch": true}))["ok"] == false).then_some(()));
    t.nb.refused("film_find", json!({"to": t.to, "words": "kite"}));
}

#[test]
fn a_locked_computer_tells_nothing() {
    let t = two();
    t.theater.run(kite(), 600, 1);
    t.film(json!({"watch": true}));
    t.hears(|v| is(v, "The Kite") && v["wide"] != "" && v["logo"] != "");
    t.forget();
    *t.desk.shell.locked.lock().unwrap() = Some(true);
    assert_eq!(t.hears(|_| true), json!({"to": t.to}));
    until("no connection", || (t.theater.here() == 0).then_some(()));
    let ever = t.theater.stage.lock().unwrap().ever;
    t.nb.ok("film_find", json!({"to": t.to, "words": "kite"}));
    let v = t.nb.event("film_find", |_| true);
    assert_eq!((&v["items"], &v["error"]), (&json!([]), &json!("That computer is locked.")));
    t.film(json!({"do": "play", "id": "m7"}));
    assert_eq!(t.nb.event("film_failed", |_| true)["error"], "That computer is locked.");
    assert_eq!(t.theater.stage.lock().unwrap().ever, ever, "Kodi is not even asked");
    // Open again: it goes on by itself.
    t.forget();
    *t.desk.shell.locked.lock().unwrap() = Some(false);
    t.hears(|v| is(v, "The Kite"));
}

#[test]
fn a_kodi_that_goes_and_comes_is_found_again_and_a_stranger_is_not_one() {
    let t = two();
    t.theater.run(kite(), 600, 0);
    t.theater.stage.lock().unwrap().stranger = true;
    t.film(json!({"watch": true}));
    assert_eq!(t.hears(|_| true), json!({"to": t.to}));
    t.nb.ok("film_find", json!({"to": t.to, "words": "kite"}));
    assert_eq!(t.nb.event("film_find", |_| true)["error"], "Kodi is not open on that computer.");
    t.theater.stage.lock().unwrap().stranger = false;
    t.hears(|v| is(v, "The Kite"));
    // It closes.
    t.forget();
    {
        let mut s = t.theater.stage.lock().unwrap();
        s.stranger = true;
        for c in s.open.drain(..) {
            let _ = c.shutdown(std::net::Shutdown::Both);
        }
    }
    assert_eq!(t.hears(|_| true), json!({"to": t.to}));
    t.forget();
    t.theater.stage.lock().unwrap().stranger = false;
    t.hears(|v| is(v, "The Kite"));
    // A device without one.
    *t.desk.shell.kodi.lock().unwrap() = None;
    t.forget();
    t.nb.ok("film_find", json!({"to": t.to, "words": "kite"}));
    assert_eq!(t.nb.event("film_find", |_| true)["error"], "That device has no Kodi to ask.");
}

#[test]
fn watching_goes_on_when_the_computer_comes_back() {
    let Two { desk, phone: _phone, na, nb, to, theater } = two();
    theater.run(kite(), 600, 0);
    nb.ok("film", json!({"to": to, "watch": true}));
    nb.event("film", |v| is(v, "The Kite") && v["wide"] != "" && v["logo"] != "");
    nb.events.lock().unwrap().clear();
    drop(na);
    assert_eq!(nb.event("film", |_| true), json!({"to": to}), "nothing old stays");
    let _na = desk.start();
    let v = nb.event("film", |v| is(v, "The Kite"));
    assert_ne!(v["wide"], "", "the picture crossed once");
}

#[test]
fn an_older_computer_says_so_at_once() {
    let (desk, phone) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (desk.start_as(Kind::Computer, Some(24)), phone.start());
    pair(&na, &nb);
    mine(&na, &nb);
    nb.refused("film", json!({"to": nb.other(), "watch": true}));
}
