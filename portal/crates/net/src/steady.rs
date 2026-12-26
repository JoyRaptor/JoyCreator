//! Congestion control for weak links: the shape of BBR (version 1). It sends at the speed the link has lately
//! delivered and keeps about two round trips' worth on the way, so lost packets do not halve it and the queue in
//! front of the link, where a key press would have to wait, stays short.
//!
//! Cubic, QUIC's usual, and BBR version 3 both read loss as "too fast". Weak Wi-Fi and mobile links lose a few
//! packets in every hundred whatever the speed: on the test link each of them used a tenth to a third of it.

use std::{
    any::Any,
    collections::VecDeque,
    sync::Arc,
    time::{Duration, Instant},
};

use noq_proto::{
    RttEstimator,
    congestion::{Controller, ControllerFactory},
};

/// The window while looking for the link's speed: it doubles every round trip.
const STARTUP_GAIN: f64 = 2.0;
/// On the way at once: a quarter more than fills the link, and what arrives in this long, for the answers that are
/// held back or clumped (radio links, coarse timers). The quarter is what finds a faster link; both together are the
/// longest a key press waits in our own queue.
const CWND_GAIN: f64 = 1.25;
const ANSWER_LATE: f64 = 0.02;
/// While the round trip stays this close to the shortest, no queue of ours is in the way and there may be this much on
/// the way, in seconds of the measured speed. Without it, answers held back on a very short link made the window, and
/// with it the measured speed, shrink on every round (a tenth of loopback's speed).
const NO_QUEUE: Duration = Duration::from_millis(30);
const OPEN_WINDOW: f64 = 0.06;
/// Round trips the best speed is remembered for.
const BW_ROUNDS: u64 = 10;
/// The shortest round trip is looked for again after this long.
const RTT_KEPT: Duration = Duration::from_secs(10);
const RTT_PROBE: Duration = Duration::from_millis(200);
/// More loss than this in one round trip is taken to be our own doing.
const HEAVY_LOSS: f64 = 0.2;

#[derive(Debug, Default)]
pub(crate) struct SteadyConfig;

