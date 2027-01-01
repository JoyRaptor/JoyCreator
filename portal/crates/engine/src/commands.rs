//! The bridge commands of `portal/SPEC.md`, and the few the shells need besides.

use std::{
    panic::{AssertUnwindSafe, catch_unwind},
    path::PathBuf,
    sync::Arc,
};

use joyportal_contract::{
    DeviceId, Id, Kind, Message, Right, Rights,
    messages::{
        Bar, BarAct, Button, Bye, Going, IfLost, Key, LetGo, Media, MediaKey, PointerButton, PointerMove, PointerTo, Scroll,
        Type, Volume,
    },
    wire::Private,
};
use joyportal_link::lock;
use serde_json::{Value, json};

use crate::{
    core::{Inner, hex, unhex},
    host::MediaAction,
    keys::key_usage,
};

/// The most events one `input` command may carry.
const EVENTS_MAX: usize = 512;
/// The most bytes of text in one `Type` message.
const TEXT_PIECE: usize = 4000;

pub(crate) fn command(inner: &Arc<Inner>, json: &str) -> String {
    // `pad_save` says more than a reason when it refuses: it hands back the newer pad.
    if let Ok(request) = serde_json::from_str::<Value>(json)
        && request["cmd"] == "pad_save"
    {
        inner.stir_if_resting();
        return match crate::pads::save(inner, &request["args"]["pad"]) {
            Ok(data) => json!({"ok": true, "data": data}),
            Err((error, newer)) => json!({"ok": false, "error": error, "pad": newer}),
        }
        .to_string();
    }
    let answer = catch_unwind(AssertUnwindSafe(|| run_json(inner, json)))
        .unwrap_or_else(|_| Err("Joy Portal could not do that.".to_owned()));
    match answer {
        Ok(data) => json!({"ok": true, "data": data}),
        Err(error) => json!({"ok": false, "error": error}),
    }
    .to_string()
}

fn run_json(inner: &Arc<Inner>, text: &str) -> Result<Value, String> {
    let unreadable = || "The app sent a request that could not be read.".to_owned();
    // The largest copied text, written as JSON, and room to spare.
    if text.len() > 100 << 20 {
        return Err(unreadable());
    }
    let request: Value = serde_json::from_str(text).map_err(|_| unreadable())?;
    let cmd = request["cmd"].as_str().ok_or_else(unreadable)?;
    if inner.stopping() {
        return Err("Joy Portal is closing.".into());
    }
    let done = run(inner, cmd, &request["args"]);
    // Resting threads sleep until something happens, and this may be it.
    inner.stir_if_resting();
    done
}

fn text<'a>(args: &'a Value, key: &str) -> Result<&'a str, String> {
    args[key]
        .as_str()
        .ok_or_else(|| format!("\"{key}\" is missing."))
}

/// A device id that is in our list.
fn device(inner: &Inner, args: &Value, key: &str) -> Result<DeviceId, String> {
    let id = unhex::<32>(text(args, key)?).map(DeviceId);
    id.filter(|id| inner.peer(id).is_some())
        .ok_or_else(|| "That device is not paired.".to_owned())
}

/// A paired device that is connected now.
fn online(inner: &Inner, args: &Value, key: &str) -> Result<DeviceId, String> {
    let id = device(inner, args, key)?;
    if inner.talks(id).iter().any(|t| t.is_ready()) {
        Ok(id)
    } else {
        inner.nudge(id);
        Err("That device cannot be reached right now.".into())
    }
}

fn paths(args: &Value) -> Result<Vec<String>, String> {
    let list: Vec<String> = args["paths"]
        .as_array()
        .into_iter()
        .flatten()
        .filter_map(|p| p.as_str().map(str::to_owned))
        .collect();
    if list.is_empty() {
        return Err("Nothing was chosen.".into());
    }
    Ok(list)
}

