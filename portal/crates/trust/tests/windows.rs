//! With the real Credential Manager and a real folder. Every entry made here is called "Joy Portal TEST" and something
//! random, is written down first in `entries-made-by-tests.txt`, and is taken away also when a test fails.
#![cfg(windows)]

use joyportal_contract::DeviceId;
use joyportal_contract::door::{Peer, Rights};
use joyportal_contract::messages::DeviceKind;
use joyportal_contract::wire::Line;
use joyportal_trust::{NotOpen, Place, Trust, Vault, WindowsVault, fresh_word};
use std::io::{BufRead, BufReader, Write};
use std::path::{Path, PathBuf};
use std::process::{Child, Command, Stdio};
use std::time::Duration;

const PEER: DeviceId = DeviceId([1; 32]);
const FOLDER: &str = "JOYPORTAL_TEST_FOLDER";
const NAME: &str = "JOYPORTAL_TEST_NAME";

struct Trial(Place);

impl Trial {
    fn new() -> Trial {
        let tmp = Path::new(env!("CARGO_TARGET_TMPDIR"));
        let word = fresh_word().unwrap();
        let random: String = word.0[..8].iter().map(|b| format!("{b:02x}")).collect();
        let name = format!("Joy Portal TEST {random}");
        let mut noted = std::fs::OpenOptions::new()
            .create(true)
            .append(true)
            .open(tmp.join("entries-made-by-tests.txt"))
            .unwrap();
        noted
            .write_all(format!("{name} device key\n{name} list number\n").as_bytes())
            .unwrap();
        Trial(Place {
            folder: tmp.join(format!("TEST {random}")),
            name,
        })
    }
    fn entries(&self) -> [String; 2] {
        ["device key", "list number"].map(|e| format!("{} {e}", self.0.name))
    }
    fn open(&self) -> Result<Trust, NotOpen> {
        Trust::open(&self.0, Box::new(WindowsVault))
    }
    /// Another copy of this program, that runs `work`.
    fn other(&self) -> Child {
        Command::new(std::env::current_exe().unwrap())
            .args(["--exact", "work", "--nocapture"])
            .env(FOLDER, &self.0.folder)
            .env(NAME, &self.0.name)
            .stdout(Stdio::piped())
            .spawn()
            .unwrap()
    }
}

impl Drop for Trial {
    fn drop(&mut self) {
        for e in self.entries() {
            let _ = WindowsVault.delete(&e);
        }
        let _ = std::fs::remove_dir_all(&self.0.folder);
    }
}

fn peer(n: usize) -> Peer {
    Peer {
        name: Line::tidy(&n.to_string()),
        device: DeviceKind::Other,
        rights: Rights::CAREFUL,
    }
}

fn count(t: &Trust) -> usize {
    let name = t.door().peer(&PEER).map(|p| p.name.as_str().to_owned());
    name.map_or(0, |n| n.parse().unwrap())
}

/// Not a test: what the other copy does. Without the two names it does nothing.
#[test]
fn work() {
    let (Some(folder), Ok(name)) = (std::env::var_os(FOLDER), std::env::var(NAME)) else {
        return;
    };
    let folder = PathBuf::from(folder);
    let mut t = match Trust::open(&Place { folder, name }, Box::new(WindowsVault)) {
        Ok(t) => t,
        Err(e) => return println!("\nrefused {e:?}"),
    };
    println!("\nopen");
    // It ends by itself should nobody stop it.
    let start = count(&t);
    for n in start + 1..start + 20_000 {
        t.door().restore(PEER, peer(n));
        t.save().unwrap();
        println!("saved {n}");
    }
}

#[test]
fn killed_at_any_moment_the_last_saved_list_is_there() {
    let trial = Trial::new();
    let mut last = 0;
    for round in 0..25u64 {
        let mut other = trial.other();
        let mut out = BufReader::new(other.stdout.take().unwrap()).lines();
        // A line cut in the middle is a number too small, which is still true.
        let number = |l: &str| l.strip_prefix("saved ").map(|n| n.parse().unwrap_or(0));
        // Let it save a few, then strike somewhere inside a later one.
        let mut seen = 0;
        while seen < 2 + round % 3 {
            if let Some(n) = number(&out.next().unwrap().unwrap()) {
                last = last.max(n);
                seen += 1;
            }
        }
        std::thread::sleep(Duration::from_micros(round * 790));
        other.kill().unwrap();
        other.wait().unwrap();
        for line in out.map_while(Result::ok) {
            last = last.max(number(&line).unwrap_or(0));
        }
        let t = trial.open().unwrap();
        assert!(t.trouble().is_none(), "{:?}", t.trouble());
        let there = count(&t);
        assert!(there == last || there == last + 1, "{there} after {last}");
        last = there;
    }
    assert!(last > 50, "it hardly saved: {last}");
    println!("{last} lists were saved in 25 lives");
}