impl ControllerFactory for SteadyConfig {
    fn build(self: Arc<Self>, now: Instant, mtu: u16) -> Box<dyn Controller> {
        Box::new(Steady::new(now, mtu))
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Mode {
    Startup,
    Drain,
    Cruise,
}

#[derive(Debug, Clone)]
struct Steady {
    mtu: u64,
    mode: Mode,
    delivered: u64,
    /// When each batch of acknowledgements came, and how much had arrived by then.
    history: VecDeque<(Instant, u64)>,
    /// Best speed (bytes a second) of recent round trips, by `bw_round`.
    speeds: VecDeque<(u64, f64)>,
    /// Counts round trips in which we had as much to send as we were allowed.
    bw_round: u64,
    round_start: Instant,
    round_limited: bool,
    round_delivered: u64,
    round_lost: u64,
    min_rtt: Option<(Duration, Instant)>,
    /// The round trip as it is just now.
    rtt: Duration,
    probe_rtt_until: Option<Instant>,
    best: f64,
    flat_rounds: u8,
}

impl Steady {
    fn new(now: Instant, mtu: u16) -> Self {
        Self {
            mtu: u64::from(mtu),
            mode: Mode::Startup,
            delivered: 0,
            history: VecDeque::from([(now, 0)]),
            speeds: VecDeque::new(),
            bw_round: 0,
            round_start: now,
            round_limited: true,
            round_delivered: 0,
            round_lost: 0,
            min_rtt: None,
            rtt: Duration::ZERO,
            probe_rtt_until: None,
            best: 0.0,
            flat_rounds: 0,
        }
    }

    /// The speed the link has lately delivered, bytes a second.
    fn speed(&self) -> f64 {
        self.speeds.iter().map(|s| s.1).fold(0.0, f64::max)
    }

    /// What fills the link for one shortest round trip.
    fn pipe(&self) -> Option<f64> {
        let rtt = self.min_rtt?.0.as_secs_f64();
        Some(self.speed() * rtt).filter(|p| *p > 0.0)
    }

    fn end_round(&mut self, now: Instant) {
        let lost = self.round_lost as f64;
        if lost > HEAVY_LOSS * (lost + self.round_delivered as f64) && lost > 4.0 * self.mtu as f64 {
            for s in &mut self.speeds {
                s.1 *= 0.85;
            }
            if self.mode == Mode::Startup {
                self.mode = Mode::Drain;
            }
        }
        // A round trip with little to send says nothing about the link.
        if !self.round_limited {
            self.bw_round += 1;
            while self
                .speeds
                .front()
                .is_some_and(|s| s.0 + BW_ROUNDS < self.bw_round)
                && self.speeds.len() > 1
            {
                self.speeds.pop_front();
            }
            if self.mode == Mode::Startup {
                let speed = self.speed();
                if speed >= self.best * 1.25 {
                    self.best = speed;
                    self.flat_rounds = 0;
                } else {
                    self.flat_rounds += 1;
                    if self.flat_rounds >= 3 {
                        self.mode = Mode::Drain;
                    }
                }
            }
        }
        self.round_start = now;
        self.round_limited = true;
        self.round_delivered = 0;
        self.round_lost = 0;
    }

}

impl Controller for Steady {
    fn on_ack(
        &mut self,
        now: Instant,
        sent: Instant,
        bytes: u64,
        _pn: u64,
        app_limited: bool,
        rtt: &RttEstimator,
    ) {
        self.delivered += bytes;
        self.round_delivered += bytes;
        // The newest batch before this packet left: what arrived since then took until now.
        let from = self
            .history
            .iter()
            .rev()
            .find(|h| h.0 <= sent)
            .or(self.history.front());
        if let Some(&(then, had)) = from {
            let took = now.saturating_duration_since(then).as_secs_f64();
            if took > 0.001 {
                let speed = (self.delivered - had) as f64 / took;
                // With little to send, only a higher speed than known says something.
                if !app_limited || speed > self.speed() {
                    self.speeds.push_back((self.bw_round, speed));
                }
            }
        }
        self.round_limited &= app_limited;
        self.rtt = rtt.get();
        let sample = rtt.get().min(now.saturating_duration_since(sent));
        let stale = self.min_rtt.is_some_and(|m| now - m.1 > RTT_KEPT);
        if self.min_rtt.is_none_or(|m| sample <= m.0) {
            self.min_rtt = Some((sample, now));
        } else if stale {
            // Look with an almost empty link, or the queue we made would be counted as distance.
            self.min_rtt = Some((sample, now));
            self.probe_rtt_until = Some(now + RTT_PROBE.max(sample));
        }
        if sent >= self.round_start {
            self.end_round(now);
        }
    }

    fn on_end_acks(&mut self, now: Instant, in_flight: u64, _: bool, _: Option<u64>) {
        self.history.push_back((now, self.delivered));
        let old = self.min_rtt.map_or(Duration::from_secs(2), |m| m.0 * 8 + Duration::from_secs(2));
        while self.history.len() > 2 && now - self.history[1].0 > old {
            self.history.pop_front();
        }
        if self.speeds.len() > 256 {
            // Keep the best of each round trip only.
            let mut kept: VecDeque<(u64, f64)> = VecDeque::new();
            for s in self.speeds.drain(..) {
                match kept.back_mut() {
                    Some(k) if k.0 == s.0 => k.1 = k.1.max(s.1),
                    _ => kept.push_back(s),
                }
            }
            self.speeds = kept;
        }
        if self.probe_rtt_until.is_some_and(|t| now >= t) {
            self.probe_rtt_until = None;
        }
        if self.mode == Mode::Drain && self.pipe().is_none_or(|p| in_flight as f64 <= p) {
            self.mode = Mode::Cruise;
        }
    }

    fn on_congestion_event(&mut self, _: Instant, _: Instant, _: bool, _: bool, lost: u64, _: u64) {
        self.round_lost += lost;
    }

    fn on_mtu_update(&mut self, mtu: u16) {
        self.mtu = u64::from(mtu);
    }

    fn window(&self) -> u64 {
        if self.probe_rtt_until.is_some() {
            return 4 * self.mtu;
        }
        // QUIC itself spreads the window over the round trip. A speed of our own to pace at was tried: coarse timers
        // (Windows: 15.6 ms and more) made it slower than the link, which was measured, which slowed it again.
        let gain = match self.mode {
            Mode::Startup => STARTUP_GAIN,
            Mode::Drain => 1.0,
            Mode::Cruise => CWND_GAIN,
        };
        let mut want = self
            .pipe()
            .map_or(0, |p| (p * gain + self.speed() * ANSWER_LATE) as u64);
        if self.min_rtt.is_some_and(|m| self.rtt < m.0 + NO_QUEUE) {
            want = want.max((self.speed() * OPEN_WINDOW) as u64);
        }
        // Acknowledgements arrive in clumps on Wi-Fi: a few packets of room beyond the sum.
        let floor = if self.mode == Mode::Startup {
            self.initial_window()
        } else {
            8 * self.mtu
        };
        want.max(floor)
    }

    fn clone_box(&self) -> Box<dyn Controller> {
        Box::new(self.clone())
    }

    fn initial_window(&self) -> u64 {
        10 * self.mtu
    }

    fn into_any(self: Box<Self>) -> Box<dyn Any> {
        self
    }
}
