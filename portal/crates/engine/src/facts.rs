//! What tells two versions of a file apart, for any kind of file (contract: `folder_apart`). A person who has to choose
//! between two files of the same name must never see two that look alike: how long a song is, how large a picture, which
//! setting of a project was changed, and for all others how much of them is the same.
//!
//! Only headers are read here, by hand and with every length checked: these files may come from anywhere. What cannot be
//! read is left out, never guessed.

use std::{
    fs::File,
    io::{BufReader, Read, Seek, SeekFrom},
    path::Path,
};

use serde_json::{Map, Value, json};

/// Files longer than this are not compared byte by byte: the person waits for the answer.
const LONGEST: u64 = 512 << 20;
/// No list inside a file is read when it is larger than this.
const LIST: u64 = 32 << 20;
/// At most this many changes are told one by one.
const MOST: usize = 60;

/// What a header says. `core` is where the sound or picture itself lies, without its labels.
#[derive(Default)]
struct Facts {
    long_ms: Option<u64>,
    kbps: Option<u64>,
    hz: Option<u64>,
    channels: Option<u64>,
    wide: Option<u64>,
    high: Option<u64>,
    fps: Option<f64>,
    core: Option<(u64, u64)>,
}

struct Src {
    file: File,
    size: u64,
}

impl Src {
    fn open(path: &Path) -> Option<Src> {
        let file = File::open(path).ok()?;
        let size = file.metadata().ok()?.len();
        Some(Src { file, size })
    }
    /// `n` bytes from `at`, or nothing.
    fn get(&mut self, at: u64, n: u64) -> Option<Vec<u8>> {
        if n > LIST || at.checked_add(n)? > self.size {
            return None;
        }
        self.file.seek(SeekFrom::Start(at)).ok()?;
        let mut out = vec![0; n as usize];
        self.file.read_exact(&mut out).ok()?;
        Some(out)
    }
    /// As many as there are, up to `n`.
    fn some(&mut self, at: u64, n: u64) -> Option<Vec<u8>> {
        self.get(at, n.min(self.size.checked_sub(at)?))
    }
}

fn be(b: &[u8], at: usize, n: usize) -> Option<u64> {
    Some(b.get(at..at.checked_add(n)?)?.iter().fold(0, |v, x| v << 8 | u64::from(*x)))
}

fn le(b: &[u8], at: usize, n: usize) -> Option<u64> {
    Some(b.get(at..at.checked_add(n)?)?.iter().rev().fold(0, |v, x| v << 8 | u64::from(*x)))
}

fn read(s: &mut Src) -> Option<Facts> {
    let h = s.some(0, 64)?;
    let is = |at: usize, w: &[u8]| h.get(at..at + w.len()) == Some(w);
    let mut f = if is(0, b"RIFF") && is(8, b"WAVE") {
        wav(s)
    } else if is(0, b"FORM") && (is(8, b"AIFF") || is(8, b"AIFC")) {
        aiff(s)
    } else if is(0, b"fLaC") {
        flac(s, 0)
    } else if is(0, b"OggS") {
        ogg(s)
    } else if is(4, b"ftyp") && [&b"heic"[..], b"heix", b"mif1", b"avif", b"msf1"].iter().any(|w| is(8, w)) {
        still(s)
    } else if is(4, b"ftyp") || is(4, b"moov") || is(4, b"mdat") || is(4, b"wide") {
        film(s)
    } else if is(0, &[0x1a, 0x45, 0xdf, 0xa3]) {
        matroska(s)
    } else if is(0, b"\x89PNG") {
        Some(size(be(&h, 16, 4)?, be(&h, 20, 4)?))
    } else if is(0, b"GIF8") {
        Some(size(le(&h, 6, 2)?, le(&h, 8, 2)?))
    } else if is(0, b"BM") {
        Some(size(le(&h, 18, 4)?, u64::from((le(&h, 22, 4)? as u32 as i32).unsigned_abs())))
    } else if is(0, b"8BPS") {
        Some(size(be(&h, 18, 4)?, be(&h, 14, 4)?))
    } else if is(0, b"RIFF") && is(8, b"WEBP") {
        webp(&h)
    } else if is(0, &[0xff, 0xd8]) {
        jpeg(s)
    } else {
        mp3(s)
    }?;
    if f.kbps.is_none()
        && let (Some(ms), Some((a, b))) = (f.long_ms.filter(|ms| *ms > 0), f.core.or(Some((0, s.size))))
    {
        f.kbps = Some((b - a) * 8 / ms);
    }
    Some(f)
}

fn size(wide: u64, high: u64) -> Facts {
    Facts { wide: Some(wide), high: Some(high), ..Facts::default() }
}

fn webp(h: &[u8]) -> Option<Facts> {
    Some(match h.get(12..16)? {
        b"VP8X" => size(le(h, 24, 3)? + 1, le(h, 27, 3)? + 1),
        b"VP8L" => {
            let v = le(h, 21, 4)?;
            size((v & 0x3fff) + 1, (v >> 14 & 0x3fff) + 1)
        }
        _ => size(le(h, 26, 2)? & 0x3fff, le(h, 28, 2)? & 0x3fff),
    })
}

