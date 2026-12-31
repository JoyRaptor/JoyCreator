//! The devices that work at this computer's lock screen.
//!
//! The owner is asked nothing per device. His own Portal brings each of his devices that may control
//! this computer, and takes away the ones that no longer may; the service keeps the list where only the
//! system account can read or write it, and takes a new device only while the screen is unlocked (see
//! `carry`). Each device is known by a key made for this and nothing else: not the key of its encrypted
//! connection. This list is for the lock screen alone and must never decide anything about a
//! permission box.

use joyportal_contract::wire::DeviceId;

/// How many devices one computer keeps on the list.
pub const MAX: usize = 16;
/// How long a device's name may be, in characters.
pub const NAME_MAX: usize = 40;
const MARK: &[u8] = b"JPLT1";

/// One ticked device.
#[derive(Clone, PartialEq, Eq, Debug)]
pub struct Device {
    /// The public half of the key it made for the lock screen.
    pub key: DeviceId,
    /// What the owner calls it; shown on the computer while it is at the lock screen.
    pub name: String,
}

/// The list.
#[derive(Clone, PartialEq, Eq, Debug, Default)]
pub struct Ticked(Vec<Device>);

/// Whether a name may be kept: something to read, not too long, nothing that steers a screen.
pub fn good_name(name: &str) -> bool {
    let n = name.chars().count();
    (1..=NAME_MAX).contains(&n) && name.trim() == name && !name.chars().any(char::is_control)
}

impl Ticked {
    /// The devices on it.
    pub fn devices(&self) -> &[Device] {
        &self.0
    }

    /// The device with this key, if it is ticked.
    pub fn find(&self, key: &DeviceId) -> Option<&Device> {
        self.0.iter().find(|d| d.key == *key)
    }

    /// Adds a device, or gives one that is there a new name. `false` when the list is full or the name is no name.
    pub fn tick(&mut self, device: Device) -> bool {
        if !good_name(&device.name) {
            return false;
        }
        if let Some(known) = self.0.iter_mut().find(|d| d.key == device.key) {
            known.name = device.name;
            return true;
        }
        if self.0.len() >= MAX {
            return false;
        }
        self.0.push(device);
        true
    }

    /// Takes a device off. `true` when it was on.
    pub fn untick(&mut self, key: &DeviceId) -> bool {
        let before = self.0.len();
        self.0.retain(|d| d.key != *key);
        self.0.len() != before
    }

    /// As bytes, for the service's own place.
    pub fn to_bytes(&self) -> Vec<u8> {
        let mut out = MARK.to_vec();
        out.push(self.0.len() as u8);
        for d in &self.0 {
            out.extend(d.key.0);
            out.push(d.name.len() as u8);
            out.extend(d.name.as_bytes());
        }
        out
    }

    /// From bytes. A list that is not exactly right is no list, and then nobody is ticked: never a
    /// half-read one.
    pub fn from_bytes(bytes: &[u8]) -> Option<Ticked> {
        let rest = bytes.strip_prefix(MARK)?;
        let (&count, mut rest) = rest.split_first()?;
        if usize::from(count) > MAX {
            return None;
        }
        let mut list = Ticked::default();
        for _ in 0..count {
            let (key, after) = rest.split_first_chunk::<32>()?;
            let (&len, after) = after.split_first()?;
            let name = after.get(..usize::from(len))?;
            rest = &after[usize::from(len)..];
            let name = std::str::from_utf8(name).ok()?.to_owned();
            let key = DeviceId(*key);
            if list.find(&key).is_some() || !list.tick(Device { key, name }) {
                return None;
            }
        }
        rest.is_empty().then_some(list)
    }
}
