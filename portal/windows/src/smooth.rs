//! Evens out pointer movement that arrives in bunches. What has arrived is spread over the next few
//! milliseconds, never predicted, so it cannot overshoot. A click, key or scroll takes everything still
//! waiting first, so it lands exactly where the pointer must be.

use std::sync::{Arc, Condvar, Mutex, MutexGuard};
use std::time::{Duration, Instant};

/// How long one arrival is spread over.
pub const SPREAD: Duration = Duration::from_millis(10);
/// How often a piece goes out. The added delay is at most `SPREAD + TICK`.
pub const TICK: Duration = Duration::from_millis(3);

#[derive(Default)]
pub struct Glide {
    x: i64,
    y: i64,
    /// When the last piece went out, and when everything waiting must be gone.
    last: Option<Instant>,
    end: Option<Instant>,
}

impl Glide {
    pub fn add(&mut self, now: Instant, dx: i32, dy: i32) {
        if self.x == 0 && self.y == 0 {
            self.last = now.checked_sub(TICK);
        }
        self.x += i64::from(dx);
        self.y += i64::from(dy);
        self.end = Some(now + SPREAD);
    }

    pub fn waiting(&self) -> bool {
        self.x != 0 || self.y != 0
    }

    /// Everything still to go.
    pub fn take(&mut self) -> (i32, i32) {
        let out = (self.x as i32, self.y as i32);
        (self.x, self.y) = (0, 0);
        out
    }

    /// The piece that is due at `now`.
    pub fn step(&mut self, now: Instant) -> (i32, i32) {
        let (Some(last), Some(end)) = (self.last, self.end) else {
            return self.take();
        };
        self.last = Some(now);
        let left = end.saturating_duration_since(last).as_secs_f64();
        let gone = now.saturating_duration_since(last).as_secs_f64();
        if now + TICK / 2 >= end || left <= 0.0 {
            return self.take();
        }
        let part = (gone / left).clamp(0.0, 1.0);
        // Towards zero, so it never goes past; the rest leaves at the end.
        let (px, py) = ((self.x as f64 * part) as i64, (self.y as f64 * part) as i64);
        self.x -= px;
        self.y -= py;
        (px as i32, py as i32)
    }
}

type Move = Box<dyn Fn(i32, i32) + Send + Sync>;

struct Shared {
    glide: Mutex<Glide>,
    wake: Condvar,
    go: Move,
}

/// Feeds `go` with evened movement from its own thread.
pub struct Pointer(Arc<Shared>);

fn lock<T>(m: &Mutex<T>) -> MutexGuard<'_, T> {
    m.lock().unwrap_or_else(|e| e.into_inner())
}

impl Pointer {
    pub fn new(go: impl Fn(i32, i32) + Send + Sync + 'static) -> Self {
        let shared = Arc::new(Shared {
            glide: Mutex::default(),
            wake: Condvar::new(),
            go: Box::new(go),
        });
        let weak = Arc::downgrade(&shared);
        std::thread::spawn(move || loop {
            let Some(me) = weak.upgrade() else { break };
            let mut glide = lock(&me.glide);
            if !glide.waiting() {
                // Woken by a move; the time limit lets the thread end once the pointer is dropped.
                drop(
                    me.wake
                        .wait_timeout(glide, Duration::from_millis(200))
                        .unwrap_or_else(|e| e.into_inner()),
                );
                continue;
            }
            // Sent while the lock is held, so that a click cannot slip in between.
            let (x, y) = glide.step(Instant::now());
            if x != 0 || y != 0 {
                (me.go)(x, y);
            }
            drop(glide);
            std::thread::sleep(TICK);
        });
        Self(shared)
    }

    pub fn moved(&self, dx: i32, dy: i32) {
        lock(&self.0.glide).add(Instant::now(), dx, dy);
        self.0.wake.notify_one();
    }

    /// Sends what is still waiting now.
    pub fn flush(&self) {
        let mut glide = lock(&self.0.glide);
        let (x, y) = glide.take();
        if x != 0 || y != 0 {
            (self.0.go)(x, y);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Made up after the measured pattern of a weak Wi-Fi: bunches, then holes of 65 ms and more.
    const ARRIVALS_MS: [u64; 24] = [
        0, 16, 17, 18, 52, 66, 83, 84, 160, 161, 162, 163, 180, 197, 214, 231, 298, 299, 300, 316, 333,
        350, 351, 420,
    ];

    /// Runs the glide over the arrivals. Gives (time, x) of every piece sent.
    fn run(clicks_after: Option<usize>) -> Vec<(u64, i32)> {
        let t0 = Instant::now();
        let at = |ms| t0 + Duration::from_millis(ms);
        let mut g = Glide::default();
        let mut out = Vec::new();
        let mut next = 0;
        for ms in 0..500u64 {
            while next < ARRIVALS_MS.len() && ARRIVALS_MS[next] == ms {
                g.add(at(ms), 20, -10);
                next += 1;
                if clicks_after == Some(next) {
                    out.push((ms, g.take().0));
                }
            }
            if ms % 3 == 0 && g.waiting() {
                out.push((ms, g.step(at(ms)).0));
            }
        }
        out
    }

    #[test]
    fn no_overshoot_little_delay_and_evener() {
        let out = run(None);
        let mut sent = 0;
        for &(ms, x) in &out {
            sent += x;
            assert!(x >= 0);
            let arrived = 20 * ARRIVALS_MS.iter().filter(|&&a| a <= ms).count() as i32;
            let old = 20 * ARRIVALS_MS.iter().filter(|&&a| a + 15 <= ms).count() as i32;
            assert!(sent <= arrived, "overshoot at {ms}");
            assert!(sent >= old, "later than 15 ms at {ms}: {sent} < {old}");
        }
        assert_eq!(sent, 20 * ARRIVALS_MS.len() as i32);
        // Unsmoothed, four arrivals within 3 ms are a jump of 80 in one go.
        assert!(out.iter().map(|p| p.1).max().unwrap() < 55);
    }

    #[test]
    fn a_click_lands_where_the_pointer_must_be() {
        let out = run(Some(12));
        let at_click: i32 = out
            .iter()
            .take_while(|p| p.0 <= ARRIVALS_MS[11])
            .map(|p| p.1)
            .sum();
        assert_eq!(at_click, 240);
    }

    #[test]
    fn the_thread_delivers_everything_and_flush_is_immediate() {
        let total = Arc::new(Mutex::new((0, 0)));
        let sink = total.clone();
        let p = Pointer::new(move |x, y| {
            let mut t = lock(&sink);
            (t.0, t.1) = (t.0 + x, t.1 + y);
        });
        p.moved(100, -40);
        p.flush();
        assert_eq!(*lock(&total), (100, -40));
        p.moved(7, 7);
        std::thread::sleep(Duration::from_millis(80));
        assert_eq!(*lock(&total), (107, -33));
    }
}
