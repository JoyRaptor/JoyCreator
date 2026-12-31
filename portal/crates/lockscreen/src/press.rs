//! What a device may ask of the lock screen: keys, a pointer, and to stop. There is no message that
//! names a file, a program, a setting or a command, so none can be asked for.

use std::fmt;

/// One thing done at the lock screen.
///
/// Its `Debug` says only what kind it is. Which key, which letter and where the pointer was never get
/// into a log line by accident: the person's PIN is made of these.
#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Press {
    /// A key of the keyboard going down or coming up, by Windows' own number for it.
    Key {
        /// Windows' virtual key number.
        code: u16,
        /// Going down, or coming up.
        down: bool,
    },
    /// One written character, as a phone's keyboard gives it.
    Text(char),
    /// The pointer goes here: each a fraction of the screen, 0 at the left or top, 65535 at the far edge.
    Point {
        /// Across.
        x: u16,
        /// Down.
        y: u16,
    },
    /// The main button going down or coming up where the pointer is.
    Button {
        /// Going down, or coming up.
        down: bool,
    },
    /// The wheel, in Windows' own steps; up is positive.
    Wheel(i16),
}

impl fmt::Debug for Press {
    fn fmt(&self, f: &mut fmt::Formatter) -> fmt::Result {
        f.write_str(match self {
            Press::Key { .. } => "a key",
            Press::Text(_) => "a character",
            Press::Point { .. } => "the pointer",
            Press::Button { .. } => "the button",
            Press::Wheel(_) => "the wheel",
        })
    }
}

/// What a device says to the service, inside the sealed channel.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Ask {
    /// Do this at the lock screen.
    Press(Press),
    /// The device is done.
    End,
    /// The device is still there. Sent every second or so; a sitting that hears nothing ends.
    Here,
}

impl Ask {
    /// As bytes: one for the kind, then exactly what that kind holds.
    pub fn to_bytes(&self) -> Vec<u8> {
        match *self {
            Ask::End => vec![0],
            Ask::Here => vec![6],
            Ask::Press(Press::Key { code, down }) => {
                let c = code.to_be_bytes();
                vec![1, c[0], c[1], u8::from(down)]
            }
            Ask::Press(Press::Text(c)) => {
                let mut out = vec![2];
                out.extend(u32::from(c).to_be_bytes());
                out
            }
            Ask::Press(Press::Point { x, y }) => {
                let (x, y) = (x.to_be_bytes(), y.to_be_bytes());
                vec![3, x[0], x[1], y[0], y[1]]
            }
            Ask::Press(Press::Button { down }) => vec![4, u8::from(down)],
            Ask::Press(Press::Wheel(by)) => {
                let b = by.to_be_bytes();
                vec![5, b[0], b[1]]
            }
        }
    }

    /// From bytes. Anything that is not exactly one of the kinds is nothing: no spare bytes, no other
    /// values for yes and no, no characters that only steer a screen.
    pub fn from_bytes(bytes: &[u8]) -> Option<Ask> {
        let yes_no = |b: u8| match b {
            0 => Some(false),
            1 => Some(true),
            _ => None,
        };
        Some(match *bytes {
            [0] => Ask::End,
            [6] => Ask::Here,
            [1, a, b, down] => Ask::Press(Press::Key {
                code: u16::from_be_bytes([a, b]),
                down: yes_no(down)?,
            }),
            [2, a, b, c, d] => {
                let c = char::from_u32(u32::from_be_bytes([a, b, c, d]))?;
                if c.is_control() {
                    return None;
                }
                Ask::Press(Press::Text(c))
            }
            [3, a, b, c, d] => Ask::Press(Press::Point {
                x: u16::from_be_bytes([a, b]),
                y: u16::from_be_bytes([c, d]),
            }),
            [4, down] => Ask::Press(Press::Button {
                down: yes_no(down)?,
            }),
            [5, a, b] => Ask::Press(Press::Wheel(i16::from_be_bytes([a, b]))),
            _ => return None,
        })
    }
}