/// The picture itself begins at the first table after the labels.
fn jpeg(s: &mut Src) -> Option<Facts> {
    let (mut at, mut core, mut out) = (2, None, None);
    for _ in 0..2000 {
        let h = s.get(at, 4)?;
        if h[0] != 0xff {
            return None;
        }
        let long = be(&h, 2, 2)?;
        match h[1] {
            0xff => {
                at += 1;
                continue;
            }
            0xe0..=0xef | 0xfe => {}
            m => {
                core = core.or(Some(at));
                if matches!(m, 0xc0..=0xcf) && !matches!(m, 0xc4 | 0xc8 | 0xcc) {
                    let b = s.get(at + 5, 4)?;
                    out = Some(size(be(&b, 2, 2)?, be(&b, 0, 2)?));
                }
                if m == 0xda {
                    break;
                }
            }
        }
        at += 2 + long;
    }
    out.map(|f: Facts| Facts { core: core.map(|c| (c, s.size)), ..f })
}

fn wav(s: &mut Src) -> Option<Facts> {
    let (mut at, mut f, mut rate) = (12, Facts::default(), 0);
    while let Some(h) = s.get(at, 8) {
        let long = le(&h, 4, 4)?;
        match &h[..4] {
            b"fmt " => {
                let b = s.get(at + 8, 16)?;
                f.channels = le(&b, 2, 2);
                f.hz = le(&b, 4, 4);
                rate = le(&b, 8, 4)?;
            }
            b"data" => {
                // An unfinished recording says nothing or too much.
                let end = (at + 8 + long).min(s.size);
                f.core = Some((at + 8, end));
                f.long_ms = ((end - at - 8) * 1000).checked_div(rate);
                f.kbps = Some(rate * 8 / 1000);
                return Some(f);
            }
            _ => {}
        }
        at = at.checked_add(8 + long + long % 2)?;
    }
    None
}

fn aiff(s: &mut Src) -> Option<Facts> {
    let (mut at, mut f) = (12, Facts::default());
    while let Some(h) = s.get(at, 8) {
        let long = be(&h, 4, 4)?;
        if &h[..4] == b"COMM" {
            let b = s.get(at + 8, 18)?;
            let shift = 16446_u64.checked_sub(be(&b, 8, 2)? & 0x7fff)?;
            let hz = be(&b, 10, 8)?.checked_shr(shift as u32)?;
            f.channels = be(&b, 0, 2);
            f.hz = Some(hz);
            f.long_ms = (be(&b, 2, 4)? * 1000).checked_div(hz);
        } else if &h[..4] == b"SSND" {
            f.core = Some((at + 8, (at + 8 + long).min(s.size)));
        }
        at = at.checked_add(8 + long + long % 2)?;
    }
    f.hz.map(|_| f)
}

fn flac(s: &mut Src, from: u64) -> Option<Facts> {
    let b = s.get(from + 8, 34)?;
    let hz = be(&b, 10, 3)? >> 4;
    let all = be(&b, 13, 5)? & 0xf_ffff_ffff;
    let mut at = from + 4;
    for _ in 0..1000 {
        let h = s.get(at, 4)?;
        at += 4 + be(&h, 1, 3)?;
        if h[0] & 0x80 != 0 {
            break;
        }
    }
    let long = (all * 1000).checked_div(hz).filter(|ms| *ms > 0);
    Some(Facts { long_ms: long, hz: Some(hz), channels: Some(u64::from(b[12] >> 1 & 7) + 1), core: (at <= s.size).then_some((at, s.size)), ..Facts::default() })
}

fn ogg(s: &mut Src) -> Option<Facts> {
    let h = s.some(0, 256)?;
    let find = |w: &[u8]| h.windows(w.len()).position(|x| x == w);
    let (hz, channels, clock, skip) = if let Some(p) = find(b"OpusHead") {
        (48000, u64::from(*h.get(p + 9)?), 48000, le(&h, p + 10, 2)?)
    } else {
        let p = find(b"\x01vorbis")?;
        let hz = le(&h, p + 12, 4)?;
        (hz, u64::from(*h.get(p + 11)?), hz, 0)
    };
    let from = s.size.saturating_sub(128 << 10);
    let tail = s.some(from, 128 << 10)?;
    let last = tail.windows(4).rposition(|x| x == b"OggS").and_then(|p| le(&tail, p + 6, 8)).filter(|n| *n < 1 << 48);
    let long = last.and_then(|n| (n.saturating_sub(skip) * 1000).checked_div(clock));
    Some(Facts { long_ms: long, hz: Some(hz), channels: Some(channels), ..Facts::default() })
}

const V1: [u64; 15] = [0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320];
const V2: [u64; 15] = [0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160];

/// One frame's head of layer 3: (kbps, hz, samples in a frame, one channel, length).
fn frame(b: &[u8]) -> Option<(u64, u64, u64, bool, u64)> {
    let v = be(b, 0, 4)?;
    let (kind, layer, rate, hz) = (v >> 19 & 3, v >> 17 & 3, (v >> 12 & 15) as usize, v >> 10 & 3);
    if v >> 21 != 0x7ff || kind == 1 || layer != 1 || rate == 0 || rate == 15 || hz == 3 {
        return None;
    }
    let one = kind == 3;
    let kbps = if one { V1[rate] } else { V2[rate] };
    let hz = [44100, 48000, 32000][hz as usize] / [4, 1, 2, 1][kind as usize];
    let samples = if one { 1152 } else { 576 };
    Some((kbps, hz, samples, v >> 6 & 3 == 3, samples / 8 * kbps * 1000 / hz + (v >> 9 & 1)))
}