fn run(inner: &Arc<Inner>, cmd: &str, args: &Value) -> Result<Value, String> {
    if let Some(answer) = crate::explore::command(inner, cmd, args) {
        return answer;
    }
    if let Some(done) = crate::folders::command(inner, cmd, args) {
        return done;
    }
    if let Some(done) = crate::joybot::command(inner, cmd, args) {
        return done;
    }
    if let Some(done) = crate::think::command(inner, cmd, args) {
        return done;
    }
    match cmd {
        "devices" => Ok(inner.devices()),
        "status" => Ok(json!({"color": crate::colors::value(inner.colors_now().get(&inner.me)),
                             "power": crate::power::value(crate::power::mine(inner))})),
        // For whoever looks into what keeps a quiet line awake. Kinds and numbers, nothing of what was said.
        "traffic" => {
            let talks = inner.state().talks.clone();
            let all = talks.iter().map(|t| {
                let kinds: serde_json::Map<String, Value> =
                    t.counts().into_iter().map(|(k, went, came)| (format!("{k:?}"), json!([went, came]))).collect();
                json!({"device": hex(&t.peer().0), "kinds": kinds})
            });
            Ok(all.collect())
        }
        "pair_open" => {
            let (ticket, qr) = crate::pair::open(inner)?;
            Ok(json!({"ticket": ticket, "qr": qr}))
        }
        "pair_join" => crate::pair::join(inner, text(args, "ticket")?).map(|()| json!({})),
        "pair_answer" => {
            let yes = args["yes"].as_bool().ok_or("\"yes\" is missing.")?;
            crate::pair::answer(inner, yes).map(|()| json!({}))
        }
        "pair_close" => {
            crate::pair::shut(inner);
            Ok(json!({}))
        }
        "forget" => {
            let id = device(inner, args, "id")?;
            let everywhere = args["everywhere"].as_bool().unwrap_or(false);
            let also = crate::intro::removed(inner, id, everywhere, kept(args)?.as_deref())?;
            also.iter().for_each(|g| cleanup(inner, g.0));
            cleanup(inner, id);
            crate::explore::forget_pictures(inner);
            Ok(json!({"also": crate::intro::names(&also)}))
        }
        "brought" => {
            let ids: Vec<String> =
                crate::intro::hanging_on(inner, device(inner, args, "id")?).iter().map(|k| hex(&k.0)).collect();
            let all = inner.devices();
            let list = all.as_array().into_iter().flatten().filter(|d| ids.iter().any(|k| d["id"] == k.as_str()));
            let list: Vec<Value> = list
                .map(|d| json!({"id": d["id"], "name": d["name"], "kind": d["kind"], "online": d["state"] == "online"}))
                .collect();
            Ok(json!({"devices": list}))
        }
        "demote" => {
            let id = device(inner, args, "id")?;
            let done = crate::intro::demote(inner, id, kept(args)?.as_deref())?;
            let answer = json!({"removed": done.went, "also": crate::intro::names(&done.also)});
            lowered(inner, id, &done);
            Ok(answer)
        }
        "introduce" => Ok(crate::intro::setting(inner, args["on"].as_bool())),
        "background" => {
            let on = args["on"].as_bool().ok_or("\"on\" is missing.")?;
            // The screen is left: nothing stays held where nobody can let it go.
            if on {
                let talks = inner.state().talks.clone();
                for t in talks.iter().filter(|t| t.holds_there()) {
                    let _ = t.send(&LetGo {}.into());
                }
            }
            inner.rest(on);
            if on {
                inner.state().talks.iter().for_each(|t| t.using(false));
            }
            if !on {
                crate::media::woke(inner);
            }
            Ok(json!({}))
        }
        "network_changed" => {
            inner.network_changed();
            Ok(json!({}))
        }
        "set_mine" => {
            let id = device(inner, args, "id")?;
            let mine = args["mine"].as_bool().ok_or("\"mine\" is missing.")?;
            set_mine(inner, id, mine)
        }
        "send_files" => {
            let to = device(inner, args, "to")?;
            let paths = paths(args)?.into_iter().map(PathBuf::from).collect();
            let job = crate::jobs::send(inner, to, paths)?;
            inner.nudge(to);
            Ok(json!({ "job": job }))
        }
        "cancel" => {
            let job = text(args, "job")?;
            let parts = lock(&inner.jobs).parts(job);
            match parts {
                Some(parts) => parts.iter().for_each(|p| inner.courier.cancel(p)),
                None if unhex::<16>(job).is_some() => {
                    inner.courier.cancel(job);
                    let _ = inner
                        .fetcher
                        .send(crate::remote::Fetching::Cancel(job.to_owned()));
                }
                None => return Err("That transfer is not known.".into()),
            }
            Ok(json!({}))
        }
        "receive_folder" => receive_folder(inner, args["path"].as_str()),
        "input" => {
            input(inner, args)?;
            Ok(Value::Null)
        }
        "bar_watch" => match args["on"].as_bool().ok_or("\"on\" is missing.")? {
            true => crate::bar::watch(inner, online(inner, args, "to")?, args["by"].as_str().unwrap_or("")),
            false => Ok(crate::bar::unwatch(inner, device(inner, args, "to")?, args["by"].as_str().unwrap_or(""))),
        },
        "brushes" | "brush_pics" | "brush_pick" => crate::brushes::command(inner, online(inner, args, "to")?, cmd, args),
        // Put away also when it cannot be reached.
        "film" if args["watch"] == false => crate::films::command(inner, device(inner, args, "to")?, cmd, args),
        "film" | "film_find" => crate::films::command(inner, online(inner, args, "to")?, cmd, args),
        "web_search" => crate::websearch::command(inner, online(inner, args, "to")?, args),
        "media" => media(inner, args),
        "plays" => {
            // A page that shows them is open: look once.
            crate::media::changed(inner);
            Ok(crate::plays::list(inner))
        }
        "using" => {
            let to = device(inner, args, "to")?;
            let on = args["on"].as_bool().ok_or("\"on\" is missing.")?;
            inner.talks(to).iter().for_each(|t| t.using(on));
            Ok(json!({}))
        }
        "playing_is" => {
            let text = |n: &str| args[n].as_str().unwrap_or_default().chars().take(256).collect::<String>();
            let ms = |n: &str| args[n].as_u64().and_then(|v| u32::try_from(v).ok()).unwrap_or(0);
            let now = crate::host::NowPlaying {
                title: text("title"),
                artist: text("artist"),
                playing: args["playing"].as_bool() == Some(true),
                volume: args["volume"].as_u64().and_then(|v| u8::try_from(v.min(100)).ok()).unwrap_or(100),
            };
            {
                let mut media = lock(&inner.media);
                media.told = true;
                media.given = Some((now, ms("position"), ms("length"), std::time::Instant::now()));
            }
            lock(&inner.plays).given = true;
            crate::media::changed(inner);
            Ok(json!({}))
        }
        "playing_changed" => {
            lock(&inner.media).told = true;
            crate::media::changed(inner);
            Ok(json!({}))
        }
        "plays_clear" => Ok(crate::plays::clear(inner)),
        "play_on" => crate::plays::go_on(inner, args["id"].as_str().unwrap_or_default()),
        // Without `to`: our own, as the shell gave it.
        "wallpaper" if args["to"].is_null() => Ok(crate::walls::own(inner)),
        "wallpaper" => Ok(crate::walls::listen(inner, online(inner, args, "to")?)),
        "drop" => {
            let to = online(inner, args, "to")?;
            let paths = paths(args)?.into_iter().map(Into::into).collect();
            crate::dropping::command(inner, to, args, paths)
        }
        "lock_key" => crate::lockfar::key(inner, device(inner, args, "to")?, text(args, "key")?),
        "lockscreen" => crate::lockfar::switch(inner, args),
        "screen_feel" => crate::feel::command(inner, online(inner, args, "to")?, args),
        "pen" => crate::pen::command(inner, online(inner, args, "to")?, args),
        "pen_feel" => crate::pen::feel(inner, args),
        "pens" | "pen_set" | "pen_forget" | "pen_learn" => crate::pen::known(inner, |k| k.command(cmd, args)),
        "clips" => Ok(crate::clips::list(inner)),
        "clip_limits" => crate::clips::limits(inner, args),
        "key_listen" => crate::listen::ask(inner, online(inner, args, "to")?, args["label"].as_str().unwrap_or_default()),
        "key_listen_stop" => crate::listen::stop(inner),
        "key_listened" => crate::listen::pressed(inner, args["keys"].as_str().unwrap_or_default()),
        "listen" => crate::sound::listen(
            inner,
            online(inner, args, "to")?,
            args["on"].as_bool().unwrap_or(true),
            args["quiet_there"].as_bool().unwrap_or(false),
        ),
        "listen_stop" => crate::sound::stop(inner),
        "listened_stop" => crate::sound::refuse(inner),
        "controllers" => Ok(crate::hub::list(inner)),
        "controller_map" => crate::hub::map(inner, text(args, "key")?, &args["map"]),
        "apps" => match args["to"].as_str() {
            None => Ok(json!({"apps": crate::remote::programs(inner)?})),
            Some(to) if to == hex(&inner.me.0) => Ok(json!({"apps": crate::remote::programs(inner)?})),
            _ => crate::remote::apps(inner, online(inner, args, "to")?),
        },
        "pads" => Ok(crate::pads::list(inner)),
        "pad_get" => crate::pads::get(inner, text(args, "id")?),
        "pad_delete" => crate::pads::turn(inner, text(args, "id")?, false),
        "pad_restore" => crate::pads::turn(inner, text(args, "id")?, true),
        "pad_allow" => crate::pads::allow(inner, text(args, "id")?, args["part"].as_u64().ok_or("\"part\" is missing.")?),
        "pad_run" => pad_run(inner, args),
        "clip_use" => {
            let id = text(args, "id")?;
            let there = args["to"].as_str().is_some_and(|to| to != hex(&inner.me.0));
            if there {
                crate::clips::use_there(inner, id, online(inner, args, "to")?)
            } else {
                crate::clips::use_clip(inner, id)
            }
            .map(|()| json!({}))
        }
        "clip_text" => crate::clips::full_text(inner, text(args, "id")?),
        "clip_picture" => {
            let side = args["side"].as_u64().ok_or("\"side\" is missing.")?;
            crate::clips::small_picture(inner, text(args, "id")?, side)
        }
        "clip_pin" => {
            let pinned = args["pinned"].as_bool().ok_or("\"pinned\" is missing.")?;
            crate::clips::pin(inner, text(args, "id")?, pinned).map(|()| json!({}))
        }
        "clip_delete" => crate::clips::delete(inner, text(args, "id")?).map(|()| json!({})),
        "clip_restore" => crate::clips::restore(inner, text(args, "id")?).map(|()| json!({})),
        "copied" => {
            let private = args["private"].as_bool().ok_or("\"private\" is missing.")?;
            if args["files"].is_array() {
                let files: Vec<PathBuf> = args["files"].as_array().into_iter().flatten()
                    .filter_map(|f| f.as_str().map(PathBuf::from)).collect();
                crate::clips::copied_files(inner, &files, private)?;
            } else if args["picture"].is_string() {
                crate::clips::copied_picture(inner, text(args, "picture")?, private)?;
            } else {
                crate::clips::copied(inner, text(args, "text")?, private);
            }
            Ok(json!({}))
        }
        "front" => {
            crate::remote::front(
                inner,
                text(args, "app")?,
                args["title"].as_str().unwrap_or_default(),
                args["full"].as_bool().unwrap_or(false),
            );
            Ok(json!({}))
        }
        "sleeping" => {
            let talks = inner.state().talks.clone();
            for t in talks {
                let _ = t.send(&Going { why: Bye::Sleeping }.into());
            }
            Ok(json!({}))
        }
        "screens" => crate::watch::screens(inner, online(inner, args, "to")?),
        "watch" => {
            let to = online(inner, args, "to")?;
            let number = |key: &str, default: u64| args[key].as_u64().unwrap_or(default);
            let wanted = crate::watch::Wanted {
                screen: u8::try_from(number("screen", 0)).map_err(|_| "No such screen.")?,
                width: u32::try_from(number("width", 1920)).unwrap_or(u32::MAX),
                fps: u8::try_from(number("fps", 60)).unwrap_or(120),
                hide: args["hide"].as_bool().unwrap_or(false),
                lock: args["lock"].as_bool().unwrap_or(false),
            };
            crate::watch::watch(inner, to, &wanted)
        }
        "hop" => crate::hop::start(inner, online(inner, args, "to")?, args),
        "hop_end" => {
            crate::hop::end(inner);
            Ok(json!({}))
        }
        // Phone: a message to pass on, and how an answer went.
        "text_notice" => crate::texts::notice(inner, args).map(|()| json!({})),
        "text_replied" => crate::texts::replied(inner, args).map(|()| json!({})),
        // Computer: ask a device for its messages, and answer one.
        "texts" => {
            crate::texts::listen(inner, online(inner, args, "to")?);
            Ok(json!({}))
        }
        "text_reply" => crate::texts::reply(inner, online(inner, args, "to")?, args),
        "watch_end" => {
            let from = match args["from"].as_str() {
                Some(_) => Some(device(inner, args, "from")?),
                None => None,
            };
            crate::watch::end_here(inner, from);
            Ok(json!({}))
        }
        "watch_stop" => crate::watch::stop(inner, text(args, "watch")?),
        "watch_key" => crate::watch::want_key(inner, text(args, "watch")?),
        "watch_wishes" => {
            let flag = |key: &str| {
                args[key]
                    .as_bool()
                    .ok_or_else(|| format!("\"{key}\" is missing."))
            };
            crate::watch::wish(inner, text(args, "watch")?, flag("hide")?, flag("lock")?)
        }
        "browse" => {
            let to = online(inner, args, "to")?;
            crate::remote::browse(inner, to, args["path"].as_str().unwrap_or_default())
        }
        "just_now" => crate::remote::just_now(inner, online(inner, args, "to")?),
        "fetch" => {
            let from = online(inner, args, "from")?;
            let job = crate::remote::fetch(inner, from, paths(args)?)?;
            Ok(json!({ "job": job }))
        }
        _ => Err("This version of Joy Portal cannot do that.".into()),
    }
}

