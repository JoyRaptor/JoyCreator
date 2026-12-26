//! Messages a phone got, shown on an own computer, and the answers back. Nothing here is logged or written to disk;
//! a message is passed on and forgotten.

use std::{collections::HashMap, sync::Arc};

use joyportal_contract::{
    DeviceId, Id, Message, Right,
    messages::{Fail, Failed, TextNotice, TextReplied, TextReply, TextsWatch},
    wire::{Line, Private},
};
use joyportal_link::{Talk, lock};
use serde_json::{Value, json};

use crate::core::{Inner, hex, random, unhex};

#[derive(Default)]
pub(crate) struct Texts {
    /// Who is told here.
    watchers: Vec<(Arc<Talk>, Id)>,
    /// Answers they sent that our shell has not finished.
    replies: HashMap<[u8; 16], Arc<Talk>>,
    /// Whose messages we asked for.
    theirs: HashMap<DeviceId, (Arc<Talk>, Id)>,
    /// Answers of ours under way: to whom, and which message.
    sent: HashMap<[u8; 16], (DeviceId, u32)>,
}

/// At most `max` bytes, cut between characters.
fn cut(s: &str, max: usize) -> &str {
    let mut end = s.len().min(max);
    while !s.is_char_boundary(end) {
        end -= 1;
    }
    &s[..end]
}

fn private<const MAX: usize>(s: &str) -> Result<Private<MAX>, String> {
    Private::new(cut(s, MAX)).map_err(|_| "That text cannot be sent.".to_owned())
}

/// The shell saw a message from an app its owner chose: `{id, app, who, text, reply}`. Only those watching now hear.
pub(crate) fn notice(inner: &Inner, args: &Value) -> Result<(), String> {
    let word = |k: &str| args[k].as_str().unwrap_or_default();
    let notice = args["id"].as_u64().and_then(|n| u32::try_from(n).ok());
    let notice = notice.ok_or("\"id\" is missing.")?;
    let (who, text) = (private(word("who"))?, private(word("text"))?);
    for (talk, req) in &lock(&inner.texts).watchers {
        let m = TextNotice {
            req: *req,
            notice,
            app: Line::tidy(word("app")),
            who: who.clone(),
            text: text.clone(),
            can_reply: args["reply"].as_bool() == Some(true),
        };
        // A right taken back is refused by the door.
        let _ = talk.send(&m.into());
    }
    Ok(())
}

pub(crate) fn asked(inner: &Inner, talk: &Arc<Talk>, req: Id) {
    let mut texts = lock(&inner.texts);
    texts.watchers.retain(|(t, _)| t.peer() != talk.peer());
    texts.watchers.push((talk.clone(), req));
}

/// Ask an own device for its messages, if not asked already.
pub(crate) fn listen(inner: &Inner, to: DeviceId) {
    if lock(&inner.texts).theirs.contains_key(&to) {
        return;
    }
    let req = Id(random());
    let ask = Message::from(TextsWatch { req });
    if let Some(talk) = inner.talk_for(to, &ask) {
        lock(&inner.texts).theirs.insert(to, (talk.clone(), req));
        if talk.send(&ask).is_err() {
            lock(&inner.texts).theirs.remove(&to);
        }
    }
}

pub(crate) fn came(inner: &Inner, peer: DeviceId, m: &TextNotice) {
    if !lock(&inner.texts)
        .theirs
        .get(&peer)
        .is_some_and(|(_, r)| *r == m.req)
    {
        return;
    }
    inner.emit(
        "text",
        json!({"to": hex(&peer.0), "id": m.notice, "app": m.app.as_str(), "who": m.who.reveal(),
               "text": m.text.reveal(), "reply": m.can_reply}),
    );
}

