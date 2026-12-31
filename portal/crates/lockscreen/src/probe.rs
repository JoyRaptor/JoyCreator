//! Whether a picture can be taken at the lock screen: a few yes-or-no answers in one byte, and never a
//! picture. The first run on a real PC asks this before anything is promised.

/// The graphics chip and its screen could be opened.
pub const CHIP: u8 = 1;
/// The hardware encoder started.
pub const ENCODER: u8 = 2;
/// Desktop duplication opened, with the encoder.
pub const DUPLICATION: u8 = 4;
/// An encoded picture came out.
pub const PICTURE: u8 = 8;
/// A plain copy of the screen's picture was let through.
pub const PLAIN: u8 = 16;

/// What the answers mean for the picture, in plain words.
pub fn words(answers: u8) -> &'static str {
    let has = |bit: u8| answers & bit != 0;
    match () {
        () if answers & !(CHIP | ENCODER | DUPLICATION | PICTURE | PLAIN) != 0 => {
            "an answer that is not one"
        }
        () if has(PICTURE) => "the picture works (duplication and the hardware encoder)",
        () if has(DUPLICATION) && !has(ENCODER) && has(PLAIN) => {
            "duplication opens but the hardware encoder does not start here; the plain copy works"
        }
        () if has(DUPLICATION) && !has(ENCODER) => {
            "duplication opens but the hardware encoder does not start here; no plain copy either"
        }
        () if has(DUPLICATION) && has(PLAIN) => {
            "duplication opens but gave no picture; the plain copy works"
        }
        () if has(DUPLICATION) => "duplication opens but gave no picture; no plain copy either",
        () if has(PLAIN) => "duplication does not open here; only the plain copy works",
        () => "neither: no picture can be taken here",
    }
}
