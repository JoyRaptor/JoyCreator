//! The computer's sound, heard on the phone. The sound is made up: no speaker is touched or listened to.

mod common;

use std::sync::{Arc, Mutex};

use common::*;
use joyportal_engine::{VideoFormat, VideoPicture, VideoSink};
use serde_json::{Value, json};

#[derive(Default)]
struct Ear(Mutex<Vec<(u32, u8, usize)>>);

impl VideoSink for Ear {
    fn started(&self, _watch: &str, _format: &VideoFormat<'_>) {}
    fn picture(&self, _watch: &str, _picture: &VideoPicture<'_>) {}
    fn ended(&self, _watch: &str) {}
    fn sound(&self, seq: u32, pcm: &[u8]) {
        self.0.lock().unwrap().push((seq, pcm[0], pcm.len()));
    }
}

fn last(d: &Node, name: &str) -> Option<Value> {
    d.events.lock().unwrap().iter().rfind(|e| e["name"] == name).map(|e| e["data"].clone())
}

#[test]
fn sound_comes_in_order_and_ends_when_told_or_the_link_goes() {
    let (a, b) = (Device::new("Desk"), Device::new("Phone"));
    let (na, nb) = (a.start(), b.start());
    let ear = Arc::new(Ear::default());
    nb.engine.set_video_sink(Some(ear.clone()));
    pair(&na, &nb);
    nb.refused("listen", json!({"to": nb.other()}));
    mine(&na, &nb);
    let ask = json!({"to": nb.other()});
    nb.ok("listen", ask.clone());
    until("sound", || (ear.0.lock().unwrap().len() > 100).then_some(()));
    let heard = ear.0.lock().unwrap().clone();
    assert!(heard.windows(2).all(|w| w[1].0 > w[0].0), "a late piece was played");
    assert!(heard.iter().all(|(seq, first, n)| *n == 960 && *first == *seq as u8));
    assert_eq!(last(&nb, "sound").unwrap()["on"], true);
    nb.ok("listen_stop", json!({}));
    until("the computer to stop", || (last(&na, "listened")?["on"] == false).then_some(()));
    nb.ok("listen", ask.clone());
    until("heard once more", || (last(&na, "listened")?["on"] == true).then_some(()));
    until("the phone to know", || (last(&nb, "sound")?["on"] == true).then_some(()));
    na.ok("listened_stop", json!({}));
    until("the computer to end it", || (last(&na, "listened")?["on"] == false).then_some(()));
    until("the phone to hear so", || (last(&nb, "sound")?["on"] == false).then_some(()));
    nb.ok("listen", ask);
    until("on again", || (last(&na, "listened")?["on"] == true).then_some(()));
    drop(nb);
    until("given up", || (last(&na, "listened")?["on"] == false).then_some(()));
}
