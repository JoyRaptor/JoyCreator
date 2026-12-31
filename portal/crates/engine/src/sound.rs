//! The far computer's sound, for own devices (contract 1.14): plain 48 kHz samples in datagrams, on a direct link
//! only. A lost or late piece is left out; nothing waits for another.

use std::{
    sync::{
        Arc,
        atomic::{AtomicBool, Ordering},
    },
    thread::JoinHandle,
    time::Duration,
};

use joyportal_contract::{
    DeviceId, Id,
    engine::Route,
    messages::{SoundAsk, SoundPiece, SoundState, SoundStop},
    wire::Bytes,
};
use joyportal_link::Talk;
use serde_json::{Value, json};

use crate::core::{Inner, hex, random};

/// 5 ms of two channels.
pub const PIECE: usize = 960;
/// Sound older than this many pieces is dropped, not sent late.
const BACKLOG: usize = 8;

const ON: u8 = 0;
const ASKED: u8 = 1;
const NOT_ALLOWED: u8 = 2;
const NO_SOUND: u8 = 3;
const NOT_DIRECT: u8 = 4;
const BUSY: u8 = 5;

/// What plays on this device, as it plays.
pub trait Sound {
    /// Add 48 kHz, two channels, 16 bit little endian, that has played since the last call.
    fn read(&mut self, out: &mut Vec<u8>) -> Result<(), String>;
}

struct Quieted<'a>(Box<dyn crate::Speaker>, &'a Inner);

impl<'a> Quieted<'a> {
    fn new(inner: &'a Inner) -> Option<Self> {
        let speaker = inner.host.speaker()?;
        crate::quiet::mute(&*speaker, &inner.data_dir);
        Some(Quieted(speaker, inner))
    }
}

impl Drop for Quieted<'_> {
    fn drop(&mut self) {
        crate::quiet::give_back(&*self.0, &self.1.data_dir);
    }
}

#[derive(Default)]
pub(crate) struct Sounds {
    /// Ours, going out: to whom, and how to end it.
    serving: Option<(Arc<Talk>, Id, Arc<AtomicBool>, JoinHandle<()>)>,
    /// Theirs, coming in: from whom, and the last piece's number.
    hearing: Option<(Arc<Talk>, Id, Option<u32>)>,
}

fn why(n: u8) -> &'static str {
    match n {
        ON => "on",
        ASKED => "asked",
        NOT_ALLOWED => "not_allowed",
        NO_SOUND => "no_sound",
        NOT_DIRECT => "not_direct",
        BUSY => "busy",
        _ => "link",
    }
}

fn own(inner: &Inner, talk: &Talk) -> bool {
    inner.peer(&talk.peer()).is_some_and(|p| p.rights.is_mine())
}

fn tell(talk: &Talk, req: Id, why: u8) {
    let _ = talk.send(&SoundState { req, why }.into());
}

pub(crate) fn asked(inner: &Arc<Inner>, talk: &Arc<Talk>, m: &SoundAsk) {
    if !own(inner, talk) {
        return tell(talk, m.req, NOT_ALLOWED);
    }
    let mut state = inner.state();
    let sounds = &mut state.remote.sounds;
    if sounds.serving.as_ref().is_some_and(|s| !s.3.is_finished()) {
        drop(state);
        return tell(talk, m.req, BUSY);
    }
    let end = Arc::new(AtomicBool::new(false));
    let (inner2, talk2, end2, req, quiet) = (inner.clone(), talk.clone(), end.clone(), m.req, m.quiet);
    let work = std::thread::spawn(move || serve(&inner2, &talk2, req, quiet, &end2));
    sounds.serving = Some((talk.clone(), m.req, end, work));
}

fn serve(inner: &Inner, talk: &Arc<Talk>, req: Id, quiet: bool, end: &AtomicBool) {
    if talk.link_route() != Route::Direct {
        return tell(talk, req, NOT_DIRECT);
    }
    let Ok(mut sound) = inner.host.sound() else {
        return tell(talk, req, NO_SOUND);
    };
    // Held until this returns, however it returns.
    let _quiet = quiet.then(|| Quieted::new(inner)).flatten();
    tell(talk, req, ON);
    let name = inner.peer(&talk.peer()).map(|p| p.name.as_str().to_owned());
    let from = json!({"on": true, "id": hex(&talk.peer().0), "name": name, "own": own(inner, talk)});
    inner.emit("listened", from);
    let (mut buf, mut seq) = (Vec::new(), 0u32);
    let reason = loop {
        if end.load(Ordering::SeqCst) || inner.stopping() || !talk.is_ready() {
            break ASKED;
        }
        if !own(inner, talk) {
            break NOT_ALLOWED;
        }
        if talk.link_route() != Route::Direct {
            break NOT_DIRECT;
        }
        if sound.read(&mut buf).is_err() {
            break NO_SOUND;
        }
        if buf.len() > BACKLOG * PIECE {
            buf.drain(..(buf.len() - BACKLOG * PIECE) / 4 * 4);
        }
        let mut sent = 0;
        while let Some(piece) = buf.get(sent..sent + PIECE) {
            if let Ok(pcm) = Bytes::new(piece.to_vec()) {
                talk.send_loose(&SoundPiece { req, seq, pcm }.into());
            }
            seq = seq.wrapping_add(1);
            sent += PIECE;
        }
        buf.drain(..sent);
        std::thread::sleep(Duration::from_millis(3));
    };
    drop(sound);
    drop(_quiet);
    tell(talk, req, reason);
    inner.emit("listened", json!({"on": false, "id": hex(&talk.peer().0)}));
}

