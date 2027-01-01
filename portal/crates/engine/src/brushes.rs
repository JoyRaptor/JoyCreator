//! The row of brushes on a pad (ZBrush), on both ends (contract 1.25, `PADS.md`). The computer asks the program only when
//! a pad asks; nothing is watched. The device with the pad keeps the pictures, so that they cross once.

use std::{collections::HashMap, fs, path::PathBuf, sync::Arc};

use joyportal_contract::{
    DeviceId, Id, Message, Right,
    messages::{BrushAct, BrushAsk, BrushPicture, BrushSaid, Cancel, Fail, Failed},
    wire::{Bytes, Private},
};
use joyportal_link::{Talk, lock};
use serde_json::{Value, json};
use sha2::{Digest, Sha256};

use crate::core::{Inner, hex, random};

/// The most pictures in one question, and the most that are kept of one computer.
const ASK_MAX: usize = 40;
const KEPT_MAX: usize = 1500;
/// The longest list on the wire.
const LIST_MAX: usize = 64_000;
const NAME_MAX: usize = 200;
const FOLDER: &str = "brush-pictures";
const AWAY: &str = "That device cannot be reached right now.";
const TOO_OLD: &str = "That computer needs the newest Joy Portal for its brushes.";

#[derive(Default)]
pub(crate) struct Brushes {
    /// What we asked, and whom.
    ours: HashMap<[u8; 16], (DeviceId, BrushAct)>,
}

fn names(v: &Value) -> Result<Vec<String>, String> {
    let list = v.as_array().filter(|l| l.len() <= ASK_MAX).ok_or("The list of brushes is not right.")?;
    let name = |n: &Value| n.as_str().filter(|n| !n.is_empty() && n.len() <= NAME_MAX).map(str::to_owned);
    list.iter().map(|n| name(n).ok_or_else(|| "That is not a brush.".to_owned())).collect()
}

// ---------------------------------------------------------------- on the computer

fn say(talk: &Talk, req: Id, act: BrushAct, said: &Value) -> Result<(), Fail> {
    let said = Private::new(said.to_string()).map_err(|_| Fail::Unable)?;
    talk.send(&BrushSaid { req, act, said }.into()).map_err(|_| Fail::Unable)
}

fn now(talk: &Talk, req: Id, now: Result<Option<String>, String>) -> Result<(), Fail> {
    let said = match now {
        Ok(now) => json!({"now": now}),
        Err(why) => json!({"now": null, "error": why}),
    };
    say(talk, req, BrushAct::Now, &said)
}

fn list(inner: &Inner) -> Result<Value, String> {
    let mut room = LIST_MAX - 20;
    let items = inner.host.brushes()?.into_iter().filter(|(id, _)| id.len() <= NAME_MAX).map_while(|(id, name)| {
        let item = json!({"id": id, "name": name});
        room = room.checked_sub(item.to_string().len() + 1)?;
        Some(item)
    });
    Ok(Value::Array(items.collect()))
}

fn answer(inner: &Inner, talk: &Talk, req: Id, act: BrushAct, which: &[String]) -> Result<(), Fail> {
    match act {
        BrushAct::All => match list(inner) {
            Ok(all) => {
                // The list is there at once; the program takes a moment to say which one is in use.
                say(talk, req, BrushAct::All, &json!({"all": all}))?;
                now(talk, req, inner.host.brush_now())
            }
            Err(why) => {
                say(talk, req, BrushAct::All, &json!({"all": [], "error": why}))?;
                now(talk, req, Ok(None))
            }
        },
        BrushAct::Pictures => {
            for id in which {
                let png = inner.host.brush_picture(id).ok().and_then(|p| Bytes::new(p).ok());
                let png = png.or_else(|| Bytes::new(Vec::new()).ok()).ok_or(Fail::Unable)?;
                let which = Private::new(id.clone()).map_err(|_| Fail::Unable)?;
                crate::remote::push(inner, talk, &BrushPicture { req, which, png }.into());
            }
            say(talk, req, BrushAct::Pictures, &json!({}))
        }
        BrushAct::Pick => now(talk, req, inner.host.brush_pick(which.first().ok_or(Fail::Unable)?)),
        BrushAct::Now => Err(Fail::Unable),
    }
}

pub(crate) fn asked(inner: &Arc<Inner>, talk: &Arc<Talk>, m: BrushAsk) {
    let refuse = |why| {
        let _ = talk.send(&Failed { req: m.req, why }.into());
    };
    if !inner.peer(&talk.peer()).is_some_and(|p| p.rights.is_mine()) {
        return refuse(Fail::NotAllowed);
    }
    let given = serde_json::from_str(m.which.reveal()).map_err(|_| String::new()).and_then(|v: Value| names(&v));
    let Ok(which) = given else { return refuse(Fail::Unable) };
    let (t, act, req) = (talk.clone(), m.act, m.req);
    crate::remote::serve_long(inner, talk, req, move |inner| answer(inner, &t, req, act, &which));
}

// ---------------------------------------------------------------- on the device with the pad

fn kept(inner: &Inner, of: DeviceId) -> PathBuf {
    inner.data_dir.join(FOLDER).join(&hex(&of.0)[..32])
}

fn file(inner: &Inner, of: DeviceId, id: &str) -> PathBuf {
    let hash: [u8; 32] = Sha256::digest(id.as_bytes()).into();
    kept(inner, of).join(format!("{}.png", &hex(&hash)[..32]))
}

