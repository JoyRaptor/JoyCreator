//! With a disk and a store that fail, tear and lose power on request.

use crate::disk::{Disk, LIST, NEXT, Place};
use crate::key::Secrets;
use crate::list::{FILE_MAX, Saved, opened, sealed, stamped};
use crate::trust::*;
use crate::vault::{Vault, VaultError};
use joyportal_contract::door::{Peer, Right, Rights};
use joyportal_contract::messages::{DeviceKind, PairEnd};
use joyportal_contract::pairing::{Card, Step};
use joyportal_contract::wire::Line;
use joyportal_contract::{DeviceId, Door};
use joyportal_pretend::{Air, Pretend, settle};
use std::collections::BTreeMap;
use std::io;
use std::sync::{Arc, Mutex, MutexGuard};
use zeroize::Zeroizing;

/// What the last thing done before the power went looks like.
#[derive(Clone, Copy, PartialEq, Debug)]
enum Cut {
    NotDone,
    Half,
    DoneUnheard,
}

#[derive(Default)]
struct World {
    files: BTreeMap<String, Vec<u8>>,
    vault: BTreeMap<String, Vec<u8>>,
    /// So many more changes, then the power goes in this way.
    left: Option<(usize, Cut)>,
    changes: usize,
    vault_down: bool,
    disk_down: bool,
}

impl World {
    /// How the next change goes: `None` is well.
    fn change(&mut self) -> Option<Cut> {
        self.changes += 1;
        match &mut self.left {
            None => None,
            Some((0, cut)) => Some(std::mem::replace(cut, Cut::NotDone)),
            Some((n, _)) => {
                *n -= 1;
                None
            }
        }
    }
}

#[derive(Clone, Default)]
struct Fake(Arc<Mutex<World>>);

impl Fake {
    fn w(&self) -> MutexGuard<'_, World> {
        self.0.lock().unwrap()
    }
    fn open(&self) -> Result<Trust, NotOpen> {
        Trust::open_on(&place(), Box::new(self.clone()), Box::new(self.clone()))
    }
    fn anew(&self) -> Result<Trust, NotOpen> {
        Trust::anew_on(&place(), Box::new(self.clone()), Box::new(self.clone()))
    }
    /// All that is kept. The lock is taken once: twice in one line would wait for itself for ever.
    fn all(&self) -> [BTreeMap<String, Vec<u8>>; 2] {
        let w = self.w();
        [w.files.clone(), w.vault.clone()]
    }
    fn list(&self) -> Vec<u8> {
        self.w().files[LIST].clone()
    }
    fn put_list(&self, b: Vec<u8>) {
        self.w().files.insert(LIST.into(), b);
    }
    fn seal(&self) -> [u8; 32] {
        *Secrets::from_bytes(&self.w().vault[&place().key()])
            .unwrap()
            .seal
    }
}

fn place() -> Place {
    Place {
        folder: "nowhere".into(),
        name: "TEST".into(),
    }
}

impl Vault for Fake {
    fn read(&self, name: &str) -> Result<Option<Zeroizing<Vec<u8>>>, VaultError> {
        let w = self.w();
        if w.vault_down {
            return Err(VaultError("down".into()));
        }
        Ok(w.vault.get(name).cloned().map(Zeroizing::new))
    }
    fn write(&self, name: &str, secret: &[u8]) -> Result<(), VaultError> {
        let mut w = self.w();
        let cut = w.change();
        if w.vault_down || matches!(cut, Some(Cut::NotDone | Cut::Half)) {
            return Err(VaultError("down".into()));
        }
        w.vault.insert(name.into(), secret.into());
        cut.map_or(Ok(()), |_| Err(VaultError("unheard".into())))
    }
    fn delete(&self, name: &str) -> Result<(), VaultError> {
        let mut w = self.w();
        let cut = w.change();
        if w.vault_down || matches!(cut, Some(Cut::NotDone | Cut::Half)) {
            return Err(VaultError("down".into()));
        }
        w.vault.remove(name);
        cut.map_or(Ok(()), |_| Err(VaultError("unheard".into())))
    }
}

