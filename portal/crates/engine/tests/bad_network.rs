//! Two engines over a bad network on one PC. Measurements are run by hand:
//! `cargo test -p joyportal-engine --test bad_network -- --ignored --nocapture --test-threads=1`
//! `LAB=4g,awful` picks profiles.

mod common;

use std::{
    thread,
    time::{Duration, Instant},
};

use common::*;
use joyportal_engine::Input;
use portal_net::lab::{Net, Path1};
use serde_json::json;

const fn ms(n: u64) -> Duration {
    Duration::from_millis(n)
}

const CLEAN: Path1 = Path1 {
    delay: ms(3),
    jitter: ms(1),
    rate: 5_000_000.0,
    queue: ms(200),
    loss: 0.001,
    burst_start: 0.0,
    burst_end: 1.0,
    burst_loss: 0.0,
    reorder: 0.0,
};

/// The file goes `out`; answers come `back`. `bytes` is about 15 to 25 s at the link's speed.
struct Profile {
    name: &'static str,
    out: Path1,
    back: Path1,
    bytes: usize,
}

fn profiles() -> Vec<Profile> {
    let poor = Path1 {
        delay: ms(30),
        jitter: ms(10),
        rate: 1_500_000.0,
        queue: ms(300),
        loss: 0.015,
        burst_start: 0.006,
        burst_end: 0.2,
        burst_loss: 0.5,
        ..CLEAN
    };
    let cell_up = Path1 {
        delay: ms(60),
        jitter: ms(20),
        rate: 312_000.0,
        queue: ms(1000),
        loss: 0.01,
        burst_start: 0.002,
        burst_end: 0.2,
        burst_loss: 0.5,
        ..CLEAN
    };
    let awful = Path1 {
        delay: ms(150),
        jitter: ms(60),
        rate: 62_500.0,
        queue: ms(1500),
        loss: 0.05,
        burst_start: 0.01,
        burst_end: 0.15,
        burst_loss: 0.5,
        reorder: 0.02,
    };
    let all = vec![
        Profile {
            name: "good wifi",
            out: CLEAN,
            back: CLEAN,
            bytes: 40 << 20,
        },
        Profile {
            name: "poor wifi",
            out: poor,
            back: poor,
            bytes: 16 << 20,
        },
        Profile {
            name: "4g",
            out: cell_up,
            back: Path1 {
                rate: 1_250_000.0,
                ..cell_up
            },
            bytes: 4 << 20,
        },
        Profile {
            name: "awful",
            out: awful,
            back: awful,
            bytes: 1 << 20,
        },
    ];
    let pick = std::env::var("LAB").unwrap_or_default();
    all.into_iter()
        .filter(|p| pick.is_empty() || pick.split(',').any(|n| p.name.starts_with(n)))
        .collect()
}

/// Two paired engines with the link between them. `a` is node 0.
fn joined(out: Path1, back: Path1) -> (Device, Device, Node, Node, Net) {
    let (a, b) = (Device::new("Phone"), Device::new("Desk"));
    let net = Net::new(out, back);
    net.plug(&a.dir.path().join("data").join("net"), 0);
    net.plug(&b.dir.path().join("data").join("net"), 1);
    let (na, nb) = (a.start(), b.start());
    // The lab address takes a moment to be known.
    thread::sleep(ms(500));
    pair(&na, &nb);
    mine(&na, &nb);
    (a, b, na, nb, net)
}

fn state_of(n: &Node, job: &serde_json::Value) -> Option<String> {
    let events = n.events.lock().unwrap();
    events
        .iter()
        .rev()
        .find(|e| e["name"] == "job" && e["data"]["job"] == *job)
        .map(|e| e["data"]["state"].as_str().unwrap().to_owned())
}

fn spread(mut v: Vec<f64>) -> String {
    if v.is_empty() {
        return "none".into();
    }
    v.sort_by(f64::total_cmp);
    let at = |p: f64| v[((v.len() - 1) as f64 * p).round() as usize];
    format!(
        "median {:.0}, 99th {:.0}, worst {:.0} ms ({} keys)",
        at(0.5),
        at(0.99),
        at(1.0),
        v.len()
    )
}

/// Send keys from `from` to `to` every 50 ms while `more` says so, and give how long each took.
fn keys(from: &Node, to: &Device, id: &str, mut more: impl FnMut() -> bool) -> Vec<f64> {
    let mut sent: Vec<Instant> = Vec::new();
    while more() {
        let n = sent.len().to_string();
        sent.push(Instant::now());
        let _ = from.ask("input", json!({"to": id, "ev": [{"t": "text", "s": n}]}));
        thread::sleep(ms(50));
    }
    thread::sleep(ms(3000));
    let got = to.shell.inputs.lock().unwrap();
    got.iter()
        .filter_map(|(input, at)| match input {
            Input::Text(n) => Some((*at - sent[n.parse::<usize>().unwrap()]).as_secs_f64() * 1e3),
            _ => None,
        })
        .collect()
}