/// A device that was removed leaves no pictures.
pub(crate) fn forget(inner: &Inner, of: DeviceId) {
    let _ = fs::remove_dir_all(kept(inner, of));
}

fn shown(inner: &Inner, of: DeviceId, id: &str, png: &[u8]) {
    let png = if png.is_empty() { Value::Null } else { crate::watch::base64(png).into() };
    inner.emit("brush_pic", json!({"to": hex(&of.0), "id": id, "png": png}));
}

fn ask(inner: &Inner, to: DeviceId, act: BrushAct, which: &[String]) -> Result<Value, String> {
    if !inner.state().you_may.get(&to).is_some_and(|r| r.has(Right::Control)) {
        return Err("That device does not let this one control it.".into());
    }
    let req = Id(random());
    let which = Private::new(json!(which).to_string()).map_err(|_| "Those are too many brushes at once.")?;
    let ask = Message::from(BrushAsk { req, act, which });
    let talk = inner.talk_for(to, &ask).ok_or(AWAY)?;
    if !talk.knows(ask.kind()) {
        return Err(TOO_OLD.into());
    }
    // Remembered first: the answer may be quicker than we are. Of each kind but pictures only the newest counts.
    let old: Vec<[u8; 16]> = {
        let mut b = lock(&inner.brushes);
        let same = |(_, (p, a)): &(&[u8; 16], &(DeviceId, BrushAct))| *p == to && *a == act && act == BrushAct::All;
        let old: Vec<[u8; 16]> = b.ours.iter().filter(same).map(|(k, _)| *k).collect();
        b.ours.retain(|k, _| !old.contains(k));
        b.ours.insert(req.0, (to, act));
        old
    };
    for k in old {
        let _ = talk.send(&Cancel { req: Id(k) }.into());
    }
    talk.send(&ask).map_err(|_| {
        lock(&inner.brushes).ours.remove(&req.0);
        AWAY.to_owned()
    })?;
    Ok(json!({}))
}

/// `brushes`, `brush_pics` and `brush_pick`.
pub(crate) fn command(inner: &Inner, to: DeviceId, cmd: &str, args: &Value) -> Result<Value, String> {
    match cmd {
        "brushes" => ask(inner, to, BrushAct::All, &[]),
        "brush_pick" => ask(inner, to, BrushAct::Pick, &names(&json!([args["id"]]))?),
        _ => {
            let missing: Vec<String> = names(&args["ids"])?
                .into_iter()
                .filter(|id| match fs::read(file(inner, to, id)) {
                    Ok(png) => {
                        shown(inner, to, id, &png);
                        false
                    }
                    Err(_) => true,
                })
                .collect();
            if missing.is_empty() { Ok(json!({})) } else { ask(inner, to, BrushAct::Pictures, &missing) }
        }
    }
}

fn mine(inner: &Inner, peer: DeviceId, req: Id) -> bool {
    lock(&inner.brushes).ours.get(&req.0).is_some_and(|(p, _)| *p == peer)
}

pub(crate) fn said_came(inner: &Inner, peer: DeviceId, m: &BrushSaid) {
    if !mine(inner, peer, m.req) {
        return;
    }
    if m.act != BrushAct::All {
        lock(&inner.brushes).ours.remove(&m.req.0);
    }
    let Ok(Value::Object(mut said)) = serde_json::from_str(m.said.reveal()) else { return };
    said.insert("to".into(), hex(&peer.0).into());
    match m.act {
        BrushAct::All => {
            // The one in use follows as `brush_now`.
            said.insert("now".into(), Value::Null);
            inner.emit("brushes", Value::Object(said));
        }
        BrushAct::Now => inner.emit("brush_now", Value::Object(said)),
        BrushAct::Pictures | BrushAct::Pick => {}
    }
}

pub(crate) fn picture_came(inner: &Inner, peer: DeviceId, m: &BrushPicture) {
    if !mine(inner, peer, m.req) {
        return;
    }
    let (id, png) = (m.which.reveal(), m.png.as_slice());
    let dir = kept(inner, peer);
    let room = fs::read_dir(&dir).map_or(0, Iterator::count) < KEPT_MAX;
    // One without a picture is asked again another day: it may have been busy only.
    if room && png.starts_with(b"\x89PNG") && fs::create_dir_all(&dir).is_ok() {
        let _ = fs::write(file(inner, peer, id), png);
    }
    shown(inner, peer, id, png);
}

/// `Failed` or a refusal for our question. True when it was about brushes.
pub(crate) fn ended(inner: &Inner, req: Id, why: Option<Fail>) -> bool {
    let Some((peer, act)) = lock(&inner.brushes).ours.remove(&req.0) else { return false };
    let error = match why {
        Some(Fail::Busy) => "That computer is busy.",
        Some(Fail::NotAllowed) => "That computer does not count this device as its own.",
        _ => "That computer cannot tell its brushes.",
    };
    let to = hex(&peer.0);
    match act {
        BrushAct::All => inner.emit("brushes", json!({"to": to, "all": [], "now": null, "error": error})),
        BrushAct::Pick => inner.emit("brush_now", json!({"to": to, "now": null, "error": error})),
        BrushAct::Pictures | BrushAct::Now => {}
    }
    true
}