/// Which of those that hang on a device stay, when he was asked. An empty list: none. No list: he was not asked.
fn kept(args: &Value) -> Result<Option<Vec<DeviceId>>, String> {
    let bad = || "\"keep\" is not a list of devices.".to_owned();
    match &args["keep"] {
        Value::Null => Ok(None),
        Value::Array(ids) => {
            let ids = ids.iter().map(|k| k.as_str().and_then(unhex).map(DeviceId).ok_or_else(bad));
            ids.collect::<Result<_, _>>().map(Some)
        }
        _ => Err(bad()),
    }
}

/// All that goes with a device that is out of the door already.
pub(crate) fn cleanup(inner: &Arc<Inner>, id: DeviceId) {
    crate::brushes::forget(inner, id);
    // Each conversation tells the device it was removed, lets go of what it held and closes.
    for talk in inner.talks(id) {
        for heard in talk.tick(inner.now_ms()) {
            if let joyportal_link::Heard::LetGo(grip) = heard {
                inner.pens.closed(id);
                crate::remote::release_grip(inner, &talk, &grip);
            }
        }
    }
    inner.courier.forget(id);
    let _ = inner.fetcher.send(crate::remote::Fetching::Forget(id));
    let ended = lock(&inner.jobs).forget(id);
    for job in ended {
        inner.emit("job", job);
    }
    let _ = inner.net.forget(&id);
    crate::clips::forget_device(inner, id);
    crate::plays::forget_device(inner, id);
    crate::folders::forget_device(inner, id);
    crate::lockfar::forget_device(inner, id);
    crate::joybot::forget_device(inner, id);
    crate::think::forget_device(inner, id);
    inner.list_changed();
}

