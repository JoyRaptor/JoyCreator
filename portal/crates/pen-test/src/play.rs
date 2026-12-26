//! Plays recorded messages with the timing they had.

use std::time::{Duration, Instant};

use crate::sender::{Glass, Sender, Why};
use crate::trip;

/// One frame of bytes, and when it belongs, in microseconds from the start.
pub type Timed = (u64, Vec<u8>);

/// How it ended.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum End {
    /// All of it was given.
    Done,
    /// Someone stopped it. The pen was lifted.
    Stopped,
    /// The pen was lifted early.
    Lifted(Why),
}

/// Plays all, asking `stop` at least every 2 ms.
pub fn play<G: Glass>(
    sender: &mut Sender<G>,
    frames: &[Timed],
    mut stop: impl FnMut() -> bool,
) -> End {
    let start = Instant::now();
    for (at, bytes) in frames {
        let due = Duration::from_micros(*at);
        loop {
            if stop() {
                sender.gone();
                return End::Stopped;
            }
            sender.alive();
            if let Err(why) = sender.tick() {
                return End::Lifted(why);
            }
            let left = due.saturating_sub(start.elapsed());
            if left.is_zero() {
                break;
            }
            if left > Duration::from_micros(1500) {
                std::thread::sleep(
                    (left - Duration::from_micros(1000)).min(Duration::from_millis(2)),
                );
            } else {
                std::hint::spin_loop();
            }
        }
        // Bytes that do not hold a message would have ended the connection, and with it the pen.
        let Ok(m) = trip::open(bytes) else {
            sender.gone();
            return End::Lifted(Why::Hole);
        };
        if let Err(why) = sender.take(&m) {
            return End::Lifted(why);
        }
    }
    End::Done
}
