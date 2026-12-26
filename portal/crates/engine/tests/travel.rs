//! Own devices tell each other where they are, so an address from pairing does not stay the only one (contract 1.8).

mod common;

use std::fs;

use common::*;

fn book(d: &Device) -> String {
    fs::read_to_string(d.dir.path().join("data/net/peers.json")).unwrap_or_default()
}

#[test]
fn an_old_address_is_replaced_by_what_the_own_device_says() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    pair(&na, &nb);
    // The device that showed the code was never told where the other one is.
    assert!(!book(&a).contains("endpoint"), "nothing before they are own");
    mine(&na, &nb);
    let first = until("the address", || {
        let at = book(&a);
        at.contains("endpoint").then_some(at)
    });
    drop(nb);

    // The phone comes back somewhere else and calls the desk.
    fs::remove_file(b.dir.path().join("data/local-port")).unwrap();
    let nb = b.start();
    nb.other();
    until("the new address", || {
        let at = book(&a);
        (at.contains("endpoint") && at != first).then_some(())
    });
    drop(nb);
    drop(na);

    // Now only the desk can call: it must have the new address, kept on disk.
    fs::remove_file(b.dir.path().join("data/net/peers.json")).unwrap();
    let nb = b.start();
    let na = a.start();
    na.other();
    nb.other();
}
