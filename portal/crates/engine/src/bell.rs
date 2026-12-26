//! What a resting thread waits on: rung when something happened, and a ring that comes early is not lost.

use std::{
    sync::{Condvar, Mutex},
    time::Duration,
};

use joyportal_link::lock;

#[derive(Default)]
pub(crate) struct Bell {
    rung: Mutex<bool>,
    now: Condvar,
}

impl Bell {
    pub fn ring(&self) {
        *lock(&self.rung) = true;
        self.now.notify_all();
    }

    /// Until rung, or for this long.
    pub fn wait(&self, longest: Duration) {
        let rung = lock(&self.rung);
        let (mut rung, _) = self
            .now
            .wait_timeout_while(rung, longest, |r| !*r)
            .unwrap_or_else(std::sync::PoisonError::into_inner);
        *rung = false;
    }
}
