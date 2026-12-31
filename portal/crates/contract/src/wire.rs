//! How values become bytes and back. Big-endian, fixed layout, nothing optional and nothing skipped.
//!
//! Every length and count is checked against its own limit AND against the bytes really there before memory is
//! reserved for it.

/// Why some bytes are not a message.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Bad {
    /// The bytes stop too early.
    Short,
    /// There are bytes left over.
    Extra,
    /// A length or count is above its limit.
    TooLong,
    /// A value that means nothing, or lies outside its range.
    Value,
    /// Text that is not UTF-8 or holds characters that are not allowed there.
    Text,
    /// A file name or path that is not safe on every system.
    Name,
}

/// Bytes still to be read.
pub struct Reader<'a> {
    left: &'a [u8],
}

impl<'a> Reader<'a> {
    /// Start at the first byte.
    pub fn new(bytes: &'a [u8]) -> Self {
        Reader { left: bytes }
    }

    /// The next `n` bytes, borrowed: nothing is copied.
    pub fn take(&mut self, n: usize) -> Result<&'a [u8], Bad> {
        if n > self.left.len() {
            return Err(Bad::Short);
        }
        let (now, rest) = self.left.split_at(n);
        self.left = rest;
        Ok(now)
    }

    /// How many bytes are left.
    pub fn left(&self) -> usize {
        self.left.len()
    }

    /// Refuses leftovers.
    pub fn end(self) -> Result<(), Bad> {
        if self.left.is_empty() {
            Ok(())
        } else {
            Err(Bad::Extra)
        }
    }
}

/// A value with a fixed way to be written.
pub trait Field: Sized {
    /// The fewest bytes one can take. Used to check a count before reserving memory.
    const MIN: usize;
    /// Write it.
    fn put(&self, out: &mut Vec<u8>);
    /// Read it, checking everything.
    fn take(r: &mut Reader) -> Result<Self, Bad>;
}

macro_rules! numbers {
    ($($t:ty),*) => {$(
        impl Field for $t {
            const MIN: usize = size_of::<$t>();
            fn put(&self, out: &mut Vec<u8>) {
                out.extend_from_slice(&self.to_be_bytes());
            }
            fn take(r: &mut Reader) -> Result<Self, Bad> {
                let b = r.take(size_of::<$t>())?;
                Ok(<$t>::from_be_bytes(b.try_into().map_err(|_| Bad::Short)?))
            }
        }
    )*};
}
numbers!(u8, u16, u32, u64, i16, i32);

impl Field for bool {
    const MIN: usize = 1;
    fn put(&self, out: &mut Vec<u8>) {
        out.push(u8::from(*self));
    }
    fn take(r: &mut Reader) -> Result<Self, Bad> {
        match u8::take(r)? {
            0 => Ok(false),
            1 => Ok(true),
            _ => Err(Bad::Value),
        }
    }
}

impl<const N: usize> Field for [u8; N] {
    const MIN: usize = N;
    fn put(&self, out: &mut Vec<u8>) {
        out.extend_from_slice(self);
    }
    fn take(r: &mut Reader) -> Result<Self, Bad> {
        r.take(N)?.try_into().map_err(|_| Bad::Short)
    }
}

/// Written as what it holds. For a large part of a rare message: every message takes as much room as the largest.
impl<T: Field> Field for Box<T> {
    const MIN: usize = T::MIN;
    fn put(&self, out: &mut Vec<u8>) {
        (**self).put(out);
    }
    fn take(r: &mut Reader) -> Result<Self, Bad> {
        T::take(r).map(Box::new)
    }
}

impl<T: Field> Field for Option<T> {
    const MIN: usize = 1;
    fn put(&self, out: &mut Vec<u8>) {
        self.is_some().put(out);
        if let Some(v) = self {
            v.put(out);
        }
    }
    fn take(r: &mut Reader) -> Result<Self, Bad> {
        Ok(if bool::take(r)? {
            Some(T::take(r)?)
        } else {
            None
        })
    }
}

/// A device's public key, as the encrypted connection proved it. Never taken from inside a message as proof.
#[derive(Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct DeviceId(pub [u8; 32]);

impl std::fmt::Debug for DeviceId {
    fn fmt(&self, f: &mut std::fmt::Formatter) -> std::fmt::Result {
        write!(
            f,
            "device {:02x}{:02x}{:02x}{:02x}",
            self.0[0], self.0[1], self.0[2], self.0[3]
        )
    }
}

