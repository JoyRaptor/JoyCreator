//! What a press at a place of another computer's screen would take hold of, so that a finger finds a window's thin edge.
//! Only looks. A finger on the move asks often: of what one device asks, only the newest is looked at.

use std::{collections::HashMap, sync::Arc};

use joyportal_contract::{
    DeviceId, Id, Message, Right,
    messages::{Fail, Failed, Feel, Felt, Hold},
};
use joyportal_link::{Talk, lock};
use joyportal_screen::source::{fraction, pixel};
use serde_json::{Value, json};

use crate::{
    Grab,
    core::{Inner, hex, random},
    watch::{part_of_one, position},
};

const MANY: usize = 64;

#[derive(Default)]
pub(crate) struct Feels {
    /// The newest question of each device that is not looked at yet.
    next: HashMap<DeviceId, (Arc<Talk>, Feel)>,
    looking: bool,
    /// Ours: whom we asked, and the page's number for it.
    ours: HashMap<[u8; 16], (DeviceId, u64)>,
}

pub(crate) fn asked(inner: &Arc<Inner>, talk: &Arc<Talk>, m: Feel) {
    let refuse = |t: &Talk, req, why| {
        let _ = t.send(&Failed { req, why }.into());
    };
    let req = m.req;
    let (before, start) = {
        let mut feels = lock(&inner.feels);
        let before = feels.next.insert(talk.peer(), (talk.clone(), m));
        (before, !std::mem::replace(&mut feels.looking, true))
    };
    if let Some((t, old)) = before {
        refuse(&t, old.req, Fail::Busy);
    }
    let me = inner.clone();
    if start && !inner.spawn("portal-feel", move || look(&me)) {
        let mut feels = lock(&inner.feels);
        feels.looking = false;
        feels.next.clear();
        drop(feels);
        refuse(talk, req, Fail::Busy);
    }
}

fn look(inner: &Inner) {
    loop {
        let (talk, m) = {
            let mut feels = lock(&inner.feels);
            let Some(peer) = feels.next.keys().next().copied() else {
                feels.looking = false;
                return;
            };
            match feels.next.remove(&peer) {
                Some(next) => next,
                None => continue,
            }
        };
        let answer: Message = match feel(inner, &m) {
            Some(felt) => felt.into(),
            None => Failed { req: m.req, why: Fail::Unable }.into(),
        };
        let _ = talk.send(&answer);
    }
}

fn feel(inner: &Inner, m: &Feel) -> Option<Felt> {
    let s = inner.host.screens()?.screens().into_iter().find(|s| s.screen == m.screen)?;
    let at = (s.x + pixel(m.x, s.width) as i32, s.y + pixel(m.y, s.height) as i32);
    let reach = (pixel(m.rx, s.width) as i32, pixel(m.ry, s.height) as i32);
    let Grab { what, at: hold, full } = inner.host.feel(at, reach)?;
    let (x, y) = (hold.0 - s.x, hold.1 - s.y);
    let there = (0..s.width as i32).contains(&x) && (0..s.height as i32).contains(&y);
    let none = what == Hold::None || !there;
    Some(Felt {
        req: m.req,
        what: if none { Hold::None } else { what },
        x: if none || hold == at { m.x } else { fraction(x, s.width) },
        y: if none || hold == at { m.y } else { fraction(y, s.height) },
        full,
    })
}

/// The command `screen_feel`.
pub(crate) fn command(inner: &Inner, to: DeviceId, args: &Value) -> Result<Value, String> {
    if !inner.state().you_may.get(&to).is_some_and(|r| r.has(Right::Control)) {
        return Err("That device does not let this one control it.".into());
    }
    let at = |key: &str| args[key].as_f64().map(position).ok_or_else(|| format!("\"{key}\" is missing."));
    let req = Id(random());
    let ask = Message::from(Feel {
        req,
        screen: u8::try_from(args["screen"].as_u64().unwrap_or(0)).map_err(|_| "No such screen.")?,
        x: at("x")?,
        y: at("y")?,
        rx: at("rx")?,
        ry: at("ry")?,
    });
    let talk = inner.talk_for(to, &ask).ok_or("That device cannot be reached right now.")?;
    if !talk.knows(ask.kind()) {
        return Err("Joy Portal on that device needs an update for this.".into());
    }
    {
        let mut feels = lock(&inner.feels);
        if feels.ours.len() >= MANY {
            feels.ours.clear();
        }
        feels.ours.insert(req.0, (to, args["n"].as_u64().unwrap_or(0)));
    }
    if talk.send(&ask).is_err() {
        lock(&inner.feels).ours.remove(&req.0);
        return Err("That device cannot be reached right now.".into());
    }
    Ok(json!({}))
}

pub(crate) fn answered(inner: &Inner, m: &Felt) {
    let Some((to, n)) = lock(&inner.feels).ours.remove(&m.req.0) else {
        return;
    };
    let what = match m.what {
        Hold::None => "none",
        Hold::Move => "move",
        Hold::Left => "left",
        Hold::Right => "right",
        Hold::Top => "up",
        Hold::Bottom => "down",
        Hold::TopLeft => "upleft",
        Hold::TopRight => "upright",
        Hold::BottomLeft => "downleft",
        Hold::BottomRight => "downright",
    };
    inner.emit(
        "feel",
        json!({"to": hex(&to.0), "n": n, "what": what, "x": part_of_one(m.x), "y": part_of_one(m.y), "full": m.full}),
    );
}

/// `Failed` for a question of ours: overtaken, or that device cannot say. Nothing to tell.
pub(crate) fn ended(inner: &Inner, req: Id) -> bool {
    lock(&inner.feels).ours.remove(&req.0).is_some()
}