pub(crate) fn stopped(inner: &Inner, talk: &Arc<Talk>, m: &SoundStop) {
    if let Some((t, req, end, _)) = &inner.state().remote.sounds.serving
        && Arc::ptr_eq(t, talk)
        && *req == m.req
    {
        end.store(true, Ordering::SeqCst);
    }
}

/// The device listened to ends it itself.
pub(crate) fn refuse(inner: &Inner) -> Result<Value, String> {
    if let Some((_, _, end, _)) = &inner.state().remote.sounds.serving {
        end.store(true, Ordering::SeqCst);
    }
    Ok(json!({}))
}

/// Listen to an own device, or stop.
pub(crate) fn listen(inner: &Inner, to: DeviceId, on: bool, quiet: bool) -> Result<Value, String> {
    stop(inner)?;
    if !on {
        return Ok(json!({}));
    }
    let req = Id(random());
    let m = SoundAsk { req, quiet }.into();
    let cannot = || "That device cannot send its sound.".to_owned();
    let talk = inner.talk_for(to, &m).filter(|t| own(inner, t) && t.tracks()).ok_or_else(cannot)?;
    inner.state().remote.sounds.hearing = Some((talk.clone(), req, None));
    talk.send(&m).map_err(|_| cannot())?;
    Ok(json!({"pending": true}))
}

pub(crate) fn stop(inner: &Inner) -> Result<Value, String> {
    let was = inner.state().remote.sounds.hearing.take();
    if let Some((talk, req, _)) = was {
        let _ = talk.send(&SoundStop { req }.into());
        inner.emit("sound", json!({"to": hex(&talk.peer().0), "on": false, "why": why(ASKED)}));
    }
    Ok(json!({}))
}

pub(crate) fn state(inner: &Inner, talk: &Arc<Talk>, m: &SoundState) {
    {
        let mut state = inner.state();
        let hearing = &mut state.remote.sounds.hearing;
        if !hearing.as_ref().is_some_and(|(t, r, _)| Arc::ptr_eq(t, talk) && *r == m.req) {
            return;
        }
        if m.why != ON {
            *hearing = None;
        }
    }
    inner.emit("sound", json!({"to": hex(&talk.peer().0), "on": m.why == ON, "why": why(m.why)}));
}

pub(crate) fn piece(inner: &Inner, talk: &Arc<Talk>, m: &SoundPiece) {
    {
        let mut state = inner.state();
        let Some((t, req, last)) = &mut state.remote.sounds.hearing else {
            return;
        };
        // One that comes after a later one is too late to play.
        let late = last.is_some_and(|l| m.seq.wrapping_sub(l).wrapping_sub(1) > u32::MAX / 2);
        if !Arc::ptr_eq(t, talk) || *req != m.req || late {
            return;
        }
        *last = Some(m.seq);
    }
    let sink = joyportal_link::lock(&inner.sink).clone();
    if let Some(sink) = sink {
        sink.sound(m.seq, m.pcm.as_slice());
    }
}

pub(crate) fn closed(inner: &Inner, talk: &Arc<Talk>) {
    if let Some((t, _, end, _)) = &inner.state().remote.sounds.serving
        && Arc::ptr_eq(t, talk)
    {
        end.store(true, Ordering::SeqCst);
    }
    let gone = {
        let mut state = inner.state();
        let hearing = &mut state.remote.sounds.hearing;
        hearing.as_ref().is_some_and(|h| Arc::ptr_eq(&h.0, talk)) && hearing.take().is_some()
    };
    if gone {
        inner.emit("sound", json!({"to": hex(&talk.peer().0), "on": false, "why": why(u8::MAX)}));
    }
}

/// At the end of the app: wait until the speakers are given back.
pub(crate) fn shut_down(inner: &Inner) {
    let serving = inner.state().remote.sounds.serving.take();
    if let Some((_, _, end, work)) = serving {
        end.store(true, Ordering::SeqCst);
        let _ = work.join();
    }
}
