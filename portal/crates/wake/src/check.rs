//! "Is this PC's adapter allowed to wake it?", read without administrator rights.

use std::io;

/// The short answer for one adapter.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum WakeAllowed {
    /// Windows says this adapter may wake the PC.
    Yes,
    /// Windows says it may not.
    No,
    /// Windows did not tell us.
    Unknown,
}

/// The answer, with the reason in plain words.
#[derive(Clone, Debug)]
pub struct WakeReport {
    /// The connection's name ("Wi-Fi", "Ethernet").
    pub adapter: String,
    /// Yes, no, or not known.
    pub allowed: WakeAllowed,
    /// One or two sentences for a person.
    pub words: String,
}

/// Checks every wired and wireless adapter. Reads only. Windows only.
pub fn check() -> io::Result<Vec<WakeReport>> {
    let adapters = crate::adapters()?;
    #[cfg(windows)]
    let armed = crate::windows::armed_devices().ok();
    #[cfg(not(windows))]
    let armed: Option<String> = None;
    Ok(adapters
        .iter()
        .map(|a| {
            #[cfg(windows)]
            let magic = crate::windows::magic_packet_setting(&a.id);
            #[cfg(not(windows))]
            let magic = None;
            judge(&a.name, &a.device, armed.as_deref(), magic)
        })
        .collect())
}

/// `armed` is what `powercfg /devicequery wake_armed` printed; `magic` is the
/// adapter's "wake on magic packet" setting, when its driver has one.
fn judge(name: &str, device: &str, armed: Option<&str>, magic: Option<bool>) -> WakeReport {
    let listed = armed.map(|list| {
        list.lines()
            .any(|line| line.trim().eq_ignore_ascii_case(device.trim()))
    });
    let (allowed, why) = match (listed, magic) {
        (_, Some(false)) => (
            WakeAllowed::No,
            "\"Wake on magic packet\" is switched off for this adapter.",
        ),
        (Some(false), _) => (
            WakeAllowed::No,
            "Windows does not list this adapter among the devices allowed to wake this PC.",
        ),
        (Some(true), Some(true)) => (
            WakeAllowed::Yes,
            "Windows allows this adapter to wake this PC, and it listens for the wake signal.",
        ),
        (Some(true), None) => (
            WakeAllowed::Yes,
            "Windows allows this adapter to wake this PC. Its driver does not say whether it listens for the wake signal.",
        ),
        (None, _) => (
            WakeAllowed::Unknown,
            "Windows did not say which devices may wake this PC.",
        ),
    };
    WakeReport {
        adapter: name.to_owned(),
        allowed,
        words: format!(
            "{name}: {why} Waking from fully off also depends on the PC's firmware, which cannot be checked from here."
        ),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn verdicts() {
        let list = Some("HID Mouse\r\nMade-up Network Card #2\r\n");
        let card = "Made-up Network Card #2";
        let of = |armed, magic| judge("Ethernet", card, armed, magic).allowed;
        assert_eq!(of(list, Some(true)), WakeAllowed::Yes);
        assert_eq!(of(list, None), WakeAllowed::Yes);
        assert_eq!(of(list, Some(false)), WakeAllowed::No);
        assert_eq!(of(Some("NONE\r\n"), Some(true)), WakeAllowed::No);
        assert_eq!(of(None, Some(true)), WakeAllowed::Unknown);
        // A shorter name is another device.
        let other = judge("Ethernet", "Made-up Network Card", list, Some(true));
        assert_eq!(other.allowed, WakeAllowed::No);
    }
}
