//! Wake-on-LAN, this PC's adapter addresses, and a read-only "may it wake me?" check.
//!
//! Nothing here changes a setting. See the README.

use std::fmt;
use std::io;
use std::net::{Ipv4Addr, SocketAddrV4, UdpSocket};
use std::str::FromStr;
use std::time::Duration;

mod check;
#[cfg(windows)]
mod windows;

pub use check::{WakeAllowed, WakeReport, check};

/// The usual ports for a wake packet.
pub const PORTS: [u16; 2] = [9, 7];
/// How often each packet is sent: the network may drop one.
pub const REPEATS: u32 = 3;
const GAP: Duration = Duration::from_millis(100);

/// A network adapter's hardware address.
#[derive(Clone, Copy, PartialEq, Eq, Hash)]
pub struct MacAddress(pub [u8; 6]);

impl fmt::Display for MacAddress {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        let [a, b, c, d, e, g] = self.0;
        write!(f, "{a:02x}:{b:02x}:{c:02x}:{d:02x}:{e:02x}:{g:02x}")
    }
}

/// Shows no address, so that a stray `{:?}` does not put one in a log.
impl fmt::Debug for MacAddress {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str("MacAddress(..)")
    }
}

impl FromStr for MacAddress {
    type Err = BadMac;

    /// Six two-digit hex numbers, joined by `:` or `-`.
    fn from_str(text: &str) -> Result<Self, BadMac> {
        let mut out = [0u8; 6];
        let mut parts = text.split([':', '-']);
        for byte in &mut out {
            let part = parts.next().ok_or(BadMac)?;
            if part.len() != 2 || !part.bytes().all(|b| b.is_ascii_hexdigit()) {
                return Err(BadMac);
            }
            *byte = u8::from_str_radix(part, 16).map_err(|_| BadMac)?;
        }
        // All zero, or a group address, is nobody's adapter.
        if parts.next().is_some() || out == [0; 6] || out[0] & 1 != 0 {
            return Err(BadMac);
        }
        Ok(MacAddress(out))
    }
}

/// The text was not an adapter address.
#[derive(Debug, PartialEq, Eq)]
pub struct BadMac;

impl fmt::Display for BadMac {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str("that is not a network adapter address")
    }
}

impl std::error::Error for BadMac {}

/// Wired or wireless.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Kind {
    /// An Ethernet port.
    Wired,
    /// Wi-Fi.
    Wireless,
}

/// One real (not virtual) network adapter of this PC.
#[derive(Clone, Debug)]
pub struct Adapter {
    /// The connection's name, as Windows shows it ("Wi-Fi", "Ethernet").
    pub name: String,
    /// The device's name.
    pub device: String,
    /// Wired or wireless.
    pub kind: Kind,
    /// What a paired device must remember to wake this PC.
    pub mac: MacAddress,
    /// Whether it is connected now.
    pub up: bool,
    /// Its IPv4 addresses with their prefix lengths.
    pub ipv4: Vec<(Ipv4Addr, u8)>,
    /// Windows' own id for the adapter.
    pub(crate) id: String,
}

/// This PC's wired and wireless adapters, connected or not. Windows only.
pub fn adapters() -> io::Result<Vec<Adapter>> {
    #[cfg(windows)]
    return windows::adapters();
    #[cfg(not(windows))]
    Err(io::ErrorKind::Unsupported.into())
}

/// Where to send from and to.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Target {
    /// Our own address on that network.
    pub from: Ipv4Addr,
    /// The broadcast address of that network.
    pub to: Ipv4Addr,
}

/// The broadcast address of each network these adapters are connected to.
pub fn targets(adapters: &[Adapter]) -> Vec<Target> {
    let mut out = Vec::new();
    for &(ip, prefix) in adapters.iter().filter(|a| a.up).flat_map(|a| &a.ipv4) {
        // /31 and /32 have no broadcast address.
        if prefix == 0 || prefix > 30 || ip.is_loopback() {
            continue;
        }
        let to = Ipv4Addr::from(u32::from(ip) | (u32::MAX >> prefix));
        let target = Target { from: ip, to };
        if !out.contains(&target) {
            out.push(target);
        }
    }
    out
}

/// The standard wake packet: six `ff`, then the address sixteen times.
pub fn magic_packet(mac: MacAddress) -> [u8; 102] {
    let mut packet = [0xff; 102];
    for chunk in packet[6..].as_chunks_mut::<6>().0 {
        *chunk = mac.0;
    }
    packet
}

/// Sends the wake packet for every address, on every local network.
///
/// Returns how many packets left this computer. That is not proof that
/// anything woke: only hearing from it again is. It takes about 0.2 s.
pub fn wake(macs: &[MacAddress]) -> io::Result<usize> {
    let mut to = adapters().map(|a| targets(&a)).unwrap_or_default();
    if to.is_empty() {
        // Where adapters cannot be listed: the "this network" broadcast.
        to.push(Target {
            from: Ipv4Addr::UNSPECIFIED,
            to: Ipv4Addr::BROADCAST,
        });
    }
    send(macs, &to, &PORTS, REPEATS)
}

/// [`wake`] with the destinations given. One network failing does not stop
/// the others; an error comes back only when nothing at all was sent.
pub fn send(
    macs: &[MacAddress],
    targets: &[Target],
    ports: &[u16],
    repeats: u32,
) -> io::Result<usize> {
    let mut sent = 0;
    let mut failed = None;
    let mut sockets = Vec::new();
    for target in targets {
        let socket = UdpSocket::bind((target.from, 0)).and_then(|s| {
            s.set_broadcast(true)?;
            Ok(s)
        });
        match socket {
            Ok(socket) => sockets.push((socket, target.to)),
            Err(e) => failed = Some(e),
        }
    }
    for round in 0..repeats {
        if round > 0 {
            std::thread::sleep(GAP);
        }
        for (socket, to) in &sockets {
            for &mac in macs {
                for &port in ports {
                    match socket.send_to(&magic_packet(mac), SocketAddrV4::new(*to, port)) {
                        Ok(_) => sent += 1,
                        Err(e) => failed = Some(e),
                    }
                }
            }
        }
    }
    match failed {
        Some(e) if sent == 0 => Err(e),
        _ => Ok(sent),
    }
}
