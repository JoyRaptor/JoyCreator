//! A shut gate holds the files lane and nothing else.

mod common;

use std::{
    sync::{
        Arc,
        atomic::{AtomicBool, Ordering},
    },
    time::Duration,
};

use common::*;
use joyportal_contract::{Message, messages::Ping};

#[test]
fn a_shut_gate_holds_only_files() {
    let (a, b) = (Device::new(), Device::new());
    let (ra, rb) = pair(&a, &b);
    ra.ready(b.id());
    let shut = Arc::new(AtomicBool::new(true));
    rb.net.add_gate(shut.clone());
    // The gate counts for links made before it too.
    let size = 8 * MB;
    let file = a.dir.path().join("f.bin");
    let hash = make_file(&file, size, 7);
    ra.courier().send_files(b.id(), vec![file]).unwrap();

    let talk = ra.ready(b.id());
    talk.send(&Message::from(Ping { token: 4711 })).unwrap();
    ra.message(
        "the pong",
        |m| matches!(m, Message::Pong(p) if p.token == 4711),
    );
    assert!(
        rb.news.recv_timeout(Duration::from_millis(500)).is_err(),
        "a file got through a shut gate"
    );

    shut.store(false, Ordering::SeqCst);
    rb.job("the file", |u| u.state == portal_net::JobState::Done);
    assert_eq!(hash_of(&b.inbox().join("f.bin")), hash);
}
