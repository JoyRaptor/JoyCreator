//! Look for something on a site on that computer, from the device in the hand (contract 1.25, "Searching a site").

use std::{collections::HashMap, sync::Arc};

use joyportal_contract::{
    DeviceId, Id, Message, Right,
    messages::{Fail, WebFind, WebFound},
    wire::{Line, Private},
};
use joyportal_link::{Talk, lock};
use serde_json::{Value, json};

use crate::core::{Inner, hex, random};

const WORDS_MAX: usize = 400;
const AWAY: &str = "That device cannot be reached right now.";

/// What we asked, and whom.
#[derive(Default)]
pub(crate) struct Searches(HashMap<[u8; 16], DeviceId>);

// ---------------------------------------------------------------- on the computer

pub(crate) fn asked(inner: &Arc<Inner>, talk: &Arc<Talk>, m: WebFind) {
    let t = talk.clone();
    crate::remote::serve_long(inner, talk, m.req, move |inner| {
        let did = if inner.host.screen_locked() == Some(true) {
            Err("That computer is locked.".to_owned())
        } else {
            inner.host.web_search(m.site.as_str(), m.words.reveal())
        };
        let (here, error) = match did {
            Ok(here) => (here, String::new()),
            Err(why) => (false, why),
        };
        let error = Line::new(error).or_else(|_| Line::new("That did not work.")).map_err(|_| Fail::Unable)?;
        t.send(&WebFound { req: m.req, here, error }.into()).map_err(|_| Fail::Unable)
    });
}

// ---------------------------------------------------------------- on the device in the hand

/// `web_search {to, site, words}`. How it went comes as the event `web_search`.
pub(crate) fn command(inner: &Inner, to: DeviceId, args: &Value) -> Result<Value, String> {
    if !inner.state().you_may.get(&to).is_some_and(|r| r.has(Right::Control)) {
        return Err("That device does not let this one control it.".into());
    }
    let words = args["words"].as_str().unwrap_or("").trim();
    if words.is_empty() || words.len() > WORDS_MAX {
        return Err("Type what to look for, in a few words.".into());
    }
    let site = Line::new(args["site"].as_str().unwrap_or("").to_owned()).map_err(|_| "That is not a site.")?;
    let words = Private::new(words.to_owned()).map_err(|_| "Type what to look for, in a few words.")?;
    let req = Id(random());
    let ask = Message::from(WebFind { req, site, words });
    let talk = inner.talk_for(to, &ask).ok_or(AWAY)?;
    if !talk.knows(ask.kind()) {
        return Err("That computer needs the newest Joy Portal to search from here.".into());
    }
    // Remembered first: the answer may be quicker than we are.
    lock(&inner.searches).0.insert(req.0, to);
    talk.send(&ask).map_err(|_| {
        lock(&inner.searches).0.remove(&req.0);
        AWAY.to_owned()
    })?;
    Ok(json!({}))
}

fn taken(inner: &Inner, req: Id) -> Option<DeviceId> {
    lock(&inner.searches).0.remove(&req.0)
}

pub(crate) fn came(inner: &Inner, peer: DeviceId, m: &WebFound) {
    if lock(&inner.searches).0.get(&m.req.0) != Some(&peer) {
        return;
    }
    taken(inner, m.req);
    let said = match m.error.as_str() {
        "" => json!({"to": hex(&peer.0), "how": if m.here { "here" } else { "opened" }}),
        why => json!({"to": hex(&peer.0), "error": why}),
    };
    inner.emit("web_search", said);
}

/// `Failed` or a refusal for our question. True when it was about a search.
pub(crate) fn ended(inner: &Inner, req: Id, why: Option<Fail>) -> bool {
    let Some(peer) = taken(inner, req) else { return false };
    let error = if why == Some(Fail::Busy) { "That computer is busy." } else { "That computer could not do it." };
    inner.emit("web_search", json!({"to": hex(&peer.0), "error": error}));
    true
}