/// Another own device brought one that is new here. The rest begins when the two meet.
pub(crate) fn brought(inner: &Arc<Inner>, id: DeviceId) {
    // Whatever was tried before is no measure: it may have heard of us only now.
    inner.state().calls.remove(&id);
    crate::lockfar::meet(inner, id);
    crate::lockfar::relist(inner);
}

/// Another own device said that one is gone.
pub(crate) fn taken(inner: &Arc<Inner>, t: &crate::intro::Taken) {
    t.also.iter().for_each(|g| cleanup(inner, g.0));
    if t.name.is_some() || !t.also.is_empty() {
        cleanup(inner, t.who);
        let data = json!({"id": hex(&t.who.0), "name": t.name, "by": t.by, "also": crate::intro::names(&t.also)});
        inner.emit("removed_by", data);
    }
}

/// What was his own is a guest now, or gone: all that only an own device may have ends at once, both ways.
fn lowered(inner: &Arc<Inner>, id: DeviceId, done: &crate::intro::Lowered) {
    done.also.iter().for_each(|g| cleanup(inner, g.0));
    if done.went {
        return cleanup(inner, id);
    }
    // The door refuses it from its next message on. What runs is ended here, not when a thread next looks, and the
    // conversation with it: the two meet again as what they are now.
    for talk in inner.talks(id) {
        for heard in talk.tick(inner.now_ms()) {
            inner.heard(&talk, heard);
        }
        talk.link().close();
    }
    crate::think::revoked(inner, id);
    crate::folders::forget_device(inner, id);
    crate::lockfar::relist(inner);
    inner.list_changed();
}