impl Disk for Fake {
    fn read(&self, name: &str) -> io::Result<Option<Vec<u8>>> {
        let w = self.w();
        if w.disk_down {
            return Err(io::ErrorKind::PermissionDenied.into());
        }
        Ok(w.files.get(name).cloned())
    }
    fn write(&self, name: &str, bytes: &[u8]) -> io::Result<()> {
        let mut w = self.w();
        let cut = w.change();
        if w.disk_down || cut == Some(Cut::NotDone) {
            return Err(io::ErrorKind::StorageFull.into());
        }
        let n = if cut == Some(Cut::Half) {
            bytes.len() / 2
        } else {
            bytes.len()
        };
        w.files.insert(name.into(), bytes[..n].into());
        cut.map_or(Ok(()), |_| Err(io::ErrorKind::StorageFull.into()))
    }
    fn swap(&self, from: &str, to: &str) -> io::Result<()> {
        let mut w = self.w();
        let cut = w.change();
        if w.disk_down || matches!(cut, Some(Cut::NotDone | Cut::Half)) {
            return Err(io::ErrorKind::PermissionDenied.into());
        }
        let b = w.files.remove(from).ok_or(io::ErrorKind::NotFound)?;
        w.files.insert(to.into(), b);
        cut.map_or(Ok(()), |_| Err(io::ErrorKind::PermissionDenied.into()))
    }
    fn ours(&self) -> io::Result<Vec<String>> {
        let w = self.w();
        if w.disk_down {
            return Err(io::ErrorKind::PermissionDenied.into());
        }
        Ok(w.files.keys().cloned().collect())
    }
}

const TABLET: DeviceId = DeviceId([1; 32]);
const PHONE: DeviceId = DeviceId([2; 32]);

fn peer(rights: Rights) -> Peer {
    Peer {
        name: Line::tidy("Tablet"),
        device: DeviceKind::Other,
        rights,
    }
}

fn ids(t: &Trust) -> Vec<DeviceId> {
    t.door().peers().map(|(id, _)| *id).collect()
}

/// A Portal that ran before, with a tablet (everything) and a phone (files).
fn used() -> Fake {
    let f = Fake::default();
    let mut t = f.open().unwrap();
    assert_eq!(t.save(), Ok(true));
    t.door().restore(TABLET, peer(Rights::MINE));
    t.door().restore(PHONE, peer(Rights::CAREFUL));
    assert_eq!(t.save(), Ok(true));
    f
}

fn nobody_in(f: &Fake) -> Trouble {
    let t = f.open().unwrap();
    assert!(ids(&t).is_empty());
    t.trouble().unwrap().clone()
}

#[test]
fn everything_comes_back_after_a_restart() {
    let f = used();
    let mut t = f.open().unwrap();
    assert!(t.door().answer_unknown);
    t.door().answer_unknown = false;
    for n in [9, 8] {
        t.door().restore(DeviceId([n; 32]), peer(Rights::NONE));
        assert!(t.door().remove(&DeviceId([n; 32])).is_some());
    }
    let me = t.key().id();
    assert_eq!(t.save(), Ok(true));
    assert_eq!(t.save(), Ok(false), "nothing changed");
    drop(t);
    let mut t = f.open().unwrap();
    assert_eq!(t.key().id(), me);
    assert_eq!(t.door().me(), me);
    assert!(t.trouble().is_none());
    assert_eq!(ids(&t), [TABLET, PHONE]);
    assert!(t.door().peer(&TABLET) == Some(&peer(Rights::MINE)));
    assert!(t.door().peer(&PHONE) == Some(&peer(Rights::CAREFUL)));
    assert!(!t.door().answer_unknown);
    let removed: Vec<_> = t.door().removed().copied().collect();
    assert_eq!(removed, [DeviceId([9; 32]), DeviceId([8; 32])]);
    assert_eq!(t.save(), Ok(false), "opening changes nothing");
}