fn mp3(s: &mut Src) -> Option<Facts> {
    let h = s.get(0, 10)?;
    let labels = if &h[..3] == b"ID3" { h[6..10].iter().fold(0, |v, x| v << 7 | u64::from(x & 0x7f)) + 10 } else { 0 };
    let b = s.some(labels, 16 << 10)?;
    if b.starts_with(b"fLaC") {
        return flac(s, labels);
    }
    // The next frame has to begin where this one ends, or it is not sound at all.
    let start = (0..b.len().saturating_sub(4)).find(|i| frame(&b[*i..]).is_some_and(|f| b.get(i + f.4 as usize..).is_none_or(|n| n.len() < 4 || frame(n).is_some())))?;
    // Without labels it has to begin at once: chance finds such a head in many files.
    if labels == 0 && start > 0 {
        return None;
    }
    let (kbps, hz, samples, mono, _) = frame(&b[start..])?;
    let from = labels + start as u64;
    let end = if s.get(s.size.checked_sub(128)?, 3).as_deref() == Some(b"TAG") { s.size - 128 } else { s.size };
    let head = b.get(start..(start + 200).min(b.len()))?;
    let told = |w: &[u8]| head.windows(4).position(|x| x == w);
    let frames = told(b"Xing").or(told(b"Info")).filter(|p| head.get(p + 7).is_some_and(|f| f & 1 == 1)).and_then(|p| be(head, p + 8, 4));
    let frames = frames.or_else(|| told(b"VBRI").and_then(|p| be(head, p + 14, 4))).filter(|n| *n > 0);
    let long = frames.map_or_else(|| (end - from) * 8 / kbps, |n| n * samples * 1000 / hz);
    Some(Facts { long_ms: Some(long), kbps: frames.is_none().then_some(kbps), hz: Some(hz), channels: Some(if mono { 1 } else { 2 }), core: Some((from, end)), ..Facts::default() })
}

/// The boxes of a film in `b`: (name, what is in it).
fn boxes(b: &[u8]) -> Vec<(&[u8], &[u8])> {
    let (mut at, mut out) = (0, vec![]);
    while let (Some(n), Some(name)) = (be(b, at, 4), b.get(at + 4..at + 8)) {
        let (head, n) = if n == 1 { (16, be(b, at + 8, 8).unwrap_or(0)) } else { (8, if n == 0 { (b.len() - at) as u64 } else { n }) };
        let Some(inner) = usize::try_from(n).ok().and_then(|n| b.get(at + head..at.checked_add(n)?)) else { break };
        out.push((name, inner));
        at += head + inner.len();
    }
    out
}

fn within<'a>(b: &'a [u8], way: &[&[u8]]) -> Option<&'a [u8]> {
    way.iter().try_fold(b, |b, w| boxes(b).into_iter().find(|x| x.0 == *w).map(|x| x.1))
}

/// The whole of the first box of that name, and where its inside lies.
fn top(s: &mut Src, name: &[u8]) -> Option<(u64, u64)> {
    let mut at = 0;
    for _ in 0..4000 {
        let h = s.some(at, 16)?;
        let n = be(&h, 0, 4)?;
        let (head, n) = if n == 1 { (16, be(&h, 8, 8)?) } else { (8, if n == 0 { s.size - at } else { n }) };
        if n < head {
            return None;
        }
        if h.get(4..8)? == name {
            return Some((at + head, at.checked_add(n)?.min(s.size)));
        }
        at = at.checked_add(n)?;
    }
    None
}

/// Clock and length, as `mvhd` and `mdhd` have them.
fn clock(b: &[u8]) -> Option<(u64, u64)> {
    let (at, n) = if b.first()? == &1 { (20, 8) } else { (12, 4) };
    Some((be(b, at, 4)?, be(b, at + 4, n)?))
}

fn film(s: &mut Src) -> Option<Facts> {
    let (from, end) = top(s, b"moov")?;
    let b = s.get(from, end - from)?;
    let mut f = Facts { core: top(s, b"mdat"), ..Facts::default() };
    let (tick, long) = clock(within(&b, &[b"mvhd"])?)?;
    f.long_ms = long.checked_mul(1000)?.checked_div(tick).filter(|ms| *ms > 0);
    for (_, t) in boxes(&b).into_iter().filter(|x| x.0 == b"trak") {
        let kind = within(t, &[b"mdia", b"hdlr"]).and_then(|h| h.get(8..12));
        let list = within(t, &[b"mdia", b"minf", b"stbl"]).unwrap_or_default();
        if kind == Some(b"vide") && f.wide.is_none() {
            let h = within(t, &[b"tkhd"])?;
            let n = h.len().checked_sub(8)?;
            let (w, t2) = (be(h, n, 2)?, be(h, n + 4, 2)?);
            // Held upright: the picture is turned by the matrix in front of its size.
            let turned = n >= 36 && be(h, n - 36, 4)? == 0 && be(h, n - 32, 4)? != 0;
            (f.wide, f.high) = if turned { (Some(t2), Some(w)) } else { (Some(w), Some(t2)) };
            let frames = within(list, &[b"stsz"]).and_then(|z| be(z, 8, 4));
            let at = within(t, &[b"mdia", b"mdhd"]).and_then(clock);
            if let (Some(n), Some((tick, long))) = (frames, at)
                && long > 0
            {
                f.fps = Some((n as f64 * tick as f64 / long as f64 * 10.0).round() / 10.0);
            }
        } else if kind == Some(b"soun") && f.hz.is_none() {
            let d = within(list, &[b"stsd"]).unwrap_or_default();
            f.channels = be(d, 32, 2);
            f.hz = within(t, &[b"mdia", b"mdhd"]).and_then(clock).map(|c| c.0);
        }
    }
    Some(f)
}

