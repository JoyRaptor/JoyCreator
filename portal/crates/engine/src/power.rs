//! How a device is powered: ours, told to our own devices that ask, and theirs, as last heard.

use std::{
    collections::HashMap,
    sync::Arc,
    time::{Duration, Instant},
};

use joyportal_contract::{
    DeviceId, Id, Message,
    messages::{PowerNow, PowerWatch},
};
use joyportal_link::{Talk, lock};
use serde_json::{Value, json};

use crate::core::{Inner, random};

/// A change of charge is not told more often than this. The plug is told at once.
const PACE: Duration = Duration::from_secs(30);

/// Plugged into the mains or a charger, and how full the battery is (`None`: there is none, or not known).
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub struct Power {
    /// Mains or charger.
    pub plugged: bool,
    /// 0 to 100.
    pub charge: Option<u8>,
}

struct Watcher {
    talk: Arc<Talk>,
    req: Id,
    told: Option<(Power, Instant)>,
}

#[derive(Default)]
pub(crate) struct Powers {
    mine: Option<Power>,
    watchers: Vec<Watcher>,
    /// What we asked: the conversation, our request, and what it last said.
    theirs: HashMap<DeviceId, (Arc<Talk>, Id, Option<Power>)>,
}

/// Whether `now` should be said to one who last heard `told`.
fn due(told: Option<(Power, Instant)>, now: Power, at: Instant) -> bool {
    match told {
        None => true,
        Some((then, _)) if then == now => false,
        Some((then, when)) => then.plugged != now.plugged || at.duration_since(when) >= PACE,
    }
}

pub(crate) fn value(power: Option<Power>) -> Value {
    power.map_or(Value::Null, |p| json!({"plugged": p.plugged, "charge": p.charge}))
}

pub(crate) fn mine(inner: &Inner) -> Option<Power> {
    lock(&inner.power).mine
}

pub(crate) fn of(inner: &Inner, peer: DeviceId) -> Option<Power> {
    lock(&inner.power).theirs.get(&peer).and_then(|t| t.2)
}

pub(crate) fn set(inner: &Inner, now: Power) {
    lock(&inner.power).mine = Some(Power {
        charge: now.charge.filter(|c| *c <= 100),
        ..now
    });
    pass(inner);
}

/// Say what is due. Called at each change and from the engine's clock, for what had to wait.
pub(crate) fn pass(inner: &Inner) {
    let mut powers = lock(&inner.power);
    let Some(now) = powers.mine else { return };
    let at = Instant::now();
    for w in powers.watchers.iter_mut().filter(|w| due(w.told, now, at)) {
        let message = PowerNow {
            req: w.req,
            plugged: now.plugged,
            charge: now.charge.unwrap_or(255),
        };
        // A right taken back is refused by the door.
        let _ = w.talk.send(&message.into());
        w.told = Some((now, at));
    }
}

pub(crate) fn asked(inner: &Inner, talk: &Arc<Talk>, req: Id) {
    let own = lock(&inner.door)
        .peers()
        .any(|(id, p)| *id == talk.peer() && p.rights.is_mine());
    if !own {
        return;
    }
    let mut powers = lock(&inner.power);
    powers.watchers.retain(|w| w.talk.peer() != talk.peer());
    powers.watchers.push(Watcher {
        talk: talk.clone(),
        req,
        told: None,
    });
    drop(powers);
    pass(inner);
}

pub(crate) fn cancelled(inner: &Inner, peer: DeviceId, req: Id) {
    lock(&inner.power)
        .watchers
        .retain(|w| !(w.req == req && w.talk.peer() == peer));
}

pub(crate) fn lost(inner: &Inner, peer: DeviceId) {
    lock(&inner.power).watchers.retain(|w| w.talk.peer() != peer);
}

pub(crate) fn closed(inner: &Inner, talk: &Arc<Talk>) {
    let mut powers = lock(&inner.power);
    powers.watchers.retain(|w| !Arc::ptr_eq(&w.talk, talk));
    powers.theirs.retain(|_, (t, ..)| !Arc::ptr_eq(t, talk));
}

/// It just said what we may. A question it has not answered may have come too early, and its no can still be on the
/// way, overtaken by this: ask again. The old question's answer then counts for nothing.
pub(crate) fn told(inner: &Inner, to: DeviceId) {
    lock(&inner.power).theirs.retain(|d, (_, _, last)| *d != to || last.is_some());
    listen(inner, to);
}

/// Ask an own device how it is powered, if not already asked.
pub(crate) fn listen(inner: &Inner, to: DeviceId) {
    if lock(&inner.power).theirs.contains_key(&to) {
        return;
    }
    let req = Id(random());
    let ask = Message::from(PowerWatch { req });
    // Refused by the door unless each calls the other its own, and both know the message.
    if let Some(talk) = inner.talk_for(to, &ask) {
        lock(&inner.power)
            .theirs
            .insert(to, (talk.clone(), req, None));
        if talk.send(&ask).is_err() {
            lock(&inner.power).theirs.remove(&to);
        }
    }
}

pub(crate) fn came(inner: &Inner, peer: DeviceId, m: &PowerNow) {
    if let Some((_, req, last)) = lock(&inner.power).theirs.get_mut(&peer)
        && *req == m.req
    {
        *last = Some(Power {
            plugged: m.plugged,
            charge: (m.charge <= 100).then_some(m.charge),
        });
    }
}

/// `Failed` for our question. True when it was about power.
pub(crate) fn ended(inner: &Inner, req: Id) -> bool {
    let mut powers = lock(&inner.power);
    let before = powers.theirs.len();
    powers.theirs.retain(|_, (_, r, _)| *r != req);
    powers.theirs.len() != before
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_plug_is_told_at_once_and_the_charge_no_more_often_than_every_half_minute() {
        let then = Instant::now();
        let battery = |charge| Power {
            plugged: false,
            charge: Some(charge),
        };
        assert!(due(None, battery(50), then));
        let told = Some((battery(50), then));
        assert!(!due(told, battery(50), then + PACE * 9), "nothing changed");
        assert!(!due(told, battery(49), then + Duration::from_secs(29)));
        assert!(due(told, battery(49), then + PACE));
        let plug = Power {
            plugged: true,
            charge: Some(50),
        };
        assert!(due(told, plug, then));
    }
}
