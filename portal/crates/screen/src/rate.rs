//! Fitting the bitrate to the link.
//!
//! Lane 3 comes after lane 2 in the contract, so a big file would starve the screen; and a greedy screen
//! over a transport without that rule would starve files. So the two share: while files wait, the screen
//! may use [`SCREEN_SHARE`] of the measured link and files get the rest.

/// The screen's part of the link while files are waiting, in percent.
pub const SCREEN_SHARE: u64 = 70;

/// What happened on the link since the last look.
#[derive(Debug, Clone, Copy)]
pub struct Report {
    /// Screen bytes per second that left, as bits.
    pub sent_bps: u64,
    /// Bits per second of everything else (files) that left.
    pub other_bps: u64,
    /// How old the oldest screen frame still waiting is, microseconds.
    pub waiting_us: u64,
    /// True when file pieces are queued.
    pub files_waiting: bool,
}

/// Additive increase, multiplicative decrease.
#[derive(Debug, Clone)]
pub struct Rate {
    bps: u64,
    min: u64,
    max: u64,
    target_wait_us: u64,
}

impl Rate {
    /// Starts at `start` bits per second and stays inside `min..=max`.
    pub fn new(start: u64, min: u64, max: u64) -> Self {
        Self {
            bps: start.clamp(min, max),
            min,
            max,
            target_wait_us: 50_000,
        }
    }

    /// The bitrate to give the encoder now. Call a few times a second.
    pub fn update(&mut self, r: Report) -> u64 {
        if r.waiting_us > self.target_wait_us {
            // The link is full: what got through is what it carries.
            let link = r.sent_bps + r.other_bps;
            let fair = if r.files_waiting {
                link * SCREEN_SHARE / 100
            } else {
                link * 85 / 100
            };
            self.bps = self.bps.min(fair);
        } else if r.files_waiting {
            // Files fill what the screen leaves, so the two together show what the link carries. Hold the
            // share of that,
            // creeping up to find room.
            let fair = (r.sent_bps + r.other_bps) * SCREEN_SHARE / 100;
            self.bps = (self.bps + self.max / 100).min(fair.max(self.bps * 95 / 100));
        } else {
            self.bps += self.max / 40;
        }
        self.bps = self.bps.clamp(self.min, self.max);
        self.bps
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A link of `cap` bits per second shared as the lanes would: the screen first here, the worst case
    /// for files.
    fn run(cap: u64, files: bool) -> (u64, u64) {
        let mut rate = Rate::new(20_000_000, 500_000, 40_000_000);
        let (mut backlog, mut screen_total, mut file_total) = (0u64, 0, 0);
        for step in 0..400 {
            let offered = backlog + rate.bps / 10;
            let sent = offered.min(cap / 10);
            backlog = (offered - sent).min(cap); // the send queue drops what is older
            let other = if files { cap / 10 - sent } else { 0 };
            let wait = backlog * 1_000_000 / cap;
            rate.update(Report {
                sent_bps: sent * 10,
                other_bps: other * 10,
                waiting_us: wait,
                files_waiting: files,
            });
            if step >= 200 {
                screen_total += sent;
                file_total += other;
            }
        }
        (screen_total / 20, file_total / 20)
    }

    #[test]
    fn follows_a_slow_link() {
        let (screen, _) = run(8_000_000, false);
        assert!((5_000_000..=8_000_000).contains(&screen), "{screen}");
    }

    #[test]
    fn leaves_room_for_files() {
        let (screen, files) = run(10_000_000, true);
        assert!(files >= 2_000_000, "files {files}");
        assert!(screen >= 4_000_000, "screen {screen}");
    }

    #[test]
    fn uses_a_fast_link() {
        let (screen, _) = run(1_000_000_000, false);
        assert!(screen >= 39_000_000);
    }
}
