//! One side gives a connection up (there is a newer one) while the other, which has not heard of it yet, still sends.

mod common;

use std::{
    sync::Arc,
    thread,
    time::{Duration, Instant},
};

use common::*;
use joyportal_contract::Lane;
use joyportal_link::{Link, Network, lock};
use portal_net::*;

fn network(d: &Device) -> IrohNetwork {
    let door = d.door.clone();
    IrohNetwork::start(
        &d.secret,
        NetOptions {
            relay: RelayChoice::Off,
            bind: Some("127.0.0.1:0".parse().unwrap()),
            local_discovery: false,
            state_dir: d.dir.path().join("net"),
            paired: Arc::new(move |id| lock(&door).peer(id).is_some()),
        },
    )
    .unwrap()
}

/// Read as a conversation's thread does, until the link is over; then let go of it.
fn read_out(link: Arc<dyn Link>) -> thread::JoinHandle<Vec<u8>> {
    thread::spawn(move || {
        let (mut got, end) = (Vec::new(), Instant::now() + Duration::from_secs(20));
        loop {
            match link.recv(Duration::from_millis(50)) {
                Ok(Some((_, bytes))) => got.extend(bytes),
                Ok(None) => assert!(Instant::now() < end, "the link never ended"),
                Err(_) => break,
            }
        }
        link.close();
        got
    })
}

#[test]
fn what_is_sent_over_a_connection_the_other_side_is_closing_still_arrives() {
    let (a, b) = (Device::new(), Device::new());
    a.allow(&b);
    b.allow(&a);
    let (na, nb) = (network(&a), network(&b));
    na.learn(&b.id(), &nb.whereabouts()).unwrap();
    for _ in 0..20 {
        let la = na.connect(&b.id()).unwrap();
        la.send(Lane::Input, b"hello").unwrap();
        let lb = loop {
            if let Some(l) = nb.accept(Duration::from_millis(50)).unwrap() {
                break l;
            }
        };
        let gives_up = lb.clone();
        // B gives it up. A has not heard of that yet, and says something over it.
        gives_up.close();
        la.send(Lane::Input, b"the copy").unwrap();
        let (at_b, at_a) = (read_out(lb), read_out(la));
        assert_eq!(at_a.join().unwrap(), b"");
        assert_eq!(at_b.join().unwrap(), b"hellothe copy");
    }
}
