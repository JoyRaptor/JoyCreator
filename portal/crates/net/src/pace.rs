//! While somebody points, types or draws, files leave the link some room: sent as fast as the link takes them they
//! wait in its queue, and input waits behind them. Files then go at a share of the speed they had; a second after the
//! hand rests, at full speed again.

use std::sync::atomic::{AtomicU64, Ordering};
use std::time::{Duration, Instant};

/// Input this recent counts as being used.
const RECENT: Duration = Duration::from_millis(1000);
/// The share of the measured speed that files keep while input is used.
const SHARE: f64 = 0.8;
/// Written at once while pacing.
pub(crate) const SIP: usize = 8 * 1024;
/// A sleep may end late by about this; that much is caught up, no more.
const SLACK: Duration = Duration::from_millis(16);
/// Speed is measured over at least this long.
const WINDOW: Duration = Duration::from_millis(250);
/// A pause this long ends a measurement: nothing was waiting to go.
const GAP: Duration = Duration::from_millis(100);

/// When input last went or came, one for all connections of this device.
pub(crate) struct Busy {
    since: Instant,
    /// Milliseconds after `since`, plus one; 0 is never.
    last: AtomicU64,
}

impl Default for Busy {
    fn default() -> Self {
        Self { since: Instant::now(), last: AtomicU64::new(0) }
    }
}

impl Busy {
    pub fn mark(&self) {
        self.last.store(self.since.elapsed().as_millis() as u64 + 1, Ordering::Relaxed);
    }

    /// A frame of the input lane: only pointer, keys and pen count, not the keep-alive talk of that lane.
    pub fn heard(&self, frame: &[u8]) {
        if frame.first() == Some(&1) {
            self.mark();
        }
    }

    fn used(&self) -> bool {
        let last = self.last.load(Ordering::Relaxed);
        last != 0 && self.since.elapsed().saturating_sub(Duration::from_millis(last - 1)) < RECENT
    }
}

/// The pace of one connection's files.
#[derive(Default)]
pub(crate) struct Pace {
    /// Bytes a second, as measured while not holding back.
    speed: f64,
    /// Since when, what the connection had sent then, and whether this is the first stretch, which only fills the
    /// buffers.
    window: Option<(Instant, u64, bool)>,
    wrote: Option<Instant>,
    due: Option<Instant>,
}

impl Pace {
    /// How long to wait before writing `bytes`.
    pub fn wait(&mut self, busy: &Busy, bytes: usize, now: Instant) -> Duration {
        if !busy.used() || self.speed <= 0.0 {
            self.due = None;
            return Duration::ZERO;
        }
        let earliest = now.checked_sub(SLACK).unwrap_or(now);
        let due = self.due.map_or(now, |d| d.max(earliest));
        self.due = Some(due + Duration::from_secs_f64(bytes as f64 / (self.speed * SHARE)));
        due.saturating_duration_since(now)
    }

    /// Something has been written. `sent` is all the connection has put on the wire so far: the speed is what leaves,
    /// not what is taken into buffers. It is measured while nothing is held back, or while there is no measure yet.
    pub fn wrote(&mut self, busy: &Busy, sent: impl FnOnce() -> u64, now: Instant) {
        let paused = self.wrote.is_none_or(|w| now.duration_since(w) > GAP);
        self.wrote = Some(now);
        if busy.used() && self.speed > 0.0 {
            self.window = None;
            return;
        }
        match self.window {
            Some((since, before, first)) if !paused => {
                let long = now.duration_since(since);
                if long >= WINDOW {
                    let total = sent();
                    let speed = total.saturating_sub(before) as f64 / long.as_secs_f64();
                    if !first {
                        self.speed = if self.speed > 0.0 { (self.speed + speed) / 2.0 } else { speed };
                    }
                    self.window = Some((now, total, false));
                }
            }
            _ => self.window = Some((now, sent(), true)),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn files_hold_back_while_input_is_used_and_not_after() {
        let (busy, mut pace, start) = (Busy::default(), Pace::default(), Instant::now());
        for n in 0..=75 {
            pace.wrote(&busy, || 10_000 * n, start + Duration::from_millis(10 * n));
        }
        assert!((pace.speed - 1_000_000.0).abs() < 1.0, "{}", pace.speed);
        assert_eq!(pace.wait(&busy, SIP, start), Duration::ZERO);
        busy.heard(&[0, 1]);
        assert_eq!(pace.wait(&busy, SIP, start), Duration::ZERO, "a ping is no input");
        busy.heard(&[1, 0]);
        let at = Instant::now();
        let waits: Vec<_> = (0..3).map(|_| pace.wait(&busy, 8000, at)).collect();
        assert_eq!(waits[2], Duration::from_millis(20), "8000 bytes at 800 000 a second");
    }
}
