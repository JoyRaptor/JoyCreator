//! Sends one file to a device that may hold an older version of it, and only what is new in it travels.
//!
//! 1. The sender lists its large pieces (about 256 KB) while the receiver looks through what it has. 2. The receiver answers
//! which it lacks, with fingerprints of small crumbs (1 KB; larger when gigabytes changed) of the places that changed. 3. The
//! sender sends only what is missing. 4. The receiver builds the file in a separate place, checks each piece as it comes, asks
//! again for bad ones, then reads everything back and checks the whole. Files are never held in memory.
//!
//! Tested as a program of its own (`../zoom-test`): 60,000 made-up changes with damage and cut lines, and 4 GB between a PC and
//! a phone.
use crate::core::Hash;
use std::collections::HashMap;
use std::fs::File;
use std::io::{self, Read, Seek, SeekFrom, Write};

type R<T> = io::Result<T>;
fn bad(s: &str) -> io::Error { io::Error::new(io::ErrorKind::InvalidData, s) }

/// Carries messages in order, both ways, to one partner. Fails when the line is cut.
pub trait Pipe {
    /// Sends a message of any length.
    fn put(&mut self, b: &[u8]) -> R<()>;
    /// Waits for the next one.
    fn get(&mut self) -> R<Vec<u8>>;
}
/// Something to read from at any place.
pub trait Src {
    /// Length in bytes.
    fn size(&self) -> u64;
    /// Fills `b` from there.
    fn at(&self, off: u64, b: &mut [u8]) -> R<()>;
    /// Nobody saved over it since it was opened. Otherwise what was read may be half old and half new.
    fn steady(&self) -> bool { true }
}
impl Src for Vec<u8> {
    fn size(&self) -> u64 { self.len() as u64 }
    fn at(&self, off: u64, b: &mut [u8]) -> R<()> {
        let o = off as usize;
        b.copy_from_slice(self.get(o..o + b.len()).ok_or_else(|| bad("read past the end"))?);
        Ok(())
    }
}
/// A file on the disk.
pub struct OnDisk(File, u64, Option<std::time::SystemTime>);
impl OnDisk {
    /// From an open file.
    pub fn new(f: File) -> R<OnDisk> { let m = f.metadata()?; Ok(OnDisk(f, m.len(), m.modified().ok())) }
}
impl Src for OnDisk {
    fn size(&self) -> u64 { self.1 }
    fn steady(&self) -> bool { self.0.metadata().is_ok_and(|m| m.len() == self.1 && m.modified().ok() == self.2) }
    #[cfg(unix)]
    fn at(&self, off: u64, b: &mut [u8]) -> R<()> { std::os::unix::fs::FileExt::read_exact_at(&self.0, b, off) }
    #[cfg(windows)]
    fn at(&self, mut off: u64, mut b: &mut [u8]) -> R<()> {
        while !b.is_empty() {
            let n = std::os::windows::fs::FileExt::seek_read(&self.0, b, off)?;
            if n == 0 { return Err(bad("the file became shorter")); }
            off += n as u64;
            b = &mut b[n..];
        }
        Ok(())
    }
}

