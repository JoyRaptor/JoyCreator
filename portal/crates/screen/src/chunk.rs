//! Cutting a frame into pieces small enough for one lane message, and putting it together again.
//!
//! A lane keeps order and loses nothing while the connection lives, so the pieces of one frame come one
//! after another. A piece is: frame id (4), flags (1), capture time (8), whole length (4), offset (4), bytes.

use crate::Frame;

/// Bytes before the data in a piece.
pub const HEAD: usize = 21;
/// Largest data in one piece: the contract's limit for file and picture pieces.
pub const MAX_PIECE: usize = 65_536;
/// Largest frame a receiver will collect.
pub const MAX_FRAME: usize = 8 * 1024 * 1024;

/// Cuts a frame. `piece` is the most data per piece, 1 to [`MAX_PIECE`].
pub fn split(f: &Frame, piece: usize) -> impl Iterator<Item = Vec<u8>> + '_ {
    let piece = piece.clamp(1, MAX_PIECE);
    f.data.chunks(piece).enumerate().map(move |(n, part)| {
        let mut m = Vec::with_capacity(HEAD + part.len());
        m.extend_from_slice(&f.id.to_be_bytes());
        m.push(u8::from(f.key));
        m.extend_from_slice(&f.capture_us.to_be_bytes());
        m.extend_from_slice(&(f.data.len() as u32).to_be_bytes());
        m.extend_from_slice(&((n * piece) as u32).to_be_bytes());
        m.extend_from_slice(part);
        m
    })
}

/// Collects pieces. Anything that does not fit is an error, and the connection should end.
#[derive(Default)]
pub struct Joiner {
    partial: Option<(Frame, usize)>,
}

/// Why a piece was refused.
#[derive(Debug, PartialEq, Eq)]
pub struct Broken;

impl Joiner {
    /// Takes one piece; gives the frame back when it is whole.
    pub fn take(&mut self, m: &[u8]) -> Result<Option<Frame>, Broken> {
        if m.len() <= HEAD || m.len() > HEAD + MAX_PIECE || m[4] > 1 {
            return Err(Broken);
        }
        let word = |at: usize| u32::from_be_bytes([m[at], m[at + 1], m[at + 2], m[at + 3]]);
        let (id, len, at) = (word(0), word(13) as usize, word(17) as usize);
        let data = &m[HEAD..];
        if len > MAX_FRAME || at + data.len() > len {
            return Err(Broken);
        }
        let (mut frame, len_first) = match self.partial.take() {
            Some((f, l)) => (f, l),
            None => {
                let mut t = [0; 8];
                t.copy_from_slice(&m[5..13]);
                let f = Frame {
                    id,
                    key: m[4] == 1,
                    capture_us: u64::from_be_bytes(t),
                    data: Vec::with_capacity(len),
                };
                (f, len)
            }
        };
        if frame.id != id || len_first != len || frame.data.len() != at {
            return Err(Broken);
        }
        frame.data.extend_from_slice(data);
        if frame.data.len() == len {
            Ok(Some(frame))
        } else {
            self.partial = Some((frame, len));
            Ok(None)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn frame(n: usize) -> Frame {
        Frame {
            id: 7,
            key: true,
            capture_us: 123_456,
            data: (0..n).map(|i| i as u8).collect(),
        }
    }

    #[test]
    fn round_trip() {
        for n in [1, 999, 1000, 1001, 200_000] {
            let (f, mut j, mut got) = (frame(n), Joiner::default(), None);
            for p in split(&f, 1000) {
                assert!(got.is_none());
                got = j.take(&p).unwrap();
            }
            assert_eq!(got, Some(f));
        }
    }

    #[test]
    fn missing_or_foreign_pieces_are_refused() {
        let f = frame(3000);
        let p: Vec<_> = split(&f, 1000).collect();
        let mut j = Joiner::default();
        assert_eq!(j.take(&p[1]), Err(Broken));
        let mut j = Joiner::default();
        j.take(&p[0]).unwrap();
        assert_eq!(j.take(&p[2]), Err(Broken));
        assert_eq!(Joiner::default().take(&[0; 5]), Err(Broken));
        let mut huge = p[0].clone();
        huge[13..17].copy_from_slice(&u32::MAX.to_be_bytes());
        assert_eq!(Joiner::default().take(&huge), Err(Broken));
    }
}
