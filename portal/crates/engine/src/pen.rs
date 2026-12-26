//! The pen, both ways: drawing here with another device's pen, and sending ours.

use std::{
    collections::HashMap,
    sync::{Arc, Mutex},
};

use joyportal_contract::{
    DeviceId, Message, Right,
    messages::{HaveLetGo, Pen},
    pen::{Point, Source, TILT_KNOWN, TOUCHING, TWIST_KNOWN},
    wire::List,
};
use joyportal_link::{Talk, lock};
use serde_json::{Value, json};

use crate::{core::Inner, watch::position};

/// One other device's pen on this computer. Dropping it must lift the pen. `joyportal_engine::windows_pen` makes one.
pub trait PenOut: Send {
    /// A stream starts, on this screen (numbered as for watching). Again for the same stream is harmless.
    fn begin(&self, stream: u32, screen: u8) -> Result<(), String>;
    /// Points of the stream; `first` is the number of the first. Ones already drawn are left out.
    fn points(&self, stream: u32, first: u64, points: &[Point]) -> Result<(), String>;
    /// The pen went out of reach.
    fn end(&self, stream: u32);
    /// Lift and let go.
    fn release_all(&self);
    /// Something came from that device: a still pen may stay down.
    fn alive(&self);
}

#[derive(Default)]
struct Here {
    out: Option<Box<dyn PenOut>>,
    /// The stream we last said could not be drawn.
    failed: Option<u32>,
}

/// Our pen as one device sees it.
#[derive(Default)]
struct Sending {
    source: Source,
    /// The conversation the open stream began on, the event time its points count from, and the last point's.
    open: Option<(usize, u64, u32)>,
}

#[derive(Default)]
pub(crate) struct Pens {
    /// Pens drawing here. Its own lock: putting points to Windows takes a moment.
    here: Mutex<HashMap<DeviceId, Here>>,
    ours: Mutex<HashMap<DeviceId, Sending>>,
}

impl Pens {
    pub(crate) fn alive(&self, peer: DeviceId) {
        if let Some(out) = lock(&self.here).get(&peer).and_then(|h| h.out.as_ref()) {
            out.alive();
        }
    }

    /// Lift that device's pen.
    pub(crate) fn release(&self, peer: DeviceId) {
        if let Some(out) = lock(&self.here).get(&peer).and_then(|h| h.out.as_ref()) {
            out.release_all();
        }
    }

    /// The device is gone.
    pub(crate) fn closed(&self, peer: DeviceId) {
        lock(&self.here).remove(&peer);
    }
}

/// Points to draw here.
pub(crate) fn came(inner: &Inner, talk: &Arc<Talk>, m: &Pen) {
    let mut here = lock(&inner.pens.here);
    let pen = here.entry(talk.peer()).or_default();
    if pen.out.is_none() {
        pen.out = inner.host.pen();
    }
    let drawn = match &pen.out {
        None => Err("This device cannot draw with another's pen.".to_owned()),
        Some(out) => out
            .begin(m.stream, m.screen)
            .and_then(|()| out.points(m.stream, m.first, m.points.as_slice())),
    };
    if let Err(why) = drawn
        && pen.failed != Some(m.stream)
    {
        pen.failed = Some(m.stream);
        // Said once a stream; they start a new one.
        let stream = Some(m.stream);
        let _ = talk.send(&HaveLetGo { stream }.into());
        inner.error(&why);
    }
}

pub(crate) fn gone(inner: &Inner, peer: DeviceId, stream: u32) {
    if let Some(out) = lock(&inner.pens.here)
        .get(&peer)
        .and_then(|h| h.out.as_ref())
    {
        out.end(stream);
    }
}

/// They could not go on with our stream: the next points start a new one.
pub(crate) fn they_let_go(inner: &Inner, peer: DeviceId, m: &HaveLetGo) {
    if let Some(s) = lock(&inner.pens.ours).get_mut(&peer)
        && s.source.let_go(m)
    {
        s.open = None;
    }
}

