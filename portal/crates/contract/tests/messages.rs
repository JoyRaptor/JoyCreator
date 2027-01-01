//! Every message survives the trip, and nothing that breaks the contract is made or read.

use joyportal_contract::clip::{Marks, NotSecret, files_hash};
use joyportal_contract::messages::*;
use joyportal_contract::names::{Name, RelPath};
use joyportal_contract::pen::{self, Point, Take, Track};
use joyportal_contract::wire::{Bytes, Field, Id, Line, List, Private};
use joyportal_contract::{Bad, Kind, Message, Version, pairing, samples};
use std::fmt::Write;
use std::path::Path;

#[test]
fn there_is_a_sample_of_every_kind() {
    let have: Vec<Kind> = samples::all().iter().map(Message::kind).collect();
    assert_eq!(have, Kind::ALL);
}

#[test]
fn every_message_survives_the_trip() {
    for m in samples::all() {
        let body = m.encode().unwrap();
        assert!(
            Message::decode(m.kind(), &body).unwrap() == m,
            "{m:?} came back different"
        );
        assert!(body.len() <= m.kind().max_body());
        assert_eq!(Kind::from_number(m.kind() as u16), Some(m.kind()));
    }
}

#[test]
fn a_missing_or_extra_byte_is_refused_everywhere() {
    for m in samples::all() {
        let body = m.encode().unwrap();
        for cut in 0..body.len() {
            assert!(
                Message::decode(m.kind(), &body[..cut]).is_err(),
                "{m:?} cut to {cut} was accepted"
            );
        }
        let mut more = body.clone();
        more.push(0);
        assert!(
            Message::decode(m.kind(), &more).is_err(),
            "{m:?} with a byte too many was accepted"
        );
    }
}

/// A file and a folder, copied together.
fn clip_of_files() -> Message {
    let entry = |name: &str, folder, size| Entry {
        name: Name::new(name).unwrap(),
        folder,
        size,
        changed_ms: 1,
    };
    let files = List::new(vec![entry("a.png", false, 9), entry("Trip", true, 0)]).unwrap();
    ClipOffer {
        clip: samples::REQ,
        origin: samples::ME,
        age_ms: 1500,
        what: ClipKind::Files,
        size: 9,
        hash: files_hash(&samples::ME, &files, false),
        held_by: List::new(vec![samples::ME]).unwrap(),
        text: None,
        files,
        more: false,
        checked: NotSecret::check(Marks { secret: false }).unwrap(),
    }
    .into()
}

/// The exact bytes of every sample. The Android side can check itself against this file.
#[test]
fn the_bytes_have_not_changed() {
    let mut now = String::from(
        "# kind number, kind name, whole frame with number 1, in hex; then worked examples after a =\n",
    );
    for m in samples::all() {
        write!(now, "{:04x} {:?} ", m.kind() as u16, m.kind()).unwrap();
        for b in m.frame(1).unwrap() {
            write!(now, "{b:02x}").unwrap();
        }
        now.push('\n');
    }
    let mut example = |name: &str, value: String| writeln!(now, "= {name} {value}").unwrap();
    let hex = |b: &[u8]| b.iter().map(|b| format!("{b:02x}")).collect::<String>();
    let (a, b, wa, wb) = (samples::ME, samples::THEM, [1; 32], [2; 32]);
    example("asker-key", hex(&a.0));
    example("asked-key", hex(&b.0));
    example("asker-word", hex(&wa));
    example("asked-word", hex(&wb));
    example("pair-commit", hex(&pairing::commit(&a, &b, &wa)));
    example("pair-number", pairing::number(&a, &b, &wa, &wb));
    example("pair-attempt", hex(&pairing::attempt(&a, &b, &wa, &wb)));
    let files = clip_of_files();
    example("clip-files-body", hex(&files.encode().unwrap()));
    if let Message::ClipOffer(c) = files {
        example("clip-files-hash", hex(&c.hash));
    }
    for (at, size) in [(1 << 31, 1920), (u32::MAX, 1920), (1_000_000_000, 2736)] {
        let name = format!("pixel-of-{at}-on-{size}");
        example(&name, pen::pixel(at, size).to_string());
    }
    let file = Path::new(env!("CARGO_MANIFEST_DIR")).join("../../vectors/v1.txt");
    if std::env::var_os("JOYPORTAL_WRITE_VECTORS").is_some() {
        std::fs::write(&file, &now).unwrap();
    }
    let kept = std::fs::read_to_string(&file)
        .unwrap()
        .replace("\r\n", "\n");
    assert!(
        kept == now,
        "the bytes on the wire changed: that needs a new kind, not a changed one"
    );
}

