//! A device that goes mute without closing, over a wire with a clock set by hand.

use joyportal_contract::door::{Peer, Rights};
use joyportal_contract::messages::*;
use joyportal_contract::pairing::Card;
use joyportal_contract::wire::Line;
use joyportal_contract::{DeviceId, Door, Lane, Message};
use joyportal_link::{Heard, Link, LinkError, Network, Talk};
use joyportal_pretend::Air;
use std::collections::VecDeque;
use std::sync::atomic::{AtomicBool, AtomicU64, AtomicUsize, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Duration;

#[derive(Default)]
struct Way {
    now: AtomicU64,
    mute: AtomicBool,
    delay: AtomicU64,
    jitter: AtomicU64,
}

/// One end: what it sends waits `delay` (and up to `jitter`) in order; while mute, nothing arrives, nothing is lost.
struct End {
    inner: Arc<dyn Link>,
    way: Arc<Way>,
    queue: Mutex<VecDeque<(u64, Lane, Vec<u8>)>>,
    sent: AtomicUsize,
}

impl End {
    fn pump(&self) {
        let now = self.way.now.load(Ordering::SeqCst);
        if self.way.mute.load(Ordering::SeqCst) {
            return;
        }
        let mut q = self.queue.lock().unwrap();
        while q.front().is_some_and(|f| f.0 <= now) {
            let (_, lane, b) = q.pop_front().unwrap();
            self.inner.send(lane, &b).unwrap();
        }
    }
}

impl Link for End {
    fn peer(&self) -> DeviceId {
        self.inner.peer()
    }
    fn send(&self, lane: Lane, bytes: &[u8]) -> Result<(), LinkError> {
        let n = self.sent.fetch_add(1, Ordering::SeqCst) as u64;
        let now = self.way.now.load(Ordering::SeqCst);
        let jitter = self.way.jitter.load(Ordering::SeqCst);
        let at = now + self.way.delay.load(Ordering::SeqCst) + if jitter == 0 { 0 } else { n * 7919 % jitter };
        let mut q = self.queue.lock().unwrap();
        let at = q.back().map_or(at, |b| at.max(b.0));
        q.push_back((at, lane, bytes.to_vec()));
        Ok(())
    }
    fn recv(&self, wait: Duration) -> Result<Option<(Lane, Vec<u8>)>, LinkError> {
        self.inner.recv(wait)
    }
    fn room(&self, lane: Lane) -> usize {
        self.inner.room(lane)
    }
    fn route(&self) -> joyportal_contract::engine::Route {
        self.inner.route()
    }
    fn close(&self) {
        self.inner.close()
    }
}

struct Pair {
    way: Arc<Way>,
    ends: [Arc<End>; 2],
    talks: [Talk; 2],
    /// Keys that arrived on the second device: usage and down.
    got: Vec<(u16, bool)>,
}

impl Pair {
    fn new() -> Pair {
        let air = Air::new();
        let (a, b) = (air.join("a"), air.join("b"));
        let way = Arc::new(Way::default());
        let la = a.connect(&b.me()).unwrap();
        let lb = b.accept(Duration::ZERO).unwrap().unwrap();
        let end = |inner| Arc::new(End { inner, way: way.clone(), queue: Mutex::default(), sent: AtomicUsize::new(0) });
        let ends = [end(la), end(lb)];
        let talk = |me: DeviceId, other: DeviceId, link: Arc<End>| {
            let mut door = Door::new(me);
            door.restore(other, Peer { name: Line::tidy("x"), device: DeviceKind::Windows, rights: Rights::MINE });
            let card = Card { device: DeviceKind::Windows, name: Line::tidy("x") };
            Talk::new(link, Arc::new(Mutex::new(door)), card)
        };
        let talks = [talk(a.me(), b.me(), ends[0].clone()), talk(b.me(), a.me(), ends[1].clone())];
        let mut pair = Pair { way, ends, talks, got: Vec::new() };
        pair.run(500);
        assert!(pair.talks[0].is_ready() && pair.talks[1].is_ready());
        pair
    }

    fn now(&self) -> u64 {
        self.way.now.load(Ordering::SeqCst)
    }

    fn run(&mut self, ms: u64) {
        for _ in 0..ms / 50 {
            let now = self.way.now.fetch_add(50, Ordering::SeqCst) + 50;
            self.ends.iter().for_each(|e| e.pump());
            for (i, talk) in self.talks.iter().enumerate() {
                for _ in 0..40 {
                    for heard in talk.listen(Duration::ZERO, now) {
                        if let Heard::Do(ok) = heard
                            && let Message::Key(k) = ok.message()
                            && i == 1
                        {
                            self.got.push((k.usage, k.down));
                        }
                    }
                }
            }
        }
    }

    fn key(&self, usage: u16, down: bool) {
        self.talks[0].send(&Key { usage, down }.into()).unwrap();
    }

    fn silent(&self) -> Option<u64> {
        self.talks[0].silent_ms(self.now())
    }

    /// How long until it is so.
    fn until(&mut self, silent: bool) -> u64 {
        let from = self.now();
        while self.silent().is_some() != silent {
            self.run(50);
            assert!(self.now() - from < 8_000);
        }
        self.now() - from
    }
}

#[test]
fn mute_is_noticed_in_two_seconds_and_back_at_once_and_nothing_new_arrives_late() {
    let mut p = Pair::new();
    p.talks[0].using(true);
    p.run(3_000);
    p.way.mute.store(true, Ordering::SeqCst);
    let noticed = p.until(true);
    assert!((1_200..=2_100).contains(&noticed), "{noticed}");
    assert!(p.silent().unwrap() >= 1_500);
    p.key(4, true);
    p.key(5, false);
    p.run(3_000);
    p.way.mute.store(false, Ordering::SeqCst);
    assert!(p.until(false) <= 200);
    p.run(500);
    assert_eq!(p.got, [(5, false)], "the press was dropped, the release was not");
}

#[test]
fn a_second_of_silence_and_a_slow_way_are_not_called_gone() {
    let mut p = Pair::new();
    p.talks[0].using(true);
    p.run(3_000);
    p.way.mute.store(true, Ordering::SeqCst);
    p.run(1_000);
    assert_eq!(p.silent(), None);
    p.way.mute.store(false, Ordering::SeqCst);
    p.run(2_000);
    assert_eq!(p.silent(), None);
    // 300 ms each way and up to 200 more.
    p.way.delay.store(300, Ordering::SeqCst);
    p.way.jitter.store(200, Ordering::SeqCst);
    for n in 0..300u16 {
        p.run(100);
        assert_eq!(p.silent(), None, "at {n}");
        p.key(4, n % 2 == 0);
    }
    p.run(2_000);
    assert_eq!(p.got.len(), 300, "nothing dropped on a slow way");
}

#[test]
fn only_a_device_in_use_is_asked_often() {
    let mut p = Pair::new();
    let count = |p: &Pair| p.ends[0].sent.load(Ordering::SeqCst);
    p.run(1_000);
    let before = count(&p);
    p.run(20_000);
    assert!(count(&p) - before <= 9, "idle: the keep-alive and its answers only");
    p.key(4, true);
    p.key(4, false);
    let before = count(&p);
    p.run(5_000);
    assert!((9..=14).contains(&(count(&p) - before)), "{}", count(&p) - before);
    p.run(10_000);
    let before = count(&p);
    p.run(10_000);
    assert!(count(&p) - before <= 5, "ten seconds after the last press it is quiet again");
}
