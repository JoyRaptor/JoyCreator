//! Length-prefixed frames, and telling a cancel apart from a cut.

use iroh::endpoint::{ReadError, RecvStream, SendStream, VarInt, WriteError};

pub(crate) const CANCEL: u32 = 1;
pub(crate) const REFUSED: u32 = 2;
pub(crate) const TOO_BIG: u32 = 3;
pub(crate) const BAD: u32 = 4;
pub(crate) const DUPLICATE: u32 = 5;
pub(crate) const BYE: u32 = 6;

pub(crate) fn code(c: u32) -> VarInt {
    VarInt::from_u32(c)
}

/// Why a stream stopped working.
#[derive(Debug, Clone, PartialEq, Eq)]
pub(crate) enum Fault {
    /// The other side cancelled on purpose.
    Cancelled,
    /// The other side does not allow this.
    Refused,
    /// A frame was too long or made no sense.
    Bad(String),
    /// The connection or stream was cut. Worth trying again.
    Lost(String),
}

fn from_code(c: VarInt, what: &str) -> Fault {
    if c == code(CANCEL) {
        Fault::Cancelled
    } else if c == code(REFUSED) {
        Fault::Refused
    } else {
        Fault::Lost(format!("{what} with code {c}"))
    }
}

impl From<ReadError> for Fault {
    fn from(e: ReadError) -> Self {
        match e {
            ReadError::Reset(c) => from_code(c, "stream reset"),
            other => Fault::Lost(other.to_string()),
        }
    }
}

impl From<WriteError> for Fault {
    fn from(e: WriteError) -> Self {
        match e {
            WriteError::Stopped(c) => from_code(c, "stream stopped"),
            other => Fault::Lost(other.to_string()),
        }
    }
}

pub(crate) async fn write_frame(s: &mut SendStream, body: &[u8]) -> Result<(), Fault> {
    let len = u32::try_from(body.len()).map_err(|_| Fault::Bad("frame too long".into()))?;
    s.write_all(&len.to_le_bytes()).await?;
    s.write_all(body).await?;
    Ok(())
}

/// Fills `buf`. `Ok(false)` means the stream ended cleanly before the first byte.
async fn fill(r: &mut RecvStream, buf: &mut [u8]) -> Result<bool, Fault> {
    let mut at = 0;
    while at < buf.len() {
        match r.read(&mut buf[at..]).await? {
            Some(n) => at += n,
            None if at == 0 => return Ok(false),
            None => return Err(Fault::Lost("stream ended inside a frame".into())),
        }
    }
    Ok(true)
}

/// Reads one frame of at most `cap` bytes. Memory grows only as bytes really
/// arrive, never to what the peer merely claims.
pub(crate) async fn read_frame(r: &mut RecvStream, cap: usize) -> Result<Option<Vec<u8>>, Fault> {
    let mut head = [0u8; 4];
    if !fill(r, &mut head).await? {
        return Ok(None);
    }
    let len = u32::from_le_bytes(head) as usize;
    if len > cap {
        let _ = r.stop(code(TOO_BIG));
        return Err(Fault::Bad(format!("frame of {len} bytes is over {cap}")));
    }
    let mut body = Vec::new();
    let mut piece = [0u8; 8192];
    while body.len() < len {
        let want = piece.len().min(len - body.len());
        match r.read(&mut piece[..want]).await? {
            Some(n) => body.extend_from_slice(&piece[..n]),
            None => return Err(Fault::Lost("stream ended inside a frame".into())),
        }
    }
    Ok(Some(body))
}