// ---------- cutting ----------
fn next(s: &mut u64) -> u64 {
    *s = s.wrapping_add(0x9E3779B97F4A7C15);
    let mut z = *s;
    z = (z ^ (z >> 30)).wrapping_mul(0xBF58476D1CE4E5B9);
    z = (z ^ (z >> 27)).wrapping_mul(0x94D049BB133111EB);
    z ^ (z >> 31)
}
fn gear() -> [u64; 256] { let mut g = [0; 256]; let mut s = 0x9E3779B97F4A7C15u64; for x in g.iter_mut() { *x = next(&mut s); } g }
#[derive(Clone, Copy)]
struct Knife(usize);
impl Knife {
    fn max(self) -> usize { self.0 * 4 }
    /// Length of the first piece of `d`, which holds at least `max` bytes or reaches the end.
    fn first(self, d: &[u8], g: &[u64; 256]) -> usize {
        let avg = self.0;
        let bits = avg.trailing_zeros();
        let (hard, easy) = (!0u64 << (64 - bits - 1), !0u64 << (64 - bits + 1));
        let end = (avg * 4).min(d.len());
        let mut i = (avg / 4).min(end);
        let mut f = 0u64;
        while i < end {
            f = (f << 1).wrapping_add(g[d[i] as usize]);
            let m = if i < avg { hard } else { easy };
            i += 1;
            if f & m == 0 { break; }
        }
        i
    }
}
/// Walks `n` bytes of `s` from `from`, handing over each piece with its place.
fn cut(s: &dyn Src, from: u64, n: u64, k: Knife, g: &[u64; 256], mut f: impl FnMut(u64, &[u8]) -> R<()>) -> R<()> {
    let mut buf = vec![0u8; (k.max() * 2).max(4 << 20).min((n as usize).max(1))];
    let (mut a, mut b, mut read, mut off) = (0usize, 0usize, 0u64, from);
    loop {
        if b - a < k.max() && read < n {
            buf.copy_within(a..b, 0);
            b -= a;
            a = 0;
            let want = ((n - read) as usize).min(buf.len() - b);
            s.at(from + read, &mut buf[b..b + want])?;
            read += want as u64;
            b += want;
        }
        if a == b { return Ok(()); }
        let l = k.first(&buf[a..b], g);
        f(off, &buf[a..a + l])?;
        a += l;
        off += l as u64;
    }
}
const COARSE: usize = 256 * 1024;
type H16 = [u8; 16];
type H8 = [u8; 8];
fn h16(b: &[u8]) -> H16 { let mut o = [0; 16]; o.copy_from_slice(&blake3::hash(b).as_bytes()[..16]); o }
fn h8(b: &[u8]) -> H8 { let mut o = [0; 8]; o.copy_from_slice(&blake3::hash(b).as_bytes()[..8]); o }

fn vput(o: &mut Vec<u8>, mut v: u64) { while v > 127 { o.push(v as u8 | 128); v >>= 7; } o.push(v as u8); }
fn vget(b: &[u8], p: &mut usize) -> R<u64> {
    let (mut v, mut s) = (0u64, 0);
    loop {
        let c = *b.get(*p).ok_or_else(|| bad("short message"))?;
        *p += 1;
        v |= ((c & 127) as u64) << s;
        if c < 128 { return Ok(v); }
        s += 7;
        if s > 63 { return Err(bad("bad number")); }
    }
}
fn take<'a>(b: &'a [u8], p: &mut usize, n: usize) -> R<&'a [u8]> {
    let r = b.get(*p..p.checked_add(n).ok_or_else(|| bad("bad length"))?).ok_or_else(|| bad("short message"))?;
    *p += n;
    Ok(r)
}
fn bit(b: &[u8], i: usize) -> bool { b[i / 8] >> (i % 8) & 1 == 1 }
fn set(b: &mut [u8], i: usize) { b[i / 8] |= 1 << (i % 8); }


/// Sends `new`, which must have the fingerprint `want`. True if the other side has it, whole and checked; false if it is not (or no
/// longer) that file.
pub fn send(w: &mut dyn Pipe, new: &dyn Src, want: &Hash) -> R<bool> {
    let g = &gear();
    let size = new.size();
    let mut m = vec![];
    vput(&mut m, size);
    w.put(&m)?; // so that the other side can start looking through its own file now
    let (mut hs, mut list, mut m) = (blake3::Hasher::new(), Vec::new(), Vec::new());
    cut(new, 0, size, Knife(COARSE), g, |off, b| {
        hs.update(b);
        vput(&mut m, b.len() as u64);
        m.extend_from_slice(&h16(b));
        list.push((off, b.len()));
        Ok(())
    })?;
    if hs.finalize().as_bytes() != want { w.put(b"")?; return Ok(false); }
    m.insert(0, 1);
    w.put(&m)?;
    let a = w.get()?;
    let nb = list.len().div_ceil(8);
    if a.len() < 1 + nb { return Err(bad("short answer")); }
    let (fine, wanted) = (1usize << a[0].min(20), &a[1..1 + nb]);
    let mut crumbs: HashMap<H8, u32> = HashMap::new();
    for (i, c) in a[1 + nb..].chunks_exact(8).enumerate() { let mut k = [0; 8]; k.copy_from_slice(c); crumbs.entry(k).or_insert(i as u32); }
    let mut p = Vec::new();
    for (i, &(off, n)) in list.iter().enumerate() {
        if !bit(wanted, i) { continue; }
        p.resize(n, 0);
        new.at(off, &mut p)?;
        // the recipe for this piece: "take K crumbs from number I" or "here are N new bytes"
        let mut o = Vec::new();
        if !crumbs.is_empty() {
            let (mut run, mut lit, mut q) = ((0u64, 0u64), (0usize, 0usize), 0);
            while q < n {
                let f = Knife(fine).first(&p[q..], g);
                if let Some(&k) = crumbs.get(&h8(&p[q..q + f])) {
                    if lit.1 > 0 { vput(&mut o, (lit.1 as u64) << 1 | 1); o.extend_from_slice(&p[lit.0..lit.0 + lit.1]); lit.1 = 0; }
                    if run.1 > 0 && run.0 + run.1 == k as u64 { run.1 += 1 } else {
                        if run.1 > 0 { vput(&mut o, run.1 << 1); vput(&mut o, run.0); }
                        run = (k as u64, 1);
                    }
                } else {
                    if run.1 > 0 { vput(&mut o, run.1 << 1); vput(&mut o, run.0); run.1 = 0; }
                    if lit.1 == 0 { lit.0 = q; }
                    lit.1 += f;
                }
                q += f;
            }
            if run.1 > 0 { vput(&mut o, run.1 << 1); vput(&mut o, run.0); }
            if lit.1 > 0 { vput(&mut o, (lit.1 as u64) << 1 | 1); o.extend_from_slice(&p[lit.0..lit.0 + lit.1]); }
        } else {
            vput(&mut o, (n as u64) << 1 | 1);
            o.extend_from_slice(&p);
        }
        w.put(&o)?;
    }
    loop { // whatever arrived damaged is asked for again, piece by piece
        let again = w.get()?;
        if again.is_empty() { break; }
        if again.len() != nb { return Err(bad("bad request")); }
        for (i, &(off, n)) in list.iter().enumerate() { if bit(&again, i) { p.resize(n, 0); new.at(off, &mut p)?; w.put(&p)?; } }
    }
    w.put(&[new.steady() as u8])?;
    Ok(w.get()? == b"Y")
}

