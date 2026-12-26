//! How long a key takes while files pour in. Run by hand:
//! `cargo test -p joyportal-engine --test latency -- --ignored --nocapture`

mod common;

use std::time::{Duration, Instant};

use common::*;
use joyportal_engine::Input;
use serde_json::json;

fn measure(what: &str, files: &[(String, usize)]) {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    mine(&na, &nb);
    let folder = b.dir.path().join("load");
    std::fs::create_dir_all(&folder).unwrap();
    for (name, size) in files {
        write_random(&folder.join(name), *size);
    }
    let to = nb.other();
    let started = Instant::now();
    let job = nb.ok("send_files", json!({"to": to, "paths": [folder]}))["job"].clone();
    let mut sent = Vec::new();
    let finished = |n: &Node| {
        let events = n.events.lock().unwrap();
        events
            .iter()
            .any(|e| e["name"] == "job" && e["data"]["job"] == job && e["data"]["state"] == "done")
    };
    while !finished(&nb) {
        let text = sent.len().to_string();
        sent.push(Instant::now());
        nb.ok("input", json!({"to": to, "ev": [{"t": "text", "s": text}]}));
        std::thread::sleep(Duration::from_millis(5));
        assert!(
            started.elapsed() < Duration::from_secs(600),
            "never finished"
        );
    }
    let took = started.elapsed();
    let got = until("the last keys", || {
        let inputs = a.shell.inputs.lock().unwrap();
        (inputs.len() >= sent.len()).then(|| inputs.clone())
    });
    let mut ms: Vec<f64> = got
        .iter()
        .filter_map(|(input, at)| match input {
            Input::Text(n) => Some((*at - sent[n.parse::<usize>().unwrap()]).as_secs_f64() * 1e3),
            _ => None,
        })
        .collect();
    ms.sort_by(f64::total_cmp);
    let pick = |p: f64| ms[((ms.len() - 1) as f64 * p) as usize];
    println!(
        "{what}: {:.1} s, {} keys, median {:.1} ms, 99th {:.1} ms, worst {:.1} ms",
        took.as_secs_f64(),
        ms.len(),
        pick(0.5),
        pick(0.99),
        pick(1.0)
    );
}

#[test]
#[ignore = "writes 2 GiB; a measurement, not a check"]
fn input_while_files_arrive() {
    measure("1 GiB, one file", &[("big.bin".into(), 1 << 30)]);
    let small: Vec<_> = (0..3000).map(|i| (format!("{i}.bin"), 4096)).collect();
    measure("3000 small files", &small);
}
