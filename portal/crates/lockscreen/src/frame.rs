//! The lock screen's picture as bytes: the same encoded frames as Portal's live screen, one after the
//! other. The service never looks inside; it only cuts them into sealed pieces. The device puts them
//! together again and gives them to the decoder it already has.

use joyportal_screen::Frame;

/// The most one frame's own bytes may be.
pub const FRAME_MAX: usize = 16 * 1024 * 1024;

/// A picture as bytes: how wide and how high it is (2 and 2), then for each frame its number (4), whether
/// decoding can start there (1), when it was taken (8), how long it is (4), and its bytes.
pub fn pack(size: (u16, u16), frames: &[Frame]) -> Vec<u8> {
    let mut out = Vec::new();
    out.extend(size.0.to_be_bytes());
    out.extend(size.1.to_be_bytes());
    for frame in frames {
        out.extend(frame.id.to_be_bytes());
        out.push(u8::from(frame.key));
        out.extend(frame.capture_us.to_be_bytes());
        out.extend((frame.data.len() as u32).to_be_bytes());
        out.extend(&frame.data);
    }
    out
}

/// Bytes as frames again. Exactly right or nothing: never half a picture.
pub fn unpack(bytes: &[u8]) -> Option<((u16, u16), Vec<Frame>)> {
    let (wide, bytes) = bytes.split_first_chunk::<2>()?;
    let (high, mut bytes) = bytes.split_first_chunk::<2>()?;
    let size = (u16::from_be_bytes(*wide), u16::from_be_bytes(*high));
    if size.0 == 0 || size.1 == 0 {
        return None;
    }
    let mut frames = Vec::new();
    while !bytes.is_empty() {
        let (id, rest) = bytes.split_first_chunk::<4>()?;
        let (&key, rest) = rest.split_first()?;
        let (capture_us, rest) = rest.split_first_chunk::<8>()?;
        let (len, rest) = rest.split_first_chunk::<4>()?;
        let len = u32::from_be_bytes(*len) as usize;
        if key > 1 || len == 0 || len > FRAME_MAX {
            return None;
        }
        let data = rest.get(..len)?;
        bytes = &rest[len..];
        frames.push(Frame {
            id: u32::from_be_bytes(*id),
            key: key == 1,
            capture_us: u64::from_be_bytes(*capture_us),
            data: data.to_vec(),
        });
    }
    (!frames.is_empty()).then_some((size, frames))
}
