//! What a file is, read from its name: the one table for page and engine.
//!
//! The table is `portal/ui/kinds.json`, kept by the designer and read by the pages too. An ending may have two
//! parts (`sprite.json`); the longest one that fits wins. Capitals do not
//! matter. Three endings need a look at the file's first bytes.

use serde_json::Value;
use std::collections::HashMap;
use std::sync::OnceLock;

const TABLE: &str = include_str!("../../../ui/kinds.json");

/// A folder.
pub const FOLDER: &str = "folder";
/// What fits no ending.
pub const OTHER: &str = "other";

struct Table {
    /// Every kind's id, in the table's order.
    ids: Vec<&'static str>,
    /// Ending, in small letters and without its first dot, to kind.
    ends: HashMap<&'static str, &'static str>,
    /// The most dots an ending has.
    parts: usize,
}

fn table() -> &'static Table {
    static T: OnceLock<Table> = OnceLock::new();
    T.get_or_init(|| {
        // The table is part of the program, and a test reads all of it.
        let all: &'static Value =
            Box::leak(Box::new(serde_json::from_str(TABLE).unwrap_or(Value::Null)));
        let mut t = Table {
            ids: Vec::new(),
            ends: HashMap::new(),
            parts: 0,
        };
        for k in all["kinds"]
            .as_array()
            .map(Vec::as_slice)
            .unwrap_or_default()
        {
            let Some(id) = k["kind"].as_str() else {
                continue;
            };
            t.ids.push(id);
            for e in k["ends"].as_array().map(Vec::as_slice).unwrap_or_default() {
                let Some(e) = e.as_str() else { continue };
                t.parts = t.parts.max(e.matches('.').count());
                t.ends.insert(e, id);
            }
        }
        t
    })
}

/// Every kind there is, in the table's order.
pub fn all() -> &'static [&'static str] {
    &table().ids
}

/// Whether `kind` is one of the table's.
pub fn known(kind: &str) -> bool {
    table().ids.contains(&kind)
}

/// The ending that decided, in small letters, and its kind. `None`: no ending fits.
fn fit(name: &str) -> Option<(String, &'static str)> {
    let t = table();
    let small = name.to_lowercase();
    // The places of the dots, from the last one back. A name that is only an ending has none.
    let dots: Vec<usize> = small
        .match_indices('.')
        .map(|(i, _)| i)
        .filter(|&i| i > 0)
        .collect();
    let most = dots.len().min(t.parts + 1);
    for n in (1..=most).rev() {
        let end = &small[dots[dots.len() - n] + 1..];
        if let Some(kind) = t.ends.get(end) {
            return Some((end.to_string(), kind));
        }
    }
    None
}

/// Whether the name alone does not settle it: the first bytes of the file are wanted.
pub fn needs_look(name: &str) -> bool {
    matches!(fit(name), Some((e, _)) if matches!(e.as_str(), "ase" | "ts" | "key"))
}

/// The kind of a file by its name. `head` is the file's first bytes, where
/// they were read; without them the table's first answer stands.
pub fn of(name: &str, head: Option<&[u8]>) -> &'static str {
    let Some((end, kind)) = fit(name) else {
        return OTHER;
    };
    let Some(head) = head else { return kind };
    match end.as_str() {
        "ase" if head.starts_with(b"ASEF") => "palette",
        "ts" if is_text(head) => "code",
        "key" if head.starts_with(b"-----BEGIN") => "key",
        _ => kind,
    }
}

/// Text, as far as its beginning tells: no zero byte and valid UTF-8, where
/// a letter cut off at the end does not count against it.
fn is_text(head: &[u8]) -> bool {
    if head.contains(&0) {
        return false;
    }
    match std::str::from_utf8(head) {
        Ok(_) => true,
        Err(e) => e.error_len().is_none(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn every_ending_of_the_table_gives_its_kind() {
        let all: Value = serde_json::from_str(TABLE).unwrap();
        let kinds = all["kinds"].as_array().unwrap();
        // The designer keeps the table and it grows: no numbers are pinned here.
        let mut ids = std::collections::BTreeSet::new();
        let mut ends = std::collections::BTreeSet::new();
        for k in kinds {
            let id = k["kind"].as_str().unwrap();
            assert!(ids.insert(id), "the kind {id} is in the table twice");
            assert!(known(id));
            for e in k["ends"].as_array().unwrap() {
                let e = e.as_str().unwrap();
                assert_eq!(e, e.to_lowercase(), "endings are written small");
                assert_eq!(of(&format!("A name.{e}"), None), id, "{e}");
                assert_eq!(
                    of(&format!("A NAME.{}", e.to_uppercase()), None),
                    id,
                    "{e} in capitals"
                );
                assert!(ends.insert(e), "the ending {e} belongs to two kinds");
            }
        }
        assert!(!ends.is_empty());
        assert_eq!(ids.len(), super::all().len());
        // The three endings that are looked into are in the table, as are the kinds they turn into.
        let inside = all["look_inside"].as_object().unwrap();
        assert_eq!(
            inside.keys().map(String::as_str).collect::<Vec<_>>(),
            ["ase", "key", "ts"]
        );
        assert!(
            ["palette", "sprites", "code", "video", "key", "slides"]
                .iter()
                .all(|k| known(k))
        );
        assert!(known(FOLDER) && known(OTHER) && known("several"));
    }

    #[test]
    fn the_longest_ending_wins() {
        assert_eq!(of("hero.sprite.json", None), "sprites");
        assert_eq!(of("hero.json", None), "code");
        assert_eq!(of("hero.sprite.png", None), "sprites");
        assert_eq!(of("hero.png", None), "picture");
        assert_eq!(of("my.sprite.json.png", None), "picture");
        assert_eq!(of("a.b.c.d.character.json", None), "avatar");
    }

    #[test]
    fn what_fits_nothing_is_other() {
        for name in [
            "",
            "README",
            ".json",
            "name.",
            "name..",
            "a.unheardof",
            "...",
            "名前",
            "a b",
        ] {
            assert_eq!(of(name, None), OTHER, "{name:?}");
        }
        // A name that begins with a dot and has an ending after it is still that kind.
        assert_eq!(of(".hidden.png", None), "picture");
        assert_eq!(of(".sprite.json", None), "code");
    }

    #[test]
    fn three_endings_look_inside() {
        assert!(
            needs_look("a.ase")
                && needs_look("a.TS")
                && needs_look("a.key")
                && !needs_look("a.png")
        );
        assert_eq!(of("a.ase", None), "sprites");
        assert_eq!(of("a.ase", Some(b"ASEF\0\x01")), "palette");
        assert_eq!(of("a.ase", Some(b"\xe0\xa5")), "sprites");
        assert_eq!(of("a.ts", Some(b"export const a = 1;\n")), "code");
        assert_eq!(of("a.ts", Some(b"G@\0\x10\0\0")), "video");
        assert_eq!(of("a.ts", Some("// gr\u{fc}n".as_bytes())), "code");
        // A letter cut in two at the end of what was read is still text.
        assert_eq!(of("a.ts", Some(&"// gr\u{fc}".as_bytes()[..6])), "code");
        assert_eq!(of("a.key", Some(b"-----BEGIN and so on")), "key");
        assert_eq!(of("a.key", Some(b"PK\x03\x04")), "slides");
    }
}