#[test]
fn a_removal_holds_after_a_restart() {
    let f = used();
    let mut t = f.open().unwrap();
    assert_eq!(t.remove(&TABLET), (Some(Rights::MINE), Ok(true)));
    let t = f.open().unwrap();
    assert_eq!(ids(&t), [PHONE]);
    assert!(t.door().known_before(&TABLET));
}

#[test]
fn a_changed_or_cut_list_lets_nobody_in_and_is_kept() {
    let good = used();
    let list = good.list();
    let mut looked = 0;
    let mut bad: Vec<Vec<u8>> = (0..list.len()).map(|n| list[..n].to_vec()).collect();
    for i in 0..list.len() {
        for bit in 0..8 {
            let mut b = list.clone();
            b[i] ^= 1 << bit;
            bad.push(b);
        }
    }
    bad.push([list.clone(), vec![0]].concat());
    bad.push(vec![0; FILE_MAX + 1]);
    let me = good.open().unwrap().key().id();
    let vault = good.w().vault.clone();
    for b in bad {
        let f = Fake::default();
        f.w().vault = vault.clone();
        f.put_list(b.clone());
        let mut t = f.open().unwrap();
        assert!(ids(&t).is_empty());
        let Some(Trouble::Damaged(name)) = t.trouble().cloned() else {
            panic!("{:?}", t.trouble());
        };
        assert_eq!(t.key().id(), me, "the key stays");
        assert_eq!(t.save(), Ok(true));
        assert!(t.trouble().is_some(), "the owner may not have seen it yet");
        assert_eq!(f.w().files[&name], b, "kept as it was");
        looked += 1;
        if looked % 100 == 0 {
            assert!(f.open().unwrap().trouble().is_none());
        }
    }
    assert!(looked > 1000);
}

#[test]
fn files_kept_aside_never_replace_each_other() {
    let f = used();
    for n in 0..3u8 {
        f.put_list(vec![n]);
        assert_eq!(
            nobody_in(&f),
            Trouble::Damaged(format!("pairings-damaged-{}.joy", n + 1))
        );
    }
    for n in 0..3u8 {
        assert_eq!(f.w().files[&format!("pairings-damaged-{}.joy", n + 1)], [n]);
    }
}

#[test]
fn a_list_from_elsewhere_or_with_nonsense_inside_is_damaged() {
    let f = used();
    f.put_list(used().list());
    assert!(matches!(nobody_in(&f), Trouble::Damaged(_)));
    let f = used();
    for content in [
        &[][..],
        &[2],
        &[1, 255, 255, 255, 255],
        &[1, 0, 0, 0, 0, 0, 0, 0, 0, 7],
    ] {
        f.put_list(sealed(content, 99, &f.seal()));
        assert!(matches!(nobody_in(&f), Trouble::Damaged(_)));
    }
}

#[test]
fn an_older_list_does_not_bring_a_removed_device_back() {
    let f = used();
    let old = f.list();
    f.open().unwrap().remove(&TABLET).1.unwrap();
    f.put_list(old);
    assert!(matches!(nobody_in(&f), Trouble::Older(_)));
    // And what is saved next is newer than both.
    let mut t = f.open().unwrap();
    t.door().restore(PHONE, peer(Rights::CAREFUL));
    t.save().unwrap();
    assert_eq!(ids(&f.open().unwrap()), [PHONE]);
}

#[test]
fn without_its_number_or_its_file_nobody_is_let_in() {
    let f = used();
    f.w().vault.remove(&place().number());
    assert!(matches!(nobody_in(&f), Trouble::AgeUnknown(_)));
    let f = used();
    f.w().vault.insert(place().number(), vec![0; 7]);
    assert!(matches!(nobody_in(&f), Trouble::AgeUnknown(_)));
    let f = used();
    f.w().files.clear();
    assert_eq!(nobody_in(&f), Trouble::Missing);
}

#[test]
fn a_list_of_a_later_portal_is_left_alone() {
    let f = used();
    let mut b = f.list();
    b.truncate(b.len() - 32);
    b[9] = 2;
    let b = stamped(b, &f.seal());
    f.put_list(b.clone());
    assert_eq!(f.open().err(), Some(NotOpen::NewerPortal));
    assert_eq!(f.list(), b);
}

