//! Putting files into a folder of another device: two made-up devices in one
//! folder this test makes and removes itself, with a way between them that
//! can be cut, slowed and lied over.

use joyportal_explore::Explore;
use joyportal_explore::bin::OwnBin;
use joyportal_explore::disk::{Disk, RealDisk};
use joyportal_explore::far::{Offer, Source};
use joyportal_explore::hands::{RealHands, Shell};
use joyportal_explore::places::Place;
use serde_json::{Value, json};
use std::fs;
use std::io;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU32, Ordering};
use std::sync::{Arc, Mutex, mpsc};
use std::time::{Duration, Instant};

struct Bin(OwnBin);

impl Shell for Bin {
    fn bin(&self, path: &Path) -> io::Result<Option<String>> {
        self.0.bin(path).map(Some)
    }
    fn unbin(&self, token: &str, was: &Path) -> io::Result<()> {
        self.0.unbin(token, was)
    }
    fn shortcut(&self, _: &Path, _: &Path) -> io::Result<PathBuf> {
        Err(io::ErrorKind::Unsupported.into())
    }
}

type Told = Arc<Mutex<Vec<(String, Value)>>>;

struct Two {
    top: PathBuf,
    phone: Arc<Explore>,
    desk: Arc<Explore>,
    told: Told,
}

impl Two {
    fn new(tag: &str) -> Two {
        let top = std::env::temp_dir().join(format!("joyportal-far-{tag}-{}", std::process::id()));
        let _ = fs::remove_dir_all(&top);
        for dir in [
            "phone/shown",
            "phone/secret",
            "desk/shown/in",
            "desk/secret",
        ] {
            fs::create_dir_all(top.join(dir)).unwrap();
        }
        let top = RealDisk.real(&top).unwrap();
        let told = Told::default();
        let make = |name: &str| {
            let at = top.join(name);
            let storage = at.clone();
            let bin = OwnBin::new(Box::new(move || vec![storage.clone()]));
            let explore = Explore::new(
                Arc::new(RealDisk),
                name,
                vec![Place {
                    id: "1".into(),
                    name: "Shown".into(),
                    path: at.join("shown"),
                }],
            );
            let told = told.clone();
            let name = name.to_string();
            Arc::new(
                explore
                    .listen(Arc::new(move |what, v| {
                        told.lock().unwrap().push((format!("{name} {what}"), v))
                    }))
                    .writes(
                        at.join("own"),
                        Arc::new(RealHands),
                        Some(Arc::new(Bin(bin))),
                    ),
            )
        };
        let (phone, desk) = (make("phone"), make("desk"));
        Two {
            phone,
            desk,
            told,
            top,
        }
    }

    fn at(&self, rest: &str) -> PathBuf {
        rest.split('/')
            .fold(self.top.clone(), |p, part| p.join(part))
    }

    fn write(&self, rest: &str, bytes: &[u8]) -> PathBuf {
        let path = self.at(rest);
        fs::create_dir_all(path.parent().unwrap()).unwrap();
        fs::write(&path, bytes).unwrap();
        path
    }

    /// From the phone to the desk, over `way`. Gives the last news of it.
    fn put(&self, from: &[&Path], how: &str, way: impl FnOnce(Arc<Offer>) -> Way) -> Value {
        let to = self.at("desk/shown/in").to_string_lossy().into_owned();
        let from: Vec<Value> = from
            .iter()
            .map(|p| json!({"device": "here", "path": p.to_string_lossy()}))
            .collect();
        let offer = self
            .phone
            .offer(&json!({"from": from, "how": how}), "desk", &to, None)
            .unwrap();
        let (tx, rx) = mpsc::channel();
        let mut way = way(offer.clone());
        way.over = Some(Mutex::new(tx));
        let job = self
            .desk
            .receive(&to, &offer.sizes(), "phone", None, Arc::new(way))
            .unwrap();
        self.phone.offer_taken(&offer, &job).unwrap();
        let report = rx.recv_timeout(Duration::from_secs(60)).unwrap();
        self.phone.offer_over(&offer, Ok(&report));
        let told = self.told.lock().unwrap();
        told.iter()
            .rev()
            .find(|(n, _)| n == "phone files_job")
            .unwrap()
            .1
            .clone()
    }

