//! Finding Syncthing's own settings, and the address and key in them.

use std::ffi::OsString;
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr, SocketAddr};
use std::path::{Path, PathBuf};

use crate::Problem;

/// Where to ask and with what. Deliberately not `Debug`: the key stays unprinted.
pub(crate) struct Api {
    pub(crate) address: SocketAddr,
    pub(crate) key: String,
}

/// The folders where Syncthing keeps `config.xml` by default, likeliest first.
pub fn config_dirs() -> Vec<PathBuf> {
    dirs_from(|name| std::env::var_os(name))
}

fn dirs_from(var: impl Fn(&str) -> Option<OsString>) -> Vec<PathBuf> {
    let var = |name: &str| var(name).filter(|v| !v.is_empty()).map(PathBuf::from);
    let mut out: Vec<PathBuf> = var("STHOMEDIR").into_iter().collect();
    if cfg!(windows) {
        out.extend(var("LOCALAPPDATA").map(|d| d.join("Syncthing")));
    } else if cfg!(target_os = "macos") {
        out.extend(var("HOME").map(|d| d.join("Library/Application Support/Syncthing")));
    } else {
        out.extend(var("XDG_STATE_HOME").map(|d| d.join("syncthing")));
        out.extend(var("HOME").map(|d| d.join(".local/state/syncthing")));
        out.extend(var("HOME").map(|d| d.join(".config/syncthing")));
    }
    out
}

pub(crate) fn load(path: &Path) -> Result<Api, Problem> {
    let xml = std::fs::read_to_string(path).map_err(|e| match e.kind() {
        std::io::ErrorKind::NotFound => Problem::NotInstalled,
        _ => Problem::Unreadable,
    })?;
    parse(&xml)
}

/// Reads only the `<gui>` element. Syncthing writes this file itself, so a
/// full XML reader is not needed.
fn parse(xml: &str) -> Result<Api, Problem> {
    let start = xml
        .find("<gui ")
        .or_else(|| xml.find("<gui>"))
        .ok_or(Problem::Unreadable)?;
    let gui = &xml[start..];
    let gui = &gui[..gui.find("</gui>").ok_or(Problem::Unreadable)?];
    let tag = &gui[..gui.find('>').ok_or(Problem::Unreadable)?];
    let element = |name: &str| {
        let after = gui.split_once(&format!("<{name}>"))?.1;
        Some(unescape(after.split_once(&format!("</{name}>"))?.0.trim()))
    };
    let address = element("address").ok_or(Problem::Unreadable)?;
    let address = local(&address)?;
    // Stop before the key is read, let alone sent.
    if tag.contains("tls=\"true\"") {
        return Err(Problem::NeedsHttps);
    }
    let key = element("apikey").ok_or(Problem::Unreadable)?;
    // It goes into a header line, so nothing that could end the line.
    if key.is_empty() || !key.bytes().all(|b| b.is_ascii_graphic()) {
        return Err(Problem::Unreadable);
    }
    Ok(Api { address, key })
}

/// The loopback address to connect to, or `NotLocal`. "All addresses"
/// (`0.0.0.0`) includes loopback, so loopback is used. No names are looked up.
fn local(text: &str) -> Result<SocketAddr, Problem> {
    let (host, port) = text.rsplit_once(':').ok_or(Problem::NotLocal)?;
    let port: u16 = port.parse().map_err(|_| Problem::NotLocal)?;
    let host = host.trim_start_matches('[').trim_end_matches(']');
    let ip = match host {
        "" | "localhost" => IpAddr::V4(Ipv4Addr::LOCALHOST),
        other => other.parse().map_err(|_| Problem::NotLocal)?,
    };
    let ip = match ip {
        IpAddr::V4(v4) if v4.is_unspecified() => IpAddr::V4(Ipv4Addr::LOCALHOST),
        IpAddr::V6(v6) if v6.is_unspecified() => IpAddr::V6(Ipv6Addr::LOCALHOST),
        ip if ip.is_loopback() => ip,
        _ => return Err(Problem::NotLocal),
    };
    Ok(SocketAddr::new(ip, port))
}

fn unescape(s: &str) -> String {
    s.replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#34;", "\"")
        .replace("&#39;", "'")
        .replace("&amp;", "&")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_this_computer() {
        for (text, want) in [
            ("127.0.0.1:8384", "127.0.0.1:8384"),
            ("0.0.0.0:8384", "127.0.0.1:8384"),
            ("localhost:1", "127.0.0.1:1"),
            (":8384", "127.0.0.1:8384"),
            ("[::]:8384", "[::1]:8384"),
            ("[::1]:8384", "[::1]:8384"),
        ] {
            assert_eq!(local(text).unwrap().to_string(), want);
        }
        for text in [
            "192.0.2.1:8384",
            "example.test:8384",
            "/run/st.sock",
            "[2001:db8::1]:1",
        ] {
            assert_eq!(local(text), Err(Problem::NotLocal), "{text}");
        }
    }

    #[test]
    fn default_places_come_from_the_environment() {
        let found = dirs_from(|name| Some(format!("made-up-{name}").into()));
        assert_eq!(found[0], PathBuf::from("made-up-STHOMEDIR"));
        assert!(found.len() > 1);
        assert!(dirs_from(|_| None).is_empty());
    }
}
