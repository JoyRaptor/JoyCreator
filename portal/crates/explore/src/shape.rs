//! The shape of a picture and the length of a film or song, read from the
//! file's own head: a few bytes, nothing decoded, nothing written.
//!
//! Pictures: PNG, JPEG (turned as its camera note says), GIF, BMP, WebP.
//! Films and songs: the MP4 family (mp4, mov, m4v, 3gp, m4a), turned as the
//! film says. Anything else, and anything damaged, has no shape here: the
//! page then lays it out by its own guess.

/// What is known of a file without decoding it.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct Shape {
    /// Width and height in pixels as it is shown, after turning. 0 where there is no picture.
    pub w: u32,
    /// See `w`.
    pub h: u32,
    /// How long it plays, in milliseconds.
    pub length_ms: Option<u64>,
}

/// The first read of a picture: enough for every kind but a JPEG with a long note in front.
pub const FIRST: usize = 4 * 1024;
/// The second read of a JPEG whose size did not show in the first.
pub const SECOND: usize = 256 * 1024;
/// The most of a film's list of contents that is read.
const MOOV_MOST: u64 = 16 * 1024 * 1024;

fn be16(b: &[u8], at: usize) -> Option<u32> {
    Some(u32::from(u16::from_be_bytes(
        b.get(at..at + 2)?.try_into().ok()?,
    )))
}
fn be32(b: &[u8], at: usize) -> Option<u32> {
    Some(u32::from_be_bytes(b.get(at..at + 4)?.try_into().ok()?))
}
fn be64(b: &[u8], at: usize) -> Option<u64> {
    Some(u64::from_be_bytes(b.get(at..at + 8)?.try_into().ok()?))
}
fn le16(b: &[u8], at: usize) -> Option<u32> {
    Some(u32::from(u16::from_le_bytes(
        b.get(at..at + 2)?.try_into().ok()?,
    )))
}
fn le32(b: &[u8], at: usize) -> Option<u32> {
    Some(u32::from_le_bytes(b.get(at..at + 4)?.try_into().ok()?))
}

fn sized(w: u32, h: u32) -> Option<Shape> {
    (w > 0 && h > 0).then_some(Shape {
        w,
        h,
        length_ms: None,
    })
}

/// The shape of a picture from its first bytes. `None`: not one of the
/// kinds read here, damaged, or its size lies further in than `head` reaches.
pub fn picture(head: &[u8]) -> Option<Shape> {
    if head.starts_with(b"\x89PNG\r\n\x1a\n") && head.get(12..16) == Some(b"IHDR") {
        return sized(be32(head, 16)?, be32(head, 20)?);
    }
    if head.starts_with(b"GIF87a") || head.starts_with(b"GIF89a") {
        return sized(le16(head, 6)?, le16(head, 8)?);
    }
    if head.starts_with(b"BM") {
        // The height is negative when the rows run from the top.
        let h = le32(head, 22)? as i32;
        return sized(le32(head, 18)?, h.unsigned_abs());
    }
    if head.starts_with(b"RIFF") && head.get(8..12) == Some(b"WEBP") {
        return match head.get(12..16)? {
            b"VP8X" => sized(
                1 + (le32(head, 24)? & 0xff_ffff),
                1 + (le32(head, 27)? & 0xff_ffff),
            ),
            b"VP8 " if head.get(23..26) == Some(&[0x9d, 0x01, 0x2a]) => {
                sized(le16(head, 26)? & 0x3fff, le16(head, 28)? & 0x3fff)
            }
            b"VP8L" if head.get(20) == Some(&0x2f) => {
                let bits = le32(head, 21)?;
                sized(1 + (bits & 0x3fff), 1 + ((bits >> 14) & 0x3fff))
            }
            _ => None,
        };
    }
    if head.starts_with(&[0xff, 0xd8]) {
        return jpeg(head);
    }
    None
}