impl Field for DeviceId {
    const MIN: usize = 32;
    fn put(&self, out: &mut Vec<u8>) {
        self.0.put(out);
    }
    fn take(r: &mut Reader) -> Result<Self, Bad> {
        Ok(DeviceId(Field::take(r)?))
    }
}

/// 16 random bytes naming one request, transfer or clip. Must be random: it is also how answers find their question.
#[derive(Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Debug)]
pub struct Id(pub [u8; 16]);

impl Field for Id {
    const MIN: usize = 16;
    fn put(&self, out: &mut Vec<u8>) {
        self.0.put(out);
    }
    fn take(r: &mut Reader) -> Result<Self, Bad> {
        Ok(Id(Field::take(r)?))
    }
}

/// Characters that can make shown text lie: controls, and the marks that turn writing direction around.
pub fn deceptive(c: char) -> bool {
    c.is_control()
        || matches!(c, '\u{61c}' | '\u{200e}' | '\u{200f}' | '\u{2028}'..='\u{202e}' | '\u{2066}'..='\u{2069}')
}

/// One line of text to show to a person, at most `MAX` bytes.
#[derive(Clone, PartialEq, Eq)]
pub struct Line<const MAX: usize>(String);

impl<const MAX: usize> Line<MAX> {
    /// Refuses text that is too long or could deceive.
    pub fn new(s: impl Into<String>) -> Result<Self, Bad> {
        let s = s.into();
        line_ok(&s, MAX)?;
        Ok(Line(s))
    }

    /// Makes any text fit: strange characters become spaces and the end is cut.
    pub fn tidy(s: &str) -> Self {
        let mut out = String::new();
        for c in s.chars().map(|c| if deceptive(c) { ' ' } else { c }) {
            if out.len() + c.len_utf8() > MAX {
                break;
            }
            out.push(c);
        }
        Line(out)
    }

    /// The text.
    pub fn as_str(&self) -> &str {
        &self.0
    }
}

fn line_ok(s: &str, max: usize) -> Result<(), Bad> {
    if s.len() > max {
        Err(Bad::TooLong)
    } else if s.chars().any(deceptive) {
        Err(Bad::Text)
    } else {
        Ok(())
    }
}

fn put_short(b: &[u8], out: &mut Vec<u8>) {
    // Every type that calls this has a limit far below 65,536, checked when it was made.
    out.extend_from_slice(&(b.len() as u16).to_be_bytes());
    out.extend_from_slice(b);
}

/// Text of at most `max` bytes, still borrowed.
pub(crate) fn take_str<'a>(r: &mut Reader<'a>, max: usize) -> Result<&'a str, Bad> {
    let n = usize::from(u16::take(r)?);
    if n > max {
        return Err(Bad::TooLong);
    }
    std::str::from_utf8(r.take(n)?).map_err(|_| Bad::Text)
}

pub(crate) fn put_str(s: &str, out: &mut Vec<u8>) {
    put_short(s.as_bytes(), out);
}

impl<const MAX: usize> Field for Line<MAX> {
    const MIN: usize = 2;
    fn put(&self, out: &mut Vec<u8>) {
        put_str(&self.0, out);
    }
    fn take(r: &mut Reader) -> Result<Self, Bad> {
        let s = take_str(r, MAX)?;
        line_ok(s, MAX)?;
        Ok(Line(s.to_owned()))
    }
}

/// Private text (typed or copied), at most `MAX` bytes. It cannot be printed into a log.
#[derive(Clone, PartialEq, Eq)]
pub struct Private<const MAX: usize>(String);

impl<const MAX: usize> Private<MAX> {
    /// Any text except the zero character, up to the limit.
    pub fn new(s: impl Into<String>) -> Result<Self, Bad> {
        let s = s.into();
        if s.len() > MAX {
            return Err(Bad::TooLong);
        }
        if s.contains('\0') {
            return Err(Bad::Text);
        }
        Ok(Private(s))
    }

    /// The text itself. Never pass this to a log.
    pub fn reveal(&self) -> &str {
        &self.0
    }
}

impl<const MAX: usize> Field for Private<MAX> {
    const MIN: usize = 2;
    fn put(&self, out: &mut Vec<u8>) {
        put_str(&self.0, out);
    }
    fn take(r: &mut Reader) -> Result<Self, Bad> {
        let s = take_str(r, MAX)?;
        if s.contains('\0') {
            return Err(Bad::Text);
        }
        Ok(Private(s.to_owned()))
    }
}

/// Raw bytes, at most `MAX`.
#[derive(Clone, PartialEq, Eq)]
pub struct Bytes<const MAX: usize>(Vec<u8>);

