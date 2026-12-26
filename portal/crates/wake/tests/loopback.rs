//! Packets go to this computer only. The last test reads (never writes) this
//! PC's adapters and prints nothing about them.

use std::net::{Ipv4Addr, UdpSocket};
use std::time::Duration;

use joyportal_wake::{MacAddress, Target, magic_packet, send};

const MAC: &str = "02:00:5e:10:00:01";

#[test]
fn packet_shape_and_addresses() {
    let mac: MacAddress = MAC.parse().unwrap();
    assert_eq!("02-00-5E-10-00-01".parse(), Ok(mac));
    assert_eq!(mac.to_string(), MAC);
    let packet = magic_packet(mac);
    assert_eq!(packet[..6], [0xff; 6]);
    assert!(packet[6..].chunks(6).all(|c| c == mac.0));
    for bad in [
        "",
        "02:00:5e:10:00",
        "02:00:5e:10:00:01:02",
        "zz:00:5e:10:00:01",
        "+2:00:5e:10:00:01",
        "00:00:00:00:00:00",
        "ff:ff:ff:ff:ff:ff",
    ] {
        assert!(bad.parse::<MacAddress>().is_err(), "{bad}");
    }
}

#[test]
fn sent_on_every_port_more_than_once() {
    let listeners: Vec<UdpSocket> = (0..2)
        .map(|_| UdpSocket::bind((Ipv4Addr::LOCALHOST, 0)).unwrap())
        .collect();
    let ports: Vec<u16> = listeners
        .iter()
        .map(|s| s.local_addr().unwrap().port())
        .collect();
    let mac: MacAddress = MAC.parse().unwrap();
    let here = Target {
        from: Ipv4Addr::LOCALHOST,
        to: Ipv4Addr::LOCALHOST,
    };
    assert_eq!(send(&[mac], &[here], &ports, 3).unwrap(), 6);
    for socket in listeners {
        socket
            .set_read_timeout(Some(Duration::from_secs(2)))
            .unwrap();
        for _ in 0..3 {
            let mut buffer = [0; 200];
            let n = socket.recv(&mut buffer).unwrap();
            assert_eq!(buffer[..n], magic_packet(mac));
        }
    }
}

#[cfg(windows)]
#[test]
fn this_pc_can_be_read() {
    let adapters = joyportal_wake::adapters().unwrap();
    assert!(!adapters.is_empty());
    assert!(
        !joyportal_wake::targets(&adapters)
            .iter()
            .any(|t| t.to.is_loopback())
    );
    assert_eq!(joyportal_wake::check().unwrap().len(), adapters.len());
}