/// Another own device passed on what he said of this one.
pub(crate) fn stood(inner: &Arc<Inner>, id: DeviceId, s: crate::intro::Stood) {
    match s {
        crate::intro::Stood::Guest { name, by, lowered: done } => {
            lowered(inner, id, &done);
            inner.emit(
                "demoted",
                json!({"id": hex(&id.0), "name": name, "by": by, "removed": done.went,
                       "also": crate::intro::names(&done.also)}),
            );
        }
        crate::intro::Stood::Own { name, by } => {
            own_now(inner, id);
            inner.emit("mine_again", json!({"id": hex(&id.0), "name": name, "by": by}));
        }
    }
}

/// An app that was installed again takes the place of the entry it had before, here and on every own device.
pub(crate) fn take_place(inner: &Arc<Inner>) {
    while let Some(r) = crate::intro::replaced(inner) {
        crate::clips::carry(inner, r.old, r.new);
        crate::plays::carry(inner, r.old, r.new);
        crate::colors::carry(inner, r.old, r.new);
        cleanup(inner, r.old);
        r.also.iter().for_each(|g| cleanup(inner, g.0));
        crate::lockfar::meet(inner, r.new);
        crate::lockfar::relist(inner);
        inner.emit("replaced", json!({"id": hex(&r.new.0), "name": r.name, "old": hex(&r.old.0)}));
    }
    while let Some(t) = crate::intro::let_go(inner) {
        taken(inner, &t);
    }
}

