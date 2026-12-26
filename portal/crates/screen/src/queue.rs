//! Frames waiting for the lane. A slow link must not make the picture late.
//!
//! The stream has only forward references, so a dropped delta frame makes every later one undecodable
//! until the next key frame. So: when the oldest waiting frame is too old, everything not yet started is
//! thrown away, a key frame is asked for, and delta frames are refused until it arrives. A frame already
//! being sent is finished (it has left the queue).

use std::collections::VecDeque;

use crate::Frame;

/// The queue between the encoder and the lane.
pub struct SendQueue {
    waiting: VecDeque<Frame>,
    max_age_us: u64,
    need_key: bool,
    /// Frames thrown away so far.
    pub dropped: u64,
}

impl SendQueue {
    /// `max_age_us`: how old a waiting frame may be before the queue is cleared.
    pub fn new(max_age_us: u64) -> Self {
        // A stream begins with a key frame.
        Self {
            waiting: VecDeque::new(),
            max_age_us,
            need_key: true,
            dropped: 0,
        }
    }

    /// Takes an encoded frame. Returns true when the caller must ask the encoder for a key frame.
    #[must_use]
    pub fn push(&mut self, f: Frame, now_us: u64) -> bool {
        if f.key {
            // Nothing before a key frame is needed any more.
            self.dropped += self.waiting.len() as u64;
            self.waiting.clear();
            self.need_key = false;
            self.waiting.push_back(f);
            return false;
        }
        if self.need_key {
            self.dropped += 1;
            return false; // already asked
        }
        self.waiting.push_back(f);
        self.expire(now_us)
    }

    /// The next frame to send, or nothing. The flag says a key frame must be asked for.
    #[must_use]
    pub fn pop(&mut self, now_us: u64) -> (Option<Frame>, bool) {
        let ask = self.expire(now_us);
        (self.waiting.pop_front(), ask)
    }

    /// Frames waiting now.
    pub fn len(&self) -> usize {
        self.waiting.len()
    }

    /// Nothing waiting.
    pub fn is_empty(&self) -> bool {
        self.waiting.is_empty()
    }

    fn expire(&mut self, now_us: u64) -> bool {
        // A lone key frame is never thrown away for age: without it nothing can be shown.
        let stale = self.waiting.front().is_some_and(|f| {
            now_us.saturating_sub(f.capture_us) > self.max_age_us
                && !(f.key && self.waiting.len() == 1)
        });
        if stale {
            self.dropped += self.waiting.len() as u64;
            self.waiting.clear();
            self.need_key = true;
        }
        stale
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn f(id: u32, key: bool, t: u64) -> Frame {
        Frame {
            id,
            key,
            capture_us: t,
            data: vec![0],
        }
    }

    #[test]
    fn keeps_order_when_the_link_keeps_up() {
        let mut q = SendQueue::new(100);
        assert!(!q.push(f(0, true, 0), 0));
        assert!(!q.push(f(1, false, 10), 10));
        assert_eq!(q.pop(20).0.unwrap().id, 0);
        assert_eq!(q.pop(20).0.unwrap().id, 1);
    }

    /// The decoder's rule: every delta must follow the frame just before it.
    #[test]
    fn slow_link_never_breaks_the_chain() {
        let mut q = SendQueue::new(100);
        let (mut last, mut got, mut want_key, mut id) = (None::<u32>, 0, false, 0);
        for t in (0..20_000u64).step_by(16) {
            let key = id == 0 || want_key;
            want_key = false;
            want_key |= q.push(f(id, key, t), t);
            id += 1;
            if t % 64 == 0 {
                let (frame, ask) = q.pop(t);
                want_key |= ask;
                if let Some(frame) = frame {
                    assert!(t - frame.capture_us <= 100 || frame.key);
                    assert!(
                        frame.key || last == Some(frame.id - 1),
                        "broken at {}",
                        frame.id
                    );
                    last = Some(frame.id);
                    got += 1;
                }
            }
        }
        assert!(got > 100 && q.dropped > 100);
    }
}
