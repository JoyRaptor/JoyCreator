//! Finding each other again after travel: two real relays on this computer and no direct way at all.
//! `cargo test -p portal-net --features lab --test whereabouts`
#![cfg(feature = "lab")]
#![allow(missing_docs)]

use std::{sync::Arc, time::Duration};

use iroh::{RelayUrl, test_utils::run_relay_server};
use joyportal_link::Network;
use portal_net::{IrohNetwork, NetOptions, RelayChoice, Whereabouts, lab};
use tempfile::TempDir;

fn start(key: u8, dir: &TempDir, set: &[&RelayUrl], home: &RelayUrl) -> IrohNetwork {
    lab::relay_only(dir.path(), std::slice::from_ref(home));
    let options = NetOptions {
        relay: RelayChoice::Several(set.iter().map(ToString::to_string).collect()),
        bind: None,
        local_discovery: false,
        state_dir: dir.path().into(),
        paired: Arc::new(|_| true),
    };
    IrohNetwork::start(&[key; 32], options).unwrap()
}

/// The device's ticket once it is at home on a relay.
fn ticket(net: &IrohNetwork) -> String {
    for _ in 0..200 {
        if net.whereabouts().relay.is_some() {
            return net.ticket_now();
        }
        std::thread::sleep(Duration::from_millis(50));
    }
    panic!("no relay");
}

#[test]
fn a_device_that_moved_to_another_relay_while_apart_is_found() {
    let servers = tokio::runtime::Runtime::new().unwrap();
    let (_, one, _keep_one) = servers.block_on(run_relay_server()).unwrap();
    let (_, two, _keep_two) = servers.block_on(run_relay_server()).unwrap();
    let (da, db) = (TempDir::new().unwrap(), TempDir::new().unwrap());

    let a = start(1, &da, &[&one, &two], &one);
    let b = start(2, &db, &[&one, &two], &one);
    let old = ticket(&b);
    let id = a.add_peer(&old).unwrap();
    assert_eq!(a.known(&id).relay, Some(one.to_string()));
    let link = a.connect(&id).expect("at the first relay");
    drop(link);
    drop(b);
    drop(a);

    // B travels: it is at home on the other relay now, and A still only knows the first.
    let b = start(2, &db, &[&one, &two], &two);
    ticket(&b);
    let a = start(1, &da, &[&one, &two], &one);
    assert_eq!(a.known(&id).relay, Some(one.to_string()), "kept on disk, and stale");
    let link = a.connect(&id).expect("every relay of the set is tried");
    assert_eq!(link.peer(), id);
}

#[test]
fn what_a_device_says_replaces_what_was_kept_and_no_stranger_s_relay_is_taken() {
    let servers = tokio::runtime::Runtime::new().unwrap();
    let (_, one, _keep_one) = servers.block_on(run_relay_server()).unwrap();
    let (da, db) = (TempDir::new().unwrap(), TempDir::new().unwrap());
    let a = start(1, &da, &[&one], &one);
    let b = start(2, &db, &[&one], &one);
    let id = a.add_peer(&ticket(&b)).unwrap();

    let new = Whereabouts {
        relay: Some("https://elsewhere.example.invalid./".into()),
        addrs: vec!["192.0.2.7:4000".parse().unwrap(), "0.0.0.0:1".parse().unwrap()],
    };
    a.learn(&id, &new).unwrap();
    let kept = a.known(&id);
    assert_eq!(kept.relay, None, "not a relay we are set to use");
    assert_eq!(kept.addrs, vec!["192.0.2.7:4000".parse().unwrap()], "the old address is gone");
    a.learn(&id, &Whereabouts::default()).unwrap();
    assert_eq!(a.known(&id), kept, "nothing said changes nothing");

    drop(a);
    let a = start(1, &da, &[&one], &one);
    assert_eq!(a.known(&id), kept, "kept on disk");
    a.forget(&id).unwrap();
    assert_eq!(a.known(&id), Whereabouts::default());
}