fn set_mine(inner: &Arc<Inner>, id: DeviceId, mine: bool) -> Result<Value, String> {
    crate::intro::by_hand(inner, id, mine);
    {
        let mut door = lock(&inner.door);
        // "Mine" never turns asking the AI on; said again it does not turn it off either.
        let think = door.peer(&id).is_some_and(|p| p.rights.is_mine() && p.rights.has(Right::Think));
        door.allow(&id, if mine { Rights::MINE.with(Right::Think, think) } else { Rights::CAREFUL });
    }
    // The conversation tells the device at its next look, and stops what needed a lost right.
    if mine {
        own_now(inner, id);
    } else {
        crate::think::revoked(inner, id);
        crate::folders::forget_device(inner, id);
        inner.list_changed();
    }
    crate::lockfar::relist(inner);
    Ok(json!({}))
}

/// It has just become his own.
pub(crate) fn own_now(inner: &Arc<Inner>, id: DeviceId) {
    for talk in inner.talks(id) {
        crate::clips::offer_all(inner, &talk);
    }
    crate::walls::listen(inner, id);
    crate::power::listen(inner, id);
    crate::whereabouts::pass(inner);
    crate::pads::pass(inner);
    crate::folders::meet(inner, id);
    crate::lockfar::meet(inner, id);
    crate::lockfar::relist(inner);
    crate::think::listen(inner, id);
    inner.list_changed();
}

fn receive_folder(inner: &Arc<Inner>, path: Option<&str>) -> Result<Value, String> {
    if let Some(path) = path.filter(|p| !p.is_empty()) {
        let dir = PathBuf::from(path);
        if !dir.is_absolute() {
            return Err("Choose a whole folder path.".into());
        }
        inner
            .courier
            .set_receive_dir(dir.clone())
            .map_err(|_| "That folder cannot be used.")?;
        *lock(&inner.receive_dir) = dir;
        let saved = json!({"receive_dir": path}).to_string();
        std::fs::write(inner.data_dir.join("settings.json"), saved)
            .map_err(|_| "The choice could not be saved.")?;
        crate::explore::changed(inner);
    }
    Ok(json!({"path": lock(&inner.receive_dir).to_string_lossy()}))
}

fn number(v: &Value) -> i32 {
    // Saturates, and the contract refuses what is too far.
    v.as_f64().unwrap_or(0.0).round() as i32
}

fn button(v: &Value) -> Option<Button> {
    Some(match (v.as_str(), v.as_u64()) {
        (Some("left"), _) | (_, Some(1)) => Button::Left,
        (Some("right"), _) | (_, Some(2)) => Button::Right,
        (Some("middle"), _) | (_, Some(3)) => Button::Middle,
        (Some("back"), _) | (_, Some(4)) => Button::Back,
        (Some("forward"), _) | (_, Some(5)) => Button::Forward,
        _ => return None,
    })
}

/// A text in pieces that fit into one message each.
fn pieces(mut left: &str) -> Vec<&str> {
    let mut out = Vec::new();
    while !left.is_empty() {
        let mut end = left.len().min(TEXT_PIECE);
        while !left.is_char_boundary(end) {
            end -= 1;
        }
        out.push(&left[..end]);
        left = &left[end..];
    }
    out
}

