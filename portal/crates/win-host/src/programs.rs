//! The programs that have a window open: an id that holds nothing personal (the file's name without `.exe`), the name
//! and version the file gives itself, its icon, and which is in front. Window titles are read only to tell a site in a
//! browser from a short list, and are never handed on.

use crate::focus;
use std::collections::HashMap;
use std::path::{Path, PathBuf};
use windows::core::{HSTRING, PCWSTR, PWSTR};
use windows::Win32::Foundation::{ERROR_SUCCESS, HWND, LPARAM, SIZE};
use windows::Win32::Graphics::Gdi::DeleteObject;
use windows::Win32::Storage::FileSystem::{GetFileVersionInfoSizeW, GetFileVersionInfoW, VerQueryValueW};
use windows::Win32::Storage::Packaging::Appx::{
    GetPackagePathByFullName, GetPackagesByPackageFamily,
};
use windows::Win32::System::Com::CoTaskMemFree;
use windows::Win32::UI::Shell::{
    IShellItem, IShellItemImageFactory, SHCreateItemFromParsingName, SHGetFileInfoW, SHFILEINFOW, SHGFI_ICON,
    SHGFI_LARGEICON, SIGDN_NORMALDISPLAY, SIIGBF_ICONONLY, SIIGBF_RESIZETOFIT,
};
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

const BROWSERS: [&str; 8] = ["chrome", "msedge", "firefox", "brave", "opera", "vivaldi", "zen", "librewolf"];
const SITES: [&str; 12] = [
    "YouTube", "Netflix", "Twitch", "Spotify", "Prime Video", "Disney+", "Google Docs", "Google Slides",
    "Google Sheets", "Figma", "Photopea", "Canva",
];

/// The site a browser's window title ends in, as "… - YouTube - Mozilla Firefox" does.
pub(crate) fn site_of(id: &str, title: &str) -> &'static str {
    if !BROWSERS.contains(&id) {
        return "";
    }
    // Edge hides a mark in its own name; blanks and dashes come in several kinds.
    let plain: String = title
        .chars()
        .filter(|c| !matches!(c, '\u{200b}'..='\u{200f}' | '\u{2060}'..='\u{2064}' | '\u{feff}'))
        .map(|c| if c.is_whitespace() { ' ' } else { c })
        .collect();
    let pieces: Vec<&str> =
        plain.split(" - ").flat_map(|p| p.split(" | ")).flat_map(|p| p.split(" \u{2014} ")).map(str::trim).collect();
    // The page's own words come first; the site names itself last, before the browser's name. Edge puts the person
    // between the two, and how many more pages there are behind the site.
    let named = |s: &str, p: &str| {
        p == s || p.strip_prefix(s).is_some_and(|r| r.starts_with(" and ") && (r.ends_with(" more page") || r.ends_with(" more pages")))
    };
    let behind = if id == "msedge" && pieces.len() > 2 { 3 } else { 2 };
    let from = pieces.len().saturating_sub(behind);
    SITES.into_iter().find(|s| pieces[from..].iter().any(|p| named(s, p))).unwrap_or_default()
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

/// Where Windows lists the programs that have a name of their own, such as those from its Store.
pub(crate) const APPS: &str = "shell:AppsFolder\\";
/// The largest PNG that is handed on; what carries it to a phone takes no more.
const PICTURE_MAX: usize = 32_000;

/// The folder of the installed package with this family name.
fn package_folder(family: &str) -> Option<PathBuf> {
    let family = HSTRING::from(family);
    let (mut count, mut len) = (0u32, 0u32);
    // SAFETY: first asked for the sizes, then given places of those sizes; the names point into `text`.
    unsafe {
        let _ = GetPackagesByPackageFamily(&family, &mut count, None, &mut len, None);
        if count == 0 || count > 64 || len > 1 << 16 {
            return None;
        }
        let (mut names, mut text) = (vec![PWSTR::null(); count as usize], vec![0u16; len as usize]);
        let (names_at, text_at) = (Some(names.as_mut_ptr()), Some(PWSTR(text.as_mut_ptr())));
        if GetPackagesByPackageFamily(&family, &mut count, names_at, &mut len, text_at) != ERROR_SUCCESS {
            return None;
        }
        let mut path = [0u16; 1024];
        let mut len = path.len() as u32;
        let full = PCWSTR(names.first()?.0);
        (GetPackagePathByFullName(full, &mut len, Some(PWSTR(path.as_mut_ptr()))) == ERROR_SUCCESS)
            .then(|| PathBuf::from(String::from_utf16_lossy(&path[..(len as usize).saturating_sub(1)])))
    }
}

/// Where a package's manifest says the small sign of its program `app` lies.
fn logo_in<'a>(manifest: &'a str, app: &str) -> Option<&'a str> {
    let of = manifest.split("<Application ").skip(1).find(|a| {
        a.split('>').next().is_some_and(|head| head.contains(&format!("Id=\"{app}\"")))
    })?;
    let logo = of.split("Square44x44Logo=\"").nth(1)?.split('"').next()?;
    // Only something inside the package.
    let inside = Path::new(logo).components().all(|c| matches!(c, std::path::Component::Normal(_)));
    (inside && logo.to_lowercase().ends_with(".png")).then_some(logo)
}

