//! Pairing, as the contract's desk defines it: the same number on both, a yes on both.

use std::sync::Arc;

use joyportal_contract::{DeviceId, Rights, messages::PairEnd, pairing::Step};
use joyportal_link::{lock, pick};
use joyportal_trust::fresh_word;
use qrcode::{QrCode, render::svg};
use serde_json::json;

use crate::core::{Inner, hex};

#[derive(Default)]
pub(crate) struct Pairing {
    /// The number on the screen: which attempt it names.
    showing: Option<[u8; 32]>,
    /// The device whose ticket we typed in, until that pairing ends.
    joining: Option<DeviceId>,
}

/// Carry out steps of the desk that did not come out of a conversation.
pub(crate) fn steps(inner: &Arc<Inner>, steps: Vec<Step>) {
    for s in steps {
        match s {
            Step::Send(to, m) => {
                let talks = inner.talks(to);
                if let Some(talk) = pick(talks.iter(), &m) {
                    let _ = talk.send(&m);
                }
            }
            Step::Paired(id) => {
                // The conversation greets the device it has now paired with.
                match inner.talks(id).last() {
                    Some(talk) => {
                        for heard in talk.pairing(vec![Step::Paired(id)]) {
                            if let joyportal_link::Heard::Pairing(s) = heard {
                                step(inner, s);
                            }
                        }
                    }
                    None => step(inner, Step::Paired(id)),
                }
            }
            s => step(inner, s),
        }
    }
}

/// Show the owner one step.
pub(crate) fn step(inner: &Arc<Inner>, s: Step) {
    match s {
        Step::Show {
            name,
            number,
            attempt,
            ..
        } => {
            inner.state().pairing.showing = Some(attempt);
            inner.emit(
                "pair_number",
                json!({"number": number, "name": name.as_str()}),
            );
        }
        Step::Paired(id) => {
            {
                let mut state = inner.state();
                state.pairing = Pairing::default();
            }
            crate::intro::paired(inner, id);
            inner.emit("paired", json!({"id": hex(&id.0)}));
            inner.list_changed();
            same_again(inner, id);
        }
        Step::Ended(why) => {
            end(inner);
            inner.error(match why {
                PairEnd::No => "Pairing stopped: one side said no.",
                PairEnd::Late => "Pairing took too long. Start again.",
                PairEnd::Version => "One of the two devices needs a newer Portal.",
                PairEnd::Broken | PairEnd::Gone => "Pairing did not work. Start again on both.",
            });
        }
        Step::TakenBack { .. } => {
            inner.error("The other device said no after all. Remove it from the list.");
        }
        Step::Send(..) => steps(inner, vec![s]),
    }
}

/// A device that lost its key comes back as a new one, and the old entry stays. A name proves nothing, so the page asks:
/// only when exactly one own device of that name and kind is there and out of reach.
fn same_again(inner: &Inner, id: DeviceId) {
    let Some(new) = inner.peer(&id) else { return };
    let alike: Vec<DeviceId> = lock(&inner.door)
        .peers()
        .filter(|(other, p)| **other != id && p.rights.is_mine() && p.name == new.name && p.device == new.device)
        .map(|(other, _)| *other)
        .collect();
    // One that said which machine it is needs no question: `intro::replaced` knows it again by itself, or it is another.
    if let [old] = alike[..]
        && inner.talks(old).is_empty()
        && !crate::intro::has_mark(inner, &old)
    {
        inner.emit("same_again", json!({"id": hex(&id.0), "old": hex(&old.0), "name": new.name.as_str()}));
    }
}

/// The pairing is over without a result: forget what was only for it.
fn end(inner: &Inner) {
    let joined = {
        let mut state = inner.state();
        state.pairing.showing = None;
        state.pairing.joining.take()
    };
    if let Some(id) = joined
        && inner.peer(&id).is_none()
    {
        let _ = inner.net.forget(&id);
        for talk in inner.talks(id) {
            talk.link().close();
        }
    }
}

/// Whether we are joining this device. That begins before our desk knows of it: the connection is made first.
pub(crate) fn joins(inner: &Inner, peer: DeviceId) -> bool {
    inner.state().pairing.joining == Some(peer)
}

/// A conversation ended.
pub(crate) fn closed(inner: &Arc<Inner>, peer: DeviceId) {
    if inner.talks(peer).is_empty() {
        let out = lock(&inner.door).desk.lost(&peer);
        steps(inner, out);
    }
}

pub(crate) fn open(inner: &Arc<Inner>) -> Result<(String, String), String> {
    let word = fresh_word().map_err(|_| "This device gave no random numbers.")?;
    let ticket = inner.net.ticket_now();
    let qr = QrCode::new(ticket.as_bytes())
        .map_err(|_| "The code is too long to draw.")?
        .render::<svg::Color>()
        .min_dimensions(256, 256)
        .build();
    let out = lock(&inner.door).desk.open(word, inner.now_ms());
    inner.state().pairing.showing = None;
    steps(inner, out);
    Ok((ticket, qr))
}

/// The owner left the pairing screen: the ticket is worth nothing from now on.
pub(crate) fn shut(inner: &Arc<Inner>) {
    let out = lock(&inner.door).desk.shut();
    // Leaving by oneself is no error to report.
    for s in out {
        if let Step::Send(..) = s {
            steps(inner, vec![s]);
        }
    }
    end(inner);
}

pub(crate) fn join(inner: &Arc<Inner>, ticket: &str) -> Result<(), String> {
    // First, so that ending an earlier attempt cannot forget what this one learns.
    shut(inner);
    let id = inner
        .net
        .add_peer(ticket)
        .map_err(|_| "That is not a Portal code.")?;
    if id == inner.me {
        let _ = inner.net.forget(&id);
        return Err("That is this device's own code.".into());
    }
    inner.state().pairing.joining = Some(id);
    let me = inner.clone();
    let call = move || {
        use joyportal_link::Network;
        let link = me.net.connect(&id);
        if me.state().pairing.joining != Some(id) {
            return;
        }
        let talk = link.ok().and_then(|l| me.converse(l));
        let word = fresh_word().ok();
        let (Some(talk), Some(word)) = (talk, word) else {
            end(&me);
            me.error("That device did not answer. Is its pairing screen still open?");
            return;
        };
        let out = lock(&me.door).desk.ask(id, &me.card, word, me.now_ms());
        for heard in talk.pairing(out) {
            if let joyportal_link::Heard::Pairing(s) = heard {
                step(&me, s);
            }
        }
    };
    if !inner.spawn("portal-join", call) {
        return Err("This device is too busy.".into());
    }
    Ok(())
}

pub(crate) fn answer(inner: &Arc<Inner>, yes: bool) -> Result<(), String> {
    let showing = if yes {
        inner.state().pairing.showing
    } else {
        inner.state().pairing.showing.take()
    };
    match (showing, yes) {
        (Some(attempt), _) => {
            let rights = yes.then_some(Rights::CAREFUL);
            let out = lock(&inner.door).pair_answer(attempt, rights, inner.now_ms());
            steps(inner, out);
            Ok(())
        }
        (None, false) => {
            shut(inner);
            Ok(())
        }
        (None, true) => Err("Nothing is waiting to pair.".into()),
    }
}
