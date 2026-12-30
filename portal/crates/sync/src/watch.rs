//! Hears from the system what changes in a folder, so that nobody has to look through all of it all the time.
use crate::sys;
use std::path::Path;
use std::sync::{Arc, atomic::{AtomicBool, Ordering::Relaxed}};

/// Watches as long as it is kept.
pub struct Watch { stop: Arc<AtomicBool>, w: Arc<sys::Watcher>, over: Arc<AtomicBool> }
impl Watch {
    /// Calls `f` with the paths that changed, or with `None` if so much happened that only a look at everything helps. It ends
    /// when `f` says false. `None` if this folder cannot be watched: then look through it from time to time.
    pub fn start(root: &Path, mut f: impl FnMut(Option<Vec<String>>) -> bool + Send + 'static) -> Option<Watch> {
        let w = Arc::new(sys::Watcher::new(root).ok()?);
        let stop = Arc::new(AtomicBool::new(false));
        let over = Arc::new(AtomicBool::new(false));
        let (w2, s2, o2) = (w.clone(), stop.clone(), over.clone());
        let (tx, rx) = std::sync::mpsc::channel();
        std::thread::spawn(move || {
            let mut tx = Some(tx);
            while let Ok(c) = w2.next(&s2, &mut || drop(tx.take())) {
                if s2.load(Relaxed) { return; }
                if c.as_ref().is_some_and(|p| p.is_empty()) { continue; }
                if !f(c) { return; }
            }
            drop(tx);
            // the system stopped telling: somebody has to look
            o2.store(true, Relaxed);
            if !s2.load(Relaxed) { f(None); }
        });
        // nobody may look before it really listens: what happens in between would never be told
        let _: Result<(), _> = rx.recv();
        Some(Watch { stop, w, over })
    }
    /// False if the system stopped telling.
    pub fn alive(&self) -> bool { !self.over.load(Relaxed) }
}
impl Drop for Watch { fn drop(&mut self) { self.stop.store(true, Relaxed); self.w.wake(); } }