    /// The same once more, for a job that was cut.
    fn again(&self, id: &str, way: impl FnOnce(Arc<Offer>) -> Way) -> Value {
        let (offer, far) = self.phone.offer_again(id, None).unwrap();
        let (tx, rx) = mpsc::channel();
        let mut way = way(offer.clone());
        way.over = Some(Mutex::new(tx));
        let gone = offer.gone();
        let job = self
            .desk
            .receive(&offer.to, &offer.sizes(), "phone", far.as_deref().map(|f| (f, &gone[..])), Arc::new(way))
            .unwrap();
        self.phone.offer_taken(&offer, &job).unwrap();
        let report = rx.recv_timeout(Duration::from_secs(60)).unwrap();
        self.phone.offer_over(&offer, Ok(&report));
        let told = self.told.lock().unwrap();
        told.iter().rev().find(|(n, _)| n == "phone files_job").unwrap().1.clone()
    }

    fn back(&self, undo: &str) -> Value {
        let (device, job) = self.phone.offer_of(undo).unwrap();
        assert_eq!(device, "desk");
        assert_eq!(self.phone.offer_undo(undo).unwrap(), Vec::<String>::new());
        self.desk.receive_undo(&job, "phone").unwrap()
    }

    /// What stands in the folder on the desk, and nothing of ours among it.
    fn there(&self) -> Vec<String> {
        let mut all: Vec<String> = fs::read_dir(self.at("desk/shown/in"))
            .unwrap()
            .map(|e| e.unwrap().file_name().into_string().unwrap())
            .collect();
        all.sort();
        assert!(all.iter().all(|n| !n.ends_with(".joypart")), "{all:?}");
        all
    }
}

impl Drop for Two {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.top);
    }
}

type Twist = Box<dyn Fn(u32, io::Result<Value>) -> io::Result<Value> + Send + Sync>;

/// The way between: straight, unless something is done to it.
struct Way {
    phone: Arc<Explore>,
    offer: Arc<Offer>,
    asked: AtomicU32,
    /// Changes what is told of things, by the number of the ask.
    twist: Option<Twist>,
    /// Done before the piece of that number is fetched; its error is what the fetching gets.
    at_piece: Option<Box<dyn Fn(u64) -> io::Result<()> + Send + Sync>>,
    over: Option<Mutex<mpsc::Sender<Value>>>,
    /// Whether small files come together, and how many times they were asked for so.
    many: Option<Arc<AtomicU32>>,
}

impl Way {
    fn straight(phone: &Arc<Explore>, offer: Arc<Offer>) -> Way {
        Way {
            phone: phone.clone(),
            offer,
            asked: AtomicU32::new(0),
            twist: None,
            at_piece: None,
            over: None,
            many: None,
        }
    }
}

impl Source for Way {
    fn things(&self, i: usize, rel: &str, each: bool) -> io::Result<Value> {
        let said = self.phone.offer_things(&self.offer, i, rel, each);
        match &self.twist {
            Some(twist) => twist(self.asked.fetch_add(1, Ordering::SeqCst), said),
            None => said,
        }
    }
    fn bytes(&self, i: usize, rel: &str, from: u64, most: usize) -> io::Result<Vec<u8>> {
        if let Some(at) = &self.at_piece {
            at(from)?;
        }
        self.phone.offer_bytes(&self.offer, i, rel, from, most)
    }
    fn many(&self, files: &[(usize, String)]) -> io::Result<Vec<Option<(Value, Vec<u8>)>>> {
        let Some(asked) = &self.many else {
            return Ok(files.iter().map(|_| None).collect());
        };
        asked.fetch_add(1, Ordering::SeqCst);
        self.phone.offer_many(&self.offer, files)
    }
    fn done(&self, report: Value) {
        self.over
            .as_ref()
            .unwrap()
            .lock()
            .unwrap()
            .send(report)
            .unwrap();
    }
}