fn jpeg(head: &[u8]) -> Option<Shape> {
    let mut at = 2;
    let mut turned = false;
    loop {
        if *head.get(at)? != 0xff {
            return None;
        }
        let mark = *head.get(at + 1)?;
        // Fill bytes, and marks that stand alone.
        if mark == 0xff {
            at += 1;
            continue;
        }
        if mark == 0x01 || (0xd0..=0xd8).contains(&mark) {
            at += 2;
            continue;
        }
        let len = be16(head, at + 2)? as usize;
        if len < 2 {
            return None;
        }
        let body = at + 4;
        match mark {
            // The frame itself; C4, C8 and CC are tables, not frames.
            0xc0..=0xcf if !matches!(mark, 0xc4 | 0xc8 | 0xcc) => {
                let (h, w) = (be16(head, body + 1)?, be16(head, body + 3)?);
                return if turned { sized(h, w) } else { sized(w, h) };
            }
            0xe1 if head.get(body..body + 6) == Some(b"Exif\0\0") => {
                let end = (body + len - 2).min(head.len());
                turned = sideways(head.get(body + 6..end)?).unwrap_or(false);
            }
            // The picture's own bytes begin: no frame came before them.
            0xda | 0xd9 => return None,
            _ => {}
        }
        at = body + len - 2;
    }
}

/// Whether the camera's note says the picture lies on its side.
fn sideways(tiff: &[u8]) -> Option<bool> {
    let little = match tiff.get(..2)? {
        b"II" => true,
        b"MM" => false,
        _ => return None,
    };
    let n16 = |at: usize| {
        if little {
            le16(tiff, at)
        } else {
            be16(tiff, at)
        }
    };
    let n32 = |at: usize| {
        if little {
            le32(tiff, at)
        } else {
            be32(tiff, at)
        }
    };
    let first = n32(4)? as usize;
    let count = n16(first)? as usize;
    for i in 0..count.min(256) {
        let entry = first + 2 + i * 12;
        if n16(entry)? == 0x0112 {
            return Some((5..=8).contains(&n16(entry + 8)?));
        }
    }
    Some(false)
}

/// One box of an MP4: its four letters, where its contents begin and how long they are.
fn boxes(b: &[u8]) -> impl Iterator<Item = ([u8; 4], &[u8])> {
    let mut at = 0usize;
    std::iter::from_fn(move || {
        let size = be32(b, at)? as u64;
        let name: [u8; 4] = b.get(at + 4..at + 8)?.try_into().ok()?;
        let (head, len) = match size {
            0 => (8, (b.len() - at) as u64),
            1 => (16, be64(b, at + 8)?),
            n => (8, n),
        };
        let end = at.checked_add(usize::try_from(len).ok()?)?;
        if len < head || end > b.len() {
            return None;
        }
        let body = &b[at + head as usize..end];
        at = end;
        Some((name, body))
    })
}

/// The shape and length of a film or song of the MP4 family. `read(from, most)`
/// gives bytes of the file; `size` is the whole file's. Only the list of
/// contents is read, wherever in the file it lies, never the film itself.
pub fn film(read: &mut dyn FnMut(u64, usize) -> Option<Vec<u8>>, size: u64) -> Option<Shape> {
    let mut at = 0u64;
    // A film has a handful of boxes at the top; more than this is no film.
    for _ in 0..64 {
        let head = read(at, 16)?;
        let short = u64::from(be32(&head, 0)?);
        let name = head.get(4..8)?;
        let (skip, len) = match short {
            0 => (8, size.checked_sub(at)?),
            1 => (16, be64(&head, 8)?),
            n => (8, n),
        };
        if len < skip || at.checked_add(len)? > size {
            return None;
        }
        if at == 0
            && name != b"ftyp"
            && name != b"moov"
            && name != b"wide"
            && name != b"free"
            && name != b"mdat"
            && name != b"skip"
        {
            return None;
        }
        if name == b"moov" {
            if len > MOOV_MOST {
                return None;
            }
            let moov = read(at + skip, usize::try_from(len - skip).ok()?)?;
            return contents(&moov);
        }
        at += len;
        if at >= size {
            return None;
        }
    }
    None
}

