//! When the next picture may be made, and how many bits it may have. Judged only by what the far side says it got.
//!
//! The rule that keeps the picture current: nothing is made while more than about one round trip and a little of
//! pictures is still on the way. So on a slow link there are fewer and softer pictures, never late ones, and there is
//! never a long queue in front of anything else.

use std::collections::VecDeque;

/// How much beyond the bare round trip may be on the way.
const SLACK_US: u64 = 60_000;
/// A picture that waited this much longer than the link needs says the link is full.
const FULL_US: u64 = 60_000;
/// Less than this says there is room.
const ROOM_US: u64 = 25_000;
const MIN_BPS: u64 = 300_000;
const MAX_BPS: u64 = 30_000_000;

/// The pace of one watch.
pub struct Pacer {
    bps: u64,
    fps: u64,
    /// On the way: number, bytes, when sent.
    way: VecDeque<(u32, usize, u64)>,
    bytes: usize,
    /// Round trips of the last seconds: when, how long.
    rtts: VecDeque<(u64, u64)>,
    /// What arrived lately: when, bytes.
    came: VecDeque<(u64, usize)>,
    changed_us: u64,
    /// What the link carried when it was last full.
    ceiling: u64,
}

impl Pacer {
    /// Starts at `bps` bits a second, at most `fps` pictures a second.
    pub fn new(bps: u32, fps: u32) -> Pacer {
        Pacer {
            bps: u64::from(bps).clamp(MIN_BPS, MAX_BPS),
            fps: u64::from(fps.max(1)),
            way: VecDeque::new(),
            bytes: 0,
            rtts: VecDeque::new(),
            came: VecDeque::new(),
            changed_us: 0,
            ceiling: u64::MAX,
        }
    }

    /// Bits a second the encoder should aim at.
    pub fn bitrate(&self) -> u32 {
        self.bps as u32
    }

    fn base_rtt(&self) -> u64 {
        self.rtts.iter().map(|r| r.1).min().unwrap_or(100_000)
    }

    /// Whether another picture may be made now.
    pub fn may_send(&self) -> bool {
        let span = self.base_rtt() + SLACK_US;
        let window = (self.bps / 8 * span / 1_000_000).max(24 * 1024);
        let pictures = (self.fps * span / 1_000_000).max(2);
        (self.bytes as u64) < window && (self.way.len() as u64) < pictures
    }

    /// A picture was handed to the link.
    pub fn sent(&mut self, seq: u32, bytes: usize, now_us: u64) {
        self.way.push_back((seq, bytes, now_us));
        self.bytes += bytes;
    }

    /// The far side has it. Those before it are there too: the lane keeps order.
    pub fn got(&mut self, seq: u32, now_us: u64) {
        let Some(at) = self.way.iter().position(|w| w.0 == seq) else {
            return;
        };
        let (_, size, sent) = self.way[at];
        for (_, b, _) in self.way.drain(..=at) {
            self.bytes -= b;
            self.came.push_back((now_us, b));
        }
        let took = now_us.saturating_sub(sent);
        // The picture's own length on the wire is not waiting.
        let rtt = took.saturating_sub(size as u64 * 8_000_000 / self.bps);
        self.rtts.push_back((now_us, rtt.max(1_000)));
        while self
            .rtts
            .front()
            .is_some_and(|r| now_us - r.0 > 10_000_000)
        {
            self.rtts.pop_front();
        }
        while self.came.front().is_some_and(|c| now_us - c.0 > 1_000_000) {
            self.came.pop_front();
        }
        let wait = rtt.saturating_sub(self.base_rtt());
        let since = now_us.saturating_sub(self.changed_us);
        let arriving: u64 = self.came.iter().map(|c| c.1 as u64 * 8).sum();
        if wait > FULL_US && since > 400_000 {
            // What got through is what it carries; never more than now, never less than half of now.
            self.bps = (arriving * 85 / 100).clamp(self.bps / 2, self.bps * 85 / 100);
            self.ceiling = arriving;
            self.changed_us = now_us;
        } else if wait < ROOM_US && since > 300_000 && arriving > self.bps / 3 {
            // Only when the pictures use what there is: a still screen proves nothing.
            // Quickly up to near what it last carried, then feeling the way.
            self.bps += if self.bps < self.ceiling / 100 * 80 {
                self.bps / 10 + 50_000
            } else {
                // Room above it for a long while says the link got better.
                if since > 5_000_000 {
                    self.ceiling = u64::MAX;
                }
                self.bps / 50
            };
            self.changed_us = now_us;
        }
        self.bps = self.bps.clamp(MIN_BPS, MAX_BPS);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A screen that changes all the time over a link of `cap` bits a second and `rtt` there and back. Gives the
    /// pictures a second, the bitrate at the end and the 95th of a picture's way, in ms, over the second half.
    fn run(cap: u64, rtt_us: u64, start: u32) -> (f64, u32, u64) {
        let mut p = Pacer::new(start, 60);
        let (mut free_at, mut seq) = (0u64, 0u32);
        let mut way: VecDeque<(u32, u64, u64)> = VecDeque::new();
        let mut ages = Vec::new();
        const END: u64 = 30_000_000;
        for now in (0..END).step_by(1000) {
            while way.front().is_some_and(|w| w.1 <= now) {
                let (s, _, made) = way.pop_front().unwrap();
                p.got(s, now);
                if now > END / 2 {
                    ages.push((now - made - rtt_us / 2) / 1000);
                }
            }
            if now % 16_000 == 0 && p.may_send() {
                let bytes = (u64::from(p.bitrate()) / 8 / 60) as usize;
                p.sent(seq, bytes, now);
                free_at = free_at.max(now) + bytes as u64 * 8_000_000 / cap;
                way.push_back((seq, free_at + rtt_us, now));
                seq += 1;
            }
        }
        ages.sort_unstable();
        let fps = ages.len() as f64 / (END / 2) as f64 * 1e6;
        (fps, p.bitrate(), ages[ages.len() * 95 / 100])
    }

    #[test]
    fn settles_under_a_slow_link_and_stays_current() {
        for (cap, rtt) in [(2_000_000, 120_000), (8_000_000, 60_000), (500_000, 300_000)] {
            let (fps, bps, age) = run(cap, rtt, 6_000_000);
            println!("{cap} {rtt}: {fps:.1} a second, {bps} bit/s, 95th {age} ms");
            assert!(u64::from(bps) < cap * 13 / 10, "too fast: {bps} on {cap}");
            assert!(u64::from(bps) > cap / 3, "too slow: {bps} on {cap}");
            assert!(age < rtt / 2000 + 160, "late: {age} ms");
            assert!(fps > 8.0, "{fps}");
        }
    }

    #[test]
    fn uses_a_fast_link() {
        let (fps, bps, age) = run(1_000_000_000, 6_000, 4_000_000);
        println!("fast: {fps:.1} a second, {bps} bit/s, {age} ms");
        assert!(bps > 15_000_000 && fps > 55.0 && age < 60, "{bps} {fps} {age}");
    }
}