fn big(seed: u8, len: usize) -> Vec<u8> {
    (0..len)
        .map(|i| (i / 977) as u8 ^ (i as u8).wrapping_mul(31) ^ seed)
        .collect()
}

#[test]
fn a_copy_arrives_whole_beside_what_has_its_name_and_one_step_takes_it_back() {
    let two = Two::new("copy");
    let film = big(1, 9 << 20);
    let a = two.write("phone/shown/Claude test.mp4", &film);
    let b = two.write("phone/shown/Trip/one.txt", b"1");
    two.write("phone/shown/Trip/deep/.keep", b"");
    two.write("phone/shown/Trip/.joy-portal/state", b"ours");
    two.write("desk/shown/in/Claude test.mp4", b"his own");
    let end = two.put(&[&a, b.parent().unwrap()], "copy", |o| {
        Way::straight(&two.phone, o)
    });
    assert_eq!(
        (&end["state"], &end["count"], &end["failed"]),
        (&json!("done"), &json!(2), &json!([])),
        "{end}"
    );
    assert_eq!(end["kept_both"], json!(["Claude test (2).mp4"]));
    assert_eq!(
        (&end["done"], &end["to"]["device"]),
        (&end["total"], &json!("desk"))
    );
    assert_eq!(
        two.there(),
        ["Claude test (2).mp4", "Claude test.mp4", "Trip"]
    );
    assert!(fs::read(two.at("desk/shown/in/Claude test (2).mp4")).unwrap() == film);
    assert_eq!(
        fs::read(two.at("desk/shown/in/Claude test.mp4")).unwrap(),
        b"his own"
    );
    assert!(two.at("desk/shown/in/Trip/deep/.keep").is_file());
    assert!(
        !two.at("desk/shown/in/Trip/.joy-portal").exists(),
        "the program's own went along"
    );
    assert!(a.exists() && b.exists());

    // What he changed there since stays, and is named.
    fs::write(two.at("desk/shown/in/Trip/new.txt"), "his").unwrap();
    let back = two.back(end["undo"].as_str().unwrap());
    assert_eq!(
        (&back["back"], &back["stayed"]),
        (&json!(1), &json!(["Trip"]))
    );
    assert_eq!(two.there(), ["Claude test.mp4", "Trip"]);
    assert!(a.exists() && b.exists());
}

#[test]
fn a_move_bins_the_original_only_when_all_of_it_arrived() {
    let two = Two::new("move");
    let good = two.write("phone/shown/good.psd", &big(2, 5 << 20));
    let trip = two.write("phone/shown/Trip/one.txt", b"1");
    let late = two.write("phone/shown/late.txt", b"before");
    let (phone, seen) = (two.phone.clone(), late.clone());
    let end = two.put(&[&good, trip.parent().unwrap(), &late], "move", |o| {
        let mut way = Way::straight(&phone, o);
        // After the last of them was read, and before the original goes, he writes in it.
        way.twist = Some(Box::new(move |_, said| {
            if said.as_ref().is_ok_and(|v| v["name"] == "late.txt")
                && fs::read(&seen).unwrap() == b"before"
            {
                let told = said;
                static LOOKS: AtomicU32 = AtomicU32::new(0);
                // Named, looked at, and looked at once more when it was read: then it changes.
                if LOOKS.fetch_add(1, Ordering::SeqCst) == 2 {
                    fs::write(&seen, b"behind").unwrap();
                }
                return told;
            }
            said
        }));
        way
    });
    assert_eq!(
        (&end["state"], &end["count"]),
        (&json!("done"), &json!(3)),
        "{end}"
    );
    assert_eq!(two.there(), ["Trip", "good.psd", "late.txt"]);
    assert!(!good.exists() && !trip.parent().unwrap().exists());
    assert_eq!(
        fs::read(&late).unwrap(),
        b"behind",
        "what he wrote last must stay"
    );
    assert_eq!(end["failed"].as_array().unwrap().len(), 1, "{end}");

    two.back(end["undo"].as_str().unwrap());
    assert!(good.exists() && trip.exists());
    assert_eq!(two.there(), Vec::<String>::new());
}