#[test]
fn unsafe_names_are_refused() {
    let long = "x".repeat(256);
    let bad = [
        "",
        ".",
        "..",
        "..\\..\\x",
        "../x",
        "a/b",
        "a\\b",
        "C:",
        "C:\\x",
        "x.txt:hidden",
        "x::$DATA",
        "CON",
        "con",
        "Con.txt",
        "nul.tar.gz",
        "AUX ",
        "aux .txt",
        "PRN",
        "COM1",
        "com9.log",
        "LPT0",
        "COM\u{b9}",
        "CONIN$",
        "conout$",
        "x.",
        "x ",
        "x\0",
        "x\n",
        "a*",
        "a?",
        "a\"",
        "<",
        ">",
        "|",
        "photo\u{202e}gpj.exe",
        &long,
    ];
    for b in bad {
        assert!(Name::new(b).is_err(), "{b:?} was accepted");
    }
    for g in [
        "a",
        ".gitignore",
        "CONSOLE",
        "com10",
        "COMET.png",
        "Skizze ä 絵.png",
        "a b",
        "x..y",
        &"x".repeat(255),
    ] {
        assert!(Name::new(g).is_ok(), "{g:?} was refused");
    }
}

#[test]
fn a_path_cannot_leave_its_folder() {
    for b in ["..", "a/../../b", "/etc", "a//b", "a/", "C:/x", "a/NUL/b"] {
        assert!(RelPath::parse(b).is_err(), "{b:?} was accepted");
    }
    let root = Path::new("root");
    assert_eq!(
        RelPath::parse("a/b.png").unwrap().below(root),
        root.join("a").join("b.png")
    );
    assert!(
        RelPath::parse(&vec!["a"; 33].join("/")).is_err(),
        "too deep"
    );
    assert!(
        RelPath::parse(&vec!["x".repeat(255); 5].join("/")).is_err(),
        "too long"
    );
}

#[test]
fn shown_text_cannot_deceive() {
    assert!(Line::<64>::new("Joy\nPortal says: tap Yes").is_err());
    assert!(Line::<64>::new("\u{202e}live").is_err());
    assert!(Line::<4>::new("12345").is_err());
    assert_eq!(Line::<4>::tidy("a\nbää").as_str(), "a b");
}

#[test]
fn private_things_do_not_print() {
    let mut all = samples::all();
    all.push(
        Type {
            text: Private::new("correct horse").unwrap(),
        }
        .into(),
    );
    for m in all {
        assert_eq!(format!("{m:?}"), format!("{:?}", m.kind()));
    }
}

#[test]
fn a_password_can_never_be_offered() {
    assert!(NotSecret::check(Marks { secret: true }).is_none());
    assert!(NotSecret::check(Marks { secret: false }).is_some());
}

#[test]
fn values_outside_their_range_are_refused() {
    let req = Id([1; 16]);
    let piece = |size, at, last| Piece {
        req,
        size,
        changed_ms: 1,
        at,
        bytes: Bytes::new(*b"abcd").unwrap(),
        last,
    };
    let bad: Vec<Message> = vec![
        PointerMove {
            dx: i32::MIN,
            dy: 0,
        }
        .into(),
        Scroll {
            dx: 0,
            dy: i32::MAX,
        }
        .into(),
        Key {
            usage: 0,
            down: true,
        }
        .into(),
        Key {
            usage: 0xE8,
            down: true,
        }
        .into(),
        Volume { level: 1001 }.into(),
        Bar { act: BarAct::Lock, what: Private::new("x").unwrap() }.into(),
        Bar { act: BarAct::Switch, what: Private::new("").unwrap() }.into(),
        FileOffer {
            req,
            name: Name::new("a").unwrap(),
            items: 0,
            bytes: 0,
        }
        .into(),
        FileData {
            req,
            item: 0,
            at: u64::MAX,
            bytes: Bytes::new(*b"ab").unwrap(),
        }
        .into(),
        piece(3, 0, false).into(),
        piece(9, 0, true).into(),
        piece(9, u64::MAX, false).into(),
        Screens {
            req,
            screens: List::new(vec![]).unwrap(),
        }
        .into(),
    ];
    for m in bad {
        assert_eq!(m.encode(), Err(Bad::Value), "{m:?}");
    }
    assert!(Bytes::<4>::new([0; 5]).is_err());
    assert!(List::<u8, 2>::new(vec![1, 2, 3]).is_err());
}

