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