#[test]
#[ignore = "a measurement, not a check"]
fn speed_and_keys() {
    for p in profiles() {
        let (a, b, na, _nb, net) = joined(p.out, p.back);
        let file = a.dir.path().join("big.bin");
        write_random(&file, p.bytes);
        let to = na.other();
        // Quiet keys first.
        let n = Instant::now();
        let idle = keys(&na, &b, &to, || n.elapsed() < ms(2000));
        b.shell.inputs.lock().unwrap().clear();
        let started = Instant::now();
        let job = na.ok("send_files", json!({"to": to, "paths": [file]}))["job"].clone();
        let mut took = None;
        let busy = keys(&na, &b, &to, || {
            if state_of(&na, &job).as_deref() == Some("done") {
                took = Some(started.elapsed().as_secs_f64());
            }
            took.is_none() && started.elapsed() < Duration::from_secs(120)
        });
        let rate = match took {
            Some(t) => format!(
                "{:.0} KB/s = {:.0}% of the link",
                p.bytes as f64 / t / 1e3,
                100.0 * p.bytes as f64 / t / p.out.rate
            ),
            None => {
                let events = na.events.lock().unwrap();
                let done = events
                    .iter()
                    .rev()
                    .find(|e| e["name"] == "job")
                    .map_or(0, |e| e["data"]["done"].as_u64().unwrap_or(0));
                format!("not done in 120 s, {} KB of {}", done / 1000, p.bytes / 1000)
            }
        };
        let (sent, lost) = net.counts();
        println!("LAB {} | file: {rate}", p.name);
        println!("LAB {} | keys idle: {}", p.name, spread(idle));
        println!("LAB {} | keys under load: {}", p.name, spread(busy));
        println!("LAB {} | packets out {} lost {}", p.name, sent[0], lost[0]);
    }
}

#[test]
#[ignore = "a measurement, not a check"]
fn movement_after_a_stall() {
    let p = &profiles()[0];
    let (_a, b, na, _nb, net) = joined(p.out, p.back);
    let to = na.other();
    let send = |ev: serde_json::Value| {
        let _ = na.ask("input", json!({"to": to, "ev": [ev]}));
    };
    let started = Instant::now();
    net.cut(ms(3000));
    let (mut moved, mut n) = (0.0, 0);
    while started.elapsed() < ms(2500) {
        send(json!({"t": "move", "dx": 1.0, "dy": 0.0}));
        moved += 1.0;
        if n % 50 == 0 {
            send(json!({"t": "text", "s": n.to_string()}));
        }
        n += 1;
        thread::sleep(ms(10));
    }
    thread::sleep(ms(5000));
    let got = b.shell.inputs.lock().unwrap();
    let moves: Vec<i32> = got
        .iter()
        .filter_map(|(i, _)| match i {
            Input::Move { dx, .. } => Some(*dx),
            _ => None,
        })
        .collect();
    let texts: Vec<usize> = got
        .iter()
        .filter_map(|(i, _)| match i {
            Input::Text(t) => t.parse().ok(),
            _ => None,
        })
        .collect();
    println!(
        "LAB stall 3 s | {n} moves made, {} arrived, {} of {} pixels; keys {texts:?}",
        moves.len(),
        moves.iter().sum::<i32>(),
        moved as i32
    );
}

