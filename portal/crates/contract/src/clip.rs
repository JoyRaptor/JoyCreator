//! What may enter the omniclip.

use crate::messages::Entry;
use crate::wire::{Bad, DeviceId, Field, List, Reader};

/// The fingerprint of copied files. It covers where, what and how old they are, not their contents: reading a whole film
/// just because somebody copied it would take minutes.
pub fn files_hash(origin: &DeviceId, files: &List<Entry, 128>, more: bool) -> [u8; 32] {
    let mut b = Vec::new();
    files.put(&mut b);
    more.put(&mut b);
    crate::digest(&[b"joy portal clip files 1", &origin.0, &b])
}

/// What the computer or phone said about a copied item.
#[derive(Clone, Copy, Default, PartialEq, Eq, Debug)]
pub struct Marks {
    /// Marked as a password or as sensitive (Android's `EXTRA_IS_SENSITIVE`; Windows' formats
    /// `ExcludeClipboardContentFromMonitorProcessing`, `CanIncludeInClipboardHistory` = 0,
    /// `CanUploadToCloudClipboard` = 0).
    pub secret: bool,
}

/// Proof that an item was looked at and is not marked as a password. An offer cannot be made without it.
#[derive(Clone, Copy, PartialEq, Eq)]
pub struct NotSecret(());

impl NotSecret {
    /// `None` for an item marked as a password: there is then no way to offer it.
    pub fn check(marks: Marks) -> Option<NotSecret> {
        (!marks.secret).then_some(NotSecret(()))
    }
}

/// Takes no bytes: it is a promise by the sender, who is the only one who can know.
impl Field for NotSecret {
    const MIN: usize = 0;
    fn put(&self, _: &mut Vec<u8>) {}
    fn take(_: &mut Reader) -> Result<Self, Bad> {
        Ok(NotSecret(()))
    }
}