/// `text_reply {to, id, text}`.
pub(crate) fn reply(inner: &Inner, to: DeviceId, args: &Value) -> Result<Value, String> {
    let notice = args["id"].as_u64().and_then(|n| u32::try_from(n).ok());
    let notice = notice.ok_or("\"id\" is missing.")?;
    let words = args["text"].as_str().unwrap_or_default();
    if words.trim().is_empty() || words.len() > 4096 {
        return Err("Write a shorter answer.".into());
    }
    let req = Id(random());
    let m = Message::from(TextReply {
        req,
        notice,
        text: private(words)?,
    });
    let gone = || "That device cannot be reached right now.".to_owned();
    let talk = inner.talk_for(to, &m).ok_or_else(gone)?;
    lock(&inner.texts).sent.insert(req.0, (to, notice));
    if talk.send(&m).is_err() {
        lock(&inner.texts).sent.remove(&req.0);
        return Err(gone());
    }
    Ok(json!({}))
}

/// An answer for us to hand to the app: the shell does it and says `text_replied`.
pub(crate) fn reply_came(inner: &Inner, talk: &Arc<Talk>, m: &TextReply) {
    {
        let mut texts = lock(&inner.texts);
        if texts.replies.len() >= 16 {
            drop(texts);
            let why = Fail::Busy;
            let _ = talk.send(&Failed { req: m.req, why }.into());
            return;
        }
        texts.replies.insert(m.req.0, talk.clone());
    }
    inner.emit(
        "app_text_reply",
        json!({"req": hex(&m.req.0), "id": m.notice, "text": m.text.reveal()}),
    );
}

/// `text_replied {req, ok}`.
pub(crate) fn replied(inner: &Inner, args: &Value) -> Result<(), String> {
    let req = unhex::<16>(args["req"].as_str().unwrap_or_default()).ok_or("Which answer?")?;
    let talk = lock(&inner.texts).replies.remove(&req);
    if let Some(talk) = talk {
        let ok = args["ok"].as_bool() == Some(true);
        let _ = talk.send(&TextReplied { req: Id(req), ok }.into());
    }
    Ok(())
}

fn told(inner: &Inner, to: DeviceId, notice: u32, ok: bool) {
    inner.emit(
        "text_replied",
        json!({"to": hex(&to.0), "id": notice, "ok": ok}),
    );
}

pub(crate) fn replied_came(inner: &Inner, m: &TextReplied) {
    let sent = lock(&inner.texts).sent.remove(&m.req.0);
    if let Some((to, notice)) = sent {
        told(inner, to, notice, m.ok);
    }
}

/// `Failed` or a refusal for a question of ours. True when it was about messages.
pub(crate) fn ended(inner: &Inner, req: Id) -> bool {
    let (sent, watched) = {
        let mut texts = lock(&inner.texts);
        let before = texts.theirs.len();
        texts.theirs.retain(|_, (_, r)| *r != req);
        (texts.sent.remove(&req.0), texts.theirs.len() != before)
    };
    if let Some((to, notice)) = sent {
        told(inner, to, notice, false);
    }
    sent.is_some() || watched
}

pub(crate) fn cancelled(inner: &Inner, peer: DeviceId, req: Id) {
    lock(&inner.texts)
        .watchers
        .retain(|(t, r)| !(*r == req && t.peer() == peer));
}

pub(crate) fn lost(inner: &Inner, peer: DeviceId, rights: joyportal_contract::Rights) {
    if rights.has(Right::Screen) {
        let mut texts = lock(&inner.texts);
        texts.watchers.retain(|(t, _)| t.peer() != peer);
        texts.replies.retain(|_, t| t.peer() != peer);
    }
}

pub(crate) fn closed(inner: &Inner, talk: &Arc<Talk>) {
    let mut texts = lock(&inner.texts);
    texts.watchers.retain(|(t, _)| !Arc::ptr_eq(t, talk));
    texts.replies.retain(|_, t| !Arc::ptr_eq(t, talk));
    texts.theirs.retain(|_, (t, _)| !Arc::ptr_eq(t, talk));
}
