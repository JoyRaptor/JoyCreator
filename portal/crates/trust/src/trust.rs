//! Opening, saving, pairing, removing.

use crate::disk::{Disk, Folder, LIST, NEXT, Place};
use crate::key::{DeviceKey, Secrets, random};
use crate::list::{FILE_MAX, NotRead, Saved, opened, sealed};
use crate::vault::{Vault, VaultError};
use joyportal_contract::door::Rights;
use joyportal_contract::messages::PairEnd;
use joyportal_contract::pairing::{Card, Step, Word};
use joyportal_contract::{DeviceId, Door};
use std::collections::BTreeMap;
use std::io;
use std::sync::{Arc, Mutex, MutexGuard, PoisonError};
use zeroize::Zeroizing;

/// What a newly paired device may do when the owner just says yes. **This line is the place to change it.** Until the
/// owner has decided: send files, and nothing else.
///
/// That a yes is needed on BOTH devices is a rule of the contract (chapter 10). To ask on one only, the program would call
/// [`Trust::answer`] by itself on the other; no message and nothing saved would change. It would also let in whoever sits
/// in between, so it is not built.
pub const NEW_DEVICE_MAY: Rights = Rights::CAREFUL;

/// The system gave no random bytes. Without them nothing may go on.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub struct NoRandom;

/// Why there is no [`Trust`]. Nobody is let in, and nothing was changed.
#[derive(Clone, PartialEq, Eq, Debug)]
pub enum NotOpen {
    /// Another copy of the program is running.
    AlreadyRunning,
    /// There was a pairing list here, but this device's key is gone. To the others this is now a NEW device. Tell the
    /// owner; only then call [`Trust::start_as_new_device`].
    KeyGone,
    /// Something lies where the key should be, but it is not a key. As with `KeyGone`.
    KeyDamaged,
    /// Windows does not give out its secrets now. Perhaps later: try again, and do not start as a new device.
    NoVault(VaultError),
    /// The list was written by a later version of Portal: update this one.
    NewerPortal,
    /// The disk could not be read or written. Try again.
    Disk(String),
    /// See [`NoRandom`].
    NoRandom,
    /// Asked to start as a new device although the key is there.
    KeyIsThere,
}

impl From<io::Error> for NotOpen {
    fn from(e: io::Error) -> Self {
        NotOpen::Disk(e.kind().to_string())
    }
}
impl From<VaultError> for NotOpen {
    fn from(e: VaultError) -> Self {
        NotOpen::NoVault(e)
    }
}
impl From<NoRandom> for NotOpen {
    fn from(_: NoRandom) -> Self {
        NotOpen::NoRandom
    }
}

/// The saved list could not be used. The device keeps its key, but NOBODY is let in: all must be paired again. Tell the
/// owner. Each holds the name under which the file was kept, in the same folder.
#[derive(Clone, PartialEq, Eq, Debug)]
pub enum Trouble {
    /// It was cut, changed, or is not ours.
    Damaged(String),
    /// It is an older list. A device that was removed since could be on it.
    Older(String),
    /// How old it is cannot be told, because its number is gone from the store.
    AgeUnknown(String),
    /// It is gone.
    Missing,
}

/// The list in memory counts, but the disk does not have it. Tell the owner, and call [`Trust::save`] again.
#[derive(Clone, PartialEq, Eq, Debug)]
pub struct NotSaved {
    /// What went wrong.
    pub why: String,
    /// A device was removed or may do less now, and not even the old list could be made worthless: **after a restart that
    /// device could be back as it was**. When this is false, that cannot happen; at worst all must be paired again.
    pub old_may_return: bool,
}

/// The owner's answer to "do both show the same number?".
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Answer {
    /// Yes. It may do [`NEW_DEVICE_MAY`].
    Yes,
    /// Yes, and this one is mine too: everything.
    YesMine,
    /// No.
    No,
}