/// Follows the recipe for one piece of `n` bytes.
fn cook(o: &[u8], n: usize, old: &dyn Src, crumbs: &[(u64, u32)]) -> R<Vec<u8>> {
    let (mut p, mut b) = (0, Vec::with_capacity(n));
    while p < o.len() {
        let t = vget(o, &mut p)?;
        if t & 1 == 1 { b.extend_from_slice(take(o, &mut p, (t >> 1) as usize)?); continue; }
        let (mut k, end) = { let k = vget(o, &mut p)?; (k, k.saturating_add(t >> 1)) };
        while k < end { // neighbouring crumbs are read in one go
            let &(q, f) = crumbs.get(k as usize).ok_or_else(|| bad("no such crumb"))?;
            let mut l = f as usize;
            k += 1;
            while k < end { match crumbs.get(k as usize) { Some(&(q2, f2)) if q2 == q + l as u64 && b.len() + l <= n => { l += f2 as usize; k += 1; } _ => break } }
            if b.len() + l > n { return Err(bad("piece too long")); }
            let s = b.len();
            b.resize(s + l, 0);
            old.at(q, &mut b[s..])?;
        }
    }
    if b.len() != n { return Err(bad("piece has the wrong length")); }
    Ok(b)
}
/// How it went.
#[derive(Default, Debug)]
pub struct Told {
    /// Pieces that came damaged and were sent again.
    pub repaired: usize,
    /// Pieces that were still there from an interrupted try.
    pub resumed: usize,
    /// Bytes that travelled for the contents.
    pub travelled: u64,
}

