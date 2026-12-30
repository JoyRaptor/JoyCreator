//! Sending a changed file: whatever the old one, a half-arrived one and the line are like, the result is exact or an error.
use joyportal_sync::zoom::*;
use std::fs::File;
use std::io;
use std::sync::mpsc::{Receiver, SyncSender, sync_channel};

struct Rng(u64);
impl Rng {
    fn n(&mut self) -> u64 { self.0 = self.0.wrapping_add(0x9E3779B97F4A7C15); let mut z = self.0; z = (z ^ (z >> 30)).wrapping_mul(0xBF58476D1CE4E5B9); z = (z ^ (z >> 27)).wrapping_mul(0x94D049BB133111EB); z ^ (z >> 31) }
    fn r(&mut self, n: usize) -> usize { (self.n() % n.max(1) as u64) as usize }
}
/// `left` messages pass, then the line is cut; `spoil` turns one bit in that message.
struct End { to: SyncSender<Vec<u8>>, from: Receiver<Vec<u8>>, left: i64, spoil: i64, sent: u64 }
impl Pipe for End {
    fn put(&mut self, b: &[u8]) -> io::Result<()> {
        self.left -= 1;
        self.spoil -= 1;
        if self.left < 0 { return Err(io::ErrorKind::ConnectionAborted.into()); }
        self.sent += b.len() as u64;
        let mut b = b.to_vec();
        if self.spoil == 0 && !b.is_empty() { let i = b.len() / 2; b[i] ^= 4; }
        self.to.send(b).map_err(|_| io::ErrorKind::ConnectionAborted.into())
    }
    fn get(&mut self) -> io::Result<Vec<u8>> { self.from.recv().map_err(|_| io::ErrorKind::ConnectionAborted.into()) }
}
fn bytes(g: &mut Rng, n: usize) -> Vec<u8> { match g.r(4) { 0 => vec![0; n], 1 => (0..n).map(|i| (i / 97) as u8).collect(), _ => { let mut v = Vec::with_capacity(n + 8); while v.len() < n { v.extend_from_slice(&g.n().to_le_bytes()); } v.truncate(n); v } } }
fn change(g: &mut Rng, v: &mut Vec<u8>) {
    for _ in 0..g.r(5) {
        let i = g.r(v.len() + 1);
        let n = g.r(60_000).min(v.len() - i);
        match g.r(5) { 0 => { let b = bytes(g, n); v[i..i + n].copy_from_slice(&b); } 1 => { v.drain(i..i + n); } 2 => { let m = g.r(50_000); let b = bytes(g, m); v.splice(i..i, b); } 3 => { let c = v[i..i + n].to_vec(); let j = g.r(v.len() + 1); v.splice(j..j, c); } _ => if i < v.len() { v[i] ^= 1; } }
    }
}
#[test]
fn torture() {
    let get = |n: &str, or: u64| std::env::var(n).ok().and_then(|v| v.parse().ok()).unwrap_or(or);
    let (cases, seed) = (get("CASES", 400), get("SEED", 1));
    let dir = std::env::temp_dir().join(format!("joyportal-test-zoom-{}", std::process::id()));
    std::fs::create_dir_all(&dir).unwrap();
    let (mut whole, mut cut, mut spoiled, mut size, mut sent) = (0, 0, 0, 0u64, 0u64);
    for c in 0..cases {
        let mut g = Rng(seed << 32 | c);
        let n = [0, 1, 700, 40_000, 300_000, 1_500_000][g.r(6)];
        let n = g.r(n + 1);
        let old = bytes(&mut g, n);
        let mut new = old.clone();
        change(&mut g, &mut new);
        // what is left of a try before: the beginning of the new one, or something else altogether
        let mut part = match g.r(4) { 0 => new[..g.r(new.len() + 1)].to_vec(), 1 => bytes(&mut g, 100_000), _ => vec![] };
        if g.r(6) == 0 && !part.is_empty() { let i = g.r(part.len()); part[i] ^= 1; }
        let want = *blake3::hash(&new).as_bytes();
        let ((a, b2), (b, a2)) = (sync_channel(4), sync_channel(4));
        let bad = g.r(5) == 0;
        let left = if g.r(4) == 0 { g.r(12) as i64 } else { i64::MAX };
        let mut sender = End { to: a, from: a2, left, spoil: if bad { 1 + g.r(8) as i64 } else { -1 }, sent: 0 };
        let mut getter = End { to: b, from: b2, left: i64::MAX, spoil: -1, sent: 0 };
        let n2 = new.clone();
        let t = std::thread::spawn(move || { let r = send(&mut sender, &n2, &want); (r.is_ok(), sender.sent) });
        let p = dir.join("out");
        let mut f = File::options().read(true).write(true).create(true).truncate(true).open(&p).unwrap();
        let r = recv(&mut getter, &old, &part, &mut f, &want, new.len() as u64, &mut |_, _| {});
        drop(getter);
        let (_, s) = t.join().unwrap();
        match r {
            Ok(_) => { whole += 1; assert!(std::fs::read(&p).unwrap() == new, "case {c}: says it is right, but it is not"); if !bad && left == i64::MAX { size += new.len() as u64; sent += s; } }
            Err(_) => { assert!(bad || left != i64::MAX, "case {c}: failed over a good line"); if bad { spoiled += 1; } else { cut += 1; } }
        }
    }
    std::fs::remove_dir_all(&dir).unwrap();
    println!("{cases} cases: {whole} exact, {cut} cut short, {spoiled} refused because of a wrong bit; over good lines {sent} bytes sent for {size}");
}
