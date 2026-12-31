//! The words in CONTRACT.md and the code must say the same: every message, field, record and choice.

use joyportal_contract::door::{Refusal, Right, Rights};
use joyportal_contract::messages::*;
use joyportal_contract::pen::Point;
use joyportal_contract::{Class, Kind, Lane};
use std::fmt::Debug;

const WORDS: &str = include_str!("../../../CONTRACT.md");

/// How CONTRACT.md writes a type of the code. `None` for what takes no bytes.
fn say(code: &str) -> Option<String> {
    let t: String = code.split_whitespace().collect();
    let t = t.rsplit("::").next().unwrap();
    let inside = |outer: &str| t.strip_prefix(outer)?.strip_prefix('<')?.strip_suffix('>');
    let size = |n: &str| {
        if n == "PIECE_MAX" {
            PIECE_MAX.to_string()
        } else if n == "SYNC_MAX" {
            SYNC_MAX.to_string()
        } else {
            n.to_owned()
        }
    };
    if let Some(n) = inside("Line") {
        return Some(format!("text ≤ {n}"));
    }
    if let Some(n) = inside("Private") {
        return Some(format!("private text ≤ {n}"));
    }
    if let Some(n) = inside("Bytes") {
        return Some(format!("bytes ≤ {}", size(n)));
    }
    if let Some(x) = inside("Option") {
        return Some(format!("maybe {}", say(x)?));
    }
    // Only how it lies in memory.
    if let Some(x) = inside("Box") {
        return say(x);
    }
    if let Some(x) = inside("List") {
        let (what, n) = x.rsplit_once(',')?;
        return Some(format!("up to {n} {}", say(what)?));
    }
    Some(
        match t {
            "NotSecret" => return None,
            "u8" => "1",
            "u16" => "2",
            "u32" => "4",
            "u64" => "8",
            "i16" => "±2",
            "i32" => "±4",
            "bool" => "yes/no",
            "Id" => "id",
            "DeviceId" => "key",
            "Name" => "file name",
            "RelPath" => "path",
            "Rights" => "rights",
            "[u8;4]" => "4 bytes",
            "[u8;32]" => "32 bytes",
            "[u8;64]" => "64 bytes",
            other => other,
        }
        .to_owned(),
    )
}

fn fields(code: &[(&str, &str)]) -> String {
    let all: Vec<String> = code
        .iter()
        .filter_map(|(name, t)| Some(format!("{name} {}", say(t)?)))
        .collect();
    if all.is_empty() {
        "nothing".to_owned()
    } else {
        all.join(" · ")
    }
}

/// CONTRACT.md has a row that begins like this, and there its fields end.
fn has_row(row: &str) {
    let found = WORDS.lines().any(|l| {
        l.strip_prefix(row)
            .is_some_and(|rest| rest.starts_with(" |") || rest.starts_with(". "))
    });
    assert!(found, "CONTRACT.md does not have: {row}");
}

#[test]
fn every_message_is_in_the_contract_as_it_is_in_the_code() {
    for k in Kind::ALL {
        let needs = match k.class() {
            Class::Pairing => "pairing open".to_owned(),
            Class::Greeting | Class::Upkeep => "paired".to_owned(),
            Class::Does(right) => format!("{right:?}"),
            Class::Either(a, b) => format!("{a:?} or {b:?}"),
            Class::Own => "own device".to_owned(),
            Class::Answer => "answer".to_owned(),
        };
        has_row(&format!(
            "| 0x{:04X} | {k:?} | {:?} | {needs} | {} | {}",
            *k as u16,
            k.lane(),
            k.max_body(),
            fields(k.fields())
        ));
    }
    let rows = WORDS.lines().filter(|l| l.starts_with("| 0x")).count();
    assert_eq!(
        rows,
        Kind::ALL.len(),
        "CONTRACT.md has messages the code does not know"
    );
}