/// How a pairing ended, as the owner should hear it. None of them blames the other device.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Outcome {
    /// One of the two owners said no.
    SaidNo,
    /// Two minutes were over.
    TooLate,
    /// It did not work out; begin again on both. A message that crossed another, or an ended connection, is enough.
    TryAgain,
    /// One of the two needs a newer Portal.
    NeedsUpdate,
}

/// What to tell the owner about this step, if it is an ending.
pub fn outcome(step: &Step) -> Option<Outcome> {
    let Step::Ended(why) = step else { return None };
    Some(match why {
        PairEnd::No => Outcome::SaidNo,
        PairEnd::Late => Outcome::TooLate,
        PairEnd::Broken | PairEnd::Gone => Outcome::TryAgain,
        PairEnd::Version => Outcome::NeedsUpdate,
    })
}

/// Fresh random bytes for one pairing.
pub fn fresh_word() -> Result<Word, NoRandom> {
    Ok(Word(*random()?))
}

/// The key and the list of this device. There is one per folder, in one program at a time.
pub struct Trust {
    key: DeviceKey,
    seal: Zeroizing<[u8; 32]>,
    door: Arc<Mutex<Door>>,
    vault: Box<dyn Vault>,
    disk: Box<dyn Disk>,
    place: Place,
    trouble: Option<Trouble>,
    /// The highest number any list was given, also one that failed. No number is used twice.
    number: u64,
    /// What is safely saved, and who is on it. `None` when nothing is, or it is not certain.
    kept: Option<Vec<u8>>,
    kept_peers: BTreeMap<DeviceId, Rights>,
}

impl Trust {
    /// Open what is there. The very first time, this makes the key.
    pub fn open(place: &Place, vault: Box<dyn Vault>) -> Result<Trust, NotOpen> {
        let disk = Folder::open(place)?.ok_or(NotOpen::AlreadyRunning)?;
        Trust::open_on(place, vault, Box::new(disk))
    }

    pub(crate) fn open_on(
        place: &Place,
        vault: Box<dyn Vault>,
        disk: Box<dyn Disk>,
    ) -> Result<Trust, NotOpen> {
        let Some(bytes) = vault.read(&place.key())? else {
            // Only where nothing at all speaks of an earlier key is this the first time.
            if !disk.ours()?.is_empty() || vault.read(&place.number())?.is_some() {
                return Err(NotOpen::KeyGone);
            }
            return Trust::first(place, vault, disk);
        };
        let secrets = Secrets::from_bytes(&bytes).ok_or(NotOpen::KeyDamaged)?;
        let number = vault.read(&place.number())?;
        // A number that cannot be read is as good as none.
        let number = number.and_then(|b| b.as_slice().try_into().ok().map(u64::from_be_bytes));
        let list = disk.read(LIST)?;
        let mut t = Trust::with(place, vault, disk, secrets);
        t.number = number.unwrap_or(0);
        let Some(list) = list else {
            match number {
                // The very first start was cut short after the key.
                None => t.write_number(0)?,
                Some(0) => {}
                Some(_) => t.trouble = Some(Trouble::Missing),
            }
            return Ok(t);
        };
        match (opened(&list, &t.seal), number) {
            (Err(NotRead::Newer), _) => return Err(NotOpen::NewerPortal),
            (Err(NotRead::Damaged), _) => {
                t.trouble = Some(Trouble::Damaged(t.aside("damaged")?));
            }
            (Ok((n, _)), None) => {
                t.number = n;
                t.trouble = Some(Trouble::AgeUnknown(t.aside("age-unknown")?));
            }
            (Ok((n, _)), Some(last)) if n < last => {
                t.trouble = Some(Trouble::Older(t.aside("older")?));
            }
            (Ok((n, saved)), Some(last)) => {
                t.number = n;
                // The power went between the file and the number: from now on this is the oldest that counts. If that
                // cannot be written now, the next `save` does it with a new list.
                let settled = n == last || t.write_number(n).is_ok();
                t.kept = settled.then(|| saved.content());
                t.kept_peers = rights_of(&saved);
                saved.give_to(&mut t.door());
            }
        }
        Ok(t)
    }