#[test]
fn when_an_original_cannot_come_back_what_is_over_there_stays() {
    let two = Two::new("stays");
    let a = two.write("phone/shown/a.txt", b"one");
    let end = two.put(&[&a], "move", |o| Way::straight(&two.phone, o));
    // Another thing has its name now.
    fs::write(&a, "other").unwrap();
    let undo = end["undo"].as_str().unwrap();
    assert_eq!(two.phone.offer_undo(undo).unwrap(), ["a.txt"]);
    assert!(
        two.phone.offer_undo(undo).is_err(),
        "a second press must not go on to what is there"
    );
    assert_eq!(two.there(), ["a.txt"]);
    assert_eq!(fs::read(&a).unwrap(), b"other");
}

#[test]
fn a_cut_for_good_leaves_nothing_half_and_every_original() {
    let two = Two::new("cut");
    let a = two.write("phone/shown/a.txt", b"whole");
    let film = two.write("phone/shown/film.mp4", &big(3, 9 << 20));
    let end = two.put(&[&a, &film], "move", |o| {
        let mut way = Way::straight(&two.phone, o);
        way.at_piece = Some(Box::new(|from| {
            if from > 0 {
                Err(io::ErrorKind::ConnectionAborted.into())
            } else {
                Ok(())
            }
        }));
        way
    });
    assert_eq!(two.there(), ["a.txt"]);
    assert!(film.exists() && !a.exists());
    assert_eq!(end["failed"][0]["path"], json!(film.to_string_lossy()));
    assert_eq!(end["failed"][0]["why"], "The other device is gone");
}

#[test]
fn stopping_ends_it_at_once() {
    let two = Two::new("stop");
    let film = two.write("phone/shown/film.mp4", &big(4, 13 << 20));
    let phone = two.phone.clone();
    let end = two.put(&[&film], "move", |o| {
        let id = o.id.clone();
        let mut way = Way::straight(&two.phone, o);
        way.at_piece = Some(Box::new(move |from| {
            if from > 0 {
                phone
                    .command("files_cancel", &json!({"job": id}))
                    .unwrap()
                    .unwrap();
            }
            Ok(())
        }));
        way
    });
    assert_eq!(
        (&end["state"], &end["count"]),
        (&json!("stopped"), &json!(0)),
        "{end}"
    );
    assert_eq!(two.there(), Vec::<String>::new());
    assert!(film.exists());
}

