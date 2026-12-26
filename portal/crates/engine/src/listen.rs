//! Teaching a button: an own device asks this one to take one key press, in this app's own window and with no hook
//! (contract 1.13). The shell brings its window forward and gives the program in front back; the page takes the press.

use std::{sync::Arc, time::Duration};

use joyportal_contract::{
    Id, Rights,
    wire::Line,
    messages::{KeyHeard, KeyListen, KeyListenStop},
};
use joyportal_link::Talk;
use serde_json::{Value, json};

use crate::core::{Inner, hex, random};

/// Listening ends by itself after this.
const PATIENCE: Duration = Duration::from_secs(15);
/// What `keys` says when nothing was heard.
const NONE: &str = "none";

fn heard(talk: &Talk, req: Id, keys: &str) {
    let _ = talk.send(&KeyHeard { req, keys: Line::tidy(keys) }.into());
}

fn own(inner: &Inner, talk: &Talk) -> bool {
    inner.peer(&talk.peer()).is_some_and(|p| p.rights == Rights::MINE)
}

/// End it, if `which` is the one running; `keys` goes to the device that asked.
fn end(inner: &Inner, which: impl Fn(&Arc<Talk>, Id) -> bool, keys: &str) -> bool {
    let (talk, req, front) = {
        let mut state = inner.state();
        if !state.remote.listening.as_ref().is_some_and(|(t, r, _)| which(t, *r)) {
            return false;
        }
        let Some(listening) = state.remote.listening.take() else {
            return false;
        };
        listening
    };
    heard(&talk, req, keys);
    inner.emit("key_listen", json!({"on": false}));
    // What came to the front meanwhile, most likely what was there before.
    if let Some((app, title, full)) = front {
        crate::remote::front(inner, &app, &title, full);
    }
    true
}

pub(crate) fn asked(inner: &Arc<Inner>, talk: &Arc<Talk>, m: &KeyListen) {
    // Not while somebody else's device is here, and one at a time.
    let guest = inner.state().talks.iter().any(|t| t.is_ready() && !own(inner, t));
    {
        let mut state = inner.state();
        if guest || state.remote.listening.is_some() || !own(inner, talk) {
            drop(state);
            return heard(talk, m.req, NONE);
        }
        state.remote.listening = Some((talk.clone(), m.req, None));
    }
    inner.emit("key_listen", json!({"on": true, "label": m.label.as_str(), "from": hex(&talk.peer().0)}));
    let (inner, req) = (Arc::downgrade(inner), m.req);
    std::thread::spawn(move || {
        std::thread::sleep(PATIENCE);
        if let Some(inner) = inner.upgrade() {
            end(&inner, |_, r| r == req, NONE);
        }
    });
}

pub(crate) fn stopped(inner: &Inner, talk: &Arc<Talk>, m: &KeyListenStop) {
    end(inner, |t, r| Arc::ptr_eq(t, talk) && r == m.req, NONE);
}

/// The page of this device took a press, or gave up (`keys` empty).
pub(crate) fn pressed(inner: &Inner, keys: &str) -> Result<Value, String> {
    let keys = keys.to_ascii_lowercase();
    if !keys.is_empty() && crate::pads::chord(&keys).is_none() {
        return Err("That press has no name here.".into());
    }
    let keys = if keys.is_empty() { NONE } else { &keys };
    end(inner, |_, _| true, keys);
    Ok(json!({}))
}

/// Ask an own device to listen. The answer comes as the event `key_heard`.
pub(crate) fn ask(inner: &Inner, to: joyportal_contract::DeviceId, label: &str) -> Result<Value, String> {
    let req = Id(random());
    let label = Line::tidy(if label.is_empty() { "a button" } else { label });
    let m = KeyListen { req, label }.into();
    let cannot = || "That device cannot listen for a key.".to_owned();
    let talk = inner.talk_for(to, &m).filter(|t| own(inner, t)).ok_or_else(cannot)?;
    inner.state().remote.asked_keys = Some((talk.clone(), req));
    talk.send(&m).map_err(|_| cannot())?;
    Ok(json!({"pending": true}))
}

pub(crate) fn stop(inner: &Inner) -> Result<Value, String> {
    if let Some((talk, req)) = inner.state().remote.asked_keys.clone() {
        let _ = talk.send(&KeyListenStop { req }.into());
    }
    Ok(json!({}))
}

pub(crate) fn answered(inner: &Inner, talk: &Arc<Talk>, m: &KeyHeard) {
    {
        let mut state = inner.state();
        if !state.remote.asked_keys.as_ref().is_some_and(|(t, r)| Arc::ptr_eq(t, talk) && *r == m.req) {
            return;
        }
        state.remote.asked_keys = None;
    }
    let keys = Some(m.keys.as_str()).filter(|k| *k != NONE && crate::pads::chord(k).is_some());
    inner.emit("key_heard", json!({"to": hex(&talk.peer().0), "keys": keys}));
}

pub(crate) fn closed(inner: &Inner, talk: &Arc<Talk>) {
    end(inner, |t, _| Arc::ptr_eq(t, talk), NONE);
}
