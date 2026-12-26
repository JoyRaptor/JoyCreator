//! The watched screen's pictures on their way to the page, which decodes them. They go as bytes, never JSON.
//! The line is short on purpose: a page that falls behind loses pictures up to the next one a decoder can
//! start from, and is told to ask for it. It never gets further and further behind.
//!
//! One answer is any number of these, little-endian:
//! `1, width u32, height u32, length u32, parameter sets` | `2, key u8, time u64, length u32, picture` |
//! `3` (ended) | `4` (pictures were lost: ask for a key one).

use joyportal_engine::{VideoFormat, VideoPicture, VideoSink};
use std::collections::HashMap;
use std::sync::{Mutex, MutexGuard};

pub type Answer = Box<dyn FnOnce(Vec<u8>) + Send>;

/// Half a second at 60 a second.
const PICTURES: usize = 30;
const BYTES: usize = 8 << 20;

#[derive(Default)]
struct Stream {
    ready: Vec<u8>,
    pictures: usize,
    /// Only a key picture will do.
    lost: bool,
    waiting: Option<Answer>,
}

#[derive(Default)]
pub struct Feed {
    streams: Mutex<HashMap<String, Stream>>,
}

impl Feed {
    fn streams(&self) -> MutexGuard<'_, HashMap<String, Stream>> {
        self.streams.lock().unwrap_or_else(|e| e.into_inner())
    }

    /// The page asks for what there is. With nothing yet, the answer waits for the next picture.
    pub fn take(&self, watch: &str, answer: Answer) {
        let (now, old) = {
            let mut streams = self.streams();
            let s = streams.entry(watch.to_owned()).or_default();
            if s.ready.is_empty() {
                (None, s.waiting.replace(answer))
            } else {
                s.pictures = 0;
                (Some((answer, std::mem::take(&mut s.ready))), None)
            }
        };
        if let Some(old) = old {
            old(Vec::new());
        }
        if let Some((answer, bytes)) = now {
            answer(bytes);
        }
    }

    fn put(&self, watch: &str, add: impl FnOnce(&mut Stream)) {
        let now = {
            let mut streams = self.streams();
            let s = streams.entry(watch.to_owned()).or_default();
            add(s);
            match s.waiting.take() {
                Some(answer) if !s.ready.is_empty() => {
                    s.pictures = 0;
                    Some((answer, std::mem::take(&mut s.ready)))
                }
                waiting => {
                    s.waiting = waiting;
                    None
                }
            }
        };
        if let Some((answer, bytes)) = now {
            answer(bytes);
        }
    }
}

impl VideoSink for Feed {
    fn started(&self, watch: &str, format: &VideoFormat<'_>) {
        self.put(watch, |s| {
            s.ready.push(1);
            s.ready.extend(format.width.to_le_bytes());
            s.ready.extend(format.height.to_le_bytes());
            s.ready.extend((format.config.len() as u32).to_le_bytes());
            s.ready.extend_from_slice(format.config);
        });
    }

    fn picture(&self, watch: &str, picture: &VideoPicture<'_>) {
        self.put(watch, |s| {
            if s.pictures >= PICTURES || s.ready.len() + picture.data.len() > BYTES {
                s.ready.clear();
                s.pictures = 0;
                if !picture.key {
                    s.lost = true;
                    s.ready.push(4);
                }
            }
            if s.lost && !picture.key {
                return;
            }
            s.lost = false;
            s.pictures += 1;
            s.ready.push(2);
            s.ready.push(u8::from(picture.key));
            s.ready.extend(picture.time_us.to_le_bytes());
            s.ready.extend((picture.data.len() as u32).to_le_bytes());
            s.ready.extend_from_slice(picture.data);
        });
    }

    fn ended(&self, watch: &str) {
        let waiting = self.streams().remove(watch).and_then(|s| s.waiting);
        if let Some(answer) = waiting {
            answer(vec![3]);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::mpsc::{channel, Receiver};

    fn ask(feed: &Feed) -> Receiver<Vec<u8>> {
        let (send, got) = channel();
        feed.take("w", Box::new(move |b| send.send(b).unwrap()));
        got
    }

    fn picture(feed: &Feed, key: bool) {
        let p = VideoPicture {
            seq: 0,
            time_us: 7,
            key,
            data: &[9; 4],
        };
        feed.picture("w", &p);
    }

    #[test]
    fn a_waiting_page_is_answered_and_a_slow_one_is_not_left_behind() {
        let feed = Feed::default();
        let got = ask(&feed);
        assert!(got.try_recv().is_err());
        picture(&feed, true);
        assert_eq!(got.try_recv().unwrap().len(), 18);

        for _ in 0..100 {
            picture(&feed, false);
        }
        assert_eq!(
            ask(&feed).try_recv().unwrap(),
            [4],
            "lost: nothing more until a key picture"
        );
        picture(&feed, false);
        let got = ask(&feed);
        assert!(got.try_recv().is_err());
        picture(&feed, true);
        assert_eq!(got.try_recv().unwrap()[..2], [2, 1]);

        let got = ask(&feed);
        feed.ended("w");
        assert_eq!(got.try_recv().unwrap(), [3]);
    }
}