/// A photo of the film's family: the largest size it names is its own, the others are its tiles and its small picture.
fn still(s: &mut Src) -> Option<Facts> {
    let (from, end) = top(s, b"meta")?;
    let b = s.get(from, end - from)?;
    let all = within(b.get(4..)?, &[b"iprp", b"ipco"])?;
    let sizes = boxes(all).into_iter().filter(|x| x.0 == b"ispe").filter_map(|x| Some((be(x.1, 4, 4)?, be(x.1, 8, 4)?)));
    sizes.max_by_key(|s| s.0 * s.1).map(|(w, h)| size(w, h))
}

/// One element: (name, where its inside begins, how long it is; `None` when that is not known yet).
fn element(b: &[u8], at: usize) -> Option<(u64, usize, Option<u64>)> {
    let n = b.get(at)?.leading_zeros() as usize + 1;
    let m = b.get(at + n)?.leading_zeros() as usize + 1;
    if n > 4 || m > 8 {
        return None;
    }
    let raw = be(b, at + n, m)?;
    let all = (1_u64 << (7 * m)) - 1;
    let long = raw & all;
    Some((be(b, at, n)?, at + n + m, (long != all).then_some(long)))
}

fn matroska(s: &mut Src) -> Option<Facts> {
    let b = s.some(0, 1 << 20)?;
    let (mut f, mut at, mut tick, mut long) = (Facts::default(), 0, 1_000_000_u64, 0.0);
    let float = |b: &[u8]| match b.len() {
        4 => Some(f64::from(f32::from_bits(be(b, 0, 4)? as u32))),
        8 => Some(f64::from_bits(be(b, 0, 8)?)),
        _ => None,
    };
    for _ in 0..20_000 {
        let Some((name, inner, n)) = element(&b, at) else { break };
        match name {
            // What holds others is walked into; the sound and pictures begin at the cluster.
            0x1853_8067 | 0x1549_a966 | 0x1654_ae6b | 0xae | 0xe0 | 0xe1 => {
                at = inner;
                continue;
            }
            0x1f43_b675 => break,
            _ => {}
        }
        let Some(end) = n.and_then(|n| usize::try_from(n).ok()).and_then(|n| inner.checked_add(n)) else { break };
        let v = b.get(inner..end).unwrap_or_default();
        let whole = || be(v, 0, v.len().min(8)).filter(|_| !v.is_empty());
        match name {
            0x2a_d7b1 => tick = whole().unwrap_or(tick),
            0x4489 => long = float(v).unwrap_or(0.0),
            0xb0 => f.wide = f.wide.or_else(whole),
            0xba => f.high = f.high.or_else(whole),
            0xb5 => f.hz = f.hz.or_else(|| float(v).map(|x| x as u64)),
            0x9f => f.channels = f.channels.or_else(whole),
            _ => {}
        }
        at = end;
    }
    f.long_ms = Some((long * tick as f64 / 1e6) as u64).filter(|ms| *ms > 0);
    (f.long_ms.is_some() || f.wide.is_some()).then_some(f)
}

/// How many bytes are the same from the front and from the back: `None` when they are too long to look through.
fn shared(a: (&Path, u64, u64), b: (&Path, u64, u64)) -> Option<(u64, u64)> {
    let (la, lb) = (a.2.checked_sub(a.1)?, b.2.checked_sub(b.1)?);
    let least = la.min(lb);
    if la.max(lb) > LONGEST {
        return None;
    }
    let (mut fa, mut fb) = (BufReader::with_capacity(1 << 16, File::open(a.0).ok()?), BufReader::with_capacity(1 << 16, File::open(b.0).ok()?));
    let (mut x, mut y) = (vec![0; 1 << 18], vec![0; 1 << 18]);
    let mut front = 0;
    fa.seek(SeekFrom::Start(a.1)).ok()?;
    fb.seek(SeekFrom::Start(b.1)).ok()?;
    while front < least {
        let n = (least - front).min(1 << 18) as usize;
        fa.read_exact(&mut x[..n]).ok()?;
        fb.read_exact(&mut y[..n]).ok()?;
        if let Some(p) = x[..n].iter().zip(&y[..n]).position(|(p, q)| p != q) {
            front += p as u64;
            break;
        }
        front += n as u64;
    }
    let mut back = 0;
    while back < least - front {
        let n = (least - front - back).min(1 << 18);
        fa.seek(SeekFrom::Start(a.2 - back - n)).ok()?;
        fb.seek(SeekFrom::Start(b.2 - back - n)).ok()?;
        let n = n as usize;
        fa.read_exact(&mut x[..n]).ok()?;
        fb.read_exact(&mut y[..n]).ok()?;
        if let Some(p) = x[..n].iter().rev().zip(y[..n].iter().rev()).position(|(p, q)| p != q) {
            back += p as u64;
            break;
        }
        back += n as u64;
    }
    Some((front, back))
}

/// What lies in a packed file: name, length, checksum, how and where it is packed.
struct Item {
    name: String,
    size: u64,
    sum: u64,
    way: u64,
    packed: u64,
    at: u64,
}

fn packed(s: &mut Src) -> Option<Vec<Item>> {
    if s.get(0, 4)? != b"PK\x03\x04" {
        return None;
    }
    let from = s.size.saturating_sub(66_000);
    let tail = s.some(from, 66_000)?;
    let p = tail.windows(4).rposition(|x| x == b"PK\x05\x06")?;
    let b = s.get(le(&tail, p + 16, 4)?, le(&tail, p + 12, 4)?)?;
    let (mut at, mut out) = (0, vec![]);
    while b.get(at..at + 4) == Some(b"PK\x01\x02") {
        let (n, extra, note) = (le(&b, at + 28, 2)? as usize, le(&b, at + 30, 2)? as usize, le(&b, at + 32, 2)? as usize);
        let name = String::from_utf8_lossy(b.get(at + 46..at + 46 + n)?).into_owned();
        if !name.ends_with('/') {
            out.push(Item { name, size: le(&b, at + 24, 4)?, sum: le(&b, at + 16, 4)?, way: le(&b, at + 10, 2)?, packed: le(&b, at + 20, 4)?, at: le(&b, at + 42, 4)? });
        }
        at += 46 + n + extra + note;
    }
    Some(out)
}