    /// Make a new key where the old one is gone or damaged. The owner must have been told that every device has to be
    /// paired again. The old list is kept aside.
    pub fn start_as_new_device(place: &Place, vault: Box<dyn Vault>) -> Result<Trust, NotOpen> {
        let disk = Folder::open(place)?.ok_or(NotOpen::AlreadyRunning)?;
        Trust::anew_on(place, vault, Box::new(disk))
    }

    pub(crate) fn anew_on(
        place: &Place,
        vault: Box<dyn Vault>,
        disk: Box<dyn Disk>,
    ) -> Result<Trust, NotOpen> {
        let there = vault.read(&place.key())?;
        if there.is_some_and(|b| Secrets::from_bytes(&b).is_some()) {
            return Err(NotOpen::KeyIsThere);
        }
        if disk.read(LIST)?.is_some() {
            aside(&*disk, "of-the-old-key")?;
        }
        Trust::first(place, vault, disk)
    }

    fn first(place: &Place, vault: Box<dyn Vault>, disk: Box<dyn Disk>) -> Result<Trust, NotOpen> {
        let secrets = Secrets::fresh()?;
        let bytes = secrets.to_bytes();
        vault.delete(&place.number())?;
        vault.write(&place.key(), &bytes)?;
        if vault.read(&place.key())?.as_ref() != Some(&bytes) {
            return Err(NotOpen::NoVault(VaultError("the key did not stay".into())));
        }
        let t = Trust::with(place, vault, disk, secrets);
        // After the key: a number without a key always means that a key was lost.
        t.write_number(0)?;
        Ok(t)
    }

    fn with(place: &Place, vault: Box<dyn Vault>, disk: Box<dyn Disk>, secrets: Secrets) -> Trust {
        let door = Door::new(secrets.device.id());
        Trust {
            key: secrets.device,
            seal: secrets.seal,
            door: Arc::new(Mutex::new(door)),
            vault,
            disk,
            place: place.clone(),
            trouble: None,
            number: 0,
            kept: None,
            kept_peers: BTreeMap::new(),
        }
    }

    fn aside(&self, why: &str) -> io::Result<String> {
        aside(&*self.disk, why)
    }

    fn write_number(&self, n: u64) -> Result<(), VaultError> {
        self.vault.write(&self.place.number(), &n.to_be_bytes())
    }

    /// This device's key.
    pub fn key(&self) -> &DeviceKey {
        &self.key
    }

    /// What was wrong with the saved list when this was opened. Show it: nobody is let in any more.
    pub fn trouble(&self) -> Option<&Trouble> {
        self.trouble.as_ref()
    }

    /// The door, for every `Talk`. Changes to it are saved by [`Trust::save`].
    pub fn shared_door(&self) -> Arc<Mutex<Door>> {
        self.door.clone()
    }