#[test]
fn a_lost_key_is_said_and_never_quietly_replaced() {
    let lose: [fn(&mut World); 4] = [
        |w| drop(w.vault.remove(&place().key())),
        |w| w.vault.clear(),
        // Only a kept or an unfinished file is left.
        |w| {
            w.vault.clear();
            let b = w.files.remove(LIST).unwrap();
            w.files.insert(NEXT.into(), b);
        },
        |w| {
            w.vault.remove(&place().key());
            w.files.clear();
        },
    ];
    for lose in lose {
        let f = used();
        lose(&mut f.w());
        let before = f.all();
        assert_eq!(f.open().err(), Some(NotOpen::KeyGone));
        assert!(f.all() == before);
    }
    let f = used();
    for b in [vec![], vec![0; 100], b"JPK1".to_vec()] {
        f.w().vault.insert(place().key(), b);
        assert_eq!(f.open().err(), Some(NotOpen::KeyDamaged));
    }
}

#[test]
fn a_key_with_one_wrong_bit_in_its_two_halves_is_damaged() {
    for i in 0..68 {
        let f = used();
        f.w().vault.get_mut(&place().key()).unwrap()[i] ^= 1;
        assert_eq!(f.open().err(), Some(NotOpen::KeyDamaged), "{i}");
    }
}

#[test]
fn a_new_start_is_a_new_device_and_keeps_the_old_list() {
    let f = used();
    let me = f.open().unwrap().key().id();
    assert_eq!(f.anew().err(), Some(NotOpen::KeyIsThere));
    let old = f.list();
    f.w().vault.remove(&place().key());
    let mut t = f.anew().unwrap();
    assert!(t.key().id() != me && ids(&t).is_empty());
    t.save().unwrap();
    assert_eq!(f.w().files["pairings-of-the-old-key-1.joy"], old);
    assert!(f.open().unwrap().trouble().is_none());
}

#[test]
fn a_store_or_disk_that_is_down_changes_nothing() {
    let f = used();
    let before = f.all();
    f.w().vault_down = true;
    assert!(matches!(f.open(), Err(NotOpen::NoVault(_))));
    assert!(matches!(f.anew(), Err(NotOpen::NoVault(_))));
    f.w().vault_down = false;
    f.w().disk_down = true;
    assert!(matches!(f.open(), Err(NotOpen::Disk(_))));
    f.w().disk_down = false;
    assert!(f.all() == before);
    assert_eq!(ids(&f.open().unwrap()), [TABLET, PHONE]);
}

const CUTS: [Cut; 3] = [Cut::NotDone, Cut::Half, Cut::DoneUnheard];

#[test]
fn a_power_cut_while_saving_leaves_the_old_or_the_new_list() {
    let (mut olds, mut news) = (0, 0);
    for after in 0..3 {
        for cut in CUTS {
            let f = used();
            let mut t = f.open().unwrap();
            t.door().restore(DeviceId([3; 32]), peer(Rights::CAREFUL));
            f.w().left = Some((after, cut));
            assert!(t.save().is_err());
            drop(t);
            f.w().left = None;
            let mut t = f.open().unwrap();
            assert!(t.trouble().is_none(), "{after} {cut:?}: {:?}", t.trouble());
            match ids(&t).len() {
                2 => olds += 1,
                3 => news += 1,
                n => panic!("{n}"),
            }
            // It goes on from there, and the list before does not count any more.
            t.remove(&TABLET).1.unwrap();
            assert!(!ids(&f.open().unwrap()).contains(&TABLET));
        }
    }
    assert!(olds >= 4 && news >= 3, "{olds} {news}");
}

#[test]
fn a_list_accepted_after_a_power_cut_makes_the_one_before_worthless() {
    let f = used();
    let old = f.list();
    let mut t = f.open().unwrap();
    f.w().left = Some((2, Cut::NotDone));
    assert!(t.remove(&TABLET).1.is_err());
    f.w().left = None;
    assert_eq!(ids(&f.open().unwrap()), [PHONE]);
    f.put_list(old);
    assert!(matches!(nobody_in(&f), Trouble::Older(_)));
}

