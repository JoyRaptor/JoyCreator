//! Edge hopping: our pointer visiting another computer, or theirs visiting this one.
//!
//! The shell at home catches its own mouse and sends ordinary `input`; this only opens and closes the visit. The
//! visited computer notices when the pointer is pushed out again by the edge it came in by, and says `HopOut`.

use std::sync::Arc;

use joyportal_contract::{
    DeviceId, Id, Message, Right,
    messages::{Edge, Fail, Failed, HopEnd, HopIn, HopOut, PointerTo, ScreensAsk},
};
use joyportal_link::{Talk, lock};
use serde_json::{Value, json};

use crate::core::{Inner, hex, random};

/// How far, in pixels, the pointer must be pushed against the edge before it leaves. A twitch does not send it home.
const PUSH: i64 = 24;
/// As "Position": the whole of a screen.
const WHOLE: f64 = 4_294_967_296.0;

#[derive(Default)]
pub(crate) struct Hops {
    /// Our pointer is over there.
    there: Option<(Arc<Talk>, Id)>,
    /// Theirs is here.
    here: Option<Visit>,
}

struct Visit {
    talk: Arc<Talk>,
    req: Id,
    /// The edge it came in by.
    edge: Edge,
    push: i64,
}

fn name(edge: Edge) -> &'static str {
    match edge {
        Edge::Left => "left",
        Edge::Right => "right",
        Edge::Top => "top",
        Edge::Bottom => "bottom",
    }
}

fn visited_event(inner: &Inner, peer: DeviceId, on: bool) {
    let who = inner.peer(&peer).map(|p| p.name.as_str().to_owned());
    inner.emit(
        "visited",
        json!({"from": hex(&peer.0), "name": who, "on": on}),
    );
}

fn crossing_event(inner: &Inner, to: DeviceId, on: bool, extra: Value) {
    let mut data = json!({"to": hex(&to.0), "on": on});
    if let (Some(data), Some(extra)) = (data.as_object_mut(), extra.as_object()) {
        data.extend(extra.clone());
    }
    inner.emit("crossing", data);
}

/// `hop {to, edge, along}`: our pointer left by `edge` of this computer, `along` it (0 to 1, from left or top).
pub(crate) fn start(inner: &Inner, to: DeviceId, args: &Value) -> Result<Value, String> {
    // It comes in by the facing edge.
    let edge = match args["edge"].as_str() {
        Some("left") => Edge::Right,
        Some("right") => Edge::Left,
        Some("top") => Edge::Bottom,
        Some("bottom") => Edge::Top,
        _ => return Err("Which edge?".into()),
    };
    let along = args["along"].as_f64().unwrap_or(0.5).clamp(0.0, 1.0);
    if !inner
        .state()
        .you_may
        .get(&to)
        .is_some_and(|r| r.has(Right::Control))
    {
        return Err("That device does not let this one control it.".into());
    }
    let Some(list) = crate::watch::known_screens(inner, to) else {
        let req = Id(random());
        let ask = Message::from(ScreensAsk { req });
        crate::watch::ask_screens(inner, to, req, &ask)?;
        return Err("Its screens are not known yet. Try again.".into());
    };
    // The screen that lies furthest on the side we come in by.
    let far = |s: &&Value| {
        let n = |k: &str| s[k].as_i64().unwrap_or(0);
        match edge {
            Edge::Left => -n("x"),
            Edge::Right => n("x") + n("width"),
            Edge::Top => -n("y"),
            Edge::Bottom => n("y") + n("height"),
        }
    };
    let screen = list
        .as_array()
        .and_then(|l| l.iter().max_by_key(far))
        .ok_or("It has no screen.")?;
    let screen = u8::try_from(screen["screen"].as_u64().unwrap_or(0)).map_err(|_| "No screen.")?;
    let (inside, far_side) = (0.002, 0.997);
    let (x, y) = match edge {
        Edge::Left => (inside, along),
        Edge::Right => (far_side, along),
        Edge::Top => (along, inside),
        Edge::Bottom => (along, far_side),
    };
    end(inner);
    let req = Id(random());
    let hop = Message::from(HopIn { req, edge, screen });
    let gone = || "That device cannot be reached right now.".to_owned();
    let talk = inner.talk_for(to, &hop).ok_or_else(gone)?;
    lock(&inner.hops).there = Some((talk.clone(), req));
    let place = PointerTo {
        screen,
        x: crate::watch::position(x),
        y: crate::watch::position(y),
    };
    if talk.send(&hop).is_err() || talk.send(&place.into()).is_err() {
        lock(&inner.hops).there = None;
        return Err(gone());
    }
    crossing_event(inner, to, true, json!({"along": along}));
    Ok(json!({}))
}

/// `hop_end`: bring our pointer home, and send theirs away.
pub(crate) fn end(inner: &Inner) {
    let (there, here) = {
        let mut hops = lock(&inner.hops);
        (hops.there.take(), hops.here.take())
    };
    if let Some((talk, req)) = there {
        let _ = talk.send(&HopEnd { req }.into());
        crossing_event(inner, talk.peer(), false, json!({}));
    }
    if let Some(v) = here {
        let why = Fail::Stopped;
        let _ = v.talk.send(&Failed { req: v.req, why }.into());
        crate::remote::release(inner, &v.talk);
        visited_event(inner, v.talk.peer(), false);
    }
}