#[test]
fn nothing_leads_out_of_what_is_offered() {
    let two = Two::new("out");
    let trip = two.write("phone/shown/Trip/one.txt", b"1");
    two.write("phone/shown/beside.txt", b"2");
    two.write("phone/secret/s.txt", b"3");
    two.write("phone/shown/Trip/.joy-portal/state", b"ours");
    let to = two.at("desk/shown/in").to_string_lossy().into_owned();
    let ask = |p: &Path| json!({"from": [{"path": p.to_string_lossy()}], "how": "copy"});
    for bad in [
        "phone/secret/s.txt",
        "phone/shown",
        "phone/shown/../secret/s.txt",
        "phone/shown/none.txt",
    ] {
        assert!(
            two.phone
                .offer(&ask(&two.at(bad)), "desk", &to, None)
                .is_err(),
            "{bad}"
        );
    }
    let mut far = ask(&two.at("phone/shown/beside.txt"));
    far["from"][0]["device"] = "desk".into();
    assert!(
        two.phone.offer(&far, "desk", &to, None).is_err(),
        "a path of another device"
    );
    let offer = two
        .phone
        .offer(&ask(trip.parent().unwrap()), "desk", &to, None)
        .unwrap();
    assert!(two.phone.offer_bytes(&offer, 0, "one.txt", 0, 9).is_ok());
    for bad in [
        "..",
        "../beside.txt",
        "./one.txt",
        "one.txt/",
        "/one.txt",
        r"..\beside.txt",
        ".joy-portal/state",
        "one.txt/x",
        "one.txt:stream",
        "",
        "C:",
        r"C:\x",
    ] {
        assert!(
            two.phone.offer_bytes(&offer, 0, bad, 0, 9).is_err(),
            "{bad}"
        );
    }
    assert!(two.phone.offer_bytes(&offer, 1, "", 0, 9).is_err());
    // The folder is no longer shown: then nothing more of it goes.
    two.phone.set_places(vec![]);
    assert!(two.phone.offer_bytes(&offer, 0, "one.txt", 0, 9).is_err());
}

#[test]
fn a_device_that_lies_about_names_gets_nowhere() {
    let two = Two::new("lies");
    let trip = two.write("phone/shown/Trip/one.txt", b"1");
    for lie in [
        "..",
        "../x.txt",
        r"..\x.txt",
        "x/y",
        "C:",
        "a:b",
        ".joy-portal",
        "CON",
        "",
        "dot.",
    ] {
        let end = two.put(&[trip.parent().unwrap()], "copy", |o| {
            let mut way = Way::straight(&two.phone, o);
            way.twist = Some(Box::new(move |_, said| {
                let mut said = said?;
                if said["items"].is_array() {
                    said["items"][0]["name"] = lie.into();
                }
                Ok(said)
            }));
            way
        });
        assert_eq!(end["failed"].as_array().unwrap().len(), 1, "{lie}: {end}");
        assert_eq!(
            fs::read_dir(two.at("desk/shown/in/Trip")).unwrap().count(),
            0,
            "{lie}"
        );
        fs::remove_dir(two.at("desk/shown/in/Trip")).unwrap();
        // And as the name of the thing itself.
        let end = two.put(&[&trip], "move", |o| {
            let mut way = Way::straight(&two.phone, o);
            way.twist = Some(Box::new(move |_, said| {
                let mut said = said?;
                said["name"] = lie.into();
                Ok(said)
            }));
            way
        });
        assert_eq!(
            (&end["state"], two.there().len(), trip.exists()),
            (&json!("failed"), 0, true),
            "{lie}: {end}"
        );
    }
    assert_eq!(fs::read_dir(two.at("desk/shown")).unwrap().count(), 1);
    assert_eq!(
        fs::read_dir(two.at("desk")).unwrap().count(),
        3,
        "something lies beside his folders"
    );
}