#[test]
fn a_power_cut_on_the_first_day_never_locks_the_owner_out() {
    for after in 0..6 {
        for cut in CUTS {
            let f = Fake::default();
            f.w().left = Some((after, cut));
            if let Ok(mut t) = f.open() {
                let _ = t.save();
            }
            f.w().left = None;
            let mut t = f.open().unwrap_or_else(|e| panic!("{after} {cut:?} {e:?}"));
            assert!(t.trouble().is_none(), "{after} {cut:?}: {:?}", t.trouble());
            t.door().restore(PHONE, peer(Rights::CAREFUL));
            t.save().unwrap();
            assert_eq!(ids(&f.open().unwrap()), [PHONE]);
        }
    }
}

#[test]
fn a_first_start_cut_short_and_a_first_save_cut_short_lose_nothing() {
    let f = Fake::default();
    // The key is written, its number not.
    f.w().left = Some((2, Cut::NotDone));
    assert!(f.open().is_err());
    f.w().left = None;
    assert_eq!(f.w().vault.len(), 1);
    // The next day the power goes between the first list and its number.
    let mut t = f.open().unwrap();
    t.door().restore(PHONE, peer(Rights::CAREFUL));
    f.w().left = Some((2, Cut::NotDone));
    assert!(t.save().is_err());
    f.w().left = None;
    let t = f.open().unwrap();
    assert!(t.trouble().is_none(), "{:?}", t.trouble());
    assert_eq!(ids(&t), [PHONE]);
}
#[test]
fn when_the_disk_is_full_a_removed_device_still_stays_out() {
    // Removed, and only made smaller: both.
    let less: [fn(&mut Door); 2] = [
        |d| assert!(d.remove(&TABLET).is_some()),
        |d| {
            assert!(
                d.allow(&TABLET, Rights::MINE.with(Right::ALL[1], false))
                    .is_some()
            )
        },
    ];
    for less in less {
        let f = used();
        let mut t = f.open().unwrap();
        less(&mut t.door());
        f.w().disk_down = true;
        for _ in 0..2 {
            assert!(!t.save().unwrap_err().old_may_return);
        }
        f.w().disk_down = false;
        assert!(matches!(nobody_in(&f), Trouble::Older(_)));
        // Had it been saved in the end, all would be well.
        let f = used();
        let mut t = f.open().unwrap();
        less(&mut t.door());
        f.w().disk_down = true;
        t.save().unwrap_err();
        f.w().disk_down = false;
        assert_eq!(
            t.save(),
            Ok(true),
            "tried again although nothing new changed"
        );
        assert!(f.open().unwrap().trouble().is_none());
    }
}

#[test]
fn when_neither_disk_nor_store_work_it_says_that_a_device_may_return() {
    let f = used();
    let mut t = f.open().unwrap();
    f.w().disk_down = true;
    f.w().vault_down = true;
    assert!(t.remove(&TABLET).1.unwrap_err().old_may_return);
    assert_eq!(ids(&t), [PHONE], "out at once all the same");
}

#[test]
fn a_failed_save_that_only_adds_costs_nobody_their_pairing() {
    let f = used();
    let mut t = f.open().unwrap();
    t.door().restore(DeviceId([3; 32]), peer(Rights::CAREFUL));
    f.w().disk_down = true;
    assert!(!t.save().unwrap_err().old_may_return);
    f.w().disk_down = false;
    assert_eq!(ids(&f.open().unwrap()), [TABLET, PHONE]);
}

#[test]
fn a_list_that_would_be_too_long_to_read_is_not_written() {
    let f = used();
    let mut t = f.open().unwrap();
    for n in 0..30_000u32 {
        let mut id = [7; 32];
        id[..4].copy_from_slice(&n.to_be_bytes());
        t.door().restore(DeviceId(id), peer(Rights::CAREFUL));
    }
    assert!(t.save().is_err());
    assert_eq!(ids(&f.open().unwrap()), [TABLET, PHONE]);
}

