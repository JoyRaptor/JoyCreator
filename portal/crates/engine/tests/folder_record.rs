//! What the folders did here, written down for Joy Creator (`tasks/specs/FOLDER_DELETE.md`, "The sync tool's record"), over real engines on
//! loopback. Made-up files only.

mod common;

use std::{
    fs,
    path::{Path, PathBuf},
    thread,
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};

use common::*;
use serde_json::{Value, json};

fn done(n: &Node, cmd: &str, args: Value) -> Value {
    let ask = n.ok(cmd, args)["ask"].clone();
    let a = n.event("folder_answer", |e| e["ask"] == ask);
    assert_eq!(a["ok"], true, "{cmd}: {a}");
    a["data"].clone()
}

fn now() -> i64 {
    i64::try_from(SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_millis()).unwrap()
}

fn time_of(p: &Path) -> i64 {
    i64::try_from(fs::metadata(p).unwrap().modified().unwrap().duration_since(UNIX_EPOCH).unwrap().as_millis()).unwrap()
}

/// The phone that writes the record, a computer, and a folder that they share.
struct Two {
    a: Device,
    b: Device,
    na: Node,
    nb: Option<Node>,
    x: PathBuf,
    y: PathBuf,
    id: String,
}

impl Two {
    fn new(files: &[&str]) -> Two {
        let (a, b) = (Device::new("Desk"), Device::new("Phone"));
        let (na, nb) = (a.start(), b.start());
        pair(&na, &nb);
        mine(&na, &nb);
        let (x, y) = (a.dir.path().join("Joy Creator"), b.dir.path().join("Joy Creator"));
        for f in files {
            fs::create_dir_all(x.join(f).parent().unwrap()).unwrap();
            fs::write(x.join(f), f).unwrap();
        }
        let id = done(&na, "folder_add", json!({"path": x, "mode": "same", "name": "Joy Creator", "with": [na.other()]}))["id"].as_str().unwrap().to_owned();
        nb.event("folder_offer", |o| o["id"] == id.as_str());
        done(&nb, "folder_accept", json!({"id": id, "path": y}));
        let t = Two { a, b, na, nb: Some(nb), x, y, id };
        t.calm();
        t
    }
    fn nb(&self) -> &Node {
        self.nb.as_ref().unwrap()
    }
    fn calm(&self) {
        until("both the same", || {
            let ok = |n: &Node| {
                let s = n.ok("folder_state", json!({"id": self.id}));
                s["now"]["is"] == "same" && s["with"][0]["has_all"] == true
            };
            (ok(&self.na) && ok(self.nb())).then_some(())
        });
    }
    fn file(&self) -> PathBuf {
        self.b.dir.path().join(format!("joyportal/synced-{}.json", self.id))
    }
    /// It is always whole, whenever it is read.
    fn record(&self) -> Option<Value> {
        let v: Value = serde_json::from_slice(&fs::read(self.file()).ok()?).expect("half a record");
        assert_eq!((&v["v"], &v["root"]), (&json!(1), &json!(self.y)));
        Some(v)
    }
    /// The first record that reaches past this moment.
    fn past(&self, t: i64) -> Value {
        // Without news it takes up to a minute.
        let end = Instant::now() + Duration::from_secs(90);
        loop {
            if let Some(r) = self.record().filter(|r| r["complete_to"].as_i64().unwrap() > t) {
                return r;
            }
            assert!(Instant::now() < end, "the record does not go on: {:?}", self.record());
            thread::sleep(Duration::from_millis(10));
        }
    }
}

fn removed(r: &Value) -> Vec<String> {
    let mut v: Vec<String> = r["removed"].as_array().unwrap().iter().map(|l| l["path"].as_str().unwrap().into()).collect();
    v.sort();
    v
}

fn renamed(r: &Value) -> Vec<(String, String)> {
    let mut v: Vec<(String, String)> =
        r["renamed"].as_array().unwrap().iter().map(|l| (l["was"].as_str().unwrap().into(), l["path"].as_str().unwrap().into())).collect();
    v.sort();
    v
}

fn pair_of(a: &str, b: &str) -> (String, String) {
    (a.into(), b.into())
}