fn point(flags: u8, pressure: u16) -> Point {
    Point {
        pressure,
        flags,
        ..Point::default()
    }
}

fn stroke(stream: u32, first: u64, points: Vec<Point>) -> Pen {
    Pen {
        stream,
        first,
        screen: 0,
        points: List::new(points).unwrap(),
    }
}

#[test]
fn pen_points_must_make_sense() {
    let ok = |p: Point| Message::from(stroke(1, 0, vec![p])).encode().is_ok();
    assert!(ok(point(pen::TOUCHING, 65535)));
    assert!(
        ok(point(pen::BUTTON, 0)),
        "hovering with the side button held"
    );
    assert!(!ok(point(0, 1)), "pressure without touching");
    assert!(!ok(point(64, 0)), "an unknown flag");
    assert!(
        !ok(Point {
            tilt_x: 100,
            ..point(0, 0)
        }),
        "a lean the pen says it does not know"
    );
    assert!(!ok(Point {
        tilt_x: 9001,
        ..point(pen::TILT_KNOWN, 0)
    }));
    assert!(!ok(Point {
        twist: 36000,
        ..point(pen::TWIST_KNOWN, 0)
    }));
    assert!(
        Message::from(stroke(1, 0, vec![])).encode().is_err(),
        "no points"
    );
    let back = vec![
        Point {
            at_us: 5,
            ..point(0, 0)
        },
        Point {
            at_us: 4,
            ..point(0, 0)
        },
    ];
    assert!(
        Message::from(stroke(1, 0, back)).encode().is_err(),
        "time runs backwards"
    );
}

#[test]
fn a_stroke_never_has_a_hole_or_a_double_point() {
    let p = |x| Point {
        x,
        ..point(pen::TOUCHING, 9)
    };
    let xs = |t: Take| match t {
        Take::Draw(d) => Some(d.iter().map(|p| p.x).collect::<Vec<_>>()),
        Take::Hole => None,
    };
    let mut t = Track::default();
    assert_eq!(
        xs(t.take(&stroke(1, 0, vec![p(0), p(1)]))),
        Some(vec![0, 1])
    );
    assert_eq!(
        xs(t.take(&stroke(1, 1, vec![p(1), p(2)]))),
        Some(vec![2]),
        "the point sent twice is drawn once"
    );
    assert_eq!(xs(t.take(&stroke(1, 0, vec![p(0)]))), Some(vec![]));
    assert_eq!(
        xs(t.take(&stroke(1, 4, vec![p(4)]))),
        None,
        "point 3 is missing"
    );
    assert_eq!(
        xs(t.take(&stroke(1, 3, vec![p(3)]))),
        None,
        "the stroke has ended"
    );
    assert_eq!(
        xs(t.take(&stroke(2, 0, vec![p(7)]))),
        Some(vec![7]),
        "a new one begins"
    );
    assert_eq!(
        xs(t.take(&stroke(3, 1, vec![p(7)]))),
        None,
        "a stream starts at 0"
    );
}

#[test]
fn versions() {
    let v = |major, minor| Version { major, minor };
    assert_eq!(v(1, 3).agree(v(1, 1)), Some(v(1, 1)));
    assert_eq!(v(1, 0).agree(v(1, 9)), Some(v(1, 0)));
    assert_eq!(v(1, 0).agree(v(2, 0)), None);
    assert_eq!(v(1, 0).agree(v(0, 9)), None);
}

/// A body put together by hand, right or wrong.
#[derive(Clone, Default)]
struct Body(Vec<u8>);

impl Body {
    fn put(mut self, v: impl Field) -> Body {
        v.put(&mut self.0);
        self
    }
    fn raw(mut self, b: &[u8]) -> Body {
        self.0.extend_from_slice(b);
        self
    }
    fn text(self, s: &str) -> Body {
        self.put(s.len() as u16).raw(s.as_bytes())
    }
}