#[test]
fn only_into_folders_shown_there_and_only_the_same_device_takes_it_back() {
    let two = Two::new("into");
    let a = two.write("phone/shown/a.txt", b"one");
    let asks = |to: &str, n: usize| {
        let to = two.at(to).to_string_lossy().into_owned();
        let offer = two
            .phone
            .offer(&json!({"from": [a.to_string_lossy()]}), "desk", &to, None)
            .unwrap();
        two.desk
            .receive(
                &to,
                &vec![None; n],
                "phone",
                None,
                Arc::new(Way::straight(&two.phone, offer)),
            )
            .is_ok()
    };
    for bad in [
        "desk/secret",
        "desk/shown/../secret",
        "desk/shown/none",
        "desk",
    ] {
        assert!(!asks(bad, 1), "{bad}");
    }
    two.write("desk/shown/file.txt", b"x");
    assert!(!asks("desk/shown/file.txt", 1) && !asks("desk/shown/in", 0));

    let end = two.put(&[&a], "copy", |o| Way::straight(&two.phone, o));
    let (_, job) = two.phone.offer_of(end["undo"].as_str().unwrap()).unwrap();
    assert!(two.desk.receive_undo(&job, "someone").is_err());
    for bad in ["", "..", "../../shown/a", "0000000000000000"] {
        assert!(two.desk.receive_undo(bad, "phone").is_err(), "{bad}");
    }
    // What was done on the desk itself is nobody else's to take back.
    let made = two
        .desk
        .command(
            "files_new_folder",
            &json!({"path": two.at("desk/shown").to_string_lossy(), "name": "Mine"}),
        )
        .unwrap()
        .unwrap();
    assert!(
        two.desk
            .receive_undo(made["undo"].as_str().unwrap(), "phone")
            .is_err()
    );
    assert!(two.at("desk/shown/Mine").is_dir());
    let gone = Instant::now() + Duration::from_secs(10);
    while two.desk.working() && Instant::now() < gone {
        std::thread::sleep(Duration::from_millis(10));
    }
    assert_eq!(two.desk.receive_undo(&job, "phone").unwrap()["back"], 1);
    assert_eq!(two.there(), Vec::<String>::new());
}

#[test]
fn small_files_come_together_and_each_is_still_checked() {
    let two = Two::new("many");
    for n in 0..150u32 {
        let at = match n % 3 {
            0 => format!("phone/shown/Trip/{n}.txt"),
            1 => format!("phone/shown/Trip/inner/{n}.txt"),
            _ => format!("phone/shown/Trip/inner/deep/{n}.txt"),
        };
        two.write(&at, &big(n as u8, n as usize * 40));
    }
    two.write("phone/shown/Trip/large.bin", &big(9, 5 << 20));
    let loose: Vec<PathBuf> = (0..20)
        .map(|n| two.write(&format!("phone/shown/loose{n}.txt"), &big(n, 900)))
        .collect();
    let mut from = vec![two.at("phone/shown/Trip")];
    from.extend(loose);
    let from: Vec<&Path> = from.iter().map(PathBuf::as_path).collect();
    let (asked, pieces) = (Arc::new(AtomicU32::new(0)), Arc::new(AtomicU32::new(0)));
    let (a, p) = (asked.clone(), pieces.clone());
    let end = two.put(&from, "move", |o| {
        let mut way = Way::straight(&two.phone, o);
        way.many = Some(a);
        way.at_piece = Some(Box::new(move |_| {
            p.fetch_add(1, Ordering::SeqCst);
            Ok(())
        }));
        way
    });
    assert_eq!(
        (&end["state"], &end["count"], &end["failed"]),
        (&json!("done"), &json!(21), &json!([])),
        "{end}"
    );
    assert!(from.iter().all(|p| !p.exists()), "an original stayed");
    for n in [0u32, 1, 2, 76, 149] {
        let sub = ["", "inner/", "inner/deep/"][n as usize % 3];
        assert!(
            fs::read(two.at(&format!("desk/shown/in/Trip/{sub}{n}.txt"))).unwrap()
                == big(n as u8, n as usize * 40)
        );
    }
    // 170 small ones in a handful of asks, and only the large one by itself.
    let (asked, pieces) = (asked.load(Ordering::SeqCst), pieces.load(Ordering::SeqCst));
    assert!(
        asked <= 8 && pieces <= 3,
        "{asked} asks for many, {pieces} for one"
    );
    two.back(end["undo"].as_str().unwrap());
    assert!(from.iter().all(|p| p.exists()));
    assert_eq!(two.there(), Vec::<String>::new());
}

