//! Plain H.264 Annex B: finding the units, and making sure every key frame carries its parameter sets,
//! which is what Android's MediaCodec needs to start or restart in the middle of a stream.

/// Unit types we care about.
pub const IDR: u8 = 5;
/// Sequence parameter set.
pub const SPS: u8 = 7;
/// Picture parameter set.
pub const PPS: u8 = 8;

/// The units of a stream, without their start codes.
pub fn units(data: &[u8]) -> Vec<&[u8]> {
    // (where the start code begins, where the unit begins)
    let mut marks = Vec::new();
    let mut i = 0;
    while i + 3 <= data.len() {
        if data[i..i + 3] == [0, 0, 1] {
            let code = if i > 0 && data[i - 1] == 0 { i - 1 } else { i };
            marks.push((code, i + 3));
            i += 3;
        } else {
            i += 1;
        }
    }
    (0..marks.len())
        .map(|n| &data[marks[n].1..marks.get(n + 1).map_or(data.len(), |m| m.0)])
        .filter(|u| !u.is_empty())
        .collect()
}

/// The type of one unit.
pub fn kind(unit: &[u8]) -> u8 {
    unit.first().map_or(0, |b| b & 0x1f)
}

/// Does the frame hold a unit of this type?
pub fn has(data: &[u8], k: u8) -> bool {
    units(data).iter().any(|u| kind(u) == k)
}

/// Puts `headers` (SPS and PPS with start codes) before a key frame that lacks them.
/// Returns whether the frame is a key frame.
pub fn complete(frame: &mut Vec<u8>, headers: &[u8]) -> bool {
    let kinds: Vec<u8> = units(frame).iter().map(|u| kind(u)).collect();
    let key = kinds.contains(&IDR);
    if key && !(kinds.contains(&SPS) && kinds.contains(&PPS)) {
        let mut out = headers.to_vec();
        out.extend_from_slice(frame);
        *frame = out;
    }
    key
}

#[cfg(test)]
mod tests {
    use super::*;

    const HEAD: &[u8] = &[0, 0, 0, 1, 0x67, 1, 2, 0, 0, 0, 1, 0x68, 3];

    #[test]
    fn splits_both_start_codes() {
        let u = units(&[0, 0, 0, 1, 0x67, 9, 0, 0, 1, 0x68, 8]);
        assert_eq!(u, vec![&[0x67, 9][..], &[0x68, 8][..]]);
    }

    #[test]
    fn key_frame_gets_headers_once() {
        let mut f = vec![0, 0, 0, 1, 0x65, 7];
        assert!(complete(&mut f, HEAD));
        assert!(f.starts_with(HEAD) && has(&f, SPS) && has(&f, PPS) && has(&f, IDR));
        let again = f.clone();
        complete(&mut f, HEAD);
        assert_eq!(f, again);
    }

    #[test]
    fn delta_frame_is_untouched() {
        let mut f = vec![0, 0, 1, 0x41, 7];
        assert!(!complete(&mut f, HEAD));
        assert_eq!(f, vec![0, 0, 1, 0x41, 7]);
    }
}