/// Messages that must be refused, each for one fault, with the honest one beside it.
fn faults() -> Vec<(Kind, &'static str, Vec<u8>)> {
    let req = || Body::default().put(samples::REQ);
    let mut out = Vec::new();
    let mut add = |kind: Kind, good: Body, bad: Vec<(&'static str, Body)>| {
        let read = Message::decode(kind, &good.0);
        assert!(
            read.is_ok(),
            "{kind:?}: the honest one was refused: {read:?}"
        );
        out.extend(bad.into_iter().map(|(why, b)| (kind, why, b.0)));
    };

    let offer = |name: &str, items: u32| req().text(name).put(items).put(1u64);
    let names = [
        ("name that leads out", ".."),
        ("name with a folder in it", "a/b"),
        ("name of a hidden stream", "a:b"),
        ("name ending in a dot", "a."),
        ("Windows device", "nul.txt"),
        ("Windows device", "COM\u{b9}"),
        ("Windows device", "COM\u{b2}"),
        ("Windows device", "com\u{b3}.txt"),
        ("Windows device", "CLOCK$"),
        ("Windows device", "CON\u{a0}.txt"),
        ("Windows device", "CON\u{3000}"),
        ("character that turns text around", "a\u{200e}"),
        ("character that turns text around", "a\u{202e}"),
        ("control character", "a\u{85}"),
        ("empty name", ""),
    ];
    let mut bad: Vec<_> = names.map(|(why, n)| (why, offer(n, 1))).to_vec();
    bad.push(("no items", offer("a", 0)));
    bad.push(("more than a million items", offer("a", 1_000_001)));
    bad.push(("a byte too many", offer("a", 1).put(0u8)));
    let half = req().put(2u16).raw(&[0xC3, 0x28]).put(1u32).put(1u64);
    bad.push(("name that is not UTF-8", half));
    add(Kind::FileOffer, offer("a", 1_000_000), bad);

    let start = |path: &[&str], folder: u8, size: u64| {
        let b = req().put(0u32).put(path.len() as u8);
        let b = path.iter().fold(b, |b, n| b.text(n));
        b.put(folder).put(size).put(1u64)
    };
    let bad = vec![
        ("empty path", start(&[], 0, 1)),
        ("folder with a size", start(&["a"], 1, 1)),
        ("yes/no that is 2", start(&["a"], 2, 0)),
        ("33 names deep", start(&["a"; 33], 0, 1)),
    ];
    add(Kind::FileStart, start(&["a"; 32], 1, 0), bad);

    let entry = |folder: bool, size: u64| {
        let b = req().put(1u16).text("a").put(folder).put(size).put(1u64);
        b.put(false).put(0u32)
    };
    let promise = req().put(129u16).raw(&[0; 3000]);
    let bad = vec![
        ("folder with a size", entry(true, 1)),
        ("129 entries", promise),
    ];
    add(Kind::Folder, entry(true, 0), bad);

    let picture = |path: &[&str], side: u16| {
        let b = req().put(1u32).put(path.len() as u8);
        path.iter().fold(b, |b, n| b.text(n)).put(side)
    };
    let bad = vec![
        ("empty path", picture(&[], 16)),
        ("side below 16", picture(&["a"], 15)),
        ("side above 1024", picture(&["a"], 1025)),
    ];
    add(Kind::SmallPicture, picture(&["a"], 1024), bad);

    let read = |path: &[&str], from: u64, seen: Option<u64>| {
        let b = req().put(1u32).put(path.len() as u8);
        let b = path.iter().fold(b, |b, n| b.text(n)).put(from);
        match seen {
            Some(size) => b.put(true).put(size).put(1u64),
            None => b.put(false),
        }
    };
    let bad = vec![
        ("empty path", read(&[], 0, None)),
        ("reading on without what was seen", read(&["a"], 1, None)),
        ("reading on behind the end", read(&["a"], 10, Some(9))),
    ];
    add(Kind::ReadFile, read(&["a"], 9, Some(9)), bad);

    let want = |path: &[&str], from: u64, seen: bool| {
        let b = req().put(samples::REQ).put(path.len() as u8);
        let b = path.iter().fold(b, |b, n| b.text(n)).put(from).put(seen);
        if seen { b.put(9u64).put(1u64) } else { b }
    };
    let bad = vec![
        ("text with a file's state", want(&[], 1, true)),
        ("reading on without what was seen", want(&["a"], 1, false)),
    ];
    add(Kind::ClipWant, want(&[], 1, false), bad);

    let clip = |what: u8, size: u64, hash: &[u8], held: u16, text: Option<&str>, more: bool| {
        let me = samples::ME;
        let b = req().put(me).put(1u64).put(what).put(size).raw(hash);
        let b = (0..held).fold(b.put(held), |b, _| b.put(me));
        let b = match text {
            Some(t) => b.put(true).text(t),
            None => b.put(false),
        };
        b.put(0u16).put(more)
    };
    let hi = joyportal_contract::digest(&[b"hi"]);
    let nul = joyportal_contract::digest(&[b"h\0"]);
    let bad = vec![
        (
            "text of another length",
            clip(1, 3, &hi, 1, Some("hi"), false),
        ),
        ("wrong fingerprint", clip(1, 2, &nul, 1, Some("hi"), false)),
        ("zero character", clip(1, 2, &nul, 1, Some("h\0"), false)),
        ("picture with text", clip(2, 2, &hi, 1, Some("hi"), false)),
        ("nobody holds it", clip(1, 2, &hi, 0, Some("hi"), false)),
        ("files without files", clip(3, 0, &hi, 1, None, false)),
        ("more files of a text", clip(1, 2, &hi, 1, Some("hi"), true)),
        ("unknown sort of clip", clip(4, 2, &hi, 1, None, false)),
    ];
    add(Kind::ClipOffer, clip(1, 2, &hi, 1, Some("hi"), false), bad);

    let piece = |size: u64, at: u64, last: bool| {
        let b = req().put(size).put(1u64).put(at);
        b.put(2u32).raw(b"ab").put(last)
    };
    let bad = vec![
        ("beyond the end", piece(9, 8, false)),
        ("last, but not at the end", piece(9, 0, true)),
    ];
    add(Kind::Piece, piece(9, 7, true), bad);

    let text = |s: &str| Body::default().text(s);
    let long = "x".repeat(4097);
    let bad = vec![
        ("zero character", text("a\0")),
        ("too long", text(&long)),
        ("longer than it says", text("a").put(0u8)),
    ];
    add(Kind::Type, text(&long[1..]), bad);

    let two = |a: u16, b: u8| Body::default().put(a).put(b);
    let bad = vec![
        ("no such key", two(3, 1)),
        ("no such key", two(0xE8, 1)),
        ("yes/no that is 2", two(4, 2)),
    ];
    add(Kind::Key, two(0xE7, 1), bad);
    let one = |v: u16| Body::default().put(v);
    add(Kind::Volume, one(1000), vec![("above full", one(1001))]);
    let button = |n: u8| Body::default().put(n).put(true);
    let bad = vec![("no such button", button(0)), ("no such button", button(6))];
    add(Kind::PointerButton, button(5), bad);

    let pen = |count: u16, p: Point, other: Point| {
        let b = Body::default().put(1u32).put(0u64).put(0u8).put(count);
        [p, other]
            .into_iter()
            .take(count as usize)
            .fold(b, |b, p| b.put(p))
    };
    let at = |at_us| Point {
        at_us,
        ..point(0, 0)
    };
    let lean = Point {
        tilt_x: 9001,
        ..point(pen::TILT_KNOWN, 0)
    };
    let secret = Point {
        tilt_y: 1,
        ..point(0, 0)
    };
    let bad = vec![
        ("no points", pen(0, at(0), at(0))),
        ("pressure while hovering", pen(1, point(0, 1), at(0))),
        ("unknown flag", pen(1, point(64, 0), at(0))),
        ("lean above 90 degrees", pen(1, lean, at(0))),
        ("lean that is not known", pen(1, secret, at(0))),
        ("time running backwards", pen(2, at(2), at(1))),
    ];
    add(Kind::Pen, pen(2, at(1), at(1)), bad);

    let hello = |mark: &[u8]| {
        let b = Body::default().raw(mark).put(1u16).put(0u16);
        b.put(77u8).text("x")
    };
    add(
        Kind::Hello,
        hello(b"JOYP"),
        vec![("wrong mark", hello(b"joyp"))],
    );
    out
}

