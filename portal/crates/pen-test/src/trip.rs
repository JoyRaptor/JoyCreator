//! Messages as they would come from another device: turned into bytes and back, every limit checked.

use joyportal_contract::messages::{HEAD, Pen, PenGone};
use joyportal_contract::pen::Point;
use joyportal_contract::wire::{Field, List, Reader};
use joyportal_contract::{Bad, Kind, Message};

/// One frame of bytes back into a message.
pub fn open(frame: &[u8]) -> Result<Message, Bad> {
    let mut r = Reader::new(frame);
    let kind = u16::take(&mut r)?;
    let len = u32::take(&mut r)? as usize;
    let _number = u64::take(&mut r)?;
    let body = &frame[HEAD..];
    if body.len() != len {
        return Err(Bad::TooLong);
    }
    Message::decode(Kind::from_number(kind).ok_or(Bad::TooLong)?, body)
}

/// Numbers streams, points and frames, and gives the bytes to send.
#[derive(Default)]
pub struct Packer {
    stream: u32,
    points: u64,
    frame: u64,
}

impl Packer {
    /// Points of the pen now in range, at most 64 to a frame.
    pub fn points(&mut self, screen: u8, points: &[Point]) -> Result<Vec<Vec<u8>>, Bad> {
        let mut out = Vec::new();
        for some in points.chunks(64) {
            let m = Message::Pen(Pen {
                stream: self.stream,
                first: self.points,
                screen,
                points: List::new(some.to_vec())?,
            });
            out.push(self.bytes(&m)?);
            self.points += some.len() as u64;
        }
        Ok(out)
    }

    /// The pen left. The next points begin a new stream.
    pub fn gone(&mut self) -> Result<Vec<u8>, Bad> {
        let m = Message::PenGone(PenGone {
            stream: self.stream,
            points: self.points,
        });
        self.stream += 1;
        self.points = 0;
        self.bytes(&m)
    }

    fn bytes(&mut self, m: &Message) -> Result<Vec<u8>, Bad> {
        self.frame += 1;
        m.frame(self.frame - 1)
    }
}