impl<const MAX: usize> Bytes<MAX> {
    /// Refuses more than the limit.
    pub fn new(b: impl Into<Vec<u8>>) -> Result<Self, Bad> {
        let b = b.into();
        if b.len() > MAX {
            Err(Bad::TooLong)
        } else {
            Ok(Bytes(b))
        }
    }

    /// The bytes.
    pub fn as_slice(&self) -> &[u8] {
        &self.0
    }
}

impl<const MAX: usize> Field for Bytes<MAX> {
    const MIN: usize = 4;
    fn put(&self, out: &mut Vec<u8>) {
        out.extend_from_slice(&(self.0.len() as u32).to_be_bytes());
        out.extend_from_slice(&self.0);
    }
    fn take(r: &mut Reader) -> Result<Self, Bad> {
        let n = u32::take(r)? as usize;
        if n > MAX {
            return Err(Bad::TooLong);
        }
        Ok(Bytes(r.take(n)?.to_vec()))
    }
}

/// At most `MAX` things of one kind.
#[derive(Clone, PartialEq, Eq)]
pub struct List<T, const MAX: usize>(Vec<T>);

impl<T, const MAX: usize> List<T, MAX> {
    /// Refuses more than the limit.
    pub fn new(v: Vec<T>) -> Result<Self, Bad> {
        if v.len() > MAX {
            Err(Bad::TooLong)
        } else {
            Ok(List(v))
        }
    }

    /// The things.
    pub fn as_slice(&self) -> &[T] {
        &self.0
    }
}

impl<T: Field, const MAX: usize> Field for List<T, MAX> {
    const MIN: usize = 2;
    fn put(&self, out: &mut Vec<u8>) {
        out.extend_from_slice(&(self.0.len() as u16).to_be_bytes());
        for v in &self.0 {
            v.put(out);
        }
    }
    fn take(r: &mut Reader) -> Result<Self, Bad> {
        let n = usize::from(u16::take(r)?);
        if n > MAX {
            return Err(Bad::TooLong);
        }
        // A count that the bytes cannot back up reserves nothing.
        if n.saturating_mul(T::MIN) > r.left() {
            return Err(Bad::Short);
        }
        let mut v = Vec::with_capacity(n);
        for _ in 0..n {
            v.push(T::take(r)?);
        }
        Ok(List(v))
    }
}

/// Makes a record: a few fields written one after the other.
#[macro_export]
macro_rules! record {
    ($(#[$m:meta])* $name:ident { $($(#[$fm:meta])* $f:ident: $t:ty),* $(,)? }) => {
        $(#[$m])*
        #[derive(Clone, PartialEq, Eq)]
        pub struct $name { $($(#[$fm])* pub $f: $t),* }
        impl $name {
            /// Name and type of each field, in order. CONTRACT.md is compared with it.
            pub const FIELDS: &'static [(&'static str, &'static str)] =
                &[$((stringify!($f), stringify!($t))),*];
        }
        impl $crate::wire::Field for $name {
            const MIN: usize = 0 $(+ <$t as $crate::wire::Field>::MIN)*;
            fn put(&self, out: &mut Vec<u8>) { $(self.$f.put(out);)* }
            fn take(r: &mut $crate::wire::Reader) -> Result<Self, $crate::wire::Bad> {
                Ok($name { $($f: <$t as $crate::wire::Field>::take(r)?),* })
            }
        }
    };
}

/// Makes a one-byte choice. A number that is not listed is refused, or read as the choice after `else`.
#[macro_export]
macro_rules! choice {
    (@unknown $name:ident) => { Err($crate::wire::Bad::Value) };
    (@unknown $name:ident $other:ident) => { Ok($name::$other) };
    ($(#[$m:meta])* $name:ident $(else $other:ident)? { $($(#[$vm:meta])* $v:ident = $n:literal),* $(,)? }) => {
        $(#[$m])*
        #[derive(Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Debug)]
        #[repr(u8)]
        pub enum $name { $($(#[$vm])* $v = $n),* }
        impl $name {
            /// Every choice there is.
            pub const ALL: &'static [$name] = &[$($name::$v),*];
        }
        impl $crate::wire::Field for $name {
            const MIN: usize = 1;
            fn put(&self, out: &mut Vec<u8>) { out.push(*self as u8); }
            fn take(r: &mut $crate::wire::Reader) -> Result<Self, $crate::wire::Bad> {
                match <u8 as $crate::wire::Field>::take(r)? {
                    $($n => Ok($name::$v),)*
                    _ => $crate::choice!(@unknown $name $($other)?),
                }
            }
        }
    };
}