/// The fast case must not pay for the slow one: two engines over the real loopback, no lab.
#[test]
#[ignore = "a measurement, not a check"]
fn loopback_speed() {
    let (a, b) = (Device::new("Phone"), Device::new("Desk"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    let file = a.dir.path().join("big.bin");
    write_random(&file, 200 << 20);
    let to = na.other();
    let started = Instant::now();
    let job = na.ok("send_files", json!({"to": to, "paths": [file]}))["job"].clone();
    while state_of(&na, &job).as_deref() != Some("done") && started.elapsed() < ms(60_000) {
        thread::sleep(ms(20));
    }
    println!(
        "LAB loopback | {:.0} MB/s ({:?})",
        (200 << 20) as f64 / 1e6 / started.elapsed().as_secs_f64(),
        state_of(&na, &job)
    );
}

/// Cut the link, or move one device to a new address, three seconds into a file.
#[test]
#[ignore = "a measurement, not a check"]
fn dropouts() {
    let p = &profiles()[0];
    for (name, cut) in [("cut 2 s", 2), ("cut 8 s", 8), ("cut 20 s", 20), ("new address", 0)] {
        let (a, b, na, _nb, net) = joined(p.out, p.back);
        let file = a.dir.path().join("big.bin");
        let data = write_random(&file, 40 << 20);
        let to = na.other();
        let job = na.ok("send_files", json!({"to": to, "paths": [file]}))["job"].clone();
        thread::sleep(ms(3000));
        if cut == 0 {
            net.move_node(0);
        } else {
            net.cut(ms(cut * 1000));
        }
        let cut_at = Instant::now();
        let back = cut_at + ms(cut * 1000);
        let (mut waited, mut was, mut first_key, mut n) = (0, String::new(), None, 0);
        let mut none = false;
        while state_of(&na, &job).as_deref() != Some("done") && cut_at.elapsed() < ms(90_000) {
            let _ = na.ask("input", json!({"to": to, "ev": [{"t": "text", "s": n.to_string()}]}));
            n += 1;
            thread::sleep(ms(100));
            let now = state_of(&na, &job).unwrap_or_default();
            waited += usize::from(now == "waiting" && was != "waiting");
            was = now;
            none |= na
                .devices()
                .iter()
                .any(|d| d["state"] == "online" && d["path"] == "none");
            if first_key.is_none() && Instant::now() > back {
                let got = b.shell.inputs.lock().unwrap();
                if got.iter().any(|(_, at)| *at > back) {
                    first_key = Some((Instant::now() - back).as_millis());
                }
            }
        }
        thread::sleep(ms(1000));
        let got = b.shell.inputs.lock().unwrap();
        let mut keys: Vec<&str> = got
            .iter()
            .filter_map(|(i, _)| match i {
                Input::Text(t) => Some(t.as_str()),
                _ => None,
            })
            .collect();
        let all = keys.len();
        keys.sort_unstable();
        keys.dedup();
        println!(
            "LAB {name} | keys again after {first_key:?} ms | file {} in {:.1} s, same: {}, went to waiting {waited} times \
             | keys twice {} | \"none\" while online: {none}",
            state_of(&na, &job).unwrap_or_default(),
            cut_at.elapsed().as_secs_f64() + 3.0,
            std::fs::read(b.inbox().join("big.bin")).is_ok_and(|d| d == data),
            all - keys.len()
        );
    }
}

/// Sixty pointer moves a second, one pixel each: from made to injected. Alone, then with a file going the same way.
#[test]
#[ignore = "a measurement, not a check"]
fn pointer_delay() {
    for p in profiles() {
        if p.name != "4g" && p.name != "poor wifi" {
            continue;
        }
        for loaded in [false, true] {
            let (a, b, na, _nb, _net) = joined(p.out, p.back);
            let to = na.other();
            if loaded {
                let file = a.dir.path().join("big.bin");
                write_random(&file, p.bytes * 2);
                na.ok("send_files", json!({"to": to, "paths": [file]}));
                thread::sleep(ms(2000));
            }
            let start = Instant::now();
            let mut sent = Vec::new();
            while sent.len() < 900 {
                let due = start + Duration::from_micros(16_667 * sent.len() as u64);
                thread::sleep(due.saturating_duration_since(Instant::now()));
                sent.push(Instant::now());
                let _ = na.ask(
                    "input",
                    json!({"to": to, "ev": [{"t": "move", "dx": 1.0, "dy": 0.0}]}),
                );
            }
            thread::sleep(ms(3000));
            let mut delay = Vec::new();
            for (input, at) in b.shell.inputs.lock().unwrap().iter() {
                if let Input::Move { dx, .. } = input {
                    // A merged move covers all the ones before it.
                    for _ in 0..*dx {
                        if let Some(made) = sent.get(delay.len()) {
                            delay.push((*at - *made).as_secs_f64() * 1e3);
                        }
                    }
                }
            }
            let arrived = delay.len();
            delay.sort_by(f64::total_cmp);
            let at = |q: f64| delay[((arrived - 1) as f64 * q) as usize];
            println!(
                "LAB {} | pointer {}: median {:.0}, 95th {:.0}, worst {:.0} ms ({arrived} of 900)",
                p.name,
                if loaded { "with a file" } else { "alone" },
                at(0.5),
                at(0.95),
                at(1.0)
            );
        }
    }
}

/// How long each pixel of movement took: one pixel every 8 ms; a pixel has arrived when that many have, in all.
fn moving(from: &Node, to: &Device, id: &str, mut more: impl FnMut() -> bool) -> Vec<f64> {
    to.shell.inputs.lock().unwrap().clear();
    let mut sent: Vec<Instant> = Vec::new();
    while more() {
        sent.push(Instant::now());
        let _ = from.ask("input", json!({"to": id, "ev": [{"t": "move", "dx": 1.0, "dy": 0.0}]}));
        thread::sleep(ms(8));
    }
    thread::sleep(ms(3000));
    let got = to.shell.inputs.lock().unwrap();
    let (mut total, mut next, mut late) = (0, 0usize, Vec::new());
    for (input, at) in got.iter() {
        if let Input::Move { dx, .. } = input {
            total += dx;
            while next < sent.len() && next < total.max(0) as usize {
                late.push((*at - sent[next]).as_secs_f64() * 1e3);
                next += 1;
            }
        }
    }
    assert_eq!(next, sent.len(), "every pixel arrives in the end");
    late
}

fn four(v: Vec<f64>) -> String {
    let mean = v.iter().sum::<f64>() / v.len() as f64;
    let jitter = v.windows(2).map(|w| (w[1] - w[0]).abs()).sum::<f64>() / (v.len() - 1) as f64;
    let mut s = v.clone();
    s.sort_by(f64::total_cmp);
    let at = |p: f64| s[((s.len() - 1) as f64 * p).round() as usize];
    format!(
        "median {:.1}, 95th {:.1}, 99th {:.1}, jitter {jitter:.1}, mean {mean:.1} ms ({})",
        at(0.5),
        at(0.95),
        at(0.99),
        v.len()
    )
}

#[test]
#[ignore = "a measurement, not a check"]
fn movement() {
    for p in profiles().into_iter().filter(|p| p.name != "awful") {
        let (a, b, na, _nb, _net) = joined(p.out, p.back);
        let to = na.other();
        let n = Instant::now();
        println!("LAB {} | idle: {}", p.name, four(moving(&na, &b, &to, || n.elapsed() < ms(6000))));
        let file = a.dir.path().join("big.bin");
        write_random(&file, p.bytes);
        na.ok("send_files", json!({"to": to, "paths": [file]}));
        thread::sleep(ms(1000));
        let n = Instant::now();
        println!("LAB {} | file moving: {}", p.name, four(moving(&na, &b, &to, || n.elapsed() < ms(8000))));
    }
}

#[test]
fn a_click_lands_where_the_movement_before_it_put_the_pointer_also_when_packets_are_lost() {
    let lossy = Path1 {
        delay: ms(20),
        jitter: ms(15),
        loss: 0.2,
        reorder: 0.1,
        ..CLEAN
    };
    let (_a, b, na, _nb, _net) = joined(lossy, lossy);
    let to = na.other();
    let step = json!({"t": "move", "dx": 1.0, "dy": 0.0});
    let click = |down: bool| json!({"t": "button", "b": "left", "down": down});
    // Before each press, a number of single pixels that says which press it is.
    for n in 1..=30 {
        for _ in 0..n % 7 + 1 {
            let _ = na.ask("input", json!({"to": to, "ev": [step]}));
            thread::sleep(ms(5));
        }
        na.ok("input", json!({"to": to, "ev": [click(true), step, click(false)]}));
    }
    let want: Vec<i32> = (1..=30)
        .scan(0, |at, n| {
            *at += n % 7 + 1;
            let down = *at;
            *at += 1;
            Some([down, *at])
        })
        .flatten()
        .collect();
    let got = until("the clicks", || {
        let got = b.shell.inputs.lock().unwrap();
        let mut at = 0;
        let mut clicks = Vec::new();
        for (input, _) in got.iter() {
            match input {
                Input::Move { dx, .. } => at += dx,
                Input::Button { .. } => clicks.push(at),
                _ => {}
            }
        }
        (clicks.len() >= want.len()).then_some(clicks)
    });
    assert_eq!(got, want);
}

#[test]
fn a_held_key_comes_up_when_the_link_goes_silent() {
    let (_a, b, na, _nb, net) = joined(CLEAN, CLEAN);
    let to = na.other();
    na.ok("input", json!({"to": to, "ev": [{"t": "key", "k": "ctrl", "down": true}]}));
    let came = |down: bool| b.shell.inputs.lock().unwrap().iter().any(|(i, _)| *i == Input::Key { usage: 0xE0, down });
    until("the key", || came(true).then_some(()));
    let cut = Instant::now();
    net.cut(ms(8000));
    until("the release", || came(false).then_some(()));
    assert!(cut.elapsed() < ms(4000), "held for {:?} on a silent link", cut.elapsed());
}