/// `[t_us, x, y, pressure, tilt_x, tilt_y, twist, flags]`, `t_us` counted from `from`.
fn point(v: &Value, from: u64, last: u32) -> Option<Point> {
    let n = |i: usize| v.get(i).and_then(Value::as_f64);
    let flags = (n(7)? as i64 & 63) as u8;
    let known = |flag: u8, v: f64| if flags & flag != 0 { v } else { 0.0 };
    let pressure = if flags & TOUCHING != 0 {
        n(3)?.clamp(0.0, 1.0)
    } else {
        0.0
    };
    let tilt = |i: usize| (known(TILT_KNOWN, n(i).unwrap_or(0.0)) * 100.0).clamp(-9000.0, 9000.0);
    let twist = known(TWIST_KNOWN, n(6).unwrap_or(0.0)).rem_euclid(360.0);
    let at = (n(0)? as u64).saturating_sub(from);
    Some(Point {
        at_us: u32::try_from(at).unwrap_or(u32::MAX).max(last),
        x: position(n(1)?),
        y: position(n(2)?),
        pressure: (pressure * 65535.0).round() as u16,
        tilt_x: tilt(4) as i16,
        tilt_y: tilt(5) as i16,
        twist: ((twist * 100.0).round() as u32 % 36000) as u16,
        flags,
    })
}

pub(crate) fn command(inner: &Inner, to: DeviceId, args: &Value) -> Result<Value, String> {
    if args["leave"].as_bool() == Some(true) {
        let gone = lock(&inner.pens.ours)
            .get_mut(&to)
            .and_then(|s| s.open.take().map(|_| s.source.gone()));
        if let Some(gone) = gone {
            crate::remote::send_input(inner, to, vec![gone.into()])?;
        }
        return Ok(json!({}));
    }
    let may = inner
        .state()
        .you_may
        .get(&to)
        .is_some_and(|r| r.has(Right::Pen));
    if !may {
        return Err("That device does not let this one draw on it.".into());
    }
    let pts = args["pts"].as_array().ok_or("\"pts\" is missing.")?;
    let screen = u8::try_from(args["screen"].as_u64().unwrap_or(0)).map_err(|_| "No such screen.")?;
    let Some(first) = pts.first() else {
        return Ok(json!({}));
    };
    let time = first[0].as_f64().ok_or("A pen point is not as described.")? as u64;
    let probe = Message::from(joyportal_contract::messages::PenGone { stream: 0, points: 0 });
    let talk = inner
        .talk_for(to, &probe)
        .ok_or("That device cannot be reached right now.")?;
    let conversation = Arc::as_ptr(&talk) as usize;
    let mut out: Vec<Message> = Vec::new();
    {
        let mut ours = lock(&inner.pens.ours);
        let s = ours.entry(to).or_default();
        let (from, mut last) = match s.open {
            // Time that runs backwards, or an hour in one stream, starts a new one.
            Some((c, from, last))
                if c == conversation && time >= from && time - from < 3_600_000_000 =>
            {
                (from, last)
            }
            _ => {
                s.source.begin();
                (time, 0)
            }
        };
        for chunk in pts.chunks(64) {
            let mut points = Vec::with_capacity(chunk.len());
            for v in chunk {
                let p = point(v, from, last).ok_or("A pen point is not as described.")?;
                last = p.at_us;
                points.push(p);
            }
            let points = List::new(points).map_err(|_| "Too many points.")?;
            out.push(s.source.points(screen, points).into());
        }
        s.open = Some((conversation, from, last));
    }
    crate::remote::send_input(inner, to, out)?;
    Ok(json!({}))
}

#[cfg(windows)]
pub(crate) mod windows {
    use joyportal_pen::PenHost;

    use super::{PenOut, Point};

    struct Ink(PenHost);

    impl PenOut for Ink {
        fn begin(&self, stream: u32, screen: u8) -> Result<(), String> {
            self.0.begin(stream, screen).map_err(|e| e.to_string())
        }
        fn points(&self, stream: u32, first: u64, points: &[Point]) -> Result<(), String> {
            self.0
                .points(stream, first, points)
                .map_err(|e| e.to_string())
        }
        fn end(&self, stream: u32) {
            let _ = self.0.end(stream);
        }
        fn release_all(&self) {
            let _ = self.0.release_all();
        }
        fn alive(&self) {
            self.0.alive();
        }
    }

    /// `None` when this Windows will not make a pen.
    pub(crate) fn pen() -> Option<Box<dyn PenOut>> {
        PenHost::new()
            .ok()
            .map(|p| Box::new(Ink(p)) as Box<dyn PenOut>)
    }
}
