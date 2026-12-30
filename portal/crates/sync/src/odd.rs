//! Whether what is in a file can be what its name says. One damaged file is an everyday thing, and nobody is asked about it. But when a
//! program ruins a whole folder, or a disk does, every file still has its name and nothing is missing: only this shows it.
//! A kind that is not known here never counts as damaged.

/// So much of the beginning is needed.
pub const HEAD: usize = 4096;

#[derive(Clone, Copy, PartialEq)]
enum Kind { Text, Picture, Sound, Film, Packed, Begins(&'static [&'static [u8]]), Pdf }
fn kind(name: &str) -> Option<Kind> {
    let name = name.rsplit('/').next()?.to_lowercase();
    // what is put behind a name does not change what the file is: `a.jpg.locked` should still be a picture
    let ends: Vec<&str> = name.split('.').skip(1).collect();
    ends.into_iter().rev().find_map(by_end)
}
fn by_end(end: &str) -> Option<Kind> {
    Some(match end {
        "md" | "txt" | "canvas" | "json" | "csv" | "tsv" | "html" | "htm" | "css" | "js" | "xml" | "svg" | "yaml" | "yml" | "srt" | "vtt" | "tex" | "fountain" => Kind::Text,
        "jpg" | "jpeg" | "png" | "gif" | "webp" | "bmp" | "tif" | "tiff" | "heic" | "avif" => Kind::Picture,
        "mp3" | "wav" | "flac" | "ogg" | "opus" | "m4a" | "aac" | "aif" | "aiff" => Kind::Sound,
        "mp4" | "mov" | "m4v" | "mkv" | "webm" | "avi" => Kind::Film,
        "zip" | "kra" | "ora" | "procreate" | "docx" | "xlsx" | "pptx" | "odt" | "ods" | "odp" | "odg" | "epub" | "apk" | "sketch" => Kind::Packed,
        "psd" | "psb" => Kind::Begins(&[b"8BPS"]),
        "xcf" => Kind::Begins(&[b"gimp xcf"]),
        "clip" => Kind::Begins(&[b"CSFCHUNK"]),
        "blend" => Kind::Begins(&[b"BLENDER", b"\x28\xb5\x2f\xfd", b"\x1f\x8b"]),
        "7z" => Kind::Begins(&[b"7z\xbc\xaf"]),
        "rar" => Kind::Begins(&[b"Rar!"]),
        "gz" => Kind::Begins(&[b"\x1f\x8b"]),
        "sqlite" => Kind::Begins(&[b"SQLite format 3"]),
        "doc" | "xls" | "ppt" => Kind::Begins(&[b"\xd0\xcf\x11\xe0", b"PK", b"{\\rtf", b"<"]),
        "rtf" => Kind::Begins(&[b"{\\rtf"]),
        "pdf" => Kind::Pdf,
        _ => return None,
    })
}
fn any(h: &[u8], all: &[&[u8]]) -> bool { all.iter().any(|b| h.starts_with(b)) }
/// `ftyp` and its relatives: the length comes first.
fn boxed(h: &[u8]) -> bool { h.get(4..8).is_some_and(|b| [&b"ftyp"[..], b"moov", b"mdat", b"wide", b"free", b"skip", b"pnot"].contains(&b)) }
/// Programs write one kind under the name of another, so any picture will do for a picture.
fn picture(h: &[u8]) -> bool { any(h, &[b"\xff\xd8\xff", b"\x89PNG", b"GIF8", b"RIFF", b"BM", b"II*\0", b"MM\0*", b"II+\0", b"MM\0+", b"\xff\x0a", b"\0\0\0\x0cJXL ", b"8BPS"]) || boxed(h) }
fn sound(h: &[u8]) -> bool { any(h, &[b"ID3", b"RIFF", b"RF64", b"fLaC", b"OggS", b"FORM", b"ADIF"]) || boxed(h) || h.len() > 1 && h[0] == 0xff && h[1] & 0xe0 == 0xe0 }
fn film(h: &[u8]) -> bool { any(h, &[b"\x1a\x45\xdf\xa3", b"RIFF", b"\0\0\x01\xba", b"\0\0\x01\xb3", b"\x47"]) || boxed(h) }
fn text(h: &[u8]) -> bool {
    if any(h, &[b"\xff\xfe", b"\xfe\xff"]) { return true; }
    let zeros = |from: usize| h.iter().skip(from).step_by(2).filter(|b| **b == 0).count();
    // two bytes for each letter, without saying so
    if h.len() > 3 && (zeros(0) == 0) != (zeros(1) == 0) && zeros(0) + zeros(1) > h.len() / 4 { return true; }
    let odd = h.iter().filter(|b| matches!(**b, 0..=8 | 14..=26 | 28..=31 | 127)).count();
    odd * 50 <= h.len()
}
/// Whether a file of this name can begin like this. `size` is its whole length. An empty file is never what it was before.
pub fn fits(name: &str, size: u64, head: &[u8]) -> bool {
    let Some(k) = kind(name) else { return true };
    if size == 0 || head.is_empty() { return false; }
    // a power cut can leave a file of the right length with nothing but zeros in it
    match k {
        Kind::Text => text(head),
        Kind::Picture => picture(head),
        Kind::Sound => sound(head),
        Kind::Film => film(head),
        // with a password it is another kind of package
        Kind::Packed => any(head, &[b"PK", b"\xd0\xcf\x11\xe0"]),
        Kind::Begins(all) => any(head, all),
        Kind::Pdf => head[..head.len().min(1024)].windows(5).any(|w| w == b"%PDF-"),
    }
}
/// The first name of every kind.
const EACH: [&str; 16] = ["a.md", "a.jpg", "a.mp3", "a.mp4", "a.zip", "a.psd", "a.xcf", "a.clip", "a.blend", "a.7z", "a.rar", "a.gz", "a.sqlite", "a.doc", "a.rtf", "a.pdf"];
/// Everything that contents beginning like this can be, whatever they will be called: one bit for each kind.
pub fn all(size: u64, head: &[u8]) -> u16 { EACH.iter().enumerate().fold(0, |s, (i, n)| s | (fits(n, size, head) as u16) << i) }
/// [`fits`] for a file of this name, from what [`all`] said about its contents.
pub fn among(name: &str, all: u16) -> bool { let Some(k) = kind(name) else { return true }; EACH.iter().position(|n| kind(n) == Some(k)).is_none_or(|i| all >> i & 1 == 1) }
/// Whether the name promises anything.
pub fn known(name: &str) -> bool { kind(name).is_some() }

