//! One valid example of every kind, for tests.

use crate::clip::{Marks, NotSecret};
use crate::door::{Refusal, Rights};
use crate::messages::*;
use crate::names::{Name, RelPath};
use crate::pen::{self, Point};
use crate::wire::{Bytes, DeviceId, Id, Line, List, Private};

fn good<T>(r: Result<T, crate::Bad>) -> T {
    r.unwrap_or_else(|e| panic!("a sample breaks the contract: {e:?}"))
}

/// The request id used in every sample.
pub const REQ: Id = Id([0x11; 16]);

/// The device that asks to pair, in the samples and the worked examples.
pub const ME: DeviceId = DeviceId([0xA; 32]);
/// The device that is asked.
pub const THEM: DeviceId = DeviceId([0xB; 32]);

/// The same, as this device may say it: a clip is offered only by the device it was copied on.
pub fn said_by(who: DeviceId) -> Vec<Message> {
    let mut all = all();
    for m in &mut all {
        if let Message::ClipOffer(c) = m {
            c.origin = who;
        }
    }
    all
}

/// One of each, in the order of their numbers.
pub fn all() -> Vec<Message> {
    let req = REQ;
    let path = || good(RelPath::parse("Pictures/Skizze \u{e4}.png"));
    let me = DeviceId([0x22; 32]);
    let checked = NotSecret::check(Marks { secret: false }).unwrap_or_else(|| panic!("not marked"));
    let point = |at_us, flags, pressure| Point {
        at_us,
        x: 0x8000_0000,
        y: 0x4000_0000,
        pressure,
        tilt_x: -1250,
        tilt_y: 3075,
        twist: 0,
        flags: flags | pen::TILT_KNOWN,
    };
    vec![
        Hello {
            mark: *b"JOYP",
            major: 1,
            minor: 0,
            device: DeviceKind::Windows,
            name: good(Line::new("Studio")),
        }
        .into(),
        HelloBack {
            major: 1,
            minor: 0,
            you_may: Rights::CAREFUL,
        }
        .into(),
        Ping { token: 7 }.into(),
        Pong { token: 7 }.into(),
        Going { why: Bye::Sleeping }.into(),
        NotUnderstood {
            kind: 0x7777,
            number: 3,
        }
        .into(),
        Refused {
            kind: 0x0104,
            number: 4,
            why: Refusal::NotAllowed,
        }
        .into(),
        YouMay {
            rights: Rights::MINE,
        }
        .into(),
        Failed {
            req,
            why: Fail::NotFound,
        }
        .into(),
        Cancel { req }.into(),
        NotPaired {}.into(),
        Rest { on: true }.into(),
        PairAsk {
            major: 1,
            minor: 0,
            device: DeviceKind::Android,
            name: good(Line::new("Phone")),
            commit: crate::pairing::commit(&ME, &THEM, &[1; 32]),
        }
        .into(),
        PairWord {
            major: 1,
            minor: 0,
            device: DeviceKind::Windows,
            name: good(Line::new("Studio")),
            word: [2; 32],
        }
        .into(),
        PairShow { word: [1; 32] }.into(),
        PairYes {
            attempt: crate::pairing::attempt(&ME, &THEM, &[1; 32], &[2; 32]),
        }
        .into(),
        PairNo { why: PairEnd::No }.into(),
        PointerMove { dx: -256, dy: 128 }.into(),
        PointerTo {
            screen: 0,
            x: 1,
            y: u32::MAX,
        }
        .into(),
        PointerButton {
            button: Button::Left,
            down: true,
        }
        .into(),
        Scroll { dx: 0, dy: -120 }.into(),
        Key {
            usage: 0x04,
            down: true,
        }
        .into(),
        Type {
            text: good(Private::new("gr\u{fc}\u{df}e\n")),
        }
        .into(),
        LetGo {}.into(),
        Media {
            key: MediaKey::PlayPause,
        }
        .into(),
        Volume { level: 500 }.into(),
        HaveLetGo { stream: Some(1) }.into(),
        PointerTrack { seq: 2, mark: 1, stays: false, screen: 255, x: u32::MAX, y: 128 }.into(),
        IfLost { on: true }.into(),
        Bar { act: BarAct::Chars, what: good(Private::new("\u{e9}")) }.into(),
        Pen {
            stream: 1,
            first: 0,
            screen: 0,
            points: good(List::new(vec![
                point(0, 0, 0),
                point(4000, pen::TOUCHING | pen::BUTTON, 30000),
            ])),
        }
        .into(),
        PenGone {
            stream: 1,
            points: 2,
        }
        .into(),
        HopIn {
            req,
            edge: Edge::Left,
            screen: 0,
        }
        .into(),
        HopOut {
            req,
            edge: Edge::Left,
            along: 9,
        }
        .into(),
        HopEnd { req }.into(),
        ScreensAsk { req }.into(),
        Screens {
            req,
            screens: good(List::new(vec![ScreenShape {
                screen: 0,
                x: -10,
                y: 0,
                width: 4500,
                height: 3000,
            }])),
        }
        .into(),
        FocusWatch { req }.into(),
        FocusNow {
            req,
            program: good(Line::new("krita.exe")),
            title: good(Line::new("Untitled")),
            full_screen: false,
        }
        .into(),
        FieldNow {
            req,
            field: TextField::Password,
            seq: 7,
        }
        .into(),
        MediaWatch { req }.into(),
        MediaNow {
            req,
            title: Line::tidy("Song"),
            artist: Line::tidy("Band"),
            playing: true,
            volume: 60,
            position_ms: 1000,
            length_ms: 200_000,
        }
        .into(),
        WallWatch { req }.into(),
        WallNow {
            req,
            jpeg: Bytes::new(vec![0xFF, 0xD8, 0xFF, 0xD9]).expect("short"),
        }
        .into(),
        TextsWatch { req }.into(),
        TextNotice {
            req,
            notice: 1,
            app: Line::tidy("Messages"),
            who: Private::new("Sam").expect("short"),
            text: Private::new("Hi").expect("short"),
            can_reply: true,
        }
        .into(),
        TextReply {
            req,
            notice: 1,
            text: Private::new("Yes").expect("short"),
        }
        .into(),
        TextReplied { req, ok: true }.into(),
        PowerWatch { req }.into(),
        PowerNow {
            req,
            plugged: false,
            charge: 57,
        }
        .into(),
        Whereabouts {
            relay: Line::tidy("https://relay.example.invalid/"),
            addrs: List::new(vec![Line::tidy("192.0.2.1:4000")]).expect("short"),
        }
        .into(),
        PadIs { pad: Id([7; 16]), record: Private::new("{}").unwrap() }.into(),
        PadWhole { pad: Id([7; 16]), record: Private::new("{}").unwrap() }.into(),
        AppsAsk { req }.into(),
        Apps { req, list: Private::new("[]").unwrap() }.into(),
        KeyListen { req, label: Line::tidy("Undo") }.into(),
        KeyListenStop { req }.into(),
        KeyHeard { req, keys: Line::tidy("ctrl+z") }.into(),
        Introduce {
            who: me,
            name: Line::tidy("Laptop"),
            device: DeviceKind::Windows,
            relay: Line::tidy(""),
            addrs: List::new(vec![Line::tidy("192.0.2.1:4000")]).expect("short"),
        }
        .into(),
        ForgetKey { who: me, age_ms: 1500 }.into(),
        BarWatch { req }.into(),
        BarNow { req, now: good(Private::new("{}")) }.into(),
        BarIcon { req, app: Line::tidy("krita"), png: good(Bytes::new(*b"\x89PNG")) }.into(),
        BarSaid { req, act: BarAct::Switch, error: Line::tidy("That window is closed.") }.into(),
        BrushAsk { req, act: BrushAct::Pick, which: good(Private::new("[\"Clay\"]")) }.into(),
        BrushSaid { req, act: BrushAct::Now, said: good(Private::new("{}")) }.into(),
        BrushPicture { req, which: good(Private::new("Clay")), png: good(Bytes::new(*b"\x89PNG")) }.into(),
        WebFind { req, site: good(Line::new("youtube")), words: good(Private::new("Garfield")) }.into(),
        WebFound { req, here: true, error: good(Line::new("")) }.into(),
        FilmAsk { req, act: FilmAct::Find, at_ms: 0, what: good(Private::new("kite")) }.into(),
        FilmSaid { req, act: FilmAct::Watch, said: good(Private::new("{}")) }.into(),
        FilmPicture { req, name: good(Line::new("00ff")), left: 0, end: true, bytes: good(Bytes::new(*b"\x89PNG")) }.into(),
        MachineMark { mark: [7; 32] }.into(),
        Standing { who: me, own: false, age_ms: 1500 }.into(),
        Vouch {
            by: me,
            who: DeviceId([9; 32]),
            at_ms: 1_700_000_000_000,
            name: Line::tidy("Laptop"),
            device: DeviceKind::Windows,
            through: List::new(vec![DeviceId([8; 32])]).expect("short"),
            signature: Box::new([7; 64]),
            relay: Line::tidy(""),
            addrs: List::new(vec![Line::tidy("192.0.2.1:4000")]).expect("short"),
        }
        .into(),
        Gone { who: me, age_ms: 1500, seen_ms: 1_700_000_000_000, again: true }.into(),
        Parted {
            by: me,
            who: DeviceId([9; 32]),
            at_ms: 1_700_000_000_000,
            guest: false,
            again: false,
            stays: good(List::new(vec![Stays {
                who: DeviceId([8; 32]),
                through: good(List::new(vec![DeviceId([6; 32])])),
            }])),
            signature: Box::new([7; 64]),
            seen_ms: 1_700_000_000_000,
            age_ms: 1500,
            told_ms: 1000,
        }
        .into(),
        ClipOffer {
            clip: req,
            origin: me,
            age_ms: 1500,
            what: ClipKind::Text,
            size: 5,
            hash: crate::digest(&[b"hello"]),
            held_by: good(List::new(vec![me])),
            text: Some(good(Private::new("hello"))),
            files: good(List::new(Vec::new())),
            more: false,
            checked,
        }
        .into(),
        ClipHeld {
            clip: req,
            held_by: good(List::new(vec![me])),
        }
        .into(),
        ClipForget { clip: req }.into(),
        ClipWant {
            req,
            clip: req,
            path: good(RelPath::parse("")),
            from: 0,
            seen: None,
        }
        .into(),
        ClipFolder {
            req,
            clip: req,
            path: good(RelPath::parse("Trip")),
            skip: 0,
        }
        .into(),
        ClipPaste {
            clip: req,
            hash: [7; 32],
        }
        .into(),
        RootsAsk { req }.into(),
        Roots {
            req,
            roots: good(List::new(vec![Root {
                root: 1,
                name: good(Line::new("Pictures")),
            }])),
        }
        .into(),
        FolderAsk {
            req,
            root: 1,
            path: good(RelPath::parse("")),
            skip: 0,
        }
        .into(),
        Folder {
            req,
            entries: good(List::new(vec![Entry {
                name: good(Name::new("a.png")),
                folder: false,
                size: 9,
                changed_ms: 1,
            }])),
            more: false,
            left_out: 0,
        }
        .into(),
        FreshAsk {
            req,
            shelf: Shelf::Screenshots,
        }
        .into(),
        FreshList {
            req,
            items: good(List::new(vec![Fresh {
                root: 1,
                path: path(),
                size: 9,
                changed_ms: 1,
            }])),
        }
        .into(),
        SmallPicture {
            req,
            root: 1,
            path: path(),
            side: 256,
        }
        .into(),
        ReadFile {
            req,
            root: 1,
            path: path(),
            from: 2,
            seen: Some(Seen {
                size: 4,
                changed_ms: 1,
            }),
        }
        .into(),
        FileOffer {
            req,
            name: good(Name::new("Pictures")),
            items: 1,
            bytes: 4,
        }
        .into(),
        FileStart {
            req,
            item: 0,
            path: path(),
            folder: false,
            size: 4,
            changed_ms: 1,
        }
        .into(),
        FileFrom {
            req,
            item: 0,
            have: 0,
        }
        .into(),
        FileData {
            req,
            item: 0,
            at: 0,
            bytes: good(Bytes::new(*b"abcd")),
        }
        .into(),
        FileEnd {
            req,
            item: 0,
            hash: crate::digest(&[b"abcd"]),
        }
        .into(),
        FileKept {
            req,
            item: 0,
            ok: true,
        }
        .into(),
        FileDone { req }.into(),
        Piece {
            req,
            size: 4,
            changed_ms: 1,
            at: 0,
            bytes: good(Bytes::new(*b"abcd")),
            last: true,
        }
        .into(),
        DropAsk {
            req,
            screen: 0,
            x: 1,
            y: 2,
        }
        .into(),
        DropAt {
            req,
            sure: true,
            name: Line::tidy("Pictures"),
        }
        .into(),
        DropInto {
            drop: req,
            job: req,
        }
        .into(),
        WatchAsk {
            req,
            screen: 0,
            max_width: 1920,
            max_fps: 60,
        }
        .into(),
        Watching {
            req,
            screen: 0,
            codec: VideoCodec::H264,
            width: 1920,
            height: 1200,
            config: good(Bytes::new(vec![0, 0, 0, 1, 0x67, 1])),
        }
        .into(),
        Picture {
            req,
            seq: 3,
            time_us: 1_000_000,
            key: true,
            size: 4,
            at: 0,
            bytes: good(Bytes::new(vec![0, 0, 1, 0x65])),
        }
        .into(),
        PictureGot { req, seq: 3 }.into(),
        KeyAsk { req }.into(),
        WatchWishes {
            req,
            hide: true,
            lock_after: true,
        }
        .into(),
        PointerAt {
            req,
            x: 0x8000_0000,
            y: 0x4000_0000,
            visible: true,
        }
        .into(),
        PointerShape {
            req,
            width: 1,
            height: 1,
            hot_x: 0,
            hot_y: 0,
            rgba: good(Bytes::new(vec![255, 0, 0, 255])),
        }
        .into(),
        Feel { req, screen: 1, x: 1, y: 2, rx: 3, ry: 4 }.into(),
        Felt { req, what: Hold::BottomRight, x: 1, y: 2, full: false }.into(),
        PointerIs { req, look: PointerLook::EastWest }.into(),
        SoundAsk { req, quiet: false }.into(),
        SoundStop { req }.into(),
        SoundState { req, why: 0 }.into(),
        SoundPiece { req, seq: 1, pcm: good(Bytes::new(vec![0; 4])) }.into(),
        Ask {
            req,
            past: good(List::new(vec![Said { me: true, text: good(Private::new("Hello")) }])),
            words: good(Private::new("What can you do?")),
        }
        .into(),
        AnswerPiece { req, text: good(Private::new("Some")) }.into(),
        AnswerEnd { req, why: 0 }.into(),
        AskStop { req }.into(),
        ThinkWatch { req }.into(),
        ThinkNow { req, ready: true, model: good(Line::new("openrouter/free")) }.into(),
        SyncTalk { line: 7, bytes: good(Bytes::new(vec![1, 2, 3])) }.into(),
        SyncData { line: 7, bytes: good(Bytes::new(vec![1, 2, 3])) }.into(),
        FoldersHere {
            all: good(List::new(vec![FolderHere {
                id: req,
                name: good(Line::new("Skizzen")),
                how: 1,
                now: 2,
                files: 1200,
                bytes: 9_000_000,
                behind: 3,
            }])),
        }
        .into(),
        FolderWish { id: req, who: THEM, want: 2, n: 5, by: me }.into(),
        LockTalk { what: 3, bytes: good(Bytes::new(vec![1, 2, 3])) }.into(),
        LockPiece { bytes: good(Bytes::new(vec![1, 2, 3])) }.into(),
        FilesAsk { req, bytes: good(Bytes::new(*b"{}")) }.into(),
        FilesSaid { req, end: 1, bytes: good(Bytes::new(*b"{}")) }.into(),
        FilesBytes { req, end: 0, bytes: good(Bytes::new(vec![1, 2, 3])) }.into(),
    ]
}
