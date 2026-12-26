//! How often a resting engine wakes its processor: thread switches of this whole test process, which holds two
//! connected devices (loopback, relay off, no home discovery).
//! `cargo test -p joyportal-engine --test rest -- --ignored --nocapture`

mod common;

use std::{process::Command, thread, time::Duration};

use common::*;
use serde_json::json;

fn switches() -> u64 {
    let ask = format!(
        "(Get-CimInstance Win32_PerfRawData_PerfProc_Thread -Filter 'IDProcess={}' | Measure-Object ContextSwitchesPersec -Sum).Sum",
        std::process::id()
    );
    let out = Command::new("powershell")
        .args(["-NoProfile", "-Command", &ask])
        .output()
        .expect("powershell");
    String::from_utf8_lossy(&out.stdout).trim().parse().expect("a number")
}

fn per_minute(what: &str) {
    const FOR: u64 = 60;
    thread::sleep(Duration::from_secs(5));
    let before = switches();
    thread::sleep(Duration::from_secs(FOR));
    let after = switches();
    println!("{what}: {} wake-ups a minute", after.saturating_sub(before) * 60 / FOR);
}

#[test]
#[ignore = "takes minutes; prints numbers"]
fn wake_ups() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    per_minute("both awake, connected, idle");
    nb.ask("background", json!({"on": true}));
    per_minute("one resting, connected, idle");
    na.ask("background", json!({"on": true}));
    per_minute("both resting, connected, idle");
    assert_eq!(nb.devices()[0]["state"], "online", "still connected");
    drop(na);
    per_minute("resting, the other device gone");
}

#[test]
fn while_resting_what_happens_still_goes_through_at_once() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let arrives = |text: &str| {
        thread::sleep(Duration::from_secs(2));
        let start = std::time::Instant::now();
        nb.ok("copied", json!({"text": text, "private": false}));
        until("the clip", || {
            let list = na.ok("clips", json!({}));
            (list[0]["preview"] == text).then_some(())
        });
        assert!(start.elapsed() < Duration::from_secs(2), "{text}: {:?}", start.elapsed());
    };
    nb.ok("background", json!({"on": true}));
    arrives("the phone rests");
    na.ok("background", json!({"on": true}));
    arrives("both rest");
    nb.ok("background", json!({"on": false}));
    na.ok("background", json!({"on": false}));
    arrives("both awake again");
}