/// The Android side can check that it refuses these too.
#[test]
fn what_must_be_refused_is_refused() {
    let mut now = String::from("# kind number, kind name, body in hex, what is wrong with it\n");
    for (kind, why, body) in faults() {
        assert!(Message::decode(kind, &body).is_err(), "{kind:?}: {why}");
        write!(now, "{:04x} {kind:?} ", kind as u16).unwrap();
        for b in &body {
            write!(now, "{b:02x}").unwrap();
        }
        writeln!(now, " {why}").unwrap();
    }
    let file = Path::new(env!("CARGO_MANIFEST_DIR")).join("../../vectors/v1-refused.txt");
    if std::env::var_os("JOYPORTAL_WRITE_VECTORS").is_some() {
        std::fs::write(&file, &now).unwrap();
    }
    let kept = std::fs::read_to_string(&file).unwrap();
    assert!(kept.replace("\r\n", "\n") == now, "write the vectors again");
}

#[test]
fn a_real_name_can_always_be_made_to_travel() {
    for (real, travels) in [
        ("10:30.jpg", "10_30.jpg"),
        ("a.txt", "a.txt"),
        ("CON", "_CON"),
        ("com1.log", "_com1.log"),
        ("what?.", "what__"),
        ("..", "._"),
        ("", "_"),
        (" ", "_"),
    ] {
        assert_eq!(Name::tidy(real).as_str(), travels);
    }
    let long = format!("{}.jpg", "\u{e4}".repeat(200));
    // What stands behind the last dot is an ending only when it is short.
    let (a, e) = ("a".repeat(250), "e".repeat(40));
    let cut = format!("{a}.eeee");
    assert_eq!(Name::tidy(&format!("{a}.{e}")).as_str(), cut);
    let tidy = Name::tidy(&long);
    assert!(tidy.as_str().ends_with("\u{e4}.jpg") && tidy.as_str().len() > 250);
    let odd: Vec<char> = "a.: /\u{e4}\u{200e}\0CON1$".chars().collect();
    let mut n = 1u64;
    for _ in 0..20_000 {
        n = n.wrapping_mul(6_364_136_223_846_793_005).wrapping_add(1);
        let len = if n >> 60 == 0 { 300 } else { (n >> 33) % 7 };
        let s: String = (0..len)
            .map(|i| odd[((n >> 20).wrapping_mul(i * i + 7) >> 9) as usize % odd.len()])
            .collect();
        assert!(Name::new(Name::tidy(&s).as_str()).is_ok(), "{s:?}");
    }
}