/// Builds the file in `out` from `old`, from `part` (what an interrupted try left) and from what is sent. Complete, checked and flushed
/// when Ok. `step` is told how many bytes of the file stand.
pub fn recv(w: &mut dyn Pipe, old: &dyn Src, part: &dyn Src, out: &mut File, want: &Hash, long: u64, step: &mut dyn FnMut(u64, u64)) -> R<Told> {
    let g = &gear();
    let mut told = Told::default();
    let m = w.get()?;
    let size = vget(&m, &mut 0)?;
    if size != long { return Err(bad("it has another length than was said")); }
    // what do I have already?
    let mut have: HashMap<H16, (bool, u64)> = HashMap::new();
    let mut spans = vec![];
    let k = Knife(COARSE);
    cut(old, 0, old.size(), k, g, |off, b| { let h = h16(b); have.insert(h, (false, off)); spans.push((off, b.len() as u64, h)); Ok(()) })?;
    cut(part, 0, part.size(), k, g, |off, b| { have.entry(h16(b)).or_insert((true, off)); Ok(()) })?;
    // what does the new file consist of?
    let m = w.get()?;
    let Some(lm) = m.get(1..) else { return Err(bad("it is not that file any more")) };
    let (mut p, mut list, mut sum) = (0, vec![], 0u64);
    while p < lm.len() {
        let n = vget(lm, &mut p)?;
        if n as usize > k.max() || n == 0 { return Err(bad("piece size")); }
        let mut h: H16 = [0; 16];
        h.copy_from_slice(take(lm, &mut p, 16)?);
        list.push((n as usize, h));
        sum += n;
        if sum > size { return Err(bad("sizes do not add up")); }
    }
    if sum != size { return Err(bad("sizes do not add up")); }
    let mut lacks = vec![0u8; list.len().div_ceil(8)];
    let mut coming = HashMap::new();
    for (i, (_, h)) in list.iter().enumerate() {
        match have.get(h) { Some((true, _)) => told.resumed += 1, Some(_) => {} None => if coming.insert(*h, ()).is_none() { set(&mut lacks, i) } }
    }
    let mut crumbs: Vec<(u64, u32)> = vec![];
    let mut answer = vec![10u8];
    answer.extend_from_slice(&lacks);
    if !coming.is_empty() {
        let theirs: HashMap<H16, ()> = list.iter().map(|x| (x.1, ())).collect();
        let changed: u64 = spans.iter().filter(|s| !theirs.contains_key(&s.2)).map(|s| s.1).sum();
        while changed >> answer[0] > 262_144 { answer[0] += 2; } // the list of crumbs stays below about 2 MB
        let fine = 1usize << answer[0];
        for (off, n, h) in &spans {
            if !theirs.contains_key(h) { cut(old, *off, *n, Knife(fine), g, |q, b| { crumbs.push((q, b.len() as u32)); answer.extend_from_slice(&h8(b)); Ok(()) })?; }
        }
    }
    drop(spans);
    w.put(&answer)?;
    // build
    out.seek(SeekFrom::Start(0))?;
    let mut done: HashMap<H16, u64> = HashMap::new();
    let (mut pos, mut wrong, mut any) = (0u64, vec![0u8; lacks.len()], false);
    for (i, &(n, h)) in list.iter().enumerate() {
        let mut b = if bit(&lacks, i) { let o = w.get()?; told.travelled += o.len() as u64; cook(&o, n, old, &crumbs).unwrap_or_default() } else {
            let mut b = vec![0; n];
            if let Some(&(from_part, q)) = have.get(&h) { if from_part { part.at(q, &mut b) } else { old.at(q, &mut b) }.unwrap_or(()) } else {
                let q = *done.get(&h).ok_or_else(|| bad("piece missing"))?; // the same piece came earlier in this file
                out.seek(SeekFrom::Start(q))?;
                out.read_exact(&mut b)?;
                out.seek(SeekFrom::Start(pos))?;
            }
            b
        };
        if b.len() != n || h16(&b) != h { set(&mut wrong, i); any = true; told.repaired += 1; b = vec![0; n]; } // damaged, or my own file changed under me
        done.entry(h).or_insert(pos);
        out.write_all(&b)?;
        pos += n as u64;
        step(pos, size);
    }
    for round in 0.. {
        if !any { w.put(&[])?; break; }
        if round == 3 { return Err(bad("wrong three times; is the file being changed over there?")); }
        w.put(&wrong)?;
        any = false;
        let mut at = 0u64;
        for (i, &(n, h)) in list.iter().enumerate() {
            if bit(&wrong, i) {
                let b = w.get()?;
                told.travelled += b.len() as u64;
                if b.len() == n && h16(&b) == h { out.seek(SeekFrom::Start(at))?; out.write_all(&b)?; wrong[i / 8] &= !(1 << (i % 8)); } else { any = true; }
            }
            at += n as u64;
        }
    }
    let steady = w.get()? == [1];
    out.set_len(pos)?;
    // the proof: read back what was really written, all of it
    out.seek(SeekFrom::Start(0))?;
    let (mut hs, mut buf, mut left) = (blake3::Hasher::new(), vec![0; 1 << 20], pos);
    while left > 0 { let k = left.min(buf.len() as u64) as usize; out.read_exact(&mut buf[..k])?; hs.update(&buf[..k]); left -= k as u64; }
    let ok = steady && pos == size && hs.finalize().as_bytes() == want;
    if ok { out.sync_all()?; }
    w.put(if ok { b"Y" } else { b"N" })?;
    if !steady { return Err(bad("it was saved over there while it was being sent, so this may be a mixture; send again")); }
    if ok { Ok(told) } else { Err(bad("the whole is wrong")) }
}
