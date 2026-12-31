//! The pen, both ways: drawing here with another device's pen, and sending ours.

use std::{
    collections::HashMap,
    sync::{Arc, Mutex},
};

use joyportal_contract::{
    DeviceId, Message, Right,
    messages::{Button, HaveLetGo, Key, Pen, PointerButton, PointerTo},
    pen::{Point, Source, TILT_KNOWN, TOUCHING, TWIST_KNOWN},
    wire::List,
};
use joyportal_link::{Talk, lock};
use serde_json::{Value, json};

use crate::{
    core::Inner,
    pens::{Hand, Known, News},
    watch::position,
};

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
    /// It touches.
    touching: bool,
}

/// Our pen as one device sees it.
#[derive(Clone, Default)]
struct Sending {
    source: Source,
    /// The conversation all of this is about.
    talk: usize,
    /// The event time the open stream's points count from, and the last point's.
    open: Option<(u64, u32)>,
    hand: Hand,
}

impl Sending {
    fn end_stream(&mut self, out: &mut Vec<Message>) {
        if self.open.take().is_some() {
            out.push(self.source.gone().into());
        }
    }

    /// Hold exactly these keys for the pen's buttons.
    fn hold(&mut self, keys: Vec<u16>, out: &mut Vec<Message>) {
        let was = std::mem::replace(&mut self.hand.keys, keys);
        let now = &self.hand.keys;
        let key = |usage: &u16, down| Message::from(Key { usage: *usage, down });
        out.extend(was.iter().rev().filter(|k| !now.contains(k)).map(|k| key(k, false)));
        out.extend(now.iter().filter(|k| !was.contains(k)).map(|k| key(k, true)));
    }

    /// The pen left: everything goes up.
    fn leave(&mut self, out: &mut Vec<Message>) {
        self.end_stream(out);
        self.hold(Vec::new(), out);
        if self.hand.middle {
            out.push(PointerButton { button: Button::Middle, down: false }.into());
        }
        self.hand.leave();
    }
}

#[derive(Default)]
pub(crate) struct Pens {
    /// Pens drawing here. Its own lock: putting points to Windows takes a moment.
    here: Mutex<HashMap<DeviceId, Here>>,
    ours: Mutex<HashMap<DeviceId, Sending>>,
    /// Read from the disk when first needed.
    known: Mutex<Option<Known>>,
}

impl Pens {
    pub(crate) fn alive(&self, peer: DeviceId) {
        if let Some(out) = lock(&self.here).get(&peer).and_then(|h| h.out.as_ref()) {
            out.alive();
        }
    }

    /// Lift that device's pen.
    pub(crate) fn release(&self, peer: DeviceId) {
        if let Some(h) = lock(&self.here).get_mut(&peer) {
            h.touching = false;
            if let Some(out) = &h.out {
                out.release_all();
            }
        }
    }

    /// The device is gone.
    pub(crate) fn closed(&self, peer: DeviceId) {
        lock(&self.here).remove(&peer);
    }
}