#[test]
fn what_is_asked_for_together_leads_out_no_more_than_one_by_one() {
    let two = Two::new("manyout");
    let trip = two.write("phone/shown/Trip/one.txt", b"1");
    two.write("phone/shown/beside.txt", b"2");
    two.write("phone/shown/Trip/.joy-portal/state", b"ours");
    two.write("phone/shown/Trip/large.bin", &big(1, 300 << 10));
    let ask = json!({"from": [{"path": trip.parent().unwrap().to_string_lossy()}], "how": "copy"});
    let offer = two.phone.offer(&ask, "desk", "x", None).unwrap();
    let files: Vec<(usize, String)> = [
        "one.txt",
        "../beside.txt",
        r"..\beside.txt",
        ".joy-portal/state",
        "",
        "none",
        "large.bin",
    ]
    .iter()
    .map(|r| (0, r.to_string()))
    .collect();
    let got = two.phone.offer_many(&offer, &files).unwrap();
    assert_eq!(
        got.iter().map(Option::is_some).collect::<Vec<_>>(),
        [true, false, false, false, false, false, false]
    );
    offer.stop();
    assert!(two.phone.offer_many(&offer, &files).is_err());
}

#[test]
fn only_what_a_device_asked_for_can_it_have_taken_back() {
    let two = Two::new("asked");
    let a = two.write("phone/shown/a.txt", b"1");
    let ask = json!({"from": [{"path": a.to_string_lossy()}], "how": "copy"});
    let his = two.phone.offer(&ask, "desk", "x", None).unwrap();
    let asked = two
        .phone
        .offer(&ask, "desk", "x", Some(Arc::new(|_, _| {})))
        .unwrap();
    assert!(
        !two.phone.offer_asked(&asked.id, "desk"),
        "not taken up yet"
    );
    for offer in [&his, &asked] {
        two.phone.offer_taken(offer, "0123456789abcdef").unwrap();
    }
    assert!(two.phone.offer_asked(&asked.id, "desk"));
    assert!(
        !two.phone.offer_asked(&his.id, "desk"),
        "one he began himself"
    );
    assert!(!two.phone.offer_asked(&asked.id, "other"));
    assert!(!two.phone.offer_asked("../x", "desk"));
}

#[test]
fn a_cut_move_goes_on_wherever_it_was_cut_and_sends_nothing_twice() {
    for cut in 0..6u64 {
        let two = Two::new(&format!("again{cut}"));
        for (n, name) in ["a.bin", "b.bin", "inner/c.bin", "inner/d.bin"].iter().enumerate() {
            two.write(&format!("phone/shown/Trip/{name}"), &big(n as u8, 300_000));
        }
        let trip = two.at("phone/shown/Trip");
        let film = two.write("phone/shown/film.bin", &big(9, 400_000));
        two.write("desk/shown/in/film.bin", b"his own");
        let pieces = Arc::new(AtomicU32::new(0));
        let count = pieces.clone();
        let first = two.put(&[&trip, &film], "move", |o| {
            let mut way = Way::straight(&two.phone, o);
            way.at_piece = Some(Box::new(move |from| {
                // The pieces at the start of a file, one a file; the cut is before one of them.
                if from == 0 && u64::from(count.fetch_add(1, Ordering::SeqCst)) >= cut {
                    return Err(io::ErrorKind::ConnectionAborted.into());
                }
                Ok(())
            }));
            way
        });
        let id = first["job"].as_str().unwrap().to_string();
        let whole = cut >= 5;
        assert_eq!(trip.exists(), cut < 4, "{cut}: {first}");
        assert_eq!(film.exists(), !whole, "{cut}: {first}");
        if whole {
            assert!(two.phone.offer_again(&id, None).is_err(), "nothing is left to go");
            continue;
        }
        let pieces = Arc::new(AtomicU32::new(0));
        let count = pieces.clone();
        let end = two.again(&id, |o| {
            let mut way = Way::straight(&two.phone, o);
            way.at_piece = Some(Box::new(move |from| {
                count.fetch_add(u32::from(from == 0), Ordering::SeqCst);
                Ok(())
            }));
            way
        });
        assert_eq!((&end["state"], &end["failed"]), (&json!("done"), &json!([])), "{cut}: {end}");
        assert_eq!(u64::from(pieces.load(Ordering::SeqCst)), 5 - cut, "{cut}: files fetched the second time");
        assert_eq!(two.there(), ["Trip", "film (2).bin", "film.bin"], "{cut}");
        for (n, name) in ["a.bin", "b.bin", "inner/c.bin", "inner/d.bin"].iter().enumerate() {
            assert!(fs::read(two.at(&format!("desk/shown/in/Trip/{name}"))).unwrap() == big(n as u8, 300_000));
        }
        assert!(!trip.exists() && !film.exists(), "{cut}");
        // The cut one is done with; one step takes back both tries.
        assert!(two.phone.offer_again(&id, None).is_err());
        let undo = end["undo"].as_str().unwrap();
        assert_eq!(two.back(undo)["stayed"], json!([]), "{cut}");
        assert!(trip.join("inner/d.bin").exists() && film.exists());
        assert_eq!(two.there(), ["film.bin"], "{cut}");
        assert_eq!(fs::read(two.at("desk/shown/in/film.bin")).unwrap(), b"his own");
    }
}