pub(crate) fn asked(inner: &Inner, talk: &Arc<Talk>, m: &HopIn) {
    let able = inner.host.screens().is_some() && inner.host.pointer_at().is_some();
    let why = {
        let mut hops = lock(&inner.hops);
        let busy = hops
            .here
            .as_ref()
            .is_some_and(|v| v.talk.peer() != talk.peer())
            || hops.there.is_some();
        match (able, busy) {
            (false, _) => Some(Fail::Unable),
            (_, true) => Some(Fail::Busy),
            _ => {
                hops.here = Some(Visit {
                    talk: talk.clone(),
                    req: m.req,
                    edge: m.edge,
                    push: 0,
                });
                None
            }
        }
    };
    match why {
        Some(why) => {
            let _ = talk.send(&Failed { req: m.req, why }.into());
        }
        None => visited_event(inner, talk.peer(), true),
    }
}

/// The visitor moved by this much. Pushed far enough out by the way it came, it goes home.
pub(crate) fn moved(inner: &Inner, talk: &Arc<Talk>, dx: i32, dy: i32) {
    let mut hops = lock(&inner.hops);
    let Some(v) = hops.here.as_mut().filter(|v| Arc::ptr_eq(&v.talk, talk)) else {
        return;
    };
    let edge = v.edge;
    let out = i64::from(match edge {
        Edge::Left => -dx,
        Edge::Right => dx,
        Edge::Top => -dy,
        Edge::Bottom => dy,
    });
    let Some((x, y)) = inner.host.pointer_at() else {
        return;
    };
    let Some(all) = inner.host.screens().map(|s| s.screens()) else {
        return;
    };
    let wide = |v: i32, len: u32| v.saturating_add(i32::try_from(len).unwrap_or(0));
    let left = all.iter().map(|s| s.x).min().unwrap_or(0);
    let top = all.iter().map(|s| s.y).min().unwrap_or(0);
    let right = all.iter().map(|s| wide(s.x, s.width)).max().unwrap_or(1);
    let bottom = all.iter().map(|s| wide(s.y, s.height)).max().unwrap_or(1);
    let at_edge = match edge {
        Edge::Left => x <= left,
        Edge::Right => x >= right - 1,
        Edge::Top => y <= top,
        Edge::Bottom => y >= bottom - 1,
    };
    // Not while something is held: a drag stays where it is.
    let held = crate::remote::holds(inner, talk);
    v.push = if at_edge && out > 0 && !held {
        v.push + out
    } else {
        0
    };
    if v.push < PUSH {
        return;
    }
    let (at, from, size) = match edge {
        Edge::Left | Edge::Right => (y, top, bottom - top),
        Edge::Top | Edge::Bottom => (x, left, right - left),
    };
    let along = (f64::from(at - from) / f64::from(size.max(1)) * WHOLE).clamp(0.0, WHOLE - 1.0);
    let gone = HopOut {
        req: v.req,
        edge,
        along: along as u32,
    };
    hops.here = None;
    drop(hops);
    let _ = talk.send(&gone.into());
    crate::remote::release(inner, talk);
    visited_event(inner, talk.peer(), false);
}

/// `HopOut`: it left there, so it is home.
pub(crate) fn came_back(inner: &Inner, m: &HopOut) {
    let Some(talk) = take_there(inner, m.req) else {
        return;
    };
    // The facing edge of this computer.
    let edge = match m.edge {
        Edge::Left => Edge::Right,
        Edge::Right => Edge::Left,
        Edge::Top => Edge::Bottom,
        Edge::Bottom => Edge::Top,
    };
    let along = f64::from(m.along) / WHOLE;
    let extra = json!({"edge": name(edge), "along": along});
    crossing_event(inner, talk.peer(), false, extra);
}

fn take_there(inner: &Inner, req: Id) -> Option<Arc<Talk>> {
    let mut hops = lock(&inner.hops);
    hops.there.take_if(|(_, r)| *r == req).map(|(t, _)| t)
}

/// `Failed` or a refusal for our visit. True when it was about that.
pub(crate) fn ended(inner: &Inner, req: Id) -> bool {
    let Some(talk) = take_there(inner, req) else {
        return false;
    };
    let why = json!({"why": "stopped there"});
    crossing_event(inner, talk.peer(), false, why);
    true
}

/// `HopEnd`: they took their pointer home.
pub(crate) fn left(inner: &Inner, talk: &Arc<Talk>, req: Id) {
    let gone = lock(&inner.hops)
        .here
        .take_if(|v| v.req == req && Arc::ptr_eq(&v.talk, talk));
    if gone.is_some() {
        crate::remote::release(inner, talk);
        visited_event(inner, talk.peer(), false);
    }
}

/// A right went, or the conversation did: whatever ran over it is over.
pub(crate) fn closed(inner: &Inner, talk: &Arc<Talk>) {
    let (there, here) = {
        let mut hops = lock(&inner.hops);
        (
            hops.there.take_if(|(t, _)| Arc::ptr_eq(t, talk)),
            hops.here.take_if(|v| Arc::ptr_eq(&v.talk, talk)),
        )
    };
    if there.is_some() {
        let why = json!({"why": "connection lost"});
        crossing_event(inner, talk.peer(), false, why);
    }
    if here.is_some() {
        visited_event(inner, talk.peer(), false);
    }
}