#[test]
fn the_list_is_never_missing_or_half_while_it_is_being_saved() {
    let trial = Trial::new();
    let mut other = trial.other();
    let mut out = BufReader::new(other.stdout.take().unwrap()).lines();
    while !out.next().unwrap().unwrap().starts_with("saved ") {}
    let list = trial.0.folder.join("pairings.joy");
    let whole = std::fs::metadata(&list).unwrap().len();
    let count = std::thread::spawn(move || {
        let saved = |l: &String| l.starts_with("saved ");
        out.map_while(Result::ok).filter(saved).take(12).count()
    });
    let mut looks = 0;
    let mut wrong = Vec::new();
    while !count.is_finished() {
        // The lists only grow: their one device gets a longer name.
        match std::fs::metadata(&list) {
            Ok(m) if m.len() >= whole => {}
            other => wrong.push(other.map(|m| m.len()).map_err(|e| e.kind())),
        }
        looks += 1;
    }
    other.kill().unwrap();
    other.wait().unwrap();
    assert_eq!(count.join().unwrap(), 12);
    assert!(wrong.is_empty(), "{wrong:?} in {looks} looks");
}
#[test]
fn a_second_copy_is_refused_until_the_first_ends() {
    let trial = Trial::new();
    let first = trial.open().unwrap();
    assert_eq!(trial.open().err(), Some(NotOpen::AlreadyRunning));
    let out = trial.other().wait_with_output().unwrap();
    let said = String::from_utf8_lossy(&out.stdout).into_owned();
    assert!(said.contains("refused AlreadyRunning"), "{said}");
    drop(first);
    assert!(trial.open().is_ok());
}

#[test]
fn the_key_lies_in_windows_store_and_in_no_file() {
    let trial = Trial::new();
    let mut t = trial.open().unwrap();
    t.door().restore(PEER, peer(1));
    t.save().unwrap();
    let stored = WindowsVault.read(&trial.entries()[0]).unwrap().unwrap();
    let secret = *t.key().secret();
    assert!(stored.windows(32).any(|w| w == secret));
    let id = t.key().id();
    drop(t);
    let mut files = 0;
    for e in std::fs::read_dir(&trial.0.folder).unwrap() {
        let b = std::fs::read(e.unwrap().path()).unwrap();
        for s in stored.windows(16).skip(4).step_by(16) {
            // The public half (bytes 36 to 68) is no secret, but is in no file either.
            assert!(!b.windows(16).any(|w| w == s));
        }
        files += 1;
    }
    assert!(files >= 2);
    assert!(trial.open().unwrap().key().id() == id);
}

#[test]
fn a_key_taken_out_of_the_store_is_said() {
    let trial = Trial::new();
    let mut t = trial.open().unwrap();
    t.save().unwrap();
    let id = t.key().id();
    drop(t);
    WindowsVault.delete(&trial.entries()[0]).unwrap();
    assert_eq!(trial.open().err(), Some(NotOpen::KeyGone));
    let t = Trust::start_as_new_device(&trial.0, Box::new(WindowsVault)).unwrap();
    assert!(t.key().id() != id);
}

#[test]
fn a_failing_test_leaves_nothing_behind() {
    let trial = Trial::new();
    let (entries, folder) = (trial.entries(), trial.0.folder.clone());
    let fell = std::panic::catch_unwind(move || {
        let mut t = trial.open().unwrap();
        t.save().unwrap();
        assert!(WindowsVault.read(&trial.entries()[1]).unwrap().is_some());
        panic!("on purpose");
    });
    assert!(fell.is_err());
    for e in entries {
        assert!(WindowsVault.read(&e).unwrap().is_none());
    }
    assert!(!folder.exists());
}

/// Looks up every entry that any run of these tests ever made, by its exact name. Run it alone, afterwards.
#[test]
#[ignore = "run alone, after all others"]
fn nothing_is_left() {
    let noted = Path::new(env!("CARGO_TARGET_TMPDIR")).join("entries-made-by-tests.txt");
    let noted = std::fs::read_to_string(noted).unwrap();
    let mut looked = 0;
    for name in noted.lines() {
        assert!(name.starts_with("Joy Portal TEST "));
        assert!(WindowsVault.read(name).unwrap().is_none(), "{name}");
        looked += 1;
    }
    println!("{looked} entries looked up, none left");
}