#[test]
fn what_changed_on_either_side_since_the_cut_is_noticed() {
    let two = Two::new("againchanged");
    let names = ["a.bin", "b.bin", "c.bin"];
    for (n, name) in names.iter().enumerate() {
        two.write(&format!("phone/shown/Trip/{name}"), &big(n as u8, 300_000));
    }
    let trip = two.at("phone/shown/Trip");
    let n = AtomicU32::new(0);
    let first = two.put(&[&trip], "move", |o| {
        let mut way = Way::straight(&two.phone, o);
        way.at_piece = Some(Box::new(move |from| {
            if from == 0 && n.fetch_add(1, Ordering::SeqCst) >= 2 {
                return Err(io::ErrorKind::ConnectionAborted.into());
            }
            Ok(())
        }));
        way
    });
    // He worked on a copy that had arrived, with the same length and the same time.
    let his = two.at("desk/shown/in/Trip/a.bin");
    let at = fs::metadata(&his).unwrap().modified().unwrap();
    let mut worked = big(0, 300_000);
    worked[7] ^= 1;
    fs::write(&his, &worked).unwrap();
    fs::File::options().write(true).open(&his).unwrap().set_modified(at).unwrap();
    let end = two.again(first["job"].as_str().unwrap(), |o| Way::straight(&two.phone, o));
    assert!(fs::read(&his).unwrap() == worked, "his work was written over");
    assert!(trip.join("a.bin").exists() && trip.join("b.bin").exists(), "not all of it arrived, so all of it stays");
    assert!(!end["failed"].as_array().unwrap().is_empty(), "{end}");
    assert!(fs::read(two.at("desk/shown/in/Trip/c.bin")).unwrap() == big(2, 300_000));
    // Another device, and a job that was taken back, get nowhere.
    let to = two.at("desk/shown/in").to_string_lossy().into_owned();
    let (_, far) = two.phone.offer_of(end["undo"].as_str().unwrap()).unwrap();
    let offer = || two.phone.offer(&json!({"from": [trip.to_string_lossy()], "how": "copy"}), "desk", &to, None).unwrap();
    let way = || Arc::new(Way::straight(&two.phone, offer()));
    assert!(two.desk.receive(&to, &[None], "tablet", Some((&far, &[])), way()).is_err());
    two.back(end["undo"].as_str().unwrap());
    assert!(two.desk.receive(&to, &[None], "phone", Some((&far, &[])), way()).is_err());
    assert!(two.phone.offer_again(end["undo"].as_str().unwrap(), None).is_err());
}