#[test]
fn no_secret_is_in_any_file() {
    let f = used();
    let s = Secrets::from_bytes(&f.w().vault[&place().key()]).unwrap();
    for b in f.w().files.values() {
        for secret in [s.device.secret(), &*s.seal] {
            assert!(!b.windows(8).any(|w| secret.windows(8).any(|s| s == w)));
        }
    }
    assert!(opened(&f.list(), &s.seal).is_ok());
}

#[test]
fn random_bytes_are_new_every_time() {
    let a = fresh_word().unwrap();
    let b = fresh_word().unwrap();
    assert!(a.0 != b.0 && a.0 != [0; 32]);
    assert!(
        Fake::default().open().unwrap().key().id() != Fake::default().open().unwrap().key().id()
    );
    let s = Secrets::fresh().unwrap();
    assert!(*s.seal != *s.device.secret());
}

#[test]
fn every_pairing_begins_with_a_word_of_its_own() {
    let t = used().open().unwrap();
    let card = Card {
        device: DeviceKind::Other,
        name: Line::tidy("me"),
    };
    let sent = |steps: Vec<Step>| {
        let m = steps.into_iter().find_map(|s| match s {
            Step::Send(_, m) => Some(m),
            _ => None,
        });
        m.unwrap()
    };
    let one = sent(t.ask(DeviceId([5; 32]), &card, 0).unwrap());
    let _ = t.door().desk.shut();
    let two = sent(t.ask(DeviceId([5; 32]), &card, 0).unwrap());
    assert!(one != two);
}

#[test]
fn no_ending_blames_the_other_device() {
    for (why, told) in [
        (PairEnd::No, Outcome::SaidNo),
        (PairEnd::Late, Outcome::TooLate),
        (PairEnd::Broken, Outcome::TryAgain),
        (PairEnd::Gone, Outcome::TryAgain),
        (PairEnd::Version, Outcome::NeedsUpdate),
    ] {
        assert_eq!(outcome(&Step::Ended(why)), Some(told));
    }
    assert_eq!(outcome(&Step::Paired(TABLET)), None);
}

/// Puts this Trust behind a pretend device. The pretend network has keys of its own, so the door gets that one's name.
fn behind(t: &mut Trust, p: &mut Pretend) {
    let mut door = Door::new(p.id());
    Saved::of(&t.door()).give_to(&mut door);
    *t.door() = door;
    p.door = t.shared_door();
}

#[test]
fn paired_by_two_yeses_saved_and_still_paired_after_a_restart() {
    for (answer, rights) in [
        (Answer::Yes, Some(Rights::CAREFUL)),
        (Answer::YesMine, Some(Rights::MINE)),
        (Answer::No, None),
    ] {
        let f = Fake::default();
        let air = Air::new();
        let mut t = f.open().unwrap();
        let mut a = Pretend::new(&air, "a");
        let mut b = Pretend::new(&air, "b");
        behind(&mut t, &mut a);
        let steps = t.open_pairing(a.now_ms).unwrap();
        assert!(!steps.iter().any(|s| matches!(s, Step::Send(..))));
        b.connect(&a.id()).unwrap();
        settle(&mut [&mut a, &mut b]);
        b.ask_to_pair(&a.id(), 7);
        settle(&mut [&mut a, &mut b]);
        assert!(a.number().is_some() && a.number() == b.number());
        let shown = a.pairing.iter().find_map(|s| match s {
            Step::Show { attempt, .. } => Some(*attempt),
            _ => None,
        });
        b.answer_pairing(&a.id(), Some(Rights::CAREFUL));
        settle(&mut [&mut a, &mut b]);
        t.save().unwrap();
        assert!(ids(&t).is_empty(), "one yes is not enough");
        for s in t.answer(shown.unwrap(), answer, a.now_ms) {
            if let Step::Send(to, m) = s {
                a.tell(&to, &m).unwrap();
            }
        }
        settle(&mut [&mut a, &mut b]);
        t.save().unwrap();
        drop(t);
        let t = f.open().unwrap();
        assert_eq!(t.door().peer(&b.id()).map(|p| p.rights), rights);
    }
}
