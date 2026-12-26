//! What is playing, through the system's media transport controls (the same
//! thing the volume flyout shows).

use crate::Result;
use windows::Media::Control::{
    GlobalSystemMediaTransportControlsSession as Session,
    GlobalSystemMediaTransportControlsSessionManager as Manager,
    GlobalSystemMediaTransportControlsSessionPlaybackStatus as Status,
};
use windows::Storage::Streams::DataReader;

/// The current track.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct NowPlaying {
    pub title: String,
    pub artist: String,
    pub playing: bool,
}

/// Largest thumbnail accepted.
const MAX_THUMB: u64 = 8 * 1024 * 1024;

fn session() -> Result<Option<Session>> {
    crate::com_init();
    let manager = Manager::RequestAsync()?.join()?;
    // "No session" comes back as an error holding a success code.
    Ok(manager.GetCurrentSession().ok())
}

/// Calls `changed` whenever the current player changes, or its track, state or place: the system's own notices, so
/// nothing is asked by the clock. Lasts as long as the program.
pub fn watch(changed: impl Fn() + Send + Sync + 'static) -> Result<()> {
    use windows::Foundation::TypedEventHandler;
    use std::sync::{mpsc, Arc};
    let (ready, told) = mpsc::channel();
    std::thread::Builder::new().name("portal-players".into()).spawn(move || {
        crate::com_init();
        let changed = Arc::new(changed);
        let (switched, switches) = mpsc::channel::<()>();
        let manager = match Manager::RequestAsync().and_then(|a| a.join()) {
            Ok(m) => m,
            Err(e) => return drop(ready.send(Err(e))),
        };
        let tx = switched.clone();
        let hooked = manager.CurrentSessionChanged(&TypedEventHandler::new(move |_, _| {
            let _ = tx.send(());
            Ok(())
        }));
        if let Err(e) = hooked {
            return drop(ready.send(Err(e)));
        }
        let _ = ready.send(Ok(()));
        let mut held: Option<(Session, [i64; 3])> = None;
        loop {
            if let Some((s, [a, b, c])) = held.take() {
                let _ = s.RemovePlaybackInfoChanged(a);
                let _ = s.RemoveMediaPropertiesChanged(b);
                let _ = s.RemoveTimelinePropertiesChanged(c);
            }
            if let Ok(s) = manager.GetCurrentSession() {
                let (one, two, three) = (changed.clone(), changed.clone(), changed.clone());
                let a = s.PlaybackInfoChanged(&TypedEventHandler::new(move |_, _| {
                    one();
                    Ok(())
                }));
                let b = s.MediaPropertiesChanged(&TypedEventHandler::new(move |_, _| {
                    two();
                    Ok(())
                }));
                let c = s.TimelinePropertiesChanged(&TypedEventHandler::new(move |_, _| {
                    three();
                    Ok(())
                }));
                held = Some((s, [a.unwrap_or(0), b.unwrap_or(0), c.unwrap_or(0)]));
            }
            changed();
            if switches.recv().is_err() {
                return;
            }
        }
    })?;
    told.recv().map_err(|_| windows::core::Error::from(windows::Win32::Foundation::E_FAIL))??;
    Ok(())
}

/// The current track, or `None` when nothing offers media controls.
pub fn now_playing() -> Result<Option<NowPlaying>> {
    let Some(s) = session()? else { return Ok(None) };
    let props = s.TryGetMediaPropertiesAsync()?.join()?;
    Ok(Some(NowPlaying {
        title: props.Title()?.to_string_lossy(),
        artist: props.Artist()?.to_string_lossy(),
        playing: s.GetPlaybackInfo()?.PlaybackStatus()? == Status::Playing,
    }))
}

/// How far into the track, and how long it is, in milliseconds, as the player last said. `None` when nothing plays
/// or the player does not say.
pub fn position() -> Result<Option<(u32, u32)>> {
    let Some(s) = session()? else { return Ok(None) };
    let t = s.GetTimelineProperties()?;
    // Windows counts in 100 nanoseconds.
    let ms = |v: i64| u32::try_from(v / 10_000).unwrap_or(0);
    let (at, length) = (ms(t.Position()?.duration), ms(t.EndTime()?.duration));
    Ok((length > 0).then_some((at, length)))
}

/// The cover picture as the player supplied it (usually JPEG or PNG).
pub fn thumbnail() -> Result<Option<Vec<u8>>> {
    let Some(s) = session()? else { return Ok(None) };
    let props = s.TryGetMediaPropertiesAsync()?.join()?;
    let Ok(reference) = props.Thumbnail() else {
        return Ok(None);
    };
    let stream = reference.OpenReadAsync()?.join()?;
    let size = stream.Size()?;
    if size == 0 || size > MAX_THUMB {
        return Ok(None);
    }
    let reader = DataReader::CreateDataReader(&stream)?;
    let got = reader.LoadAsync(size as u32)?.join()?;
    let mut bytes = vec![0; got as usize];
    reader.ReadBytes(&mut bytes)?;
    Ok(Some(bytes))
}

/// Toggles play and pause. `false` when there is no player or it refused.
pub fn play_pause() -> Result<bool> {
    let Some(s) = session()? else {
        return Ok(false);
    };
    Ok(s.TryTogglePlayPauseAsync()?.join()?)
}

/// Skips to the next track.
pub fn next() -> Result<bool> {
    let Some(s) = session()? else {
        return Ok(false);
    };
    Ok(s.TrySkipNextAsync()?.join()?)
}

/// Goes back a track.
pub fn previous() -> Result<bool> {
    let Some(s) = session()? else {
        return Ok(false);
    };
    Ok(s.TrySkipPreviousAsync()?.join()?)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn real_read() {
        now_playing().unwrap();
        position().unwrap();
        thumbnail().unwrap();
    }

    #[test]
    #[ignore = "controls the real media player"]
    fn real_controls() {
        play_pause().unwrap();
        play_pause().unwrap();
        next().unwrap();
        previous().unwrap();
    }
}
