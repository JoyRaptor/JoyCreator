//! The door the engine's Host uses. One thread of its own holds the pen, so that all movements come from one place,
//! a still pen is repeated and a silent one lifted even when nobody calls.

use std::sync::mpsc::{self, Receiver, RecvTimeoutError, Sender, SyncSender};
use std::thread::JoinHandle;
use std::time::Duration;

use joyportal_contract::pen::Point;

use crate::drive::{Driver, Glass};
use crate::{PenError, Screen};

type Done = SyncSender<Result<(), PenError>>;

enum Job {
    Begin(u32, u8, Done),
    Points(u32, u64, Vec<Point>, Done),
    End(u32, Done),
    ReleaseAll(Done),
    Alive,
}

/// One other device's pen on this computer. Dropping it lifts the pen.
///
/// Every call but [`PenHost::alive`] waits until the movements are given to Windows. A late bunch of points is given
/// at once, which takes longer the bigger it is (see the README for what was measured).
pub struct PenHost {
    jobs: Option<Sender<Job>>,
    thread: Option<JoinHandle<()>>,
}

impl PenHost {
    /// A pen on this Windows computer, over all its screens (number 0 is the main one, see [`crate::win::screens`]).
    #[cfg(windows)]
    pub fn new() -> Result<PenHost, PenError> {
        PenHost::with(
            || {
                crate::win::real_pixels_on_this_thread();
                crate::win::Ink::new().map_err(PenError::NoPen)
            },
            crate::win::screens,
        )
    }

    /// A pen onto any [`Glass`]. `make` runs on the pen's thread; `screens` is asked again at each `begin`.
    pub fn with<G: Glass + 'static>(
        make: impl FnOnce() -> Result<G, PenError> + Send + 'static,
        screens: impl Fn() -> Vec<Screen> + Send + 'static,
    ) -> Result<PenHost, PenError> {
        let (jobs, todo) = mpsc::channel();
        let (ready, made) = mpsc::sync_channel(1);
        let thread = std::thread::Builder::new()
            .name("joyportal-pen".into())
            .spawn(move || match make() {
                Ok(glass) => {
                    let _ = ready.send(Ok(()));
                    work(Driver::new(glass, screens()), screens, todo);
                }
                Err(why) => {
                    let _ = ready.send(Err(why));
                }
            })
            .map_err(|_| PenError::Gone)?;
        made.recv().map_err(|_| PenError::Gone)??;
        Ok(PenHost {
            jobs: Some(jobs),
            thread: Some(thread),
        })
    }

    /// A pen stream starts, on this screen. Again for the same stream only changes the screen.
    pub fn begin(&self, stream: u32, screen: u8) -> Result<(), PenError> {
        self.ask(|done| Job::Begin(stream, screen, done))
    }

    /// Points of the stream, `first` being the number of the first one (0 at the start of a stream).
    pub fn points(&self, stream: u32, first: u64, points: &[Point]) -> Result<(), PenError> {
        self.ask(|done| Job::Points(stream, first, points.to_vec(), done))
    }

    /// The pen left range (`PenGone`).
    pub fn end(&self, stream: u32) -> Result<(), PenError> {
        self.ask(|done| Job::End(stream, done))
    }

    /// Lets go: after silence, a lost right or a lost connection. The present stream draws no more.
    pub fn release_all(&self) -> Result<(), PenError> {
        self.ask(Job::ReleaseAll)
    }

    /// Call for every message from that device, `Ping` too, or a still pen is lifted after 3 seconds.
    pub fn alive(&self) {
        if let Some(jobs) = &self.jobs {
            let _ = jobs.send(Job::Alive);
        }
    }

    fn ask(&self, job: impl FnOnce(Done) -> Job) -> Result<(), PenError> {
        let (done, answer) = mpsc::sync_channel(1);
        let jobs = self.jobs.as_ref().ok_or(PenError::Gone)?;
        jobs.send(job(done)).map_err(|_| PenError::Gone)?;
        answer.recv().map_err(|_| PenError::Gone)?
    }
}

impl Drop for PenHost {
    fn drop(&mut self) {
        self.jobs = None;
        if let Some(t) = self.thread.take() {
            let _ = t.join();
        }
    }
}

fn work<G: Glass>(mut driver: Driver<G>, screens: impl Fn() -> Vec<Screen>, todo: Receiver<Job>) {
    loop {
        match todo.recv_timeout(Duration::from_millis(10)) {
            Ok(Job::Begin(stream, screen, done)) => {
                driver.set_screens(screens());
                let _ = done.send(driver.begin(stream, screen));
            }
            Ok(Job::Points(stream, first, points, done)) => {
                let _ = done.send(driver.points(stream, first, &points));
            }
            Ok(Job::End(stream, done)) => {
                driver.end(stream);
                let _ = done.send(Ok(()));
            }
            Ok(Job::ReleaseAll(done)) => {
                driver.release_all();
                let _ = done.send(Ok(()));
            }
            Ok(Job::Alive) => driver.alive(),
            Err(RecvTimeoutError::Timeout) => {}
            Err(RecvTimeoutError::Disconnected) => break, // Dropping the driver lifts the pen.
        }
        // A lift here is remembered, and the next `points` says why.
        let _ = driver.tick();
    }
}

#[cfg(test)]
mod tests {
    use std::sync::{Arc, Mutex};

    use joyportal_contract::pen::TOUCHING;

    use super::*;
    use crate::{Frame, Phase};

    struct Fake(Arc<Mutex<Vec<Phase>>>);
    impl Glass for Fake {
        fn put(&mut self, f: &Frame) -> Result<(), u32> {
            self.0.lock().unwrap().push(f.phase);
            Ok(())
        }
    }

    #[test]
    fn repeats_on_its_own_and_lifts_when_dropped() {
        let got = Arc::new(Mutex::new(Vec::new()));
        let fake = Fake(got.clone());
        let screen = Screen {
            left: 0,
            top: 0,
            width: 10,
            height: 10,
        };
        let pen = PenHost::with(move || Ok(fake), move || vec![screen]).unwrap();
        pen.begin(1, 0).unwrap();
        let p = Point {
            flags: TOUCHING,
            pressure: 100,
            ..Default::default()
        };
        pen.points(1, 0, &[p]).unwrap();
        std::thread::sleep(Duration::from_millis(180));
        drop(pen);
        let got = got.lock().unwrap();
        assert!(got.iter().filter(|p| **p == Phase::Move).count() >= 2);
        assert_eq!(&got[got.len() - 2..], [Phase::Up, Phase::Leave]);
    }
}