/// What the key bar asks beyond keys, clicks and text.
fn bar(event: &Value, out: &mut Vec<Message>) -> Option<()> {
    let text = |key: &str| event[key].as_str().filter(|s| !s.is_empty());
    let (act, what) = match event["do"].as_str()? {
        "mask" => (BarAct::Mask, ""),
        "lock" => (BarAct::Lock, ""),
        "switch" => (BarAct::Switch, text("window")?),
        "pin" => (BarAct::Pin, text("app")?),
        "launch" => (BarAct::Launch, text("app")?),
        "obs" => (BarAct::Obs, text("ask")?),
        "chars" => {
            for piece in pieces(event["s"].as_str()?) {
                out.push(Bar { act: BarAct::Chars, what: Private::new(piece).ok()? }.into());
            }
            return Some(());
        }
        // The very message the `media` command sends, here in its place among the keys.
        "media" => {
            let key = match event["key"].as_str()? {
                "play" => MediaKey::PlayPause,
                "next" => MediaKey::Next,
                "prev" => MediaKey::Previous,
                "up" => MediaKey::Louder,
                "down" => MediaKey::Quieter,
                "mute" => MediaKey::Mute,
                _ => return None,
            };
            out.push(Media { key }.into());
            return Some(());
        }
        _ => return None,
    };
    out.push(Bar { act, what: Private::new(what).ok()? }.into());
    Some(())
}

/// Take out what that device would not take, and say why. The rest still goes: a key that comes up among it must not
/// stay down there.
fn without_refused(out: &mut Vec<Message>, knows_bar: bool, may_media: bool) -> Result<(), String> {
    let mut why = Ok(());
    out.retain(|m| match m {
        Message::Bar(_) if !knows_bar => {
            why = Err(crate::bar::TOO_OLD.to_owned());
            false
        }
        Message::Media(_) if !may_media => {
            why = Err("That device does not let this one control it.".to_owned());
            false
        }
        _ => true,
    });
    why
}

fn messages(event: &Value, out: &mut Vec<Message>) -> Option<()> {
    let near = |v: f64| v.clamp(-1_000_000.0, 1_000_000.0) as i32;
    match event["t"].as_str()? {
        "move" => {
            let fine = |v: &Value| near((v.as_f64().unwrap_or(0.0) * 256.0).round());
            out.push(
                PointerMove {
                    dx: fine(&event["dx"]),
                    dy: fine(&event["dy"]),
                }
                .into(),
            );
        }
        "to" => out.push(
            PointerTo {
                screen: u8::try_from(event["screen"].as_u64().unwrap_or(0)).ok()?,
                x: crate::watch::position(event["x"].as_f64()?),
                y: crate::watch::position(event["y"].as_f64()?),
            }
            .into(),
        ),
        "button" => out.push(
            PointerButton {
                button: button(&event["b"])?,
                down: event["down"].as_bool()?,
            }
            .into(),
        ),
        "scroll" => out.push(
            Scroll {
                dx: number(&event["dx"]).clamp(-1_000_000, 1_000_000),
                dy: number(&event["dy"]).clamp(-1_000_000, 1_000_000),
            }
            .into(),
        ),
        "key" => {
            let usage = match &event["k"] {
                Value::String(name) => key_usage(name)?,
                k => u16::try_from(k.as_u64()?).ok()?,
            };
            if !(0x04..=0xE7).contains(&usage) {
                return None;
            }
            out.push(
                Key {
                    usage,
                    down: event["down"].as_bool()?,
                }
                .into(),
            );
        }
        "letgo" => out.push(LetGo {}.into()),
        "iflost" => out.push(IfLost { on: event["on"].as_bool()? }.into()),
        "text" => {
            for piece in pieces(event["s"].as_str()?) {
                out.push(Type { text: Private::new(piece).ok()? }.into());
            }
        }
        "bar" => bar(event, out)?,
        _ => return None,
    }
    Some(())
}

/// Do what a control of a pad does, on an own device. Pauses are waited out here.
fn pad_run(inner: &Arc<Inner>, args: &Value) -> Result<Value, String> {
    let to = online(inner, args, "to")?;
    let part = args["part"].as_u64().ok_or("\"part\" is missing.")?;
    let act = args["act"].as_str().unwrap_or("steps");
    let runs = crate::pads::run(inner, text(args, "id")?, part, act, args["down"].as_bool())?;
    let to = crate::core::hex(&to.0);
    for (events, pause) in runs {
        let mut now = Vec::new();
        for event in events {
            if event["t"] == "media" {
                media(inner, &json!({"to": to, "do": event["do"]}))?;
            } else {
                now.push(event);
            }
        }
        if !now.is_empty() {
            input(inner, &json!({"to": to, "ev": now}))?;
        }
        std::thread::sleep(std::time::Duration::from_millis(pause));
    }
    Ok(json!({}))
}

