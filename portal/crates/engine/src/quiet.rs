//! `quiet_there`: the speakers are muted while somebody listens. That we did it is written down first, so that an app
//! that was killed gives them back at its next start. A volume or mute the owner changed meanwhile is left as it is.

use std::{fs, path::Path};

use serde_json::json;

/// This device's speakers.
pub trait Speaker {
    /// Volume, 0 to 1, and whether muted.
    fn get(&self) -> Option<(f32, bool)>;
    /// Mute or unmute. False: it could not be done.
    fn set_muted(&self, muted: bool) -> bool;
}

const FILE: &str = "quiet.json";

/// Mute, unless they are muted already (then there is nothing to give back).
pub(crate) fn mute(speaker: &dyn Speaker, dir: &Path) {
    let Some((level, false)) = speaker.get() else {
        return;
    };
    // Not muted unless it could be written down.
    if fs::write(dir.join(FILE), json!({ "level": level }).to_string()).is_ok() && !speaker.set_muted(true) {
        let _ = fs::remove_file(dir.join(FILE));
    }
}

/// Unmute, if the mute is ours and still as we left it.
pub(crate) fn give_back(speaker: &dyn Speaker, dir: &Path) {
    let Ok(text) = fs::read(dir.join(FILE)) else {
        return;
    };
    let level = serde_json::from_slice::<serde_json::Value>(&text).ok().and_then(|v| v["level"].as_f64());
    // The speakers cannot be asked now: keep the note for the next chance.
    let Some((now, muted)) = speaker.get() else {
        return;
    };
    if muted && level.is_some_and(|l| (l - f64::from(now)).abs() < 0.005) && !speaker.set_muted(false) {
        return;
    }
    let _ = fs::remove_file(dir.join(FILE));
}

#[cfg(test)]
mod tests {
    use std::cell::Cell;

    use super::*;

    struct Pretend(Cell<f32>, Cell<bool>);

    impl Speaker for Pretend {
        fn get(&self) -> Option<(f32, bool)> {
            Some((self.0.get(), self.1.get()))
        }
        fn set_muted(&self, muted: bool) -> bool {
            self.1.set(muted);
            true
        }
    }

    #[test]
    fn muted_speakers_are_given_back_also_after_a_kill_and_his_choice_stays() {
        let dir = std::env::temp_dir().join(format!("portal-quiet-{}", std::process::id()));
        fs::create_dir_all(&dir).unwrap();
        let s = Pretend(Cell::new(0.4), Cell::new(false));
        // Killed while muted: only the note is left, and the next start reads it.
        mute(&s, &dir);
        assert!(s.1.get() && dir.join(FILE).exists());
        give_back(&s, &dir);
        assert!(!s.1.get() && !dir.join(FILE).exists());
        // He changed the volume meanwhile.
        mute(&s, &dir);
        s.0.set(0.7);
        give_back(&s, &dir);
        assert!(s.1.get() && !dir.join(FILE).exists());
        // Muted by him before: never unmuted by us.
        mute(&s, &dir);
        give_back(&s, &dir);
        assert!(s.1.get());
        // He unmuted meanwhile: nothing is done.
        s.1.set(false);
        mute(&s, &dir);
        s.1.set(false);
        give_back(&s, &dir);
        assert!(!s.1.get());
        let _ = fs::remove_dir_all(&dir);
    }
}
