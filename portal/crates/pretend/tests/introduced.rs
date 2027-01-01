//! Two devices are paired by hand while a third one introduces them to each other. Then there are two connections, and
//! the one with the smaller key gives one up. Every moment at which that can happen is tried, each way round.

use joyportal_contract::door::{Peer, Rights};
use joyportal_contract::messages::DeviceKind;
use joyportal_contract::pairing::Step;
use joyportal_contract::wire::Line;
use joyportal_contract::DeviceId;
use joyportal_link::lock;
use joyportal_pretend::{Air, Pretend, settle};

const YES: Option<Rights> = Some(Rights::CAREFUL);

/// The asker, the asked and a hub that both call their own. `first`: the asker has the smaller key.
fn three(first: bool) -> (Pretend, Pretend, DeviceId) {
    let air = Air::new();
    let mut all: Vec<Pretend> = ["one", "two"].map(|n| Pretend::new(&air, n)).into();
    all.sort_by_key(Pretend::id);
    if first {
        all.reverse();
    }
    let (mut a, mut b) = (all.pop().unwrap(), all.pop().unwrap());
    assert_eq!(a.id() < b.id(), first);
    let hub = Pretend::new(&air, "hub").id();
    a.trust(&hub, Rights::MINE);
    b.trust(&hub, Rights::MINE);
    (a, b, hub)
}

/// The hub says who the other is, as the engine takes it.
fn introduced(d: &mut Pretend, hub: &DeviceId, other: &DeviceId) {
    let peer = Peer { name: Line::tidy("other"), device: DeviceKind::Other, rights: Rights::MINE };
    lock(&d.door).introduce(hub, *other, peer);
}

fn paired(d: &Pretend, with: &DeviceId) -> usize {
    d.pairing.iter().filter(|s| matches!(s, Step::Paired(p) if p == with)).count()
}

/// One that was only introduced goes again when its introduction does; one paired by hand stays.
fn by_hand(d: &Pretend, other: &DeviceId) -> bool {
    lock(&d.door).remove_introduced(other).is_none()
}

/// When each hears of the other, and when the second connection is made, as rounds of the play; who dials that one, and
/// who says yes first.
#[derive(Clone, Copy, Debug)]
struct Plan {
    asker_smaller: bool,
    a_hears: usize,
    b_hears: usize,
    dials: usize,
    a_dials: bool,
    a_says_first: bool,
}

const ROUNDS: usize = 12;

fn play(p: Plan) {
    let (mut a, mut b, hub) = three(p.asker_smaller);
    let (ia, ib) = (a.id(), b.id());
    b.open_pairing(2);
    let mut said = [false; 2];
    // Before round 1 they may know each other already, and be connected.
    for round in 0..ROUNDS * 3 {
        if round == p.a_hears {
            introduced(&mut a, &hub, &ib);
        }
        if round == p.b_hears {
            introduced(&mut b, &hub, &ia);
        }
        if round == 1 {
            a.connect(&ib).unwrap();
            a.ask_to_pair(&ib, 1);
        }
        // Both first know each other: one that is a stranger is not called by an introduction.
        if round == p.dials.max(p.a_hears).max(p.b_hears) {
            if p.a_dials { a.connect(&ib).unwrap() } else { b.connect(&ia).unwrap() }
        }
        a.step();
        b.step();
        // One says yes at once, the other some rounds later.
        let (first, late) = if p.a_says_first { (0, 1) } else { (1, 0) };
        let shown = a.number().is_some() && b.number().is_some();
        for (who, when) in [(first, 0), (late, 6)] {
            if shown && !said[who] && round >= when {
                said[who] = true;
                if who == 0 { a.answer_pairing(&ib, YES) } else { b.answer_pairing(&ia, YES) }
            }
        }
    }
    settle(&mut [&mut a, &mut b]);
    for (d, o) in [(&a, &ib), (&b, &ia)] {
        assert!(!d.pairing.iter().any(|s| matches!(s, Step::Ended(_))), "{p:?}: it ended");
        assert_eq!(paired(d, o), 1, "{p:?}");
        assert!(d.is_ready(o), "{p:?}: connected");
        assert_eq!(d.connections(o), 1, "{p:?}: one connection is left");
        assert!(by_hand(d, o), "{p:?}: an introduction never stands for it");
    }
    assert_eq!(a.number(), b.number());
}

#[test]
fn a_pairing_by_hand_ends_well_whenever_they_are_introduced() {
    for asker_smaller in [true, false] {
        for a_dials in [true, false] {
            for a_says_first in [true, false] {
                for a_hears in 0..ROUNDS {
                    for b_hears in 0..ROUNDS {
                        for dials in 0..ROUNDS {
                            play(Plan { asker_smaller, a_hears, b_hears, dials, a_dials, a_says_first });
                        }
                    }
                }
            }
        }
    }
}

#[test]
fn an_introduction_does_not_finish_one_and_a_no_stays_a_no() {
    for asker_smaller in [true, false] {
        let (mut a, mut b, hub) = three(asker_smaller);
        let (ia, ib) = (a.id(), b.id());
        b.open_pairing(2);
        introduced(&mut a, &hub, &ib);
        introduced(&mut b, &hub, &ia);
        a.connect(&ib).unwrap();
        a.ask_to_pair(&ib, 1);
        b.connect(&ia).unwrap();
        settle(&mut [&mut a, &mut b]);
        a.answer_pairing(&ib, YES);
        settle(&mut [&mut a, &mut b]);
        assert_eq!((paired(&a, &ib), paired(&b, &ia)), (0, 0), "one yes is not two");
        assert_eq!(a.connections(&ib), 2, "both wait for the answer");
        b.answer_pairing(&ia, None);
        settle(&mut [&mut a, &mut b]);
        for (d, o) in [(&a, &ib), (&b, &ia)] {
            assert_eq!(paired(d, o), 0);
            assert!(d.pairing.iter().any(|s| matches!(s, Step::Ended(_))));
            assert_eq!(d.connections(o), 1, "and then one is enough");
            assert!(!by_hand(d, o), "it is still only introduced");
        }
    }
}

#[test]
fn without_a_pairing_the_older_one_goes_at_once() {
    let (mut a, mut b, hub) = three(true);
    let (ia, ib) = (a.id(), b.id());
    introduced(&mut a, &hub, &ib);
    introduced(&mut b, &hub, &ia);
    a.connect(&ib).unwrap();
    b.connect(&ia).unwrap();
    settle(&mut [&mut a, &mut b]);
    assert_eq!((a.connections(&ib), b.connections(&ia)), (1, 1));
}