    /// The door, for a moment. Even if another thread fell over while holding it: a frozen door would be worse.
    pub fn door(&self) -> MutexGuard<'_, Door> {
        self.door.lock().unwrap_or_else(PoisonError::into_inner)
    }

    /// Save the list if it changed. Call it after every round of listening and every change to the door. True when
    /// something was written.
    ///
    /// It waits for the disk, on a busy computer a second or more, but does not hold the door meanwhile. Keep it off the
    /// thread that moves the pen.
    pub fn save(&mut self) -> Result<bool, NotSaved> {
        let now = Saved::of(&self.door());
        let content = now.content();
        if self.kept.as_ref() == Some(&content) {
            return Ok(false);
        }
        let peers = rights_of(&now);
        let less = self.kept_peers.iter().any(|(id, had)| {
            let has = peers.get(id).copied();
            has.is_none_or(|has| had.without(has) != Rights::NONE)
        });
        if let Err(why) = self.write_list(&content) {
            // The old list still allows too much. A higher number in the store makes that list worthless.
            let mut may_return = false;
            if less {
                self.number = self.number.saturating_add(1);
                may_return = self.write_number(self.number).is_err();
            }
            self.kept = None;
            return Err(NotSaved {
                why,
                old_may_return: may_return,
            });
        }
        self.kept = Some(content);
        self.kept_peers = peers;
        Ok(true)
    }

    fn write_list(&mut self, content: &[u8]) -> Result<(), String> {
        self.number = self.number.checked_add(1).ok_or("no numbers left")?;
        let file = sealed(content, self.number, &self.seal);
        if file.len() > FILE_MAX {
            return Err("too many devices".into());
        }
        let text = |e: io::Error| e.kind().to_string();
        self.disk.write(NEXT, &file).map_err(text)?;
        self.disk.swap(NEXT, LIST).map_err(text)?;
        self.write_number(self.number).map_err(|e| e.0)
    }

    /// Remove a device at once, and save. Then call `Talk::tick` on its connections. Gives back what it could do, or
    /// `None` when it was not paired. It is out from this moment, whatever saving says.
    pub fn remove(&mut self, id: &DeviceId) -> (Option<Rights>, Result<bool, NotSaved>) {
        let had = self.door().remove(id);
        (had, self.save())
    }

    /// The owner opened pairing here. Carry out ALL the steps, and those of the next two as well.
    pub fn open_pairing(&self, now_ms: u64) -> Result<Vec<Step>, NoRandom> {
        Ok(self.door().desk.open(fresh_word()?, now_ms))
    }

    /// The owner picked a device to pair with.
    pub fn ask(&self, peer: DeviceId, me: &Card, now_ms: u64) -> Result<Vec<Step>, NoRandom> {
        Ok(self.door().desk.ask(peer, me, fresh_word()?, now_ms))
    }

    /// The owner compared the numbers. `attempt` is what came with the number on the screen. Call [`Trust::save`] after it.
    pub fn answer(&self, attempt: [u8; 32], answer: Answer, now_ms: u64) -> Vec<Step> {
        let rights = match answer {
            Answer::Yes => Some(NEW_DEVICE_MAY),
            Answer::YesMine => Some(Rights::MINE),
            Answer::No => None,
        };
        self.door().pair_answer(attempt, rights, now_ms)
    }
}

fn rights_of(s: &Saved) -> BTreeMap<DeviceId, Rights> {
    s.peers.iter().map(|(id, p)| (*id, p.rights)).collect()
}

/// Keep the present list under a name of its own, over nothing else.
fn aside(disk: &dyn Disk, why: &str) -> io::Result<String> {
    let there = disk.ours()?;
    let name = |n: usize| format!("pairings-{why}-{n}.joy");
    let free = (1..).map(name).find(|n| !there.contains(n));
    let name = free.ok_or(io::ErrorKind::AlreadyExists)?;
    disk.swap(LIST, &name)?;
    Ok(name)
}

impl Trust {
    /// A second secret kept where the device key is, for sealing other files of this Portal (`what` names it). Made
    /// the first time, and again if it is gone or is not one: what an older one sealed then stays shut.
    pub fn side_key(&self, what: &str) -> Result<Zeroizing<[u8; 32]>, VaultError> {
        let name = format!("{} {what} key", self.place.name);
        if let Some(kept) = self.vault.read(&name)?
            && let Ok(key) = <[u8; 32]>::try_from(kept.as_slice())
        {
            return Ok(Zeroizing::new(key));
        }
        let key = random().map_err(|_| VaultError("no random numbers".into()))?;
        self.vault.write(&name, key.as_slice())?;
        Ok(key)
    }

    /// A small secret of another part of this Portal (`what` names it), kept where the device key is. `None` when
    /// there is none yet. That part makes it and answers for what it is.
    pub fn side_secret(&self, what: &str) -> Result<Option<Zeroizing<Vec<u8>>>, VaultError> {
        self.vault.read(&format!("{} {what}", self.place.name))
    }

    /// Keeps such a secret, over an older one.
    pub fn keep_side_secret(&self, what: &str, secret: &[u8]) -> Result<(), VaultError> {
        self.vault.write(&format!("{} {what}", self.place.name), secret)
    }
}
