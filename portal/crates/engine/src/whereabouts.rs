//! Own devices tell each other where they can be reached, so that they meet again after travel (contract 1.8).

use std::sync::Arc;

use joyportal_contract::{
    DeviceId, Rights,
    messages::Whereabouts as Message,
    wire::{Line, List},
};
use joyportal_link::{Talk, lock};
use portal_net::Whereabouts;

use crate::core::Inner;

/// What was last said over each conversation.
pub(crate) type Told = Vec<(Arc<Talk>, Whereabouts)>;

fn own(inner: &Inner, id: DeviceId) -> bool {
    inner.peer(&id).is_some_and(|p| p.rights == Rights::MINE)
}

/// Say it to each own device that has not heard it as it is now. Called when a conversation begins, when rights
/// change and when our own address or relay changes.
pub(crate) fn pass(inner: &Inner) {
    let talks = inner.state().talks.clone();
    let now = inner.net.whereabouts();
    let mut told = lock(&inner.told);
    told.retain(|(t, _)| talks.iter().any(|x| Arc::ptr_eq(t, x)));
    for talk in talks.iter().filter(|t| t.is_ready() && own(inner, t.peer())) {
        let at = told.iter().position(|(t, _)| Arc::ptr_eq(t, talk));
        if at.is_some_and(|i| told[i].1 == now) {
            continue;
        }
        let addrs = now.addrs.iter().map(|a| Line::tidy(&a.to_string()));
        let Ok(addrs) = List::new(addrs.collect()) else {
            continue;
        };
        let relay = Line::tidy(now.relay.as_deref().unwrap_or_default());
        // Refused by the door until it calls us its own too, and by an older version.
        if talk.send(&Message { relay, addrs }.into()).is_ok() {
            match at {
                Some(i) => told[i].1 = now.clone(),
                None => told.push((talk.clone(), now.clone())),
            }
        }
    }
}

/// An own device said where it is.
pub(crate) fn came(inner: &Inner, peer: DeviceId, m: &Message) {
    if !own(inner, peer) {
        return;
    }
    let told = Whereabouts {
        relay: Some(m.relay.as_str().to_owned()).filter(|r| !r.is_empty()),
        addrs: m
            .addrs
            .as_slice()
            .iter()
            .filter_map(|a| a.as_str().parse().ok())
            .collect(),
    };
    if inner.net.learn(&peer, &told).is_err() {
        inner.error("Where another device is could not be saved.");
    }
}