#[test]
fn every_record_is_in_the_contract_as_it_is_in_the_code() {
    for (name, code) in [
        ("ScreenShape", ScreenShape::FIELDS),
        ("Root", Root::FIELDS),
        ("Entry", Entry::FIELDS),
        ("Fresh", Fresh::FIELDS),
        ("Seen", Seen::FIELDS),
        ("Said", Said::FIELDS),
        ("Stays", Stays::FIELDS),
        ("FolderHere", FolderHere::FIELDS),
        ("Point", Point::FIELDS),
    ] {
        has_row(&format!("| {name} | {}", fields(code)));
    }
}

fn choice<T: Debug + Copy>(name: &str, all: &[T], number: fn(T) -> u8) {
    let all: Vec<String> = all
        .iter()
        .map(|v| format!("{} {v:?}", number(*v)))
        .collect();
    let row = format!("| {name} | {} |", all.join(", "));
    assert!(
        WORDS.lines().any(|l| l == row),
        "CONTRACT.md does not have: {row}"
    );
}

#[test]
fn every_choice_is_in_the_contract_as_it_is_in_the_code() {
    choice("Lane", Lane::ALL, |v| v as u8);
    choice("Right", Right::ALL, |v| v as u8);
    choice("DeviceKind", DeviceKind::ALL, |v| v as u8);
    choice("Bye", Bye::ALL, |v| v as u8);
    choice("PairEnd", PairEnd::ALL, |v| v as u8);
    choice("Fail", Fail::ALL, |v| v as u8);
    choice("Refusal", Refusal::ALL, |v| v as u8);
    choice("Button", Button::ALL, |v| v as u8);
    choice("MediaKey", MediaKey::ALL, |v| v as u8);
    choice("BarAct", BarAct::ALL, |v| v as u8);
    choice("Edge", Edge::ALL, |v| v as u8);
    choice("ClipKind", ClipKind::ALL, |v| v as u8);
    choice("Shelf", Shelf::ALL, |v| v as u8);
    choice("VideoCodec", VideoCodec::ALL, |v| v as u8);
}

#[test]
fn the_bits_of_the_rights_are_what_the_contract_says() {
    let bytes = |rights| {
        let m = joyportal_contract::Message::from(YouMay { rights });
        u32::from_be_bytes(m.encode().unwrap().try_into().unwrap())
    };
    let said: Vec<String> = Right::ALL
        .iter()
        .map(|r| format!("{r:?} {}", bytes(Rights::NONE.with(*r, true))))
        .collect();
    let words = WORDS.split_whitespace().collect::<Vec<_>>().join(" ");
    assert!(words.contains(&said.join(", ")), "{said:?}");
    let (new, mine) = (bytes(Rights::CAREFUL), bytes(Rights::MINE));
    assert!(words.contains(&format!(
        "A new device gets {new}; \"this one is mine too\" is {mine}."
    )));
}

/// The declared largest body is one the largest message fits in.
#[test]
fn a_full_slice_picture_setup_and_pointer_can_be_said() {
    use joyportal_contract::{DeviceId, Id, Message, messages::*, wire::{Bytes, List}};
    let req = Id([1; 16]);
    let far = |n| Stays { who: DeviceId([n; 32]), through: List::new(vec![DeviceId([9; 32]); 8]).unwrap() };
    let full: [Message; 4] = [
        Parted {
            by: DeviceId([1; 32]),
            who: DeviceId([2; 32]),
            at_ms: 1,
            guest: true,
            again: true,
            stays: List::new((0..32).map(far).collect()).unwrap(),
            signature: Box::new([1; 64]),
            seen_ms: 1,
            age_ms: 1,
            told_ms: 1,
        }
        .into(),
        Picture {
            req,
            seq: 1,
            time_us: 2,
            key: true,
            size: PICTURE_MAX,
            at: 0,
            bytes: Bytes::new(vec![0; SLICE_MAX]).unwrap(),
        }
        .into(),
        Watching {
            req,
            screen: 0,
            codec: VideoCodec::H264,
            width: 1,
            height: 1,
            config: Bytes::new(vec![0; 1024]).unwrap(),
        }
        .into(),
        PointerShape {
            req,
            width: 128,
            height: 128,
            hot_x: 0,
            hot_y: 0,
            rgba: Bytes::new(vec![0; 65536]).unwrap(),
        }
        .into(),
    ];
    for m in full {
        assert!(m.frame(1).is_ok(), "{:?}", m.kind());
    }
}