#[test]
fn what_other_devices_did_is_in_it() {
    let t = Two::new(&["Projects/a.json", "Projects/b.json", "Projects/c.json", "Projects/d.json", "Projects/mine.json", "Set/1.json", "Set/2.json"]);
    let first = t.past(0);
    assert_eq!((removed(&first), renamed(&first)), (vec![], vec![]));

    // Deleted elsewhere: soon after, and with its size and time.
    let (gone, time) = (t.y.join("Projects/a.json"), time_of(&t.y.join("Projects/a.json")));
    let before = now();
    fs::remove_file(t.x.join("Projects/a.json")).unwrap();
    until("gone", || (!gone.exists()).then_some(()));
    let seen = Instant::now();
    let r = until("the note", || t.record().filter(|r| !removed(r).is_empty()));
    assert!(seen.elapsed() < Duration::from_secs(10), "Joy Creator waits for it: {:?}", seen.elapsed());
    let l = &r["removed"][0];
    assert_eq!((l["path"].as_str(), l["size"].as_i64(), l["mtime"].as_i64()), (Some("Projects/a.json"), Some(15), Some(time)));
    assert!(before <= l["at"].as_i64().unwrap() && l["at"].as_i64() <= r["complete_to"].as_i64());

    // Renamed elsewhere, in its capitals only, a whole folder, and renamed and then deleted.
    fs::rename(t.x.join("Projects/b.json"), t.x.join("Projects/sea.json")).unwrap();
    fs::rename(t.x.join("Projects/c.json"), t.x.join("Projects/C.json")).unwrap();
    fs::rename(t.x.join("Set"), t.x.join("Sets")).unwrap();
    fs::rename(t.x.join("Projects/d.json"), t.x.join("Projects/e.json")).unwrap();
    until("the new name", || t.y.join("Projects/e.json").exists().then_some(()));
    fs::remove_file(t.x.join("Projects/e.json")).unwrap();
    until("all of it", || {
        let r = t.record()?;
        (renamed(&r).len() == 5 && removed(&r).len() == 2).then_some(())
    });
    // Deleted on the phone itself, by a person or another program: not the folder's doing.
    fs::remove_file(t.y.join("Projects/mine.json")).unwrap();
    until("gone at the desk too", || (!t.x.join("Projects/mine.json").exists()).then_some(()));
    let gone = now();
    t.calm();
    let r = t.past(gone);
    assert_eq!(removed(&r), ["Projects/a.json", "Projects/e.json"]);
    let all = [
        pair_of("Projects/b.json", "Projects/sea.json"),
        pair_of("Projects/c.json", "Projects/C.json"),
        pair_of("Projects/d.json", "Projects/e.json"),
        pair_of("Set/1.json", "Sets/1.json"),
        pair_of("Set/2.json", "Sets/2.json"),
    ];
    assert_eq!(renamed(&r), all);

    // Nothing happens: it goes on by itself, about once a minute and not more often.
    let last = r["complete_to"].as_i64().unwrap();
    let next = t.past(last);
    assert!(next["complete_to"].as_i64().unwrap() - last > 40_000, "{r} {next}");
    assert_eq!((removed(&next), renamed(&next)), (removed(&r), renamed(&r)));
}

/// Whatever moment the app is stopped at: when the record says that it knows everything, it does.
#[test]
fn stopped_between_the_deletion_and_the_note() {
    let names: Vec<String> = (0..8).map(|i| format!("Projects/{i}.json")).collect();
    let mut t = Two::new(&names.iter().map(String::as_str).collect::<Vec<_>>());
    for (i, n) in names.iter().enumerate() {
        fs::remove_file(t.x.join(n)).unwrap();
        until("gone", || (!t.y.join(n).exists()).then_some(()));
        let gone = now();
        thread::sleep(Duration::from_millis(37 * i as u64));
        t.nb = None;
        let r = t.record().unwrap();
        assert!(removed(&r).contains(n) || r["complete_to"].as_i64().unwrap() <= gone, "{n}: {r}");
        t.nb = Some(t.b.start());
        let r = t.past(now());
        assert_eq!(removed(&r), names[..=i]);
    }
}

#[test]
fn a_folder_that_is_stopped_or_lies_elsewhere() {
    let mut t = Two::new(&["Projects/a.json", "Projects/b.json"]);
    fs::remove_file(t.x.join("Projects/a.json")).unwrap();
    until("noted", || (removed(&t.record()?) == ["Projects/a.json"]).then_some(()));
    // Paused: it stands still, and says nothing that it does not know.
    t.calm();
    t.nb().ok("folder_pause", json!({"id": t.id, "on": true}));
    thread::sleep(Duration::from_secs(1));
    let still = t.record().unwrap();
    fs::write(t.x.join("Projects/c.json"), "c").unwrap();
    thread::sleep(Duration::from_secs(4));
    assert_eq!(t.record().unwrap(), still);
    t.nb().ok("folder_pause", json!({"id": t.id, "on": false}));
    until("c", || t.y.join("Projects/c.json").exists().then_some(()));
    fs::remove_file(t.x.join("Projects/c.json")).unwrap();
    until("noted", || (removed(&t.record()?) == ["Projects/a.json", "Projects/c.json"]).then_some(()));

    // The folder was moved: the record is about the new place, and knows the old lines.
    t.calm();
    t.nb().ok("folder_pause", json!({"id": t.id, "on": true}));
    let new = t.b.dir.path().join("Elsewhere");
    until("moved", || fs::rename(&t.y, &new).ok());
    t.nb().ok("folder_pause", json!({"id": t.id, "on": false}));
    done(t.nb(), "folder_moved", json!({"id": t.id, "path": new}));
    t.y = new;
    let r = until("the new place", || {
        let v: Value = serde_json::from_slice(&fs::read(t.file()).ok()?).unwrap();
        (v["root"] == json!(t.y)).then_some(v)
    });
    assert_eq!(removed(&r), ["Projects/a.json", "Projects/c.json"]);

    // Closed is not stopped.
    let (file, id) = (t.file(), t.id.clone());
    t.nb = None;
    assert!(file.exists());
    let other = file.with_file_name("synced-00112233445566778899aabbccddeeff.json");
    fs::write(&other, "of a folder that was given up while nobody looked").unwrap();
    t.nb = Some(t.b.start());
    t.past(now());
    assert!(!other.exists());

    // No longer kept: nobody is to wait for it.
    done(t.nb(), "folder_forget", json!({"id": id}));
    until("no record", || (!file.exists()).then_some(()));
    thread::sleep(Duration::from_secs(3));
    assert!(!file.exists() && t.y.join("Projects/b.json").exists());
    drop(t.nb.take());
    let _ = (&t.a, &t.na);
}
