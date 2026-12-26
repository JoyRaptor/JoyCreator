//! File names and paths from another device. A name that is unsafe on ANY of our systems is refused on all of them.

use crate::wire::{Bad, Field, Reader, deceptive, put_str, take_str};
use std::path::{Path, PathBuf};

/// The longest name, in bytes.
pub const NAME_MAX: usize = 255;
/// The most folders deep a path may go, the file included.
pub const DEPTH_MAX: usize = 32;
/// The longest path, all names added up, in bytes.
pub const PATH_MAX: usize = 1024;

/// One file or folder name: no folders in it, no drive, no alternate data stream, no Windows device.
#[derive(Clone, PartialEq, Eq, PartialOrd, Ord)]
pub struct Name(String);

fn name_ok(s: &str) -> Result<(), Bad> {
    if s.len() > NAME_MAX {
        return Err(Bad::TooLong);
    }

    // Windows quietly drops dots and spaces at the end, so "x." and "x" would be the same file. Covers "." and "..".
    if s.is_empty() || s.ends_with(['.', ' ']) || s.chars().any(unsafe_char) || is_windows_device(s)
    {
        return Err(Bad::Name);
    }
    Ok(())
}

fn unsafe_char(c: char) -> bool {
    deceptive(c) || matches!(c, '/' | '\\' | ':' | '*' | '?' | '"' | '<' | '>' | '|')
}

/// CON, NUL, COM1 and so on are devices on Windows, with any ending ("con.txt") and in any case.
fn is_windows_device(s: &str) -> bool {
    // More than Windows itself drops here, which is only the space. Refusing a few harmless names is the safe side.
    let stem = s.split('.').next().unwrap_or("").trim_end().to_uppercase();
    if matches!(
        stem.as_str(),
        "CON" | "PRN" | "AUX" | "NUL" | "CONIN$" | "CONOUT$" | "CLOCK$"
    ) {
        return true;
    }
    let Some(rest) = stem
        .strip_prefix("COM")
        .or_else(|| stem.strip_prefix("LPT"))
    else {
        return false;
    };
    let mut c = rest.chars();
    matches!(
        (c.next(), c.next()),
        (Some('0'..='9' | '\u{b9}' | '\u{b2}' | '\u{b3}'), None)
    )
}

impl Name {
    /// Refuses anything unsafe.
    pub fn new(s: impl Into<String>) -> Result<Self, Bad> {
        let s = s.into();
        name_ok(&s)?;
        Ok(Name(s))
    }

    /// The name.
    pub fn as_str(&self) -> &str {
        &self.0
    }

    /// The name under which a real file travels when its own is not safe everywhere, such as "10:30.jpg" on a phone.
    /// Every device does this in the same way; see CONTRACT.md, chapter 4. Tell the owner when it changed something.
    pub fn tidy(real: &str) -> Name {
        let mut s: String = real
            .chars()
            .map(|c| if unsafe_char(c) { '_' } else { c })
            .collect();
        if is_windows_device(&s) {
            s.insert(0, '_');
        }
        if s.len() > NAME_MAX {
            // Keep the ending, unless it is too long to be one.
            let dot = s.rfind('.').filter(|d| s.len() - d <= 32);
            let end = s.split_off(dot.unwrap_or(s.len()));
            while s.len() + end.len() > NAME_MAX {
                s.pop();
            }
            s.push_str(&end);
        }
        if s.ends_with(['.', ' ']) {
            s.pop();
            s.push('_');
        }
        if s.is_empty() {
            s.push('_');
        }
        Name(s)
    }
}

impl Field for Name {
    const MIN: usize = 3;
    fn put(&self, out: &mut Vec<u8>) {
        put_str(&self.0, out);
    }
    fn take(r: &mut Reader) -> Result<Self, Bad> {
        let s = take_str(r, NAME_MAX)?;
        name_ok(s)?;
        Ok(Name(s.to_owned()))
    }
}

/// A place below a folder the receiver knows. It travels as a list of names, so it holds no slashes to get wrong.
/// Empty means that folder itself.
#[derive(Clone, PartialEq, Eq, PartialOrd, Ord)]
pub struct RelPath(Vec<Name>);

impl RelPath {
    /// Refuses too many or too long names.
    pub fn new(names: Vec<Name>) -> Result<Self, Bad> {
        if names.len() > DEPTH_MAX || names.iter().map(|n| n.0.len()).sum::<usize>() > PATH_MAX {
            return Err(Bad::TooLong);
        }
        Ok(RelPath(names))
    }

    /// From text with `/` between the names.
    pub fn parse(s: &str) -> Result<Self, Bad> {
        if s.is_empty() {
            return Ok(RelPath(Vec::new()));
        }
        if s.len() > PATH_MAX + DEPTH_MAX {
            return Err(Bad::TooLong);
        }
        RelPath::new(s.split('/').map(Name::new).collect::<Result<_, _>>()?)
    }

    /// The names from the top down.
    pub fn names(&self) -> &[Name] {
        &self.0
    }

    /// The real place below `root`. This is about spelling only: whoever opens it must still make sure that no link or
    /// junction on the disk leads out of `root`.
    pub fn below(&self, root: &Path) -> PathBuf {
        let mut p = root.to_path_buf();
        p.extend(self.0.iter().map(Name::as_str));
        p
    }
}

impl Field for RelPath {
    const MIN: usize = 1;
    fn put(&self, out: &mut Vec<u8>) {
        out.push(self.0.len() as u8);
        for n in &self.0 {
            n.put(out);
        }
    }
    fn take(r: &mut Reader) -> Result<Self, Bad> {
        let n = usize::from(u8::take(r)?);
        if n > DEPTH_MAX {
            return Err(Bad::TooLong);
        }
        if n * Name::MIN > r.left() {
            return Err(Bad::Short);
        }
        let mut names = Vec::with_capacity(n);
        for _ in 0..n {
            names.push(Name::take(r)?);
        }
        RelPath::new(names)
    }
}