/// The programs of the package with this family name, as `family!app`, each with the file it starts from.
pub(crate) fn packaged_files(family: &str) -> Vec<(String, PathBuf)> {
    let Some(folder) = package_folder(family) else { return Vec::new() };
    let Ok(manifest) = std::fs::read_to_string(folder.join("AppxManifest.xml")) else { return Vec::new() };
    let heads = manifest.split("<Application ").skip(1).map(|a| a.split('>').next().unwrap_or_default());
    let word = |head: &str, key: &str| Some(head.split(&format!("{key}=\"")).nth(1)?.split('"').next()?.to_owned());
    let one = |head: &str| {
        let (id, file) = (word(head, "Id")?, word(head, "Executable")?);
        let inside = Path::new(&file).components().all(|c| matches!(c, std::path::Component::Normal(_)));
        (inside && !file.is_empty()).then(|| (format!("{family}!{id}"), folder.join(file)))
    };
    heads.filter_map(one).collect()
}

/// A packaged program's own large picture. Windows hands out only a small one of these.
fn packaged_picture(entry: &str) -> Option<Vec<u8>> {
    let (family, app) = entry.strip_prefix(APPS)?.split_once('!')?;
    let folder = package_folder(family)?;
    let manifest = std::fs::read_to_string(folder.join("AppxManifest.xml")).ok()?;
    let logo = folder.join(logo_in(&manifest, app)?);
    let stem = logo.file_stem()?.to_str()?;
    ["targetsize-256_altform-unplated", "targetsize-256", "scale-400", "targetsize-96_altform-unplated"]
        .into_iter()
        .map(|kind| logo.with_file_name(format!("{stem}.{kind}.png")))
        .filter(|p| p.metadata().is_ok_and(|m| m.len() <= PICTURE_MAX as u64))
        .find_map(|p| std::fs::read(p).ok().filter(|png| png.starts_with(b"\x89PNG")))
}

/// The program's picture, large and with what is see-through in it: of its file, or of its entry in [`APPS`].
pub(crate) fn picture(item: &str) -> Option<Vec<u8>> {
    if let Some(png) = packaged_picture(item) {
        return Some(png);
    }
    crate::com_init();
    // On a plate of one color Windows puts a listed program's picture when only the icon is asked for.
    let flags = if item.starts_with(APPS) { SIIGBF_RESIZETOFIT } else { SIIGBF_ICONONLY };
    // SAFETY: calls into the shell; the bitmap is given back.
    unsafe {
        let factory: IShellItemImageFactory = SHCreateItemFromParsingName(&HSTRING::from(item), None).ok()?;
        [128, 96, 64].into_iter().find_map(|side| {
            let bitmap = factory.GetImage(SIZE { cx: side, cy: side }, flags).ok()?;
            let png = crate::image::hbitmap_encode(bitmap, false);
            let _ = DeleteObject(bitmap.into());
            png.ok().filter(|png| png.len() <= PICTURE_MAX)
        })
    }
}

/// What Windows calls the program of this entry in [`APPS`].
pub(crate) fn listed_name(item: &str) -> Option<String> {
    crate::com_init();
    // SAFETY: the text is Windows' until it is freed here.
    unsafe {
        let item: IShellItem = SHCreateItemFromParsingName(&HSTRING::from(item), None).ok()?;
        let name = item.GetDisplayName(SIGDN_NORMALDISPLAY).ok()?;
        let text = name.to_string().ok();
        CoTaskMemFree(Some(name.0.cast()));
        text.filter(|t| !t.trim().is_empty())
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
    fn the_sign_is_of_the_right_program_and_inside_the_package() {
        let m = |logo: &str| {
            format!(
                "<Applications><Application Id=\"One\" Executable=\"a.exe\"><uap:VisualElements Square44x44Logo=\"x.png\"/>\
                 </Application><Application Id=\"Two\"><uap:VisualElements Square44x44Logo=\"{logo}\"/></Application>"
            )
        };
        assert_eq!(logo_in(&m("Assets\\b.png"), "Two"), Some("Assets\\b.png"));
        assert_eq!(logo_in(&m("b.png"), "One"), Some("x.png"));
        assert_eq!(logo_in(&m("b.png"), "Three"), None);
        for bad in ["..\\b.png", "C:\\b.png", "\\\\server\\b.png", "b.exe"] {
            assert_eq!(logo_in(&m(bad), "Two"), None, "{bad}");
        }
    }

    #[test]
    fn a_browser_names_a_known_site_and_nothing_else() {
        assert_eq!(site_of("firefox", "A private video - YouTube \u{2014} Mozilla Firefox"), "YouTube");
        assert_eq!(site_of("chrome", "My letter - Google Docs - Google Chrome"), "Google Docs");
        assert_eq!(site_of("chrome", "How to use YouTube - Some blog - Google Chrome"), "");
        assert_eq!(site_of("notepad", "x - YouTube"), "");
        assert_eq!(site_of("zen", "garfield - YouTube - Little Zen"), "YouTube");
        assert_eq!(site_of("zen", "garfield - YouTube \u{2014} Zen Browser"), "YouTube");
        assert_eq!(site_of("librewolf", "garfield - YouTube \u{2014} LibreWolf"), "YouTube");
        assert_eq!(site_of("msedge", "A song - YouTube - Personal - Microsoft\u{200b} Edge"), "YouTube");
        assert_eq!(site_of("msedge", "A song - YouTube and 5 more pages - Sam - Microsoft\u{200b} Edge"), "YouTube");
        assert_eq!(site_of("msedge", "YouTube - Microsoft\u{200b} Edge"), "YouTube");
        assert_eq!(site_of("chrome", "YouTube and me - Google Chrome"), "");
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