#[test]
fn pixels_are_counted_as_the_contract_says() {
    assert_eq!(pen::pixel(0, 1920), 0);
    assert_eq!(pen::pixel(u32::MAX, 1920), 1919);
    // The middle of every pixel comes back as that pixel.
    for size in [1u32, 1080, 1920, 2736, 4500, 7680] {
        for p in 0..size {
            let middle = (u64::from(2 * p + 1) << 31) / u64::from(size);
            assert_eq!(pen::pixel(middle as u32, size), p);
        }
    }
}

#[test]
fn a_list_of_brushes_is_not_the_end_and_what_is_in_use_is() {
    use joyportal_contract::{Rights, messages::{BrushAct, BrushAsk, BrushSaid}, wire::Private};
    assert!(Kind::BrushAsk.allowed_by(Rights::MINE) && !Kind::BrushAsk.allowed_by(Rights::CAREFUL));
    let said = |act| Message::from(BrushSaid { req: samples::REQ, act, said: Private::new("{}").unwrap() }).is_last();
    assert!(!said(BrushAct::All) && said(BrushAct::Now) && said(BrushAct::Pictures));
    let ask = Message::from(BrushAsk { req: samples::REQ, act: BrushAct::Now, which: Private::new("[]").unwrap() });
    assert!(ask.encode().is_err(), "only an answer says that");
}

#[test]
fn films_need_the_right_to_control_and_end_where_they_end() {
    use joyportal_contract::{Rights, messages::{FilmAct, FilmAsk, FilmPicture, FilmSaid}, wire::{Bytes, Line, Private}};
    let req = samples::REQ;
    assert_eq!(Kind::FilmAsk.since(), 25);
    assert!(Kind::FilmAsk.allowed_by(Rights::MINE) && !Kind::FilmAsk.allowed_by(Rights::CAREFUL));
    let said = |act| Message::from(FilmSaid { req, act, said: Private::new("{}").unwrap() });
    assert!(!said(FilmAct::Watch).is_last() && said(FilmAct::Find).is_last() && said(FilmAct::Play).is_last());
    assert!(said(FilmAct::Pictures).encode().is_err(), "pictures answer themselves");
    let piece = |left, end| {
        let (name, bytes) = (Line::new("00ff").unwrap(), Bytes::new(Vec::new()).unwrap());
        Message::from(FilmPicture { req, name, left, end, bytes }).is_last()
    };
    assert!(piece(0, true) && !piece(0, false) && !piece(1, true));
    let ask = |act| Message::from(FilmAsk { req, act, at_ms: 5, what: Private::new("secret").unwrap() });
    assert!(ask(FilmAct::Seek).encode().is_ok() && ask(FilmAct::Find).encode().is_err());
    assert!(!format!("{:?}", ask(FilmAct::Seek)).contains("secret"), "never in a log");
}

