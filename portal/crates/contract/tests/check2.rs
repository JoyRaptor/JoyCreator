//! Second look, by the independent checker. A reader written in Python from the words of CONTRACT.md alone
//! (`reports/from-words/words.py`) judged these messages before this code saw them. Both must agree.

use joyportal_contract::{Kind, Message};

#[test]
fn the_code_agrees_with_a_reader_made_from_the_words_alone() {
    let cases = include_str!("../../../reports/from-words/cases.txt");
    let mut wrong = Vec::new();
    for line in cases.lines() {
        let p: Vec<&str> = line.splitn(4, ' ').collect();
        let kind = Kind::from_number(u16::from_str_radix(p[0], 16).unwrap()).unwrap();
        let hex = if p[1] == "-" { "" } else { p[1] };
        let byte = |i: usize| u8::from_str_radix(&hex[i..i + 2], 16).unwrap();
        let body: Vec<u8> = (0..hex.len()).step_by(2).map(byte).collect();
        let good = body.len() <= kind.max_body() && Message::decode(kind, &body).is_ok();
        if good != (p[2] == "yes") {
            wrong.push(format!("{}: the words say {}", p[3], p[2]));
        }
    }
    assert!(cases.lines().count() > 50);
    assert!(wrong.is_empty(), "{wrong:#?}");
}