/// Whether that device's pen is on the glass here.
pub(crate) fn touches(inner: &Inner, peer: DeviceId) -> bool {
    lock(&inner.pens.here).get(&peer).is_some_and(|h| h.touching)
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
    pen.touching = drawn.is_ok() && m.points.as_slice().last().is_some_and(|p| p.is(TOUCHING));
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
    if let Some(h) = lock(&inner.pens.here).get_mut(&peer) {
        h.touching = false;
        if let Some(out) = &h.out {
            out.end(stream);
        }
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

/// `[t_us, x, y, pressure, tilt_x, tilt_y, twist, flags]`, `t_us` counted from `from`. `flags` and how hard it presses
/// are what the pen's own record makes of them.
fn point(v: &Value, from: u64, last: u32, flags: u8, press: impl Fn(f64) -> f64) -> Option<Point> {
    let n = |i: usize| v.get(i).and_then(Value::as_f64);
    let known = |flag: u8, v: f64| if flags & flag != 0 { v } else { 0.0 };
    let pressure = if flags & TOUCHING != 0 { press(n(3)?) } else { 0.0 };
    let tilt = |i: usize| (known(TILT_KNOWN, n(i).unwrap_or(0.0)) * 100.0).round().clamp(-9000.0, 9000.0);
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

/// Do something with the pens seen on this device.
pub(crate) fn known<R>(inner: &Inner, f: impl FnOnce(&mut Known) -> R) -> R {
    f(lock(&inner.pens.known).get_or_insert_with(|| Known::load(&inner.data_dir)))
}

fn tell(inner: &Inner, news: News) {
    for (name, data) in news {
        inner.emit(name, data);
    }
}

/// `pen_feel {pen, flags}`: a pen on a page here, sent nowhere. For "press the button you mean".
pub(crate) fn feel(inner: &Inner, args: &Value) -> Result<Value, String> {
    let raw = [args["flags"].as_u64().ok_or("\"flags\" is missing.")? as u32 & 0xFF];
    let mut news = News::new();
    known(inner, |k| {
        let pen = k.meet(&args["pen"], &raw, &mut news);
        k.learned(&pen, &raw, &mut news)
    });
    tell(inner, news);
    Ok(json!({}))
}

pub(crate) fn command(inner: &Inner, to: DeviceId, args: &Value) -> Result<Value, String> {
    if args["leave"].as_bool() == Some(true) {
        let mut out = Vec::new();
        if let Some(s) = lock(&inner.pens.ours).get_mut(&to) {
            s.leave(&mut out);
        }
        if !out.is_empty() {
            crate::remote::send_input(inner, to, out)?;
        }
        return Ok(json!({}));
    }
    let rights = inner.state().you_may.get(&to).copied();
    if !rights.is_some_and(|r| r.has(Right::Pen)) {
        return Err("That device does not let this one draw on it.".into());
    }
    // Keys and the middle button are more than a pen.
    let hands = rights.is_some_and(|r| r.has(Right::Control));
    let pts = args["pts"].as_array().ok_or("\"pts\" is missing.")?;
    let screen = u8::try_from(args["screen"].as_u64().unwrap_or(0)).map_err(|_| "No such screen.")?;
    let Some(first) = pts.first() else {
        return Ok(json!({}));
    };
    let bad = || "A pen point is not as described.".to_owned();
    let time = first[0].as_f64().ok_or_else(bad)? as u64;
    let raws: Vec<u32> =
        pts.iter().map(|v| v[7].as_f64().map(|f| f as u32 & 0xFF)).collect::<Option<_>>().ok_or_else(bad)?;
    let mut news = News::new();
    let (pen, learning) = known(inner, |k| {
        let pen = k.meet(&args["pen"], &raws, &mut news);
        let learning = k.learned(&pen, &raws, &mut news);
        (pen, learning)
    });
    tell(inner, news);
    if learning {
        return Ok(json!({}));
    }
    let probe = Message::from(joyportal_contract::messages::PenGone { stream: 0, points: 0 });
    let talk = inner
        .talk_for(to, &probe)
        .ok_or("That device cannot be reached right now.")?;
    let conversation = Arc::as_ptr(&talk) as usize;
    let mut out: Vec<Message> = Vec::new();
    {
        let mut ours = lock(&inner.pens.ours);
        let slot = ours.entry(to).or_default();
        // On a copy: when the link has no room nothing was done, and the shell offers the same points again.
        let mut s = slot.clone();
        if s.talk != conversation {
            // The other side let go of all of it when the old conversation ended.
            s = Sending { source: s.source, talk: conversation, ..Sending::default() };
        }
        // Time that runs backwards, or an hour in one stream, starts a new one.
        if s.open.is_some_and(|(from, _)| time < from || time - from >= 3_600_000_000) {
            s.open = None;
        }
        let mut points: Vec<Point> = Vec::new();
        for (v, raw) in pts.iter().zip(&raws) {
            let means = s.hand.feel(&pen, *raw);
            let middle = hands && means.middle;
            let keys = if hands { means.keys } else { Vec::new() };
            if middle != s.hand.middle || keys != s.hand.keys {
                draw(&mut s, screen, &mut points, &mut out);
                s.hold(keys, &mut out);
            }
            let place = PointerTo {
                screen,
                x: position(v[1].as_f64().ok_or_else(bad)?),
                y: position(v[2].as_f64().ok_or_else(bad)?),
            };
            if middle || s.hand.middle {
                // For as long as it is held this is a mouse with its middle button down.
                s.end_stream(&mut out);
                out.push(place.into());
                if middle != s.hand.middle {
                    out.push(PointerButton { button: Button::Middle, down: middle }.into());
                    s.hand.quiet = !middle && raw & u32::from(TOUCHING) != 0;
                }
                s.hand.middle = middle;
                continue;
            }
            if s.hand.quiet {
                continue;
            }
            let (from, last) = *s.open.get_or_insert_with(|| {
                s.source.begin();
                (v[0].as_f64().unwrap_or(0.0) as u64, 0)
            });
            let flags = *raw as u8 & (TOUCHING | TILT_KNOWN | TWIST_KNOWN) | means.flags;
            let p = point(v, from, last, flags, |p| pen.press(p)).ok_or_else(bad)?;
            s.open = Some((from, p.at_us));
            points.push(p);
            if points.len() == 64 {
                draw(&mut s, screen, &mut points, &mut out);
            }
        }
        draw(&mut s, screen, &mut points, &mut out);
        if !crate::remote::has_room(inner, to, out.len()) {
            return Err("That device is not keeping up.".into());
        }
        *slot = s;
    }
    crate::remote::send_input(inner, to, out)?;
    Ok(json!({}))
}

/// Put the points gathered so far into one message.
fn draw(s: &mut Sending, screen: u8, points: &mut Vec<Point>, out: &mut Vec<Message>) {
    if let Ok(list) = List::new(std::mem::take(points))
        && !list.as_slice().is_empty()
    {
        out.push(s.source.points(screen, list).into());
    }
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