fn input(inner: &Arc<Inner>, args: &Value) -> Result<(), String> {
    let to = online(inner, args, "to")?;
    let events = args["ev"].as_array().ok_or("\"ev\" is missing.")?;
    if events.len() > EVENTS_MAX {
        return Err("Too much input at once.".into());
    }
    let mut out = Vec::new();
    for event in events {
        messages(event, &mut out).ok_or("That input could not be read.")?;
    }
    let may = inner.state().you_may.get(&to).copied().unwrap_or_default();
    if !may.has(joyportal_contract::Right::Control) {
        return Err("That device does not let this one control it.".into());
    }
    let knows = |m: &Message| inner.talk_for(to, m).is_none_or(|t| t.knows(Kind::Bar));
    let knows_bar = out.iter().find(|m| matches!(m, Message::Bar(_))).is_none_or(knows);
    // At that computer's lock screen the ordinary way reaches nothing: the sitting takes the pointer and the text.
    if crate::lockfar::sits(inner, to) {
        return crate::lockfar::input(inner, to, &out);
    }
    let refused = without_refused(&mut out, knows_bar, may.has(joyportal_contract::Right::Media));
    crate::remote::send_input(inner, to, out)?;
    refused
}

fn media(inner: &Arc<Inner>, args: &Value) -> Result<Value, String> {
    let action = match args["do"].as_str() {
        Some("play") => Some((MediaAction::Play, MediaKey::PlayPause)),
        Some("next") => Some((MediaAction::Next, MediaKey::Next)),
        Some("prev") => Some((MediaAction::Previous, MediaKey::Previous)),
        Some("mute") => Some((MediaAction::Mute, MediaKey::Mute)),
        Some("louder") => Some((MediaAction::Louder, MediaKey::Louder)),
        Some("quieter") => Some((MediaAction::Quieter, MediaKey::Quieter)),
        None => None,
        Some(_) => return Err("That button is not known.".into()),
    };
    let volume = args["volume"]
        .as_f64()
        .map(|v| v.round().clamp(0.0, 100.0) as u8);
    if args["to"].as_str() == Some(hex(&inner.me.0).as_str()) {
        if let Some((action, _)) = action {
            inner.host.media(action)?;
        }
        if let Some(v) = volume {
            inner.host.volume(v)?;
        }
        let now = inner.host.now_playing()?;
        return Ok(json!({"title": now.title, "artist": now.artist,
                         "playing": now.playing, "volume": now.volume}));
    }
    let to = online(inner, args, "to")?;
    if (action.is_some() || volume.is_some())
        && !inner
            .state()
            .you_may
            .get(&to)
            .is_some_and(|r| r.has(joyportal_contract::Right::Media))
    {
        return Err("That device does not let this one control it.".into());
    }
    if let Some((_, key)) = action {
        inner.tell(to, Media { key });
    }
    if let Some(v) = volume {
        inner.tell(
            to,
            Volume {
                level: u16::from(v) * 10,
            },
        );
        inner.state().remote.volumes.insert(to, v);
    }
    // What plays over there follows as `media` events; here is what has come so far.
    if let Some(now) = crate::media::listen(inner, to) {
        return Ok(now);
    }
    let volume = inner.state().remote.volumes.get(&to).copied();
    Ok(json!({"title": "", "artist": "", "playing": false, "volume": volume}))
}

/// Ids in commands are hex.
pub(crate) fn id_of(s: &str) -> Option<Id> {
    unhex::<16>(s).map(Id)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn an_older_computer_is_told_of_no_bar_and_still_hears_the_release() {
        let mut out = Vec::new();
        for event in [
            json!({"t": "bar", "do": "mask"}),
            json!({"t": "key", "k": "alt", "down": false}),
            json!({"t": "bar", "do": "media", "key": "up"}),
        ] {
            messages(&event, &mut out).unwrap();
        }
        let mut old = out.clone();
        assert_eq!(without_refused(&mut old, false, true).unwrap_err(), crate::bar::TOO_OLD);
        assert_eq!(old.iter().map(Message::kind).collect::<Vec<_>>(), [Kind::Key, Kind::Media]);
        assert!(without_refused(&mut out.clone(), true, false).is_err());
        assert!(without_refused(&mut out, true, true).is_ok());
        assert_eq!(out.len(), 3);
    }

    #[test]
    fn a_bar_event_that_makes_no_sense_is_not_read() {
        for bad in [
            json!({"t": "bar"}),
            json!({"t": "bar", "do": "dance"}),
            json!({"t": "bar", "do": "switch"}),
            json!({"t": "bar", "do": "launch", "app": ""}),
            json!({"t": "bar", "do": "media", "key": "stop it"}),
        ] {
            assert!(messages(&bad, &mut Vec::new()).is_none(), "{bad}");
        }
    }
}