fn unpack(s: &mut Src, i: &Item) -> Option<Vec<u8>> {
    let h = s.get(i.at, 30)?;
    let b = s.get(i.at + 30 + le(&h, 26, 2)? + le(&h, 28, 2)?, i.packed)?;
    match i.way {
        0 => Some(b),
        8 => {
            let mut out = vec![];
            flate2::read::DeflateDecoder::new(&b[..]).take(LIST).read_to_end(&mut out).ok()?;
            (out.len() as u64 == i.size).then_some(out)
        }
        _ => None,
    }
}

/// The words of a Word, OpenDocument or PowerPoint file, one line a paragraph.
fn document(s: &mut Src, all: &[Item]) -> Option<String> {
    let page = |n: &str| n.strip_prefix("ppt/slides/slide").and_then(|n| n.strip_suffix(".xml")).and_then(|n| n.parse::<u32>().ok());
    let mut parts: Vec<(u32, &Item)> = all.iter().filter_map(|i| if i.name == "word/document.xml" || i.name == "content.xml" { Some((0, i)) } else { page(&i.name).map(|n| (n, i)) }).collect();
    parts.sort_by_key(|p| p.0);
    let mut out = String::new();
    for (_, i) in parts {
        let xml = String::from_utf8(unpack(s, i)?).ok()?;
        let mut rest = xml.as_str();
        while let Some(p) = rest.find('<') {
            // Between the elements of these files there is nothing but words.
            out.push_str(&rest[..p].replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&"));
            let end = rest[p..].find('>')? + p;
            match rest[p + 1..end].split([' ', '/']).next().unwrap_or_default() {
                "" if matches!(&rest[p + 1..end], "/w:p" | "/text:p" | "/text:h" | "/a:p") => out.push('\n'),
                "w:tab" | "text:tab" => out.push('\t'),
                "w:br" | "text:line-break" | "a:br" => out.push('\n'),
                "text:s" => out.push(' '),
                _ => {}
            }
            rest = &rest[end + 1..];
        }
    }
    (!out.trim().is_empty() && out.len() < 1 << 20).then_some(out)
}

/// A few words for a value, `None` when it is not there.
fn short(v: Option<&Value>) -> Value {
    match v {
        None => Value::Null,
        Some(Value::String(s)) => s.chars().take(200).collect::<String>().into(),
        Some(Value::Number(n)) => n.as_f64().filter(|_| !n.is_i64() && !n.is_u64()).map_or_else(|| n.to_string(), |x| ((x * 1000.0).round() / 1000.0).to_string()).into(),
        Some(Value::Bool(b)) => if *b { "on" } else { "off" }.into(),
        Some(Value::Null) => "nothing".into(),
        Some(Value::Array(a)) => format!("{} in it", a.len()).into(),
        Some(Value::Object(o)) => named(o).unwrap_or_else(|| format!("{} settings", o.len())).into(),
    }
}

/// What a person would call a thing in a project.
fn named(o: &Map<String, Value>) -> Option<String> {
    ["name", "title", "label", "text", "sourceUri", "uri", "path", "file"].iter().find_map(|k| o.get(*k)?.as_str()).filter(|s| !s.trim().is_empty()).map(|s| {
        let s = s.rsplit(['/', '\\']).next().filter(|t| !t.is_empty()).unwrap_or(s);
        s.chars().take(60).collect()
    })
}

/// Written anew at every saving, so it says nothing about what he did.
fn idle(key: &str) -> bool {
    let k = key.to_ascii_lowercase();
    matches!(k.as_str(), "lastmodified" | "modified" | "modifiedat" | "updated" | "updatedat" | "savedat" | "lastsaved" | "lastopened")
}

struct Changes {
    list: Vec<Value>,
    all: usize,
    idle: bool,
}

/// Every place where two readable files differ, as deep as it goes.
fn walk(a: &Value, b: &Value, way: &mut Vec<String>, out: &mut Changes) {
    if a == b {
        return;
    }
    let step = |name: String, x: Option<&Value>, y: Option<&Value>, way: &mut Vec<String>, out: &mut Changes| {
        way.push(name);
        match (x, y) {
            (Some(x), Some(y)) => walk(x, y, way, out),
            _ => {
                out.all += 1;
                if out.list.len() < MOST {
                    out.list.push(json!({"at": way, "is": [short(x), short(y)]}));
                }
            }
        }
        way.pop();
    };
    let id = |v: &Value| v.get("id").and_then(|i| i.as_str().map(str::to_owned).or_else(|| i.as_i64().map(|n| n.to_string())));
    match (a, b) {
        (Value::Object(x), Value::Object(y)) => {
            for k in x.keys().chain(y.keys().filter(|k| !x.contains_key(*k))) {
                let (p, q) = (x.get(k), y.get(k));
                if idle(k) {
                    out.idle |= p != q;
                } else if p != q {
                    step(k.clone(), p, q, way, out);
                }
            }
        }
        (Value::Array(x), Value::Array(y)) => {
            let ids: (Vec<_>, Vec<_>) = (x.iter().map(id).collect(), y.iter().map(id).collect());
            let all = |v: &[Option<String>]| v.iter().all(Option::is_some);
            let call = |v: &Value, i: usize| v.as_object().and_then(named).map_or_else(|| (i + 1).to_string(), |n| format!("{} ({n})", i + 1));
            if all(&ids.0) && all(&ids.1) && !(x.is_empty() && y.is_empty()) {
                let there: std::collections::HashMap<_, _> = ids.1.iter().enumerate().map(|(i, k)| (k, i)).collect();
                let here: std::collections::HashSet<_> = ids.0.iter().collect();
                for (i, k) in ids.0.iter().enumerate() {
                    let q = there.get(k).map(|i| &y[*i]);
                    if q != Some(&x[i]) {
                        step(call(&x[i], i), Some(&x[i]), q, way, out);
                    }
                }
                for (i, _) in ids.1.iter().enumerate().filter(|k| !here.contains(k.1)) {
                    step(call(&y[i], i), None, Some(&y[i]), way, out);
                }
                let order = |v: &[Option<String>], w: &[Option<String>]| {
                    let w: std::collections::HashSet<_> = w.iter().collect();
                    v.iter().filter(|k| w.contains(k)).cloned().collect::<Vec<_>>()
                };
                if order(&ids.0, &ids.1) != order(&ids.1, &ids.0) {
                    out.all += 1;
                    if out.list.len() < MOST {
                        out.list.push(json!({"at": way, "order": true}));
                    }
                }
            } else if x.len() == y.len() && x.iter().chain(y).any(|v| v.is_object() || v.is_array()) {
                for (i, (p, q)) in x.iter().zip(y).enumerate().filter(|(_, (p, q))| p != q) {
                    step(call(p, i), Some(p), Some(q), way, out);
                }
            } else {
                // Numbers in a row are a drawn line or a curve: one change, not one for each.
                out.all += 1;
                if out.list.len() < MOST {
                    out.list.push(json!({"at": way, "is": [short(Some(a)), short(Some(b))]}));
                }
            }
        }
        _ => {
            out.all += 1;
            if out.list.len() < MOST {
                out.list.push(json!({"at": way, "is": [short(Some(a)), short(Some(b))]}));
            }
        }
    }
}

fn readable(s: &mut Src) -> Option<Value> {
    let h = s.some(0, 64)?;
    let first = h.iter().find(|c| !c.is_ascii_whitespace() && !matches!(c, 0xef | 0xbb | 0xbf))?;
    if !matches!(first, b'{' | b'[') {
        return None;
    }
    let b = s.get(0, s.size)?;
    serde_json::from_slice(b.strip_prefix(b"\xef\xbb\xbf").unwrap_or(&b)).ok()
}

/// How much of what is seen differs, from small pictures of both: (share, [left, top, right, bottom] of where).
/// Packing a picture anew makes noise that no one sees, so a point counts only when it is plainly another color.
fn seen(a: &[u8], b: &[u8]) -> Option<(f64, [f64; 4])> {
    let (a, b) = (image::load_from_memory(a).ok()?.to_rgb8(), image::load_from_memory(b).ok()?.to_rgb8());
    if a.dimensions() != b.dimensions() {
        return None;
    }
    let (w, h) = a.dimensions();
    let (mut n, mut edge) = (0_u64, [w, h, 0, 0]);
    for ((x, y, p), q) in a.enumerate_pixels().zip(b.pixels()) {
        if p.0.iter().zip(q.0).map(|(p, q)| p.abs_diff(q)).max() > Some(28) {
            n += 1;
            edge = [edge[0].min(x), edge[1].min(y), edge[2].max(x + 1), edge[3].max(y + 1)];
        }
    }
    let part = |v: u32, all: u32| f64::from(v) / f64::from(all.max(1));
    let edge = if n == 0 { [0.0; 4] } else { [part(edge[0], w), part(edge[1], h), part(edge[2], w), part(edge[3], h)] };
    Some((n as f64 / f64::from(w * h).max(1.0), edge))
}

/// All that is known to tell the two apart. `small` makes a small picture of a file, where there is one.
pub(crate) fn apart(a: &Path, b: &Path, small: impl Fn(&Path) -> Option<Vec<u8>>) -> Result<Value, String> {
    let gone = "It is not there.";
    let (mut x, mut y) = (Src::open(a).ok_or(gone)?, Src::open(b).ok_or(gone)?);
    let (p, q) = (read(&mut x), read(&mut y));
    let side = |f: &Option<Facts>| {
        f.as_ref().map_or_else(|| json!({}), |f| {
            let mut o = json!({"long_ms": f.long_ms, "kbps": f.kbps.filter(|_| f.long_ms.is_some()), "hz": f.hz, "channels": f.channels, "wide": f.wide, "high": f.high, "fps": f.fps});
            if let Some(o) = o.as_object_mut() {
                o.retain(|_, v| !v.is_null());
            }
            o
        })
    };
    let mut out = json!({"sides": [side(&p), side(&q)]});
    let whole = shared((a, 0, x.size), (b, 0, y.size));
    if let Some((front, back)) = whole {
        let most = x.size.max(y.size);
        out["same"] = (x.size == y.size && front == x.size).into();
        out["alike"] = json!({"front": front, "back": back, "of": most});
        if out["same"] == true {
            return Ok(out);
        }
    }
    // Is the sound or picture itself the same, and only what is written about it another?
    if let (Some(m), Some(n)) = (p.as_ref().and_then(|f| f.core), q.as_ref().and_then(|f| f.core)) {
        let same = m.1 - m.0 == n.1 - n.0 && m.1 > m.0 && shared((a, m.0, m.1), (b, n.0, n.1)).is_some_and(|s| s.0 == m.1 - m.0);
        if same {
            out["core"] = true.into();
        }
    }
    if let (Some(m), Some(n)) = (packed(&mut x), packed(&mut y)) {
        if let (Some(s), Some(t)) = (document(&mut x, &m), document(&mut y, &n)) {
            out["texts"] = json!([s, t]);
        }
        let there: std::collections::HashMap<_, _> = n.iter().map(|i| (i.name.as_str(), i)).collect();
        let here: std::collections::HashSet<_> = m.iter().map(|i| i.name.as_str()).collect();
        let (mut list, mut all, mut same) = (vec![], 0, 0);
        let mut add = |name: &str, is: Value, all: &mut usize| {
            *all += 1;
            if list.len() < MOST {
                list.push(json!({"name": name, "is": is}));
            }
        };
        for i in &m {
            match there.get(i.name.as_str()) {
                Some(j) if (j.sum, j.size) == (i.sum, i.size) => same += 1,
                j => add(&i.name, json!([i.size, j.map(|j| j.size)]), &mut all),
            }
        }
        for j in n.iter().filter(|j| !here.contains(j.name.as_str())) {
            add(&j.name, json!([null, j.size]), &mut all);
        }
        out["inside"] = json!({"list": list, "all": all, "same": same});
    } else if let (Some(m), Some(n)) = (readable(&mut x), readable(&mut y)) {
        let mut c = Changes { list: vec![], all: 0, idle: false };
        walk(&m, &n, &mut vec![], &mut c);
        out["changes"] = json!({"list": c.list, "all": c.all, "saved": c.idle});
    }
    if let (Some(m), Some(n)) = (small(a), small(b))
        && let Some((share, edge)) = seen(&m, &n)
    {
        out["seen"] = json!({"share": share, "where": edge});
    }
    Ok(out)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;

    fn put(dir: &Path, name: &str, b: &[u8]) -> std::path::PathBuf {
        let p = dir.join(name);
        std::fs::write(&p, b).unwrap();
        p
    }
    fn tell(a: &Path, b: &Path) -> Value {
        apart(a, b, |p| std::fs::read(p).ok()).unwrap()
    }
    fn wave(seconds: u32, label: &[u8], loud: u8) -> Vec<u8> {
        let n = 8000 * seconds;
        let mut b = b"RIFF\0\0\0\0WAVEfmt \x10\0\0\0\x01\0\x01\0".to_vec();
        b.extend(8000_u32.to_le_bytes());
        b.extend(8000_u32.to_le_bytes());
        b.extend(b"\x01\0\x08\0LIST");
        b.extend((label.len() as u32).to_le_bytes());
        b.extend(label);
        b.extend(b"data");
        b.extend(n.to_le_bytes());
        b.resize(b.len() + n as usize, loud);
        b
    }
    /// A packed file with these parts, squeezed.
    fn pack(parts: &[(&str, &str)]) -> Vec<u8> {
        let (mut out, mut list) = (vec![], vec![]);
        for (name, text) in parts {
            let mut z = flate2::write::DeflateEncoder::new(vec![], flate2::Compression::fast());
            z.write_all(text.as_bytes()).unwrap();
            let z = z.finish().unwrap();
            let mut crc = flate2::Crc::new();
            crc.update(text.as_bytes());
            let mut head = b"\x14\0\0\0\x08\0\0\0\0\0".to_vec();
            for n in [crc.sum(), z.len() as u32, text.len() as u32] {
                head.extend(n.to_le_bytes());
            }
            head.extend((name.len() as u16).to_le_bytes());
            head.extend([0, 0]);
            list.extend(b"PK\x01\x02\x14\0");
            list.extend(&head);
            list.extend([0; 10]);
            list.extend((out.len() as u32).to_le_bytes());
            list.extend(name.as_bytes());
            out.extend(b"PK\x03\x04");
            out.extend(&head);
            out.extend(name.as_bytes());
            out.extend(&z);
        }
        let at = out.len() as u32;
        out.extend(&list);
        out.extend(b"PK\x05\x06\0\0\0\0");
        out.extend([0; 4]);
        out.extend((list.len() as u32).to_le_bytes());
        out.extend(at.to_le_bytes());
        out.extend([0, 0]);
        out
    }

    #[test]
    fn a_song_says_how_long_it_is_and_whether_only_its_labels_differ() {
        let d = tempfile::tempdir().unwrap();
        let (a, b, c) = (put(d.path(), "a.wav", &wave(3, b"one!", 9)), put(d.path(), "b.wav", &wave(3, b"longer..", 9)), put(d.path(), "c.wav", &wave(5, b"one!", 7)));
        let t = tell(&a, &b);
        assert_eq!((&t["core"], &t["same"]), (&json!(true), &json!(false)));
        let t = tell(&a, &c);
        assert_eq!(t["sides"], json!([{"long_ms": 3000, "kbps": 64, "hz": 8000, "channels": 1}, {"long_ms": 5000, "kbps": 64, "hz": 8000, "channels": 1}]));
        assert!(t.get("core").is_none());
        assert_eq!(tell(&a, &a)["same"], true);
    }

    #[test]
    fn of_a_project_each_changed_setting_is_told_and_the_time_it_was_saved_is_not() {
        let d = tempfile::tempdir().unwrap();
        let clip = |id: &str, speed: f64| json!({"id": id, "sourceUri": format!("file:///m/{id}.mp4"), "speed": speed});
        let a = json!({"lastModified": 1, "clips": [clip("x", 1.0), clip("y", 1.0)], "line": [1, 2, 3]});
        let b = json!({"lastModified": 2, "clips": [clip("n", 1.0), clip("x", 2.5)], "line": [1, 2, 3, 4], "loud": true});
        let p = put(d.path(), "a.joyproject", a.to_string().as_bytes());
        let t = tell(&p, &put(d.path(), "b", b.to_string().as_bytes()))["changes"].clone();
        assert_eq!((&t["all"], &t["saved"]), (&json!(5), &json!(true)));
        let l = t["list"].as_array().unwrap();
        for w in [
            json!({"at": ["clips", "1 (x.mp4)", "speed"], "is": ["1", "2.5"]}),
            json!({"at": ["clips", "2 (y.mp4)"], "is": ["y.mp4", null]}),
            json!({"at": ["clips", "1 (n.mp4)"], "is": [null, "n.mp4"]}),
            json!({"at": ["loud"], "is": [null, "on"]}),
            json!({"at": ["line"], "is": ["3 in it", "4 in it"]}),
        ] {
            assert!(l.contains(&w), "{w} in {t}");
        }
        let mut again = a.clone();
        again["lastModified"] = 9.into();
        let t = tell(&p, &put(d.path(), "c", again.to_string().as_bytes()));
        assert_eq!(t["changes"], json!({"list": [], "all": 0, "saved": true}));
    }

    #[test]
    fn packed_files_name_the_parts_and_documents_give_their_words() {
        let d = tempfile::tempdir().unwrap();
        let doc = |w: &str| format!("<w:document><w:p><w:r><w:t>First &amp; last</w:t></w:r></w:p><w:p><w:r><w:t>{w}</w:t></w:r></w:p></w:document>");
        let a = put(d.path(), "a.docx", &pack(&[("word/document.xml", &doc("grace")), ("same.txt", "x"), ("old", "12")]));
        let b = put(d.path(), "b.docx", &pack(&[("word/document.xml", &doc("faith!")), ("same.txt", "x"), ("new", "1")]));
        let t = tell(&a, &b);
        assert_eq!(t["texts"], json!(["First & last\ngrace\n", "First & last\nfaith!\n"]));
        assert_eq!((&t["inside"]["all"], &t["inside"]["same"]), (&json!(3), &json!(1)));
        assert!(t["inside"]["list"].as_array().unwrap().contains(&json!({"name": "new", "is": [null, 1]})));
    }

    #[test]
    fn of_two_pictures_it_is_told_how_much_differs_and_where() {
        let d = tempfile::tempdir().unwrap();
        let save = |n: &str, spot: bool| {
            let p = d.path().join(n);
            image::RgbImage::from_fn(100, 50, |x, y| image::Rgb(if spot && x < 10 && y < 10 { [255; 3] } else { [40, 0, 90] })).save(&p).unwrap();
            p
        };
        let t = tell(&save("a.png", false), &save("b.png", true));
        assert_eq!(t["sides"][0], json!({"wide": 100, "high": 50}));
        assert_eq!(t["seen"], json!({"share": 0.02, "where": [0.0, 0.0, 0.1, 0.2]}));
    }

    #[test]
    fn any_other_file_says_how_much_is_the_same() {
        let d = tempfile::tempdir().unwrap();
        let mut b = vec![5; 700_000];
        let a = put(d.path(), "a", &b);
        b[300_000] = 6;
        assert_eq!(tell(&a, &put(d.path(), "b", &b))["alike"], json!({"front": 300_000, "back": 399_999, "of": 700_000}));
        // One is the beginning of the other: no byte is counted twice.
        assert_eq!(tell(&a, &put(d.path(), "c", &[5; 1000]))["alike"], json!({"front": 1000, "back": 0, "of": 700_000}));
        assert!(tell(&a, &put(d.path(), "empty", b""))["sides"][1].as_object().unwrap().is_empty());
    }

    /// Whatever stands in a header, it is an answer or none, and never the end of the engine.
    #[test]
    fn broken_headers_do_no_harm() {
        let d = tempfile::tempdir().unwrap();
        let heads: [&[u8]; 14] = [b"RIFF____WAVEfmt ", b"FORM____AIFFCOMM", b"fLaC", b"OggS\0\0\0\0OpusHead", b"\0\0\0\x18ftypisom\0\0\0\x08moov\0\0\0\x08mvhd", b"\0\0\0\x18ftypheic\0\0\0\x08meta", &[0x1a, 0x45, 0xdf, 0xa3, 0x80, 0x18, 0x53, 0x80, 0x67, 0xff], b"\x89PNG", b"GIF8", b"BM", b"8BPS", b"RIFF____WEBPVP8X", &[0xff, 0xd8, 0xff, 0xe0, 0, 2, 0xff], b"PK\x03\x04PK\x05\x06"];
        let mut seed = 7_u32;
        for h in heads {
            for n in 0..400 {
                let mut b = h.to_vec();
                b.resize(h.len() + n % 90, 0);
                for x in &mut b[h.len()..] {
                    seed = seed.wrapping_mul(1_103_515_245).wrapping_add(12345);
                    *x = if n % 3 == 0 { 0xff } else { (seed >> 16) as u8 };
                }
                let p = put(d.path(), "x", &b);
                let _ = tell(&p, &put(d.path(), "y", h));
            }
        }
    }

    /// `FACTS_OF=folder cargo test facts_of_real_files -- --ignored --nocapture`: what is read from real files, to hold against other programs.
    #[test]
    #[ignore = "needs a folder of real files"]
    fn facts_of_real_files() {
        for e in std::fs::read_dir(std::env::var("FACTS_OF").unwrap()).unwrap() {
            let p = e.unwrap().path();
            println!("{} {}", p.file_name().unwrap().to_string_lossy(), tell(&p, Path::new("Cargo.toml"))["sides"][0]);
        }
    }
}
