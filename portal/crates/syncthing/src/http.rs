//! The smallest HTTP client that will do: one GET to a loopback address.

use std::io::{ErrorKind, Read, Write};
use std::net::TcpStream;
use std::time::{Duration, Instant};

use serde_json::Value;

use crate::Problem;
use crate::config::Api;

const MOST_BYTES: usize = 4 * 1024 * 1024;
/// Windows retries a closed loopback port for about 2 s; no need to wait.
const CONNECT: Duration = Duration::from_secs(1);

pub(crate) fn get(api: &Api, path: &str, timeout: Duration) -> Result<Value, Problem> {
    debug_assert!(api.address.ip().is_loopback());
    let deadline = Instant::now() + timeout;
    let mut stream = TcpStream::connect_timeout(&api.address, CONNECT.min(timeout))
        .map_err(|_| Problem::NotRunning)?;
    let slow = |e: std::io::Error| match e.kind() {
        ErrorKind::TimedOut | ErrorKind::WouldBlock => Problem::TimedOut,
        _ => Problem::NotRunning,
    };
    stream.set_write_timeout(Some(timeout)).map_err(slow)?;
    let request = format!(
        "GET {path} HTTP/1.1\r\nHost: {}\r\nX-API-Key: {}\r\nAccept: application/json\r\nConnection: close\r\n\r\n",
        api.address, api.key
    );
    stream.write_all(request.as_bytes()).map_err(slow)?;

    let mut answer = Vec::new();
    let mut chunk = [0; 8192];
    loop {
        // One deadline for the whole answer, so a trickle cannot hold us.
        let left = deadline
            .checked_duration_since(Instant::now())
            .filter(|d| !d.is_zero())
            .ok_or(Problem::TimedOut)?;
        stream.set_read_timeout(Some(left)).map_err(slow)?;
        match stream.read(&mut chunk) {
            Ok(0) => break,
            Ok(n) => answer.extend_from_slice(&chunk[..n]),
            Err(e) if e.kind() == ErrorKind::Interrupted => {}
            Err(e) => return Err(slow(e)),
        }
        if answer.len() > MOST_BYTES {
            return Err(Problem::Unreadable);
        }
    }
    body(&answer)
}

fn body(answer: &[u8]) -> Result<Value, Problem> {
    let end = find(answer, b"\r\n\r\n").ok_or(Problem::Unreadable)?;
    let head = String::from_utf8_lossy(&answer[..end]).to_ascii_lowercase();
    match head.split_whitespace().nth(1) {
        Some("200") => {}
        Some("401" | "403") => return Err(Problem::Refused),
        // Redirects are never followed: the key stays here.
        Some("301" | "302" | "307" | "308") => return Err(Problem::NeedsHttps),
        _ => return Err(Problem::Unreadable),
    }
    let mut rest = &answer[end + 4..];
    let chunked = head
        .lines()
        .any(|l| l.starts_with("transfer-encoding:") && l.contains("chunked"));
    let whole;
    if chunked {
        let mut joined = Vec::new();
        loop {
            let line = find(rest, b"\r\n").ok_or(Problem::Unreadable)?;
            let size = std::str::from_utf8(&rest[..line])
                .ok()
                .and_then(|s| usize::from_str_radix(s.split(';').next()?.trim(), 16).ok())
                .filter(|&n| n <= MOST_BYTES)
                .ok_or(Problem::Unreadable)?;
            if size == 0 {
                break;
            }
            let data = rest
                .get(line + 2..line + 2 + size)
                .ok_or(Problem::Unreadable)?;
            joined.extend_from_slice(data);
            rest = rest.get(line + 4 + size..).ok_or(Problem::Unreadable)?;
        }
        whole = joined;
        rest = &whole;
    }
    serde_json::from_slice(rest).map_err(|_| Problem::Unreadable)
}

fn find(all: &[u8], part: &[u8]) -> Option<usize> {
    all.windows(part.len()).position(|w| w == part)
}
