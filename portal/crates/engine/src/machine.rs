//! "This app on this machine": what stays the same when the app is installed again and its key is a new one
//! (contract 1.22, CONTRACT.md, "Installed again").

use joyportal_contract::{DeviceId, digest};

/// What the shell knows of the machine and of this copy of the app. Neither ever leaves the device or is logged.
#[derive(Clone)]
pub struct Machine {
    /// The system's own number for this machine: `ANDROID_ID`, or Windows' `MachineGuid`.
    pub id: String,
    /// Which copy of the app on it: the package name, or the data folder. Two copies are two devices.
    pub install: String,
}

/// An `ANDROID_ID` that a whole series of old phones shared.
const SHARED: &str = "9774d56d682e549c";
const DOMAIN: &[u8] = b"Joy Portal: this app on this machine, 1";

impl Machine {
    /// What one device is told. It holds the receiver's key, so what one was told says nothing to another: an own
    /// device cannot pass on, as its own, a mark it was given. `None`: the machine's number tells it from no other.
    pub(crate) fn mark(&self, to: &DeviceId) -> Option<[u8; 32]> {
        let id: String = self.id.chars().filter(char::is_ascii_alphanumeric).collect::<String>().to_ascii_lowercase();
        let first = id.chars().next()?;
        if id.len() < 8 || id == SHARED || id.chars().all(|c| c == first) || self.install.is_empty() {
            return None;
        }
        // Each part has one length, so no two pairs run together.
        let (id, install) = (digest(&[id.as_bytes()]), digest(&[self.install.to_lowercase().as_bytes()]));
        Some(digest(&[DOMAIN, &to.0, &id, &install]))
    }

    /// For tests only: what a device that lies would have to say.
    #[doc(hidden)]
    pub fn mark_for_tests(&self, to: [u8; 32]) -> [u8; 32] {
        self.mark(&DeviceId(to)).unwrap_or_default()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_same_app_on_the_same_machine_and_nothing_else_gives_the_same_mark() {
        let of = |id: &str, install: &str, to: u8| {
            Machine { id: id.into(), install: install.into() }.mark(&DeviceId([to; 32]))
        };
        let guid = "0F1E2D3C-0000-4000-8000-A1B2C3D4E5F6";
        let mark = of(guid, r"C:\Data\Portal", 1).unwrap();
        assert_eq!(of(&guid.to_lowercase(), r"c:\data\portal", 1), Some(mark), "Windows does not tell capitals apart");
        // Another machine, another copy of the app, another receiver.
        for other in [of("1F1E2D3C-0000-4000-8000-A1B2C3D4E5F6", r"C:\Data\Portal", 1), of(guid, r"C:\Data\Try", 1), of(guid, r"C:\Data\Portal", 2)] {
            assert!(other.is_some_and(|o| o != mark));
        }
        // Numbers that many machines share, or none at all.
        for bad in ["", "abc", "0000000000000000", "00000000-0000-0000-0000-000000000000", "9774d56d682e549c", "9774D56D682E549C"] {
            assert_eq!(of(bad, "app", 1), None, "{bad}");
        }
        assert_eq!(of(guid, "", 1), None);
    }
}
