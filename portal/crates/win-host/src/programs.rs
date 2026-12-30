//! The programs that have a window open: an id that holds nothing personal (the file's name without `.exe`), the name
//! and version the file gives itself, its icon, and which is in front. Window titles are read only to tell a site in a
//! browser from a short list, and are never handed on.

use crate::focus;
use std::collections::HashMap;
use windows::core::{HSTRING, PCWSTR};
use windows::Win32::Foundation::{HWND, LPARAM};
use windows::Win32::Storage::FileSystem::{GetFileVersionInfoSizeW, GetFileVersionInfoW, VerQueryValueW};
use windows::Win32::UI::Shell::{SHGetFileInfoW, SHFILEINFOW, SHGFI_ICON, SHGFI_LARGEICON};
use windows::Win32::UI::WindowsAndMessaging::{DestroyIcon, EnumWindows};

/// At most this many programs.
const MOST: usize = 40;

#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct Program {
    pub id: String,
    pub name: String,
    pub version: String,
    /// A PNG, empty when there is none.
    pub icon: Vec<u8>,
    pub front: bool,
    /// For a browser showing one of the sites below: that site's name, and nothing else of the page.
    pub site: String,
}

const BROWSERS: [&str; 6] = ["chrome", "msedge", "firefox", "brave", "opera", "vivaldi"];
const SITES: [&str; 12] = [
    "YouTube", "Netflix", "Twitch", "Spotify", "Prime Video", "Disney+", "Google Docs", "Google Slides",
    "Google Sheets", "Figma", "Photopea", "Canva",
];

/// The site a browser's window title ends in, as "… - YouTube - Mozilla Firefox" does.
fn site_of(id: &str, title: &str) -> &'static str {
    if !BROWSERS.contains(&id) {
        return "";
    }
    let parts: Vec<&str> = title.split([' ']).collect::<Vec<_>>();
    let joined = parts.join(" ");
    let pieces: Vec<&str> = joined.split(" - ").flat_map(|p| p.split(" | ")).flat_map(|p| p.split(" \u{2014} ")).collect();
    // The page's own words come first; the site names itself last, before the browser's name.
    let tail = &pieces[pieces.len().saturating_sub(3)..];
    let named = |s: &str| tail.iter().skip(usize::from(tail.len() == 3)).any(|p| p.trim() == s);
    SITES.into_iter().find(|s| named(s)).unwrap_or_default()
}

pub(crate) fn id_of(path: &str) -> String {
    let file = path.rsplit('\\').next().unwrap_or(path).to_lowercase();
    file.strip_suffix(".exe").map(str::to_owned).unwrap_or(file)
}

/// `FileDescription` and the file version, as far as the file says.
pub(crate) fn about(path: &str) -> (String, String) {
    if id_of(path) == "joy-portal" {
        return ("Joy Portal".into(), env!("CARGO_PKG_VERSION").into()); // our own file carries no description
    }
    let wide = HSTRING::from(path);
    // SAFETY: the buffer has the size Windows asked for; what is queried points into it and is read within it.
    unsafe {
        let size = GetFileVersionInfoSizeW(&wide, None);
        if size == 0 || size > 1 << 20 {
            return Default::default();
        }
        let mut data = vec![0u8; size as usize];
        if GetFileVersionInfoW(&wide, None, size, data.as_mut_ptr().cast()).is_err() {
            return Default::default();
        }
        let query = |what: &str| {
            let what = HSTRING::from(what);
            let (mut at, mut len) = (std::ptr::null_mut(), 0u32);
            VerQueryValueW(data.as_ptr().cast(), PCWSTR(what.as_ptr()), &mut at, &mut len)
                .as_bool()
                .then_some((at, len))
                .filter(|(at, len)| !at.is_null() && *len > 0)
        };
        let Some((languages, _)) = query("\\VarFileInfo\\Translation") else {
            return Default::default();
        };
        let pair = std::ptr::read_unaligned(languages as *const [u16; 2]);
        let text = |name: &str| {
            let key = format!("\\StringFileInfo\\{:04x}{:04x}\\{name}", pair[0], pair[1]);
            query(&key).map_or_else(String::new, |(at, len)| {
                let words = std::slice::from_raw_parts(at as *const u16, len as usize);
                String::from_utf16_lossy(words).trim_end_matches('\0').trim().to_owned()
            })
        };
        (text("FileDescription"), text("ProductVersion"))
    }
}

/// The file's icon as a PNG.
pub(crate) fn icon(path: &str) -> Option<Vec<u8>> {
    let wide = HSTRING::from(path);
    let mut info = SHFILEINFOW::default();
    crate::com_init();
    // SAFETY: the icon made here is given back before returning.
    unsafe {
        let size = std::mem::size_of::<SHFILEINFOW>() as u32;
        SHGetFileInfoW(&wide, Default::default(), Some(&mut info), size, SHGFI_ICON | SHGFI_LARGEICON);
        if info.hIcon.is_invalid() {
            return None;
        }
        let png = crate::image::icon_png(info.hIcon);
        let _ = DestroyIcon(info.hIcon);
        png.ok()
    }
}

unsafe extern "system" fn each(window: HWND, data: LPARAM) -> windows::core::BOOL {
    // SAFETY: `data` points at the list below, alive during the call.
    let found = unsafe { &mut *(data.0 as *mut Vec<(HWND, String, String)>) };
    if let Some((path, title)) = focus::program_of(window) {
        found.push((window, path, title));
    }
    true.into()
}

/// The programs with a window open, the one in front first.
pub fn list() -> Vec<Program> {
    let mut windows: Vec<(HWND, String, String)> = Vec::new();
    // SAFETY: the callback only uses the list while the call lasts.
    unsafe {
        let _ = EnumWindows(Some(each), LPARAM(&mut windows as *mut _ as isize));
    }
    let front = focus::foreground();
    windows.sort_by_key(|w| w.0 != front);
    let mut seen = HashMap::new();
    let mut out: Vec<Program> = Vec::new();
    for (window, path, title) in windows {
        let id = id_of(&path);
        if id.is_empty() || out.len() >= MOST || seen.insert(id.clone(), ()).is_some() {
            continue;
        }
        let (described, version) = about(&path);
        out.push(Program {
            name: if described.is_empty() { id.clone() } else { described },
            version,
            icon: icon(&path).unwrap_or_default(),
            front: window == front,
            site: site_of(&id, &title).to_owned(),
            id,
        });
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_browser_names_a_known_site_and_nothing_else() {
        assert_eq!(site_of("firefox", "A private video - YouTube \u{2014} Mozilla Firefox"), "YouTube");
        assert_eq!(site_of("chrome", "My letter - Google Docs - Google Chrome"), "Google Docs");
        assert_eq!(site_of("chrome", "How to use YouTube - Some blog - Google Chrome"), "");
        assert_eq!(site_of("notepad", "x - YouTube"), "");
    }

    #[test]
    fn the_real_list_is_read() {
        for p in list() {
            assert!(!p.id.contains('\\') && !p.id.is_empty());
        }
        let explorer = std::env::var("WINDIR").unwrap() + "\\explorer.exe";
        assert!(!about(&explorer).0.is_empty());
        let png = icon(&explorer).unwrap();
        assert!(png.starts_with(b"\x89PNG"));
        // The corners of a folder are see-through, its middle is not: without that it stands on a black block.
        let (w, h, pixels) = crate::image::decode_bgra(&png).unwrap();
        assert_eq!(pixels[3], 0);
        assert_eq!(pixels[((h / 2 * w + w / 2) * 4 + 3) as usize], 255);
    }
}