fn contents(moov: &[u8]) -> Option<Shape> {
    let mut shape = Shape::default();
    for (name, body) in boxes(moov) {
        match &name {
            b"mvhd" => {
                let (scale, length) = match *body.first()? {
                    0 => (be32(body, 12)?, u64::from(be32(body, 16)?)),
                    1 => (be32(body, 20)?, be64(body, 24)?),
                    _ => return None,
                };
                if scale > 0 {
                    shape.length_ms = Some(length.saturating_mul(1000) / u64::from(scale));
                }
            }
            b"trak" if shape.w == 0 => {
                let Some((_, tkhd)) = boxes(body).find(|(n, _)| n == b"tkhd") else {
                    continue;
                };
                let matrix = match tkhd.first() {
                    Some(0) => 40,
                    Some(1) => 52,
                    _ => continue,
                };
                // Widths are whole numbers with a fraction of 16 bits behind them.
                let (Some(w), Some(h)) = (be32(tkhd, matrix + 36), be32(tkhd, matrix + 40)) else {
                    continue;
                };
                let (w, h) = (w >> 16, h >> 16);
                if w == 0 || h == 0 {
                    // A sound track.
                    continue;
                }
                // Turned a quarter: the first and the fifth number of its matrix are nothing.
                let quarter = be32(tkhd, matrix) == Some(0) && be32(tkhd, matrix + 16) == Some(0);
                (shape.w, shape.h) = if quarter { (h, w) } else { (w, h) };
            }
            _ => {}
        }
    }
    (shape.length_ms.is_some() || shape.w > 0).then_some(shape)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn shape(w: u32, h: u32) -> Option<Shape> {
        Some(Shape {
            w,
            h,
            length_ms: None,
        })
    }

    #[test]
    fn pictures_tell_their_size_from_their_first_bytes() {
        let mut png = b"\x89PNG\r\n\x1a\n\0\0\0\rIHDR".to_vec();
        png.extend([0, 0, 7, 128, 0, 0, 4, 56, 8, 6, 0, 0, 0]);
        assert_eq!(picture(&png), shape(1920, 1080));
        assert_eq!(picture(b"GIF89a\x40\x01\xf0\x00\0\0\0"), shape(320, 240));
        let mut bmp = b"BM".to_vec();
        bmp.extend([0; 16]);
        bmp.extend(640u32.to_le_bytes());
        bmp.extend((-480i32).to_le_bytes());
        assert_eq!(picture(&bmp), shape(640, 480));

        let webp = |chunk: &[u8], rest: &[u8]| {
            [
                b"RIFF\0\0\0\0WEBP".as_slice(),
                chunk,
                &[0; 4],
                rest,
                &[0; 4],
            ]
            .concat()
        };
        // Width 1000 and height 500, each one less, in three bytes.
        assert_eq!(
            picture(&webp(b"VP8X", &[0, 0, 0, 0, 0xe7, 3, 0, 0xf3, 1, 0])),
            shape(1000, 500)
        );
        assert_eq!(
            picture(&webp(
                b"VP8 ",
                &[0, 0, 0, 0x9d, 0x01, 0x2a, 0x20, 0x03, 0x58, 0x02]
            )),
            shape(800, 600)
        );
        // 14 bits of width less one, then 14 of height less one: 400 by 300.
        let bits: u32 = 399 | (299 << 14);
        assert_eq!(
            picture(&webp(b"VP8L", &[&[0x2f][..], &bits.to_le_bytes()].concat())),
            shape(400, 300)
        );
    }

    fn jpeg_of(turn: Option<u16>, w: u16, h: u16) -> Vec<u8> {
        let mut out = vec![0xff, 0xd8, 0xff, 0xe0, 0, 16];
        out.extend(b"JFIF\0\x01\x01\0\0\x01\0\x01\0\0");
        if let Some(turn) = turn {
            let mut tiff = b"MM\0\x2a\0\0\0\x08\0\x01".to_vec();
            tiff.extend([0x01, 0x12, 0, 3, 0, 0, 0, 1]);
            tiff.extend(turn.to_be_bytes());
            tiff.extend([0, 0, 0, 0, 0, 0]);
            out.extend([0xff, 0xe1]);
            out.extend(((tiff.len() + 8) as u16).to_be_bytes());
            out.extend(b"Exif\0\0");
            out.extend(tiff);
        }
        // A table, which looks like a frame to the careless.
        out.extend([0xff, 0xc4, 0, 4, 0, 0]);
        out.extend([0xff, 0xc2, 0, 11, 8]);
        out.extend(h.to_be_bytes());
        out.extend(w.to_be_bytes());
        out.extend([3, 0, 0, 0, 0xff, 0xda]);
        out
    }

    #[test]
    fn a_jpeg_is_turned_as_its_camera_says() {
        assert_eq!(picture(&jpeg_of(None, 4000, 3000)), shape(4000, 3000));
        assert_eq!(picture(&jpeg_of(Some(1), 4000, 3000)), shape(4000, 3000));
        assert_eq!(picture(&jpeg_of(Some(3), 4000, 3000)), shape(4000, 3000));
        assert_eq!(picture(&jpeg_of(Some(6), 4000, 3000)), shape(3000, 4000));
        assert_eq!(picture(&jpeg_of(Some(8), 4000, 3000)), shape(3000, 4000));
    }

    fn boxed(name: &[u8; 4], body: &[u8]) -> Vec<u8> {
        [&((body.len() + 8) as u32).to_be_bytes()[..], name, body].concat()
    }

    /// A film's list of contents: `scale` ticks a second, `length` ticks long, with a sound track before the picture's.
    fn moov(scale: u32, length: u32, w: u32, h: u32, quarter: bool) -> Vec<u8> {
        let mut mvhd = vec![0; 12];
        mvhd.extend(scale.to_be_bytes());
        mvhd.extend(length.to_be_bytes());
        mvhd.extend([0; 80]);
        let tkhd = |w: u32, h: u32, quarter: bool| {
            let mut t = vec![0; 40];
            let one = 0x0001_0000u32.to_be_bytes();
            let matrix: [[u8; 4]; 9] = if quarter {
                [
                    [0; 4],
                    one,
                    [0; 4],
                    0xffff_0000u32.to_be_bytes(),
                    [0; 4],
                    [0; 4],
                    [0; 4],
                    [0; 4],
                    0x4000_0000u32.to_be_bytes(),
                ]
            } else {
                [
                    one,
                    [0; 4],
                    [0; 4],
                    [0; 4],
                    one,
                    [0; 4],
                    [0; 4],
                    [0; 4],
                    0x4000_0000u32.to_be_bytes(),
                ]
            };
            t.extend(matrix.concat());
            t.extend((w << 16).to_be_bytes());
            t.extend((h << 16).to_be_bytes());
            boxed(
                b"trak",
                &[boxed(b"tkhd", &t), boxed(b"mdia", &[0; 8])].concat(),
            )
        };
        boxed(
            b"moov",
            &[
                boxed(b"mvhd", &mvhd),
                tkhd(0, 0, false),
                tkhd(w, h, quarter),
                boxed(b"udta", &[1, 2, 3]),
            ]
            .concat(),
        )
    }

    /// The film's shape, and how many bytes were asked of the file for it.
    fn film_and_reads(bytes: &[u8]) -> (Option<Shape>, usize) {
        let mut reads = 0usize;
        let got = film(
            &mut |from, most| {
                reads += most;
                let from = usize::try_from(from).ok()?;
                (from <= bytes.len())
                    .then(|| bytes[from..from.saturating_add(most).min(bytes.len())].to_vec())
            },
            bytes.len() as u64,
        );
        (got, reads)
    }

    fn film_of(bytes: &[u8]) -> Option<Shape> {
        film_and_reads(bytes).0
    }

    #[test]
    fn a_film_tells_its_shape_and_length_wherever_its_contents_lie() {
        let ftyp = boxed(b"ftyp", b"isom\0\0\x02\0isomiso2mp41");
        let film_bytes = boxed(b"mdat", &vec![7; 50_000]);
        let want = Some(Shape {
            w: 1920,
            h: 1080,
            length_ms: Some(12_500),
        });
        // The contents at the end, as a phone's camera writes them, and at the front, as made for the web.
        assert_eq!(
            film_of(
                &[
                    ftyp.clone(),
                    film_bytes.clone(),
                    moov(600, 7_500, 1920, 1080, false)
                ]
                .concat()
            ),
            want
        );
        assert_eq!(
            film_of(
                &[
                    ftyp.clone(),
                    moov(600, 7_500, 1920, 1080, false),
                    film_bytes.clone()
                ]
                .concat()
            ),
            want
        );
        // Only the list of contents is read, never the film itself.
        let (_, reads) = film_and_reads(
            &[
                ftyp.clone(),
                film_bytes.clone(),
                moov(600, 7_500, 1920, 1080, false),
            ]
            .concat(),
        );
        assert!(reads < 1_000, "{reads} bytes were read of a film of 50,000");
        // Held upright while filming: it is shown tall.
        let tall = film_of(
            &[
                ftyp.clone(),
                film_bytes.clone(),
                moov(1000, 3_000, 1920, 1080, true),
            ]
            .concat(),
        );
        assert_eq!(
            tall,
            Some(Shape {
                w: 1080,
                h: 1920,
                length_ms: Some(3_000)
            })
        );
        // A song has a length and no picture.
        let song = boxed(b"moov", &{
            let mut mvhd = vec![0; 12];
            mvhd.extend(44_100u32.to_be_bytes());
            mvhd.extend((44_100u32 * 200).to_be_bytes());
            mvhd.extend([0; 80]);
            boxed(b"mvhd", &mvhd)
        });
        assert_eq!(
            film_of(&[ftyp.clone(), song].concat()),
            Some(Shape {
                w: 0,
                h: 0,
                length_ms: Some(200_000)
            })
        );
    }

    #[test]
    fn what_is_damaged_or_something_else_has_no_shape_and_does_no_harm() {
        let good_picture = jpeg_of(Some(6), 4000, 3000);
        let ftyp = boxed(b"ftyp", b"isom\0\0\x02\0isomiso2mp41");
        let good_film = [
            ftyp,
            moov(600, 7_500, 1920, 1080, false),
            boxed(b"mdat", &[7; 100]),
        ]
        .concat();
        assert!(film_of(&good_film).is_some());
        // Cut off at every length, and with every byte in turn set to all ones: an answer or none, never a crash.
        for cut in 0..good_picture.len() {
            let _ = picture(&good_picture[..cut]);
        }
        for cut in 0..good_film.len() {
            let _ = film_of(&good_film[..cut]);
        }
        for i in 0..good_film.len() {
            let mut bad = good_film.clone();
            bad[i] = 0xff;
            let _ = film_of(&bad);
            let mut bad = good_picture.clone();
            if i < bad.len() {
                bad[i] = 0xff;
                let _ = picture(&bad);
            }
        }
        for other in [
            &b""[..],
            b"\0",
            b"hello",
            b"\x1aE\xdf\xa3 a film of another family",
            b"RIFF\0\0\0\0AVI LIST",
            b"\xff\xd8\xff",
            b"\x89PNG\r\n\x1a\n",
            b"GIF89a",
            b"BM",
        ] {
            assert_eq!(picture(other), None, "{other:?}");
            assert_eq!(film_of(other), None, "{other:?}");
        }
        // A box that says it is larger than the file, or of no length at all.
        assert_eq!(
            film_of(&[&[0xff, 0xff, 0xff, 0xff][..], b"ftyp", &[0; 32]].concat()),
            None
        );
        assert_eq!(
            film_of(&[&[0, 0, 0, 2][..], b"ftyp", &[0; 32]].concat()),
            None
        );
        assert_eq!(
            film_of(
                &[
                    &[0, 0, 0, 1][..],
                    b"moov",
                    &u64::MAX.to_be_bytes(),
                    &[0; 32]
                ]
                .concat()
            ),
            None
        );
    }
}