#[cfg(test)]
mod tests {
    use super::fits;
    fn noise(seed: u64, n: usize) -> Vec<u8> { let mut o = vec![]; let mut h = blake3::Hasher::new().update(&seed.to_le_bytes()).finalize_xof(); o.resize(n, 0); h.fill(&mut o); o }
    /// Both ways give the same answer, for every ending there is and for all kinds of contents.
    #[test]
    fn both_ways_agree() {
        let ends = "md txt canvas json csv tsv html htm css js xml svg yaml yml srt vtt tex fountain jpg jpeg png gif webp bmp tif tiff heic avif mp3 wav flac ogg opus m4a aac aif aiff mp4 mov m4v mkv webm avi zip kra ora procreate docx xlsx pptx odt ods odp odg epub apk sketch psd psb xcf clip blend 7z rar gz sqlite doc xls ppt rtf pdf unknown jpg.locked md.bak";
        let mut heads: Vec<Vec<u8>> = [&b""[..], b"text", b"\xff\xd8\xff\xe1", b"\x89PNG", b"RIFF", b"PK\x03\x04", b"8BPS", b"gimp xcf", b"CSFCHUNK", b"BLENDER", b"7z\xbc\xaf", b"Rar!", b"\x1f\x8b", b"SQLite format 3", b"\xd0\xcf\x11\xe0", b"{\\rtf", b"%PDF-1.7", b"ID3", b"\x1a\x45\xdf\xa3", b"\0\0\0\x20ftypheic", b"\xff\xfea\0"].iter().map(|b| b.to_vec()).collect();
        heads.push(vec![0; 4096]);
        heads.extend((0..50).map(|i| noise(i, 4096)));
        let mut n = [0, 0];
        for e in ends.split(' ') { for h in &heads { for size in [h.len() as u64, 0] {
            let name = format!("d/a.{e}");
            let f = fits(&name, size, h);
            assert_eq!(super::among(&name, super::all(size, h)), f, "{name} {:?}", &h[..h.len().min(12)]);
            n[f as usize] += 1;
        } } }
        assert!(n[0] > 1000 && n[1] > 200, "{n:?}");
    }
    #[test]
    fn what_is_fine_and_what_is_not() {
        let fine: [(&str, &[u8]); 20] = [("a.md", "# Glaube, \u{5d0}\u{5de}\u{5d5}\u{5e0}\u{5d4}, \u{1f98b}\n".as_bytes()), ("a.txt", b"caf\xe9 in an old code"), ("a.txt", b"\xff\xfea\0b\0"), ("a.txt", b"a\0b\0c\0d\0"), ("x/B.JPG", b"\xff\xd8\xff\xe1"), ("a.jpg", b"\x89PNG\r\n"), ("a.psd", b"8BPS\0\x01"),
            ("a.kra", b"PK\x03\x04"), ("a.docx", b"\xd0\xcf\x11\xe0"), ("a.pdf", b"\n%PDF-1.7"), ("a.mp4", b"\0\0\0\x18ftypisom"), ("a.mov", b"\0\0\0\x08wide"), ("a.mp3", b"\xff\xfb\x90"), ("a.wav", b"RIFF"), ("a.blend", b"\x28\xb5\x2f\xfd"), ("a.jpg.locked", b"\xff\xd8\xff\xe1"), ("a.md.bak", b"text"), ("a.unknown", b"\0\0\0\0"), ("nothing", b"\0"), ("a.svg", b"<svg/>")];
        for (n, b) in fine { assert!(fits(n, b.len() as u64, b), "{n} {b:?}"); }
        for n in ["a.md", "a.json", "a.jpg", "a.png", "a.psd", "a.kra", "a.docx", "a.pdf", "a.mp4", "a.mp3", "a.wav", "a.svg", "a.blend", "a.jpg.locked", "a.md.gpg"] {
            assert!(!fits(n, 0, b"") && !fits(n, 4096, &[0; 4096]), "{n} empty or zeros");
            let missed = (0..1000).filter(|i| fits(n, 4096, &noise(*i, 4096))).count();
            // a single bad start can look like a sound; a whole folder of them cannot
            assert!(missed <= if n == "a.mp3" { 10 } else { 5 }, "{n}: {missed} of 1000 encrypted ones not noticed");
        }
        let short = (0..1000).filter(|i| fits("a.md", 200, &noise(*i, 200))).count();
        assert!(short < 5, "{short} short ones");
    }
}