#[test]
fn the_key_bar_is_new_and_needs_the_right_to_control() {
    use joyportal_contract::{Lane, Right, Rights};
    let without = Rights::MINE.with(Right::Control, false);
    for k in [Kind::Bar, Kind::BarWatch] {
        assert_eq!(k.since(), 18);
        assert!(k.allowed_by(Rights::MINE) && !k.allowed_by(without) && !k.allowed_by(Rights::CAREFUL));
    }
    // In its place among keys, clicks and text.
    assert!([Kind::Bar, Kind::Key, Kind::Type, Kind::PointerButton].iter().all(|k| k.lane() == Lane::Input));
    // What it answers goes on until it is cancelled.
    for m in samples::all().iter().filter(|m| Kind::BarWatch.answers().contains(&m.kind())) {
        assert_eq!(m.is_last(), m.kind() == Kind::Failed, "{m:?}");
        assert_eq!(m.req(), Some(samples::REQ));
    }
    // Typed text never shows in a log.
    let m: Message = Bar { act: BarAct::Chars, what: Private::new("secret").unwrap() }.into();
    assert_eq!(format!("{m:?}"), "Bar");
}

#[test]
fn a_right_from_a_later_version_means_nothing_here() {
    let body = Body::default().put(1u16).put(1u16).put(u32::MAX);
    let Ok(Message::HelloBack(h)) = Message::decode(Kind::HelloBack, &body.0) else {
        panic!("it must stay readable")
    };
    use joyportal_contract::door::{Right, Rights};
    assert!(h.you_may == Rights::MINE.with(Right::Think, true));
}

#[test]
fn asking_the_ai_is_new_apart_from_mine_and_held_to_its_limits() {
    use joyportal_contract::{Right, Rights};
    let think = Rights::MINE.with(Right::Think, true);
    // What an older version saved for "mine" is still "mine", without this.
    assert!(!Rights::MINE.has(Right::Think) && !Rights::CAREFUL.has(Right::Think));
    assert!(Rights::MINE.is_mine() && think.is_mine() && !Rights::CAREFUL.is_mine());
    assert!(!think.with(Right::Control, false).is_mine());
    for k in [Kind::Ask, Kind::AnswerPiece, Kind::AnswerEnd, Kind::AskStop, Kind::ThinkWatch, Kind::ThinkNow] {
        assert_eq!(k.since(), 19);
    }
    for k in [Kind::Ask, Kind::AskStop, Kind::ThinkWatch] {
        assert!(k.allowed_by(think) && !k.allowed_by(Rights::MINE));
    }
    let said = |n: usize| {
        let mut b = Body::default().put(samples::REQ).put(n as u16);
        for _ in 0..n {
            b = b.put(true).text("x");
        }
        b
    };
    let ok = |b: Body| Message::decode(Kind::Ask, &b.0).is_ok();
    assert!(ok(said(0).text("hi")) && ok(said(6).text(&"\u{e4}".repeat(4000))));
    assert!(!ok(said(7).text("hi")), "too many lines");
    assert!(!ok(said(0).text("")) && !ok(said(0).text(&"a".repeat(4001))));
    assert!(!ok(said(0).text("a\0b")));
    // Six lines of the longest and the longest words still fit the frame's limit.
    let line = Said { me: true, text: Private::new("a".repeat(8000)).unwrap() };
    let past = List::new(vec![line; 6]).unwrap();
    let words = Private::new("\u{1f600}".repeat(4000)).unwrap();
    assert!(Message::from(Ask { req: samples::REQ, past, words }).encode().is_ok());
    let m: Message = AnswerPiece { req: samples::REQ, text: Private::new("secret").unwrap() }.into();
    assert_eq!(format!("{m:?}"), "AnswerPiece");
}
